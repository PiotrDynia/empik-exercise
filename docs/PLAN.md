# Product Catalog: Project Plan

> The first step after approval is to copy this file to `docs/PLAN.md` in the repo and commit it on its own.
> `README.md` is kept for the final write-up: decisions, simplifications and how AI was used.

## Context

This is a recruitment take-home for a Senior Fullstack role (brief: `zadanie.pdf`, in Polish). We are building a product catalog that shop staff use to:

- assign products to categories,
- fill in attributes,
- publish products (DRAFT → ACTIVE).

It has to run smoothly on production-like volume:

- 200k products,
- about 500 categories, up to 6 levels deep,
- about 300 attributes,
- a 50k-entry dictionary,
- about 4M attribute values.

The reviewers care about the *reasons* behind decisions, a clean commit history, and an honest README. The time budget is 4–6 hours of focused work, so we prefer less done well over everything done shallowly.

**Language:** code, docs and commits are in English. **All UI text is in Polish**, and dates and numbers use the `pl-PL` format.

## Agreed decisions

| Area | Decision |
|---|---|
| Backend | Java 21, Spring Boot 4.1 (3.x is past OSS support; 4.2.0 was too fresh), Maven via wrapper (`./mvnw`) |
| DB | PostgreSQL 16+, Flyway migrations, `pg_trgm` extension |
| Attribute storage | EAV with typed columns: one row per value |
| Data access | JPA/Hibernate for product aggregate writes (`@Version`). `JdbcClient` and plain SQL for the list query, bulk updates and COPY seeding. |
| Frontend | Node 22 LTS, Vite 8, React 19, TypeScript 6 (typescript-eslint doesn't support 7 yet), TanStack Router with code-based routes (typed URL search params, no codegen plugin), TanStack Query (server state, no Redux), Mantine 9 |
| Category change | Values the new category doesn't define are **dropped**. The form warns before saving and lists them. |
| ACTIVE invariant | Enforced on every write path. A form save that breaks it gets a validation error. Bulk change **skips** those products and reports them. The DB CHECK constraint is a safety net. |
| Concurrency | Optimistic locking: `version` column, `ETag`/`If-Match`, `409` → conflict dialog |
| Bulk change | Async job stored in Postgres. The selection is snapshotted when submitted. A worker processes it in chunks. The UI polls for progress and shows a final report. No broker. |
| Catalog admin | Categories and attributes are seeded only, and the tree is read-only. The only write to catalog structure is adding a dictionary value inline. |
| Seeding | Runs on app startup when the DB is empty, using the Postgres `COPY` API. Deterministic random seed. Sizes are configurable, with a small profile for tests. |
| Tests | JUnit 5, Testcontainers (real Postgres), Vitest + React Testing Library, optional Playwright smoke test |
| Run | `docker compose up --build` starts Postgres, the backend and the frontend (nginx serving static files and proxying `/api`) |

## Domain model and schema (Flyway `V1__init.sql`)

> **Where the implementation differs** (phase 1, step 1). The source of truth is `backend/src/main/resources/db/migration/V1__catalog_schema.sql`.
> - **`category` has no `depth` or `path` columns.** `CategoryTree` computes both in memory and nothing in SQL needs them; subtree filtering uses `category_id = ANY(:ids)`. Sibling names are unique, roots included, via `UNIQUE NULLS NOT DISTINCT`.
> - **The bulk tables (`bulk_job`, `bulk_job_item`) come in their own migration in phase 4.** V1 holds only the catalog and product tables.
> - **`product_attribute_value` has a composite foreign key** `(dictionary_entry_id, attribute_id) → dictionary_entry(id, attribute_id)`, so the DB rejects a dictionary entry stored under the wrong attribute. Its `UNIQUE(product_id, attribute_id, position)` also serves lookups by product, so there's no separate `(product_id)` index.
> - **`product.name` uses the `pl-x-icu` collation**, so sorting by name follows Polish alphabetical order.
> - **The `(status)` index is deferred to phase 2.** Indexes are added there based on `EXPLAIN ANALYZE`.
> - **IDs for `product` and `product_attribute_value` come from sequences with `INCREMENT BY 50`**, matching Hibernate's pooled `allocationSize`, which allows JDBC batch inserts. Raw SQL inserts (seeder, bulk jobs) can mix safely with Hibernate. The other tables use identity columns.
> - **JPA maps only the product aggregate (`Product`, `ProductAttributeValue`).** Categories, attributes and dictionaries are read with `JdbcClient`, and the product refers to its category by id.
> - **Tests:** `./mvnw test` runs the unit tests; `./mvnw verify` also runs the `*IT` classes against Testcontainers, sharing one context and one Postgres container.

### `category`

Columns:

- `id`
- `parent_id` (FK, nullable)
- `name`
- `depth`
- `path` (materialized id path, e.g. `/1/5/23/`)

Categories are read-only at runtime, so the whole tree (about 500 rows) is cached in memory as `CategoryTree`. The cache provides:

- the full name path ("Książki > Literatura > Kryminał"),
- the subtree id set,
- the effective attributes per category (own attributes plus inherited ones).

### `attribute`

Columns:

- `id`
- `code` (unique)
- `name` (Polish)
- `type` (`TEXT | NUMBER | BOOLEAN | DICTIONARY`)
- `multi_valued`

### `category_attribute`

Columns:

- `category_id`
- `attribute_id`
- `required`

Primary key: (`category_id`, `attribute_id`).

This link table lets an attribute (e.g. `color`) be reused across separate branches. `required` lives on the link because the brief says the category "defines" attributes. The seeder validates that an attribute is never linked twice on the same root-to-leaf path. *README: explain this choice versus putting `attribute.category_id` directly on the attribute.*

### `dictionary_entry`

Columns:

- `id`
- `attribute_id`
- `value`
- `normalized_value` (generated column: `lower(regexp_replace(trim(value), '\s+', ' ', 'g'))`)

Indexes:

- `UNIQUE(attribute_id, normalized_value)`: duplicates are impossible even under concurrent inserts
- GIN trigram index on `normalized_value`, for autocomplete

### `product`

Columns:

- `id`
- `ean` (`char(13)`, unique, EAN-13 checksum validated in the app)
- `name`
- `category_id`
- `status` (`DRAFT | ACTIVE`)
- `version`
- `created_at`
- `updated_at`
- `required_total` (denormalized)
- `required_filled` (denormalized)

Constraint: `CHECK (status <> 'ACTIVE' OR required_filled = required_total)`.

Indexes:

- GIN trigram on `name`
- `(updated_at, id)`
- `(name, id)`
- `(category_id)`
- `(status)`

### `product_attribute_value`

Columns:

- `id`
- `product_id`
- `attribute_id`
- `position`
- `value_text`
- `value_number numeric`
- `value_bool`
- `dictionary_entry_id` (FK)

Exactly one value column is non-null, enforced by a CHECK.

Indexes:

- `(product_id)`
- `(dictionary_entry_id, product_id)`: supports the "all products from publisher X" filter

### `bulk_job`

Columns:

- `id`
- `status` (`QUEUED | RUNNING | DONE | FAILED`)
- `attribute_id`
- `operation` (`SET | CLEAR`)
- `payload jsonb` (the values)
- `selection_description jsonb` (filters or ids, used for display)
- `total`
- `processed`
- `updated`
- `skipped`
- `failed`
- `created_at`
- `started_at`
- `finished_at`
- `heartbeat_at`

### `bulk_job_item`

Columns:

- `job_id`
- `product_id`
- `status` (`PENDING | UPDATED | UNCHANGED | SKIPPED | FAILED`)
- `reason_code`

### Why denormalize completeness

The list shows "7/9" for 50 rows per page. Computing it on the fly would mean joining the EAV table against the category's effective required set for every row. Instead, the counters are recomputed in the same transaction on every product write (form or bulk). The CHECK constraint makes the ACTIVE invariant impossible to break even if there is a bug in the app. The required set can't change at runtime because categories are read-only, so the counters can't go stale. *README: note this caveat for when a category admin is added.*

### Required semantics

- A **DRAFT** may be saved with required fields empty. The form marks them "wymagane do publikacji", and that is what drives the 7/9 completeness.
- **ACTIVE** requires everything.
- Type and format validation always applies: number format, a dictionary entry must belong to its attribute, a single-valued attribute can't hold multiple values, the EAN checksum, and so on.

## Backend design (`backend/`, package by feature)

```
pl.<pkg>.catalog
  category/    CategoryTree (cache), CategoryController
  attribute/   Attribute, AttributeController, effective-attribute resolution
  dictionary/  DictionaryService (search, add-with-dedupe), controller
  product/     Product (JPA aggregate), ProductService, ProductValidator,
               CompletenessCalculator, ProductQueryRepository (JdbcClient, dynamic SQL),
               ProductController
  bulk/        BulkJobService (submit + snapshot), BulkJobWorker (@Scheduled,
               SKIP LOCKED), BulkChunkProcessor, BulkJobController
  seed/        DataSeeder (ApplicationRunner, COPY via PgConnection.getCopyAPI), distributions
  common/      ProblemDetail error handling (RFC 7807 + field errors), ETag utils
```

### API (all under `/api`)

**Catalog**

- `GET /categories/tree`
- `GET /categories/{id}/attributes`: the effective attributes, each with `required`, `inheritedFrom`, and type metadata
- `GET /attributes?type=DICTIONARY`: used by the attribute pickers for filtering and bulk change
- `GET /attributes/{id}/dictionary-entries?q=&limit=20`: trigram/prefix search, so a 50k-entry dictionary is never sent to the client
- `POST /attributes/{id}/dictionary-entries {value}`:
  - `201` when a new entry is created,
  - `200` with the existing entry when the normalized value is already there (idempotent, which is good UX),
  - a race on the unique index is caught and resolved the same way.

**Products**

- `GET /products?q=&categoryId=&status=&attrId=&entryId=&sort=updatedAt,desc&page=0&size=50`
  - Returns `{items, page, size, total}`.
  - **Search:** if `q` is 8–13 digits, match the EAN by exact match or prefix. Otherwise run `name ILIKE %q%`, served by the trigram index.
  - **Category filter:** `category_id = ANY(:subtreeIds)`, with the subtree ids taken from `CategoryTree`.
  - **Dictionary filter:** `EXISTS (SELECT 1 FROM product_attribute_value WHERE dictionary_entry_id = :entryId AND product_id = p.id)`.
  - **Pagination:** offset, with sort keys of name or `updated_at` plus `id` as a tie-breaker. Offset was chosen because the brief wants page navigation and shareable links. *README: mention keyset pagination and an estimated count as next steps.*
  - The category path in each row comes from the cache, not from SQL.
- `GET /products/{id}` returns the product with an `ETag` header holding the version.
- `POST /products`
- `PUT /products/{id}`
  - Requires `If-Match`. Returns `409` with the current server state if the version is stale.
  - The PUT is a full replace: name, ean, categoryId, status, and `attributes: [{attributeId, values: [...]}]`.
  - When the category changes, values of attributes the new category doesn't define are deleted.
  - Completeness is recomputed, and setting ACTIVE when incomplete returns `422` with field errors.

**Bulk jobs**

- `POST /bulk-jobs`
  - Body: `{selection: {type: IDS, ids} | {type: FILTER, filter}, attributeId, operation: SET|CLEAR, values}`
  - The selection is resolved to `bulk_job_item` rows with a single `INSERT … SELECT`, which snapshots it so later edits don't move the set.
  - Returns `202` with the job id.
- `GET /bulk-jobs/{id}`: progress and counts.
- `GET /bulk-jobs/{id}/items?status=SKIPPED&page=`: the report details.
- `GET /bulk-jobs?limit=10`: recent jobs.

### Bulk worker

1. Every second, a `@Scheduled` poll picks a job with `FOR UPDATE SKIP LOCKED` (safe with multiple app instances).
2. The job is processed in chunks of about 1,000 items, **each chunk in its own transaction**:
   1. Lock the chunk's products with `SELECT … FOR UPDATE`.
   2. Load their values.
   3. Classify each product:
      - attribute not defined for the product's category → `SKIPPED/NOT_APPLICABLE`,
      - `CLEAR` on a required attribute of an ACTIVE product → `SKIPPED/WOULD_BREAK_ACTIVE`,
      - value already equal → `UNCHANGED`,
      - otherwise apply it and mark `UPDATED`.
   4. For updated products: recompute completeness, bump `version` and set `updated_at`.
3. Counters and the heartbeat are updated per chunk.
4. On startup, `RUNNING` jobs with a stale heartbeat are resumed from their `PENDING` items. Operations are idempotent, so this is safe.

Because bulk bumps `version`, anyone with that product's form open gets the conflict dialog on save. Form editing and bulk change use the same concurrency mechanism.

## Frontend design (`frontend/`)

**Routes.** Paths are in English and labels are in Polish.

- `/products`: list
- `/products/new`
- `/products/$id`
- `/jobs/$id`: bulk job report

**List state lives in the URL.** TanStack Router `validateSearch` (zod schema) holds `q, category, status, attr, entry, sort, page, size`. This alone covers both "survives refresh" and "send a link to a colleague". Search input is debounced. TanStack Query uses `keepPreviousData` so paging doesn't flicker.

**List screen.** Built with a Mantine table and contains:

- a category tree-select (searchable),
- a status segmented control,
- a "filter by dictionary attribute" pair: attribute select, then an async entry autocomplete,
- sortable column headers,
- pagination,
- a completeness badge (green when complete),
- a `pl-PL` date column.

**Selection.**

- Row checkboxes, plus "select page".
- A banner: "Zaznaczono 50 na tej stronie. **Zaznacz wszystkie 48 213 pasujące do filtrów**".
- The selection mode is either `IDS` or `FILTER` (a snapshot of the current search params).

**Bulk modal.**

- Pick an attribute. If a category filter is set, that category's attributes are listed first.
- Pick the operation: SET or CLEAR.
- Enter the value, using the same field components as the product form.
- Confirm, which shows the count.
- Submitting navigates to `/jobs/$id`.

**Job page.** Shows a progress bar (polling every second while running) and a final summary (updated, unchanged, skipped broken down by reason, failed). There is a paginated table of skipped products with links to them. Recent jobs are also reachable from the list header.

**Product form.**

- Rendered dynamically from `GET /categories/{id}/attributes`.
- Field component by type:

  | Type | Single-valued | Multi-valued |
  |---|---|---|
  | TEXT | `TextInput` | `TagsInput` |
  | NUMBER | `NumberInput` | repeatable |
  | BOOLEAN | `Switch`/`Checkbox` | n/a |
  | DICTIONARY | async `Select` | `MultiSelect` |

- Dictionary fields use server search and offer "+ Dodaj „xyz”" when there is no match. That option POSTs the value and selects it inline.
- Inherited attributes are grouped by the category they come from.
- **Completeness indicator:** the publish switch is disabled, with the missing fields listed in a tooltip, until the product is complete.
- **Category change:** a confirm dialog lists the values that will be dropped.
- **Validation:** client-side (Mantine `useForm` + zod) to give fast feedback. The server is the source of truth, and its `422` field errors are mapped back onto the fields.
- **409 conflict:** a modal says "Produkt został zmieniony przez inną osobę" and offers:
  - reload (discard my changes),
  - view the differences (a field-level diff of my values against the server's),
  - overwrite. This re-applies my values onto the new version, a deliberate user action.

**Polish UI.**

- All strings live in `src/i18n/pl.ts`, a plain typed object with no i18n library. *README: say why, and that react-i18next would be the next step if more languages are needed.*
- Mantine `DatesProvider` with `dayjs/locale/pl`.
- `Intl` formatting.

## Data generator

The `DataSeeder` runs when `product` is empty and `catalog.seed.enabled=true`. Sizes come from `catalog.seed.*` properties. Values come from a deterministic `Random(seed)`. Data is streamed as CSV into `COPY`.

**Category tree.**

- About 8 roots, with branching that decreases with depth, up to 6 levels and about 500 nodes.
- Names come from Polish word lists, e.g. "Książki > Literatura > Kryminał > …".

**Attributes.**

- 300 in total. Type mix: about 40% text, 20% number, 10% boolean, 30% dictionary. About 15% are multi-valued.
- Assignment: a few common attributes at the roots, more specific ones deeper. The effective set per leaf is about 15–30, with about 30–40% of them required.

**Dictionaries.**

- One large dictionary of about 50k entries (`wydawnictwo`/publisher).
- Medium ones, e.g. brand with 2k entries.
- Many small ones: colors, sizes, about 5–50 entries each.

**Products.**

- 200k products, mostly in leaf categories. Category popularity is Zipf-like, and so is dictionary value usage, so a few publishers dominate. This makes the filter performance test realistic.
- About 65% ACTIVE (all required values filled) and 35% DRAFT (partially filled). On average about 20 values per product.
- Multi-valued attributes get 1–3 values.
- EANs are valid EAN-13 with Polish prefixes `590…`.
- `updated_at` is spread over the past two years.

**After loading.** Completeness counters are computed during generation, using `CategoryTree`, rather than with an SQL pass afterwards. After loading, the seeder aligns the sequences and runs `ANALYZE`. Target time: under about a minute. The seeder logs timings, which go into the README.

> **Implemented (phase 1, steps 2–3).**
> - **Timing.** The first full-size seed took **141 s**, of which writing the 4.18M values took 123 s: every row triggered three foreign-key checks and updated two indexes.
> - **Fix:** `BulkLoadIndexes` reads the secondary index, unique and foreign-key definitions of `product` and `product_attribute_value` from the Postgres catalog, drops them, runs the `COPY`, then recreates them in the same transaction.
>   - The index builds get `maintenance_work_mem = 256MB`.
>   - Primary keys and CHECK constraints stay in place.
>   - A test checks that the definitions after seeding are identical to those before.
> - **Result:** **37 s** in total (structure 4 s, products 5 s, values 14 s, indexes and constraints 14 s, `ANALYZE` 1 s), about 3.8× faster.
> - **Profile** (`scripts/data-profile.sql`):
>   - **Volumes:** 200,000 products, 500 categories, 300 attributes, 54,198 dictionary entries (the largest has 50,000), 4,180,759 values.
>   - **Categories per depth 1–6:** 8 / 54 / 128 / 170 / 119 / 21.
>   - **Attribute types:** text 125, number 60, yes/no 27, dictionary 88; 38 are multi-valued.
>   - **Values per product:** 20.9 on average; min 3, 10th percentile 15, median 21, 90th percentile 26, max 38.
>   - **Status:** 64.8% ACTIVE, all complete (8.4 of 8.4 required); DRAFT products average 5.0 of 8.4.
>   - **Categories:** the biggest has 35,120 products and the median 144; no category is empty, and 96.8% of products are in leaf categories.
>   - **Publishers:** 10,170 are used. The top one has 5,121 products and the median 1, a long tail.
>   - **Sizes:** `product_attribute_value` is 269 MB of data plus 292 MB of indexes; `product` is 25 MB plus 40 MB.

## Local environment and prerequisites

**What the dev machine has** (checked 2026-11-28):

- macOS 12.7.6 (Monterey) on Intel x86_64 (Haswell i7), 16 GB RAM, about 30 GB free disk
- Java 21
- Node 22 LTS, switched from 20.18 with `sudo n install 22`. Vite 8 needs Node 20.19 or later and Vitest 5 needs 22.12 or later. Node 24 and later don't support macOS 12. `frontend/.nvmrc` and `engines` pin 22.
- Homebrew

npm 10, which ships with Node 22, crashes while building a fresh dependency tree (an arborist `edgesOut` bug with optional peer dependencies). To add or upgrade dependencies, run `npx npm@11 install …`. `npm ci` from the lockfile works fine with npm 10, which covers Docker and reviewers.

Maven isn't needed: the project uses the Maven wrapper (`./mvnw`).

**Docker: Docker Desktop 4.41.2** (decided 2026-11-28). It's needed for `docker compose up` (the deliverable) and for the Testcontainers integration tests.

- **Why this version:** the official release notes say 4.42.0 (2025-06-04) raised the minimum to macOS Ventura 13.3. That makes 4.41.2 (2025-05-06, build 191736) the last release for Monterey; its update feed (appcast) lists `minimumSystemVersion 12.0.0`.
- **Installer:** `https://desktop.docker.com/mac/main/amd64/191736/Docker.dmg` (Intel, about 625 MB). Check the code signature (`codesign`/`spctl`) before installing.
- **Settings:** give it 4 CPUs, 6 GB RAM and a 40 GB disk. Turn off automatic updates, because newer versions won't run on macOS 12.
- **Settings → Advanced:** CLI tools set to *System*, and *Allow the default Docker socket* turned on. Without these there's no `docker` command on the PATH and no `/var/run/docker.sock`.
- **Testcontainers** finds Docker Desktop's socket without any extra configuration.
- **Installed and verified 2026-11-28:** Engine 28.1.1, Compose v2.35.1, 4 CPUs and 6 GB RAM. `hello-world` runs, and `postgres:17` (17.12) runs with `pg_trgm` 1.6.
- **Rejected alternatives:**
  - *Colima via Homebrew:* there are no prebuilt binaries for Intel/Monterey, so QEMU, Lima, Colima and Docker would all have to build from source.
  - *Native Postgres without Docker:* leaves `docker compose` and Testcontainers untested locally.

**Done when:**

- `docker run --rm hello-world` works.
- `docker compose version` prints v2.
- A one-off `docker run --rm -e POSTGRES_PASSWORD=x postgres:17` starts.

**When:** before the `docker-compose.yml` step of phase 0.

## Repository layout

```
/README.md            final write-up (EN)
/docs/PLAN.md         this plan
/docs/AI_NOTES.md     running log of AI usage (where it helped / needed fixing) → feeds README section
/docker-compose.yml   postgres + backend + frontend(nginx)
/backend              Maven, Spring Boot, Dockerfile (multi-stage)
/frontend             Vite, Dockerfile (build → nginx with /api proxy), vite dev proxy
```

## Implementation phases (each one is a group of meaningful commits; don't squash)

0. **Skeleton** ✅ (done 2026-11-28)
   - `git init`, `.gitignore`, `docs/PLAN.md`.
   - Maven Spring Boot app with a health endpoint.
   - Vite React TypeScript app with Mantine and the router.
   - Install Docker (see "Local environment and prerequisites").
   - `docker-compose.yml` running end to end.
1. **Schema and seeder** ✅ (done 2026-11-28)
   - Flyway V1, the JPA entities, `CategoryTree`.
   - `DataSeeder` with COPY.
   - Check the volumes and timing.
2. **Read side** ✅ (done 2026-11-28)
   - Category and attribute endpoints, dictionary search. ✅
     - Also `GET /api/dictionary-entries/{id}`, for showing the label of a filter restored from the URL.
     - Errors are RFC 7807 problem details with a `code` property (`NOT_FOUND`, `NOT_A_DICTIONARY_ATTRIBUTE`) for Polish messages in the UI.
     - Search ranking: starts with the query → a word starts with it → contains it. `%` and `_` are escaped, so they don't act as wildcards. Responses return `hasMore` (fetch `limit` + 1 rows).
     - Measured on the 50k publisher dictionary: empty query 0.1 ms (btree), 3+ characters 0.6 ms (trigram GIN), 1 character 23 ms (sequential scan; trigrams need 3+ characters). Acceptable, and the UI debounces typing.
     - Not done: accent-insensitive search ("lodz" → "Łódź"). It would need the `unaccent` extension in the normalized column; noted for the README.
   - The product list query with all filters, sort and paging. ✅
     - `GET /api/products?q=&categoryId=&status=&entryId=&sort=name,asc|name,desc|updatedAt,asc|updatedAt,desc&page=0&size=50` (size up to 100) returns `{items, page, size, total, totalPages}`.
     - `ProductFilter` → `ProductFilterSql` builds the WHERE clause with bind parameters only; the bulk change "all matching filters" (phase 4) will reuse it.
     - An unknown category gives 400 `UNKNOWN_CATEGORY`; a bad sort gives 400 `INVALID_SORT`.
     - Baseline on 200k products, measured end to end with `curl` after warm-up: most combinations take 10–45 ms. Outliers: a 2-character name search (`q=la`) takes 178 ms because trigrams need 3+ characters, and a deep page (`page=3000`) takes 152 ms because of the offset. Both go to the next step.
   - Check the plans with `EXPLAIN ANALYZE` and add or adjust indexes. ✅ (`scripts/explain-list.sql`)
     - **Page queries were already fast** (under 5 ms): sorting walks the `(updated_at, id)` / `(name, id)` indexes. Selective filters (small category, rare or medium publisher, trigram plus category) start from their own index and sort a few rows; the planner's statistics are good.
     - **No `(status)` index:** the planner walks the sort index and filters (0.5 ms). With 35/65% selectivity an index wouldn't help, so the deferred status index is dropped.
     - **Fix 1, `V2__ean_c_collation.sql`:** `ean` now uses `COLLATE "C"`, so the existing unique index also serves prefix `LIKE` (15 ms → 0.1 ms). Without `ANALYZE` right after the change, the reset statistics produced a bad plan (160 ms), so the migration runs it.
     - **Fix 2, deferred join for paging:** find the page's ids with an index-only scan, then fetch the 50 rows. Deep page 118 → 25 ms in the DB; API 152 → 39 ms.
     - **Count queries dominate:** 5–26 ms. A 2-character name search (`q=la`) needs a parallel sequential scan for the count (129 ms; trigrams need 3+ characters). Decision: the UI starts name search at 3+ characters, while the API still accepts shorter queries. Next steps for the README: a capped or estimated count ("10 000+"), and keyset pagination for very deep pages.
     - **API after the changes** (best of 3): 8–40 ms for every scenario except the 2-character search (128 ms).
   - Frontend list screen with URL state and filters. ✅
     - **URL handling:** the route's zod schema (`listSearch.ts`) types every value and falls back to a default for anything invalid, so a broken link still loads. `stripSearchParams` leaves defaults out of the URL. The router uses flat `URLSearchParams` parsing instead of its default JSON parsing, which would turn `?q=0012…` into a number and wrap strings in quotes.
     - **Search box:** debounced (300 ms). Only 3+ characters or an EAN (8–13 digits) reach the URL; shorter input shows a hint. Changes coming from the URL, such as the back button or "clear filters", update the field without overwriting what the user is typing.
     - **Filters:**
       - category: a searchable `Select` showing full paths
       - status: a `SegmentedControl`
       - dictionary filter: an attribute `Select`, then server-side autocomplete; the selected value's label is fetched by id when restored from a link, and its attribute is inferred when the link has only `entry`
       - any filter change resets to page 1
     - **Table and paging:** sortable column headers (`aria-sort`), a completeness badge, `pl-PL` dates, a total with Polish plural forms (`Intl.PluralRules`), Mantine `Pagination` plus a page-size picker, and `keepPreviousData` so the old rows stay dimmed while the next page loads. Also: an empty state, a "page out of range" state with a link to page 1, and an error with retry.
     - **Tests:** schema parsing and fallbacks, API parameter mapping, sort toggling, plural forms, and a list page test with a URL-routing `fetch` mock (URL → request, URL → restored controls, sorting, filter → page 1, debounced search).
3. **Write side** ✅ (done 2026-11-29)
   - Product create and edit: validation, completeness, ACTIVE rule, category change, ETag/409. ✅
     - **Endpoints:** `GET /api/products/{id}` (body plus `ETag: "<version>"`), `POST /api/products` (201, `Location`, ETag), `PUT /api/products/{id}` (full replace, `If-Match` required).
     - **Value format:** each attribute is `{attributeId, values: [...]}`, where values are strings, numbers, booleans or dictionary entry ids depending on the type. The response uses the same shape, so the form can send it back unchanged, plus `dictionaryEntries` with the labels it needs.
     - **Errors** (all RFC 7807 with a `code`):
       - 422 `VALIDATION_FAILED` returns every error at once as `errors: [{field, code, message}]`, where `field` is `name`, `ean`, `categoryId`, `status` or `attributes.<id>`.
       - 409 `VERSION_CONFLICT` carries the current product in `current`.
       - 428 `IF_MATCH_REQUIRED` when the header is missing.
     - **Validation** (`ProductValidator`: pure, unit-tested):
       - EAN-13 checksum and uniqueness. The pre-check is backed by the unique index, which catches a concurrent duplicate and also returns `EAN_TAKEN`.
       - Values must have the attribute's type. Single-valued attributes take one value, duplicates are rejected, and numbers must fit `numeric(19,4)`. A dictionary entry must belong to the attribute. Blank text counts as "no value".
       - Only attributes the category defines (own or inherited) are accepted.
       - ACTIVE requires every required attribute. The error is reported on `status` and on each missing attribute.
     - **Completeness** is recomputed on every save, in the same transaction.
     - **Category change:** values the new category doesn't define are removed, because PUT is a full replace. Sending an attribute of the old category is a 422 (`NOT_IN_CATEGORY`) instead of being dropped silently, so the form, which shows the warning, decides what goes. An ACTIVE product moved to a category where it would be incomplete gets a 422.
     - **Concurrency:** the version is checked after loading (409 with the current state). If a save commits between that check and our `UPDATE … WHERE version = ?`, Hibernate's optimistic lock catches it and returns the same 409. Tested with 8 concurrent PUTs on the same version: exactly one wins.
     - **Known simplification:** a save that changes nothing still bumps the version.
     - **Timing on 200k products** (warm, via `curl`): GET 18–34 ms, PUT 34–48 ms.
   - Inline dictionary add with dedupe. ✅
     - **Endpoint:** `POST /api/attributes/{id}/dictionary-entries {value}`. It stores the cleaned value (trimmed, inner whitespace collapsed) and returns 201 with `Location` for a new entry, or 200 with the existing entry when the value differs only in case or spacing ("Znak" vs " ZNAK "). The form selects the returned entry either way.
     - **Errors:** 422 `REQUIRED` or `TOO_LONG` on `value`; 400 `NOT_A_DICTIONARY_ATTRIBUTE`; 404 for an unknown attribute.
     - **No check-then-insert:**
       - `INSERT … ON CONFLICT ON CONSTRAINT uq_dictionary_entry_value DO NOTHING RETURNING` relies on the unique index over the normalized value. A concurrent insert of the same value makes Postgres wait and then skip, so no exception handling is needed.
       - The existing entry is then looked up using the same SQL expression as the generated column, so Java and Postgres can't disagree about equality.
       - Tested with 8 parallel requests sending variants of one value: one 201, seven 200s, one row, the same id.
     - **Timing on the 50k publisher dictionary:** 201 in 50 ms, 200 in 8–11 ms.
   - Frontend dynamic form and conflict dialog. ✅
     - **Routes:** `/products/new` and `/products/$productId`. The id is parsed as a number, and an invalid id goes to the not-found page. The list links product names to the edit page and has a "Dodaj produkt" button. "Wróć do listy" uses history back when possible, so the list keeps its filters.
     - **Logic in `formModel.ts`:** pure and unit-tested. It covers form state, completeness, client validation, request building, mapping server errors, the category-change helpers and the conflict diff. The components only render and wire things up. No form library was added.
     - **Fields by type** (`AttributeField`):
       - TEXT: `TextInput`, or `TagsInput` when multi-valued
       - NUMBER: a text field accepting the Polish decimal comma, or `TagsInput` when multi-valued (both split on Enter only, so "12,5" stays one value)
       - BOOLEAN: "— / Tak / Nie", because for a required attribute "Nie" is a value and an empty field is not
       - DICTIONARY: `Select`, or `MultiSelect` when multi-valued, with server search
     - **Grouping:** attributes are grouped by the category that defines them ("Z kategorii: Książki", then "Atrybuty tej kategorii"), and required ones are marked "* wymagane do publikacji".
     - **Inline dictionary add:** when no entry matches the typed text exactly (same normalization as the server), the list offers "+ Dodaj „…”". This POSTs the value and selects the returned entry. If the value already existed, the message says so and the existing entry is selected. Searches of that dictionary are then invalidated.
     - **Completeness and status:**
       - a live "Kompletność 2/3" badge and a "Brakuje: …" list
       - "Aktywny" is disabled while incomplete
       - if an ACTIVE product becomes incomplete, saving marks the missing fields
     - **Category change:** the new category's attributes are fetched first. If any filled values would be lost, a dialog lists them with their values. On confirm, the shared attributes keep their values.
     - **Saving:** client checks first, then POST or PUT with `If-Match`. A 422 puts the server's messages on the matching fields. A successful create redirects to the edit page with a one-off message in history state.
     - **409:** a dialog lists the fields that differ between "Twoja wersja" and "Aktualna wersja". The user can reload the current version, which discards their edits, or overwrite, which re-sends their version against the new version number, so a third concurrent save would be caught again.
     - **Tests:**
       - unit tests for the form logic
       - page tests with a mocked API that sees methods and bodies: inputs per type, save with `If-Match`, 422 mapping, conflict overwrite and reload, the category-change dialog, the inline dictionary add, and the create → redirect flow
       - totals: 46 frontend tests; typecheck and lint clean
     - **For phase 5:** the bundle is 723 kB (222 kB gzipped). Vite warns above 500 kB; lazy-loading the product routes would split it. There is also no unsaved-changes guard when leaving the form.
4. **Bulk change** ✅ (done 2026-11-29)
   - Job tables, submit with snapshot, worker, report endpoints. ✅
     - **`V3__bulk_jobs.sql`:** `bulk_job` stores the operation, the values as JSON, a selection description, counters and a heartbeat, with a CHECK that the counters add up. `bulk_job_item` holds one row per product, `PENDING` until it gets a result and a reason. Item rows have **no foreign keys**: they fire once per row and made snapshotting 200k products take 5.9 s instead of 0.9 s. Integrity holds without them, because items are inserted in the job's transaction and selected from `product` in the same statement, and nothing is deleted. The report uses a partial index over SKIPPED/FAILED only.
     - **API:**
       - `POST /api/bulk-jobs {selection: {type: IDS, ids} | {type: FILTER, filter: {q, categoryId, status, entryId}}, attributeId, operation: SET|CLEAR, values}` returns 202 with `Location`.
       - `GET /api/bulk-jobs/{id}` returns progress, counters, skipped/failed counts by reason, and the values with dictionary labels.
       - `GET /api/bulk-jobs/{id}/items?status=SKIPPED&page=` returns the report rows.
       - `GET /api/bulk-jobs?limit=10` lists recent jobs.
     - **Submit:**
       - The values are validated with the product form's rules (`ProductValidator.parseAttributeValues`, now shared).
       - The selection is snapshotted with one `INSERT … SELECT` that uses the list's `ProductFilterSql`, so "all matching products" means exactly what the list shows.
       - Everything happens in one transaction, so the worker sees the job only once it is complete.
       - An empty selection returns 422 and creates no job. At most 10,000 ticked ids are accepted; beyond that the UI uses the filter.
     - **Worker** (`@Scheduled` poll every 1 s, configurable through `catalog.bulk.*`):
       - It claims a job with `UPDATE … WHERE id = (SELECT … FOR UPDATE SKIP LOCKED)`, which is safe with several instances, and takes over RUNNING jobs whose heartbeat is older than 60 s.
       - Chunks of 500 products are read along the primary key, starting where the previous chunk ended.
       - Each chunk is one transaction: lock the items (`SKIP LOCKED`), lock the products in id order, apply the change through the `Product` aggregate (completeness recomputed, version bumped, so an open form gets a 409), then record item results and counters together. Progress and results never disagree.
       - Products whose category lacks the attribute are classified from the locked row alone, without loading their values.
       - Results:
         - UNCHANGED writes nothing and doesn't bump the version
         - CLEAR on a required attribute of an ACTIVE product is SKIPPED with `WOULD_BREAK_ACTIVE`
         - the status is never changed, so a SET may complete a draft but doesn't publish it
       - If a chunk fails, its products are retried one by one, and a product that still fails is reported as FAILED/ERROR. Interrupted jobs resume from their PENDING items.
     - **Supporting change:** `AttributeValue.Number` is kept canonical (`12.5000` equals `12.5`), so "unchanged" detection works for numbers.
     - **Measured on 200k products (Docker):**
       - submit (snapshot) 170–370 ms
       - SET on all 39,282 books in about 34 s, roughly 1,150 products per second
       - CLEAR on the same set in 20 s (25,375 skipped as `WOULD_BREAK_ACTIVE`; no ACTIVE product left incomplete)
       - 54,697 non-applicable products in 4.8 s (20 s before the category shortcut)
       - report endpoints 16–85 ms
     - **Tests (`BulkJobIT`):** SET over a filter (updated, unchanged and skipped, the report, versions), CLEAR skipping active products, snapshot isolation, resuming a stale job while leaving a live one alone, one bad product failing alone while the rest of its chunk is applied, and validation without leftovers.
   - Frontend selection, bulk modal, job page. ✅
     - **Selection** (`selection.ts`, pure and unit-tested):
       - Row checkboxes plus "select page" (with an indeterminate state). Ticked ids are kept across pages and sorting.
       - When the whole page is ticked, the banner offers "Zaznacz wszystkie pasujące do filtrów (N)", which switches to FILTER mode: the rows show ticked and locked, and the request sends the list's filters instead of ids.
       - A selection belongs to the filters it was made under, so changing a filter clears it.
       - More than 10,000 ticked ids disables the action, with a hint to use "all matching".
     - **Bulk modal:**
       - Attribute picker with the filtered category's attributes grouped first.
       - "Ustaw / Wyczyść".
       - The value field reuses the product form's `AttributeField`, so a dictionary value can be searched or added inline here too.
       - The skip rules are spelled out before submitting, and the submit button names the count ("Zmień w 48 213 produktach").
       - A 422 shows on the fields. Success navigates to the job page.
     - **Job page** (`/jobs/$jobId`):
       - Polls every second while QUEUED or RUNNING, then stops.
       - Shows the change ("Ustaw „Wydawnictwo” = Znak"), the selection (ticked count, or the filters with category path and dictionary label, plus a "Pokaż na liście" link back to that list view), and a progress bar with "500 z 1200 (41%)".
       - Counters: changed, unchanged, skipped, errors. Skip reasons are shown in Polish.
       - The report table switches between skipped, errors, changed and unchanged, with links to the products, and refreshes as progress moves.
     - **`/jobs`:** the 20 most recent jobs with progress and status, refreshing while one runs. It is linked from the header as "Zmiany zbiorcze".
     - **Tests:** 53 frontend tests in total; typecheck and lint are clean. They cover selection logic, ticked rows → modal → POST with ids → job page, "all matching" → POST with filters, the selection clearing on filter change, and the job page polling from RUNNING to DONE with the report.
5. **Hardening and docs** ✅ (done 2026-11-29)
   - Fill in missing tests, error handling, loading and empty states. ✅
     - **Backend, `ApiExceptionHandler`:** replaces Boot's problem-details handler. Every error is RFC 7807 with a `code`:
       - bad path or parameter values and `@Min`/`@Max` violations → `INVALID_PARAMETER`, naming the parameter (`page: must be greater than or equal to 0`)
       - malformed JSON or a wrong-typed field → `MALFORMED_REQUEST`, naming the field (`Invalid value for field 'status'`)
       - other framework errors → a code from their status (`NOT_FOUND`, `METHOD_NOT_ALLOWED`, `UNSUPPORTED_MEDIA_TYPE`)
       - unexpected exceptions → 500 `INTERNAL_ERROR` with a generic detail; the cause is logged, never sent
       - tests: `ApiErrorsIT` and `ApiExceptionHandlerTest`
     - **Frontend, error handling:**
       - The API client turns "no response" into `ApiError` with status 0 instead of a raw `TypeError`, and survives non-JSON error pages (nginx's 502 HTML) instead of throwing a `SyntaxError`. Cancelled requests stay cancellations.
       - `errorMessage()` gives one Polish message for any error ("Brak połączenia z serwerem…", "Błąd serwera — spróbuj ponownie za chwilę.", known codes), used by every page, dialog and the dictionary add.
       - **No retries on 4xx.** React Query's default (three retries with backoff) delayed "Produkt nie istnieje" by several seconds; server and network errors are still retried twice.
       - A root error screen ("Coś poszło nie tak", with reload and a link back) replaces a blank page when rendering throws; the header stays usable.
     - **Unsaved changes:** leaving the product form through a link or the back button with changes opens "Niezapisane zmiany" (stay or leave), and reload or tab close triggers the browser's prompt. "Changed" compares a normalized snapshot, so typing a value and deleting it again doesn't count; after saving or reloading there is no prompt.
     - **Loading:** the dictionary search shows a spinner while the server searches or a value is being added.
     - **Bundle:** the product form, job pages and bulk modal are lazy-loaded, so no chunk exceeds Vite's 500 kB warning and the warning wasn't silenced. Honest effect: the landing list still downloads about 218 kB gzipped (was 222 kB), because React, Mantine, the router and React Query dominate and the list needs them all. The other pages load on first visit (or on hover). Acceptable for an internal tool.
     - **Tests:** 68 frontend (was 53), 51 + 55 backend.
       - frontend: API client failure modes, error messages and retry policy, the form snapshot, invalid ids in URLs → not found, a missing product shown at once (a single request), the crash screen, the unsaved-changes guard (stay, leave, none after saving), and a lost connection on save
   - Make number fields recognizable. Seeded names like "Klasa 9" don't reveal the type, so users type text into a number field and only learn on save. Fix in `AttributeField`, driven by the attribute's type, not its name: ✅
     - a placeholder showing the format, e.g. "Liczba, np. 12,5"
     - a small "123" marker in the input's right section
     - filter keystrokes to digits, comma, minus and space
     - validate on blur, so the error appears right away instead of on save
     - **Done in `NumberField`**, used for single and multi-valued numbers in the product form and the bulk dialog:
       - placeholder "Liczba, np. 12,5" (multi: "… — Enter dodaje")
       - a dimmed "123" marker, and `inputMode="decimal"` for the numeric keyboard on touch devices
       - typing or pasting keeps only digits, comma, dot, minus and spaces; when something was dropped, the field says "To pole przyjmuje tylko liczby: cyfry, przecinek i minus"
       - on blur, a value that still doesn't parse ("1,2,3", "-") shows "Nieprawidłowa liczba"
       - multi-valued: a tag that isn't a number is refused with "„1,2,3” nie jest liczbą"
       - It stays a text input rather than `type="number"`, which handles the Polish "12,5" inconsistently across browsers.
       - 4 component tests; 72 frontend tests in total.
   - Write the README sections: architecture and alternatives, simplifications and what's next, AI usage. ✅

**If time runs short, cut in this order:** the diff view in the conflict dialog (keep reload/overwrite), Playwright, the recent-jobs list, the polish on grouping inherited attributes.

## Testing strategy

**Backend unit tests**

- `CompletenessCalculator`
- `ProductValidator`: types, multi-value, dictionary ownership, ACTIVE rule
- EAN checksum
- dictionary normalization
- `CategoryTree` effective attributes and subtree

**Backend integration tests** (Testcontainers Postgres, small seed profile)

- List filters: subtree, status, dictionary entry, name and EAN search, sorting, paging.
- A stale `If-Match` returns `409`.
- Category change drops values. An ACTIVE product moving into a category where it would be incomplete gets `422`.
- Adding a dictionary duplicate (different case or spacing) returns the existing entry. A concurrent double insert ends with exactly one row.
- Bulk job: SET updates all matching products. CLEAR of a required attribute skips ACTIVE products with `WOULD_BREAK_ACTIVE`. Non-applicable products are skipped. Counters add up.
- The DB CHECK constraint rejects an incomplete ACTIVE product written by raw SQL.

**Frontend** (Vitest + RTL)

- The URL search schema and its parsing defaults.
- Dynamic field rendering per attribute type.
- The conflict dialog flow, using mocked fetch.
- The inline "add dictionary value" flow.

**Optional:** one Playwright smoke test (list → filter → edit → save) running against compose.

## Verification (end to end)

1. `docker compose up --build` on a clean machine. The seeder finishes and the log shows the counts: 200k products, about 4M values, about 50k-entry dictionary.
2. Open `http://localhost:8080` (nginx). The list loads, and filters and sort change the URL. Refreshing or copying the URL into another browser shows the same view.
3. **Performance:** list queries with each filter combination should respond in under about 300 ms. Measure in the browser devtools and with `EXPLAIN ANALYZE` on the hot queries; record the numbers in the README.
4. Edit the same product in two tabs. The second save shows the conflict dialog.
5. Add a new publisher from the form, then try adding it again with different casing. No duplicate is created.
6. Filter down to about 40k products, choose "select all matching", and run SET on the publisher attribute. The progress bar moves and the report is shown. Then run CLEAR on a required attribute and confirm ACTIVE products are reported as skipped.
7. `./mvnw verify` (backend, needs Docker for Testcontainers) and `npm test` (frontend) both pass.

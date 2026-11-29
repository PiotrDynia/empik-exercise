# Product Catalog

A product catalog for an online shop's content team: products in a category tree with inherited attributes, a dynamic edit form, a filterable list, and bulk changes over tens of thousands of products.

- **Stack:** Java 21 + Spring Boot 4.1, React 19 + TypeScript, PostgreSQL 17.
- **Language:** the UI is in Polish; code and docs are in English.
- **Further reading:**
  - [docs/PLAN.md](docs/PLAN.md): the plan, with each step annotated with what was built and measured. Used mainly to keep track of changes and keep context for AI.
  - [docs/AI_NOTES.md](docs/AI_NOTES.md): a log of working with AI.

## Run it

Requirements: Docker with Compose v2.

```bash
docker compose up --build
```

Then open **http://localhost:8080**.

- **First start:** the backend generates the full data set into the empty database (200k products, ~4.2M attribute values; about 40 s). The frontend container waits until the backend reports ready.
- **Later starts** reuse the data.

| Service | URL |
|---|---|
| App (nginx: frontend + `/api` proxy) | http://localhost:8080 |
| Backend (direct) | http://localhost:8081/actuator/health |
| PostgreSQL | `localhost:5432`, database/user/password `catalog` |

If port 5432 is taken by a local Postgres: `POSTGRES_PORT=5433 docker compose up --build`. Stop with `docker compose down`; add `-v` to delete the database and get a fresh data set next time.

### Development

Requirements: Java 21, Node 22 (see `frontend/.nvmrc`). Maven isn't needed: the project uses the `./mvnw` wrapper.

```bash
docker compose up -d postgres                        # just the database
cd backend && ./mvnw spring-boot:run                 # http://localhost:8081
cd frontend && npm ci && npm run dev                 # http://localhost:5173, proxies /api to :8081
```

### Tests

```bash
cd backend && ./mvnw test        # unit tests (51)
cd backend && ./mvnw verify      # + integration tests (55) against real Postgres via Testcontainers; needs Docker
cd frontend && npm test          # 72 tests; also npm run lint, npm run typecheck
```

## What it does

| Brief | Where |
|---|---|
| **Product list:** search by name fragment or EAN, category including subcategories, status, dictionary value ("all products of publisher X"), sort by name or modification date, paging | `/products`. All state is in the URL (`/products?category=12&status=DRAFT&sort=name,asc&page=3`), so it survives a refresh and can be sent as a link. |
| **Create and edit:** a form built from the category's attributes, inline add of dictionary values without duplicates, validation, category change, concurrent editing | `/products/new`, `/products/{id}` |
| **Bulk change:** set or clear an attribute on ticked products or on everything matching the filters, with a report | Row checkboxes and "select all matching" on the list, then the job page `/jobs/{id}` and recent jobs at `/jobs` |
| **Data generator:** 200k products, ~500 categories up to 6 levels, ~300 attributes, a 50k dictionary, ~20 values per product | Runs on first start (`DataSeeder`); see [Data](#data) |
| **The ACTIVE rule:** an active product never lacks a required attribute (inherited ones included), whether changed in the form or in bulk | Enforced in one place for every write path, and by a database CHECK |

## Architecture

```
Browser ──► nginx (static SPA + /api proxy) ──► Spring Boot ──► PostgreSQL
                                                  │  REST controllers
                                                  │  product aggregate (JPA) for writes
                                                  │  plain SQL (JdbcClient) for the list, bulk and seeding
                                                  └─ bulk-job worker (@Scheduled, in the same app)
```

**Backend** (`backend/`) is organized by feature:

| Package | Contents |
|---|---|
| `category` | in-memory tree cache |
| `attribute` | attribute endpoints |
| `dictionary` | search and inline add |
| `product` | aggregate, validation, list query |
| `bulk` | jobs and worker |
| `seed` | data generator |
| `common` | errors and ETags |

Flyway owns the schema (`db/migration`); Hibernate only validates it.

**Frontend** (`frontend/`): Vite, React 19, TanStack Router (typed URL search params) and TanStack Query (server state), Mantine 9. There's no Redux: the server owns the data and the URL owns the list state. All UI text is in `src/i18n/pl.ts`.

## Key decisions and alternatives

### Data model

**Attribute values: EAV with typed columns, one row per value.**
- Each row of `product_attribute_value` holds exactly one of `value_text`, `value_number`, `value_bool` or `dictionary_entry_id` (a CHECK enforces it), plus a `position` for multi-valued attributes.
- What it buys:
  - Real types in the database.
  - Foreign keys to dictionary entries. A composite FK guarantees the entry belongs to the attribute.
  - An index for "all products of publisher X".
- Alternatives:
  - **JSONB per product:** simpler writes, but no FK to the dictionary, weaker typing, and the dictionary filter needs a GIN index over JSON paths.
  - **A column per attribute:** 300 mostly empty columns, and a schema change for every new attribute.
- The cost is ~4.2M rows, which is why the list never joins values except for the dictionary filter.

**Attributes are linked to categories through `category_attribute(category_id, attribute_id, required)`.**
- Putting `category_id` on the attribute itself would tie each attribute to one branch. The link table lets "Kolor" be reused in separate branches, and it puts "required" where the brief puts it: on the category that defines the attribute.
- The seeder checks that an attribute isn't linked twice on one root-to-leaf path.

**The category tree is cached in memory, with no `path`/`depth` columns.**
- 500 categories fit in a few dozen KB. `CategoryTree` answers everything from memory:
  - full paths ("Książki > Literatura > Kryminał")
  - subtree ids, for the category filter (`category_id = ANY(:ids)`)
  - effective attributes, own plus inherited
  - required counts
- Alternatives:
  - **A materialized path, `ltree`, or recursive CTEs:** each moves this logic into SQL on every request, for a tree that doesn't change at runtime.
  - **The catch:** with a category admin and several instances, the cache would need invalidation (see [What's next](#whats-next)).

**Completeness is stored on the product (`required_total`, `required_filled`), with a database CHECK `status <> 'ACTIVE' OR required_filled = required_total`.**
- The list shows "7/9" for 50 rows per page. Computing it on read means joining 4.2M values against each category's required set.
- The counters are recomputed in the same transaction as every write. The CHECK makes an incomplete active product impossible even if the application has a bug.
- They can't go stale today, because categories are read-only.

### The ACTIVE rule

- **One gate:** both the form and bulk change go through the same `Product` aggregate method, which refuses ACTIVE with missing required values. The DB CHECK is the safety net behind it.
- **Form:** saving ACTIVE while incomplete returns a 422 with an error on the status and on every missing attribute. In the UI, "Aktywny" is disabled while the product is incomplete.
- **Bulk change:** clearing a required attribute on an active product **skips that product and reports it** ("atrybut jest wymagany w aktywnym produkcie") instead of failing the whole job. Bulk change never changes a product's status, so setting a value may complete a draft but won't publish it.

### Category change: values the new category doesn't define are dropped

- **Asking first:** before the change, the form fetches the new category's attributes and lists in a dialog every filled value that would be lost. Values of attributes both categories share (typically inherited from a common ancestor) are kept.
- **On save:** PUT is a full replace, so anything not sent is removed. The server **rejects** values for attributes the new category doesn't define (`NOT_IN_CATEGORY`) instead of dropping them silently, so it is always the user, through the dialog, who decides what goes.
- **Moving an ACTIVE product** into a category where it would be incomplete is rejected; the user sets it to draft or fills in the new required fields.
- **Alternatives:**
  - **Keep the orphaned values hidden**, so moving back restores them. The stored values would then disagree with what the form shows, and hidden data leaks into the dictionary filter and bulk change.
  - **Block the change** while incompatible values exist. That's safe but annoying, since the user would have to clear the fields one by one.

### Concurrent editing: optimistic locking with ETag / If-Match

- **The mechanism:** `GET /api/products/{id}` returns `ETag: "<version>"`, and `PUT` requires `If-Match` (without it: 428).
  - A stale version gets a **409 with the current product in the body**.
  - If someone saves between our version check and our `UPDATE`, Hibernate's `UPDATE … WHERE version = ?` matches no row and returns the same 409. A test runs 8 concurrent saves of one version: exactly one wins.
- **In the UI:** a conflict dialog shows a field-by-field diff (my version vs the current one) and lets the user reload the current version or deliberately overwrite. The overwrite is sent against the new version, so a third save in between is caught again.
- **Bulk changes bump the version too**, so someone with a form open during a bulk change gets the same dialog.
- **Alternatives:**
  - **Pessimistic edit locks:** they need lock expiry and a "who's editing" UI, and they block people who only open the form to look.
  - **Last write wins:** silently loses work.
  - **An automatic field-level merge:** often right, but surprising when it's wrong. Showing the diff and letting the person decide is simpler and honest.

### Dictionaries: server-side search; uniqueness enforced by the database

- **Never sent whole:** a 50k-entry dictionary is never sent to the browser. Pickers search on the server (prefix, then word start, then contains), served by a trigram index: 0.6 ms for 3+ characters.
- **"No two identical values":** a generated column `normalized_value` (trimmed, inner whitespace collapsed, lower-cased) with `UNIQUE (attribute_id, normalized_value)`, so "Znak", " znak " and "ZNAK" are one value.
  - The inline add is `INSERT … ON CONFLICT DO NOTHING`. It returns **201** with the new entry or **200** with the existing one, and the form selects the result either way.
  - Concurrent adds of the same value are settled by Postgres: 8 parallel requests give one row. A check-then-insert in Java would have a race.

### Product list: one SQL builder, URL state, offset paging

- **One filter builder:** `ProductFilterSql` turns the filter into a WHERE clause with bind parameters only. The list query and the bulk "all matching the filters" selection both use it, so they can't disagree about what matches.
- **Search:** an EAN (8–13 digits) uses the unique index, as an exact match or, thanks to `COLLATE "C"`, a prefix. Name search uses `ILIKE '%…%'` with a trigram index; the UI requires 3+ characters, because trigrams can't serve shorter queries.
- **Paging:** offset paging with page numbers, because the brief wants page navigation and shareable links. A **deferred join** finds the page's ids with an index-only scan, then fetches only those 50 rows, which made deep pages 4× faster.
- **Alternatives:**
  - **Keyset pagination:** fast at any depth, but no "page 37 of 965".
  - **A search engine (Elasticsearch/OpenSearch):** a second data store to keep in sync. Postgres answers every filter combination in 8–40 ms at this volume.
- **URL state:** zod schemas in TanStack Router parse the URL into typed values, and anything invalid falls back to a default, so an old or hand-edited link never breaks. I replaced the router's default JSON search encoding with flat parameters, because it would turn an EAN like `0012…` into a number.

### Bulk change: an asynchronous job in Postgres

- **Submit** (`POST /api/bulk-jobs`, returns 202):
  - The values are validated with the form's own rules.
  - The selection is **snapshotted** with one `INSERT … SELECT` into `bulk_job_item`: ticked ids, or the list's WHERE clause, so tens of thousands of ids never pass through the app. Products edited or added afterwards don't change what the job touches.
- **Worker** (in the backend, polling every second):
  - It claims a job with `FOR UPDATE SKIP LOCKED`, so several instances can't take the same job.
  - It works in chunks of 500, **each in its own transaction**: lock the products, apply the change through the same aggregate as the form, and record each item's result and the job's counters together.
  - A job interrupted by a crash or restart resumes from its pending items. If one product fails, its chunk is retried product by product, so the failure is reported and the rest are applied.
- **Report:** progress (the UI polls), counters (updated / unchanged / skipped / failed), skip reasons, and the affected products with links.
- **Alternatives:**
  - **One synchronous `UPDATE`:** it would hold locks on 40k rows for the whole run, risk HTTP timeouts, and couldn't report per product.
  - **A message broker (RabbitMQ/Kafka) or Spring Batch:** more infrastructure for one job type. Postgres already gives transactions, locking and durable progress.
- **The trade-off I made on purpose:** applying changes through the JPA aggregate keeps every rule in one place, at about **1,150 products/s**. A set-based SQL path would be several times faster but would duplicate the completeness and ACTIVE rules.

### Data access: JPA for the aggregate, plain SQL for everything set-based

- **JPA where it shines:** the product with its values is an aggregate with a version, edited one at a time, which is exactly what JPA and `@Version` are good at.
- **Plain SQL elsewhere:** the list (dynamic filters, deferred join), the bulk snapshot and bookkeeping, and seeding (`COPY`) use `JdbcClient`, where the SQL is visible and tuned.
- **A Hibernate pitfall I designed around:** Hibernate flushes inserts before deletes, so "delete all values, insert new ones" would break `UNIQUE(product_id, attribute_id, position)`. Values are updated in place by position instead.

### Data generator: on first start, with COPY

- **When and how:** `DataSeeder` runs when the database is empty and streams the data into Postgres with the `COPY` protocol. It is deterministic (a fixed random seed, one generator per product), and the sizes are configurable (`catalog.seed.*`).
- **Speed:** the first version took 141 s. Dropping secondary indexes and foreign keys during `COPY` and recreating them afterwards brought it to **37 s**. The definitions are read from the Postgres catalog, and a test checks they come back identical.
- **Why not a migration:** a Flyway migration would make the data part of the schema history, and a separate script would be one more step for the reviewer.

### Frontend choices

- **TanStack Query** for server state: caching, background refresh, `keepPreviousData` so paging doesn't flicker, and polling for jobs. There's no global client state worth a Redux store.
- **TanStack Router** for typed, validated URL search params, which is where the list state lives.
- **No form library:** the form's rules live in one pure module (`formModel.ts`): state, completeness, validation, request building and the conflict diff. It is unit-tested apart from the components.
- **Polish text in a plain typed object** rather than react-i18next: there is one language. The object maps 1:1 onto i18next resources if a second one comes.
- **Number fields** filter keystrokes and validate on blur, with a format hint, because attribute names alone ("Klasa 9") don't say what type a field takes.
- **The category picker reads like the tree:** all ~500 categories in tree order, each shown by its own name indented by depth. Typing searches the full path, and matches show it ("kryminał" finds "Książki > Literatura > Kryminał"). The first version capped the list at 100 options, so most categories could only be found by typing. Alternatives I considered: a plain list of full paths (500 rows of "A > B > C > …" is hard to scan) and an expandable tree-select (the best fit, but Mantine has none, and building one with keyboard support and accessibility is half a day).

## Performance

Measured against the full data set on an Intel Mac (macOS 12, 16 GB RAM; Docker given 4 CPUs and 6 GB), warm, through the API (best of 3 for the list):

| Operation | Time |
|---|---|
| Product list, every filter/sort combination | 8–40 ms |
| — name search with only 2 characters (API allows it, UI doesn't) | 128 ms |
| Dictionary search in the 50k dictionary (3+ characters) | 0.6 ms in the DB |
| Product GET / PUT | 18–34 ms / 34–48 ms |
| Inline dictionary add (new / existing) | 50 ms / 8–11 ms |
| Bulk submit (snapshot of 39k products) | 170–370 ms |
| Bulk SET on 39,282 products | ~34 s (~1,150 products/s) |
| Bulk job over 54,697 products whose category lacks the attribute | 4.8 s |
| Data generation, full set | 37 s |

The query plans behind these numbers are in [scripts/explain-list.sql](scripts/explain-list.sql), and the data distribution in [scripts/data-profile.sql](scripts/data-profile.sql).

## Data

The generator produces the brief's volumes with skewed, long-tailed distributions rather than uniform ones:

- **Volumes:** 200,000 products, 500 categories (depth 1–6: 8 / 54 / 128 / 170 / 119 / 21), 300 attributes (125 text, 60 number, 27 yes/no, 88 dictionary; 38 multi-valued), 54,198 dictionary entries (the largest has 50,000), and 4.18M values (20.9 per product on average).
- **Category popularity follows a Zipf curve:** the biggest category has 35k products and the median one 144.
- **Publishers follow a Zipf curve too:** the top one has 5,121 products and most have one or two.
- **Status:** 65% of products are ACTIVE (all complete); drafts are partially filled.
- **Names are generated from Polish word lists** and mean nothing ("Wierny lampa Echo 660"), which the brief allows.

## Testing

| Area | What's tested |
|---|---|
| **Backend unit** (JUnit 5, 51) | category tree, EAN checksum, dictionary normalization, the product aggregate, the validator (types, multiplicity, dictionary ownership, the ACTIVE rule), the generators, ETags, the error handler |
| **Backend integration** (55, real Postgres 17 via Testcontainers) | list filters and sorting, write API (validation, completeness, category change, 409/428, 8 concurrent saves), inline dictionary add (incl. 8 concurrent adds), bulk jobs (SET/CLEAR, skips, snapshot isolation, resuming a stale job, a failing product in a chunk), schema constraints, the seeder restoring indexes identically, error responses |
| **Frontend** (Vitest + Testing Library, 76) | URL state parsing and fallbacks; the list against a mocked API; the form (inputs per type, save with If-Match, 422 mapping, both conflict choices, the category-change dialog, inline dictionary add, create flow, the unsaved-changes guard); number fields; the category picker (every option reachable, tree order, path search); bulk selection and the job page; API client failure modes |

Tests that commit (concurrency, bulk) empty the tables afterwards; the others roll back.

## Simplified or skipped

**Out of scope by the brief or by choice:**
- **No authentication or permissions** (as the brief says).
- **Categories, attributes and dictionaries can't be administered.** The tree is generated and read-only; the only write to catalog structure is adding a dictionary value. There's no renaming or deleting of dictionary values.
- **Products can't be deleted**, and there's no audit history.
- **No CI pipeline, metrics or tracing**, and no browser end-to-end test (Playwright was optional in my plan and was the first thing cut).

**Simplifications inside what's built:**
- **Exact counts on every list query.** With broad filters the count dominates the response time. Deep pages still use `OFFSET`.
- **Name search is case-insensitive but not accent-insensitive:** "lodz" doesn't find "Łódź".
- **EAN search matches the start of the code only:**
  - 13 digits: an exact match.
  - 8–12 digits: "starts with".
  - Fewer than 8 digits: treated as a name search, so it usually finds nothing.
  - Digits from the middle or end of a code: no match.

  A full scanned or pasted code, the main case, works. Searching by the last digits from a label doesn't, and since every generated EAN starts with `590`, a prefix search does little here.
- **A save that changes nothing still increments the version**, so it can cause someone else a needless conflict.
- **The category picker is an indented list, not an expandable tree.** With 500 categories you scroll or type; you can't collapse a branch. The bulk modal's attribute picker is a plain list of 300, not grouped by category.
- **Bulk change takes one attribute per job,** has no cancel button, and keeps finished jobs forever. Ticked rows are capped at 10,000; larger sets go through "all matching the filters".
- **The landing page downloads 218 kB of gzipped JavaScript.** Route-level code splitting moves the form and job pages out, but React, Mantine and the TanStack libraries are most of it and the list needs them. I judged that fine for an internal tool.

## What's next

In the order I'd do them:

1. **A Playwright smoke test against the compose stack** (list → filter → edit → save → bulk change), run in CI with the existing suites.
2. **A capped or estimated count** ("10 000+") for broad filters, and keyset pagination behind "next" for very deep pages.
3. **Better search:**
   - **Accent-insensitive names**, with `unaccent` in an immutable wrapper function and a trigram index on it.
   - **EAN "contains":** a query of 4–12 digits matches EAN contains OR name contains, since generated names have numbers in them. A full 13-digit code stays an exact match. A full scan of `ean` costs about 15 ms on 200k rows, so I'd measure the OR with `EXPLAIN ANALYZE` before adding a trigram index on `ean`.
4. **A category and attribute admin.** It needs cache invalidation across instances (e.g. Postgres `LISTEN/NOTIFY`) and, when the required set of a category changes, a background recompute of completeness for its products. That recompute could demote active products, which needs a product decision first.
5. **Product images.**
   - Files go to object storage (S3, or MinIO in compose), not into Postgres. The browser uploads directly with a presigned URL, so files never pass through the backend.
   - A `product_image(product_id, position, storage_key, alt_text)` table belongs to the product aggregate, with ordering and a main image. Thumbnails are generated asynchronously.
   - Open product question: whether an ACTIVE product needs at least one image. If so, it becomes part of the completeness rule, enforced the same way as required attributes.
6. **Faster bulk jobs:** a set-based SQL path for the simple cases (SET on a non-required attribute) that keeps the aggregate path for anything that touches required attributes. Also cancellation and retention for jobs.
7. **Skip the version bump on no-op saves**, and an audit log of who changed what.
8. **Better pickers for long lists:** an expandable category tree-select (a custom Mantine Combobox with keyboard navigation), and attributes in the bulk modal grouped into "this category's attributes" and "others" when a category filter is set.

## Working with AI

I built this with **Claude Code (Claude Opus 5.5)** in VS Code and kept a log of notable moments as I went, [docs/AI_NOTES.md](docs/AI_NOTES.md), one line each, marked as helped or corrected. This section summarizes it. I treat every line as mine and reviewed every step before committing it myself.

**How I worked with it**
- **Plan first, no code.** I gave it the brief and asked it to turn it into decision questions with trade-offs: storage model, concurrency, bulk processing, stack. I made the calls and overrode some of its suggestions (Java instead of Kotlin, Maven instead of Gradle). The result is [docs/PLAN.md](docs/PLAN.md).
- **Small steps.** I implemented the plan one sub-step at a time. It stopped after each one with a summary and measurements; I checked the code and the running app, then committed. That's why the history has one commit per step.
- **Measure, don't guess.** For anything performance-related I asked for numbers on the full data set, not on test data.

**Where it worked well**
- **Spotting traps before they bit:** Hibernate's insert-before-delete flush order versus the unique `(product, attribute, position)` key; TanStack Router's default JSON search encoding turning an EAN `0012…` into a number; React Query's default retries delaying "not found" by seconds, which no test caught because tests disable retries.
- **Performance work driven by measurements:**
  - the seeder from 141 s to 37 s
  - the list's deep pages 4× faster with a deferred join
  - the bulk snapshot of 200k products from 5.9 s to 0.9 s, after `EXPLAIN ANALYZE` showed per-row foreign-key triggers
  - a bulk job over non-applicable products from 20 s to 4.8 s
- **Checking facts against reality instead of memory:** npm registry versions and peer ranges, Docker Desktop builds for an old macOS, the real Boot 4 and Testcontainers 2 artifact names taken from a generated Initializr project.
- **Being honest about results:** it reported that bundle splitting reduced the landing page by only ~2%, instead of presenting it as a win.

**Where I had to correct it**
- **Outdated knowledge:** a Spring Boot version string that doesn't exist on Maven Central, and a Boot 3 API that moved in Boot 4. Its own plan recommended Colima for Docker, which turned out to have no build for my Intel Mac on macOS 12.
- **Misleading benchmarks:** its first `EXPLAIN` script selected only `id`, which allowed an index-only scan and made a deep page look 4× faster than what the app actually ran. The gap between API timings and database timings exposed it.
- **Language:** it translated too eagerly. "Szkic" for draft reads oddly to Polish users, so the UI says "Draft".
- **Usability that tests don't see:** all tests were green, yet when I clicked through the form I typed text into a number field ("Klasa 9") and only found out on save. The fix (`NumberField`) came from my manual testing, not from the tests. Likewise, the category dropdown showed only 100 of 500 categories. The AI had added that cap as a performance precaution without measuring it, and test fixtures with a handful of categories never reached it.
- **Too-long notes:** its first AI log entries were paragraphs. I asked for one line per moment, and the log stayed readable.

**What I took from it**
1. The model leans toward older, better-documented versions. Check versions and APIs against the real registry or build.
2. Don't accept fixes that silence a warning or a failing test; find the cause. When jsdom tests of Mantine dropdowns failed, it read the library's source instead of adding timeouts.
3. Let the AI lay out options and trade-offs; make the decisions yourself, in small reviewed steps.
4. Benchmark the exact query the app runs and compare with end-to-end timings: a simplified query can hide the real cost.
5. Check translations by hand.
6. Green tests don't mean a usable UI. Click through every screen yourself.
7. Question any limit added "for performance": ask what was measured. Small test fixtures can't catch a cap that only bites at real volume.

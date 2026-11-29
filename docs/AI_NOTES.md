# Working with AI: log

One line per notable moment: where the AI helped, or where it had to be corrected. Feeds the README.

| Phase | ✓ Helped / ✗ Corrected | What happened |
|---|---|---|
| Plan | ✓ | Turned the brief into structured decision questions with trade-offs; I made the calls (overrode Kotlin → Java, Gradle → Maven). (L3) |
| 0 | ✓ | Checked the environment first (no Maven or Docker, old Node) and used the Maven wrapper and start.spring.io instead of writing the pom from memory. |
| 0 | ✗ | Put the Initializr's `4.1.3.RELEASE` into the pom; Maven Central has `4.1.3`, so the build failed. (L1) |
| 0 | ✗ | Used Boot 3's `RestClient.Builder` injection; in Boot 4 it moved to another module. (L1) |
| 0 | ✓ | Took npm versions and peer ranges from the registry; spotted that typescript-eslint blocks TypeScript 7 and that Node 24+ won't run on macOS 12. |
| 0 | ✗ → ✓ | npm 10 crashed (an arborist bug); instead of `--legacy-peer-deps` it checked that npm 11 works and that `npm ci` on npm 10 is fine. (L2) |
| 0 | ✗ → ✓ | Its own plan recommended Colima; checking Homebrew showed no prebuilt binaries for Intel/Monterey, so it switched to Docker Desktop 4.41.2. It confirmed the version from the official release notes and update feed, not the forum comment that suggested it. (L1) |
| 1 | ✓ | Spotted that Hibernate flushes inserts before deletes, which would break `UNIQUE(product, attribute, position)` on a "delete all and re-insert" of values; designed in-place updates by position instead, with tests. Took the Boot 4 / Testcontainers 2 artifact names from a generated Initializr project, not from memory. (L1) |
| 1 | ✓ | Measured the seed before optimizing (141 s, 123 s of it values), then suspended the indexes and foreign keys during `COPY`, reading their definitions from the Postgres catalog instead of copying them from the migration. Result: 37 s, with a test that the schema is restored identically. |
| 2 | ✗ → ✓ | Its `EXPLAIN` script selected only `id`, which allows an index-only scan, while the app selects all list columns, so a deep page looked like 31 ms instead of 118 ms. The gap between API and DB timings exposed it; the fix was a deferred join (152 → 39 ms via the API). It also tried a collation change without `ANALYZE` and got a worse plan (160 ms), so the migration now runs `ANALYZE`. (L4) |
| 2 | ✗ | Sometimes the AI tries too hard to translate English into Polish. For example, "Szkic" is not a good word for a draft version. "Draft" reads better, even though it is not a polish word. (L5)  |
| 2 | ✓ | Spotted that TanStack Router's default JSON search parsing would turn an EAN query like `0012…` into a number (losing leading zeros) and quote strings in shared links; replaced it with flat `URLSearchParams` and let the zod schema restore the types. |
| 3 | ✗ → ✓ | Mantine dropdown tests failed in jsdom. Instead of adding timeouts or `hidden: true`, it read the library source: Mantine treats changes to an unfocused input as autofill, and its transitions hide options. The fix was to focus the input, which a real user does anyway, and use Mantine's `env="test"`. (L2) |
| 3 | ✗ | Clicking through the form by hand exposed a usability gap that all 46 tests missed: number fields looked like text fields, so with a meaningless name like "Klasa 9" I typed text and only found out on save. The tests checked the behavior as specified, not whether the field is understandable. Fixed in phase 5 (`NumberField`): format placeholder, a "123" marker, keystroke filtering, and validation on blur. (L6) |
| 4 | ✓ | Measured the bulk job on real volume instead of trusting the design: `EXPLAIN ANALYZE` showed per-row FK triggers taking 4 of the 5.9 s snapshot (now 0.9 s without them, with the reasoning in the migration), and a job of 54k non-applicable products took 20 s loading values it never needed (now 4.8 s). (L4) |
| 5 | ✓ | Its error-handling audit found that React Query's default retries delayed "product not found" by several seconds, a bug no test caught because tests disable retries. Splitting the bundle cleared Vite's size warning, and it reported that the landing page shrank only 222 → 218 kB gzipped instead of presenting the split as a win. (L2) |

| 5 | ✗ → ✓ | Clicking around, I found the category dropdowns showed only 100 of the 500 categories, with no hint the rest existed; the bulk attribute picker likewise showed 100 of 300. The AI had added `limit={100}` as an unmeasured performance precaution, and every test fixture had under 10 categories, so nothing caught it. It laid out four options; I picked a tree-ordered, indented list without the cap, which searches by full path. Its regression test uses 152 categories. While testing, it found that `findBy*` tests failed at random. Before touching anything, it reproduced the failures on the last commit in a separate worktree. The cause was the first lazy route load exceeding the 1 s wait. (L6, L7) |

## Lessons

- **L1:** The model's knowledge leans toward older, better-documented versions. Check facts against the real build or registry.
- **L2:** Don't accept fixes that silence warnings; find the actual cause.
- **L3:** Let the AI lay out decisions and trade-offs; make the decisions yourself, in small reviewed steps.
- **L4:** Benchmark the exact query the app runs, and compare against end-to-end timings: a simplified query can hide the real cost.
- **L5:** Check how AI translates word, correct them by hand if needed.
- **L6:** Green tests don't mean a usable UI. Click through every screen yourself; the AI tests what it specified, not what a user will misunderstand.
- **L7:** Question any cap or limit the AI adds "for performance": ask what it measured. Tests with small fixtures can't catch a limit that only bites at real volume.

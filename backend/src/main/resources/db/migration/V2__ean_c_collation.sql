-- EAN prefix search (ean LIKE '590123%') could not use uq_product_ean: under the default
-- (en_US) collation a btree index serves only equality and ranges, not LIKE prefixes, so it fell
-- back to a sequential scan (~15 ms on 200k rows). EANs are plain digits, so "C" (byte order)
-- collation loses nothing and lets the same unique index serve both exact and prefix lookups
-- (measured: 15 ms -> 0.1 ms). No second index needed.
ALTER TABLE product ALTER COLUMN ean TYPE varchar(13) COLLATE "C";

-- Changing the column type resets its statistics; without them the planner misjudged prefix
-- selectivity and chose a worse plan (measured 160 ms) until the next autoanalyze.
ANALYZE product;

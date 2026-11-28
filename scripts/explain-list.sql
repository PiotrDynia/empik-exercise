-- Query plans of the product list (page query + count query) for representative filter combinations.
-- The SQL mirrors what ProductFilterSql/ProductQueryRepository generate. The page queries below are
-- the inner "find the page's ids" part of the deferred join (the part that dominates); the outer
-- join then fetches 50 rows by primary key. S12 compares the deferred join with a direct query.
-- Run: docker compose exec -T postgres psql -U catalog -d catalog < scripts/explain-list.sql

\set ON_ERROR_STOP on
-- Książki (root, ~39k products incl. subcategories) and a small leaf category
WITH RECURSIVE t AS (SELECT id FROM category WHERE id = 1 UNION ALL SELECT c.id FROM category c JOIN t ON c.parent_id = t.id)
SELECT array_agg(id)::text AS books_ids FROM t \gset
\set small_leaf_ids '{489}'
\set top_entry 1
\set rare_entry 44127

\echo '### S1 default: no filter, updatedAt desc'
EXPLAIN (ANALYZE, COSTS OFF) SELECT p.id FROM product p WHERE TRUE ORDER BY p.updated_at DESC, p.id DESC LIMIT 50 OFFSET 0;
EXPLAIN (ANALYZE, COSTS OFF) SELECT count(*) FROM product p WHERE TRUE;

\echo '### S2 name asc'
EXPLAIN (ANALYZE, COSTS OFF) SELECT p.id FROM product p WHERE TRUE ORDER BY p.name ASC, p.id ASC LIMIT 50 OFFSET 0;

\echo '### S3 status=DRAFT, updatedAt desc'
EXPLAIN (ANALYZE, COSTS OFF) SELECT p.id FROM product p WHERE p.status = 'DRAFT' ORDER BY p.updated_at DESC, p.id DESC LIMIT 50 OFFSET 0;
EXPLAIN (ANALYZE, COSTS OFF) SELECT count(*) FROM product p WHERE p.status = 'DRAFT';

\echo '### S4 big category subtree (Książki), name asc'
EXPLAIN (ANALYZE, COSTS OFF) SELECT p.id FROM product p WHERE p.category_id = ANY(:'books_ids'::bigint[]) ORDER BY p.name ASC, p.id ASC LIMIT 50 OFFSET 0;
EXPLAIN (ANALYZE, COSTS OFF) SELECT count(*) FROM product p WHERE p.category_id = ANY(:'books_ids'::bigint[]);

\echo '### S5 small leaf category (108 products), updatedAt desc'
EXPLAIN (ANALYZE, COSTS OFF) SELECT p.id FROM product p WHERE p.category_id = ANY(:'small_leaf_ids'::bigint[]) ORDER BY p.updated_at DESC, p.id DESC LIMIT 50 OFFSET 0;

\echo '### S6 Książki + DRAFT, name asc'
EXPLAIN (ANALYZE, COSTS OFF) SELECT p.id FROM product p WHERE p.category_id = ANY(:'books_ids'::bigint[]) AND p.status = 'DRAFT' ORDER BY p.name ASC, p.id ASC LIMIT 50 OFFSET 0;

\echo '### S7 popular publisher (5121 products), updatedAt desc'
EXPLAIN (ANALYZE, COSTS OFF) SELECT p.id FROM product p WHERE p.id IN (SELECT v.product_id FROM product_attribute_value v WHERE v.dictionary_entry_id = :top_entry) ORDER BY p.updated_at DESC, p.id DESC LIMIT 50 OFFSET 0;
EXPLAIN (ANALYZE, COSTS OFF) SELECT count(*) FROM product p WHERE p.id IN (SELECT v.product_id FROM product_attribute_value v WHERE v.dictionary_entry_id = :top_entry);

\echo '### S8 rare publisher (1 product)'
EXPLAIN (ANALYZE, COSTS OFF) SELECT p.id FROM product p WHERE p.id IN (SELECT v.product_id FROM product_attribute_value v WHERE v.dictionary_entry_id = :rare_entry) ORDER BY p.updated_at DESC, p.id DESC LIMIT 50 OFFSET 0;

\echo '### S9 name search, 5 characters (lampa)'
EXPLAIN (ANALYZE, COSTS OFF) SELECT p.id FROM product p WHERE p.name ILIKE '%lampa%' ESCAPE '\' ORDER BY p.updated_at DESC, p.id DESC LIMIT 50 OFFSET 0;
EXPLAIN (ANALYZE, COSTS OFF) SELECT count(*) FROM product p WHERE p.name ILIKE '%lampa%' ESCAPE '\';

\echo '### S10 name search, 2 characters (la)'
EXPLAIN (ANALYZE, COSTS OFF) SELECT p.id FROM product p WHERE p.name ILIKE '%la%' ESCAPE '\' ORDER BY p.updated_at DESC, p.id DESC LIMIT 50 OFFSET 0;
EXPLAIN (ANALYZE, COSTS OFF) SELECT count(*) FROM product p WHERE p.name ILIKE '%la%' ESCAPE '\';

\echo '### S11 EAN prefix (8 digits)'
EXPLAIN (ANALYZE, COSTS OFF) SELECT p.id FROM product p WHERE p.ean LIKE '59012345%' ORDER BY p.updated_at DESC, p.id DESC LIMIT 50 OFFSET 0;

\echo '### S12a deep page (offset 150000), all list columns selected directly'
EXPLAIN (ANALYZE, COSTS OFF) SELECT p.id, p.name, p.ean, p.category_id, p.status, p.required_filled, p.required_total, p.updated_at
FROM product p WHERE TRUE ORDER BY p.updated_at DESC, p.id DESC LIMIT 50 OFFSET 150000;

\echo '### S12b deep page (offset 150000), deferred join (what the app runs)'
EXPLAIN (ANALYZE, COSTS OFF) SELECT p.id, p.name, p.ean, p.category_id, p.status, p.required_filled, p.required_total, p.updated_at
FROM product p
JOIN (SELECT p.id FROM product p WHERE TRUE ORDER BY p.updated_at DESC, p.id DESC LIMIT 50 OFFSET 150000) page ON page.id = p.id
ORDER BY p.updated_at DESC, p.id DESC;

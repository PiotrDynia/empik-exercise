-- Volumes and distributions of the seeded data set.
-- Run: docker compose exec -T postgres psql -U catalog -d catalog < scripts/data-profile.sql

\echo '== Volumes (brief: 200k products, ~500 categories / 6 levels, ~300 attributes, 50k dictionary, ~20 values/product)'
SELECT (SELECT count(*) FROM product)                 AS products,
       (SELECT count(*) FROM category)                AS categories,
       (SELECT count(*) FROM attribute)               AS attributes,
       (SELECT count(*) FROM dictionary_entry)        AS dictionary_entries,
       (SELECT max(cnt) FROM (SELECT count(*) cnt FROM dictionary_entry GROUP BY attribute_id) d) AS largest_dictionary,
       (SELECT count(*) FROM product_attribute_value) AS attribute_values,
       round((SELECT count(*) FROM product_attribute_value)::numeric / (SELECT count(*) FROM product), 1) AS values_per_product;

\echo '== Categories per depth'
WITH RECURSIVE tree AS (
    SELECT id, 1 AS depth FROM category WHERE parent_id IS NULL
    UNION ALL
    SELECT c.id, t.depth + 1 FROM category c JOIN tree t ON c.parent_id = t.id
)
SELECT depth, count(*) AS categories FROM tree GROUP BY depth ORDER BY depth;

\echo '== Attribute types'
SELECT type, count(*) AS attributes, count(*) FILTER (WHERE multi_valued) AS multi_valued
FROM attribute GROUP BY type ORDER BY type;

\echo '== Values per product (percentiles)'
SELECT min(n), percentile_disc(0.1) WITHIN GROUP (ORDER BY n) AS p10,
       percentile_disc(0.5) WITHIN GROUP (ORDER BY n) AS median,
       percentile_disc(0.9) WITHIN GROUP (ORDER BY n) AS p90, max(n)
FROM (SELECT p.id, count(v.id) AS n FROM product p LEFT JOIN product_attribute_value v ON v.product_id = p.id GROUP BY p.id) x;

\echo '== Status and completeness'
SELECT status, count(*) AS products, round(100.0 * count(*) / sum(count(*)) OVER (), 1) AS pct,
       round(avg(required_total), 1) AS avg_required, round(avg(required_filled), 1) AS avg_filled
FROM product GROUP BY status;

\echo '== Products per category: skew'
WITH per_cat AS (
    SELECT c.id, count(p.id) AS n, NOT EXISTS (SELECT 1 FROM category ch WHERE ch.parent_id = c.id) AS leaf
    FROM category c LEFT JOIN product p ON p.category_id = c.id GROUP BY c.id
)
SELECT max(n) AS biggest_category, percentile_disc(0.5) WITHIN GROUP (ORDER BY n) AS median_category,
       count(*) FILTER (WHERE n = 0) AS empty_categories,
       round(100.0 * sum(n) FILTER (WHERE leaf) / sum(n), 1) AS pct_products_in_leaves
FROM per_cat;

\echo '== Publisher popularity (dictionary value skew)'
WITH pub AS (
    SELECT v.dictionary_entry_id, count(DISTINCT v.product_id) AS products
    FROM product_attribute_value v JOIN attribute a ON a.id = v.attribute_id AND a.code = 'wydawnictwo'
    GROUP BY v.dictionary_entry_id
)
SELECT (SELECT count(*) FROM pub) AS publishers_in_use,
       (SELECT max(products) FROM pub) AS top_publisher_products,
       (SELECT percentile_disc(0.5) WITHIN GROUP (ORDER BY products) FROM pub) AS median_publisher_products;

\echo '== Table sizes (data + indexes)'
SELECT relname AS table, pg_size_pretty(pg_table_size(oid)) AS data, pg_size_pretty(pg_indexes_size(oid)) AS indexes
FROM pg_class WHERE relname IN ('product', 'product_attribute_value', 'dictionary_entry', 'category', 'attribute')
ORDER BY pg_total_relation_size(oid) DESC;

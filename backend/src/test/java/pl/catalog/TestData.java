package pl.catalog;

import org.springframework.jdbc.core.simple.JdbcClient;

import pl.catalog.attribute.AttributeType;

/** Minimal SQL helpers for arranging catalog structure in integration tests. */
public final class TestData {

	private final JdbcClient jdbc;

	public TestData(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	public long category(String name, Long parentId) {
		return jdbc.sql("INSERT INTO category (parent_id, name) VALUES (?, ?) RETURNING id")
				.params(parentId, name).query(Long.class).single();
	}

	public long attribute(String code, AttributeType type, boolean multiValued) {
		return jdbc.sql("INSERT INTO attribute (code, name, type, multi_valued) VALUES (?, ?, ?, ?) RETURNING id")
				.params(code, code, type.name(), multiValued).query(Long.class).single();
	}

	public void link(long categoryId, long attributeId, boolean required) {
		jdbc.sql("INSERT INTO category_attribute (category_id, attribute_id, required) VALUES (?, ?, ?)")
				.params(categoryId, attributeId, required).update();
	}

	public long dictionaryEntry(long attributeId, String value) {
		return jdbc.sql("INSERT INTO dictionary_entry (attribute_id, value) VALUES (?, ?) RETURNING id")
				.params(attributeId, value).query(Long.class).single();
	}

	public long product(String ean, String name, long categoryId) {
		return jdbc.sql("INSERT INTO product (ean, name, category_id, status) VALUES (?, ?, ?, 'DRAFT') RETURNING id")
				.params(ean, name, categoryId).query(Long.class).single();
	}

	/** Product with explicit status, completeness and modification time (bypasses the domain model). */
	public long product(String ean, String name, long categoryId, String status, int requiredFilled,
			int requiredTotal, java.time.Instant updatedAt) {
		return jdbc.sql("""
				INSERT INTO product (ean, name, category_id, status, required_filled, required_total, updated_at)
				VALUES (?, ?, ?, ?, ?, ?, ?) RETURNING id""")
				.params(ean, name, categoryId, status, requiredFilled, requiredTotal,
						java.sql.Timestamp.from(updatedAt))
				.query(Long.class).single();
	}

	public void dictionaryValue(long productId, long attributeId, long entryId) {
		jdbc.sql("""
				INSERT INTO product_attribute_value (product_id, attribute_id, position, dictionary_entry_id)
				VALUES (?, ?, (SELECT count(*) FROM product_attribute_value WHERE product_id = ? AND attribute_id = ?), ?)""")
				.params(productId, attributeId, productId, attributeId, entryId).update();
	}

	public void textValue(long productId, long attributeId, String text) {
		jdbc.sql("""
				INSERT INTO product_attribute_value (product_id, attribute_id, position, value_text)
				VALUES (?, ?, (SELECT count(*) FROM product_attribute_value WHERE product_id = ? AND attribute_id = ?), ?)""")
				.params(productId, attributeId, productId, attributeId, text).update();
	}

	/** Empties every catalog table, for integration tests that commit instead of rolling back. */
	public void deleteAll() {
		jdbc.sql("""
				TRUNCATE bulk_job_item, bulk_job, product_attribute_value, product, dictionary_entry,
				         category_attribute, attribute, category""").update();
	}
}

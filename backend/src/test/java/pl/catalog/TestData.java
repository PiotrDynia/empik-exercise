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
}

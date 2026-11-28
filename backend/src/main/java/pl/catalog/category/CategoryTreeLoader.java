package pl.catalog.category;

import java.util.List;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import pl.catalog.attribute.Attribute;
import pl.catalog.attribute.AttributeType;

/** Reads the whole category structure in three queries (a few hundred rows in total). */
@Repository
class CategoryTreeLoader {

	private final JdbcClient jdbc;

	CategoryTreeLoader(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	@Transactional(readOnly = true) // one consistent snapshot across the three queries
	public CategoryTree load() {
		List<Category> categories = jdbc.sql("SELECT id, parent_id, name FROM category")
				.query((rs, n) -> new Category(rs.getLong("id"), rs.getObject("parent_id", Long.class), rs.getString("name")))
				.list();

		List<Attribute> attributes = jdbc.sql("SELECT id, code, name, type, multi_valued FROM attribute")
				.query((rs, n) -> new Attribute(rs.getLong("id"), rs.getString("code"), rs.getString("name"),
						AttributeType.valueOf(rs.getString("type")), rs.getBoolean("multi_valued")))
				.list();

		List<CategoryAttributeLink> links = jdbc.sql("SELECT category_id, attribute_id, required FROM category_attribute")
				.query((rs, n) -> new CategoryAttributeLink(rs.getLong("category_id"), rs.getLong("attribute_id"),
						rs.getBoolean("required")))
				.list();

		return CategoryTree.build(categories, attributes, links);
	}
}

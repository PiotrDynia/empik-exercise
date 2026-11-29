package pl.catalog.product;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import pl.catalog.category.CategoryTree;
import pl.catalog.common.SqlLike;

/**
 * Turns a {@link ProductFilter} into a SQL WHERE clause over {@code product p} with named
 * parameters. Only fixed SQL fragments are concatenated; every user value is a bind parameter.
 * Shared by the list query and the bulk-change selection, so both agree on what matches.
 */
public final class ProductFilterSql {

	/** 8-13 digits is treated as an EAN (prefix); product names don't contain such numbers. */
	private static final Pattern EAN_QUERY = Pattern.compile("\\d{8,13}");
	private static final Pattern WHITESPACE = Pattern.compile("\\s+");

	public record Where(String sql, Map<String, Object> params) {
	}

	private ProductFilterSql() {
	}

	/** @throws IllegalArgumentException if the category doesn't exist */
	public static Where build(ProductFilter filter, CategoryTree tree) {
		List<String> conditions = new ArrayList<>();
		Map<String, Object> params = new LinkedHashMap<>();

		String query = filter.query() == null ? "" : WHITESPACE.matcher(filter.query().strip()).replaceAll(" ");
		if (EAN_QUERY.matcher(query).matches()) {
			if (query.length() == 13) {
				conditions.add("p.ean = :ean"); // unique index
				params.put("ean", query);
			} else {
				conditions.add("p.ean LIKE :eanPrefix");
				params.put("eanPrefix", query + "%");
			}
		} else if (!query.isEmpty()) {
			conditions.add("p.name ILIKE :namePattern ESCAPE '\\'"); // trigram index for 3+ characters
			params.put("namePattern", SqlLike.contains(query));
		}

		if (filter.categoryId() != null) {
			if (!tree.contains(filter.categoryId())) {
				throw new IllegalArgumentException("Unknown category: " + filter.categoryId());
			}
			// Subtree ids come from the in-memory tree: no recursive SQL, no join with category.
			long[] ids = tree.subtreeIds(filter.categoryId()).stream().mapToLong(Long::longValue).toArray();
			conditions.add("p.category_id = ANY(:categoryIds)");
			params.put("categoryIds", ids);
		}

		if (filter.status() != null) {
			conditions.add("p.status = :status");
			params.put("status", filter.status().name());
		}

		if (filter.dictionaryEntryId() != null) {
			conditions.add("""
					p.id IN (SELECT v.product_id FROM product_attribute_value v
					         WHERE v.dictionary_entry_id = :entryId)""");
			params.put("entryId", filter.dictionaryEntryId());
		}

		String sql = conditions.isEmpty() ? "TRUE" : String.join(" AND ", conditions);
		return new Where(sql, params);
	}
}

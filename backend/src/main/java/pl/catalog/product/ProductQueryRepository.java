package pl.catalog.product;

import java.util.List;

import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import pl.catalog.category.CategoryTree;

/**
 * Read side of the product list: plain SQL over the product table only. Completeness is
 * denormalized on the product and the category path comes from the in-memory tree, so listing
 * never touches the 4M-row attribute value table (except for the dictionary-value filter).
 */
@Repository
class ProductQueryRepository {

	record Page(List<ProductListRow> rows, long total) {
	}

	private static final RowMapper<ProductListRow> MAPPER = (rs, n) -> new ProductListRow(
			rs.getLong("id"), rs.getString("name"), rs.getString("ean"), rs.getLong("category_id"),
			ProductStatus.valueOf(rs.getString("status")), rs.getInt("required_filled"), rs.getInt("required_total"),
			rs.getTimestamp("updated_at").toInstant());

	private final JdbcClient jdbc;

	ProductQueryRepository(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	/** Offset pagination: page N is addressable directly, which the UI and shareable links need. */
	@Transactional(readOnly = true) // rows and total from one snapshot
	public Page find(ProductFilter filter, ProductSort sort, int page, int size, CategoryTree tree) {
		ProductFilterSql.Where where = ProductFilterSql.build(filter, tree);

		List<ProductListRow> rows = jdbc.sql("""
				SELECT p.id, p.name, p.ean, p.category_id, p.status, p.required_filled, p.required_total, p.updated_at
				FROM product p
				WHERE %s
				ORDER BY %s
				LIMIT :limit OFFSET :offset""".formatted(where.sql(), sort.orderBy()))
				.params(where.params())
				.param("limit", size)
				.param("offset", (long) page * size)
				.query(MAPPER)
				.list();

		long total = jdbc.sql("SELECT count(*) FROM product p WHERE " + where.sql())
				.params(where.params())
				.query(Long.class)
				.single();

		return new Page(rows, total);
	}
}

package pl.catalog.bulk;

import java.util.List;

import tools.jackson.databind.JsonNode;

import pl.catalog.product.ProductStatus;

/**
 * Body of POST /api/bulk-jobs.
 *
 * @param values for SET: the attribute's values in the product form's JSON shape; for CLEAR: empty
 */
public record BulkJobRequest(Selection selection, Long attributeId, BulkOperation operation, List<JsonNode> values) {

	public enum SelectionType {
		/** Ticked rows. */
		IDS,
		/** "All products matching the filters": the list's own filter parameters. */
		FILTER
	}

	/** @param filter for FILTER; null or empty = all products */
	public record Selection(SelectionType type, List<Long> ids, Filter filter) {
	}

	/** Same names and meaning as the list's query parameters. */
	public record Filter(String q, Long categoryId, ProductStatus status, Long entryId) {
	}
}

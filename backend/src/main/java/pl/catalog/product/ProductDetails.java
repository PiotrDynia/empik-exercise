package pl.catalog.product;

import java.time.Instant;
import java.util.List;

/**
 * One product for the edit form (GET /api/products/{id}, and the result of a save). The
 * {@code version} is also sent as the ETag.
 *
 * @param attributes        values in the same JSON shape as {@link ProductRequest} accepts, so the form
 *                          can send them back unchanged
 * @param dictionaryEntries labels of the dictionary entries used in {@code attributes}; the form shows
 *                          them without looking each one up
 */
public record ProductDetails(long id, String ean, String name, long categoryId, String categoryPath,
		ProductStatus status, int requiredFilled, int requiredTotal, long version, Instant createdAt,
		Instant updatedAt, List<AttributeValues> attributes, List<EntryLabel> dictionaryEntries) {

	/** @param values strings, numbers, booleans or dictionary entry ids, depending on the attribute type */
	public record AttributeValues(long attributeId, List<Object> values) {
	}

	public record EntryLabel(long id, long attributeId, String value) {
	}
}

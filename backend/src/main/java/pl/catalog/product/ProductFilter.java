package pl.catalog.product;

/**
 * Criteria of the product list. The same object selects products for a bulk change
 * ("all products matching the current filters"), so both always agree on what matches.
 *
 * @param query             fragment of the name, or 8-13 digits = (prefix of) an EAN; null = any
 * @param categoryId        category including all its subcategories; null = any
 * @param status            null = any
 * @param dictionaryEntryId products having this dictionary value (e.g. publisher X); null = any
 */
public record ProductFilter(String query, Long categoryId, ProductStatus status, Long dictionaryEntryId) {

	public static final ProductFilter ALL = new ProductFilter(null, null, null, null);
}

package pl.catalog.product;

import java.time.Instant;

/** A product as shown in the list (no attribute values). */
public record ProductListRow(long id, String name, String ean, long categoryId, ProductStatus status,
		int requiredFilled, int requiredTotal, Instant updatedAt) {
}

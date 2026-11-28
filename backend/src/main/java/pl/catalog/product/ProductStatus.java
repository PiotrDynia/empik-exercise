package pl.catalog.product;

public enum ProductStatus {
	DRAFT,
	/** Published. Only allowed when all required attributes (incl. inherited) are filled. */
	ACTIVE
}

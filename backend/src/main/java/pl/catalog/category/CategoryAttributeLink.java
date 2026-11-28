package pl.catalog.category;

/** A category defines an attribute for its products and all its subcategories' products. */
public record CategoryAttributeLink(long categoryId, long attributeId, boolean required) {
}

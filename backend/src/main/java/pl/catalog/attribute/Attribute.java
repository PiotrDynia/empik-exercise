package pl.catalog.attribute;

/** Global attribute definition. Whether it is required depends on the category that links it. */
public record Attribute(long id, String code, String name, AttributeType type, boolean multiValued) {
}

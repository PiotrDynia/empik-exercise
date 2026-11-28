package pl.catalog.category;

/** A category row; {@code parentId} is null for roots. */
public record Category(long id, Long parentId, String name) {
}

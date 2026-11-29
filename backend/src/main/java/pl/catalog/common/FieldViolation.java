package pl.catalog.common;

/**
 * One validation error, tied to a form field so the UI can show it next to the input.
 *
 * @param field   {@code name}, {@code ean}, {@code categoryId}, {@code status}, or {@code attributes.<attributeId>}
 * @param code    machine-readable reason (the UI translates it), e.g. {@code REQUIRED}, {@code INVALID_EAN}
 * @param message English explanation for developers and logs
 */
public record FieldViolation(String field, String code, String message) {
}

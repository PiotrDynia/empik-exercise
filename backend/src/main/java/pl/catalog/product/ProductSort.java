package pl.catalog.product;

import java.util.Arrays;

/**
 * Supported list orderings. Each ends with id as a tie-breaker, so pages are stable when many
 * products share a name or a timestamp, and each matches an index ({@code (name, id)},
 * {@code (updated_at, id)}), which can be read in either direction.
 */
public enum ProductSort {

	NAME_ASC("name,asc", "p.name ASC, p.id ASC"),
	NAME_DESC("name,desc", "p.name DESC, p.id DESC"),
	UPDATED_AT_ASC("updatedAt,asc", "p.updated_at ASC, p.id ASC"),
	UPDATED_AT_DESC("updatedAt,desc", "p.updated_at DESC, p.id DESC");

	public static final ProductSort DEFAULT = UPDATED_AT_DESC;

	private final String param;
	private final String orderBy;

	ProductSort(String param, String orderBy) {
		this.param = param;
		this.orderBy = orderBy;
	}

	/** Parses the API form, e.g. {@code "name,asc"}; null/blank gives the default. */
	public static ProductSort fromParam(String value) {
		if (value == null || value.isBlank()) {
			return DEFAULT;
		}
		return Arrays.stream(values())
				.filter(s -> s.param.equalsIgnoreCase(value.strip()))
				.findFirst()
				.orElseThrow(() -> new IllegalArgumentException("Unsupported sort: " + value));
	}

	public String param() {
		return param;
	}

	/** Trusted SQL fragment (never built from user input). */
	String orderBy() {
		return orderBy;
	}
}

package pl.catalog.common;

import java.util.List;

/** One page of results; {@code page} is 0-based. */
public record PageResponse<T>(List<T> items, int page, int size, long total, int totalPages) {

	public static <T> PageResponse<T> of(List<T> items, int page, int size, long total) {
		return new PageResponse<>(items, page, size, total, (int) ((total + size - 1) / size));
	}
}

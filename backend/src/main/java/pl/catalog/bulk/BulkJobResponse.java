package pl.catalog.bulk;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import tools.jackson.databind.JsonNode;

/**
 * A bulk job with its progress and summary.
 *
 * @param values            the values set (SET), in the product form's JSON shape
 * @param dictionaryEntries labels for dictionary entry ids in {@code values}
 * @param selection         what was selected: {@code {"type": "IDS", "count": n}} or
 *                          {@code {"type": "FILTER", "filter": {...}}}
 * @param total             products in the snapshot
 * @param reasons           skipped and failed items by reason, e.g. {@code {"NOT_APPLICABLE": 120}}
 */
public record BulkJobResponse(long id, BulkJobStatus status, long attributeId, String attributeName,
		BulkOperation operation, JsonNode values, List<EntryLabel> dictionaryEntries, JsonNode selection, int total,
		int processed, int updated, int unchanged, int skipped, int failed, Map<String, Long> reasons, String error,
		Instant createdAt, Instant startedAt, Instant finishedAt) {

	public record EntryLabel(long id, String value) {
	}

	/**
	 * One product of the report.
	 *
	 * @param status UPDATED, UNCHANGED, SKIPPED, FAILED or (not yet processed) PENDING
	 * @param reason why it was skipped or failed
	 */
	public record Item(long productId, String name, String ean, String categoryPath, String status, String reason) {
	}
}

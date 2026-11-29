package pl.catalog.bulk;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import pl.catalog.attribute.Attribute;
import pl.catalog.attribute.AttributeType;
import pl.catalog.category.CategoryTree;
import pl.catalog.category.CategoryTreeCache;
import pl.catalog.common.FieldViolation;
import pl.catalog.common.NotFoundException;
import pl.catalog.common.PageResponse;
import pl.catalog.common.ValidationException;
import pl.catalog.dictionary.DictionaryRepository;
import pl.catalog.product.AttributeValue;
import pl.catalog.product.ProductFilter;
import pl.catalog.product.ProductFilterSql;
import pl.catalog.product.ProductValidator;

/**
 * Submitting bulk jobs and reading their reports. Submitting only validates and snapshots the
 * selection; the change itself runs in the background ({@link BulkJobWorker}).
 */
@Service
public class BulkJobService {

	static final Set<String> ITEM_STATUSES = Set.of("PENDING", "UPDATED", "UNCHANGED", "SKIPPED", "FAILED");

	private final BulkJobRepository jobs;
	private final CategoryTreeCache categories;
	private final DictionaryRepository dictionaries;
	private final JsonMapper json;
	private final BulkProperties properties;

	BulkJobService(BulkJobRepository jobs, CategoryTreeCache categories, DictionaryRepository dictionaries,
			JsonMapper json, BulkProperties properties) {
		this.jobs = jobs;
		this.categories = categories;
		this.dictionaries = dictionaries;
		this.json = json;
		this.properties = properties;
	}

	/**
	 * Validates the request and snapshots the selection into bulk_job_item, in one transaction: the
	 * worker only sees the job once its items and total are in place.
	 */
	@Transactional
	public BulkJobResponse submit(BulkJobRequest request) {
		CategoryTree tree = categories.get();
		List<FieldViolation> violations = new ArrayList<>();

		Attribute attribute = null;
		if (request.attributeId() == null) {
			violations.add(new FieldViolation("attributeId", "REQUIRED", "Attribute is required"));
		} else {
			attribute = tree.attribute(request.attributeId()).orElse(null);
			if (attribute == null) {
				violations.add(new FieldViolation("attributeId", "UNKNOWN_ATTRIBUTE",
						"Attribute " + request.attributeId() + " does not exist"));
			}
		}

		List<AttributeValue> values = List.of();
		List<JsonNode> rawValues = request.values() == null ? List.of() : request.values();
		if (request.operation() == null) {
			violations.add(new FieldViolation("operation", "REQUIRED", "Operation is required (SET or CLEAR)"));
		} else if (request.operation() == BulkOperation.CLEAR && !rawValues.isEmpty()) {
			violations.add(new FieldViolation("values", "NOT_ALLOWED", "CLEAR takes no values"));
		} else if (request.operation() == BulkOperation.SET && attribute != null) {
			List<AttributeValue> parsed = ProductValidator.parseAttributeValues(attribute, rawValues, "values",
					dictionaries::attributeIdsOf, violations);
			if (parsed != null && parsed.isEmpty()) {
				violations.add(new FieldViolation("values", "REQUIRED", "SET needs at least one value"));
			}
			values = parsed == null ? List.of() : parsed;
		}

		BulkJobRequest.Selection selection = request.selection();
		ProductFilterSql.Where where = null;
		if (selection == null || selection.type() == null) {
			violations.add(new FieldViolation("selection", "REQUIRED", "Selection type is required (IDS or FILTER)"));
		} else if (selection.type() == BulkJobRequest.SelectionType.IDS) {
			if (selection.ids() == null || selection.ids().isEmpty()) {
				violations.add(new FieldViolation("selection", "EMPTY_SELECTION", "No products selected"));
			} else if (selection.ids().size() > properties.maxIds()) {
				violations.add(new FieldViolation("selection", "TOO_MANY_IDS", "At most " + properties.maxIds()
						+ " ticked products; use \"all matching the filters\" for more"));
			}
		} else {
			BulkJobRequest.Filter f = selection.filter();
			ProductFilter filter = f == null ? ProductFilter.ALL
					: new ProductFilter(f.q(), f.categoryId(), f.status(), f.entryId());
			if (filter.categoryId() != null && !tree.contains(filter.categoryId())) {
				violations.add(new FieldViolation("selection", "UNKNOWN_CATEGORY",
						"Category " + filter.categoryId() + " does not exist"));
			} else {
				where = ProductFilterSql.build(filter, tree);
			}
		}

		if (!violations.isEmpty()) {
			throw new ValidationException(violations);
		}

		String payload = json.writeValueAsString(values.stream().map(AttributeValue::toJson).toList());
		long jobId = jobs.insertJob(attribute.id(), request.operation(), payload, selectionJson(selection));
		int total = selection.type() == BulkJobRequest.SelectionType.IDS
				? jobs.snapshotIds(jobId, selection.ids())
				: jobs.snapshotFilter(jobId, where);
		if (total == 0) {
			// Rolls back the job too.
			throw new ValidationException(List.of(new FieldViolation("selection", "EMPTY_SELECTION",
					"No products match the selection")));
		}
		jobs.setTotal(jobId, total);
		return get(jobId);
	}

	@Transactional(readOnly = true)
	public BulkJobResponse get(long jobId) {
		BulkJobRepository.JobRow job = jobs.find(jobId).orElseThrow(() -> new NotFoundException("Bulk job", jobId));
		return response(job, jobs.countsByReason(jobId));
	}

	/** Most recent jobs first; without per-reason counts (one query for the list). */
	@Transactional(readOnly = true)
	public List<BulkJobResponse> recent(int limit) {
		return jobs.recent(limit).stream().map(job -> response(job, Map.of())).toList();
	}

	/** @param status one of {@link #ITEM_STATUSES}, or null for all */
	@Transactional(readOnly = true)
	public PageResponse<BulkJobResponse.Item> items(long jobId, String status, int page, int size) {
		if (jobs.find(jobId).isEmpty()) {
			throw new NotFoundException("Bulk job", jobId);
		}
		CategoryTree tree = categories.get();
		List<BulkJobResponse.Item> items = jobs.items(jobId, status, page, size).stream()
				.map(r -> new BulkJobResponse.Item(r.productId(), r.name(), r.ean(), tree.pathLabel(r.categoryId()),
						r.status(), r.reason()))
				.toList();
		return PageResponse.of(items, page, size, jobs.countItems(jobId, status));
	}

	private String selectionJson(BulkJobRequest.Selection selection) {
		Map<String, Object> description = new LinkedHashMap<>();
		description.put("type", selection.type().name());
		if (selection.type() == BulkJobRequest.SelectionType.IDS) {
			description.put("count", selection.ids().size());
		} else {
			Map<String, Object> filter = new LinkedHashMap<>();
			BulkJobRequest.Filter f = selection.filter();
			if (f != null) {
				putIfPresent(filter, "q", f.q());
				putIfPresent(filter, "categoryId", f.categoryId());
				putIfPresent(filter, "status", f.status());
				putIfPresent(filter, "entryId", f.entryId());
			}
			description.put("filter", filter);
		}
		return json.writeValueAsString(description);
	}

	private static void putIfPresent(Map<String, Object> map, String key, Object value) {
		if (value != null && !(value instanceof String s && s.isBlank())) {
			map.put(key, value);
		}
	}

	private BulkJobResponse response(BulkJobRepository.JobRow job, Map<String, Long> reasons) {
		Attribute attribute = categories.get().attribute(job.attributeId()).orElse(null);
		JsonNode values = json.readTree(job.payload());
		List<BulkJobResponse.EntryLabel> labels = List.of();
		if (attribute != null && attribute.type() == AttributeType.DICTIONARY && !values.isEmpty()) {
			List<Long> ids = new ArrayList<>();
			values.forEach(v -> ids.add(v.longValue()));
			labels = dictionaries.findByIds(ids).stream()
					.map(e -> new BulkJobResponse.EntryLabel(e.id(), e.value())).toList();
		}
		return new BulkJobResponse(job.id(), job.status(), job.attributeId(),
				attribute == null ? null : attribute.name(), job.operation(), values, labels,
				json.readTree(job.selection()), job.total(), job.processed(), job.updated(), job.unchanged(),
				job.skipped(), job.failed(), reasons, job.error(), job.createdAt(), job.startedAt(), job.finishedAt());
	}
}

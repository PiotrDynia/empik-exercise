package pl.catalog.bulk;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import jakarta.annotation.PreDestroy;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import pl.catalog.attribute.Attribute;
import pl.catalog.category.CategoryTreeCache;
import pl.catalog.common.FieldViolation;
import pl.catalog.dictionary.DictionaryRepository;
import pl.catalog.product.AttributeValue;
import pl.catalog.product.ProductValidator;

/**
 * Runs bulk jobs: claims one, then works through its pending items chunk by chunk, each chunk in
 * its own transaction ({@link BulkChunkProcessor}).
 *
 * <p>Restart-safe: progress lives in bulk_job_item, so a job interrupted by a crash or shutdown is
 * picked up again from its PENDING items once its heartbeat goes stale; nothing is applied twice.
 */
@Component
public class BulkJobWorker {

	private static final Logger log = LoggerFactory.getLogger(BulkJobWorker.class);

	private final BulkJobRepository jobs;
	private final BulkChunkProcessor processor;
	private final CategoryTreeCache categories;
	private final DictionaryRepository dictionaries;
	private final JsonMapper json;
	private final BulkProperties properties;
	private volatile boolean stopping;

	BulkJobWorker(BulkJobRepository jobs, BulkChunkProcessor processor, CategoryTreeCache categories,
			DictionaryRepository dictionaries, JsonMapper json, BulkProperties properties) {
		this.jobs = jobs;
		this.processor = processor;
		this.categories = categories;
		this.dictionaries = dictionaries;
		this.json = json;
		this.properties = properties;
	}

	/** Claims and runs one job to the end. @return false when there was nothing to do */
	public boolean runOnce() {
		if (stopping) {
			return false;
		}
		Optional<Long> claimed = jobs.claimNext(properties.staleAfter());
		claimed.ifPresent(this::run);
		return claimed.isPresent();
	}

	/** Finish the current chunk and stop; the job stays RUNNING and is resumed after restart. */
	@PreDestroy
	void stop() {
		stopping = true;
	}

	private void run(long jobId) {
		long started = System.nanoTime();
		try {
			BulkJobRepository.JobRow job = jobs.find(jobId).orElseThrow();
			BulkChunkProcessor.Change change = change(job);
			log.info("Bulk job {}: {} attribute {} on {} products", jobId, job.operation(), job.attributeId(), job.total());
			long after = 0;
			while (!stopping) {
				List<Long> next = jobs.nextPending(jobId, after, properties.chunkSize());
				if (next.isEmpty()) {
					jobs.finish(jobId);
					log.info("Bulk job {} done in {} ms", jobId, (System.nanoTime() - started) / 1_000_000);
					return;
				}
				if (processChunk(jobId, change, next) == 0) {
					return; // another worker holds these items and will finish the job
				}
				after = next.getLast();
			}
		} catch (RuntimeException e) {
			log.error("Bulk job {} failed", jobId, e);
			jobs.fail(jobId, e.getClass().getSimpleName() + ": " + e.getMessage());
		}
	}

	/**
	 * One transaction for the chunk. If it fails (one bad product rolls back the whole chunk), each
	 * product is retried on its own, so a single failure is reported instead of losing the others.
	 */
	private int processChunk(long jobId, BulkChunkProcessor.Change change, List<Long> ids) {
		try {
			return processor.process(jobId, change, ids);
		} catch (RuntimeException chunkError) {
			log.warn("Bulk job {}: chunk starting at product {} failed, retrying one by one: {}", jobId,
					ids.getFirst(), chunkError.toString());
			int processed = 0;
			for (long id : ids) {
				try {
					processed += processor.process(jobId, change, List.of(id));
				} catch (RuntimeException productError) {
					log.warn("Bulk job {}: product {} failed: {}", jobId, id, productError.toString());
					processor.markFailed(jobId, id);
					processed++;
				}
			}
			return processed;
		}
	}

	/** The stored values are parsed and checked again: the job doesn't trust its own payload blindly. */
	private BulkChunkProcessor.Change change(BulkJobRepository.JobRow job) {
		if (job.operation() == BulkOperation.CLEAR) {
			return new BulkChunkProcessor.Change(job.attributeId(), job.operation(), List.of());
		}
		Attribute attribute = categories.get().attribute(job.attributeId())
				.orElseThrow(() -> new IllegalStateException("Attribute " + job.attributeId() + " no longer exists"));
		List<JsonNode> raw = json.readValue(job.payload(), new TypeReference<>() {
		});
		List<FieldViolation> violations = new ArrayList<>();
		List<AttributeValue> values = ProductValidator.parseAttributeValues(attribute, raw, "values",
				dictionaries::attributeIdsOf, violations);
		if (values == null || values.isEmpty()) {
			throw new IllegalStateException("Invalid stored values: " + violations);
		}
		return new BulkChunkProcessor.Change(job.attributeId(), job.operation(), values);
	}
}

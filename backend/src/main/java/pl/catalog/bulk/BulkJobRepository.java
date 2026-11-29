package pl.catalog.bulk;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import pl.catalog.product.ProductFilterSql;
import pl.catalog.product.ProductStatus;

/** Plain SQL for bulk jobs: set-based snapshot, chunk bookkeeping and the report. */
@Repository
class BulkJobRepository {

	/** One job row; {@code payload} and {@code selection} are JSON text. */
	record JobRow(long id, BulkJobStatus status, long attributeId, BulkOperation operation, String payload,
			String selection, int total, int processed, int updated, int unchanged, int skipped, int failed,
			String error, Instant createdAt, Instant startedAt, Instant finishedAt) {
	}

	record ItemRow(long productId, String name, String ean, long categoryId, ProductStatus productStatus,
			String status, String reason) {
	}

	private static final String JOB_COLUMNS = """
			id, status, attribute_id, operation, payload::text AS payload, selection::text AS selection,
			total, processed, updated, unchanged, skipped, failed, error, created_at, started_at, finished_at""";

	private final JdbcClient jdbc;

	BulkJobRepository(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	long insertJob(long attributeId, BulkOperation operation, String payloadJson, String selectionJson) {
		return jdbc.sql("""
				INSERT INTO bulk_job (attribute_id, operation, payload, selection)
				VALUES (:attributeId, :operation, CAST(:payload AS jsonb), CAST(:selection AS jsonb))
				RETURNING id""")
				.param("attributeId", attributeId)
				.param("operation", operation.name())
				.param("payload", payloadJson)
				.param("selection", selectionJson)
				.query(Long.class).single();
	}

	/**
	 * Snapshot of "all products matching the filters": one INSERT ... SELECT with the list's WHERE
	 * clause, so tens of thousands of ids never travel through the application.
	 */
	int snapshotFilter(long jobId, ProductFilterSql.Where where) {
		return jdbc.sql("INSERT INTO bulk_job_item (job_id, product_id) SELECT :jobId, p.id FROM product p WHERE "
				+ where.sql())
				.params(where.params())
				.param("jobId", jobId)
				.update();
	}

	/** Snapshot of explicitly ticked products; ids that don't exist are ignored. */
	int snapshotIds(long jobId, Collection<Long> ids) {
		return jdbc.sql("""
				INSERT INTO bulk_job_item (job_id, product_id)
				SELECT :jobId, p.id FROM product p WHERE p.id = ANY(:ids)""")
				.param("jobId", jobId)
				.param("ids", ids.stream().mapToLong(Long::longValue).toArray())
				.update();
	}

	void setTotal(long jobId, int total) {
		jdbc.sql("UPDATE bulk_job SET total = ? WHERE id = ?").params(total, jobId).update();
	}

	Optional<JobRow> find(long jobId) {
		return jdbc.sql("SELECT " + JOB_COLUMNS + " FROM bulk_job WHERE id = ?")
				.param(jobId).query(BulkJobRepository::job).optional();
	}

	List<JobRow> recent(int limit) {
		return jdbc.sql("SELECT " + JOB_COLUMNS + " FROM bulk_job ORDER BY id DESC LIMIT ?")
				.param(limit).query(BulkJobRepository::job).list();
	}

	/**
	 * Claims the oldest queued job, or a running one whose worker stopped sending heartbeats.
	 * {@code SKIP LOCKED}: several app instances can poll at once without taking the same job.
	 */
	Optional<Long> claimNext(Duration staleAfter) {
		return jdbc.sql("""
				UPDATE bulk_job
				SET status = 'RUNNING', started_at = coalesce(started_at, now()), heartbeat_at = now()
				WHERE id = (
				    SELECT id FROM bulk_job
				    WHERE status = 'QUEUED'
				       OR (status = 'RUNNING' AND heartbeat_at < now() - make_interval(secs => :staleSeconds))
				    ORDER BY id
				    LIMIT 1
				    FOR UPDATE SKIP LOCKED)
				RETURNING id""")
				.param("staleSeconds", (double) staleAfter.toSeconds())
				.query(Long.class).optional();
	}

	/**
	 * The next pending products after {@code afterProductId}, in id order: a range scan of the primary
	 * key that starts where the previous chunk ended. (A stable order also keeps row locks
	 * deadlock-free.) A resumed job starts from 0 and skips finished items once.
	 */
	List<Long> nextPending(long jobId, long afterProductId, int limit) {
		return jdbc.sql("""
				SELECT product_id FROM bulk_job_item
				WHERE job_id = ? AND product_id > ? AND status = 'PENDING'
				ORDER BY product_id
				LIMIT ?""")
				.params(jobId, afterProductId, limit).query(Long.class).list();
	}

	/**
	 * Locks the given items that are still pending; returns those. An item another worker has
	 * already locked or finished is not returned, so each item is applied once.
	 */
	List<Long> lockPending(long jobId, Collection<Long> productIds) {
		return jdbc.sql("""
				SELECT product_id FROM bulk_job_item
				WHERE job_id = :jobId AND product_id = ANY(:ids) AND status = 'PENDING'
				ORDER BY product_id
				FOR UPDATE SKIP LOCKED""")
				.param("jobId", jobId)
				.param("ids", productIds.stream().mapToLong(Long::longValue).toArray())
				.query(Long.class).list();
	}

	/**
	 * Row locks on the products, in id order: concurrent form saves wait, then get a 409.
	 *
	 * @return product id → category id (missing products are absent)
	 */
	Map<Long, Long> lockProducts(Collection<Long> productIds) {
		Map<Long, Long> categories = new LinkedHashMap<>();
		jdbc.sql("SELECT id, category_id FROM product WHERE id = ANY(?) ORDER BY id FOR UPDATE")
				.param(productIds.stream().mapToLong(Long::longValue).toArray())
				.query((rs, n) -> categories.put(rs.getLong("id"), rs.getLong("category_id")))
				.list();
		return categories;
	}

	/** Item results and job counters, in the chunk's transaction: progress and results never disagree. */
	void recordResults(long jobId, Map<Long, ItemResult> results) {
		if (results.isEmpty()) {
			return;
		}
		long[] ids = new long[results.size()];
		String[] statuses = new String[results.size()];
		String[] reasons = new String[results.size()];
		int i = 0;
		Map<String, Integer> counts = new LinkedHashMap<>(Map.of("UPDATED", 0, "UNCHANGED", 0, "SKIPPED", 0, "FAILED", 0));
		for (var e : results.entrySet()) {
			ids[i] = e.getKey();
			statuses[i] = e.getValue().status();
			reasons[i] = e.getValue().reason();
			counts.merge(e.getValue().status(), 1, Integer::sum);
			i++;
		}
		jdbc.sql("""
				UPDATE bulk_job_item i SET status = r.status, reason = r.reason
				FROM unnest(:ids, :statuses, :reasons) AS r(product_id, status, reason)
				WHERE i.job_id = :jobId AND i.product_id = r.product_id""")
				.param("jobId", jobId)
				.param("ids", ids)
				.param("statuses", statuses)
				.param("reasons", reasons)
				.update();
		jdbc.sql("""
				UPDATE bulk_job SET
				    processed = processed + :processed,
				    updated = updated + :updated,
				    unchanged = unchanged + :unchanged,
				    skipped = skipped + :skipped,
				    failed = failed + :failed,
				    heartbeat_at = now()
				WHERE id = :jobId""")
				.param("jobId", jobId)
				.param("processed", results.size())
				.param("updated", counts.get("UPDATED"))
				.param("unchanged", counts.get("UNCHANGED"))
				.param("skipped", counts.get("SKIPPED"))
				.param("failed", counts.get("FAILED"))
				.update();
	}

	void finish(long jobId) {
		jdbc.sql("UPDATE bulk_job SET status = 'DONE', finished_at = now(), heartbeat_at = now() WHERE id = ?")
				.param(jobId).update();
	}

	void fail(long jobId, String error) {
		jdbc.sql("UPDATE bulk_job SET status = 'FAILED', error = ?, finished_at = now() WHERE id = ?")
				.params(error, jobId).update();
	}

	/** Skipped and failed items counted by reason, e.g. {NOT_APPLICABLE=120, WOULD_BREAK_ACTIVE=7}. */
	Map<String, Long> countsByReason(long jobId) {
		Map<String, Long> counts = new LinkedHashMap<>();
		jdbc.sql("""
				SELECT reason, count(*) AS n FROM bulk_job_item
				WHERE job_id = ? AND status IN ('SKIPPED', 'FAILED')
				GROUP BY reason ORDER BY reason""")
				.param(jobId)
				.query((rs, n) -> counts.put(rs.getString("reason"), rs.getLong("n")))
				.list();
		return counts;
	}

	List<ItemRow> items(long jobId, String status, int page, int size) {
		return jdbc.sql("""
				SELECT i.product_id, p.name, p.ean, p.category_id, p.status AS product_status, i.status, i.reason
				FROM bulk_job_item i JOIN product p ON p.id = i.product_id
				WHERE i.job_id = :jobId AND (CAST(:status AS varchar) IS NULL OR i.status = :status)
				ORDER BY i.product_id
				LIMIT :limit OFFSET :offset""")
				.param("jobId", jobId)
				.param("status", status)
				.param("limit", size)
				.param("offset", (long) page * size)
				.query((rs, n) -> new ItemRow(rs.getLong("product_id"), rs.getString("name"), rs.getString("ean"),
						rs.getLong("category_id"), ProductStatus.valueOf(rs.getString("product_status")),
						rs.getString("status"), rs.getString("reason")))
				.list();
	}

	long countItems(long jobId, String status) {
		return jdbc.sql("""
				SELECT count(*) FROM bulk_job_item
				WHERE job_id = :jobId AND (CAST(:status AS varchar) IS NULL OR status = :status)""")
				.param("jobId", jobId)
				.param("status", status)
				.query(Long.class).single();
	}

	private static JobRow job(ResultSet rs, int rowNum) throws SQLException {
		return new JobRow(rs.getLong("id"), BulkJobStatus.valueOf(rs.getString("status")), rs.getLong("attribute_id"),
				BulkOperation.valueOf(rs.getString("operation")), rs.getString("payload"), rs.getString("selection"),
				rs.getInt("total"), rs.getInt("processed"), rs.getInt("updated"), rs.getInt("unchanged"),
				rs.getInt("skipped"), rs.getInt("failed"), rs.getString("error"), instant(rs, "created_at"),
				instant(rs, "started_at"), instant(rs, "finished_at"));
	}

	private static Instant instant(ResultSet rs, String column) throws SQLException {
		Timestamp ts = rs.getTimestamp(column);
		return ts == null ? null : ts.toInstant();
	}
}

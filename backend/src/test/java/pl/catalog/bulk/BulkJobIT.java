package pl.catalog.bulk;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.UnsupportedEncodingException;
import java.time.Instant;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import com.jayway.jsonpath.JsonPath;

import pl.catalog.AbstractIntegrationTest;
import pl.catalog.TestData;
import pl.catalog.attribute.AttributeType;
import pl.catalog.category.CategoryTreeCache;

/**
 * Bulk change end to end: submit over HTTP, run the worker synchronously, check products and the
 * report. Not {@code @Transactional}: the worker commits chunk by chunk on its own connections.
 */
class BulkJobIT extends AbstractIntegrationTest {

	static final Instant T = Instant.parse("2026-11-01T10:00:00Z");

	@Autowired
	MockMvcTester mvc;

	@Autowired
	JdbcClient jdbc;

	@Autowired
	CategoryTreeCache cache;

	@Autowired
	BulkJobWorker worker;

	TestData data;
	long books;
	long electronics;
	long author;
	long publisher;
	long znak;
	long other;
	// Książki: autor (TEXT, required), wydawnictwo (DICTIONARY, required). Elektronika: no such attributes.
	long activeZnak; // ACTIVE, author + Znak            → SET Znak: UNCHANGED, CLEAR: WOULD_BREAK_ACTIVE
	long activeOther; // ACTIVE, author + Inne           → SET Znak: UPDATED,   CLEAR: WOULD_BREAK_ACTIVE
	long draftOther; // DRAFT, no author, Inne (1/2)     → SET Znak: UPDATED,   CLEAR: UPDATED (0/2)
	long draftNoPublisher; // DRAFT, author only (1/2)   → SET Znak: UPDATED, now complete 2/2, still DRAFT
	long laptop; // Elektronika                          → SKIPPED NOT_APPLICABLE

	@BeforeEach
	void setUp() {
		data = new TestData(jdbc);
		books = data.category("Książki", null);
		electronics = data.category("Elektronika", null);
		author = data.attribute("autor", AttributeType.TEXT, false);
		publisher = data.attribute("wydawnictwo", AttributeType.DICTIONARY, false);
		data.link(books, author, true);
		data.link(books, publisher, true);
		znak = data.dictionaryEntry(publisher, "Znak");
		other = data.dictionaryEntry(publisher, "Inne");

		activeZnak = data.product("5901234123457", "Lalka", books, "ACTIVE", 2, 2, T);
		data.textValue(activeZnak, author, "Prus");
		data.dictionaryValue(activeZnak, publisher, znak);
		activeOther = data.product("5901234123464", "Faraon", books, "ACTIVE", 2, 2, T);
		data.textValue(activeOther, author, "Prus");
		data.dictionaryValue(activeOther, publisher, other);
		draftOther = data.product("5909876543210", "Bez autora", books, "DRAFT", 1, 2, T);
		data.dictionaryValue(draftOther, publisher, other);
		draftNoPublisher = data.product("5900000000017", "Bez wydawcy", books, "DRAFT", 1, 2, T);
		data.textValue(draftNoPublisher, author, "Orzeszkowa");
		laptop = data.product("5900000000024", "Laptop", electronics, "DRAFT", 0, 0, T);
		cache.refresh();
	}

	@AfterEach
	void cleanUp() {
		new TestData(jdbc).deleteAll();
		cache.refresh();
	}

	MvcTestResult submit(String json) {
		return mvc.post().uri("/api/bulk-jobs").contentType(MediaType.APPLICATION_JSON).content(json).exchange();
	}

	static long id(MvcTestResult result) {
		try {
			return ((Number) JsonPath.read(result.getResponse().getContentAsString(), "$.id")).longValue();
		} catch (UnsupportedEncodingException e) {
			throw new IllegalStateException(e);
		}
	}

	Map<String, Object> product(long id) {
		return jdbc.sql("""
				SELECT status, required_filled || '/' || required_total AS completeness, version,
				       (SELECT string_agg(coalesce(e.value, v.value_text), ',' ORDER BY v.attribute_id, v.position)
				        FROM product_attribute_value v LEFT JOIN dictionary_entry e ON e.id = v.dictionary_entry_id
				        WHERE v.product_id = p.id) AS vals
				FROM product p WHERE id = ?""").param(id).query().singleRow();
	}

	@Test
	void setOnAllMatchingProductsUpdatesSkipsAndReports() {
		MvcTestResult submitted = submit("""
				{"selection": {"type": "FILTER", "filter": {}}, "attributeId": %d, "operation": "SET", "values": [%d]}"""
				.formatted(publisher, znak));

		assertThat(submitted).hasStatus(202)
				.bodyJson().isLenientlyEqualTo("""
						{"status": "QUEUED", "operation": "SET", "attributeName": "wydawnictwo", "total": 5, "processed": 0,
						 "values": [%d], "dictionaryEntries": [{"id": %d, "value": "Znak"}],
						 "selection": {"type": "FILTER", "filter": {}}}""".formatted(znak, znak));
		long jobId = id(submitted);
		assertThat(submitted.getResponse().getHeader(HttpHeaders.LOCATION)).isEqualTo("/api/bulk-jobs/" + jobId);

		assertThat(worker.runOnce()).isTrue();
		assertThat(worker.runOnce()).isFalse(); // queue empty

		assertThat(mvc.get().uri("/api/bulk-jobs/{id}", jobId))
				.bodyJson().isLenientlyEqualTo("""
						{"status": "DONE", "total": 5, "processed": 5, "updated": 3, "unchanged": 1, "skipped": 1,
						 "failed": 0, "reasons": {"NOT_APPLICABLE": 1}}""");

		assertThat(product(activeZnak)).containsEntry("version", 0L); // unchanged: not written
		assertThat(product(activeOther)).containsEntry("vals", "Prus,Znak").containsEntry("version", 1L);
		assertThat(product(draftOther)).containsEntry("vals", "Znak").containsEntry("completeness", "1/2");
		// Now complete, but bulk change never publishes.
		assertThat(product(draftNoPublisher)).containsEntry("vals", "Orzeszkowa,Znak")
				.containsEntry("completeness", "2/2").containsEntry("status", "DRAFT");
		assertThat(product(laptop)).containsEntry("version", 0L);

		assertThat(mvc.get().uri("/api/bulk-jobs/{id}/items?status=SKIPPED", jobId))
				.bodyJson().isLenientlyEqualTo("""
						{"total": 1, "items": [{"productId": %d, "name": "Laptop", "categoryPath": "Elektronika",
						 "status": "SKIPPED", "reason": "NOT_APPLICABLE"}]}""".formatted(laptop));
	}

	@Test
	void clearSkipsActiveProductsWhereTheAttributeIsRequired() {
		long jobId = id(submit("""
				{"selection": {"type": "IDS", "ids": [%d, %d, %d, 999999]}, "attributeId": %d, "operation": "CLEAR"}"""
				.formatted(activeZnak, activeOther, draftOther, publisher)));

		worker.runOnce();

		assertThat(mvc.get().uri("/api/bulk-jobs/{id}", jobId))
				.bodyJson().isLenientlyEqualTo("""
						{"status": "DONE", "total": 3, "updated": 1, "skipped": 2, "reasons": {"WOULD_BREAK_ACTIVE": 2},
						 "selection": {"type": "IDS", "count": 4}}""");
		assertThat(product(activeZnak)).containsEntry("vals", "Prus,Znak").containsEntry("status", "ACTIVE");
		assertThat(product(draftOther)).containsEntry("vals", null).containsEntry("completeness", "0/2");
	}

	@Test
	void selectionIsASnapshotTakenAtSubmit() {
		long jobId = id(submit("""
				{"selection": {"type": "FILTER", "filter": {"categoryId": %d, "status": "DRAFT"}},
				 "attributeId": %d, "operation": "SET", "values": [%d]}""".formatted(books, publisher, znak)));
		long addedLater = data.product("5901111111116", "Nowy szkic", books, "DRAFT", 0, 2, T);

		worker.runOnce();

		assertThat(mvc.get().uri("/api/bulk-jobs/{id}", jobId))
				.bodyJson().isLenientlyEqualTo("""
						{"total": 2, "updated": 2,
						 "selection": {"type": "FILTER", "filter": {"categoryId": %d, "status": "DRAFT"}}}""".formatted(books));
		assertThat(product(addedLater)).containsEntry("vals", null);
	}

	@Test
	void resumesAJobWhoseWorkerStoppedAndLeavesLiveOnesAlone() {
		long live = id(submit("""
				{"selection": {"type": "IDS", "ids": [%d]}, "attributeId": %d, "operation": "SET", "values": [%d]}"""
				.formatted(draftOther, publisher, znak)));
		long abandoned = id(submit("""
				{"selection": {"type": "IDS", "ids": [%d]}, "attributeId": %d, "operation": "SET", "values": [%d]}"""
				.formatted(draftNoPublisher, publisher, znak)));
		jdbc.sql("UPDATE bulk_job SET status = 'RUNNING', heartbeat_at = now() WHERE id = ?").param(live).update();
		jdbc.sql("UPDATE bulk_job SET status = 'RUNNING', heartbeat_at = now() - interval '5 minutes' WHERE id = ?")
				.param(abandoned).update();

		assertThat(worker.runOnce()).isTrue();
		assertThat(worker.runOnce()).isFalse();

		assertThat(jdbc.sql("SELECT id, status FROM bulk_job ORDER BY id").query().listOfRows())
				.extracting(row -> row.get("status")).containsExactly("RUNNING", "DONE");
	}

	@Test
	void aProductThatCannotBeChangedFailsAloneAndTheRestOfItsChunkIsApplied() {
		// Inconsistent data (e.g. imported): ACTIVE without a publisher. Any change makes the aggregate
		// recompute completeness and refuse "ACTIVE but incomplete", which rolls back the whole chunk.
		long broken = data.product("5902222222229", "Niespójny", books, "ACTIVE", 0, 0, T);
		data.textValue(broken, author, "Ktoś");
		long jobId = id(submit("""
				{"selection": {"type": "IDS", "ids": [%d, %d]}, "attributeId": %d, "operation": "SET", "values": ["Nowy autor"]}"""
				.formatted(activeOther, broken, author)));

		worker.runOnce();

		assertThat(mvc.get().uri("/api/bulk-jobs/{id}", jobId))
				.bodyJson().isLenientlyEqualTo("""
						{"status": "DONE", "total": 2, "updated": 1, "failed": 1, "reasons": {"ERROR": 1}}""");
		assertThat(product(activeOther)).containsEntry("vals", "Nowy autor,Inne");
		assertThat(product(broken)).containsEntry("vals", "Ktoś").containsEntry("version", 0L);
	}

	@Test
	void rejectsInvalidRequestsWithoutCreatingAJob() {
		assertThat(submit("""
				{"selection": {"type": "FILTER"}, "attributeId": %d, "operation": "SET", "values": []}""".formatted(publisher)))
				.hasStatus(422).bodyJson().isLenientlyEqualTo("""
						{"errors": [{"field": "values", "code": "REQUIRED"}]}""");
		assertThat(submit("""
				{"selection": {"type": "FILTER"}, "attributeId": %d, "operation": "SET", "values": ["Znak"]}""".formatted(publisher)))
				.hasStatus(422).bodyJson().isLenientlyEqualTo("""
						{"errors": [{"field": "values", "code": "INVALID_VALUE"}]}""");
		assertThat(submit("""
				{"selection": {"type": "FILTER"}, "attributeId": %d, "operation": "CLEAR", "values": [%d]}""".formatted(publisher, znak)))
				.hasStatus(422).bodyJson().isLenientlyEqualTo("""
						{"errors": [{"field": "values", "code": "NOT_ALLOWED"}]}""");
		assertThat(submit("""
				{"selection": {"type": "FILTER", "filter": {"categoryId": 999999}}, "attributeId": %d, "operation": "CLEAR"}"""
				.formatted(publisher)))
				.hasStatus(422).bodyJson().isLenientlyEqualTo("""
						{"errors": [{"field": "selection", "code": "UNKNOWN_CATEGORY"}]}""");
		assertThat(submit("""
				{"selection": {"type": "FILTER", "filter": {"q": "nie ma takiego"}}, "attributeId": %d, "operation": "CLEAR"}"""
				.formatted(publisher)))
				.hasStatus(422).bodyJson().isLenientlyEqualTo("""
						{"errors": [{"field": "selection", "code": "EMPTY_SELECTION"}]}""");
		assertThat(submit("""
				{"selection": {"type": "IDS", "ids": []}, "operation": "CLEAR"}"""))
				.hasStatus(422).bodyJson().isLenientlyEqualTo("""
						{"errors": [{"field": "attributeId", "code": "REQUIRED"}, {"field": "selection", "code": "EMPTY_SELECTION"}]}""");

		assertThat(jdbc.sql("SELECT count(*) FROM bulk_job").query(Long.class).single()).isZero();
		assertThat(mvc.get().uri("/api/bulk-jobs/999999")).hasStatus(404);
		assertThat(mvc.get().uri("/api/bulk-jobs/1/items?status=WRONG")).hasStatus(400);
	}
}

package pl.catalog.dictionary;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.UnsupportedEncodingException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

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
 * POST /api/attributes/{id}/dictionary-entries: inline add without duplicates.
 *
 * <p>Not {@code @Transactional}: the concurrency test needs requests that really commit on separate
 * connections. Tables are emptied after each test.
 */
class DictionaryAddApiIT extends AbstractIntegrationTest {

	@Autowired
	MockMvcTester mvc;

	@Autowired
	JdbcClient jdbc;

	@Autowired
	CategoryTreeCache cache;

	long publisher;
	long color;
	long pages;

	@BeforeEach
	void setUp() {
		TestData data = new TestData(jdbc);
		publisher = data.attribute("wydawnictwo", AttributeType.DICTIONARY, false);
		color = data.attribute("kolor", AttributeType.DICTIONARY, true);
		pages = data.attribute("liczba_stron", AttributeType.NUMBER, false);
		data.dictionaryEntry(publisher, "Znak");
		cache.refresh();
	}

	@AfterEach
	void cleanUp() {
		jdbc.sql("TRUNCATE dictionary_entry, attribute CASCADE").update();
		cache.refresh();
	}

	MvcTestResult add(long attributeId, String value) {
		return mvc.post().uri("/api/attributes/{id}/dictionary-entries", attributeId)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"value\": \"" + value + "\"}")
				.exchange();
	}

	long count(long attributeId) {
		return jdbc.sql("SELECT count(*) FROM dictionary_entry WHERE attribute_id = ?").param(attributeId)
				.query(Long.class).single();
	}

	static long id(MvcTestResult result) {
		try {
			return ((Number) JsonPath.read(result.getResponse().getContentAsString(), "$.id")).longValue();
		} catch (UnsupportedEncodingException e) {
			throw new IllegalStateException(e);
		}
	}

	@Test
	void newValueIsStoredCleanedAndReturnedAs201() {
		MvcTestResult result = add(publisher, "  Nowa \\t  Era ");

		assertThat(result).hasStatus(201)
				.bodyJson().isLenientlyEqualTo("""
						{"attributeId": %d, "value": "Nowa Era"}""".formatted(publisher));
		assertThat(result.getResponse().getHeader(HttpHeaders.LOCATION)).isEqualTo("/api/dictionary-entries/" + id(result));
		// Immediately searchable, e.g. by the autocomplete that offered "+ Dodaj".
		assertThat(mvc.get().uri("/api/attributes/{id}/dictionary-entries?q=nowa", publisher))
				.bodyJson().extractingPath("$.items[0].value").isEqualTo("Nowa Era");
	}

	@Test
	void existingValueDifferingInCaseOrSpacingIsReturnedAs200() {
		long znak = jdbc.sql("SELECT id FROM dictionary_entry WHERE value = 'Znak'").query(Long.class).single();

		for (String variant : List.of("Znak", "znak", "  ZNAK  ")) {
			assertThat(add(publisher, variant)).hasStatusOk()
					.bodyJson().isLenientlyEqualTo("""
							{"id": %d, "value": "Znak"}""".formatted(znak));
		}
		assertThat(count(publisher)).isEqualTo(1);
		// Polish letters compare case-insensitively too.
		assertThat(add(publisher, "Łódź")).hasStatus(201);
		assertThat(add(publisher, "ŁÓDŹ")).hasStatusOk();
	}

	@Test
	void dictionariesAreSeparatePerAttribute() {
		assertThat(add(color, "Znak")).hasStatus(201);
		assertThat(count(publisher)).isEqualTo(1);
		assertThat(count(color)).isEqualTo(1);
	}

	@Test
	void concurrentAddsOfOneValueCreateExactlyOneEntry() throws Exception {
		List<String> variants = List.of("Nowa Era", "nowa era", " NOWA  ERA ", "Nowa era");
		int clients = 8;
		CountDownLatch start = new CountDownLatch(1);
		List<MvcTestResult> results = new ArrayList<>();
		try (var pool = Executors.newFixedThreadPool(clients)) {
			List<Future<MvcTestResult>> futures = new ArrayList<>();
			for (int i = 0; i < clients; i++) {
				String value = variants.get(i % variants.size());
				futures.add(pool.submit(() -> {
					start.await();
					return add(publisher, value);
				}));
			}
			start.countDown();
			for (var future : futures) {
				results.add(future.get());
			}
		}

		assertThat(results).extracting(r -> r.getResponse().getStatus())
				.containsOnly(200, 201).filteredOn(s -> s == 201).hasSize(1);
		assertThat(results).extracting(DictionaryAddApiIT::id).containsOnly(id(results.getFirst()));
		assertThat(count(publisher)).isEqualTo(2); // Znak + Nowa Era
	}

	@Test
	void rejectsBlankOrTooLongValuesAndNonDictionaryAttributes() {
		assertThat(add(publisher, "   ")).hasStatus(422)
				.bodyJson().isLenientlyEqualTo("""
						{"code": "VALIDATION_FAILED", "errors": [{"field": "value", "code": "REQUIRED"}]}""");
		assertThat(add(publisher, "x".repeat(301))).hasStatus(422)
				.bodyJson().isLenientlyEqualTo("""
						{"errors": [{"field": "value", "code": "TOO_LONG"}]}""");
		assertThat(add(pages, "12")).hasStatus(400)
				.bodyJson().isLenientlyEqualTo("""
						{"code": "NOT_A_DICTIONARY_ATTRIBUTE"}""");
		assertThat(add(999999, "x")).hasStatus(404);
	}
}

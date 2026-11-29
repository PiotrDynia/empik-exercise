package pl.catalog.product;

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
 * POST / PUT / GET /api/products/{id}: validation, completeness, the ACTIVE rule, category change
 * and optimistic locking.
 *
 * <p>Not {@code @Transactional}: every request commits, as in production, so version increments and
 * flushes really happen (a shared test transaction would serve later requests from the same
 * persistence context). Tables are emptied after each test.
 */
class ProductWriteApiIT extends AbstractIntegrationTest {

	@Autowired
	MockMvcTester mvc;

	@Autowired
	JdbcClient jdbc;

	@Autowired
	CategoryTreeCache cache;

	long books;
	long electronics;
	long author;
	long publisher;
	long pages;
	long power;
	long znak;

	@BeforeEach
	void setUp() {
		TestData data = new TestData(jdbc);
		books = data.category("Książki", null);
		long literature = data.category("Literatura", books);
		electronics = data.category("Elektronika", null);
		author = data.attribute("autor", AttributeType.TEXT, true);
		publisher = data.attribute("wydawnictwo", AttributeType.DICTIONARY, false);
		pages = data.attribute("liczba_stron", AttributeType.NUMBER, false);
		power = data.attribute("moc", AttributeType.NUMBER, false);
		data.link(books, author, true);
		data.link(books, publisher, true);
		data.link(literature, pages, false);
		data.link(electronics, power, true);
		znak = data.dictionaryEntry(publisher, "Znak");
		books = literature; // products go to the leaf; author and publisher are inherited
		cache.refresh();
	}

	@AfterEach
	void cleanUp() {
		jdbc.sql("TRUNCATE product_attribute_value, product, dictionary_entry, category_attribute, attribute, category")
				.update();
		cache.refresh();
	}

	String book(String status, String ean) {
		return """
				{"ean": "%s", "name": "Lalka", "categoryId": %d, "status": "%s",
				 "attributes": [
				   {"attributeId": %d, "values": ["Bolesław Prus", "Redaktor"]},
				   {"attributeId": %d, "values": [%d]},
				   {"attributeId": %d, "values": [420.50]}
				 ]}""".formatted(ean, books, status, author, publisher, znak, pages);
	}

	MvcTestResult post(String json) {
		return mvc.post().uri("/api/products").contentType(MediaType.APPLICATION_JSON).content(json).exchange();
	}

	MvcTestResult put(long id, String ifMatch, String json) {
		var request = mvc.put().uri("/api/products/{id}", id).contentType(MediaType.APPLICATION_JSON).content(json);
		if (ifMatch != null) {
			request.header(HttpHeaders.IF_MATCH, ifMatch);
		}
		return request.exchange();
	}

	static long id(MvcTestResult result) {
		return ((Number) JsonPath.read(body(result), "$.id")).longValue();
	}

	static String body(MvcTestResult result) {
		try {
			return result.getResponse().getContentAsString();
		} catch (UnsupportedEncodingException e) {
			throw new IllegalStateException(e);
		}
	}

	@Test
	void createsActiveProductAndReadsItBackWithETag() {
		MvcTestResult created = post(book("ACTIVE", "5901234123457"));

		assertThat(created).hasStatus(201).hasHeader(HttpHeaders.ETAG, "\"0\"");
		long id = id(created);
		assertThat(created.getResponse().getHeader(HttpHeaders.LOCATION)).isEqualTo("/api/products/" + id);

		assertThat(mvc.get().uri("/api/products/{id}", id))
				.hasStatusOk()
				.hasHeader(HttpHeaders.ETAG, "\"0\"")
				.bodyJson().isLenientlyEqualTo("""
						{"ean": "5901234123457", "name": "Lalka", "categoryPath": "Książki > Literatura",
						 "status": "ACTIVE", "requiredFilled": 2, "requiredTotal": 2, "version": 0,
						 "attributes": [
						   {"attributeId": %d, "values": ["Bolesław Prus", "Redaktor"]},
						   {"attributeId": %d, "values": [%d]},
						   {"attributeId": %d, "values": [420.5]}
						 ],
						 "dictionaryEntries": [{"id": %d, "attributeId": %d, "value": "Znak"}]}"""
						.formatted(author, publisher, znak, pages, znak, publisher));
	}

	@Test
	void incompleteProductCanBeSavedAsDraftButNotPublished() {
		String incomplete = """
				{"ean": "5901234123457", "name": "Lalka", "categoryId": %d, "status": "%s",
				 "attributes": [{"attributeId": %d, "values": ["Prus"]}]}""";

		assertThat(post(incomplete.formatted(books, "ACTIVE", author)))
				.hasStatus(422)
				.bodyJson().isLenientlyEqualTo("""
						{"code": "VALIDATION_FAILED", "errors": [
						  {"field": "status", "code": "INCOMPLETE_FOR_ACTIVE"},
						  {"field": "attributes.%d", "code": "REQUIRED_FOR_ACTIVE"}
						]}""".formatted(publisher));

		assertThat(post(incomplete.formatted(books, "DRAFT", author)))
				.hasStatus(201)
				.bodyJson().isLenientlyEqualTo("""
						{"status": "DRAFT", "requiredFilled": 1, "requiredTotal": 2}""");
		assertThat(jdbc.sql("SELECT required_filled || '/' || required_total FROM product").query(String.class).single())
				.isEqualTo("1/2");
	}

	@Test
	void eanMustBeValidAndUnique() {
		assertThat(post(book("DRAFT", "5901234123457"))).hasStatus(201);

		assertThat(post(book("DRAFT", "5901234123457")))
				.hasStatus(422)
				.bodyJson().isLenientlyEqualTo("""
						{"errors": [{"field": "ean", "code": "EAN_TAKEN"}]}""");
		assertThat(post(book("DRAFT", "5901234123458")))
				.hasStatus(422)
				.bodyJson().isLenientlyEqualTo("""
						{"errors": [{"field": "ean", "code": "INVALID_EAN"}]}""");
	}

	@Test
	void updateRequiresTheCurrentVersionAndReturnsTheNextOne() {
		long id = id(post(book("ACTIVE", "5901234123457")));
		String fewerAuthors = book("ACTIVE", "5901234123457").replace("\"Bolesław Prus\", \"Redaktor\"", "\"B. Prus\"");

		assertThat(put(id, null, fewerAuthors)).hasStatus(428)
				.bodyJson().isLenientlyEqualTo("""
						{"code": "IF_MATCH_REQUIRED"}""");

		assertThat(put(id, "\"0\"", fewerAuthors))
				.hasStatusOk()
				.hasHeader(HttpHeaders.ETAG, "\"1\"")
				.bodyJson().satisfies(json -> {
					assertThat(json).extractingPath("$.version").isEqualTo(1);
					// attributes are ordered by id; author is the first
					assertThat(json).extractingPath("$.attributes[0].values").isEqualTo(List.of("B. Prus"));
				});
		assertThat(jdbc.sql("SELECT count(*) FROM product_attribute_value WHERE attribute_id = ?").param(author)
				.query(Long.class).single()).isEqualTo(1);

		// A second client still holding version 0: conflict, with the current state to compare against.
		assertThat(put(id, "\"0\"", book("DRAFT", "5901234123457")))
				.hasStatus(409)
				.bodyJson().satisfies(json -> {
					assertThat(json).isLenientlyEqualTo("""
							{"code": "VERSION_CONFLICT", "current": {"id": %d, "version": 1, "status": "ACTIVE"}}"""
							.formatted(id));
					assertThat(json).extractingPath("$.current.attributes[0].values").isEqualTo(List.of("B. Prus"));
				});
		assertThat(jdbc.sql("SELECT status FROM product").query(String.class).single()).isEqualTo("ACTIVE");
	}

	@Test
	void concurrentSavesOfTheSameVersionLetExactlyOneWin() throws Exception {
		long id = id(post(book("DRAFT", "5901234123457")));
		int clients = 8;
		var start = new CountDownLatch(1);
		try (var pool = Executors.newFixedThreadPool(clients)) {
			List<Future<Integer>> statuses = new ArrayList<>();
			for (int i = 0; i < clients; i++) {
				String json = book("DRAFT", "5901234123457").replace("\"Lalka\"", "\"Lalka " + i + "\"");
				statuses.add(pool.submit(() -> {
					start.await();
					return put(id, "\"0\"", json).getResponse().getStatus();
				}));
			}
			start.countDown();
			List<Integer> results = new ArrayList<>();
			for (var status : statuses) {
				results.add(status.get());
			}
			// Losers are caught either by the version check after loading or, if they loaded before
			// the winner committed, by UPDATE ... WHERE version = 0 matching no row. Both give 409.
			assertThat(results).containsOnly(200, 409).filteredOn(s -> s == 200).hasSize(1);
		}
		assertThat(jdbc.sql("SELECT version FROM product WHERE id = ?").param(id).query(Long.class).single())
				.isEqualTo(1);
	}

	@Test
	void categoryChangeDropsValuesTheNewCategoryDoesNotDefine() {
		long id = id(post(book("ACTIVE", "5901234123457")));
		String toElectronics = """
				{"ean": "5901234123457", "name": "Lalka", "categoryId": %d, "status": "%s",
				 "attributes": [%s]}""";

		// ACTIVE in a category where it would be incomplete ("moc" is required there): rejected.
		assertThat(put(id, "\"0\"", toElectronics.formatted(electronics, "ACTIVE", "")))
				.hasStatus(422)
				.bodyJson().isLenientlyEqualTo("""
						{"errors": [{"field": "status", "code": "INCOMPLETE_FOR_ACTIVE"},
						            {"field": "attributes.%d", "code": "REQUIRED_FOR_ACTIVE"}]}""".formatted(power));
		// Sending an attribute of the old category is an error, not a silent drop.
		assertThat(put(id, "\"0\"", toElectronics.formatted(electronics, "DRAFT",
				"{\"attributeId\": %d, \"values\": [\"Prus\"]}".formatted(author))))
				.hasStatus(422)
				.bodyJson().isLenientlyEqualTo("""
						{"errors": [{"field": "attributes.%d", "code": "NOT_IN_CATEGORY"}]}""".formatted(author));

		assertThat(put(id, "\"0\"", toElectronics.formatted(electronics, "DRAFT",
				"{\"attributeId\": %d, \"values\": [2000]}".formatted(power))))
				.hasStatusOk()
				.bodyJson().isLenientlyEqualTo("""
						{"categoryPath": "Elektronika", "status": "DRAFT", "requiredFilled": 1, "requiredTotal": 1,
						 "attributes": [{"attributeId": %d, "values": [2000]}], "dictionaryEntries": []}""".formatted(power));
		assertThat(jdbc.sql("SELECT attribute_id FROM product_attribute_value").query(Long.class).list())
				.containsExactly(power);
	}

	@Test
	void unknownProductIs404() {
		assertThat(mvc.get().uri("/api/products/999999")).hasStatus(404);
		assertThat(put(999999, "\"0\"", book("DRAFT", "5901234123457"))).hasStatus(404);
	}
}

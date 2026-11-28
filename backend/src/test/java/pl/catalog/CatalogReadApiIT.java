package pl.catalog;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.transaction.AfterTransaction;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.transaction.annotation.Transactional;

import pl.catalog.attribute.AttributeType;
import pl.catalog.category.CategoryTreeCache;

/** Categories, attributes and dictionary search over HTTP, against real Postgres. */
@Transactional
class CatalogReadApiIT extends AbstractIntegrationTest {

	@Autowired
	MockMvcTester mvc;

	@Autowired
	JdbcClient jdbc;

	@Autowired
	CategoryTreeCache cache;

	long books;
	long literature;
	long crime;
	long electronics;
	long author;
	long pages;
	long publisher;

	@BeforeEach
	void setUp() {
		TestData data = new TestData(jdbc);
		books = data.category("Książki", null);
		literature = data.category("Literatura", books);
		crime = data.category("Kryminał", literature);
		data.category("Fantastyka", literature);
		electronics = data.category("Elektronika", null);
		author = data.attribute("autor", AttributeType.TEXT, true);
		pages = data.attribute("liczba_stron", AttributeType.NUMBER, false);
		publisher = data.attribute("wydawnictwo", AttributeType.DICTIONARY, false);
		data.link(books, author, true);
		data.link(books, publisher, true);
		data.link(literature, pages, false);
		cache.refresh();
	}

	@AfterTransaction
	void reloadCacheAfterRollback() {
		cache.refresh();
	}

	@Test
	void treeIsNestedAndSortedInPolishOrder() {
		assertThat(mvc.get().uri("/api/categories/tree"))
				.hasStatusOk()
				.bodyJson()
				.isLenientlyEqualTo("""
						[
						  {"name": "Elektronika", "children": []},
						  {"name": "Książki", "children": [
						    {"name": "Literatura", "children": [
						      {"name": "Fantastyka", "children": []},
						      {"name": "Kryminał", "children": []}
						    ]}
						  ]}
						]""");
	}

	@Test
	void categoryAttributesIncludeInheritedOnesWithTheirOrigin() {
		assertThat(mvc.get().uri("/api/categories/{id}/attributes", crime))
				.hasStatusOk()
				.bodyJson()
				.isLenientlyEqualTo("""
						{
						  "path": "Książki > Literatura > Kryminał",
						  "requiredCount": 2,
						  "attributes": [
						    {"code": "autor", "type": "TEXT", "multiValued": true, "required": true,
						     "inherited": true, "definedInCategoryName": "Książki"},
						    {"code": "wydawnictwo", "type": "DICTIONARY", "required": true,
						     "inherited": true, "definedInCategoryName": "Książki"},
						    {"code": "liczba_stron", "type": "NUMBER", "required": false,
						     "inherited": true, "definedInCategoryName": "Literatura"}
						  ]
						}""");

		assertThat(mvc.get().uri("/api/categories/{id}/attributes", literature))
				.bodyJson().extractingPath("$.attributes[2].inherited").isEqualTo(false);
	}

	@Test
	void unknownCategoryIsA404ProblemDetail() {
		assertThat(mvc.get().uri("/api/categories/{id}/attributes", 999_999))
				.hasStatus(404)
				.hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
				.bodyJson().extractingPath("$.code").isEqualTo("NOT_FOUND");
	}

	@Test
	void attributesCanBeFilteredByType() {
		assertThat(mvc.get().uri("/api/attributes?type=DICTIONARY"))
				.hasStatusOk()
				.bodyJson().extractingPath("$[*].code").asArray().containsExactly("wydawnictwo");
		assertThat(mvc.get().uri("/api/attributes"))
				.bodyJson().extractingPath("$[*].name").asArray()
				.containsExactly("autor", "liczba_stron", "wydawnictwo");
	}

	@Test
	void dictionarySearchRanksPrefixThenWordStartThenContains() {
		TestData data = new TestData(jdbc);
		data.dictionaryEntry(publisher, "Aznak");
		data.dictionaryEntry(publisher, "Wydawnictwo Znak");
		data.dictionaryEntry(publisher, "Znak");
		data.dictionaryEntry(publisher, "Inne");

		assertThat(mvc.get().uri("/api/attributes/{id}/dictionary-entries?q={q}", publisher, "  ZNAK "))
				.hasStatusOk()
				.bodyJson()
				.isLenientlyEqualTo("""
						{"items": [{"value": "Znak"}, {"value": "Wydawnictwo Znak"}, {"value": "Aznak"}],
						 "hasMore": false}""");
	}

	@Test
	void dictionarySearchTreatsWildcardsLiterally() {
		long material = new TestData(jdbc).attribute("sklad", AttributeType.DICTIONARY, false);
		TestData data = new TestData(jdbc);
		data.dictionaryEntry(material, "100% bawełna");
		data.dictionaryEntry(material, "1000 bawełna");
		cache.refresh();

		assertThat(mvc.get().uri("/api/attributes/{id}/dictionary-entries?q={q}", material, "100%"))
				.bodyJson().extractingPath("$.items[*].value").asArray().containsExactly("100% bawełna");
	}

	@Test
	void dictionarySearchLimitsResultsAndReportsMore() {
		TestData data = new TestData(jdbc);
		for (int i = 1; i <= 5; i++) {
			data.dictionaryEntry(publisher, "Oficyna " + i);
		}

		assertThat(mvc.get().uri("/api/attributes/{id}/dictionary-entries?q=oficyna&limit=3", publisher))
				.bodyJson()
				.isLenientlyEqualTo("""
						{"items": [{"value": "Oficyna 1"}, {"value": "Oficyna 2"}, {"value": "Oficyna 3"}],
						 "hasMore": true}""");
		// Empty query: first entries alphabetically.
		assertThat(mvc.get().uri("/api/attributes/{id}/dictionary-entries?limit=2", publisher))
				.bodyJson().extractingPath("$.items[*].value").asArray().containsExactly("Oficyna 1", "Oficyna 2");
	}

	@Test
	void dictionarySearchRejectsInvalidRequests() {
		assertThat(mvc.get().uri("/api/attributes/{id}/dictionary-entries", pages))
				.hasStatus(400)
				.bodyJson().extractingPath("$.code").isEqualTo("NOT_A_DICTIONARY_ATTRIBUTE");
		assertThat(mvc.get().uri("/api/attributes/{id}/dictionary-entries", 999_999)).hasStatus(404);
		assertThat(mvc.get().uri("/api/attributes/{id}/dictionary-entries?limit=500", publisher)).hasStatus(400);
	}

	@Test
	void dictionaryEntryCanBeFetchedById() {
		long znak = new TestData(jdbc).dictionaryEntry(publisher, "Znak");

		assertThat(mvc.get().uri("/api/dictionary-entries/{id}", znak))
				.hasStatusOk()
				.bodyJson().isLenientlyEqualTo("{\"value\": \"Znak\"}");
		assertThat(mvc.get().uri("/api/dictionary-entries/{id}", 999_999)).hasStatus(404);
	}
}

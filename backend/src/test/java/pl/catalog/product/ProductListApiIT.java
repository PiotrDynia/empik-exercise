package pl.catalog.product;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.transaction.AfterTransaction;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.transaction.annotation.Transactional;

import pl.catalog.AbstractIntegrationTest;
import pl.catalog.TestData;
import pl.catalog.attribute.AttributeType;
import pl.catalog.category.CategoryTreeCache;

/** GET /api/products: search, filters, sorting and paging against real Postgres. */
@Transactional
class ProductListApiIT extends AbstractIntegrationTest {

	static final Instant T = Instant.parse("2026-11-01T10:00:00Z");

	@Autowired
	MockMvcTester mvc;

	@Autowired
	JdbcClient jdbc;

	@Autowired
	CategoryTreeCache cache;

	long books;
	long crime;
	long electronics;
	long znak;
	long other;

	@BeforeEach
	void setUp() {
		TestData data = new TestData(jdbc);
		books = data.category("Książki", null);
		long literature = data.category("Literatura", books);
		crime = data.category("Kryminał", literature);
		electronics = data.category("Elektronika", null);
		long publisher = data.attribute("wydawnictwo", AttributeType.DICTIONARY, false);
		znak = data.dictionaryEntry(publisher, "Znak");
		other = data.dictionaryEntry(publisher, "Inne");

		// name, EAN, category, status, completeness, modified (minutes after T)
		long lalka = data.product("5901234123457", "Lalka", crime, "ACTIVE", 3, 3, T.plusSeconds(60 * 5));
		long lodka = data.product("5901234123464", "Łódka podwodna", books, "DRAFT", 1, 3, T.plusSeconds(60 * 4));
		long atlas = data.product("5909876543210", "Atlas świata", crime, "DRAFT", 0, 3, T.plusSeconds(60 * 3));
		data.product("5900000000017", "Laptop 15%", electronics, "ACTIVE", 0, 0, T.plusSeconds(60 * 2));
		data.product("5900000000024", "Ćma i lampa", electronics, "DRAFT", 0, 2, T.plusSeconds(60));
		data.dictionaryValue(lalka, publisher, znak);
		data.dictionaryValue(atlas, publisher, znak);
		data.dictionaryValue(lodka, publisher, other);
		cache.refresh();
	}

	@AfterTransaction
	void reloadCacheAfterRollback() {
		cache.refresh();
	}

	@Test
	void defaultsToMostRecentlyModifiedFirstWithPathAndCompleteness() {
		assertThat(mvc.get().uri("/api/products"))
				.hasStatusOk()
				.bodyJson()
				.isLenientlyEqualTo("""
						{
						  "page": 0, "size": 50, "total": 5, "totalPages": 1,
						  "items": [
						    {"name": "Lalka", "ean": "5901234123457", "categoryPath": "Książki > Literatura > Kryminał",
						     "status": "ACTIVE", "requiredFilled": 3, "requiredTotal": 3, "updatedAt": "2026-11-01T10:05:00Z"},
						    {"name": "Łódka podwodna"}, {"name": "Atlas świata"}, {"name": "Laptop 15%"}, {"name": "Ćma i lampa"}
						  ]
						}""");
	}

	@Test
	void sortsByNameInPolishOrderBothWays() {
		assertThat(mvc.get().uri("/api/products?sort=name,asc"))
				.bodyJson().extractingPath("$.items[*].name").asArray()
				.containsExactly("Atlas świata", "Ćma i lampa", "Lalka", "Laptop 15%", "Łódka podwodna");
		assertThat(mvc.get().uri("/api/products?sort=name,desc"))
				.bodyJson().extractingPath("$.items[0].name").isEqualTo("Łódka podwodna");
		assertThat(mvc.get().uri("/api/products?sort=updatedAt,asc"))
				.bodyJson().extractingPath("$.items[0].name").isEqualTo("Ćma i lampa");
	}

	@Test
	void searchesNameFragmentCaseInsensitivelyAndWildcardsLiterally() {
		assertThat(mvc.get().uri("/api/products?q=LAMP"))
				.bodyJson().extractingPath("$.items[*].name").asArray().containsExactly("Ćma i lampa");
		assertThat(mvc.get().uri("/api/products?q=  łódka   pod "))
				.bodyJson().extractingPath("$.items[*].name").asArray().containsExactly("Łódka podwodna");
		assertThat(mvc.get().uri("/api/products?q=15%"))
				.bodyJson().extractingPath("$.items[*].name").asArray().containsExactly("Laptop 15%");
	}

	@Test
	void searchesByFullEanOrEanPrefix() {
		assertThat(mvc.get().uri("/api/products?q=5909876543210"))
				.bodyJson().extractingPath("$.items[*].name").asArray().containsExactly("Atlas świata");
		assertThat(mvc.get().uri("/api/products?q=59012341&sort=name,asc"))
				.bodyJson().extractingPath("$.items[*].name").asArray().containsExactly("Lalka", "Łódka podwodna");
	}

	@Test
	void categoryFilterIncludesSubcategories() {
		assertThat(mvc.get().uri("/api/products?categoryId={id}&sort=name,asc", books))
				.bodyJson().extractingPath("$.items[*].name").asArray()
				.containsExactly("Atlas świata", "Lalka", "Łódka podwodna");
		assertThat(mvc.get().uri("/api/products?categoryId={id}", crime))
				.bodyJson().extractingPath("$.total").isEqualTo(2);
	}

	@Test
	void filtersByStatusAndByDictionaryValue() {
		assertThat(mvc.get().uri("/api/products?status=ACTIVE&sort=name,asc"))
				.bodyJson().extractingPath("$.items[*].name").asArray().containsExactly("Lalka", "Laptop 15%");
		assertThat(mvc.get().uri("/api/products?entryId={id}&sort=name,asc", znak))
				.bodyJson().extractingPath("$.items[*].name").asArray().containsExactly("Atlas świata", "Lalka");
	}

	@Test
	void combinesFiltersWithAnd() {
		assertThat(mvc.get().uri("/api/products?categoryId={c}&status=DRAFT&entryId={e}", books, znak))
				.bodyJson().extractingPath("$.items[*].name").asArray().containsExactly("Atlas świata");
	}

	@Test
	void paginatesWithTotals() {
		assertThat(mvc.get().uri("/api/products?sort=name,asc&size=2&page=1"))
				.bodyJson()
				.isLenientlyEqualTo("""
						{"page": 1, "size": 2, "total": 5, "totalPages": 3,
						 "items": [{"name": "Lalka"}, {"name": "Laptop 15%"}]}""");
		assertThat(mvc.get().uri("/api/products?size=2&page=7"))
				.bodyJson().isLenientlyEqualTo("{\"items\": [], \"total\": 5}");
	}

	@Test
	void rejectsInvalidParameters() {
		assertThat(mvc.get().uri("/api/products?sort=price,asc"))
				.hasStatus(400).bodyJson().extractingPath("$.code").isEqualTo("INVALID_SORT");
		assertThat(mvc.get().uri("/api/products?categoryId=999999"))
				.hasStatus(400).bodyJson().extractingPath("$.code").isEqualTo("UNKNOWN_CATEGORY");
		assertThat(mvc.get().uri("/api/products?size=500")).hasStatus(400);
		assertThat(mvc.get().uri("/api/products?status=PUBLISHED")).hasStatus(400);
	}
}

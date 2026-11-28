package pl.catalog.product;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import jakarta.persistence.EntityManager;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;

import pl.catalog.AbstractIntegrationTest;
import pl.catalog.TestData;
import pl.catalog.attribute.AttributeType;
import pl.catalog.product.AttributeValue.Bool;
import pl.catalog.product.AttributeValue.DictionaryRef;
import pl.catalog.product.AttributeValue.Number;
import pl.catalog.product.AttributeValue.Text;

/** The JPA mapping of the product aggregate against the real schema. */
@Transactional
class ProductPersistenceIT extends AbstractIntegrationTest {

	@Autowired
	ProductRepository products;

	@Autowired
	EntityManager em;

	@Autowired
	JdbcClient jdbc;

	long category;
	long author;
	long pages;
	long hardcover;
	long publisher;
	long znak;

	@BeforeEach
	void setUp() {
		TestData data = new TestData(jdbc);
		category = data.category("Książki", null);
		author = data.attribute("autor", AttributeType.TEXT, true);
		pages = data.attribute("liczba_stron", AttributeType.NUMBER, false);
		hardcover = data.attribute("twarda_oprawa", AttributeType.BOOLEAN, false);
		publisher = data.attribute("wydawnictwo", AttributeType.DICTIONARY, false);
		znak = data.dictionaryEntry(publisher, "Znak");
	}

	@Test
	void savesAndLoadsProductWithAllValueTypes() {
		Instant now = Instant.parse("2026-11-28T12:00:00Z");
		Product product = new Product("5901234123457", "Lalka", category, now);
		product.replaceValues(author, List.of(new Text("Bolesław Prus"), new Text("Redaktor")), now);
		product.replaceValues(pages, List.of(new Number(new BigDecimal("688"))), now);
		product.replaceValues(hardcover, List.of(new Bool(true)), now);
		product.replaceValues(publisher, List.of(new DictionaryRef(znak)), now);
		long id = products.saveAndFlush(product).getId();
		em.clear();

		Product loaded = products.findWithValuesById(id).orElseThrow();

		assertThat(loaded.getName()).isEqualTo("Lalka");
		assertThat(loaded.getStatus()).isEqualTo(ProductStatus.DRAFT);
		assertThat(loaded.valuesByAttribute()).containsExactlyInAnyOrderEntriesOf(java.util.Map.of(
				author, List.of(new Text("Bolesław Prus"), new Text("Redaktor")),
				pages, List.<AttributeValue>of(new Number(new BigDecimal("688.0000"))),
				hardcover, List.<AttributeValue>of(new Bool(true)),
				publisher, List.<AttributeValue>of(new DictionaryRef(znak))));
	}

	@Test
	void replacingValuesInPlaceDoesNotViolateUniquePositionsAndBumpsVersion() {
		Instant t0 = Instant.parse("2026-11-28T12:00:00Z");
		Product product = new Product("5901234123457", "Lalka", category, t0);
		product.replaceValues(author, List.of(new Text("A"), new Text("B"), new Text("C")), t0);
		long id = products.saveAndFlush(product).getId();
		long versionAfterInsert = product.getVersion();

		// Only values change: the root must still get a new version (optimistic locking).
		product.replaceValues(author, List.of(new Text("X"), new Text("B")), t0.plusSeconds(60));
		products.saveAndFlush(product);
		em.clear();

		Product loaded = products.findWithValuesById(id).orElseThrow();
		assertThat(loaded.valuesByAttribute().get(author)).containsExactly(new Text("X"), new Text("B"));
		assertThat(loaded.getVersion()).isGreaterThan(versionAfterInsert);
		assertThat(loaded.getUpdatedAt()).isEqualTo(t0.plusSeconds(60));
	}

	@Test
	void findsByEan() {
		products.saveAndFlush(new Product("5901234123457", "Lalka", category, Instant.now()));

		assertThat(products.findByEan("5901234123457")).isPresent();
		assertThat(products.findByEan("5900000000000")).isEmpty();
	}
}

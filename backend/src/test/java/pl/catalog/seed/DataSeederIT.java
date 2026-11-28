package pl.catalog.seed;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;

import pl.catalog.AbstractIntegrationTest;
import pl.catalog.product.ProductRepository;

/** COPY-based seeding against real Postgres, with a small data set. Rolled back after the test. */
@Transactional
class DataSeederIT extends AbstractIntegrationTest {

	static final SeedProperties SMALL = new SeedProperties(true, 7, 8, 60, 6, 80, 2_000, 1_500, 0.65);

	@Autowired
	DataSeeder seeder;

	@Autowired
	JdbcClient jdbc;

	@Autowired
	ProductRepository products;

	@Test
	void seedsEmptyDatabaseOnceAndTheDataSatisfiesAllConstraints() {
		assertThat(seeder.seedIfEmpty(SMALL)).isTrue();

		assertThat(count("category")).isEqualTo(60);
		assertThat(count("attribute")).isEqualTo(80);
		assertThat(count("product")).isEqualTo(1_500);
		assertThat(count("dictionary_entry")).isGreaterThan(2_000);
		assertThat(count("product_attribute_value")).isGreaterThan(1_500 * 10L);
		// Every row passed the schema's CHECKs and FKs during COPY (ACTIVE => complete, one value
		// column, dictionary entry of the right attribute...). Spot-check the invariant anyway:
		assertThat(jdbc.sql("SELECT count(*) FROM product WHERE status = 'ACTIVE' AND required_filled <> required_total")
				.query(Long.class).single()).isZero();

		// Second call: data exists, nothing happens.
		assertThat(seeder.seedIfEmpty(SMALL)).isFalse();
		assertThat(count("product")).isEqualTo(1_500);
	}

	@Test
	void indexesAndConstraintsSuspendedForTheBulkLoadAreRestoredIdentically() {
		List<String> before = schemaObjects();

		seeder.seedIfEmpty(SMALL);

		assertThat(schemaObjects()).isEqualTo(before).isNotEmpty();
	}

	@Test
	void sequencesContinueAfterSeededIdsSoNewRowsDoNotCollide() {
		seeder.seedIfEmpty(SMALL);

		long nextCategory = jdbc.sql("INSERT INTO category (name) VALUES ('Nowa kategoria') RETURNING id")
				.query(Long.class).single();
		assertThat(nextCategory).isGreaterThan(60);

		// Hibernate's pooled sequence for products must hand out an id above the seeded ones.
		var product = new pl.catalog.product.Product("5909999999993", "Nowy produkt", nextCategory, java.time.Instant.now());
		assertThat(products.saveAndFlush(product).getId()).isGreaterThan(1_500);
	}

	/** Every constraint and index definition of the bulk-loaded tables. */
	private List<String> schemaObjects() {
		return jdbc.sql("""
				SELECT conrelid::regclass || ' ' || conname || ' ' || pg_get_constraintdef(oid)
				FROM pg_constraint WHERE conrelid IN ('product'::regclass, 'product_attribute_value'::regclass)
				UNION ALL
				SELECT pg_get_indexdef(indexrelid)
				FROM pg_index WHERE indrelid IN ('product'::regclass, 'product_attribute_value'::regclass)
				ORDER BY 1""").query(String.class).list();
	}

	private long count(String table) {
		return jdbc.sql("SELECT count(*) FROM " + table).query(Long.class).single();
	}
}

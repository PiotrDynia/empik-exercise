package pl.catalog.seed;

import java.sql.Connection;
import java.sql.SQLException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

import javax.sql.DataSource;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DataSourceUtils;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import pl.catalog.category.CategoryAttributeLink;
import pl.catalog.category.CategoryTreeCache;
import pl.catalog.product.AttributeValue;
import pl.catalog.seed.GeneratedCatalog.DictionaryEntryRow;
import pl.catalog.seed.GeneratedCatalog.GeneratedAttribute;
import pl.catalog.seed.ProductGenerator.GeneratedProduct;
import pl.catalog.seed.ProductGenerator.Value;

/**
 * Fills an empty database with a production-like data set on startup.
 *
 * <ul>
 *   <li><b>Atomic:</b> everything runs in one transaction. A crash halfway leaves an empty database,
 *       and the next start simply seeds again.</li>
 *   <li><b>Safe with several instances:</b> a transaction-scoped advisory lock serializes concurrent
 *       starts, and the "is it empty?" check happens after taking the lock.</li>
 *   <li><b>Fast:</b> rows are streamed with COPY. Products and their values are written in two
 *       passes over a deterministic generator, so memory use stays flat.</li>
 *   <li><b>Startup order:</b> runs before the app reports readiness, so docker compose starts the
 *       frontend only once the data is there.</li>
 * </ul>
 */
@Component
public class DataSeeder implements ApplicationRunner {

	private static final Logger log = LoggerFactory.getLogger(DataSeeder.class);
	private static final long ADVISORY_LOCK_KEY = 0x5EED_CA7AL;

	private final SeedProperties props;
	private final DataSource dataSource;
	private final JdbcClient jdbc;
	private final TransactionTemplate transactionTemplate;
	private final CategoryTreeCache categoryTreeCache;

	DataSeeder(SeedProperties props, DataSource dataSource, JdbcClient jdbc, TransactionTemplate transactionTemplate,
			CategoryTreeCache categoryTreeCache) {
		this.props = props;
		this.dataSource = dataSource;
		this.jdbc = jdbc;
		this.transactionTemplate = transactionTemplate;
		this.categoryTreeCache = categoryTreeCache;
	}

	@Override
	public void run(ApplicationArguments args) {
		if (!props.enabled()) {
			log.info("Data seeding disabled (catalog.seed.enabled=false)");
			return;
		}
		Boolean seeded = transactionTemplate.execute(status -> seedIfEmpty(props));
		if (Boolean.TRUE.equals(seeded)) {
			categoryTreeCache.refresh();
		}
	}

	/**
	 * Seeds with {@code settings} unless the catalog already has data. Must run inside a
	 * transaction (the advisory lock and atomicity rely on it).
	 *
	 * @return true if data was generated
	 */
	public boolean seedIfEmpty(SeedProperties settings) {
		if (!TransactionSynchronizationManager.isActualTransactionActive()) {
			throw new IllegalStateException("seedIfEmpty must run inside a transaction");
		}
		jdbc.sql("SELECT 1 FROM pg_advisory_xact_lock(?)").param(ADVISORY_LOCK_KEY).query(Integer.class).single();
		boolean hasData = jdbc.sql("SELECT EXISTS (SELECT 1 FROM category)").query(Boolean.class).single();
		if (hasData) {
			log.info("Catalog already contains data, skipping seeding");
			return false;
		}
		try {
			seed(settings);
		} catch (SQLException e) {
			throw new IllegalStateException("Seeding failed", e);
		}
		return true;
	}

	private void seed(SeedProperties settings) throws SQLException {
		log.info("Seeding catalog: {} categories, {} attributes, {} products (seed {})...",
				settings.categories(), settings.attributes(), settings.products(), settings.randomSeed());
		long start = System.nanoTime();
		Connection connection = DataSourceUtils.getConnection(dataSource); // the transaction's connection

		GeneratedCatalog catalog = new CatalogStructureGenerator(settings).generate();
		writeStructure(connection, catalog);
		long structureDone = System.nanoTime();

		// Bulk-load products and values without secondary indexes/FKs, then build them once.
		BulkLoadIndexes suspended = BulkLoadIndexes.suspend(jdbc, "product_attribute_value", "product");
		ProductGenerator generator = new ProductGenerator(settings, catalog, Instant.now().truncatedTo(ChronoUnit.SECONDS));
		long productRows = writeProducts(connection, generator, settings.products());
		long productsDone = System.nanoTime();

		long valueRows = writeValues(connection, generator, settings.products());
		long valuesDone = System.nanoTime();

		jdbc.sql("SET LOCAL maintenance_work_mem = '256MB'").update(); // memory for index builds (sorts)
		suspended.restore();
		long indexesDone = System.nanoTime();

		alignSequences();
		jdbc.sql("ANALYZE").update(); // fresh planner statistics for the first queries
		long end = System.nanoTime();

		log.info("Seeded {} categories, {} attributes, {} dictionary entries, {} products, {} attribute values "
				+ "({} per product) in {} s [structure {} s, products {} s, values {} s, indexes+constraints {} s, "
				+ "sequences+analyze {} s]",
				catalog.categories().size(), catalog.attributes().size(), catalog.dictionaryEntries().size(),
				productRows, valueRows, String.format("%.1f", (double) valueRows / productRows),
				seconds(start, end), seconds(start, structureDone), seconds(structureDone, productsDone),
				seconds(productsDone, valuesDone), seconds(valuesDone, indexesDone), seconds(indexesDone, end));
	}

	private void writeStructure(Connection connection, GeneratedCatalog catalog) throws SQLException {
		PgCopyWriter categories = PgCopyWriter.open(connection, "category (id, parent_id, name)");
		for (var c : catalog.categories()) {
			categories.row(c.id(), c.parentId(), c.name());
		}
		categories.finish();

		PgCopyWriter attributes = PgCopyWriter.open(connection, "attribute (id, code, name, type, multi_valued)");
		for (GeneratedAttribute ga : catalog.attributes()) {
			var a = ga.attribute();
			attributes.row(a.id(), a.code(), a.name(), a.type().name(), a.multiValued());
		}
		attributes.finish();

		PgCopyWriter links = PgCopyWriter.open(connection, "category_attribute (category_id, attribute_id, required)");
		for (CategoryAttributeLink link : catalog.links()) {
			links.row(link.categoryId(), link.attributeId(), link.required());
		}
		links.finish();

		PgCopyWriter entries = PgCopyWriter.open(connection, "dictionary_entry (id, attribute_id, value)");
		for (DictionaryEntryRow e : catalog.dictionaryEntries()) {
			entries.row(e.id(), e.attributeId(), e.value());
		}
		entries.finish();
	}

	private long writeProducts(Connection connection, ProductGenerator generator, int count) throws SQLException {
		PgCopyWriter products = PgCopyWriter.open(connection, "product (id, ean, name, category_id, status, "
				+ "required_total, required_filled, version, created_at, updated_at)");
		for (int i = 0; i < count; i++) {
			GeneratedProduct p = generator.generate(i);
			products.row(p.id(), p.ean(), p.name(), p.categoryId(), p.status().name(), p.requiredTotal(),
					p.requiredFilled(), 0, p.createdAt(), p.updatedAt());
		}
		return products.finish();
	}

	private long writeValues(Connection connection, ProductGenerator generator, int count) throws SQLException {
		PgCopyWriter values = PgCopyWriter.open(connection, "product_attribute_value (id, product_id, attribute_id, "
				+ "position, value_text, value_number, value_bool, dictionary_entry_id)");
		long valueId = 1;
		for (int i = 0; i < count; i++) {
			GeneratedProduct p = generator.generate(i); // same product as in the first pass
			for (Value v : p.values()) {
				Object text = null, number = null, bool = null, entry = null;
				switch (v.value()) {
					case AttributeValue.Text t -> text = t.value();
					case AttributeValue.Number n -> number = n.value().toPlainString();
					case AttributeValue.Bool b -> bool = b.value();
					case AttributeValue.DictionaryRef d -> entry = d.entryId();
				}
				values.row(valueId++, p.id(), v.attributeId(), v.position(), text, number, bool, entry);
			}
		}
		return values.finish();
	}

	/** Rows were inserted with explicit ids; move the sequences past them. */
	private void alignSequences() {
		for (String table : new String[] {"category", "attribute", "dictionary_entry"}) {
			jdbc.sql("SELECT setval(pg_get_serial_sequence('" + table + "', 'id'), (SELECT max(id) FROM " + table + "))")
					.query(Long.class).single();
		}
		// INCREMENT BY 50 sequences used by Hibernate's pooled optimizer: after setval(max), the next
		// nextval returns max + 50 and Hibernate hands out (max, max + 50], so no id is reused.
		jdbc.sql("SELECT setval('product_seq', (SELECT max(id) FROM product))").query(Long.class).single();
		jdbc.sql("SELECT setval('product_attribute_value_seq', (SELECT max(id) FROM product_attribute_value))")
				.query(Long.class).single();
	}

	private static String seconds(long fromNanos, long toNanos) {
		return String.format("%.1f", (toNanos - fromNanos) / 1e9);
	}
}

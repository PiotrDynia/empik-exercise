package pl.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;

import pl.catalog.attribute.AttributeType;

/**
 * The invariants the database enforces on its own, independently of application code.
 * Each test runs in a transaction that is rolled back.
 */
@Transactional
class SchemaConstraintsIT extends AbstractIntegrationTest {

	@Autowired
	JdbcClient jdbc;

	TestData data;
	long category;
	long publisher;
	long colour;

	@BeforeEach
	void setUp() {
		data = new TestData(jdbc);
		category = data.category("Książki", null);
		publisher = data.attribute("wydawnictwo", AttributeType.DICTIONARY, false);
		colour = data.attribute("kolor", AttributeType.DICTIONARY, false);
	}

	@Test
	void activeProductMustBeComplete() {
		assertThatThrownBy(() -> jdbc.sql("""
				INSERT INTO product (ean, name, category_id, status, required_total, required_filled)
				VALUES ('5901234123457', 'Niekompletny', ?, 'ACTIVE', 9, 7)""").param(category).update())
				.isInstanceOf(DataIntegrityViolationException.class)
				.hasMessageContaining("ck_product_active_complete");
	}

	@Test
	void eanIsUnique() {
		data.product("5901234123457", "Pierwszy", category);

		assertThatThrownBy(() -> data.product("5901234123457", "Drugi", category))
				.isInstanceOf(DataIntegrityViolationException.class)
				.hasMessageContaining("uq_product_ean");
	}

	@Test
	void attributeValueHasExactlyOneValueColumn() {
		long product = data.product("5901234123457", "Produkt", category);
		long textAttr = data.attribute("opis", AttributeType.TEXT, false);

		assertThatThrownBy(() -> jdbc.sql("""
				INSERT INTO product_attribute_value (product_id, attribute_id, value_text, value_bool)
				VALUES (?, ?, 'tekst', true)""").params(product, textAttr).update())
				.isInstanceOf(DataIntegrityViolationException.class)
				.hasMessageContaining("ck_pav_exactly_one_value");
	}

	@Test
	void dictionaryValueMustBelongToTheSameAttribute() {
		long product = data.product("5901234123457", "Produkt", category);
		long red = data.dictionaryEntry(colour, "Czerwony");

		// A colour entry stored as the product's publisher.
		assertThatThrownBy(() -> jdbc.sql("""
				INSERT INTO product_attribute_value (product_id, attribute_id, dictionary_entry_id)
				VALUES (?, ?, ?)""").params(product, publisher, red).update())
				.isInstanceOf(DataIntegrityViolationException.class)
				.hasMessageContaining("fk_pav_dictionary_entry_of_attribute");
	}

	@Test
	void dictionaryRejectsDuplicatesIgnoringCaseAndWhitespace() {
		data.dictionaryEntry(publisher, "Wydawnictwo Znak");

		assertThatThrownBy(() -> data.dictionaryEntry(publisher, "  wydawnictwo   ZNAK "))
				.isInstanceOf(DataIntegrityViolationException.class)
				.hasMessageContaining("uq_dictionary_entry_value");
	}

	@Test
	void sameDictionaryValueIsAllowedForDifferentAttributes() {
		data.dictionaryEntry(publisher, "Inny");

		assertThat(data.dictionaryEntry(colour, "Inny")).isPositive();
	}

	@Test
	void siblingCategoryNamesAreUniqueAlsoAmongRoots() {
		assertThatThrownBy(() -> data.category("Książki", null))
				.isInstanceOf(DataIntegrityViolationException.class)
				.hasMessageContaining("uq_category_sibling_name");
	}

	@Test
	void productNamesSortInPolishAlphabeticalOrder() {
		List<String> names = List.of("Łódka", "Lampa", "Zegar", "Ćma", "Cebula", "Ąkwarium", "Atlas");
		for (int i = 0; i < names.size(); i++) {
			data.product("59000000000%02d".formatted(i), names.get(i), category);
		}

		List<String> sorted = jdbc.sql("SELECT name FROM product ORDER BY name").query(String.class).list();

		assertThat(sorted).containsExactly("Atlas", "Ąkwarium", "Cebula", "Ćma", "Lampa", "Łódka", "Zegar");
	}
}

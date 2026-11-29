package pl.catalog.product;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import pl.catalog.attribute.Attribute;
import pl.catalog.attribute.AttributeType;
import pl.catalog.category.Category;
import pl.catalog.category.CategoryAttributeLink;
import pl.catalog.category.CategoryTree;
import pl.catalog.common.FieldViolation;
import pl.catalog.product.AttributeValue.Bool;
import pl.catalog.product.AttributeValue.DictionaryRef;
import pl.catalog.product.AttributeValue.Number;
import pl.catalog.product.AttributeValue.Text;
import pl.catalog.product.ProductRequest.AttributeInput;

class ProductValidatorTest {

	static final JsonMapper JSON = JsonMapper.builder().enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS).build();

	// Książki(1) [autor: TEXT multi, required; wydawnictwo: DICTIONARY, required]
	//   > Literatura(2) [liczba_stron: NUMBER; twarda_oprawa: BOOLEAN]
	// Elektronika(10) [moc: NUMBER, required]
	static final long BOOKS = 1, LITERATURE = 2, ELECTRONICS = 10;
	static final long AUTHOR = 100, PUBLISHER = 101, PAGES = 102, HARDCOVER = 103, POWER = 104;
	static final long ZNAK = 5000, RED_COLOR = 6000; // RED_COLOR belongs to another attribute's dictionary

	static final CategoryTree TREE = CategoryTree.build(
			List.of(new Category(BOOKS, null, "Książki"), new Category(LITERATURE, BOOKS, "Literatura"),
					new Category(ELECTRONICS, null, "Elektronika")),
			List.of(new Attribute(AUTHOR, "autor", "Autor", AttributeType.TEXT, true),
					new Attribute(PUBLISHER, "wydawnictwo", "Wydawnictwo", AttributeType.DICTIONARY, false),
					new Attribute(PAGES, "liczba_stron", "Liczba stron", AttributeType.NUMBER, false),
					new Attribute(HARDCOVER, "twarda_oprawa", "Twarda oprawa", AttributeType.BOOLEAN, false),
					new Attribute(POWER, "moc", "Moc", AttributeType.NUMBER, false)),
			List.of(new CategoryAttributeLink(BOOKS, AUTHOR, true), new CategoryAttributeLink(BOOKS, PUBLISHER, true),
					new CategoryAttributeLink(LITERATURE, PAGES, false),
					new CategoryAttributeLink(LITERATURE, HARDCOVER, false),
					new CategoryAttributeLink(ELECTRONICS, POWER, true)));

	static final ProductValidator.DictionaryOwners DICTIONARY = ids -> Map.of(ZNAK, PUBLISHER, RED_COLOR, 999L);

	static AttributeInput attr(long attributeId, String... jsonValues) {
		List<JsonNode> values = JSON.readValue("[" + String.join(",", jsonValues) + "]", new TypeReference<>() {
		});
		return new AttributeInput(attributeId, values);
	}

	static ProductRequest request(long categoryId, ProductStatus status, AttributeInput... attributes) {
		return new ProductRequest(" 5901234123457 ", "  Lalka ", categoryId, status, Arrays.asList(attributes));
	}

	static ProductValidator.Result validate(ProductRequest request) {
		return ProductValidator.validate(request, TREE, DICTIONARY);
	}

	static List<String> errors(ProductValidator.Result result) {
		return result.violations().stream().map(v -> v.field() + ":" + v.code()).toList();
	}

	@Test
	void acceptsAndCleansAValidActiveProductWithInheritedAttributes() {
		var result = validate(request(LITERATURE, ProductStatus.ACTIVE,
				attr(AUTHOR, "\" Bolesław Prus \"", "\"Redaktor\""),
				attr(PUBLISHER, String.valueOf(ZNAK)),
				attr(PAGES, "\"420.50\""),
				attr(HARDCOVER, "false")));

		assertThat(result.violations()).isEmpty();
		var product = result.product().orElseThrow();
		assertThat(product.ean()).isEqualTo("5901234123457");
		assertThat(product.name()).isEqualTo("Lalka");
		assertThat(product.values()).containsExactly(
				Map.entry(AUTHOR, List.of(new Text("Bolesław Prus"), new Text("Redaktor"))),
				Map.entry(PUBLISHER, List.of(new DictionaryRef(ZNAK))),
				Map.entry(PAGES, List.of(new Number(new BigDecimal("420.5")))),
				Map.entry(HARDCOVER, List.of(new Bool(false))));
		assertThat(product.completeness()).isEqualTo(new Completeness(2, 2, List.of()));
	}

	@Test
	void draftMayBeIncompleteAndCountsWhatIsFilled() {
		var result = validate(request(LITERATURE, ProductStatus.DRAFT, attr(AUTHOR, "\"Prus\""), attr(PAGES)));

		assertThat(result.violations()).isEmpty();
		var product = result.product().orElseThrow();
		assertThat(product.values()).containsOnlyKeys(AUTHOR); // empty list = no value
		assertThat(product.completeness()).isEqualTo(new Completeness(2, 1, List.of(PUBLISHER)));
	}

	@Test
	void activeNeedsEveryRequiredAttributeIncludingInheritedOnes() {
		// Blank text counts as no value.
		var result = validate(request(LITERATURE, ProductStatus.ACTIVE, attr(AUTHOR, "\"   \"")));

		assertThat(errors(result)).containsExactly(
				"status:INCOMPLETE_FOR_ACTIVE",
				"attributes.100:REQUIRED_FOR_ACTIVE",
				"attributes.101:REQUIRED_FOR_ACTIVE");
		assertThat(result.product()).isEmpty();
	}

	@Test
	void reportsAllBasicFieldErrorsAtOnce() {
		var result = validate(new ProductRequest("5901234123458", " ", null, null, null));

		assertThat(errors(result)).containsExactlyInAnyOrder(
				"ean:INVALID_EAN", "name:REQUIRED", "status:REQUIRED", "categoryId:REQUIRED");
		assertThat(result.ean()).isNull();
	}

	@Test
	void unknownCategoryStopsAttributeValidationButKeepsTheEanForTheUniquenessCheck() {
		var result = validate(request(77, ProductStatus.DRAFT, attr(AUTHOR, "1")));

		assertThat(errors(result)).containsExactly("categoryId:UNKNOWN_CATEGORY");
		assertThat(result.ean()).isEqualTo("5901234123457");
	}

	@Test
	void rejectsAttributesTheCategoryDoesNotDefine() {
		// "moc" belongs to Elektronika; the client must drop it when moving the product to Książki.
		var result = validate(request(BOOKS, ProductStatus.DRAFT, attr(POWER, "5")));

		assertThat(errors(result)).containsExactly("attributes.104:NOT_IN_CATEGORY");
	}

	@Test
	void rejectsValuesOfTheWrongTypeOrShape() {
		var result = validate(request(LITERATURE, ProductStatus.DRAFT,
				attr(AUTHOR, "42"),
				attr(PUBLISHER, "\"Znak\""),
				attr(PAGES, "1", "2"),
				attr(HARDCOVER, "\"tak\"")));

		assertThat(errors(result)).containsExactly(
				"attributes.100:INVALID_VALUE",
				"attributes.101:INVALID_VALUE",
				"attributes.102:NOT_MULTI_VALUED",
				"attributes.103:INVALID_VALUE");
	}

	@Test
	void rejectsNumbersThatDoNotFitTheColumn() {
		assertThat(errors(validate(request(LITERATURE, ProductStatus.DRAFT, attr(PAGES, "1.23456")))))
				.containsExactly("attributes.102:TOO_MANY_DECIMALS");
		assertThat(errors(validate(request(LITERATURE, ProductStatus.DRAFT, attr(PAGES, "1234567890123456")))))
				.containsExactly("attributes.102:NUMBER_OUT_OF_RANGE");
		assertThat(errors(validate(request(LITERATURE, ProductStatus.DRAFT, attr(PAGES, "\"abc\"")))))
				.containsExactly("attributes.102:INVALID_VALUE");
		// Trailing zeros beyond 4 decimals are fine; 1E+3 becomes plain 1000.
		var ok = validate(request(LITERATURE, ProductStatus.DRAFT, attr(PAGES, "1000.000000")));
		assertThat(ok.product().orElseThrow().values().get(PAGES)).containsExactly(new Number(new BigDecimal("1000")));
	}

	@Test
	void rejectsDuplicatesAndDictionaryEntriesOfAnotherAttribute() {
		assertThat(errors(validate(request(BOOKS, ProductStatus.DRAFT, attr(AUTHOR, "\"Prus\"", "\" Prus\"")))))
				.containsExactly("attributes.100:DUPLICATE_VALUE");
		assertThat(errors(validate(request(BOOKS, ProductStatus.DRAFT, attr(PUBLISHER, String.valueOf(RED_COLOR))))))
				.containsExactly("attributes.101:UNKNOWN_DICTIONARY_ENTRY");
		assertThat(errors(validate(request(BOOKS, ProductStatus.DRAFT, attr(PUBLISHER, "123456")))))
				.containsExactly("attributes.101:UNKNOWN_DICTIONARY_ENTRY");
		assertThat(errors(validate(request(BOOKS, ProductStatus.DRAFT, attr(AUTHOR, "\"a\""), attr(AUTHOR, "\"b\"")))))
				.containsExactly("attributes.100:DUPLICATE_ATTRIBUTE");
	}

	@Test
	void rejectsNullValuesAndOverlongInput() {
		List<JsonNode> withNull = new ArrayList<>();
		withNull.add(null);
		assertThat(errors(validate(request(BOOKS, ProductStatus.DRAFT, new AttributeInput(AUTHOR, withNull)))))
				.containsExactly("attributes.100:INVALID_VALUE");
		assertThat(errors(validate(request(BOOKS, ProductStatus.DRAFT, attr(AUTHOR, "\"" + "x".repeat(2001) + "\"")))))
				.containsExactly("attributes.100:TOO_LONG");
		var longName = new ProductRequest("5901234123457", "x".repeat(301), BOOKS, ProductStatus.DRAFT, List.of());
		assertThat(validate(longName).violations()).extracting(FieldViolation::code).containsExactly("TOO_LONG");
	}
}

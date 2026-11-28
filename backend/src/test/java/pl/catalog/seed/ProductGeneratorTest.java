package pl.catalog.seed;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;

import pl.catalog.category.CategoryTree;
import pl.catalog.category.EffectiveAttribute;
import pl.catalog.product.AttributeValue;
import pl.catalog.product.Ean13;
import pl.catalog.product.ProductStatus;
import pl.catalog.seed.ProductGenerator.GeneratedProduct;
import pl.catalog.seed.ProductGenerator.Value;

/** Distribution and consistency of generated products, on a sample of the full-size data set. */
class ProductGeneratorTest {

	static final Instant NOW = Instant.parse("2026-11-28T12:00:00Z");
	static final int SAMPLE = 20_000;

	final GeneratedCatalog catalog = new CatalogStructureGenerator(CatalogStructureGeneratorTest.FULL).generate();
	final CategoryTree tree = catalog.tree();
	final ProductGenerator generator = new ProductGenerator(CatalogStructureGeneratorTest.FULL, catalog, NOW);
	final List<GeneratedProduct> products = IntStream.range(0, SAMPLE).mapToObj(generator::generate).toList();

	@Test
	void averagesAbout20ValuesPerProduct() {
		double avg = products.stream().mapToInt(p -> p.values().size()).average().orElseThrow();

		assertThat(avg).isBetween(17.0, 23.0);
	}

	@Test
	void activeShareMatchesSettingAndActiveProductsAreComplete() {
		long active = products.stream().filter(p -> p.status() == ProductStatus.ACTIVE).count();

		assertThat((double) active / SAMPLE).isBetween(0.62, 0.68);
		assertThat(products).filteredOn(p -> p.status() == ProductStatus.ACTIVE)
				.allMatch(p -> p.requiredFilled() == p.requiredTotal());
		assertThat(products).filteredOn(p -> p.status() == ProductStatus.DRAFT)
				.anyMatch(p -> p.requiredFilled() < p.requiredTotal());
	}

	@Test
	void completenessCountersMatchTheValuesAndTheCategory() {
		for (GeneratedProduct p : products) {
			Set<Long> filledAttributes = new HashSet<>();
			p.values().forEach(v -> filledAttributes.add(v.attributeId()));
			List<EffectiveAttribute> effective = tree.effectiveAttributes(p.categoryId());

			long requiredFilled = effective.stream().filter(EffectiveAttribute::required)
					.filter(ea -> filledAttributes.contains(ea.attributeId())).count();
			assertThat(p.requiredTotal()).isEqualTo(tree.requiredCount(p.categoryId()));
			assertThat(p.requiredFilled()).isEqualTo((int) requiredFilled);
			// Values only for attributes the category actually has.
			assertThat(filledAttributes).allMatch(id -> tree.effectiveAttribute(p.categoryId(), id).isPresent());
		}
	}

	@Test
	void multipleValuesOnlyForMultiValuedAttributesAndDictionaryValuesFromOwnDictionary() {
		for (GeneratedProduct p : products) {
			Map<Long, Integer> countPerAttribute = new HashMap<>();
			for (Value v : p.values()) {
				countPerAttribute.merge(v.attributeId(), 1, Integer::sum);
				if (v.value() instanceof AttributeValue.DictionaryRef ref) {
					assertThat(catalog.dictionaryEntryIdsByAttribute().get(v.attributeId())).contains(ref.entryId());
				}
			}
			countPerAttribute.forEach((attributeId, count) -> {
				if (count > 1) {
					assertThat(tree.attribute(attributeId)).get().matches(a -> a.multiValued());
				}
			});
		}
	}

	@Test
	void eansAreValidUniqueAndPolish() {
		Set<String> eans = new HashSet<>();
		products.forEach(p -> {
			assertThat(Ean13.isValid(p.ean())).isTrue();
			assertThat(p.ean()).startsWith("590");
			assertThat(eans.add(p.ean())).isTrue();
		});
	}

	@Test
	void popularDictionaryValuesDominate() {
		long publisherId = catalog.attributes().stream()
				.filter(a -> a.attribute().code().equals("wydawnictwo")).findFirst().orElseThrow().attribute().id();
		long topPublisher = catalog.dictionaryEntryIdsByAttribute().get(publisherId)[0];
		long withPublisher = products.stream().filter(p -> p.values().stream().anyMatch(v -> v.attributeId() == publisherId)).count();
		long withTopPublisher = products.stream().filter(p -> p.values().stream()
				.anyMatch(v -> v.value().equals(new AttributeValue.DictionaryRef(topPublisher)))).count();

		// With 50k publishers a uniform pick would give the top one ~0.002 %; Zipf gives several percent.
		assertThat((double) withTopPublisher / withPublisher).isGreaterThan(0.03);
	}

	@Test
	void timestampsAreWithinTwoYearsAndCreatedBeforeUpdated() {
		assertThat(products).allSatisfy(p -> {
			assertThat(p.updatedAt()).isBetween(NOW.minus(Duration.ofDays(731)), NOW);
			assertThat(p.createdAt()).isBeforeOrEqualTo(p.updatedAt());
		});
	}

	@Test
	void generationIsDeterministicPerProduct() {
		assertThat(generator.generate(123)).isEqualTo(products.get(123));
	}
}

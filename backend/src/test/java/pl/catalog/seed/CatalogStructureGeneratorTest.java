package pl.catalog.seed;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;

import pl.catalog.attribute.AttributeType;
import pl.catalog.category.Category;
import pl.catalog.category.CategoryTree;
import pl.catalog.dictionary.DictionaryValues;
import pl.catalog.seed.GeneratedCatalog.DictionaryEntryRow;
import pl.catalog.seed.GeneratedCatalog.GeneratedAttribute;

/** The generated structure at full production size (no database needed, takes well under a second). */
class CatalogStructureGeneratorTest {

	static final SeedProperties FULL = new SeedProperties(true, 42, 8, 500, 6, 300, 50_000, 200_000, 0.65);

	final GeneratedCatalog catalog = new CatalogStructureGenerator(FULL).generate();
	final CategoryTree tree = catalog.tree();

	@Test
	void generatesRequestedNumberOfCategoriesWithinMaxDepth() {
		assertThat(catalog.categories()).hasSize(500);
		assertThat(tree.roots()).hasSize(8);

		Map<Integer, Long> perDepth = catalog.categories().stream()
				.collect(Collectors.groupingBy(c -> tree.depth(c.id()), Collectors.counting()));
		assertThat(perDepth.keySet()).allMatch(d -> d >= 1 && d <= 6);
		assertThat(perDepth).containsKey(6); // the tree actually reaches the maximum depth
	}

	@Test
	void siblingCategoryNamesAreUnique() {
		Map<Long, List<String>> namesByParent = catalog.categories().stream()
				.collect(Collectors.groupingBy(c -> c.parentId() == null ? 0L : c.parentId(),
						Collectors.mapping(Category::name, Collectors.toList())));

		namesByParent.values().forEach(names -> assertThat(names).doesNotHaveDuplicates());
	}

	@Test
	void generatesAttributesWithUniqueValidCodesAndARealisticTypeMix() {
		List<GeneratedAttribute> attributes = catalog.attributes();
		assertThat(attributes).hasSize(300);
		assertThat(attributes).extracting(a -> a.attribute().code())
				.doesNotHaveDuplicates()
				.allMatch(code -> code.matches("^[a-z][a-z0-9_]*$"));

		Map<AttributeType, Long> byType = attributes.stream()
				.collect(Collectors.groupingBy(a -> a.attribute().type(), Collectors.counting()));
		assertThat(byType.get(AttributeType.TEXT)).isBetween(90L, 150L);
		assertThat(byType.get(AttributeType.NUMBER)).isBetween(40L, 90L);
		assertThat(byType.get(AttributeType.BOOLEAN)).isBetween(15L, 50L);
		assertThat(byType.get(AttributeType.DICTIONARY)).isBetween(70L, 120L);
		assertThat(attributes).noneMatch(a -> a.attribute().type() == AttributeType.BOOLEAN && a.attribute().multiValued());
	}

	@Test
	void leafCategoriesHaveRoughly15To30EffectiveAttributesAboutAThirdRequired() {
		List<Category> leaves = catalog.categories().stream().filter(c -> tree.children(c.id()).isEmpty()).toList();

		double avgEffective = leaves.stream().mapToInt(c -> tree.effectiveAttributes(c.id()).size()).average().orElseThrow();
		double avgRequired = leaves.stream().mapToInt(c -> tree.requiredCount(c.id())).average().orElseThrow();

		assertThat(avgEffective).isBetween(18.0, 30.0);
		assertThat(avgRequired / avgEffective).isBetween(0.25, 0.45);
	}

	@Test
	void dictionariesAreUniqueUnderDatabaseNormalizationAndPublishersHave50kEntries() {
		Map<Long, List<DictionaryEntryRow>> byAttribute = catalog.dictionaryEntries().stream()
				.collect(Collectors.groupingBy(DictionaryEntryRow::attributeId));

		byAttribute.values().forEach(entries -> {
			Set<String> normalized = new HashSet<>();
			entries.forEach(e -> assertThat(normalized.add(DictionaryValues.normalize(e.value())))
					.as("duplicate dictionary value %s", e.value()).isTrue());
		});

		long publisherId = catalog.attributes().stream()
				.filter(a -> a.attribute().code().equals("wydawnictwo")).findFirst().orElseThrow().attribute().id();
		assertThat(byAttribute.get(publisherId)).hasSize(50_000);
		assertThat(catalog.dictionaryEntries()).extracting(DictionaryEntryRow::id).doesNotHaveDuplicates();
	}

	@Test
	void publisherIsRequiredForAllBooks() {
		long books = tree.roots().stream().filter(c -> c.name().equals("Książki")).findFirst().orElseThrow().id();
		long publisherId = catalog.attributes().stream()
				.filter(a -> a.attribute().code().equals("wydawnictwo")).findFirst().orElseThrow().attribute().id();

		assertThat(tree.subtreeIds(books)).allSatisfy(id ->
				assertThat(tree.effectiveAttribute(id, publisherId)).get().matches(ea -> ea.required()));
	}

	@Test
	void sameSeedGivesSameData() {
		GeneratedCatalog again = new CatalogStructureGenerator(FULL).generate();

		assertThat(again.categories()).isEqualTo(catalog.categories());
		assertThat(again.links()).isEqualTo(catalog.links());
		assertThat(again.dictionaryEntries()).isEqualTo(catalog.dictionaryEntries());
	}
}

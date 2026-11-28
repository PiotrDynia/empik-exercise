package pl.catalog.category;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import org.junit.jupiter.api.Test;

import pl.catalog.attribute.Attribute;
import pl.catalog.attribute.AttributeType;

class CategoryTreeTest {

	// Książki(1) > Literatura(2) > Kryminał(3)
	// Książki(1) > Poradniki(4)
	// Elektronika(10)
	static final List<Category> CATEGORIES = List.of(
			new Category(1, null, "Książki"),
			new Category(2, 1L, "Literatura"),
			new Category(3, 2L, "Kryminał"),
			new Category(4, 1L, "Poradniki"),
			new Category(10, null, "Elektronika"));

	static final Attribute AUTOR = new Attribute(100, "autor", "Autor", AttributeType.TEXT, true);
	static final Attribute WYDAWNICTWO = new Attribute(101, "wydawnictwo", "Wydawnictwo", AttributeType.DICTIONARY, false);
	static final Attribute LICZBA_STRON = new Attribute(102, "liczba_stron", "Liczba stron", AttributeType.NUMBER, false);
	static final Attribute KOLOR = new Attribute(103, "kolor", "Kolor", AttributeType.DICTIONARY, false);
	static final List<Attribute> ATTRIBUTES = List.of(AUTOR, WYDAWNICTWO, LICZBA_STRON, KOLOR);

	static final List<CategoryAttributeLink> LINKS = List.of(
			new CategoryAttributeLink(1, 101, true),
			new CategoryAttributeLink(1, 100, true),
			new CategoryAttributeLink(2, 102, false),
			// "kolor" reused in two separate branches: allowed
			new CategoryAttributeLink(4, 103, false),
			new CategoryAttributeLink(10, 103, true));

	final CategoryTree tree = CategoryTree.build(CATEGORIES, ATTRIBUTES, LINKS);

	@Test
	void buildsFullPathsAndDepth() {
		assertThat(tree.pathLabel(3)).isEqualTo("Książki > Literatura > Kryminał");
		assertThat(tree.pathNames(3)).containsExactly("Książki", "Literatura", "Kryminał");
		assertThat(tree.depth(1)).isEqualTo(1);
		assertThat(tree.depth(3)).isEqualTo(3);
	}

	@Test
	void subtreeContainsCategoryAndAllDescendants() {
		assertThat(tree.subtreeIds(1)).containsExactlyInAnyOrder(1L, 2L, 3L, 4L);
		assertThat(tree.subtreeIds(2)).containsExactlyInAnyOrder(2L, 3L);
		assertThat(tree.subtreeIds(3)).containsExactly(3L);
	}

	@Test
	void effectiveAttributesIncludeInheritedOnesFirst() {
		List<EffectiveAttribute> effective = tree.effectiveAttributes(3);

		// Inherited from Książki (sorted by name: Autor, Wydawnictwo), then from Literatura.
		assertThat(effective).extracting(EffectiveAttribute::attributeId).containsExactly(100L, 101L, 102L);
		assertThat(effective).extracting(EffectiveAttribute::definedInCategoryId).containsExactly(1L, 1L, 2L);
		assertThat(tree.requiredCount(3)).isEqualTo(2);
		assertThat(tree.effectiveAttribute(3, 102)).get().extracting(EffectiveAttribute::required).isEqualTo(false);
		assertThat(tree.effectiveAttribute(3, 103)).isEmpty();
	}

	@Test
	void sameAttributeCanBeReusedInSeparateBranchesWithDifferentRequiredFlag() {
		assertThat(tree.effectiveAttribute(4, 103)).get().extracting(EffectiveAttribute::required).isEqualTo(false);
		assertThat(tree.effectiveAttribute(10, 103)).get().extracting(EffectiveAttribute::required).isEqualTo(true);
	}

	@Test
	void sortsRootsAndChildrenInPolishAlphabeticalOrder() {
		List<Category> categories = List.of(
				new Category(1, null, "Łódki"),
				new Category(2, null, "Lampy"),
				new Category(3, null, "Zabawki"),
				new Category(4, null, "Ćwiczenia"),
				new Category(5, null, "Ceramika"));

		CategoryTree polish = CategoryTree.build(categories, List.of(), List.of());

		assertThat(polish.roots()).extracting(Category::name)
				.containsExactly("Ceramika", "Ćwiczenia", "Lampy", "Łódki", "Zabawki");
	}

	@Test
	void rejectsAttributeLinkedTwiceOnTheSamePath() {
		List<CategoryAttributeLink> links = List.of(
				new CategoryAttributeLink(1, 100, true),
				new CategoryAttributeLink(3, 100, false));

		assertThatThrownBy(() -> CategoryTree.build(CATEGORIES, ATTRIBUTES, links))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("Attribute 100 is linked to category 3 and to its ancestor 1");
	}

	@Test
	void rejectsUnknownParent() {
		List<Category> categories = List.of(new Category(1, 99L, "Sierota"));

		assertThatThrownBy(() -> CategoryTree.build(categories, List.of(), List.of()))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("unknown parent 99");
	}

	@Test
	void rejectsCycles() {
		List<Category> categories = List.of(
				new Category(1, null, "Root"),
				new Category(5, 6L, "A"),
				new Category(6, 5L, "B"));

		assertThatThrownBy(() -> CategoryTree.build(categories, List.of(), List.of()))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("cycle");
	}

	@Test
	void rejectsLinksToUnknownCategoriesOrAttributes() {
		assertThatThrownBy(() -> CategoryTree.build(CATEGORIES, ATTRIBUTES, List.of(new CategoryAttributeLink(77, 100, true))))
				.hasMessageContaining("unknown category 77");
		assertThatThrownBy(() -> CategoryTree.build(CATEGORIES, ATTRIBUTES, List.of(new CategoryAttributeLink(1, 999, true))))
				.hasMessageContaining("unknown attribute 999");
	}

	@Test
	void unknownCategoryIdIsReportedNotSilentlyEmpty() {
		assertThat(tree.find(42)).isEmpty();
		assertThat(tree.contains(42)).isFalse();
		assertThatThrownBy(() -> tree.effectiveAttributes(42)).isInstanceOf(IllegalArgumentException.class);
	}
}

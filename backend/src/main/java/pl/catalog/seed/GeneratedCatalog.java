package pl.catalog.seed;

import java.util.List;
import java.util.Map;

import pl.catalog.attribute.Attribute;
import pl.catalog.category.Category;
import pl.catalog.category.CategoryAttributeLink;
import pl.catalog.category.CategoryTree;

/** The generated catalog structure, everything except products. */
record GeneratedCatalog(
		List<Category> categories,
		List<GeneratedAttribute> attributes,
		List<CategoryAttributeLink> links,
		List<DictionaryEntryRow> dictionaryEntries,
		/** Dictionary entry ids per attribute, index = popularity rank (0 = most used). */
		Map<Long, long[]> dictionaryEntryIdsByAttribute,
		CategoryTree tree) {

	record GeneratedAttribute(Attribute attribute, ValueSpec spec) {
	}

	record DictionaryEntryRow(long id, long attributeId, String value) {
	}

	/** How values of an attribute are generated. */
	sealed interface ValueSpec {

		record PersonNames() implements ValueSpec {
		}

		record Phrases() implements ValueSpec {
		}

		/** Uniform in [min, max] with {@code scale} decimal places. */
		record Numbers(int min, int max, int scale) implements ValueSpec {
		}

		record Booleans() implements ValueSpec {
		}

		record Dictionary(DictionarySource source, int size) implements ValueSpec {
		}
	}

	enum DictionarySource {
		PUBLISHERS, BRANDS, COLOURS, SIZES, LANGUAGES, BINDINGS, MATERIALS, WORDS
	}
}

package pl.catalog.seed;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Size and shape of the generated data set. Defaults match the production-like volume from the
 * brief; tests pass smaller values.
 *
 * @param enabled                 seed on startup when the database has no categories
 * @param randomSeed              same seed, same data (reproducible runs and bug reports)
 * @param rootCategories          number of top-level categories
 * @param categories              total categories, roots included
 * @param maxDepth                maximum tree depth (root = 1)
 * @param attributes              total attributes
 * @param publisherDictionarySize entries of the large "wydawnictwo" dictionary
 * @param products                number of products
 * @param activeShare             share of ACTIVE products (the rest are DRAFT)
 */
@ConfigurationProperties("catalog.seed")
public record SeedProperties(
		@DefaultValue("true") boolean enabled,
		@DefaultValue("42") long randomSeed,
		@DefaultValue("8") int rootCategories,
		@DefaultValue("500") int categories,
		@DefaultValue("6") int maxDepth,
		@DefaultValue("300") int attributes,
		@DefaultValue("50000") int publisherDictionarySize,
		@DefaultValue("200000") int products,
		@DefaultValue("0.65") double activeShare) {

	public SeedProperties {
		if (rootCategories < 1 || rootCategories > PolishWords.ROOT_CATEGORIES.size()) {
			throw new IllegalArgumentException("rootCategories must be 1.." + PolishWords.ROOT_CATEGORIES.size());
		}
		if (categories < rootCategories) {
			throw new IllegalArgumentException("categories must be >= rootCategories");
		}
		if (maxDepth < 1) {
			throw new IllegalArgumentException("maxDepth must be >= 1");
		}
		if (attributes < CatalogStructureGenerator.PREDEFINED_ATTRIBUTE_COUNT) {
			throw new IllegalArgumentException(
					"attributes must be >= " + CatalogStructureGenerator.PREDEFINED_ATTRIBUTE_COUNT);
		}
		if (publisherDictionarySize < 1 || products < 1) {
			throw new IllegalArgumentException("publisherDictionarySize and products must be >= 1");
		}
		if (activeShare < 0 || activeShare > 1) {
			throw new IllegalArgumentException("activeShare must be within 0..1");
		}
	}
}

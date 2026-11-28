package pl.catalog.seed;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.SplittableRandom;

import pl.catalog.category.Category;
import pl.catalog.category.CategoryTree;
import pl.catalog.category.EffectiveAttribute;
import pl.catalog.product.AttributeValue;
import pl.catalog.product.Ean13;
import pl.catalog.product.ProductStatus;
import pl.catalog.seed.GeneratedCatalog.GeneratedAttribute;
import pl.catalog.seed.GeneratedCatalog.ValueSpec;

/**
 * Generates product number {@code i} (0-based) and its attribute values.
 *
 * <p>Each product uses its own RNG seeded from (randomSeed, i), so {@code generate(i)} is a pure
 * function. The seeder relies on this: it streams products in one pass and their values in a
 * second pass (one COPY at a time per connection), without holding 4M values in memory.
 *
 * <ul>
 *   <li><b>Category:</b> Zipf-skewed popularity, mostly leaf categories.</li>
 *   <li><b>Status:</b> ACTIVE products have all required attributes; DRAFT ones a random part of them.</li>
 *   <li><b>Optional attributes:</b> filled with probability {@value #OPTIONAL_FILL_RATE}.</li>
 *   <li><b>Dictionary values:</b> Zipf-skewed (a few publishers/brands dominate).</li>
 * </ul>
 */
final class ProductGenerator {

	static final double OPTIONAL_FILL_RATE = 0.7;
	private static final double DRAFT_REQUIRED_FILL_RATE = 0.6;
	private static final double INNER_CATEGORY_WEIGHT = 0.05;
	private static final Duration UPDATED_WITHIN = Duration.ofDays(730);
	private static final Duration CREATED_BEFORE_UPDATE = Duration.ofDays(365);
	/** Bijection on 0..999_999_999 (multiplier coprime with 10): unique, scattered EANs. */
	private static final long EAN_MULTIPLIER = 387_420_489L;
	private static final long EAN_OFFSET = 123_456_789L;

	record GeneratedProduct(long id, String ean, String name, long categoryId, ProductStatus status,
			int requiredTotal, int requiredFilled, Instant createdAt, Instant updatedAt, List<Value> values) {
	}

	record Value(long attributeId, int position, AttributeValue value) {
	}

	private final SeedProperties props;
	private final CategoryTree tree;
	private final Instant now;
	private final Map<Long, ValueSpec> specs = new HashMap<>();
	private final Map<Long, long[]> entryIds;
	private final Map<Long, ZipfSampler> entrySamplers = new HashMap<>();
	private final long[] categoryIds;
	private final ZipfSampler categorySampler;

	ProductGenerator(SeedProperties props, GeneratedCatalog catalog, Instant now) {
		this.props = props;
		this.tree = catalog.tree();
		this.now = now;
		for (GeneratedAttribute ga : catalog.attributes()) {
			specs.put(ga.attribute().id(), ga.spec());
		}
		this.entryIds = catalog.dictionaryEntryIdsByAttribute();
		entryIds.forEach((attributeId, ids) -> entrySamplers.put(attributeId, ZipfSampler.zipf(ids.length, 1.05)));

		// Category popularity: Zipf over a shuffled order, inner (non-leaf) categories rarely used.
		List<Category> categories = new ArrayList<>(catalog.categories());
		Collections.shuffle(categories, new Random(props.randomSeed() + 1));
		categoryIds = new long[categories.size()];
		double[] weights = new double[categories.size()];
		for (int rank = 0; rank < categories.size(); rank++) {
			long id = categories.get(rank).id();
			categoryIds[rank] = id;
			boolean leaf = tree.children(id).isEmpty();
			weights[rank] = (1.0 / Math.pow(rank + 1, 0.9)) * (leaf ? 1.0 : INNER_CATEGORY_WEIGHT);
		}
		categorySampler = ZipfSampler.weighted(weights);
	}

	GeneratedProduct generate(int i) {
		SplittableRandom r = new SplittableRandom(props.randomSeed() * 0x9E3779B97F4A7C15L + i);

		long categoryId = categoryIds[categorySampler.sample(r)];
		boolean active = r.nextDouble() < props.activeShare();

		List<Value> values = new ArrayList<>();
		int requiredTotal = 0;
		int requiredFilled = 0;
		for (EffectiveAttribute ea : tree.effectiveAttributes(categoryId)) {
			boolean fill;
			if (ea.required()) {
				requiredTotal++;
				fill = active || r.nextDouble() < DRAFT_REQUIRED_FILL_RATE;
				if (fill) {
					requiredFilled++;
				}
			} else {
				fill = r.nextDouble() < OPTIONAL_FILL_RATE;
			}
			if (fill) {
				addValues(values, ea, r);
			}
		}

		Instant updatedAt = now.minusSeconds((long) (squared(r) * UPDATED_WITHIN.toSeconds()));
		Instant createdAt = updatedAt.minusSeconds((long) (r.nextDouble() * CREATED_BEFORE_UPDATE.toSeconds()));

		return new GeneratedProduct(i + 1L, ean(i), productName(r), categoryId,
				active ? ProductStatus.ACTIVE : ProductStatus.DRAFT,
				requiredTotal, requiredFilled, createdAt, updatedAt, values);
	}

	/** Biased towards 0: most products were touched recently, few long ago. */
	private static double squared(SplittableRandom r) {
		double u = r.nextDouble();
		return u * u;
	}

	private void addValues(List<Value> out, EffectiveAttribute ea, SplittableRandom r) {
		long attributeId = ea.attributeId();
		ValueSpec spec = specs.get(attributeId);
		int count = ea.attribute().multiValued() ? multiCount(r) : 1;

		if (spec instanceof ValueSpec.Dictionary) {
			long[] ids = entryIds.get(attributeId);
			ZipfSampler sampler = entrySamplers.get(attributeId);
			Set<Long> chosen = new HashSet<>();
			count = Math.min(count, ids.length);
			for (int attempts = 0; chosen.size() < count && attempts < 20; attempts++) {
				long id = ids[sampler.sample(r)];
				if (chosen.add(id)) {
					out.add(new Value(attributeId, chosen.size() - 1, new AttributeValue.DictionaryRef(id)));
				}
			}
			return;
		}
		for (int position = 0; position < count; position++) {
			out.add(new Value(attributeId, position, scalarValue(spec, r)));
		}
	}

	/** 1 value usually, sometimes 2-3 (e.g. co-authors). */
	private static int multiCount(SplittableRandom r) {
		double x = r.nextDouble();
		return x < 0.7 ? 1 : x < 0.9 ? 2 : 3;
	}

	private AttributeValue scalarValue(ValueSpec spec, SplittableRandom r) {
		return switch (spec) {
			case ValueSpec.PersonNames p -> new AttributeValue.Text(pick(PolishWords.FIRST_NAMES, r) + " " + pick(PolishWords.SURNAMES, r));
			case ValueSpec.Phrases p -> new AttributeValue.Text(phrase(r));
			case ValueSpec.Numbers n -> {
				long factor = (long) Math.pow(10, n.scale());
				long unscaled = r.nextLong(n.min() * factor, n.max() * factor + 1);
				yield new AttributeValue.Number(BigDecimal.valueOf(unscaled, n.scale()));
			}
			case ValueSpec.Booleans b -> new AttributeValue.Bool(r.nextBoolean());
			case ValueSpec.Dictionary d -> throw new IllegalStateException("Dictionary values handled separately");
		};
	}

	private String phrase(SplittableRandom r) {
		return switch (r.nextInt(3)) {
			case 0 -> pick(PolishWords.WORDS, r);
			case 1 -> pick(PolishWords.ADJECTIVES, r) + " " + pick(PolishWords.WORDS, r).toLowerCase();
			default -> modelCode(pick(PolishWords.WORDS, r), r);
		};
	}

	/** E.g. "ZEN-4821": up to 3 ASCII letters of a word plus a number. */
	private static String modelCode(String word, SplittableRandom r) {
		String letters = CatalogStructureGenerator.asciiCode(word).replace("_", "").toUpperCase();
		return letters.substring(0, Math.min(3, letters.length())) + "-" + r.nextInt(100, 10_000);
	}

	private String productName(SplittableRandom r) {
		StringBuilder name = new StringBuilder();
		name.append(pick(PolishWords.ADJECTIVES, r)).append(' ').append(pick(PolishWords.PRODUCT_NOUNS, r))
				.append(' ').append(pick(PolishWords.WORDS, r));
		if (r.nextDouble() < 0.35) {
			name.append(' ').append(r.nextInt(2, 5000));
		}
		return name.toString();
	}

	static String ean(int i) {
		long body = Math.floorMod(i * EAN_MULTIPLIER + EAN_OFFSET, 1_000_000_000L);
		return Ean13.withCheckDigit("590" + String.format("%09d", body));
	}

	private static String pick(List<String> pool, SplittableRandom r) {
		return pool.get(r.nextInt(pool.size()));
	}
}

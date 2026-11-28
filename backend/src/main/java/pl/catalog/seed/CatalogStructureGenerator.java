package pl.catalog.seed;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import pl.catalog.attribute.Attribute;
import pl.catalog.attribute.AttributeType;
import pl.catalog.category.Category;
import pl.catalog.category.CategoryAttributeLink;
import pl.catalog.category.CategoryTree;
import pl.catalog.dictionary.DictionaryValues;
import pl.catalog.seed.GeneratedCatalog.DictionaryEntryRow;
import pl.catalog.seed.GeneratedCatalog.DictionarySource;
import pl.catalog.seed.GeneratedCatalog.GeneratedAttribute;
import pl.catalog.seed.GeneratedCatalog.ValueSpec;

/**
 * Generates categories, attributes, category-attribute links and dictionaries.
 *
 * <ul>
 *   <li><b>Tree:</b> children are attached to random existing nodes, weighted towards shallow
 *       levels. This gives exactly the requested number of categories, uneven branching and a
 *       long tail of deep branches (up to {@code maxDepth}).</li>
 *   <li><b>Attributes:</b> a handful of realistic ones (author, publisher, brand, colour...)
 *       anchored at matching roots, plus a long tail of generic ones linked at every level, more
 *       at the top and fewer deeper down. A leaf ends up with roughly 15-30 effective attributes,
 *       about a third of them required.</li>
 *   <li><b>Dictionaries:</b> one large publisher dictionary, a brand dictionary, small fixed
 *       lists (colours, sizes...) and small generic ones. Values are unique per attribute under
 *       the same normalization the database uses.</li>
 * </ul>
 */
final class CatalogStructureGenerator {

	private static final int BRAND_DICTIONARY_SIZE = 2_000;

	/** Relative chance that a new category is attached under a node at depth 1..6. */
	private static final double[] DEPTH_WEIGHT = {0, 8, 6, 4, 2.5, 1.2, 0.6};

	/** Own (non-anchor) attribute links per category at depth 1..6: [min, max]. */
	private static final int[][] OWN_LINKS = {{0, 0}, {6, 9}, {4, 7}, {3, 6}, {3, 5}, {2, 4}, {2, 3}};

	private static final double REQUIRED_SHARE = 0.32;

	private record Predefined(String code, String name, AttributeType type, boolean multi, ValueSpec spec) {
	}

	private static final List<Predefined> PREDEFINED = List.of(
			new Predefined("autor", "Autor", AttributeType.TEXT, true, new ValueSpec.PersonNames()),
			new Predefined("wydawnictwo", "Wydawnictwo", AttributeType.DICTIONARY, false, null), // size from properties
			new Predefined("liczba_stron", "Liczba stron", AttributeType.NUMBER, false, new ValueSpec.Numbers(48, 1200, 0)),
			new Predefined("rok_wydania", "Rok wydania", AttributeType.NUMBER, false, new ValueSpec.Numbers(1950, 2026, 0)),
			new Predefined("jezyk", "Język", AttributeType.DICTIONARY, true,
					new ValueSpec.Dictionary(DictionarySource.LANGUAGES, PolishWords.LANGUAGES.size())),
			new Predefined("oprawa", "Oprawa", AttributeType.DICTIONARY, false,
					new ValueSpec.Dictionary(DictionarySource.BINDINGS, PolishWords.BINDINGS.size())),
			new Predefined("marka", "Marka", AttributeType.DICTIONARY, false,
					new ValueSpec.Dictionary(DictionarySource.BRANDS, BRAND_DICTIONARY_SIZE)),
			new Predefined("kolor", "Kolor", AttributeType.DICTIONARY, true,
					new ValueSpec.Dictionary(DictionarySource.COLOURS, PolishWords.COLOURS.size())),
			new Predefined("rozmiar", "Rozmiar", AttributeType.DICTIONARY, false,
					new ValueSpec.Dictionary(DictionarySource.SIZES, PolishWords.SIZES.size())),
			new Predefined("material", "Materiał", AttributeType.DICTIONARY, true,
					new ValueSpec.Dictionary(DictionarySource.MATERIALS, PolishWords.MATERIALS.size())),
			new Predefined("waga_kg", "Waga (kg)", AttributeType.NUMBER, false, new ValueSpec.Numbers(0, 40, 2)),
			new Predefined("gwarancja_mies", "Gwarancja (mies.)", AttributeType.NUMBER, false, new ValueSpec.Numbers(6, 60, 0)),
			new Predefined("wodoodporny", "Wodoodporny", AttributeType.BOOLEAN, false, new ValueSpec.Booleans()),
			new Predefined("kod_producenta", "Kod producenta", AttributeType.TEXT, false, new ValueSpec.Phrases()));

	static final int PREDEFINED_ATTRIBUTE_COUNT = PREDEFINED.size();

	private record Anchor(String code, boolean required) {
	}

	/** Realistic attributes linked at the root they belong to (reused across branches). */
	private static final Map<String, List<Anchor>> ANCHORS = Map.of(
			"Książki", List.of(new Anchor("autor", true), new Anchor("wydawnictwo", true), new Anchor("liczba_stron", true),
					new Anchor("rok_wydania", false), new Anchor("jezyk", false), new Anchor("oprawa", false)),
			"Muzyka", List.of(new Anchor("wydawnictwo", true), new Anchor("rok_wydania", true)),
			"Filmy", List.of(new Anchor("rok_wydania", true), new Anchor("jezyk", false)),
			"Elektronika", List.of(new Anchor("marka", true), new Anchor("gwarancja_mies", true), new Anchor("kolor", false),
					new Anchor("waga_kg", false)),
			"Dom i ogród", List.of(new Anchor("marka", true), new Anchor("kolor", false), new Anchor("material", false),
					new Anchor("waga_kg", false)),
			"Moda", List.of(new Anchor("marka", true), new Anchor("kolor", true), new Anchor("rozmiar", true),
					new Anchor("material", false)),
			"Zabawki", List.of(new Anchor("marka", true), new Anchor("material", false), new Anchor("kod_producenta", false)),
			"Sport", List.of(new Anchor("marka", true), new Anchor("rozmiar", false), new Anchor("kolor", false),
					new Anchor("wodoodporny", false)));

	private final SeedProperties props;
	private final Random random;

	CatalogStructureGenerator(SeedProperties props) {
		this.props = props;
		this.random = new Random(props.randomSeed());
	}

	GeneratedCatalog generate() {
		List<Category> categories = generateCategories();
		List<GeneratedAttribute> attributes = generateAttributes();
		List<CategoryAttributeLink> links = generateLinks(categories, attributes);

		List<DictionaryEntryRow> entries = new ArrayList<>();
		Map<Long, long[]> entryIdsByAttribute = new LinkedHashMap<>();
		for (GeneratedAttribute ga : attributes) {
			if (ga.spec() instanceof ValueSpec.Dictionary dictionary) {
				List<String> values = dictionaryValues(dictionary);
				long[] ids = new long[values.size()];
				for (int i = 0; i < values.size(); i++) {
					long id = entries.size() + 1L;
					entries.add(new DictionaryEntryRow(id, ga.attribute().id(), values.get(i)));
					ids[i] = id;
				}
				entryIdsByAttribute.put(ga.attribute().id(), ids);
			}
		}

		// Building the tree also validates the generated structure (no attribute twice on a path...).
		CategoryTree tree = CategoryTree.build(categories, attributes.stream().map(GeneratedAttribute::attribute).toList(),
				links);
		return new GeneratedCatalog(List.copyOf(categories), List.copyOf(attributes), List.copyOf(links),
				List.copyOf(entries), Map.copyOf(entryIdsByAttribute), tree);
	}

	// --- categories ----------------------------------------------------------------------

	private List<Category> generateCategories() {
		List<Category> categories = new ArrayList<>();
		List<Integer> depths = new ArrayList<>();
		Map<Long, Set<String>> childNames = new HashMap<>();

		for (int i = 0; i < props.rootCategories(); i++) {
			categories.add(new Category(i + 1L, null, PolishWords.ROOT_CATEGORIES.get(i)));
			depths.add(1);
		}

		while (categories.size() < props.categories()) {
			int parentIndex = pickParentIndex(depths);
			Category parent = categories.get(parentIndex);
			Set<String> siblings = childNames.computeIfAbsent(parent.id(), k -> new HashSet<>());
			String name = uniqueName(siblings);
			categories.add(new Category(categories.size() + 1L, parent.id(), name));
			depths.add(depths.get(parentIndex) + 1);
		}
		return categories;
	}

	private int pickParentIndex(List<Integer> depths) {
		double total = 0;
		for (int depth : depths) {
			total += depth < props.maxDepth() ? depthWeight(depth) : 0;
		}
		if (total == 0) {
			// maxDepth == 1: only roots allowed, but more categories requested than roots.
			throw new IllegalStateException("Cannot place more categories within maxDepth " + props.maxDepth());
		}
		double x = random.nextDouble() * total;
		for (int i = 0; i < depths.size(); i++) {
			int depth = depths.get(i);
			if (depth < props.maxDepth()) {
				x -= depthWeight(depth);
				if (x < 0) {
					return i;
				}
			}
		}
		return depths.size() - 1;
	}

	private static double depthWeight(int depth) {
		return depth < DEPTH_WEIGHT.length ? DEPTH_WEIGHT[depth] : DEPTH_WEIGHT[DEPTH_WEIGHT.length - 1];
	}

	private String uniqueName(Set<String> siblings) {
		List<String> pool = PolishWords.CATEGORY_WORDS;
		for (int attempt = 0; attempt < 20; attempt++) {
			String candidate = pool.get(random.nextInt(pool.size()));
			if (siblings.add(candidate)) {
				return candidate;
			}
		}
		String base = pool.get(random.nextInt(pool.size()));
		for (int n = 2; ; n++) {
			if (siblings.add(base + " " + n)) {
				return base + " " + n;
			}
		}
	}

	// --- attributes ----------------------------------------------------------------------

	private List<GeneratedAttribute> generateAttributes() {
		List<GeneratedAttribute> result = new ArrayList<>();
		for (Predefined p : PREDEFINED) {
			ValueSpec spec = p.code().equals("wydawnictwo")
					? new ValueSpec.Dictionary(DictionarySource.PUBLISHERS, props.publisherDictionarySize())
					: p.spec();
			result.add(new GeneratedAttribute(new Attribute(result.size() + 1L, p.code(), p.name(), p.type(), p.multi()), spec));
		}

		Map<String, Integer> nounCounters = new HashMap<>();
		while (result.size() < props.attributes()) {
			String noun = PolishWords.FEATURE_NOUNS.get(random.nextInt(PolishWords.FEATURE_NOUNS.size()));
			int n = nounCounters.merge(noun, 1, Integer::sum);
			String name = noun + " " + n;
			String code = asciiCode(noun) + "_" + n;

			AttributeType type = pickFillerType();
			boolean multi = type != AttributeType.BOOLEAN && random.nextDouble() < 0.15;
			ValueSpec spec = switch (type) {
				case TEXT -> new ValueSpec.Phrases();
				case NUMBER -> randomNumbers();
				case BOOLEAN -> new ValueSpec.Booleans();
				case DICTIONARY -> new ValueSpec.Dictionary(DictionarySource.WORDS, 5 + random.nextInt(46));
			};
			result.add(new GeneratedAttribute(new Attribute(result.size() + 1L, code, name, type, multi), spec));
		}
		return result;
	}

	private AttributeType pickFillerType() {
		double x = random.nextDouble();
		if (x < 0.40) return AttributeType.TEXT;
		if (x < 0.60) return AttributeType.NUMBER;
		if (x < 0.70) return AttributeType.BOOLEAN;
		return AttributeType.DICTIONARY;
	}

	private ValueSpec.Numbers randomNumbers() {
		int max = switch (random.nextInt(3)) {
			case 0 -> 10;
			case 1 -> 1_000;
			default -> 100_000;
		};
		return new ValueSpec.Numbers(0, max, random.nextInt(3));
	}

	static String asciiCode(String text) {
		String folded = Normalizer.normalize(text.replace('ł', 'l').replace('Ł', 'L'), Normalizer.Form.NFD)
				.replaceAll("\\p{M}", "");
		return folded.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "_").replaceAll("^_|_$", "");
	}

	// --- links ---------------------------------------------------------------------------

	private List<CategoryAttributeLink> generateLinks(List<Category> categories, List<GeneratedAttribute> attributes) {
		Map<String, Long> idByCode = new HashMap<>();
		attributes.forEach(a -> idByCode.put(a.attribute().code(), a.attribute().id()));

		// Long-tail attributes, mildly skewed: some generic attributes appear in many categories.
		List<GeneratedAttribute> filler = attributes.subList(PREDEFINED.size(), attributes.size());
		ZipfSampler fillerSampler = filler.isEmpty() ? null : ZipfSampler.zipf(filler.size(), 0.6);

		List<CategoryAttributeLink> links = new ArrayList<>();
		Map<Long, Set<Long>> onPath = new HashMap<>(); // attribute ids linked on the path root..category
		Map<Long, Integer> depthById = new HashMap<>();

		// Categories were generated parents-first, so a parent's path set always exists here.
		for (Category category : categories) {
			int depth = category.parentId() == null ? 1 : depthById.get(category.parentId()) + 1;
			depthById.put(category.id(), depth);
			Set<Long> path = new HashSet<>(category.parentId() == null ? Set.of() : onPath.get(category.parentId()));

			if (category.parentId() == null) {
				for (Anchor anchor : ANCHORS.getOrDefault(category.name(), List.of())) {
					long attributeId = idByCode.get(anchor.code());
					path.add(attributeId);
					links.add(new CategoryAttributeLink(category.id(), attributeId, anchor.required()));
				}
			}

			if (fillerSampler != null) {
				int[] range = OWN_LINKS[Math.min(depth, OWN_LINKS.length - 1)];
				int wanted = range[0] + random.nextInt(range[1] - range[0] + 1);
				for (int added = 0, attempts = 0; added < wanted && attempts < wanted * 20; attempts++) {
					GeneratedAttribute ga = filler.get(fillerSampler.sample(random));
					long attributeId = ga.attribute().id();
					if (path.add(attributeId)) {
						double requiredShare = ga.attribute().type() == AttributeType.BOOLEAN ? 0.1 : REQUIRED_SHARE;
						links.add(new CategoryAttributeLink(category.id(), attributeId, random.nextDouble() < requiredShare));
						added++;
					}
				}
			}
			onPath.put(category.id(), path);
		}
		return links;
	}

	// --- dictionaries ----------------------------------------------------------------------

	private List<String> dictionaryValues(ValueSpec.Dictionary spec) {
		return switch (spec.source()) {
			case COLOURS -> PolishWords.COLOURS;
			case SIZES -> PolishWords.SIZES;
			case LANGUAGES -> PolishWords.LANGUAGES;
			case BINDINGS -> PolishWords.BINDINGS;
			case MATERIALS -> PolishWords.MATERIALS;
			case PUBLISHERS -> uniqueValues(spec.size(), this::publisherName);
			case BRANDS -> uniqueValues(spec.size(), this::brandName);
			case WORDS -> uniqueValues(spec.size(), this::genericValue);
		};
	}

	private interface NameSource {
		String next();
	}

	/** Unique under the DB's normalization; falls back to a numeric suffix when a name repeats. */
	private List<String> uniqueValues(int size, NameSource source) {
		List<String> values = new ArrayList<>(size);
		Set<String> seen = new HashSet<>(size * 2);
		while (values.size() < size) {
			String candidate = source.next();
			if (!seen.add(DictionaryValues.normalize(candidate))) {
				candidate = candidate + " " + (values.size() + 1);
				if (!seen.add(DictionaryValues.normalize(candidate))) {
					continue;
				}
			}
			values.add(candidate);
		}
		return values;
	}

	private String publisherName() {
		String word = pick(PolishWords.WORDS);
		String surname = pick(PolishWords.SURNAMES);
		return switch (random.nextInt(8)) {
			case 0 -> "Wydawnictwo " + word;
			case 1 -> "Wydawnictwo " + surname;
			case 2 -> "Oficyna " + word;
			case 3 -> "Dom Wydawniczy " + surname;
			case 4 -> word + " " + pick(PolishWords.WORDS);
			case 5 -> surname + " i Synowie";
			case 6 -> word + " Press";
			default -> pick(PolishWords.ADJECTIVES) + " " + word;
		};
	}

	private String brandName() {
		StringBuilder sb = new StringBuilder();
		int syllables = 2 + random.nextInt(2);
		for (int i = 0; i < syllables; i++) {
			sb.append(pick(PolishWords.BRAND_SYLLABLES));
		}
		sb.setCharAt(0, Character.toUpperCase(sb.charAt(0)));
		return sb.toString();
	}

	private String genericValue() {
		return pick(PolishWords.WORDS);
	}

	private String pick(List<String> pool) {
		return pool.get(random.nextInt(pool.size()));
	}
}

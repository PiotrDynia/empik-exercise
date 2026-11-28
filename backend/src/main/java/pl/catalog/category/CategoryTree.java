package pl.catalog.category;

import java.text.Collator;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import pl.catalog.attribute.Attribute;

/**
 * Immutable in-memory snapshot of the category tree and the attributes each category defines.
 *
 * <p>Categories are read-only at runtime and small (~500 rows), so everything that would need
 * recursive SQL is precomputed here once: full name paths, depth, and the effective (own +
 * inherited) attributes per category. Subtree id sets are computed on demand (a walk over at
 * most a few hundred nodes).
 *
 * <p>{@link #build} validates structural integrity and fails fast on: unknown parents, cycles,
 * links to unknown categories or attributes, and an attribute linked more than once along a
 * root-to-leaf path (which would make "required" ambiguous).
 */
public final class CategoryTree {

	public static final String PATH_SEPARATOR = " > ";

	private static final Collator POLISH = Collator.getInstance(Locale.forLanguageTag("pl"));

	private final Map<Long, Node> nodes;
	private final List<Node> roots;
	private final Map<Long, Attribute> attributes;

	private CategoryTree(Map<Long, Node> nodes, List<Node> roots, Map<Long, Attribute> attributes) {
		this.nodes = nodes;
		this.roots = roots;
		this.attributes = attributes;
	}

	public static CategoryTree empty() {
		return new CategoryTree(Map.of(), List.of(), Map.of());
	}

	public static CategoryTree build(Collection<Category> categories, Collection<Attribute> attributes,
			Collection<CategoryAttributeLink> links) {

		Map<Long, Attribute> attributesById = new LinkedHashMap<>();
		attributes.forEach(a -> attributesById.put(a.id(), a));

		Map<Long, Node> nodes = new LinkedHashMap<>();
		categories.forEach(c -> nodes.put(c.id(), new Node(c)));

		List<Node> roots = new ArrayList<>();
		for (Node node : nodes.values()) {
			Long parentId = node.category.parentId();
			if (parentId == null) {
				roots.add(node);
				continue;
			}
			Node parent = nodes.get(parentId);
			if (parent == null) {
				throw new IllegalStateException(
						"Category " + node.category.id() + " references unknown parent " + parentId);
			}
			node.parent = parent;
			parent.children.add(node);
		}

		Map<Long, List<CategoryAttributeLink>> linksByCategory = new HashMap<>();
		for (CategoryAttributeLink link : links) {
			if (!nodes.containsKey(link.categoryId())) {
				throw new IllegalStateException("Attribute link references unknown category " + link.categoryId());
			}
			if (!attributesById.containsKey(link.attributeId())) {
				throw new IllegalStateException("Attribute link references unknown attribute " + link.attributeId());
			}
			linksByCategory.computeIfAbsent(link.categoryId(), k -> new ArrayList<>()).add(link);
		}

		Comparator<Node> byName = Comparator.comparing(n -> n.category.name(), POLISH);
		roots.sort(byName);
		nodes.values().forEach(n -> n.children.sort(byName));

		// Top-down walk from the roots: every node is visited after its parent, so paths and
		// inherited attributes can be derived from the parent's already-computed values.
		int visited = 0;
		ArrayDeque<Node> queue = new ArrayDeque<>(roots);
		while (!queue.isEmpty()) {
			Node node = queue.removeFirst();
			visited++;
			node.computeDerived(linksByCategory.getOrDefault(node.category.id(), List.of()), attributesById);
			queue.addAll(node.children);
		}
		if (visited != nodes.size()) {
			// Nodes on a cycle are never reachable from a root.
			throw new IllegalStateException("Category tree contains a cycle ("
					+ (nodes.size() - visited) + " categories unreachable from any root)");
		}

		return new CategoryTree(Map.copyOf(nodes), List.copyOf(roots), Map.copyOf(attributesById));
	}

	public int size() {
		return nodes.size();
	}

	public boolean contains(long categoryId) {
		return nodes.containsKey(categoryId);
	}

	public Optional<Category> find(long categoryId) {
		return Optional.ofNullable(nodes.get(categoryId)).map(n -> n.category);
	}

	public List<Category> roots() {
		return roots.stream().map(n -> n.category).toList();
	}

	public List<Category> children(long categoryId) {
		return node(categoryId).children.stream().map(n -> n.category).toList();
	}

	/** 1 for a root category. */
	public int depth(long categoryId) {
		return node(categoryId).depth;
	}

	/** Names from the root down to the category, e.g. [Książki, Literatura, Kryminał]. */
	public List<String> pathNames(long categoryId) {
		return node(categoryId).pathNames;
	}

	/** Full path for display, e.g. "Książki > Literatura > Kryminał". */
	public String pathLabel(long categoryId) {
		return node(categoryId).pathLabel;
	}

	/** The category itself and all its descendants: what "filter by category" matches. */
	public Set<Long> subtreeIds(long categoryId) {
		Set<Long> ids = new LinkedHashSet<>();
		ArrayDeque<Node> stack = new ArrayDeque<>();
		stack.push(node(categoryId));
		while (!stack.isEmpty()) {
			Node node = stack.pop();
			ids.add(node.category.id());
			node.children.forEach(stack::push);
		}
		return ids;
	}

	/** Own and inherited attributes; inherited ones first (root down), then the category's own. */
	public List<EffectiveAttribute> effectiveAttributes(long categoryId) {
		return node(categoryId).effectiveAttributes;
	}

	public Optional<EffectiveAttribute> effectiveAttribute(long categoryId, long attributeId) {
		return Optional.ofNullable(node(categoryId).effectiveByAttributeId.get(attributeId));
	}

	/** Number of required attributes (incl. inherited): the denominator of completeness "7/9". */
	public int requiredCount(long categoryId) {
		return node(categoryId).requiredCount;
	}

	public Optional<Attribute> attribute(long attributeId) {
		return Optional.ofNullable(attributes.get(attributeId));
	}

	public Collection<Attribute> attributes() {
		return attributes.values();
	}

	private Node node(long categoryId) {
		Node node = nodes.get(categoryId);
		if (node == null) {
			throw new IllegalArgumentException("Unknown category: " + categoryId);
		}
		return node;
	}

	private static final class Node {
		final Category category;
		final List<Node> children = new ArrayList<>();
		Node parent;

		int depth;
		List<String> pathNames;
		String pathLabel;
		List<EffectiveAttribute> effectiveAttributes;
		Map<Long, EffectiveAttribute> effectiveByAttributeId;
		int requiredCount;

		Node(Category category) {
			this.category = category;
		}

		void computeDerived(List<CategoryAttributeLink> ownLinks, Map<Long, Attribute> attributesById) {
			List<String> names = new ArrayList<>(parent == null ? List.of() : parent.pathNames);
			names.add(category.name());
			depth = names.size();
			pathNames = List.copyOf(names);
			pathLabel = String.join(PATH_SEPARATOR, names);

			List<EffectiveAttribute> effective = new ArrayList<>(parent == null ? List.of() : parent.effectiveAttributes);
			Map<Long, EffectiveAttribute> byId = new LinkedHashMap<>(parent == null ? Map.of() : parent.effectiveByAttributeId);

			List<EffectiveAttribute> own = new ArrayList<>();
			for (CategoryAttributeLink link : ownLinks) {
				EffectiveAttribute inherited = byId.get(link.attributeId());
				if (inherited != null) {
					throw new IllegalStateException("Attribute " + link.attributeId() + " is linked to category "
							+ category.id() + " and to its ancestor " + inherited.definedInCategoryId());
				}
				EffectiveAttribute ea = new EffectiveAttribute(attributesById.get(link.attributeId()), link.required(),
						category.id());
				own.add(ea);
				byId.put(ea.attributeId(), ea);
			}
			own.sort(Comparator.comparing(ea -> ea.attribute().name(), POLISH));
			effective.addAll(own);

			effectiveAttributes = List.copyOf(effective);
			effectiveByAttributeId = Map.copyOf(byId);
			requiredCount = (int) effective.stream().filter(EffectiveAttribute::required).count();
		}

		@Override
		public String toString() {
			return category.id() + ":" + category.name() + children.stream()
					.map(c -> String.valueOf(c.category.id())).collect(Collectors.joining(",", "[", "]"));
		}
	}
}

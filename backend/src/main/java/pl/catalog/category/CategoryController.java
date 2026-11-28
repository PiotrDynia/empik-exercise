package pl.catalog.category;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import pl.catalog.attribute.AttributeType;
import pl.catalog.common.NotFoundException;

/** Read-only category structure, served from the in-memory {@link CategoryTree}. */
@RestController
@RequestMapping("/api/categories")
class CategoryController {

	private final CategoryTreeCache cache;

	CategoryController(CategoryTreeCache cache) {
		this.cache = cache;
	}

	record CategoryNodeResponse(long id, String name, List<CategoryNodeResponse> children) {
	}

	record CategoryAttributesResponse(long categoryId, String path, int requiredCount,
			List<EffectiveAttributeResponse> attributes) {
	}

	/**
	 * @param inherited           true when defined by an ancestor, not by the category itself
	 * @param definedInCategoryId the category that defines the attribute (for grouping in the form)
	 */
	record EffectiveAttributeResponse(long id, String code, String name, AttributeType type, boolean multiValued,
			boolean required, boolean inherited, long definedInCategoryId, String definedInCategoryName) {
	}

	/** The whole tree (~500 nodes, a few dozen KB), children in Polish alphabetical order. */
	@GetMapping("/tree")
	List<CategoryNodeResponse> tree() {
		CategoryTree tree = cache.get();
		return tree.roots().stream().map(root -> node(tree, root)).toList();
	}

	/** Attributes that apply to products of the category: inherited ones first, then its own. */
	@GetMapping("/{id}/attributes")
	CategoryAttributesResponse attributes(@PathVariable long id) {
		CategoryTree tree = cache.get();
		if (!tree.contains(id)) {
			throw new NotFoundException("Category", id);
		}
		List<EffectiveAttributeResponse> attributes = tree.effectiveAttributes(id).stream()
				.map(ea -> new EffectiveAttributeResponse(ea.attributeId(), ea.attribute().code(), ea.attribute().name(),
						ea.attribute().type(), ea.attribute().multiValued(), ea.required(),
						ea.definedInCategoryId() != id, ea.definedInCategoryId(),
						tree.find(ea.definedInCategoryId()).map(Category::name).orElseThrow()))
				.toList();
		return new CategoryAttributesResponse(id, tree.pathLabel(id), tree.requiredCount(id), attributes);
	}

	private static CategoryNodeResponse node(CategoryTree tree, Category category) {
		List<CategoryNodeResponse> children = tree.children(category.id()).stream()
				.map(child -> node(tree, child))
				.toList();
		return new CategoryNodeResponse(category.id(), category.name(), children);
	}
}

package pl.catalog.product;

import java.time.Instant;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import pl.catalog.category.CategoryTree;
import pl.catalog.category.CategoryTreeCache;
import pl.catalog.common.BadRequestException;
import pl.catalog.common.PageResponse;

@RestController
@RequestMapping("/api/products")
class ProductController {

	private final ProductQueryRepository queries;
	private final CategoryTreeCache categories;

	ProductController(ProductQueryRepository queries, CategoryTreeCache categories) {
		this.queries = queries;
		this.categories = categories;
	}

	/** {@code categoryPath} e.g. "Książki > Literatura > Kryminał"; completeness = requiredFilled/requiredTotal. */
	record ProductListItem(long id, String name, String ean, long categoryId, String categoryPath, ProductStatus status,
			int requiredFilled, int requiredTotal, Instant updatedAt) {
	}

	/**
	 * Product list. All parameters are optional and combine with AND.
	 *
	 * @param q          fragment of the name (case-insensitive), or 8-13 digits = EAN prefix / full EAN
	 * @param categoryId the category and all its subcategories
	 * @param entryId    products having this dictionary value (e.g. a publisher)
	 * @param sort       {@code name,asc|name,desc|updatedAt,asc|updatedAt,desc}
	 * @param page       0-based
	 */
	@GetMapping
	PageResponse<ProductListItem> list(
			@RequestParam(required = false) @Size(max = 100) String q,
			@RequestParam(required = false) Long categoryId,
			@RequestParam(required = false) ProductStatus status,
			@RequestParam(required = false) Long entryId,
			@RequestParam(required = false) String sort,
			@RequestParam(defaultValue = "0") @Min(0) @Max(100_000) int page,
			@RequestParam(defaultValue = "50") @Min(1) @Max(100) int size) {

		ProductSort productSort;
		try {
			productSort = ProductSort.fromParam(sort);
		} catch (IllegalArgumentException e) {
			throw new BadRequestException("INVALID_SORT", e.getMessage());
		}
		CategoryTree tree = categories.get();
		if (categoryId != null && !tree.contains(categoryId)) {
			throw new BadRequestException("UNKNOWN_CATEGORY", "Category " + categoryId + " does not exist");
		}

		ProductFilter filter = new ProductFilter(q, categoryId, status, entryId);
		ProductQueryRepository.Page result = queries.find(filter, productSort, page, size, tree);

		var items = result.rows().stream()
				.map(r -> new ProductListItem(r.id(), r.name(), r.ean(), r.categoryId(), tree.pathLabel(r.categoryId()),
						r.status(), r.requiredFilled(), r.requiredTotal(), r.updatedAt()))
				.toList();
		return PageResponse.of(items, page, size, result.total());
	}
}

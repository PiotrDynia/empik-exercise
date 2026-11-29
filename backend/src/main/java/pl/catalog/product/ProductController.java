package pl.catalog.product;

import java.net.URI;
import java.time.Instant;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import pl.catalog.category.CategoryTree;
import pl.catalog.category.CategoryTreeCache;
import pl.catalog.common.BadRequestException;
import pl.catalog.common.ETags;
import pl.catalog.common.PageResponse;

@RestController
@RequestMapping("/api/products")
class ProductController {

	private final ProductQueryRepository queries;
	private final ProductService service;
	private final CategoryTreeCache categories;

	ProductController(ProductQueryRepository queries, ProductService service, CategoryTreeCache categories) {
		this.queries = queries;
		this.service = service;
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

	/** The product for the edit form; the ETag is its version, to be sent back in If-Match on PUT. */
	@GetMapping("/{id}")
	ResponseEntity<ProductDetails> get(@PathVariable long id) {
		return withETag(ResponseEntity.ok(), service.get(id));
	}

	/** 201 with Location and ETag; 422 with field errors. */
	@PostMapping
	ResponseEntity<ProductDetails> create(@RequestBody ProductRequest request) {
		ProductDetails created = service.create(request);
		return withETag(ResponseEntity.created(URI.create("/api/products/" + created.id())), created);
	}

	/**
	 * Full replace. 428 without If-Match; 409 (body: problem with {@code current} product) when the
	 * product was saved by someone else since the client loaded it; 422 with field errors.
	 */
	@PutMapping("/{id}")
	ResponseEntity<ProductDetails> update(@PathVariable long id,
			@RequestHeader(name = HttpHeaders.IF_MATCH, required = false) String ifMatch,
			@RequestBody ProductRequest request) {
		long expectedVersion = ETags.parseIfMatch(ifMatch);
		ProductDetails updated;
		try {
			updated = service.update(id, expectedVersion, request);
		} catch (ObjectOptimisticLockingFailureException e) {
			// Someone committed between our version check and our UPDATE (the UPDATE ... WHERE version = ?
			// matched no row). Same answer as the early check, with the state read in a new transaction.
			throw ProductService.conflict(service.get(id));
		}
		return withETag(ResponseEntity.ok(), updated);
	}

	private static ResponseEntity<ProductDetails> withETag(ResponseEntity.BodyBuilder response, ProductDetails product) {
		return response.eTag(ETags.of(product.version())).body(product);
	}
}

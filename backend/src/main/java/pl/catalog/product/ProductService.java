package pl.catalog.product;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pl.catalog.category.CategoryTree;
import pl.catalog.category.CategoryTreeCache;
import pl.catalog.common.ConflictException;
import pl.catalog.common.FieldViolation;
import pl.catalog.common.NotFoundException;
import pl.catalog.common.ValidationException;
import pl.catalog.dictionary.DictionaryEntry;
import pl.catalog.dictionary.DictionaryRepository;
import pl.catalog.product.ProductValidator.ValidProduct;

/**
 * Create and edit products through the {@link Product} aggregate.
 *
 * <p>Every save recomputes completeness from the category's effective attributes in the same
 * transaction, so the stored "7/9" counter and the ACTIVE rule can't drift from the values.
 */
@Service
public class ProductService {

	static final String VERSION_CONFLICT = "VERSION_CONFLICT";

	private final ProductRepository products;
	private final DictionaryRepository dictionaries;
	private final CategoryTreeCache categories;
	private final Clock clock;

	ProductService(ProductRepository products, DictionaryRepository dictionaries, CategoryTreeCache categories,
			Clock clock) {
		this.products = products;
		this.dictionaries = dictionaries;
		this.categories = categories;
		this.clock = clock;
	}

	@Transactional(readOnly = true)
	public ProductDetails get(long id) {
		return details(load(id), categories.get());
	}

	@Transactional
	public ProductDetails create(ProductRequest request) {
		CategoryTree tree = categories.get();
		ValidProduct valid = validate(request, tree, null);
		Instant now = now();
		Product product = new Product(valid.ean(), valid.name(), valid.categoryId(), now);
		applyValuesAndStatus(product, valid, now);
		products.save(product);
		flush();
		return details(product, tree);
	}

	/**
	 * Full replace of the product's data.
	 *
	 * @param expectedVersion the version the client edited (from the ETag); a different current version
	 *                        means someone else saved in the meantime: 409 with the current state
	 */
	@Transactional
	public ProductDetails update(long id, long expectedVersion, ProductRequest request) {
		CategoryTree tree = categories.get();
		Product product = load(id);
		if (product.getVersion() != expectedVersion) {
			throw conflict(details(product, tree));
		}
		ValidProduct valid = validate(request, tree, id);
		Instant now = now();
		if (!product.getEan().equals(valid.ean())) {
			product.changeEan(valid.ean(), now);
		}
		if (!product.getName().equals(valid.name())) {
			product.rename(valid.name(), now);
		}
		if (product.getCategoryId() != valid.categoryId()) {
			// Values of attributes the new category doesn't define are dropped below: the request may
			// only contain the new category's attributes, and anything not sent is removed.
			product.moveToCategory(valid.categoryId(), now);
		}
		applyValuesAndStatus(product, valid, now);
		// Flush here, not at commit: the version check in UPDATE ... WHERE version = ? and the EAN
		// unique index fire now, and the response carries the incremented version.
		flush();
		return details(product, tree);
	}

	static ConflictException conflict(ProductDetails current) {
		return new ConflictException(VERSION_CONFLICT,
				"Product " + current.id() + " was changed by someone else (now version " + current.version() + ")",
				current);
	}

	private void applyValuesAndStatus(Product product, ValidProduct valid, Instant now) {
		product.retainValuesOf(valid.values().keySet(), now);
		valid.values().forEach((attributeId, values) -> product.replaceValues(attributeId, values, now));
		Completeness completeness = valid.completeness();
		product.applyCompletenessAndStatus(completeness.total(), completeness.filled(), valid.status(), now);
	}

	private ValidProduct validate(ProductRequest request, CategoryTree tree, Long productId) {
		ProductValidator.Result result = ProductValidator.validate(request, tree, this::dictionaryOwners);
		List<FieldViolation> violations = new ArrayList<>(result.violations());
		if (result.ean() != null && eanTaken(result.ean(), productId)) {
			violations.add(eanTaken());
		}
		if (!violations.isEmpty()) {
			throw new ValidationException(violations);
		}
		return result.product().orElseThrow();
	}

	private boolean eanTaken(String ean, Long productId) {
		return productId == null ? products.existsByEan(ean) : products.existsByEanAndIdNot(ean, productId);
	}

	private static FieldViolation eanTaken() {
		return new FieldViolation("ean", "EAN_TAKEN", "Another product already has this EAN");
	}

	/** Two concurrent saves with the same new EAN both pass the exists-check; the unique index decides. */
	private void flush() {
		try {
			products.flush();
		} catch (DataIntegrityViolationException e) {
			if (String.valueOf(e.getMostSpecificCause().getMessage()).contains("uq_product_ean")) {
				throw new ValidationException(List.of(eanTaken()));
			}
			throw e;
		}
	}

	private Map<Long, Long> dictionaryOwners(Collection<Long> entryIds) {
		return dictionaries.findByIds(entryIds).stream()
				.collect(Collectors.toMap(DictionaryEntry::id, DictionaryEntry::attributeId));
	}

	private Product load(long id) {
		return products.findWithValuesById(id).orElseThrow(() -> new NotFoundException("Product", id));
	}

	/** Postgres keeps microseconds; truncating keeps the returned value equal to the stored one. */
	private Instant now() {
		return clock.instant().truncatedTo(ChronoUnit.MICROS);
	}

	private ProductDetails details(Product product, CategoryTree tree) {
		Map<Long, List<AttributeValue>> values = product.valuesByAttribute();
		List<Long> entryIds = values.values().stream().flatMap(List::stream)
				.filter(AttributeValue.DictionaryRef.class::isInstance)
				.map(v -> ((AttributeValue.DictionaryRef) v).entryId())
				.distinct().toList();
		List<ProductDetails.EntryLabel> labels = dictionaries.findByIds(entryIds).stream()
				.map(e -> new ProductDetails.EntryLabel(e.id(), e.attributeId(), e.value()))
				.toList();
		List<ProductDetails.AttributeValues> attributes = values.entrySet().stream()
				.map(e -> new ProductDetails.AttributeValues(e.getKey(),
						e.getValue().stream().map(ProductService::toJson).toList()))
				.toList();
		return new ProductDetails(product.getId(), product.getEan(), product.getName(), product.getCategoryId(),
				tree.pathLabel(product.getCategoryId()), product.getStatus(), product.getRequiredFilled(),
				product.getRequiredTotal(), product.getVersion(), product.getCreatedAt(), product.getUpdatedAt(),
				attributes, labels);
	}

	private static Object toJson(AttributeValue value) {
		return switch (value) {
			case AttributeValue.Text t -> t.value();
			case AttributeValue.Number n -> plain(n.value());
			case AttributeValue.Bool b -> b.value();
			case AttributeValue.DictionaryRef d -> d.entryId();
		};
	}

	/** numeric(19,4) comes back as 12.5000; send 12.5 (and 1000, not 1E+3). */
	private static BigDecimal plain(BigDecimal number) {
		BigDecimal stripped = number.stripTrailingZeros();
		return stripped.scale() < 0 ? stripped.setScale(0) : stripped;
	}
}

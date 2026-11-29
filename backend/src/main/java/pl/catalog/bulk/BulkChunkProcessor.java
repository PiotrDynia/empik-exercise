package pl.catalog.bulk;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import pl.catalog.category.CategoryTree;
import pl.catalog.category.CategoryTreeCache;
import pl.catalog.category.EffectiveAttribute;
import pl.catalog.product.AttributeValue;
import pl.catalog.product.Completeness;
import pl.catalog.product.Product;
import pl.catalog.product.ProductRepository;
import pl.catalog.product.ProductStatus;

/**
 * Applies one bulk change to one chunk of products, in one transaction.
 *
 * <p>Changes go through the {@link Product} aggregate, like a form save: completeness is recomputed
 * and the version incremented (an open form gets a 409 on save), and "ACTIVE ⇒ complete" is enforced
 * in the same place. The rule specific to bulk is that a change which would break that invariant
 * skips the product and reports it, instead of failing the whole job.
 */
@Component
class BulkChunkProcessor {

	private final BulkJobRepository jobs;
	private final ProductRepository products;
	private final CategoryTreeCache categories;
	private final Clock clock;

	BulkChunkProcessor(BulkJobRepository jobs, ProductRepository products, CategoryTreeCache categories, Clock clock) {
		this.jobs = jobs;
		this.products = products;
		this.categories = categories;
		this.clock = clock;
	}

	/** The change to apply: SET has the values, CLEAR an empty list. */
	record Change(long attributeId, BulkOperation operation, List<AttributeValue> values) {
	}

	/**
	 * @param candidateIds pending items to try; ones another worker holds or finished are left alone
	 * @return how many items this call processed (0 = none were available)
	 */
	@Transactional
	public int process(long jobId, Change change, Collection<Long> candidateIds) {
		List<Long> ids = jobs.lockPending(jobId, candidateIds);
		if (ids.isEmpty()) {
			return 0;
		}
		Map<Long, Long> categoryOf = jobs.lockProducts(ids);
		CategoryTree tree = categories.get();
		// Products whose category lacks the attribute are classified from the category alone: loading
		// their values would be wasted work (a filter can easily select tens of thousands of them).
		List<Long> applicable = ids.stream()
				.filter(id -> categoryOf.containsKey(id)
						&& tree.effectiveAttribute(categoryOf.get(id), change.attributeId()).isPresent())
				.toList();
		Map<Long, Product> loaded = applicable.isEmpty() ? Map.of()
				: products.findWithValuesByIdIn(applicable).stream()
						.collect(Collectors.toMap(Product::getId, Function.identity()));

		Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
		Map<Long, ItemResult> results = new LinkedHashMap<>();
		for (long id : ids) {
			Product product = loaded.get(id);
			ItemResult result;
			if (!categoryOf.containsKey(id)) {
				result = ItemResult.ERROR; // the product no longer exists
			} else if (product == null) {
				result = ItemResult.NOT_APPLICABLE;
			} else {
				result = apply(product, change, tree, now);
			}
			results.put(id, result);
		}
		// A database error here rolls back the whole chunk; the worker then retries product by product.
		products.flush();
		jobs.recordResults(jobId, results);
		return ids.size();
	}

	/** Records a product that failed even on its own, so the job can finish and report it. */
	@Transactional
	public void markFailed(long jobId, long productId) {
		if (!jobs.lockPending(jobId, List.of(productId)).isEmpty()) {
			jobs.recordResults(jobId, Map.of(productId, ItemResult.ERROR));
		}
	}

	static ItemResult apply(Product product, Change change, CategoryTree tree, Instant now) {
		Optional<EffectiveAttribute> effective = tree.effectiveAttribute(product.getCategoryId(), change.attributeId());
		if (effective.isEmpty()) {
			return ItemResult.NOT_APPLICABLE;
		}
		List<AttributeValue> current = product.valuesByAttribute().getOrDefault(change.attributeId(), List.of());
		List<AttributeValue> target = change.operation() == BulkOperation.SET ? change.values() : List.of();
		if (current.equals(target)) {
			return ItemResult.UNCHANGED; // no write, no version bump: open forms stay valid
		}
		if (target.isEmpty() && effective.get().required() && product.getStatus() == ProductStatus.ACTIVE) {
			return ItemResult.WOULD_BREAK_ACTIVE;
		}
		product.replaceValues(change.attributeId(), target, now);
		Completeness completeness = Completeness.of(tree.effectiveAttributes(product.getCategoryId()),
				product.valuesByAttribute().keySet());
		// Status is kept: bulk change never publishes or unpublishes. A SET may complete a draft.
		product.applyCompletenessAndStatus(completeness.total(), completeness.filled(), product.getStatus(), now);
		return ItemResult.UPDATED;
	}
}

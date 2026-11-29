package pl.catalog.product;

import java.util.Collection;
import java.util.List;
import java.util.Set;

import pl.catalog.category.EffectiveAttribute;

/**
 * How many of the category's required attributes (own and inherited) have at least one value.
 * Stored on the product (required_total / required_filled) for the list's "7/9" column.
 *
 * @param missingRequired ids of required attributes without a value, in the category's attribute order
 */
public record Completeness(int total, int filled, List<Long> missingRequired) {

	public static Completeness of(Collection<EffectiveAttribute> effectiveAttributes, Set<Long> filledAttributeIds) {
		List<Long> required = effectiveAttributes.stream()
				.filter(EffectiveAttribute::required)
				.map(EffectiveAttribute::attributeId)
				.toList();
		List<Long> missing = required.stream().filter(id -> !filledAttributeIds.contains(id)).toList();
		return new Completeness(required.size(), required.size() - missing.size(), missing);
	}

	public boolean complete() {
		return missingRequired.isEmpty();
	}
}

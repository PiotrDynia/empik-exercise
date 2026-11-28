package pl.catalog.category;

import pl.catalog.attribute.Attribute;

/**
 * An attribute as it applies to products of a given category: defined either by the category
 * itself or inherited from an ancestor ({@code definedInCategoryId}).
 */
public record EffectiveAttribute(Attribute attribute, boolean required, long definedInCategoryId) {

	public long attributeId() {
		return attribute.id();
	}
}

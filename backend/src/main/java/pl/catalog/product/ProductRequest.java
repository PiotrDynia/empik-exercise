package pl.catalog.product;

import java.util.List;

import tools.jackson.databind.JsonNode;

/**
 * Body of POST /api/products and PUT /api/products/{id}. PUT is a full replace: attributes left out
 * lose their values. Fields are nullable on purpose: {@link ProductValidator} reports every problem
 * as a field error (422) instead of failing on the first one during binding.
 *
 * @param attributes values per attribute; the JSON type of each value depends on the attribute type:
 *                   string (TEXT), number (NUMBER), boolean (BOOLEAN), dictionary entry id (DICTIONARY)
 */
public record ProductRequest(String ean, String name, Long categoryId, ProductStatus status,
		List<AttributeInput> attributes) {

	public record AttributeInput(Long attributeId, List<JsonNode> values) {
	}
}

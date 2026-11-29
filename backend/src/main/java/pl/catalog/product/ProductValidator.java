package pl.catalog.product;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import tools.jackson.databind.JsonNode;

import pl.catalog.attribute.Attribute;
import pl.catalog.attribute.AttributeType;
import pl.catalog.category.CategoryTree;
import pl.catalog.category.EffectiveAttribute;
import pl.catalog.common.FieldViolation;

/**
 * Turns a {@link ProductRequest} into clean, typed values, or a list of field errors.
 *
 * <p>Two levels of rules:
 * <ul>
 * <li>Always: EAN-13 checksum, name present, a known category, attributes that the category defines
 * (own or inherited), values of the attribute's type, a single value for single-valued attributes,
 * dictionary entries that belong to the attribute.</li>
 * <li>Only for ACTIVE: every required attribute has a value. A DRAFT may be saved incomplete; that
 * is what the completeness counter is for.</li>
 * </ul>
 *
 * <p>Pure logic over the in-memory category tree; the only database question (which attribute does
 * a dictionary entry belong to) is passed in as {@link DictionaryOwners}, so it is unit-testable.
 */
public final class ProductValidator {

	static final int NAME_MAX = 300;
	static final int TEXT_MAX = 2000;
	static final int VALUES_MAX = 100;
	/** value_number is numeric(19,4): up to 15 integer digits and 4 decimals. */
	static final int NUMBER_INTEGER_DIGITS = 15;
	static final int NUMBER_DECIMALS = 4;

	/** For the given dictionary entry ids, the attribute each belongs to; unknown ids are absent. */
	@FunctionalInterface
	public interface DictionaryOwners {
		Map<Long, Long> attributeIdsOf(Collection<Long> entryIds);
	}

	/**
	 * @param values attribute id → its non-empty, cleaned values (attributes without values are absent)
	 */
	record ValidProduct(String ean, String name, long categoryId, ProductStatus status,
			Map<Long, List<AttributeValue>> values, Completeness completeness) {
	}

	/**
	 * @param product    present only when there are no violations
	 * @param ean        the cleaned EAN when it is well-formed (for the uniqueness check that needs the DB),
	 *                   even if other fields are invalid
	 */
	record Result(Optional<ValidProduct> product, String ean, List<FieldViolation> violations) {
	}

	private ProductValidator() {
	}

	static Result validate(ProductRequest request, CategoryTree tree, DictionaryOwners dictionary) {
		List<FieldViolation> violations = new ArrayList<>();

		String ean = trimToNull(request.ean());
		if (ean == null) {
			violations.add(new FieldViolation("ean", "REQUIRED", "EAN is required"));
		} else if (!Ean13.isValid(ean)) {
			violations.add(new FieldViolation("ean", "INVALID_EAN", "Not a valid EAN-13 (13 digits, correct check digit)"));
			ean = null;
		}

		String name = trimToNull(request.name());
		if (name == null) {
			violations.add(new FieldViolation("name", "REQUIRED", "Name is required"));
		} else if (name.length() > NAME_MAX) {
			violations.add(new FieldViolation("name", "TOO_LONG", "Name is longer than " + NAME_MAX + " characters"));
		}

		if (request.status() == null) {
			violations.add(new FieldViolation("status", "REQUIRED", "Status is required"));
		}

		Long categoryId = request.categoryId();
		if (categoryId == null) {
			violations.add(new FieldViolation("categoryId", "REQUIRED", "Category is required"));
			return new Result(Optional.empty(), ean, violations);
		}
		if (!tree.contains(categoryId)) {
			violations.add(new FieldViolation("categoryId", "UNKNOWN_CATEGORY", "Category " + categoryId + " does not exist"));
			return new Result(Optional.empty(), ean, violations);
		}

		Map<Long, List<AttributeValue>> values = parseValues(request, tree, categoryId, dictionary, violations);

		List<EffectiveAttribute> effective = tree.effectiveAttributes(categoryId);
		Completeness completeness = Completeness.of(effective, values.keySet());
		if (request.status() == ProductStatus.ACTIVE && !completeness.complete()) {
			violations.add(new FieldViolation("status", "INCOMPLETE_FOR_ACTIVE", "An active product needs all required "
					+ "attributes: " + completeness.filled() + "/" + completeness.total() + " filled"));
			for (long missing : completeness.missingRequired()) {
				violations.add(new FieldViolation(field(missing), "REQUIRED_FOR_ACTIVE",
						"Required to publish the product"));
			}
		}

		if (!violations.isEmpty()) {
			return new Result(Optional.empty(), ean, violations);
		}
		return new Result(Optional.of(new ValidProduct(ean, name, categoryId, request.status(), values, completeness)),
				ean, List.of());
	}

	private static Map<Long, List<AttributeValue>> parseValues(ProductRequest request, CategoryTree tree,
			long categoryId, DictionaryOwners dictionary, List<FieldViolation> violations) {

		Map<Long, List<AttributeValue>> values = new LinkedHashMap<>();
		Map<Long, List<Long>> entriesToCheck = new LinkedHashMap<>(); // attribute id → entry ids
		Set<Long> seen = new HashSet<>();

		for (ProductRequest.AttributeInput input : request.attributes() == null
				? List.<ProductRequest.AttributeInput>of() : request.attributes()) {
			if (input == null || input.attributeId() == null) {
				violations.add(new FieldViolation("attributes", "INVALID_VALUE", "attributeId is required"));
				continue;
			}
			long attributeId = input.attributeId();
			String field = field(attributeId);
			if (!seen.add(attributeId)) {
				violations.add(new FieldViolation(field, "DUPLICATE_ATTRIBUTE", "Attribute listed more than once"));
				continue;
			}
			Optional<EffectiveAttribute> effective = tree.effectiveAttribute(categoryId, attributeId);
			if (effective.isEmpty()) {
				violations.add(new FieldViolation(field, "NOT_IN_CATEGORY",
						"Attribute " + attributeId + " is not defined for this category or its parents"));
				continue;
			}
			Attribute attribute = effective.get().attribute();
			List<AttributeValue> parsed = parseShape(attribute, input.values(), field, violations);
			if (parsed == null || parsed.isEmpty()) {
				continue;
			}
			values.put(attributeId, parsed);
			if (attribute.type() == AttributeType.DICTIONARY) {
				entriesToCheck.put(attributeId, parsed.stream()
						.map(v -> ((AttributeValue.DictionaryRef) v).entryId()).toList());
			}
		}

		if (!entriesToCheck.isEmpty()) {
			Map<Long, Long> owners = dictionary.attributeIdsOf(
					entriesToCheck.values().stream().flatMap(List::stream).distinct().toList());
			entriesToCheck.forEach((attributeId, entryIds) -> {
				for (long entryId : entryIds) {
					if (!attributeId.equals(owners.get(entryId))) {
						violations.add(new FieldViolation(field(attributeId), "UNKNOWN_DICTIONARY_ENTRY",
								"Dictionary entry " + entryId + " does not exist in this attribute's dictionary"));
						values.remove(attributeId);
						break;
					}
				}
			});
		}
		return values;
	}

	/**
	 * The values of one attribute, checked exactly as in the product form: type, single/multi,
	 * duplicates, and dictionary entries belonging to the attribute. Used by bulk change, which sets
	 * one attribute on many products.
	 *
	 * @return the cleaned values (possibly empty), or {@code null} if a violation was added
	 */
	public static List<AttributeValue> parseAttributeValues(Attribute attribute, List<JsonNode> raw, String field,
			DictionaryOwners dictionary, List<FieldViolation> violations) {
		List<AttributeValue> parsed = parseShape(attribute, raw, field, violations);
		if (parsed == null || parsed.isEmpty() || attribute.type() != AttributeType.DICTIONARY) {
			return parsed;
		}
		List<Long> entryIds = parsed.stream().map(v -> ((AttributeValue.DictionaryRef) v).entryId()).toList();
		Map<Long, Long> owners = dictionary.attributeIdsOf(entryIds);
		for (long entryId : entryIds) {
			if (!Long.valueOf(attribute.id()).equals(owners.get(entryId))) {
				violations.add(new FieldViolation(field, "UNKNOWN_DICTIONARY_ENTRY",
						"Dictionary entry " + entryId + " does not exist in this attribute's dictionary"));
				return null;
			}
		}
		return parsed;
	}

	/** Type, multiplicity, count and duplicates; {@code null} if a violation was added. */
	private static List<AttributeValue> parseShape(Attribute attribute, List<JsonNode> raw, String field,
			List<FieldViolation> violations) {
		List<AttributeValue> parsed = parseAll(attribute, raw, field, violations);
		if (parsed == null || parsed.isEmpty()) {
			return parsed;
		}
		if (parsed.size() > 1 && !attribute.multiValued()) {
			violations.add(new FieldViolation(field, "NOT_MULTI_VALUED", "Attribute accepts a single value"));
			return null;
		}
		if (parsed.size() > VALUES_MAX) {
			violations.add(new FieldViolation(field, "TOO_MANY_VALUES", "At most " + VALUES_MAX + " values"));
			return null;
		}
		if (hasDuplicates(parsed)) {
			violations.add(new FieldViolation(field, "DUPLICATE_VALUE", "The same value is given more than once"));
			return null;
		}
		return parsed;
	}

	/** @return parsed values, empty for no value, or {@code null} when a value was invalid (violation added) */
	private static List<AttributeValue> parseAll(Attribute attribute, List<JsonNode> raw, String field,
			List<FieldViolation> violations) {
		if (raw == null) {
			return List.of();
		}
		List<AttributeValue> parsed = new ArrayList<>(raw.size());
		for (JsonNode node : raw) {
			Parsed p = parse(attribute, node);
			if (p.error() != null) {
				violations.add(new FieldViolation(field, p.error(), p.message()));
				return null;
			}
			if (p.value() != null) { // null = blank text, treated as "no value"
				parsed.add(p.value());
			}
		}
		return parsed;
	}

	private record Parsed(AttributeValue value, String error, String message) {
		static Parsed ok(AttributeValue value) {
			return new Parsed(value, null, null);
		}

		static Parsed error(String code, String message) {
			return new Parsed(null, code, message);
		}
	}

	private static Parsed parse(Attribute attribute, JsonNode node) {
		if (node == null || node.isNull()) {
			return Parsed.error("INVALID_VALUE", "null is not a value; leave the attribute out instead");
		}
		return switch (attribute.type()) {
			case TEXT -> {
				if (!node.isString()) {
					yield Parsed.error("INVALID_VALUE", "Expected text");
				}
				String text = node.stringValue().strip();
				if (text.isEmpty()) {
					yield Parsed.ok(null);
				}
				yield text.length() > TEXT_MAX
						? Parsed.error("TOO_LONG", "Text is longer than " + TEXT_MAX + " characters")
						: Parsed.ok(new AttributeValue.Text(text));
			}
			case NUMBER -> parseNumber(node);
			case BOOLEAN -> node.isBoolean()
					? Parsed.ok(new AttributeValue.Bool(node.booleanValue()))
					: Parsed.error("INVALID_VALUE", "Expected true or false");
			case DICTIONARY -> node.isIntegralNumber() && node.canConvertToLong() && node.longValue() > 0
					? Parsed.ok(new AttributeValue.DictionaryRef(node.longValue()))
					: Parsed.error("INVALID_VALUE", "Expected a dictionary entry id");
		};
	}

	private static Parsed parseNumber(JsonNode node) {
		BigDecimal number;
		if (node.isNumber()) {
			number = node.decimalValue();
		} else if (node.isString()) {
			try {
				number = new BigDecimal(node.stringValue().strip());
			} catch (NumberFormatException e) {
				return Parsed.error("INVALID_VALUE", "Expected a number");
			}
		} else {
			return Parsed.error("INVALID_VALUE", "Expected a number");
		}
		BigDecimal stripped = number.stripTrailingZeros();
		if (stripped.scale() > NUMBER_DECIMALS) {
			return Parsed.error("TOO_MANY_DECIMALS", "At most " + NUMBER_DECIMALS + " decimal places");
		}
		if (stripped.precision() - stripped.scale() > NUMBER_INTEGER_DIGITS) {
			return Parsed.error("NUMBER_OUT_OF_RANGE", "At most " + NUMBER_INTEGER_DIGITS + " digits before the decimal point");
		}
		return Parsed.ok(new AttributeValue.Number(stripped.scale() < 0 ? stripped.setScale(0) : stripped));
	}

	private static boolean hasDuplicates(List<AttributeValue> values) {
		Set<Object> keys = new HashSet<>();
		for (AttributeValue v : values) {
			Object key = switch (v) {
				case AttributeValue.Text t -> t.value();
				case AttributeValue.Number n -> n.value(); // already stripped: 1.0 and 1 compare equal
				case AttributeValue.Bool b -> b.value();
				case AttributeValue.DictionaryRef d -> d.entryId();
			};
			if (!keys.add(key)) {
				return true;
			}
		}
		return false;
	}

	static String field(long attributeId) {
		return "attributes." + attributeId;
	}

	private static String trimToNull(String s) {
		if (s == null) {
			return null;
		}
		String t = s.strip();
		return t.isEmpty() ? null : t;
	}
}

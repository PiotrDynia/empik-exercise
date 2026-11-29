package pl.catalog.product;

import java.math.BigDecimal;
import java.util.Objects;

/** A single typed attribute value; maps to exactly one value column of product_attribute_value. */
public sealed interface AttributeValue {

	/** The value as the API's JSON shows it: string, number, boolean, or dictionary entry id. */
	default Object toJson() {
		return switch (this) {
			case Text t -> t.value();
			case Number n -> n.value();
			case Bool b -> b.value();
			case DictionaryRef d -> d.entryId();
		};
	}

	record Text(String value) implements AttributeValue {
		public Text {
			Objects.requireNonNull(value);
		}
	}

	/**
	 * Kept in canonical form (no trailing zeros, never exponent notation), so 12.5000 read from the
	 * numeric(19,4) column equals 12.5 from a request: bulk change relies on equals() to detect
	 * "unchanged".
	 */
	record Number(BigDecimal value) implements AttributeValue {
		public Number {
			Objects.requireNonNull(value);
			BigDecimal stripped = value.stripTrailingZeros();
			value = stripped.scale() < 0 ? stripped.setScale(0) : stripped;
		}
	}

	record Bool(boolean value) implements AttributeValue {
	}

	record DictionaryRef(long entryId) implements AttributeValue {
	}
}

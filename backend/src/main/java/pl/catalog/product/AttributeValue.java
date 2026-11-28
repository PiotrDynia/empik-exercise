package pl.catalog.product;

import java.math.BigDecimal;
import java.util.Objects;

/** A single typed attribute value; maps to exactly one value column of product_attribute_value. */
public sealed interface AttributeValue {

	record Text(String value) implements AttributeValue {
		public Text {
			Objects.requireNonNull(value);
		}
	}

	record Number(BigDecimal value) implements AttributeValue {
		public Number {
			Objects.requireNonNull(value);
		}
	}

	record Bool(boolean value) implements AttributeValue {
	}

	record DictionaryRef(long entryId) implements AttributeValue {
	}
}

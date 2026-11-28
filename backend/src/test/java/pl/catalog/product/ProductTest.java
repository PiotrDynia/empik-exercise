package pl.catalog.product;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

import pl.catalog.product.AttributeValue.Number;
import pl.catalog.product.AttributeValue.Text;

class ProductTest {

	static final Instant T0 = Instant.parse("2026-01-01T00:00:00Z");
	static final Instant T1 = Instant.parse("2026-01-02T00:00:00Z");

	final Product product = new Product("5901234123457", "Produkt", 1, T0);

	@Test
	void newProductIsDraft() {
		assertThat(product.getStatus()).isEqualTo(ProductStatus.DRAFT);
		assertThat(product.getUpdatedAt()).isEqualTo(T0);
	}

	@Test
	void replaceValuesReusesExistingRowsByPosition() {
		product.replaceValues(100, List.of(new Text("Anna"), new Text("Jan")), T0);
		ProductAttributeValue firstRow = product.getValues().get(0);

		product.replaceValues(100, List.of(new Text("Ewa"), new Text("Jan"), new Text("Olga")), T1);

		assertThat(product.getValues().get(0)).isSameAs(firstRow); // updated in place, not re-inserted
		assertThat(product.valuesByAttribute().get(100L))
				.containsExactly(new Text("Ewa"), new Text("Jan"), new Text("Olga"));
		assertThat(product.getUpdatedAt()).isEqualTo(T1);
	}

	@Test
	void replaceValuesRemovesSurplusPositions() {
		product.replaceValues(100, List.of(new Text("Anna"), new Text("Jan")), T0);

		product.replaceValues(100, List.of(new Text("Anna")), T1);

		assertThat(product.getValues()).extracting(ProductAttributeValue::getPosition).containsExactly(0);
	}

	@Test
	void retainValuesOfDropsAttributesNotInNewCategory() {
		product.replaceValues(100, List.of(new Text("Anna")), T0);
		product.replaceValues(102, List.of(new Number(new BigDecimal("320"))), T0);

		product.retainValuesOf(Set.of(102L), T1);

		assertThat(product.valuesByAttribute()).containsOnlyKeys(102L);
	}

	@Test
	void cannotBeActiveWhenIncomplete() {
		assertThatThrownBy(() -> product.applyCompletenessAndStatus(9, 7, ProductStatus.ACTIVE, T1))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("7/9");
		assertThat(product.getStatus()).isEqualTo(ProductStatus.DRAFT);
	}

	@Test
	void canBeActiveWhenComplete() {
		product.applyCompletenessAndStatus(9, 9, ProductStatus.ACTIVE, T1);

		assertThat(product.getStatus()).isEqualTo(ProductStatus.ACTIVE);
		assertThat(product.getRequiredFilled()).isEqualTo(9);
	}
}

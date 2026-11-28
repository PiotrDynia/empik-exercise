package pl.catalog.product;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class Ean13Test {

	@Test
	void computesCheckDigit() {
		assertThat(Ean13.checkDigit("590123412345")).isEqualTo(7);
		assertThat(Ean13.withCheckDigit("400638133393")).isEqualTo("4006381333931");
	}

	@Test
	void validates() {
		assertThat(Ean13.isValid("5901234123457")).isTrue();
		assertThat(Ean13.isValid("5901234123458")).isFalse(); // wrong check digit
		assertThat(Ean13.isValid("590123412345")).isFalse(); // too short
		assertThat(Ean13.isValid("59012341234a7")).isFalse();
		assertThat(Ean13.isValid(null)).isFalse();
	}

	@Test
	void rejectsMalformedInputForCheckDigit() {
		assertThatThrownBy(() -> Ean13.checkDigit("123")).isInstanceOf(IllegalArgumentException.class);
	}
}

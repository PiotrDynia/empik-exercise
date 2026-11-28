package pl.catalog.dictionary;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class DictionaryValuesTest {

	@Test
	void cleanTrimsAndCollapsesWhitespace() {
		assertThat(DictionaryValues.clean("  Wydawnictwo \t  Znak ")).isEqualTo("Wydawnictwo Znak");
	}

	@Test
	void normalizeIgnoresCaseIncludingPolishLetters() {
		assertThat(DictionaryValues.normalize(" ŁÓDŹ  Press ")).isEqualTo("łódź press");
		assertThat(DictionaryValues.normalize("Znak")).isEqualTo(DictionaryValues.normalize("  ZNAK"));
	}
}

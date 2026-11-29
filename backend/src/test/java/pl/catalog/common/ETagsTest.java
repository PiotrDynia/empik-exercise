package pl.catalog.common;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.web.ErrorResponseException;

class ETagsTest {

	@Test
	void versionRoundTripsThroughTheETag() {
		assertThat(ETags.of(7)).isEqualTo("\"7\"");
		assertThat(ETags.parseIfMatch("\"7\"")).isEqualTo(7);
		assertThat(ETags.parseIfMatch("W/\"7\"")).isEqualTo(7);
		assertThat(ETags.parseIfMatch(" 7 ")).isEqualTo(7);
	}

	@Test
	void missingIfMatchIs428AndGarbageIs400() {
		assertThatThrownBy(() -> ETags.parseIfMatch(null))
				.isInstanceOfSatisfying(ErrorResponseException.class,
						e -> assertThat(e.getStatusCode().value()).isEqualTo(428));
		assertThatThrownBy(() -> ETags.parseIfMatch("*")).isInstanceOf(BadRequestException.class);
		assertThatThrownBy(() -> ETags.parseIfMatch("\"abc\"")).isInstanceOf(BadRequestException.class);
	}
}

package pl.catalog;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

/** Framework-level errors come out as problem details with a code and a useful detail, like our own. */
class ApiErrorsIT extends AbstractIntegrationTest {

	@Autowired
	MockMvcTester mvc;

	@Test
	void invalidParametersNameTheParameter() {
		assertThat(mvc.get().uri("/api/products/abc")).hasStatus(400)
				.bodyJson().isLenientlyEqualTo("""
						{"code": "INVALID_PARAMETER", "detail": "Invalid value 'abc' for parameter 'id'"}""");
		assertThat(mvc.get().uri("/api/products?status=FOO")).hasStatus(400)
				.bodyJson().isLenientlyEqualTo("""
						{"code": "INVALID_PARAMETER", "detail": "Invalid value 'FOO' for parameter 'status'"}""");
		assertThat(mvc.get().uri("/api/products?page=-1&size=500")).hasStatus(400)
				.bodyJson().satisfies(json -> {
					assertThat(json).extractingPath("$.code").isEqualTo("INVALID_PARAMETER");
					assertThat(json).extractingPath("$.detail").asString().contains("page:").contains("size:");
				});
	}

	@Test
	void unreadableBodiesSayWhichFieldIsWrong() {
		assertThat(mvc.post().uri("/api/products").contentType(MediaType.APPLICATION_JSON).content("{\"name\":"))
				.hasStatus(400)
				.bodyJson().isLenientlyEqualTo("""
						{"code": "MALFORMED_REQUEST", "detail": "Malformed JSON request body"}""");
		assertThat(mvc.post().uri("/api/products").contentType(MediaType.APPLICATION_JSON).content("{\"status\": \"FOO\"}"))
				.hasStatus(400)
				.bodyJson().isLenientlyEqualTo("""
						{"code": "MALFORMED_REQUEST", "detail": "Invalid value for field 'status'"}""");
	}

	@Test
	void otherFrameworkErrorsGetACodeFromTheirStatus() {
		assertThat(mvc.get().uri("/api/nope")).hasStatus(404)
				.bodyJson().isLenientlyEqualTo("""
						{"code": "NOT_FOUND"}""");
		assertThat(mvc.delete().uri("/api/products/1")).hasStatus(405)
				.bodyJson().isLenientlyEqualTo("""
						{"code": "METHOD_NOT_ALLOWED"}""");
		assertThat(mvc.post().uri("/api/products").contentType(MediaType.TEXT_PLAIN).content("x")).hasStatus(415)
				.bodyJson().isLenientlyEqualTo("""
						{"code": "UNSUPPORTED_MEDIA_TYPE"}""");
	}
}

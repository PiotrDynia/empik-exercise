package pl.catalog.common;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.http.ProblemDetail;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.ServletWebRequest;

class ApiExceptionHandlerTest {

	@Test
	void unexpectedErrorsBecomeAGeneric500WithoutInternals() {
		var response = new ApiExceptionHandler().handleUnexpected(
				new IllegalStateException("password=secret at db-host:5432"),
				new ServletWebRequest(new MockHttpServletRequest("GET", "/api/products")));

		assertThat(response.getStatusCode().value()).isEqualTo(500);
		ProblemDetail problem = (ProblemDetail) response.getBody();
		assertThat(problem.getProperties()).containsEntry("code", "INTERNAL_ERROR");
		assertThat(problem.getDetail()).doesNotContain("secret").doesNotContain("db-host");
	}
}

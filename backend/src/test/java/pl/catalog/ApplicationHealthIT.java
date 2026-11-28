package pl.catalog;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.web.client.RestClient;

/** Context starts against real Postgres (Flyway migrates, Hibernate validates the mapping). */
class ApplicationHealthIT extends AbstractIntegrationTest {

	@LocalServerPort
	int port;

	@Test
	void healthEndpointReportsUp() {
		String body = RestClient.create("http://localhost:" + port)
				.get().uri("/actuator/health")
				.retrieve()
				.body(String.class);

		assertThat(body).contains("\"status\":\"UP\"");
	}
}

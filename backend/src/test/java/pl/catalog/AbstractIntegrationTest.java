package pl.catalog;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;

/**
 * Base for integration tests. All of them share one Spring context configuration, so Spring's
 * test context cache reuses a single application context and a single Postgres container.
 * Startup seeding is off: tests arrange their own data (the seeder has its own test). The bulk
 * worker's scheduler is off too: bulk tests run the worker synchronously.
 *
 * <p>MockMvc runs requests on the test thread, so API tests see data inserted inside the test's
 * (rolled-back) transaction.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
		"catalog.seed.enabled=false", "catalog.bulk.worker-enabled=false" })
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
public abstract class AbstractIntegrationTest {
}

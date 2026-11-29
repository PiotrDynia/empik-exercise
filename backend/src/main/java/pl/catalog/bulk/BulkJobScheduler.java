package pl.catalog.bulk;

import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * Polls for queued jobs. Polling the database (instead of a message broker) keeps the setup to one
 * Postgres; a job waits at most one poll interval before it starts.
 */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnBooleanProperty(name = "catalog.bulk.worker-enabled", matchIfMissing = true)
class BulkJobScheduler {

	private final BulkJobWorker worker;

	BulkJobScheduler(BulkJobWorker worker) {
		this.worker = worker;
	}

	@Scheduled(fixedDelayString = "${catalog.bulk.poll-interval:1s}")
	void poll() {
		while (worker.runOnce()) {
			// keep going while jobs are queued
		}
	}
}

package pl.catalog.bulk;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * @param workerEnabled run the background worker in this instance (tests drive it by hand)
 * @param chunkSize     products per transaction: small enough to keep locks short, big enough to
 *                      amortize the per-chunk queries
 * @param pollInterval  how often an idle worker looks for queued jobs
 * @param staleAfter    a RUNNING job whose heartbeat is older than this lost its worker and is resumed
 * @param maxIds        largest explicit selection (ticked rows); larger sets go through a filter
 */
@ConfigurationProperties("catalog.bulk")
public record BulkProperties(
		@DefaultValue("true") boolean workerEnabled,
		@DefaultValue("500") int chunkSize,
		@DefaultValue("1s") Duration pollInterval,
		@DefaultValue("60s") Duration staleAfter,
		@DefaultValue("10000") int maxIds) {
}

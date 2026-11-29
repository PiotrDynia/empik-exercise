package pl.catalog.bulk;

import java.net.URI;
import java.util.List;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import pl.catalog.common.BadRequestException;
import pl.catalog.common.PageResponse;

@RestController
@RequestMapping("/api/bulk-jobs")
class BulkJobController {

	private final BulkJobService service;

	BulkJobController(BulkJobService service) {
		this.service = service;
	}

	/**
	 * Starts a bulk change. 202 Accepted: the selection is snapshotted, the change runs in the
	 * background; poll {@code Location} for progress. 422 with field errors.
	 */
	@PostMapping
	ResponseEntity<BulkJobResponse> submit(@RequestBody BulkJobRequest request) {
		BulkJobResponse job = service.submit(request);
		return ResponseEntity.accepted().location(URI.create("/api/bulk-jobs/" + job.id())).body(job);
	}

	/** Progress (processed / total) and, once done, the summary with skipped reasons. */
	@GetMapping("/{id}")
	BulkJobResponse get(@PathVariable long id) {
		return service.get(id);
	}

	/** Report details, e.g. {@code ?status=SKIPPED} for the products that were not changed and why. */
	@GetMapping("/{id}/items")
	PageResponse<BulkJobResponse.Item> items(@PathVariable long id,
			@RequestParam(required = false) String status,
			@RequestParam(defaultValue = "0") @Min(0) @Max(100_000) int page,
			@RequestParam(defaultValue = "50") @Min(1) @Max(100) int size) {
		if (status != null && !BulkJobService.ITEM_STATUSES.contains(status)) {
			throw new BadRequestException("INVALID_STATUS", "status must be one of " + BulkJobService.ITEM_STATUSES);
		}
		return service.items(id, status, page, size);
	}

	@GetMapping
	List<BulkJobResponse> recent(@RequestParam(defaultValue = "10") @Min(1) @Max(50) int limit) {
		return service.recent(limit);
	}
}

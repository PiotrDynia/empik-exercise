package pl.catalog.bulk;

/**
 * What happened to one product of a bulk job.
 *
 * @param status UPDATED, UNCHANGED, SKIPPED or FAILED
 * @param reason for SKIPPED: NOT_APPLICABLE (the category doesn't have the attribute) or
 *               WOULD_BREAK_ACTIVE (clearing a required attribute of an active product); for FAILED: ERROR
 */
record ItemResult(String status, String reason) {

	static final ItemResult UPDATED = new ItemResult("UPDATED", null);
	static final ItemResult UNCHANGED = new ItemResult("UNCHANGED", null);
	static final ItemResult NOT_APPLICABLE = new ItemResult("SKIPPED", "NOT_APPLICABLE");
	static final ItemResult WOULD_BREAK_ACTIVE = new ItemResult("SKIPPED", "WOULD_BREAK_ACTIVE");
	static final ItemResult ERROR = new ItemResult("FAILED", "ERROR");
}

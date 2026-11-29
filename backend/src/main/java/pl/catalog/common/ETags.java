package pl.catalog.common;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

/**
 * ETags for optimistic locking: the ETag is the entity's {@code version}. A client sends it back in
 * {@code If-Match}; an update without it would silently overwrite other people's changes, so it is
 * mandatory (428 Precondition Required, RFC 6585).
 */
public final class ETags {

	private static final Pattern VERSION = Pattern.compile("^(?:W/)?\"?(\\d{1,18})\"?$");

	private ETags() {
	}

	public static String of(long version) {
		return "\"" + version + "\"";
	}

	/** Parses {@code "3"} (also tolerates {@code W/"3"} and a bare {@code 3}) into the version. */
	public static long parseIfMatch(String ifMatch) {
		if (ifMatch == null || ifMatch.isBlank()) {
			ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.PRECONDITION_REQUIRED,
					"If-Match header with the ETag from GET is required");
			problem.setProperty("code", "IF_MATCH_REQUIRED");
			throw new ErrorResponseException(HttpStatus.PRECONDITION_REQUIRED, problem, null);
		}
		Matcher m = VERSION.matcher(ifMatch.trim());
		if (!m.matches()) {
			throw new BadRequestException("INVALID_IF_MATCH", "If-Match must be an ETag like \"3\", got: " + ifMatch);
		}
		return Long.parseLong(m.group(1));
	}
}

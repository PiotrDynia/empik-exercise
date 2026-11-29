package pl.catalog.common;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

/**
 * 409: the resource changed since the client read it (optimistic locking). The body includes the
 * current server state ({@code current}), so the UI can show what changed without another request.
 */
public class ConflictException extends ErrorResponseException {

	public ConflictException(String code, String detail, Object current) {
		super(HttpStatus.CONFLICT, problem(code, detail, current), null);
	}

	private static ProblemDetail problem(String code, String detail, Object current) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, detail);
		problem.setProperty("code", code);
		problem.setProperty("current", current);
		return problem;
	}
}

package pl.catalog.common;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

/** 404 rendered as RFC 7807 problem details, with a machine-readable {@code code} for the UI. */
public class NotFoundException extends ErrorResponseException {

	public NotFoundException(String resource, Object id) {
		super(HttpStatus.NOT_FOUND, problem(resource, id), null);
	}

	private static ProblemDetail problem(String resource, Object id) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, resource + " " + id + " not found");
		problem.setProperty("code", "NOT_FOUND");
		return problem;
	}
}

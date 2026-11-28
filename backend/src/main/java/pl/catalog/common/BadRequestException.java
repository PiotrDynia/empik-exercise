package pl.catalog.common;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

/** 400 rendered as RFC 7807 problem details; {@code code} lets the UI show a translated message. */
public class BadRequestException extends ErrorResponseException {

	public BadRequestException(String code, String detail) {
		super(HttpStatus.BAD_REQUEST, problem(code, detail), null);
	}

	private static ProblemDetail problem(String code, String detail) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, detail);
		problem.setProperty("code", code);
		return problem;
	}
}

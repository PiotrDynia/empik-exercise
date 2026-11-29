package pl.catalog.common;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

/**
 * 422: the request is well-formed but breaks business rules. Carries every violation found, not
 * just the first, so the form can mark all invalid fields at once.
 */
public class ValidationException extends ErrorResponseException {

	private final List<FieldViolation> violations;

	public ValidationException(List<FieldViolation> violations) {
		super(HttpStatus.UNPROCESSABLE_CONTENT, problem(violations), null);
		this.violations = List.copyOf(violations);
	}

	public List<FieldViolation> violations() {
		return violations;
	}

	private static ProblemDetail problem(List<FieldViolation> violations) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.UNPROCESSABLE_CONTENT,
				violations.size() + " validation error(s)");
		problem.setProperty("code", "VALIDATION_FAILED");
		problem.setProperty("errors", violations);
		return problem;
	}
}

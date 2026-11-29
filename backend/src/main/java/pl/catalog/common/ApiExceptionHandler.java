package pl.catalog.common;

import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.lang.Nullable;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import tools.jackson.core.JacksonException;

/**
 * Every error leaves the API as RFC 7807 problem details with a machine-readable {@code code}, so
 * the UI handles all of them one way:
 * <ul>
 * <li>our own exceptions already carry a code (VALIDATION_FAILED, VERSION_CONFLICT, NOT_FOUND...);</li>
 * <li>framework errors (bad parameter, malformed JSON, wrong method...) get one here, plus a detail
 * that names the offending parameter or field;</li>
 * <li>anything unexpected becomes a 500 with a generic detail: the cause is logged, not sent.</li>
 * </ul>
 * Replaces Spring Boot's built-in problem-details handler (spring.mvc.problemdetails.enabled).
 */
@RestControllerAdvice
class ApiExceptionHandler extends ResponseEntityExceptionHandler {

	private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

	/** ?page=-1, ?size=500: which parameter and why, not just "Validation failure". */
	@Override
	protected ResponseEntity<Object> handleHandlerMethodValidationException(HandlerMethodValidationException ex,
			HttpHeaders headers, HttpStatusCode status, WebRequest request) {
		String detail = ex.getParameterValidationResults().stream()
				.flatMap(result -> result.getResolvableErrors().stream()
						.map(error -> result.getMethodParameter().getParameterName() + ": " + error.getDefaultMessage()))
				.collect(Collectors.joining("; "));
		return problem(HttpStatus.BAD_REQUEST, "INVALID_PARAMETER", detail.isEmpty() ? "Invalid parameter" : detail,
				headers, request);
	}

	/** Malformed JSON, or a value of the wrong type such as {"status": "FOO"}. */
	@Override
	protected ResponseEntity<Object> handleHttpMessageNotReadable(HttpMessageNotReadableException ex,
			HttpHeaders headers, HttpStatusCode status, WebRequest request) {
		String field = ex.getMostSpecificCause() instanceof JacksonException jackson ? fieldPath(jackson.getPath()) : "";
		String detail = field.isEmpty() ? "Malformed JSON request body"
				: "Invalid value for field '" + field + "'";
		return problem(HttpStatus.BAD_REQUEST, "MALFORMED_REQUEST", detail, headers, request);
	}

	/** /api/products/abc, ?status=FOO */
	@ExceptionHandler(MethodArgumentTypeMismatchException.class)
	ResponseEntity<Object> handleTypeMismatch(MethodArgumentTypeMismatchException ex, WebRequest request) {
		return problem(HttpStatus.BAD_REQUEST, "INVALID_PARAMETER",
				"Invalid value '" + ex.getValue() + "' for parameter '" + ex.getName() + "'", new HttpHeaders(), request);
	}

	@ExceptionHandler(Exception.class)
	ResponseEntity<Object> handleUnexpected(Exception ex, WebRequest request) {
		log.error("Unexpected error on {}", request.getDescription(false), ex);
		return problem(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR",
				"Unexpected server error; it has been logged", new HttpHeaders(), request);
	}

	/** Adds a code to framework problems that don't have one (404 no route, 405, 415...). */
	@Override
	protected ResponseEntity<Object> createResponseEntity(@Nullable Object body, HttpHeaders headers,
			HttpStatusCode statusCode, WebRequest request) {
		if (body instanceof ProblemDetail problem
				&& (problem.getProperties() == null || !problem.getProperties().containsKey("code"))) {
			HttpStatus status = HttpStatus.resolve(statusCode.value());
			problem.setProperty("code", status == null ? "HTTP_" + statusCode.value() : status.name());
		}
		return super.createResponseEntity(body, headers, statusCode, request);
	}

	private ResponseEntity<Object> problem(HttpStatus status, String code, String detail, HttpHeaders headers,
			WebRequest request) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
		problem.setProperty("code", code);
		return Objects.requireNonNull(handleExceptionInternal(new RuntimeException(detail), problem, headers, status, request));
	}

	/** [attributes, 0, values] → "attributes[0].values" */
	private static String fieldPath(List<JacksonException.Reference> path) {
		StringBuilder sb = new StringBuilder();
		for (JacksonException.Reference ref : path) {
			if (ref.getPropertyName() != null) {
				sb.append(sb.isEmpty() ? "" : ".").append(ref.getPropertyName());
			} else if (ref.getIndex() >= 0) {
				sb.append('[').append(ref.getIndex()).append(']');
			}
		}
		return sb.toString();
	}
}

package dev.ikechi.lendflow.web;

import java.util.LinkedHashMap;
import java.util.Map;

import dev.ikechi.lendflow.domain.application.IllegalTransitionException;
import dev.ikechi.lendflow.domain.application.MakerCheckerViolation;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/** Every API error is an RFC 7807 problem document. */
@RestControllerAdvice
public class ApiExceptionHandler extends ResponseEntityExceptionHandler {

	private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

	/** Spring answers a few server errors itself, such as a response it can't write; don't let them pass unseen. */
	@Override
	protected ResponseEntity<Object> handleExceptionInternal(Exception ex, Object body, HttpHeaders headers,
			HttpStatusCode status, WebRequest request) {
		if (status.is5xxServerError()) {
			log.error("Request failed with {}", status.value(), ex);
		}
		return super.handleExceptionInternal(ex, body, headers, status, request);
	}

	/** Field-level validation failures: 400 with an {@code errors} map of field to message. */
	@Override
	protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException ex,
			HttpHeaders headers, HttpStatusCode status, WebRequest request) {
		Map<String, String> errors = new LinkedHashMap<>();
		for (FieldError error : ex.getBindingResult().getFieldErrors()) {
			errors.putIfAbsent(error.getField(), error.getDefaultMessage());
		}
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Some fields are invalid.");
		problem.setTitle("Invalid request");
		problem.setProperty("errors", errors);
		return ResponseEntity.badRequest().headers(headers).body(problem);
	}

	@ExceptionHandler(ApiProblemException.class)
	ProblemDetail handleApiProblem(ApiProblemException ex) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(ex.status(), ex.getMessage());
		problem.setTitle(ex.title());
		if (!ex.errors().isEmpty()) {
			problem.setProperty("errors", ex.errors());
		}
		return problem;
	}

	/** A status change the application state machine forbids, e.g. approving a declined application. */
	@ExceptionHandler(IllegalTransitionException.class)
	ProblemDetail handleIllegalTransition(IllegalTransitionException ex) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, ex.getMessage());
		problem.setTitle("Not allowed in this status");
		problem.setProperty("status", ex.from().name());
		return problem;
	}

	@ExceptionHandler(MakerCheckerViolation.class)
	ProblemDetail handleMakerChecker(MakerCheckerViolation ex) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN, ex.getMessage());
		problem.setTitle("Maker-checker rule");
		problem.setProperty("reason", ex.reason().name());
		return problem;
	}

	/** Two people changed the same record at once; the loser retries with fresh data. */
	@ExceptionHandler({ OptimisticLockingFailureException.class, DataIntegrityViolationException.class })
	ProblemDetail handleConflict(RuntimeException ex) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT,
				"Someone else changed this record at the same time. Reload and try again.");
		problem.setTitle("Conflicting change");
		return problem;
	}

	/** Domain rules that well-formed input can still break (e.g. fee larger than the principal): 422. */
	@ExceptionHandler(IllegalArgumentException.class)
	ProblemDetail handleDomainRule(IllegalArgumentException ex) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.UNPROCESSABLE_CONTENT, ex.getMessage());
		problem.setTitle("Request breaks a loan rule");
		return problem;
	}

}

package dev.vladyslavm.vault.exception;

import jakarta.persistence.EntityNotFoundException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.net.URI;
import java.time.Instant;
import java.util.NoSuchElementException;
import java.util.stream.Collectors;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    // Java 25 pattern matching switch over sealed DomainException hierarchy
    @ExceptionHandler(DomainException.class)
    public ProblemDetail handleDomain(DomainException ex) {
        log.warn("Domain error: {}", ex.getMessage());
        return switch (ex) {
            case DomainException.FourEyesViolation e ->
                buildProblem(HttpStatus.FORBIDDEN, "Four-Eyes Violation", e.getMessage(), "four-eyes");
            case DomainException.Unauthorized e ->
                buildProblem(HttpStatus.UNAUTHORIZED, "Unauthorized", e.getMessage(), "unauthorized");
            case DomainException.ResourceConflict e ->
                buildProblem(HttpStatus.CONFLICT, "Conflict", e.getMessage(), "conflict");
            case DomainException.Validation e ->
                buildProblem(HttpStatus.UNPROCESSABLE_ENTITY, "Validation Failed", e.getMessage(), "validation");
            default ->
                buildProblem(HttpStatus.BAD_REQUEST, "Bad Request", ex.getMessage(), "domain");
        };
    }

    @ExceptionHandler({EntityNotFoundException.class, NoSuchElementException.class})
    public ProblemDetail handleNotFound(Exception ex) {
        log.warn("Not found: {}", ex.getMessage());
        return buildProblem(HttpStatus.NOT_FOUND, "Not Found", ex.getMessage(), "not-found");
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ProblemDetail handleAccessDenied(AccessDeniedException ex) {
        log.warn("Access denied: {}", ex.getMessage());
        return buildProblem(HttpStatus.FORBIDDEN, "Forbidden",
                "You do not have permission to perform this action.", "forbidden");
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ProblemDetail handleValidation(MethodArgumentNotValidException ex) {
        String fieldErrors = ex.getBindingResult().getFieldErrors().stream()
                .map(fe -> fe.getField() + ": " + fe.getDefaultMessage())
                .collect(Collectors.joining(", "));
        log.warn("Validation failed: {}", fieldErrors);
        return buildProblem(HttpStatus.UNPROCESSABLE_ENTITY, "Validation Failed", fieldErrors, "validation");
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ProblemDetail handleConflict(DataIntegrityViolationException ex) {
        String cause = ex.getMostSpecificCause().getMessage();
        log.warn("Data integrity violation: {}", cause);

        String detail = "A conflicting record already exists.";
        if (cause != null) {
            String lower = cause.toLowerCase();
            if (lower.contains("reference_id")) {
                detail = "An asset with this reference ID already exists in this workspace.";
            } else if (lower.contains("name") && lower.contains("asset")) {
                detail = "An asset with this name already exists in this workspace.";
            } else if (lower.contains("email")) {
                detail = "A user with this email already exists in this workspace.";
            } else if (lower.contains("display_name")) {
                detail = "A user with this display name already exists in this workspace.";
            } else if (lower.contains("value too long") || lower.contains("too long")) {
                detail = "One or more fields exceed the maximum allowed length.";
            } else if (lower.contains("estimated_value") && lower.contains("check constraint")) {
                detail = "Estimated Value must be greater than zero.";
            }
        }
        return buildProblem(HttpStatus.CONFLICT, "Conflict", detail, "conflict");
    }

    // @Version mismatch on concurrent Asset updates
    @ExceptionHandler(OptimisticLockingFailureException.class)
    public ProblemDetail handleOptimisticLock(OptimisticLockingFailureException ex) {
        log.warn("Optimistic lock conflict: {}", ex.getMessage());
        return buildProblem(HttpStatus.CONFLICT, "Conflict",
                "This record was modified by another user. Please refresh and try again.", "optimistic-lock");
    }

    @ExceptionHandler(Exception.class)
    public ProblemDetail handleUnexpected(Exception ex) {
        log.error("Unhandled exception", ex);
        return buildProblem(HttpStatus.INTERNAL_SERVER_ERROR, "Internal Server Error",
                "An unexpected error occurred.", "internal");
    }

    private ProblemDetail buildProblem(HttpStatus status, String title, String detail, String errorType) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setTitle(title);
        problem.setType(URI.create("https://vault.vladyslavm.dev/errors/" + errorType));
        problem.setProperty("timestamp", Instant.now());
        return problem;
    }
}

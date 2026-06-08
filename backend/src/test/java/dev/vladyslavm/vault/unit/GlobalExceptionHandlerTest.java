package dev.vladyslavm.vault.unit;

import dev.vladyslavm.vault.exception.DomainException;
import dev.vladyslavm.vault.exception.GlobalExceptionHandler;
import jakarta.persistence.EntityNotFoundException;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.method.HandlerMethod;

import java.lang.reflect.Method;
import java.util.NoSuchElementException;

import static org.junit.jupiter.api.Assertions.assertEquals;

class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Test
    void handleDomain_mapsAllDomainSubtypesToExpectedProblemDetails() {
        assertProblem(handler.handleDomain(new DomainException.FourEyesViolation("Need independent approver.")),
                HttpStatus.FORBIDDEN, "Four-Eyes Violation", "Need independent approver.", "four-eyes");
        assertProblem(handler.handleDomain(new DomainException.Unauthorized("Expired session.")),
                HttpStatus.UNAUTHORIZED, "Unauthorized", "Expired session.", "unauthorized");
        assertProblem(handler.handleDomain(new DomainException.ResourceConflict("Reference ID already exists.")),
                HttpStatus.CONFLICT, "Conflict", "Reference ID already exists.", "conflict");
        assertProblem(handler.handleDomain(new DomainException.Validation("Invalid transfer.")),
                HttpStatus.UNPROCESSABLE_ENTITY, "Validation Failed", "Invalid transfer.", "validation");
        assertProblem(handler.handleDomain(new DomainException("Generic domain problem.")),
                HttpStatus.BAD_REQUEST, "Bad Request", "Generic domain problem.", "domain");
    }

    @Test
    void handleNotFoundAndAccessDenied_mapExpectedStatuses() {
        assertProblem(handler.handleNotFound(new EntityNotFoundException("Missing asset.")),
                HttpStatus.NOT_FOUND, "Not Found", "Missing asset.", "not-found");
        assertProblem(handler.handleNotFound(new NoSuchElementException("Missing transfer.")),
                HttpStatus.NOT_FOUND, "Not Found", "Missing transfer.", "not-found");
        assertProblem(handler.handleAccessDenied(new AccessDeniedException("ignored")),
                HttpStatus.FORBIDDEN, "Forbidden", "You do not have permission to perform this action.", "forbidden");
    }

    @Test
    void handleValidation_aggregatesFieldMessages() throws Exception {
        BeanPropertyBindingResult bindingResult = new BeanPropertyBindingResult(new Object(), "request");
        bindingResult.addError(new FieldError("request", "displayName", "must not be blank"));
        bindingResult.addError(new FieldError("request", "role", "must be valid"));

        Method method = SampleController.class.getDeclaredMethod("handle", String.class);
        MethodArgumentNotValidException ex = new MethodArgumentNotValidException(
                new org.springframework.core.MethodParameter(method, 0),
                bindingResult
        );

        ProblemDetail problem = handler.handleValidation(ex);

        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY.value(), problem.getStatus());
        assertEquals("Validation Failed", problem.getTitle());
        assertEquals("displayName: must not be blank, role: must be valid", problem.getDetail());
    }

    @Test
    void handleConflict_mapsSpecificConstraintMessages() {
        assertEquals("An asset with this reference ID already exists in this workspace.",
                handler.handleConflict(conflict("duplicate key reference_id")).getDetail());
        assertEquals("A user with this display name already exists in this workspace.",
                handler.handleConflict(conflict("duplicate display_name value")).getDetail());
        assertEquals("One or more fields exceed the maximum allowed length.",
                handler.handleConflict(conflict("value too long for type")).getDetail());
        assertEquals("Estimated Value must be greater than zero.",
                handler.handleConflict(conflict("estimated_value check constraint")).getDetail());
    }

    @Test
    void handleOptimisticLockAndUnexpected_returnSafeProblemDetails() {
        assertProblem(handler.handleOptimisticLock(new OptimisticLockingFailureException("stale version")),
                HttpStatus.CONFLICT,
                "Conflict",
                "This record was modified by another user. Please refresh and try again.",
                "optimistic-lock");
        assertProblem(handler.handleUnexpected(new IllegalStateException("boom")),
                HttpStatus.INTERNAL_SERVER_ERROR,
                "Internal Server Error",
                "An unexpected error occurred.",
                "internal");
    }

    private void assertProblem(ProblemDetail problem, HttpStatus status, String title, String detail, String errorType) {
        assertEquals(status.value(), problem.getStatus());
        assertEquals(title, problem.getTitle());
        assertEquals(detail, problem.getDetail());
        assertEquals("https://vault.vladyslavm.dev/errors/" + errorType, problem.getType().toString());
    }

    private DataIntegrityViolationException conflict(String message) {
        return new DataIntegrityViolationException("constraint", new RuntimeException(message));
    }

    @SuppressWarnings("unused")
    private static class SampleController {
        void handle(String value) {}
    }
}

package dev.vladyslavm.vault.exception;

// Java 25 sealed hierarchy: only these inner classes can extend DomainException.
// Pattern matching switch in GlobalExceptionHandler can exhaustively match all subtypes.
public sealed class DomainException extends RuntimeException {

    public DomainException(String message) {
        super(message);
    }

    public static final class Validation extends DomainException {
        public Validation(String message) { super(message); }
    }

    public static final class FourEyesViolation extends DomainException {
        public FourEyesViolation(String message) { super(message); }
    }

    public static final class ResourceConflict extends DomainException {
        public ResourceConflict(String message) { super(message); }
    }

    public static final class Unauthorized extends DomainException {
        public Unauthorized(String message) { super(message); }
    }
}

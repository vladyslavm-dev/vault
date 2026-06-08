package dev.vladyslavm.vault.unit;

import dev.vladyslavm.vault.dto.auth.LoginRequest;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LoginRequestValidationTest {

    private static Validator validator;

    @BeforeAll
    static void setUpValidator() {
        validator = Validation.buildDefaultValidatorFactory().getValidator();
    }

    @AfterAll
    static void tearDownValidator() {
        validator = null;
    }

    @Test
    @DisplayName("Password at 128 chars passes validation")
    void passwordAt128Chars_passes() {
        var request = new LoginRequest("User", "x".repeat(128));

        var violations = validator.validate(request);

        assertTrue(violations.isEmpty());
    }

    @Test
    @DisplayName("Password above 128 chars fails validation")
    void passwordAbove128Chars_fails() {
        var request = new LoginRequest("User", "x".repeat(129));

        var violations = validator.validate(request);

        assertEquals(1, violations.size());
        assertEquals("password", violations.iterator().next().getPropertyPath().toString());
    }
}

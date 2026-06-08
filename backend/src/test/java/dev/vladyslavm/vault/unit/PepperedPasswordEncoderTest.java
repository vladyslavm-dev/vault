package dev.vladyslavm.vault.unit;

import dev.vladyslavm.vault.security.PepperedPasswordEncoder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PepperedPasswordEncoderTest {

    private static final String PEPPER = "UnitTestPasswordPepper_AtLeast32Chars";

    @Test
    @DisplayName("Encode and matches succeed for the correct password")
    void encodeAndMatches_success() {
        var encoder = new PepperedPasswordEncoder(PEPPER);
        String hash = encoder.encode("CorrectHorseBatteryStaple!");

        assertTrue(encoder.matches("CorrectHorseBatteryStaple!", hash));
    }

    @Test
    @DisplayName("Wrong password does not match")
    void matches_wrongPassword_fails() {
        var encoder = new PepperedPasswordEncoder(PEPPER);
        String hash = encoder.encode("CorrectHorseBatteryStaple!");

        assertFalse(encoder.matches("WrongPassword!", hash));
    }

    @Test
    @DisplayName("Passwords that only differ after the first 72 bytes no longer collide")
    void matches_72BytePrefixCollision_fails() {
        var encoder = new PepperedPasswordEncoder(PEPPER);
        String prefix = "a".repeat(72);
        String hash = encoder.encode(prefix + "tail-one");

        assertFalse(encoder.matches(prefix + "tail-two", hash));
    }

    @Test
    @DisplayName("Using a different pepper fails verification")
    void matches_differentPepper_fails() {
        var encoder = new PepperedPasswordEncoder(PEPPER);
        var other = new PepperedPasswordEncoder("DifferentPasswordPepper_AtLeast32!");
        String hash = encoder.encode("CorrectHorseBatteryStaple!");

        assertFalse(other.matches("CorrectHorseBatteryStaple!", hash));
    }

    @Test
    @DisplayName("Blank pepper throws at construction time")
    void constructor_blankPepper_throws() {
        assertThrows(IllegalArgumentException.class, () -> new PepperedPasswordEncoder(" "));
    }
}

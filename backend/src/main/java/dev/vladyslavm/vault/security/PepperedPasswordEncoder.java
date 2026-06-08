package dev.vladyslavm.vault.security;

import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

public class PepperedPasswordEncoder implements PasswordEncoder {

    private static final String HMAC_SHA256 = "HmacSHA256";

    private final byte[] pepperBytes;
    private final BCryptPasswordEncoder delegate = new BCryptPasswordEncoder();

    public PepperedPasswordEncoder(String pepper) {
        if (pepper == null || pepper.isBlank()) {
            throw new IllegalArgumentException("security.password-pepper must be configured.");
        }
        this.pepperBytes = pepper.getBytes(StandardCharsets.UTF_8);
    }

    @Override
    public String encode(CharSequence rawPassword) {
        if (rawPassword == null) {
            throw new IllegalArgumentException("rawPassword cannot be null.");
        }
        return delegate.encode(preHash(rawPassword));
    }

    @Override
    public boolean matches(CharSequence rawPassword, String encodedPassword) {
        if (rawPassword == null) {
            throw new IllegalArgumentException("rawPassword cannot be null.");
        }
        if (encodedPassword == null || encodedPassword.isBlank()) {
            return false;
        }
        return delegate.matches(preHash(rawPassword), encodedPassword);
    }

    private String preHash(CharSequence rawPassword) {
        try {
            Mac mac = Mac.getInstance(HMAC_SHA256);
            mac.init(new SecretKeySpec(pepperBytes, HMAC_SHA256));
            byte[] digest = mac.doFinal(rawPassword.toString().getBytes(StandardCharsets.UTF_8));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(digest);
        } catch (Exception ex) {
            throw new IllegalStateException("Unable to pre-hash password.", ex);
        }
    }
}

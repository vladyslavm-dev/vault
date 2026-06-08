package dev.vladyslavm.vault.service;

import org.springframework.stereotype.Service;

import java.util.regex.Pattern;

@Service
public class SanitizationService {

    // Matches any HTML tag including self-closing ones
    private static final Pattern HTML_TAG_PATTERN = Pattern.compile("<[^>]+>");

    /**
     * Strips HTML tags from input to prevent stored XSS.
     * Returns null if input is null, empty string if input is blank after stripping.
     */
    public static String sanitize(String input) {
        if (input == null) {
            return null;
        }
        return HTML_TAG_PATTERN.matcher(input).replaceAll("").trim();
    }
}

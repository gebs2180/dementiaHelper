package com.dementiahelper.identity;

import java.util.Locale;
import java.util.Optional;

/**
 * Application roles, both from the access token's roles claim. Spring authorities are {@code ROLE_<name>}.
 * ADMIN manages everything and needs an MFA login; REVIEWER works the review queue.
 */
public enum Role {
    ADMIN, REVIEWER;

    public String authority() {
        return "ROLE_" + name();
    }

    /** Case-insensitive lookup; unknown role names are ignored rather than trusted. */
    public static Optional<Role> parse(String value) {
        try {
            return Optional.of(valueOf(value.trim().toUpperCase(Locale.ROOT)));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }
}

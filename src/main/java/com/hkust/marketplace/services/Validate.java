package com.hkust.marketplace.services;

import com.hkust.marketplace.utils.AppConfig;

import java.math.BigDecimal;
import java.util.List;
import java.util.regex.Pattern;

/** Input checks shared by the services. Each method adds a readable message to {@code errors}. */
final class Validate {
    private static final Pattern USERNAME = Pattern.compile("[A-Za-z0-9._@-]+");

    private Validate() { }

    /** Trimmed text that must be present and at most {@code max} characters; null if invalid. */
    static String required(List<String> errors, String value, String field, int max) {
        String v = value == null ? "" : value.trim();
        if (v.isEmpty()) {
            errors.add(field + " is required.");
            return null;
        }
        if (v.length() > max) {
            errors.add(field + " must be at most " + max + " characters.");
            return null;
        }
        return v;
    }

    /** Trimmed optional text (null when blank) of at most {@code max} characters. */
    static String optional(List<String> errors, String value, String field, int max) {
        String v = value == null ? "" : value.trim();
        if (v.length() > max) errors.add(field + " must be at most " + max + " characters.");
        return v.isEmpty() ? null : v;
    }

    static String username(List<String> errors, String value) {
        String v = value == null ? "" : value.trim();
        if (v.isEmpty()) {
            errors.add("Username is required.");
        } else if (v.length() < AppConfig.USERNAME_MIN || v.length() > AppConfig.USERNAME_MAX) {
            errors.add("Username must be " + AppConfig.USERNAME_MIN + "–" + AppConfig.USERNAME_MAX + " characters.");
        } else if (!USERNAME.matcher(v).matches()) {
            errors.add("Username may only contain letters, digits and . _ @ -");
        }
        return v.toLowerCase(java.util.Locale.ROOT);
    }

    /** A positive HK$ amount with at most two decimal places, up to AppConfig.MAX_PRICE. */
    static void price(List<String> errors, BigDecimal value, String field) {
        if (value == null) {
            errors.add(field + " is required.");
        } else if (value.signum() <= 0) {
            errors.add(field + " must be a positive amount.");
        } else if (value.stripTrailingZeros().scale() > 2) {
            errors.add(field + " can have at most two decimal places.");
        } else if (value.compareTo(BigDecimal.valueOf(AppConfig.MAX_PRICE)) > 0) {
            errors.add(field + " cannot exceed HK$ " + AppConfig.MAX_PRICE + ".");
        }
    }

    static void throwIfAny(List<String> errors) {
        if (!errors.isEmpty()) throw new ValidationException(errors);
    }
}

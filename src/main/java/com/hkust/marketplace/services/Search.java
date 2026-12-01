package com.hkust.marketplace.services;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;

/**
 * Matching rules shared by the Admin's search and filter screens (Tasks 3.3, 3.5, 3.7, 3.8):
 * keywords are trimmed and matched case-insensitively as substrings, a blank keyword matches
 * everything, and a date range includes both of its end dates.
 */
final class Search {
    private Search() { }

    /** The keyword in lower case without surrounding spaces; "" when blank (= match everything). */
    static String keyword(String raw) {
        return raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
    }

    /** True if {@code text} contains the (normalised) keyword, or the keyword is blank. */
    static boolean contains(String text, String keyword) {
        return keyword.isEmpty() || text != null && text.toLowerCase(Locale.ROOT).contains(keyword);
    }

    /** True if the user's username or the name shown for them ("Deleted user" once deleted) contains the keyword. */
    static boolean user(Services s, String username, String keyword) {
        return contains(username, keyword) || contains(s.users().displayName(username), keyword);
    }

    /** Adds an error if both dates are set and the start date is after the end date (A2: Invalid Date Range). */
    static void dateRange(List<String> errors, LocalDate from, LocalDate to) {
        if (from != null && to != null && from.isAfter(to)) {
            errors.add("The date range is invalid: the start date is after the end date.");
        }
    }

    /** True if {@code t} falls on or between the dates; a missing end of the range is open. */
    static boolean within(LocalDateTime t, LocalDate from, LocalDate to) {
        if (from == null && to == null) return true;
        if (t == null) return false;
        LocalDate day = t.toLocalDate();
        return (from == null || !day.isBefore(from)) && (to == null || !day.isAfter(to));
    }
}

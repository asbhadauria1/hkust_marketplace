package com.hkust.marketplace.security;

import java.util.ArrayList;
import java.util.List;

/**
 * The password strength rules, documented word for word in README.md (section 3).
 *
 * <p>A password is strong when it has {@value #MIN_LENGTH} to {@value #MAX_LENGTH} characters and
 * contains at least one of each of these:
 * <ul>
 *   <li>an uppercase letter: {@link Character#isUpperCase(int)}, so A–Z and accented capitals such as É;</li>
 *   <li>a lowercase letter: {@link Character#isLowerCase(int)}, so a–z and letters such as é or ß;</li>
 *   <li>a digit: {@link Character#isDigit(int)}, so 0–9 and the decimal digits of other scripts;</li>
 *   <li>a symbol: any character that is not a letter, a digit or whitespace, such as {@code ! @ # $ % _ -}
 *       or an emoji.</li>
 * </ul>
 * Characters are Unicode code points, so an emoji or another character outside the Basic
 * Multilingual Plane counts as one character, not two. A letter without case (a Chinese character,
 * say) counts as neither an uppercase nor a lowercase letter, and whitespace is allowed but is not
 * a symbol. Nothing else is required or forbidden. The rules are checked when a password is set
 * (registration and password changes), and the password is used exactly as typed, never trimmed.
 */
public final class PasswordPolicy {
    public static final int MIN_LENGTH = 8;
    public static final int MAX_LENGTH = 64;
    /** The rules in one line, shown under every password field. */
    public static final String DESCRIPTION = "8–64 characters, with an uppercase letter, "
            + "a lowercase letter, a digit and a symbol (e.g. ! @ # $ %)";

    private PasswordPolicy() { }

    /** Returns every rule the password breaks; an empty list means the password is strong. */
    public static List<String> unmetRules(String password) {
        List<String> unmet = new ArrayList<>();
        String p = password == null ? "" : password;
        int length = p.codePointCount(0, p.length()); // characters, not UTF-16 units: an emoji is one
        if (length < MIN_LENGTH) unmet.add("at least " + MIN_LENGTH + " characters");
        if (length > MAX_LENGTH) unmet.add("at most " + MAX_LENGTH + " characters");
        if (p.codePoints().noneMatch(Character::isUpperCase)) unmet.add("an uppercase letter");
        if (p.codePoints().noneMatch(Character::isLowerCase)) unmet.add("a lowercase letter");
        if (p.codePoints().noneMatch(Character::isDigit)) unmet.add("a digit");
        if (p.codePoints().noneMatch(PasswordPolicy::isSymbol)) unmet.add("a symbol (e.g. ! @ # $ %)");
        return unmet;
    }

    public static boolean isStrong(String password) {
        return unmetRules(password).isEmpty();
    }

    /** Not a letter, not a digit and not whitespace. */
    private static boolean isSymbol(int codePoint) {
        return !Character.isLetterOrDigit(codePoint) && !Character.isWhitespace(codePoint);
    }
}

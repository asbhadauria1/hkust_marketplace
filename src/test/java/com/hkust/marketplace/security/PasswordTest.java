package com.hkust.marketplace.security;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class PasswordTest {
    @Test
    void strongPasswordPasses() {
        assertTrue(PasswordPolicy.isStrong("Password1!"));
    }

    @Test
    void everyMissingRuleIsListed() {
        assertEquals(5, PasswordPolicy.unmetRules("").size(), "empty misses length, upper, lower, digit, symbol");
        assertTrue(PasswordPolicy.unmetRules("password1!").contains("an uppercase letter"));
        assertTrue(PasswordPolicy.unmetRules("PASSWORD1!").contains("a lowercase letter"));
        assertTrue(PasswordPolicy.unmetRules("Password!!").contains("a digit"));
        assertTrue(PasswordPolicy.unmetRules("Password12").stream().anyMatch(r -> r.startsWith("a symbol")));
        assertTrue(PasswordPolicy.unmetRules("Pa1!").contains("at least 8 characters"));
        assertTrue(PasswordPolicy.unmetRules("Pa1!".repeat(20)).contains("at most 64 characters"));
        assertFalse(PasswordPolicy.isStrong("Pass word1"), "a space is not a symbol");
    }

    @Test
    void theExactRulesDocumentedInTheReadme() {
        assertTrue(PasswordPolicy.isStrong("Aa1!Aa1!"), "exactly 8 characters");
        assertFalse(PasswordPolicy.isStrong("Aa1!Aa1"), "7 characters");
        assertTrue(PasswordPolicy.isStrong("Aa1!" + "x".repeat(60)), "exactly 64 characters");
        assertFalse(PasswordPolicy.isStrong("Aa1!" + "x".repeat(61)), "65 characters");

        // Characters are code points: an emoji counts once, and as a symbol.
        String smile = "😀"; // 😀, two UTF-16 units
        assertTrue(PasswordPolicy.isStrong("Passwd1" + smile), "8 characters, the emoji is the symbol");
        assertTrue(PasswordPolicy.unmetRules("Aa1" + smile.repeat(4)).contains("at least 8 characters"),
                "7 characters although 11 UTF-16 units");
        assertTrue(PasswordPolicy.isStrong("Aa1" + smile.repeat(61)), "64 characters although 125 UTF-16 units");

        // Letters and digits of any script count; a letter without case is neither upper nor lower.
        assertTrue(PasswordPolicy.isStrong("Été2026!"), "Été2026!: accented capital and small letters");
        assertTrue(PasswordPolicy.isStrong("PASSWORt٣!"), "an Arabic-Indic digit three is a digit");
        assertEquals(List.of("an uppercase letter", "a lowercase letter"),
                PasswordPolicy.unmetRules("密码".repeat(3) + "1!"), "密码密码密码1!: Chinese has no case");
        assertTrue(PasswordPolicy.isStrong("Pass word 1_"), "spaces are allowed; _ is a symbol");
        assertTrue(PasswordPolicy.unmetRules("Pass\tword\n12").stream().anyMatch(r -> r.startsWith("a symbol")),
                "tabs and line breaks are whitespace, not symbols");
    }

    @Test
    void hashIsSaltedAndVerifies() {
        String h1 = PasswordHasher.hash("Password1!");
        String h2 = PasswordHasher.hash("Password1!");
        assertNotEquals(h1, h2, "random salt");
        assertFalse(h1.contains("Password1!"));
        assertTrue(PasswordHasher.verify("Password1!", h1));
        assertFalse(PasswordHasher.verify("Password1?", h1));
        assertFalse(PasswordHasher.verify("Password1!", null));
        assertFalse(PasswordHasher.verify("Password1!", "garbage"));
    }
}

package com.hkust.marketplace.ui;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

/** Known issue 2 of the shared core: price boxes must not break on input that is not a number. */
class AmountTest {
    @Test
    void readsNumbersAndRejectsEverythingElse() {
        assertEquals(Optional.of(new BigDecimal("150")), Ui.amount("150"));
        assertEquals(Optional.of(new BigDecimal("99.50")), Ui.amount(" 99.50 "));
        assertEquals(Optional.of(new BigDecimal("5")), Ui.amount("5."));
        assertTrue(Ui.amount(".").isEmpty(), "a lone point can be typed, but is not an amount");
        assertTrue(Ui.amount("").isEmpty());
        assertTrue(Ui.amount(null).isEmpty());
    }
}

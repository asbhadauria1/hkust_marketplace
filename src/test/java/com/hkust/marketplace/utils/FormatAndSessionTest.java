package com.hkust.marketplace.utils;

import com.hkust.marketplace.models.Listing;
import com.hkust.marketplace.models.ListingType;
import com.hkust.marketplace.models.UserRole;
import com.hkust.marketplace.security.AccessDeniedException;
import com.hkust.marketplace.security.Session;
import com.hkust.marketplace.services.Services;
import com.hkust.marketplace.store.DataStore;
import com.hkust.marketplace.store.SeedData;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.OptionalDouble;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/** The display formats every screen shares, the data folder setting and the logged-in session. */
class FormatAndSessionTest {

    @TempDir
    Path photos;

    @AfterEach
    void logOut() {
        SessionManager.logout();
    }

    @Test
    void moneyShowsWholeAmountsWithoutDecimals() {
        assertEquals("HK$ 180", Format.money(new BigDecimal("180.00")));
        assertEquals("HK$ 149.50", Format.money(new BigDecimal("149.5")));
        assertEquals("—", Format.money(null));
    }

    @Test
    void datesAndTimes() {
        LocalDateTime t = LocalDateTime.of(2026, 11, 26, 9, 5, 7);
        assertEquals("26 Nov 2026", Format.date(t));
        assertEquals("26 Nov 2026 09:05", Format.dateTime(t));
        assertEquals("26 Nov 2026 09:05:07", Format.dateTimeSeconds(t));
        assertEquals("—", Format.date(null));
        assertEquals("—", Format.dateTime(null));
        assertEquals("—", Format.dateTimeSeconds(null));
    }

    @Test
    void durationsShowTheTwoLargestUnits() {
        assertEquals("14 days", Format.duration(Duration.ofDays(14)));
        assertEquals("1 day 2 hours", Format.duration(Duration.ofDays(1).plusHours(2).plusMinutes(3)));
        assertEquals("2 hours 30 minutes", Format.duration(Duration.ofMinutes(150)));
        assertEquals("1 minute 5 seconds", Format.duration(Duration.ofSeconds(65)));
        assertEquals("5 seconds", Format.duration(Duration.ofSeconds(5)));
        assertEquals("0 seconds", Format.duration(Duration.ZERO));
        assertEquals("—", Format.duration(null));
    }

    @Test
    void countsStarsRatingsAndPeople() {
        assertEquals("1 listing", Format.plural(1, "listing"));
        assertEquals("3 listings", Format.plural(3, "listing"));
        assertEquals("★★★★☆", Format.stars(4));
        // The decimal separator follows the computer's locale, as it does on screen.
        assertEquals(String.format("%.1f ★ (2 ratings)", 4.5), Format.rating(OptionalDouble.of(4.5), 2));
        assertEquals(String.format("%.1f ★ (1 rating)", 5.0), Format.rating(OptionalDouble.of(5), 1));
        assertEquals("No ratings yet", Format.rating(OptionalDouble.empty(), 0));
        assertEquals("Alice Chan (@alice)", Format.person("Alice Chan", "alice"));
    }

    @Test
    void aListingsTermsDependOnItsType() {
        Listing l = new Listing("L1", "sam");
        l.setListingType(ListingType.SELL);
        l.setPrice(new BigDecimal("100"));
        assertEquals("HK$ 100", Format.terms(l));
        l.setListingType(ListingType.LEND);
        l.setLendingDuration(Duration.ofDays(7));
        assertEquals("lend up to 7 days", Format.terms(l));
        l.setListingType(ListingType.GIVEAWAY);
        assertEquals("free", Format.terms(l));
    }

    @Test
    void theDataFolderCanBeChosenWithASystemProperty() {
        String before = System.getProperty("marketplace.home");
        try {
            System.setProperty("marketplace.home", "/tmp/marketplace-test");
            assertEquals(Path.of("/tmp/marketplace-test"), AppConfig.dataDir());
            System.clearProperty("marketplace.home");
            assertEquals(Path.of(System.getProperty("user.home"), ".hkust-marketplace"), AppConfig.dataDir());
        } finally {
            if (before != null) System.setProperty("marketplace.home", before);
        }
    }

    @Test
    void theOpenScreenIsRefreshedOnlyWhileSomeoneIsLoggedIn() {
        AtomicInteger refreshes = new AtomicInteger();
        SessionManager.setRefreshHandler(refreshes::incrementAndGet);
        SessionManager.fireDataChanged();
        assertEquals(0, refreshes.get(), "nobody is logged in");
        assertFalse(SessionManager.isLoggedIn());

        Services app = new Services(DataStore.inMemory(Clock.systemDefaultZone(), true), photos);
        Session alice = app.auth().login(SeedData.DEMO_BUYER, SeedData.DEMO_PASSWORD, UserRole.BUYER);
        SessionManager.login(alice);
        SessionManager.fireDataChanged();
        assertEquals(1, refreshes.get());
        assertTrue(SessionManager.isLoggedIn());
        assertSame(alice, SessionManager.session());

        SessionManager.setRefreshHandler(null); // no screen to refresh
        SessionManager.fireDataChanged();
        assertEquals(1, refreshes.get());

        Session again = app.auth().login(SeedData.DEMO_BUYER, SeedData.DEMO_PASSWORD, UserRole.BUYER);
        SessionManager.login(again);
        assertThrows(AccessDeniedException.class, () -> app.notifications().list(alice),
                "logging in again ends the window's previous session");
        assertNotNull(app.notifications().list(again));

        SessionManager.logout();
        assertNull(SessionManager.session());
        assertThrows(AccessDeniedException.class, () -> app.notifications().list(again),
                "logging out ends the session in the services too");
    }
}

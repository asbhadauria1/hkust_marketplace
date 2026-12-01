package com.hkust.marketplace.services;

import com.hkust.marketplace.models.*;
import com.hkust.marketplace.security.AccessDeniedException;
import com.hkust.marketplace.security.Session;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The notification boards (Tasks 1.8, 2.7, 3.6), the seller statistics behind the charts
 * (Task 2.8), the Timer actor that returns expired borrowings in the background (UC-B12) and
 * opening the app's data at start-up.
 */
class TimerStatsAndNotificationsTest {
    final TestWorld w = new TestWorld();

    @Test
    void theBoardListsNewestFirstAndTracksWhatWasRead() {
        Listing l = w.liveListing(ListingType.SELL);
        w.clock.advance(Duration.ofMinutes(1));
        w.svc.requests().submitOffer(w.buyer, l.getId(), new BigDecimal("90"), null);
        List<Notification> board = w.svc.notifications().list(w.seller);
        assertEquals(List.of("New offer received", "Listing approved"), board.stream().map(Notification::getTitle).toList(),
                "newest first");
        assertEquals(2, w.svc.notifications().unreadCount(w.seller));

        w.svc.notifications().markRead(w.seller, board.get(0).getId());
        w.svc.notifications().markRead(w.buyer, board.get(1).getId()); // someone else's: ignored
        w.svc.notifications().markRead(w.seller, "N0");                 // unknown: ignored
        assertEquals(1, w.svc.notifications().unreadCount(w.seller));
        w.svc.notifications().markAllRead(w.seller);
        assertEquals(0, w.svc.notifications().unreadCount(w.seller));

        assertTrue(w.svc.notifications().list(w.buyer2).isEmpty(), "everyone sees only their own");
        Session ghost = w.register(UserRole.BUYER, "ghost", "Ghost Buyer");
        w.store.write(() -> w.store.users().remove("ghost")); // say, another window reset the demo data
        assertThrows(AccessDeniedException.class, () -> w.svc.notifications().list(ghost), "the account is gone");
        assertThrows(AccessDeniedException.class, () -> w.svc.notifications().list(null));
    }

    @Test
    void sellerStatsCountEachListingsActivity() {
        StatsService.SellerStats none = w.svc.stats().forSeller(w.seller);
        assertFalse(none.hasActivity());
        assertEquals(0, none.requests());

        Listing sale = w.liveListing(ListingType.SELL);
        Listing lend = w.liveListing(ListingType.LEND);
        Listing gift = w.liveListing(ListingType.GIVEAWAY);
        Listing quiet = w.liveListing(ListingType.SELL);
        Listing gone = w.svc.listings().create(w.seller, TestWorld.draft(ListingType.SELL));
        w.svc.listings().delete(w.seller, gone.getId());
        w.svc.listings().recordView(w.buyer, gift.getId());
        w.svc.requests().submitOffer(w.buyer, sale.getId(), new BigDecimal("80"), null);
        w.svc.requests().submitBorrow(w.buyer2, lend.getId(), w.now(), w.now().plusDays(1), null);
        w.svc.requests().submitClaim(w.buyer2, gift.getId());

        StatsService.SellerStats st = w.svc.stats().forSeller(w.seller);
        assertEquals(4, st.listings(), "deleted listings are left out");
        assertEquals(1, st.views());
        assertEquals(3, st.requests());
        assertTrue(st.hasActivity());
        Map<String, StatsService.ListingStats> per = st.perListing().stream()
                .collect(Collectors.toMap(StatsService.ListingStats::listingId, x -> x));
        assertEquals(1, per.get(sale.getId()).offers());
        assertTrue(per.get(sale.getId()).hasActivity(), "a request counts as activity");
        assertEquals(1, per.get(lend.getId()).borrowRequests());
        assertEquals(1, per.get(gift.getId()).claims());
        assertTrue(per.get(gift.getId()).hasActivity());
        assertEquals(0, per.get(quiet.getId()).requests());
        assertFalse(per.get(quiet.getId()).hasActivity());
        assertThrows(AccessDeniedException.class, () -> w.svc.stats().forSeller(w.buyer));
    }

    @Test
    void theTimerReturnsExpiredBorrowingsInTheBackground() throws Exception {
        Listing tent = w.liveListing(ListingType.LEND);
        BorrowRequest r = w.svc.requests().submitBorrow(w.buyer, tent.getId(), w.now(), w.now().plusSeconds(5), null);
        Deal d = w.svc.requests().accept(w.seller, r.getId());
        w.clock.advance(Duration.ofSeconds(6)); // past the due date

        CountDownLatch changed = new CountDownLatch(1);
        DeadlineScheduler timer = new DeadlineScheduler(w.svc.deals(), () -> {
            changed.countDown();
            throw new IllegalStateException("no screen to refresh"); // the timer must survive this
        });
        timer.start();
        timer.start(); // already running: no second timer
        try {
            assertTrue(changed.await(10, TimeUnit.SECONDS), "the timer reported the change");
            Thread.sleep(1500); // at least one more tick, with nothing left to do
        } finally {
            timer.stop();
            timer.stop(); // stopping twice is harmless
        }
        assertEquals(DealStatus.AUTO_RETURNED, d.getStatus());
        assertEquals(ListingStatus.LIVE, tent.getStatus());
    }

    @Test
    void theAppOpensItsDataOnceFromTheDataFolder() throws Exception {
        Path home = Files.createTempDirectory("marketplace-home");
        String before = System.getProperty("marketplace.home");
        System.setProperty("marketplace.home", home.toString());
        try {
            Services app = Services.init();
            assertSame(app, Services.init(), "opened once");
            assertSame(app, Services.get());
            assertTrue(Files.exists(home.resolve(com.hkust.marketplace.utils.AppConfig.DATABASE_FILE)),
                    "the demo data was saved there");
        } finally {
            if (before == null) System.clearProperty("marketplace.home");
            else System.setProperty("marketplace.home", before);
        }
    }
}

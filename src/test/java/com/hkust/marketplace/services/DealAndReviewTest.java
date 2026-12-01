package com.hkust.marketplace.services;

import com.hkust.marketplace.models.*;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.*;

class DealAndReviewTest {
    final TestWorld w = new TestWorld();

    private Deal borrowFor(Duration length) {
        Listing l = w.liveListing(ListingType.LEND);
        LocalDateTime now = w.now();
        BorrowRequest r = w.svc.requests().submitBorrow(w.buyer, l.getId(), now, now.plus(length), null);
        return w.svc.requests().accept(w.seller, r.getId());
    }

    @Test
    void borrowedItemIsRemindedThenAutoReturned() {
        Deal d = borrowFor(Duration.ofSeconds(5));
        assertFalse(w.svc.deals().processDeadlines());
        w.clock.advance(Duration.ofSeconds(3)); // within the 3 s reminder window
        assertTrue(w.svc.deals().processDeadlines());
        assertEquals(1, w.notificationsFor(w.buyer, "due soon"));
        w.clock.advance(Duration.ofSeconds(2));
        assertTrue(w.svc.deals().processDeadlines());
        assertEquals(DealStatus.AUTO_RETURNED, d.getStatus());
        assertEquals(d.getDueDate(), d.getCompletedDate());
        assertEquals(ListingStatus.LIVE, w.svc.listings().get(w.seller, d.getListingId()).getStatus(), "can be borrowed again");
        assertEquals(1, w.notificationsFor(w.seller, "auto-returned"));
        assertThrows(ServiceException.class, () -> w.svc.deals().returnItem(w.buyer, d.getId()), "already auto-returned");
    }

    @Test
    void earlyReturnAndCompletion() {
        Deal borrow = borrowFor(Duration.ofDays(1));
        w.svc.deals().returnItem(w.buyer, borrow.getId());
        assertEquals(DealStatus.RETURNED, borrow.getStatus());
        assertThrows(ServiceException.class, () -> w.svc.deals().complete(w.buyer, borrow.getId()));

        Listing sale = w.liveListing(ListingType.SELL);
        Offer o = w.svc.requests().submitOffer(w.buyer, sale.getId(), new BigDecimal("50"), null);
        Deal d = w.svc.requests().accept(w.seller, o.getId());
        assertThrows(ServiceException.class, () -> w.svc.deals().complete(w.buyer2, d.getId()), "not their deal");
        w.svc.deals().complete(w.buyer, d.getId());
        assertEquals(ListingStatus.SOLD, sale.getStatus());
        assertEquals(1, w.notificationsFor(w.seller, "Deal completed"));
    }

    private Deal finishedSale(TestWorld world) {
        Listing sale = world.liveListing(ListingType.SELL);
        Offer o = world.svc.requests().submitOffer(world.buyer, sale.getId(), new BigDecimal("50"), null);
        Deal d = world.svc.requests().accept(world.seller, o.getId());
        world.svc.deals().complete(world.buyer, d.getId());
        return d;
    }

    @Test
    void reviewsReplyFlagAndHide() {
        Deal d = finishedSale(w);
        assertThrows(ValidationException.class, () -> w.svc.reviews().submit(w.buyer, d.getId(), 0, "ok"));
        assertThrows(ValidationException.class, () -> w.svc.reviews().submit(w.buyer, d.getId(), 4, " "));
        Review r = w.svc.reviews().submit(w.buyer, d.getId(), 4, "Good seller");
        assertThrows(ServiceException.class, () -> w.svc.reviews().submit(w.buyer, d.getId(), 5, "again"));
        assertEquals(4.0, w.svc.reviews().averageRating("sam").orElseThrow());

        assertThrows(ValidationException.class, () -> w.svc.reviews().reply(w.seller, r.getId(), ""));
        w.svc.reviews().reply(w.seller, r.getId(), "Thanks!");
        assertThrows(ServiceException.class, () -> w.svc.reviews().reply(w.seller, r.getId(), "Again"));
        assertEquals(1, w.notificationsFor(w.buyer, "replied"));
        assertThrows(ServiceException.class, () -> w.svc.reviews().reply(w.seller2, r.getId(), "Not mine"));

        w.svc.reviews().flag(w.seller, r.getId(), "Rude");
        assertThrows(ServiceException.class, () -> w.svc.reviews().flag(w.seller, r.getId(), "Again"));
        assertEquals(1, w.notificationsFor(w.admin, "flagged"));

        w.svc.reviews().setHidden(w.admin, r.getId(), true);
        assertTrue(w.svc.reviews().averageRating("sam").isEmpty(), "hidden ratings do not count");
        assertTrue(w.svc.reviews().visibleForSeller("sam").isEmpty());
    }

    @Test
    void statsCountRequestsDealsAndRatings() {
        Deal d = finishedSale(w);
        w.svc.reviews().submit(w.buyer, d.getId(), 5, "Great");
        Listing lend = w.liveListing(ListingType.LEND);
        w.svc.requests().submitBorrow(w.buyer2, lend.getId(), w.now(), w.now().plusDays(1), null);
        StatsService.SellerStats st = w.svc.stats().forSeller(w.seller);
        assertEquals(2, st.listings());
        assertEquals(1, st.offers());
        assertEquals(1, st.borrowRequests());
        assertEquals(1, st.finishedDeals());
        assertEquals(1L, st.finishedByType().get(DealType.PURCHASE));
        assertEquals(5.0, st.averageRating().orElseThrow());
    }
}

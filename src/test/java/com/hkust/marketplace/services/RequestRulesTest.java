package com.hkust.marketplace.services;

import com.hkust.marketplace.models.*;
import com.hkust.marketplace.security.AccessDeniedException;
import com.hkust.marketplace.utils.AppConfig;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Offer, borrow-request and claim rules beyond the main flows (Tasks 1.5, 1.6, 2.5). */
class RequestRulesTest {
    final TestWorld w = new TestWorld();

    @Test
    void aRequestMustMatchTheListingTypeAndAnActiveSeller() {
        Listing sale = w.liveListing(ListingType.SELL);
        ServiceException wrongType = assertThrows(ServiceException.class, () -> w.svc.requests().submitClaim(w.buyer, sale.getId()));
        assertTrue(wrongType.getMessage().contains("does not match the listing type"), wrongType.getMessage());
        TestWorld.assertProblem("Message must be at most " + AppConfig.MESSAGE_MAX + " characters.",
                () -> w.svc.requests().submitOffer(w.buyer, sale.getId(), new BigDecimal("90"), "x".repeat(AppConfig.MESSAGE_MAX + 1)));
        w.svc.users().setActive(w.admin, "sam", false);
        assertEquals("Sorry, this listing is no longer available.", assertThrows(ServiceException.class,
                () -> w.svc.requests().submitOffer(w.buyer, sale.getId(), new BigDecimal("90"), null)).getMessage());
    }

    @Test
    void requestsAreVisibleOnlyToTheirBuyerTheSellerAndTheAdmin() {
        Listing sale = w.liveListing(ListingType.SELL);
        Offer o = w.svc.requests().submitOffer(w.buyer, sale.getId(), new BigDecimal("90"), null);
        assertEquals(o, w.svc.requests().get(w.buyer, o.getId()));
        assertEquals(o, w.svc.requests().get(w.seller, o.getId()));
        assertEquals(o, w.svc.requests().get(w.admin, o.getId()));
        assertThrows(AccessDeniedException.class, () -> w.svc.requests().get(w.buyer2, o.getId()));
        assertThrows(AccessDeniedException.class, () -> w.svc.requests().get(w.seller2, o.getId()));
        assertThrows(ServiceException.class, () -> w.svc.requests().get(w.buyer, "R0"));
        assertEquals(List.of(o), w.svc.requests().forBuyer(w.buyer));

        w.svc.requests().decline(w.seller, o.getId());
        assertTrue(w.svc.requests().forSeller(w.seller, true).isEmpty(), "declined: no longer open");
        assertEquals(List.of(o), w.svc.requests().forSeller(w.seller, false));
        assertEquals(1, w.notificationsFor(w.buyer, "Offer declined"));
    }

    @Test
    void aSellerCountersABorrowRequestWithAnotherPeriod() {
        Listing tent = w.liveListing(ListingType.LEND); // lent for up to 7 days
        LocalDateTime now = w.now();
        BorrowRequest r = w.svc.requests().submitBorrow(w.buyer, tent.getId(), now, now.plusDays(2), null);
        w.svc.requests().counterBorrow(w.seller, r.getId(), now.plusDays(1), now.plusDays(3), "Tomorrow suits me better");
        assertEquals(RequestStatus.COUNTERED, r.getStatus());
        assertEquals(1, w.notificationsFor(w.buyer, "Counter-offer received"));
        ServiceException notPending = assertThrows(ServiceException.class,
                () -> w.svc.requests().counterBorrow(w.seller, r.getId(), now.plusDays(1), now.plusDays(2), null));
        assertTrue(notPending.getMessage().contains("no longer pending"), notPending.getMessage());

        Deal d = w.svc.requests().respondToCounter(w.buyer, r.getId(), true).orElseThrow();
        assertEquals(now.plusDays(1), d.getStartDate(), "the counter period");
        assertEquals(now.plusDays(3), d.getDueDate());
        assertEquals(ListingStatus.LENT, tent.getStatus());
        assertEquals(1, w.notificationsFor(w.seller, "Counter-offer accepted"));
    }

    @Test
    void aBuyerDeclinesACounterOffer() {
        Listing sale = w.liveListing(ListingType.SELL);
        Offer o = w.svc.requests().submitOffer(w.buyer, sale.getId(), new BigDecimal("60"), null);
        TestWorld.assertProblem("Counter price must be a positive amount.",
                () -> w.svc.requests().counterOffer(w.seller, o.getId(), BigDecimal.ZERO, null));
        w.svc.requests().counterOffer(w.seller, o.getId(), new BigDecimal("80"), null);

        assertTrue(w.svc.requests().respondToCounter(w.buyer, o.getId(), false).isEmpty(), "declining makes no deal");
        assertEquals(RequestStatus.DECLINED, o.getStatus());
        assertEquals(ListingStatus.LIVE, sale.getStatus());
        assertEquals(1, w.notificationsFor(w.seller, "Counter-offer declined"));
        assertEquals("This counter-offer is no longer valid.", assertThrows(ServiceException.class,
                () -> w.svc.requests().respondToCounter(w.buyer, o.getId(), true)).getMessage());
        assertThrows(ServiceException.class, () -> w.svc.requests().respondToCounter(w.buyer2, o.getId(), true),
                "not their request");
    }

    @Test
    void onlyOffersAndBorrowRequestsCanBeCounteredEachInItsOwnWay() {
        Listing sale = w.liveListing(ListingType.SELL);
        Listing gift = w.liveListing(ListingType.GIVEAWAY);
        Offer o = w.svc.requests().submitOffer(w.buyer, sale.getId(), new BigDecimal("60"), null);
        Claim c = w.svc.requests().submitClaim(w.buyer, gift.getId());
        LocalDateTime now = w.now();
        assertEquals("This request type cannot be countered.", assertThrows(ServiceException.class,
                () -> w.svc.requests().counterBorrow(w.seller, o.getId(), now, now.plusDays(1), null)).getMessage());
        assertEquals("A claim can only be accepted or declined.", assertThrows(ServiceException.class,
                () -> w.svc.requests().counterBorrow(w.seller, c.getId(), now, now.plusDays(1), null)).getMessage());
        assertEquals("This request no longer exists.", assertThrows(ServiceException.class,
                () -> w.svc.requests().counterOffer(w.seller, "R0", BigDecimal.TEN, null)).getMessage());
        assertThrows(AccessDeniedException.class, () -> w.svc.requests().counterOffer(w.seller2, o.getId(), BigDecimal.TEN, null),
                "another seller's listing");
    }

    @Test
    void lateAnswersAreRefused() {
        Listing tent = w.liveListing(ListingType.LEND);
        LocalDateTime now = w.now();
        BorrowRequest shortOne = w.svc.requests().submitBorrow(w.buyer, tent.getId(), now, now.plusSeconds(5), null);
        w.clock.advance(Duration.ofSeconds(10));
        ServiceException ended = assertThrows(ServiceException.class, () -> w.svc.requests().accept(w.seller, shortOne.getId()));
        assertTrue(ended.getMessage().contains("already ended"), ended.getMessage());

        // The seller proposes a new period instead, but the buyer answers only after it has begun.
        w.svc.requests().counterBorrow(w.seller, shortOne.getId(), w.now().plusMinutes(1), w.now().plusDays(1), null);
        w.clock.advance(Duration.ofMinutes(3));
        ServiceException started = assertThrows(ServiceException.class,
                () -> w.svc.requests().respondToCounter(w.buyer, shortOne.getId(), true));
        assertTrue(started.getMessage().contains("has already started"), started.getMessage());

        // A counter-offer on a listing whose seller has since been deactivated is cancelled with it.
        Listing sale = w.liveListing(ListingType.SELL);
        Offer o = w.svc.requests().submitOffer(w.buyer2, sale.getId(), new BigDecimal("50"), null);
        w.svc.requests().counterOffer(w.seller, o.getId(), new BigDecimal("70"), null);
        w.svc.users().setActive(w.admin, "sam", false);
        assertEquals(RequestStatus.CANCELLED, o.getStatus());
        ServiceException gone = assertThrows(ServiceException.class, () -> w.svc.requests().respondToCounter(w.buyer2, o.getId(), true));
        assertEquals("This counter-offer is no longer valid.", gone.getMessage());
    }

    @Test
    void acceptingABorrowCounterWhosePeriodHasEndedIsRefused() {
        // A 5-second counter ends while its start is still inside the 1-minute "now" tolerance.
        // Without an end check, accept would have shifted the deal forward from "now".
        Listing tent = w.liveListing(ListingType.LEND);
        LocalDateTime now = w.now();
        BorrowRequest r = w.svc.requests().submitBorrow(w.buyer, tent.getId(), now, now.plusSeconds(30), null);
        w.svc.requests().counterBorrow(w.seller, r.getId(), w.now(), w.now().plusSeconds(5), "shorter");
        w.clock.advance(Duration.ofSeconds(10));
        ServiceException ended = assertThrows(ServiceException.class,
                () -> w.svc.requests().respondToCounter(w.buyer, r.getId(), true));
        assertTrue(ended.getMessage().contains("already ended"), ended.getMessage());
        assertEquals(RequestStatus.COUNTERED, r.getStatus(), "refusal leaves the counter for decline or expiry");
        assertTrue(w.svc.deals().forBuyer(w.buyer).isEmpty());

        w.svc.deals().processDeadlines(); // expires the ended counter
        assertEquals(RequestStatus.CANCELLED, r.getStatus());
        assertEquals(1, w.notificationsFor(w.buyer, "Counter-offer expired"));
        assertEquals("Available", w.svc.listings().availability(tent));
        w.svc.requests().submitBorrow(w.buyer, tent.getId(), w.now(), w.now().plusSeconds(5), null);
    }
}

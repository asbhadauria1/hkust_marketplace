package com.hkust.marketplace.services;

import com.hkust.marketplace.models.*;
import com.hkust.marketplace.security.AccessDeniedException;
import com.hkust.marketplace.security.Session;
import com.hkust.marketplace.utils.AppConfig;
import com.hkust.marketplace.utils.Format;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Edge cases found in review: until when a borrow request can be accepted and when it expires,
 * withdrawing a request, deactivated buyers, how far ahead a borrowing may start and removing a
 * lent listing, flagging a review once, who may see a rating or an account, the Admin's listing
 * edits, reports on listings that are gone, reminders, the availability text and counter-offers.
 */
class EdgeCaseRulesTest {
    final TestWorld w = new TestWorld();

    private static ListingDraft lend(Duration max) {
        return new ListingDraft(ListingType.LEND, "Tent", "A two-person tent", Category.SPORTS_LEISURE,
                ItemCondition.USED, null, max, MeetupLocation.LIBRARY, List.of());
    }

    /** A purchase from the seller that {@code buyer} completed and rated. */
    private Review finishedSaleRatedBy(Session buyer, int stars) {
        Listing l = w.liveListing(ListingType.SELL);
        Offer o = w.svc.requests().submitOffer(buyer, l.getId(), new BigDecimal("90"), null);
        Deal d = w.svc.requests().accept(w.seller, o.getId());
        w.svc.deals().complete(buyer, d.getId());
        return w.svc.reviews().submit(buyer, d.getId(), stars, "Not great");
    }

    // ---------------------------------------------------------------- borrow requests over time

    @Test
    void aBorrowRequestIsAcceptedWithThePeriodAskedForOrNotAtAll() {
        Listing tent = w.liveListing(w.seller, lend(Duration.ofDays(7)));
        LocalDateTime start = w.now().plusHours(1), end = w.now().plusDays(2);
        BorrowRequest early = w.svc.requests().submitBorrow(w.buyer, tent.getId(), start, end, null);
        Deal d = w.svc.requests().accept(w.seller, early.getId());
        assertEquals(start, d.getStartDate(), "accepted before it starts: the period asked for");
        assertEquals(end, d.getDueDate());

        Listing other = w.liveListing(w.seller, lend(Duration.ofDays(7)));
        BorrowRequest late = w.svc.requests().submitBorrow(w.buyer, other.getId(), w.now(), w.now().plusDays(2), null);
        w.clock.advance(Duration.ofDays(1)); // the seller answers a day after it should have started
        ServiceException e = assertThrows(ServiceException.class, () -> w.svc.requests().accept(w.seller, late.getId()));
        assertTrue(e.getMessage().contains("has already started"), e.getMessage());
        assertEquals(ListingStatus.LIVE, other.getStatus(), "no deal with a due date the seller never agreed to");
        w.svc.requests().counterBorrow(w.seller, late.getId(), w.now(), w.now().plusDays(1), null); // a new period instead
        assertEquals(RequestStatus.COUNTERED, late.getStatus());
    }

    @Test
    void theTimerClosesBorrowRequestsThatCanNoLongerLeadToADeal() {
        Listing tent = w.liveListing(w.seller, lend(Duration.ofDays(7)));
        BorrowRequest unanswered = w.svc.requests().submitBorrow(w.buyer, tent.getId(), w.now(), w.now().plusSeconds(5), null);
        w.clock.advance(Duration.ofSeconds(10));
        assertThrows(ServiceException.class, () -> w.svc.requests().submitBorrow(w.buyer, tent.getId(), w.now(),
                w.now().plusSeconds(5), null), "until the timer runs, the old request is in the way");
        assertTrue(w.svc.deals().processDeadlines());
        assertEquals(RequestStatus.CANCELLED, unanswered.getStatus());
        assertEquals(1, w.notificationsFor(w.buyer, "Borrow request expired"));
        assertEquals(1, w.notificationsFor(w.seller, "Borrow request expired"));
        BorrowRequest again = w.svc.requests().submitBorrow(w.buyer, tent.getId(), w.now(), w.now().plusDays(1), null);
        assertFalse(w.svc.deals().processDeadlines(), "nothing else to do");

        // A counter-offer the buyer did not accept before its period began.
        w.svc.requests().counterBorrow(w.seller, again.getId(), w.now().plusMinutes(1), w.now().plusDays(1), null);
        w.clock.advance(Duration.ofMinutes(3));
        assertTrue(w.svc.deals().processDeadlines());
        assertEquals(RequestStatus.CANCELLED, again.getStatus());
        assertEquals(1, w.notificationsFor(w.buyer, "Counter-offer expired"));
        assertEquals(1, w.notificationsFor(w.seller, "Counter-offer expired"));
    }

    @Test
    void aBuyerWithdrawsARequestTheSellerHasNotAnswered() {
        Listing sale = w.liveListing(ListingType.SELL);
        Offer o = w.svc.requests().submitOffer(w.buyer, sale.getId(), new BigDecimal("80"), null);
        assertThrows(ServiceException.class, () -> w.svc.requests().withdraw(w.buyer2, o.getId()), "someone else's request");
        assertThrows(AccessDeniedException.class, () -> w.svc.requests().withdraw(w.seller, o.getId()), "buyers only");
        w.svc.requests().withdraw(w.buyer, o.getId());
        assertEquals(RequestStatus.CANCELLED, o.getStatus());
        assertEquals(1, w.notificationsFor(w.seller, "Offer withdrawn"));
        assertThrows(ServiceException.class, () -> w.svc.requests().withdraw(w.buyer, o.getId()), "already closed");
        w.svc.requests().submitOffer(w.buyer, sale.getId(), new BigDecimal("90"), "A better offer"); // can ask again

        Offer countered = w.svc.requests().submitOffer(w.buyer2, sale.getId(), new BigDecimal("70"), null);
        w.svc.requests().counterOffer(w.seller, countered.getId(), new BigDecimal("95"), null);
        ServiceException e = assertThrows(ServiceException.class, () -> w.svc.requests().withdraw(w.buyer2, countered.getId()));
        assertTrue(e.getMessage().contains("Accept or decline"), e.getMessage());

        Listing gift = w.liveListing(ListingType.GIVEAWAY);
        Claim c = w.svc.requests().submitClaim(w.buyer, gift.getId());
        w.svc.requests().withdraw(w.buyer, c.getId());
        assertEquals("Available", w.svc.listings().availability(gift), "a withdrawn claim frees the giveaway");
        w.svc.requests().submitClaim(w.buyer2, gift.getId());
    }

    // ---------------------------------------------------------------- deactivated buyers

    @Test
    void deactivatingABuyerCancelsTheirOpenRequests() {
        Listing gift = w.liveListing(ListingType.GIVEAWAY);
        Listing sale = w.liveListing(ListingType.SELL);
        Claim c = w.svc.requests().submitClaim(w.buyer, gift.getId());
        Offer o = w.svc.requests().submitOffer(w.buyer, sale.getId(), new BigDecimal("80"), null);
        w.svc.requests().counterOffer(w.seller, o.getId(), new BigDecimal("90"), null);

        w.svc.users().setActive(w.admin, "bea", false);
        assertEquals(RequestStatus.CANCELLED, c.getStatus());
        assertEquals(RequestStatus.CANCELLED, o.getStatus(), "counter-offers too");
        assertEquals(2, w.notificationsFor(w.seller, "Request cancelled"));
        assertEquals("Available", w.svc.listings().availability(gift), "the giveaway is free for others again");
        w.svc.requests().submitClaim(w.buyer2, gift.getId());
    }

    @Test
    void deactivatingASellerCancelsOpenRequestsOnTheirListings() {
        Listing gift = w.liveListing(ListingType.GIVEAWAY);
        Listing sale = w.liveListing(ListingType.SELL);
        Listing suesGift = w.liveListing(w.seller2, TestWorld.draft(ListingType.GIVEAWAY));
        Claim c = w.svc.requests().submitClaim(w.buyer, gift.getId());
        Claim onSues = w.svc.requests().submitClaim(w.buyer, suesGift.getId());
        Offer o = w.svc.requests().submitOffer(w.buyer2, sale.getId(), new BigDecimal("80"), null);
        w.svc.requests().counterOffer(w.seller, o.getId(), new BigDecimal("90"), null);

        w.svc.users().setActive(w.admin, "sam", false);
        assertEquals(RequestStatus.CANCELLED, c.getStatus(), "a pending claim must not lock the giveaway");
        assertEquals(RequestStatus.CANCELLED, o.getStatus(), "counter-offers too");
        assertEquals(RequestStatus.PENDING, onSues.getStatus(), "another seller's requests stay open");
        assertEquals(1, w.notificationsFor(w.buyer, "Claim cancelled"));
        assertEquals(1, w.notificationsFor(w.buyer2, "Offer cancelled"));
        // While the seller is inactive the giveaway is hidden, so a new claim is refused. Once the seller is
        // reactivated, the cancelled claim no longer locks it and another buyer can claim it.
        assertEquals("Sorry, this listing is no longer available.", assertThrows(ServiceException.class,
                () -> w.svc.requests().submitClaim(w.buyer2, gift.getId())).getMessage());
        w.svc.users().setActive(w.admin, "sam", true);
        assertEquals("Available", w.svc.listings().availability(gift));
        w.svc.requests().submitClaim(w.buyer2, gift.getId());
    }

    @Test
    void aRequestFromAnInactiveBuyerCannotBeAcceptedOrCountered() {
        Listing sale = w.liveListing(ListingType.SELL);
        Offer o = w.svc.requests().submitOffer(w.buyer, sale.getId(), new BigDecimal("80"), null);
        // As in data saved before deactivating cancelled requests: the buyer is inactive, the offer still open.
        w.store.write(() -> w.store.user("bea").orElseThrow().setAccountStatus(AccountStatus.DEACTIVATED));
        ServiceException e = assertThrows(ServiceException.class, () -> w.svc.requests().accept(w.seller, o.getId()));
        assertTrue(e.getMessage().contains("no longer active"), e.getMessage());
        assertThrows(ServiceException.class, () -> w.svc.requests().counterOffer(w.seller, o.getId(), new BigDecimal("90"), null));
        assertEquals(ListingStatus.LIVE, sale.getStatus());
        w.svc.requests().decline(w.seller, o.getId()); // declining is still possible
        assertEquals(RequestStatus.DECLINED, o.getStatus());
    }

    // ---------------------------------------------------------------- far-future borrowings and removal

    @Test
    void aBorrowingStartsWithinThirtyDaysAndCanBeRemovedUntilItStarts() {
        Listing tent = w.liveListing(w.seller, lend(Duration.ofDays(7)));
        TestWorld.assertProblem("The borrowing period must start within " + Format.duration(AppConfig.MAX_START_AHEAD)
                + " from now.", () -> w.svc.requests().submitBorrow(w.buyer, tent.getId(), w.now().plusYears(5),
                w.now().plusYears(5).plusDays(1), null));

        BorrowRequest r = w.svc.requests().submitBorrow(w.buyer, tent.getId(), w.now().plusDays(20), w.now().plusDays(21), null);
        Deal d = w.svc.requests().accept(w.seller, r.getId());
        assertEquals(ListingStatus.LENT, tent.getStatus());
        assertTrue(w.svc.listings().removalRefusal(w.admin, tent.getId()).isEmpty(), "not started: the admin can remove it");
        w.svc.listings().remove(w.admin, tent.getId(), "Unsafe item");
        assertEquals(ListingStatus.REMOVED, tent.getStatus());
        assertEquals(DealStatus.CANCELLED, d.getStatus());
        assertEquals(1, w.notificationsFor(w.buyer, "Listing removed"));

        Listing started = w.liveListing(w.seller, lend(Duration.ofDays(7)));
        BorrowRequest now = w.svc.requests().submitBorrow(w.buyer2, started.getId(), w.now(), w.now().plusDays(1), null);
        w.svc.requests().accept(w.seller, now.getId());
        assertEquals("A lent listing can be removed only after the item has been returned.",
                w.svc.listings().removalRefusal(w.admin, started.getId()).orElseThrow());
        assertThrows(ServiceException.class, () -> w.svc.listings().remove(w.admin, started.getId(), "Unsafe item"));
    }

    // ---------------------------------------------------------------- reviews and accounts

    @Test
    void aSellerFlagsAReviewOnce() {
        Review r = finishedSaleRatedBy(w.buyer, 1);
        w.svc.reviews().flag(w.seller, r.getId(), "Unfair");
        w.svc.reviews().dismissFlag(w.admin, r.getId());
        assertTrue(ReviewService.wasFlagged(r));
        ServiceException e = assertThrows(ServiceException.class, () -> w.svc.reviews().flag(w.seller, r.getId(), "Still unfair"));
        assertTrue(e.getMessage().contains("flagged once"), e.getMessage());
        assertEquals(1, w.notificationsFor(w.admin, "Review flagged"), "the admin was asked only once");

        Review hiddenOnce = finishedSaleRatedBy(w.buyer2, 2);
        w.svc.reviews().flag(w.seller, hiddenOnce.getId(), "Rude");
        w.svc.reviews().setHidden(w.admin, hiddenOnce.getId(), true);
        w.svc.reviews().setHidden(w.admin, hiddenOnce.getId(), false);
        assertThrows(ServiceException.class, () -> w.svc.reviews().flag(w.seller, hiddenOnce.getId(), "Rude"),
                "hidden and shown again: the flag was decided");
    }

    @Test
    void aRatingIsShownOnlyToItsDealsBuyerAndSellerAndTheAdmin() {
        Review r = finishedSaleRatedBy(w.buyer, 1);
        assertEquals(r, w.svc.reviews().forDeal(w.buyer, r.getDealId()).orElseThrow());
        assertEquals(r, w.svc.reviews().forDeal(w.seller, r.getDealId()).orElseThrow());
        assertEquals(r, w.svc.reviews().forDeal(w.admin, r.getDealId()).orElseThrow());
        assertThrows(AccessDeniedException.class, () -> w.svc.reviews().forDeal(w.buyer2, r.getDealId()));
        assertThrows(AccessDeniedException.class, () -> w.svc.reviews().forDeal(null, r.getDealId()), "no login");

        w.svc.reviews().setHidden(w.admin, r.getId(), true);
        assertTrue(w.svc.reviews().forDeal(w.buyer, r.getDealId()).isPresent(), "the buyer still sees what they wrote");
        assertTrue(w.svc.reviews().forDeal(w.admin, r.getDealId()).isPresent());
        assertTrue(w.svc.reviews().forDeal(w.seller, r.getDealId()).isEmpty(), "hidden from the seller");
    }

    @Test
    void accountLookupsNeedTheRightSession() {
        assertThrows(AccessDeniedException.class, () -> w.svc.users().find(null, "admin@ust.hk"), "no login");
        assertThrows(AccessDeniedException.class, () -> w.svc.users().find(w.buyer, "sam"), "full records are for the admin");
        assertTrue(w.svc.users().find(w.admin, "admin@ust.hk").isPresent());

        UserService.PublicProfile sam = w.svc.users().profile(w.buyer, "sam").orElseThrow();
        assertEquals(UserRole.SELLER, sam.role());
        assertTrue(sam.active());
        assertTrue(w.svc.users().profile(w.buyer, "admin@ust.hk").isEmpty(), "admin accounts are never shown");
        assertThrows(AccessDeniedException.class, () -> w.svc.users().profile(null, "sam"));
    }

    // ---------------------------------------------------------------- the Admin's listing edits and reports

    @Test
    void theTypeOfAListingThatHadADealIsFixedEvenOnceItIsLiveAgain() {
        Listing tent = w.liveListing(w.seller, lend(Duration.ofDays(7)));
        BorrowRequest r = w.svc.requests().submitBorrow(w.buyer, tent.getId(), w.now(), w.now().plusDays(1), null);
        Deal d = w.svc.requests().accept(w.seller, r.getId());
        w.svc.deals().returnItem(w.buyer, d.getId());
        assertEquals(ListingStatus.LIVE, tent.getStatus());
        assertEquals("The listing type cannot be changed once a deal exists.", assertThrows(ServiceException.class,
                () -> w.svc.listings().adminUpdate(w.admin, tent.getId(), TestWorld.draft(ListingType.SELL))).getMessage());
        w.svc.listings().adminUpdate(w.admin, tent.getId(), lend(Duration.ofDays(3))); // the same type: fine
        assertEquals(Duration.ofDays(3), tent.getLendingDuration());
    }

    @Test
    void aShorterLendingDurationAppliesToRequestsAlreadyMade() {
        Listing tent = w.liveListing(w.seller, lend(Duration.ofDays(7)));
        BorrowRequest r = w.svc.requests().submitBorrow(w.buyer, tent.getId(), w.now(), w.now().plusDays(5), null);
        BorrowRequest r2 = w.svc.requests().submitBorrow(w.buyer2, tent.getId(), w.now(), w.now().plusDays(1), null);
        w.svc.requests().counterBorrow(w.seller, r2.getId(), w.now(), w.now().plusDays(4), null);
        w.svc.listings().adminUpdate(w.admin, tent.getId(), lend(Duration.ofDays(2)));

        ServiceException e = assertThrows(ServiceException.class, () -> w.svc.requests().accept(w.seller, r.getId()));
        assertTrue(e.getMessage().contains("longer than this listing now allows"), e.getMessage());
        ServiceException counter = assertThrows(ServiceException.class,
                () -> w.svc.requests().respondToCounter(w.buyer2, r2.getId(), true));
        assertTrue(counter.getMessage().contains("now lends for up to 2 days"), counter.getMessage());
        w.svc.requests().counterBorrow(w.seller, r.getId(), w.now(), w.now().plusDays(2), null); // within the new limit
        assertTrue(w.svc.requests().respondToCounter(w.buyer, r.getId(), true).isPresent());
    }

    @Test
    void reportsOnAListingThatIsGoneAreResolved() {
        Listing deletedBySeller = w.liveListing(ListingType.SELL);
        w.svc.reports().report(w.buyer, deletedBySeller.getId(), "Fake");
        w.svc.listings().delete(w.seller, deletedBySeller.getId());
        assertEquals(ReportStatus.RESOLVED, w.svc.reports().history(w.admin, deletedBySeller.getId()).get(0).getStatus());

        Listing ofDeletedSeller = w.liveListing(w.seller2, TestWorld.draft(ListingType.SELL));
        w.svc.reports().report(w.buyer, ofDeletedSeller.getId(), "Fake");
        w.svc.users().deleteUser(w.admin, "sue");
        assertEquals(ListingStatus.REMOVED, ofDeletedSeller.getStatus());
        assertEquals(ReportStatus.RESOLVED, w.svc.reports().history(w.admin, ofDeletedSeller.getId()).get(0).getStatus());
        assertTrue(w.svc.reports().openReportCounts(w.admin).isEmpty(), "nothing left for the admin to handle");
    }

    // ---------------------------------------------------------------- reminders, availability text, counter-offers

    @Test
    void aBorrowingIsRemindedOnlyOnceItHasStarted() {
        // The normal-mode window of 24 hours, and a two-hour borrowing that starts in three days.
        Duration window = Duration.ofHours(24);
        LocalDateTime start = w.now().plusDays(3);
        Deal d = new Deal("D1", "R1", "L1", "bea", "sam", DealType.BORROW, null, start, start.plusHours(2));
        assertFalse(DealService.needsAction(d, start.minusHours(21), window), "no 'due soon' before it starts");
        assertTrue(DealService.needsAction(d, start, window), "reminded as it starts");
        d.setReminderSent(true);
        assertFalse(DealService.needsAction(d, start.plusHours(1), window));
        assertTrue(DealService.needsAction(d, start.plusHours(2), window), "auto-returned at the due date");
    }

    @Test
    void theAdminSeesAnInactiveSellersListingAsHidden() {
        Listing sale = w.liveListing(ListingType.SELL);
        w.svc.users().setActive(w.admin, "sam", false);
        assertEquals("Hidden: seller inactive", w.svc.listings().availability(sale));
        w.svc.users().setActive(w.admin, "sam", true);
        assertEquals("Available", w.svc.listings().availability(sale));
    }

    @Test
    void aCounterOfferMustDifferFromTheRequest() {
        Listing sale = w.liveListing(ListingType.SELL);
        Offer o = w.svc.requests().submitOffer(w.buyer, sale.getId(), new BigDecimal("80"), null);
        TestWorld.assertProblem("The counter price is the buyer's own offer. To agree to it, accept the offer instead.",
                () -> w.svc.requests().counterOffer(w.seller, o.getId(), new BigDecimal("80.00"), null));

        Listing tent = w.liveListing(w.seller, lend(Duration.ofDays(7)));
        LocalDateTime start = w.now(), end = w.now().plusDays(1);
        BorrowRequest r = w.svc.requests().submitBorrow(w.buyer, tent.getId(), start, end, null);
        TestWorld.assertProblem("The counter period is the one the buyer asked for. To agree to it, accept the request instead.",
                () -> w.svc.requests().counterBorrow(w.seller, r.getId(), start, end, null));
    }
}

package com.hkust.marketplace.services;

import com.hkust.marketplace.models.*;
import com.hkust.marketplace.security.AccessDeniedException;
import com.hkust.marketplace.security.Session;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Duration;

import static com.hkust.marketplace.services.TestWorld.assertProblem;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Chat rules (Tasks 1.5, 2.5), rating rules and their moderation (Tasks 1.10, 2.9, 3.8) and
 * listing reports (Tasks 1.4, 3.7).
 */
class ChatAndModerationRulesTest {
    final TestWorld w = new TestWorld();

    @Test
    void aChatClosesWhenItsListingGoesOrTheOtherUserIsDeactivated() {
        Listing sale = w.liveListing(ListingType.SELL);
        ChatThread t = w.svc.chat().openThread(w.buyer, sale.getId());
        assertEquals(t, w.svc.chat().openThread(w.buyer, sale.getId()), "one thread per buyer per listing");
        assertProblem("Message is required.", () -> w.svc.chat().send(w.buyer, t.getId(), "  "));
        w.svc.chat().send(w.buyer, t.getId(), "Is it still available?");
        assertEquals(1, w.notificationsFor(w.seller, "New message"));

        w.svc.users().setActive(w.admin, "sam", false);
        assertTrue(w.svc.chat().closedReason(w.buyer, t.getId()).orElseThrow().contains("no longer active"));
        assertThrows(ServiceException.class, () -> w.svc.chat().send(w.buyer, t.getId(), "Hello?"));
        w.svc.users().setActive(w.admin, "sam", true);
        w.svc.listings().remove(w.admin, sale.getId(), "Duplicate listing");
        assertTrue(w.svc.chat().closedReason(w.seller, t.getId()).orElseThrow().contains("removed"));
        assertEquals(1, w.svc.chat().messages(w.seller, t.getId()).size(), "the history stays");
        assertEquals("This listing is no longer available.", assertThrows(ServiceException.class,
                () -> w.svc.chat().openThread(w.buyer2, sale.getId())).getMessage());
    }

    @Test
    void chatsAreSearchedAndOpenedOnlyByTheirParticipants() {
        Listing sale = w.liveListing(ListingType.SELL);
        Listing tent = w.liveListing(ListingType.LEND);
        ChatThread a = w.svc.chat().openThread(w.buyer, sale.getId());
        ChatThread b = w.svc.chat().openThread(w.buyer, tent.getId());
        w.svc.chat().send(w.buyer, a.getId(), "Can you meet at Hall III?");
        w.svc.chat().sendBorrowRequest(w.buyer, b.getId(), w.now(), w.now().plusDays(1), "For a hike");

        assertEquals(1, w.svc.chat().search(w.buyer, null, "HIKE").size(), "all of the buyer's chats");
        assertTrue(w.svc.chat().search(w.buyer, a.getId(), "hike").isEmpty(), "one chat");
        assertThrows(ValidationException.class, () -> w.svc.chat().search(w.buyer, null, "  "));
        assertEquals("This chat no longer exists.", assertThrows(ServiceException.class,
                () -> w.svc.chat().messages(w.buyer, "T0")).getMessage());
        assertThrows(AccessDeniedException.class, () -> w.svc.chat().messages(w.buyer2, a.getId()), "not part of it");
        assertEquals(1, w.svc.requests().forSeller(w.seller, true).size(), "the chat's borrow request is a real request");
        assertEquals(2, w.svc.chat().threads(w.seller).size());
        assertThrows(ServiceException.class, () -> w.svc.chat().threadForRequest(w.seller, "R0"));
    }

    @Test
    void ratingRulesAndTheirModeration() {
        Listing sale = w.liveListing(ListingType.SELL);
        Offer o = w.svc.requests().submitOffer(w.buyer, sale.getId(), new BigDecimal("90"), null);
        Deal d = w.svc.requests().accept(w.seller, o.getId());
        assertEquals("You can rate the seller once the deal is finished.", assertThrows(ServiceException.class,
                () -> w.svc.reviews().submit(w.buyer, d.getId(), 5, "Great")).getMessage());
        w.svc.deals().complete(w.buyer, d.getId());
        assertProblem("Please choose a rating from 1 to 5 stars.", () -> w.svc.reviews().submit(w.buyer, d.getId(), 0, "Great"));
        assertProblem("A written review is required.", () -> w.svc.reviews().submit(w.buyer, d.getId(), 4, " "));
        assertThrows(ServiceException.class, () -> w.svc.reviews().submit(w.buyer2, d.getId(), 4, "Nice"), "not their deal");
        Review r = w.svc.reviews().submit(w.buyer, d.getId(), 4, "Smooth deal");
        assertThrows(ServiceException.class, () -> w.svc.reviews().submit(w.buyer, d.getId(), 5, "Again"), "once per deal");

        assertProblem("Reply is required.", () -> w.svc.reviews().reply(w.seller, r.getId(), " "));
        w.svc.reviews().reply(w.seller, r.getId(), "Thanks!");
        assertThrows(ServiceException.class, () -> w.svc.reviews().reply(w.seller, r.getId(), "Thanks again"), "one reply");
        assertThrows(ServiceException.class, () -> w.svc.reviews().reply(w.seller2, r.getId(), "Not mine"), "someone else's review");
        assertProblem("A reason is required.", () -> w.svc.reviews().flag(w.seller, r.getId(), ""));
        w.svc.reviews().flag(w.seller, r.getId(), "Unfair");
        assertThrows(ServiceException.class, () -> w.svc.reviews().flag(w.seller, r.getId(), "Unfair"), "already flagged");

        assertProblem("The rating score must be from 1 to 5 stars.",
                () -> w.svc.reviews().search(w.admin, new ReviewService.RatingQuery(null, 6, null, null, false)));
        w.svc.reviews().setHidden(w.admin, r.getId(), true);
        assertTrue(w.svc.reviews().averageRating("sam").isEmpty(), "hidden ratings do not count");
        assertThrows(ServiceException.class, () -> w.svc.reviews().setHidden(w.admin, r.getId(), true), "already hidden");
        assertThrows(ServiceException.class, () -> w.svc.reviews().dismissFlag(w.admin, r.getId()), "hiding resolved the flag");
        w.svc.reviews().setHidden(w.admin, r.getId(), false);
        assertEquals(4.0, w.svc.reviews().averageRating("sam").orElseThrow());
        assertEquals(2, w.notificationsFor(w.buyer, "Review moderated"));
        assertThrows(ServiceException.class, () -> w.svc.reviews().setHidden(w.admin, "V0", true));
        assertThrows(ServiceException.class, () -> w.svc.reviews().dismissFlag(w.admin, "V0"));
    }

    @Test
    void reportsNeedAReasonAndALiveListing() {
        Listing sale = w.liveListing(ListingType.SELL);
        assertProblem("A reason is required.", () -> w.svc.reports().report(w.buyer, sale.getId(), "  "));
        ListingReport first = w.svc.reports().report(w.buyer, sale.getId(), "Looks fake");
        w.clock.advance(Duration.ofMinutes(5));
        w.svc.reports().report(w.buyer2, sale.getId(), "Wrong photos");
        assertEquals(2, w.svc.reports().openReportCount(w.admin, sale.getId()));
        assertEquals(first, w.svc.reports().openReports(w.admin, sale.getId()).get(0), "oldest first");
        assertEquals(first, w.svc.reports().history(w.admin, sale.getId()).get(1), "the history lists the newest first");

        assertEquals(2, w.svc.reports().dismiss(w.admin, sale.getId()));
        assertEquals("This listing has no open reports.", assertThrows(ServiceException.class,
                () -> w.svc.reports().dismiss(w.admin, sale.getId())).getMessage());
        assertEquals(2, w.svc.reports().history(w.admin, sale.getId()).size(), "dismissed reports stay in the history");

        w.svc.listings().remove(w.admin, sale.getId(), "Counterfeit");
        Session cat = w.register(UserRole.BUYER, "cat", "Cat Buyer");
        assertEquals("This listing is no longer available.", assertThrows(ServiceException.class,
                () -> w.svc.reports().report(cat, sale.getId(), "Still bad")).getMessage());
        assertThrows(ServiceException.class, () -> w.svc.reports().report(cat, "L0", "Gone"), "an unknown listing");
    }
}

package com.hkust.marketplace.services;

import com.hkust.marketplace.models.*;
import com.hkust.marketplace.security.AccessDeniedException;
import com.hkust.marketplace.security.Session;
import com.hkust.marketplace.services.DealService.HistoryQuery;
import com.hkust.marketplace.services.ListingService.BrowseQuery;
import com.hkust.marketplace.services.ListingService.Sort;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Buyer Portal rules (Task 1) that the screens rely on: the browse filters and their price-range
 * messages (1.3), the deal history with its filters (1.9), the report check of the listing detail
 * page (1.4), a seller's public listings and the buyer's own reviews (1.10), the meet-up
 * suggestion (1.4) and returns only once a borrowing has started (1.6), plus role-based access
 * control on the buyer-only queries.
 */
class BuyerPortalTest {
    final TestWorld w = new TestWorld();

    private static ListingDraft draft(ListingType type, String title, Category category) {
        return new ListingDraft(type, title, "Description of " + title, category, ItemCondition.USED,
                type == ListingType.SELL ? new BigDecimal("100") : null,
                type == ListingType.LEND ? Duration.ofDays(7) : null, MeetupLocation.LIBRARY, List.of());
    }

    /** A purchase from {@code seller} that the buyer has completed. */
    private Deal bought(Session seller, String title, Category category) {
        Listing l = w.liveListing(seller, draft(ListingType.SELL, title, category));
        Offer o = w.svc.requests().submitOffer(w.buyer, l.getId(), new BigDecimal("90"), null);
        Deal d = w.svc.requests().accept(seller, o.getId());
        w.svc.deals().complete(w.buyer, d.getId());
        return d;
    }

    @Test
    void historyShowsOnlyFinishedDealsAndFiltersThem() {
        Deal lamp = bought(w.seller, "Desk lamp", Category.FURNITURE);
        w.clock.advance(Duration.ofDays(3));
        Deal book = bought(w.seller2, "Linear Algebra", Category.TEXTBOOKS);
        Listing tent = w.liveListing(w.seller, draft(ListingType.LEND, "Tent", Category.SPORTS_LEISURE));
        BorrowRequest r = w.svc.requests().submitBorrow(w.buyer, tent.getId(), w.now(), w.now().plusDays(1), null);
        w.svc.requests().accept(w.seller, r.getId()); // still in progress: not history yet

        assertEquals(List.of(book, lamp), history(HistoryQuery.all()), "finished deals only, most recent first");
        assertEquals(List.of(book), history(new HistoryQuery("ALGEBRA", null, null, null, null)));
        assertEquals(List.of(lamp), history(new HistoryQuery(null, Category.FURNITURE, null, null, null)));
        assertEquals(List.of(book), history(new HistoryQuery(null, null, "Sue Seller", null, null)), "seller name");
        assertEquals(List.of(lamp), history(new HistoryQuery(null, null, "sam", null, null)), "seller username");
        LocalDate first = lamp.getCompletedDate().toLocalDate();
        assertEquals(List.of(lamp), history(new HistoryQuery(null, null, null, first, first)), "both ends included");
        assertTrue(history(new HistoryQuery("lamp", Category.TEXTBOOKS, null, null, null)).isEmpty(), "all criteria must hold");
        ValidationException e = assertThrows(ValidationException.class,
                () -> history(new HistoryQuery(null, null, null, first.plusDays(1), first)));
        assertTrue(e.getMessage().contains("date range is invalid"), e.getMessage());
        assertTrue(w.svc.deals().history(w.buyer2, HistoryQuery.all()).isEmpty(), "only the buyer's own deals");
    }

    private List<Deal> history(HistoryQuery q) {
        return w.svc.deals().history(w.buyer, q);
    }

    @Test
    void browseMatchesEveryCriterionAndExplainsABadPriceRange() {
        Listing pen = w.liveListing(w.seller, new ListingDraft(ListingType.SELL, "Pen", "A blue fountain pen", Category.STATIONERY,
                ItemCondition.NEW, new BigDecimal("30"), null, MeetupLocation.ATRIUM, List.of()));
        Listing tent = w.liveListing(w.seller, draft(ListingType.LEND, "Tent", Category.SPORTS_LEISURE));
        Listing lamp = w.liveListing(w.seller2, draft(ListingType.SELL, "Lamp", Category.FURNITURE)); // HK$100, used
        w.liveListing(w.seller2, draft(ListingType.GIVEAWAY, "Mug", Category.OTHERS));

        assertEquals(List.of(pen), browse(new BrowseQuery("fountain", null, null, null, null, null, null)), "description");
        assertEquals(List.of(pen), browse(new BrowseQuery(null, null, null, null, null, ItemCondition.NEW, null)));
        assertEquals(List.of(tent), browse(new BrowseQuery(null, null, ListingType.LEND, null, null, null, null)));
        assertEquals(List.of(lamp, pen), browse(new BrowseQuery(null, null, null, BigDecimal.ZERO, null, null,
                Sort.PRICE_HIGH_LOW)), "a price range keeps Sell listings only");
        List<Listing> highFirst = browse(new BrowseQuery(null, null, null, null, null, null, Sort.PRICE_HIGH_LOW));
        assertEquals(List.of(lamp, pen), highFirst.subList(0, 2));
        assertTrue(highFirst.subList(2, 4).stream().allMatch(l -> l.getPrice() == null), "unpriced listings last");
        assertTrue(browse(new BrowseQuery("pen", Category.FURNITURE, null, null, null, null, null)).isEmpty(),
                "every criterion must hold");

        ValidationException negative = assertThrows(ValidationException.class,
                () -> browse(new BrowseQuery(null, null, null, new BigDecimal("-1"), null, null, null)));
        assertEquals("The price range is invalid: prices cannot be negative.", negative.getMessage());
        ValidationException reversed = assertThrows(ValidationException.class,
                () -> browse(new BrowseQuery(null, null, null, new BigDecimal("50"), new BigDecimal("10"), null, null)));
        assertEquals("The price range is invalid: the minimum price is greater than the maximum price.", reversed.getMessage());
    }

    private List<Listing> browse(BrowseQuery q) {
        return w.svc.listings().browse(w.buyer, q);
    }

    @Test
    void aBorrowingAcceptedForALaterStartCanBeReturnedOnlyOnceItHasStarted() {
        Listing tent = w.liveListing(ListingType.LEND);
        BorrowRequest r = w.svc.requests().submitBorrow(w.buyer, tent.getId(), w.now().plusDays(1), w.now().plusDays(2), null);
        Deal d = w.svc.requests().accept(w.seller, r.getId());
        assertFalse(w.svc.deals().hasStarted(d));
        ServiceException early = assertThrows(ServiceException.class, () -> w.svc.deals().returnItem(w.buyer, d.getId()));
        assertTrue(early.getMessage().contains("You can return the item once the borrowing period has started"),
                early.getMessage());
        assertEquals(DealStatus.IN_PROGRESS, d.getStatus(), "nothing changed");
        assertEquals(ListingStatus.LENT, tent.getStatus());

        w.clock.advance(Duration.ofDays(1));
        assertTrue(w.svc.deals().hasStarted(d));
        w.svc.deals().returnItem(w.buyer, d.getId());
        assertEquals(DealStatus.RETURNED, d.getStatus());
        assertFalse(d.getCompletedDate().isBefore(d.getStartDate()), "never returned before it started");
        assertEquals(ListingStatus.LIVE, tent.getStatus());
    }

    @Test
    void aBuyerOpensTheirOwnReviewEvenWhenItIsHidden() {
        Deal d = bought(w.seller, "Lamp", Category.FURNITURE);
        Review r = w.svc.reviews().submit(w.buyer, d.getId(), 2, "Late to the meet-up");
        w.svc.reviews().setHidden(w.admin, r.getId(), true);
        assertEquals(r, w.svc.reviews().own(w.buyer, r.getId()));
        assertThrows(ServiceException.class, () -> w.svc.reviews().own(w.buyer2, r.getId()), "someone else's review");
    }

    @Test
    void theDetailPageKnowsWhetherTheBuyerAlreadyReported() {
        Listing l = w.liveListing(ListingType.SELL);
        assertFalse(w.svc.reports().hasReported(w.buyer, l.getId()));
        w.svc.reports().report(w.buyer, l.getId(), "Looks fake");
        assertTrue(w.svc.reports().hasReported(w.buyer, l.getId()));
        assertFalse(w.svc.reports().hasReported(w.buyer2, l.getId()), "per buyer");
        assertThrows(ServiceException.class, () -> w.svc.reports().report(w.buyer, l.getId(), "Again"));
    }

    @Test
    void aSellerProfileListsTheirMarketplaceListings() {
        Listing live = w.liveListing(w.seller, draft(ListingType.SELL, "Desk lamp", Category.FURNITURE));
        w.svc.listings().create(w.seller, draft(ListingType.SELL, "Pending chair", Category.FURNITURE));
        w.liveListing(w.seller2, draft(ListingType.SELL, "Other seller's item", Category.OTHERS));
        assertEquals(List.of(live), w.svc.listings().sellerListings(w.buyer, "sam"), "live listings only, this seller only");
        w.svc.users().setActive(w.admin, "sam", false);
        assertTrue(w.svc.listings().sellerListings(w.buyer, "sam").isEmpty(), "a deactivated seller's listings are hidden");
    }

    @Test
    void aMeetUpPointIsSuggestedFromTheBuyersResidence() {
        assertEquals(Optional.of(MeetupLocation.STUDENT_HALLS), MeetupLocation.nearestTo("Hall III"));
        assertEquals(Optional.of(MeetupLocation.NORTH_BUS_STATION), MeetupLocation.nearestTo(ResidenceHalls.OFF_CAMPUS));
        assertEquals(Optional.empty(), MeetupLocation.nearestTo(null));
    }

    @Test
    void buyerQueriesRefuseOtherRoles() {
        Listing l = w.liveListing(ListingType.SELL);
        for (Session s : List.of(w.seller, w.admin)) {
            assertThrows(AccessDeniedException.class, () -> w.svc.deals().history(s, HistoryQuery.all()));
            assertThrows(AccessDeniedException.class, () -> w.svc.reports().hasReported(s, l.getId()));
            assertThrows(AccessDeniedException.class, () -> w.svc.listings().sellerListings(s, "sam"));
        }
    }
}

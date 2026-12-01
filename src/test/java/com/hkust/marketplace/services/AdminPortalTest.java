package com.hkust.marketplace.services;

import com.hkust.marketplace.models.*;
import com.hkust.marketplace.security.AccessDeniedException;
import com.hkust.marketplace.security.Session;
import com.hkust.marketplace.services.DealService.DealQuery;
import com.hkust.marketplace.services.ListingService.AdminListingQuery;
import com.hkust.marketplace.services.ReviewService.RatingQuery;
import com.hkust.marketplace.services.UserService.UserQuery;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Admin Portal rules (Task 3) at the service layer: listing moderation and reports (3.7), user
 * management (3.3), the deals record (3.5) and rating moderation (3.8), and role-based access
 * control on every admin operation.
 */
class AdminPortalTest {
    final TestWorld w = new TestWorld();

    private static ListingDraft draft(ListingType type, String title) {
        return new ListingDraft(type, title, "Description of " + title, Category.ELECTRONICS, ItemCondition.LIKE_NEW,
                type == ListingType.SELL ? new BigDecimal("100") : null,
                type == ListingType.LEND ? Duration.ofDays(7) : null, MeetupLocation.ATRIUM, List.of());
    }

    /** A live Sell listing of {@code owner} with {@code buyer}'s accepted offer (deal in progress). */
    private Deal sale(Session owner, String title, Session buyer) {
        Listing l = w.liveListing(owner, draft(ListingType.SELL, title));
        Offer o = w.svc.requests().submitOffer(buyer, l.getId(), new BigDecimal("90"), null);
        return w.svc.requests().accept(owner, o.getId());
    }

    private Review ratedSale(Session owner, String title, Session buyer, int stars) {
        Deal d = sale(owner, title, buyer);
        w.svc.deals().complete(buyer, d.getId());
        return w.svc.reviews().submit(buyer, d.getId(), stars, stars + " stars for " + title);
    }

    // ---------------------------------------------------------------- role-based access control

    @Test
    void adminOperationsRefuseBuyerAndSellerSessions() {
        Listing l = w.liveListing(ListingType.SELL);
        for (Session s : List.of(w.buyer, w.seller)) {
            assertThrows(AccessDeniedException.class, () -> w.svc.listings().searchAll(s, AdminListingQuery.all()));
            assertThrows(AccessDeniedException.class, () -> w.svc.listings().adminOpenRequestCount(s, l.getId()));
            assertThrows(AccessDeniedException.class, () -> w.svc.listings().adminCreate(s, "sam", TestWorld.draft(ListingType.SELL)));
            assertThrows(AccessDeniedException.class, () -> w.svc.listings().adminUpdate(s, l.getId(), TestWorld.draft(ListingType.SELL)));
            assertThrows(AccessDeniedException.class, () -> w.svc.listings().remove(s, l.getId(), "No"));
            assertThrows(AccessDeniedException.class, () -> w.svc.requests().forListing(s, l.getId()));
            assertThrows(AccessDeniedException.class, () -> w.svc.reports().openReportCounts(s));
            assertThrows(AccessDeniedException.class, () -> w.svc.reports().history(s, l.getId()));
            assertThrows(AccessDeniedException.class, () -> w.svc.reports().dismiss(s, l.getId()));
            assertThrows(AccessDeniedException.class, () -> w.svc.users().searchUsers(s, UserQuery.all()));
            assertThrows(AccessDeniedException.class, () -> w.svc.users().activeSellers(s));
            assertThrows(AccessDeniedException.class, () -> w.svc.users().overview(s, "bea"));
            assertThrows(AccessDeniedException.class, () -> w.svc.users().adminEditUser(s, "bea", "X", null, null, null));
            assertThrows(AccessDeniedException.class, () -> w.svc.users().setActive(s, "ben", false));
            assertThrows(AccessDeniedException.class, () -> w.svc.users().deleteUser(s, "ben"));
            assertThrows(AccessDeniedException.class, () -> w.svc.deals().search(s, DealQuery.all()));
            assertThrows(AccessDeniedException.class, () -> w.svc.reviews().search(s, RatingQuery.all()));
            assertThrows(AccessDeniedException.class, () -> w.svc.reviews().sellerSummaries(s));
            assertThrows(AccessDeniedException.class, () -> w.svc.reviews().dismissFlag(s, "V1001"));
        }
    }

    // ---------------------------------------------------------------- Manage All Listings (3.7)

    @Test
    void listingSearchFiltersByKeywordStatusTypeAndOpenReports() {
        Listing lamp = w.liveListing(w.seller, draft(ListingType.SELL, "Desk lamp"));
        Listing calc = w.svc.listings().create(w.seller, draft(ListingType.LEND, "Graphing calculator"));
        Listing chair = w.liveListing(w.seller2, draft(ListingType.GIVEAWAY, "Office chair"));
        w.svc.reports().report(w.buyer, chair.getId(), "Looks broken");

        assertEquals(3, w.svc.listings().searchAll(w.admin, AdminListingQuery.all()).size());
        assertEquals(List.of(lamp), listings("LAMP", null, null, false), "keyword ignores case");
        assertEquals(List.of(calc), listings("description of graphing", null, null, false), "description matches");
        assertEquals(List.of(chair), listings("Sue Seller", null, null, false), "seller name matches");
        assertEquals(Set.of(lamp, calc), Set.copyOf(listings("sam", null, null, false)), "seller username matches");
        assertEquals(List.of(calc), listings(null, ListingStatus.PENDING_REVIEW, null, false));
        assertEquals(List.of(chair), listings(null, null, ListingType.GIVEAWAY, false));
        assertEquals(List.of(chair), listings(null, null, null, true), "reported only");
        assertEquals(1L, w.svc.reports().openReportCounts(w.admin).get(chair.getId()));
        assertTrue(listings("lamp", ListingStatus.REJECTED, null, false).isEmpty(), "all criteria must hold");
    }

    private List<Listing> listings(String keyword, ListingStatus status, ListingType type, boolean reportedOnly) {
        return w.svc.listings().searchAll(w.admin, new AdminListingQuery(keyword, status, type, reportedOnly));
    }

    @Test
    void adminAddsListingsOnlyForActiveSellersAndTheyGoLiveAtOnce() {
        assertEquals(List.of("sam", "sue"), w.svc.users().activeSellers(w.admin).stream().map(User::getUsername).toList());
        Listing l = w.svc.listings().adminCreate(w.admin, "sue", draft(ListingType.SELL, "Monitor"));
        assertEquals(ListingStatus.LIVE, l.getStatus());
        assertNotNull(l.getPostedAt());
        assertEquals("sue", l.getSellerUsername());
        assertTrue(w.svc.listings().browse(w.buyer, ListingService.BrowseQuery.all()).contains(l), "live without review");
        assertEquals(1, w.notificationsFor(w.seller2, "added by admin"));

        assertThrows(ServiceException.class, () -> w.svc.listings().adminCreate(w.admin, "bea", draft(ListingType.SELL, "X")),
                "not a seller");
        w.svc.users().setActive(w.admin, "sam", false);
        assertThrows(ServiceException.class, () -> w.svc.listings().adminCreate(w.admin, "sam", draft(ListingType.SELL, "X")),
                "deactivated seller");
        assertEquals(List.of("sue"), w.svc.users().activeSellers(w.admin).stream().map(User::getUsername).toList());
        assertThrows(ValidationException.class, () -> w.svc.listings().adminCreate(w.admin, "sue", new ListingDraft(
                ListingType.SELL, " ", "d", Category.OTHERS, ItemCondition.NEW, null, null, MeetupLocation.ATRIUM, List.of())),
                "same validation as the seller's form");
    }

    @Test
    void adminEditKeepsTheStatusAndNotifiesTheSeller() {
        Listing l = w.liveListing(w.seller, draft(ListingType.SELL, "Desk lamp"));
        Offer o = w.svc.requests().submitOffer(w.buyer, l.getId(), new BigDecimal("80"), null);
        w.svc.listings().adminUpdate(w.admin, l.getId(), draft(ListingType.SELL, "Desk lamp (white)"));
        assertEquals(ListingStatus.LIVE, l.getStatus(), "admin edits need no review");
        assertEquals("Desk lamp (white)", l.getTitle());
        assertEquals(RequestStatus.PENDING, o.getStatus(), "same type: open requests stay open");
        assertEquals(1, w.notificationsFor(w.seller, "modified by admin"));

        w.svc.listings().adminUpdate(w.admin, l.getId(), draft(ListingType.GIVEAWAY, "Desk lamp (free)"));
        assertEquals(RequestStatus.CANCELLED, o.getStatus(), "a type change cancels open requests");
        assertEquals(1, w.notificationsFor(w.buyer, "cancelled"));

        Deal d = sale(w.seller, "Keyboard", w.buyer2);
        assertThrows(ServiceException.class, () -> w.svc.listings().adminUpdate(w.admin, d.getListingId(),
                draft(ListingType.LEND, "Keyboard")), "the type is fixed once a deal exists");
        w.svc.listings().adminUpdate(w.admin, d.getListingId(), draft(ListingType.SELL, "Mechanical keyboard"));
        assertEquals(ListingStatus.RESERVED, w.svc.listings().get(w.admin, d.getListingId()).getStatus());
    }

    @Test
    void removingAListingCancelsItsRequestsAndNotifiesOnlyThoseBuyers() {
        Listing l = w.liveListing(w.seller, draft(ListingType.SELL, "Designer watch"));
        w.svc.requests().submitOffer(w.buyer, l.getId(), new BigDecimal("80"), null);
        w.svc.reports().report(w.buyer2, l.getId(), "Counterfeit");
        assertEquals(1, w.svc.listings().adminOpenRequestCount(w.admin, l.getId()));
        assertThrows(ValidationException.class, () -> w.svc.listings().remove(w.admin, l.getId(), "  "), "reason required");

        w.svc.listings().remove(w.admin, l.getId(), "Counterfeit goods");
        assertEquals(ListingStatus.REMOVED, l.getStatus());
        assertEquals("Counterfeit goods", l.getRemovalReason());
        assertEquals(0, w.svc.listings().adminOpenRequestCount(w.admin, l.getId()));
        assertEquals(1, w.notificationsFor(w.buyer, "cancelled"));
        assertEquals(0, w.notificationsFor(w.buyer2, "cancelled"), "the reporter had no request on it");
        assertEquals(1, w.notificationsFor(w.seller, "Listing removed"));
        assertEquals(ReportStatus.RESOLVED, w.svc.reports().history(w.admin, l.getId()).get(0).getStatus());
        assertFalse(w.svc.listings().browse(w.buyer, ListingService.BrowseQuery.all()).contains(l));
        assertThrows(ServiceException.class, () -> w.svc.listings().remove(w.admin, l.getId(), "Again"));
    }

    @Test
    void removalCancelsAReservedDealButALentListingMustBeReturnedFirst() {
        Deal reserved = sale(w.seller, "Bike", w.buyer);
        w.svc.listings().remove(w.admin, reserved.getListingId(), "Stolen bike");
        assertEquals(DealStatus.CANCELLED, reserved.getStatus());
        assertEquals(1, w.notificationsFor(w.buyer, "Listing removed"));

        Listing tent = w.liveListing(w.seller, draft(ListingType.LEND, "Tent"));
        BorrowRequest r = w.svc.requests().submitBorrow(w.buyer2, tent.getId(), w.now(), w.now().plusDays(1), null);
        w.svc.requests().accept(w.seller, r.getId());
        ServiceException e = assertThrows(ServiceException.class, () -> w.svc.listings().remove(w.admin, tent.getId(), "Unsafe"));
        assertTrue(e.getMessage().contains("returned"), e.getMessage());
        assertEquals(ListingStatus.LENT, tent.getStatus());
    }

    @Test
    void dismissingReportsKeepsTheListing() {
        Listing l = w.liveListing(ListingType.SELL);
        assertThrows(ServiceException.class, () -> w.svc.reports().dismiss(w.admin, l.getId()), "no open reports");
        w.svc.reports().report(w.buyer, l.getId(), "Spam");
        w.svc.reports().report(w.buyer2, l.getId(), "Duplicate listing");
        assertEquals(2, w.notificationsFor(w.admin, "reported"));

        assertEquals(2, w.svc.reports().dismiss(w.admin, l.getId()));
        assertEquals(ListingStatus.LIVE, l.getStatus());
        assertTrue(w.svc.reports().openReports(w.admin, l.getId()).isEmpty());
        assertTrue(w.svc.reports().history(w.admin, l.getId()).stream().allMatch(r -> r.getStatus() == ReportStatus.DISMISSED));
        assertTrue(w.svc.reports().openReportCounts(w.admin).isEmpty());
    }

    @Test
    void theAdminSeesEveryRequestOnAListing() {
        Listing l = w.liveListing(ListingType.SELL);
        Offer a = w.svc.requests().submitOffer(w.buyer, l.getId(), new BigDecimal("80"), null);
        w.clock.advance(Duration.ofMinutes(1));
        Offer b = w.svc.requests().submitOffer(w.buyer2, l.getId(), new BigDecimal("85"), null);
        w.svc.requests().decline(w.seller, a.getId());
        assertEquals(List.of(b, a), w.svc.requests().forListing(w.admin, l.getId()), "newest first, closed ones included");
        assertEquals(1, w.svc.listings().adminOpenRequestCount(w.admin, l.getId()));
    }

    // ---------------------------------------------------------------- Manage All Users (3.3)

    @Test
    void userSearchFiltersByKeywordRoleAndStatus() {
        assertEquals(Set.of("sam", "sue", "bea", "ben"), usernames(UserQuery.all()), "the admin is never listed");
        assertEquals(Set.of("sam"), usernames(new UserQuery("SAM", null, null)));
        assertEquals(Set.of("sam", "sue"), usernames(new UserQuery("seller", null, null)), "full name matches");
        assertEquals(Set.of("bea", "ben"), usernames(new UserQuery(null, UserRole.BUYER, null)));
        w.svc.users().setActive(w.admin, "ben", false);
        assertEquals(Set.of("ben"), usernames(new UserQuery(null, null, AccountStatus.DEACTIVATED)));
        assertEquals(Set.of("bea"), usernames(new UserQuery("b", UserRole.BUYER, AccountStatus.ACTIVE)));
        w.svc.users().deleteUser(w.admin, "sue");
        assertFalse(usernames(UserQuery.all()).contains("sue"), "deleted accounts are not listed");
    }

    private Set<String> usernames(UserQuery q) {
        return Set.copyOf(w.svc.users().searchUsers(w.admin, q).stream().map(User::getUsername).toList());
    }

    @Test
    void adminEditValidatesTheDetailsAndNotifiesTheUser() {
        assertThrows(ValidationException.class, () -> w.svc.users().adminEditUser(w.admin, "bea", " ", null, null, null));
        assertThrows(ValidationException.class, () -> w.svc.users().adminEditUser(w.admin, "bea", "Bea", "Hall 99", null, null));
        assertThrows(ServiceException.class, () -> w.svc.users().adminEditUser(w.admin, "admin@ust.hk", "Me", null, null, null),
                "admin accounts are not managed here");
        w.svc.users().adminEditUser(w.admin, "bea", "Beatrice Buyer", "Hall III", null, null);
        Buyer bea = (Buyer) w.svc.users().find(w.admin, "bea").orElseThrow();
        assertEquals("Beatrice Buyer", bea.getFullName());
        assertEquals("Hall III", bea.getResidenceHall());
        assertEquals(1, w.notificationsFor(w.buyer, "Account details changed"));

        w.svc.users().adminEditUser(w.admin, "sam", "Samuel Seller", null, "Textbooks only", List.of(MeetupLocation.LIBRARY));
        Seller sam = (Seller) w.svc.users().find(w.admin, "sam").orElseThrow();
        assertEquals("Samuel Seller", sam.getFullName());
        assertEquals("Textbooks only", sam.getBio());
        assertEquals(List.of(MeetupLocation.LIBRARY), sam.getPreferredMeetupLocations());
    }

    @Test
    void overviewShowsWhatDeletionAffectsAndADealInProgressBlocksIt() {
        Listing lamp = w.liveListing(w.seller, draft(ListingType.SELL, "Desk lamp"));
        w.svc.listings().create(w.seller, draft(ListingType.GIVEAWAY, "Old mug")); // pending review
        Offer offer = w.svc.requests().submitOffer(w.buyer, lamp.getId(), new BigDecimal("80"), null);
        UserService.UserOverview o = w.svc.users().overview(w.admin, "sam");
        assertEquals(2, o.listings().size());
        assertEquals(2, o.listingsToRemove());
        assertEquals(1, o.openRequests());
        assertFalse(o.dealInProgress());
        assertEquals(1, w.svc.users().overview(w.admin, "bea").openRequests(), "counted for the buyer too");

        Deal d = w.svc.requests().accept(w.seller, offer.getId());
        assertTrue(w.svc.users().overview(w.admin, "sam").dealInProgress());
        ServiceException e = assertThrows(ServiceException.class, () -> w.svc.users().deleteUser(w.admin, "bea"));
        assertTrue(e.getMessage().contains("Deactivate"), e.getMessage());
        assertFalse(w.svc.users().find(w.admin, "bea").orElseThrow().isDeleted());
        w.svc.deals().complete(w.buyer, d.getId());
        assertFalse(w.svc.users().overview(w.admin, "bea").dealInProgress());
    }

    @Test
    void deletingAUserIsASoftDeleteThatKeepsTheirHistory() {
        Review review = ratedSale(w.seller, "Desk lamp", w.buyer, 4);
        Listing chair = w.liveListing(w.seller, draft(ListingType.SELL, "Chair"));
        w.svc.requests().submitOffer(w.buyer2, chair.getId(), new BigDecimal("50"), null);

        w.svc.users().deleteUser(w.admin, "sam");
        User sam = w.svc.users().find(w.admin, "sam").orElseThrow();
        assertTrue(sam.isDeleted());
        assertNull(sam.getPasswordHash(), "the password is erased");
        assertEquals(User.DELETED_NAME, w.svc.users().displayName("sam"));
        assertEquals(ListingStatus.REMOVED, chair.getStatus(), "the seller's listings leave the marketplace");
        assertEquals(1, w.notificationsFor(w.buyer2, "cancelled"), "open requests to the user are cancelled");
        assertThrows(ServiceException.class, () -> w.svc.auth().login("sam", TestWorld.PW, UserRole.SELLER));
        ValidationException taken = assertThrows(ValidationException.class, () -> w.svc.auth().register(
                new AuthService.Registration(UserRole.SELLER, "sam", "New Sam", TestWorld.PW, TestWorld.PW, null, null, List.of())));
        assertTrue(taken.getMessage().contains("already taken"), "the username stays reserved");
        assertTrue(w.svc.reviews().all(w.admin).contains(review), "reviews are kept");
        assertEquals(1, w.svc.deals().search(w.admin, new DealQuery(null, null, DealStatus.COMPLETED, null,
                User.DELETED_NAME, null, null)).size(), "completed deals are kept, shown as from \"Deleted user\"");
        assertThrows(ServiceException.class, () -> w.svc.users().deleteUser(w.admin, "sam"), "already deleted");
    }

    // ---------------------------------------------------------------- All Deals Record (3.5)

    @Test
    void dealSearchFiltersByEveryCriterionAndRejectsAnInvalidDateRange() {
        Deal bought = sale(w.seller, "Desk lamp", w.buyer);
        w.svc.deals().complete(w.buyer, bought.getId());
        w.clock.advance(Duration.ofDays(2));
        Listing tent = w.liveListing(w.seller2, draft(ListingType.LEND, "Camping tent"));
        BorrowRequest br = w.svc.requests().submitBorrow(w.buyer2, tent.getId(), w.now(), w.now().plusDays(1), null);
        Deal borrowed = w.svc.requests().accept(w.seller2, br.getId());
        w.clock.advance(Duration.ofMinutes(1));
        Listing mug = w.liveListing(w.seller2, draft(ListingType.GIVEAWAY, "Mug"));
        Deal given = w.svc.requests().accept(w.seller2, w.svc.requests().submitClaim(w.buyer, mug.getId()).getId());

        assertEquals(List.of(given, borrowed, bought), deals(DealQuery.all()), "newest first");
        assertEquals(List.of(borrowed), deals(new DealQuery(null, DealType.BORROW, null, null, null, null, null)));
        assertEquals(List.of(bought), deals(new DealQuery(null, null, DealStatus.COMPLETED, null, null, null, null)));
        assertEquals(List.of(given, bought), deals(new DealQuery(null, null, null, "bea", null, null, null)));
        assertEquals(List.of(given, borrowed), deals(new DealQuery(null, null, null, null, "Sue Seller", null, null)));
        assertEquals(List.of(borrowed), deals(new DealQuery("TENT", null, null, null, null, null, null)));
        LocalDate first = bought.getStartDate().toLocalDate();
        LocalDate later = borrowed.getStartDate().toLocalDate();
        assertEquals(List.of(bought), deals(new DealQuery(null, null, null, null, null, first, first)), "both ends included");
        assertEquals(List.of(given, borrowed), deals(new DealQuery(null, null, null, null, null, later, null)));
        assertTrue(deals(new DealQuery("lamp", DealType.GIVEAWAY, null, null, null, null, null)).isEmpty(),
                "all criteria must hold");
        ValidationException e = assertThrows(ValidationException.class,
                () -> deals(new DealQuery(null, null, null, null, null, later, first)));
        assertTrue(e.getMessage().contains("date range is invalid"), e.getMessage());
    }

    private List<Deal> deals(DealQuery q) {
        return w.svc.deals().search(w.admin, q);
    }

    // ---------------------------------------------------------------- Seller Ratings Overview (3.8)

    @Test
    void ratingSearchOverviewAndModeration() {
        Review five = ratedSale(w.seller, "Desk lamp", w.buyer, 5);
        Review one = ratedSale(w.seller, "Chair", w.buyer2, 1);
        w.svc.reviews().flag(w.seller, one.getId(), "Abusive");

        assertEquals(List.of(one), ratings(new RatingQuery(null, null, null, null, true)), "flagged only");
        assertEquals(List.of(five), ratings(new RatingQuery(null, 5, null, null, false)), "score");
        assertEquals(List.of(one), ratings(new RatingQuery("Ben", null, null, null, false)), "buyer name");
        assertEquals(2, ratings(new RatingQuery("sam", null, null, null, false)).size(), "seller username");
        LocalDate today = w.now().toLocalDate();
        assertEquals(2, ratings(new RatingQuery(null, null, today, today, false)).size());
        assertThrows(ValidationException.class, () -> ratings(new RatingQuery(null, 6, null, null, false)));
        assertThrows(ValidationException.class, () -> ratings(new RatingQuery(null, null, today, today.minusDays(1), false)));

        ReviewService.SellerRatingSummary sam = w.svc.reviews().sellerSummaries(w.admin).get(0);
        assertEquals("sam", sam.sellerUsername());
        assertEquals(3.0, sam.average().orElseThrow());
        assertEquals(2, sam.visible());
        assertEquals(1, sam.flagged());

        w.svc.reviews().setHidden(w.admin, one.getId(), true);
        assertEquals(5.0, w.svc.reviews().averageRating("sam").orElseThrow(), "hidden ratings do not count");
        assertFalse(one.isFlagged(), "hiding resolves the flag");
        assertFalse(w.svc.reviews().visibleForSeller("sam").contains(one), "hidden from other users");
        assertEquals(1, w.svc.reviews().sellerSummaries(w.admin).get(0).hidden());
        assertEquals(1, w.notificationsFor(w.buyer2, "moderated"));
        assertThrows(ServiceException.class, () -> w.svc.reviews().setHidden(w.admin, one.getId(), true), "already hidden");
        w.svc.reviews().setHidden(w.admin, one.getId(), false);
        assertEquals(3.0, w.svc.reviews().averageRating("sam").orElseThrow(), "unhidden ratings count again");

        assertThrows(ServiceException.class, () -> w.svc.reviews().dismissFlag(w.admin, five.getId()), "not flagged");
        w.svc.reviews().flag(w.seller, five.getId(), "Looks fake");
        w.svc.reviews().dismissFlag(w.admin, five.getId());
        assertFalse(five.isFlagged());
        assertFalse(five.isHidden(), "kept visible");
        assertEquals(1, w.notificationsFor(w.seller, "Flag reviewed"));
    }

    private List<Review> ratings(RatingQuery q) {
        return w.svc.reviews().search(w.admin, q);
    }
}

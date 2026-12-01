package com.hkust.marketplace.services;

import com.hkust.marketplace.models.*;
import com.hkust.marketplace.security.AccessDeniedException;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ListingRulesTest {
    final TestWorld w = new TestWorld();

    private static ListingDraft with(ListingType type, BigDecimal price, Duration lend, List<Path> photos) {
        return new ListingDraft(type, "Item", "Desc", Category.OTHERS, ItemCondition.NEW, price, lend,
                MeetupLocation.ATRIUM, photos);
    }

    @Test
    void requiredFieldsDependOnType() {
        assertTrue(ListingService.validate(with(ListingType.SELL, null, null, List.of())).contains("Price is required."));
        assertTrue(ListingService.validate(with(ListingType.SELL, new BigDecimal("-1"), null, List.of()))
                .contains("Price must be a positive amount."));
        assertTrue(ListingService.validate(with(ListingType.SELL, new BigDecimal("1.234"), null, List.of())).size() == 1);
        assertTrue(ListingService.validate(with(ListingType.LEND, null, null, List.of())).contains("Lending duration is required."));
        assertEquals(1, ListingService.validate(with(ListingType.LEND, null, Duration.ofSeconds(3), List.of())).size());
        assertTrue(ListingService.validate(with(ListingType.LEND, null, Duration.ofSeconds(5), List.of())).isEmpty());
        assertTrue(ListingService.validate(with(ListingType.GIVEAWAY, null, null, List.of())).isEmpty());
        ListingDraft blank = new ListingDraft(null, " ", "", null, null, null, null, null, List.of());
        assertEquals(6, ListingService.validate(blank).size());
    }

    @Test
    void photosAreLimitedToSixImages() throws Exception {
        Path dir = Files.createTempDirectory("src");
        List<Path> seven = new ArrayList<>();
        for (int i = 0; i < 7; i++) seven.add(Files.writeString(dir.resolve("p" + i + ".png"), "x"));
        assertTrue(ListingService.validate(with(ListingType.GIVEAWAY, null, null, seven)).get(0).contains("At most 6"));
        Path txt = Files.writeString(dir.resolve("notes.txt"), "x");
        assertFalse(ListingService.validate(with(ListingType.GIVEAWAY, null, null, List.of(txt))).isEmpty());

        Listing l = w.svc.listings().create(w.seller, with(ListingType.GIVEAWAY, null, null, seven.subList(0, 2)));
        assertEquals(2, l.getPhotos().size());
        assertTrue(Files.exists(Path.of(l.getThumbnail().orElseThrow().getImageFile())));
        assertFalse(l.getThumbnail().get().getImageFile().startsWith(dir.toString()), "copied into the data folder");
    }

    @Test
    void newListingIsPendingAndAdminIsNotified() {
        Listing l = w.svc.listings().create(w.seller, TestWorld.draft(ListingType.SELL));
        assertEquals(ListingStatus.PENDING_REVIEW, l.getStatus());
        assertEquals(1, w.notificationsFor(w.admin, "awaiting review"));
        assertTrue(w.svc.listings().browse(w.buyer, ListingService.BrowseQuery.all()).isEmpty(), "not live yet");
        w.svc.listings().approve(w.admin, l.getId());
        assertEquals(1, w.svc.listings().browse(w.buyer, ListingService.BrowseQuery.all()).size());
        assertEquals(1, w.notificationsFor(w.seller, "approved"));
    }

    @Test
    void rejectionNeedsAReasonThatReachesTheSeller() {
        Listing l = w.svc.listings().create(w.seller, TestWorld.draft(ListingType.SELL));
        assertThrows(ValidationException.class, () -> w.svc.listings().reject(w.admin, l.getId(), " "));
        w.svc.listings().reject(w.admin, l.getId(), "Blurry photos");
        assertEquals("Blurry photos", w.svc.listings().get(w.seller, l.getId()).getRejectionReason());
        assertTrue(w.svc.notifications().list(w.seller).get(0).getMessage().contains("Blurry photos"));
        assertThrows(ServiceException.class, () -> w.svc.listings().approve(w.admin, l.getId()), "no longer pending");
    }

    @Test
    void editingALiveListingCancelsOpenRequestsAndNeedsReviewAgain() {
        Listing l = w.liveListing(ListingType.SELL);
        w.svc.requests().submitOffer(w.buyer, l.getId(), new BigDecimal("90"), null);
        assertEquals(1, w.svc.listings().openRequestCount(w.seller, l.getId()));
        w.svc.listings().update(w.seller, l.getId(), TestWorld.draft(ListingType.SELL));
        assertEquals(ListingStatus.PENDING_REVIEW, l.getStatus());
        assertEquals(RequestStatus.CANCELLED, w.svc.requests().forBuyer(w.buyer).get(0).getStatus());
        assertEquals(1, w.notificationsFor(w.buyer, "cancelled"));
    }

    @Test
    void lockedListingCannotBeEditedOrDeleted() {
        Listing l = w.liveListing(ListingType.SELL);
        Offer o = w.svc.requests().submitOffer(w.buyer, l.getId(), new BigDecimal("90"), null);
        w.svc.requests().accept(w.seller, o.getId());
        assertEquals(ListingStatus.RESERVED, l.getStatus());
        assertThrows(ServiceException.class, () -> w.svc.listings().delete(w.seller, l.getId()));
        assertThrows(ServiceException.class, () -> w.svc.listings().update(w.seller, l.getId(), TestWorld.draft(ListingType.SELL)));
    }

    @Test
    void deleteIsSoftAndKeepsChatHistory() {
        Listing l = w.liveListing(ListingType.SELL);
        var thread = w.svc.chat().openThread(w.buyer, l.getId());
        w.svc.chat().send(w.buyer, thread.getId(), "Is it available?");
        w.svc.listings().delete(w.seller, l.getId());
        assertTrue(w.svc.listings().myListings(w.seller).isEmpty());
        assertEquals(ListingStatus.DELETED, w.store.read(() -> w.store.listings().get(l.getId()).getStatus()));
        assertEquals(1, w.svc.chat().messages(w.seller, thread.getId()).size(), "history retained");
        assertTrue(w.svc.chat().closedReason(w.seller, thread.getId()).isPresent());
        assertThrows(ServiceException.class, () -> w.svc.chat().send(w.seller, thread.getId(), "hello"));
    }

    @Test
    void browseFiltersSortsAndHidesDeactivatedSellers() {
        Listing cheap = w.liveListing(w.seller, new ListingDraft(ListingType.SELL, "Cheap pen", "pen", Category.STATIONERY,
                ItemCondition.NEW, new BigDecimal("5"), null, MeetupLocation.ATRIUM, List.of()));
        Listing dear = w.liveListing(w.seller2, new ListingDraft(ListingType.SELL, "Laptop", "fast", Category.ELECTRONICS,
                ItemCondition.LIKE_NEW, new BigDecimal("5000"), null, MeetupLocation.ATRIUM, List.of()));
        Listing free = w.liveListing(ListingType.GIVEAWAY);
        var low = w.svc.listings().browse(w.buyer, new ListingService.BrowseQuery(null, null, null, null, null, null,
                ListingService.Sort.PRICE_LOW_HIGH));
        assertEquals(List.of(cheap.getId(), dear.getId(), free.getId()), low.stream().map(Listing::getId).toList());
        assertEquals(1, w.svc.listings().browse(w.buyer, new ListingService.BrowseQuery("LAP", null, null, null, null, null, null)).size());
        assertEquals(1, w.svc.listings().browse(w.buyer, new ListingService.BrowseQuery(null, null, null,
                new BigDecimal("1"), new BigDecimal("10"), null, null)).size());
        assertThrows(ValidationException.class, () -> w.svc.listings().browse(w.buyer, new ListingService.BrowseQuery(
                null, null, null, new BigDecimal("10"), new BigDecimal("1"), null, null)));
        w.svc.users().setActive(w.admin, "sue", false);
        assertEquals(2, w.svc.listings().browse(w.buyer, ListingService.BrowseQuery.all()).size());
    }

    @Test
    void viewsAreCounted() {
        Listing l = w.liveListing(ListingType.SELL);
        w.svc.listings().recordView(w.buyer, l.getId());
        w.svc.listings().recordView(w.buyer2, l.getId());
        w.svc.listings().recordView(w.buyer, l.getId()); // each opening of the page counts
        assertEquals(3, w.svc.stats().forSeller(w.seller).views());
        assertEquals(3, w.svc.listings().get(w.admin, l.getId()).getViewCount());
    }

    @Test
    void onlyBuyersOpeningAListingTheyMaySeeCountAsViews() {
        Listing pending = w.svc.listings().create(w.seller, TestWorld.draft(ListingType.SELL));
        w.svc.listings().recordView(w.buyer, pending.getId()); // not on the marketplace yet
        w.svc.listings().recordView(w.buyer, "L9999");         // no such listing
        assertEquals(0, w.svc.stats().forSeller(w.seller).views());
        assertThrows(AccessDeniedException.class, () -> w.svc.listings().recordView(w.seller, pending.getId()));
        assertThrows(AccessDeniedException.class, () -> w.svc.listings().recordView(w.admin, pending.getId()));

        w.svc.listings().approve(w.admin, pending.getId());
        w.svc.listings().recordView(w.buyer, pending.getId());
        assertEquals(1, w.svc.stats().forSeller(w.seller).views(), "counted once it is live");
    }
}

package com.hkust.marketplace.services;

import com.hkust.marketplace.models.*;
import com.hkust.marketplace.security.Session;
import com.hkust.marketplace.store.DataStore;
import com.hkust.marketplace.store.SeedData;
import com.hkust.marketplace.utils.AppConfig;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * "Clear all data" on the welcome screen, so the app can be tested from scratch: only the admin
 * account is left, with its seeded password; the stored photos are deleted; the login screens stop
 * showing the demo credentials; and every portal's screens work on the empty marketplace, through
 * a first registration, listing, review, deal and rating, all kept in the database.
 */
class ClearAllDataTest {
    private static final String PW = "Password1!";

    @TempDir
    Path dir;

    private final List<DataStore> opened = new ArrayList<>();

    /** The app as it starts on this data folder (a new database gets the demo data and its photos). */
    private Services start() {
        DataStore store = DataStore.open(dir.resolve(AppConfig.DATABASE_FILE), Clock.systemDefaultZone());
        opened.add(store);
        return new Services(store, dir.resolve("photos"));
    }

    @AfterEach
    void closeTheStores() {
        opened.forEach(DataStore::close);
    }

    private long storedPhotos() throws IOException {
        try (Stream<Path> files = Files.walk(dir.resolve("photos"))) {
            return files.filter(Files::isRegularFile).count();
        }
    }

    @Test
    void clearingLeavesOnlyTheAdminAndDeletesThePhotos() throws IOException {
        Services app = start();
        assertTrue(app.hasDemoAccount(UserRole.BUYER), "the buyer login screen shows alice");
        assertTrue(app.hasDemoAccount(UserRole.SELLER), "the seller login screen shows charlie");
        assertTrue(storedPhotos() > 0, "the demo photos were copied");

        app.clearAllData();

        assertFalse(app.hasDemoAccount(UserRole.BUYER), "no demo credentials on the buyer login screen");
        assertFalse(app.hasDemoAccount(UserRole.SELLER), "nor on the seller's");
        assertTrue(app.hasDemoAccount(UserRole.ADMIN));
        assertEquals("Username or password is incorrect.", assertThrows(ServiceException.class,
                () -> app.auth().login(SeedData.DEMO_BUYER, SeedData.DEMO_PASSWORD, UserRole.BUYER)).getMessage());
        Session admin = app.auth().login(SeedData.ADMIN_USERNAME, SeedData.ADMIN_PASSWORD, UserRole.ADMIN);
        assertTrue(app.users().listUsers(admin).isEmpty(), "no buyers or sellers");
        assertTrue(app.users().find(admin, "charlie").isEmpty(), "not even as deleted accounts");
        assertEquals(0, storedPhotos(), "the stored photos are deleted");
        assertTrue(Files.isDirectory(dir.resolve("photos")), "the photos folder itself stays");

        app.resetDemoData(); // and the demo data can be brought back
        assertTrue(app.hasDemoAccount(UserRole.BUYER));
        assertTrue(storedPhotos() > 0, "with its photos");
    }

    @Test
    void theEmptyMarketplaceWorksFromScratchAndIsSaved() throws IOException {
        Services app = start();
        app.clearAllData();
        Session admin = app.auth().login(SeedData.ADMIN_USERNAME, SeedData.ADMIN_PASSWORD, UserRole.ADMIN);

        // The Admin's screens with nothing in them.
        assertTrue(app.listings().pendingReview(admin).isEmpty());
        assertTrue(app.listings().searchAll(admin, ListingService.AdminListingQuery.all()).isEmpty());
        assertTrue(app.reports().openReportCounts(admin).isEmpty());
        assertTrue(app.users().activeSellers(admin).isEmpty());
        assertTrue(app.deals().search(admin, DealService.DealQuery.all()).isEmpty());
        assertTrue(app.reviews().search(admin, ReviewService.RatingQuery.all()).isEmpty());
        assertTrue(app.reviews().sellerSummaries(admin).isEmpty());
        assertTrue(app.notifications().list(admin).isEmpty());

        // A seller and a buyer register, and see empty screens.
        app.auth().register(new AuthService.Registration(UserRole.SELLER, "sam", "Sam Seller", PW, PW, null,
                "Selling my textbooks.", List.of(MeetupLocation.LIBRARY)));
        app.auth().register(new AuthService.Registration(UserRole.BUYER, "bea", "Bea Buyer", PW, PW, "Hall III",
                null, List.of()));
        Session seller = app.auth().login("sam", PW, UserRole.SELLER);
        Session buyer = app.auth().login("bea", PW, UserRole.BUYER);
        assertTrue(app.listings().myListings(seller).isEmpty());
        assertTrue(app.requests().forSeller(seller, false).isEmpty());
        assertTrue(app.chat().threads(seller).isEmpty());
        StatsService.SellerStats none = app.stats().forSeller(seller);
        assertFalse(none.hasActivity());
        assertTrue(none.averageRating().isEmpty());
        assertTrue(app.reviews().visibleForSeller("sam").isEmpty());
        assertTrue(app.listings().browse(buyer, ListingService.BrowseQuery.all()).isEmpty());
        assertTrue(app.requests().forBuyer(buyer).isEmpty());
        assertTrue(app.deals().forBuyer(buyer).isEmpty());
        assertTrue(app.deals().history(buyer, DealService.HistoryQuery.all()).isEmpty());
        assertTrue(app.chat().threads(buyer).isEmpty());
        assertTrue(app.notifications().list(buyer).isEmpty());

        // The first listing, with a photo, is reviewed, sold and rated.
        Path photo = dir.resolve("upload").resolve("lamp.png");
        Files.createDirectories(photo.getParent());
        try (InputStream in = getClass().getResourceAsStream("/images/seed/lamp.png")) {
            Files.copy(in, photo);
        }
        Listing lamp = app.listings().create(seller, new ListingDraft(ListingType.SELL, "Desk lamp", "LED desk lamp",
                Category.FURNITURE, ItemCondition.USED, new BigDecimal("80"), null, MeetupLocation.LIBRARY,
                List.of(photo)));
        assertEquals("L1001", lamp.getId(), "keys start again from the first");
        assertEquals(1, storedPhotos(), "its photo is stored");
        assertEquals(List.of(lamp.getId()), app.listings().pendingReview(admin).stream().map(Listing::getId).toList());
        app.listings().approve(admin, lamp.getId());
        assertEquals(List.of(lamp.getId()),
                app.listings().browse(buyer, ListingService.BrowseQuery.all()).stream().map(Listing::getId).toList());
        Offer offer = app.requests().submitOffer(buyer, lamp.getId(), new BigDecimal("70"), "Would you take HK$70?");
        Deal deal = app.requests().accept(seller, offer.getId());
        app.deals().complete(buyer, deal.getId());
        app.reviews().submit(buyer, deal.getId(), 5, "Bright lamp, easy meet-up.");
        assertEquals(5.0, app.reviews().averageRating("sam").orElseThrow());
        assertTrue(app.stats().forSeller(seller).hasActivity());
        assertEquals(1, app.deals().search(admin, DealService.DealQuery.all()).size());
        assertFalse(app.notifications().list(seller).isEmpty(), "the seller was told about the offer and the rating");

        // All of it is in the database: the next start of the app has it.
        Services restarted = start();
        Session again = restarted.auth().login("bea", PW, UserRole.BUYER);
        assertEquals(1, restarted.deals().history(again, DealService.HistoryQuery.all()).size());
        assertEquals(ListingStatus.SOLD, restarted.listings().get(again, lamp.getId()).getStatus());
        assertFalse(restarted.hasDemoAccount(UserRole.BUYER), "the demo data did not come back");
    }
}

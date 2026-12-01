package com.hkust.marketplace.services;

import com.hkust.marketplace.models.*;
import com.hkust.marketplace.security.Session;
import com.hkust.marketplace.store.DataStore;
import com.hkust.marketplace.store.SeedData;
import com.hkust.marketplace.utils.AppConfig;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.time.Clock;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Known issue 1 of the shared core: a change that cannot be saved, or that fails part-way, must
 * be reported with a message and leave nothing behind (all-or-nothing writes).
 */
class SaveSafetyTest {

    private static AuthService.Registration buyer(String username) {
        return new AuthService.Registration(UserRole.BUYER, username, "New Buyer", TestWorld.PW, TestWorld.PW,
                null, null, List.of());
    }

    /** Runs SQL on the database file directly, as another program could. */
    private static void sql(Path file, String statement) throws Exception {
        try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + file); Statement s = c.createStatement()) {
            s.executeUpdate(statement);
        }
    }

    @Test
    void aChangeTheDatabaseRefusesIsReportedAndUndone() throws Exception {
        Path dir = Files.createTempDirectory("store");
        Path file = dir.resolve(AppConfig.DATABASE_FILE);
        Services svc = new Services(DataStore.open(file, Clock.systemDefaultZone()), dir.resolve("photos"));
        Session admin = svc.auth().login(SeedData.ADMIN_USERNAME, SeedData.ADMIN_PASSWORD, UserRole.ADMIN);

        // Another program makes the database refuse new accounts, as a full disk would refuse any save.
        sql(file, "CREATE TRIGGER refuse BEFORE INSERT ON users BEGIN SELECT RAISE(ABORT, 'no room'); END");
        byte[] saved = Files.readAllBytes(file);
        ServiceException e = assertThrows(ServiceException.class, () -> svc.auth().register(buyer("newbie")));
        assertTrue(e.getMessage().contains("could not be saved"), e.getMessage());
        assertTrue(svc.users().find(admin, "newbie").isEmpty(), "the change is undone in memory too");
        assertTrue(svc.notifications().list(admin).stream().noneMatch(n -> n.getMessage().contains("@newbie")),
                "and the admin was not told about it");
        assertArrayEquals(saved, Files.readAllBytes(file), "the database file is untouched");

        sql(file, "DROP TRIGGER refuse");
        svc.auth().register(buyer("newbie"));
        Services reopened = new Services(DataStore.open(file, Clock.systemDefaultZone()), dir.resolve("photos"));
        Session adminAgain = reopened.auth().login(SeedData.ADMIN_USERNAME, SeedData.ADMIN_PASSWORD, UserRole.ADMIN);
        assertTrue(reopened.users().find(adminAgain, "newbie").isPresent(), "saving works again once the problem is gone");
    }

    @Test
    void aChangeThatFailsPartWayLeavesNothingBehind() throws Exception {
        TestWorld w = new TestWorld();
        Listing lamp = w.liveListing(ListingType.SELL);
        w.svc.requests().submitOffer(w.buyer, lamp.getId(), new BigDecimal("80"), null);

        // Editing a listing first cancels its open requests, then copies the photos. With a file
        // where the photo folder should be, the copy fails after the cancellation.
        Path notAFolder = Files.createTempFile("photos", ".txt");
        Services broken = new Services(w.store, notAFolder);
        Session seller = broken.auth().login("sam", TestWorld.PW, UserRole.SELLER); // its own login, like any app window
        Path photo = Files.createTempFile("lamp", ".png");
        ListingDraft draft = new ListingDraft(ListingType.SELL, "Desk lamp", "A nice lamp", Category.FURNITURE,
                ItemCondition.USED, new BigDecimal("90"), null, MeetupLocation.LIBRARY, List.of(photo));
        ServiceException e = assertThrows(ServiceException.class, () -> broken.listings().update(seller, lamp.getId(), draft));
        assertTrue(e.getMessage().contains("photos could not be saved"), e.getMessage());

        DealRequest offer = w.svc.requests().forListing(w.admin, lamp.getId()).get(0);
        assertEquals(RequestStatus.PENDING, offer.getStatus(), "the cancellation was undone");
        Listing now = w.svc.listings().get(w.admin, lamp.getId());
        assertEquals(ListingStatus.LIVE, now.getStatus());
        assertEquals(new BigDecimal("100.00"), now.getPrice(), "the listing was not changed");
        assertEquals(0, w.notificationsFor(w.buyer, "cancelled"), "no one was told about a change that did not happen");
    }

    @Test
    void aRejectedChangeKeepsTheObjectsScreensHold() {
        TestWorld w = new TestWorld();
        Listing lamp = w.liveListing(ListingType.SELL);
        assertThrows(ValidationException.class, () -> w.svc.listings().remove(w.admin, lamp.getId(), " "));
        w.svc.listings().remove(w.admin, lamp.getId(), "Broken");
        assertEquals(ListingStatus.REMOVED, lamp.getStatus(), "a change that changed nothing is not rolled back");
    }
}

package com.hkust.marketplace.services;

import com.hkust.marketplace.models.*;
import com.hkust.marketplace.security.Session;
import com.hkust.marketplace.store.DataStore;
import com.hkust.marketplace.store.SeedData;
import com.hkust.marketplace.utils.AppConfig;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Two windows of the app on one data folder (say a buyer in one and a seller in another, or two
 * buyers, as concurrent actions are demonstrated): each acts on the latest data, only the first of
 * two claims on a giveaway succeeds, and no window's save overwrites another's.
 */
class TwoWindowsTest {
    @TempDir
    Path dir;

    private final List<DataStore> opened = new ArrayList<>();

    private Path database() {
        return dir.resolve(AppConfig.DATABASE_FILE);
    }

    /** Opens the database the way a new window of the app does. Closed after the test: Windows cannot delete an open file. */
    private DataStore store() {
        DataStore store = DataStore.open(database(), Clock.systemDefaultZone());
        opened.add(store);
        return store;
    }

    private Services window() {
        return new Services(store(), dir.resolve("photos"));
    }

    @AfterEach
    void closeTheWindows() {
        opened.forEach(DataStore::close);
    }

    /** Logs the admin in to a window: like the app, each window has its own login and sessions. */
    private static Session adminOf(Services window) {
        return window.auth().login(SeedData.ADMIN_USERNAME, SeedData.ADMIN_PASSWORD, UserRole.ADMIN);
    }

    private static AuthService.Registration buyer(String username) {
        return new AuthService.Registration(UserRole.BUYER, username, "Buyer " + username, TestWorld.PW, TestWorld.PW,
                null, null, List.of());
    }

    @Test
    void onlyTheFirstOfTwoWindowsClaimsAGiveaway() {
        Services one = window(), two = window();
        Session alice = one.auth().login("alice", SeedData.DEMO_PASSWORD, UserRole.BUYER);
        Session bob = two.auth().login("bob", SeedData.DEMO_PASSWORD, UserRole.BUYER);
        String lamp = one.listings().browse(alice, ListingService.BrowseQuery.all()).stream()
                .filter(l -> l.getListingType() == ListingType.GIVEAWAY && l.getStatus() == ListingStatus.LIVE)
                .findFirst().orElseThrow().getId();

        one.requests().submitClaim(alice, lamp);
        ServiceException e = assertThrows(ServiceException.class, () -> two.requests().submitClaim(bob, lamp));
        assertEquals("Sorry, this listing is no longer available.", e.getMessage());

        Services restarted = window();
        Session diana = restarted.auth().login("diana", SeedData.DEMO_PASSWORD, UserRole.SELLER);
        List<DealRequest> claims = restarted.requests().forSeller(diana, true).stream()
                .filter(r -> r.getListingId().equals(lamp)).toList();
        assertEquals(1, claims.size());
        assertEquals("alice", claims.get(0).getBuyerUsername(), "the first claim is the one kept");
    }

    @Test
    void eachWindowKeepsTheOtherWindowsChanges() {
        Services one = window(), two = window();
        Session admin = adminOf(two); // the admin works in the second window
        one.auth().register(buyer("first"));
        assertTrue(two.users().find(admin, "first").isPresent(), "seen at once by the other window");
        assertFalse(two.syncFromDisk(), "already up to date");
        two.auth().register(buyer("second"));
        assertTrue(one.syncFromDisk(), "the timer picks up the other window's save");
        assertFalse(one.syncFromDisk());

        Services restarted = window();
        Session again = adminOf(restarted);
        assertTrue(restarted.users().find(again, "first").isPresent());
        assertTrue(restarted.users().find(again, "second").isPresent(), "neither save overwrote the other");
    }

    @Test
    void aChangeThatChangesNothingLeavesTheFileAlone() throws Exception {
        Services one = window();
        Path file = database();
        Session alice = one.auth().login("alice", SeedData.DEMO_PASSWORD, UserRole.BUYER);
        one.notifications().markAllRead(alice); // there were unread ones: saved
        byte[] saved = Files.readAllBytes(file);
        FileTime modified = Files.getLastModifiedTime(file);
        one.notifications().markAllRead(alice); // nothing left to mark
        assertArrayEquals(saved, Files.readAllBytes(file));
        assertEquals(modified, Files.getLastModifiedTime(file), "not saved again, so other windows need not reload");
    }

    @Test
    void aDatabaseDamagedWhileTheAppRunsIsSetAsideAndWrittenAgain() throws Exception {
        Services one = window();
        Session admin = adminOf(one);

        Files.writeString(database(), "not a database"); // e.g. overwritten by another program
        assertTrue(one.users().find(admin, "alice").isPresent(), "the window keeps its own data");
        assertTrue(Files.exists(dir.resolve(AppConfig.DATABASE_FILE + ".bak")), "the damaged file is set aside");
        one.auth().register(buyer("after.damage"));
        Services next = window();
        Session again = adminOf(next);
        assertTrue(next.users().find(again, "alice").isPresent(), "a new database holds the window's data");
        assertTrue(next.users().find(again, "after.damage").isPresent(), "and what it saved since");
    }

    @Test
    void aDatabaseDeletedWhileTheAppRunsIsWrittenAgainAndTheOtherWindowsFollow() throws Exception {
        Services one = window(), two = window();
        Session admin = adminOf(two);
        try {
            Files.delete(database());
        } catch (FileSystemException e) {
            assumeTrue(false, "this file system cannot delete a file that is open (Windows)");
        }
        assertFalse(one.syncFromDisk(), "nothing new to read: the window keeps its own data");
        assertTrue(Files.exists(database()), "and writes it to a new database file at once");
        one.auth().register(buyer("after.delete"));
        assertTrue(two.users().find(admin, "after.delete").isPresent(), "the other window takes the new file");
        Services last = window();
        assertTrue(last.users().find(adminOf(last), "after.delete").isPresent());
        assertTrue(last.users().find(adminOf(last), "alice").isPresent());
    }

    @Test
    void aWriteInsideAnotherIsSavedOrUndoneWithIt() {
        DataStore store = store();
        Supplier<Object> failsAfterAnInnerWrite = () -> {
            store.write(() -> store.users().remove(SeedData.DEMO_BUYER)); // part of the outer change
            throw new IllegalStateException("the outer change fails");
        };
        assertThrows(IllegalStateException.class, () -> store.write(failsAfterAnInnerWrite));
        assertTrue(store.read(() -> store.user(SeedData.DEMO_BUYER).isPresent()), "undone in memory");
        DataStore reopened = store();
        assertTrue(reopened.read(() -> reopened.user(SeedData.DEMO_BUYER).isPresent()), "and never saved on its own");
    }
}

package com.hkust.marketplace.store;

import com.hkust.marketplace.models.*;
import com.hkust.marketplace.services.ServiceException;
import com.hkust.marketplace.utils.AppConfig;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * The database: every kind of record read back exactly as it was saved, the tables and the
 * references and rules they enforce, files that are not a marketplace database of this version,
 * where the demo photos go, the "Reset demo data" option, and files private to the account running
 * the app.
 */
class DataStoreFormatTest {

    @TempDir
    Path dir;

    private final List<DataStore> opened = new ArrayList<>();

    /** Opens a database the way the app does. Closed after the test: Windows cannot delete an open file. */
    private DataStore open(Path file) {
        DataStore store = DataStore.open(file, Clock.systemDefaultZone());
        opened.add(store);
        return store;
    }

    private Path database() {
        return dir.resolve(AppConfig.DATABASE_FILE);
    }

    @AfterEach
    void closeTheStores() {
        opened.forEach(DataStore::close);
    }

    /** Runs SQL on a database file directly, as another program could. */
    private static void sql(Path file, String... statements) throws Exception {
        try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + file); Statement s = c.createStatement()) {
            for (String statement : statements) s.executeUpdate(statement);
        }
    }

    private static long number(Path file, String query) throws Exception {
        try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + file); Statement s = c.createStatement();
             ResultSet rs = s.executeQuery(query)) {
            rs.next();
            return rs.getLong(1);
        }
    }

    // ------------------------------------------------------------------ what the database holds

    @Test
    void everyKindOfRecordIsReadBackExactlyAsItWasSaved() {
        // The demo data holds every kind of record: all three kinds of account, listings of all three
        // types with prices, durations and photos, offers (one countered), a borrow request and a
        // claim, deals, reviews (one flagged), a chat, notifications and a report.
        DataStore saved = open(database());
        saved.write(() -> saved.users().get("bob").setFullName("Bob Saved"));

        DataStore reopened = open(database());
        assertFalse(Files.exists(dir.resolve(AppConfig.DATABASE_FILE + ".bak")), "read back, not set aside");
        assertEquals(saved.rows(), reopened.rows(), "every field of every record, in every table");
        List<Function<DataStore, Map<String, ?>>> tables = List.of(DataStore::users, DataStore::listings,
                DataStore::requests, DataStore::deals, DataStore::reviews, DataStore::threads, DataStore::messages,
                DataStore::notifications, DataStore::reports);
        for (Function<DataStore, Map<String, ?>> table : tables) {
            int size = saved.read(() -> table.apply(saved).size());
            assertTrue(size > 0, "the demo data fills every table");
            assertEquals(size, reopened.read(() -> table.apply(reopened).size()));
        }

        // The values that are easiest to lose on the way, checked one by one.
        reopened.read(() -> {
            assertEquals("Bob Saved", reopened.user("bob").orElseThrow().getFullName());
            Seller charlie = (Seller) reopened.user(SeedData.DEMO_SELLER).orElseThrow();
            assertEquals(List.of(MeetupLocation.LIBRARY, MeetupLocation.ATRIUM), charlie.getPreferredMeetupLocations(),
                    "a seller's meet-up places, in order");
            Listing calculus = byTitle(reopened, "Calculus Textbook (Stewart, 8th ed.)");
            assertEquals(new BigDecimal("180.00"), calculus.getPrice(), "the amount keeps its two decimal places");
            assertEquals(14, calculus.getViewCount());
            assertEquals(1, calculus.getPhotos().size());
            assertEquals(1, calculus.getPhotos().get(0).getDisplayOrder());
            assertEquals(Duration.ofDays(14), byTitle(reopened, "Graphing Calculator TI-84").getLendingDuration());
            Offer countered = (Offer) reopened.requests().values().stream()
                    .filter(r -> r.getStatus() == RequestStatus.COUNTERED).findFirst().orElseThrow();
            assertEquals(new BigDecimal("230.00"), countered.getCounterPrice());
            BorrowRequest borrow = (BorrowRequest) reopened.requests().values().stream()
                    .filter(r -> r instanceof BorrowRequest).findFirst().orElseThrow();
            assertNotNull(borrow.getProposedStart());
            assertTrue(reopened.requests().values().stream().anyMatch(r -> r instanceof Claim));
            assertTrue(reopened.reviews().values().stream().anyMatch(v -> v.isFlagged() && v.getFlagReason() != null));
            assertTrue(reopened.deals().values().stream().anyMatch(Deal::isReminderSent));
            return null;
        });
        String next = reopened.read(() -> reopened.nextId("L"));
        assertFalse(saved.read(() -> saved.listings().containsKey(next)), "keys go on from where they were: " + next);
    }

    private static Listing byTitle(DataStore store, String title) {
        return store.listings().values().stream().filter(l -> l.getTitle().equals(title)).findFirst().orElseThrow();
    }

    @Test
    void theDatabaseHoldsTheTablesOfTheSchemaAndNoPasswords() throws Exception {
        open(database());
        for (Table table : Table.values()) {
            assertEquals(1, number(database(), "SELECT count(*) FROM sqlite_master WHERE type = 'table' AND name = '"
                    + table.sqlName() + "'"), table.sqlName());
        }
        assertEquals(DataStore.SCHEMA_VERSION, number(database(), "PRAGMA user_version"));
        assertEquals(5, number(database(), "SELECT count(*) FROM users"));
        assertEquals(5, number(database(), "SELECT count(*) FROM users WHERE password_hash LIKE 'pbkdf2$%'"),
                "only password hashes");
        assertEquals(0, number(database(), "SELECT count(*) FROM users WHERE password_hash LIKE '%Password1!%'"));
        assertEquals(0, number(database(), "SELECT count(*) FROM pragma_foreign_key_check"),
                "every reference points to a record");
    }

    @Test
    void theDatabaseRefusesAChangeThatBreaksItsRules() {
        DataStore store = DataStore.inMemory(Clock.systemDefaultZone(), true);
        // The app never deletes an account: alice's requests, deals and chats would point to nothing.
        ServiceException e = assertThrows(ServiceException.class,
                () -> store.write(() -> store.users().remove(SeedData.DEMO_BUYER)));
        assertTrue(e.getMessage().contains("could not be saved"), e.getMessage());
        assertTrue(store.read(() -> store.user(SeedData.DEMO_BUYER).isPresent()), "the change is undone");

        // Every listing has a title, and a rating 1 to 5 stars.
        assertThrows(ServiceException.class, () -> store.write(() -> store.listings().values().iterator().next().setTitle(null)));
        assertTrue(store.read(() -> store.listings().values().stream().allMatch(l -> l.getTitle() != null)));
        assertThrows(ServiceException.class, () -> store.write(() -> {
            Deal deal = store.deals().values().iterator().next();
            Review sixStars = new Review(store.nextId("V"), deal.getId(), deal.getListingId(), deal.getBuyerUsername(),
                    deal.getSellerUsername(), 6, "Too good", deal.getStartDate());
            store.reviews().put(sixStars.getId(), sixStars);
        }));
    }

    @Test
    void whatUsersTypeIsSavedAsTextAndNeverRunAsSql() {
        DataStore store = open(database());
        String title = "Lamp'); DROP TABLE users; --";
        store.write(() -> store.listings().values().iterator().next().setTitle(title));
        DataStore reopened = open(database());
        assertTrue(reopened.read(() -> reopened.listings().values().stream().anyMatch(l -> l.getTitle().equals(title))));
        assertTrue(reopened.read(() -> reopened.user(SeedData.DEMO_BUYER).isPresent()), "the users table is still there");
    }

    // ------------------------------------------------------------------ files that are not a marketplace database

    private void assertSetAsideAndStartedAfresh(DataStore store) {
        assertTrue(Files.exists(dir.resolve(AppConfig.DATABASE_FILE + ".bak")), "the file is kept, set aside");
        assertTrue(store.read(() -> store.user(SeedData.DEMO_BUYER).isPresent()), "and the app starts with the demo data");
    }

    @Test
    void anotherProgramsDatabaseIsSetAside() throws Exception {
        sql(database(), "CREATE TABLE notes (text TEXT)", "INSERT INTO notes VALUES ('mine')");
        assertSetAsideAndStartedAfresh(open(database()));
        assertEquals(1, number(dir.resolve(AppConfig.DATABASE_FILE + ".bak"), "SELECT count(*) FROM notes"), "untouched");
    }

    @Test
    void aDatabaseOfAnotherVersionIsSetAside() throws Exception {
        open(database()).close();
        sql(database(), "PRAGMA user_version = " + (DataStore.SCHEMA_VERSION + 1));
        assertSetAsideAndStartedAfresh(open(database()));
    }

    @Test
    void aDatabaseHoldingAValueTheAppCannotReadIsSetAside() throws Exception {
        open(database()).close();
        sql(database(), "UPDATE listings SET status = 'HACKED' WHERE id = 'L1001'");
        DataStore store = open(database());
        assertSetAsideAndStartedAfresh(store);
        assertEquals(ListingStatus.LIVE, store.read(() -> store.listings().get("L1001").getStatus()));
    }

    @Test
    void aDataFolderTheAccountMayNotWriteToIsReported() throws IOException {
        assumeTrue(PrivateFiles.posix(dir), "a file system with owner / group / others permissions");
        Path folder = Files.createDirectory(dir.resolve("read-only"));
        Files.setPosixFilePermissions(folder, PosixFilePermissions.fromString("r-x------"));
        try {
            assumeTrue(!Files.isWritable(folder), "not running as a user who may write anywhere");
            IllegalStateException e = assertThrows(IllegalStateException.class,
                    () -> open(folder.resolve(AppConfig.DATABASE_FILE)));
            assertTrue(e.getMessage().contains("could not be opened"), e.getMessage());
        } finally {
            Files.setPosixFilePermissions(folder, PosixFilePermissions.fromString("rwx------"));
        }
    }

    @Test
    void aClosedStoreCannotBeUsed() {
        DataStore store = open(database());
        store.close();
        assertThrows(IllegalStateException.class, () -> store.read(() -> store.users().size()));
        assertThrows(IllegalStateException.class, () -> store.write(() -> { }));
        assertThrows(IllegalStateException.class, store::syncFromDisk);
    }

    // ------------------------------------------------------------------ demo data

    @Test
    void theDemoPhotosGoBesideTheDatabaseAndNowhereElse() {
        DataStore store = open(database());
        List<Photo> photos = store.read(() -> store.listings().values().stream()
                .flatMap(l -> l.getPhotos().stream()).toList());
        assertFalse(photos.isEmpty(), "the demo listings have photos");
        for (Photo p : photos) {
            Path f = Path.of(p.getImageFile());
            assertTrue(f.startsWith(dir.resolve("photos").toAbsolutePath()), "in this store's folder: " + f);
            assertTrue(Files.isRegularFile(f), f + " was copied");
        }
        DataStore memory = DataStore.inMemory(Clock.systemDefaultZone(), true);
        assertTrue(memory.read(() -> memory.listings().values().stream().allMatch(l -> l.getPhotos().isEmpty())),
                "a store kept in memory copies no photos anywhere");
    }

    @Test
    void resetRestoresTheDemoData() {
        DataStore store = DataStore.inMemory(Clock.systemDefaultZone(), true);
        store.write(() -> {
            store.users().get(SeedData.DEMO_BUYER).setFullName("Someone Else");
            store.users().put("zed", new Buyer("zed", "Zed", null, java.time.LocalDateTime.now()));
        });
        store.resetToSeed();
        assertEquals("Alice Chan", store.read(() -> store.user(SeedData.DEMO_BUYER).orElseThrow().getFullName()));
        assertTrue(store.read(() -> store.user("zed").isEmpty()), "accounts added since are gone");
    }

    @Test
    void clearingLeavesOnlyTheAdminWithTheSeededPasswordInTheDatabase() throws Exception {
        DataStore store = open(database()); // a new database: the demo data
        store.write(() -> store.users().get(SeedData.ADMIN_USERNAME).setPasswordHash(
                com.hkust.marketplace.security.PasswordHasher.hash("Changed@1234"))); // the admin changed it
        store.resetToEmpty();

        DataStore reopened = open(database()); // as the next start of the app reads it
        reopened.read(() -> {
            assertEquals(List.of(SeedData.ADMIN_USERNAME), List.copyOf(reopened.users().keySet()));
            User admin = reopened.user(SeedData.ADMIN_USERNAME).orElseThrow();
            assertEquals(UserRole.ADMIN, admin.getRole());
            assertTrue(admin.isActive());
            assertTrue(com.hkust.marketplace.security.PasswordHasher.verify(SeedData.ADMIN_PASSWORD,
                    admin.getPasswordHash()), "the seeded password works again");
            return null;
        });
        assertEquals(1, number(database(), "SELECT count(*) FROM users"));
        for (Table table : Table.values()) {
            if (table == Table.USERS) continue;
            assertEquals(0, number(database(), "SELECT count(*) FROM " + table.sqlName()), table.sqlName() + " is empty");
        }
        assertEquals("L1001", reopened.write(() -> reopened.nextId("L")), "keys start again from the first");
        assertEquals(0, number(database(), "SELECT count(*) FROM pragma_foreign_key_check"), "no reference to nothing");
    }

    // ------------------------------------------------------------------ files private to the account

    private static String permissions(Path p) throws IOException {
        return PosixFilePermissions.toString(Files.getPosixFilePermissions(p));
    }

    @Test
    void theDatabaseAndThePhotosArePrivateToTheAccountRunningTheApp() throws IOException {
        assumeTrue(PrivateFiles.posix(dir), "a file system with owner / group / others permissions");
        Path folder = dir.resolve("new-data-folder");
        DataStore store = open(folder.resolve(AppConfig.DATABASE_FILE));
        store.write(() -> store.users().get(SeedData.DEMO_BUYER).setFullName("Alice Saved")); // a save

        assertEquals("rwx------", permissions(folder), "the data folder the app created");
        assertEquals("rw-------", permissions(folder.resolve(AppConfig.DATABASE_FILE)));
        assertFalse(Files.exists(folder.resolve(AppConfig.DATABASE_FILE + "-journal")), "the journal goes once a change is saved");
        try (Stream<Path> photos = Files.walk(folder.resolve("photos"))) {
            for (Path p : photos.toList()) {
                assertEquals(Files.isDirectory(p) ? "rwx------" : "rw-------", permissions(p), p.toString());
            }
        }
        try (Stream<Path> files = Files.list(folder)) {
            assertEquals(List.of(AppConfig.DATABASE_FILE, "photos"),
                    files.map(p -> p.getFileName().toString()).sorted().toList(), "nothing else is left in the folder");
        }
    }

    @Test
    void aDatabaseSavedReadableByOthersIsMadePrivateAtTheNextStart() throws IOException {
        assumeTrue(PrivateFiles.posix(dir), "a file system with owner / group / others permissions");
        open(database()).close();
        String folderBefore = permissions(dir);
        Files.setPosixFilePermissions(database(), PosixFilePermissions.fromString("rw-r--r--")); // e.g. copied in

        open(database());
        assertEquals("rw-------", permissions(database()));
        assertEquals(folderBefore, permissions(dir), "a folder that already existed is left as it was");
    }

    @Test
    void theRowsOfTheDemoDataAreThoseOfTheirRecords() {
        // Each row has a value for every column of its table, and its key in front.
        Rows rows = DataStore.inMemory(Clock.systemDefaultZone(), true).rows();
        for (Table table : Table.values()) {
            for (Map.Entry<List<Object>, List<Object>> row : rows.of(table).entrySet()) {
                assertEquals(table.columns().size(), row.getValue().size(), table.sqlName());
                assertEquals(row.getKey(), row.getValue().subList(0, row.getKey().size()), table.sqlName());
            }
        }
        assertThrows(IllegalArgumentException.class, () -> new Rows().add(Table.ID_COUNTERS, Arrays.asList("L")));
        assertThrows(IllegalArgumentException.class, () -> Table.USERS.column("nickname"));
    }
}

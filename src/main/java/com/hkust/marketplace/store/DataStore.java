package com.hkust.marketplace.store;

import com.hkust.marketplace.models.*;
import com.hkust.marketplace.services.ServiceException;

import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.sql.SQLException;
import java.time.Clock;
import java.util.*;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;

/**
 * All marketplace data: an SQLite database ({@code db/schema.sql}), and the working copy of its
 * tables that the services read and change.
 *
 * <p>Every read and every change goes through {@link #read} / {@link #write}, which hold one fair
 * lock, so concurrent actions (two buyers claiming the same item, the deadline timer, the UI thread)
 * are serialised and each operation re-checks state under the lock: only the first claim succeeds.
 *
 * <p>Each change is one database transaction. When the change is done, the rows it added, altered or
 * removed are written and committed together; rows it did not touch are not written. If the change
 * fails part-way, or the database refuses its rows (a reference to a record that does not exist, a
 * full disk...), nothing is committed and the tables go back to exactly how they were, and a refused
 * save is reported as a ServiceException whose message the screens show. A change that changes
 * nothing writes nothing. A write made inside another write is part of it: the outer write saves or
 * undoes both.
 *
 * <p>Several windows of the app may use the same database at once (a buyer in one, a seller in
 * another). A change starts with {@code BEGIN IMMEDIATE}, which waits while another window is saving
 * and keeps the others from saving until this change is committed, and then reads the tables again if
 * another window saved since this store last read them ({@code PRAGMA data_version}). So a window
 * always acts on the latest data and no window's change overwrites another's: of two buyers claiming
 * the same giveaway in two windows, only the first succeeds.
 *
 * <p>Stored data is protected in four ways. Passwords are kept only as salted PBKDF2 hashes
 * ({@code security.PasswordHasher}). The database file, the journal SQLite keeps beside it while it
 * saves, and the photos are private to the computer account running the app ({@link PrivateFiles}).
 * Every value reaches SQLite as a bound parameter, never as part of the SQL ({@link Database}). And a
 * file that is not a marketplace database this version can read (damaged, another program's, another
 * version's) is never read as one: it is set aside as {@code <name>.bak}.
 */
public final class DataStore implements AutoCloseable {
    /**
     * The version of {@code db/schema.sql}, kept in the database ({@code PRAGMA user_version}). Bump
     * it when the tables change; a database of another version is then set aside and a new one
     * created with the demo data.
     */
    static final int SCHEMA_VERSION = 1;

    private static final String NOT_SAVED = "Your change could not be saved, so it was not made. Please try again.";
    private static final String NOT_READ = "The marketplace data could not be read. Please try again.";

    /** The working copy of the tables: each a map from a record's key to the record, in the order records were added. */
    static final class Tables {
        final LinkedHashMap<String, User> users = new LinkedHashMap<>();
        final LinkedHashMap<String, Listing> listings = new LinkedHashMap<>();
        final LinkedHashMap<String, DealRequest> requests = new LinkedHashMap<>();
        final LinkedHashMap<String, Deal> deals = new LinkedHashMap<>();
        final LinkedHashMap<String, Review> reviews = new LinkedHashMap<>();
        final LinkedHashMap<String, ChatThread> threads = new LinkedHashMap<>();
        final LinkedHashMap<String, ChatMessage> messages = new LinkedHashMap<>();
        final LinkedHashMap<String, Notification> notifications = new LinkedHashMap<>();
        final LinkedHashMap<String, ListingReport> reports = new LinkedHashMap<>();
        final HashMap<String, Long> idCounters = new HashMap<>();
    }

    /** The file holds something other than a marketplace database this version of the app can read. */
    private static final class Unreadable extends Exception {
        Unreadable(String message) { super(message); }
    }

    private final ReentrantLock lock = new ReentrantLock(true);
    private final Path file; // null = a database in memory (tests)
    private final Clock clock;
    // The fields below are guarded by lock.
    private Database db;
    private Tables t;
    /** The rows as the database holds them: what this store last read from it or committed to it. */
    private Rows saved;
    /** {@code PRAGMA data_version} when this store last read the database: another window's commit changes it. */
    private long seenVersion;
    /** The database file this store has open, to notice it being deleted or replaced; null where files have no key. */
    private Object fileKey;
    /** Above zero while a write runs; a write made inside it is part of that change. */
    private int writeDepth;
    private boolean closed;

    private DataStore(Path file, Clock clock) {
        this.file = file;
        this.clock = clock;
    }

    /**
     * Opens the database in {@code file}, or creates it with the demo data. A file that is not a
     * marketplace database this version can read is set aside as {@code <name>.bak}, and a new
     * database with the demo data takes its place. Throws IllegalStateException if no database can
     * be opened there at all (a folder the account may not write to, say).
     */
    public static DataStore open(Path file, Clock clock) {
        DataStore store = new DataStore(file, clock);
        store.lock.lock();
        try {
            try {
                store.connect(null);
            } catch (Unreadable e) {
                System.err.println("[DataStore] " + file + " " + e.getMessage() + ". It is set aside as "
                        + backup(file).getFileName() + ", and the app starts with the demo data.");
                store.disconnect();
                store.setAside();
                store.connect(null);
            }
            return store;
        } catch (Unreadable | IOException | SQLException | RuntimeException e) {
            store.disconnect();
            throw new IllegalStateException("The marketplace database " + file + " could not be opened: "
                    + e.getMessage(), e);
        } finally {
            store.lock.unlock();
        }
    }

    /** A store whose database is kept in memory only, never on disk (for unit tests). */
    public static DataStore inMemory(Clock clock, boolean seed) {
        DataStore store = new DataStore(null, clock);
        try {
            store.db = Database.inMemory();
            store.db.beginImmediate();
            store.create(seed ? null : new Tables());
            store.db.commit();
        } catch (SQLException e) {
            throw new IllegalStateException("The database in memory could not be created: " + e.getMessage(), e);
        }
        return store;
    }

    /** Closes the database (when the app exits). The store cannot be used afterwards. */
    @Override public void close() {
        lock.lock();
        try {
            closed = true;
            disconnect();
        } finally {
            lock.unlock();
        }
    }

    // ------------------------------------------------------------------ reading and changing

    /** Runs a read-only query under the store lock, on the latest data saved by any window. */
    public <T> T read(Supplier<T> query) {
        lock.lock();
        try {
            requireOpen();
            if (lock.getHoldCount() == 1) refresh(); // the outermost read or write brings the data up to date
            return query.get();
        } finally {
            lock.unlock();
        }
    }

    /**
     * Runs a change under the store lock, on the latest data saved by any window, and saves the rows
     * it changed in one transaction. If the change throws, anything it had already changed is undone;
     * if the database refuses the rows, the change is undone and a ServiceException says so.
     */
    public <T> T write(Supplier<T> change) {
        lock.lock();
        try {
            requireOpen();
            if (writeDepth > 0) return change.get(); // part of the running write, which saves or undoes it all
            writeDepth++;
            try {
                return commitChange(change);
            } finally {
                writeDepth--;
            }
        } finally {
            lock.unlock();
        }
    }

    public void write(Runnable change) {
        write(() -> {
            change.run();
            return null;
        });
    }

    private <T> T commitChange(Supplier<T> change) {
        boolean outermost = lock.getHoldCount() == 1;
        if (outermost) refresh();
        try {
            db.beginImmediate();
        } catch (SQLException e) {
            throw new ServiceException(NOT_SAVED + " (" + e.getMessage() + ")");
        }
        T result;
        Rows after;
        try {
            if (outermost && file != null) reloadIfChanged(true); // another window may have saved since refresh()
            result = change.get();
            after = Rows.of(t);
        } catch (SQLException | Unreadable e) {
            db.rollbackQuietly();
            throw new ServiceException(NOT_READ + " (" + e.getMessage() + ")");
        } catch (RuntimeException e) {
            db.rollbackQuietly();
            undoIfChanged();
            throw e;
        }
        try {
            db.save(saved, after);
            db.commit();
        } catch (SQLException e) {
            db.rollbackQuietly();
            undoIfChanged();
            throw new ServiceException(NOT_SAVED + " (" + e.getMessage() + ")");
        }
        saved = after;
        return result;
    }

    /**
     * Undoes a change that failed: builds the tables again from the rows the database holds. After a
     * change that changed nothing the tables are left alone, so the records screens hold stay current.
     */
    private void undoIfChanged() {
        boolean changed;
        try {
            changed = !Rows.of(t).equals(saved);
        } catch (RuntimeException e) {
            changed = true; // the tables could not even be turned into rows
        }
        if (changed) t = saved.toTables();
    }

    /**
     * Reads the database again if another window of the app saved a change since this store last
     * read or wrote it. Returns true if it did, so open screens can show the new data.
     */
    public boolean syncFromDisk() {
        lock.lock();
        try {
            requireOpen();
            return lock.getHoldCount() == 1 && refresh();
        } finally {
            lock.unlock();
        }
    }

    /** Discards all data and restores the demo seed data. */
    public void resetToSeed() {
        write(() -> {
            t = new Tables();
            SeedData.populate(this, clock);
        });
    }

    /**
     * Discards all data and keeps only the admin account, with its seeded password: an empty
     * marketplace, to test the app from scratch. Keys start again from the first (L1001...).
     */
    public void resetToEmpty() {
        write(() -> {
            t = new Tables();
            SeedData.populateAdminOnly(this, clock);
        });
    }

    private void requireOpen() {
        if (closed) throw new IllegalStateException("The marketplace data is closed.");
    }

    // ------------------------------------------------------------------ tables (use only inside read/write)

    public Map<String, User> users() { return t.users; }
    public Map<String, Listing> listings() { return t.listings; }
    public Map<String, DealRequest> requests() { return t.requests; }
    public Map<String, Deal> deals() { return t.deals; }
    public Map<String, Review> reviews() { return t.reviews; }
    public Map<String, ChatThread> threads() { return t.threads; }
    public Map<String, ChatMessage> messages() { return t.messages; }
    public Map<String, Notification> notifications() { return t.notifications; }
    public Map<String, ListingReport> reports() { return t.reports; }

    /** Next id for a table, e.g. nextId("L") -> "L1001". */
    public String nextId(String prefix) {
        long next = t.idCounters.merge(prefix, 1L, Long::sum);
        return prefix + (1000 + next);
    }

    public Optional<User> user(String username) {
        return username == null ? Optional.empty()
                : Optional.ofNullable(t.users.get(username.toLowerCase(Locale.ROOT)));
    }

    public Clock clock() { return clock; }

    /** Every record as the rows of the database tables that hold it (for the tests of this package). */
    Rows rows() {
        return read(() -> Rows.of(t));
    }

    /**
     * Where the demo data's photos go: the {@code photos} folder beside the database file, which is
     * the folder the app's Services use; null for a store kept only in memory.
     */
    Path seedPhotoDir() {
        return file == null ? null : file.toAbsolutePath().resolveSibling("photos");
    }

    // ------------------------------------------------------------------ the database file

    /**
     * Opens the database file, creating the file if there is none. A new or empty database gets the
     * tables, filled with {@code fresh}'s records (the demo data when fresh is null); otherwise the
     * tables are read from it. Throws Unreadable if the file holds anything else.
     */
    private void connect(Tables fresh) throws Unreadable, IOException, SQLException {
        PrivateFiles.createFolders(file.toAbsolutePath().getParent());
        try {
            PrivateFiles.createFile(file); // SQLite takes an empty file as a new database
        } catch (FileAlreadyExistsException e) {
            // A file saved by an older version, or copied in, may be readable by other accounts.
            // (Anything else there, a folder say, is left as it is; SQLite then cannot open it.)
            if (Files.isRegularFile(file)) PrivateFiles.restrict(file);
        }
        db = Database.open(file);
        fileKey = fileKey(file);
        try {
            db.beginImmediate(); // one window at a time creates the tables of a new database
            if (db.isEmpty()) create(fresh);
            else load();
            db.commit();
            seenVersion = db.dataVersion();
        } catch (SQLException e) {
            db.rollbackQuietly();
            if (Database.isAboutTheContent(e)) throw new Unreadable("is not a database the app can read (" + e.getMessage() + ")");
            throw e;
        } catch (Unreadable | RuntimeException e) {
            db.rollbackQuietly();
            throw e;
        }
    }

    /** Creates the tables in a new, empty database and fills them (call inside a write transaction). */
    private void create(Tables fresh) throws SQLException {
        db.createSchema(SCHEMA_VERSION);
        if (fresh != null) {
            t = fresh;
        } else {
            t = new Tables();
            SeedData.populate(this, clock);
        }
        Rows rows = Rows.of(t);
        db.save(new Rows(), rows);
        saved = rows;
    }

    /** Reads the tables (call inside a transaction). Throws Unreadable unless this is a marketplace database of this version. */
    private void load() throws Unreadable, SQLException {
        if (db.applicationId() != Database.APPLICATION_ID) throw new Unreadable("is not a marketplace database");
        int version = db.schemaVersion();
        if (version != SCHEMA_VERSION) {
            throw new Unreadable("holds version " + version + " of the tables, not version " + SCHEMA_VERSION);
        }
        Tables tables;
        Rows rows;
        try {
            tables = db.readAll().toTables();
            rows = Rows.of(tables);
        } catch (RuntimeException e) {
            throw new Unreadable("holds a value the app cannot read (" + e.getMessage() + ")");
        }
        t = tables;
        saved = rows;
    }

    /**
     * Brings the tables up to date before an operation (call holding the lock, outside a
     * transaction): they are read again if another window saved since this store last read or wrote
     * the database. If the database file was deleted, replaced or damaged while the app was running,
     * the file now at the path is used if it is a marketplace database (one another window made, say);
     * otherwise it is set aside and a new database gets this store's tables. Returns true if the
     * tables changed.
     */
    private boolean refresh() {
        if (file == null) return false; // in memory: no other window can change it
        try {
            if (db == null || fileMoved()) return reconnect();
            try {
                return reloadIfChanged(false);
            } catch (SQLException e) {
                if (!Database.isDamaged(e)) throw e;
                return reconnect();
            }
        } catch (Unreadable | IOException | SQLException e) {
            throw new ServiceException(NOT_READ + " (" + e.getMessage() + ")");
        }
    }

    /** Reads the tables again if another window committed a change since this store last read the database. */
    private boolean reloadIfChanged(boolean inTransaction) throws Unreadable, SQLException {
        if (db.dataVersion() == seenVersion) return false;
        if (!inTransaction) db.begin(); // the tables are read as one consistent version
        try {
            load();
            seenVersion = db.dataVersion();
            if (!inTransaction) db.commit();
        } catch (Unreadable | SQLException | RuntimeException e) {
            if (!inTransaction) db.rollbackQuietly();
            throw e;
        }
        return true;
    }

    /** Opens the file now at the database's path (see {@link #refresh}). Returns true if the tables changed. */
    private boolean reconnect() throws Unreadable, IOException, SQLException {
        Tables mine = t;
        disconnect();
        try {
            connect(mine);
        } catch (Unreadable e) {
            System.err.println("[DataStore] " + file + " " + e.getMessage() + ". It is set aside as "
                    + backup(file).getFileName() + ", and this window's data is saved in a new database.");
            disconnect();
            setAside();
            connect(mine);
        }
        return t != mine;
    }

    /** True if the database file this store has open is no longer at its path: deleted, or replaced by another file. */
    private boolean fileMoved() {
        if (Files.notExists(file)) return true;
        return fileKey != null && !fileKey.equals(fileKey(file));
    }

    private static Object fileKey(Path file) {
        try {
            return Files.readAttributes(file, BasicFileAttributes.class).fileKey();
        } catch (IOException e) {
            return null;
        }
    }

    private void disconnect() {
        if (db != null) db.close();
        db = null;
    }

    /**
     * Moves the database file out of the way, to {@code <name>.bak}. A journal SQLite left beside it
     * goes with it (SQLite would otherwise apply it to the new database in its place).
     */
    private void setAside() throws IOException {
        Path backup = backup(file);
        if (Files.exists(file)) {
            Files.move(file, backup, StandardCopyOption.REPLACE_EXISTING);
            PrivateFiles.restrict(backup);
        }
        for (String suffix : List.of("-journal", "-wal")) {
            Path left = file.resolveSibling(file.getFileName() + suffix);
            if (Files.exists(left)) {
                Files.move(left, backup.resolveSibling(backup.getFileName() + suffix), StandardCopyOption.REPLACE_EXISTING);
            }
        }
        Files.deleteIfExists(file.resolveSibling(file.getFileName() + "-shm"));
    }

    private static Path backup(Path file) {
        return file.resolveSibling(file.getFileName() + ".bak");
    }
}

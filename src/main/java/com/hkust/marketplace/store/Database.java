package com.hkust.marketplace.store;

import org.sqlite.SQLiteConfig;
import org.sqlite.SQLiteErrorCode;
import org.sqlite.SQLiteException;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.sql.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The SQLite database behind a {@link DataStore}: a file, or a database kept in memory for unit
 * tests. It reads and writes {@link Rows}; DataStore decides when, inside which transaction.
 *
 * <p>Every value reaches SQLite as a bound parameter, never pasted into the SQL, so no text a user
 * types (a title, a chat message) can change what a statement does.
 */
final class Database implements AutoCloseable {
    /** PRAGMA application_id of a marketplace database ("HKMP"), so another program's database is not mistaken for one. */
    static final int APPLICATION_ID = 0x484B4D50;
    /** How long a change waits while another window of the app is saving one. */
    private static final int BUSY_TIMEOUT_MILLIS = 10_000;

    private final Connection connection;

    private Database(Connection connection) {
        this.connection = connection;
    }

    /** Opens the database file (SQLite takes an empty file as a new database). */
    static Database open(Path file) throws SQLException {
        return new Database(config().createConnection("jdbc:sqlite:" + file.toAbsolutePath()));
    }

    /** A new, empty database that lives in memory only, for unit tests. */
    static Database inMemory() throws SQLException {
        return new Database(config().createConnection("jdbc:sqlite::memory:"));
    }

    private static SQLiteConfig config() {
        SQLiteConfig config = new SQLiteConfig();
        config.enforceForeignKeys(true); // SQLite checks REFERENCES only when asked to, connection by connection
        config.setBusyTimeout(BUSY_TIMEOUT_MILLIS);
        return config;
    }

    // ------------------------------------------------------------------ transactions

    /** Starts a transaction that only reads: it sees one consistent version of the data. */
    void begin() throws SQLException { execute("BEGIN"); }

    /**
     * Starts a transaction that will change the data. It waits while another window is saving, and
     * from then on no other window can save until this transaction ends.
     */
    void beginImmediate() throws SQLException { execute("BEGIN IMMEDIATE"); }

    void commit() throws SQLException { execute("COMMIT"); }

    /** Ends the transaction, if one is open, without saving anything it changed. */
    void rollbackQuietly() {
        try {
            if (!connection.isClosed()) execute("ROLLBACK");
        } catch (SQLException e) {
            // no transaction was open (a failed BEGIN), or SQLite already rolled it back
        }
    }

    // ------------------------------------------------------------------ what the file holds

    /** True for a new database: no tables yet. */
    boolean isEmpty() throws SQLException { return number("SELECT count(*) FROM sqlite_master") == 0; }

    int applicationId() throws SQLException { return (int) number("PRAGMA application_id"); }

    int schemaVersion() throws SQLException { return (int) number("PRAGMA user_version"); }

    /**
     * A number that changes each time another connection (another window of the app) commits a
     * change to the database; this connection's own commits leave it as it is.
     */
    long dataVersion() throws SQLException { return number("PRAGMA data_version"); }

    /** Creates the tables of {@code db/schema.sql} and marks the database with its version (call inside a transaction). */
    void createSchema(int version) throws SQLException {
        try (Statement s = connection.createStatement()) {
            s.executeUpdate(schemaSql()); // the driver runs every statement of the script
            s.executeUpdate("PRAGMA application_id = " + APPLICATION_ID);
            s.executeUpdate("PRAGMA user_version = " + version);
        }
    }

    private static String schemaSql() {
        try (InputStream in = Database.class.getResourceAsStream("/db/schema.sql")) {
            if (in == null) throw new IllegalStateException("db/schema.sql is missing from the application");
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("db/schema.sql could not be read", e);
        }
    }

    // ------------------------------------------------------------------ rows

    /** Reads every row of every table, in the order the rows were added. */
    Rows readAll() throws SQLException {
        Rows rows = new Rows();
        for (Table table : Table.values()) {
            try (Statement s = connection.createStatement(); ResultSet rs = s.executeQuery(table.selectSql())) {
                int n = table.columns().size();
                while (rs.next()) {
                    List<Object> row = new ArrayList<>(n);
                    for (int i = 1; i <= n; i++) row.add(plain(table, rs.getObject(i)));
                    rows.add(table, row);
                }
            }
        }
        return rows;
    }

    /** A value read from a column: text as a String, an integer as a Long. */
    private static Object plain(Table table, Object v) {
        return switch (v) {
            case null -> null;
            case String s -> s;
            case Integer i -> (long) i;
            case Long l -> l;
            default -> throw new IllegalArgumentException(table.sqlName() + " holds a value of an unexpected type ("
                    + v.getClass().getSimpleName() + ")");
        };
    }

    /**
     * Writes what changed from {@code before} (the rows the database holds) to {@code after}: removes
     * the rows that are gone, then adds or alters the rows that are new or different. Rows that did
     * not change are not written. Call inside a transaction, which commits or undoes all of it.
     */
    void save(Rows before, Rows after) throws SQLException {
        Table[] tables = Table.values();
        for (int i = tables.length - 1; i >= 0; i--) {
            Map<List<Object>, List<Object>> now = after.of(tables[i]);
            List<List<Object>> gone = before.of(tables[i]).keySet().stream().filter(key -> !now.containsKey(key)).toList();
            if (!gone.isEmpty()) run(tables[i].deleteSql(), gone);
        }
        for (Table table : tables) {
            Map<List<Object>, List<Object>> then = before.of(table);
            List<List<Object>> changed = after.of(table).entrySet().stream()
                    .filter(e -> !e.getValue().equals(then.get(e.getKey()))).map(Map.Entry::getValue).toList();
            if (!changed.isEmpty()) run(table.upsertSql(), changed);
        }
    }

    /** Runs a statement once for each list of values, bound to its parameters in order. */
    private void run(String sql, List<List<Object>> valueLists) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            for (List<Object> values : valueLists) {
                for (int i = 0; i < values.size(); i++) {
                    Object v = values.get(i);
                    if (v == null) ps.setNull(i + 1, Types.NULL);
                    else if (v instanceof Long l) ps.setLong(i + 1, l);
                    else ps.setString(i + 1, (String) v);
                }
                ps.addBatch();
            }
            ps.executeBatch();
        }
    }

    // ------------------------------------------------------------------ errors

    /** True if SQLite found that the file is not a database or is damaged. */
    static boolean isDamaged(SQLException e) {
        return code(e) == SQLiteErrorCode.SQLITE_NOTADB || code(e) == SQLiteErrorCode.SQLITE_CORRUPT;
    }

    /**
     * True if the error says what the file holds (it is not a marketplace database of this version)
     * rather than that it could not be reached: damage, or tables and columns the statements do not
     * find.
     */
    static boolean isAboutTheContent(SQLException e) {
        return isDamaged(e) || code(e) == SQLiteErrorCode.SQLITE_ERROR || code(e) == SQLiteErrorCode.SQLITE_MISMATCH;
    }

    /** The primary result code (SQLITE_CONSTRAINT for SQLITE_CONSTRAINT_FOREIGNKEY, say), or null for other errors. */
    private static SQLiteErrorCode code(SQLException e) {
        return e instanceof SQLiteException s ? SQLiteErrorCode.getErrorCode(s.getResultCode().code & 0xFF) : null;
    }

    private void execute(String sql) throws SQLException {
        try (Statement s = connection.createStatement()) {
            s.execute(sql);
        }
    }

    private long number(String sql) throws SQLException {
        try (Statement s = connection.createStatement(); ResultSet rs = s.executeQuery(sql)) {
            rs.next();
            return rs.getLong(1);
        }
    }

    @Override public void close() {
        try {
            connection.close();
        } catch (SQLException e) {
            System.err.println("[Database] Could not close the database: " + e);
        }
    }
}

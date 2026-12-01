package com.hkust.marketplace.utils;

import java.nio.file.Path;
import java.time.Duration;

/**
 * Application-wide settings and the input limits that the design document leaves open.
 *
 * TEST_MODE (default on, override with -Dmarketplace.testMode=false) shortens timings so that
 * auto-return and reminders can be demonstrated: minimum borrowing period 5 s (Task 1.5 note),
 * deadline check every second, reminder 3 s before the due date.
 */
public final class AppConfig {
    public static final boolean TEST_MODE =
            Boolean.parseBoolean(System.getProperty("marketplace.testMode", "true"));

    /** Minimum borrowing period / lending duration. */
    public static final Duration MIN_BORROW = TEST_MODE ? Duration.ofSeconds(5) : Duration.ofHours(1);
    /** Maximum lending duration a seller can offer. */
    public static final Duration MAX_LENDING = Duration.ofDays(365);
    /**
     * How far ahead a borrowing may start. An accepted borrowing makes the listing Lent at once,
     * so a start years away would lock the listing until then.
     */
    public static final Duration MAX_START_AHEAD = Duration.ofDays(30);
    /** How long before the due date the borrower is reminded. */
    public static final Duration REMINDER_WINDOW = TEST_MODE ? Duration.ofSeconds(3) : Duration.ofHours(24);
    /** How often the Timer actor runs the deadline check (UC-B12). */
    public static final Duration DEADLINE_TICK = TEST_MODE ? Duration.ofSeconds(1) : Duration.ofMinutes(1);

    // ---- Input limits (characters unless stated) ----
    public static final int USERNAME_MIN = 3, USERNAME_MAX = 30;
    public static final int FULL_NAME_MAX = 50;
    public static final int TITLE_MAX = 80;
    public static final int DESCRIPTION_MAX = 1000;
    public static final int BIO_MAX = 300;
    public static final int MESSAGE_MAX = 1000;
    public static final int REPLY_MAX = 500;
    public static final int REASON_MAX = 300;
    public static final int MAX_PHOTOS = 6;
    public static final long MAX_PHOTO_BYTES = 5L * 1024 * 1024;
    /** Highest price / offer accepted, in HK$. */
    public static final long MAX_PRICE = 1_000_000;

    private AppConfig() { }

    /** The SQLite database in the data folder: every account, listing, request, deal, rating, chat and notification. */
    public static final String DATABASE_FILE = "marketplace.db";

    /** Folder holding the database and the stored photos (override with -Dmarketplace.home=...). */
    public static Path dataDir() {
        String override = System.getProperty("marketplace.home");
        return override != null ? Path.of(override) : Path.of(System.getProperty("user.home"), ".hkust-marketplace");
    }
}

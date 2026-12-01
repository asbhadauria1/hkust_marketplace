package com.hkust.marketplace.store;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * The tables of the database, as {@code db/schema.sql} creates them: each one's columns in the order
 * {@link Rows} keeps their values, and how many of those columns, from the first, form its primary
 * key. The order of the tables puts every table after the tables its rows point to.
 */
enum Table {
    USERS("users", 1, "username", "role", "full_name", "password_hash", "account_status", "registered_at",
            "residence_hall", "bio"),
    SELLER_MEETUP_LOCATIONS("seller_meetup_locations", 2, "seller_username", "position", "location"),
    LISTINGS("listings", 1, "id", "seller_username", "listing_type", "title", "description", "category",
            "item_condition", "price", "lending_duration", "meetup_location", "status", "submitted_at", "posted_at",
            "rejection_reason", "removal_reason", "view_count"),
    LISTING_PHOTOS("listing_photos", 2, "listing_id", "position", "image_file", "display_order"),
    REQUESTS("requests", 1, "id", "kind", "listing_id", "buyer_username", "created_at", "message", "status",
            "counter_message", "responded_at", "offer_price", "counter_price", "proposed_start", "proposed_end",
            "counter_start", "counter_end"),
    DEALS("deals", 1, "id", "request_id", "listing_id", "buyer_username", "seller_username", "deal_type",
            "agreed_price", "start_date", "due_date", "completed_date", "status", "reminder_sent"),
    REVIEWS("reviews", 1, "id", "deal_id", "listing_id", "buyer_username", "seller_username", "stars", "comment",
            "created_at", "seller_reply", "seller_reply_at", "flagged", "flag_reason", "hidden"),
    CHAT_THREADS("chat_threads", 1, "id", "listing_id", "buyer_username", "seller_username", "started_at"),
    CHAT_MESSAGES("chat_messages", 1, "id", "thread_id", "sender_username", "content", "sent_at", "request_id",
            "is_read"),
    NOTIFICATIONS("notifications", 1, "id", "recipient_username", "category", "title", "message", "created_at",
            "related_type", "related_id", "is_read"),
    LISTING_REPORTS("listing_reports", 1, "id", "listing_id", "reporter_username", "reason", "reported_at",
            "status"),
    ID_COUNTERS("id_counters", 1, "prefix", "last_value");

    private final String sqlName;
    private final List<String> columns;
    private final int keyColumns;
    private final Map<String, Integer> position = new HashMap<>();

    Table(String sqlName, int keyColumns, String... columns) {
        this.sqlName = sqlName;
        this.keyColumns = keyColumns;
        this.columns = List.of(columns);
        for (int i = 0; i < columns.length; i++) position.put(columns[i], i);
    }

    String sqlName() { return sqlName; }

    List<String> columns() { return columns; }

    /** Where a column's value is in a row of this table. */
    int column(String name) {
        Integer i = position.get(name);
        if (i == null) throw new IllegalArgumentException(sqlName + " has no column " + name);
        return i;
    }

    /** The primary key of a row: the values of its first {@code keyColumns} columns. */
    List<Object> key(List<Object> row) {
        return List.copyOf(row.subList(0, keyColumns)); // a key column is never null
    }

    /** Reads every row, in the order the rows were added. */
    String selectSql() {
        return "SELECT " + String.join(", ", columns) + " FROM " + sqlName + " ORDER BY rowid";
    }

    /** Adds a row, or changes the row that has its key (keeping that row's place in the table). */
    String upsertSql() {
        String others = columns.subList(keyColumns, columns.size()).stream()
                .map(c -> c + " = excluded." + c).collect(Collectors.joining(", "));
        return "INSERT INTO " + sqlName + " (" + String.join(", ", columns) + ") VALUES ("
                + String.join(", ", java.util.Collections.nCopies(columns.size(), "?")) + ") ON CONFLICT ("
                + String.join(", ", columns.subList(0, keyColumns)) + ") DO UPDATE SET " + others;
    }

    /** Removes the row with a key. */
    String deleteSql() {
        return "DELETE FROM " + sqlName + " WHERE " + columns.subList(0, keyColumns).stream()
                .map(c -> c + " = ?").collect(Collectors.joining(" AND "));
    }
}

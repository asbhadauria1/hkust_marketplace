package com.hkust.marketplace.store;

import com.hkust.marketplace.models.*;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.*;

/**
 * The marketplace data as rows of the database tables ({@link Table}): each record becomes a row of
 * plain values in its table's column order, each a String (text), a Long (integer) or null. Dates,
 * amounts, durations and choices are stored as text (see {@code db/schema.sql}).
 *
 * <p>DataStore keeps the rows the database holds, so after a change it can find the rows the change
 * added, altered or removed, save only those, and undo a change by building the tables again from
 * the rows. Two Rows are equal when every table holds the same rows, whatever their order.
 */
final class Rows {
    private final Map<Table, LinkedHashMap<List<Object>, List<Object>>> byTable = new EnumMap<>(Table.class);

    Rows() {
        for (Table table : Table.values()) byTable.put(table, new LinkedHashMap<>());
    }

    /** The rows of one table by primary key, in the order the records were added. */
    Map<List<Object>, List<Object>> of(Table table) {
        return Collections.unmodifiableMap(byTable.get(table));
    }

    /** Adds a row read from the database. */
    void add(Table table, List<Object> row) {
        if (row.size() != table.columns().size()) {
            throw new IllegalArgumentException(table.sqlName() + " rows have " + table.columns().size() + " values");
        }
        byTable.get(table).put(table.key(row), Collections.unmodifiableList(new ArrayList<>(row)));
    }

    @Override public boolean equals(Object o) { return o instanceof Rows r && byTable.equals(r.byTable); }
    @Override public int hashCode() { return byTable.hashCode(); }

    // ================================================================ records -> rows

    /** The rows of every record in the tables. */
    static Rows of(DataStore.Tables t) {
        Rows rows = new Rows();
        t.users.forEach((key, u) -> {
            sameKey(key, u.getUsername());
            rows.put(Table.USERS, u.getUsername(), u.getRole(), u.getFullName(), u.getPasswordHash(),
                    u.getAccountStatus(), u.getRegisteredAt(), u instanceof Buyer b ? b.getResidenceHall() : null,
                    u instanceof Seller s ? s.getBio() : null);
            if (u instanceof Seller s) {
                List<MeetupLocation> places = s.getPreferredMeetupLocations();
                for (int i = 0; i < places.size(); i++) {
                    rows.put(Table.SELLER_MEETUP_LOCATIONS, u.getUsername(), i, places.get(i));
                }
            }
        });
        t.listings.forEach((key, l) -> {
            sameKey(key, l.getId());
            rows.put(Table.LISTINGS, l.getId(), l.getSellerUsername(), l.getListingType(), l.getTitle(),
                    l.getDescription(), l.getCategory(), l.getCondition(), l.getPrice(), l.getLendingDuration(),
                    l.getMeetupLocation(), l.getStatus(), l.getSubmittedAt(), l.getPostedAt(), l.getRejectionReason(),
                    l.getRemovalReason(), l.getViewCount());
            List<Photo> photos = l.getPhotos();
            for (int i = 0; i < photos.size(); i++) {
                rows.put(Table.LISTING_PHOTOS, l.getId(), i, photos.get(i).getImageFile(), photos.get(i).getDisplayOrder());
            }
        });
        t.requests.forEach((key, r) -> {
            sameKey(key, r.getId());
            String kind;
            BigDecimal offered = null, countered = null;
            LocalDateTime start = null, end = null, counterStart = null, counterEnd = null;
            switch (r) {
                case Offer o -> {
                    kind = "OFFER";
                    offered = o.getOfferPrice();
                    countered = o.getCounterPrice();
                }
                case BorrowRequest b -> {
                    kind = "BORROW";
                    start = b.getProposedStart();
                    end = b.getProposedEnd();
                    counterStart = b.getCounterStart();
                    counterEnd = b.getCounterEnd();
                }
                case Claim c -> kind = "CLAIM";
                default -> throw new IllegalStateException("A request of an unknown kind: " + r.getClass().getName());
            }
            rows.put(Table.REQUESTS, r.getId(), kind, r.getListingId(), r.getBuyerUsername(), r.getCreatedAt(),
                    r.getMessage(), r.getStatus(), r.getCounterMessage(), r.getRespondedAt(), offered, countered,
                    start, end, counterStart, counterEnd);
        });
        t.deals.forEach((key, d) -> {
            sameKey(key, d.getId());
            rows.put(Table.DEALS, d.getId(), d.getRequestId(), d.getListingId(), d.getBuyerUsername(),
                    d.getSellerUsername(), d.getDealType(), d.getAgreedPrice(), d.getStartDate(), d.getDueDate(),
                    d.getCompletedDate(), d.getStatus(), d.isReminderSent());
        });
        t.reviews.forEach((key, v) -> {
            sameKey(key, v.getId());
            rows.put(Table.REVIEWS, v.getId(), v.getDealId(), v.getListingId(), v.getBuyerUsername(),
                    v.getSellerUsername(), v.getStars(), v.getComment(), v.getCreatedAt(), v.getSellerReply(),
                    v.getSellerReplyAt(), v.isFlagged(), v.getFlagReason(), v.isHidden());
        });
        t.threads.forEach((key, th) -> {
            sameKey(key, th.getId());
            rows.put(Table.CHAT_THREADS, th.getId(), th.getListingId(), th.getBuyerUsername(), th.getSellerUsername(),
                    th.getStartedAt());
        });
        t.messages.forEach((key, m) -> {
            sameKey(key, m.getId());
            rows.put(Table.CHAT_MESSAGES, m.getId(), m.getThreadId(), m.getSenderUsername(), m.getContent(),
                    m.getSentAt(), m.getRequestId(), m.isRead());
        });
        t.notifications.forEach((key, n) -> {
            sameKey(key, n.getId());
            rows.put(Table.NOTIFICATIONS, n.getId(), n.getRecipientUsername(), n.getCategory(), n.getTitle(),
                    n.getMessage(), n.getCreatedAt(), n.getRelatedType(), n.getRelatedId(), n.isRead());
        });
        t.reports.forEach((key, p) -> {
            sameKey(key, p.getId());
            rows.put(Table.LISTING_REPORTS, p.getId(), p.getListingId(), p.getReporterUsername(), p.getReason(),
                    p.getReportedAt(), p.getStatus());
        });
        t.idCounters.forEach((prefix, last) -> rows.put(Table.ID_COUNTERS, prefix, last));
        return rows;
    }

    /** Records are kept under their own key; anything else is a programming error, caught before it is saved. */
    private static void sameKey(String key, String id) {
        if (!key.equals(id)) throw new IllegalStateException("The record " + id + " is kept under the key " + key);
    }

    private void put(Table table, Object... values) {
        Object[] plain = new Object[values.length];
        for (int i = 0; i < values.length; i++) plain[i] = plain(values[i]);
        add(table, Arrays.asList(plain));
    }

    /** A value as the database stores it: text, an integer, or null. */
    private static Object plain(Object v) {
        return switch (v) {
            case null -> null;
            case String s -> s;
            case Enum<?> e -> e.name();
            case Boolean b -> b ? 1L : 0L;
            case Integer i -> (long) i;
            case Long l -> l;
            case BigDecimal d -> d.toString();      // keeps the scale: 180.00 stays 180.00
            case LocalDateTime t -> t.toString();   // ISO-8601, read back exactly
            case Duration d -> d.toString();        // ISO-8601, e.g. PT336H
            default -> throw new IllegalStateException("No column type for a " + v.getClass().getName());
        };
    }

    // ================================================================ rows -> records

    /**
     * Builds the records again from the rows. Throws an unchecked exception (IllegalArgumentException,
     * ClassCastException, DateTimeParseException...) if a row holds a value the app cannot read.
     */
    DataStore.Tables toTables() {
        DataStore.Tables t = new DataStore.Tables();
        Map<String, List<MeetupLocation>> places = children(Table.SELLER_MEETUP_LOCATIONS, "seller_username",
                v -> v.choice("location", MeetupLocation.class));
        for (List<Object> row : of(Table.USERS).values()) {
            Values v = new Values(Table.USERS, row);
            String username = v.required("username");
            String name = v.required("full_name"), hash = v.text("password_hash");
            LocalDateTime since = v.time("registered_at");
            User u = switch (v.choice("role", UserRole.class)) {
                case BUYER -> {
                    Buyer b = new Buyer(username, name, hash, since);
                    b.setResidenceHall(v.text("residence_hall"));
                    yield b;
                }
                case SELLER -> {
                    Seller s = new Seller(username, name, hash, since);
                    s.setBio(v.text("bio"));
                    s.setPreferredMeetupLocations(places.getOrDefault(username, List.of()));
                    yield s;
                }
                case ADMIN -> new Admin(username, name, hash, since);
                case null -> throw new IllegalArgumentException("users." + username + " has no role");
            };
            u.setAccountStatus(v.choice("account_status", AccountStatus.class));
            t.users.put(username, u);
        }

        Map<String, List<Photo>> photos = children(Table.LISTING_PHOTOS, "listing_id",
                v -> new Photo(v.required("image_file"), Math.toIntExact(v.integer("display_order"))));
        for (List<Object> row : of(Table.LISTINGS).values()) {
            Values v = new Values(Table.LISTINGS, row);
            Listing l = new Listing(v.required("id"), v.required("seller_username"));
            l.setListingType(v.choice("listing_type", ListingType.class));
            l.setTitle(v.text("title"));
            l.setDescription(v.text("description"));
            l.setCategory(v.choice("category", Category.class));
            l.setCondition(v.choice("item_condition", ItemCondition.class));
            l.setPrice(v.money("price"));
            l.setLendingDuration(v.duration("lending_duration"));
            l.setMeetupLocation(v.choice("meetup_location", MeetupLocation.class));
            l.setStatus(v.choice("status", ListingStatus.class));
            l.setSubmittedAt(v.time("submitted_at"));
            l.setPostedAt(v.time("posted_at"));
            l.setRejectionReason(v.text("rejection_reason"));
            l.setRemovalReason(v.text("removal_reason"));
            l.setViewCount(Math.toIntExact(v.integer("view_count")));
            l.setPhotos(photos.getOrDefault(l.getId(), List.of()));
            t.listings.put(l.getId(), l);
        }

        for (List<Object> row : of(Table.REQUESTS).values()) {
            Values v = new Values(Table.REQUESTS, row);
            String id = v.required("id"), listing = v.required("listing_id"), buyer = v.required("buyer_username");
            String message = v.text("message");
            LocalDateTime at = v.time("created_at");
            DealRequest r = switch (v.required("kind")) {
                case "OFFER" -> {
                    Offer o = new Offer(id, listing, buyer, at, message, v.money("offer_price"));
                    o.setCounterPrice(v.money("counter_price"));
                    yield o;
                }
                case "BORROW" -> {
                    BorrowRequest b = new BorrowRequest(id, listing, buyer, at, message, v.time("proposed_start"),
                            v.time("proposed_end"));
                    b.setCounterPeriod(v.time("counter_start"), v.time("counter_end"));
                    yield b;
                }
                case "CLAIM" -> new Claim(id, listing, buyer, at, message);
                default -> throw new IllegalArgumentException("requests." + id + " is of an unknown kind");
            };
            r.setStatus(v.choice("status", RequestStatus.class));
            r.setCounterMessage(v.text("counter_message"));
            r.setRespondedAt(v.time("responded_at"));
            t.requests.put(id, r);
        }

        for (List<Object> row : of(Table.DEALS).values()) {
            Values v = new Values(Table.DEALS, row);
            Deal d = new Deal(v.required("id"), v.required("request_id"), v.required("listing_id"),
                    v.required("buyer_username"), v.required("seller_username"), v.choice("deal_type", DealType.class),
                    v.money("agreed_price"), v.time("start_date"), v.time("due_date"));
            d.setCompletedDate(v.time("completed_date"));
            d.setStatus(v.choice("status", DealStatus.class));
            d.setReminderSent(v.flag("reminder_sent"));
            t.deals.put(d.getId(), d);
        }

        for (List<Object> row : of(Table.REVIEWS).values()) {
            Values v = new Values(Table.REVIEWS, row);
            Review r = new Review(v.required("id"), v.required("deal_id"), v.required("listing_id"),
                    v.required("buyer_username"), v.required("seller_username"), Math.toIntExact(v.integer("stars")),
                    v.text("comment"), v.time("created_at"));
            r.setSellerReply(v.text("seller_reply"), v.time("seller_reply_at"));
            r.setFlag(v.flag("flagged"), v.text("flag_reason"));
            r.setHidden(v.flag("hidden"));
            t.reviews.put(r.getId(), r);
        }

        for (List<Object> row : of(Table.CHAT_THREADS).values()) {
            Values v = new Values(Table.CHAT_THREADS, row);
            ChatThread th = new ChatThread(v.required("id"), v.required("listing_id"), v.required("buyer_username"),
                    v.required("seller_username"), v.time("started_at"));
            t.threads.put(th.getId(), th);
        }

        for (List<Object> row : of(Table.CHAT_MESSAGES).values()) {
            Values v = new Values(Table.CHAT_MESSAGES, row);
            ChatMessage m = new ChatMessage(v.required("id"), v.required("thread_id"), v.required("sender_username"),
                    v.text("content"), v.time("sent_at"), v.text("request_id"));
            m.setRead(v.flag("is_read"));
            t.messages.put(m.getId(), m);
        }

        for (List<Object> row : of(Table.NOTIFICATIONS).values()) {
            Values v = new Values(Table.NOTIFICATIONS, row);
            Notification n = new Notification(v.required("id"), v.required("recipient_username"),
                    v.choice("category", NotificationCategory.class), v.text("title"), v.text("message"),
                    v.time("created_at"), v.choice("related_type", RelatedType.class), v.text("related_id"));
            n.setRead(v.flag("is_read"));
            t.notifications.put(n.getId(), n);
        }

        for (List<Object> row : of(Table.LISTING_REPORTS).values()) {
            Values v = new Values(Table.LISTING_REPORTS, row);
            ListingReport p = new ListingReport(v.required("id"), v.required("listing_id"),
                    v.required("reporter_username"), v.text("reason"), v.time("reported_at"));
            p.setStatus(v.choice("status", ReportStatus.class));
            t.reports.put(p.getId(), p);
        }

        for (List<Object> row : of(Table.ID_COUNTERS).values()) {
            Values v = new Values(Table.ID_COUNTERS, row);
            t.idCounters.put(v.required("prefix"), v.integer("last_value"));
        }
        return t;
    }

    /**
     * The values of a list kept in a child table (a seller's meet-up places, a listing's photos), by
     * the key of the record they belong to and in the order of their {@code position} column.
     */
    private <T> Map<String, List<T>> children(Table table, String parentColumn, java.util.function.Function<Values, T> value) {
        Map<String, TreeMap<Long, T>> byParent = new HashMap<>();
        for (List<Object> row : of(table).values()) {
            Values v = new Values(table, row);
            byParent.computeIfAbsent(v.required(parentColumn), k -> new TreeMap<>()).put(v.integer("position"), value.apply(v));
        }
        Map<String, List<T>> lists = new HashMap<>();
        byParent.forEach((parent, inOrder) -> lists.put(parent, new ArrayList<>(inOrder.values())));
        return lists;
    }

    /** One row's values, read by column name and turned back into the model's types. */
    private record Values(Table table, List<Object> row) {
        private Object get(String column) { return row.get(table.column(column)); }

        String text(String column) { return (String) get(column); }

        String required(String column) {
            String v = text(column);
            if (v == null) throw new IllegalArgumentException(table.sqlName() + "." + column + " is empty");
            return v;
        }

        long integer(String column) {
            Object v = get(column);
            if (v == null) throw new IllegalArgumentException(table.sqlName() + "." + column + " is empty");
            return (Long) v;
        }

        boolean flag(String column) {
            long v = integer(column);
            if (v != 0 && v != 1) throw new IllegalArgumentException(table.sqlName() + "." + column + " is not 0 or 1");
            return v == 1;
        }

        LocalDateTime time(String column) {
            String v = text(column);
            return v == null ? null : LocalDateTime.parse(v);
        }

        BigDecimal money(String column) {
            String v = text(column);
            return v == null ? null : new BigDecimal(v);
        }

        Duration duration(String column) {
            String v = text(column);
            return v == null ? null : Duration.parse(v);
        }

        <E extends Enum<E>> E choice(String column, Class<E> type) {
            String v = text(column);
            return v == null ? null : Enum.valueOf(type, v);
        }
    }
}

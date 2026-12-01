package com.hkust.marketplace.services;

import com.hkust.marketplace.models.*;
import com.hkust.marketplace.security.AccessDeniedException;
import com.hkust.marketplace.security.Session;
import com.hkust.marketplace.utils.AppConfig;
import com.hkust.marketplace.utils.Format;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Deals created when a request is accepted: the buyer's My Deals / history (Tasks 1.6, 1.9),
 * the seller's view (Tasks 2.4, 2.8), the Admin's record (Task 3.5) and the Timer actor's
 * deadline processing — due-date reminders and auto-return (UC-B12).
 */
public final class DealService {
    private final Services s;

    DealService(Services s) { this.s = s; }

    // ================================================================ queries

    public List<Deal> forBuyer(Session buyer) {
        return s.store.read(() -> {
            Buyer me = s.guard.requireBuyer(buyer);
            return sorted(s.store.deals().values().stream().filter(d -> d.getBuyerUsername().equals(me.getUsername())).toList());
        });
    }

    public List<Deal> forSeller(Session seller) {
        return s.store.read(() -> {
            Seller me = s.guard.requireSeller(seller);
            return sorted(s.store.deals().values().stream().filter(d -> d.getSellerUsername().equals(me.getUsername())).toList());
        });
    }

    /**
     * Deal History filters (Task 1.9, UC-B10); null or blank fields mean "any". keyword is matched
     * against the item title, seller against the seller's username or name, and the date range
     * (both ends included) against the deal date: when the deal was completed or the item returned.
     */
    public record HistoryQuery(String keyword, Category category, String seller, LocalDate from, LocalDate to) {
        public static HistoryQuery all() { return new HistoryQuery(null, null, null, null, null); }
    }

    /**
     * The buyer's finished deals (completed, returned or auto-returned) matching every criterion,
     * most recent first. Throws ValidationException for an invalid date range.
     */
    public List<Deal> history(Session buyer, HistoryQuery q) {
        List<String> errors = new ArrayList<>();
        Search.dateRange(errors, q.from(), q.to());
        Validate.throwIfAny(errors);
        return s.store.read(() -> {
            Buyer me = s.guard.requireBuyer(buyer);
            String kw = Search.keyword(q.keyword());
            String seller = Search.keyword(q.seller());
            return s.store.deals().values().stream()
                    .filter(d -> d.getBuyerUsername().equals(me.getUsername()) && d.getStatus().isFinished())
                    .filter(d -> {
                        Listing l = s.store.listings().get(d.getListingId());
                        return Search.contains(l.getTitle(), kw) && (q.category() == null || l.getCategory() == q.category());
                    })
                    .filter(d -> Search.user(s, d.getSellerUsername(), seller))
                    .filter(d -> Search.within(d.getCompletedDate(), q.from(), q.to()))
                    .sorted(Comparator.comparing(Deal::getCompletedDate).reversed())
                    .toList();
        });
    }

    /** Every deal in the system, newest first (Task 3.5). */
    public List<Deal> all(Session admin) {
        return s.store.read(() -> {
            s.guard.requireAdmin(admin);
            return sorted(List.copyOf(s.store.deals().values()));
        });
    }

    /**
     * All Deals Record filters (Task 3.5, UC-A05); null or blank fields mean "any". keyword is
     * matched against the item title, buyer / seller against the username or name, and the date
     * range (both ends included) against the start date, when the request was accepted.
     */
    public record DealQuery(String keyword, DealType type, DealStatus status, String buyer, String seller,
                            LocalDate from, LocalDate to) {
        public static DealQuery all() { return new DealQuery(null, null, null, null, null, null, null); }
    }

    /** The deals matching every criterion, newest first. Throws ValidationException for an invalid date range. */
    public List<Deal> search(Session admin, DealQuery q) {
        List<String> errors = new ArrayList<>();
        Search.dateRange(errors, q.from(), q.to());
        Validate.throwIfAny(errors);
        return s.store.read(() -> {
            s.guard.requireAdmin(admin);
            String kw = Search.keyword(q.keyword());
            String buyer = Search.keyword(q.buyer());
            String seller = Search.keyword(q.seller());
            return sorted(s.store.deals().values().stream()
                    .filter(d -> q.type() == null || d.getDealType() == q.type())
                    .filter(d -> q.status() == null || d.getStatus() == q.status())
                    .filter(d -> Search.within(d.getStartDate(), q.from(), q.to()))
                    .filter(d -> Search.contains(s.store.listings().get(d.getListingId()).getTitle(), kw))
                    .filter(d -> Search.user(s, d.getBuyerUsername(), buyer))
                    .filter(d -> Search.user(s, d.getSellerUsername(), seller))
                    .toList());
        });
    }

    public Deal get(Session session, String dealId) {
        return s.store.read(() -> {
            User me = s.guard.require(session);
            Deal d = s.store.deals().get(dealId);
            if (d == null) throw new ServiceException("This deal no longer exists.");
            if (me.getRole() != UserRole.ADMIN && !d.getBuyerUsername().equals(me.getUsername())
                    && !d.getSellerUsername().equals(me.getUsername())) {
                throw new AccessDeniedException("You cannot view this deal.");
            }
            return d;
        });
    }

    /** The deal's listing title (listings are never hard-deleted, so it always exists). */
    public String listingTitle(Deal d) {
        return s.store.read(() -> s.store.listings().get(d.getListingId()).getTitle());
    }

    private static List<Deal> sorted(List<Deal> deals) {
        return deals.stream().sorted(Comparator.comparing(Deal::getStartDate).reversed()).toList();
    }

    // ================================================================ buyer actions (Task 1.6)

    /**
     * The buyer returns a borrowed item before its due date; the listing becomes Live again. A
     * borrowing accepted for a later start can be returned only once its period has started:
     * before that the buyer does not have the item, and a return would end the deal before it began.
     */
    public void returnItem(Session buyer, String dealId) {
        s.store.write(() -> {
            Deal d = ownDeal(buyer, dealId);
            if (d.getDealType() != DealType.BORROW) throw new ServiceException("Only borrowed items can be returned.");
            if (d.getStatus() == DealStatus.AUTO_RETURNED) {
                throw new ServiceException("This item was already returned automatically at its due date.");
            }
            if (d.getStatus() != DealStatus.IN_PROGRESS) throw new ServiceException("This deal is no longer in progress.");
            if (!hasStarted(d)) {
                throw new ServiceException("This borrowing starts on " + Format.dateTimeSeconds(d.getStartDate())
                        + ". You can return the item once the borrowing period has started.");
            }
            finish(d, DealStatus.RETURNED, s.now(), "returned", "Item returned");
        });
    }

    /** True once the deal's start date has come (a borrowing may be accepted for a later start). */
    public boolean hasStarted(Deal d) {
        return !s.now().isBefore(d.getStartDate());
    }

    /** The buyer confirms a purchased or claimed item was received; the listing becomes Sold / Given. */
    public void complete(Session buyer, String dealId) {
        s.store.write(() -> {
            Deal d = ownDeal(buyer, dealId);
            if (d.getDealType() == DealType.BORROW) throw new ServiceException("Borrowed items are returned, not completed.");
            if (d.getStatus() != DealStatus.IN_PROGRESS) throw new ServiceException("This deal is no longer in progress.");
            finish(d, DealStatus.COMPLETED, s.now(), "marked as complete", "Deal completed");
        });
    }

    private Deal ownDeal(Session buyer, String dealId) {
        Buyer me = s.guard.requireBuyer(buyer);
        Deal d = s.store.deals().get(dealId);
        if (d == null || !d.getBuyerUsername().equals(me.getUsername())) throw new ServiceException("Deal not found.");
        return d;
    }

    // ================================================================ Timer actor (UC-B12)

    /**
     * Sends due-date reminders, auto-returns expired borrowings and closes borrow requests that
     * can no longer lead to a deal. Called periodically by DeadlineScheduler. Returns true if
     * anything changed (so open screens can refresh).
     */
    public boolean processDeadlines() {
        LocalDateTime now = s.now();
        boolean due = s.store.read(() -> s.store.deals().values().stream().anyMatch(d -> needsAction(d, now))
                || s.requests().hasExpiredBorrowRequests(now));
        if (!due) return false;
        s.store.write(() -> {
            s.store.deals().values().stream().filter(d -> needsAction(d, now)).toList().forEach(d -> {
                String title = s.store.listings().get(d.getListingId()).getTitle();
                if (!now.isBefore(d.getDueDate())) {
                    finish(d, DealStatus.AUTO_RETURNED, d.getDueDate(), "was returned automatically at its due date",
                            "Item auto-returned");
                    s.notifications().send(d.getBuyerUsername(), NotificationCategory.REMINDER, "Item auto-returned",
                            "Your borrowing period for \"" + title + "\" ended and the item was marked as returned.",
                            RelatedType.DEAL, d.getId());
                } else {
                    d.setReminderSent(true);
                    s.notifications().send(d.getBuyerUsername(), NotificationCategory.REMINDER, "Borrowing due soon",
                            "\"" + title + "\" is due back on " + Format.dateTimeSeconds(d.getDueDate()) + ".",
                            RelatedType.DEAL, d.getId());
                }
            });
            s.requests().expireBorrowRequests(now);
        });
        return true;
    }

    private static boolean needsAction(Deal d, LocalDateTime now) {
        return needsAction(d, now, AppConfig.REMINDER_WINDOW);
    }

    /**
     * A borrowing is auto-returned at its due date. Its reminder is sent once it is within
     * {@code reminderWindow} of the due date, but never before the borrowing has started (a
     * borrowing shorter than the window is reminded when it starts).
     */
    static boolean needsAction(Deal d, LocalDateTime now, Duration reminderWindow) {
        if (d.getDealType() != DealType.BORROW || d.getStatus() != DealStatus.IN_PROGRESS) return false;
        return !now.isBefore(d.getDueDate())
                || !d.isReminderSent() && !now.isBefore(d.getStartDate())
                && !now.isBefore(d.getDueDate().minus(reminderWindow));
    }

    // ================================================================ internal (inside a write)

    /** Creates the deal for an accepted request and updates the listing status. */
    Deal createDeal(DealRequest r, Listing l, BigDecimal price, LocalDateTime start, LocalDateTime end) {
        DealType type = DealType.forListing(l.getListingType());
        LocalDateTime now = s.now();
        LocalDateTime startDate = now, dueDate = null;
        if (type == DealType.BORROW) {
            startDate = start.isAfter(now) ? start : now;           // a start entered as "now" may have passed
            dueDate = startDate.plus(Duration.between(start, end)); // keep the agreed length
        }
        Deal d = new Deal(s.store.nextId("D"), r.getId(), l.getId(), r.getBuyerUsername(), l.getSellerUsername(),
                type, price, startDate, dueDate);
        s.store.deals().put(d.getId(), d);
        l.setStatus(type == DealType.BORROW ? ListingStatus.LENT : ListingStatus.RESERVED);
        return d;
    }

    private void finish(Deal d, DealStatus status, LocalDateTime when, String what, String title) {
        Listing l = s.store.listings().get(d.getListingId());
        d.setStatus(status);
        d.setCompletedDate(when);
        if (l.getStatus() == ListingStatus.LENT || l.getStatus() == ListingStatus.RESERVED) {
            l.setStatus(switch (d.getDealType()) {
                case BORROW -> ListingStatus.LIVE;  // can be borrowed again
                case PURCHASE -> ListingStatus.SOLD;
                case GIVEAWAY -> ListingStatus.GIVEN;
            });
        }
        String buyer = s.users().displayName(d.getBuyerUsername());
        String text = status == DealStatus.AUTO_RETURNED
                ? "\"" + l.getTitle() + "\" borrowed by " + buyer + " " + what + "."
                : buyer + " " + what + " \"" + l.getTitle() + "\".";
        s.notifications().send(d.getSellerUsername(), NotificationCategory.DEAL, title, text, RelatedType.DEAL, d.getId());
    }
}

package com.hkust.marketplace.services;

import com.hkust.marketplace.models.*;
import com.hkust.marketplace.security.Session;
import com.hkust.marketplace.utils.AppConfig;
import com.hkust.marketplace.utils.Format;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Stream;

/**
 * Listings: the seller's My Listings (Tasks 2.3, 2.4), the buyer's marketplace (Tasks 1.3, 1.4)
 * and the Admin's review and moderation (Tasks 3.2, 3.7).
 */
public final class ListingService {
    private final Services s;

    ListingService(Services s) { this.s = s; }

    /** Sort orders of the Browse Marketplace screen (UC-B03 SORT). */
    public enum Sort implements Labelled {
        NEWEST("Newest first"), PRICE_LOW_HIGH("Price: low to high"), PRICE_HIGH_LOW("Price: high to low");

        private final String label;

        Sort(String label) { this.label = label; }

        @Override public String label() { return label; }
    }

    /** Browse criteria; null fields mean "any". */
    public record BrowseQuery(String keyword, Category category, ListingType type, BigDecimal minPrice,
                              BigDecimal maxPrice, ItemCondition condition, Sort sort) {
        public static BrowseQuery all() { return new BrowseQuery(null, null, null, null, null, null, Sort.NEWEST); }
    }

    // ================================================================ validation (UC-S09)

    /** Every problem with a draft; empty when valid. Screens may call this to highlight fields. */
    public static List<String> validate(ListingDraft d) {
        List<String> errors = new ArrayList<>();
        if (d.type() == null) errors.add("Listing type is required.");
        Validate.required(errors, d.title(), "Item name", AppConfig.TITLE_MAX);
        Validate.required(errors, d.description(), "Description", AppConfig.DESCRIPTION_MAX);
        if (d.category() == null) errors.add("Category is required.");
        if (d.condition() == null) errors.add("Condition is required.");
        if (d.meetupLocation() == null) errors.add("Meet-up location is required.");
        if (d.type() == ListingType.SELL) Validate.price(errors, d.price(), "Price");
        if (d.type() == ListingType.LEND) {
            Duration dur = d.lendingDuration();
            if (dur == null) errors.add("Lending duration is required.");
            else if (dur.compareTo(AppConfig.MIN_BORROW) < 0)
                errors.add("Lending duration must be at least " + Format.duration(AppConfig.MIN_BORROW) + ".");
            else if (dur.compareTo(AppConfig.MAX_LENDING) > 0)
                errors.add("Lending duration cannot exceed " + Format.duration(AppConfig.MAX_LENDING) + ".");
        }
        PhotoStorage.validate(errors, d.photos());
        return errors;
    }

    private void apply(Listing l, ListingDraft d) {
        // Photos first: if copying them fails, the listing has not been changed at all.
        List<Photo> photos = PhotoStorage.store(s.photoDir(), l.getId(), d.photos());
        l.setListingType(d.type());
        l.setTitle(d.title().trim());
        l.setDescription(d.description().trim());
        l.setCategory(d.category());
        l.setCondition(d.condition());
        l.setPrice(d.type() == ListingType.SELL ? d.price().setScale(2, java.math.RoundingMode.UNNECESSARY) : null);
        l.setLendingDuration(d.type() == ListingType.LEND ? d.lendingDuration() : null);
        l.setMeetupLocation(d.meetupLocation());
        l.setPhotos(photos);
    }

    // ================================================================ seller (Tasks 2.3, 2.4)

    /** The seller's listings (not deleted), most recently submitted first. */
    public List<Listing> myListings(Session seller) {
        return s.store.read(() -> {
            Seller me = s.guard.requireSeller(seller);
            return s.store.listings().values().stream()
                    .filter(l -> l.getSellerUsername().equals(me.getUsername()) && l.getStatus() != ListingStatus.DELETED)
                    .sorted(Comparator.comparing(Listing::getSubmittedAt).reversed())
                    .toList();
        });
    }

    /** Posts a new listing with status Pending Review and notifies the Admin. */
    public Listing create(Session seller, ListingDraft draft) {
        Validate.throwIfAny(validate(draft));
        return s.store.write(() -> {
            Seller me = s.guard.requireSeller(seller);
            Listing l = new Listing(s.store.nextId("L"), me.getUsername());
            apply(l, draft);
            l.setStatus(ListingStatus.PENDING_REVIEW);
            l.setSubmittedAt(s.now());
            s.store.listings().put(l.getId(), l);
            s.notifications().sendToAdmins(NotificationCategory.LISTING, "New listing awaiting review",
                    me.getFullName() + " submitted \"" + l.getTitle() + "\" for review.", RelatedType.LISTING, l.getId());
            return l;
        });
    }

    /** Number of open requests that modifying or deleting the listing would cancel (for the confirm dialog). */
    public int openRequestCount(Session seller, String listingId) {
        return s.store.read(() -> {
            Seller me = s.guard.requireSeller(seller);
            s.guard.requireOwnListing(me, listingId);
            return (int) s.requests().openRequests(listingId).count();
        });
    }

    /**
     * Modifies a listing: it goes back to Pending Review, open requests are cancelled and their
     * buyers notified. Refused for Reserved / Lent / Sold / Given listings.
     */
    public Listing update(Session seller, String listingId, ListingDraft draft) {
        Validate.throwIfAny(validate(draft));
        return s.store.write(() -> {
            Seller me = s.guard.requireSeller(seller);
            Listing l = s.guard.requireOwnListing(me, listingId);
            requireEditable(l);
            s.requests().cancelOpenRequests(l, "the seller modified the listing");
            apply(l, draft);
            l.setStatus(ListingStatus.PENDING_REVIEW);
            l.setSubmittedAt(s.now());
            l.setPostedAt(null);
            l.setRejectionReason(null);
            s.notifications().sendToAdmins(NotificationCategory.LISTING, "Modified listing awaiting review",
                    me.getFullName() + " modified \"" + l.getTitle() + "\"; it needs to be reviewed again.",
                    RelatedType.LISTING, l.getId());
            return l;
        });
    }

    /**
     * Soft-deletes a listing (kept for deal and chat history); open requests are cancelled and
     * open reports on it resolved, since it is no longer on the marketplace.
     */
    public void delete(Session seller, String listingId) {
        s.store.write(() -> {
            Seller me = s.guard.requireSeller(seller);
            Listing l = s.guard.requireOwnListing(me, listingId);
            requireEditable(l);
            s.requests().cancelOpenRequests(l, "the seller deleted the listing");
            l.setStatus(ListingStatus.DELETED);
            s.reports().resolveAll(l.getId());
        });
    }

    private static void requireEditable(Listing l) {
        if (l.getStatus().isLocked()) {
            throw new ServiceException("This listing is " + l.getStatus().label().toLowerCase()
                    + "; a listing with an accepted or completed deal cannot be modified or deleted.");
        }
    }

    // ================================================================ any user

    /**
     * One listing for its detail page. Buyers see live listings of active sellers and any
     * listing they have a request or deal on; sellers see their own; the Admin sees all.
     */
    public Listing get(Session session, String listingId) {
        return s.store.read(() -> {
            User me = s.guard.require(session);
            Listing l = s.store.listings().get(listingId);
            if (l == null || !canSee(me, l)) throw new ServiceException("This listing is no longer available.");
            return l;
        });
    }

    private boolean canSee(User me, Listing l) {
        return switch (me.getRole()) {
            case ADMIN -> true;
            case SELLER -> l.getSellerUsername().equals(me.getUsername());
            case BUYER -> isOnMarketplace(l)
                    || s.store.requests().values().stream().anyMatch(r -> r.getListingId().equals(l.getId())
                    && r.getBuyerUsername().equals(me.getUsername()));
        };
    }

    /** A listing's title, for showing reviews and deals (listings are never hard-deleted). */
    public String title(String listingId) {
        return s.store.read(() -> Optional.ofNullable(s.store.listings().get(listingId)).map(Listing::getTitle).orElse("—"));
    }

    /**
     * A buyer opening a listing's detail page counts one view (technical requirement; UC-B04 step 4;
     * the seller's statistics in Task 2.8). Only a listing the buyer may open counts, so reaching a
     * listing that is pending, removed or hidden changes nothing. Sellers and the Admin looking at a
     * listing are not buyers' views and cannot call this.
     */
    public void recordView(Session buyer, String listingId) {
        s.store.write(() -> {
            Buyer me = s.guard.requireBuyer(buyer);
            Listing l = s.store.listings().get(listingId);
            if (l != null && canSee(me, l)) l.incrementViewCount();
        });
    }

    /**
     * Availability text for a listing: Available, Claim Pending, Reserved, Lent until ..., etc. A
     * live listing whose seller is not active is hidden from buyers, so the Admin sees it as such.
     */
    public String availability(Listing l) {
        return s.store.read(() -> switch (l.getStatus()) {
            case LIVE -> !sellerActive(l) ? "Hidden: seller inactive"
                    : s.requests().hasPendingClaim(l.getId()) ? "Claim Pending" : "Available";
            case LENT -> s.store.deals().values().stream()
                    .filter(d -> d.getListingId().equals(l.getId()) && d.getStatus() == DealStatus.IN_PROGRESS)
                    .findFirst().map(d -> "Lent until " + Format.dateTimeSeconds(d.getDueDate())).orElse("Lent");
            default -> l.getStatus().label();
        });
    }

    /** True if a buyer can currently make a request on the listing. */
    public boolean isAvailable(Listing l) {
        return s.store.read(() -> l.getStatus() == ListingStatus.LIVE && sellerActive(l)
                && !s.requests().hasPendingClaim(l.getId()));
    }

    // ================================================================ buyer (Task 1.3)

    /** Live marketplace listings matching the query (Live, Reserved or Lent; active sellers only). */
    public List<Listing> browse(Session buyer, BrowseQuery q) {
        // UC-B03 A3: Invalid Price Range
        if (q.minPrice() != null && q.minPrice().signum() < 0 || q.maxPrice() != null && q.maxPrice().signum() < 0) {
            throw new ValidationException("The price range is invalid: prices cannot be negative.");
        }
        if (q.minPrice() != null && q.maxPrice() != null && q.minPrice().compareTo(q.maxPrice()) > 0) {
            throw new ValidationException("The price range is invalid: the minimum price is greater than the maximum price.");
        }
        return s.store.read(() -> {
            s.guard.requireBuyer(buyer);
            String kw = q.keyword() == null ? "" : q.keyword().trim().toLowerCase(Locale.ROOT);
            boolean priceFilter = q.minPrice() != null || q.maxPrice() != null;
            Stream<Listing> st = s.store.listings().values().stream()
                    .filter(this::isOnMarketplace)
                    .filter(l -> kw.isEmpty() || l.getTitle().toLowerCase(Locale.ROOT).contains(kw)
                            || l.getDescription().toLowerCase(Locale.ROOT).contains(kw))
                    .filter(l -> q.category() == null || l.getCategory() == q.category())
                    .filter(l -> q.type() == null || l.getListingType() == q.type())
                    .filter(l -> q.condition() == null || l.getCondition() == q.condition())
                    .filter(l -> !priceFilter || l.getPrice() != null
                            && (q.minPrice() == null || l.getPrice().compareTo(q.minPrice()) >= 0)
                            && (q.maxPrice() == null || l.getPrice().compareTo(q.maxPrice()) <= 0));
            Comparator<Listing> newest = Comparator.comparing(Listing::getPostedAt).reversed();
            Comparator<Listing> byPrice = Comparator.comparing(Listing::getPrice,
                    Comparator.nullsLast(Comparator.naturalOrder()));
            Comparator<Listing> order = switch (q.sort() == null ? Sort.NEWEST : q.sort()) {
                case NEWEST -> newest;
                case PRICE_LOW_HIGH -> byPrice;
                case PRICE_HIGH_LOW -> Comparator.comparing(Listing::getPrice,
                        Comparator.nullsLast(Comparator.<BigDecimal>reverseOrder()));
            };
            return st.sorted(order).toList();
        });
    }

    /** A seller's listings on the marketplace (live, reserved or lent), newest first: their public profile. */
    public List<Listing> sellerListings(Session buyer, String sellerUsername) {
        return s.store.read(() -> {
            s.guard.requireBuyer(buyer);
            return s.store.listings().values().stream()
                    .filter(l -> l.getSellerUsername().equals(sellerUsername) && isOnMarketplace(l))
                    .sorted(Comparator.comparing(Listing::getPostedAt).reversed())
                    .toList();
        });
    }

    /** Live, Reserved or Lent, posted, and its seller is active: what buyers see on the marketplace. */
    private boolean isOnMarketplace(Listing l) {
        ListingStatus st = l.getStatus();
        return (st == ListingStatus.LIVE || st == ListingStatus.RESERVED || st == ListingStatus.LENT)
                && l.getPostedAt() != null && sellerActive(l);
    }

    boolean sellerActive(Listing l) {
        return s.store.user(l.getSellerUsername()).map(User::isActive).orElse(false);
    }

    // ================================================================ admin (Tasks 3.2, 3.7)

    /** Listings awaiting review, oldest first. */
    public List<Listing> pendingReview(Session admin) {
        return s.store.read(() -> {
            s.guard.requireAdmin(admin);
            return s.store.listings().values().stream()
                    .filter(l -> l.getStatus() == ListingStatus.PENDING_REVIEW)
                    .sorted(Comparator.comparing(Listing::getSubmittedAt)).toList();
        });
    }

    /** Every listing, any status (deleted ones included, for oversight), newest first. */
    public List<Listing> allListings(Session admin) {
        return searchAll(admin, AdminListingQuery.all());
    }

    /** Manage All Listings filters (Task 3.7); null or blank fields mean "any". */
    public record AdminListingQuery(String keyword, ListingStatus status, ListingType type, boolean reportedOnly) {
        public static AdminListingQuery all() { return new AdminListingQuery(null, null, null, false); }
    }

    /**
     * Every listing matching the filters, whatever its status, most recently submitted first. The
     * keyword is matched against the title, the description and the seller's username and name;
     * reportedOnly keeps the listings with at least one open report.
     */
    public List<Listing> searchAll(Session admin, AdminListingQuery q) {
        return s.store.read(() -> {
            s.guard.requireAdmin(admin);
            String kw = Search.keyword(q.keyword());
            return s.store.listings().values().stream()
                    .filter(l -> q.status() == null || l.getStatus() == q.status())
                    .filter(l -> q.type() == null || l.getListingType() == q.type())
                    .filter(l -> !q.reportedOnly() || s.reports().openCount(l.getId()) > 0)
                    .filter(l -> Search.contains(l.getTitle(), kw) || Search.contains(l.getDescription(), kw)
                            || Search.user(s, l.getSellerUsername(), kw))
                    .sorted(Comparator.comparing(Listing::getSubmittedAt).reversed())
                    .toList();
        });
    }

    /** Open requests on any listing, for the Admin's confirmation dialogs and listing details. */
    public int adminOpenRequestCount(Session admin, String listingId) {
        return s.store.read(() -> {
            s.guard.requireAdmin(admin);
            return (int) s.requests().openRequests(listingId).count();
        });
    }

    public void approve(Session admin, String listingId) {
        s.store.write(() -> {
            s.guard.requireAdmin(admin);
            Listing l = pending(listingId);
            l.setStatus(ListingStatus.LIVE);
            l.setPostedAt(s.now());
            s.notifications().send(l.getSellerUsername(), NotificationCategory.LISTING, "Listing approved",
                    "\"" + l.getTitle() + "\" is now live on the marketplace.", RelatedType.LISTING, l.getId());
        });
    }

    public void reject(Session admin, String listingId, String reason) {
        List<String> errors = new ArrayList<>();
        String why = Validate.required(errors, reason, "A reason", AppConfig.REASON_MAX);
        s.store.write(() -> {
            s.guard.requireAdmin(admin);
            Listing l = pending(listingId);
            Validate.throwIfAny(errors);
            l.setStatus(ListingStatus.REJECTED);
            l.setRejectionReason(why);
            s.notifications().send(l.getSellerUsername(), NotificationCategory.LISTING, "Listing rejected",
                    "\"" + l.getTitle() + "\" was rejected. Reason: " + why, RelatedType.LISTING, l.getId());
        });
    }

    private Listing pending(String listingId) {
        Listing l = s.store.listings().get(listingId);
        if (l == null || l.getStatus() != ListingStatus.PENDING_REVIEW) {
            throw new ServiceException("This submission is no longer pending review.");
        }
        return l;
    }

    /** Why the Admin cannot remove the listing now, or empty if they can (remove checks it again). */
    public Optional<String> removalRefusal(Session admin, String listingId) {
        return s.store.read(() -> {
            s.guard.requireAdmin(admin);
            return removalRefusal(s.store.listings().get(listingId));
        });
    }

    /**
     * A removed or deleted listing cannot be removed again, and a lent one only while its borrowing
     * has not started: once it has, the buyer may have the item, which must come back first.
     */
    private Optional<String> removalRefusal(Listing l) {
        if (l == null || l.getStatus() == ListingStatus.REMOVED || l.getStatus() == ListingStatus.DELETED) {
            return Optional.of("This listing has already been removed.");
        }
        LocalDateTime now = s.now();
        boolean lentOut = l.getStatus() == ListingStatus.LENT && s.store.deals().values().stream()
                .anyMatch(d -> d.getListingId().equals(l.getId()) && d.getStatus() == DealStatus.IN_PROGRESS
                        && !now.isBefore(d.getStartDate()));
        return lentOut ? Optional.of("A lent listing can be removed only after the item has been returned.") : Optional.empty();
    }

    /**
     * Takes down a listing with a reason: status Removed, open requests and any deal in progress
     * (Reserved, or a borrowing that has not started yet) cancelled; the seller and only the buyers
     * with an open request or deal on it are notified.
     */
    public void remove(Session admin, String listingId, String reason) {
        List<String> errors = new ArrayList<>();
        String why = Validate.required(errors, reason, "A reason", AppConfig.REASON_MAX);
        s.store.write(() -> {
            s.guard.requireAdmin(admin);
            Listing l = s.store.listings().get(listingId);
            removalRefusal(l).ifPresent(refusal -> { throw new ServiceException(refusal); });
            Validate.throwIfAny(errors);
            s.requests().cancelOpenRequests(l, "the listing was removed by the administrator");
            s.store.deals().values().stream()
                    .filter(d -> d.getListingId().equals(l.getId()) && d.getStatus() == DealStatus.IN_PROGRESS)
                    .forEach(d -> {
                        d.setStatus(DealStatus.CANCELLED);
                        d.setCompletedDate(s.now());
                        s.notifications().send(d.getBuyerUsername(), NotificationCategory.LISTING, "Listing removed",
                                "Your deal on \"" + l.getTitle() + "\" was cancelled because the administrator removed "
                                        + "the listing. Reason: " + why, RelatedType.DEAL, d.getId());
                    });
            l.setStatus(ListingStatus.REMOVED);
            l.setRemovalReason(why);
            s.reports().resolveAll(l.getId());
            s.notifications().send(l.getSellerUsername(), NotificationCategory.LISTING, "Listing removed",
                    "The administrator removed \"" + l.getTitle() + "\". Reason: " + why, RelatedType.LISTING, l.getId());
        });
    }

    /** Admin adds a listing on behalf of an active seller; it goes live immediately. */
    public Listing adminCreate(Session admin, String sellerUsername, ListingDraft draft) {
        Validate.throwIfAny(validate(draft));
        return s.store.write(() -> {
            s.guard.requireAdmin(admin);
            User seller = s.store.user(sellerUsername).orElse(null);
            if (!(seller instanceof Seller) || !seller.isActive()) {
                throw new ServiceException("A listing can only be added for an active seller.");
            }
            Listing l = new Listing(s.store.nextId("L"), seller.getUsername());
            apply(l, draft);
            l.setStatus(ListingStatus.LIVE);
            l.setSubmittedAt(s.now());
            l.setPostedAt(s.now());
            s.store.listings().put(l.getId(), l);
            s.notifications().send(seller.getUsername(), NotificationCategory.LISTING, "Listing added by admin",
                    "The administrator posted \"" + l.getTitle() + "\" on your behalf.", RelatedType.LISTING, l.getId());
            return l;
        });
    }

    /**
     * Admin modifies any listing; its status is unchanged and the seller is notified. The type
     * cannot change once the listing has had a deal (of any outcome, a returned borrowing
     * included), so its history keeps matching it; changing it cancels the open requests.
     */
    public Listing adminUpdate(Session admin, String listingId, ListingDraft draft) {
        Validate.throwIfAny(validate(draft));
        return s.store.write(() -> {
            s.guard.requireAdmin(admin);
            Listing l = s.store.listings().get(listingId);
            if (l == null || l.getStatus() == ListingStatus.DELETED) throw new ServiceException("This listing no longer exists.");
            boolean typeChanged = l.getListingType() != draft.type();
            if (typeChanged && s.store.deals().values().stream().anyMatch(d -> d.getListingId().equals(l.getId()))) {
                throw new ServiceException("The listing type cannot be changed once a deal exists.");
            }
            if (typeChanged) {
                s.requests().cancelOpenRequests(l, "the administrator changed the listing type");
            }
            apply(l, draft);
            s.notifications().send(l.getSellerUsername(), NotificationCategory.LISTING, "Listing modified by admin",
                    "The administrator modified \"" + l.getTitle() + "\".", RelatedType.LISTING, l.getId());
            return l;
        });
    }
}

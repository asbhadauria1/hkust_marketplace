package com.hkust.marketplace.services;

import com.hkust.marketplace.models.*;
import com.hkust.marketplace.security.AccessDeniedException;
import com.hkust.marketplace.security.Session;
import com.hkust.marketplace.utils.AppConfig;

import java.time.LocalDate;
import java.util.*;

/**
 * Ratings and reviews: buyers rate sellers after a finished deal (Task 1.10), sellers reply to
 * or flag reviews (Task 2.9), and the Admin hides inappropriate ones (Task 3.8). A seller's
 * average rating counts only reviews that are not hidden.
 */
public final class ReviewService {
    private final Services s;

    ReviewService(Services s) { this.s = s; }

    /** Rates the seller of a finished deal (one review per deal). */
    public Review submit(Session buyer, String dealId, int stars, String comment) {
        List<String> errors = new ArrayList<>();
        if (stars < 1 || stars > 5) errors.add("Please choose a rating from 1 to 5 stars.");
        String text = Validate.required(errors, comment, "A written review", AppConfig.MESSAGE_MAX);
        return s.store.write(() -> {
            Buyer me = s.guard.requireBuyer(buyer);
            Deal d = s.store.deals().get(dealId);
            if (d == null || !d.getBuyerUsername().equals(me.getUsername())) throw new ServiceException("Deal not found.");
            if (!d.getStatus().isFinished()) throw new ServiceException("You can rate the seller once the deal is finished.");
            if (forDealInternal(dealId).isPresent()) throw new ServiceException("You have already rated this deal.");
            Validate.throwIfAny(errors);
            Review r = new Review(s.store.nextId("V"), d.getId(), d.getListingId(), me.getUsername(),
                    d.getSellerUsername(), stars, text, s.now());
            s.store.reviews().put(r.getId(), r);
            s.notifications().send(d.getSellerUsername(), NotificationCategory.REVIEW, "New rating received",
                    me.getFullName() + " rated you " + stars + "★ for \"" + s.store.listings().get(d.getListingId()).getTitle()
                            + "\".", RelatedType.REVIEW, r.getId());
            return r;
        });
    }

    /**
     * The rating given for a deal, for the deal's buyer (even when hidden: they still see what
     * they wrote), its seller (unless hidden) and the Admin. Anyone else is refused.
     */
    public Optional<Review> forDeal(Session session, String dealId) {
        return s.store.read(() -> {
            User me = s.guard.require(session);
            Deal d = s.store.deals().get(dealId);
            if (d == null) return Optional.<Review>empty();
            boolean admin = me.getRole() == UserRole.ADMIN;
            boolean buyer = d.getBuyerUsername().equals(me.getUsername());
            if (!admin && !buyer && !d.getSellerUsername().equals(me.getUsername())) {
                throw new AccessDeniedException("You cannot view this deal.");
            }
            return forDealInternal(dealId).filter(r -> admin || buyer || !r.isHidden());
        });
    }

    private Optional<Review> forDealInternal(String dealId) {
        return s.store.reviews().values().stream().filter(r -> r.getDealId().equals(dealId)).findFirst();
    }

    /**
     * One of the buyer's own reviews, hidden ones included (the buyer still sees what they wrote),
     * e.g. to open it from a notification about a seller's reply or a moderation decision.
     */
    public Review own(Session buyer, String reviewId) {
        return s.store.read(() -> {
            Buyer me = s.guard.requireBuyer(buyer);
            Review r = s.store.reviews().get(reviewId);
            if (r == null || !r.getBuyerUsername().equals(me.getUsername())) throw new ServiceException("This review no longer exists.");
            return r;
        });
    }

    /** A seller's visible reviews, newest first — shown to all users. */
    public List<Review> visibleForSeller(String sellerUsername) {
        return s.store.read(() -> s.store.reviews().values().stream()
                .filter(r -> r.getSellerUsername().equals(sellerUsername) && !r.isHidden())
                .sorted(Comparator.comparing(Review::getCreatedAt).reversed()).toList());
    }

    /** Mean stars of the seller's non-hidden reviews; empty when there are none. */
    public OptionalDouble averageRating(String sellerUsername) {
        return s.store.read(() -> s.store.reviews().values().stream()
                .filter(r -> r.getSellerUsername().equals(sellerUsername) && !r.isHidden())
                .mapToInt(Review::getStars).average());
    }

    public long ratingCount(String sellerUsername) {
        return s.store.read(() -> s.store.reviews().values().stream()
                .filter(r -> r.getSellerUsername().equals(sellerUsername) && !r.isHidden()).count());
    }

    /** One reply per review; sent to the buyer as a notification. */
    public void reply(Session seller, String reviewId, String text) {
        List<String> errors = new ArrayList<>();
        String reply = Validate.required(errors, text, "Reply", AppConfig.REPLY_MAX);
        s.store.write(() -> {
            Review r = ownReview(seller, reviewId);
            if (r.getSellerReply() != null) throw new ServiceException("You have already replied to this review.");
            Validate.throwIfAny(errors);
            r.setSellerReply(reply, s.now());
            s.notifications().send(r.getBuyerUsername(), NotificationCategory.REVIEW, "Seller replied to your review",
                    s.users().displayName(r.getSellerUsername()) + " replied: " + reply, RelatedType.REVIEW, r.getId());
        });
    }

    /**
     * Flags a review as inappropriate for the Admin to moderate. A review is flagged once: after
     * the Admin has decided (kept it visible or hidden it), it cannot be flagged again. The flag
     * reason is kept after that decision, which is how a reviewed flag is told apart.
     */
    public void flag(Session seller, String reviewId, String reason) {
        List<String> errors = new ArrayList<>();
        String why = Validate.required(errors, reason, "A reason", AppConfig.REASON_MAX);
        s.store.write(() -> {
            Review r = ownReview(seller, reviewId);
            if (r.isFlagged()) throw new ServiceException("This review is already awaiting moderation.");
            if (wasFlagged(r)) {
                throw new ServiceException("You have already flagged this review and the administrator has decided on it. "
                        + "A review can be flagged once.");
            }
            Validate.throwIfAny(errors);
            r.setFlag(true, why);
            s.notifications().sendToAdmins(NotificationCategory.REVIEW, "Review flagged",
                    s.users().displayName(r.getSellerUsername()) + " flagged a review by @" + r.getBuyerUsername()
                            + ". Reason: " + why, RelatedType.REVIEW, r.getId());
        });
    }

    /** True once the seller has flagged the review, whether or not the Admin has decided on it yet. */
    public static boolean wasFlagged(Review r) {
        return r.isFlagged() || r.getFlagReason() != null;
    }

    private Review ownReview(Session seller, String reviewId) {
        Seller me = s.guard.requireSeller(seller);
        Review r = s.store.reviews().get(reviewId);
        if (r == null || r.isHidden() || !r.getSellerUsername().equals(me.getUsername())) {
            throw new ServiceException("Review not found.");
        }
        return r;
    }

    // ---------------------------------------------------------------- admin (Task 3.8)

    /** Every review, newest first, hidden ones included. */
    public List<Review> all(Session admin) {
        return search(admin, RatingQuery.all());
    }

    /**
     * Seller Ratings Overview filters (Task 3.8, UC-A08); null or blank fields mean "any". user is
     * matched against the buyer's and the seller's username or name; the date range (both ends
     * included) against the date of the rating.
     */
    public record RatingQuery(String user, Integer stars, LocalDate from, LocalDate to, boolean flaggedOnly) {
        public static RatingQuery all() { return new RatingQuery(null, null, null, null, false); }
    }

    /** The ratings matching every criterion, newest first, hidden ones included. */
    public List<Review> search(Session admin, RatingQuery q) {
        List<String> errors = new ArrayList<>();
        if (q.stars() != null && (q.stars() < 1 || q.stars() > 5)) errors.add("The rating score must be from 1 to 5 stars.");
        Search.dateRange(errors, q.from(), q.to());
        Validate.throwIfAny(errors);
        return s.store.read(() -> {
            s.guard.requireAdmin(admin);
            String user = Search.keyword(q.user());
            return s.store.reviews().values().stream()
                    .filter(r -> q.stars() == null || r.getStars() == q.stars())
                    .filter(r -> !q.flaggedOnly() || r.isFlagged())
                    .filter(r -> Search.within(r.getCreatedAt(), q.from(), q.to()))
                    .filter(r -> Search.user(s, r.getBuyerUsername(), user) || Search.user(s, r.getSellerUsername(), user))
                    .sorted(Comparator.comparing(Review::getCreatedAt).reversed()).toList();
        });
    }

    /** One row of the overview: a seller's average over the visible ratings, and how many are hidden or flagged. */
    public record SellerRatingSummary(String sellerUsername, String sellerName, OptionalDouble average,
                                      long visible, long hidden, long flagged) { }

    /** Every seller who has received a rating, by name. */
    public List<SellerRatingSummary> sellerSummaries(Session admin) {
        return s.store.read(() -> {
            s.guard.requireAdmin(admin);
            Map<String, List<Review>> bySeller = new TreeMap<>();
            s.store.reviews().values().forEach(r -> bySeller.computeIfAbsent(r.getSellerUsername(), k -> new ArrayList<>()).add(r));
            return bySeller.entrySet().stream().map(e -> {
                List<Review> rs = e.getValue();
                return new SellerRatingSummary(e.getKey(), s.users().displayName(e.getKey()),
                        rs.stream().filter(r -> !r.isHidden()).mapToInt(Review::getStars).average(),
                        rs.stream().filter(r -> !r.isHidden()).count(),
                        rs.stream().filter(Review::isHidden).count(),
                        rs.stream().filter(Review::isFlagged).count());
            }).sorted(Comparator.comparing(SellerRatingSummary::sellerName, String.CASE_INSENSITIVE_ORDER)).toList();
        });
    }

    /**
     * The Admin decides a flagged rating is acceptable and keeps it visible: the flag is cleared
     * (so it leaves the "flagged only" list) and the seller is told.
     */
    public void dismissFlag(Session admin, String reviewId) {
        s.store.write(() -> {
            s.guard.requireAdmin(admin);
            Review r = s.store.reviews().get(reviewId);
            if (r == null) throw new ServiceException("Review not found.");
            if (!r.isFlagged()) throw new ServiceException("This rating is not flagged.");
            r.setFlag(false, r.getFlagReason());
            s.notifications().send(r.getSellerUsername(), NotificationCategory.REVIEW, "Flag reviewed",
                    "The administrator reviewed your flag on a " + r.getStars() + "★ review and kept the review visible.",
                    RelatedType.REVIEW, r.getId());
        });
    }

    /** Hides (resolving any flag) or unhides a review; both the seller and the buyer are notified. */
    public void setHidden(Session admin, String reviewId, boolean hidden) {
        s.store.write(() -> {
            s.guard.requireAdmin(admin);
            Review r = s.store.reviews().get(reviewId);
            if (r == null) throw new ServiceException("Review not found.");
            if (r.isHidden() == hidden) {
                throw new ServiceException("This rating is already " + (hidden ? "hidden." : "visible."));
            }
            r.setHidden(hidden);
            if (hidden) r.setFlag(false, r.getFlagReason());
            String msg = "The administrator " + (hidden ? "hid" : "restored") + " a " + r.getStars() + "★ review.";
            s.notifications().send(r.getSellerUsername(), NotificationCategory.REVIEW, "Review moderated", msg,
                    RelatedType.REVIEW, r.getId());
            s.notifications().send(r.getBuyerUsername(), NotificationCategory.REVIEW, "Review moderated",
                    "The administrator " + (hidden ? "hid" : "restored") + " your review.", RelatedType.REVIEW, r.getId());
        });
    }
}

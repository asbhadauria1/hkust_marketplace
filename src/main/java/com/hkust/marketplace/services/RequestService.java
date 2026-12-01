package com.hkust.marketplace.services;

import com.hkust.marketplace.models.*;
import com.hkust.marketplace.security.Session;
import com.hkust.marketplace.utils.AppConfig;
import com.hkust.marketplace.utils.Format;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Stream;

/**
 * Offers, borrow requests and claims: submitted by buyers (Task 1.5), answered by sellers
 * with accept / decline / counter (Task 2.5), and counter-offers answered by buyers (Task 1.6).
 *
 * <p>Concurrency: every operation re-checks the listing and request state inside the store
 * lock. A pending claim blocks other claims on the same giveaway, so if two buyers claim at the
 * same moment only the first succeeds; accepting one request declines all the others.
 */
public final class RequestService {
    /** Allowed clock drift for a borrowing start entered as "now" in the form. */
    private static final Duration START_TOLERANCE = Duration.ofMinutes(1);

    private final Services s;

    RequestService(Services s) { this.s = s; }

    // ================================================================ buyer: submit (Task 1.5)

    public Offer submitOffer(Session buyer, String listingId, BigDecimal price, String message) {
        List<String> errors = new ArrayList<>();
        Validate.price(errors, price, "Offer price");
        String msg = Validate.optional(errors, message, "Message", AppConfig.MESSAGE_MAX);
        return s.store.write(() -> {
            Buyer me = s.guard.requireBuyer(buyer);
            Listing l = availableFor(me, listingId, ListingType.SELL);
            Validate.throwIfAny(errors);
            Offer o = new Offer(s.store.nextId("R"), l.getId(), me.getUsername(), s.now(), msg,
                    price.setScale(2, RoundingMode.UNNECESSARY));
            s.store.requests().put(o.getId(), o);
            notifySellerOfRequest(me, l, o, "offered " + Format.money(o.getOfferPrice()));
            return o;
        });
    }

    public BorrowRequest submitBorrow(Session buyer, String listingId, LocalDateTime start, LocalDateTime end,
                                      String message) {
        List<String> errors = new ArrayList<>();
        String msg = Validate.optional(errors, message, "Message", AppConfig.MESSAGE_MAX);
        return s.store.write(() -> {
            Buyer me = s.guard.requireBuyer(buyer);
            Listing l = availableFor(me, listingId, ListingType.LEND);
            validatePeriod(errors, l, start, end, "proposed");
            Validate.throwIfAny(errors);
            BorrowRequest r = new BorrowRequest(s.store.nextId("R"), l.getId(), me.getUsername(), s.now(), msg, start, end);
            s.store.requests().put(r.getId(), r);
            notifySellerOfRequest(me, l, r, "asked to borrow it from " + Format.dateTimeSeconds(start)
                    + " to " + Format.dateTimeSeconds(end));
            return r;
        });
    }

    /** One-action claim. The listing shows "Claim Pending" until the seller responds. */
    public Claim submitClaim(Session buyer, String listingId) {
        return s.store.write(() -> {
            Buyer me = s.guard.requireBuyer(buyer);
            Listing l = availableFor(me, listingId, ListingType.GIVEAWAY);
            Claim c = new Claim(s.store.nextId("R"), l.getId(), me.getUsername(), s.now(), null);
            s.store.requests().put(c.getId(), c);
            notifySellerOfRequest(me, l, c, "claimed it");
            return c;
        });
    }

    /** Checks (inside the lock) that the buyer may act on the listing now. */
    private Listing availableFor(Buyer me, String listingId, ListingType expected) {
        Listing l = s.store.listings().get(listingId);
        if (l == null || l.getStatus() != ListingStatus.LIVE || !s.listings().sellerActive(l)
                || hasPendingClaim(listingId)) {
            throw new ServiceException("Sorry, this listing is no longer available.");
        }
        if (l.getListingType() != expected) {
            throw new ServiceException("This action does not match the listing type (" + l.getListingType().label() + ").");
        }
        boolean alreadyOpen = openRequests(listingId).anyMatch(r -> r.getBuyerUsername().equals(me.getUsername()));
        if (alreadyOpen) {
            throw new ServiceException("You already have an open request on this listing. You can follow it in My Deals.");
        }
        return l;
    }

    private void notifySellerOfRequest(Buyer me, Listing l, DealRequest r, String what) {
        String category = switch (l.getListingType()) {
            case SELL -> "New offer received";
            case LEND -> "New borrow request";
            case GIVEAWAY -> "New claim received";
        };
        s.notifications().send(l.getSellerUsername(), NotificationCategory.DEAL, category,
                me.getFullName() + " " + what + " for \"" + l.getTitle() + "\".", RelatedType.REQUEST, r.getId());
    }

    /**
     * Borrowing-period rules shared by requests and counter-offers: the start is not in the
     * past nor more than AppConfig.MAX_START_AHEAD away, the end is after the start, and the
     * length is between the minimum borrowing period and the listing's lending duration.
     */
    private void validatePeriod(List<String> errors, Listing l, LocalDateTime start, LocalDateTime end, String what) {
        if (start == null || end == null) {
            errors.add("Please enter both the start and the end of the " + what + " borrowing period.");
            return;
        }
        LocalDateTime now = s.now();
        if (start.isBefore(now.minus(START_TOLERANCE))) errors.add("The start of the borrowing period is in the past.");
        if (start.isAfter(now.plus(AppConfig.MAX_START_AHEAD))) {
            errors.add("The borrowing period must start within " + Format.duration(AppConfig.MAX_START_AHEAD) + " from now.");
        }
        if (!end.isAfter(start)) {
            errors.add("The end of the borrowing period must be after its start.");
            return;
        }
        Duration length = Duration.between(start, end);
        if (length.compareTo(AppConfig.MIN_BORROW) < 0) {
            errors.add("The borrowing period must be at least " + Format.duration(AppConfig.MIN_BORROW) + ".");
        }
        if (l.getLendingDuration() != null && length.compareTo(l.getLendingDuration()) > 0) {
            errors.add("The borrowing period cannot be longer than the lending duration ("
                    + Format.duration(l.getLendingDuration()) + ").");
        }
    }

    // ================================================================ queries

    /** Requests on the seller's listings, newest first; openOnly keeps Pending and Countered ones. */
    public List<DealRequest> forSeller(Session seller, boolean openOnly) {
        return s.store.read(() -> {
            Seller me = s.guard.requireSeller(seller);
            return s.store.requests().values().stream()
                    .filter(r -> s.store.listings().get(r.getListingId()).getSellerUsername().equals(me.getUsername()))
                    .filter(r -> !openOnly || r.isOpen())
                    .sorted(Comparator.comparing(DealRequest::getCreatedAt).reversed())
                    .toList();
        });
    }

    /** The buyer's own requests, newest first. */
    public List<DealRequest> forBuyer(Session buyer) {
        return s.store.read(() -> {
            Buyer me = s.guard.requireBuyer(buyer);
            return s.store.requests().values().stream()
                    .filter(r -> r.getBuyerUsername().equals(me.getUsername()))
                    .sorted(Comparator.comparing(DealRequest::getCreatedAt).reversed())
                    .toList();
        });
    }

    /** Every request on a listing, newest first, for the Admin's listing details (Task 3.7). */
    public List<DealRequest> forListing(Session admin, String listingId) {
        return s.store.read(() -> {
            s.guard.requireAdmin(admin);
            return s.store.requests().values().stream()
                    .filter(r -> r.getListingId().equals(listingId))
                    .sorted(Comparator.comparing(DealRequest::getCreatedAt).reversed())
                    .toList();
        });
    }

    /** A request, visible to its buyer, the listing's seller and the Admin. */
    public DealRequest get(Session session, String requestId) {
        return s.store.read(() -> {
            User me = s.guard.require(session);
            DealRequest r = s.store.requests().get(requestId);
            if (r == null) throw new ServiceException("This request no longer exists.");
            Listing l = s.store.listings().get(r.getListingId());
            boolean allowed = me.getRole() == UserRole.ADMIN || r.getBuyerUsername().equals(me.getUsername())
                    || l.getSellerUsername().equals(me.getUsername());
            if (!allowed) throw new com.hkust.marketplace.security.AccessDeniedException("You cannot view this request.");
            return r;
        });
    }

    // ================================================================ seller: respond (Task 2.5)

    /**
     * Accepts a pending request: creates the deal, sets the listing to Reserved (offer, claim)
     * or Lent (borrow), declines every other open request on the listing and notifies the buyers.
     * A borrow request can be accepted only until its start (with START_TOLERANCE for a start
     * entered as "now"), so the deal keeps the period the buyer asked for; after that the seller
     * counters with a new period or declines.
     */
    public Deal accept(Session seller, String requestId) {
        return s.store.write(() -> {
            DealRequest r = ownPendingRequest(seller, requestId);
            Listing l = s.store.listings().get(r.getListingId());
            if (l.getStatus() != ListingStatus.LIVE) throw new ServiceException("This listing is no longer available.");
            requireActiveBuyer(r);
            Deal deal;
            if (r instanceof Offer o) {
                deal = s.deals().createDeal(r, l, o.getOfferPrice(), null, null);
            } else if (r instanceof BorrowRequest b) {
                LocalDateTime now = s.now();
                if (!b.getProposedEnd().isAfter(now)) {
                    throw new ServiceException("The requested borrowing period has already ended. "
                            + "Decline it or counter with a new period.");
                }
                if (b.getProposedStart().isBefore(now.minus(START_TOLERANCE))) {
                    throw new ServiceException("The requested borrowing period has already started, so it can no longer "
                            + "be accepted as it is. Counter with a new period or decline it.");
                }
                if (longerThanLending(l, b.getProposedStart(), b.getProposedEnd())) {
                    throw new ServiceException("The requested borrowing period is longer than this listing now allows (up to "
                            + Format.duration(l.getLendingDuration()) + "). Counter with a shorter period or decline it.");
                }
                deal = s.deals().createDeal(r, l, null, b.getProposedStart(), b.getProposedEnd());
            } else {
                deal = s.deals().createDeal(r, l, null, null, null);
            }
            close(r, RequestStatus.ACCEPTED);
            declineOthers(l, r);
            s.notifications().send(r.getBuyerUsername(), NotificationCategory.DEAL, r.getKind() + " accepted",
                    "Your " + r.getKind().toLowerCase() + " for \"" + l.getTitle() + "\" was accepted. See My Deals.",
                    RelatedType.DEAL, deal.getId());
            return deal;
        });
    }

    /** Declines a pending request. A declined claim makes the giveaway available again. */
    public void decline(Session seller, String requestId) {
        s.store.write(() -> {
            DealRequest r = ownPendingRequest(seller, requestId);
            Listing l = s.store.listings().get(r.getListingId());
            close(r, RequestStatus.DECLINED);
            s.notifications().send(r.getBuyerUsername(), NotificationCategory.DEAL, r.getKind() + " declined",
                    "Your " + r.getKind().toLowerCase() + " for \"" + l.getTitle() + "\" was declined.",
                    RelatedType.REQUEST, r.getId());
        });
    }

    /** Counters an offer with a different price. */
    public void counterOffer(Session seller, String requestId, BigDecimal counterPrice, String message) {
        List<String> errors = new ArrayList<>();
        Validate.price(errors, counterPrice, "Counter price");
        String msg = Validate.optional(errors, message, "Message", AppConfig.MESSAGE_MAX);
        s.store.write(() -> {
            DealRequest r = ownPendingRequest(seller, requestId);
            if (!(r instanceof Offer o)) throw notCounterable(r);
            requireActiveBuyer(r);
            if (counterPrice != null && counterPrice.compareTo(o.getOfferPrice()) == 0) {
                errors.add("The counter price is the buyer's own offer. To agree to it, accept the offer instead.");
            }
            Validate.throwIfAny(errors);
            o.setCounterPrice(counterPrice.setScale(2, RoundingMode.UNNECESSARY));
            countered(o, msg, "countered your offer with " + Format.money(o.getCounterPrice()));
        });
    }

    /** Counters a borrow request with a different borrowing period. */
    public void counterBorrow(Session seller, String requestId, LocalDateTime start, LocalDateTime end, String message) {
        List<String> errors = new ArrayList<>();
        String msg = Validate.optional(errors, message, "Message", AppConfig.MESSAGE_MAX);
        s.store.write(() -> {
            DealRequest r = ownPendingRequest(seller, requestId);
            if (!(r instanceof BorrowRequest b)) throw notCounterable(r);
            requireActiveBuyer(r);
            validatePeriod(errors, s.store.listings().get(r.getListingId()), start, end, "counter");
            if (b.getProposedStart().equals(start) && b.getProposedEnd().equals(end)) {
                errors.add("The counter period is the one the buyer asked for. To agree to it, accept the request instead.");
            }
            Validate.throwIfAny(errors);
            b.setCounterPeriod(start, end);
            countered(b, msg, "proposed a borrowing period from " + Format.dateTimeSeconds(start)
                    + " to " + Format.dateTimeSeconds(end));
        });
    }

    private ServiceException notCounterable(DealRequest r) {
        return new ServiceException(r instanceof Claim ? "A claim can only be accepted or declined."
                : "This request type cannot be countered.");
    }

    private void countered(DealRequest r, String msg, String what) {
        Listing l = s.store.listings().get(r.getListingId());
        r.setStatus(RequestStatus.COUNTERED);
        r.setCounterMessage(msg);
        r.setRespondedAt(s.now());
        s.notifications().send(r.getBuyerUsername(), NotificationCategory.DEAL, "Counter-offer received",
                s.users().displayName(l.getSellerUsername()) + " " + what + " for \"" + l.getTitle()
                        + "\". Accept or decline it in My Deals.", RelatedType.REQUEST, r.getId());
    }

    /** A request can be accepted or countered only while its buyer can still log in to follow it up. */
    private void requireActiveBuyer(DealRequest r) {
        if (!s.store.user(r.getBuyerUsername()).map(User::isActive).orElse(false)) {
            throw new ServiceException("This buyer's account is no longer active, so the " + r.getKind().toLowerCase()
                    + " cannot be accepted or countered. Decline it instead.");
        }
    }

    private boolean longerThanLending(Listing l, LocalDateTime start, LocalDateTime end) {
        return l.getLendingDuration() != null && Duration.between(start, end).compareTo(l.getLendingDuration()) > 0;
    }

    private DealRequest ownPendingRequest(Session seller, String requestId) {
        Seller me = s.guard.requireSeller(seller);
        DealRequest r = s.store.requests().get(requestId);
        if (r == null) throw new ServiceException("This request no longer exists.");
        s.guard.requireOwnListing(me, r.getListingId());
        if (r.getStatus() != RequestStatus.PENDING) {
            throw new ServiceException("This request is no longer pending (it is " + r.getStatus().label().toLowerCase() + ").");
        }
        return r;
    }

    // ================================================================ buyer: respond to counter (Task 1.6)

    /** Accepts (creating the deal at the counter terms) or declines the seller's counter-offer. */
    public Optional<Deal> respondToCounter(Session buyer, String requestId, boolean accept) {
        return s.store.write(() -> {
            Buyer me = s.guard.requireBuyer(buyer);
            DealRequest r = s.store.requests().get(requestId);
            if (r == null || !r.getBuyerUsername().equals(me.getUsername())) throw new ServiceException("Request not found.");
            if (r.getStatus() != RequestStatus.COUNTERED) throw new ServiceException("This counter-offer is no longer valid.");
            Listing l = s.store.listings().get(r.getListingId());
            Optional<Deal> deal = Optional.empty();
            if (accept) {
                if (l.getStatus() != ListingStatus.LIVE || !s.listings().sellerActive(l)) {
                    throw new ServiceException("This counter-offer is no longer valid: the listing is no longer available.");
                }
                if (r instanceof BorrowRequest b) {
                    LocalDateTime now = s.now();
                    // Same rules as accept(): refuse once the counter period has ended or started
                    // (beyond the "now" tolerance). A short period can end while its start is still
                    // inside the tolerance; without the end check, createDeal would shift the deal
                    // forward from "now" and invent a new borrowing window.
                    if (!b.getCounterEnd().isAfter(now)) {
                        throw new ServiceException("This counter-offer is no longer valid: its borrowing period has "
                                + "already ended. Decline it and send a new request.");
                    }
                    if (b.getCounterStart().isBefore(now.minus(START_TOLERANCE))) {
                        throw new ServiceException("This counter-offer is no longer valid: its borrowing period has "
                                + "already started. Decline it and send a new request.");
                    }
                    if (longerThanLending(l, b.getCounterStart(), b.getCounterEnd())) {
                        throw new ServiceException("This counter-offer is no longer valid: the listing now lends for up to "
                                + Format.duration(l.getLendingDuration()) + ". Decline it and send a new request.");
                    }
                }
                Deal d = r instanceof Offer o
                        ? s.deals().createDeal(r, l, o.getCounterPrice(), null, null)
                        : s.deals().createDeal(r, l, null, ((BorrowRequest) r).getCounterStart(),
                        ((BorrowRequest) r).getCounterEnd());
                close(r, RequestStatus.ACCEPTED);
                declineOthers(l, r);
                deal = Optional.of(d);
            } else {
                close(r, RequestStatus.DECLINED);
            }
            s.notifications().send(l.getSellerUsername(), NotificationCategory.DEAL,
                    "Counter-offer " + (accept ? "accepted" : "declined"),
                    me.getFullName() + (accept ? " accepted" : " declined") + " your counter-offer for \"" + l.getTitle() + "\".",
                    accept ? RelatedType.DEAL : RelatedType.REQUEST, accept ? deal.get().getId() : r.getId());
            return deal;
        });
    }

    /**
     * The buyer withdraws a request the seller has not answered yet (Task 1.6). It is cancelled
     * and the seller told; a withdrawn claim makes the giveaway available again. A counter-offer
     * is answered with accept or decline instead.
     */
    public void withdraw(Session buyer, String requestId) {
        s.store.write(() -> {
            Buyer me = s.guard.requireBuyer(buyer);
            DealRequest r = s.store.requests().get(requestId);
            if (r == null || !r.getBuyerUsername().equals(me.getUsername())) throw new ServiceException("Request not found.");
            if (r.getStatus() == RequestStatus.COUNTERED) {
                throw new ServiceException("The seller has answered with a counter-offer. Accept or decline it instead.");
            }
            if (r.getStatus() != RequestStatus.PENDING) {
                throw new ServiceException("This " + r.getKind().toLowerCase() + " is no longer open (it is "
                        + r.getStatus().label().toLowerCase() + ").");
            }
            Listing l = s.store.listings().get(r.getListingId());
            close(r, RequestStatus.CANCELLED);
            s.notifications().send(l.getSellerUsername(), NotificationCategory.DEAL, r.getKind() + " withdrawn",
                    me.getFullName() + " withdrew their " + r.getKind().toLowerCase() + " for \"" + l.getTitle() + "\".",
                    RelatedType.REQUEST, r.getId());
        });
    }

    // ================================================================ Timer actor (UC-B12)

    /** True if a borrow request can no longer lead to a deal (inside a read or write). */
    boolean hasExpiredBorrowRequests(LocalDateTime now) {
        return s.store.requests().values().stream().anyMatch(r -> expired(r, now));
    }

    /**
     * Cancels the borrow requests that can no longer lead to a deal, so they do not stay open for
     * ever and keep the buyer from asking again: one the seller has not answered by the end of
     * the requested period, and a counter-offer whose period has ended or started before the buyer
     * accepted it. The buyer and the seller are told. Inside a write.
     */
    void expireBorrowRequests(LocalDateTime now) {
        s.store.requests().values().stream().filter(r -> expired(r, now)).toList().forEach(r -> {
            Listing l = s.store.listings().get(r.getListingId());
            String buyer = s.users().displayName(r.getBuyerUsername());
            boolean unanswered = r.getStatus() == RequestStatus.PENDING;
            boolean periodEnded = r.getStatus() == RequestStatus.COUNTERED
                    && r instanceof BorrowRequest b && !b.getCounterEnd().isAfter(now);
            close(r, RequestStatus.CANCELLED);
            if (unanswered) {
                s.notifications().send(r.getBuyerUsername(), NotificationCategory.DEAL, "Borrow request expired",
                        "Your borrow request for \"" + l.getTitle() + "\" expired: the seller did not answer before the "
                                + "requested period ended. You can send a new one.", RelatedType.REQUEST, r.getId());
                s.notifications().send(l.getSellerUsername(), NotificationCategory.DEAL, "Borrow request expired",
                        buyer + "'s borrow request for \"" + l.getTitle() + "\" expired: its period ended before you "
                                + "answered.", RelatedType.REQUEST, r.getId());
            } else {
                String why = periodEnded ? "ended" : "started";
                s.notifications().send(r.getBuyerUsername(), NotificationCategory.DEAL, "Counter-offer expired",
                        "The counter-offer for \"" + l.getTitle() + "\" expired: its borrowing period " + why
                                + " before you accepted it. You can send a new request.", RelatedType.REQUEST, r.getId());
                s.notifications().send(l.getSellerUsername(), NotificationCategory.DEAL, "Counter-offer expired",
                        buyer + " did not accept your counter-offer for \"" + l.getTitle() + "\" before its borrowing "
                                + "period " + why + ".", RelatedType.REQUEST, r.getId());
            }
        });
    }

    private static boolean expired(DealRequest r, LocalDateTime now) {
        if (!(r instanceof BorrowRequest b)) return false;
        return switch (r.getStatus()) {
            case PENDING -> !b.getProposedEnd().isAfter(now);
            // End first: a short counter can end while its start is still inside START_TOLERANCE.
            case COUNTERED -> !b.getCounterEnd().isAfter(now)
                    || b.getCounterStart().isBefore(now.minus(START_TOLERANCE));
            default -> false;
        };
    }

    // ================================================================ internal helpers (inside a write)

    Stream<DealRequest> openRequests(String listingId) {
        return s.store.requests().values().stream().filter(r -> r.getListingId().equals(listingId) && r.isOpen());
    }

    boolean hasPendingClaim(String listingId) {
        return openRequests(listingId).anyMatch(r -> r instanceof Claim);
    }

    /** Cancels every open request on the listing and tells each buyer why. */
    void cancelOpenRequests(Listing l, String why) {
        openRequests(l.getId()).toList().forEach(r -> {
            close(r, RequestStatus.CANCELLED);
            s.notifications().send(r.getBuyerUsername(), NotificationCategory.LISTING, r.getKind() + " cancelled",
                    "Your " + r.getKind().toLowerCase() + " for \"" + l.getTitle() + "\" was cancelled because " + why + ".",
                    RelatedType.REQUEST, r.getId());
        });
    }

    private void declineOthers(Listing l, DealRequest accepted) {
        openRequests(l.getId()).filter(r -> r != accepted).toList().forEach(r -> {
            close(r, RequestStatus.DECLINED);
            s.notifications().send(r.getBuyerUsername(), NotificationCategory.DEAL, r.getKind() + " declined",
                    "\"" + l.getTitle() + "\" is no longer available: the seller accepted another request.",
                    RelatedType.REQUEST, r.getId());
        });
    }

    private void close(DealRequest r, RequestStatus status) {
        r.setStatus(status);
        r.setRespondedAt(s.now());
    }
}

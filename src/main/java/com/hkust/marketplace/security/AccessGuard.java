package com.hkust.marketplace.security;

import com.hkust.marketplace.models.*;
import com.hkust.marketplace.store.DataStore;

import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Role-based access control at the service layer. Every service method starts with
 * {@link #require}, so a buyer session cannot call seller- or admin-only operations even if
 * a screen were to expose them. The account's status is re-checked on every call, so a user
 * deactivated or deleted by the Admin loses access at their next action.
 *
 * <p>The guard also issues the sessions (at login) and accepts only the ones it issued and that
 * have not ended (at logout), so a session cannot be forged: see {@link Session}. The app has one
 * guard, held by the service layer and out of the screens' reach.
 *
 * <p>{@link #require} must be called inside a DataStore read/write.
 */
public final class AccessGuard {
    private static final int TOKEN_BYTES = 32; // 256 random bits: cannot be guessed
    private static final SecureRandom RANDOM = new SecureRandom();

    private final DataStore store;
    /** The sessions this guard issued and that have not ended, by token. Logins and logouts may come from any thread. */
    private final Map<String, Session> live = new ConcurrentHashMap<>();

    public AccessGuard(DataStore store) {
        this.store = store;
    }

    /**
     * Starts a session for an account whose password has just been verified. Only
     * {@code AuthService.login} calls it, after checking the password, the portal and the status.
     */
    public Session issue(User user) {
        byte[] bytes = new byte[TOKEN_BYTES];
        RANDOM.nextBytes(bytes);
        Session session = new Session(user.getUsername(), user.getRole(),
                Base64.getUrlEncoder().withoutPadding().encodeToString(bytes), this);
        live.put(session.token(), session);
        return session;
    }

    /** Ends a session (logout): {@link #require} refuses it from then on. */
    void revoke(Session session) {
        live.remove(session.token(), session);
    }

    /**
     * Returns the caller's account if the session was issued by this guard and has not ended, its
     * account still exists, is active and has the session's role, and that role is one of
     * {@code allowed} (any role when none is given).
     */
    public User require(Session session, UserRole... allowed) {
        if (session == null) throw new AccessDeniedException("Please log in first.");
        if (live.get(session.token()) != session) {
            throw new AccessDeniedException("Your session is no longer valid. Please log in again.");
        }
        User user = store.user(session.username())
                .orElseThrow(() -> new AccessDeniedException("Your account no longer exists."));
        if (user.getRole() != session.role()) throw new AccessDeniedException("Invalid session.");
        if (!user.isActive()) {
            throw new AccessDeniedException("Your account is " + user.getAccountStatus().label().toLowerCase()
                    + ". Please contact the administrator.");
        }
        if (allowed.length > 0 && Arrays.stream(allowed).noneMatch(r -> r == user.getRole())) {
            throw new AccessDeniedException("This action is not available to " + user.getRole().label() + " accounts.");
        }
        return user;
    }

    public Buyer requireBuyer(Session session) { return (Buyer) require(session, UserRole.BUYER); }
    public Seller requireSeller(Session session) { return (Seller) require(session, UserRole.SELLER); }
    public Admin requireAdmin(Session session) { return (Admin) require(session, UserRole.ADMIN); }

    /** Ownership check: a seller may act only on their own listings. */
    public Listing requireOwnListing(Seller seller, String listingId) {
        Listing listing = store.listings().get(listingId);
        if (listing == null || listing.getStatus() == ListingStatus.DELETED) {
            throw new com.hkust.marketplace.services.ServiceException("This listing no longer exists.");
        }
        if (!listing.getSellerUsername().equals(seller.getUsername())) {
            throw new AccessDeniedException("You can only manage your own listings.");
        }
        return listing;
    }
}

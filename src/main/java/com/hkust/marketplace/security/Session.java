package com.hkust.marketplace.security;

import com.hkust.marketplace.models.UserRole;

/**
 * Proof of a successful login. Every service call takes the caller's Session, so role checks
 * happen in the service layer (the app's "API"), not just in the UI.
 *
 * <p>A session cannot be forged. Its constructor is not public: only {@link AccessGuard#issue},
 * called by {@code AuthService.login} once the password has been verified, creates one. Each
 * session carries a random 256-bit token, and the AccessGuard that issued it accepts it only
 * until it is {@linkplain #end() ended} at logout. So a screen, or any other code, cannot make
 * itself a session for another account or a more powerful role (say an admin session without the
 * admin's password): the services refuse every session they did not issue.
 */
public final class Session {
    private final String username;
    private final UserRole role;
    /** Random and unguessable; never shown, so it cannot leak into a log or a screen. */
    private final String token;
    /** The guard that issued this session, the only one that accepts it. */
    private final AccessGuard issuer;

    Session(String username, UserRole role, String token, AccessGuard issuer) {
        this.username = username;
        this.role = role;
        this.token = token;
        this.issuer = issuer;
    }

    /** The logged-in account's username (lower case). */
    public String username() { return username; }

    /** The role the account logged in with; it decides which service operations the session may call. */
    public UserRole role() { return role; }

    /** Used by AccessGuard to look the session up among those it issued. */
    String token() { return token; }

    /** Logs out: from now on every service call with this session is refused. Ending it again does nothing. */
    public void end() { issuer.revoke(this); }

    /** The username and role only: the token stays secret. */
    @Override public String toString() { return "Session[" + username + ", " + role + "]"; }
}

package com.hkust.marketplace.utils;

import com.hkust.marketplace.models.User;
import com.hkust.marketplace.security.Session;
import com.hkust.marketplace.services.Services;

/**
 * Holds the logged-in user's Session for the screens. Screens pass {@link #session()} to every
 * service call; the services (not this class) enforce what the session may do.
 */
public final class SessionManager {
    private static Session session;
    private static Runnable refreshHandler = () -> { };

    private SessionManager() { }

    /** Remembers the new session. One this window held before is ended, so it can never be used again. */
    public static void login(Session s) {
        if (session != null && session != s) session.end();
        session = s;
    }

    /** Ends the session, so the services refuse it from now on, and forgets it. */
    public static void logout() {
        if (session != null) session.end();
        session = null;
        refreshHandler = () -> { };
    }

    public static Session session() { return session; }

    public static boolean isLoggedIn() { return session != null; }

    /** The current account, freshly read from the store. */
    public static User currentUser() { return Services.get().users().me(session); }

    /** The open dashboard registers how to refresh its current screen when data changes in the background. */
    public static void setRefreshHandler(Runnable handler) { refreshHandler = handler == null ? () -> { } : handler; }

    /** Called on the JavaFX thread when the deadline timer changed something. */
    public static void fireDataChanged() {
        if (session != null) refreshHandler.run();
    }
}

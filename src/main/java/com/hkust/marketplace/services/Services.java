package com.hkust.marketplace.services;

import com.hkust.marketplace.models.UserRole;
import com.hkust.marketplace.security.AccessGuard;
import com.hkust.marketplace.store.DataStore;
import com.hkust.marketplace.store.SeedData;
import com.hkust.marketplace.utils.AppConfig;

import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDateTime;

/**
 * Single access point to the service layer (the marketplace's "API"). Screens call
 * {@code Services.get().listings().create(session, draft)} etc.; they never touch the
 * DataStore directly. Every public service method checks the caller's session (role-based
 * access control) and every change runs under the store lock.
 */
public final class Services {
    private static Services instance;

    final DataStore store;
    final AccessGuard guard;
    final Clock clock;
    private final Path photoDir;

    private final AuthService auth;
    private final UserService users;
    private final ListingService listings;
    private final RequestService requests;
    private final DealService deals;
    private final ChatService chat;
    private final NotificationService notifications;
    private final ReviewService reviews;
    private final ReportService reports;
    private final StatsService stats;

    public Services(DataStore store, Path photoDir) {
        this.store = store;
        this.clock = store.clock();
        this.guard = new AccessGuard(store);
        this.photoDir = photoDir;
        this.notifications = new NotificationService(this);
        this.auth = new AuthService(this);
        this.users = new UserService(this);
        this.listings = new ListingService(this);
        this.requests = new RequestService(this);
        this.deals = new DealService(this);
        this.chat = new ChatService(this);
        this.reviews = new ReviewService(this);
        this.reports = new ReportService(this);
        this.stats = new StatsService(this);
    }

    /**
     * Opens the database in the app's data folder (creating it with the demo data on the first run).
     * Called once at start-up. Throws IllegalStateException if the database cannot be opened.
     */
    public static synchronized Services init() {
        if (instance == null) {
            Path dir = AppConfig.dataDir();
            instance = new Services(DataStore.open(dir.resolve(AppConfig.DATABASE_FILE), Clock.systemDefaultZone()),
                    dir.resolve("photos"));
        }
        return instance;
    }

    public static Services get() {
        if (instance == null) throw new IllegalStateException("Services.init() has not been called");
        return instance;
    }

    public AuthService auth() { return auth; }
    public UserService users() { return users; }
    public ListingService listings() { return listings; }
    public RequestService requests() { return requests; }
    public DealService deals() { return deals; }
    public ChatService chat() { return chat; }
    public NotificationService notifications() { return notifications; }
    public ReviewService reviews() { return reviews; }
    public ReportService reports() { return reports; }
    public StatsService stats() { return stats; }

    /** Restores the demo seed data (used by the "Reset demo data" option). */
    public void resetDemoData() { store.resetToSeed(); }

    /**
     * Deletes every account but the admin's, and every listing, request, deal, rating, chat,
     * notification and report, so the app can be tested from scratch (the "Clear all data" option).
     * The admin account keeps its seeded password. The stored photos are deleted afterwards, since
     * nothing refers to them any more.
     */
    public void clearAllData() {
        store.resetToEmpty();
        PhotoStorage.deleteAll(photoDir);
    }

    /**
     * True while the demo data's account for this role (buyer {@code alice}, seller {@code charlie},
     * the admin) is there and active, so a login screen shows the demo credentials only while that
     * account exists: not after "Clear all data". It answers for those accounts only, so it cannot be
     * used to find out whether any other username exists.
     */
    public boolean hasDemoAccount(UserRole role) {
        String username = switch (role) {
            case BUYER -> SeedData.DEMO_BUYER;
            case SELLER -> SeedData.DEMO_SELLER;
            case ADMIN -> SeedData.ADMIN_USERNAME;
        };
        try {
            return store.read(() -> store.user(username).filter(u -> u.getRole() == role && u.isActive()).isPresent());
        } catch (ServiceException e) {
            return false; // the data could not be read: the login itself will say so
        }
    }

    /**
     * Takes the changes another window of the app has saved to the same data folder. Returns true
     * if there were any, so open screens can show them. Every service call does this anyway.
     */
    public boolean syncFromDisk() { return store.syncFromDisk(); }

    /** Closes the database when the app exits. */
    public void close() { store.close(); }

    Path photoDir() { return photoDir; }
    LocalDateTime now() { return LocalDateTime.now(clock); }
}

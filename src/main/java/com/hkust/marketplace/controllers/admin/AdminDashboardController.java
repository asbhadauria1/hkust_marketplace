package com.hkust.marketplace.controllers.admin;

import com.hkust.marketplace.models.*;
import com.hkust.marketplace.security.AccessDeniedException;
import com.hkust.marketplace.security.Session;
import com.hkust.marketplace.services.ReviewService;
import com.hkust.marketplace.services.ServiceException;
import com.hkust.marketplace.services.Services;
import com.hkust.marketplace.ui.*;
import com.hkust.marketplace.utils.SceneManager;
import com.hkust.marketplace.utils.SessionManager;
import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.StackPane;

import java.util.Optional;

/**
 * Admin Portal shell (Task 3): sidebar navigation and the content area. Each screen is its own
 * class in this package; this controller switches between them, keeps the sidebar counts (pending
 * submissions, reported listings, flagged ratings, unread notifications) up to date, opens a
 * notification at its related item (UC-A06), and refreshes the current screen when the deadline
 * timer changes data. A screen keeps its filters across those refreshes.
 */
public class AdminDashboardController {

    @FXML private StackPane contentPane;
    @FXML private Label pageTitle;
    @FXML private Label welcomeLabel;
    @FXML private Button btnReview, btnAllListings, btnUsers, btnDeals, btnRatings, btnNotifications, btnProfile;

    private Button currentActiveBtn;
    private Runnable currentScreen = () -> { };
    private Session session;

    @FXML
    public void initialize() {
        session = SessionManager.session();
        SessionManager.setRefreshHandler(this::refresh);
        btnAllListings.setTooltip(new Tooltip("⚠ = listings with open reports from buyers"));
        btnRatings.setTooltip(new Tooltip("⚑ = ratings flagged by sellers, awaiting moderation"));
        currentActiveBtn = btnReview; // marked active in the FXML
        showReview();
    }

    /** Re-renders the current screen (after an action, or when the deadline timer changed data). */
    void refresh() {
        try {
            currentScreen.run();
        } catch (AccessDeniedException e) { // the session is no longer valid
            Dialogs.error(e.getMessage());
            logout();
        } catch (ServiceException e) {
            Dialogs.error(e.getMessage());
        }
    }

    private void show(Button btn, String title, Runnable screen) {
        if (currentActiveBtn != null) currentActiveBtn.getStyleClass().removeAll("sidebar-btn-active");
        btn.getStyleClass().add("sidebar-btn-active");
        currentActiveBtn = btn;
        pageTitle.setText(title);
        currentScreen = screen;
        refresh();
    }

    private void setContent(Node n) {
        if (contentPane.getChildren().size() != 1 || contentPane.getChildren().get(0) != n) {
            contentPane.getChildren().setAll(n);
        }
        updateSidebar();
    }

    private void updateSidebar() {
        welcomeLabel.setText("Admin: " + SessionManager.currentUser().getFullName());
        Services svc = Services.get();
        long pending = svc.listings().pendingReview(session).size();
        long reported = svc.reports().openReportCounts(session).size();
        long flagged = svc.reviews().search(session, new ReviewService.RatingQuery(null, null, null, null, true)).size();
        long unread = svc.notifications().unreadCount(session);
        btnReview.setText("  Listing Review" + (pending > 0 ? "  (" + pending + ")" : ""));
        btnAllListings.setText("  All Listings" + (reported > 0 ? "  ⚠ " + reported : ""));
        btnRatings.setText("  Seller Ratings" + (flagged > 0 ? "  ⚑ " + flagged : ""));
        btnNotifications.setText("  Notifications" + (unread > 0 ? "  (" + unread + ")" : ""));
    }

    // ================================================================ navigation (also used by the screens)

    /** Listing Review &amp; Approval (Task 3.2). */
    @FXML void showReview() { showReview(null); }

    void showReview(String focusListingId) {
        ListingReviewView view = new ListingReviewView(session, this);
        if (focusListingId != null) view.focus(focusListingId);
        ScrollPane page = Ui.scroll(view);
        show(btnReview, "Listing Review & Approval", () -> {
            view.refresh();
            setContent(page);
        });
    }

    /** Manage All Listings (Task 3.7). */
    @FXML void showAllListings() { showAllListings(null, false); }

    void showAllListings(String focusListingId, boolean openReports) {
        AllListingsView view = new AllListingsView(session, this);
        if (focusListingId != null) view.focus(focusListingId, openReports);
        ScrollPane page = Ui.scroll(view);
        show(btnAllListings, "Manage All Listings", () -> {
            view.refresh();
            setContent(page);
        });
    }

    void showAddListing() {
        ScrollPane page = Ui.scroll(new AdminListingEditorView(session, this, null));
        show(btnAllListings, "Add Listing for a Seller", () -> setContent(page));
    }

    void showEditListing(Listing listing) {
        ScrollPane page = Ui.scroll(new AdminListingEditorView(session, this, listing));
        show(btnAllListings, "Edit Listing", () -> setContent(page));
    }

    /** Manage All Users (Task 3.3). */
    @FXML void showUsers() { showUsers(null); }

    void showUsers(String focusUsername) {
        UsersView view = new UsersView(session, this);
        if (focusUsername != null) view.focus(focusUsername);
        ScrollPane page = Ui.scroll(view);
        show(btnUsers, "Manage All Users", () -> {
            view.refresh();
            setContent(page);
        });
    }

    /** All Deals Record (Task 3.5). The table scrolls by itself. */
    @FXML void showDeals() {
        AllDealsView view = new AllDealsView(session);
        show(btnDeals, "All Deals Record", () -> {
            view.refresh();
            setContent(view);
        });
    }

    /** Seller Ratings Overview (Task 3.8). */
    @FXML void showRatings() { showRatings(null); }

    void showRatings(String focusReviewId) {
        RatingsView view = new RatingsView(session, this);
        if (focusReviewId != null) view.focus(focusReviewId);
        ScrollPane page = Ui.scroll(view);
        show(btnRatings, "Seller Ratings Overview", () -> {
            view.refresh();
            setContent(page);
        });
    }

    /** Admin Notifications (Task 3.6). */
    @FXML void showNotifications() {
        NotificationBoard board = new NotificationBoard(session, this::open);
        ScrollPane page = Ui.scroll(board);
        show(btnNotifications, "Admin Notifications", () -> {
            board.refresh();
            setContent(page);
        });
    }

    /** Manage Own Profile (Task 3.4): full name and password, with the shared validation. */
    @FXML void showProfile() {
        ScrollPane page = Ui.scroll(new ProfileEditor(session));
        show(btnProfile, "My Profile", () -> setContent(page));
    }

    // ================================================================ UC-A06 Open Notification

    /**
     * Opens the screen of a notification's related item, outlined: Listing Review &amp; Approval for a
     * new submission, Manage All Listings (with its reports open) for a reported listing, Seller
     * Ratings Overview for a flagged rating, Manage All Users for an account change. If the item
     * no longer exists the Admin is told and stays on the board (A2).
     */
    private void open(Notification n) {
        if (n.getRelatedType() == null || n.getRelatedId() == null) return;
        String id = n.getRelatedId();
        try {
            switch (n.getRelatedType()) {
                case LISTING -> openListing(id, n.getCategory() == NotificationCategory.REPORT);
                case REVIEW -> {
                    boolean exists = Services.get().reviews().all(session).stream().anyMatch(r -> r.getId().equals(id));
                    if (exists) showRatings(id);
                    else unavailable("This rating no longer exists.");
                }
                case USER -> {
                    Optional<User> u = Services.get().users().find(session, id);
                    if (u.isPresent() && !u.get().isDeleted()) showUsers(id);
                    else unavailable("This account has been deleted.");
                }
                default -> { }
            }
        } catch (AccessDeniedException e) { // the session is no longer valid
            Dialogs.error(e.getMessage());
            logout();
        } catch (ServiceException e) {
            unavailable(e.getMessage());
        }
    }

    private void openListing(String id, boolean report) {
        Listing l = Services.get().listings().get(session, id); // throws if it no longer exists
        if (l.getStatus() == ListingStatus.DELETED) {
            unavailable("The seller deleted \"" + l.getTitle() + "\".");
        } else if (report) {
            showAllListings(id, true);
        } else if (l.getStatus() == ListingStatus.PENDING_REVIEW) {
            showReview(id);
        } else {
            Dialogs.info("Already reviewed", "\"" + l.getTitle() + "\" is no longer pending review; it is now "
                    + l.getStatus().label() + ". It is shown in Manage All Listings.");
            showAllListings(id, false);
        }
    }

    private static void unavailable(String why) {
        Dialogs.info("Not available", why + " The item is no longer available.");
    }

    @FXML
    private void logout() {
        SessionManager.logout();
        SceneManager.showWelcome();
    }
}

package com.hkust.marketplace.controllers.seller;

import com.hkust.marketplace.models.Listing;
import com.hkust.marketplace.models.ListingStatus;
import com.hkust.marketplace.models.Notification;
import com.hkust.marketplace.security.AccessDeniedException;
import com.hkust.marketplace.security.Session;
import com.hkust.marketplace.services.ServiceException;
import com.hkust.marketplace.services.Services;
import com.hkust.marketplace.ui.Dialogs;
import com.hkust.marketplace.ui.NotificationBoard;
import com.hkust.marketplace.ui.ProfileEditor;
import com.hkust.marketplace.ui.Ui;
import com.hkust.marketplace.utils.SceneManager;
import com.hkust.marketplace.utils.SessionManager;
import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Label;
import javafx.scene.layout.StackPane;

/**
 * Seller Portal shell (Task 2): sidebar navigation and the content area. Each
 * screen is its own
 * class in this package; this controller only switches between them, keeps the
 * sidebar counts
 * up to date and refreshes the current screen when the deadline timer changes
 * data.
 */
public class SellerDashboardController {

    @FXML
    private StackPane contentPane;
    @FXML
    private Label pageTitle;
    @FXML
    private Label welcomeLabel;
    @FXML
    private Button btnListings, btnCreate, btnRequests, btnStats, btnReviews, btnNotifications, btnProfile;

    private Button currentActiveBtn;
    private Runnable currentScreen = () -> {
    };
    private Session session;

    @FXML
    public void initialize() {
        session = SessionManager.session();
        welcomeLabel.setText("Hello, " + SessionManager.currentUser().getFullName());
        SessionManager.setRefreshHandler(this::refresh);
        currentActiveBtn = btnListings; // marked active in the FXML
        showMyListings();
    }

    /**
     * Re-renders the current screen (used after background changes, e.g. an
     * auto-return).
     */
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
        if (currentActiveBtn != null)
            currentActiveBtn.getStyleClass().removeAll("sidebar-btn-active");
        btn.getStyleClass().add("sidebar-btn-active");
        currentActiveBtn = btn;
        pageTitle.setText(title);
        currentScreen = screen;
        refresh();
    }

    private void setContent(Node node) {
        contentPane.getChildren().setAll(node);
        updateCounts();
    }

    private void updateCounts() {
        welcomeLabel.setText("Hello, " + SessionManager.currentUser().getFullName()); // follows profile changes
        long open = Services.get().requests().forSeller(session, true).stream()
                .filter(r -> r.getStatus() == com.hkust.marketplace.models.RequestStatus.PENDING).count();
        long unreadChats = Services.get().chat().threads(session).stream().mapToLong(t -> t.unread()).sum();
        long unread = Services.get().notifications().unreadCount(session);
        btnRequests.setText("  Offers & Inbox" + (open + unreadChats > 0 ? "  (" + (open + unreadChats) + ")" : ""));
        btnNotifications.setText("  Notifications" + (unread > 0 ? "  (" + unread + ")" : ""));
    }

    // ---------------------------------------------------------------- navigation
    // (also used by the screens)

    // Each screen is built once per visit and only re-reads its data on a refresh,
    // so a refresh by
    // the deadline timer never wipes what the seller is typing or the filters they
    // chose.

    @FXML
    void showMyListings() {
        showMyListings(null);
    }

    /** My Listings, optionally outlining the listing a deal notification points to. */
    void showMyListings(String focusListingId) {
        MyListingsView view = new MyListingsView(session, this, focusListingId);
        ScrollPane page = Ui.scroll(view);
        show(btnListings, "My Listings", () -> {
            view.refresh();
            setContent(page);
        });
    }

    @FXML
    void showCreateListing() {
        ScrollPane page = Ui.scroll(new ListingEditorView(session, this, null));
        show(btnCreate, "Create New Listing", () -> setContent(page));
    }

    void showEditListing(Listing listing) {
        ScrollPane page = Ui.scroll(new ListingEditorView(session, this, listing));
        show(btnListings, "Edit Listing", () -> setContent(page));
    }

    @FXML
    void showRequests() {
        showRequests(null, null);
    }

    /**
     * Offers &amp; Inbox, optionally opening the Chats tab at a thread or
     * highlighting a request.
     */
    void showRequests(String threadId, String requestId) {
        RequestsInboxView view = new RequestsInboxView(session, this, threadId, requestId);
        show(btnRequests, "Offers, Requests & Inbox", () -> {
            view.refresh();
            setContent(view);
        });
    }

    @FXML
    void showStats() {
        show(btnStats, "Seller Stats", () -> setContent(Ui.scroll(new SellerStatsView(session))));
    }

    @FXML
    void showReviews() {
        show(btnReviews, "Reviews & Feedback", () -> setContent(Ui.scroll(new SellerReviewsView(session, this))));
    }

    @FXML
    void showNotifications() {
        NotificationBoard board = new NotificationBoard(session, this::open);
        ScrollPane page = Ui.scroll(board);
        show(btnNotifications, "Notifications", () -> {
            board.refresh();
            setContent(page);
        });
    }

    @FXML
    void showProfile() {
        ScrollPane page = Ui.scroll(new ProfileEditor(session));
        show(btnProfile, "My Profile", () -> setContent(page));
    }

    /** Opens the item a notification refers to (UC-S06 Open Notification). */
    private void open(Notification n) {
        if (n.getRelatedType() == null)
            return;
        try {
            switch (n.getRelatedType()) {
                case LISTING -> {
                    // A deleted listing is kept for its history but is no longer shown (UC-S06 A2).
                    if (Services.get().listings().get(session, n.getRelatedId()).getStatus() == ListingStatus.DELETED) {
                        Dialogs.info("Not available", "The related item is no longer available.");
                    } else {
                        showMyListings();
                    }
                }
                case REQUEST -> showRequests(null, Services.get().requests().get(session, n.getRelatedId()).getId());
                case THREAD ->
                    showRequests(Services.get().chat().summary(session, n.getRelatedId()).thread().getId(), null);
                case REVIEW -> showReviews();
                case DEAL -> {
                    // Buyer marked complete / returned / auto-returned: open My Listings on that item.
                    String listingId = Services.get().deals().get(session, n.getRelatedId()).getListingId();
                    showMyListings(listingId);
                }
                default -> showProfile();
            }
        } catch (ServiceException e) {
            Dialogs.info("Not available", "The related item is no longer available.");
        }
    }

    @FXML
    private void logout() {
        SessionManager.logout();
        SceneManager.showWelcome();
    }
}
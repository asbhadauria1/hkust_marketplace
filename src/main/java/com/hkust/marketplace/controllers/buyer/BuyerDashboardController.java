package com.hkust.marketplace.controllers.buyer;

import com.hkust.marketplace.models.*;
import com.hkust.marketplace.security.AccessDeniedException;
import com.hkust.marketplace.security.Session;
import com.hkust.marketplace.services.ServiceException;
import com.hkust.marketplace.services.Services;
import com.hkust.marketplace.ui.*;
import com.hkust.marketplace.utils.SceneManager;
import com.hkust.marketplace.utils.SessionManager;
import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.StackPane;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.Window;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Optional;

/**
 * Buyer Portal shell (Task 1): sidebar navigation and the content area. Each screen is its own
 * class in this package; this controller switches between them, opens the pages a screen leads
 * to (a listing's detail page, a seller's profile) with a Back button to where the buyer came
 * from, keeps the sidebar counts up to date, opens chats in their own window, opens a
 * notification at its related item (UC-B09), and refreshes the current screen when the deadline
 * timer changes data. Screens are built once per visit, so a refresh keeps their filters.
 */
public class BuyerDashboardController {
    /** Share of the main window the chat window takes. */
    private static final double CHAT_WINDOW_SHARE = 0.6;

    @FXML private StackPane contentPane;
    @FXML private Label pageTitle;
    @FXML private Label welcomeLabel;
    @FXML private Button btnBrowse, btnDeals, btnHistory, btnNotifications, btnProfile;

    /** A screen: the sidebar button it belongs to, its title and how to (re)draw it. */
    private record Page(Button nav, String title, Runnable render) { }

    private Page current;
    /** The pages a Back button returns to, most recent first; a sidebar button starts afresh. */
    private final Deque<Page> history = new ArrayDeque<>();
    private Session session;

    @FXML
    public void initialize() {
        session = SessionManager.session();
        SessionManager.setRefreshHandler(this::refresh);
        btnDeals.setTooltip(new Tooltip("(n) = counter-offers waiting for your answer"));
        showBrowse();
    }

    /** Re-draws the current screen (after an action, or when the deadline timer changed data). */
    void refresh() {
        if (current == null) return;
        try {
            current.render().run();
        } catch (AccessDeniedException e) { // the session is no longer valid
            Dialogs.error(e.getMessage());
            logout();
        } catch (ServiceException e) {
            Dialogs.error(e.getMessage());
        }
    }

    /** Opens a sidebar screen. */
    private void show(Button nav, String title, Runnable render) {
        history.clear();
        open(new Page(nav, title, render));
    }

    /** Opens a page reached from the current screen; its Back button returns there. */
    private void push(String title, Runnable render) {
        if (current != null) history.push(current);
        open(new Page(current == null ? btnBrowse : current.nav(), title, render));
    }

    private void open(Page page) {
        for (Button b : new Button[]{btnBrowse, btnDeals, btnHistory, btnNotifications, btnProfile}) {
            b.getStyleClass().remove("sidebar-btn-active");
        }
        page.nav().getStyleClass().add("sidebar-btn-active");
        pageTitle.setText(page.title());
        current = page;
        refresh();
    }

    /**
     * The Back button of a page about to be opened from the current one: "← Back to Browse
     * Marketplace", say. It returns to that page as it was left (filters included).
     */
    private Node backToCurrent() {
        Button b = Ui.button("← Back to " + (current == null ? "Browse Marketplace" : current.title()), "btn-outline", "btn-sm");
        b.setOnAction(e -> {
            if (history.isEmpty()) showBrowse();
            else open(history.pop());
        });
        return b;
    }

    private void setContent(Node n) {
        if (contentPane.getChildren().size() != 1 || contentPane.getChildren().get(0) != n) {
            contentPane.getChildren().setAll(n);
        }
        updateSidebar();
    }

    private void updateSidebar() {
        welcomeLabel.setText("Hello, " + SessionManager.currentUser().getFullName()); // follows profile changes
        long counters = MyDealsView.countersWaiting(session);
        long unread = Services.get().notifications().unreadCount(session);
        btnDeals.setText("  My Deals" + (counters > 0 ? "  (" + counters + ")" : ""));
        btnNotifications.setText("  Notifications" + (unread > 0 ? "  (" + unread + ")" : ""));
    }

    // ================================================================ screens (also used by the views)

    /** Browse Marketplace (Task 1.3). */
    @FXML void showBrowse() {
        BrowseView view = new BrowseView(session, this);
        ScrollPane page = Ui.scroll(view);
        show(btnBrowse, "Browse Marketplace", () -> {
            view.refresh();
            setContent(page);
        });
    }

    /**
     * A listing's detail page (Task 1.4), reached from Browse, My Deals, Deal History, a seller's
     * profile or a notification. If the listing is no longer available the buyer is
     * told and stays where they are (UC-B04 A1, UC-B09 A2).
     */
    void showListing(String listingId) {
        Optional<String> gone;
        String title = null;
        try {
            Listing l = Services.get().listings().get(session, listingId);
            gone = BuyerUi.unavailableReason(session, l);
            title = l.getTitle();
        } catch (ServiceException e) {
            gone = Optional.of(e.getMessage());
        }
        if (gone.isPresent()) {
            Dialogs.info("Listing not available", gone.get());
            return;
        }
        ListingDetailView view = new ListingDetailView(session, this, listingId, backToCurrent()); // counts one view
        ScrollPane page = Ui.scroll(view);
        push(title, () -> {
            view.refresh();
            setContent(page);
        });
    }

    /** A seller's public profile (Task 1.10): bio, average rating, reviews and listings. */
    void showSeller(String username) {
        SellerProfileView view = new SellerProfileView(session, this, username, backToCurrent());
        ScrollPane page = Ui.scroll(view);
        push("Seller: " + Services.get().users().displayName(username), () -> {
            view.refresh();
            setContent(page);
        });
    }

    /** My Deals (Task 1.6). */
    @FXML void showMyDeals() { showMyDeals(null); }

    /** My Deals with the request or deal {@code focusId} outlined (from a notification or a listing page). */
    void showMyDeals(String focusId) {
        MyDealsView view = new MyDealsView(session, this);
        if (focusId != null) view.focus(focusId);
        ScrollPane page = Ui.scroll(view);
        show(btnDeals, "My Deals", () -> {
            view.refresh();
            setContent(page);
        });
    }

    /** Deal History (Task 1.9). The table scrolls by itself. */
    @FXML void showHistory() { showHistory(null); }

    /** Deal History with the deal {@code focusDealId} selected and its details opened. */
    void showHistory(String focusDealId) {
        DealHistoryView view = new DealHistoryView(session, this);
        if (focusDealId != null) view.focus(focusDealId);
        show(btnHistory, "Deal History", () -> {
            view.refresh();
            setContent(view);
        });
    }

    /** Buyer Notifications (Task 1.8). */
    @FXML void showNotifications() {
        NotificationBoard board = new NotificationBoard(session, this::openNotification);
        ScrollPane page = Ui.scroll(board);
        show(btnNotifications, "Notification Board", () -> {
            board.refresh();
            setContent(page);
        });
    }

    /** Manage Buyer Profile (Task 1.7). */
    @FXML void showProfile() {
        ScrollPane page = Ui.scroll(new ProfileEditor(session));
        show(btnProfile, "Manage Profile", () -> setContent(page));
    }

    // ================================================================ chat (UC-B06)

    /** Opens the buyer's chat with the seller about a listing, starting it if needed. */
    void openChat(String listingId) {
        Dialogs.attempt(() -> Services.get().chat().openThread(session, listingId)).ifPresent(t -> openThread(t.getId()));
    }

    private void openThread(String threadId) {
        ChatPanel panel;
        try {
            panel = new ChatPanel(session, threadId, () -> { });
        } catch (ServiceException e) {
            Dialogs.info("Chat not available", e.getMessage());
            return;
        }
        Stage stage = new Stage();
        Window owner = contentPane.getScene().getWindow();
        stage.initOwner(owner);
        stage.initModality(Modality.APPLICATION_MODAL);
        stage.setTitle("Chat");
        // A share of the main window, so the chat suits whatever size that window has.
        Scene scene = new Scene(panel, owner.getWidth() * CHAT_WINDOW_SHARE, owner.getHeight() * CHAT_WINDOW_SHARE);
        scene.getStylesheets().addAll(contentPane.getScene().getStylesheets());
        stage.setScene(scene);
        // While the chat is open, new data (say, the seller's reply from another window) shows in it too.
        SessionManager.setRefreshHandler(() -> {
            refresh(); // logs out if the account was deactivated meanwhile
            if (SessionManager.isLoggedIn()) panel.refresh();
            else stage.close();
        });
        try {
            stage.showAndWait();
        } finally {
            if (SessionManager.isLoggedIn()) SessionManager.setRefreshHandler(this::refresh);
        }
        if (SessionManager.isLoggedIn()) refresh();
    }

    // ================================================================ UC-B09 Open Notification

    /**
     * Opens a notification's related item: the request or deal in My Deals, the chat thread, the
     * listing's detail page, the rating in Deal History, or the profile. If the item no longer
     * exists the buyer is told and stays on the board (A2).
     */
    private void openNotification(Notification n) {
        if (n.getRelatedType() == null || n.getRelatedId() == null) return;
        String id = n.getRelatedId();
        Services svc = Services.get();
        try {
            switch (n.getRelatedType()) {
                case REQUEST -> {
                    svc.requests().get(session, id); // throws if it no longer exists
                    showMyDeals(id);
                }
                case DEAL -> {
                    svc.deals().get(session, id);
                    showMyDeals(id);
                }
                case THREAD -> openThread(id);
                case LISTING -> showListing(id);
                case REVIEW -> showHistory(svc.reviews().own(session, id).getDealId());
                case USER -> showProfile();
                default -> { }
            }
        } catch (AccessDeniedException e) { // the session is no longer valid
            Dialogs.error(e.getMessage());
            logout();
        } catch (ServiceException e) {
            Dialogs.info("Not available", e.getMessage() + " The item is no longer available.");
        }
    }

    @FXML
    private void logout() {
        SessionManager.logout();
        SceneManager.showWelcome();
    }
}

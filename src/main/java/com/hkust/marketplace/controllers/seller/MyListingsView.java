package com.hkust.marketplace.controllers.seller;

import com.hkust.marketplace.models.*;
import com.hkust.marketplace.security.Session;
import com.hkust.marketplace.services.Services;
import com.hkust.marketplace.ui.*;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import java.util.List;

/**
 * UC-S03 Manage My Listings (Task 2.4): every listing with its title, category, type and
 * status (and the Admin's reason when rejected or removed). Edit and delete are refused for
 * Reserved / Lent / Sold / Given listings and otherwise confirmed, warning about open requests.
 */
final class MyListingsView extends VBox {
    private final Session session;
    private final SellerDashboardController nav;
    private final ComboBox<ListingStatus> filter = Ui.enumCombo(ListingStatus.class, "Status", "All statuses");
    private final VBox rows = new VBox(12);
    /** The listing a deal notification points to, outlined; scrolled to the first time only. */
    private final String focusListingId;
    private boolean scrolled;

    MyListingsView(Session session, SellerDashboardController nav) {
        this(session, nav, null);
    }

    MyListingsView(Session session, SellerDashboardController nav, String focusListingId) {
        super(16);
        this.session = session;
        this.nav = nav;
        this.focusListingId = focusListingId;
        filter.getItems().remove(ListingStatus.DELETED);
        filter.setMaxWidth(Region.USE_PREF_SIZE); // as wide as its longest status
        filter.valueProperty().addListener((o, a, b) -> render());
        Button create = Ui.button("＋ New listing", "btn-gold");
        create.setOnAction(e -> nav.showCreateListing());
        HBox bar = new HBox(10, new Label("Show:"), filter, Ui.hgrow(), create);
        bar.setAlignment(Pos.CENTER_LEFT);
        getChildren().addAll(bar, rows);
    }

    /** Re-reads the listings; the chosen status filter is kept. */
    void refresh() {
        render();
    }

    private void render() {
        rows.getChildren().clear();
        List<Listing> mine = Services.get().listings().myListings(session);
        if (mine.isEmpty()) {
            rows.getChildren().add(new EmptyState("🏷️", "No listings posted yet",
                    "Use “New listing” to sell, lend or give away an item."));
            return;
        }
        List<Listing> shown = mine.stream().filter(l -> filter.getValue() == null || l.getStatus() == filter.getValue()).toList();
        if (shown.isEmpty()) rows.getChildren().add(Ui.muted("No listings with this status."));
        shown.forEach(l -> rows.getChildren().add(row(l)));
    }

    /** The shared listing card (also used by the Admin's Manage All Listings) with the seller's buttons. */
    private ListingRow row(Listing l) {
        int open = Services.get().listings().openRequestCount(session, l.getId());
        Button requests = Ui.button("Requests (" + open + ")", "btn-outline", "btn-sm");
        requests.setDisable(open == 0);
        requests.setOnAction(e -> nav.showRequests());
        Button edit = Ui.button("Edit", "btn-outline", "btn-sm");
        Button delete = Ui.button("Delete", "btn-danger", "btn-sm");
        ListingRow row = new ListingRow(l, false, new VBox(6, edit, delete, requests));
        if (l.getStatus().isLocked()) {
            // UC-S03 A2: Edit and Delete still respond, and say why the listing cannot be changed.
            String why = lockedReason(l);
            row.explainStatus(why);
            edit.getStyleClass().add("btn-locked");
            delete.getStyleClass().add("btn-locked");
            edit.setOnAction(e -> Dialogs.info("This listing cannot be edited", why));
            delete.setOnAction(e -> Dialogs.info("This listing cannot be deleted", why));
        } else {
            edit.setOnAction(e -> nav.showEditListing(l));
            delete.setOnAction(e -> confirmDelete(l, open));
        }
        if (l.getId().equals(focusListingId)) { // kept outlined when a refresh redraws the rows
            Ui.focus(row, !scrolled);
            scrolled = true;
        }
        return row;
    }

    private void confirmDelete(Listing l, int open) {
        String warn = open > 0 ? "\n\n" + open + " open request(s) on it will be cancelled and the buyers notified." : "";
        if (Dialogs.confirm("Delete listing", "Delete \"" + l.getTitle() + "\"? It will be removed from the marketplace."
                + warn, "Delete")) {
            Dialogs.attempt(() -> Services.get().listings().delete(session, l.getId()), "The listing was deleted.");
            nav.refresh();
        }
    }

    /** Why a locked listing cannot be modified or deleted (UC-S03 A2). */
    private static String lockedReason(Listing l) {
        return l.getStatus() == ListingStatus.REMOVED
                ? "The administrator removed this listing, so it can no longer be modified or deleted."
                : "This listing is " + l.getStatus().label().toLowerCase() + ": a listing with an accepted or "
                + "completed deal cannot be modified or deleted.";
    }
}

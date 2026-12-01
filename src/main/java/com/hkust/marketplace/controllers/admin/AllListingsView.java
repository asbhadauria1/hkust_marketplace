package com.hkust.marketplace.controllers.admin;

import com.hkust.marketplace.models.*;
import com.hkust.marketplace.security.Session;
import com.hkust.marketplace.services.ListingService;
import com.hkust.marketplace.services.Services;
import com.hkust.marketplace.ui.*;
import javafx.application.Platform;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import java.util.List;
import java.util.Map;

/**
 * UC-A07 Manage All Listings (Task 3.7): every listing whatever its status, with its seller,
 * category, type, status and number of open reports, filtered by keyword, status, type or
 * "reported only". From here the Admin adds a listing on behalf of an active seller, edits any
 * listing, removes one with a reason, and handles buyers' reports.
 */
final class AllListingsView extends VBox {
    private final Session session;
    private final AdminDashboardController nav;
    private final TextField search = Filters.search("Search title, description or seller…", this::refresh);
    private final ComboBox<ListingStatus> status = Filters.choice(ListingStatus.class, "All statuses", this::refresh);
    private final ComboBox<ListingType> type = Filters.choice(ListingType.class, "All types", this::refresh);
    private final CheckBox reportedOnly = new CheckBox("Reported only");
    private final Label count = Ui.muted("");
    private final VBox rows = new VBox(12);
    private String focusId;
    private boolean scrollToFocus;

    AllListingsView(Session session, AdminDashboardController nav) {
        super(14);
        this.session = session;
        this.nav = nav;
        reportedOnly.selectedProperty().addListener((o, a, b) -> refresh());
        Button clear = Ui.button("Clear filters", "btn-outline", "btn-sm");
        clear.setOnAction(e -> {
            search.clear();
            status.setValue(null);
            type.setValue(null);
            reportedOnly.setSelected(false);
        });
        Button add = Ui.button("＋ Add listing for a seller", "btn-gold");
        add.setOnAction(e -> {
            if (Services.get().users().activeSellers(session).isEmpty()) { // UC-A07 A2
                Dialogs.info("No active seller", "A listing can only be added for an active seller account.");
            } else {
                nav.showAddListing();
            }
        });
        HBox top = new HBox(12, Filters.bar(search, status, type, reportedOnly, clear), add);
        HBox.setHgrow(top.getChildren().get(0), Priority.ALWAYS);
        top.setAlignment(Pos.TOP_LEFT);
        getChildren().addAll(top, count, rows);
    }

    /** Outlines the listing a notification points to; with {@code openReports} its reports open too. */
    void focus(String listingId, boolean openReports) {
        focusId = listingId;
        scrollToFocus = true;
        if (openReports) {
            Platform.runLater(() -> Dialogs.attempt(() -> Services.get().listings().get(session, listingId))
                    .ifPresent(l -> {
                        if (ListingModeration.handleReports(session, l)) nav.refresh();
                    }));
        }
    }

    void refresh() {
        rows.getChildren().clear();
        List<Listing> listings = Services.get().listings().searchAll(session, new ListingService.AdminListingQuery(
                search.getText(), status.getValue(), type.getValue(), reportedOnly.isSelected()));
        Map<String, Long> reports = Services.get().reports().openReportCounts(session);
        boolean filtered = !search.getText().isBlank() || status.getValue() != null || type.getValue() != null
                || reportedOnly.isSelected();
        if (listings.isEmpty()) {
            count.setText("");
            rows.getChildren().add(filtered
                    ? new EmptyState("🔎", "No listings match the filters", "Try another keyword or clear the filters.")
                    : new EmptyState("🏷️", "There are no listings yet", "Listings appear here once sellers post them."));
            return;
        }
        count.setText(listings.size() + " listing(s)" + (filtered ? " match the filters" : " in the system, newest first")
                + (reports.isEmpty() ? "" : " · " + reports.size() + " with open reports"));
        listings.forEach(l -> rows.getChildren().add(row(l, reports.getOrDefault(l.getId(), 0L))));
    }

    /** The shared listing card (also used by the seller's My Listings) with the seller's name and the Admin's buttons. */
    private Node row(Listing l, long openReports) {
        Button view = Ui.button("View", "btn-outline", "btn-sm");
        view.setOnAction(e -> ListingModeration.showDetails(session, l));
        Button edit = Ui.button("Edit", "btn-outline", "btn-sm");
        edit.setDisable(l.getStatus() == ListingStatus.DELETED);
        edit.setOnAction(e -> nav.showEditListing(l));
        Button handle = Ui.button("Reports (" + openReports + ")", "btn-outline", "btn-sm");
        handle.setDisable(openReports == 0);
        handle.setOnAction(e -> {
            if (ListingModeration.handleReports(session, l)) nav.refresh();
        });
        Button remove = Ui.button("Remove…", "btn-danger", "btn-sm");
        remove.setDisable(l.getStatus() == ListingStatus.REMOVED || l.getStatus() == ListingStatus.DELETED);
        remove.setOnAction(e -> {
            if (ListingModeration.remove(session, l)) nav.refresh();
        });
        GridPane actions = new GridPane();
        actions.setHgap(6);
        actions.setVgap(6);
        actions.addRow(0, view, edit);
        actions.addRow(1, handle, remove);
        for (Button b : List.of(view, edit, handle, remove)) b.setMaxWidth(Double.MAX_VALUE);
        actions.setMinWidth(Region.USE_PREF_SIZE); // never squeezed below its buttons

        ListingRow row = new ListingRow(l, true, actions);
        if (openReports > 0) row.addDetail(Badges.of("⚠ " + openReports + " open report(s)", "pending"));
        if (l.getId().equals(focusId)) {
            Ui.focus(row, scrollToFocus);
            scrollToFocus = false;
        }
        return row;
    }
}

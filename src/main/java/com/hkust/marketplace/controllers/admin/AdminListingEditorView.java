package com.hkust.marketplace.controllers.admin;

import com.hkust.marketplace.models.Listing;
import com.hkust.marketplace.models.Seller;
import com.hkust.marketplace.security.Session;
import com.hkust.marketplace.services.ListingDraft;
import com.hkust.marketplace.services.Services;
import com.hkust.marketplace.ui.Dialogs;
import com.hkust.marketplace.ui.ListingForm;
import com.hkust.marketplace.ui.Ui;
import com.hkust.marketplace.utils.Format;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.util.StringConverter;

import java.util.Optional;

/**
 * UC-A07 S1 Add Listing (on behalf of an active seller) and S2 Modify Listing (Task 3.7), using
 * the same listing form as the Seller Portal (UC-S09 Enter Listing Details), so the fields and
 * validation rules are those of Task 2.3. A listing added by the Admin goes live without review;
 * an Admin edit keeps the listing's status. Both are confirmed and the seller is notified.
 */
final class AdminListingEditorView extends VBox {
    private final Session session;
    private final AdminDashboardController nav;
    private final ListingForm form = new ListingForm();
    private final ComboBox<Seller> seller = new ComboBox<>();
    private final Label sellerError = Ui.errorLine();

    /** {@code existing} null = add a new listing. */
    AdminListingEditorView(Session session, AdminDashboardController nav, Listing existing) {
        super(14);
        this.session = session;
        this.nav = nav;
        Button save = Ui.button(existing == null ? "Add listing" : "Save changes", "btn-gold");
        Button cancel = Ui.button("Cancel", "btn-outline");
        cancel.setOnAction(e -> nav.showAllListings(existing == null ? null : existing.getId(), false));

        VBox card;
        if (existing == null) {
            seller.getItems().setAll(Services.get().users().activeSellers(session));
            seller.setPromptText("Choose the seller this listing belongs to");
            seller.setMaxWidth(Double.MAX_VALUE);
            seller.setConverter(new StringConverter<>() {
                @Override public String toString(Seller s) { return s == null ? "" : Format.person(s.getFullName(), s.getUsername()); }
                @Override public Seller fromString(String s) { return null; }
            });
            save.setOnAction(e -> add());
            card = Ui.card(14, Ui.title("Add a listing on behalf of a seller"),
                    Ui.note("For support cases. Listings added by the administrator go live immediately, "
                            + "without review, and the seller is notified. Fields marked * are required."),
                    Ui.field("Seller *", seller), sellerError, form, new HBox(10, save, cancel));
        } else {
            form.load(existing);
            save.setOnAction(e -> update(existing));
            card = Ui.card(14, Ui.title("Edit \"" + existing.getTitle() + "\""),
                    Ui.note("Seller: " + Format.person(Services.get().users().displayName(existing.getSellerUsername()),
                            existing.getSellerUsername()) + " · status " + existing.getStatus().label()
                            + ". Your changes keep the listing's status and need no review; the seller is notified."),
                    form, new HBox(10, save, cancel));
        }
        card.setMaxWidth(Region.USE_PREF_SIZE); // as wide as the form, not the screen
        getChildren().add(card);
    }

    private void add() {
        Seller s = seller.getValue();
        Ui.showError(sellerError, s == null ? "Choose the seller this listing is added for." : null);
        Optional<ListingDraft> draft = form.validDraft(); // shows and highlights every problem
        if (s == null || draft.isEmpty()) return;
        if (!Dialogs.confirm("Add listing", "Add \"" + draft.get().title().trim() + "\" for "
                + Format.person(s.getFullName(), s.getUsername()) + "?\n\nIt goes live on the marketplace now, "
                + "without review, and the seller is notified.", "Add listing")) return;
        Dialogs.attempt(() -> Services.get().listings().adminCreate(session, s.getUsername(), draft.get()))
                .ifPresent(l -> {
                    Dialogs.info("Listing added", "\"" + l.getTitle() + "\" is live and " + s.getFullName() + " was notified.");
                    nav.showAllListings(l.getId(), false);
                });
    }

    private void update(Listing existing) {
        form.validDraft().ifPresent(draft -> {
            int open = Services.get().listings().adminOpenRequestCount(session, existing.getId());
            boolean typeChanged = draft.type() != existing.getListingType();
            String msg = "Save your changes to \"" + existing.getTitle() + "\"?\n\nThe listing stays "
                    + existing.getStatus().label() + " and the seller is notified that the administrator modified it."
                    + (typeChanged && open > 0 ? "\n\nThe listing type changed, so " + open + " open request(s) on it "
                    + "will be cancelled and those buyers notified." : "");
            if (!Dialogs.confirm("Save changes", msg, "Save changes")) return;
            if (Dialogs.attempt(() -> Services.get().listings().adminUpdate(session, existing.getId(), draft),
                    "The listing was updated and the seller was notified.")) {
                nav.showAllListings(existing.getId(), false);
            }
        });
    }
}

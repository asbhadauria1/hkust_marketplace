package com.hkust.marketplace.controllers.seller;

import com.hkust.marketplace.models.Listing;
import com.hkust.marketplace.security.Session;
import com.hkust.marketplace.services.Services;
import com.hkust.marketplace.ui.Dialogs;
import com.hkust.marketplace.ui.ListingForm;
import com.hkust.marketplace.ui.Ui;
import javafx.scene.control.Button;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

/**
 * Create New Listing (Task 2.3, UC-S03 S1) and Modify Listing (Task 2.4, UC-S03 S2) using the
 * shared ListingForm. Submissions go to the Admin with status Pending Review.
 */
final class ListingEditorView extends VBox {
    ListingEditorView(Session session, SellerDashboardController nav, Listing existing) {
        super(14);
        ListingForm form = new ListingForm();
        if (existing != null) form.load(existing);
        Button submit = Ui.button(existing == null ? "Submit for review" : "Save and resubmit", "btn-gold");
        Button cancel = Ui.button("Cancel", "btn-outline");
        cancel.setOnAction(e -> nav.showMyListings());
        submit.setOnAction(e -> form.validDraft().ifPresent(draft -> {
            if (existing == null) {
                if (!Dialogs.confirm("Submit listing", "Submit \"" + draft.title().trim()
                        + "\"? The admin will review it before it appears on the marketplace.", "Submit")) return;
                if (Dialogs.attempt(() -> Services.get().listings().create(session, draft),
                        "Your listing was submitted and is now Pending Review.")) nav.showMyListings();
            } else {
                int open = Services.get().listings().openRequestCount(session, existing.getId());
                String warn = "The listing will be reviewed by the admin again before it is live."
                        + (open > 0 ? "\n\n" + open + " open request(s) on it will be cancelled and the buyers notified." : "");
                if (!Dialogs.confirm("Save changes", warn, "Save changes")) return;
                if (Dialogs.attempt(() -> Services.get().listings().update(session, existing.getId(), draft),
                        "Your changes were submitted for review.")) nav.showMyListings();
            }
        }));
        VBox card = Ui.card(14, Ui.title(existing == null ? "Post a new item" : "Edit \"" + existing.getTitle() + "\""),
                Ui.note("Fields marked * are required. Choose the listing type first."), form, new HBox(10, submit, cancel));
        card.setMaxWidth(Region.USE_PREF_SIZE); // as wide as the form, not the window
        getChildren().add(card);
    }
}

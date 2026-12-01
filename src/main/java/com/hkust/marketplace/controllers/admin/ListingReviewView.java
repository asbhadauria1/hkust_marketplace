package com.hkust.marketplace.controllers.admin;

import com.hkust.marketplace.models.Listing;
import com.hkust.marketplace.security.Session;
import com.hkust.marketplace.services.Services;
import com.hkust.marketplace.ui.*;
import com.hkust.marketplace.utils.Format;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;

import java.util.List;

/**
 * UC-A02 Review Listing Submissions (Task 3.2): every listing Pending Review, oldest first, with
 * its title, seller username and full name, category, photos, type, meet-up location, submitted
 * date and status. Approving is confirmed in a dialog; rejecting needs a written reason, which is
 * stored with the listing and sent to the seller.
 */
final class ListingReviewView extends VBox {
    private final Session session;
    private final AdminDashboardController nav;
    private String focusId;
    private boolean scrollToFocus;

    ListingReviewView(Session session, AdminDashboardController nav) {
        super(16);
        this.session = session;
        this.nav = nav;
    }

    /** Outlines the submission a notification points to (UC-A06). */
    void focus(String listingId) {
        focusId = listingId;
        scrollToFocus = true;
    }

    void refresh() {
        getChildren().clear();
        List<Listing> pending = Services.get().listings().pendingReview(session);
        if (pending.isEmpty()) {
            getChildren().add(new EmptyState("✅", "No submissions awaiting review",
                    "New and modified listings from sellers appear here."));
            return;
        }
        getChildren().add(Ui.muted(pending.size() + " submission(s) awaiting review, oldest first. A listing appears on "
                + "the marketplace only after it is approved."));
        pending.forEach(l -> getChildren().add(card(l)));
    }

    private Node card(Listing l) {
        Button approve = Ui.button("Approve", "btn-success", "btn-sm");
        approve.setOnAction(e -> {
            if (Dialogs.confirm("Approve listing", "Approve \"" + l.getTitle() + "\"?\n\nIt goes live on the marketplace "
                    + "now and the seller is notified.", "Approve")) {
                Dialogs.attempt(() -> Services.get().listings().approve(session, l.getId()),
                        "\"" + l.getTitle() + "\" is now live on the marketplace.");
                nav.refresh();
            }
        });
        Button reject = Ui.button("Reject…", "btn-danger", "btn-sm");
        reject.setOnAction(e -> Dialogs.reason("Reject listing", "Why are you rejecting \"" + l.getTitle()
                + "\"?\nThe reason is stored with the listing and sent to the seller.", "Continue").ifPresent(reason -> {
            if (Dialogs.confirm("Reject listing", "Reject \"" + l.getTitle() + "\" with this reason?\n\n" + reason, "Reject")) {
                Dialogs.attempt(() -> Services.get().listings().reject(session, l.getId(), reason),
                        "\"" + l.getTitle() + "\" was rejected and the seller was sent the reason.");
                nav.refresh();
            }
        }));
        Button details = Ui.button("Details", "btn-outline", "btn-sm");
        details.setOnAction(e -> ListingModeration.showDetails(session, l));

        HBox head = new HBox(10, Ui.bold(l.getTitle()), Ui.hgrow(), Badges.type(l.getListingType()), Badges.listing(l.getStatus()));
        head.setAlignment(Pos.CENTER_LEFT);
        String seller = Services.get().users().displayName(l.getSellerUsername());
        VBox card = Ui.card(8, head,
                Ui.muted("Seller: " + seller + " (@" + l.getSellerUsername() + ")"),
                Ui.muted(l.getCategory().label() + " · " + l.getCondition().label() + " · " + Format.terms(l)
                        + " · 📍 " + l.getMeetupLocation().label()),
                Ui.muted(l.getDescription()),
                new PhotoGallery(l.getPhotos()),
                Ui.small("Submitted " + Format.dateTime(l.getSubmittedAt())),
                new HBox(10, approve, reject, details));
        if (l.getId().equals(focusId)) {
            Ui.focus(card, scrollToFocus);
            scrollToFocus = false;
        }
        return card;
    }
}

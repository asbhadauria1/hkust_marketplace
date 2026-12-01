package com.hkust.marketplace.ui;

import com.hkust.marketplace.models.Listing;
import com.hkust.marketplace.models.ListingStatus;
import com.hkust.marketplace.models.Photo;
import com.hkust.marketplace.services.Services;
import com.hkust.marketplace.utils.Format;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

/**
 * One listing as a card in a management list, shared by the seller's My Listings (Task 2.4) and
 * the Admin's Manage All Listings (Task 3.7), so both portals show a listing the same way: its
 * thumbnail, title, category, type, terms and meet-up location, when it was submitted and how many
 * times buyers viewed it, the reason when it was rejected or removed, and its status badge with the
 * availability. Each screen adds its own lines ({@link #addDetail}) and buttons ({@code actions}).
 * Buyers' marketplace cards are {@link ListingCard}, with the fields buyers need.
 */
public final class ListingRow extends HBox {
    private final VBox details;
    private final VBox status;

    /**
     * @param l          the listing to show
     * @param showSeller name the seller, for the Admin, who sees every seller's listings
     * @param actions    the screen's buttons, on the right of the card
     */
    public ListingRow(Listing l, boolean showSeller, Node actions) {
        super(16);
        Services svc = Services.get();
        String seller = showSeller
                ? Format.person(svc.users().displayName(l.getSellerUsername()), l.getSellerUsername()) + " · " : "";
        details = new VBox(4, Ui.bold(l.getTitle()),
                Ui.muted(seller + l.getCategory().label() + " · " + l.getListingType().label() + " · "
                        + Format.terms(l) + " · 📍 " + l.getMeetupLocation().label()),
                Ui.small("Submitted " + Format.dateTime(l.getSubmittedAt()) + " · " + l.getViewCount() + " views"));
        if (l.getStatus() == ListingStatus.REJECTED && l.getRejectionReason() != null) {
            details.getChildren().add(reason("Rejected: " + l.getRejectionReason()));
        }
        if (l.getStatus() == ListingStatus.REMOVED && l.getRemovalReason() != null) {
            details.getChildren().add(reason("Removed by the administrator: " + l.getRemovalReason()));
        }
        HBox.setHgrow(details, Priority.ALWAYS);

        status = new VBox(6, Badges.listing(l.getStatus()));
        status.setAlignment(Pos.CENTER_RIGHT);
        if (l.getStatus() == ListingStatus.LIVE || l.getStatus() == ListingStatus.LENT) {
            status.getChildren().add(Ui.small(svc.listings().availability(l)));
        }

        getChildren().addAll(new PhotoView(l.getThumbnail().map(Photo::getImageFile).orElse(null), PhotoView.Size.THUMB),
                details, status, actions);
        setAlignment(Pos.CENTER_LEFT);
        getStyleClass().add("card");
    }

    /** Adds a line under the listing's details, e.g. the Admin's count of open reports. */
    public void addDetail(Node line) {
        details.getChildren().add(line);
    }

    /** Shows {@code why} when the pointer rests on the status, e.g. why a listing cannot be changed. */
    public void explainStatus(String why) {
        Tooltip.install(status, new Tooltip(why));
    }

    private static Label reason(String text) {
        Label l = Ui.small(text);
        l.getStyleClass().add("text-danger");
        return l;
    }
}

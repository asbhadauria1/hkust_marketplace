package com.hkust.marketplace.ui;

import com.hkust.marketplace.models.Listing;
import com.hkust.marketplace.models.ListingType;
import com.hkust.marketplace.services.Services;
import com.hkust.marketplace.utils.Format;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;

/**
 * Marketplace listing card with every field Task 1.3 requires: thumbnail, title, seller,
 * category, type, price (Sell), condition, meet-up location, posted date and availability.
 * Extra nodes (e.g. action buttons) can be appended by the caller.
 */
public final class ListingCard extends VBox {
    public ListingCard(Listing l) {
        super(6);
        getStyleClass().add("listing-card");
        Label price = Ui.bold(l.getListingType() == ListingType.SELL ? Format.money(l.getPrice())
                : l.getListingType() == ListingType.LEND ? "Up to " + Format.duration(l.getLendingDuration()) : "Free");
        price.getStyleClass().add("price");
        HBox top = new HBox(8, Badges.type(l.getListingType()), Ui.hgrow(), price);
        top.setAlignment(Pos.CENTER_LEFT);
        Label title = Ui.bold(l.getTitle());
        title.getStyleClass().add("card-title");
        String availability = Services.get().listings().availability(l);
        getChildren().addAll(
                new PhotoView(l.getThumbnail().map(p -> p.getImageFile()).orElse(null), PhotoView.Size.COVER),
                top, title,
                Ui.muted(l.getCategory().label() + " · " + l.getCondition().label()),
                Ui.muted("Seller: " + Services.get().users().displayName(l.getSellerUsername())),
                Ui.muted("📍 " + l.getMeetupLocation().label()),
                Ui.small("Posted " + Format.date(l.getPostedAt())),
                Badges.of(availability, availability.equals("Available") ? "live" : "reserved"));
    }
}

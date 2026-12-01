package com.hkust.marketplace.controllers.buyer;

import com.hkust.marketplace.models.*;
import com.hkust.marketplace.security.Session;
import com.hkust.marketplace.services.Services;
import com.hkust.marketplace.services.UserService;
import com.hkust.marketplace.ui.*;
import com.hkust.marketplace.utils.Format;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.VBox;

import java.util.List;
import java.util.stream.Collectors;

/**
 * A seller's public profile, opened from a listing's detail page: name, bio, preferred meet-up
 * locations, average rating and visible reviews (Task 1.10: shown "on their profile"), and their
 * listings on the marketplace.
 */
final class SellerProfileView extends VBox {
    private final Session session;
    private final BuyerDashboardController shell;
    private final String username;
    private final Node back;

    SellerProfileView(Session session, BuyerDashboardController shell, String username, Node back) {
        super(16);
        this.session = session;
        this.shell = shell;
        this.username = username;
        this.back = back; // the shell draws the page
    }

    void refresh() {
        Services svc = Services.get();
        UserService.PublicProfile seller = svc.users().profile(session, username)
                .filter(p -> p.role() == UserRole.SELLER && p.active()).orElse(null);
        if (seller == null) {
            getChildren().setAll(back, new EmptyState("🚫", "Profile not available",
                    "This seller's account is no longer active."));
            return;
        }
        String meetups = seller.meetupLocations().stream().map(MeetupLocation::label)
                .collect(Collectors.joining(", "));
        Facts facts = new Facts()
                .add("Username", "@" + username)
                .add("Member since", Format.date(seller.registeredAt()))
                .add("Rating", Format.rating(svc.reviews().averageRating(username), svc.reviews().ratingCount(username)))
                .add("Preferred meet-ups", meetups)
                .add("About", seller.bio() == null || seller.bio().isBlank() ? "No bio yet." : seller.bio());
        VBox profile = Ui.card(12, Ui.title(seller.displayName()), facts);

        List<Listing> listings = svc.listings().sellerListings(session, username);
        FlowPane grid = new FlowPane(16, 16);
        for (Listing l : listings) {
            ListingCard card = new ListingCard(l);
            Button open = Ui.button("View details", "btn-primary", "btn-sm");
            open.setOnAction(e -> shell.showListing(l.getId()));
            card.getChildren().add(open);
            BuyerUi.clickable(card, () -> shell.showListing(l.getId()));
            grid.getChildren().add(card);
        }
        Node listingsBody = listings.isEmpty() ? Ui.muted("No listings on the marketplace right now.") : grid;

        List<Review> reviews = svc.reviews().visibleForSeller(username);
        VBox reviewCard = Ui.card(10, Ui.title("Reviews (" + reviews.size() + ")"));
        if (reviews.isEmpty()) reviewCard.getChildren().add(Ui.muted("No reviews yet."));
        reviews.forEach(r -> reviewCard.getChildren().add(BuyerUi.review(r)));

        getChildren().setAll(back, profile, Ui.title("Listings (" + listings.size() + ")"), listingsBody, reviewCard);
    }
}

package com.hkust.marketplace.controllers.buyer;

import com.hkust.marketplace.models.*;
import com.hkust.marketplace.security.Session;
import com.hkust.marketplace.services.Services;
import com.hkust.marketplace.services.UserService;
import com.hkust.marketplace.ui.Badges;
import com.hkust.marketplace.ui.Ui;
import com.hkust.marketplace.utils.Format;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;

import java.time.Duration;
import java.util.Optional;

/** Helpers shared by the Buyer Portal screens (Task 1). */
final class BuyerUi {
    private BuyerUi() { }

    /** The action button's text for a listing type (UC-B04 step 3). */
    static String actionLabel(ListingType type) {
        return switch (type) {
            case SELL -> "Make Offer";
            case LEND -> "Request To Borrow";
            case GIVEAWAY -> "Claim";
        };
    }

    /**
     * Why a listing's detail page cannot be shown (UC-B04 A1), or empty if it can: a deleted or
     * removed listing, one the seller is changing (back in review), or an inactive seller's —
     * unless the buyer has a deal on it, in progress or finished (Task 1.6: a deal in progress
     * continues after the seller is deactivated, and My Deals and Deal History link to its
     * listing). A request alone does not count: deactivating a seller cancels the open requests on
     * their listings, so the page would have nothing for the buyer to follow.
     */
    static Optional<String> unavailableReason(Session session, Listing l) {
        boolean sellerActive = Services.get().users().profile(session, l.getSellerUsername())
                .map(UserService.PublicProfile::active).orElse(false);
        String why = switch (l.getStatus()) {
            case DELETED -> "the seller deleted it";
            case REMOVED -> "the administrator removed it";
            case PENDING_REVIEW, REJECTED -> "the seller is changing it, so it is not on the marketplace at the moment";
            default -> sellerActive || hasDeal(session, l) ? null
                    : "the seller's account is no longer active";
        };
        return Optional.ofNullable(why).map(w -> "This listing is no longer available: " + w + ".");
    }

    /** True when the buyer has a deal on this listing, in progress or finished. */
    private static boolean hasDeal(Session session, Listing l) {
        return Services.get().deals().forBuyer(session).stream().anyMatch(d -> d.getListingId().equals(l.getId()));
    }

    /** A request's terms in the buyer's words: the price offered, the period asked for, or the claim. */
    static String requestTerms(DealRequest r, Listing l) {
        if (r instanceof Offer o) return "You offered " + Format.money(o.getOfferPrice()) + " (asking " + Format.money(l.getPrice()) + ")";
        if (r instanceof BorrowRequest b) return "You asked to borrow it " + period(b.getProposedStart(), b.getProposedEnd());
        return "You claimed it";
    }

    /** The seller's counter-offer: a price or a borrowing period. */
    static String counterTerms(DealRequest r) {
        if (r instanceof Offer o) return Format.money(o.getCounterPrice());
        if (r instanceof BorrowRequest b) return period(b.getCounterStart(), b.getCounterEnd());
        return "—";
    }

    static String period(java.time.LocalDateTime start, java.time.LocalDateTime end) {
        return "from " + Format.dateTimeSeconds(start) + " to " + Format.dateTimeSeconds(end)
                + " (" + Format.duration(Duration.between(start, end)) + ")";
    }

    /** One review as every user sees it: stars, buyer, date, item, comment and the seller's reply. */
    static Node review(Review r) {
        String buyer = Services.get().users().displayName(r.getBuyerUsername());
        String item = Services.get().listings().title(r.getListingId());
        HBox head = new HBox(10, Ui.stars(r.getStars()), Ui.bold(buyer), Ui.hgrow(), Ui.small(Format.date(r.getCreatedAt())));
        head.setAlignment(Pos.CENTER_LEFT);
        VBox box = new VBox(4, head, Ui.small("For \"" + item + "\""), Ui.note("“" + r.getComment() + "”"));
        if (r.getSellerReply() != null) box.getChildren().add(Ui.note("↳ Seller's reply: " + r.getSellerReply()));
        box.getStyleClass().add("review-item");
        return box;
    }

    /** A wrapping row of buttons; it goes onto more lines in a narrow window. */
    static FlowPane actions(Node... buttons) {
        FlowPane row = new FlowPane(8, 8, buttons);
        row.setAlignment(Pos.CENTER_LEFT);
        return row;
    }

    /**
     * Makes a whole card open {@code open} when clicked. Clicks on the card's own buttons do
     * their own action only.
     */
    static void clickable(Node card, Runnable open) {
        card.getStyleClass().add("clickable");
        card.setOnMouseClicked(e -> open.run());
        card.lookupAll(".button").forEach(b -> b.addEventHandler(MouseEvent.MOUSE_CLICKED, MouseEvent::consume));
    }

    /** A small outline button. */
    static Button small(String text, Runnable action) {
        Button b = Ui.button(text, "btn-outline", "btn-sm");
        b.setOnAction(e -> action.run());
        return b;
    }

    /** "Bought", "Borrowed" or "Received", with the deal's status badge. */
    static HBox dealBadges(Deal d) {
        HBox row = new HBox(8, Badges.of(d.getDealType().buyerLabel(), "neutral"), Badges.deal(d.getStatus()));
        row.setAlignment(Pos.CENTER_LEFT);
        return row;
    }
}

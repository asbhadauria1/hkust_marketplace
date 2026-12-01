package com.hkust.marketplace.controllers.buyer;

import com.hkust.marketplace.models.*;
import com.hkust.marketplace.security.Session;
import com.hkust.marketplace.services.ServiceException;
import com.hkust.marketplace.services.Services;
import com.hkust.marketplace.ui.*;
import com.hkust.marketplace.utils.Format;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Hyperlink;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;

import java.util.List;
import java.util.Optional;

/**
 * UC-B04 View Listing Details (Task 1.4): every photo and field of a listing, the seller with
 * their average rating and visible reviews, the availability, and a meet-up point suggested from
 * the buyer's residence. Its buttons: the action for the listing type (UC-B05 Submit Deal
 * Request), Chat (UC-B06) and Report Listing (S1). Each opening of the page
 * counts one view; refreshing it does not.
 */
final class ListingDetailView extends VBox {
    private final Session session;
    private final BuyerDashboardController shell;
    private final String listingId;
    private final Node back;

    ListingDetailView(Session session, BuyerDashboardController shell, String listingId, Node back) {
        super(16);
        this.session = session;
        this.shell = shell;
        this.listingId = listingId;
        this.back = back;
        // Step 4: count the view. If it cannot be saved the buyer is told, and the page still opens.
        Dialogs.attempt(() -> Services.get().listings().recordView(session, listingId), null); // the shell draws the page
    }

    /** Re-reads the listing: availability, the buyer's own requests and the reviews may have changed. */
    void refresh() {
        Listing l;
        Optional<String> gone;
        try {
            l = Services.get().listings().get(session, listingId);
            gone = BuyerUi.unavailableReason(session, l);
        } catch (ServiceException e) {
            l = null;
            gone = Optional.of(e.getMessage());
        }
        if (gone.isPresent()) { // A1, also when it happens while the page is open
            getChildren().setAll(back, new EmptyState("🚫", "Listing not available", gone.get()));
            return;
        }
        getChildren().setAll(back, header(l), details(l), description(l), reviews(l));
    }

    // ---------------------------------------------------------------- header: photos, status, actions

    private Node header(Listing l) {
        Services svc = Services.get();
        Label title = Ui.title(l.getTitle());
        title.setWrapText(true);
        String availability = svc.listings().availability(l);
        Label price = Ui.bold(switch (l.getListingType()) {
            case SELL -> Format.money(l.getPrice());
            case LEND -> "Lend up to " + Format.duration(l.getLendingDuration());
            case GIVEAWAY -> "Free";
        });
        price.getStyleClass().add("price");
        HBox status = new HBox(8, Badges.type(l.getListingType()),
                Badges.of(availability, availability.equals("Available") ? "live" : "reserved"), Ui.hgrow(), price);
        status.setAlignment(Pos.CENTER_LEFT);

        boolean available = svc.listings().isAvailable(l);
        Button act = Ui.button(BuyerUi.actionLabel(l.getListingType()), "btn-primary");
        act.setDisable(!available); // step 3: enabled only while the listing is available
        act.setOnAction(e -> act(l));
        Button chat = Ui.button("💬 Chat with seller", "btn-outline");
        chat.setOnAction(e -> shell.openChat(l.getId()));
        boolean reported = svc.reports().hasReported(session, l.getId());
        Button report = Ui.button(reported ? "⚑ Reported" : "⚑ Report listing", "btn-outline");
        report.setOnAction(e -> report(l));

        VBox card = Ui.card(12, title, status, new PhotoGallery(l.getPhotos(), PhotoView.Size.LARGE), BuyerUi.actions(act, chat, report));
        Optional<Node> own = ownActivity(l, available);
        own.ifPresent(card.getChildren()::add);
        if (!available && own.isEmpty()) card.getChildren().add(Ui.note(whyNotAvailable(l, availability)));
        return card;
    }

    /**
     * A note and a link when the buyer already has something on the item: an open request or a
     * deal in progress (to My Deals) or, once the item is no longer available, their finished
     * deal (to Deal History).
     */
    private Optional<Node> ownActivity(Listing l, boolean available) {
        Services svc = Services.get();
        Optional<DealRequest> open = openRequest(l);
        List<Deal> mine = svc.deals().forBuyer(session).stream().filter(d -> d.getListingId().equals(l.getId())).toList();
        Optional<Deal> deal = mine.stream().filter(d -> d.getStatus() == DealStatus.IN_PROGRESS).findFirst();
        Optional<Deal> finished = mine.stream().filter(d -> d.getStatus().isFinished()).findFirst(); // newest first
        String text;
        String focus;
        if (open.isEmpty() && deal.isEmpty() && finished.isPresent() && !available) {
            Deal d = finished.get();
            Hyperlink go = new Hyperlink("Open in Deal History");
            go.setOnAction(e -> shell.showHistory(d.getId()));
            VBox box = new VBox(2, Ui.note("You " + d.getDealType().buyerLabel().toLowerCase() + " this item ("
                    + d.getStatus().label().toLowerCase() + " " + Format.date(d.getCompletedDate()) + ")."), go);
            box.getStyleClass().add("note-box");
            return Optional.of(box);
        }
        if (open.isPresent()) {
            DealRequest r = open.get();
            text = r.getStatus() == RequestStatus.COUNTERED
                    ? "The seller answered your " + r.getKind().toLowerCase() + " with a counter-offer. Accept or decline it in My Deals."
                    : "Your " + r.getKind().toLowerCase() + " is waiting for the seller's answer. You can follow or "
                    + "withdraw it in My Deals.";
            focus = r.getId();
        } else if (deal.isPresent()) {
            Deal d = deal.get();
            text = d.getDealType() == DealType.BORROW
                    ? "This item is lent to you from " + Format.dateTimeSeconds(d.getStartDate()) + " to "
                    + Format.dateTimeSeconds(d.getDueDate()) + ". You can follow the deal in My Deals."
                    : "This item is reserved for you: your deal is in progress. You can follow it in My Deals.";
            focus = d.getId();
        } else {
            return Optional.empty();
        }
        Hyperlink go = new Hyperlink("Open in My Deals");
        go.setOnAction(e -> shell.showMyDeals(focus));
        VBox box = new VBox(2, Ui.note(text), go);
        box.getStyleClass().add("note-box");
        return Optional.of(box);
    }

    private Optional<DealRequest> openRequest(Listing l) {
        return Services.get().requests().forBuyer(session).stream()
                .filter(r -> r.getListingId().equals(l.getId()) && r.isOpen()).findFirst();
    }

    /** Why the item cannot be requested now; shown only when the buyer has no open request or deal on it (ownActivity). */
    private static String whyNotAvailable(Listing l, String availability) {
        return switch (l.getStatus()) {
            case LIVE -> "Another buyer's claim is waiting for the seller's answer, so this item cannot be claimed now.";
            case RESERVED -> "This item is reserved for another buyer.";
            case LENT -> "This item is lent out (" + availability.toLowerCase() + "). You can ask to borrow it once it is returned.";
            case SOLD -> "This item has been sold.";
            case GIVEN -> "This item has been given away.";
            default -> "This listing is not available right now.";
        };
    }

    // ---------------------------------------------------------------- UC-B05 Submit Deal Request

    private void act(Listing l) {
        Optional<DealRequest> open = openRequest(l);
        if (open.isPresent()) { // A2: Request Already Open
            Dialogs.info("Request already open", "You already have an open " + open.get().getKind().toLowerCase()
                    + " on this listing. You can follow it in My Deals.");
            return;
        }
        Services svc = Services.get();
        String follow = " You can follow it in My Deals.";
        switch (l.getListingType()) {
            case SELL -> {
                if (RequestDialogs.price("Make Offer", "Make an offer for \"" + l.getTitle() + "\" (asking "
                        + Format.money(l.getPrice()) + ")", l.getPrice(), "Send offer",
                        in -> svc.requests().submitOffer(session, l.getId(), in.price(), in.message()))) {
                    Dialogs.info("Offer sent", "Your offer was sent to the seller." + follow);
                }
            }
            case LEND -> {
                if (RequestDialogs.period("Request To Borrow", "Borrow \"" + l.getTitle() + "\": the seller lends it for up to "
                        + Format.duration(l.getLendingDuration()) + ".", l.getLendingDuration(), "Send request",
                        in -> svc.requests().submitBorrow(session, l.getId(), in.start(), in.end(), in.message()))) {
                    Dialogs.info("Borrow request sent", "Your borrow request was sent to the seller." + follow);
                }
            }
            // Claimed with one action (Task 1.5); the seller then approves or declines the claim.
            case GIVEAWAY -> Dialogs.attempt(() -> svc.requests().submitClaim(session, l.getId()),
                    "Your claim was sent to the seller, who will approve or decline it. Until then no one else can "
                            + "claim the item." + follow);
        }
        shell.refresh(); // A1: the availability shown is refreshed whatever happened
    }

    // ---------------------------------------------------------------- S1 Report Listing

    private void report(Listing l) {
        Services svc = Services.get();
        if (svc.reports().hasReported(session, l.getId())) { // A2: Listing Already Reported
            Dialogs.info("Already reported", "You have already reported this listing. The administrator will review it.");
            return;
        }
        // A3 (empty reason) cannot happen: the button stays disabled until a reason is written. A4: Cancel.
        Dialogs.reason("Report listing", "Why are you reporting \"" + l.getTitle() + "\"?", "Submit report")
                .ifPresent(why -> Dialogs.attempt(() -> svc.reports().report(session, l.getId(), why),
                        "Your report has been submitted. The administrator will review the listing."));
        refresh();
    }

    // ---------------------------------------------------------------- details, description, reviews

    private Node details(Listing l) {
        Services svc = Services.get();
        Facts facts = new Facts()
                .add("Category", l.getCategory().label())
                .add("Listing type", l.getListingType().label());
        switch (l.getListingType()) {
            case SELL -> facts.add("Price", Format.money(l.getPrice()));
            case LEND -> facts.add("Lending duration", "up to " + Format.duration(l.getLendingDuration()));
            case GIVEAWAY -> facts.add("Price", "Free (giveaway)");
        }
        facts.add("Condition", l.getCondition().label())
                .add("Meet-up location", l.getMeetupLocation().label());
        suggestion(l).ifPresent(s -> facts.add("Suggested for you", s));
        facts.add("Posted", Format.dateTime(l.getPostedAt()));
        String seller = l.getSellerUsername();
        Hyperlink name = new Hyperlink(Format.person(svc.users().displayName(seller), seller));
        name.setOnAction(e -> shell.showSeller(seller));
        name.setPadding(Insets.EMPTY);
        facts.add("Seller", name)
                .add("Seller rating", Format.rating(svc.reviews().averageRating(seller), svc.reviews().ratingCount(seller)));
        return Ui.card(10, Ui.title("Details"), facts);
    }

    /**
     * The meet-up point nearest to where the buyer lives, if they recorded a residence: "Student
     * Halls (near Hall III)", noting when it is also the listing's own meet-up location.
     */
    private Optional<String> suggestion(Listing l) {
        String home = Services.get().users().me(session) instanceof Buyer b ? b.getResidenceHall() : null;
        return MeetupLocation.nearestTo(home).map(m -> m.label() + " (near " + home + ")"
                + (m == l.getMeetupLocation() ? ", the listing's own meet-up location" : ""));
    }

    private static Node description(Listing l) {
        Label text = new Label(l.getDescription());
        text.setWrapText(true);
        text.setMinWidth(0);
        text.setPrefWidth(0);
        text.setMaxWidth(Double.MAX_VALUE);
        return Ui.card(10, Ui.title("Description"), text);
    }

    private Node reviews(Listing l) {
        String seller = l.getSellerUsername();
        List<Review> reviews = Services.get().reviews().visibleForSeller(seller);
        VBox card = Ui.card(10, Ui.title("Reviews of " + Services.get().users().displayName(seller)));
        if (reviews.isEmpty()) card.getChildren().add(Ui.muted("This seller has no reviews yet."));
        reviews.forEach(r -> card.getChildren().add(BuyerUi.review(r)));
        return card;
    }
}

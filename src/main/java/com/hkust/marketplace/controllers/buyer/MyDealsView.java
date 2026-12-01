package com.hkust.marketplace.controllers.buyer;

import com.hkust.marketplace.models.*;
import com.hkust.marketplace.security.Session;
import com.hkust.marketplace.services.Services;
import com.hkust.marketplace.ui.*;
import com.hkust.marketplace.utils.Format;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * UC-B07 Manage My Deals (Task 1.6): the buyer's open offers, borrow requests and claims, the
 * deals in progress, the past deals and the closed requests, each with the item, the seller,
 * the type, the status and, for a borrowing, the due date. Each item offers only the actions
 * that apply to it (A2): answer a counter-offer (S1), return a borrowed item (S2), confirm a
 * purchase or claim was received (S3, then rate the seller: UC-B11), rate a past deal, and on
 * every item view the listing (UC-B04) and chat with the seller (UC-B06).
 */
final class MyDealsView extends VBox {
    private final Session session;
    private final BuyerDashboardController shell;
    /** The request or deal a notification points to, outlined; scrolled to the first time only. */
    private String focusId;
    private boolean scrolled;

    MyDealsView(Session session, BuyerDashboardController shell) {
        super(16);
        this.session = session;
        this.shell = shell;
    }

    void focus(String requestOrDealId) {
        focusId = requestOrDealId;
        scrolled = false;
    }

    void refresh() {
        Services svc = Services.get();
        List<DealRequest> requests = svc.requests().forBuyer(session);
        List<Deal> deals = svc.deals().forBuyer(session);
        if (requests.isEmpty() && deals.isEmpty()) { // A1: No Deals
            Button browse = Ui.button("Browse the marketplace", "btn-primary");
            browse.setOnAction(e -> shell.showBrowse());
            VBox empty = new VBox(12, new EmptyState("🤝", "There are no deals yet",
                    "Make an offer, ask to borrow or claim an item, and follow it here."), browse);
            empty.setAlignment(Pos.CENTER);
            getChildren().setAll(empty);
            return;
        }
        String focus = dealFor(focusId, deals);
        List<Node> page = new ArrayList<>();
        long counters = requests.stream().filter(r -> r.getStatus() == RequestStatus.COUNTERED).count();
        if (counters > 0) {
            page.add(Ui.note(counters == 1 ? "You have a counter-offer to answer: accept or decline it below."
                    : "You have " + counters + " counter-offers to answer: accept or decline them below."));
        }
        section(page, "Open requests", requests.stream().filter(DealRequest::isOpen).map(r -> requestRow(r, focus)).toList());
        section(page, "Deals in progress", deals.stream().filter(d -> d.getStatus() == DealStatus.IN_PROGRESS)
                .map(d -> dealRow(d, focus)).toList());
        section(page, "Past deals", deals.stream().filter(d -> d.getStatus() != DealStatus.IN_PROGRESS)
                .map(d -> dealRow(d, focus)).toList());
        section(page, "Declined and cancelled requests", requests.stream()
                .filter(r -> r.getStatus() == RequestStatus.DECLINED || r.getStatus() == RequestStatus.CANCELLED)
                .map(r -> requestRow(r, focus)).toList());
        getChildren().setAll(page);
    }

    /** An accepted request is shown as its deal, so a notification about it outlines the deal. */
    private static String dealFor(String id, List<Deal> deals) {
        if (id == null) return null;
        return deals.stream().filter(d -> d.getRequestId().equals(id)).map(Deal::getId).findFirst().orElse(id);
    }

    private static void section(List<Node> page, String title, List<Node> rows) {
        if (rows.isEmpty()) return;
        page.add(Ui.title(title + " (" + rows.size() + ")"));
        VBox list = new VBox(10);
        list.getChildren().addAll(rows);
        page.add(list);
    }

    private void outlineIfFocused(Node row, String id, String focus) {
        if (!id.equals(focus)) return;
        Ui.focus(row, !scrolled);
        scrolled = true;
    }

    // ---------------------------------------------------------------- requests

    private Node requestRow(DealRequest r, String focus) {
        Services svc = Services.get();
        Listing l = svc.listings().get(session, r.getListingId());
        String seller = svc.users().displayName(l.getSellerUsername());
        HBox head = new HBox(10, Ui.bold(l.getTitle()), Ui.hgrow(), Badges.request(r.getStatus()));
        head.setAlignment(Pos.CENTER_LEFT);
        VBox card = Ui.card(6, head,
                Ui.muted(r.getKind() + " · Seller: " + seller + " · Sent " + Format.dateTime(r.getCreatedAt())),
                Ui.muted(BuyerUi.requestTerms(r, l)));
        if (r.getMessage() != null) card.getChildren().add(Ui.note("Your message: “" + r.getMessage() + "”"));
        List<Node> actions = new ArrayList<>();
        if (r.getStatus() == RequestStatus.COUNTERED) { // S1: Respond To Counter-Offer
            VBox counter = new VBox(4, Ui.bold(seller + " countered: " + BuyerUi.counterTerms(r)));
            if (r.getCounterMessage() != null) counter.getChildren().add(Ui.note("“" + r.getCounterMessage() + "”"));
            counter.getStyleClass().add("note-box");
            card.getChildren().add(counter);
            Button accept = Ui.button("Accept counter-offer", "btn-success", "btn-sm");
            accept.setOnAction(e -> respond(r, l, true));
            Button decline = Ui.button("Decline counter-offer", "btn-danger", "btn-sm");
            decline.setOnAction(e -> respond(r, l, false));
            actions.add(accept);
            actions.add(decline);
        } else if (r.getStatus() == RequestStatus.PENDING) {
            card.getChildren().add(Ui.small("Waiting for the seller's answer."));
            Button withdraw = Ui.button("Withdraw", "btn-danger", "btn-sm");
            withdraw.setOnAction(e -> withdraw(r, l));
            actions.add(withdraw);
        }
        actions.add(BuyerUi.small("View listing", () -> shell.showListing(l.getId())));
        actions.add(BuyerUi.small("💬 Chat", () -> shell.openChat(l.getId())));
        card.getChildren().add(BuyerUi.actions(actions.toArray(Node[]::new)));
        outlineIfFocused(card, r.getId(), focus);
        return card;
    }

    /** The buyer takes back a request the seller has not answered yet. */
    private void withdraw(DealRequest r, Listing l) {
        String kind = r.getKind().toLowerCase();
        if (!Dialogs.confirm("Withdraw " + kind, "Withdraw your " + kind + " for \"" + l.getTitle() + "\"? The seller is "
                + "told, and you can send a new one from the listing page.", "Withdraw")) {
            return; // cancelled: nothing changes
        }
        Dialogs.attempt(() -> Services.get().requests().withdraw(session, r.getId()), "Your " + kind + " was withdrawn.");
        shell.refresh();
    }

    private void respond(DealRequest r, Listing l, boolean accept) {
        String terms = BuyerUi.counterTerms(r);
        boolean confirmed = accept
                ? Dialogs.confirm("Accept counter-offer", r instanceof Offer
                ? "Buy \"" + l.getTitle() + "\" for " + terms + "? The item is then reserved for you."
                : "Borrow \"" + l.getTitle() + "\" " + terms + "?", "Accept")
                : Dialogs.confirm("Decline counter-offer", "Decline the counter-offer for \"" + l.getTitle() + "\"? Your "
                + r.getKind().toLowerCase() + " will be closed; you can send a new one from the listing page.", "Decline");
        if (!confirmed) return; // cancelled: nothing changes
        // A3 (counter-offer no longer valid) is refused by the service with the reason shown.
        Dialogs.attempt(() -> Services.get().requests().respondToCounter(session, r.getId(), accept),
                accept ? "Counter-offer accepted: the deal is now in progress." : "Counter-offer declined.");
        shell.refresh();
    }

    // ---------------------------------------------------------------- deals

    private Node dealRow(Deal d, String focus) {
        Services svc = Services.get();
        String title = svc.deals().listingTitle(d);
        String seller = svc.users().displayName(d.getSellerUsername());
        HBox head = new HBox(10, Ui.bold(title), Ui.hgrow(), BuyerUi.dealBadges(d));
        head.setAlignment(Pos.CENTER_LEFT);
        String terms = switch (d.getDealType()) {
            case PURCHASE -> " · " + Format.money(d.getAgreedPrice());
            case BORROW -> d.getStatus() == DealStatus.IN_PROGRESS ? " · due " + Format.dateTimeSeconds(d.getDueDate()) : "";
            case GIVEAWAY -> " · free";
        };
        boolean started = svc.deals().hasStarted(d);
        VBox card = Ui.card(6, head, Ui.muted("Seller: " + seller + terms), Ui.small(dates(d, started)));
        List<Node> actions = new ArrayList<>();
        if (d.getStatus() == DealStatus.IN_PROGRESS && d.getDealType() == DealType.BORROW) {
            Button ret = Ui.button("Return item", "btn-primary", "btn-sm");
            // Before the borrowing starts the button is muted, and pressing it says when it starts (A2).
            if (!started) ret.getStyleClass().add("btn-locked");
            ret.setOnAction(e -> returnItem(d, title));
            actions.add(ret);
        } else if (d.getStatus() == DealStatus.IN_PROGRESS) {
            Button done = Ui.button("Mark as complete", "btn-success", "btn-sm");
            done.setOnAction(e -> complete(d, title));
            actions.add(done);
        } else if (d.getStatus().isFinished()) {
            Optional<Review> review = svc.reviews().forDeal(session, d.getId());
            if (review.isPresent()) {
                card.getChildren().add(new HBox(8, Ui.small("Your rating:"), Ui.stars(review.get().getStars())));
            } else {
                Button rate = Ui.button("Rate seller", "btn-gold", "btn-sm");
                rate.setOnAction(e -> {
                    RateSellerDialog.rate(session, d, "Rate " + seller + " for \"" + title + "\"");
                    shell.refresh();
                });
                actions.add(rate);
            }
        }
        actions.add(BuyerUi.small("View listing", () -> shell.showListing(d.getListingId())));
        actions.add(BuyerUi.small("💬 Chat", () -> shell.openChat(d.getListingId())));
        card.getChildren().add(BuyerUi.actions(actions.toArray(Node[]::new)));
        outlineIfFocused(card, d.getId(), focus);
        return card;
    }

    /** "Started …" (or "Starts …" for a borrowing accepted for a later start), then how it ended. */
    private static String dates(Deal d, boolean started) {
        String start = (started ? "Started " : "Starts ") + Format.dateTimeSeconds(d.getStartDate());
        return switch (d.getStatus()) {
            case IN_PROGRESS -> start;
            case COMPLETED -> start + " · completed " + Format.dateTimeSeconds(d.getCompletedDate());
            case RETURNED -> start + " · returned " + Format.dateTimeSeconds(d.getCompletedDate());
            case AUTO_RETURNED -> start + " · returned automatically at its due date, "
                    + Format.dateTimeSeconds(d.getCompletedDate());
            case CANCELLED -> start + " · cancelled " + Format.dateTimeSeconds(d.getCompletedDate());
        };
    }

    /**
     * S2: Return Borrowed Item, once the borrowing period has started. The seller can be rated
     * later, from Past deals or Deal History.
     */
    private void returnItem(Deal d, String title) {
        if (!Services.get().deals().hasStarted(d)) { // A2: the activity does not apply yet
            Dialogs.info("Borrowing not started", "Your borrowing of \"" + title + "\" starts on "
                    + Format.dateTimeSeconds(d.getStartDate()) + ". You can return the item once the borrowing period "
                    + "has started.");
            return;
        }
        if (!Dialogs.confirm("Return item", "Confirm that \"" + title + "\" has been returned to the seller? It is due back on "
                + Format.dateTimeSeconds(d.getDueDate()) + ".", "Confirm return")) {
            return; // A5: Cancel Activity
        }
        // A4 (already auto-returned) is refused by the service with that reason.
        Dialogs.attempt(() -> Services.get().deals().returnItem(session, d.getId()), "\"" + title
                + "\" is marked as returned and added to your deal history, where you can rate the seller.");
        shell.refresh();
    }

    /** S3: Complete Deal; then, at {Deal Completed}, the buyer is asked to rate the seller (UC-B11). */
    private void complete(Deal d, String title) {
        if (!Dialogs.confirm("Complete deal", "Confirm that you have received \"" + title + "\"?", "Confirm")) {
            return; // A5: Cancel Activity
        }
        if (Dialogs.attempt(() -> Services.get().deals().complete(session, d.getId()), null)) promptRating(d, title);
        shell.refresh();
    }

    private void promptRating(Deal d, String title) {
        Deal finished = Services.get().deals().get(session, d.getId());
        String seller = Services.get().users().displayName(d.getSellerUsername());
        RateSellerDialog.rate(session, finished, "Deal completed. How was " + seller + "? Rate the seller for \"" + title + "\".");
    }

    /** For the sidebar: counter-offers waiting for the buyer's answer. */
    static long countersWaiting(Session session) {
        return Services.get().requests().forBuyer(session).stream()
                .filter(r -> r.getStatus() == RequestStatus.COUNTERED).count();
    }
}

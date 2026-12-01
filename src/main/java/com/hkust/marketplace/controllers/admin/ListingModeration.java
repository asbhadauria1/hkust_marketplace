package com.hkust.marketplace.controllers.admin;

import com.hkust.marketplace.models.*;
import com.hkust.marketplace.security.Session;
import com.hkust.marketplace.services.Services;
import com.hkust.marketplace.ui.*;
import com.hkust.marketplace.utils.Format;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;

import java.util.List;
import java.util.Optional;

/**
 * The Admin's actions on one listing, shared by Manage All Listings and the notification board
 * (UC-A07): the full details of a listing, Remove Listing (S3) and Handle Reports (S4).
 */
final class ListingModeration {
    private ListingModeration() { }

    // ---------------------------------------------------------------- details

    /** Shows every detail of a listing: photos, fields, seller and rating, requests, deals and reports. */
    static void showDetails(Session session, Listing l) {
        Dialogs.details("Listing details", details(session, l));
    }

    static VBox details(Session session, Listing l) {
        Services svc = Services.get();
        String seller = l.getSellerUsername();
        HBox head = new HBox(10, Ui.bold(l.getTitle()), Ui.hgrow(), Badges.type(l.getListingType()), Badges.listing(l.getStatus()));
        head.setAlignment(Pos.CENTER_LEFT);
        Facts facts = new Facts()
                .add("Seller", Format.person(svc.users().displayName(seller), seller) + " · "
                        + Format.rating(svc.reviews().averageRating(seller), svc.reviews().ratingCount(seller)))
                .add("Category", l.getCategory().label())
                .add("Condition", l.getCondition().label())
                .add(l.getListingType() == ListingType.LEND ? "Lending duration" : "Price", Format.terms(l))
                .add("Meet-up location", l.getMeetupLocation().label())
                .add("Availability", svc.listings().availability(l))
                .add("Submitted", Format.dateTime(l.getSubmittedAt()))
                .add("Posted (approved)", Format.dateTime(l.getPostedAt()))
                .add("Views", String.valueOf(l.getViewCount()));
        if (l.getRejectionReason() != null) facts.add("Rejection reason", l.getRejectionReason());
        if (l.getRemovalReason() != null) facts.add("Removal reason", l.getRemovalReason());

        VBox box = new VBox(14, head, new PhotoGallery(l.getPhotos()), facts,
                Ui.title("Description"), Ui.muted(l.getDescription()));

        List<DealRequest> requests = svc.requests().forListing(session, l.getId());
        box.getChildren().add(Ui.title("Offers, borrow requests and claims (" + requests.size() + ")"));
        if (requests.isEmpty()) box.getChildren().add(Ui.muted("None."));
        for (DealRequest r : requests) {
            box.getChildren().add(line(r.getKind() + " by " + Format.person(svc.users().displayName(r.getBuyerUsername()),
                    r.getBuyerUsername()) + " · " + requestTerms(r) + " · " + Format.dateTime(r.getCreatedAt()),
                    Badges.request(r.getStatus())));
        }

        List<Deal> deals = svc.deals().all(session).stream().filter(d -> d.getListingId().equals(l.getId())).toList();
        box.getChildren().add(Ui.title("Deals (" + deals.size() + ")"));
        if (deals.isEmpty()) box.getChildren().add(Ui.muted("None."));
        for (Deal d : deals) {
            box.getChildren().add(line(d.getDealType().sellerLabel() + " to @" + d.getBuyerUsername() + " · started "
                    + Format.dateTime(d.getStartDate()) + (d.getCompletedDate() != null
                    ? " · finished " + Format.dateTime(d.getCompletedDate()) : ""), Badges.deal(d.getStatus())));
        }

        List<ListingReport> reports = svc.reports().history(session, l.getId());
        box.getChildren().add(Ui.title("Reports (" + reports.size() + ")"));
        if (reports.isEmpty()) box.getChildren().add(Ui.muted("None."));
        for (ListingReport r : reports) {
            box.getChildren().add(line("@" + r.getReporterUsername() + " · " + Format.dateTime(r.getReportedAt()) + " · “"
                    + r.getReason() + "”", Badges.of(r.getStatus().label(), switch (r.getStatus()) {
                        case OPEN -> "pending";
                        case DISMISSED -> "neutral";
                        case RESOLVED -> "live";
                    })));
        }
        return box;
    }

    private static HBox line(String text, Node badge) {
        HBox row = new HBox(10, Ui.muted(text), Ui.hgrow(), badge);
        row.setAlignment(Pos.CENTER_LEFT);
        return row;
    }

    /** What a request proposes: the offered price, the borrowing period or a claim, with any counter-offer. */
    static String requestTerms(DealRequest r) {
        if (r instanceof Offer o) {
            return "offered " + Format.money(o.getOfferPrice())
                    + (o.getCounterPrice() != null ? " · countered " + Format.money(o.getCounterPrice()) : "");
        }
        if (r instanceof BorrowRequest b) {
            return Format.dateTimeSeconds(b.getProposedStart()) + " → " + Format.dateTimeSeconds(b.getProposedEnd())
                    + (b.getCounterStart() != null ? " · countered " + Format.dateTimeSeconds(b.getCounterStart())
                    + " → " + Format.dateTimeSeconds(b.getCounterEnd()) : "");
        }
        return "claim";
    }

    // ---------------------------------------------------------------- S3 Remove Listing

    /**
     * Removes a listing after a written reason and a confirmation that lists what will happen. A
     * listing that cannot be removed now (already removed, or lent with its borrowing under way)
     * is refused before any input (UC-A07 A3). Returns true if it was removed.
     */
    static boolean remove(Session session, Listing l) {
        Optional<String> refusal = Services.get().listings().removalRefusal(session, l.getId());
        if (refusal.isPresent()) {
            Dialogs.info("Cannot remove \"" + l.getTitle() + "\"", refusal.get());
            return false;
        }
        int open = Services.get().listings().adminOpenRequestCount(session, l.getId());
        long reports = Services.get().reports().openReportCount(session, l.getId());
        // Reserved, or lent for a borrowing that has not started yet: removing cancels that deal.
        boolean dealInProgress = Services.get().deals().all(session).stream()
                .anyMatch(d -> d.getListingId().equals(l.getId()) && d.getStatus() == DealStatus.IN_PROGRESS);
        Optional<String> reason = Dialogs.reason("Remove listing", "Why are you removing \"" + l.getTitle() + "\"?\n"
                + "The reason is sent to the seller" + (open > 0 || dealInProgress ? " and to the buyers affected." : "."),
                "Continue");
        if (reason.isEmpty()) return false;
        StringBuilder effects = new StringBuilder("• It disappears from the marketplace and the seller is notified.");
        if (open > 0) effects.append("\n• ").append(open).append(" open offer(s), borrow request(s) or claim(s) are cancelled ")
                .append("and those buyers notified.");
        if (dealInProgress) effects.append("\n• The deal in progress is cancelled and its buyer notified.");
        if (reports > 0) effects.append("\n• ").append(reports).append(" open report(s) are marked resolved.");
        if (!Dialogs.confirm("Remove listing", "Remove \"" + l.getTitle() + "\"?\n\n" + effects + "\n\nReason: "
                + reason.get(), "Remove listing")) return false;
        return Dialogs.attempt(() -> Services.get().listings().remove(session, l.getId(), reason.get()),
                "\"" + l.getTitle() + "\" was removed. The seller and the affected buyers were notified.");
    }

    // ---------------------------------------------------------------- S4 Handle Reports

    /**
     * Shows the open reports on a listing with each reporter and reason, then dismisses them or
     * removes the listing. Returns true if anything changed.
     */
    static boolean handleReports(Session session, Listing l) {
        List<ListingReport> open = Services.get().reports().openReports(session, l.getId());
        if (open.isEmpty()) {
            Dialogs.info("No open reports", "\"" + l.getTitle() + "\" has no open reports.");
            return false;
        }
        Dialog<ButtonType> d = new Dialog<>();
        d.setTitle("Handle reports");
        d.setHeaderText(open.size() + " open report(s) on \"" + l.getTitle() + "\"");
        Dialogs.style(d);
        ButtonType dismiss = new ButtonType("Dismiss reports", ButtonBar.ButtonData.OTHER);
        ButtonType remove = new ButtonType("Remove listing…", ButtonBar.ButtonData.OK_DONE);
        d.getDialogPane().getButtonTypes().addAll(dismiss, remove, ButtonType.CANCEL);

        HBox summary = new HBox(12, new PhotoView(l.getThumbnail().map(Photo::getImageFile).orElse(null), PhotoView.Size.THUMB),
                new VBox(4, Ui.bold(l.getTitle()), Ui.muted("Seller: " + Format.person(
                        Services.get().users().displayName(l.getSellerUsername()), l.getSellerUsername())
                        + " · " + l.getListingType().label() + " · " + Format.terms(l)), Badges.listing(l.getStatus())));
        summary.setAlignment(Pos.CENTER_LEFT);
        VBox list = new VBox(10);
        for (ListingReport r : open) {
            list.getChildren().add(Ui.card(4, Ui.bold("Reported by " + Format.person(
                            Services.get().users().displayName(r.getReporterUsername()), r.getReporterUsername())),
                    Ui.muted("“" + r.getReason() + "”"), Ui.small(Format.dateTime(r.getReportedAt()))));
        }
        VBox content = new VBox(14, summary, list, Ui.small("Dismiss keeps the listing as it is. Remove takes it off the "
                + "marketplace and marks these reports resolved."));
        d.getDialogPane().setContent(Fit.dialogContent(content));

        ButtonType choice = d.showAndWait().orElse(ButtonType.CANCEL);
        if (choice == dismiss) {
            if (!Dialogs.confirm("Dismiss reports", "Dismiss " + open.size() + " report(s) on \"" + l.getTitle()
                    + "\"? The listing stays as it is.", "Dismiss reports")) return false;
            return Dialogs.attempt(() -> Services.get().reports().dismiss(session, l.getId()), "The reports were dismissed.");
        }
        return choice == remove && remove(session, l);
    }
}

package com.hkust.marketplace.controllers.admin;

import com.hkust.marketplace.models.Review;
import com.hkust.marketplace.security.Session;
import com.hkust.marketplace.services.ReviewService;
import com.hkust.marketplace.services.Services;
import com.hkust.marketplace.services.ValidationException;
import com.hkust.marketplace.ui.*;
import com.hkust.marketplace.utils.Format;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.util.StringConverter;

import java.util.Arrays;
import java.util.List;
import java.util.OptionalDouble;

/**
 * UC-A08 Moderate Seller Ratings (Task 3.8): an overview of every seller's average rating (over
 * visible ratings only) and every rating buyers have given, newest first, with the seller, buyer,
 * stars, review, date, whether the seller flagged it and whether it is hidden. Ratings can be
 * filtered by user (buyer or seller), score, date range and "flagged only". Hiding a rating
 * removes it from other users' view and from the seller's average; it can be unhidden. A flagged
 * rating the Admin finds acceptable can be kept visible, which clears the flag.
 */
final class RatingsView extends VBox {
    private final Session session;
    private final AdminDashboardController nav;
    private final GridPane overview = new GridPane();
    private final TextField user = Filters.search("Buyer or seller…", this::refresh);
    private final ComboBox<Integer> stars = new ComboBox<>();
    private final DatePicker from = Filters.date("Rated from", this::refresh);
    private final DatePicker to = Filters.date("Rated until", this::refresh);
    private final CheckBox flaggedOnly = new CheckBox("Flagged only");
    private final Label error = Ui.errorLine();
    private final Label count = Ui.muted("");
    private final VBox cards = new VBox(12);
    private String focusId;
    private boolean scrollToFocus;

    RatingsView(Session session, AdminDashboardController nav) {
        super(14);
        this.session = session;
        this.nav = nav;
        overview.setHgap(28);
        overview.setVgap(4);
        overview.getStyleClass().add("card");
        overview.setMaxWidth(Region.USE_PREF_SIZE);
        buildStarsFilter();
        flaggedOnly.selectedProperty().addListener((o, a, b) -> refresh());
        Button clear = Ui.button("Clear filters", "btn-outline", "btn-sm");
        clear.setOnAction(e -> {
            user.clear();
            stars.setValue(null);
            from.setValue(null);
            to.setValue(null);
            flaggedOnly.setSelected(false);
        });
        getChildren().addAll(Ui.title("Sellers"), Ui.small("Averages count visible ratings only. Click a seller "
                        + "to show their ratings."), overview, Ui.title("Ratings"),
                Filters.bar(user, stars, from, to, flaggedOnly, clear), error, count, cards);
    }

    /**
     * The per-seller overview: a grid whose columns are as wide as their content. Clicking a
     * seller's name shows that seller's ratings below.
     */
    private void renderOverview(List<ReviewService.SellerRatingSummary> sellers) {
        overview.getChildren().clear();
        if (sellers.isEmpty()) {
            overview.add(Ui.muted("No seller has been rated yet."), 0, 0);
            return;
        }
        String[] headers = {"Seller", "Average", "Visible ratings", "Hidden", "Flagged"};
        for (int c = 0; c < headers.length; c++) {
            Label h = new Label(headers[c]);
            h.getStyleClass().add("fact-label");
            overview.add(h, c, 0);
        }
        int row = 1;
        for (ReviewService.SellerRatingSummary s : sellers) {
            Hyperlink name = new Hyperlink(Format.person(s.sellerName(), s.sellerUsername()));
            name.setOnAction(e -> user.setText(s.sellerUsername()));
            overview.addRow(row++, name,
                    new Label(s.average().isPresent() ? String.format("%.1f ★", s.average().getAsDouble()) : "—"),
                    new Label(String.valueOf(s.visible())), new Label(String.valueOf(s.hidden())),
                    new Label(String.valueOf(s.flagged())));
        }
    }

    private void buildStarsFilter() {
        stars.getItems().add(null);
        stars.getItems().addAll(Arrays.asList(5, 4, 3, 2, 1));
        StringConverter<Integer> label = new StringConverter<>() {
            @Override public String toString(Integer n) { return n == null ? "All scores" : Format.stars(n) + "  (" + n + ")"; }
            @Override public Integer fromString(String s) { return null; }
        };
        stars.setConverter(label);
        stars.setButtonCell(new ListCell<>() {
            @Override protected void updateItem(Integer n, boolean empty) {
                super.updateItem(n, empty);
                setText(empty ? "All scores" : label.toString(n));
            }
        });
        stars.valueProperty().addListener((o, a, b) -> refresh());
    }

    /** Outlines the rating a notification points to (UC-A06). */
    void focus(String reviewId) {
        focusId = reviewId;
        scrollToFocus = true;
    }

    void refresh() {
        renderOverview(Services.get().reviews().sellerSummaries(session));

        cards.getChildren().clear();
        List<Review> reviews;
        try {
            reviews = Services.get().reviews().search(session, new ReviewService.RatingQuery(user.getText(),
                    stars.getValue(), from.getValue(), to.getValue(), flaggedOnly.isSelected()));
            Ui.showError(error, null);
        } catch (ValidationException e) { // UC-A08 A2: Invalid Date Range
            Ui.showError(error, e.getMessage());
            count.setText("");
            return;
        }
        boolean filtered = !user.getText().isBlank() || stars.getValue() != null || from.getValue() != null
                || to.getValue() != null || flaggedOnly.isSelected();
        if (reviews.isEmpty()) {
            count.setText("");
            cards.getChildren().add(filtered
                    ? new EmptyState("🔎", "No ratings match the criteria", "Change the filters or clear them.")
                    : new EmptyState("⭐", "There are no ratings yet", "Buyers rate sellers after a finished deal."));
            return;
        }
        long hidden = reviews.stream().filter(Review::isHidden).count();
        long flagged = reviews.stream().filter(Review::isFlagged).count();
        count.setText(reviews.size() + " rating(s)" + (filtered ? " match the criteria" : ", newest first") + " · "
                + flagged + " flagged · " + hidden + " hidden");
        reviews.forEach(r -> cards.getChildren().add(card(r)));
    }

    private Node card(Review r) {
        Services svc = Services.get();
        String seller = Format.person(svc.users().displayName(r.getSellerUsername()), r.getSellerUsername());
        String buyer = Format.person(svc.users().displayName(r.getBuyerUsername()), r.getBuyerUsername());
        String listing = svc.listings().get(session, r.getListingId()).getTitle();
        HBox head = new HBox(10, Ui.stars(r.getStars()), Ui.bold("Seller: " + seller), Ui.hgrow(),
                Ui.small(Format.dateTime(r.getCreatedAt())));
        head.setAlignment(Pos.CENTER_LEFT);
        Label comment = new Label("“" + r.getComment() + "”");
        comment.getStyleClass().add("quote");
        comment.setWrapText(true);
        VBox card = Ui.card(6, head, Ui.muted("Rated by " + buyer + " · for \"" + listing + "\""), comment);
        if (r.getSellerReply() != null) card.getChildren().add(Ui.muted("↳ Seller's reply: " + r.getSellerReply()));

        HBox state = new HBox(8);
        state.setAlignment(Pos.CENTER_LEFT);
        if (r.isFlagged()) {
            state.getChildren().addAll(Badges.of("Flagged by seller", "pending"), Ui.small("Reason: " + r.getFlagReason()));
        }
        if (r.isHidden()) state.getChildren().add(Badges.of("Hidden from users", "rejected"));
        if (!state.getChildren().isEmpty()) card.getChildren().add(state);

        HBox actions = new HBox(8);
        if (r.isHidden()) {
            Button unhide = Ui.button("Unhide", "btn-success", "btn-sm");
            unhide.setOnAction(e -> setHidden(r, false));
            actions.getChildren().add(unhide);
        } else {
            Button hide = Ui.button("Hide rating", "btn-danger", "btn-sm");
            hide.setOnAction(e -> setHidden(r, true));
            actions.getChildren().add(hide);
            if (r.isFlagged()) {
                Button keep = Ui.button("Keep visible (dismiss flag)", "btn-outline", "btn-sm");
                keep.setOnAction(e -> {
                    if (Dialogs.confirm("Keep rating visible", "Keep this " + r.getStars() + "★ rating visible?\n\nThe "
                            + "seller's flag is cleared and the seller is told the rating stays.", "Keep visible")) {
                        Dialogs.attempt(() -> Services.get().reviews().dismissFlag(session, r.getId()),
                                "The flag was dismissed; the rating stays visible.");
                        nav.refresh();
                    }
                });
                actions.getChildren().add(keep);
            }
        }
        card.getChildren().add(actions);
        if (r.getId().equals(focusId)) {
            Ui.focus(card, scrollToFocus);
            scrollToFocus = false;
        }
        return card;
    }

    /** UC-A08 S1 Hide Rating and the UNHIDE activity, showing how the seller's average changes. */
    private void setHidden(Review r, boolean hide) {
        List<Review> visible = Services.get().reviews().visibleForSeller(r.getSellerUsername());
        OptionalDouble before = visible.stream().mapToInt(Review::getStars).average();
        OptionalDouble after = hide
                ? visible.stream().filter(v -> !v.getId().equals(r.getId())).mapToInt(Review::getStars).average()
                : java.util.stream.Stream.concat(visible.stream(), java.util.stream.Stream.of(r)).mapToInt(Review::getStars).average();
        String change = "The seller's average rating changes from " + avg(before) + " to " + avg(after) + ".";
        String msg = hide
                ? "Hide this " + r.getStars() + "★ rating by @" + r.getBuyerUsername() + "?\n\n• It is no longer shown to "
                + "other users.\n• " + change + (r.isFlagged() ? "\n• The seller's flag is resolved." : "")
                + "\n• The seller and the buyer are notified."
                : "Show this " + r.getStars() + "★ rating by @" + r.getBuyerUsername() + " again?\n\n• " + change
                + "\n• The seller and the buyer are notified.";
        String action = hide ? "Hide rating" : "Unhide";
        if (!Dialogs.confirm(action, msg, action)) return;
        Dialogs.attempt(() -> Services.get().reviews().setHidden(session, r.getId(), hide),
                hide ? "The rating is now hidden." : "The rating is visible again.");
        nav.refresh();
    }

    private static String avg(OptionalDouble a) {
        return a.isPresent() ? String.format("%.1f ★", a.getAsDouble()) : "no rating";
    }
}

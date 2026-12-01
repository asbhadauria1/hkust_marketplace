package com.hkust.marketplace.controllers.buyer;

import com.hkust.marketplace.models.Deal;
import com.hkust.marketplace.models.Review;
import com.hkust.marketplace.security.Session;
import com.hkust.marketplace.services.Services;
import com.hkust.marketplace.ui.Dialogs;
import com.hkust.marketplace.ui.Facts;
import com.hkust.marketplace.ui.Ui;
import com.hkust.marketplace.utils.AppConfig;
import com.hkust.marketplace.utils.Format;
import javafx.application.Platform;
import javafx.beans.property.IntegerProperty;
import javafx.beans.property.SimpleIntegerProperty;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;

import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;

/**
 * UC-B11 Rate Seller (Task 1.10): a form showing the deal and the seller, a 1–5 star picker and
 * a written review. The service checks it: a missing star rating (A2) or an empty review (A3)
 * keeps the form open with the reason shown. A deal already rated shows its rating instead (A1);
 * cancelling leaves the deal unrated, to be rated later from the history (A4).
 */
final class RateSellerDialog {
    private static final String[] MEANING = {"", "Poor", "Fair", "Good", "Very good", "Excellent"};

    private RateSellerDialog() { }

    /** Opens the rating form for a finished deal; {@code header} says why. Returns true if a rating was submitted. */
    static boolean rate(Session session, Deal d, String header) {
        Services svc = Services.get();
        Optional<Review> existing = svc.reviews().forDeal(session, d.getId());
        if (existing.isPresent()) { // A1: Deal Already Rated
            Dialogs.details("You have already rated this deal", rating(existing.get()));
            return false;
        }
        String seller = svc.users().displayName(d.getSellerUsername());
        Dialog<Void> dialog = Dialogs.style(new Dialog<>());
        dialog.setTitle("Rate seller");
        dialog.setHeaderText(header);
        ButtonType submit = new ButtonType("Submit rating", ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().addAll(submit, ButtonType.CANCEL);

        IntegerProperty stars = new SimpleIntegerProperty(0);
        Label meaning = Ui.muted("Choose from 1 to 5 stars");
        List<Button> buttons = IntStream.rangeClosed(1, 5).mapToObj(n -> {
            Button b = new Button("☆");
            b.getStyleClass().add("star-button");
            b.setAccessibleText(n + (n == 1 ? " star" : " stars"));
            b.setTooltip(new Tooltip(n + " – " + MEANING[n]));
            b.setOnAction(e -> stars.set(n));
            return b;
        }).toList();
        stars.addListener((o, a, n) -> {
            for (int i = 0; i < buttons.size(); i++) buttons.get(i).setText(i < n.intValue() ? "★" : "☆");
            meaning.setText(n + " of 5 – " + MEANING[n.intValue()]);
        });
        HBox picker = new HBox(2);
        picker.getChildren().addAll(buttons);
        HBox starRow = new HBox(10, picker, meaning);
        starRow.setAlignment(Pos.CENTER_LEFT);

        TextArea review = new TextArea();
        review.setPromptText("What was the deal like? (required)");
        review.setWrapText(true);
        review.setPrefRowCount(4);
        Label counter = Ui.small("0 / " + AppConfig.MESSAGE_MAX + " characters");
        review.textProperty().addListener((o, a, b) ->
                counter.setText(b.trim().length() + " / " + AppConfig.MESSAGE_MAX + " characters"));
        Label problem = Ui.errorLine();

        Facts deal = new Facts()
                .add("Item", svc.deals().listingTitle(d))
                .add("Seller", Format.person(seller, d.getSellerUsername()))
                .add("Deal", d.getDealType().buyerLabel() + " · " + d.getStatus().label() + " "
                        + Format.date(d.getCompletedDate()));
        dialog.getDialogPane().setContent(new VBox(10, deal, field("Your rating", starRow),
                field("Your review", new VBox(4, review, counter)), problem));
        Platform.runLater(() -> buttons.get(0).requestFocus());

        boolean done = Dialogs.submit(dialog, submit, problem,
                () -> svc.reviews().submit(session, d.getId(), stars.get(), review.getText()));
        if (done) Dialogs.info("Rating submitted", "Thank you – your rating of " + seller + " was submitted.");
        return done;
    }

    private static Node field(String caption, Node control) {
        Label c = new Label(caption);
        c.getStyleClass().add("field-label");
        return new VBox(5, c, control);
    }

    /** A rating as the buyer gave it: stars, date, review, the seller's reply and any moderation. */
    static Node rating(Review r) {
        HBox head = new HBox(10, Ui.stars(r.getStars()), Ui.small(Format.dateTime(r.getCreatedAt())));
        head.setAlignment(Pos.CENTER_LEFT);
        if (r.isHidden()) head.getChildren().add(Ui.small("Hidden by the administrator"));
        VBox box = new VBox(6, head, Ui.note("“" + r.getComment() + "”"));
        if (r.getSellerReply() != null) {
            box.getChildren().add(Ui.note("↳ Seller's reply (" + Format.date(r.getSellerReplyAt()) + "): " + r.getSellerReply()));
        }
        return box;
    }
}

package com.hkust.marketplace.controllers.seller;

import com.hkust.marketplace.models.Review;
import com.hkust.marketplace.security.Session;
import com.hkust.marketplace.services.ReviewService;
import com.hkust.marketplace.services.Services;
import com.hkust.marketplace.ui.*;
import com.hkust.marketplace.utils.Format;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;

import java.util.List;
import java.util.OptionalDouble;

/**
 * UC-S08 Handle Reviews (Task 2.9): average rating and every visible review; one reply per
 * review (sent to the buyer as a notification) and flagging a review for the Admin.
 */
final class SellerReviewsView extends VBox {
    SellerReviewsView(Session session, SellerDashboardController nav) {
        super(14);
        List<Review> reviews = Services.get().reviews().visibleForSeller(session.username());
        OptionalDouble avg = Services.get().reviews().averageRating(session.username());
        Label summary = Ui.title(avg.isPresent() ? String.format("%.1f ★ average from %d review(s)",
                avg.getAsDouble(), reviews.size()) : "No ratings yet");
        getChildren().add(summary);
        if (reviews.isEmpty()) {
            getChildren().add(new EmptyState("⭐", "No reviews yet", "Buyers can rate you after a completed deal."));
            return;
        }
        for (Review r : reviews) {
            Label stars = new Label("★".repeat(r.getStars()) + "☆".repeat(5 - r.getStars()));
            stars.setStyle("-fx-text-fill: #A68137; -fx-font-size: 16px;");
            HBox head = new HBox(10, stars, Ui.bold(Services.get().users().displayName(r.getBuyerUsername())), Ui.hgrow(),
                    Ui.small(Format.date(r.getCreatedAt())));
            head.setAlignment(Pos.CENTER_LEFT);
            String listing = Services.get().listings().get(session, r.getListingId()).getTitle();
            VBox card = Ui.card(6, head, Ui.muted("“" + r.getComment() + "”"), Ui.small("For: " + listing));
            if (r.getSellerReply() != null) {
                Label reply = Ui.muted("↳ Your reply (" + Format.date(r.getSellerReplyAt()) + "): " + r.getSellerReply());
                reply.setStyle("-fx-padding: 4 0 0 16;");
                card.getChildren().add(reply);
            }
            if (r.isFlagged()) {
                card.getChildren().add(Badges.of("Flagged — awaiting admin moderation", "pending"));
            } else if (ReviewService.wasFlagged(r)) {
                card.getChildren().add(Badges.of("Flag reviewed — the admin kept this review visible", "neutral"));
            }

            Button reply = Ui.button("Reply", "btn-outline", "btn-sm");
            reply.setDisable(r.getSellerReply() != null);
            reply.setOnAction(e -> Dialogs.text("Reply to review", "Your reply is shown under the review and sent "
                    + "to the buyer. Only one reply is allowed.", "Write your reply…", "Send reply").ifPresent(text -> {
                Dialogs.attempt(() -> Services.get().reviews().reply(session, r.getId(), text), "Your reply was sent.");
                nav.refresh();
            }));
            Button flag = Ui.button("Flag as inappropriate", "btn-danger", "btn-sm");
            flag.setDisable(ReviewService.wasFlagged(r)); // a review is flagged once
            flag.setOnAction(e -> Dialogs.text("Flag review", "Why is this review inappropriate? The admin will "
                    + "decide whether to hide it.", "Reason…", "Flag review").ifPresent(reason -> {
                Dialogs.attempt(() -> Services.get().reviews().flag(session, r.getId(), reason),
                        "The review was flagged for the admin.");
                nav.refresh();
            }));
            card.getChildren().add(new HBox(8, reply, flag));
            getChildren().add(card);
        }
    }
}

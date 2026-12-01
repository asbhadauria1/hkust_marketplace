package com.hkust.marketplace.controllers.admin;

import com.hkust.marketplace.models.*;
import com.hkust.marketplace.security.Session;
import com.hkust.marketplace.services.ServiceException;
import com.hkust.marketplace.services.Services;
import com.hkust.marketplace.services.UserService;
import com.hkust.marketplace.ui.Badges;
import com.hkust.marketplace.ui.Dialogs;
import com.hkust.marketplace.ui.Facts;
import com.hkust.marketplace.ui.Ui;
import com.hkust.marketplace.utils.Format;
import javafx.event.ActionEvent;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;

import java.util.List;
import java.util.stream.Collectors;

/** The VIEW and EDIT activities of UC-A03 Manage Users (Task 3.3). */
final class UserDialogs {
    private UserDialogs() { }

    // ---------------------------------------------------------------- VIEW (UC-A03 step 3.1)

    /** The user's profile, their listings (sellers), their deals, and the ratings they received or gave. */
    static void view(Session session, String username) {
        Dialogs.attempt(() -> Services.get().users().overview(session, username))
                .ifPresent(o -> Dialogs.details("User @" + username, content(o)));
    }

    private static VBox content(UserService.UserOverview o) {
        Services svc = Services.get();
        User u = o.user();
        HBox head = new HBox(10, Ui.bold(Format.person(u.getFullName(), u.getUsername())), Ui.hgrow(),
                Badges.of(u.getRole().label(), "neutral"),
                Badges.of(u.getAccountStatus().label(), u.isActive() ? "live" : "rejected"));
        head.setAlignment(Pos.CENTER_LEFT);
        Facts facts = new Facts()
                .add("Username", u.getUsername())
                .add("Full name", u.getFullName())
                .add("Role", u.getRole().label())
                .add("Account status", u.getAccountStatus().label())
                .add("Registered", Format.dateTime(u.getRegisteredAt()));
        if (u instanceof Buyer b) facts.add("Residence", b.getResidenceHall());
        if (u instanceof Seller s) {
            long visible = o.ratingsReceived().stream().filter(r -> !r.isHidden()).count();
            facts.add("Bio", s.getBio())
                    .add("Preferred meet-up", s.getPreferredMeetupLocations().stream().map(MeetupLocation::label)
                            .collect(Collectors.joining(", ")))
                    .add("Average rating", Format.rating(o.averageRating(), visible));
        }
        facts.add("Open requests", String.valueOf(o.openRequests()));
        VBox box = new VBox(14, head, facts);

        if (u instanceof Seller) {
            box.getChildren().add(Ui.title("Listings (" + o.listings().size() + ")"));
            if (o.listings().isEmpty()) box.getChildren().add(Ui.muted("No listings posted."));
            for (Listing l : o.listings()) {
                box.getChildren().add(line(l.getTitle() + " · " + l.getListingType().label() + " · " + Format.terms(l)
                        + " · submitted " + Format.date(l.getSubmittedAt()), Badges.listing(l.getStatus())));
            }
        }

        box.getChildren().add(Ui.title("Deals (" + o.deals().size() + ")"));
        if (o.deals().isEmpty()) box.getChildren().add(Ui.muted("No deals yet."));
        for (Deal d : o.deals()) {
            boolean asBuyer = d.getBuyerUsername().equals(u.getUsername());
            String other = asBuyer ? d.getSellerUsername() : d.getBuyerUsername();
            String what = asBuyer ? d.getDealType().buyerLabel() + " from @" + other : d.getDealType().sellerLabel() + " to @" + other;
            box.getChildren().add(line(svc.deals().listingTitle(d) + " · " + what + " · started "
                    + Format.date(d.getStartDate()), Badges.deal(d.getStatus())));
        }

        boolean seller = u instanceof Seller;
        List<Review> ratings = seller ? o.ratingsReceived() : o.ratingsGiven();
        box.getChildren().add(Ui.title((seller ? "Ratings received (" : "Ratings given (") + ratings.size() + ")"));
        if (ratings.isEmpty()) box.getChildren().add(Ui.muted("None."));
        for (Review r : ratings) {
            String who = seller ? "by @" + r.getBuyerUsername() : "for @" + r.getSellerUsername();
            HBox row = new HBox(10, Ui.stars(r.getStars()), Ui.muted(who + " · " + Format.date(r.getCreatedAt())
                    + " · “" + r.getComment() + "”"), Ui.hgrow());
            row.setAlignment(Pos.CENTER_LEFT);
            if (r.isFlagged()) row.getChildren().add(Badges.of("Flagged", "pending"));
            if (r.isHidden()) row.getChildren().add(Badges.of("Hidden", "rejected"));
            box.getChildren().add(row);
        }
        return box;
    }

    private static HBox line(String text, Node badge) {
        HBox row = new HBox(10, Ui.muted(text), Ui.hgrow(), badge);
        row.setAlignment(Pos.CENTER_LEFT);
        return row;
    }

    // ---------------------------------------------------------------- EDIT (UC-A03 S1)

    /**
     * Edits a buyer's full name and residence, or a seller's full name, bio and preferred meet-up
     * locations; the username cannot change. The changes are confirmed before they are saved, and
     * a rejected change keeps the form open with the problem shown (A2). Returns true if saved.
     */
    static boolean edit(Session session, User u) {
        Dialog<ButtonType> d = new Dialog<>();
        d.setTitle("Edit user");
        d.setHeaderText("Edit @" + u.getUsername() + " (" + u.getRole().label().toLowerCase() + ")");
        Dialogs.style(d);
        ButtonType save = new ButtonType("Save changes", ButtonBar.ButtonData.OK_DONE);
        d.getDialogPane().getButtonTypes().addAll(save, ButtonType.CANCEL);

        TextField username = new TextField(u.getUsername());
        username.setDisable(true);
        TextField fullName = new TextField(u.getFullName());
        VBox form = new VBox(12, Ui.field("Username (cannot be changed)", username), Ui.field("Full name *", fullName));
        ComboBox<String> hall = Ui.combo(ResidenceHalls.ALL, "Residence hall (optional)");
        TextArea bio = new TextArea();
        Ui.CheckListView<MeetupLocation> meetups =
                Ui.checkList(MeetupLocation.class, u instanceof Seller s ? s.getPreferredMeetupLocations() : List.of());
        if (u instanceof Buyer b) {
            hall.getItems().add(0, null);
            hall.setValue(b.getResidenceHall());
            form.getChildren().add(Ui.field("Residence", hall));
        } else if (u instanceof Seller s) {
            bio.setText(s.getBio() == null ? "" : s.getBio());
            bio.setPrefRowCount(3);
            bio.setWrapText(true);
            form.getChildren().addAll(Ui.field("Bio", bio), Ui.field("Preferred meet-up locations", meetups));
        }
        Label errors = Ui.errorLine();
        form.getChildren().add(errors);
        d.getDialogPane().setContent(form);

        // Validate and confirm before the dialog closes, so a problem keeps the form open.
        d.getDialogPane().lookupButton(save).addEventFilter(ActionEvent.ACTION, ev -> {
            if (fullName.getText().isBlank()) {
                Ui.showError(errors, "Full name is required.");
                ev.consume();
                return;
            }
            if (!Dialogs.confirm("Save changes", "Save the changes to @" + u.getUsername() + "?\n\nThe user is "
                    + "notified that the administrator changed their account details.", "Save changes")) {
                ev.consume();
                return;
            }
            try {
                boolean isSeller = u instanceof Seller;
                Services.get().users().adminEditUser(session, u.getUsername(), fullName.getText(),
                        u instanceof Buyer ? hall.getValue() : null,
                        isSeller ? bio.getText() : null,
                        isSeller ? meetups.getSelected() : null);
            } catch (ServiceException ex) {
                Ui.showError(errors, ex.getMessage());
                ev.consume();
            }
        });
        boolean saved = d.showAndWait().filter(b -> b == save).isPresent();
        if (saved) Dialogs.info("User updated", "@" + u.getUsername() + "'s details were updated and they were notified.");
        return saved;
    }
}

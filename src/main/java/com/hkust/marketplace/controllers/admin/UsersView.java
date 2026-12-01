package com.hkust.marketplace.controllers.admin;

import com.hkust.marketplace.models.*;
import com.hkust.marketplace.security.Session;
import com.hkust.marketplace.services.Services;
import com.hkust.marketplace.services.UserService;
import com.hkust.marketplace.ui.*;
import com.hkust.marketplace.utils.Format;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import java.util.List;

/**
 * UC-A03 Manage Users (Task 3.3): every buyer and seller (deleted accounts are not listed) with
 * their username, full name, role, account status and registration date, searchable and
 * filterable. The Admin can VIEW a user's profile, listings, deals and ratings; EDIT their
 * details; DEACTIVATE or REACTIVATE the account; or DELETE it permanently. Every change is
 * confirmed in a dialog.
 *
 * <p>Permanent deletion is a soft delete (see the README): the account can never be used again,
 * its personal details and password are erased and the username stays reserved; a seller's
 * listings are removed and open requests by or to the user are cancelled; completed deals,
 * reviews and chat messages are kept and shown as from "Deleted user". A user with a deal in
 * progress must be deactivated instead.
 */
final class UsersView extends VBox {
    private final Session session;
    private final AdminDashboardController nav;
    private final TextField search = Filters.search("Search username or name…", this::refresh);
    private final ComboBox<UserRole> role = Filters.choice(UserRole.class, "All roles", this::refresh, UserRole.ADMIN);
    private final ComboBox<AccountStatus> status =
            Filters.choice(AccountStatus.class, "All statuses", this::refresh, AccountStatus.DELETED);
    private final Label count = Ui.muted("");
    private final VBox rows = new VBox(12);
    private String focusUsername;
    private boolean scrollToFocus;

    UsersView(Session session, AdminDashboardController nav) {
        super(14);
        this.session = session;
        this.nav = nav;
        Button clear = Ui.button("Clear filters", "btn-outline", "btn-sm");
        clear.setOnAction(e -> {
            search.clear();
            role.setValue(null);
            status.setValue(null);
        });
        getChildren().addAll(Filters.bar(search, role, status, clear), count, rows);
    }

    /** Outlines the account a notification points to (UC-A06). */
    void focus(String username) {
        focusUsername = username;
        scrollToFocus = true;
    }

    void refresh() {
        rows.getChildren().clear();
        List<User> users = Services.get().users().searchUsers(session,
                new UserService.UserQuery(search.getText(), role.getValue(), status.getValue()));
        boolean filtered = !search.getText().isBlank() || role.getValue() != null || status.getValue() != null;
        if (users.isEmpty()) {
            count.setText("");
            rows.getChildren().add(filtered
                    ? new EmptyState("🔎", "No users match the filters", "Try another name or clear the filters.")
                    : new EmptyState("👥", "There are no registered users", "Buyers and sellers appear here once they register."));
            return;
        }
        count.setText(users.size() + (users.size() == 1 ? " user" : " users")
                + (filtered ? " match the filters" : " (deleted accounts are not listed), newest first"));
        users.forEach(u -> rows.getChildren().add(row(u)));
    }

    private Node row(User u) {
        String extra = switch (u) {
            case Buyer b -> "residence: " + (b.getResidenceHall() == null ? "not given" : b.getResidenceHall());
            case Seller s -> Format.rating(Services.get().reviews().averageRating(s.getUsername()),
                    Services.get().reviews().ratingCount(s.getUsername()));
            default -> "";
        };
        VBox info = new VBox(4, Ui.bold(Format.person(u.getFullName(), u.getUsername())),
                Ui.muted(u.getRole().label() + " · registered " + Format.date(u.getRegisteredAt()) + " · " + extra));
        HBox.setHgrow(info, Priority.ALWAYS);

        Button view = Ui.button("View", "btn-outline", "btn-sm");
        view.setOnAction(e -> UserDialogs.view(session, u.getUsername()));
        Button edit = Ui.button("Edit", "btn-outline", "btn-sm");
        edit.setOnAction(e -> {
            if (UserDialogs.edit(session, u)) nav.refresh();
        });
        Button toggle = Ui.button(u.isActive() ? "Deactivate" : "Reactivate", u.isActive() ? "btn-outline" : "btn-success", "btn-sm");
        toggle.setOnAction(e -> {
            if (changeStatus(u)) nav.refresh();
        });
        Button delete = Ui.button("Delete…", "btn-danger", "btn-sm");
        delete.setOnAction(e -> {
            if (delete(u)) nav.refresh();
        });

        HBox row = new HBox(12, info, Badges.of(u.getRole().label(), "neutral"),
                Badges.of(u.getAccountStatus().label(), u.isActive() ? "live" : "rejected"), view, edit, toggle, delete);
        row.setAlignment(Pos.CENTER_LEFT);
        row.getStyleClass().add("card");
        if (u.getUsername().equals(focusUsername)) {
            Ui.focus(row, scrollToFocus);
            scrollToFocus = false;
        }
        return row;
    }

    /** UC-A03 S2 Change Account Status. */
    private boolean changeStatus(User u) {
        boolean deactivate = u.isActive();
        boolean seller = u instanceof Seller;
        String msg = deactivate
                ? "Deactivate @" + u.getUsername() + "?\n\n• They can no longer log in."
                + (seller ? "\n• Their listings are hidden from the marketplace." : "") + cancelledRequests(u)
                + "\n• Deals already in progress continue, so items can still be returned or completed."
                + "\n• You can reactivate the account at any time."
                : "Reactivate @" + u.getUsername() + "?\n\nThey can log in again"
                + (seller ? " and their live listings are shown on the marketplace again." : ".");
        String action = deactivate ? "Deactivate" : "Reactivate";
        if (!Dialogs.confirm(action + " account", msg, action)) return false;
        return Dialogs.attempt(() -> Services.get().users().setActive(session, u.getUsername(), !deactivate),
                "@" + u.getUsername() + " was " + (deactivate ? "deactivated." : "reactivated."));
    }

    /**
     * For a user about to be deactivated: the line saying which open requests are cancelled, if
     * there are any (a buyer's own, or those on a seller's listings).
     */
    private String cancelledRequests(User u) {
        long open = Services.get().users().overview(session, u.getUsername()).openRequests();
        if (open == 0) return "";
        return u instanceof Seller
                ? "\n• The " + open + " open offer(s), borrow request(s) or claim(s) on their listings are cancelled "
                + "and the buyers notified."
                : "\n• Their " + open + " open offer(s), borrow request(s) or claim(s) are cancelled and the sellers notified.";
    }

    /** UC-A03 S3 Delete User: refused with a deal in progress (A3), otherwise explained and confirmed. */
    private boolean delete(User u) {
        UserService.UserOverview o = Services.get().users().overview(session, u.getUsername());
        if (o.dealInProgress()) {
            if (u.isActive() && Dialogs.confirm("Cannot delete @" + u.getUsername(), "@" + u.getUsername()
                    + " has a deal in progress (an item that is Reserved or Lent), so the account cannot be deleted "
                    + "until it is completed or returned.\n\nDeactivate the account instead? They will not be able to "
                    + "log in, but the deal can still be finished."
                    + (u instanceof Buyer && o.openRequests() > 0 ? " Their open requests are cancelled." : ""),
                    "Deactivate instead")) {
                return Dialogs.attempt(() -> Services.get().users().setActive(session, u.getUsername(), false),
                        "@" + u.getUsername() + " was deactivated.");
            }
            if (!u.isActive()) {
                Dialogs.info("Cannot delete yet", "@" + u.getUsername() + " has a deal in progress, so the account "
                        + "cannot be deleted until it is completed or returned. The account is already deactivated.");
            }
            return false;
        }
        boolean seller = u instanceof Seller;
        long finished = o.deals().stream().filter(d -> d.getStatus().isFinished()).count();
        StringBuilder msg = new StringBuilder("Permanently delete @" + u.getUsername() + "? This cannot be undone.\n\n")
                .append("• The account can never be used again. Its name, password")
                .append(seller ? ", bio and meet-up preferences" : " and residence")
                .append(" are erased; the username stays reserved.");
        if (seller && o.listingsToRemove() > 0) {
            msg.append("\n• ").append(o.listingsToRemove()).append(" listing(s) are removed from the marketplace.");
        }
        if (o.openRequests() > 0) {
            msg.append("\n• ").append(o.openRequests()).append(" open offer(s), borrow request(s) or claim(s) are ")
                    .append("cancelled and the other users notified.");
        }
        msg.append("\n• Completed deals (").append(finished).append("), reviews and chat messages are kept for the ")
                .append("other users' records and shown as from \"").append(User.DELETED_NAME).append("\".");
        if (!Dialogs.confirm("Delete account permanently", msg.toString(), "Delete permanently")) return false;
        return Dialogs.attempt(() -> Services.get().users().deleteUser(session, u.getUsername()),
                "@" + u.getUsername() + " was deleted.");
    }
}

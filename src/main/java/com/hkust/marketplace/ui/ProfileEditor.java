package com.hkust.marketplace.ui;

import com.hkust.marketplace.models.*;
import com.hkust.marketplace.security.PasswordPolicy;
import com.hkust.marketplace.security.Session;
import com.hkust.marketplace.services.Services;
import com.hkust.marketplace.utils.Format;
import com.hkust.marketplace.utils.SessionManager;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;

import java.util.concurrent.atomic.AtomicReference;

/**
 * Manage Profile, shared by all portals (Tasks 1.7, 2.6, 3.4): edit details (fields depend on
 * the role) and change the password (current + new + confirm, validated by the services). Each
 * card has a Cancel button that discards what was typed (UC-B08/UC-S05/UC-A04 A6), and saving new
 * details refreshes the portal so its top bar shows the new name at once.
 */
public final class ProfileEditor extends HBox {
    public ProfileEditor(Session session) {
        super(20);
        getChildren().addAll(detailsCard(session), passwordCard(session));
    }

    private VBox detailsCard(Session session) {
        TextField username = new TextField();
        username.setDisable(true);
        TextField fullName = new TextField();
        VBox card = Ui.card(12, Ui.title("Profile details"), Ui.field("Username", username),
                Ui.field("Full name *", fullName));
        User me = Services.get().users().me(session);
        Runnable save;
        Runnable reset; // puts back the saved values
        if (me instanceof Seller) {
            TextArea bio = new TextArea();
            bio.setPrefRowCount(3);
            bio.setWrapText(true);
            VBox meetupsBox = new VBox();
            card.getChildren().addAll(Ui.field("Bio", bio), Ui.field("Preferred meet-up locations", meetupsBox));
            AtomicReference<Ui.CheckListView<MeetupLocation>> meetups = new AtomicReference<>();
            reset = () -> {
                Seller s = (Seller) Services.get().users().me(session);
                username.setText(s.getUsername());
                fullName.setText(s.getFullName());
                bio.setText(s.getBio() == null ? "" : s.getBio());
                meetups.set(Ui.checkList(MeetupLocation.class, s.getPreferredMeetupLocations()));
                meetupsBox.getChildren().setAll(meetups.get());
            };
            save = () -> Services.get().users().updateSellerProfile(session, fullName.getText(), bio.getText(),
                    meetups.get().getSelected());
        } else if (me instanceof Buyer) {
            ComboBox<String> hall = Ui.combo(ResidenceHalls.ALL, "Residence hall (optional)");
            hall.getItems().add(0, null);
            card.getChildren().add(Ui.field("Residence", hall));
            reset = () -> {
                Buyer b = (Buyer) Services.get().users().me(session);
                username.setText(b.getUsername());
                fullName.setText(b.getFullName());
                hall.setValue(b.getResidenceHall());
            };
            save = () -> Services.get().users().updateBuyerProfile(session, fullName.getText(), hall.getValue());
        } else {
            reset = () -> {
                User a = Services.get().users().me(session);
                username.setText(a.getUsername());
                fullName.setText(a.getFullName());
            };
            save = () -> Services.get().users().updateAdminProfile(session, fullName.getText());
        }
        reset.run();
        card.getChildren().add(Ui.small("Member since " + Format.date(me.getRegisteredAt())));
        Button saveBtn = Ui.button("Save details", "btn-gold");
        saveBtn.setOnAction(e -> {
            if (Dialogs.attempt(save, "Your profile has been updated.")) {
                SessionManager.fireDataChanged(); // the portal re-reads the account: e.g. the name in its top bar
            }
        });
        Button cancel = Ui.button("Cancel", "btn-outline");
        cancel.setOnAction(e -> reset.run());
        card.getChildren().add(buttons(saveBtn, cancel));
        return card;
    }

    private VBox passwordCard(Session session) {
        PasswordField current = new PasswordField();
        PasswordField next = new PasswordField();
        PasswordField confirm = new PasswordField();
        Runnable clear = () -> {
            current.clear();
            next.clear();
            confirm.clear();
        };
        Button change = Ui.button("Change password", "btn-primary");
        change.setOnAction(e -> {
            if (Dialogs.attempt(() -> Services.get().users().changePassword(session, current.getText(), next.getText(),
                    confirm.getText()), "Your password has been changed.")) {
                clear.run();
            }
        });
        Button cancel = Ui.button("Cancel", "btn-outline");
        cancel.setOnAction(e -> clear.run());
        return Ui.card(12, Ui.title("Change password"), Ui.field("Current password", current),
                Ui.field("New password", next), Ui.field("Confirm new password", confirm),
                Ui.note("Rules: " + PasswordPolicy.DESCRIPTION + "."), buttons(change, cancel));
    }

    private static HBox buttons(Button... buttons) {
        HBox row = new HBox(10, buttons);
        row.setAlignment(Pos.CENTER_LEFT);
        return row;
    }
}

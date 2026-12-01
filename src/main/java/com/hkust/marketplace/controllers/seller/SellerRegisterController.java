package com.hkust.marketplace.controllers.seller;

import com.hkust.marketplace.models.MeetupLocation;
import com.hkust.marketplace.models.UserRole;
import com.hkust.marketplace.security.PasswordPolicy;
import com.hkust.marketplace.services.AuthService;
import com.hkust.marketplace.services.ServiceException;
import com.hkust.marketplace.services.Services;
import com.hkust.marketplace.services.ValidationException;
import com.hkust.marketplace.ui.Dialogs;
import com.hkust.marketplace.ui.Ui;
import com.hkust.marketplace.utils.SceneManager;
import javafx.fxml.FXML;
import javafx.scene.control.*;
import javafx.scene.layout.VBox;

import java.util.List;

/**
 * UC-S01 Register As Seller (Task 2.1): username, full name, password + confirmation, optional
 * preferred meet-up locations (several) and bio. All problems are listed at once.
 */
public class SellerRegisterController {

    @FXML private TextField usernameField;
    @FXML private TextField fullNameField;
    @FXML private PasswordField passwordField;
    @FXML private PasswordField confirmPasswordField;
    @FXML private VBox meetupBox;
    @FXML private TextArea bioArea;
    @FXML private Label passwordRules;
    @FXML private Label errorLabel;

    private Ui.CheckListView<MeetupLocation> meetups;

    @FXML
    public void initialize() {
        meetups = Ui.checkList(MeetupLocation.class, List.of());
        meetupBox.getChildren().add(meetups);
        passwordRules.setText("Password rules: " + PasswordPolicy.DESCRIPTION + ".");
    }

    @FXML
    private void handleRegister() {
        errorLabel.setVisible(false);
        errorLabel.setManaged(false);
        try {
            Services.get().auth().register(new AuthService.Registration(UserRole.SELLER, usernameField.getText(),
                    fullNameField.getText(), passwordField.getText(), confirmPasswordField.getText(), null,
                    bioArea.getText(), meetups.getSelected()));
            Dialogs.info("Registration successful", "Your seller account has been created. You can now log in.");
            SceneManager.showSellerLogin();
        } catch (ValidationException e) {
            showError(String.join("\n", e.getErrors().stream().map(m -> "• " + m).toList()));
        } catch (ServiceException e) {
            showError("Registration failed and no account was created: " + e.getMessage());
        }
    }

    private void showError(String msg) {
        errorLabel.setText(msg);
        errorLabel.setVisible(true);
        errorLabel.setManaged(true);
    }

    @FXML private void goLogin() { SceneManager.showSellerLogin(); }
    @FXML private void goWelcome() { SceneManager.showWelcome(); }
}

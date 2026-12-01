package com.hkust.marketplace.controllers.buyer;

import com.hkust.marketplace.models.ResidenceHalls;
import com.hkust.marketplace.models.UserRole;
import com.hkust.marketplace.security.PasswordPolicy;
import com.hkust.marketplace.services.AuthService;
import com.hkust.marketplace.services.ServiceException;
import com.hkust.marketplace.services.Services;
import com.hkust.marketplace.services.ValidationException;
import com.hkust.marketplace.ui.Dialogs;
import com.hkust.marketplace.utils.SceneManager;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.scene.control.*;

import java.util.List;

/** UC-B01 Register As Buyer (Task 1.1). Validation and hashing happen in AuthService. */
public class BuyerRegisterController {

    @FXML private TextField usernameField;
    @FXML private TextField fullNameField;
    @FXML private PasswordField passwordField;
    @FXML private Label passwordRules;
    @FXML private PasswordField confirmPasswordField;
    @FXML private ComboBox<String> residenceCombo;
    @FXML private Label errorLabel;
    @FXML private Label successLabel;

    @FXML
    public void initialize() {
        residenceCombo.setItems(FXCollections.observableArrayList(ResidenceHalls.ALL));
        residenceCombo.getItems().add(0, null); // the residence is optional: a blank entry undoes a choice, as in the profile
        passwordRules.setText("Password rules: " + PasswordPolicy.DESCRIPTION + "."); // under the field, wrapping
    }

    @FXML
    private void handleRegister() {
        errorLabel.setVisible(false);
        errorLabel.setManaged(false);
        try {
            Services.get().auth().register(new AuthService.Registration(UserRole.BUYER, usernameField.getText(),
                    fullNameField.getText(), passwordField.getText(), confirmPasswordField.getText(),
                    residenceCombo.getValue(), null, List.of()));
            Dialogs.info("Registration successful", "Your buyer account has been created. You can now log in.");
            SceneManager.showBuyerLogin();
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

    @FXML private void goLogin() { SceneManager.showBuyerLogin(); }
    @FXML private void goWelcome() { SceneManager.showWelcome(); }
}

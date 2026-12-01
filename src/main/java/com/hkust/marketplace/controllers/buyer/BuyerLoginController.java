package com.hkust.marketplace.controllers.buyer;

import com.hkust.marketplace.models.UserRole;
import com.hkust.marketplace.services.ServiceException;
import com.hkust.marketplace.services.Services;
import com.hkust.marketplace.store.SeedData;
import com.hkust.marketplace.utils.SceneManager;
import com.hkust.marketplace.utils.SessionManager;
import javafx.fxml.FXML;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;

/** UC-B02 Log In As Buyer (Task 1.2): credentials and role are checked by AuthService. */
public class BuyerLoginController {

    @FXML private TextField usernameField;
    @FXML private PasswordField passwordField;
    @FXML private Label errorLabel;
    @FXML private Label demoLabel;

    /** The demo credentials come from the seed data itself, and are shown only while that account exists. */
    @FXML
    private void initialize() {
        boolean demo = Services.get().hasDemoAccount(UserRole.BUYER);
        demoLabel.setText(demo ? "Demo credentials: " + SeedData.DEMO_BUYER + " / " + SeedData.DEMO_PASSWORD : "");
        demoLabel.setVisible(demo);
        demoLabel.setManaged(demo);
    }

    @FXML
    private void handleLogin() {
        errorLabel.setVisible(false);
        errorLabel.setManaged(false);
        try {
            SessionManager.login(Services.get().auth().login(usernameField.getText(), passwordField.getText(), UserRole.BUYER));
            SceneManager.showBuyerDashboard();
        } catch (ServiceException e) {
            passwordField.clear();
            errorLabel.setText(e.getMessage());
            errorLabel.setVisible(true);
            errorLabel.setManaged(true);
        }
    }

    @FXML private void goRegister() { SceneManager.showBuyerRegister(); }
    @FXML private void goWelcome() { SceneManager.showWelcome(); }
}

package com.hkust.marketplace.controllers.admin;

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

/** UC-A01 Log In As Admin (Task 3.1): validated against the seeded admin account by AuthService. */
public class AdminLoginController {

    @FXML private TextField usernameField;
    @FXML private PasswordField passwordField;
    @FXML private Label errorLabel;
    @FXML private Label demoLabel;

    /** The demo credentials come from the seed data itself. */
    @FXML
    private void initialize() {
        demoLabel.setText("Seeded credential: " + SeedData.ADMIN_USERNAME + " / " + SeedData.ADMIN_PASSWORD);
        usernameField.setPromptText(SeedData.ADMIN_USERNAME);
    }

    @FXML
    private void handleLogin() {
        errorLabel.setVisible(false);
        errorLabel.setManaged(false);
        try {
            SessionManager.login(Services.get().auth().login(usernameField.getText(), passwordField.getText(), UserRole.ADMIN));
            SceneManager.showAdminDashboard();
        } catch (ServiceException e) {
            passwordField.clear();
            errorLabel.setText(e.getMessage());
            errorLabel.setVisible(true);
            errorLabel.setManaged(true);
        }
    }

    @FXML private void goWelcome() { SceneManager.showWelcome(); }
}

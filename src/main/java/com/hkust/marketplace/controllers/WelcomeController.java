package com.hkust.marketplace.controllers;

import com.hkust.marketplace.services.Services;
import com.hkust.marketplace.store.SeedData;
import com.hkust.marketplace.ui.Dialogs;
import com.hkust.marketplace.utils.AppConfig;
import com.hkust.marketplace.utils.SceneManager;
import javafx.fxml.FXML;

public class WelcomeController {

    @FXML private void goBuyer() { SceneManager.showBuyerLogin(); }
    @FXML private void goSeller() { SceneManager.showSellerLogin(); }
    @FXML private void goAdmin() { SceneManager.showAdminLogin(); }

    /**
     * Empties the marketplace so it can be tested from scratch: every account but the admin's, and
     * every listing, photo, request, deal, rating, chat and notification, is deleted.
     */
    @FXML
    private void clearAllData() {
        String admin = SeedData.ADMIN_USERNAME + " / " + SeedData.ADMIN_PASSWORD;
        if (Dialogs.confirm("Clear all data", "Delete ALL saved data in " + AppConfig.dataDir()
                + ": every buyer and seller account, listing, photo, request, deal, rating, chat and notification?"
                + "\n\nOnly the admin account is kept, with its original password (" + admin + ")."
                + " This cannot be undone.", "Clear all data")
                && Dialogs.attempt(() -> Services.get().clearAllData(), null)) { // a failed save is shown
            Dialogs.info("All data cleared", "The marketplace is empty. Buyers and sellers can now register,"
                    + " and the admin can log in with " + admin + ".");
        }
    }

    /** Restores the demo accounts and listings (all saved data is replaced). */
    @FXML
    private void resetDemoData() {
        if (Dialogs.confirm("Reset demo data", "Replace ALL saved data in " + AppConfig.dataDir()
                + " with the original demo accounts and listings? This cannot be undone.", "Reset")
                && Dialogs.attempt(() -> Services.get().resetDemoData(), null)) { // a failed save is shown
            Dialogs.info("Demo data restored", "The demo accounts and listings have been restored.");
        }
    }
}

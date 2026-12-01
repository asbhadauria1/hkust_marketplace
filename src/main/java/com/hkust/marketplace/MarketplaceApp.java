package com.hkust.marketplace;

import com.hkust.marketplace.services.DeadlineScheduler;
import com.hkust.marketplace.services.Services;
import com.hkust.marketplace.ui.Dialogs;
import com.hkust.marketplace.utils.SceneManager;
import com.hkust.marketplace.utils.SessionManager;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.stage.Stage;

/**
 * HKUST Marketplace — application entry point.
 * Opens the database (creating it with the demo data on the first run), starts the deadline timer
 * that reminds borrowers and auto-returns items (UC-B12), and shows the welcome screen.
 */
public class MarketplaceApp extends Application {
    private Services services;
    private DeadlineScheduler scheduler;

    @Override
    public void start(Stage primaryStage) {
        try {
            services = Services.init();
        } catch (IllegalStateException e) { // e.g. a data folder the account may not write to
            Dialogs.error("The marketplace data could not be opened, so the app will close.\n\n" + e.getMessage());
            Platform.exit();
            return;
        }
        // Each tick: take what another window of the app saved, then the borrowing deadlines (| runs both).
        scheduler = new DeadlineScheduler(() -> services.syncFromDisk() | services.deals().processDeadlines(),
                () -> Platform.runLater(SessionManager::fireDataChanged));
        scheduler.start();

        SceneManager.init(primaryStage);
        SceneManager.showWelcome();
        primaryStage.setTitle("HKUST Marketplace");
        primaryStage.show();
        SceneManager.keepContentVisible(); // minimum window size from the screen's content
    }

    @Override
    public void stop() {
        if (scheduler != null) scheduler.stop();
        if (services != null) services.close();
    }

    public static void main(String[] args) {
        launch(args);
    }
}

package com.hkust.marketplace.ui;

import com.hkust.marketplace.services.ServiceException;
import com.hkust.marketplace.services.ValidationException;
import com.hkust.marketplace.utils.AppConfig;
import com.hkust.marketplace.utils.SceneManager;
import javafx.application.Platform;
import javafx.beans.binding.Bindings;
import javafx.collections.ListChangeListener;
import javafx.event.ActionEvent;
import javafx.scene.input.KeyEvent;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import javafx.stage.Window;

import java.net.URL;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * Consistent confirmation, reason, details, info and error dialogs for all portals. Every dialog gets the
 * app's stylesheet (fonts, buttons, a minimum width in em from .dialog-pane) and opens over the
 * main window.
 */
public final class Dialogs {
    private Dialogs() { }

    /**
     * Button order for every dialog: each button role once, with no gaps. Without gaps the button
     * bar packs its buttons into one evenly spaced row and centres it, so the dialog is
     * symmetrical whatever buttons it has (a "+" gap would push the row to one side). Cancel
     * comes before the default action, as usual; listing every role means no button is left out.
     */
    private static final String CENTRED_BUTTONS = "LHEUBXINCYOAR";

    /**
     * Gives a dialog the app's stylesheet and the main window as its owner, so all portals'
     * dialogs look alike: its height always fits its text, its buttons sit together in the
     * middle, all the same width, the default action styled as the app's primary button and the
     * others as outline buttons.
     */
    public static <D extends Dialog<?>> D style(D d) {
        DialogPane pane = d.getDialogPane();
        URL css = Dialogs.class.getResource("/css/styles.css");
        if (css != null && !pane.getStylesheets().contains(css.toExternalForm())) {
            pane.getStylesheets().add(css.toExternalForm());
        }
        Stage main = SceneManager.getPrimaryStage();
        if (main != null && main.getScene() != null && d.getOwner() == null) d.initOwner(main);
        pane.setMinHeight(Region.USE_PREF_SIZE);
        fitHeightToContent(pane);
        if (pane.lookup(".button-bar") instanceof ButtonBar bar) bar.setButtonOrder(CENTRED_BUTTONS);
        styleButtons(pane);
        pane.getButtonTypes().addListener((ListChangeListener<ButtonType>) c -> styleButtons(pane)); // buttons added later
        return d;
    }

    /**
     * A dialog is sized to its content when it opens. If the content grows while it is open (an
     * error line or a hint appears), the dialog grows with it, so its buttons are never pushed out
     * of sight; when the content shrinks again (the error goes away), so does the dialog, unless
     * the user has resized it by hand. Checked after each layout pass.
     */
    private static void fitHeightToContent(DialogPane pane) {
        double[] fitted = {Double.NaN}; // the window height last fitted to the content
        pane.needsLayoutProperty().addListener((o, wasNeeded, needed) -> {
            if (needed) return; // wait until the layout pass is done
            Window window = pane.getScene() == null ? null : pane.getScene().getWindow();
            if (window == null || !window.isShowing()) return;
            if (Double.isNaN(fitted[0])) fitted[0] = window.getHeight(); // as it opened
            boolean resizedByUser = Math.abs(window.getHeight() - fitted[0]) > 1;
            double pref = pane.prefHeight(pane.getWidth());
            if (pref > pane.getHeight() + 0.5 || pref < pane.getHeight() - 0.5 && !resizedByUser) {
                Platform.runLater(() -> {
                    window.sizeToScene();
                    fitted[0] = window.getHeight();
                });
            }
        });
    }

    private static void styleButtons(DialogPane pane) {
        for (ButtonType type : pane.getButtonTypes()) {
            Node button = pane.lookupButton(type);
            if (button == null) continue;
            button.getStyleClass().removeAll("btn-primary", "btn-outline");
            button.getStyleClass().add(type.getButtonData().isDefaultButton() ? "btn-primary" : "btn-outline");
        }
    }

    public static void info(String title, String message) {
        Alert a = style(new Alert(Alert.AlertType.INFORMATION, message, ButtonType.OK));
        a.setTitle(title);
        a.setHeaderText(title);
        a.showAndWait();
    }

    public static void error(String message) {
        Alert a = style(new Alert(Alert.AlertType.ERROR, message, ButtonType.OK));
        a.setTitle("Something went wrong");
        a.setHeaderText(null);
        a.showAndWait();
    }

    /** Yes/No confirmation for destructive or irreversible actions. */
    public static boolean confirm(String title, String message, String confirmText) {
        ButtonType yes = new ButtonType(confirmText, ButtonBar.ButtonData.OK_DONE);
        Alert a = style(new Alert(Alert.AlertType.CONFIRMATION, message, yes, ButtonType.CANCEL));
        a.setTitle(title);
        a.setHeaderText(title);
        return a.showAndWait().filter(b -> b == yes).isPresent();
    }

    /** Asks for a written text (a reason, a reply). Empty result = cancelled. */
    public static Optional<String> text(String title, String header, String prompt, String confirmText) {
        Dialog<String> d = style(new Dialog<>());
        d.setTitle(title);
        d.setHeaderText(header);
        ButtonType ok = new ButtonType(confirmText, ButtonBar.ButtonData.OK_DONE);
        d.getDialogPane().getButtonTypes().addAll(ok, ButtonType.CANCEL);
        TextArea area = new TextArea();
        area.setPromptText(prompt);
        area.setWrapText(true);
        area.setPrefRowCount(4);
        d.getDialogPane().setContent(new VBox(8, area));
        d.getDialogPane().lookupButton(ok).disableProperty().bind(area.textProperty().isEmpty());
        d.setResultConverter(b -> b == ok ? area.getText() : null);
        return d.showAndWait();
    }

    /**
     * Shows read-only details in a modal dialog, as large as its content allows on screen, with
     * a Close button and any {@code actions} beside it. Returns the action pressed, or empty when
     * the dialog was just closed.
     */
    public static Optional<ButtonType> details(String title, Node content, ButtonType... actions) {
        Dialog<ButtonType> d = style(new Dialog<>());
        d.setTitle(title);
        d.setHeaderText(title);
        d.setResizable(true);
        d.getDialogPane().getButtonTypes().addAll(actions);
        d.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);
        d.getDialogPane().setContent(Fit.dialogContent(content));
        return d.showAndWait().filter(b -> b != ButtonType.CLOSE);
    }

    /**
     * Asks for a written reason (reporting, rejecting or removing a listing). The confirm button
     * stays disabled until the reason is non-blank and at most AppConfig.REASON_MAX characters,
     * and a counter shows the length, so a "reason missing" alternative flow (UC-B04 A3,
     * UC-A02 A3, UC-A07 A4) cannot be reached by mistake. Empty result = cancelled.
     */
    public static Optional<String> reason(String title, String header, String confirmText) {
        Dialog<String> d = style(new Dialog<>());
        d.setTitle(title);
        d.setHeaderText(header);
        ButtonType ok = new ButtonType(confirmText, ButtonBar.ButtonData.OK_DONE);
        d.getDialogPane().getButtonTypes().addAll(ok, ButtonType.CANCEL);
        TextArea area = new TextArea();
        area.setPromptText("Reason (required)");
        area.setWrapText(true);
        area.setPrefRowCount(4);
        Label counter = Ui.small("0 / " + AppConfig.REASON_MAX + " characters");
        area.textProperty().addListener((o, a, b) ->
                counter.setText(b.trim().length() + " / " + AppConfig.REASON_MAX + " characters"));
        d.getDialogPane().setContent(new VBox(6, area, counter));
        d.getDialogPane().lookupButton(ok).disableProperty().bind(Bindings.createBooleanBinding(
                () -> area.getText().isBlank() || area.getText().trim().length() > AppConfig.REASON_MAX,
                area.textProperty()));
        d.setResultConverter(b -> b == ok ? area.getText().trim() : null);
        Platform.runLater(area::requestFocus);
        return d.showAndWait();
    }

    /**
     * Shows a form dialog whose {@code confirm} button runs {@code submit}. If the service rejects
     * the values (a ValidationException), the dialog stays open with the reason on the
     * {@code problem} line, so the user corrects what they entered instead of starting again; the
     * reason goes away once they change something. Any other refusal, where there is nothing to
     * correct (the listing is no longer available, a request is already open), closes the dialog
     * and is shown as an error. Returns true once {@code submit} has succeeded; false if it was
     * refused or the dialog was cancelled.
     */
    public static boolean submit(Dialog<?> d, ButtonType confirm, Label problem, Runnable submit) {
        // The reason shown goes away as soon as the user changes something: types, picks a date
        // or a star, presses Now; pressing confirm again shows what is still wrong.
        Node content = d.getDialogPane().getContent();
        if (content != null) {
            content.addEventFilter(KeyEvent.KEY_TYPED, e -> Ui.showError(problem, null));
            content.addEventFilter(ActionEvent.ACTION, e -> Ui.showError(problem, null));
        }
        boolean[] done = {false};
        ServiceException[] refused = {null};
        d.getDialogPane().lookupButton(confirm).addEventFilter(ActionEvent.ACTION, e -> {
            try {
                submit.run();
                done[0] = true;
            } catch (ValidationException ex) {
                Ui.showError(problem, ex.getMessage());
                e.consume(); // stay open
            } catch (ServiceException ex) {
                refused[0] = ex;
            }
        });
        d.showAndWait();
        if (refused[0] != null) error(refused[0].getMessage());
        return done[0];
    }

    /**
     * Runs a service call; on success shows {@code successMessage} (if not null) and returns true,
     * on a ServiceException shows its message and returns false.
     */
    public static boolean attempt(Runnable action, String successMessage) {
        try {
            action.run();
            if (successMessage != null) info("Done", successMessage);
            return true;
        } catch (ServiceException e) {
            error(e.getMessage());
            return false;
        }
    }

    /** Like attempt, returning the call's result (empty on failure). */
    public static <T> Optional<T> attempt(Supplier<T> action) {
        try {
            return Optional.ofNullable(action.get());
        } catch (ServiceException e) {
            error(e.getMessage());
            return Optional.empty();
        }
    }
}

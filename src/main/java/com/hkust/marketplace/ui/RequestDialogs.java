package com.hkust.marketplace.ui;

import javafx.beans.binding.Bindings;
import javafx.beans.binding.BooleanBinding;
import javafx.scene.control.*;
import javafx.scene.layout.GridPane;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.function.Consumer;

/**
 * Input dialogs for prices and borrowing periods, used for buyers' offers / borrow requests
 * (Task 1.5, on the listing page and in the chat) and sellers' counter-offers (Task 2.5). The
 * values are validated by the service the dialog submits them to: if it rejects them, the dialog
 * stays open with the problem shown under the fields, so the user corrects what they typed
 * instead of starting again (UC-B05 A3 / A4 resume at Enter Offer / Enter Borrowing Period).
 */
public final class RequestDialogs {
    private RequestDialogs() { }

    public record PriceInput(BigDecimal price, String message) { }
    public record PeriodInput(LocalDateTime start, LocalDateTime end, String message) { }

    /**
     * Asks for a price and an optional message and runs {@code submit} with them. The confirm
     * button is enabled only while the price is a number, and a hint explains why when it is not
     * (e.g. just "."). Returns true once {@code submit} has succeeded.
     */
    public static boolean price(String title, String header, BigDecimal initial, String confirmText,
                                Consumer<PriceInput> submit) {
        Dialog<Void> d = Dialogs.style(new Dialog<>());
        d.setTitle(title);
        d.setHeaderText(header);
        ButtonType ok = new ButtonType(confirmText, ButtonBar.ButtonData.OK_DONE);
        d.getDialogPane().getButtonTypes().addAll(ok, ButtonType.CANCEL);
        TextField price = new TextField(initial == null ? "" : initial.stripTrailingZeros().toPlainString());
        price.setPromptText("e.g. 150 or 149.50");
        price.textProperty().addListener((o, a, b) -> {
            if (!b.matches("\\d{0,7}(\\.\\d{0,2})?")) price.setText(a);
        });
        BooleanBinding notANumber = Bindings.createBooleanBinding(() -> Ui.amount(price.getText()).isEmpty(),
                price.textProperty());
        Label hint = Ui.small("Enter a number, such as 150 or 149.50.");
        hint.visibleProperty().bind(notANumber.and(price.textProperty().isNotEmpty()));
        hint.managedProperty().bind(hint.visibleProperty());
        TextArea msg = message();
        Label problem = Ui.errorLine();
        GridPane g = grid();
        g.addRow(0, new Label("Price (HK$)"), price);
        g.add(hint, 1, 1);
        g.addRow(2, new Label("Message"), msg);
        g.add(problem, 0, 3, 2, 1);
        d.getDialogPane().setContent(g);
        d.getDialogPane().lookupButton(ok).disableProperty().bind(notANumber);
        return Dialogs.submit(d, ok, problem,
                () -> submit.accept(new PriceInput(Ui.amount(price.getText()).orElse(null), msg.getText())));
    }

    /**
     * Asks for a borrowing period (to the second) and an optional message and runs
     * {@code submit} with them; the end is first suggested {@code suggested} after now. Returns
     * true once {@code submit} has succeeded.
     */
    public static boolean period(String title, String header, Duration suggested, String confirmText,
                                 Consumer<PeriodInput> submit) {
        Dialog<Void> d = Dialogs.style(new Dialog<>());
        d.setTitle(title);
        d.setHeaderText(header);
        ButtonType ok = new ButtonType(confirmText, ButtonBar.ButtonData.OK_DONE);
        d.getDialogPane().getButtonTypes().addAll(ok, ButtonType.CANCEL);
        LocalDateTime now = LocalDateTime.now().withNano(0);
        DateTimeField start = new DateTimeField(now);
        DateTimeField end = new DateTimeField(suggested == null ? now.plusDays(1) : now.plus(suggested));
        TextArea msg = message();
        Label problem = Ui.errorLine();
        GridPane g = grid();
        g.addRow(0, new Label("Start"), start);
        g.addRow(1, new Label("End"), end);
        g.addRow(2, new Label("Message"), msg);
        g.add(problem, 0, 3, 2, 1);
        d.getDialogPane().setContent(g);
        return Dialogs.submit(d, ok, problem,
                () -> submit.accept(new PeriodInput(start.getValue(), end.getValue(), msg.getText())));
    }

    private static TextArea message() {
        TextArea msg = new TextArea();
        msg.setPromptText("Optional message");
        msg.setPrefRowCount(3);
        msg.setWrapText(true);
        return msg;
    }

    private static GridPane grid() {
        GridPane g = new GridPane();
        g.setHgap(10);
        g.setVgap(10);
        return g;
    }
}

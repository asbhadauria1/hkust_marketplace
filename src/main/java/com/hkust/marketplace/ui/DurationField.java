package com.hkust.marketplace.ui;

import javafx.collections.FXCollections;
import javafx.scene.control.ComboBox;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;

import java.time.Duration;
import java.time.temporal.ChronoUnit;
import java.util.List;

/** Amount + unit (seconds / minutes / hours / days) input for a lending duration. */
public final class DurationField extends HBox {
    private static final List<ChronoUnit> UNITS = List.of(ChronoUnit.SECONDS, ChronoUnit.MINUTES, ChronoUnit.HOURS, ChronoUnit.DAYS);
    private final TextField amount = new TextField();
    private final ComboBox<ChronoUnit> unit = new ComboBox<>(FXCollections.observableArrayList(UNITS));

    public DurationField() {
        super(6);
        amount.setPromptText("Amount");
        Fit.widthForText(amount, "000000"); // the six digits it accepts
        amount.textProperty().addListener((o, a, b) -> {
            if (!b.matches("\\d{0,6}")) amount.setText(a);
        });
        unit.setConverter(new javafx.util.StringConverter<>() {
            @Override public String toString(ChronoUnit u) { return u == null ? "" : u.toString(); }
            @Override public ChronoUnit fromString(String s) { return null; }
        });
        unit.setValue(ChronoUnit.DAYS);
        getChildren().addAll(amount, unit);
    }

    /** The duration, or null if no amount was entered. */
    public Duration getValue() {
        if (amount.getText().isBlank()) return null;
        return Duration.of(Long.parseLong(amount.getText()), unit.getValue());
    }

    /** Shows a duration using the largest unit that divides it exactly. */
    public void setValue(Duration d) {
        if (d == null) {
            amount.clear();
            return;
        }
        for (int i = UNITS.size() - 1; i >= 0; i--) {
            long secs = UNITS.get(i).getDuration().getSeconds();
            if (d.getSeconds() % secs == 0) {
                amount.setText(String.valueOf(d.getSeconds() / secs));
                unit.setValue(UNITS.get(i));
                return;
            }
        }
    }

    public void clear() { amount.clear(); }
}

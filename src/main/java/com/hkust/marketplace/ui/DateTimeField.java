package com.hkust.marketplace.ui;

import javafx.scene.control.*;
import javafx.scene.layout.HBox;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;

/**
 * Date + time (to the second) input, needed because borrowing periods can be as short as
 * five seconds in test mode. getValue() returns null if the time cannot be parsed.
 */
public final class DateTimeField extends HBox {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss");
    private final DatePicker date = new DatePicker();
    private final TextField time = new TextField();

    public DateTimeField(LocalDateTime initial) {
        super(6);
        time.setPromptText("HH:mm:ss");
        Fit.widthForText(time, "00:00:00");
        Fit.dateField(date);
        Button now = new Button("Now");
        now.getStyleClass().addAll("btn-outline", "btn-sm");
        now.setOnAction(e -> setValue(LocalDateTime.now()));
        getChildren().addAll(date, time, now);
        setValue(initial);
    }

    public void setValue(LocalDateTime t) {
        date.setValue(t == null ? null : t.toLocalDate());
        time.setText(t == null ? "" : t.toLocalTime().withNano(0).format(TIME));
    }

    public LocalDateTime getValue() {
        LocalDate d = date.getValue();
        if (d == null) return null;
        try {
            return LocalDateTime.of(d, LocalTime.parse(time.getText().trim(), TIME));
        } catch (DateTimeParseException e) {
            return null;
        }
    }
}

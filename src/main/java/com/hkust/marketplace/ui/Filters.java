package com.hkust.marketplace.ui;

import com.hkust.marketplace.models.Labelled;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.TextField;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.Region;
import javafx.util.StringConverter;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;

/**
 * Filter controls shared by the search screens of all portals (Browse Marketplace, Deal History
 * and the Admin's lists). Each control calls {@code onChange} as soon as its value changes, so
 * the list follows what the user types or picks, and each is as wide as its content.
 */
public final class Filters {
    private Filters() { }

    /** A white bar holding filter controls; it wraps onto more lines on narrow windows. */
    public static FlowPane bar(Node... controls) {
        FlowPane bar = new FlowPane(10, 10, controls);
        bar.setAlignment(Pos.CENTER_LEFT);
        bar.getStyleClass().add("filter-bar");
        return bar;
    }

    /** A search box, at least as wide as its prompt. */
    public static TextField search(String prompt, Runnable onChange) {
        TextField f = Fit.searchField(prompt);
        f.textProperty().addListener((o, a, b) -> onChange.run());
        return f;
    }

    /**
     * An enum filter with an "any" entry; {@code exclude} removes values that never apply here.
     * Its width is the combo box's own: wide enough for its longest entry.
     */
    @SafeVarargs
    public static <E extends Enum<E> & Labelled> ComboBox<E> choice(Class<E> type, String anyLabel, Runnable onChange,
                                                                    E... exclude) {
        ComboBox<E> c = Ui.enumCombo(type, anyLabel, anyLabel);
        // One by one: the items include the null "any" entry, which List.of(...).contains rejects.
        for (E e : exclude) c.getItems().remove(e);
        c.setMaxWidth(Region.USE_PREF_SIZE);
        c.valueProperty().addListener((o, a, b) -> onChange.run());
        return c;
    }

    /**
     * A date filter, picked from the calendar or typed, as wide as its prompt or a date. A date
     * that cannot be read clears the filter instead of throwing, so a typing mistake never
     * reaches the service.
     */
    public static DatePicker date(String prompt, Runnable onChange) {
        DatePicker p = new DatePicker();
        p.setPromptText(prompt);
        StringConverter<LocalDate> standard = p.getConverter();
        p.setConverter(new StringConverter<>() {
            @Override public String toString(LocalDate d) { return standard.toString(d); }
            @Override public LocalDate fromString(String s) {
                try {
                    return standard.fromString(s);
                } catch (DateTimeParseException e) {
                    return null;
                }
            }
        });
        p.valueProperty().addListener((o, a, b) -> onChange.run());
        return Fit.dateField(p);
    }
}

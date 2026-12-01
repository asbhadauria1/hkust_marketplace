package com.hkust.marketplace.ui;

import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;

/**
 * A two-column "label: value" grid for detail views in every portal; the label column is as wide
 * as its longest label and the values wrap in the rest of the width.
 */
public final class Facts extends GridPane {
    private int row;

    public Facts() {
        setHgap(16);
        setVgap(7);
    }

    /** A text value; a missing or blank one is shown as "—". */
    public Facts add(String label, String value) {
        Label v = new Label(value == null || value.isBlank() ? "—" : value);
        v.setWrapText(true);
        return add(label, v);
    }

    public Facts add(String label, Node value) {
        Label l = new Label(label);
        l.getStyleClass().add("fact-label");
        l.setMinWidth(Region.USE_PREF_SIZE); // never squeezed below its text
        add(l, 0, row);
        add(value, 1, row);
        GridPane.setHgrow(value, Priority.ALWAYS);
        row++;
        return this;
    }
}

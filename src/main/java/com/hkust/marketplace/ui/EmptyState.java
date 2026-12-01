package com.hkust.marketplace.ui;

import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.layout.VBox;

/** Friendly placeholder shown when a list has nothing to show. */
public final class EmptyState extends VBox {
    public EmptyState(String icon, String title, String subtitle) {
        super(6);
        getStyleClass().add("empty-state");
        setAlignment(Pos.CENTER);
        Label i = new Label(icon);
        i.getStyleClass().add("empty-icon");
        Label t = new Label(title);
        t.getStyleClass().add("text-strong");
        Label s = new Label(subtitle == null ? "" : subtitle);
        s.getStyleClass().add("text-muted");
        s.setWrapText(true);
        getChildren().addAll(i, t, s);
    }
}

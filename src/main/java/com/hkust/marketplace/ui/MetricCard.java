package com.hkust.marketplace.ui;

import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.layout.VBox;

/** A big-number summary card (stats screens). */
public final class MetricCard extends VBox {
    public MetricCard(String label, String value, String colour) {
        super(4);
        getStyleClass().addAll("card", "metric-card");
        setAlignment(Pos.CENTER);
        Label v = new Label(value);
        v.getStyleClass().add("metric-value");
        v.setStyle("-fx-text-fill: " + colour + ";");
        Label l = new Label(label);
        l.getStyleClass().add("text-muted");
        getChildren().addAll(v, l);
    }
}

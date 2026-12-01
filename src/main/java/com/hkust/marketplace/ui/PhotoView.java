package com.hkust.marketplace.ui;

import javafx.beans.InvalidationListener;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * One photo in a frame, or a placeholder if there is no photo or the file is missing. The frame's
 * size comes from the stylesheet (see {@link Size}, in em so it follows the font size); the
 * picture is decoded at the size the frame actually has on screen, so it is sharp on high-density
 * displays and a large photo never takes more memory than its frame needs.
 */
public final class PhotoView extends StackPane {

    /** Frame sizes, each a style class in styles.css. */
    public enum Size {
        /** A small square-ish thumbnail in a list row. */
        THUMB("photo-thumb"),
        /** One of a listing's photos in a gallery. */
        GALLERY("photo-gallery"),
        /** The cover photo of a marketplace card: as wide as the card. */
        COVER("photo-cover"),
        /** One of a listing's photos on its detail page. */
        LARGE("photo-large");

        private final String styleClass;

        Size(String styleClass) { this.styleClass = styleClass; }
    }

    private final String file;
    private final ImageView view = new ImageView();
    private double decodedWidth, decodedHeight;

    public PhotoView(String file, Size size) {
        this.file = file;
        getStyleClass().addAll("photo-frame", size.styleClass);
        setAlignment(Pos.CENTER);
        // The frame keeps the size the stylesheet gives it; a cover is as wide as its card.
        setMinSize(Region.USE_PREF_SIZE, Region.USE_PREF_SIZE);
        setMaxSize(size == Size.COVER ? Double.MAX_VALUE : Region.USE_PREF_SIZE, Region.USE_PREF_SIZE);
        if (size == Size.COVER) setPrefWidth(0); // the card, not the photo, decides the width
        if (file != null && Files.exists(Path.of(file))) {
            view.setPreserveRatio(true);
            view.setSmooth(true);
            getChildren().add(view);
            InvalidationListener fit = o -> fit();
            widthProperty().addListener(fit);
            heightProperty().addListener(fit);
        } else {
            Label l = new Label("📷");
            l.getStyleClass().add("photo-placeholder");
            getChildren().add(l);
        }
    }

    /** Fits the picture to the frame, decoding it again only if the frame has grown. */
    private void fit() {
        double w = getWidth() - snappedLeftInset() - snappedRightInset();
        double h = getHeight() - snappedTopInset() - snappedBottomInset();
        if (w <= 0 || h <= 0) return;
        view.setFitWidth(w);
        view.setFitHeight(h);
        double density = getScene() != null && getScene().getWindow() != null ? getScene().getWindow().getOutputScaleX() : 1;
        if (w * density > decodedWidth || h * density > decodedHeight) {
            decodedWidth = w * density;
            decodedHeight = h * density;
            view.setImage(new Image(Path.of(file).toUri().toString(), decodedWidth, decodedHeight, true, true, true));
        }
    }
}

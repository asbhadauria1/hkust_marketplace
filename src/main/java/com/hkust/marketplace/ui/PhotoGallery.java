package com.hkust.marketplace.ui;

import com.hkust.marketplace.models.Photo;
import javafx.scene.layout.FlowPane;

import java.util.List;

/** All photos of a listing (up to six), or a single placeholder; they wrap onto more rows when narrow. */
public final class PhotoGallery extends FlowPane {
    public PhotoGallery(List<Photo> photos) {
        this(photos, PhotoView.Size.GALLERY);
    }

    public PhotoGallery(List<Photo> photos, PhotoView.Size size) {
        super(8, 8);
        if (photos.isEmpty()) getChildren().add(new PhotoView(null, size));
        else photos.forEach(p -> getChildren().add(new PhotoView(p.getImageFile(), size)));
    }
}

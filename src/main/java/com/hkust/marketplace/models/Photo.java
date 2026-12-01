package com.hkust.marketplace.models;

/** A listing photo stored in the app's data folder. displayOrder 1 is the thumbnail. */
public class Photo {
    private final String imageFile;
    private final int displayOrder;

    public Photo(String imageFile, int displayOrder) {
        this.imageFile = imageFile;
        this.displayOrder = displayOrder;
    }

    /** Absolute path of the stored copy of the image. */
    public String getImageFile() { return imageFile; }
    public int getDisplayOrder() { return displayOrder; }
}

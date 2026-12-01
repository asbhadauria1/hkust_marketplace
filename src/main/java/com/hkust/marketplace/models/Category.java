package com.hkust.marketplace.models;

/** Predefined listing categories shared by all three portals (Figure 2). */
public enum Category implements Labelled {
    TEXTBOOKS("Textbooks"), ELECTRONICS("Electronics"), FURNITURE("Furniture"),
    CLOTHING("Clothing"), SPORTS_LEISURE("Sports & Leisure"), STATIONERY("Stationery"),
    OTHERS("Others");

    private final String label;
    Category(String label) { this.label = label; }
    @Override public String label() { return label; }
}

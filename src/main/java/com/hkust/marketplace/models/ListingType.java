package com.hkust.marketplace.models;

public enum ListingType implements Labelled {
    SELL("For Sale"), LEND("For Lending"), GIVEAWAY("Giveaway");

    private final String label;
    ListingType(String label) { this.label = label; }
    @Override public String label() { return label; }
}

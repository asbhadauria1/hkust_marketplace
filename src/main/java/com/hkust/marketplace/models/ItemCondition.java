package com.hkust.marketplace.models;

public enum ItemCondition implements Labelled {
    NEW("New"), LIKE_NEW("Like New"), USED("Used"), FOR_PARTS("For Parts");

    private final String label;
    ItemCondition(String label) { this.label = label; }
    @Override public String label() { return label; }
}

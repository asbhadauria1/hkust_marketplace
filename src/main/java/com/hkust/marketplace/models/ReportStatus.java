package com.hkust.marketplace.models;

public enum ReportStatus implements Labelled {
    OPEN("Open"), DISMISSED("Dismissed"), RESOLVED("Resolved");

    private final String label;
    ReportStatus(String label) { this.label = label; }
    @Override public String label() { return label; }
}

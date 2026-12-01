package com.hkust.marketplace.models;

/** Categories used by all three notification boards (Tasks 1.8, 2.7, 3.6). */
public enum NotificationCategory implements Labelled {
    DEAL("Deals"), MESSAGE("Messages"), REMINDER("Reminders"), LISTING("Listings"),
    REVIEW("Reviews"), REPORT("Reports"), ACCOUNT("Account");

    private final String label;
    NotificationCategory(String label) { this.label = label; }
    @Override public String label() { return label; }
}

package com.hkust.marketplace.models;

/** The three disjoint account types (class diagram: User {complete, disjoint}). */
public enum UserRole implements Labelled {
    BUYER("Buyer"), SELLER("Seller"), ADMIN("Admin");

    private final String label;
    UserRole(String label) { this.label = label; }
    @Override public String label() { return label; }
}

package com.hkust.marketplace.models;

/** DELETED is a soft delete: the account can never log in again and its personal details are erased. */
public enum AccountStatus implements Labelled {
    ACTIVE("Active"), DEACTIVATED("Deactivated"), DELETED("Deleted");

    private final String label;
    AccountStatus(String label) { this.label = label; }
    @Override public String label() { return label; }
}

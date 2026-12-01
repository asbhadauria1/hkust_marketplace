package com.hkust.marketplace.models;

public enum RequestStatus implements Labelled {
    PENDING("Pending"), COUNTERED("Countered"), ACCEPTED("Accepted"),
    DECLINED("Declined"), CANCELLED("Cancelled");

    private final String label;
    RequestStatus(String label) { this.label = label; }
    @Override public String label() { return label; }

    /** Open requests still wait for a response from the seller (PENDING) or the buyer (COUNTERED). */
    public boolean isOpen() { return this == PENDING || this == COUNTERED; }
}

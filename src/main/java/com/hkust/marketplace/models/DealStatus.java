package com.hkust.marketplace.models;

public enum DealStatus implements Labelled {
    IN_PROGRESS("In Progress"), COMPLETED("Completed"), RETURNED("Returned"),
    AUTO_RETURNED("Auto-Returned"), CANCELLED("Cancelled");

    private final String label;
    DealStatus(String label) { this.label = label; }
    @Override public String label() { return label; }

    /** Finished deals appear in deal history and can be rated. */
    public boolean isFinished() { return this == COMPLETED || this == RETURNED || this == AUTO_RETURNED; }
}

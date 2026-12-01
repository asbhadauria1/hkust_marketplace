package com.hkust.marketplace.models;

/**
 * Listing life cycle: PENDING_REVIEW -> LIVE or REJECTED -> RESERVED or LENT -> SOLD or GIVEN.
 * A LENT listing returns to LIVE when the item comes back. REMOVED is an Admin removal.
 * DELETED (not in the UML enumeration) is a seller's soft delete, kept so that deals and
 * chat history about the listing are retained, as the requirements demand.
 */
public enum ListingStatus implements Labelled {
    PENDING_REVIEW("Pending Review"), LIVE("Live"), REJECTED("Rejected"), RESERVED("Reserved"),
    LENT("Lent"), SOLD("Sold"), GIVEN("Given"), REMOVED("Removed"), DELETED("Deleted");

    private final String label;
    ListingStatus(String label) { this.label = label; }
    @Override public String label() { return label; }

    /** A listing with an accepted or completed deal (or one that is gone) cannot be edited or deleted. */
    public boolean isLocked() {
        return this == RESERVED || this == LENT || this == SOLD || this == GIVEN
                || this == REMOVED || this == DELETED;
    }
}

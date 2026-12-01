package com.hkust.marketplace.models;

public enum DealType implements Labelled {
    PURCHASE("Bought", "Sold"), BORROW("Borrowed", "Lent"), GIVEAWAY("Received", "Given");

    private final String buyerLabel;
    private final String sellerLabel;
    DealType(String buyerLabel, String sellerLabel) {
        this.buyerLabel = buyerLabel;
        this.sellerLabel = sellerLabel;
    }
    /** Label from the buyer's point of view (Task 1.9: Bought / Borrowed / Received). */
    public String buyerLabel() { return buyerLabel; }
    /** Label from the seller's / admin's point of view (Tasks 2.8, 3.5: Sold / Lent / Given). */
    public String sellerLabel() { return sellerLabel; }
    @Override public String label() { return sellerLabel; }

    public static DealType forListing(ListingType type) {
        return switch (type) {
            case SELL -> PURCHASE;
            case LEND -> BORROW;
            case GIVEAWAY -> GIVEAWAY;
        };
    }
}

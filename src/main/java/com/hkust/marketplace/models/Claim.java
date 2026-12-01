package com.hkust.marketplace.models;

import java.time.LocalDateTime;

/** A claim on a GIVEAWAY listing. While a claim is pending no other buyer can claim the item. */
public class Claim extends DealRequest {
    public Claim(String id, String listingId, String buyerUsername, LocalDateTime createdAt, String message) {
        super(id, listingId, buyerUsername, createdAt, message);
    }

    @Override public String getKind() { return "Claim"; }
}

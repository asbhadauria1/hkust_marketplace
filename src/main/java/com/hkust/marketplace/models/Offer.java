package com.hkust.marketplace.models;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** A price offer on a SELL listing; counterPrice holds the seller's counter-offer. */
public class Offer extends DealRequest {
    private final BigDecimal offerPrice;
    private BigDecimal counterPrice;

    public Offer(String id, String listingId, String buyerUsername, LocalDateTime createdAt,
                 String message, BigDecimal offerPrice) {
        super(id, listingId, buyerUsername, createdAt, message);
        this.offerPrice = offerPrice;
    }

    @Override public String getKind() { return "Offer"; }
    public BigDecimal getOfferPrice() { return offerPrice; }
    public BigDecimal getCounterPrice() { return counterPrice; }
    public void setCounterPrice(BigDecimal counterPrice) { this.counterPrice = counterPrice; }
}

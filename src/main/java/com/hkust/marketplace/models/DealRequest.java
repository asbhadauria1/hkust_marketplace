package com.hkust.marketplace.models;

import java.time.LocalDateTime;

/**
 * A buyer's action on a listing (Task 1.5): an Offer, a BorrowRequest or a Claim.
 * The seller accepts, declines or (for offers and borrow requests) counters it (Task 2.5).
 */
public abstract class DealRequest {
    private final String id;
    private final String listingId;
    private final String buyerUsername;
    private final LocalDateTime createdAt;
    private final String message;
    private RequestStatus status = RequestStatus.PENDING;
    private String counterMessage;
    private LocalDateTime respondedAt;

    protected DealRequest(String id, String listingId, String buyerUsername,
                          LocalDateTime createdAt, String message) {
        this.id = id;
        this.listingId = listingId;
        this.buyerUsername = buyerUsername;
        this.createdAt = createdAt;
        this.message = message;
    }

    /** "Offer", "Borrow request" or "Claim". */
    public abstract String getKind();

    public String getId() { return id; }
    public String getListingId() { return listingId; }
    public String getBuyerUsername() { return buyerUsername; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    /** Optional message from the buyer (may be null). */
    public String getMessage() { return message; }
    public RequestStatus getStatus() { return status; }
    public void setStatus(RequestStatus status) { this.status = status; }
    public String getCounterMessage() { return counterMessage; }
    public void setCounterMessage(String counterMessage) { this.counterMessage = counterMessage; }
    public LocalDateTime getRespondedAt() { return respondedAt; }
    public void setRespondedAt(LocalDateTime respondedAt) { this.respondedAt = respondedAt; }

    public boolean isOpen() { return status.isOpen(); }
}

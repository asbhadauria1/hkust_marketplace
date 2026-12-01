package com.hkust.marketplace.models;

import java.time.LocalDateTime;

/** A request to borrow a LEND listing; counterStart/counterEnd hold the seller's counter period. */
public class BorrowRequest extends DealRequest {
    private final LocalDateTime proposedStart;
    private final LocalDateTime proposedEnd;
    private LocalDateTime counterStart;
    private LocalDateTime counterEnd;

    public BorrowRequest(String id, String listingId, String buyerUsername, LocalDateTime createdAt,
                         String message, LocalDateTime proposedStart, LocalDateTime proposedEnd) {
        super(id, listingId, buyerUsername, createdAt, message);
        this.proposedStart = proposedStart;
        this.proposedEnd = proposedEnd;
    }

    @Override public String getKind() { return "Borrow request"; }
    public LocalDateTime getProposedStart() { return proposedStart; }
    public LocalDateTime getProposedEnd() { return proposedEnd; }
    public LocalDateTime getCounterStart() { return counterStart; }
    public LocalDateTime getCounterEnd() { return counterEnd; }
    public void setCounterPeriod(LocalDateTime start, LocalDateTime end) {
        this.counterStart = start;
        this.counterEnd = end;
    }
}

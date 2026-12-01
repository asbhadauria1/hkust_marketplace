package com.hkust.marketplace.models;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** The result of an accepted request (one Deal per accepted DealRequest). */
public class Deal {
    private final String id;
    private final String requestId;
    private final String listingId;
    private final String buyerUsername;
    private final String sellerUsername;
    private final DealType dealType;
    private final BigDecimal agreedPrice;
    private final LocalDateTime startDate;
    private final LocalDateTime dueDate;
    private LocalDateTime completedDate;
    private DealStatus status = DealStatus.IN_PROGRESS;
    private boolean reminderSent;

    public Deal(String id, String requestId, String listingId, String buyerUsername, String sellerUsername,
                DealType dealType, BigDecimal agreedPrice, LocalDateTime startDate, LocalDateTime dueDate) {
        this.id = id;
        this.requestId = requestId;
        this.listingId = listingId;
        this.buyerUsername = buyerUsername;
        this.sellerUsername = sellerUsername;
        this.dealType = dealType;
        this.agreedPrice = agreedPrice;
        this.startDate = startDate;
        this.dueDate = dueDate;
    }

    public String getId() { return id; }
    public String getRequestId() { return requestId; }
    public String getListingId() { return listingId; }
    public String getBuyerUsername() { return buyerUsername; }
    public String getSellerUsername() { return sellerUsername; }
    public DealType getDealType() { return dealType; }
    /** Agreed price (purchases only). */
    public BigDecimal getAgreedPrice() { return agreedPrice; }
    /** For a purchase or giveaway: when the request was accepted. For a borrow: start of the period. */
    public LocalDateTime getStartDate() { return startDate; }
    /** Borrowing due date (borrows only). */
    public LocalDateTime getDueDate() { return dueDate; }
    /** Completion or return date. */
    public LocalDateTime getCompletedDate() { return completedDate; }
    public void setCompletedDate(LocalDateTime completedDate) { this.completedDate = completedDate; }
    public DealStatus getStatus() { return status; }
    public void setStatus(DealStatus status) { this.status = status; }
    public boolean isReminderSent() { return reminderSent; }
    public void setReminderSent(boolean reminderSent) { this.reminderSent = reminderSent; }
}

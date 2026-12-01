package com.hkust.marketplace.models;

import java.time.LocalDateTime;

/** A buyer's rating (1-5) and written review of the seller of one finished deal. */
public class Review {
    private final String id;
    private final String dealId;
    private final String listingId;
    private final String buyerUsername;
    private final String sellerUsername;
    private final int stars;
    private final String comment;
    private final LocalDateTime createdAt;
    private String sellerReply;
    private LocalDateTime sellerReplyAt;
    private boolean flagged;
    private String flagReason;
    private boolean hidden;

    public Review(String id, String dealId, String listingId, String buyerUsername, String sellerUsername,
                  int stars, String comment, LocalDateTime createdAt) {
        this.id = id;
        this.dealId = dealId;
        this.listingId = listingId;
        this.buyerUsername = buyerUsername;
        this.sellerUsername = sellerUsername;
        this.stars = stars;
        this.comment = comment;
        this.createdAt = createdAt;
    }

    public String getId() { return id; }
    public String getDealId() { return dealId; }
    public String getListingId() { return listingId; }
    public String getBuyerUsername() { return buyerUsername; }
    public String getSellerUsername() { return sellerUsername; }
    public int getStars() { return stars; }
    public String getComment() { return comment; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public String getSellerReply() { return sellerReply; }
    public LocalDateTime getSellerReplyAt() { return sellerReplyAt; }
    public void setSellerReply(String reply, LocalDateTime at) {
        this.sellerReply = reply;
        this.sellerReplyAt = at;
    }
    public boolean isFlagged() { return flagged; }
    public String getFlagReason() { return flagReason; }
    public void setFlag(boolean flagged, String reason) {
        this.flagged = flagged;
        this.flagReason = reason;
    }
    public boolean isHidden() { return hidden; }
    public void setHidden(boolean hidden) { this.hidden = hidden; }
}

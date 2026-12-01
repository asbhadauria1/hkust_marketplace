package com.hkust.marketplace.models;

import java.time.LocalDateTime;

/** The private chat between one buyer and the listing's seller about one listing. */
public class ChatThread {
    private final String id;
    private final String listingId;
    private final String buyerUsername;
    private final String sellerUsername;
    private final LocalDateTime startedAt;

    public ChatThread(String id, String listingId, String buyerUsername, String sellerUsername,
                      LocalDateTime startedAt) {
        this.id = id;
        this.listingId = listingId;
        this.buyerUsername = buyerUsername;
        this.sellerUsername = sellerUsername;
        this.startedAt = startedAt;
    }

    public String getId() { return id; }
    public String getListingId() { return listingId; }
    public String getBuyerUsername() { return buyerUsername; }
    public String getSellerUsername() { return sellerUsername; }
    public LocalDateTime getStartedAt() { return startedAt; }

    public boolean hasParticipant(String username) {
        return buyerUsername.equals(username) || sellerUsername.equals(username);
    }

    public String otherParticipant(String username) {
        return buyerUsername.equals(username) ? sellerUsername : buyerUsername;
    }
}

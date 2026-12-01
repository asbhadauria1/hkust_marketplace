package com.hkust.marketplace.models;

import java.time.LocalDateTime;

/** A timestamped, categorised notification for one user, optionally pointing to a related item. */
public class Notification {
    private final String id;
    private final String recipientUsername;
    private final NotificationCategory category;
    private final String title;
    private final String message;
    private final LocalDateTime createdAt;
    private final RelatedType relatedType;
    private final String relatedId;
    private boolean read;

    public Notification(String id, String recipientUsername, NotificationCategory category, String title,
                        String message, LocalDateTime createdAt, RelatedType relatedType, String relatedId) {
        this.id = id;
        this.recipientUsername = recipientUsername;
        this.category = category;
        this.title = title;
        this.message = message;
        this.createdAt = createdAt;
        this.relatedType = relatedType;
        this.relatedId = relatedId;
    }

    public String getId() { return id; }
    public String getRecipientUsername() { return recipientUsername; }
    public NotificationCategory getCategory() { return category; }
    public String getTitle() { return title; }
    public String getMessage() { return message; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public RelatedType getRelatedType() { return relatedType; }
    public String getRelatedId() { return relatedId; }
    public boolean isRead() { return read; }
    public void setRead(boolean read) { this.read = read; }
}

package com.hkust.marketplace.models;

import java.time.LocalDateTime;

/** One chat message. requestId is set when the message carries a formal offer / borrow request. */
public class ChatMessage {
    private final String id;
    private final String threadId;
    private final String senderUsername;
    private final String content;
    private final LocalDateTime sentAt;
    private final String requestId;
    private boolean read;

    public ChatMessage(String id, String threadId, String senderUsername, String content,
                       LocalDateTime sentAt, String requestId) {
        this.id = id;
        this.threadId = threadId;
        this.senderUsername = senderUsername;
        this.content = content;
        this.sentAt = sentAt;
        this.requestId = requestId;
    }

    public String getId() { return id; }
    public String getThreadId() { return threadId; }
    public String getSenderUsername() { return senderUsername; }
    public String getContent() { return content; }
    public LocalDateTime getSentAt() { return sentAt; }
    public String getRequestId() { return requestId; }
    public boolean isFormalOffer() { return requestId != null; }
    public boolean isRead() { return read; }
    public void setRead(boolean read) { this.read = read; }
}

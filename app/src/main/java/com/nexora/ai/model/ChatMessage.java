package com.nexora.ai.model;

public class ChatMessage {
    public long id;
    public long conversationId;
    public String role; // "user", "assistant", "system"
    public String content;
    public boolean hasAttachment;
    public String attachmentName;
    public long createdAt;

    public ChatMessage() {}

    public ChatMessage(long conversationId, String role, String content) {
        this.conversationId = conversationId;
        this.role = role;
        this.content = content;
        this.createdAt = System.currentTimeMillis();
    }
}

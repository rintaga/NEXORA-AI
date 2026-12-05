package com.nexora.ai.model;

public class FileAttachment {
    public long id;
    public long projectId;
    public long conversationId;
    public String displayName;
    public String mimeType;
    public String uriString;
    public long sizeBytes;
    public String extractedText;
    public String base64Data;
    public boolean isImage;
    public boolean isPdf;
    public long createdAt;
}

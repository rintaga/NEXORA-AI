package com.nexora.ai.model;

public class MemoryItem {
    public long id;
    public long projectId; // 0 = global
    public String category;
    public String content;
    public boolean approved;
    public long createdAt;
    public long updatedAt;
}

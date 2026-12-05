package com.nexora.ai.db;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import com.nexora.ai.model.ChatMessage;
import com.nexora.ai.model.Conversation;
import com.nexora.ai.model.FileAttachment;
import com.nexora.ai.model.MemoryItem;
import com.nexora.ai.model.Project;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class NexoraRepository {
    private final NexoraDbHelper helper;

    public NexoraRepository(Context context) {
        this.helper = new NexoraDbHelper(context);
    }

    // --- Settings ---
    public void setSetting(String key, String value) {
        SQLiteDatabase db = helper.getWritableDatabase();
        ContentValues cv = new ContentValues();
        cv.put("setting_key", key);
        cv.put("setting_value", value == null ? "" : value);
        db.insertWithOnConflict("app_settings", null, cv, SQLiteDatabase.CONFLICT_REPLACE);
    }

    public String getSetting(String key, String defaultValue) {
        SQLiteDatabase db = helper.getReadableDatabase();
        try (Cursor c = db.rawQuery("SELECT setting_value FROM app_settings WHERE setting_key=?", new String[]{key})) {
            if (c.moveToFirst()) {
                String v = c.getString(0);
                return (v == null || v.isEmpty()) ? defaultValue : v;
            }
        }
        return defaultValue;
    }

    // --- Projects ---
    public long createProject(String name, String description, String systemPrompt) {
        long now = System.currentTimeMillis();
        SQLiteDatabase db = helper.getWritableDatabase();
        ContentValues cv = new ContentValues();
        cv.put("name", name);
        cv.put("description", description);
        cv.put("system_prompt", systemPrompt);
        cv.put("created_at", now);
        cv.put("updated_at", now);
        return db.insert("projects", null, cv);
    }

    public List<Project> listProjects() {
        List<Project> list = new ArrayList<>();
        SQLiteDatabase db = helper.getReadableDatabase();
        try (Cursor c = db.rawQuery("SELECT id, name, description, system_prompt, created_at, updated_at FROM projects ORDER BY updated_at DESC", null)) {
            while (c.moveToNext()) {
                Project p = new Project();
                p.id = c.getLong(0);
                p.name = c.getString(1);
                p.description = c.getString(2);
                p.systemPrompt = c.getString(3);
                p.createdAt = c.getLong(4);
                p.updatedAt = c.getLong(5);
                list.add(p);
            }
        }
        return list;
    }

    public Project getProject(long projectId) {
        if (projectId <= 0) return null;
        SQLiteDatabase db = helper.getReadableDatabase();
        try (Cursor c = db.rawQuery("SELECT id, name, description, system_prompt, created_at, updated_at FROM projects WHERE id=?",
                new String[]{String.valueOf(projectId)})) {
            if (c.moveToFirst()) {
                Project p = new Project();
                p.id = c.getLong(0);
                p.name = c.getString(1);
                p.description = c.getString(2);
                p.systemPrompt = c.getString(3);
                p.createdAt = c.getLong(4);
                p.updatedAt = c.getLong(5);
                return p;
            }
        }
        return null;
    }

    public void deleteProject(long projectId) {
        SQLiteDatabase db = helper.getWritableDatabase();
        db.delete("projects", "id=?", new String[]{String.valueOf(projectId)});
        db.delete("conversations", "project_id=?", new String[]{String.valueOf(projectId)});
        db.delete("memories", "project_id=?", new String[]{String.valueOf(projectId)});
    }

    // --- Conversations ---
    public long createConversation(long projectId, String title, String model) {
        long now = System.currentTimeMillis();
        SQLiteDatabase db = helper.getWritableDatabase();
        ContentValues cv = new ContentValues();
        cv.put("project_id", projectId);
        cv.put("title", title);
        cv.put("model", model);
        cv.put("created_at", now);
        cv.put("updated_at", now);
        return db.insert("conversations", null, cv);
    }

    public void updateConversationTitle(long convId, String title) {
        SQLiteDatabase db = helper.getWritableDatabase();
        ContentValues cv = new ContentValues();
        cv.put("title", title);
        cv.put("updated_at", System.currentTimeMillis());
        db.update("conversations", cv, "id=?", new String[]{String.valueOf(convId)});
    }

    public List<Conversation> listConversations(long projectId, int limit, int offset) {
        List<Conversation> list = new ArrayList<>();
        SQLiteDatabase db = helper.getReadableDatabase();
        String sql = projectId >= 0
                ? "SELECT id, project_id, title, model, created_at, updated_at FROM conversations WHERE project_id=? ORDER BY updated_at DESC LIMIT ? OFFSET ?"
                : "SELECT id, project_id, title, model, created_at, updated_at FROM conversations ORDER BY updated_at DESC LIMIT ? OFFSET ?";
        String[] args = projectId >= 0
                ? new String[]{String.valueOf(projectId), String.valueOf(limit), String.valueOf(offset)}
                : new String[]{String.valueOf(limit), String.valueOf(offset)};
        try (Cursor c = db.rawQuery(sql, args)) {
            while (c.moveToNext()) {
                Conversation conv = new Conversation();
                conv.id = c.getLong(0);
                conv.projectId = c.getLong(1);
                conv.title = c.getString(2);
                conv.model = c.getString(3);
                conv.createdAt = c.getLong(4);
                conv.updatedAt = c.getLong(5);
                list.add(conv);
            }
        }
        return list;
    }

    // --- Messages (Paginated for ARM32 2GB RAM optimization) ---
    public long insertMessage(ChatMessage msg) {
        SQLiteDatabase db = helper.getWritableDatabase();
        ContentValues cv = new ContentValues();
        cv.put("conversation_id", msg.conversationId);
        cv.put("role", msg.role);
        cv.put("content", msg.content);
        cv.put("has_attachment", msg.hasAttachment ? 1 : 0);
        cv.put("attachment_name", msg.attachmentName);
        cv.put("created_at", msg.createdAt);
        long id = db.insert("messages", null, cv);

        ContentValues convUpdate = new ContentValues();
        convUpdate.put("updated_at", msg.createdAt);
        db.update("conversations", convUpdate, "id=?", new String[]{String.valueOf(msg.conversationId)});
        return id;
    }

    public void updateMessageContent(long messageId, String newContent) {
        SQLiteDatabase db = helper.getWritableDatabase();
        ContentValues cv = new ContentValues();
        cv.put("content", newContent);
        db.update("messages", cv, "id=?", new String[]{String.valueOf(messageId)});
    }

    public List<ChatMessage> getMessagesPage(long conversationId, int limit, int offsetFromNewest) {
        List<ChatMessage> list = new ArrayList<>();
        SQLiteDatabase db = helper.getReadableDatabase();
        String sql = "SELECT id, conversation_id, role, content, has_attachment, attachment_name, created_at " +
                "FROM messages WHERE conversation_id=? ORDER BY created_at DESC, id DESC LIMIT ? OFFSET ?";
        try (Cursor c = db.rawQuery(sql, new String[]{
                String.valueOf(conversationId),
                String.valueOf(limit),
                String.valueOf(offsetFromNewest)
        })) {
            while (c.moveToNext()) {
                ChatMessage m = new ChatMessage();
                m.id = c.getLong(0);
                m.conversationId = c.getLong(1);
                m.role = c.getString(2);
                m.content = c.getString(3);
                m.hasAttachment = c.getInt(4) == 1;
                m.attachmentName = c.getString(5);
                m.createdAt = c.getLong(6);
                list.add(m);
            }
        }
        Collections.reverse(list);
        return list;
    }

    public int countMessages(long conversationId) {
        SQLiteDatabase db = helper.getReadableDatabase();
        try (Cursor c = db.rawQuery("SELECT COUNT(*) FROM messages WHERE conversation_id=?",
                new String[]{String.valueOf(conversationId)})) {
            if (c.moveToFirst()) return c.getInt(0);
        }
        return 0;
    }

    // --- Memories ---
    public long saveMemory(long projectId, String category, String content) {
        long now = System.currentTimeMillis();
        SQLiteDatabase db = helper.getWritableDatabase();
        ContentValues cv = new ContentValues();
        cv.put("project_id", projectId);
        cv.put("category", category == null ? "general" : category);
        cv.put("content", content);
        cv.put("is_approved", 1);
        cv.put("created_at", now);
        cv.put("updated_at", now);
        return db.insert("memories", null, cv);
    }

    public void updateMemory(long id, String content) {
        SQLiteDatabase db = helper.getWritableDatabase();
        ContentValues cv = new ContentValues();
        cv.put("content", content);
        cv.put("updated_at", System.currentTimeMillis());
        db.update("memories", cv, "id=?", new String[]{String.valueOf(id)});
    }

    public void deleteMemory(long id) {
        SQLiteDatabase db = helper.getWritableDatabase();
        db.delete("memories", "id=?", new String[]{String.valueOf(id)});
    }

    public List<MemoryItem> listMemories(long projectId) {
        List<MemoryItem> list = new ArrayList<>();
        SQLiteDatabase db = helper.getReadableDatabase();
        String sql = projectId > 0
                ? "SELECT id, project_id, category, content, is_approved, created_at, updated_at FROM memories WHERE (project_id=0 OR project_id=?) AND is_approved=1 ORDER BY updated_at DESC"
                : "SELECT id, project_id, category, content, is_approved, created_at, updated_at FROM memories WHERE is_approved=1 ORDER BY updated_at DESC";
        String[] args = projectId > 0 ? new String[]{String.valueOf(projectId)} : null;
        try (Cursor c = db.rawQuery(sql, args)) {
            while (c.moveToNext()) {
                MemoryItem m = new MemoryItem();
                m.id = c.getLong(0);
                m.projectId = c.getLong(1);
                m.category = c.getString(2);
                m.content = c.getString(3);
                m.approved = c.getInt(4) == 1;
                m.createdAt = c.getLong(5);
                m.updatedAt = c.getLong(6);
                list.add(m);
            }
        }
        return list;
    }

    // --- Files Metadata ---
    public long saveFileMetadata(FileAttachment f) {
        SQLiteDatabase db = helper.getWritableDatabase();
        ContentValues cv = new ContentValues();
        cv.put("project_id", f.projectId);
        cv.put("conversation_id", f.conversationId);
        cv.put("display_name", f.displayName);
        cv.put("mime_type", f.mimeType);
        cv.put("uri_string", f.uriString);
        cv.put("size_bytes", f.sizeBytes);
        cv.put("created_at", System.currentTimeMillis());
        return db.insert("files", null, cv);
    }

    public List<FileAttachment> listProjectFiles(long projectId) {
        List<FileAttachment> list = new ArrayList<>();
        SQLiteDatabase db = helper.getReadableDatabase();
        try (Cursor c = db.rawQuery("SELECT id, project_id, conversation_id, display_name, mime_type, uri_string, size_bytes, created_at FROM files WHERE project_id=? ORDER BY created_at DESC",
                new String[]{String.valueOf(projectId)})) {
            while (c.moveToNext()) {
                FileAttachment f = new FileAttachment();
                f.id = c.getLong(0);
                f.projectId = c.getLong(1);
                f.conversationId = c.getLong(2);
                f.displayName = c.getString(3);
                f.mimeType = c.getString(4);
                f.uriString = c.getString(5);
                f.sizeBytes = c.getLong(6);
                f.createdAt = c.getLong(7);
                list.add(f);
            }
        }
        return list;
    }
}

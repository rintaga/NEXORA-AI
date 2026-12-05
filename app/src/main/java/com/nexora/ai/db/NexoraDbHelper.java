package com.nexora.ai.db;

import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

public class NexoraDbHelper extends SQLiteOpenHelper {
    public static final String DB_NAME = "nexora_ai.db";
    public static final int DB_VERSION = 1;

    public NexoraDbHelper(Context context) {
        super(context.getApplicationContext(), DB_NAME, null, DB_VERSION);
    }

    @Override
    public void onConfigure(SQLiteDatabase db) {
        super.onConfigure(db);
        db.setForeignKeyConstraintsEnabled(true);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE projects (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT," +
                "name TEXT NOT NULL," +
                "description TEXT," +
                "system_prompt TEXT," +
                "created_at INTEGER NOT NULL," +
                "updated_at INTEGER NOT NULL)");

        db.execSQL("CREATE TABLE conversations (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT," +
                "project_id INTEGER NOT NULL DEFAULT 0," +
                "title TEXT NOT NULL," +
                "model TEXT," +
                "created_at INTEGER NOT NULL," +
                "updated_at INTEGER NOT NULL)");

        db.execSQL("CREATE TABLE messages (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT," +
                "conversation_id INTEGER NOT NULL," +
                "role TEXT NOT NULL," +
                "content TEXT NOT NULL," +
                "has_attachment INTEGER NOT NULL DEFAULT 0," +
                "attachment_name TEXT," +
                "created_at INTEGER NOT NULL," +
                "FOREIGN KEY(conversation_id) REFERENCES conversations(id) ON DELETE CASCADE)");

        db.execSQL("CREATE INDEX idx_messages_conv_time ON messages(conversation_id, created_at)");

        db.execSQL("CREATE TABLE memories (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT," +
                "project_id INTEGER NOT NULL DEFAULT 0," +
                "category TEXT NOT NULL DEFAULT 'general'," +
                "content TEXT NOT NULL," +
                "is_approved INTEGER NOT NULL DEFAULT 1," +
                "created_at INTEGER NOT NULL," +
                "updated_at INTEGER NOT NULL)");

        db.execSQL("CREATE TABLE files (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT," +
                "project_id INTEGER NOT NULL DEFAULT 0," +
                "conversation_id INTEGER NOT NULL DEFAULT 0," +
                "display_name TEXT NOT NULL," +
                "mime_type TEXT," +
                "uri_string TEXT NOT NULL," +
                "size_bytes INTEGER NOT NULL DEFAULT 0," +
                "created_at INTEGER NOT NULL)");

        db.execSQL("CREATE TABLE app_settings (" +
                "setting_key TEXT PRIMARY KEY," +
                "setting_value TEXT)");
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        // Future migrations preserved safely
    }
}

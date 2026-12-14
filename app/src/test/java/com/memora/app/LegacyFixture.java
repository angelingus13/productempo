package com.memora.app;
import android.content.Context;
import android.database.sqlite.*;
final class LegacyFixture extends SQLiteOpenHelper {
 LegacyFixture(Context c){super(c,"memora.db",null,2);}
 public void onCreate(SQLiteDatabase db){
        db.execSQL("CREATE TABLE topics (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT," +
                "title TEXT NOT NULL," +
                "category TEXT," +
                "notes TEXT," +
                "color TEXT," +
                "icon TEXT," +
                "intervals TEXT NOT NULL," +
                "step INTEGER NOT NULL DEFAULT 0," +
                "next_due TEXT NOT NULL," +
                "reminder_hour INTEGER NOT NULL DEFAULT 18," +
                "reminder_minute INTEGER NOT NULL DEFAULT 0," +
                "active INTEGER NOT NULL DEFAULT 1," +
                "completed_count INTEGER NOT NULL DEFAULT 0," +
                "created_at INTEGER NOT NULL)");
        db.execSQL("CREATE TABLE history (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT," +
                "topic_id INTEGER NOT NULL," +
                "completed_at INTEGER NOT NULL," +
                "previous_step INTEGER NOT NULL," +
                "previous_due TEXT NOT NULL," +
                "previous_active INTEGER NOT NULL DEFAULT 1)");
        db.execSQL("CREATE TABLE categories (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT," +
                "name TEXT NOT NULL UNIQUE)");
        db.execSQL("CREATE INDEX idx_topics_due ON topics(next_due)");
        db.execSQL("CREATE INDEX idx_history_completed ON history(completed_at)");}
 public void onUpgrade(SQLiteDatabase db,int a,int b){}
}

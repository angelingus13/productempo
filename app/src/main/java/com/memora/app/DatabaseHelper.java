package com.memora.app;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public class DatabaseHelper extends SQLiteOpenHelper {
    private static final String DB_NAME = "memora.db";
    private static final int DB_VERSION = 3;
    private Object historyGeneration = new Object();

    public DatabaseHelper(Context context) {
        super(context, DB_NAME, null, DB_VERSION);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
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
        createSuite(db);
        db.execSQL("CREATE INDEX idx_topics_due ON topics(next_due)");
        db.execSQL("CREATE INDEX idx_history_completed ON history(completed_at)");
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        if (oldVersion < 3) createSuite(db);
        if (oldVersion < 2) {
            try { db.execSQL("ALTER TABLE history ADD COLUMN previous_active INTEGER NOT NULL DEFAULT 1"); } catch (Exception ignored) {}
            try { db.execSQL("CREATE TABLE categories (id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL UNIQUE)"); } catch (Exception ignored) {}
            Cursor c = db.rawQuery("SELECT DISTINCT category FROM topics WHERE TRIM(category)<>''", null);
            try {
                while (c.moveToNext()) {
                    ContentValues v = new ContentValues();
                    v.put("name", c.getString(0));
                    db.insertWithOnConflict("categories", null, v, SQLiteDatabase.CONFLICT_IGNORE);
                }
            } finally { c.close(); }
        }
    }

    static void createSuite(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS suite_items (id TEXT PRIMARY KEY, kind TEXT NOT NULL, data TEXT NOT NULL)");
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_suite_kind ON suite_items(kind)");
        db.execSQL("CREATE TABLE IF NOT EXISTS suite_meta (key TEXT PRIMARY KEY, value TEXT NOT NULL)");
    }

    private Topic readTopic(Cursor c) {
        Topic t = new Topic();
        t.id = c.getLong(c.getColumnIndexOrThrow("id"));
        t.title = c.getString(c.getColumnIndexOrThrow("title"));
        t.category = c.getString(c.getColumnIndexOrThrow("category"));
        t.notes = c.getString(c.getColumnIndexOrThrow("notes"));
        t.color = c.getString(c.getColumnIndexOrThrow("color"));
        t.icon = c.getString(c.getColumnIndexOrThrow("icon"));
        t.intervals = c.getString(c.getColumnIndexOrThrow("intervals"));
        t.step = c.getInt(c.getColumnIndexOrThrow("step"));
        t.nextDue = c.getString(c.getColumnIndexOrThrow("next_due"));
        t.reminderHour = c.getInt(c.getColumnIndexOrThrow("reminder_hour"));
        t.reminderMinute = c.getInt(c.getColumnIndexOrThrow("reminder_minute"));
        t.active = c.getInt(c.getColumnIndexOrThrow("active")) == 1;
        t.completedCount = c.getInt(c.getColumnIndexOrThrow("completed_count"));
        t.createdAt = c.getLong(c.getColumnIndexOrThrow("created_at"));
        return t;
    }

    private ContentValues values(Topic t, boolean includeId) {
        ContentValues v = new ContentValues();
        if (includeId) v.put("id", t.id);
        v.put("title", t.title);
        v.put("category", t.category == null ? "" : t.category);
        v.put("notes", t.notes == null ? "" : t.notes);
        v.put("color", t.color == null ? "#F59E0B" : t.color);
        v.put("icon", t.icon == null ? "●" : t.icon);
        v.put("intervals", t.intervals == null ? "1,3,7,14,30,60,90,180" : t.intervals);
        v.put("step", t.step);
        v.put("next_due", t.nextDue == null ? DateUtil.today() : t.nextDue);
        v.put("reminder_hour", t.reminderHour);
        v.put("reminder_minute", t.reminderMinute);
        v.put("active", t.active ? 1 : 0);
        v.put("completed_count", t.completedCount);
        v.put("created_at", t.createdAt == 0 ? System.currentTimeMillis() : t.createdAt);
        return v;
    }

    public long insertTopic(Topic t) {
        addCategory(t.category);
        return getWritableDatabase().insert("topics", null, values(t, false));
    }

    public void updateTopic(Topic t) {
        addCategory(t.category);
        getWritableDatabase().update("topics", values(t, false), "id=?", new String[]{String.valueOf(t.id)});
    }

    public void deleteTopic(long id) {
        try { TopicTrash.delete(new SuiteStore(this), id); }
        catch (RuntimeException e) { throw e; }
        catch (Exception e) { throw new IllegalStateException("No se pudo mover el tema a la papelera", e); }
    }

    public Topic getTopic(long id) {
        Cursor c = getReadableDatabase().query("topics", null, "id=?", new String[]{String.valueOf(id)}, null, null, null);
        try {
            if (c.moveToFirst()) return readTopic(c);
            return null;
        } finally { c.close(); }
    }

    public List<Topic> getAllActive() {
        return queryTopics("active=1", null, "next_due ASC, title COLLATE NOCASE ASC");
    }

    public List<Topic> getFinished() {
        return queryTopics("active=0", null, "title COLLATE NOCASE ASC");
    }

    public List<Topic> getUpcoming(String category) {
        String where = "active=1 AND next_due>=?";
        ArrayList<String> args = new ArrayList<>();
        args.add(DateUtil.today());
        if (category != null && !category.isEmpty()) {
            where += " AND category=?";
            args.add(category);
        }
        return queryTopics(where, args.toArray(new String[0]), "next_due ASC, title COLLATE NOCASE ASC");
    }

    public List<Topic> getOverdue(String category) {
        String where = "active=1 AND next_due<?";
        ArrayList<String> args = new ArrayList<>();
        args.add(DateUtil.today());
        if (category != null && !category.isEmpty()) {
            where += " AND category=?";
            args.add(category);
        }
        return queryTopics(where, args.toArray(new String[0]), "next_due ASC, title COLLATE NOCASE ASC");
    }

    public List<Topic> search(String q) {
        String like = "%" + q + "%";
        return queryTopics("active=1 AND (title LIKE ? OR category LIKE ? OR notes LIKE ?)",
                new String[]{like, like, like}, "title COLLATE NOCASE ASC");
    }

    public List<Topic> dueUntil(String iso) {
        return queryTopics("active=1 AND next_due<=?", new String[]{iso}, "next_due ASC, title COLLATE NOCASE ASC");
    }

    public List<Topic> dueOn(String iso) {
        return queryTopics("active=1 AND next_due=?", new String[]{iso}, "title COLLATE NOCASE ASC");
    }

    private List<Topic> queryTopics(String where, String[] args, String order) {
        ArrayList<Topic> out = new ArrayList<>();
        Cursor c = getReadableDatabase().query("topics", null, where, args, null, null, order);
        try { while (c.moveToNext()) out.add(readTopic(c)); }
        finally { c.close(); }
        return out;
    }

    public void addCategory(String name) {
        if (name == null) return;
        name = name.trim();
        if (name.isEmpty()) return;
        ContentValues v = new ContentValues();
        v.put("name", name);
        getWritableDatabase().insertWithOnConflict("categories", null, v, SQLiteDatabase.CONFLICT_IGNORE);
    }

    public List<String> getCategories() {
        ArrayList<String> out = new ArrayList<>();
        Cursor c = getReadableDatabase().rawQuery("SELECT name FROM categories ORDER BY name COLLATE NOCASE ASC", null);
        try { while (c.moveToNext()) out.add(c.getString(0)); }
        finally { c.close(); }
        return out;
    }

    public void renameCategory(String oldName, String newName) {
        if (oldName == null || newName == null) return;
        oldName = oldName.trim(); newName = newName.trim();
        if (oldName.isEmpty() || newName.isEmpty() || oldName.equals(newName)) return;
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            ContentValues cv = new ContentValues();
            cv.put("category", newName);
            db.update("topics", cv, "category=?", new String[]{oldName});
            db.delete("categories", "name=?", new String[]{oldName});
            ContentValues nv = new ContentValues();
            nv.put("name", newName);
            db.insertWithOnConflict("categories", null, nv, SQLiteDatabase.CONFLICT_IGNORE);
            db.setTransactionSuccessful();
        } finally { db.endTransaction(); }
    }

    public void deleteCategory(String name) {
        if (name == null || name.trim().isEmpty()) return;
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            ContentValues cv = new ContentValues();
            cv.put("category", "");
            db.update("topics", cv, "category=?", new String[]{name.trim()});
            db.delete("categories", "name=?", new String[]{name.trim()});
            db.setTransactionSuccessful();
        } finally { db.endTransaction(); }
    }

    public int[] historyLast7Days() {
        int[] out = new int[7];
        long now = System.currentTimeMillis();
        long day = 24L * 60L * 60L * 1000L;
        long start = now - 6L * day;
        Cursor c = getReadableDatabase().rawQuery(
                "SELECT completed_at FROM history WHERE completed_at>=? ORDER BY completed_at ASC",
                new String[]{String.valueOf(start)});
        try {
            while (c.moveToNext()) {
                String d = DateUtil.fromMillis(c.getLong(0));
                for (int i=0;i<7;i++) {
                    String target = DateUtil.addDays(DateUtil.today(), i-6);
                    if (target.equals(d)) { out[i]++; break; }
                }
            }
        } finally { c.close(); }
        return out;
    }

    /** Kept by the calling WebView only. Neither the token nor the snapshot goes into a backup. */
    static final class Review {
        final String token = UUID.randomUUID().toString();
        final Topic topic;
        private final long historyId;
        private final ContentValues previous;
        private final Object generation;

        private Review(Topic topic, long historyId, ContentValues previous, Object generation) {
            this.topic = topic;
            this.historyId = historyId;
            this.previous = previous;
            this.generation = generation;
        }
    }

    public Topic complete(long id) {
        Review review = recordReview(id, "good");
        return review == null ? null : review.topic;
    }

    Review recordReview(long id, String grade) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            Topic t = getTopic(id);
            if (t == null) return null;

            ContentValues h = new ContentValues();
            h.put("topic_id", id);
            h.put("completed_at", System.currentTimeMillis());
            h.put("previous_step", t.step);
            h.put("previous_due", t.nextDue);
            h.put("previous_active", t.active ? 1 : 0);
            int[] ints = parseIntervals(t.intervals);
            int base = ints[Math.min(t.step, ints.length - 1)];
            int days;
            switch (grade) {
                case "again":
                    t.step = Math.max(0, t.step - 1);
                    t.active = true;
                    days = 1;
                    break;
                case "hard":
                    t.active = true;
                    days = Math.max(1, base / 2);
                    break;
                case "good":
                case "easy":
                    t.step++;
                    t.active = t.step <= ints.length;
                    days = "easy".equals(grade) ? Math.max(4, (int) (base * 1.5)) : base;
                    break;
                default:
                    throw new IllegalArgumentException("Valoración de repaso no válida");
            }
            if (t.active) t.nextDue = DateUtil.addDays(DateUtil.today(), days);
            t.completedCount += 1;

            long historyId = db.insertOrThrow("history", null, h);
            writeProgress(db, t);
            Review receipt = new Review(t, historyId, h, historyGeneration);
            db.setTransactionSuccessful();
            return receipt;
        } finally { db.endTransaction(); }
    }

    private void writeProgress(SQLiteDatabase db, Topic t) {
        ContentValues progress = new ContentValues();
        progress.put("step", t.step);
        progress.put("next_due", t.nextDue);
        progress.put("active", t.active ? 1 : 0);
        progress.put("completed_count", t.completedCount);
        if (db.update("topics", progress, "id=?", new String[]{String.valueOf(t.id)}) != 1)
            throw new IllegalStateException("No se pudo actualizar el progreso");
    }

    public Topic undoLastCompletion() {
        return undo(null);
    }

    Topic undoReview(Review receipt, long topicId, String token) {
        if (receipt == null || receipt.topic.id != topicId || !receipt.token.equals(token))
            return null;
        return undo(receipt);
    }

    private Topic undo(Review receipt) {
        SQLiteDatabase db = getWritableDatabase();
        // A later review invalidates a session receipt even if that later row was deleted.
        // AUTOINCREMENT tracks insertion order independently of wall-clock changes.
        String selection = receipt == null ? "ORDER BY completed_at DESC, id DESC LIMIT 1"
                : "WHERE id=(SELECT seq FROM sqlite_sequence WHERE name='history')";
        db.beginTransaction();
        try (Cursor c = db.rawQuery("SELECT id, topic_id, previous_step, previous_due, previous_active, "
                + "completed_at FROM history " + selection, null)) {
            if (!c.moveToFirst()) return null;
            long historyId = c.getLong(0);
            long topicId = c.getLong(1);
            int prevStep = c.getInt(2);
            String prevDue = c.getString(3);
            boolean prevActive = c.getInt(4) == 1;

            Topic t = getTopic(topicId);
            if (t == null) return null;
            if (receipt != null && (receipt.generation != historyGeneration
                    || historyId != receipt.historyId || topicId != receipt.topic.id
                    || c.getLong(5) != receipt.previous.getAsLong("completed_at")
                    || prevStep != receipt.previous.getAsInteger("previous_step")
                    || !prevDue.equals(receipt.previous.getAsString("previous_due"))
                    || c.getInt(4) != receipt.previous.getAsInteger("previous_active")
                    || !values(t, true).equals(values(receipt.topic, true)))) return null;
            t.step = prevStep;
            t.nextDue = prevDue;
            t.active = prevActive;
            t.completedCount = Math.max(0, t.completedCount - 1);
            writeProgress(db, t);
            if (db.delete("history", "id=?", new String[]{String.valueOf(historyId)}) != 1)
                throw new IllegalStateException("No se pudo deshacer el repaso");
            db.setTransactionSuccessful();
            return t;
        } finally {
            db.endTransaction();
        }
    }

    public int countDueToday() {
        return count("SELECT COUNT(*) FROM topics WHERE active=1 AND next_due=?", new String[]{DateUtil.today()});
    }
    public int countOverdue() {
        return count("SELECT COUNT(*) FROM topics WHERE active=1 AND next_due<?", new String[]{DateUtil.today()});
    }
    public int countActive() { return count("SELECT COUNT(*) FROM topics WHERE active=1", null); }
    public int countFinished() { return count("SELECT COUNT(*) FROM topics WHERE active=0", null); }
    public int countHistory() { return count("SELECT COUNT(*) FROM history", null); }

    private int count(String sql, String[] args) {
        Cursor c = getReadableDatabase().rawQuery(sql, args);
        try { return c.moveToFirst() ? c.getInt(0) : 0; }
        finally { c.close(); }
    }

    public int streak() {
        Cursor c = getReadableDatabase().rawQuery("SELECT completed_at FROM history ORDER BY completed_at DESC", null);
        Set<String> dates = new LinkedHashSet<>();
        try { while (c.moveToNext()) dates.add(DateUtil.fromMillis(c.getLong(0))); }
        finally { c.close(); }
        if (dates.isEmpty()) return 0;
        String cursor = DateUtil.today();
        if (!dates.contains(cursor)) cursor = DateUtil.addDays(cursor, -1);
        int streak = 0;
        while (dates.contains(cursor)) {
            streak++;
            cursor = DateUtil.addDays(cursor, -1);
        }
        return streak;
    }

    private int[] parseIntervals(String raw) {
        try {
            String[] p = raw.split(",");
            int[] out = new int[p.length];
            for (int i = 0; i < p.length; i++) out[i] = Math.max(1, Integer.parseInt(p[i].trim()));
            if (out.length == 0) return new int[]{1,3,7,14,30,60,90,180};
            return out;
        } catch (Exception e) {
            return new int[]{1,3,7,14,30,60,90,180};
        }
    }

    public int intervalCount(Topic t) {
        return parseIntervals(t.intervals).length;
    }

    public String exportJson() throws Exception {
        JSONObject root = new JSONObject();
        root.put("version", 2);

        JSONArray cats = new JSONArray();
        for (String c : getCategories()) cats.put(c);
        root.put("categories", cats);

        JSONArray topics = new JSONArray();
        Cursor tc = getReadableDatabase().query("topics", null, null, null, null, null, "id ASC");
        try {
            while (tc.moveToNext()) {
                Topic t = readTopic(tc);
                JSONObject o = TopicEdits.snapshot(t);
                topics.put(o);
            }
        } finally { tc.close(); }
        root.put("topics", topics);

        JSONArray history = new JSONArray();
        Cursor hc = getReadableDatabase().rawQuery("SELECT id, topic_id, completed_at, previous_step, previous_due, previous_active FROM history ORDER BY id ASC", null);
        try {
            while (hc.moveToNext()) {
                JSONObject o = new JSONObject();
                o.put("id", hc.getLong(0));
                o.put("topicId", hc.getLong(1));
                o.put("completedAt", hc.getLong(2));
                o.put("previousStep", hc.getInt(3));
                o.put("previousDue", hc.getString(4));
                o.put("previousActive", hc.getInt(5));
                history.put(o);
            }
        } finally { hc.close(); }
        root.put("history", history);
        return root.toString(2);
    }

    public void importJson(String raw) throws Exception {
        JSONObject root = new JSONObject(raw);
        JSONArray topics = root.getJSONArray("topics");
        JSONArray history = root.optJSONArray("history");
        JSONArray cats = root.optJSONArray("categories");

        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            db.delete("history", null, null);
            db.delete("topics", null, null);
            db.delete("categories", null, null);

            if (cats != null) {
                for (int i=0;i<cats.length();i++) {
                    ContentValues v = new ContentValues();
                    v.put("name", cats.getString(i));
                    db.insertWithOnConflict("categories", null, v, SQLiteDatabase.CONFLICT_IGNORE);
                }
            }

            for (int i = 0; i < topics.length(); i++) {
                JSONObject o = topics.getJSONObject(i);
                Topic t = new Topic();
                t.id = o.getLong("id");
                t.title = o.getString("title");
                t.category = o.optString("category", "");
                t.notes = o.optString("notes", "");
                t.color = o.optString("color", "#F59E0B");
                t.icon = o.optString("icon", "●");
                t.intervals = o.optString("intervals", "1,3,7,14,30,60,90,180");
                t.step = o.optInt("step", 0);
                t.nextDue = o.optString("nextDue", DateUtil.today());
                t.reminderHour = o.optInt("reminderHour", 18);
                t.reminderMinute = o.optInt("reminderMinute", 0);
                t.active = o.optBoolean("active", true);
                t.completedCount = o.optInt("completedCount", 0);
                t.createdAt = o.optLong("createdAt", System.currentTimeMillis());
                db.insertOrThrow("topics", null, values(t, true));
                addCategory(t.category);
            }

            if (history != null) {
                for (int i = 0; i < history.length(); i++) {
                    JSONObject o = history.getJSONObject(i);
                    ContentValues v = new ContentValues();
                    v.put("id", o.getLong("id"));
                    v.put("topic_id", o.getLong("topicId"));
                    v.put("completed_at", o.getLong("completedAt"));
                    v.put("previous_step", o.getInt("previousStep"));
                    v.put("previous_due", o.getString("previousDue"));
                    v.put("previous_active", o.optInt("previousActive", 1));
                    db.insertOrThrow("history", null, v);
                }
            }

            // An import can reuse both the topic and history IDs of a live receipt.
            historyGeneration = new Object();
            db.setTransactionSuccessful();
        } finally { db.endTransaction(); }
    }
}

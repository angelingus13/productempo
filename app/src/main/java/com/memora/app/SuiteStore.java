package com.memora.app;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.HashSet;
import java.util.Iterator;

/** SQLite transactions are the consistency boundary, including across helper instances. */
final class SuiteStore {
    final DatabaseHelper helper;
    SuiteStore(Context context) { helper = new DatabaseHelper(context); }

    SuiteStore(DatabaseHelper helper) { this.helper = helper; }

    JSONObject item(String id) throws Exception {
        try (Cursor c = helper.getReadableDatabase().rawQuery("SELECT data FROM suite_items WHERE id=?",new String[]{id})) {
            return c.moveToFirst() ? new JSONObject(c.getString(0)) : null;
        }
    }
    JSONObject metadata(String key) throws Exception {
        try (Cursor c = helper.getReadableDatabase().rawQuery("SELECT value FROM suite_meta WHERE key=?",new String[]{key})) {
            return c.moveToFirst() ? new JSONObject(c.getString(0)) : new JSONObject();
        }
    }
    JSONArray reminders() throws Exception {
        JSONArray out = new JSONArray();
        try (Cursor c = helper.getReadableDatabase().rawQuery("SELECT data FROM suite_items WHERE kind IN ('task','habit','event')",null)) {
            while(c.moveToNext()) out.put(new JSONObject(c.getString(0)));
        }
        return out;
    }
    JSONObject snapshot() throws Exception {
        SQLiteDatabase db=helper.getWritableDatabase();db.beginTransaction();
        try {
            JSONObject root=new JSONObject(helper.exportJson());root.put("version",6);
            JSONArray items=new JSONArray();
            try(Cursor c=db.rawQuery("SELECT data FROM suite_items ORDER BY rowid",null)) {
                while(c.moveToNext())items.put(new JSONObject(c.getString(0)));
            }
            JSONObject meta=new JSONObject();
            try(Cursor c=db.rawQuery("SELECT key,value FROM suite_meta WHERE key NOT IN ('recovery','trash','sync_private','sync_recovery') AND key NOT GLOB 'draft_topic:*'",null)) {
                while(c.moveToNext())meta.put(c.getString(0),new JSONObject(c.getString(1)));
            }
            root.put("items",items).put("meta",meta);db.setTransactionSuccessful();return root;
        } finally { db.endTransaction(); }
    }
    void save(JSONObject item) throws Exception {
        SuiteValidation.item(item);
        ContentValues values=new ContentValues();values.put("id",item.getString("id"));values.put("kind",item.getString("kind"));values.put("data",item.toString());
        long result=helper.getWritableDatabase().insertWithOnConflict("suite_items",null,values,SQLiteDatabase.CONFLICT_REPLACE);
        if(result==-1)throw new IllegalStateException("No se ha podido guardar el registro");
    }
    void saveHabitLog(JSONObject item) throws Exception {
        SuiteValidation.item(item);
        if(!item.getString("kind").equals("log"))throw new IllegalArgumentException("Registro de hábito inválido");
        SQLiteDatabase db=helper.getWritableDatabase();db.beginTransaction();
        try {
            java.util.ArrayList<String> replaced=new java.util.ArrayList<>();
            try(Cursor c=db.rawQuery("SELECT id,data FROM suite_items WHERE kind='log'",null)) {
                while(c.moveToNext()) {
                    JSONObject old=new JSONObject(c.getString(1));
                    if(old.getString("habit").equals(item.getString("habit")) && old.getString("date").equals(item.getString("date"))
                        && !c.getString(0).equals(item.getString("id")))replaced.add(c.getString(0));
                }
            }
            save(item);
            for(String id:replaced)db.delete("suite_items","id=?",new String[]{id});
            db.setTransactionSuccessful();
        } finally {db.endTransaction();}
    }
    void meta(String key,JSONObject value) throws Exception {
        SuiteValidation.metadata(key,value);
        ContentValues values=new ContentValues();values.put("key",key);values.put("value",value.toString());
        long result=helper.getWritableDatabase().insertWithOnConflict("suite_meta",null,values,SQLiteDatabase.CONFLICT_REPLACE);
        if(result==-1)throw new IllegalStateException("No se han podido guardar los ajustes");
    }
    void restore(String raw) throws Exception {
        JSONObject root=new JSONObject(raw);int version=root.getInt("version");
        if(version<1||version>6)throw new IllegalArgumentException("Versión de copia no compatible");
        validateLegacy(root);
        if(version>=3) {
            JSONArray records=root.getJSONArray("items");HashSet<String> seen=new HashSet<>();
            HashSet<String> habitDays=new HashSet<>();
            for(int i=0;i<records.length();i++) {
                JSONObject item=records.getJSONObject(i);SuiteValidation.item(item);
                if(!seen.add(item.getString("id")))throw new IllegalArgumentException("Identificadores duplicados");
                if(item.getString("kind").equals("log")) {
                    String habitDay=new JSONArray().put(item.getString("habit")).put(item.getString("date")).toString();
                    if(!habitDays.add(habitDay))throw new IllegalArgumentException("La copia contiene más de un registro para el mismo hábito y día");
                }
            }
            JSONObject meta=root.getJSONObject("meta");Iterator<String> keys=meta.keys();
            while(keys.hasNext()) {
                String key=keys.next();if(key.equals("recovery")||key.equals("trash")||key.equals("sync_private")||key.equals("sync_recovery")||key.startsWith("draft_topic:"))throw new IllegalArgumentException("La copia contiene una clave reservada");
                SuiteValidation.metadata(key,meta.getJSONObject(key));
            }
            JSONObject timer=meta.optJSONObject("timer");
            if(timer!=null) {
                timer.remove("elapsedEnd");timer.remove("clockBoot");
                // A restored backup is not evidence of work performed since it was exported.
                long remaining=timer.optBoolean("running")?timer.optLong("end")-System.currentTimeMillis():timer.optLong("remaining",timer.getLong("duration")*60000);
                long duration=timer.getLong("duration")*60000;
                timer.put("running",false).put("remaining",remaining>0?Math.min(remaining,duration):duration).put("start",0).put("end",0);
            }
        }
        SQLiteDatabase db=helper.getWritableDatabase();db.beginTransaction();
        try {
            String previous=snapshot().toString();
            helper.importJson(root.toString());
            db.delete("suite_meta", "key=?", new String[]{"trash"});
            if(version>=3) {
                db.delete("suite_items",null,null);db.delete("suite_meta","key NOT GLOB ? AND key<>?",new String[]{"draft_topic:*","sync_private"});
                JSONArray records=root.getJSONArray("items");for(int i=0;i<records.length();i++)save(records.getJSONObject(i));
                JSONObject meta=root.getJSONObject("meta");Iterator<String> keys=meta.keys();
                while(keys.hasNext()){String key=keys.next();meta(key,meta.getJSONObject(key));}
            }
            SyncIdentity.pauseAfterRestore(this);
            meta("recovery",new JSONObject().put("backup",previous));db.setTransactionSuccessful();
        } finally {db.endTransaction();}
    }
    static void validateLegacy(JSONObject root) throws Exception {
        JSONArray topics=root.getJSONArray("topics");HashSet<Long> ids=new HashSet<>();
        for(int i=0;i<topics.length();i++) {
            JSONObject t=topics.getJSONObject(i);
            if(t.getLong("id")<=0||!ids.add(t.getLong("id"))||t.getString("title").trim().isEmpty())throw new IllegalArgumentException("Temas inválidos o duplicados");
            SuiteRecurrence.validateDate(t.getString("nextDue"));
            String intervals=t.optString("intervals","1,3,7,14,30,60,90,180");
            for(String part:intervals.split(",",-1)) {int n=Integer.parseInt(part.trim());if(n<1||n>36500)throw new IllegalArgumentException("Intervalo de repaso inválido");}
            SuiteValidation.integer(t,"step",0,1000000);SuiteValidation.integer(t,"completedCount",0,1000000000);
            SuiteValidation.integer(t,"reminderHour",0,23);SuiteValidation.integer(t,"reminderMinute",0,59);
        }
        JSONArray history=root.optJSONArray("history");HashSet<Long> historyIds=new HashSet<>();
        if(history!=null)for(int i=0;i<history.length();i++) {
            JSONObject h=history.getJSONObject(i);
            if(h.getLong("id")<=0||!historyIds.add(h.getLong("id"))||!ids.contains(h.getLong("topicId")))throw new IllegalArgumentException("Historial sin tema válido o duplicado");
            SuiteRecurrence.validateDate(h.getString("previousDue"));
            SuiteValidation.integer(h,"previousStep",0,1000000);SuiteValidation.integer(h,"previousActive",0,1);
        }
    }
}

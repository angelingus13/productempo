package com.memora.app;

import android.database.sqlite.SQLiteDatabase;
import org.json.*;
import java.util.Arrays;

/** Deleted items remain private to this installation, outside portable backups. */
final class SuiteTrash {
    static JSONObject list(SuiteStore store) throws Exception {
        JSONObject trash = store.metadata("trash");
        if (!trash.has("items")) trash.put("items", new JSONArray());
        return trash;
    }
    static void delete(SuiteStore store, String id) throws Exception {
        SQLiteDatabase db = store.helper.getWritableDatabase();
        db.beginTransaction();
        try {
            JSONObject item = store.item(id);
            if (item != null && Arrays.asList("task", "habit", "event").contains(item.getString("kind"))) {
                JSONObject trash = list(store);
                JSONArray entries = trash.getJSONArray("items");
                for (int i=0; i<entries.length(); i++)
                    if (entries.getJSONObject(i).getJSONObject("item").getString("id").equals(id))
                        throw new IllegalStateException("La papelera ya conserva un registro con ese identificador");
                if (entries.length() >= 100) throw new IllegalStateException("La papelera está llena. Recupera o elimina algún registro antes de continuar.");
                entries.put(new JSONObject().put("item", item).put("deletedAt", System.currentTimeMillis()));
                store.meta("trash", trash);
            }
            db.delete("suite_items", "id=?", new String[]{id});
            db.setTransactionSuccessful();
        } finally { db.endTransaction(); }
    }
    static JSONObject restore(SuiteStore store, String id) throws Exception { return change(store, id, true); }
    static void purge(SuiteStore store, String id) throws Exception { change(store, id, false); }
    private static JSONObject change(SuiteStore store, String id, boolean restore) throws Exception {
        SQLiteDatabase db = store.helper.getWritableDatabase();
        db.beginTransaction();
        try {
            JSONArray entries = list(store).getJSONArray("items"), remaining = new JSONArray();
            JSONObject found = null;
            for (int i=0; i<entries.length(); i++) {
                JSONObject entry = entries.getJSONObject(i);
                if (entry.getJSONObject("item").getString("id").equals(id)) found = entry.getJSONObject("item");
                else remaining.put(entry);
            }
            if (found == null) throw new IllegalArgumentException("El registro ya no está en la papelera");
            if (restore && found.getString("kind").equals("topic")) {
                TopicTrash.restore(store, found);
            } else if (restore) {
                if (store.item(id) != null) throw new IllegalStateException("Ya existe un registro con ese identificador. No se ha sustituido.");
                if (Arrays.asList("habit", "event").contains(found.getString("kind")))
                    found.put("alarm", SuiteRecurrence.nextAlarm(found, System.currentTimeMillis()));
                else if (found.optLong("alarm") <= System.currentTimeMillis()) found.put("alarm", 0);
                store.save(found);
            }
            store.meta("trash", new JSONObject().put("items", remaining));
            db.setTransactionSuccessful();
            return found;
        } finally { db.endTransaction(); }
    }
}

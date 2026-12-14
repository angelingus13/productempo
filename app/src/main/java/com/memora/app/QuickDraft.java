package com.memora.app;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONObject;

/** Separate from saved tasks and exports. A stable task ID makes save retries idempotent. */
final class QuickDraft {
    static synchronized JSONObject handle(Context context, JSONObject request) throws Exception {
        SharedPreferences prefs = context.getSharedPreferences("quick_draft", Context.MODE_PRIVATE);
        String operation = request.optString("operation", "read");
        if (operation.equals("read")) {
            return new JSONObject(prefs.getString("value", "{}"));
        }
        if (operation.equals("clear")) {
            if (!prefs.edit().remove("value").commit()) throw new Exception("No se pudo eliminar el borrador");
            return new JSONObject();
        }
        if (!operation.equals("write")) throw new IllegalArgumentException("Operación de borrador no válida");
        String title = request.getString("title"), date = request.getString("when"), id = request.getString("id");
        if (title.length() > 180 || !id.matches("quick-[a-zA-Z0-9-]{1,90}"))
            throw new IllegalArgumentException("Borrador no válido");
        if (!date.isEmpty()) SuiteRecurrence.at(date, "12:00");
        JSONObject draft = new JSONObject().put("title", title).put("when", date).put("id", id);
        if (!prefs.edit().putString("value", draft.toString()).commit())
            throw new Exception("No se pudo conservar el borrador");
        return draft;
    }
}

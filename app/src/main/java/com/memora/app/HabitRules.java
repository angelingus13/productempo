package com.memora.app;

import android.database.sqlite.SQLiteDatabase;
import org.json.*;
import java.util.*;

/** A baseline plus dated rule changes. Same-day edits replace only that day's rule. */
final class HabitRules {
    static JSONObject rule(JSONObject habit) throws Exception {
        TreeSet<String> days=new TreeSet<>(Arrays.asList(habit.getString("days").split(",")));
        return new JSONObject().put("start",habit.getString("start")).put("days",android.text.TextUtils.join(",",days))
            .put("target",habit.getDouble("target")).put("negative",habit.optBoolean("negative"))
            .put("unit",habit.optString("unit"));
    }
    static boolean same(JSONObject a,JSONObject b) throws Exception {return rule(a).toString().equals(rule(b).toString());}
    static void save(SuiteStore store,JSONObject habit,String today) throws Exception {
        SuiteRecurrence.validateDate(today);
        SQLiteDatabase db=store.helper.getWritableDatabase();db.beginTransaction();
        try {
            JSONObject old=store.item(habit.getString("id"));
            habit.remove("ruleHistory"); // History is owned by storage, never supplied by an editor.
            if(old!=null && old.optString("kind").equals("habit")) {
                JSONArray history=old.has("ruleHistory")?new JSONArray(old.getJSONArray("ruleHistory").toString()):null;
                if(!same(old,habit)) {
                    if(history==null)history=new JSONArray().put(rule(old).put("from",""));
                    String last=history.getJSONObject(history.length()-1).getString("from");
                    if(last.compareTo(today)>0)throw new IllegalStateException("La fecha del dispositivo es anterior al último cambio del hábito");
                    JSONObject current=rule(habit).put("from",today);
                    if(last.equals(today))history.put(history.length()-1,current);else history.put(current);
                }
                if(history!=null)habit.put("ruleHistory",history);
            }
            store.save(habit);db.setTransactionSuccessful();
        } finally {db.endTransaction();}
    }
    static void validate(JSONObject habit) throws Exception {
        if(!habit.has("ruleHistory"))return;
        JSONArray history=habit.getJSONArray("ruleHistory");
        if(history.length()<2 || history.length()>10000)throw new IllegalArgumentException("Historial de reglas inválido");
        String previous="";
        for(int i=0;i<history.length();i++) {
            JSONObject entry=history.getJSONObject(i);String from=entry.getString("from");
            if(i==0) {if(!from.isEmpty())throw new IllegalArgumentException("Falta la regla inicial");}
            else {SuiteRecurrence.validateDate(from);if(from.compareTo(previous)<=0)throw new IllegalArgumentException("Fechas de reglas desordenadas");}
            JSONObject check=new JSONObject(entry.toString());check.remove("ruleHistory");
            check.put("id","rule").put("kind","habit").put("title","Regla");
            if(!(entry.get("unit") instanceof String))throw new IllegalArgumentException("Unidad de regla inválida");
            // Reuses the same constraints; rule() deliberately omits history to avoid recursion.
            SuiteValidation.item(check);previous=from;
        }
        if(!same(habit,history.getJSONObject(history.length()-1)))throw new IllegalArgumentException("La regla actual no coincide con el historial");
    }
}

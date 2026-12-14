package com.memora.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.database.sqlite.SQLiteDatabase;
import org.json.*;
import java.util.Iterator;

/** Unfinished fields are private, separate from saved items and exported backups. */
final class EditorDrafts {
    static synchronized JSONObject handle(Context context, JSONObject request) throws Exception {
        SharedPreferences prefs=context.getSharedPreferences("editor_drafts",Context.MODE_PRIVATE);
        JSONObject all=new JSONObject(prefs.getString("values","{}"));
        String operation=request.optString("operation","list");
        if(operation.equals("list")) return new JSONObject().put("drafts",all);
        String id=request.getString("id");
        if(id.isEmpty() || id.length()>120) throw new IllegalArgumentException("Identificador no válido");
        if(operation.equals("clear")) all.remove(id);
        else if(operation.equals("write")) {
            JSONObject draft=request.getJSONObject("draft"), seed=draft.getJSONObject("seed");
            String kind=seed.getString("kind");
            if(!id.equals(seed.getString("id")) || !(kind.equals("task")||kind.equals("habit")||kind.equals("event")||kind.equals("topic")))
                throw new IllegalArgumentException("Tipo de borrador no válido");
            if(draft.toString().length()>100000 || draft.getJSONArray("fields").length()>100)
                throw new IllegalArgumentException("El borrador es demasiado grande");
            if(!draft.isNull("base") && !(kind.equals("topic") ? seed.getLong("topicId")==draft.getJSONObject("base").getLong("id") : id.equals(draft.getJSONObject("base").getString("id"))))
                throw new IllegalArgumentException("Origen de borrador no válido");
            if(!all.has(id) && all.length()>=30) throw new IllegalArgumentException("Tienes 30 borradores. Guarda o descarta alguno antes de crear otro.");
            all.put(id,draft);
            if(all.toString().length()>1000000) throw new IllegalArgumentException("Los borradores ocupan demasiado espacio");
        } else throw new IllegalArgumentException("Operación no válida");
        if(!prefs.edit().putString("values",all.toString()).commit()) throw new Exception("No se pudo conservar el cambio del borrador");
        if(operation.equals("clear") && id.startsWith("topic")) {
            SuiteStore store=new SuiteStore(context);
            try{store.helper.getWritableDatabase().delete("suite_meta","key=?",new String[]{"draft_topic:"+id});}finally{store.helper.close();}
        }
        return new JSONObject().put("ok",true);
    }

    static boolean equal(Object a,Object b) throws Exception {
        if(a==JSONObject.NULL) a=null;
        if(b==JSONObject.NULL) b=null;
        if(a==null || b==null) return a==b;
        if(a instanceof JSONObject && b instanceof JSONObject) {
            JSONObject x=(JSONObject)a,y=(JSONObject)b;
            if(x.length()!=y.length())return false;
            Iterator<String> keys=x.keys();
            while(keys.hasNext()){String key=keys.next();if(!y.has(key)||!equal(x.get(key),y.get(key)))return false;}
            return true;
        }
        if(a instanceof JSONArray && b instanceof JSONArray) {
            JSONArray x=(JSONArray)a,y=(JSONArray)b;
            if(x.length()!=y.length())return false;
            for(int i=0;i<x.length();i++)if(!equal(x.get(i),y.get(i)))return false;
            return true;
        }
        if(a instanceof Number && b instanceof Number)return Double.compare(((Number)a).doubleValue(),((Number)b).doubleValue())==0;
        return a.equals(b);
    }

    static void save(SuiteStore store,JSONObject item,Object expected) throws Exception {
        SQLiteDatabase db=store.helper.getWritableDatabase();db.beginTransaction();
        try {
            String kind=item.getString("kind");
            if(!(kind.equals("task")||kind.equals("habit")||kind.equals("event")))throw new IllegalArgumentException("Editor no válido");
            if(!equal(store.item(item.getString("id")),expected))
                throw new IllegalStateException("El original cambió o ya no existe. Tu borrador sigue aquí. Puedes revisar estos cambios como una copia nueva.");
            if(kind.equals("event"))item.put("alarm",SuiteRecurrence.nextAlarm(item,System.currentTimeMillis()));
            if(kind.equals("habit"))HabitRules.save(store,item,DateUtil.today());else store.save(item);
            db.setTransactionSuccessful();
        } finally {db.endTransaction();}
    }
}

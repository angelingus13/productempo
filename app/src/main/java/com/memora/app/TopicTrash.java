package com.memora.app;

import android.content.ContentValues;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import org.json.*;
import java.util.Iterator;

/** Exact SQLite rows preserve review history and undo information together. */
final class TopicTrash {
    static void delete(SuiteStore store, long id) throws Exception {
        SQLiteDatabase db=store.helper.getWritableDatabase(); db.beginTransaction();
        try {
            JSONArray topics=rows(db,"topics","id",id);
            if(topics.length()==0) {db.setTransactionSuccessful();return;}
            JSONObject trash=SuiteTrash.list(store);JSONArray entries=trash.getJSONArray("items");
            if(entries.length()>=100)throw new IllegalStateException("La papelera está llena. Recupera o elimina algún registro.");
            String trashId="topic:"+id;
            for(int i=0;i<entries.length();i++)if(entries.getJSONObject(i).getJSONObject("item").getString("id").equals(trashId))
                throw new IllegalStateException("Este identificador ya está en la papelera");
            JSONObject topic=topics.getJSONObject(0);
            JSONObject item=new JSONObject().put("id",trashId).put("kind","topic").put("title",topic.getString("title"))
                .put("topicRow",topic).put("historyRows",rows(db,"history","topic_id",id));
            entries.put(new JSONObject().put("item",item).put("deletedAt",System.currentTimeMillis()));
            store.meta("trash",trash);
            db.delete("history","topic_id=?",new String[]{String.valueOf(id)});
            db.delete("topics","id=?",new String[]{String.valueOf(id)});
            db.setTransactionSuccessful();
        } finally {db.endTransaction();}
    }
    // Caller owns a transaction; any ID conflict rolls back both rows and trash removal.
    static void restore(SuiteStore store, JSONObject item) throws Exception {
        SQLiteDatabase db=store.helper.getWritableDatabase();JSONObject topic=item.getJSONObject("topicRow");
        if(store.helper.getTopic(topic.getLong("id"))!=null)throw new IllegalStateException("Ya existe un tema con ese identificador");
        db.insertOrThrow("topics",null,values(topic));
        JSONArray history=item.getJSONArray("historyRows");
        for(int i=0;i<history.length();i++)db.insertOrThrow("history",null,values(history.getJSONObject(i)));
        if(!topic.isNull("category"))store.helper.addCategory(topic.getString("category"));
    }
    private static JSONArray rows(SQLiteDatabase db,String table,String column,long id) throws Exception {
        JSONArray result=new JSONArray();
        try(Cursor c=db.query(table,null,column+"=?",new String[]{String.valueOf(id)},null,null,"id ASC")) {
            while(c.moveToNext()) {
                JSONObject row=new JSONObject();
                for(int i=0;i<c.getColumnCount();i++)row.put(c.getColumnName(i),c.isNull(i)?JSONObject.NULL:
                    c.getType(i)==Cursor.FIELD_TYPE_INTEGER?c.getLong(i):c.getString(i));
                result.put(row);
            }
        }
        return result;
    }
    private static ContentValues values(JSONObject row) throws Exception {
        ContentValues values=new ContentValues();Iterator<String> keys=row.keys();
        while(keys.hasNext()) {
            String key=keys.next();Object value=row.get(key);
            if(value==JSONObject.NULL)values.putNull(key);
            else if(value instanceof Number)values.put(key,((Number)value).longValue());
            else values.put(key,value.toString());
        }
        return values;
    }
}

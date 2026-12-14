package com.memora.app;

import android.database.sqlite.SQLiteDatabase;
import org.json.*;

/** Topic fields and learning progress are checked and written in one transaction. */
final class TopicEdits {
    static JSONObject snapshot(Topic t) throws Exception {
        if(t==null)return null;
        return new JSONObject().put("id",t.id).put("title",t.title).put("category",t.category)
            .put("notes",t.notes).put("color",t.color).put("icon",t.icon).put("intervals",t.intervals)
            .put("step",t.step).put("nextDue",t.nextDue).put("reminderHour",t.reminderHour)
            .put("reminderMinute",t.reminderMinute).put("active",t.active)
            .put("completedCount",t.completedCount).put("createdAt",t.createdAt);
    }
    static IllegalStateException conflict(){return new IllegalStateException("El original cambió o ya no existe. Tu borrador sigue aquí. Puedes revisar estos cambios como una copia nueva.");}

    static JSONObject save(SuiteStore store,JSONObject request) throws Exception {
        JSONObject input=request.getJSONObject("item"),p=new JSONObject().put("id",input.optLong("id"));
        for(String field:new String[]{"title","category","notes","color","intervals","nextDue","time","active"})if(input.has(field))p.put(field,input.get(field));
        String token=request.getString("draftId");
        if(!token.matches("topic(?::[1-9][0-9]*|-new:[a-zA-Z0-9-]{1,90})"))throw new IllegalArgumentException("Borrador de tema no válido");
        String key="draft_topic:"+token;
        SQLiteDatabase db=store.helper.getWritableDatabase();db.beginTransaction();
        try {
            long id=p.optLong("id");
            if(id<0)throw new IllegalArgumentException("Tema no válido");
            if(id==0){
                if(!request.isNull("expected"))throw conflict();
                JSONObject receipt=store.metadata(key);
                if(receipt.has("result")){
                    JSONObject saved=receipt.getJSONObject("result");
                    if(!EditorDrafts.equal(receipt.getJSONObject("request"),p)||!EditorDrafts.equal(saved,snapshot(store.helper.getTopic(saved.getLong("id")))))throw conflict();
                    db.setTransactionSuccessful();return saved;
                }
            }
            Topic t=id>0?store.helper.getTopic(id):new Topic();
            if(id>0 && (t==null || !EditorDrafts.equal(snapshot(t),request.get("expected"))))throw conflict();
            String title=p.getString("title").trim();
            if(title.isEmpty()||title.length()>180)throw new IllegalArgumentException("Escribe un título de hasta 180 caracteres");
            String intervals=p.getString("intervals");
            for(String part:intervals.split(",",-1)){int n=Integer.parseInt(part.trim());if(n<1||n>36500)throw new IllegalArgumentException("Intervalo inválido");}
            String due=p.getString("nextDue"),time=p.getString("time");SuiteRecurrence.at(due,time);
            t.title=title;t.category=p.optString("category");t.notes=p.optString("notes");
            t.intervals=intervals;t.nextDue=due;t.color=p.optString("color","#a34830");t.active=p.optBoolean("active",true);
            t.reminderHour=Integer.parseInt(time.split(":")[0]);t.reminderMinute=Integer.parseInt(time.split(":")[1]);
            if(t.icon==null)t.icon="●";
            if(id>0)store.helper.updateTopic(t);else{
                t.id=store.helper.insertTopic(t);
                if(t.id<=0)throw new IllegalStateException("No se pudo guardar el tema");
            }
            JSONObject result=snapshot(store.helper.getTopic(t.id));
            if(id==0)store.meta(key,new JSONObject().put("request",p).put("result",result));
            db.setTransactionSuccessful();return result;
        }finally{db.endTransaction();}
    }
}

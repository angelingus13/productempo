package com.memora.app;

import android.database.sqlite.SQLiteDatabase;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.UUID;

/** Completing a recurring task and creating its successor is one durable operation. */
final class SuiteTasks {
    static void setCompleted(SuiteStore store,String id,boolean completed,long now) throws Exception {
        SQLiteDatabase db=store.helper.getWritableDatabase();db.beginTransaction();
        try {
            JSONObject task=store.item(id);
            if(task==null||!task.getString("kind").equals("task"))throw new IllegalArgumentException("Tarea no encontrada");
            if(task.optBoolean("done")==completed){db.setTransactionSuccessful();return;}
            task.put("done",completed).put("completed",completed?now:0);
            task.put("alarm",completed?0:SuiteRecurrence.nextAlarm(task,now));
            String rule=task.optString("repeat","none");
            if(completed&&!rule.equals("none")) {
                String nextId=task.optString("nextId");if(nextId.isEmpty())nextId=UUID.randomUUID().toString();
                task.put("nextId",nextId);
                if(store.item(nextId)==null) {
                    int anchor=task.optInt("anchor",Integer.parseInt(task.getString("date").substring(8)));
                    JSONObject next=new JSONObject(task.toString());
                    next.put("id",nextId).put("nextId","").put("done",false).put("completed",0).put("created",now).put("anchor",anchor);
                    next.put("date",SuiteRecurrence.nextDate(task.getString("date"),rule,anchor));
                    JSONArray subs=next.optJSONArray("subtasks");if(subs!=null)for(int i=0;i<subs.length();i++)subs.getJSONObject(i).put("done",false);
                    next.put("alarm",SuiteRecurrence.nextAlarm(next,now));store.save(next);
                }
            }
            store.save(task);db.setTransactionSuccessful();
        } finally {db.endTransaction();}
    }
}

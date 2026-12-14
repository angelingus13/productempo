package com.memora.app;

import android.database.sqlite.SQLiteDatabase;
import org.json.JSONObject;
import java.util.UUID;

/** Timer state and completed sessions commit together. No Android notification side effects here. */
final class SuiteTimer {
    static final class Result {
        final String notification;
        final JSONObject settings;
        Result(String notification,JSONObject settings){this.notification=notification;this.settings=settings;}
    }
    static Result update(SuiteStore store,String command,long now) throws Exception {
        if(!java.util.Arrays.asList("tick","start","pause","reset").contains(command))throw new IllegalArgumentException("Acción de temporizador inválida");
        SQLiteDatabase db=store.helper.getWritableDatabase();db.beginTransaction();
        try {
            JSONObject cfg=store.metadata("settings"),t=store.metadata("timer");
            if(t.length()==0&&command.equals("tick")){db.setTransactionSuccessful();return new Result(null,cfg);}
            if(t.length()==0)t.put("phase","work").put("duration",cfg.optInt("work",25)).put("remaining",cfg.optInt("work",25)*60000L).put("count",0).put("running",false).put("title","Enfoque libre");
            String message=null;
            if(t.optBoolean("running")&&t.getLong("end")<=now) {
                boolean work=t.optString("phase","work").equals("work");int count=t.optInt("count");
                if(work) {
                    count++;
                    String id=t.optString("sessionId","session-"+t.getLong("start"));
                    store.save(new JSONObject().put("id",id).put("kind","session").put("date",DateUtil.fromMillis(t.getLong("end")))
                        .put("taskId",t.optString("taskId")).put("minutes",t.getInt("duration")).put("project",t.optString("project")).put("tags",t.optString("tags"))
                        .put("title",t.optString("title","Enfoque")).put("ended",t.getLong("end")));
                }
                int duration=work?(count%cfg.optInt("cycles",4)==0?cfg.optInt("longBreak",15):cfg.optInt("shortBreak",5)):cfg.optInt("work",25);
                boolean auto=cfg.optBoolean("auto",false);
                t.put("phase",work?"break":"work").put("duration",duration).put("count",count).put("remaining",duration*60000L)
                    .put("start",auto?now:0).put("end",auto?now+duration*60000L:0).put("running",auto).put("sessionId",UUID.randomUUID().toString());
                message=work?"Sesión completada. Descansa.":"Descanso terminado. ¿Continuamos?";
            }
            if(command.equals("pause")&&t.optBoolean("running")) {
                t.put("remaining",Math.max(0,t.getLong("end")-now)).put("running",false);
            } else if(command.equals("start")&&!t.optBoolean("running")) {
                long remaining=t.optLong("remaining",t.getLong("duration")*60000);
                if(remaining<=0)remaining=t.getLong("duration")*60000;
                if(t.optLong("start")==0)t.put("start",now);
                if(!t.has("sessionId"))t.put("sessionId",UUID.randomUUID().toString());
                t.put("remaining",remaining).put("end",now+remaining).put("running",true);
            } else if(command.equals("reset")) {
                t.put("running",false).put("remaining",t.getLong("duration")*60000).put("start",0).put("end",0).put("sessionId",UUID.randomUUID().toString());
            }
            if(!command.equals("tick")||message!=null)store.meta("timer",t);
            db.setTransactionSuccessful();return new Result(message,cfg);
        } finally {db.endTransaction();}
    }
    static void configure(SuiteStore store,JSONObject t) throws Exception {
        SQLiteDatabase db=store.helper.getWritableDatabase();db.beginTransaction();
        try {
            JSONObject previous = store.metadata("timer");
            if(previous.optBoolean("running"))throw new IllegalStateException("Pausa la sesión antes de cambiarla");
            if(previous.optLong("start") > 0 && previous.optString("phase", "work").equals("work")
                && previous.optLong("remaining") < previous.optLong("duration") * 60000L)
                throw new IllegalStateException("Reanuda o reinicia la sesión pendiente antes de cambiarla");
            String taskId = t.optString("taskId");
            if(!taskId.isEmpty()) {
                JSONObject task = store.item(taskId);
                if(task == null || !task.optString("kind").equals("task"))
                    throw new IllegalArgumentException("La tarea vinculada ya no existe");
            }
            if(t.optBoolean("running"))throw new IllegalArgumentException("Usa el control de inicio para empezar");
            t.remove("elapsedEnd");t.remove("clockBoot");
            t.put("start",0).put("end",0).put("sessionId",UUID.randomUUID().toString());
            store.meta("timer",t);db.setTransactionSuccessful();
        } finally {db.endTransaction();}
    }
}

package com.memora.app;
import android.database.sqlite.SQLiteDatabase;
import org.json.JSONObject;

/** elapsedRealtime anchors survive process recreation, but never cross a device reboot. */
final class TimerClock {
    static SuiteTimer.Result update(SuiteStore store,String command,long wall,long elapsed,int boot) throws Exception {
        SQLiteDatabase db=store.helper.getWritableDatabase();db.beginTransaction();
        try {
            JSONObject before=store.metadata("timer");
            if(before.optBoolean("running") && before.has("elapsedEnd") && boot>=0 && before.optInt("clockBoot",-2)==boot) {
                long projected=wall+before.getLong("elapsedEnd")-elapsed;
                long shift=projected-before.getLong("end");
                if(shift!=0) {
                    before.put("end",Math.max(1,projected));
                    before.put("start",Math.max(0,before.optLong("start")+shift));
                    store.meta("timer",before);
                }
            }
            SuiteTimer.Result result=SuiteTimer.update(store,command,wall);
            JSONObject after=store.metadata("timer");
            if(after.optBoolean("running") && boot>=0) {
                if(!after.has("elapsedEnd") || after.optInt("clockBoot",-2)!=boot || command.equals("start")
                        || !after.optString("sessionId").equals(before.optString("sessionId"))) {
                    after.put("elapsedEnd",Math.max(0,elapsed+after.getLong("end")-wall)).put("clockBoot",boot);
                    store.meta("timer",after);
                }
            } else if(after.has("elapsedEnd") || after.has("clockBoot")) {
                after.remove("elapsedEnd");after.remove("clockBoot");store.meta("timer",after);
            }
            db.setTransactionSuccessful();return result;
        } finally {db.endTransaction();}
    }
}

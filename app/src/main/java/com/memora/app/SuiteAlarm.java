package com.memora.app;
import android.app.*;
import android.content.*;
import android.net.Uri;
import android.os.Build;
import org.json.*;

public class SuiteAlarm extends android.content.BroadcastReceiver {
 static PendingIntent pending(Context c,String id,String title) {
  Intent i=new Intent(c,SuiteAlarm.class).setData(Uri.parse("memora://alarm/"+Uri.encode(id))).putExtra("id",id).putExtra("title",title).putExtra("item_alarm",true);
  return PendingIntent.getBroadcast(c,0,i,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
 }
 static PendingIntent timerPending(Context c) {
  Intent i=new Intent(c,SuiteAlarm.class).setData(Uri.parse("memora://timer")).putExtra("id","timer").putExtra("title","Pomodoro");
  return PendingIntent.getBroadcast(c,0,i,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
 }
 static int bootCount(Context c) {return android.provider.Settings.Global.getInt(c.getContentResolver(),android.provider.Settings.Global.BOOT_COUNT,-1);}
 static void schedule(Context c,String id,String title,long when) {schedule(c,id,title,when,AlarmManager.RTC_WAKEUP,false);}
 static void schedule(Context c,String id,String title,long when,int clock) {
  schedule(c,id,title,when,clock,true);
 }
 private static void schedule(Context c,String id,String title,long when,int clock,boolean timer) {
  AlarmManager a=c.getSystemService(AlarmManager.class); PendingIntent p=timer?timerPending(c):pending(c,id,title);
  if(when<=0){a.cancel(p);p.cancel();return;}
  long current=clock==AlarmManager.ELAPSED_REALTIME_WAKEUP?android.os.SystemClock.elapsedRealtime():System.currentTimeMillis();
  try {if(Build.VERSION.SDK_INT<31||a.canScheduleExactAlarms()){a.setExactAndAllowWhileIdle(clock,Math.max(current+500,when),p);return;}} catch(SecurityException revoked) {android.util.Log.w("Suite","Exact alarm permission changed");}
  a.setAndAllowWhileIdle(clock,Math.max(current+500,when),p);
 }
 static void notify(Context c,String title,boolean sound,boolean vibrate) {
  NotificationManager nm=c.getSystemService(NotificationManager.class);
  String channel="suite_"+sound+"_"+vibrate;
  if(Build.VERSION.SDK_INT>=26){NotificationChannel ch=new NotificationChannel(channel,"Suite · "+(sound?"sonido":"silencio")+(vibrate?" y vibración":""),NotificationManager.IMPORTANCE_HIGH);if(!sound)ch.setSound(null,null);ch.enableVibration(vibrate);nm.createNotificationChannel(ch);}
  Notification.Builder b=Build.VERSION.SDK_INT>=26?new Notification.Builder(c,channel):new Notification.Builder(c);
  b.setSmallIcon(com.memora.app.R.drawable.ic_launcher).setContentTitle("Productempo").setContentText(title).setAutoCancel(true).setContentIntent(PendingIntent.getActivity(c,0,new Intent(c,SuiteActivity.class),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE));
  if(Build.VERSION.SDK_INT<26)b.setDefaults((sound?Notification.DEFAULT_SOUND:0)|(vibrate?Notification.DEFAULT_VIBRATE:0));
  try{nm.notify(title.hashCode(),b.build());}catch(SecurityException ignored){}
 }
 static synchronized void tick(Context c) {
  try { timerCommand(c,"tick"); } catch(Exception e) { android.util.Log.e("Suite","Timer transition failed"); }
 }
 static synchronized void timerCommand(Context c,String command) throws Exception {
  SuiteStore store=new SuiteStore(c);
  try {
   SuiteTimer.Result result=TimerClock.update(store,command,System.currentTimeMillis(),android.os.SystemClock.elapsedRealtime(),bootCount(c));
   syncTimer(c,store);
   if(result.notification!=null)notify(c,result.notification,result.settings.optBoolean("sound",true),result.settings.optBoolean("vibration",true));
  } finally {store.helper.close();}
 }
 static synchronized void configureTimer(Context c,SuiteStore store,JSONObject value) throws Exception {
  SuiteTimer.configure(store,value);syncTimer(c,store);
 }
 static void syncTimer(Context c,SuiteStore store) throws Exception {
  JSONObject timer=store.metadata("timer");
  if(timer.optBoolean("running")&&timer.has("elapsedEnd")&&timer.optInt("clockBoot",-2)==bootCount(c))
   schedule(c,"timer","Pomodoro",timer.getLong("elapsedEnd"),AlarmManager.ELAPSED_REALTIME_WAKEUP);
  else schedule(c,"timer","Pomodoro",timer.optBoolean("running")?timer.optLong("end"):0,AlarmManager.RTC_WAKEUP);
 }
 static synchronized void restore(Context c) {
  SuiteStore store=new SuiteStore(c);
  try {
   syncTimer(c,store);JSONArray items=store.reminders();
   for(int n=0;n<items.length();n++) {
    JSONObject item=items.getJSONObject(n);
    try {
     long time=SuiteRecurrence.nextAlarm(item,System.currentTimeMillis());
     if(time!=item.optLong("alarm")){item.put("alarm",time);store.save(item);}
     schedule(c,item.getString("id"),item.optString("title","Recordatorio"),time);
    } catch(Exception e) {android.util.Log.e("Suite","Reminder rejected");}
   }
  } catch(Exception e){android.util.Log.e("Suite","Restore alarms failed");}finally{store.helper.close();}
 }
 @Override public void onReceive(Context c,Intent i) {
  String id=i.getStringExtra("id");if("timer".equals(id)&&!i.getBooleanExtra("item_alarm",false)){tick(c);return;}if(id==null)return;
  SuiteStore store=new SuiteStore(c);
  try {
   JSONObject item=store.item(id);
   // Cancellation can race with delivery. Re-check the authoritative record before notifying.
   if(item==null||item.optBoolean("done")||item.optBoolean("archived")||item.optLong("alarm")<=0||item.optLong("alarm")>System.currentTimeMillis()+1000)return;
   notify(c,item.optString("title","Recordatorio"),true,true);
   long next=SuiteRecurrence.nextAlarm(item,System.currentTimeMillis());item.put("alarm",next);store.save(item);schedule(c,id,item.optString("title"),next);
  }catch(Exception e){android.util.Log.e("Suite","Reminder delivery failed");}finally{store.helper.close();}
 }
}

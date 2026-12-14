package com.memora.app;
import org.junit.*;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import org.json.*;
@RunWith(RobolectricTestRunner.class) @Config(sdk=28)
public class SuiteDataTest {
 Context context;
 @Before public void setup(){context=RuntimeEnvironment.getApplication();context.deleteDatabase("memora.db");}
 @Test public void migrationPreservesLegacyTopicsHistoryAndCategories() throws Exception {
  LegacyFixture old=new LegacyFixture(context);SQLiteDatabase db=old.getWritableDatabase();
  db.execSQL("INSERT INTO topics(id,title,category,intervals,next_due,created_at) VALUES(42,'Neurología','Medicina','1,3,7','2026-09-20',1234)");
  db.execSQL("INSERT INTO categories(name) VALUES('Medicina')");
  db.execSQL("INSERT INTO history(topic_id,completed_at,previous_step,previous_due) VALUES(42,1234,0,'2026-09-19')");old.close();
  SuiteStore store=new SuiteStore(context);JSONObject snapshot=store.snapshot();assertEquals(3,store.helper.getReadableDatabase().getVersion());assertEquals("Neurología",snapshot.getJSONArray("topics").getJSONObject(0).getString("title"));assertEquals(1,snapshot.getJSONArray("history").length());assertEquals("Medicina",snapshot.getJSONArray("categories").getString(0));assertEquals(0,snapshot.getJSONArray("items").length());store.helper.close();
 }
 @Test public void backupRoundTripAndInvalidImportAreAtomic() throws Exception {
  SuiteStore s=new SuiteStore(context);JSONObject task=new JSONObject().put("id","t1").put("kind","task").put("title","Leer");s.save(task);s.meta("settings",new JSONObject().put("theme","dark"));String backup=s.snapshot().toString();
  s.save(new JSONObject().put("id","t2").put("kind","task").put("title","Extra"));s.restore(backup);assertEquals(1,s.snapshot().getJSONArray("items").length());assertEquals("dark",s.snapshot().getJSONObject("meta").getJSONObject("settings").getString("theme"));
  JSONObject corrupt=new JSONObject(backup);corrupt.getJSONArray("items").put(new JSONObject().put("id","bad").put("kind","invalid"));try{s.restore(corrupt.toString());fail("Must reject invalid kind");}catch(Exception expected){}assertEquals(1,s.snapshot().getJSONArray("items").length());assertEquals("t1",s.snapshot().getJSONArray("items").getJSONObject(0).getString("id"));s.helper.close();
 }
 @Test public void legacyImportKeepsNewModules() throws Exception {
  SuiteStore s=new SuiteStore(context);s.save(new JSONObject().put("id","task").put("kind","task").put("title","Conservar"));JSONObject legacy=new JSONObject(s.helper.exportJson());s.restore(legacy.toString());assertEquals(1,s.snapshot().getJSONArray("items").length());s.helper.close();
 }
 @Test public void timerCompletionIsRecordedOnceAndBreakIsNotWork() throws Exception {
  SuiteStore s=new SuiteStore(context);s.meta("settings",new JSONObject().put("auto",false));s.meta("timer",new JSONObject().put("running",true).put("phase","work").put("start",1000).put("end",2000).put("duration",25).put("count",0));SuiteAlarm.tick(context);SuiteAlarm.tick(context);JSONObject result=s.snapshot();assertEquals(1,result.getJSONArray("items").length());JSONObject timer=result.getJSONObject("meta").getJSONObject("timer");assertEquals("break",timer.getString("phase"));assertFalse(timer.getBoolean("running"));timer.put("running",true).put("end",2000);s.meta("timer",timer);SuiteAlarm.tick(context);assertEquals(1,s.snapshot().getJSONArray("items").length());assertEquals("work",s.snapshot().getJSONObject("meta").getJSONObject("timer").getString("phase"));s.helper.close();
 }
 @Test public void monthlyReminderKeepsOriginalDay() throws Exception {
  JSONObject e=new JSONObject().put("kind","event").put("date","2026-01-31").put("start","10:00").put("repeat","monthly").put("reminder",10);
  assertEquals(SuiteRecurrence.at("2026-03-31","09:50"),SuiteRecurrence.nextAlarm(e,SuiteRecurrence.at("2026-03-01","00:00")));
  e.put("until","2026-02-28");assertEquals(0,SuiteRecurrence.nextAlarm(e,SuiteRecurrence.at("2026-03-01","00:00")));
 }
 @Test public void redesignedEditorPreservesProgressAndRejectsInvalidIntervals() throws Exception {
  org.robolectric.android.controller.ActivityController<SuiteActivity> controller=Robolectric.buildActivity(SuiteActivity.class).create();SuiteActivity activity=controller.get();
  JSONObject p=new JSONObject().put("title","Nuevo tema").put("category","Estudio").put("notes","Respuesta").put("intervals","1,3,7").put("nextDue","2026-10-20").put("time","18:30").put("active",true);
  activity.saveTopic(p);Topic topic=activity.store.helper.getAllActive().get(0);assertEquals("Nuevo tema",topic.title);topic.step=2;topic.completedCount=5;activity.store.helper.updateTopic(topic);
  p.put("id",topic.id).put("title","Tema editado");activity.saveTopic(p);Topic edited=activity.store.helper.getTopic(topic.id);assertEquals(2,edited.step);assertEquals(5,edited.completedCount);assertEquals(18,edited.reminderHour);assertEquals(30,edited.reminderMinute);
  p.put("intervals","1,0,7");try{activity.saveTopic(p);fail("Invalid interval must be rejected");}catch(Exception expected){}assertEquals("1,3,7",activity.store.helper.getTopic(topic.id).intervals);controller.destroy();
 }
}

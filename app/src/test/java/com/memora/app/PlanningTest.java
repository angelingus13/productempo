package com.memora.app;
import android.content.Context;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;
@RunWith(RobolectricTestRunner.class) @Config(sdk=28)
public class PlanningTest {
 Context context;
 @Before public void setup(){context=RuntimeEnvironment.getApplication();context.deleteDatabase("memora.db");}
 JSONObject plan() throws Exception {return new JSONObject().put("id","plan-day-2026-09-20").put("kind","plan").put("scope","day").put("date","2026-09-20").put("priorities",new JSONArray().put("task-id")).put("goals",new JSONArray()).put("wins","Nota personal").put("next","");}
 @Test public void plansRoundTripInCurrentBackup() throws Exception {
  SuiteStore s=new SuiteStore(context);try{s.save(plan());JSONObject backup=s.snapshot();assertEquals(6,backup.getInt("version"));s.restore(backup.toString());assertEquals("Nota personal",s.item("plan-day-2026-09-20").getString("wins"));assertEquals("task-id",s.item("plan-day-2026-09-20").getJSONArray("priorities").getString(0));}finally{s.helper.close();}
 }
 @Test public void invalidImportedPlanDoesNotReplaceExistingData() throws Exception {
  SuiteStore s=new SuiteStore(context);try{s.save(plan());JSONObject backup=s.snapshot();backup.getJSONArray("items").getJSONObject(0).put("priorities",new JSONArray().put("a").put("b").put("c").put("d"));try{s.restore(backup.toString());fail("Four priorities accepted");}catch(IllegalArgumentException expected){}assertEquals("Nota personal",s.item("plan-day-2026-09-20").getString("wins"));}finally{s.helper.close();}
 }
 @Test public void olderVersionThreeBackupStillImports() throws Exception {
  SuiteStore s=new SuiteStore(context);try{JSONObject old=s.snapshot().put("version",3);old.getJSONArray("items").put(new JSONObject().put("id","t").put("kind","task").put("title","Antigua"));s.restore(old.toString());assertEquals("Antigua",s.item("t").getString("title"));}finally{s.helper.close();}
 }
}

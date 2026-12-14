package com.memora.app;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;
@RunWith(RobolectricTestRunner.class) @Config(sdk=28)
public class PlusToolsTest {
 SuiteStore s;
 @Before public void setup(){RuntimeEnvironment.getApplication().deleteDatabase("memora.db");s=new SuiteStore(RuntimeEnvironment.getApplication());}
 @After public void close(){s.helper.close();}
 JSONObject task(String id)throws Exception{return new JSONObject().put("id",id).put("kind","task").put("title",id);}
 JSONObject request()throws Exception{return new JSONObject().put("date","2026-09-22").put("start","09:00").put("end","12:00").put("gap",5).put("tasks",new JSONArray().put(new JSONObject().put("id","a").put("minutes",30)));}
 long now(){return SuiteRecurrence.at("2026-09-21","08:00");}
 JSONObject event()throws Exception{return new JSONObject().put("id","e").put("kind","event").put("title","Ocupado").put("date","2026-09-01").put("start","09:00").put("end","10:00").put("repeat","daily").put("reminder",-1);}
 @Test public void plannerAvoidsRecurringEventAndDuplicateBookings()throws Exception{s.save(task("a"));s.save(event());JSONObject r=request(),p=PlusTools.propose(s,r,now());assertEquals("10:05",p.getJSONArray("blocks").getJSONObject(0).getString("start"));r.put("preview",p.getJSONArray("blocks"));assertEquals(1,PlusTools.apply(s,r,now()));assertEquals(0,PlusTools.propose(s,r,now()).getJSONArray("blocks").length());}
 @Test public void staleProposalCannotOverwriteChangedCalendar()throws Exception{s.save(task("a"));JSONObject r=request().put("preview",PlusTools.propose(s,request(),now()).getJSONArray("blocks"));s.save(event());try{PlusTools.apply(s,r,now());fail();}catch(IllegalStateException expected){}assertNull(s.item("plusblock-2026-09-22-a"));}
 @Test public void batchesRollBackOnWriteFailure()throws Exception{s.save(task("a"));s.save(task("b"));JSONObject r=request();r.getJSONArray("tasks").put(new JSONObject().put("id","b").put("minutes",30));r.put("preview",PlusTools.propose(s,r,now()).getJSONArray("blocks"));s.helper.getWritableDatabase().execSQL("CREATE TRIGGER reject_block BEFORE INSERT ON suite_items WHEN NEW.id='plusblock-2026-09-22-b' BEGIN SELECT RAISE(ABORT,'fail'); END");try{PlusTools.apply(s,r,now());fail();}catch(android.database.sqlite.SQLiteException expected){}assertNull(s.item("plusblock-2026-09-22-a"));}
 @Test public void templateRetryDoesNotDuplicateTasks()throws Exception{s.save(new JSONObject().put("id","t").put("kind","template").put("title","Preparar").put("steps",new JSONArray().put("Leer").put("Practicar")));JSONObject r=new JSONObject().put("id","t").put("date","2026-09-22").put("token","unique-batch-1");assertEquals(2,PlusTools.instantiate(s,r));assertEquals(0,PlusTools.instantiate(s,r));assertEquals(3,s.snapshot().getJSONArray("items").length());}
 @Test public void reportSeparatesAdjacentPeriodsAndExcludesFuture()throws Exception{for(String date:new String[]{"2026-09-08","2026-09-15","2026-09-21","2026-09-22"})s.save(new JSONObject().put("id",date).put("kind","session").put("date",date).put("minutes",25).put("ended",1));JSONObject r=PlusTools.report(s,"2026-09-21");assertEquals(50,r.getInt("current"));assertEquals(25,r.getInt("previous"));assertEquals(2,r.getInt("sessions"));}
 @Test public void releaseCannotUseDevelopmentPreview(){assertFalse(PlusBilling.access(false,false,true));assertTrue(PlusBilling.access(true,false,true));assertTrue(PlusBilling.access(false,true,false));assertFalse(PlusBilling.access(true,false,false));}
 @Test public void purchaseSignatureRejectsTampering()throws Exception{java.security.KeyPairGenerator g=java.security.KeyPairGenerator.getInstance("RSA");g.initialize(2048);java.security.KeyPair pair=g.generateKeyPair();String payload="purchase-data";java.security.Signature signer=java.security.Signature.getInstance("SHA1withRSA");signer.initSign(pair.getPrivate());signer.update(payload.getBytes(java.nio.charset.StandardCharsets.UTF_8));String key=android.util.Base64.encodeToString(pair.getPublic().getEncoded(),android.util.Base64.NO_WRAP),signature=android.util.Base64.encodeToString(signer.sign(),android.util.Base64.NO_WRAP);assertTrue(PlusBilling.verify(key,payload,signature));assertFalse(PlusBilling.verify(key,payload+"tampered",signature));assertFalse(PlusBilling.verify("",payload,signature));}
 @Test public void tooLargeTaskDoesNotStealSpaceFromSmallerTask()throws Exception{s.save(task("a"));s.save(task("b"));s.save(event().put("start","10:00").put("end","12:00"));JSONObject r=request();r.getJSONArray("tasks").getJSONObject(0).put("minutes",100);r.getJSONArray("tasks").put(new JSONObject().put("id","b").put("minutes",30));JSONObject p=PlusTools.propose(s,r,now());assertEquals(1,p.getJSONArray("blocks").length());assertEquals("09:00",p.getJSONArray("blocks").getJSONObject(0).getString("start"));}
 @Test public void signedPendingOrWrongPackageCannotUnlockPlus()throws Exception{
  java.security.KeyPairGenerator g=java.security.KeyPairGenerator.getInstance("RSA");g.initialize(2048);java.security.KeyPair pair=g.generateKeyPair();String key=android.util.Base64.encodeToString(pair.getPublic().getEncoded(),android.util.Base64.NO_WRAP);
  for(int state:new int[]{0,4}){
   String data=new JSONObject().put("productId",PlusBilling.PRODUCT).put("packageName","com.memora.app").put("purchaseState",state).put("purchaseToken","test-token").toString();
   java.security.Signature signer=java.security.Signature.getInstance("SHA1withRSA");signer.initSign(pair.getPrivate());signer.update(data.getBytes(java.nio.charset.StandardCharsets.UTF_8));
   com.android.billingclient.api.Purchase p=new com.android.billingclient.api.Purchase(data,android.util.Base64.encodeToString(signer.sign(),android.util.Base64.NO_WRAP));
   assertEquals(state==0,PlusBilling.validReceipt(p,key,"com.memora.app"));assertFalse(PlusBilling.validReceipt(p,key,"other.app"));
  }
 }
}

package com.memora.app;
import android.content.Context;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class) @Config(sdk=28)
public class SuiteTrashTest {
    SuiteStore store;
    @Before public void setup() throws Exception {
        Context context=RuntimeEnvironment.getApplication(); context.deleteDatabase("memora.db"); store=new SuiteStore(context);
        store.save(task("Original"));
    }
    @After public void close(){store.helper.close();}
    JSONObject task(String title) throws Exception {return new JSONObject().put("id","t").put("kind","task").put("title",title).put("notes","Notas");}
    @Test public void deletionAndRecoveryPreserveData() throws Exception {
        SuiteTrash.delete(store,"t"); assertNull(store.item("t"));
        assertEquals(1,SuiteTrash.list(store).getJSONArray("items").length());
        SuiteTrash.restore(store,"t"); assertEquals("Notas",store.item("t").getString("notes"));
        assertEquals(0,SuiteTrash.list(store).getJSONArray("items").length());
    }
    @Test public void failedTrashWriteDoesNotDeleteLiveItem() throws Exception {
        store.helper.getWritableDatabase().execSQL("CREATE TRIGGER fail_trash BEFORE INSERT ON suite_meta WHEN NEW.key='trash' BEGIN SELECT RAISE(ABORT,'full'); END");
        try {SuiteTrash.delete(store,"t");fail();}catch(android.database.SQLException expected){}
        assertEquals("Original",store.item("t").getString("title"));
    }
    @Test public void recoveryNeverOverwritesAndRepeatedDeleteNeverLosesEarlierCopy() throws Exception {
        SuiteTrash.delete(store,"t");store.save(task("Nueva"));
        try {SuiteTrash.restore(store,"t");fail();}catch(IllegalStateException expected){}
        try {SuiteTrash.delete(store,"t");fail();}catch(IllegalStateException expected){}
        assertEquals("Nueva",store.item("t").getString("title"));
        assertEquals("Original",SuiteTrash.list(store).getJSONArray("items").getJSONObject(0).getJSONObject("item").getString("title"));
    }
    @Test public void trashIsNotExportedAndRestoreClearsLocalTrash() throws Exception {
        SuiteTrash.delete(store,"t");JSONObject backup=store.snapshot();assertFalse(backup.getJSONObject("meta").has("trash"));
        store.restore(backup.toString());assertEquals(0,SuiteTrash.list(store).getJSONArray("items").length());
    }
    @Test public void backupCannotInjectTrash() throws Exception {
        JSONObject backup=store.snapshot();backup.getJSONObject("meta").put("trash",new JSONObject());
        try {store.restore(backup.toString());fail();}catch(IllegalArgumentException expected){}
        assertNotNull(store.item("t"));
    }
    @Test public void purgeCannotRemoveConflictingLiveRecord() throws Exception {
        SuiteTrash.delete(store,"t");store.save(task("Nueva"));SuiteTrash.purge(store,"t");
        assertEquals("Nueva",store.item("t").getString("title"));
        assertEquals(0,SuiteTrash.list(store).getJSONArray("items").length());
    }
    @Test public void restoringRecurringEventComputesFutureAlarm() throws Exception {
        store.save(new JSONObject().put("id","event").put("kind","event").put("title","Rutina")
            .put("date","2020-01-01").put("start","10:00").put("end","11:00").put("repeat","daily").put("reminder",0));
        SuiteTrash.delete(store,"event"); SuiteTrash.restore(store,"event");
        assertTrue(store.item("event").getLong("alarm")>System.currentTimeMillis());
    }
    @Test public void restoringTaskNeverReplaysPastAlarm() throws Exception {
        store.save(task("Aviso pasado").put("alarm",1));
        SuiteTrash.delete(store,"t"); SuiteTrash.restore(store,"t");
        assertEquals(0,store.item("t").getLong("alarm"));
    }
}

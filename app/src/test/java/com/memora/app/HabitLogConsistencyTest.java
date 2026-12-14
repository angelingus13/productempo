package com.memora.app;
import android.content.Context;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class) @Config(sdk=28)
public class HabitLogConsistencyTest {
    SuiteStore store;
    @Before public void setup(){Context c=RuntimeEnvironment.getApplication();c.deleteDatabase("memora.db");store=new SuiteStore(c);}
    @After public void close(){store.helper.close();}
    JSONObject log(String id,double value) throws Exception {return new JSONObject().put("id",id).put("kind","log").put("habit","habit-a").put("date","2026-09-21").put("value",value);}
    @Test public void ambiguousBackupIsRejectedWithoutChangingCurrentData() throws Exception {
        store.save(log("old",1));JSONObject backup=store.snapshot();backup.getJSONArray("items").put(log("duplicate",0));
        try{store.restore(backup.toString());fail();}catch(IllegalArgumentException expected){}
        assertEquals(1,store.item("old").getDouble("value"),0);assertNull(store.item("duplicate"));
    }
    @Test public void dailyCorrectionReplacesOldIdsButKeepsOtherDaysAndHabits() throws Exception {
        store.save(log("old",1));store.save(log("duplicate",2));
        store.save(log("other-day",3).put("date","2026-09-20"));store.save(log("other-habit",4).put("habit","habit-b"));
        store.saveHabitLog(log("current",0));
        assertNull(store.item("old"));assertNull(store.item("duplicate"));
        assertEquals(0,store.item("current").getDouble("value"),0);assertNotNull(store.item("other-day"));assertNotNull(store.item("other-habit"));
    }
    @Test public void failedCorrectionPreservesPreviousRecords() throws Exception {
        store.save(log("old",1));store.helper.getWritableDatabase().execSQL("CREATE TRIGGER reject_log BEFORE INSERT ON suite_items WHEN NEW.id='current' BEGIN SELECT RAISE(ABORT,'failed'); END");
        try{store.saveHabitLog(log("current",0));fail();}catch(android.database.SQLException expected){}
        assertEquals(1,store.item("old").getDouble("value"),0);assertNull(store.item("current"));
    }
}

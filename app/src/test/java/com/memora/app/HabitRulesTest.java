package com.memora.app;
import android.content.Context;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class) @Config(sdk=28)
public class HabitRulesTest {
    SuiteStore store;
    @Before public void setup() throws Exception {Context c=RuntimeEnvironment.getApplication();c.deleteDatabase("memora.db");store=new SuiteStore(c);store.save(habit(1));}
    @After public void close(){store.helper.close();}
    JSONObject habit(double target) throws Exception {return new JSONObject().put("id","h").put("kind","habit").put("title","Leer").put("target",target).put("days","1,2,3,4,5").put("negative",false).put("unit","páginas").put("start","2026-01-01");}
    @Test public void firstChangeKeepsBaselineAndSameDayEditsReplaceOnlyToday() throws Exception {
        HabitRules.save(store,habit(5),"2026-09-21");HabitRules.save(store,habit(10),"2026-09-21");
        JSONArray history=store.item("h").getJSONArray("ruleHistory");assertEquals(2,history.length());
        assertEquals(1,history.getJSONObject(0).getDouble("target"),0);assertEquals(10,history.getJSONObject(1).getDouble("target"),0);
        HabitRules.save(store,habit(20),"2026-09-22");assertEquals(3,store.item("h").getJSONArray("ruleHistory").length());
    }
    @Test public void titleOnlyChangesKeepHistoryAndIgnoreEditorHistory() throws Exception {
        HabitRules.save(store,habit(5),"2026-09-21");String history=store.item("h").getJSONArray("ruleHistory").toString();
        HabitRules.save(store,habit(5).put("title","Lectura").put("ruleHistory",new JSONArray()),"2026-09-22");
        assertEquals(history,store.item("h").getJSONArray("ruleHistory").toString());
    }
    @Test public void historiesRoundTripInVersionSixAndOldVersionFiveImports() throws Exception {
        HabitRules.save(store,habit(5),"2026-09-21");JSONObject backup=store.snapshot();assertEquals(6,backup.getInt("version"));
        String history=store.item("h").getJSONArray("ruleHistory").toString();store.restore(backup.toString());
        assertEquals(history,store.item("h").getJSONArray("ruleHistory").toString());
        backup.put("version",5);backup.getJSONArray("items").getJSONObject(0).remove("ruleHistory");store.restore(backup.toString());assertFalse(store.item("h").has("ruleHistory"));
    }
    @Test public void malformedHistoryCannotReplaceCurrentData() throws Exception {
        HabitRules.save(store,habit(5),"2026-09-21");JSONObject backup=store.snapshot();
        backup.getJSONArray("items").getJSONObject(0).getJSONArray("ruleHistory").getJSONObject(1).put("target","bad");
        try{store.restore(backup.toString());fail();}catch(IllegalArgumentException expected){}
        assertEquals(5,store.item("h").getDouble("target"),0);
    }
    @Test public void backwardDatedEditDoesNotEraseNewerRules() throws Exception {
        HabitRules.save(store,habit(5),"2026-09-22");
        try{HabitRules.save(store,habit(8),"2026-09-21");fail();}catch(IllegalStateException expected){}
        assertEquals(5,store.item("h").getDouble("target"),0);
    }
}

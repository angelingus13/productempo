package com.memora.app;
import android.content.*;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class) @Config(sdk=28)
public class TopicTrashTest {
    SuiteStore store;long id;
    @Before public void setup() throws Exception {
        Context c=RuntimeEnvironment.getApplication();c.deleteDatabase("memora.db");store=new SuiteStore(c);
        Topic t=new Topic();t.title="Biología";t.category="Ciencias";t.notes="Membranas";t.intervals="1,3,7";t.nextDue="2026-09-21";t.active=true;t.createdAt=1;
        id=store.helper.insertTopic(t);store.helper.complete(id);
    }
    @After public void close(){store.helper.close();}
    @Test public void topicAndReviewHistoryRecoverExactlyAndUndoWorks() throws Exception {
        JSONObject before=new JSONObject(store.helper.exportJson());
        store.helper.deleteTopic(id);assertNull(store.helper.getTopic(id));assertEquals(0,store.helper.countHistory());
        SuiteTrash.restore(store,"topic:"+id);
        JSONObject after=new JSONObject(store.helper.exportJson());
        assertEquals(before.getJSONArray("topics").toString(),after.getJSONArray("topics").toString());
        assertEquals(before.getJSONArray("history").toString(),after.getJSONArray("history").toString());
        assertNotNull(store.helper.undoLastCompletion());assertEquals(0,store.helper.countHistory());
    }
    @Test public void deleteFailureKeepsTopicAndHistory() throws Exception {
        store.helper.getWritableDatabase().execSQL("CREATE TRIGGER reject_topic_delete BEFORE DELETE ON topics BEGIN SELECT RAISE(ABORT,'failed'); END");
        try{store.helper.deleteTopic(id);fail();}catch(android.database.SQLException expected){}
        assertNotNull(store.helper.getTopic(id));assertEquals(1,store.helper.countHistory());
        assertEquals(0,SuiteTrash.list(store).getJSONArray("items").length());
    }
    @Test public void historyConflictRollsBackTopicRecovery() throws Exception {
        JSONObject history=new JSONObject(store.helper.exportJson()).getJSONArray("history").getJSONObject(0);
        store.helper.deleteTopic(id);
        ContentValues values=new ContentValues();values.put("id",history.getLong("id"));values.put("topic_id",999);values.put("completed_at",1);values.put("previous_step",0);values.put("previous_due","2026-01-01");
        store.helper.getWritableDatabase().insertOrThrow("history",null,values);
        try{SuiteTrash.restore(store,"topic:"+id);fail();}catch(android.database.SQLException expected){}
        assertNull(store.helper.getTopic(id));assertEquals(1,SuiteTrash.list(store).getJSONArray("items").length());
    }
    @Test public void permanentDeletionClearsOnlyTrash() throws Exception {
        store.helper.deleteTopic(id);SuiteTrash.purge(store,"topic:"+id);
        assertNull(store.helper.getTopic(id));assertEquals(0,store.helper.countHistory());
        assertEquals(0,SuiteTrash.list(store).getJSONArray("items").length());
    }
}

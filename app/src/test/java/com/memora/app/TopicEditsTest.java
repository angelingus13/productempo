package com.memora.app;
import android.content.Context;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class) @Config(sdk=28)
public class TopicEditsTest {
    Context context;SuiteStore store;
    @Before public void setup(){context=RuntimeEnvironment.getApplication();context.deleteDatabase("memora.db");store=new SuiteStore(context);context.getSharedPreferences("editor_drafts",0).edit().clear().commit();}
    @After public void close(){store.helper.close();}
    JSONObject create()throws Exception{return new JSONObject().put("draftId","topic-new:test").put("expected",JSONObject.NULL).put("item",new JSONObject().put("id",0).put("title","Aprender memoria").put("notes","Notas 🎯").put("category","Estudio").put("color","#a34830").put("intervals","1,3,7").put("nextDue","2026-09-23").put("time","18:00").put("active",true));}
    JSONObject edit(JSONObject original)throws Exception{
        JSONObject p=create().getJSONObject("item");p.put("id",original.getLong("id")).put("title","Título editado");
        return new JSONObject().put("draftId","topic:"+original.getLong("id")).put("expected",original).put("item",p);
    }
    @Test public void creationRetrySurvivesNewHelperAndDoesNotDuplicate()throws Exception{
        JSONObject first=TopicEdits.save(store,create());store.helper.close();store=new SuiteStore(context);
        JSONObject retry=create();retry.getJSONObject("item").put("draftId","extra-ui-field").put("kind","topic");
        assertEquals(first.getLong("id"),TopicEdits.save(store,retry).getLong("id"));
        assertEquals(1,store.snapshot().getJSONArray("topics").length());
        assertEquals(0,store.snapshot().getJSONArray("history").length());
        assertFalse(store.snapshot().getJSONObject("meta").has("draft_topic:topic-new:test"));
    }
    @Test public void staleEditCannotUndoCompletedReview()throws Exception{
        JSONObject before=TopicEdits.save(store,create());store.helper.complete(before.getLong("id"));
        try{TopicEdits.save(store,edit(before));fail();}catch(IllegalStateException expected){}
        assertEquals(1,store.helper.getTopic(before.getLong("id")).completedCount);
        assertEquals(1,store.snapshot().getJSONArray("history").length());
        JSONObject current=TopicEdits.snapshot(store.helper.getTopic(before.getLong("id")));
        JSONObject saved=TopicEdits.save(store,edit(current));assertEquals(1,saved.getInt("completedCount"));
    }
    @Test public void deletedTopicAndChangedCreationRetryCannotBeOverwritten()throws Exception{
        JSONObject before=TopicEdits.save(store,create());store.helper.deleteTopic(before.getLong("id"));
        try{TopicEdits.save(store,edit(before));fail();}catch(IllegalStateException expected){}
        try{TopicEdits.save(store,create());fail();}catch(IllegalStateException expected){}
        assertEquals(0,store.snapshot().getJSONArray("topics").length());
    }
    @Test public void importKeepsReceiptAndRejectsForgedReceipt()throws Exception{
        String empty=store.snapshot().toString();TopicEdits.save(store,create());store.restore(empty);
        try{TopicEdits.save(store,create());fail();}catch(IllegalStateException expected){}
        JSONObject forged=new JSONObject(empty);forged.getJSONObject("meta").put("draft_topic:topic-new:test",new JSONObject());
        try{store.restore(forged.toString());fail();}catch(IllegalArgumentException expected){}
        assertEquals(0,store.snapshot().getJSONArray("topics").length());
    }
    @Test public void validationFailureDoesNotCreateTopicCategoryOrReceipt()throws Exception{
        JSONObject bad=create();bad.getJSONObject("item").put("time","25:00");
        try{TopicEdits.save(store,bad);fail();}catch(IllegalArgumentException expected){}
        assertEquals(0,store.snapshot().getJSONArray("topics").length());
        assertFalse(store.helper.getCategories().contains("Estudio"));
        assertEquals(0,store.metadata("draft_topic:topic-new:test").length());
    }
    @Test public void clearRemovesDraftAndPrivateReceiptWithoutDeletingTopic()throws Exception{
        JSONObject saved=TopicEdits.save(store,create());
        EditorDrafts.handle(context,new JSONObject().put("operation","write").put("id","topic-new:test").put("draft",new JSONObject().put("base",JSONObject.NULL).put("seed",new JSONObject().put("id","topic-new:test").put("kind","topic").put("topicId",0)).put("fields",new JSONArray())));
        assertTrue(EditorDrafts.handle(context,new JSONObject()).getJSONObject("drafts").has("topic-new:test"));
        EditorDrafts.handle(context,new JSONObject().put("operation","clear").put("id","topic-new:test"));
        assertEquals(0,store.metadata("draft_topic:topic-new:test").length());assertNotNull(store.helper.getTopic(saved.getLong("id")));
    }
}

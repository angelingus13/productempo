package com.memora.app;
import android.content.Context;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class) @Config(sdk=28)
public class EditorDraftsTest {
    Context context; SuiteStore store;
    @Before public void setup(){context=RuntimeEnvironment.getApplication();context.deleteDatabase("memora.db");store=new SuiteStore(context);context.getSharedPreferences("editor_drafts",0).edit().clear().commit();}
    @After public void close(){store.helper.close();}
    JSONObject item(String id)throws Exception{return new JSONObject().put("id",id).put("kind","task").put("title","Idea");}
    JSONObject request(String id)throws Exception{return new JSONObject().put("operation","write").put("id",id).put("draft",new JSONObject().put("seed",item(id)).put("base",JSONObject.NULL).put("fields",new JSONArray("[[\"notes\",\"Sin terminar 🎯\"]]")));}
    @Test public void draftsSurviveReadAreSeparateAndCanBeDiscarded()throws Exception{
        EditorDrafts.handle(context,request("one"));EditorDrafts.handle(context,request("two"));
        assertEquals(2,EditorDrafts.handle(context,new JSONObject()).getJSONObject("drafts").length());
        assertEquals(0,store.snapshot().getJSONArray("items").length());
        assertFalse(store.snapshot().toString().contains("Sin terminar"));
        EditorDrafts.handle(context,new JSONObject().put("operation","clear").put("id","one"));
        assertTrue(EditorDrafts.handle(context,new JSONObject()).getJSONObject("drafts").has("two"));
    }
    @Test public void capacityDoesNotEvictEarlierWorkAndAllowsUpdates()throws Exception{
        for(int i=0;i<30;i++)EditorDrafts.handle(context,request("draft"+i));
        try{EditorDrafts.handle(context,request("extra"));fail();}catch(IllegalArgumentException expected){}
        EditorDrafts.handle(context,request("draft0"));
        assertEquals(30,EditorDrafts.handle(context,new JSONObject()).getJSONObject("drafts").length());
    }
    @Test public void oversizeWritePreservesEarlierFields()throws Exception{
        EditorDrafts.handle(context,request("one"));JSONObject bad=request("one");bad.getJSONObject("draft").put("padding",new String(new char[100001]));
        try{EditorDrafts.handle(context,bad);fail();}catch(IllegalArgumentException expected){}
        assertFalse(EditorDrafts.handle(context,new JSONObject()).getJSONObject("drafts").getJSONObject("one").has("padding"));
    }
    @Test public void staleDraftCannotOverwriteNewerOrDeletedItem()throws Exception{
        JSONObject original=item("one");store.save(original);store.save(item("one").put("done",true));
        try{EditorDrafts.save(store,item("one").put("title","Old edit"),original);fail();}catch(IllegalStateException expected){}
        assertTrue(store.item("one").getBoolean("done"));
        store.helper.getWritableDatabase().delete("suite_items","id=?",new String[]{"one"});
        try{EditorDrafts.save(store,item("one"),original);fail();}catch(IllegalStateException expected){}
        assertNull(store.item("one"));
    }
    @Test public void newItemCannotOverwriteExistingIdentityAndValidEditWorks()throws Exception{
        EditorDrafts.save(store,item("one"),JSONObject.NULL);
        try{EditorDrafts.save(store,item("one"),JSONObject.NULL);fail();}catch(IllegalStateException expected){}
        JSONObject reordered=new JSONObject("{\"title\":\"Idea\",\"kind\":\"task\",\"id\":\"one\"}");
        reordered.put("priority",2).put("subtasks",new JSONArray());
        EditorDrafts.save(store,item("one").put("title","Changed"),reordered);
        assertEquals("Changed",store.item("one").getString("title"));
    }
    @Test public void invalidItemRollsBackOriginal()throws Exception{
        JSONObject original=item("one");store.save(original);
        try{EditorDrafts.save(store,item("one").put("title",""),original);fail();}catch(Exception expected){}
        assertEquals("Idea",store.item("one").getString("title"));
    }
}

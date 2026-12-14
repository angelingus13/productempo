package com.memora.app;

import android.content.Context;
import org.json.JSONObject;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class) @Config(sdk=28)
public class QuickDraftTest {
    Context context;
    @Before public void setup() {
        context = RuntimeEnvironment.getApplication();
        context.getSharedPreferences("quick_draft", Context.MODE_PRIVATE).edit().clear().commit();
    }
    JSONObject write() throws Exception {
        return new JSONObject().put("operation", "write").put("id", "quick-test-1")
            .put("title", "Preparar revisión 🎯").put("when", "2026-09-21");
    }
    @Test public void draftSurvivesNewReadAndKeepsIdentity() throws Exception {
        QuickDraft.handle(context, write());
        JSONObject recovered = QuickDraft.handle(context, new JSONObject());
        assertEquals("Preparar revisión 🎯", recovered.getString("title"));
        assertEquals("quick-test-1", recovered.getString("id"));
        assertEquals("2026-09-21", recovered.getString("when"));
    }
    @Test public void invalidWritePreservesPreviousDraft() throws Exception {
        QuickDraft.handle(context, write());
        try { QuickDraft.handle(context, write().put("title", new String(new char[181]))); fail(); }
        catch (IllegalArgumentException expected) {}
        assertEquals("Preparar revisión 🎯", QuickDraft.handle(context, new JSONObject()).getString("title"));
    }
    @Test public void explicitDiscardClearsPersistedDraft() throws Exception {
        QuickDraft.handle(context, write());
        QuickDraft.handle(context, new JSONObject().put("operation", "clear"));
        assertFalse(QuickDraft.handle(context, new JSONObject()).has("id"));
    }
}

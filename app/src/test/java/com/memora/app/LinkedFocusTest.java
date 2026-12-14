package com.memora.app;

import android.content.Context;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class) @Config(sdk=28)
public class LinkedFocusTest {
    SuiteStore store;
    @Before public void setup() throws Exception {
        Context context = RuntimeEnvironment.getApplication();
        context.deleteDatabase("memora.db");
        store = new SuiteStore(context);
        store.save(new JSONObject().put("id", "task-a").put("kind", "task").put("title", "Preparar examen"));
    }
    @After public void close() { store.helper.close(); }
    JSONObject timer() throws Exception {
        return new JSONObject().put("taskId", "task-a").put("title", "Preparar examen")
            .put("phase", "work").put("duration", 1).put("remaining", 60000).put("count", 0).put("running", false);
    }
    @Test public void pauseResumeLogsOneLinkedSessionAndRoundTripsBackup() throws Exception {
        SuiteTimer.configure(store, timer());
        SuiteTimer.update(store, "start", 1000);
        String id = store.metadata("timer").getString("sessionId");
        SuiteTimer.update(store, "pause", 21000);
        SuiteTimer.update(store, "start", 100000);
        SuiteTimer.update(store, "tick", 140000);
        SuiteTimer.update(store, "tick", 140001);
        assertEquals("task-a", store.item(id).getString("taskId"));
        assertEquals(1, store.item(id).getInt("minutes"));
        assertEquals(2, store.snapshot().getJSONArray("items").length());
        store.restore(store.snapshot().toString());
        assertEquals("task-a", store.item(id).getString("taskId"));
    }
    @Test public void pausedWorkCannotSilentlyBeReplaced() throws Exception {
        SuiteTimer.configure(store, timer());
        SuiteTimer.update(store, "start", 1000);
        SuiteTimer.update(store, "pause", 21000);
        try { SuiteTimer.configure(store, timer().put("title", "Otra intención")); fail(); }
        catch (IllegalStateException expected) {}
        assertEquals(40000, store.metadata("timer").getLong("remaining"));
        SuiteTimer.update(store, "reset", 22000);
        SuiteTimer.configure(store, timer().put("title", "Otra intención"));
        assertEquals("Otra intención", store.metadata("timer").getString("title"));
    }
    @Test public void deletedTaskKeepsHistoricalSessionButCannotBeNewlyLinked() throws Exception {
        SuiteTimer.configure(store, timer());
        SuiteTimer.update(store, "start", 1000);
        String id = store.metadata("timer").getString("sessionId");
        store.helper.getWritableDatabase().delete("suite_items", "id=?", new String[]{"task-a"});
        SuiteTimer.update(store, "tick", 61000);
        assertEquals("Preparar examen", store.item(id).getString("title"));
        assertEquals("task-a", store.item(id).getString("taskId"));
        try { SuiteTimer.configure(store, timer()); fail(); }
        catch (IllegalArgumentException expected) {}
        SuiteTimer.configure(store, timer().put("taskId", ""));
    }
}

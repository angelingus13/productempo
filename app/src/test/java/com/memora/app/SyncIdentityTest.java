package com.memora.app;

import static org.junit.Assert.*;

import android.content.Context;
import java.util.*;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class SyncIdentityTest {
  Context context;
  SuiteStore store;

  @Before
  public void setup() {
    context = RuntimeEnvironment.getApplication();
    context.deleteDatabase("memora.db");
    store = new SuiteStore(context);
  }

  @After
  public void close() {
    store.helper.close();
  }

  JSONObject item(String kind, String id, String title) throws Exception {
    return new JSONObject().put("kind", kind).put("id", id).put("title", title);
  }

  long topic() {
    Topic t = new Topic();
    t.title = "Tema";
    t.nextDue = "2026-09-26";
    t.active = true;
    t.reminderHour = 18;
    return store.helper.insertTopic(t);
  }

  JSONObject records() throws Exception {
    return SyncIdentity.capture(store, "space-a")
        .getJSONObject("document")
        .getJSONObject("records");
  }

  String first(JSONObject records, String type) throws Exception {
    Iterator<String> keys = records.keys();
    while (keys.hasNext()) {
      String id = keys.next();
      JSONObject row = records.getJSONObject(id);
      if (type.equals(row.getString("type")) && !row.optBoolean("deleted")) return id;
    }
    throw new AssertionError(type);
  }

  JSONObject fields(JSONObject records, String id) throws Exception {
    return records.getJSONObject(id).getJSONObject("fields");
  }

  @Test
  public void stableIdentitySurvivesNewHelper() throws Exception {
    topic();
    String id = first(records(), "topic");
    store.helper.close();
    store = new SuiteStore(context);
    JSONObject rows = records();
    assertEquals(id, first(rows, "topic"));
    assertFalse(fields(rows, id).has("id"));
    assertEquals("Tema", store.helper.getTopic(1).title);
  }

  @Test
  public void sameNumericIdOnIndependentDevicesDoesNotCollide() throws Exception {
    assertEquals(1, topic());
    String first = first(records(), "topic");
    store.helper.close();
    context.deleteDatabase("memora.db");
    store = new SuiteStore(context);
    assertEquals(1, topic());
    assertNotEquals(first, first(records(), "topic"));
  }

  @Test
  public void referencesUseGlobalIdentitiesAcrossModules() throws Exception {
    long t = topic();
    store.helper.complete(t);
    store.save(item("project", "p", "Proyecto"));
    store.save(item("task", "a", "Tarea").put("project", "p"));
    store.save(
        item("event", "e", "Bloque")
            .put("date", "2026-09-26")
            .put("start", "10:00")
            .put("end", "11:00")
            .put("link", "topic:" + t));
    store.save(
        item("session", "s", "Enfoque")
            .put("date", "2026-09-26")
            .put("minutes", 25)
            .put("ended", 1)
            .put("project", "p")
            .put("taskId", "a"));
    JSONObject rows = records();
    String topic = first(rows, "topic"),
        task = first(rows, "task"),
        project = first(rows, "project");
    assertEquals(topic, fields(rows, first(rows, "review")).getString("topic"));
    assertEquals("topic:" + topic, fields(rows, first(rows, "event")).getString("link"));
    assertEquals(project, fields(rows, task).getString("project"));
    assertEquals(task, fields(rows, first(rows, "session")).getString("taskId"));
  }

  @Test
  public void deletionAndTrashRestoreKeepIdentity() throws Exception {
    store.save(item("task", "a", "Tarea"));
    String id = first(records(), "task");
    SuiteTrash.delete(store, "a");
    assertTrue(records().getJSONObject(id).getBoolean("deleted"));
    SuiteTrash.restore(store, "a");
    assertEquals(id, first(records(), "task"));
  }

  @Test
  public void privateRegistryAndRuntimeNeverEnterExports() throws Exception {
    store.save(item("task", "a", "Tarea").put("alarm", 123));
    store.meta(
        "timer", new JSONObject().put("phase", "work").put("duration", 25).put("running", false));
    JSONObject data = records();
    assertFalse(fields(data, first(data, "task")).has("alarm"));
    assertFalse(data.toString().contains("running"));
    assertTrue(store.metadata(SyncIdentity.KEY).has("identities"));
    assertFalse(store.snapshot().getJSONObject("meta").has(SyncIdentity.KEY));
  }

  @Test
  public void restoreInvalidatesGenerationAndPreventsCaptureUntilReview() throws Exception {
    store.save(item("task", "a", "Antes"));
    JSONObject lease = SyncIdentity.capture(store, "space-a"), backup = store.snapshot();
    backup.getJSONArray("items").getJSONObject(0).put("title", "Restaurada");
    store.restore(backup.toString());
    assertEquals("Restaurada", store.item("a").getString("title"));
    assertFalse(SyncIdentity.current(store, "space-a", lease.getString("generation")));
    try {
      records();
      fail();
    } catch (IllegalStateException expected) {
    }
  }

  @Test
  public void foreignSpaceAndForgedRegistryAreRejected() throws Exception {
    JSONObject lease = SyncIdentity.capture(store, "space-a");
    try {
      SyncIdentity.capture(store, "space-b");
      fail();
    } catch (IllegalStateException expected) {
    }
    JSONObject forged = store.snapshot();
    forged.getJSONObject("meta").put(SyncIdentity.KEY, new JSONObject().put("space", "space-b"));
    try {
      store.restore(forged.toString());
      fail();
    } catch (IllegalArgumentException expected) {
    }
    assertTrue(SyncIdentity.current(store, "space-a", lease.getString("generation")));
  }

  @Test
  public void failedCaptureDoesNotCommitPartialMappings() throws Exception {
    records();
    String before = store.metadata(SyncIdentity.KEY).toString();
    store.save(item("task", "a", "Tarea").put("unknownSecret", "secret"));
    try {
      records();
      fail();
    } catch (IllegalArgumentException expected) {
    }
    assertEquals(before, store.metadata(SyncIdentity.KEY).toString());
    assertEquals("secret", store.item("a").getString("unknownSecret"));
  }

  @Test
  public void movingDailyLogRetiresOldNaturalIdentity() throws Exception {
    store.save(
        new JSONObject()
            .put("id", "log-a")
            .put("kind", "log")
            .put("habit", "h")
            .put("date", "2026-09-26")
            .put("value", 1));
    String old = first(records(), "log");
    JSONObject log = store.item("log-a").put("date", "2026-09-27");
    store.save(log);
    JSONObject updated = records();
    assertNotEquals(old, first(updated, "log"));
    assertTrue(updated.getJSONObject(old).getBoolean("deleted"));
  }

  @Test
  public void sameDayPlansUseSameNaturalIdentityInSameSpace() throws Exception {
    JSONObject plan =
        new JSONObject()
            .put("id", "plan-day-2026-09-26")
            .put("kind", "plan")
            .put("scope", "day")
            .put("date", "2026-09-26")
            .put("goals", new JSONArray())
            .put("priorities", new JSONArray())
            .put("wins", "")
            .put("next", "");
    store.save(plan);
    String first = first(records(), "plan");
    store.helper.close();
    context.deleteDatabase("memora.db");
    store = new SuiteStore(context);
    store.save(plan);
    assertEquals(first, first(records(), "plan"));
  }

  @Test
  public void recurringSuccessorLinkUsesGlobalIdentity() throws Exception {
    store.save(item("task", "a", "Repetir").put("date", "2026-09-26").put("repeat", "daily"));
    SuiteTasks.setCompleted(store, "a", true, System.currentTimeMillis());
    String nextLocal = store.item("a").getString("nextId");
    JSONObject rows = records();
    String source = null;
    Iterator<String> keys = rows.keys();
    while (keys.hasNext()) {
      String key = keys.next();
      JSONObject row = rows.getJSONObject(key);
      if (row.optString("type").equals("task") && row.getJSONObject("fields").optBoolean("done"))
        source = key;
    }
    String nextGlobal = fields(rows, source).getString("nextId");
    assertNotEquals(nextLocal, nextGlobal);
    assertFalse(fields(rows, nextGlobal).getBoolean("done"));
    assertEquals("2026-09-27", fields(rows, nextGlobal).getString("date"));
  }

  @Test
  public void datedHabitRulesArePreservedInCanonicalFields() throws Exception {
    JSONObject habit =
        item("habit", "h", "Leer")
            .put("start", "2026-09-24")
            .put("target", 1)
            .put("unit", "veces")
            .put("days", "1,2,3,4,5,6,0");
    HabitRules.save(store, habit, "2026-09-24");
    HabitRules.save(store, new JSONObject(habit.toString()).put("target", 2), "2026-09-26");
    JSONObject rows = records();
    JSONArray rules = fields(rows, first(rows, "habit")).getJSONArray("ruleHistory");
    assertEquals(2, rules.length());
    assertEquals(1, rules.getJSONObject(0).getInt("target"));
    assertEquals(2, rules.getJSONObject(1).getInt("target"));
  }

  @Test
  public void malformedRegistryCannotCommitNewIdentities() throws Exception {
    records();
    JSONObject damaged = store.metadata(SyncIdentity.KEY);
    damaged.remove("generation");
    store.meta(SyncIdentity.KEY, damaged);
    store.save(item("task", "new", "Nueva tarea"));
    String before = store.metadata(SyncIdentity.KEY).toString();
    try {
      records();
      fail();
    } catch (IllegalStateException expected) {
    }
    assertEquals(before, store.metadata(SyncIdentity.KEY).toString());
    assertNotNull(store.item("new"));
  }
}

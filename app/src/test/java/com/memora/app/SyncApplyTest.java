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
public class SyncApplyTest {
  @Test
  public void portableSettingsPreserveDeviceOnlyValues() throws Exception {
    store.meta("settings", new JSONObject().put("theme", "light").put("sound", false));
    JSONObject lease = capture(), remote = clone(lease.getJSONObject("document"));
    fields(remote, id(remote, "preferences")).put("theme", "dark");
    SyncApply.apply(store, lease, remote);
    assertEquals("dark", store.metadata("settings").getString("theme"));
    assertFalse(store.metadata("settings").getBoolean("sound"));
    assertFalse(
        fields(capture().getJSONObject("document"), id(remote, "preferences")).has("sound"));
  }

  @Test
  public void incomingDeviceOnlySettingsAreRejectedWithoutWrites() throws Exception {
    store.meta("settings", new JSONObject().put("theme", "light").put("sound", false));
    JSONObject lease = capture(), remote = clone(lease.getJSONObject("document"));
    fields(remote, id(remote, "preferences")).put("sound", true);
    String before = store.snapshot().toString();
    try {
      SyncApply.apply(store, lease, remote);
      fail();
    } catch (IllegalArgumentException expected) {
    }
    assertEquals(before, store.snapshot().toString());
  }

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
    return new JSONObject().put("id", id).put("kind", kind).put("title", title);
  }

  JSONObject capture() throws Exception {
    return SyncIdentity.capture(store, "space-a");
  }

  JSONObject clone(JSONObject value) throws Exception {
    return new JSONObject(value.toString());
  }

  String id(JSONObject document, String type) throws Exception {
    JSONObject rows = document.getJSONObject("records");
    Iterator<String> keys = rows.keys();
    while (keys.hasNext()) {
      String id = keys.next();
      if (rows.getJSONObject(id).getString("type").equals(type)
          && !rows.getJSONObject(id).optBoolean("deleted")) return id;
    }
    throw new AssertionError(type);
  }

  JSONObject fields(JSONObject document, String id) throws Exception {
    return document.getJSONObject("records").getJSONObject(id).getJSONObject("fields");
  }

  void topic() {
    Topic t = new Topic();
    t.title = "Tema";
    t.category = "Estudio";
    t.nextDue = "2026-09-26";
    t.active = true;
    t.reminderHour = 18;
    store.helper.insertTopic(t);
  }

  @Test
  public void appliesLinkedDataFromIndependentDatabaseAndRetriesWithoutDuplicate()
      throws Exception {
    topic();
    store.helper.complete(1);
    store.save(item("task", "a", "Tarea"));
    store.save(
        item("event", "e", "Bloque")
            .put("date", "2026-09-26")
            .put("start", "10:00")
            .put("end", "11:00")
            .put("link", "topic:1"));
    JSONObject remote = capture().getJSONObject("document");
    store.helper.close();
    context.deleteDatabase("memora.db");
    store = new SuiteStore(context);
    topic();
    store.helper.deleteTopic(1);
    JSONObject lease = capture();
    JSONObject result = SyncApply.apply(store, lease, remote);
    assertTrue(EditorDrafts.equal(remote, result.getJSONObject("document")));
    JSONObject snapshot = store.snapshot();
    assertEquals(1, snapshot.getJSONArray("topics").length());
    long local = snapshot.getJSONArray("topics").getJSONObject(0).getLong("id");
    assertTrue(local > 1);
    assertEquals(local, snapshot.getJSONArray("history").getJSONObject(0).getLong("topicId"));
    assertEquals(
        "topic:" + local,
        store
            .snapshot()
            .getJSONArray("items")
            .getJSONObject(0)
            .optString(
                "link", store.snapshot().getJSONArray("items").getJSONObject(1).optString("link")));
    SyncApply.apply(store, lease, remote);
    assertEquals(1, store.snapshot().getJSONArray("history").length());
  }

  @Test
  public void localChangeDuringDownloadRejectsWholeResponse() throws Exception {
    store.save(item("task", "a", "Original"));
    JSONObject lease = capture(), remote = clone(lease.getJSONObject("document"));
    fields(remote, id(remote, "task")).put("notes", "Remota");
    store.save(store.item("a").put("title", "Local reciente"));
    String before = store.snapshot().toString();
    try {
      SyncApply.apply(store, lease, remote);
      fail();
    } catch (IllegalStateException expected) {
    }
    assertEquals(before, store.snapshot().toString());
  }

  @Test
  public void brokenLinkRollsBackDataAndIdentityRegistry() throws Exception {
    store.save(item("task", "a", "Original"));
    JSONObject lease = capture(), remote = clone(lease.getJSONObject("document"));
    fields(remote, id(remote, "task")).put("project", "missing-global");
    String before = store.snapshot().toString(),
        registry = store.metadata(SyncIdentity.KEY).toString();
    try {
      SyncApply.apply(store, lease, remote);
      fail();
    } catch (IllegalArgumentException expected) {
    }
    assertEquals(before, store.snapshot().toString());
    assertEquals(registry, store.metadata(SyncIdentity.KEY).toString());
  }

  @Test
  public void invalidModuleValueRollsBackBeforeCommit() throws Exception {
    store.save(item("task", "a", "Original"));
    JSONObject lease = capture(), remote = clone(lease.getJSONObject("document"));
    fields(remote, id(remote, "task")).put("priority", 99);
    try {
      SyncApply.apply(store, lease, remote);
      fail();
    } catch (IllegalArgumentException expected) {
    }
    assertEquals(2, store.item("a").getInt("priority"));
    assertEquals(0, store.metadata("sync_recovery").length());
  }

  @Test
  public void unknownFieldsDoNotDisappearSilently() throws Exception {
    store.save(item("task", "a", "Original"));
    JSONObject lease = capture(), remote = clone(lease.getJSONObject("document"));
    fields(remote, id(remote, "task")).put("futureFeature", true);
    try {
      SyncApply.apply(store, lease, remote);
      fail();
    } catch (IllegalArgumentException expected) {
    }
    assertFalse(store.item("a").has("futureFeature"));
    assertEquals("Original", store.item("a").getString("title"));
  }

  @Test
  public void deletionProducesRecoveryAndKeepsDeviceTimer() throws Exception {
    store.save(item("task", "a", "Original"));
    JSONObject timer =
        new JSONObject().put("phase", "work").put("duration", 25).put("running", false);
    store.meta("timer", timer);
    JSONObject lease = capture(), remote = clone(lease.getJSONObject("document"));
    String id = id(remote, "task");
    remote
        .getJSONObject("records")
        .put(id, new JSONObject().put("type", "task").put("deleted", true));
    SyncApply.apply(store, lease, remote);
    assertNull(store.item("a"));
    assertTrue(EditorDrafts.equal(timer, store.metadata("timer")));
    assertEquals(
        "Original",
        store
            .metadata("sync_recovery")
            .getJSONObject("backup")
            .getJSONArray("items")
            .getJSONObject(0)
            .getString("title"));
    assertFalse(store.snapshot().getJSONObject("meta").has("sync_recovery"));
    assertTrue(store.metadata(SyncIdentity.KEY).getBoolean("alarmsPending"));
  }

  @Test
  public void restoreOrForeignAccountInvalidatesPendingApply() throws Exception {
    JSONObject lease = capture(), remote = clone(lease.getJSONObject("document"));
    store.restore(store.snapshot().toString());
    try {
      SyncApply.apply(store, lease, remote);
      fail();
    } catch (IllegalStateException expected) {
    }
    remote.put("space", "space-b");
    try {
      SyncApply.apply(store, lease, remote);
      fail();
    } catch (IllegalArgumentException expected) {
    }
  }

  @Test
  public void forgedRecoveryCannotBeImported() throws Exception {
    JSONObject backup = store.snapshot();
    backup.getJSONObject("meta").put("sync_recovery", new JSONObject());
    try {
      store.restore(backup.toString());
      fail();
    } catch (IllegalArgumentException expected) {
    }
    assertEquals(0, store.metadata("sync_recovery").length());
  }
}

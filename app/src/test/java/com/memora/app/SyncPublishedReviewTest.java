package com.memora.app;

import static org.junit.Assert.*;

import android.content.Context;
import java.util.Iterator;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class SyncPublishedReviewTest {
  Context context;
  SuiteStore store;

  @Before
  public void setup() throws Exception {
    context = RuntimeEnvironment.getApplication();
    context.deleteDatabase("memora.db");
    store = new SuiteStore(context);
    store.save(new JSONObject().put("id", "a").put("kind", "task").put("title", "Base"));
    JSONObject first =
        SyncCoordinator.prepare(
            store,
            "space-a",
            SyncIdentity.capture(store, "space-a").getJSONObject("document"),
            "r1");
    SyncCoordinator.acknowledge(store, first.getString("token"), "r2");
    JSONObject remote = SyncIdentity.capture(store, "space-a").getJSONObject("document");
    field(remote).put("title", "Remoto");
    JSONObject op = SyncCoordinator.prepare(store, "space-a", remote, "r3");
    store.save(store.item("a").put("title", "Local durante subida").put("notes", "Conservar"));
    assertFalse(
        SyncCoordinator.acknowledge(store, op.getString("token"), "r4").getBoolean("ready"));
  }

  @After
  public void close() {
    store.helper.close();
  }

  JSONObject field(JSONObject document) throws Exception {
    JSONObject rows = document.getJSONObject("records");
    Iterator<String> ids = rows.keys();
    while (ids.hasNext()) {
      JSONObject row = rows.getJSONObject(ids.next());
      if (row.getString("type").equals("task")) return row.getJSONObject("fields");
    }
    throw new AssertionError();
  }

  JSONArray choices(JSONObject ticket, String side) throws Exception {
    JSONArray values = new JSONArray();
    for (int i = 0; i < ticket.getJSONArray("conflicts").length(); i++)
      values.put(new JSONObject().put("index", i).put("side", side));
    return values;
  }

  @Test
  public void resolvedChoiceKeepsPublishedBaseAndIndependentLocalNotes() throws Exception {
    JSONObject ticket = SyncPublishedReview.open(store);
    SyncPublishedReview.apply(store, ticket, choices(ticket, "remote"));
    assertEquals("Remoto", store.item("a").getString("title"));
    assertEquals("Conservar", store.item("a").getString("notes"));
    assertEquals(0, SyncCoordinator.pending(store).length());
    assertFalse(field(store.metadata(SyncIdentity.KEY).getJSONObject("base")).has("notes"));
    assertTrue(store.metadata(SyncIdentity.KEY).getBoolean("alarmsPending"));
  }

  @Test
  public void localChoiceRemainsAChangeForNextUpload() throws Exception {
    JSONObject ticket = SyncPublishedReview.open(store);
    SyncPublishedReview.apply(store, ticket, choices(ticket, "local"));
    assertEquals("Local durante subida", store.item("a").getString("title"));
    assertEquals(
        "Remoto", field(store.metadata(SyncIdentity.KEY).getJSONObject("base")).getString("title"));
  }

  @Test
  public void editsAfterOpeningReviewPreventAnyCommit() throws Exception {
    JSONObject ticket = SyncPublishedReview.open(store);
    store.save(store.item("a").put("notes", "Nueva nota"));
    String before = store.snapshot().toString();
    try {
      SyncPublishedReview.apply(store, ticket, choices(ticket, "remote"));
      fail();
    } catch (IllegalStateException expected) {
    }
    assertEquals(before, store.snapshot().toString());
    assertEquals("published_conflict", SyncCoordinator.pending(store).getString("status"));
  }

  @Test
  public void missingChoicesDoNotClearPendingReview() throws Exception {
    JSONObject ticket = SyncPublishedReview.open(store);
    String before = store.snapshot().toString();
    try {
      SyncPublishedReview.apply(store, ticket, new JSONArray());
      fail();
    } catch (IllegalArgumentException expected) {
    }
    assertEquals(before, store.snapshot().toString());
    assertEquals("published_conflict", SyncCoordinator.pending(store).getString("status"));
  }
}

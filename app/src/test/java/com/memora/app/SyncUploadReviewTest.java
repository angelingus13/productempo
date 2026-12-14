package com.memora.app;

import static org.junit.Assert.*;

import android.content.Context;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class SyncUploadReviewTest {
  SuiteStore store;
  Context context;
  JSONObject ticket, history;
  SyncPublicationTest fixtures = new SyncPublicationTest();

  @Before
  public void setup() throws Exception {
    context = RuntimeEnvironment.getApplication();
    context.deleteDatabase("memora.db");
    store = new SuiteStore(context);
    store.save(new JSONObject().put("id", "a").put("kind", "task").put("title", "Base"));
    JSONObject first =
        SyncCoordinator.prepareDrive(
            store, "space-a", DriveBranches.combine("space-a", new JSONObject()), "first");
    JSONObject original = first.getJSONObject("publication").getJSONObject("envelope");
    SyncCoordinator.acknowledge(store, first.getString("token"), "first");
    JSONObject remote = new JSONObject(original.getJSONObject("document").toString());
    fixtures.field(remote).put("title", "Remote");
    JSONObject next =
        new JSONObject()
            .put("version", 1)
            .put("operation", "op-remote")
            .put("parents", new JSONArray().put("first"))
            .put("document", remote);
    history = new JSONObject().put("first", original).put("remote", next);
    store.save(store.item("a").put("title", "Local").put("notes", "Keep"));
    ticket = prepare("reserved").getJSONObject("reviewTicket");
  }

  JSONObject prepare(String id) throws Exception {
    return SyncCoordinator.prepareDrive(
        store, "space-a", DriveBranches.combine("space-a", history), id);
  }

  JSONArray choices() throws Exception {
    JSONArray c = new JSONArray();
    for (int i = 0; i < ticket.getJSONArray("conflicts").length(); i++)
      c.put(new JSONObject().put("index", i).put("side", "remote"));
    return c;
  }

  @After
  public void close() {
    store.helper.close();
  }

  @Test
  public void decisionsPersistAcrossRestartAndApplyOnlyAfterAcknowledgement() throws Exception {
    store.helper.close();
    store = new SuiteStore(context);
    SyncUploadReview.apply(store, ticket, choices());
    JSONObject pending = SyncCoordinator.pending(store);
    assertEquals("Local", store.item("a").getString("title"));
    assertEquals("first", store.metadata(SyncIdentity.KEY).getString("baseFileId"));
    assertEquals("reserved", pending.getJSONObject("publication").getString("fileId"));
    assertEquals(
        "remote",
        pending
            .getJSONObject("publication")
            .getJSONObject("envelope")
            .getJSONArray("parents")
            .getString(0));
    assertEquals("Remote", fixtures.field(pending.getJSONObject("document")).getString("title"));
    assertEquals("Keep", fixtures.field(pending.getJSONObject("document")).getString("notes"));
    assertFalse(store.metadata(SyncIdentity.KEY).has("uploadReview"));
    SyncCoordinator.acknowledge(store, pending.getString("token"), "reserved");
    assertEquals("Remote", store.item("a").getString("title"));
    assertEquals("Keep", store.item("a").getString("notes"));
  }

  @Test
  public void changedLocalDataRejectsAllDecisions() throws Exception {
    store.save(store.item("a").put("notes", "New"));
    String before = store.snapshot().toString();
    try {
      SyncUploadReview.apply(store, ticket, choices());
      fail();
    } catch (IllegalStateException expected) {
    }
    assertEquals(before, store.snapshot().toString());
    assertEquals(0, SyncCoordinator.pending(store).length());
  }

  @Test
  public void replacementReviewInvalidatesOldTicket() throws Exception {
    prepare("reserved-new");
    try {
      SyncUploadReview.apply(store, ticket, choices());
      fail();
    } catch (IllegalStateException expected) {
    }
    assertEquals(0, SyncCoordinator.pending(store).length());
  }

  @Test
  public void missingChoicesLeaveReviewAndDataIntact() throws Exception {
    String before = store.snapshot().toString();
    try {
      SyncUploadReview.apply(store, ticket, new JSONArray());
      fail();
    } catch (IllegalArgumentException expected) {
    }
    assertEquals(before, store.snapshot().toString());
    assertTrue(store.metadata(SyncIdentity.KEY).has("uploadReview"));
  }

  @Test
  public void callerCannotReplaceRemoteDocument() throws Exception {
    fixtures.field(ticket.getJSONObject("remote")).put("title", "Forged");
    SyncUploadReview.apply(store, ticket, choices());
    assertEquals(
        "Remote",
        fixtures
            .field(SyncCoordinator.pending(store).getJSONObject("document"))
            .getString("title"));
  }
}

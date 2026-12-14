package com.memora.app;

import static org.junit.Assert.*;

import android.content.Context;
import java.util.Iterator;
import org.json.JSONObject;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class SyncCoordinatorTest {
  @Test
  public void invalidMergedPayloadNeverBecomesAnUpload() throws Exception {
    establishBase();
    JSONObject remote = document();
    task(remote).put("priority", 99);
    String before = store.snapshot().toString();
    String state = store.metadata(SyncIdentity.KEY).toString();
    try {
      SyncCoordinator.prepare(store, "space-a", remote, "r3");
      fail();
    } catch (IllegalArgumentException expected) {
    }
    assertEquals(before, store.snapshot().toString());
    assertEquals(state, store.metadata(SyncIdentity.KEY).toString());
    assertEquals(0, SyncCoordinator.pending(store).length());
  }

  @Test
  public void preparationValidationDoesNotApplyRemoteDataOrLeaveRecovery() throws Exception {
    establishBase();
    JSONObject remote = document();
    task(remote).put("title", "Nuevo remoto");
    String before = store.snapshot().toString();
    String recovery = store.metadata("sync_recovery").toString();
    SyncCoordinator.prepare(store, "space-a", remote, "r3");
    assertEquals(before, store.snapshot().toString());
    assertEquals(recovery, store.metadata("sync_recovery").toString());
  }

  Context context;
  SuiteStore store;

  @Before
  public void setup() throws Exception {
    context = RuntimeEnvironment.getApplication();
    context.deleteDatabase("memora.db");
    store = new SuiteStore(context);
    store.save(new JSONObject().put("id", "a").put("kind", "task").put("title", "Original"));
  }

  @After
  public void close() {
    store.helper.close();
  }

  JSONObject document() throws Exception {
    return SyncIdentity.capture(store, "space-a").getJSONObject("document");
  }

  JSONObject task(JSONObject doc) throws Exception {
    JSONObject rows = doc.getJSONObject("records");
    Iterator<String> ids = rows.keys();
    while (ids.hasNext()) {
      JSONObject row = rows.getJSONObject(ids.next());
      if (row.getString("type").equals("task")) return row.getJSONObject("fields");
    }
    throw new AssertionError();
  }

  void establishBase() throws Exception {
    JSONObject op = SyncCoordinator.prepare(store, "space-a", document(), "r1");
    SyncCoordinator.acknowledge(store, op.getString("token"), "r2");
  }

  @Test
  public void restartPreservesExactPayloadAndBlocksAnotherUpload() throws Exception {
    JSONObject op = SyncCoordinator.prepare(store, "space-a", document(), "r1");
    store.helper.close();
    store = new SuiteStore(context);
    JSONObject pending = SyncCoordinator.pending(store);
    assertEquals(op.getString("token"), pending.getString("token"));
    assertTrue(EditorDrafts.equal(op.getJSONObject("document"), pending.getJSONObject("document")));
    try {
      SyncCoordinator.prepare(store, "space-a", document(), "r1");
      fail();
    } catch (IllegalStateException expected) {
    }
    assertFalse(store.metadata(SyncIdentity.KEY).has("base"));
  }

  @Test
  public void acknowledgesAtomicallyAndRetryIsIdempotent() throws Exception {
    JSONObject op = SyncCoordinator.prepare(store, "space-a", document(), "r1");
    assertTrue(SyncCoordinator.acknowledge(store, op.getString("token"), "r2").getBoolean("ready"));
    assertEquals(0, SyncCoordinator.pending(store).length());
    assertTrue(
        EditorDrafts.equal(
            op.getJSONObject("document"), store.metadata(SyncIdentity.KEY).getJSONObject("base")));
    assertTrue(
        SyncCoordinator.acknowledge(store, op.getString("token"), "r2")
            .getBoolean("alreadyApplied"));
    assertFalse(store.snapshot().getJSONObject("meta").has(SyncIdentity.KEY));
  }

  @Test
  public void uploadDoesNotLoseLaterLocalEditsOrTreatThemAsUploaded() throws Exception {
    establishBase();
    JSONObject remote = document();
    task(remote).put("title", "Desde otro móvil");
    JSONObject op = SyncCoordinator.prepare(store, "space-a", remote, "r3");
    store.save(store.item("a").put("notes", "Durante la subida"));
    SyncCoordinator.acknowledge(store, op.getString("token"), "r4");
    assertEquals("Desde otro móvil", store.item("a").getString("title"));
    assertEquals("Durante la subida", store.item("a").getString("notes"));
    assertFalse(task(store.metadata(SyncIdentity.KEY).getJSONObject("base")).has("notes"));
    JSONObject next = SyncCoordinator.prepare(store, "space-a", op.getJSONObject("document"), "r4");
    assertEquals("Durante la subida", task(next.getJSONObject("document")).getString("notes"));
  }

  @Test
  public void concurrentSameFieldAfterUploadKeepsPublishedJournalAndLocalData() throws Exception {
    establishBase();
    JSONObject remote = document();
    task(remote).put("title", "Remoto");
    JSONObject op = SyncCoordinator.prepare(store, "space-a", remote, "r3");
    store.save(store.item("a").put("title", "Local durante subida"));
    assertFalse(
        SyncCoordinator.acknowledge(store, op.getString("token"), "r4").getBoolean("ready"));
    assertEquals("Local durante subida", store.item("a").getString("title"));
    assertEquals("published_conflict", SyncCoordinator.pending(store).getString("status"));
    assertEquals(
        "Original",
        task(store.metadata(SyncIdentity.KEY).getJSONObject("base")).getString("title"));
    try {
      SyncCoordinator.discardRejected(store, op.getString("token"));
      fail();
    } catch (IllegalStateException expected) {
    }
  }

  @Test
  public void conflictingDownloadDoesNotWriteOrCreateUpload() throws Exception {
    establishBase();
    JSONObject remote = document();
    task(remote).put("title", "Remoto");
    store.save(store.item("a").put("title", "Local"));
    JSONObject result = SyncCoordinator.prepare(store, "space-a", remote, "r3");
    assertFalse(result.getBoolean("ready"));
    assertTrue(result.getJSONArray("conflicts").length() > 0);
    assertEquals("Local", store.item("a").getString("title"));
    assertEquals(0, SyncCoordinator.pending(store).length());
  }

  @Test
  public void restoreInvalidatesPendingAcknowledgement() throws Exception {
    JSONObject op = SyncCoordinator.prepare(store, "space-a", document(), "r1");
    store.restore(store.snapshot().toString());
    try {
      SyncCoordinator.acknowledge(store, op.getString("token"), "r2");
      fail();
    } catch (IllegalStateException expected) {
    }
    assertFalse(store.metadata(SyncIdentity.KEY).has("base"));
  }

  @Test
  public void wrongReceiptCannotAdvanceBaseOrLosePending() throws Exception {
    JSONObject op = SyncCoordinator.prepare(store, "space-a", document(), "r1");
    try {
      SyncCoordinator.acknowledge(store, "other-token", "r2");
      fail();
    } catch (IllegalStateException expected) {
    }
    assertEquals(op.getString("token"), SyncCoordinator.pending(store).getString("token"));
    assertFalse(store.metadata(SyncIdentity.KEY).has("base"));
    SyncCoordinator.discardRejected(store, op.getString("token"));
    assertEquals(0, SyncCoordinator.pending(store).length());
  }
}

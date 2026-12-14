package com.memora.app;

import static org.junit.Assert.*;

import android.content.Context;
import java.io.IOException;
import java.util.Iterator;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class SyncPublicationTest {
  Context context;
  SuiteStore store;
  DriveSnapshotsTest fixtures = new DriveSnapshotsTest();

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

  JSONObject prepare(String id, JSONObject history) throws Exception {
    return SyncCoordinator.prepareDrive(
        store, "space-a", DriveBranches.combine("space-a", history), id);
  }

  JSONObject envelope(JSONObject pending) throws Exception {
    return pending.getJSONObject("publication").getJSONObject("envelope");
  }

  DriveSnapshotsTest.Fake remote(int status, String id, JSONObject pending) throws Exception {
    DriveSnapshotsTest.Fake fake =
        new DriveSnapshotsTest.Fake().add(status, new JSONObject().put("id", id));
    fixtures.read(fake, id, envelope(pending));
    return fake;
  }

  JSONObject field(JSONObject doc) throws Exception {
    JSONObject rows = doc.getJSONObject("records");
    Iterator<String> keys = rows.keys();
    while (keys.hasNext()) {
      JSONObject row = rows.getJSONObject(keys.next());
      if (row.getString("type").equals("task")) return row.getJSONObject("fields");
    }
    throw new AssertionError();
  }

  @Test
  public void persistsReservedIdPayloadAndParentsBeforeAnyRequest() throws Exception {
    JSONObject pending = prepare("reserved", new JSONObject());
    store.helper.close();
    store = new SuiteStore(context);
    JSONObject restored = SyncCoordinator.pending(store);
    assertEquals("reserved", restored.getJSONObject("publication").getString("fileId"));
    assertTrue(EditorDrafts.equal(envelope(pending), envelope(restored)));
    assertEquals(0, envelope(restored).getJSONArray("parents").length());
    assertFalse(store.metadata(SyncIdentity.KEY).has("base"));
  }

  @Test
  public void lostResponseAfterCreationResumesSameFileAfterRestart() throws Exception {
    JSONObject pending = prepare("reserved", new JSONObject());
    DriveSnapshotsTest.Fake interrupted =
        new DriveSnapshotsTest.Fake().add(200, new JSONObject().put("id", "reserved"));
    try {
      SyncPublication.resume(store, new DriveSnapshots(interrupted));
      fail();
    } catch (IOException expected) {
    }
    assertEquals(pending.getString("token"), SyncCoordinator.pending(store).getString("token"));
    store.helper.close();
    store = new SuiteStore(context);
    assertTrue(
        SyncPublication.resume(store, new DriveSnapshots(remote(409, "reserved", pending)))
            .getBoolean("ready"));
    assertEquals("reserved", store.metadata(SyncIdentity.KEY).getString("baseFileId"));
    assertEquals(0, SyncCoordinator.pending(store).length());
  }

  @Test
  public void secondSyncMergesRemoteAndLocalChangesAndPublishesAllObservedParents()
      throws Exception {
    JSONObject first = prepare("base-file", new JSONObject());
    SyncPublication.resume(store, new DriveSnapshots(remote(200, "base-file", first)));
    JSONObject changed = new JSONObject(envelope(first).toString());
    changed.put("operation", "other-phone");
    changed.put("parents", new JSONArray().put("base-file"));
    field(changed.getJSONObject("document")).put("title", "Otro móvil");
    JSONObject history =
        new JSONObject().put("base-file", envelope(first)).put("other-file", changed);
    store.save(store.item("a").put("notes", "Mis notas"));
    JSONObject second = prepare("second-file", history);
    assertEquals("other-file", envelope(second).getJSONArray("parents").getString(0));
    assertEquals("Mis notas", field(envelope(second).getJSONObject("document")).getString("notes"));
    SyncPublication.resume(store, new DriveSnapshots(remote(200, "second-file", second)));
    assertEquals("Otro móvil", store.item("a").getString("title"));
    assertEquals("Mis notas", store.item("a").getString("notes"));
    assertEquals("second-file", store.metadata(SyncIdentity.KEY).getString("baseFileId"));
  }

  @Test
  public void missingOrModifiedConfirmedFileBlocksNewPublication() throws Exception {
    JSONObject first = prepare("base-file", new JSONObject());
    SyncPublication.resume(store, new DriveSnapshots(remote(200, "base-file", first)));
    try {
      prepare("next-file", new JSONObject());
      fail();
    } catch (IllegalStateException expected) {
    }
    JSONObject altered = new JSONObject(envelope(first).toString());
    field(altered.getJSONObject("document")).put("title", "Modificado fuera");
    try {
      prepare("next-file", new JSONObject().put("base-file", altered));
      fail();
    } catch (IllegalStateException expected) {
    }
    assertEquals(0, SyncCoordinator.pending(store).length());
    assertEquals("Original", store.item("a").getString("title"));
  }

  @Test
  public void wrongContentAndWrongConfirmationCannotAdvanceBase() throws Exception {
    JSONObject pending = prepare("reserved", new JSONObject());
    JSONObject wrong = new JSONObject(envelope(pending).toString());
    wrong.put("operation", "foreign");
    DriveSnapshotsTest.Fake fake = new DriveSnapshotsTest.Fake().add(409, "");
    fixtures.read(fake, "reserved", wrong);
    try {
      SyncPublication.resume(store, new DriveSnapshots(fake));
      fail();
    } catch (IOException expected) {
    }
    try {
      SyncCoordinator.acknowledge(store, pending.getString("token"), "another-file");
      fail();
    } catch (IllegalStateException expected) {
    }
    assertFalse(store.metadata(SyncIdentity.KEY).has("baseFileId"));
    try {
      SyncCoordinator.discardRejected(store, pending.getString("token"));
      fail();
    } catch (IllegalStateException expected) {
    }
  }

  @Test
  public void restoredBackupPreventsSendingOldPendingPayload() throws Exception {
    prepare("reserved", new JSONObject());
    store.restore(store.snapshot().toString());
    DriveSnapshotsTest.Fake fake = new DriveSnapshotsTest.Fake();
    try {
      SyncPublication.resume(store, new DriveSnapshots(fake));
      fail();
    } catch (IllegalStateException expected) {
    }
    assertTrue(fake.paths.isEmpty());
  }

  @Test
  public void laterLocalEditIsNotClaimedAsAlreadyUploaded() throws Exception {
    JSONObject pending = prepare("reserved", new JSONObject());
    store.save(store.item("a").put("notes", "Después de preparar"));
    SyncPublication.resume(store, new DriveSnapshots(remote(200, "reserved", pending)));
    assertEquals("Después de preparar", store.item("a").getString("notes"));
    assertFalse(field(store.metadata(SyncIdentity.KEY).getJSONObject("base")).has("notes"));
    JSONObject next = prepare("next", new JSONObject().put("reserved", envelope(pending)));
    assertEquals(
        "Después de preparar", field(envelope(next).getJSONObject("document")).getString("notes"));
  }
}

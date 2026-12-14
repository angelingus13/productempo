package com.memora.app;

import static org.junit.Assert.*;

import android.content.Context;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class DriveSyncTest {
  @Test
  public void disconnectedSessionCannotCommitEvenAfterRemoteWorkFinished() throws Exception {
    Remote remote = new Remote();
    connect(remote);
    JSONObject pending =
        SyncCoordinator.prepareDrive(
            store,
            session.space,
            DriveBranches.combine(session.space, new JSONObject()),
            "reserved");
    session.close();
    try {
      session.confirm(store, pending.getString("token"), "reserved");
      fail();
    } catch (IOException expected) {
    }
    assertFalse(store.metadata(SyncIdentity.KEY).has("baseFileId"));
    assertEquals(pending.getString("token"), SyncCoordinator.pending(store).getString("token"));
  }

  Context context;
  SuiteStore store;
  DriveAccount.Session session;

  @Before
  public void setup() throws Exception {
    context = RuntimeEnvironment.getApplication();
    context.deleteDatabase("memora.db");
    store = new SuiteStore(context);
    store.save(new JSONObject().put("id", "a").put("kind", "task").put("title", "Local"));
  }

  @After
  public void close() {
    if (session != null) session.close();
    store.helper.close();
  }

  class Remote implements DriveSnapshots.Http {
    JSONObject uploaded;
    int posts, reservations, requests;
    boolean loseResponse;

    public DriveSnapshots.Response execute(
        String method, String path, String type, byte[] body, int limit) throws IOException {
      requests++;
      try {
        if (path.equals(DriveAccount.ABOUT))
          return response(
              new JSONObject().put("user", new JSONObject().put("permissionId", "account-one")));
        if (path.contains("generateIds")) {
          reservations++;
          return response(
              new JSONObject()
                  .put("space", "appDataFolder")
                  .put("ids", new JSONArray().put("file-one")));
        }
        if (method.equals("POST")) {
          posts++;
          JSONObject next =
              store
                  .metadata(SyncIdentity.KEY)
                  .getJSONObject("pending")
                  .getJSONObject("publication")
                  .getJSONObject("envelope");
          if (uploaded != null) return new DriveSnapshots.Response(409, new byte[0]);
          assertTrue(new String(body, StandardCharsets.UTF_8).contains(next.toString()));
          uploaded = new JSONObject(next.toString());
          if (loseResponse) {
            loseResponse = false;
            throw new IOException("Connection lost after commit");
          }
          return response(new JSONObject().put("id", "file-one"));
        }
        if (path.contains("/files?"))
          return response(
              new JSONObject()
                  .put("files", uploaded == null ? new JSONArray() : new JSONArray().put(meta())));
        if (path.contains("/files/file-one?alt=media")) return response(uploaded);
        if (path.contains("/files/file-one?fields=")) return response(meta());
        throw new AssertionError(path);
      } catch (IOException failure) {
        throw failure;
      } catch (Exception failure) {
        throw new IOException(failure);
      }
    }

    JSONObject meta() throws Exception {
      return new DriveSnapshotsTest().metadata("file-one", uploaded);
    }

    DriveSnapshots.Response response(JSONObject value) {
      return new DriveSnapshots.Response(200, value.toString().getBytes(StandardCharsets.UTF_8));
    }
  }

  void connect(Remote remote) throws Exception {
    session = DriveAccount.verify(remote, () -> {}, () -> {});
    session.bind(store);
  }

  @Test
  public void completeFlowPublishesAndAvoidsAnotherUnchangedVersion() throws Exception {
    Remote remote = new Remote();
    connect(remote);
    JSONObject first = DriveSync.run(context, store, session);
    assertTrue(first.getBoolean("ready"));
    assertFalse(first.getBoolean("remindersPending"));
    assertEquals(1, remote.posts);
    JSONObject second = DriveSync.run(context, store, session);
    assertTrue(second.getBoolean("unchanged"));
    assertEquals(1, remote.posts);
    assertEquals(1, remote.reservations);
    assertEquals("file-one", store.metadata(SyncIdentity.KEY).getString("baseFileId"));
  }

  @Test
  public void lostResponseResumesPersistedOperationBeforeReadingHistory() throws Exception {
    Remote remote = new Remote();
    connect(remote);
    remote.loseResponse = true;
    try {
      DriveSync.run(context, store, session);
      fail();
    } catch (IOException expected) {
    }
    String token = SyncCoordinator.pending(store).getString("token");
    assertTrue(DriveSync.run(context, store, session).getBoolean("ready"));
    assertEquals(2, remote.posts);
    assertEquals(1, remote.reservations);
    assertEquals(
        token, store.metadata(SyncIdentity.KEY).getJSONObject("lastAck").getString("token"));
  }

  @Test
  public void disconnectedSessionNeverStartsSync() throws Exception {
    Remote remote = new Remote();
    connect(remote);
    int before = remote.requests;
    session.close();
    try {
      DriveSync.run(context, store, session);
      fail();
    } catch (IOException expected) {
    }
    assertEquals(before, remote.requests);
  }

  @Test
  public void settingsBridgeOpensHonestUnconfiguredPanel() throws Exception {
    Assume.assumeFalse(BuildConfig.DRIVE_OAUTH_ENABLED);
    org.robolectric.android.controller.ActivityController<SuiteActivity> controller =
        Robolectric.buildActivity(SuiteActivity.class).create();
    try {
      controller.get().new Bridge().call("driveOpen", "{}");
      Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
      android.app.AlertDialog dialog =
          org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
      assertNotNull(dialog);
      assertTrue(
          Shadows.shadowOf(dialog).getMessage().toString().contains("No se subirá ningún dato"));
      assertNotEquals(
          android.view.View.VISIBLE,
          dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).getVisibility());
      assertTrue(
          controller
              .get()
              .drivePanel
              .result(DriveAuthorization.REQUEST, android.app.Activity.RESULT_CANCELED, null));
    } finally {
      controller.destroy();
    }
  }
}

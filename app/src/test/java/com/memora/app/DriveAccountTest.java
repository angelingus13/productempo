package com.memora.app;

import static org.junit.Assert.*;

import android.content.Context;
import java.io.IOException;
import java.util.concurrent.atomic.AtomicBoolean;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class DriveAccountTest {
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

  JSONObject about(String id, String email) throws Exception {
    return new JSONObject()
        .put(
            "user",
            new JSONObject()
                .put("permissionId", id)
                .put("emailAddress", email)
                .put("displayName", "Nombre"));
  }

  DriveSnapshotsTest.Fake fake(String id) throws Exception {
    return new DriveSnapshotsTest.Fake().add(200, about(id, "name@example.test"));
  }

  @Test
  public void stableIdentityUsesDriveIdNotMutableEmail() throws Exception {
    DriveAccount.Session first = DriveAccount.verify(fake("id-one"), () -> {}, () -> {});
    DriveAccount.Session second =
        DriveAccount.verify(
            new DriveSnapshotsTest.Fake().add(200, about("id-one", "other@example.test")),
            () -> {},
            () -> {});
    DriveAccount.Session third = DriveAccount.verify(fake("id-two"), () -> {}, () -> {});
    assertEquals(first.space, second.space);
    assertNotEquals(first.space, third.space);
    assertTrue(first.space.matches("drive-[a-f0-9]{64}"));
    first.close();
    second.close();
    third.close();
  }

  @Test
  public void verifiesIdentityBeforeBindingAndKeepsProfileOutOfBackup() throws Exception {
    DriveSnapshotsTest.Fake fake = fake("id-one");
    DriveAccount.Session session = DriveAccount.verify(fake, () -> {}, () -> {});
    assertEquals(DriveAccount.ABOUT, fake.paths.get(0));
    assertEquals(0, store.metadata(SyncIdentity.KEY).length());
    session.bind(store);
    session.requireCurrent(store);
    assertEquals(session.space, store.metadata(SyncIdentity.KEY).getString("space"));
    assertFalse(store.snapshot().toString().contains("name@example.test"));
    session.close();
  }

  @Test
  public void differentAccountCannotAttachToExistingRegistry() throws Exception {
    DriveAccount.Session first = DriveAccount.verify(fake("one"), () -> {}, () -> {});
    first.bind(store);
    String before = store.metadata(SyncIdentity.KEY).toString();
    DriveAccount.Session other = DriveAccount.verify(fake("two"), () -> {}, () -> {});
    try {
      other.bind(store);
      fail();
    } catch (IllegalStateException expected) {
    }
    assertEquals(before, store.metadata(SyncIdentity.KEY).toString());
    first.close();
    other.close();
  }

  @Test
  public void disconnectInvalidatesAlreadyObtainedTransportAndClearsCredential() throws Exception {
    AtomicBoolean erased = new AtomicBoolean();
    DriveSnapshotsTest.Fake fake = fake("one");
    DriveAccount.Session session = DriveAccount.verify(fake, () -> {}, () -> erased.set(true));
    session.bind(store);
    DriveSnapshots.Http transport = session.http();
    session.close();
    try {
      transport.execute("GET", "/drive/v3/files", null, null, 100);
      fail();
    } catch (IOException expected) {
    }
    assertTrue(erased.get());
    assertEquals(1, fake.paths.size());
  }

  @Test
  public void lossOfPlusBlocksRequestsAndLateResponses() throws Exception {
    AtomicBoolean allowed = new AtomicBoolean(true);
    DriveAccount.Gate gate =
        () -> {
          if (!allowed.get()) throw new IOException("Plus inactive");
        };
    DriveSnapshotsTest.Fake fake = fake("one");
    DriveAccount.Session session = DriveAccount.verify(fake, gate, () -> {});
    session.bind(store);
    allowed.set(false);
    try {
      session.http().execute("GET", "/drive/v3/files", null, null, 100);
      fail();
    } catch (IOException expected) {
    }
    assertEquals(1, fake.paths.size());
    session.close();
    allowed.set(true);
    DriveSnapshotsTest.Fake late =
        new DriveSnapshotsTest.Fake() {
          @Override
          public DriveSnapshots.Response execute(
              String method, String path, String type, byte[] body, int limit) throws IOException {
            DriveSnapshots.Response response = super.execute(method, path, type, body, limit);
            if (paths.size() > 1) allowed.set(false);
            return response;
          }
        };
    late.add(200, about("one", "a@example.test")).add(200, "{}");
    DriveAccount.Session connected = DriveAccount.verify(late, gate, () -> {});
    connected.bind(store);
    try {
      connected.http().execute("GET", "/drive/v3/files", null, null, 100);
      fail();
    } catch (IOException expected) {
    }
    assertEquals(2, late.paths.size());
    connected.close();
  }

  @Test
  public void restoredCopyAndUnboundSessionCannotSendRequests() throws Exception {
    DriveSnapshotsTest.Fake fake = fake("one");
    DriveAccount.Session session = DriveAccount.verify(fake, () -> {}, () -> {});
    try {
      session.http().execute("GET", "/drive/v3/files", null, null, 100);
      fail();
    } catch (IOException expected) {
    }
    session.bind(store);
    store.restore(store.snapshot().toString());
    try {
      session.http().execute("GET", "/drive/v3/files", null, null, 100);
      fail();
    } catch (IOException expected) {
    }
    assertEquals(1, fake.paths.size());
    session.close();
  }

  @Test
  public void deniedPlusAndUnauthorizedIdentityNeverCreateRegistry() throws Exception {
    DriveSnapshotsTest.Fake fake = fake("one");
    try {
      DriveAccount.verify(
          fake,
          () -> {
            throw new IOException("No Plus");
          },
          () -> {});
      fail();
    } catch (IOException expected) {
    }
    assertTrue(fake.paths.isEmpty());
    try {
      DriveAccount.verify(new DriveSnapshotsTest.Fake().add(401, "secret"), () -> {}, () -> {});
      fail();
    } catch (DriveSnapshots.Failure expected) {
      assertFalse(expected.toString().contains("secret"));
    }
    assertEquals(0, store.metadata(SyncIdentity.KEY).length());
  }

  @Test
  public void defaultBuildDoesNotStartGoogleConsentFlow() throws Exception {
    Assume.assumeFalse(BuildConfig.DRIVE_OAUTH_ENABLED);
    org.robolectric.android.controller.ActivityController<android.app.Activity> controller =
        Robolectric.buildActivity(android.app.Activity.class).create();
    PlusBilling billing = new PlusBilling(controller.get(), () -> {});
    DriveAuthorization auth = new DriveAuthorization(controller.get(), billing);
    AtomicBoolean failed = new AtomicBoolean();
    auth.connect(
        new DriveAuthorization.Callback() {
          public void connected(DriveAccount.Session session) {
            fail();
          }

          public void failed(String message) {
            failed.set(true);
          }
        });
    assertTrue(failed.get());
    auth.close();
    billing.close();
    controller.destroy();
  }
}

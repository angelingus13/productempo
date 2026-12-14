package com.memora.app;

import static org.junit.Assert.*;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class DriveSnapshotsTest {
  @Test
  public void nativeNetworkPermissionDoesNotOpenWebViewNetwork() {
    org.robolectric.android.controller.ActivityController<SuiteActivity> controller =
        org.robolectric.Robolectric.buildActivity(SuiteActivity.class).create();
    try {
      assertTrue(controller.get().web.getSettings().getBlockNetworkLoads());
      assertFalse(controller.get().web.getSettings().getAllowFileAccess());
      assertFalse(controller.get().web.getSettings().getAllowContentAccess());
    } finally {
      controller.destroy();
    }
  }

  static class Fake implements DriveSnapshots.Http {
    final Queue<DriveSnapshots.Response> responses = new ArrayDeque<>();
    final List<String> paths = new ArrayList<>(), methods = new ArrayList<>();
    byte[] sent;
    String contentType;

    Fake add(int status, Object value) {
      responses.add(
          new DriveSnapshots.Response(status, value.toString().getBytes(StandardCharsets.UTF_8)));
      return this;
    }

    public DriveSnapshots.Response execute(
        String method, String path, String contentType, byte[] body, int limit) throws IOException {
      paths.add(path);
      methods.add(method);
      if (body != null) {
        sent = body;
        this.contentType = contentType;
      }
      if (responses.isEmpty()) throw new IOException("Simulated connection lost");
      return responses.remove();
    }
  }

  JSONObject envelope(String operation) throws Exception {
    return new JSONObject()
        .put("version", 1)
        .put("operation", operation)
        .put("parents", new JSONArray())
        .put(
            "document",
            new JSONObject()
                .put("version", 1)
                .put("space", "space-a")
                .put("records", new JSONObject()));
  }

  JSONObject metadata(String id, JSONObject envelope) throws Exception {
    byte[] bytes = envelope.toString().getBytes(StandardCharsets.UTF_8);
    return new JSONObject()
        .put("id", id)
        .put("version", "1")
        .put("size", String.valueOf(bytes.length))
        .put("md5Checksum", DriveSnapshots.md5(bytes))
        .put("spaces", new JSONArray().put("appDataFolder"))
        .put(
            "appProperties",
            new JSONObject()
                .put("productempo", "snapshot-v1")
                .put("operation", envelope.getString("operation")));
  }

  void read(Fake fake, String id, JSONObject envelope) throws Exception {
    fake.add(200, metadata(id, envelope)).add(200, envelope).add(200, metadata(id, envelope));
  }

  @Test
  public void reservesAppDataId() throws Exception {
    Fake fake =
        new Fake()
            .add(
                200,
                new JSONObject()
                    .put("space", "appDataFolder")
                    .put("ids", new JSONArray().put("id-a")));
    assertEquals("id-a", new DriveSnapshots(fake).reserveId());
    assertTrue(fake.paths.get(0).contains("space=appDataFolder"));
  }

  @Test
  public void publishesThenReadsBackExactPayload() throws Exception {
    JSONObject doc = envelope("op-a");
    Fake fake = new Fake().add(200, new JSONObject().put("id", "id-a"));
    read(fake, "id-a", doc);
    new DriveSnapshots(fake).publish("id-a", doc);
    String body = new String(fake.sent, StandardCharsets.UTF_8);
    assertTrue(body.contains("appDataFolder"));
    assertTrue(body.contains(doc.toString()));
    assertEquals(Arrays.asList("POST", "GET", "GET", "GET"), fake.methods);
    assertTrue(fake.contentType.startsWith("multipart/related; boundary="));
  }

  @Test
  public void duplicateIdRequiresVerifiedContent() throws Exception {
    JSONObject doc = envelope("op-a");
    Fake fake = new Fake().add(409, "ignored");
    read(fake, "id-a", doc);
    new DriveSnapshots(fake).publish("id-a", doc);
    Fake wrong = new Fake().add(409, "ignored");
    read(wrong, "id-a", envelope("other"));
    try {
      new DriveSnapshots(wrong).publish("id-a", doc);
      fail();
    } catch (IOException expected) {
    }
  }

  @Test
  public void interruptedUploadIsNotRetriedOrConfirmed() throws Exception {
    Fake fake = new Fake();
    try {
      new DriveSnapshots(fake).publish("id-a", envelope("op-a"));
      fail();
    } catch (IOException expected) {
    }
    assertEquals(Collections.singletonList("POST"), fake.methods);
  }

  @Test
  public void permissionFailureDoesNotExposeServerBody() throws Exception {
    Fake fake = new Fake().add(401, "secret body");
    try {
      new DriveSnapshots(fake).reserveId();
      fail();
    } catch (DriveSnapshots.Failure expected) {
      assertEquals(401, expected.status);
      assertFalse(expected.toString().contains("secret"));
    }
  }

  @Test
  public void checksumAndConcurrentMetadataChangesAreRejected() throws Exception {
    JSONObject doc = envelope("op-a"), meta = metadata("id-a", doc);
    Fake corrupt = new Fake().add(200, meta).add(200, envelope("op-b"));
    try {
      new DriveSnapshots(corrupt).read("id-a");
      fail();
    } catch (IOException expected) {
    }
    Fake changed =
        new Fake()
            .add(200, meta)
            .add(200, doc)
            .add(200, new JSONObject(meta.toString()).put("version", "2"));
    try {
      new DriveSnapshots(changed).read("id-a");
      fail();
    } catch (IOException expected) {
    }
  }

  @Test
  public void paginatesAndRejectsIncompleteOrRepeatedPages() throws Exception {
    JSONObject entry = metadata("id-a", envelope("op-a"));
    Fake fake =
        new Fake()
            .add(200, new JSONObject().put("files", new JSONArray()).put("nextPageToken", "a+b"))
            .add(200, new JSONObject().put("files", new JSONArray().put(entry)));
    assertEquals(1, new DriveSnapshots(fake).list().length());
    assertTrue(fake.paths.get(1).contains("pageToken=a%2Bb"));
    Fake loop =
        new Fake()
            .add(200, new JSONObject().put("files", new JSONArray()).put("nextPageToken", "same"))
            .add(200, new JSONObject().put("files", new JSONArray()).put("nextPageToken", "same"));
    try {
      new DriveSnapshots(loop).list();
      fail();
    } catch (IOException expected) {
    }
    Fake incomplete =
        new Fake()
            .add(200, new JSONObject().put("incompleteSearch", true).put("files", new JSONArray()));
    try {
      new DriveSnapshots(incomplete).list();
      fail();
    } catch (IOException expected) {
    }
  }

  @Test
  public void wrongSpaceAndPathInjectionNeverDownloadContent() throws Exception {
    JSONObject meta =
        metadata("id-a", envelope("op-a")).put("spaces", new JSONArray().put("drive"));
    Fake fake = new Fake().add(200, meta);
    try {
      new DriveSnapshots(fake).read("id-a");
      fail();
    } catch (IOException expected) {
    }
    assertEquals(1, fake.paths.size());
    try {
      new DriveSnapshots(fake).read("../../anything");
      fail();
    } catch (IllegalArgumentException expected) {
    }
    assertEquals(1, fake.paths.size());
  }

  @Test
  public void selfParentAndDuplicateParentsCannotBePublished() throws Exception {
    JSONObject doc = envelope("op-a").put("parents", new JSONArray().put("id-a"));
    Fake fake = new Fake();
    try {
      new DriveSnapshots(fake).publish("id-a", doc);
      fail();
    } catch (IOException expected) {
    }
    doc.put("parents", new JSONArray().put("id-b").put("id-b"));
    try {
      new DriveSnapshots(fake).publish("id-a", doc);
      fail();
    } catch (IOException expected) {
    }
    assertTrue(fake.paths.isEmpty());
  }

  @Test
  public void malformedDeepAndOversizedResponsesAreRejected() throws Exception {
    try {
      DriveSnapshots.json(new byte[] {(byte) 0xc3, 0x28});
      fail();
    } catch (IOException expected) {
    }
    String deep = "{}";
    for (int i = 0; i < 22; i++) deep = "{\"a\":" + deep + "}";
    try {
      DriveSnapshots.json(deep.getBytes(StandardCharsets.UTF_8));
      fail();
    } catch (IOException expected) {
    }
    try {
      DriveSnapshots.json("{}{}".getBytes(StandardCharsets.UTF_8));
      fail();
    } catch (IOException expected) {
    }
    try {
      GoogleDriveHttp.readBounded(new ByteArrayInputStream(new byte[11]), 10);
      fail();
    } catch (IOException expected) {
    }
    assertEquals(
        10, GoogleDriveHttp.readBounded(new ByteArrayInputStream(new byte[10]), 10).length);
  }

  @Test
  public void invalidHttpPathRejectedBeforeReadingCredentials() throws Exception {
    GoogleDriveHttp http =
        new GoogleDriveHttp(
            () -> {
              throw new AssertionError("Token must not be read");
            });
    try {
      http.execute("GET", "https://other.test", null, null, 100);
      fail();
    } catch (IOException expected) {
    }
    try {
      http.execute("DELETE", "/drive/v3/files/id", null, null, 100);
      fail();
    } catch (IOException expected) {
    }
  }
}

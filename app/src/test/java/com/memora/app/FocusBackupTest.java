package com.memora.app;

import static org.junit.Assert.*;

import android.content.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class FocusBackupTest {
  Context c;
  SharedPreferences prefs;

  @Before
  public void setup() throws Exception {
    c = RuntimeEnvironment.getApplication();
    prefs = FocusShield.prefs(c);
    prefs.edit().clear().commit();
    FocusProfiles.selection(c, "domains", new HashSet<>(Arrays.asList("example.com")));
    JSONObject profiles = FocusProfiles.read(c);
    FocusSchedules.save(
        c,
        new JSONObject()
            .put("id", "study")
            .put("name", "Estudio")
            .put("enabled", true)
            .put("zone", "Europe/Madrid")
            .put("days", new JSONArray("[1,2,3,4,5]"))
            .put("startMinute", 540)
            .put("endMinute", 1020)
            .put("profile", FocusProfiles.profile(profiles, profiles.getString("active"))));
    prefs
        .edit()
        .putBoolean("enabled", true)
        .putBoolean("consent", true)
        .putString("account_token", "private-sentinel")
        .commit();
    FocusBlockSession.start(c, 30);
  }

  @Test
  public void exportContainsConfigurationButNoPermissionsSessionOrPrivateValues() throws Exception {
    String raw = new String(FocusBackup.export(c), StandardCharsets.UTF_8);
    JSONObject root =
        FocusBackup.read(new ByteArrayInputStream(raw.getBytes(StandardCharsets.UTF_8)));
    assertEquals(4, root.length());
    assertEquals("productempo-focus", root.getString("format"));
    assertFalse(raw.contains("private-sentinel"));
    assertFalse(raw.contains("consent"));
    assertFalse(raw.contains("elapsedEnd"));
    assertFalse(raw.contains(FocusBlockSession.KEY));
    assertEquals(1, root.getJSONArray("schedules").length());
  }

  @Test
  public void restoreKeepsConsentLocalPausesSchedulesAndStopsRuntimeSession() throws Exception {
    JSONObject root = FocusBackup.snapshot(c);
    prefs.edit().putBoolean("consent", false).commit();
    FocusBackup.restore(c, root);
    assertFalse(prefs.getBoolean("enabled", true));
    assertFalse(prefs.getBoolean("consent", true));
    assertFalse(FocusSchedules.read(c).getJSONObject(0).getBoolean("enabled"));
    assertEquals(0, FocusBlockSession.read(c).length());
    assertEquals(new HashSet<>(Arrays.asList("example.com")), prefs.getStringSet("domains", null));
    assertTrue(root.getJSONArray("schedules").getJSONObject(0).getBoolean("enabled"));
  }

  @Test
  public void invalidInputCannotModifyAnyPreferences() throws Exception {
    JSONObject root = FocusBackup.snapshot(c);
    Map<String, ?> before = new HashMap<>(prefs.getAll());
    root.getJSONArray("schedules").getJSONObject(0).put("zone", "No/SuchZone");
    try {
      FocusBackup.restore(c, root);
      fail();
    } catch (IllegalArgumentException expected) {
    }
    assertEquals(before, prefs.getAll());
  }

  @Test
  public void recoveryRestoresPreviousListsWithoutReactivatingThem() throws Exception {
    JSONObject root = FocusBackup.snapshot(c);
    FocusProfiles.selection(c, "domains", new HashSet<>(Arrays.asList("before.example")));
    FocusBackup.restore(c, root);
    assertEquals(new HashSet<>(Arrays.asList("example.com")), prefs.getStringSet("domains", null));
    FocusBackup.recover(c);
    assertEquals(
        new HashSet<>(Arrays.asList("before.example")), prefs.getStringSet("domains", null));
    assertFalse(prefs.getBoolean("enabled", true));
    assertFalse(FocusSchedules.read(c).getJSONObject(0).getBoolean("enabled"));
  }

  @Test
  public void importerRejectsOversizeDeepMalformedUtf8AndForeignDocuments() throws Exception {
    Map<String, ?> before = new HashMap<>(prefs.getAll());
    for (byte[] bytes :
        new byte[][] {
          new byte[FocusBackup.MAX_BYTES + 1],
          new byte[] {(byte) 0xc3, 0x28},
          new String(new char[25]).replace('\0', '{').getBytes(StandardCharsets.UTF_8),
          "{\"version\":6,\"items\":[]}".getBytes(StandardCharsets.UTF_8)
        }) {
      try {
        FocusBackup.read(new ByteArrayInputStream(bytes));
        fail();
      } catch (Exception expected) {
      }
    }
    assertEquals(before, prefs.getAll());
  }

  @Test
  public void extraRuntimeFieldsCannotBeImported() throws Exception {
    JSONObject root = FocusBackup.snapshot(c).put("consent", true);
    Map<String, ?> before = new HashMap<>(prefs.getAll());
    try {
      FocusBackup.restore(c, root);
      fail();
    } catch (IllegalArgumentException expected) {
    }
    assertEquals(before, prefs.getAll());
  }

  @Test
  public void productivityDataIsUntouchedByFocusRestore() throws Exception {
    c.deleteDatabase("memora.db");
    SuiteStore store = new SuiteStore(c);
    try {
      store.save(new JSONObject().put("id", "task").put("kind", "task").put("title", "Conservar"));
      String before = store.snapshot().toString();
      FocusBackup.restore(c, FocusBackup.snapshot(c));
      assertEquals(before, store.snapshot().toString());
    } finally {
      store.helper.close();
    }
  }
}

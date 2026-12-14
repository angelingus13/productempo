package com.memora.app;

import static org.junit.Assert.*;

import android.content.*;
import java.util.*;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class FocusBlockSessionTest {
  Context c;

  @Before
  public void setup() throws Exception {
    c = RuntimeEnvironment.getApplication();
    FocusShield.prefs(c).edit().clear().commit();
    FocusProfiles.selection(c, "apps", new HashSet<>(Arrays.asList("com.example.social")));
  }

  @Test
  public void snapshotSurvivesEditingAndDeletingOriginalProfile() throws Exception {
    String original = FocusProfiles.read(c).getString("active");
    FocusBlockSession.start(c, 60, 1000, 100, 1);
    String session = FocusBlockSession.read(c).toString();
    FocusProfiles.selection(c, "apps", new HashSet<>(Arrays.asList("com.example.game")));
    String other = FocusProfiles.create(c, "Nuevo", null);
    FocusProfiles.activate(c, other);
    FocusProfiles.delete(c, original);
    assertEquals(session, FocusBlockSession.read(c).toString());
    assertTrue(
        FocusBlockSession.rules(FocusBlockSession.read(c).getJSONObject("profile"), "apps")
            .contains("com.example.social"));
  }

  @Test
  public void monotonicClockSurvivesWallChangeAndBootFallsBackToDeadline() throws Exception {
    FocusBlockSession.start(c, 1, 1000, 100, 1);
    JSONObject s = FocusBlockSession.read(c);
    assertEquals(30000, FocusBlockSession.remaining(s, 9999999, 30100, 1));
    assertEquals(0, FocusBlockSession.remaining(s, 1000, 60100, 1));
    assertEquals(20000, FocusBlockSession.remaining(s, 41000, 10, 2));
    assertEquals(0, FocusBlockSession.remaining(s, 61000, 10, 2));
  }

  @Test
  public void durationAndActiveSessionValidationPreserveSavedSession() throws Exception {
    for (int minutes : new int[] {0, -1, 1441, Integer.MAX_VALUE})
      try {
        FocusBlockSession.start(c, minutes, 1000, 100, 1);
        fail();
      } catch (IllegalArgumentException expected) {
      }
    assertEquals(0, FocusBlockSession.read(c).length());
    FocusBlockSession.start(c, 1, 1000, 100, 1);
    String before = FocusBlockSession.read(c).toString();
    try {
      FocusBlockSession.start(c, 1, 1001, 101, 1);
      fail();
    } catch (IllegalStateException expected) {
    }
    assertEquals(before, FocusBlockSession.read(c).toString());
    FocusBlockSession.start(c, 1, 61000, 60100, 1);
    assertNotEquals(before, FocusBlockSession.read(c).toString());
  }

  @Test
  public void emptyProfileCannotStart() throws Exception {
    FocusProfiles.activate(c, FocusProfiles.create(c, "Vacío", null));
    try {
      FocusBlockSession.start(c, 1, 1000, 100, 1);
      fail();
    } catch (IllegalArgumentException expected) {
    }
    assertEquals(0, FocusBlockSession.read(c).length());
  }

  @Test
  public void stopDoesNotAlterRulesConsentOrTimer() throws Exception {
    c.deleteDatabase("memora.db");
    SuiteStore store = new SuiteStore(c);
    try {
      store.meta(
          "timer",
          new JSONObject()
              .put("running", true)
              .put("phase", "work")
              .put("duration", 25)
              .put("start", 1)
              .put("end", 100000));
      String timer = store.metadata("timer").toString(),
          profiles = FocusProfiles.read(c).toString();
      FocusShield.prefs(c).edit().putBoolean("enabled", true).putBoolean("consent", true).commit();
      FocusBlockSession.start(c, 1, 1000, 100, 1);
      FocusBlockSession.stop(c);
      assertEquals(0, FocusBlockSession.read(c).length());
      assertEquals(timer, store.metadata("timer").toString());
      assertEquals(profiles, FocusProfiles.read(c).toString());
      assertTrue(FocusShield.prefs(c).getBoolean("enabled", false));
    } finally {
      store.helper.close();
    }
  }

  @Test
  public void invalidStoredSessionIsNotSilentlyOverwritten() throws Exception {
    FocusShield.prefs(c).edit().putString(FocusBlockSession.KEY, "{broken").commit();
    try {
      FocusBlockSession.start(c, 1, 1000, 100, 1);
      fail();
    } catch (JSONException expected) {
    }
    assertEquals("{broken", FocusShield.prefs(c).getString(FocusBlockSession.KEY, null));
    FocusBlockSession.stop(c);
    assertEquals(0, FocusBlockSession.read(c).length());
  }

  @Test
  public void damagedSnapshotCannotBeReportedAsAnActiveSession() throws Exception {
    FocusBlockSession.start(c, 1, 1000, 100, 1);
    JSONObject value = FocusBlockSession.read(c);
    value.getJSONObject("profile").put("apps", new JSONArray()).put("domains", new JSONArray());
    FocusShield.prefs(c).edit().putString(FocusBlockSession.KEY, value.toString()).commit();
    try {
      FocusBlockSession.read(c);
      fail();
    } catch (IllegalArgumentException expected) {
    }
  }

  @Test
  public void staleStopCannotEndAReplacementSession() throws Exception {
    FocusBlockSession.start(c, 1, 1000, 100, 1);
    String old = FocusBlockSession.read(c).getString("id");
    FocusBlockSession.start(c, 1, 61000, 60100, 1);
    String current = FocusBlockSession.read(c).getString("id");
    try {
      FocusBlockSession.stop(c, old);
      fail();
    } catch (IllegalStateException expected) {
    }
    assertEquals(current, FocusBlockSession.read(c).getString("id"));
    FocusBlockSession.stop(c, current);
    assertEquals(0, FocusBlockSession.read(c).length());
  }
}

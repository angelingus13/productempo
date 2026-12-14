package com.memora.app;

import static org.junit.Assert.*;

import android.content.*;
import java.text.SimpleDateFormat;
import java.util.*;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class FocusSchedulesTest {
  Context c;
  JSONObject profile;

  @Before
  public void setup() throws Exception {
    c = RuntimeEnvironment.getApplication();
    FocusShield.prefs(c).edit().clear().commit();
    FocusProfiles.selection(c, "domains", new HashSet<>(Arrays.asList("example.com")));
    JSONObject state = FocusProfiles.read(c);
    profile = FocusProfiles.profile(state, state.getString("active"));
  }

  long at(String value) throws Exception {
    SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT);
    f.setTimeZone(TimeZone.getTimeZone("UTC"));
    return f.parse(value).getTime();
  }

  JSONObject row(int start, int end, int... days) throws Exception {
    JSONArray chosen = new JSONArray();
    for (int d : days) chosen.put(d);
    return new JSONObject()
        .put("id", "schedule-a")
        .put("name", "Estudio")
        .put("enabled", true)
        .put("days", chosen)
        .put("zone", "UTC")
        .put("startMinute", start)
        .put("endMinute", end)
        .put("profile", new JSONObject(profile.toString()));
  }

  @Test
  public void boundariesAreInclusiveAtStartAndExclusiveAtEnd() throws Exception {
    JSONObject row = row(540, 600, 1);
    assertFalse(FocusSchedules.active(row, at("2026-09-28 08:59:59")));
    assertTrue(FocusSchedules.active(row, at("2026-09-28 09:00:00")));
    assertTrue(FocusSchedules.active(row, at("2026-09-28 09:59:59")));
    assertFalse(FocusSchedules.active(row, at("2026-09-28 10:00:00")));
    assertFalse(FocusSchedules.active(row, at("2026-09-29 09:30:00")));
  }

  @Test
  public void overnightUsesTheStartDayAcrossWeekBoundary() throws Exception {
    JSONObject row = row(1320, 120, 7);
    assertTrue(FocusSchedules.active(row, at("2026-09-27 23:00:00")));
    assertTrue(FocusSchedules.active(row, at("2026-09-28 01:59:59")));
    assertFalse(FocusSchedules.active(row, at("2026-09-28 02:00:00")));
    assertFalse(FocusSchedules.active(row, at("2026-09-28 23:00:00")));
  }

  @Test
  public void equalTimesMeanFullLocalDay() throws Exception {
    JSONObject row = row(540, 540, 1);
    assertFalse(FocusSchedules.active(row, at("2026-09-28 08:59:59")));
    assertTrue(FocusSchedules.active(row, at("2026-09-29 08:59:59")));
    assertFalse(FocusSchedules.active(row, at("2026-09-29 09:00:00")));
  }

  @Test
  public void daylightSavingGapAndFoldUseLocalWallTime() throws Exception {
    JSONObject row = row(150, 240, 7).put("zone", "Europe/Madrid");
    assertTrue(FocusSchedules.active(row, at("2026-03-29 01:00:00")));
    assertFalse(FocusSchedules.active(row, at("2026-03-29 02:00:00")));
    row.put("startMinute", 135).put("endMinute", 165);
    assertTrue(FocusSchedules.active(row, at("2026-10-25 00:30:00")));
    assertTrue(FocusSchedules.active(row, at("2026-10-25 01:30:00")));
  }

  @Test
  public void overlapsUnionRulesAndDisabledScheduleDoesNotContribute() throws Exception {
    JSONObject a = row(540, 720, 1), b = row(600, 780, 1).put("id", "schedule-b");
    b.getJSONObject("profile").put("domains", new JSONArray().put("second.example"));
    JSONArray rows = new JSONArray().put(a).put(b);
    FocusSchedules.Selection selected = FocusSchedules.selection(rows, at("2026-09-28 10:30:00"));
    assertEquals(2, selected.count);
    assertEquals(new HashSet<>(Arrays.asList("example.com", "second.example")), selected.domains);
    b.put("enabled", false);
    assertEquals(1, FocusSchedules.selection(rows, at("2026-09-28 10:30:00")).count);
  }

  @Test
  public void persistenceAndProfileEditingDoNotChangeSnapshot() throws Exception {
    JSONObject row = row(540, 600, 1);
    FocusSchedules.update(c, row, null);
    String before = FocusSchedules.read(c).toString();
    FocusProfiles.selection(c, "domains", new HashSet<>(Arrays.asList("changed.example")));
    assertEquals(before, FocusSchedules.read(c).toString());
    TimeZone old = TimeZone.getDefault();
    try {
      TimeZone.setDefault(TimeZone.getTimeZone("Asia/Tokyo"));
      assertTrue(
          FocusSchedules.active(
              FocusSchedules.read(c).getJSONObject(0), at("2026-09-28 09:30:00")));
    } finally {
      TimeZone.setDefault(old);
    }
  }

  @Test
  public void invalidSchedulesLeaveStoredRulesIntact() throws Exception {
    JSONObject row = row(540, 600, 1);
    FocusSchedules.save(c, row);
    String before = FocusSchedules.read(c).toString();
    for (JSONObject bad :
        new JSONObject[] {
          row(540, 600),
          row(-1, 600, 1),
          row(540, 600, 1).put("zone", "Unknown/Zone"),
          row(540, 600, 1, 1)
        }) {
      try {
        FocusSchedules.save(c, bad);
        fail();
      } catch (IllegalArgumentException expected) {
      }
      assertEquals(before, FocusSchedules.read(c).toString());
    }
  }

  @Test
  public void staleEditorCannotOverwriteOrResurrectSchedule() throws Exception {
    JSONObject row = row(540, 600, 1);
    FocusSchedules.update(c, row, null);
    JSONObject changed = new JSONObject(row.toString()).put("name", "Nuevo");
    FocusSchedules.update(c, changed, row);
    try {
      FocusSchedules.update(c, row, row);
      fail();
    } catch (IllegalStateException expected) {
    }
    try {
      FocusSchedules.delete(c, row);
      fail();
    } catch (IllegalStateException expected) {
    }
    FocusSchedules.delete(c, changed);
    assertEquals(0, FocusSchedules.read(c).length());
    try {
      FocusSchedules.update(c, changed, changed);
      fail();
    } catch (IllegalStateException expected) {
    }
  }
}

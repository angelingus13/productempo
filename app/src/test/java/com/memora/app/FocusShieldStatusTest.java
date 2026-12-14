package com.memora.app;

import static org.junit.Assert.*;

import android.content.*;
import android.provider.Settings;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class FocusShieldStatusTest {
  JSONObject work() throws Exception {
    return new JSONObject()
        .put("running", true)
        .put("phase", "work")
        .put("duration", 25)
        .put("end", 2000)
        .put("start", 100);
  }

  String state(JSONObject timer) {
    return FocusShieldStatus.evaluate(true, true, true, true, true, timer, 1000, 1000, 1);
  }

  @Test
  public void disabledAndMissingConsentTakePrecedence() throws Exception {
    assertEquals(
        "disabled",
        FocusShieldStatus.evaluate(false, true, true, true, true, work(), 1000, 1000, 1));
    assertEquals(
        "consent",
        FocusShieldStatus.evaluate(true, false, true, true, true, work(), 1000, 1000, 1));
  }

  @Test
  public void permissionAndRealServiceConnectionAreRequired() throws Exception {
    assertEquals(
        "permission",
        FocusShieldStatus.evaluate(true, true, false, true, true, work(), 1000, 1000, 1));
    assertEquals(
        "disconnected",
        FocusShieldStatus.evaluate(true, true, true, false, true, work(), 1000, 1000, 1));
  }

  @Test
  public void emptyRulesAndUnknownTimerCannotClaimActiveProtection() throws Exception {
    assertEquals(
        "empty", FocusShieldStatus.evaluate(true, true, true, true, false, work(), 1000, 1000, 1));
    assertEquals("unavailable", state(null));
  }

  @Test
  public void workPauseBreakAndResetAreDistinct() throws Exception {
    assertEquals("active", state(work()));
    assertEquals("paused", state(work().put("running", false).put("remaining", 500)));
    assertEquals("break", state(work().put("phase", "break")));
    assertEquals(
        "ready", state(work().put("running", false).put("start", 0).put("remaining", 1500000)));
    assertEquals("ready", state(work().put("end", 999)));
  }

  @Test
  public void usesMonotonicClockAndFallsBackAfterReboot() throws Exception {
    JSONObject t = work().put("end", 999).put("elapsedEnd", 2000).put("clockBoot", 1);
    assertEquals("active", state(t));
    assertEquals("ready", state(t.put("clockBoot", 2)));
  }

  @Test
  public void serviceLifecycleTracksOnlyCurrentConnection() {
    FocusShieldService old = Robolectric.buildService(FocusShieldService.class).create().get();
    FocusShieldService current = Robolectric.buildService(FocusShieldService.class).create().get();
    try {
      old.onServiceConnected();
      assertTrue(FocusShieldService.connected());
      current.onServiceConnected();
      old.onDestroy();
      assertTrue(FocusShieldService.connected());
      current.onUnbind(new Intent());
      assertFalse(FocusShieldService.connected());
      current.onServiceConnected();
      current.onDestroy();
      assertFalse(FocusShieldService.connected());
    } finally {
      old.onDestroy();
      current.onDestroy();
    }
  }

  @Test
  public void disabledMasterSwitchOverridesServiceList() {
    Context c = RuntimeEnvironment.getApplication();
    Settings.Secure.putString(
        c.getContentResolver(),
        Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
        new ComponentName(c, FocusShieldService.class).flattenToString());
    Settings.Secure.putInt(c.getContentResolver(), Settings.Secure.ACCESSIBILITY_ENABLED, 0);
    assertFalse(FocusShield.permission(c));
    Settings.Secure.putInt(c.getContentResolver(), Settings.Secure.ACCESSIBILITY_ENABLED, 1);
    assertTrue(FocusShield.permission(c));
  }

  @Test
  public void openPanelRefreshesAndStopsAfterDismissal() throws Exception {
    org.robolectric.android.controller.ActivityController<android.app.Activity> controller =
        Robolectric.buildActivity(android.app.Activity.class).setup();
    android.app.Activity a = controller.get();
    FocusShieldService service = Robolectric.buildService(FocusShieldService.class).create().get();
    SuiteStore store = new SuiteStore(a);
    android.app.AlertDialog dialog = null;
    try {
      FocusShield.prefs(a)
          .edit()
          .clear()
          .putBoolean("enabled", true)
          .putBoolean("consent", true)
          .putStringSet(
              "apps", new java.util.HashSet<>(java.util.Arrays.asList("com.example.social")))
          .commit();
      Settings.Secure.putInt(a.getContentResolver(), Settings.Secure.ACCESSIBILITY_ENABLED, 1);
      Settings.Secure.putString(
          a.getContentResolver(),
          Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
          new ComponentName(a, FocusShieldService.class).flattenToString());
      service.onServiceConnected();
      store.meta("timer", work().put("end", System.currentTimeMillis() + 60000));
      FocusShield.open(a);
      dialog = org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
      android.widget.TextView summary = findSummary(dialog.getWindow().getDecorView());
      assertNotNull(summary);
      assertTrue(summary.getText().toString().contains("Protección activa"));
      store.meta("timer", work().put("running", false).put("remaining", 1000));
      Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(1));
      assertTrue(summary.getText().toString().contains("Sesión pausada"));
      dialog.dismiss();
      FocusShield.prefs(a).edit().putBoolean("enabled", false).commit();
      Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(2));
      assertTrue(summary.getText().toString().contains("Sesión pausada"));
    } finally {
      if (dialog != null) dialog.dismiss();
      service.onDestroy();
      store.helper.close();
      controller.pause().stop().destroy();
    }
  }

  private android.widget.TextView findSummary(android.view.View view) {
    if (view instanceof android.widget.TextView
        && ((android.widget.TextView) view).getText().toString().contains("La protección del Pomodoro"))
      return (android.widget.TextView) view;
    if (view instanceof android.view.ViewGroup) {
      android.view.ViewGroup group = (android.view.ViewGroup) view;
      for (int i = 0; i < group.getChildCount(); i++) {
        android.widget.TextView found = findSummary(group.getChildAt(i));
        if (found != null) return found;
      }
    }
    return null;
  }
}

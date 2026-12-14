package com.memora.app;

import static org.junit.Assert.*;

import android.accessibilityservice.AccessibilityService;
import android.view.accessibility.*;
import java.util.*;
import org.json.JSONObject;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import org.robolectric.shadow.api.Shadow;
import org.robolectric.shadows.ShadowAccessibilityService;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class FocusShieldServiceTest {
  public static class TestService extends FocusShieldService {
    String foreground = "com.example.social";

    @Override
    public AccessibilityNodeInfo getRootInActiveWindow() {
      AccessibilityNodeInfo n = AccessibilityNodeInfo.obtain();
      n.setPackageName(foreground);
      return n;
    }
  }

  TestService service;
  SuiteStore store;
  ShadowAccessibilityService shadow;

  @Before
  public void setup() throws Exception {
    RuntimeEnvironment.getApplication().deleteDatabase("memora.db");
    service = Robolectric.buildService(TestService.class).create().get();
    shadow = Shadow.extract(service);
    store = new SuiteStore(service);
    FocusShield.prefs(service)
        .edit()
        .clear()
        .putBoolean("enabled", true)
        .putBoolean("consent", true)
        .putStringSet(
            "apps", new HashSet<>(Arrays.asList("com.example.social", "com.android.settings")))
        .commit();
    timer(true, "work", System.currentTimeMillis() + 60000);
  }

  void timer(boolean running, String phase, long end) throws Exception {
    store.meta(
        "timer",
        new JSONObject()
            .put("duration", 25)
            .put("running", running)
            .put("phase", phase)
            .put("start", 0)
            .put("end", end));
  }

  void event(String pkg) {
    AccessibilityEvent e = AccessibilityEvent.obtain(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED);
    e.setPackageName(pkg);
    service.onAccessibilityEvent(e);
    e.recycle();
  }

  @After
  public void close() {
    store.helper.close();
    service.onDestroy();
  }

  @Test
  public void selectedAppDuringWorkReturnsHome() {
    event("com.example.social");
    assertEquals(
        Collections.singletonList(AccessibilityService.GLOBAL_ACTION_HOME),
        shadow.getGlobalActionsPerformed());
  }

  @Test
  public void disabledOrUnconsentedServiceNeverActs() {
    FocusShield.prefs(service).edit().putBoolean("enabled", false).commit();
    event("com.example.social");
    FocusShield.prefs(service)
        .edit()
        .putBoolean("enabled", true)
        .putBoolean("consent", false)
        .commit();
    event("com.example.social");
    assertTrue(shadow.getGlobalActionsPerformed().isEmpty());
  }

  @Test
  public void pauseBreakAndExpiryDoNotAct() throws Exception {
    timer(false, "work", System.currentTimeMillis() + 1000);
    event("com.example.social");
    timer(true, "break", System.currentTimeMillis() + 1000);
    event("com.example.social");
    timer(true, "work", 1);
    event("com.example.social");
    assertTrue(shadow.getGlobalActionsPerformed().isEmpty());
  }

  @Test
  public void essentialAndDelayedEventsDoNotDisruptAnotherApp() {
    service.foreground = "com.android.settings";
    event("com.android.settings");
    event("com.example.social");
    assertTrue(shadow.getGlobalActionsPerformed().isEmpty());
  }

  @Test
  public void independentSessionContinuesWhenPomodoroIsPaused() throws Exception {
    FocusBlockSession.start(service, 1);
    timer(false, "work", 0);
    event("com.example.social");
    assertEquals(
        Collections.singletonList(AccessibilityService.GLOBAL_ACTION_HOME),
        shadow.getGlobalActionsPerformed());
  }

  @Test
  public void independentRulesStayFixedWhilePomodoroUsesNewProfile() throws Exception {
    FocusBlockSession.start(service, 1);
    FocusProfiles.selection(service, "apps", new HashSet<>(Arrays.asList("com.example.game")));
    event("com.example.social");
    service.foreground = "com.example.game";
    event("com.example.game");
    assertEquals(2, shadow.getGlobalActionsPerformed().size());
    timer(false, "work", 0);
    event("com.example.game");
    assertEquals(2, shadow.getGlobalActionsPerformed().size());
    service.foreground = "com.example.social";
    event("com.example.social");
    assertEquals(3, shadow.getGlobalActionsPerformed().size());
  }

  @Test
  public void independentSessionStopsAndNeverOverridesDisabledProtection() throws Exception {
    FocusBlockSession.start(service, 1);
    timer(false, "work", 0);
    FocusShield.prefs(service).edit().putBoolean("enabled", false).commit();
    event("com.example.social");
    assertTrue(shadow.getGlobalActionsPerformed().isEmpty());
    FocusShield.prefs(service).edit().putBoolean("enabled", true).commit();
    FocusBlockSession.stop(service);
    event("com.example.social");
    assertTrue(shadow.getGlobalActionsPerformed().isEmpty());
  }

  private JSONObject allDaySchedule() throws Exception {
    JSONObject state = FocusProfiles.read(service);
    return new JSONObject()
        .put("id", "schedule-all")
        .put("name", "Todo el día")
        .put("enabled", true)
        .put("zone", "UTC")
        .put("startMinute", 0)
        .put("endMinute", 0)
        .put("days", new org.json.JSONArray("[1,2,3,4,5,6,7]"))
        .put("profile", FocusProfiles.profile(state, state.getString("active")));
  }

  @Test
  public void scheduledRulesApplyWithoutPomodoroAndCanBePaused() throws Exception {
    timer(false, "work", 0);
    JSONObject row = allDaySchedule();
    FocusSchedules.save(service, row);
    event("com.example.social");
    assertEquals(1, shadow.getGlobalActionsPerformed().size());
    FocusSchedules.save(service, row.put("enabled", false));
    event("com.example.social");
    assertEquals(1, shadow.getGlobalActionsPerformed().size());
  }

  @Test
  public void connectedServiceChecksForegroundAndUnbindCancelsChecks() throws Exception {
    timer(false, "work", 0);
    FocusSchedules.save(service, allDaySchedule());
    service.onServiceConnected();
    Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
    assertEquals(1, shadow.getGlobalActionsPerformed().size());
    service.onUnbind(new android.content.Intent());
    Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMinutes(2));
    assertEquals(1, shadow.getGlobalActionsPerformed().size());
  }
}

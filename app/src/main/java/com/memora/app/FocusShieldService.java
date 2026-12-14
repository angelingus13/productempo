package com.memora.app;

import android.accessibilityservice.AccessibilityService;
import android.content.SharedPreferences;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Toast;
import java.util.Collections;
import java.util.List;

/** Explicit, local rules only. No visit log, network request, or page text collection. */
public class FocusShieldService extends AccessibilityService {
  private static volatile FocusShieldService activeService;

  static boolean connected() {
    return activeService != null;
  }

  @Override
  protected void onServiceConnected() {
    super.onServiceConnected();
    activeService = this;
    scheduleChecks.post(checkSchedule);
  }

  @Override
  public boolean onUnbind(android.content.Intent intent) {
    scheduleChecks.removeCallbacks(checkSchedule);
    if (activeService == this) activeService = null;
    return super.onUnbind(intent);
  }

  @Override
  public void onDestroy() {
    scheduleChecks.removeCallbacks(checkSchedule);
    if (activeService == this) activeService = null;
    super.onDestroy();
  }

  private final android.os.Handler scheduleChecks =
      new android.os.Handler(android.os.Looper.getMainLooper());
  private final Runnable checkSchedule =
      new Runnable() {
        @Override
        public void run() {
          if (activeService != FocusShieldService.this) return;
          try {
            if (FocusSchedules.read(FocusShieldService.this).length() > 0
                && FocusShield.prefs(FocusShieldService.this).getBoolean("enabled", false)
                && FocusShield.prefs(FocusShieldService.this).getBoolean("consent", false)) {
              AccessibilityNodeInfo root = getRootInActiveWindow();
              if (root != null) {
                CharSequence pkg = root.getPackageName();
                root.recycle();
                if (pkg != null) {
                  AccessibilityEvent event =
                      AccessibilityEvent.obtain(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED);
                  try {
                    event.setPackageName(pkg);
                    onAccessibilityEvent(event);
                  } finally {
                    event.recycle();
                  }
                }
              }
            }
          } catch (Exception unavailable) {
            /* Recheck on the next boundary or accessibility event. */
          }
          scheduleChecks.postDelayed(
              this, Math.max(1000, 60000 - System.currentTimeMillis() % 60000));
        }
      };

  private long lastAction = -2000;

  @Override
  public void onAccessibilityEvent(AccessibilityEvent event) {
    SharedPreferences prefs = FocusShield.prefs(this);
    if (!prefs.getBoolean("consent", false)
        || !prefs.getBoolean("enabled", false)
        || event.getPackageName() == null) return;
    String pkg = event.getPackageName().toString();
    if (FocusShield.protectedPackages(this).contains(pkg)) return;
    long elapsed = SystemClock.elapsedRealtime(), wall = System.currentTimeMillis();
    int boot = SuiteAlarm.bootCount(this);
    java.util.Set<String> independentApps = new java.util.HashSet<>(),
        independentDomains = new java.util.HashSet<>();
    try {
      org.json.JSONObject session = FocusBlockSession.read(this);
      if (FocusBlockSession.remaining(session, wall, elapsed, boot) > 0) {
        independentApps = FocusBlockSession.rules(session.getJSONObject("profile"), "apps");
        independentDomains = FocusBlockSession.rules(session.getJSONObject("profile"), "domains");
      }
    } catch (Exception invalidSession) {
      /* Keep Pomodoro usable if the separate session is invalid. */
    }
    try {
      FocusSchedules.Selection scheduled = FocusSchedules.selection(this, wall);
      independentApps.addAll(scheduled.apps);
      independentDomains.addAll(scheduled.domains);
    } catch (Exception invalidSchedules) {
      /* Other protection remains available. */
    }
    java.util.Set<String> apps = new java.util.HashSet<>(independentApps),
        domains = new java.util.HashSet<>(independentDomains);
    apps.addAll(prefs.getStringSet("apps", Collections.emptySet()));
    domains.addAll(prefs.getStringSet("domains", Collections.emptySet()));
    if (!apps.contains(pkg) && !(pkg.equals("com.android.chrome") && !domains.isEmpty())) return;
    SuiteStore store = new SuiteStore(this);
    try {
      boolean pomodoro = false;
      try {
        pomodoro = FocusRules.active(store.metadata("timer"), wall, elapsed, boot);
      } catch (Exception unavailableTimer) {
        /* Independent sessions do not depend on SQLite. */
      }
      if (!pomodoro) {
        apps = independentApps;
        domains = independentDomains;
      }
      boolean appBlocked = apps.contains(pkg);
      boolean inspectChrome = pkg.equals("com.android.chrome") && !domains.isEmpty();
      if (!appBlocked && !inspectChrome) return;
      if (!appBlocked && elapsed - lastAction < 1200) return;
      if (appBlocked) {
        AccessibilityNodeInfo current = getRootInActiveWindow();
        if (current == null) return;
        try {
          if (!pkg.contentEquals(current.getPackageName() == null ? "" : current.getPackageName()))
            return;
        } finally {
          current.recycle();
        }
      }
      boolean blocked = appBlocked;
      if (!blocked) {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return;
        try {
          // Never inspect another active app because a delayed Chrome event arrived.
          if (!pkg.contentEquals(root.getPackageName() == null ? "" : root.getPackageName()))
            return;
          List<AccessibilityNodeInfo> bars =
              root.findAccessibilityNodeInfosByViewId("com.android.chrome:id/url_bar");
          for (AccessibilityNodeInfo bar : bars) {
            try {
              if (!bar.isFocused()
                  && bar.getText() != null
                  && FocusRules.blockedDomain(bar.getText().toString(), domains)) blocked = true;
            } finally {
              bar.recycle();
            }
          }
        } finally {
          root.recycle();
        }
      }
      if (blocked && performGlobalAction(GLOBAL_ACTION_HOME)) {
        lastAction = elapsed;
        Toast.makeText(
                this,
                "Tu sesión de enfoque sigue activa. Puedes detener la protección en Productempo.",
                Toast.LENGTH_SHORT)
            .show();
      }
    } catch (Exception unavailable) {
      /* A failed check must leave the user's device usable. */
    } finally {
      store.helper.close();
    }
  }

  @Override
  public void onInterrupt() {}
}

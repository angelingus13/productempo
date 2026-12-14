package com.memora.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.SystemClock;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import org.json.JSONObject;

/** Read-only state, using the same clock and session rules as the blocking service. */
final class FocusShieldStatus {
  static String read(Context context) {
    SharedPreferences prefs = FocusShield.prefs(context);
    Set<String> apps = new HashSet<>(prefs.getStringSet("apps", Collections.emptySet()));
    apps.removeAll(FocusShield.protectedPackages(context));
    boolean selected =
        !apps.isEmpty() || !prefs.getStringSet("domains", Collections.emptySet()).isEmpty();
    JSONObject timer = null;
    SuiteStore store = new SuiteStore(context);
    try {
      timer = store.metadata("timer");
    } catch (Exception unavailable) {
      /* Expose uncertainty; never claim protection is active. */
    } finally {
      store.helper.close();
    }
    try {
      if (prefs.getBoolean("enabled", false)
          && prefs.getBoolean("consent", false)
          && FocusShield.permission(context)
          && FocusShieldService.connected()
          && FocusBlockSession.remaining(context) > 0) return "independent";
    } catch (Exception invalidSession) {
      /* Do not claim the independent session is active. */
    }
    try {
      if (prefs.getBoolean("enabled", false)
          && prefs.getBoolean("consent", false)
          && FocusShield.permission(context)
          && FocusShieldService.connected()
          && FocusSchedules.selection(context, System.currentTimeMillis()).count > 0)
        return "scheduled";
    } catch (Exception invalidSchedules) {
      /* Do not report invalid schedules as protection. */
    }
    return evaluate(
        prefs.getBoolean("enabled", false),
        prefs.getBoolean("consent", false),
        FocusShield.permission(context),
        FocusShieldService.connected(),
        selected,
        timer,
        System.currentTimeMillis(),
        SystemClock.elapsedRealtime(),
        SuiteAlarm.bootCount(context));
  }

  static String evaluate(
      boolean enabled,
      boolean consent,
      boolean permission,
      boolean connected,
      boolean selected,
      JSONObject timer,
      long wall,
      long elapsed,
      int boot) {
    if (!enabled) return "disabled";
    if (!consent) return "consent";
    if (!permission) return "permission";
    if (!connected) return "disconnected";
    if (!selected) return "empty";
    if (timer == null) return "unavailable";
    if (FocusRules.active(timer, wall, elapsed, boot)) return "active";
    if (timer.optBoolean("running") && !"work".equals(timer.optString("phase"))) return "break";
    if (!timer.optBoolean("running")
        && timer.optLong("start") > 0
        && timer.optLong("remaining") > 0) return "paused";
    return "ready";
  }

  static String text(Context context) {
    switch (read(context)) {
      case "scheduled":
        return "Horario de bloqueo activo: continúa durante pausas y descansos";
      case "independent":
        return "Bloqueo independiente activo: continúa durante pausas y descansos";
      case "active":
        return "Protección activa durante esta sesión de trabajo";
      case "disabled":
        return "Protección desactivada";
      case "consent":
        return "Falta aceptar cómo funciona la protección";
      case "permission":
        return "Falta activar el servicio en los ajustes de Android";
      case "disconnected":
        return "Android todavía no ha conectado el servicio. La protección no está activa";
      case "empty":
        return "Elige alguna app o dominio para proteger tu enfoque";
      case "unavailable":
        return "No se puede comprobar la sesión. La protección no está confirmada";
      case "break":
        return "Estás en un descanso: las apps y webs están disponibles";
      case "paused":
        return "Sesión pausada: las apps y webs están disponibles";
      default:
        return "Preparada para tu próxima sesión de trabajo";
    }
  }
}

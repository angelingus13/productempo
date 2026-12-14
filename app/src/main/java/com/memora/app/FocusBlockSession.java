package com.memora.app;

import android.content.Context;
import android.os.SystemClock;
import java.util.*;
import org.json.*;

/** A bounded local session with its own immutable rules and clock, independent of Pomodoro. */
final class FocusBlockSession {
  static final String KEY = "block_session_v1";

  static JSONObject read(Context c) throws Exception {
    String raw = FocusShield.prefs(c).getString(KEY, null);
    if (raw == null) return new JSONObject();
    JSONObject value = new JSONObject(raw);
    if (value.getInt("version") != 1
        || value.getLong("end") <= value.getLong("start")
        || value.getLong("end") - value.getLong("start") > 86400000L
        || value.getLong("elapsedEnd") - value.getLong("elapsedStart")
            != value.getLong("end") - value.getLong("start"))
      throw new IllegalArgumentException("Sesión de bloqueo inválida");
    JSONObject profile = value.getJSONObject("profile");
    FocusProfiles.validate(
        new JSONObject()
            .put("version", 1)
            .put("active", profile.getString("id"))
            .put("profiles", new JSONArray().put(profile)));
    if (profile.getJSONArray("apps").length() == 0 && profile.getJSONArray("domains").length() == 0)
      throw new IllegalArgumentException("La sesión no contiene reglas");
    return value;
  }

  static long remaining(JSONObject value, long wall, long elapsed, int boot) {
    if (value.length() == 0) return 0;
    if (boot >= 0 && value.optInt("clockBoot", -1) == boot && value.has("elapsedEnd"))
      return Math.max(0, value.optLong("elapsedEnd") - elapsed);
    return Math.max(0, value.optLong("end") - wall);
  }

  static long remaining(Context c) throws Exception {
    return remaining(
        read(c),
        System.currentTimeMillis(),
        SystemClock.elapsedRealtime(),
        SuiteAlarm.bootCount(c));
  }

  static synchronized void start(Context c, int minutes) throws Exception {
    start(
        c,
        minutes,
        System.currentTimeMillis(),
        SystemClock.elapsedRealtime(),
        SuiteAlarm.bootCount(c));
  }

  static synchronized void start(Context c, int minutes, long wall, long elapsed, int boot)
      throws Exception {
    if (minutes < 1 || minutes > 1440)
      throw new IllegalArgumentException("Elige entre 1 y 1440 minutos");
    if (remaining(read(c), wall, elapsed, boot) > 0)
      throw new IllegalStateException("Ya hay una sesión de bloqueo en marcha");
    JSONObject state = FocusProfiles.read(c);
    JSONObject profile =
        new JSONObject(FocusProfiles.profile(state, state.getString("active")).toString());
    Set<String> apps = rules(profile, "apps");
    apps.removeAll(FocusShield.protectedPackages(c));
    if (apps.isEmpty() && rules(profile, "domains").isEmpty())
      throw new IllegalArgumentException("Elige apps o dominios para este perfil");
    JSONArray allowed = new JSONArray();
    for (String app : new TreeSet<>(apps)) allowed.put(app);
    profile.put("apps", allowed);
    long duration = minutes * 60000L;
    JSONObject value =
        new JSONObject()
            .put("version", 1)
            .put("id", UUID.randomUUID().toString())
            .put("start", wall)
            .put("end", Math.addExact(wall, duration))
            .put("elapsedStart", elapsed)
            .put("elapsedEnd", Math.addExact(elapsed, duration))
            .put("clockBoot", boot)
            .put("profile", profile);
    if (!FocusShield.prefs(c).edit().putString(KEY, value.toString()).commit())
      throw new IllegalStateException("No se pudo guardar la sesión");
  }

  static synchronized void stop(Context c, String expectedId) throws Exception {
    if (!expectedId.equals(read(c).optString("id")))
      throw new IllegalStateException("La sesión cambió; vuelve a abrirla antes de finalizar");
    stop(c);
  }

  static synchronized void stop(Context c) throws Exception {
    if (!FocusShield.prefs(c).edit().remove(KEY).commit())
      throw new IllegalStateException("No se pudo finalizar la sesión");
  }

  static Set<String> rules(JSONObject profile, String key) throws Exception {
    Set<String> out = new HashSet<>();
    JSONArray list = profile.getJSONArray(key);
    if (list.length() > 100) throw new IllegalArgumentException("Demasiadas reglas");
    for (int i = 0; i < list.length(); i++) out.add(list.getString(i));
    return out;
  }
}

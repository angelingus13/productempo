package com.memora.app;

import android.content.Context;
import java.util.*;
import org.json.*;

/** Wall-clock weekly windows: start inclusive, end exclusive, using each rule's explicit zone. */
final class FocusSchedules {
  static final String KEY = "schedules_v1";
  static final Set<String> ZONES = new HashSet<>(Arrays.asList(TimeZone.getAvailableIDs()));

  static synchronized JSONArray read(Context c) throws Exception {
    String raw = FocusShield.prefs(c).getString(KEY, null);
    if (raw == null) return new JSONArray();
    JSONObject state = new JSONObject(raw);
    if (state.getInt("version") != 1)
      throw new IllegalArgumentException("Formato de horarios desconocido");
    JSONArray rows = state.getJSONArray("rows");
    validate(rows);
    return rows;
  }

  static void validate(JSONArray rows) throws Exception {
    if (rows.length() > 20) throw new IllegalArgumentException("Puedes guardar hasta 20 horarios");
    Set<String> ids = new HashSet<>();
    for (int i = 0; i < rows.length(); i++) {
      JSONObject row = rows.getJSONObject(i);
      String id = row.getString("id"), name = row.getString("name");
      if (!id.matches("[a-zA-Z0-9_-]{1,128}") || !ids.add(id))
        throw new IllegalArgumentException("Identidad de horario inválida");
      if (name.trim().isEmpty() || name.length() > 60)
        throw new IllegalArgumentException("Nombre de 1 a 60 caracteres");
      if (!(row.get("enabled") instanceof Boolean) || !ZONES.contains(row.getString("zone")))
        throw new IllegalArgumentException("Zona horaria o estado inválido");
      for (String key : new String[] {"startMinute", "endMinute"}) {
        Object n = row.get(key);
        int value = row.getInt(key);
        if (!(n instanceof Number)
            || !n.toString().equals(String.valueOf(value))
            || value < 0
            || value > 1439) throw new IllegalArgumentException("Hora inválida");
      }
      JSONArray days = row.getJSONArray("days");
      Set<Integer> seen = new HashSet<>();
      if (days.length() < 1 || days.length() > 7)
        throw new IllegalArgumentException("Elige al menos un día");
      for (int n = 0; n < days.length(); n++) {
        Object raw = days.get(n);
        int d = days.getInt(n);
        if (!(raw instanceof Number)
            || !raw.toString().equals(String.valueOf(d))
            || d < 1
            || d > 7
            || !seen.add(d)) throw new IllegalArgumentException("Día inválido");
      }
      JSONObject profile = row.getJSONObject("profile");
      FocusProfiles.validate(
          new JSONObject()
              .put("version", 1)
              .put("active", profile.getString("id"))
              .put("profiles", new JSONArray().put(profile)));
      if (profile.getJSONArray("apps").length() == 0
          && profile.getJSONArray("domains").length() == 0)
        throw new IllegalArgumentException("El perfil debe incluir apps o dominios");
    }
  }

  static synchronized void update(Context c, JSONObject row, JSONObject expected) throws Exception {
    checkExpected(read(c), row.getString("id"), expected);
    save(c, row);
  }

  static synchronized void delete(Context c, JSONObject expected) throws Exception {
    checkExpected(read(c), expected.getString("id"), expected);
    remove(c, expected.getString("id"));
  }

  private static void checkExpected(JSONArray rows, String id, JSONObject expected)
      throws Exception {
    JSONObject found = null;
    for (int i = 0; i < rows.length(); i++)
      if (id.equals(rows.getJSONObject(i).getString("id"))) found = rows.getJSONObject(i);
    if (!EditorDrafts.equal(found, expected))
      throw new IllegalStateException("El horario cambió; vuelve a abrirlo antes de guardar");
  }

  static synchronized void save(Context c, JSONObject row) throws Exception {
    JSONArray rows = read(c), next = new JSONArray();
    boolean found = false;
    for (int i = 0; i < rows.length(); i++) {
      JSONObject old = rows.getJSONObject(i);
      if (old.getString("id").equals(row.getString("id"))) {
        next.put(row);
        found = true;
      } else next.put(old);
    }
    if (!found) next.put(row);
    persist(c, next);
  }

  static synchronized void remove(Context c, String id) throws Exception {
    JSONArray rows = read(c), next = new JSONArray();
    for (int i = 0; i < rows.length(); i++)
      if (!id.equals(rows.getJSONObject(i).getString("id"))) next.put(rows.getJSONObject(i));
    persist(c, next);
  }

  private static void persist(Context c, JSONArray rows) throws Exception {
    validate(rows);
    if (!FocusShield.prefs(c)
        .edit()
        .putString(KEY, new JSONObject().put("version", 1).put("rows", rows).toString())
        .commit()) throw new IllegalStateException("No se pudo guardar el horario");
  }

  static boolean active(JSONObject row, long wall) throws Exception {
    if (!row.getBoolean("enabled")) return false;
    Calendar date = new GregorianCalendar(TimeZone.getTimeZone(row.getString("zone")));
    date.setTimeInMillis(wall);
    int day = (date.get(Calendar.DAY_OF_WEEK) + 5) % 7 + 1;
    int minute = date.get(Calendar.HOUR_OF_DAY) * 60 + date.get(Calendar.MINUTE);
    int start = row.getInt("startMinute"), end = row.getInt("endMinute");
    Set<Integer> days = new HashSet<>();
    JSONArray raw = row.getJSONArray("days");
    for (int i = 0; i < raw.length(); i++) days.add(raw.getInt(i));
    if (start < end) return days.contains(day) && minute >= start && minute < end;
    return (minute >= start && days.contains(day))
        || (minute < end && days.contains(day == 1 ? 7 : day - 1));
  }

  static Selection selection(Context c, long wall) throws Exception {
    return selection(read(c), wall);
  }

  static Selection selection(JSONArray rows, long wall) throws Exception {
    Selection result = new Selection();
    for (int i = 0; i < rows.length(); i++) {
      JSONObject row = rows.getJSONObject(i);
      if (!active(row, wall)) continue;
      result.count++;
      JSONObject profile = row.getJSONObject("profile");
      result.apps.addAll(FocusBlockSession.rules(profile, "apps"));
      result.domains.addAll(FocusBlockSession.rules(profile, "domains"));
    }
    return result;
  }

  static final class Selection {
    final Set<String> apps = new HashSet<>(), domains = new HashSet<>();
    int count;
  }
}

package com.memora.app;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.*;
import org.json.*;

/** One atomic preference commit keeps the active profile and legacy service selection in step. */
final class FocusProfiles {
  private static final String KEY = "profiles_v1";

  static synchronized JSONObject read(Context c) throws Exception {
    SharedPreferences prefs = FocusShield.prefs(c);
    String raw = prefs.getString(KEY, null);
    if (raw != null) {
      JSONObject state = new JSONObject(raw);
      validate(state);
      return state;
    }
    String id = UUID.randomUUID().toString();
    JSONObject row =
        new JSONObject()
            .put("id", id)
            .put("name", "Mi enfoque")
            .put("apps", array(prefs.getStringSet("apps", Collections.emptySet())))
            .put("domains", array(prefs.getStringSet("domains", Collections.emptySet())));
    JSONObject state =
        new JSONObject()
            .put("version", 1)
            .put("active", id)
            .put("profiles", new JSONArray().put(row));
    persist(c, state);
    return state;
  }

  static JSONObject profile(JSONObject state, String id) throws Exception {
    JSONArray rows = state.getJSONArray("profiles");
    for (int i = 0; i < rows.length(); i++)
      if (id.equals(rows.getJSONObject(i).getString("id"))) return rows.getJSONObject(i);
    throw new IllegalArgumentException("El perfil ya no existe");
  }

  static synchronized String create(Context c, String name, String sourceId) throws Exception {
    JSONObject state = read(c);
    JSONArray rows = state.getJSONArray("profiles");
    if (rows.length() >= 50) throw new IllegalArgumentException("Puedes guardar hasta 50 perfiles");
    JSONObject row =
        sourceId != null
            ? new JSONObject(profile(state, sourceId).toString())
            : new JSONObject().put("apps", new JSONArray()).put("domains", new JSONArray());
    String id = UUID.randomUUID().toString();
    row.put("id", id).put("name", name.trim());
    rows.put(row);
    persist(c, state);
    return id;
  }

  static synchronized void rename(Context c, String id, String name) throws Exception {
    JSONObject state = read(c);
    profile(state, id).put("name", name.trim());
    persist(c, state);
  }

  static synchronized void activate(Context c, String id) throws Exception {
    JSONObject state = read(c);
    profile(state, id);
    state.put("active", id);
    persist(c, state);
  }

  static synchronized void delete(Context c, String id) throws Exception {
    JSONObject state = read(c);
    profile(state, id);
    JSONArray rows = state.getJSONArray("profiles");
    if (rows.length() == 1) throw new IllegalArgumentException("Conserva al menos un perfil");
    if (id.equals(state.getString("active")))
      throw new IllegalArgumentException("Activa otro perfil antes de eliminar este");
    JSONArray kept = new JSONArray();
    for (int i = 0; i < rows.length(); i++)
      if (!rows.getJSONObject(i).getString("id").equals(id)) kept.put(rows.getJSONObject(i));
    state.put("profiles", kept);
    persist(c, state);
  }

  static synchronized void selection(Context c, String kind, Set<String> values) throws Exception {
    selection(c, kind, values, read(c).getString("active"));
  }

  static synchronized void selection(Context c, String kind, Set<String> values, String expectedId)
      throws Exception {
    if (!kind.equals("apps") && !kind.equals("domains"))
      throw new IllegalArgumentException("Selección desconocida");
    JSONObject state = read(c);
    if (!state.getString("active").equals(expectedId))
      throw new IllegalStateException("El perfil cambió; vuelve a abrir la selección");
    Set<String> clean = new HashSet<>(values);
    if (kind.equals("apps")) clean.removeAll(FocusShield.protectedPackages(c));
    profile(state, expectedId).put(kind, array(clean));
    persist(c, state);
  }

  private static JSONArray array(Set<String> values) {
    JSONArray out = new JSONArray();
    for (String value : new TreeSet<>(values)) out.put(value);
    return out;
  }

  private static Set<String> values(JSONArray array) throws Exception {
    Set<String> result = new HashSet<>();
    for (int i = 0; i < array.length(); i++) result.add(array.getString(i));
    return result;
  }

  static void validate(JSONObject state) throws Exception {
    if (state.getInt("version") != 1)
      throw new IllegalArgumentException("Formato de perfiles no compatible");
    JSONArray rows = state.getJSONArray("profiles");
    if (rows.length() < 1 || rows.length() > 50)
      throw new IllegalArgumentException("Número de perfiles inválido");
    Set<String> ids = new HashSet<>(), names = new HashSet<>();
    for (int i = 0; i < rows.length(); i++) {
      JSONObject row = rows.getJSONObject(i);
      String id = row.getString("id"), name = row.getString("name");
      if (!id.matches("[a-zA-Z0-9_-]{1,128}") || !ids.add(id))
        throw new IllegalArgumentException("Identidad de perfil inválida");
      if (name.trim().isEmpty()
          || name.length() > 60
          || !names.add(name.trim().toLowerCase(Locale.ROOT)))
        throw new IllegalArgumentException("Usa un nombre único de 1 a 60 caracteres");
      for (String kind : new String[] {"apps", "domains"}) {
        JSONArray list = row.getJSONArray(kind);
        if (list.length() > 100)
          throw new IllegalArgumentException("Elige hasta 100 apps o dominios por perfil");
        Set<String> unique = new HashSet<>();
        for (int n = 0; n < list.length(); n++) {
          Object raw = list.get(n);
          if (!(raw instanceof String)) throw new IllegalArgumentException("Regla inválida");
          String value = (String) raw;
          if (!unique.add(value)
              || value.length() > 253
              || (kind.equals("domains")
                  ? !value.equals(FocusRules.domain(value))
                  : !value.matches("[a-zA-Z0-9_]+(\\.[a-zA-Z0-9_]+)+")))
            throw new IllegalArgumentException("Regla inválida");
        }
      }
    }
    if (!ids.contains(state.getString("active")))
      throw new IllegalArgumentException("Perfil activo no encontrado");
  }

  private static void persist(Context c, JSONObject state) throws Exception {
    validate(state);
    JSONObject active = profile(state, state.getString("active"));
    Set<String> apps = values(active.getJSONArray("apps"));
    apps.removeAll(FocusShield.protectedPackages(c));
    if (!FocusShield.prefs(c)
        .edit()
        .putString(KEY, state.toString())
        .putStringSet("apps", apps)
        .putStringSet("domains", values(active.getJSONArray("domains")))
        .commit()) throw new IllegalStateException("No se pudieron guardar los perfiles");
  }
}

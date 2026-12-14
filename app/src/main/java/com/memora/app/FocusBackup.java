package com.memora.app;

import android.content.Context;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.*;

/** Portable configuration only. Runtime sessions, permissions and consent never cross devices. */
final class FocusBackup {
  static final int MAX_BYTES = 4 * 1024 * 1024;
  static final String RECOVERY = "focus_config_recovery_v1";

  static JSONObject snapshot(Context c) throws Exception {
    synchronized (FocusProfiles.class) {
      synchronized (FocusSchedules.class) {
        return new JSONObject()
            .put("format", "productempo-focus")
            .put("version", 1)
            .put("profiles", FocusProfiles.read(c))
            .put("schedules", FocusSchedules.read(c));
      }
    }
  }

  static byte[] export(Context c) throws Exception {
    byte[] bytes = snapshot(c).toString(2).getBytes(StandardCharsets.UTF_8);
    if (bytes.length > MAX_BYTES) throw new IllegalArgumentException("La copia supera 4 MB");
    return bytes;
  }

  static JSONObject read(InputStream in) throws Exception {
    if (in == null) throw new IOException("No se pudo abrir la copia");
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    byte[] buffer = new byte[8192];
    int count;
    while ((count = in.read(buffer)) != -1) {
      if (out.size() + count > MAX_BYTES)
        throw new IOException("Copia demasiado grande (máximo 4 MB)");
      out.write(buffer, 0, count);
    }
    JSONObject root = BoundedJson.parse(out.toByteArray(), MAX_BYTES);
    validate(root);
    return root;
  }

  static void validate(JSONObject root) throws Exception {
    Set<String> keys = new HashSet<>();
    root.keys().forEachRemaining(keys::add);
    if (!keys.equals(new HashSet<>(Arrays.asList("format", "version", "profiles", "schedules")))
        || !"productempo-focus".equals(root.getString("format"))
        || !Integer.valueOf(1).equals(root.get("version")))
      throw new IllegalArgumentException("Esta no es una copia de protección compatible");
    FocusProfiles.validate(root.getJSONObject("profiles"));
    FocusSchedules.validate(root.getJSONArray("schedules"));
  }

  static void restore(Context c, JSONObject input) throws Exception {
    JSONObject root = new JSONObject(input.toString());
    validate(root);
    synchronized (FocusBlockSession.class) {
      synchronized (FocusProfiles.class) {
        synchronized (FocusSchedules.class) {
          String previous = snapshot(c).toString();
          JSONObject profiles = root.getJSONObject("profiles");
          JSONArray schedules = root.getJSONArray("schedules");
          // Keep names and rules but require a deliberate reactivation on the destination device.
          for (int i = 0; i < schedules.length(); i++)
            schedules.getJSONObject(i).put("enabled", false);
          JSONObject active = FocusProfiles.profile(profiles, profiles.getString("active"));
          Set<String> apps = FocusBlockSession.rules(active, "apps");
          apps.removeAll(FocusShield.protectedPackages(c));
          if (!FocusShield.prefs(c)
              .edit()
              .putString("profiles_v1", profiles.toString())
              .putString(
                  FocusSchedules.KEY,
                  new JSONObject().put("version", 1).put("rows", schedules).toString())
              .putStringSet("apps", apps)
              .putStringSet("domains", FocusBlockSession.rules(active, "domains"))
              .putBoolean("enabled", false)
              .remove(FocusBlockSession.KEY)
              .putString(RECOVERY, previous)
              .commit())
            throw new IOException(
                "No se pudo confirmar la copia en disco; revisa la protección antes de continuar");
        }
      }
    }
  }

  static void recover(Context c) throws Exception {
    synchronized (FocusBlockSession.class) {
      synchronized (FocusProfiles.class) {
        synchronized (FocusSchedules.class) {
          String saved = FocusShield.prefs(c).getString(RECOVERY, null);
          if (saved == null)
            throw new IllegalStateException("No hay una configuración anterior guardada");
          restore(c, BoundedJson.parse(saved.getBytes(StandardCharsets.UTF_8), MAX_BYTES));
        }
      }
    }
  }
}

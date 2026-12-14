package com.memora.app;

import android.app.*;
import android.content.*;
import android.content.pm.ResolveInfo;
import android.provider.Settings;
import android.widget.*;
import java.util.*;

final class FocusShield {
  static SharedPreferences prefs(Context c) {
    return c.getSharedPreferences("focus_shield", Context.MODE_PRIVATE);
  }

  static Set<String> protectedPackages(Context c) {
    Set<String> names =
        new HashSet<>(
            Arrays.asList(
                c.getPackageName(),
                "android",
                "com.android.settings",
                "com.android.systemui",
                "com.android.permissioncontroller",
                "com.google.android.permissioncontroller"));
    Intent[] intents = {
      new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),
      new Intent(Intent.ACTION_DIAL),
      new Intent(Settings.ACTION_SETTINGS)
    };
    for (Intent intent : intents) {
      ResolveInfo info =
          c.getPackageManager()
              .resolveActivity(intent, android.content.pm.PackageManager.MATCH_DEFAULT_ONLY);
      if (info != null && info.activityInfo != null) names.add(info.activityInfo.packageName);
    }
    String keyboard =
        Settings.Secure.getString(c.getContentResolver(), Settings.Secure.DEFAULT_INPUT_METHOD);
    ComponentName component = keyboard == null ? null : ComponentName.unflattenFromString(keyboard);
    if (component != null) names.add(component.getPackageName());
    return names;
  }

  static boolean permission(Context c) {
    if (Settings.Secure.getInt(c.getContentResolver(), Settings.Secure.ACCESSIBILITY_ENABLED, 0)
        != 1) return false;
    String enabled =
        Settings.Secure.getString(
            c.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
    ComponentName expected = new ComponentName(c, FocusShieldService.class);
    if (enabled != null)
      for (String service : enabled.split(":"))
        if (expected.equals(ComponentName.unflattenFromString(service))) return true;
    return false;
  }

  static void systemSettings(Activity a) {
    a.startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
  }

  static void open(Activity a) {
    SharedPreferences p = prefs(a);
    String profileName = "Perfil no disponible";
    try {
      org.json.JSONObject profiles = FocusProfiles.read(a);
      profileName = FocusProfiles.profile(profiles, profiles.getString("active")).getString("name");
    } catch (Exception failure) {
      /* Keep the original selection available; do not replace corrupt profiles. */
    }
    final String currentProfile = profileName;
    String[] options = {
      p.getBoolean("enabled", false) ? "Detener protección" : "Activar protección",
      "Elegir apps (" + p.getStringSet("apps", Collections.emptySet()).size() + ")",
      "Elegir dominios en Chrome ("
          + p.getStringSet("domains", Collections.emptySet()).size()
          + ")",
      "Permiso de accesibilidad de Android",
      "Perfiles de enfoque",
      "Bloqueo independiente",
      "Horarios de bloqueo",
      "Copias de protección"
    };
    LinearLayout layout = new LinearLayout(a);
    layout.setOrientation(LinearLayout.VERTICAL);
    int pad = (int) (20 * a.getResources().getDisplayMetrics().density);
    layout.setPadding(pad, pad, pad, pad);
    TextView summary = new TextView(a);
    summary.setText(
        a.getString(
            R.string.focus_status_summary, currentProfile + "\n" + FocusShieldStatus.text(a)));
    layout.addView(summary);
    ScrollView scroll = new ScrollView(a);
    scroll.addView(layout);
    AlertDialog dialog =
        new AlertDialog.Builder(a)
            .setTitle("Proteger mi enfoque")
            .setView(scroll)
            .setNegativeButton("Cerrar", null)
            .create();
    for (int n = 0; n < options.length; n++) {
      final int choice = n;
      Button button = new Button(a);
      button.setText(options[n]);
      button.setAllCaps(false);
      layout.addView(button);
      button.setOnClickListener(
          v -> {
            dialog.dismiss();
            if (choice == 0) {
              if (p.getBoolean("enabled", false)) {
                if (!p.edit().putBoolean("enabled", false).commit())
                  Toast.makeText(
                          a,
                          "No se pudo guardar el cambio. Desactiva el servicio desde Android.",
                          Toast.LENGTH_LONG)
                      .show();
                open(a);
              } else consent(a);
            } else if (choice == 1) apps(a);
            else if (choice == 2) domains(a);
            else if (choice == 3) systemSettings(a);
            else if (choice == 4) FocusProfileDialog.open(a);
            else if (choice == 5) FocusBlockDialog.open(a);
            else if (choice == 6) FocusScheduleDialog.open(a);
            else if (a instanceof SuiteActivity) ((SuiteActivity) a).openFocusBackup();
          });
    }
    android.os.Handler handler = new android.os.Handler(android.os.Looper.getMainLooper());
    Runnable refresh =
        new Runnable() {
          @Override
          public void run() {
            if (!dialog.isShowing() || a.isDestroyed() || a.isFinishing()) return;
            summary.setText(
                a.getString(
                    R.string.focus_status_summary,
                    currentProfile + "\n" + FocusShieldStatus.text(a)));
            handler.postDelayed(this, 1000);
          }
        };
    dialog.setOnDismissListener(d -> handler.removeCallbacks(refresh));
    dialog.show();
    handler.post(refresh);
  }

  static void consent(Activity a) {
    new AlertDialog.Builder(a)
        .setTitle("Tú eliges qué bloquear")
        .setMessage(
            "Productempo usará accesibilidad para detectar la app abierta y, solo en Chrome, leer"
                + " la dirección de su barra. Comparará esos datos con las apps y dominios que tú"
                + " elijas y pulsará Inicio durante tus sesiones de trabajo.\n\n"
                + "No lee el texto de páginas, mensajes ni contraseñas; no guarda un historial ni"
                + " envía tu actividad. Puedes detener la protección en Productempo o desactivar el"
                + " servicio en Android. No impide desinstalar la app.\n\n"
                + "Al aceptar, se preparará la protección y se abrirán los ajustes de Android para"
                + " que actives el servicio si quieres.")
        .setNegativeButton("Ahora no", null)
        .setPositiveButton(
            "Aceptar y abrir Android",
            (d, w) -> {
              if (prefs(a).edit().putBoolean("consent", true).putBoolean("enabled", true).commit())
                systemSettings(a);
              else Toast.makeText(a, "No se pudo guardar tu elección", Toast.LENGTH_LONG).show();
            })
        .show();
  }

  static void apps(Activity a) {
    final String editingProfile;
    try {
      editingProfile = FocusProfiles.read(a).getString("active");
    } catch (Exception failure) {
      Toast.makeText(a, "No se pudo abrir el perfil. Tu selección se conserva.", Toast.LENGTH_LONG)
          .show();
      return;
    }

    Set<String> protectedSet = protectedPackages(a),
        selected = new HashSet<>(prefs(a).getStringSet("apps", Collections.emptySet()));
    TreeMap<String, String> labels = new TreeMap<>();
    for (ResolveInfo info :
        a.getPackageManager()
            .queryIntentActivities(
                new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)) {
      String pkg = info.activityInfo.packageName;
      if (!protectedSet.contains(pkg))
        labels.put(pkg, info.loadLabel(a.getPackageManager()).toString());
    }
    List<String> packages = new ArrayList<>(labels.keySet());
    packages.sort(Comparator.comparing(p -> labels.get(p), String.CASE_INSENSITIVE_ORDER));
    String[] names = new String[packages.size()];
    boolean[] checked = new boolean[names.length];
    for (int i = 0; i < names.length; i++) {
      names[i] = labels.get(packages.get(i));
      checked[i] = selected.contains(packages.get(i));
    }
    new AlertDialog.Builder(a)
        .setTitle("Apps durante el enfoque")
        .setMultiChoiceItems(
            names,
            checked,
            (d, which, on) -> {
              if (on) selected.add(packages.get(which));
              else selected.remove(packages.get(which));
            })
        .setNegativeButton("Cancelar", null)
        .setPositiveButton(
            "Guardar",
            (d, w) -> {
              selected.removeAll(protectedSet);
              if (selected.size() > 100) {
                Toast.makeText(a, "Elige hasta 100 apps", Toast.LENGTH_LONG).show();
                return;
              }
              try {
                FocusProfiles.selection(a, "apps", selected, editingProfile);
              } catch (Exception failure) {
                Toast.makeText(a, "No se pudo guardar la selección", Toast.LENGTH_LONG).show();
              }
              open(a);
            })
        .show();
  }

  static void domains(Activity a) {
    final String editingProfile;
    try {
      editingProfile = FocusProfiles.read(a).getString("active");
    } catch (Exception failure) {
      Toast.makeText(a, "No se pudo abrir el perfil. Tu selección se conserva.", Toast.LENGTH_LONG)
          .show();
      return;
    }

    EditText input = new EditText(a);
    input.setGravity(android.view.Gravity.TOP);
    input.setMinLines(5);
    input.setHint("Un dominio por línea, por ejemplo: youtube.com");
    input.setInputType(
        android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);
    input.setText(
        android.text.TextUtils.join(
            "\n", new TreeSet<>(prefs(a).getStringSet("domains", Collections.emptySet()))));
    AlertDialog dialog =
        new AlertDialog.Builder(a)
            .setTitle("Dominios y sus subdominios")
            .setView(input)
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("Guardar", null)
            .create();
    dialog.setOnShowListener(
        v ->
            dialog
                .getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(
                    button -> {
                      Set<String> values = new HashSet<>();
                      for (String line : input.getText().toString().split("\\r?\\n")) {
                        if (line.trim().isEmpty()) continue;
                        String host = FocusRules.domain(line);
                        if (host.isEmpty()) {
                          input.setError("Revisa el dominio: " + line);
                          return;
                        }
                        values.add(host);
                      }
                      if (values.size() > 100) {
                        input.setError("Elige hasta 100 dominios");
                        return;
                      }
                      try {
                        FocusProfiles.selection(a, "domains", values, editingProfile);
                      } catch (Exception failure) {
                        input.setError("No se pudo guardar la selección");
                        return;
                      }
                      dialog.dismiss();
                      open(a);
                    }));
    dialog.show();
  }
}

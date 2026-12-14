package com.memora.app;

import android.app.*;
import android.widget.*;
import java.util.*;
import org.json.*;

final class FocusScheduleDialog {
  static final String[] DAYS = {
    "Lunes", "Martes", "Miércoles", "Jueves", "Viernes", "Sábado", "Domingo"
  };

  static void open(Activity a) {
    try {
      JSONArray rows = FocusSchedules.read(a);
      String[] names = new String[rows.length()];
      for (int i = 0; i < names.length; i++) {
        JSONObject row = rows.getJSONObject(i);
        names[i] =
            row.getString("name") + (row.getBoolean("enabled") ? " · Activado" : " · Pausado");
      }
      AlertDialog.Builder menu =
          new AlertDialog.Builder(a)
              .setTitle("Horarios de bloqueo")
              .setPositiveButton("Nuevo horario", (d, w) -> edit(a, null))
              .setNegativeButton("Volver", (d, w) -> FocusShield.open(a));
      if (rows.length() == 0)
        menu.setMessage(
            "Programa periodos de enfoque para los días que elijas. Necesitan la protección"
                + " activada y el servicio de Android conectado.");
      else
        menu.setItems(
            names,
            (d, which) -> {
              try {
                actions(a, rows.getJSONObject(which));
              } catch (Exception e) {
                error(a, e);
              }
            });
      menu.show();
    } catch (Exception e) {
      error(a, e);
    }
  }

  static void actions(Activity a, JSONObject row) throws Exception {
    new AlertDialog.Builder(a)
        .setTitle(row.getString("name"))
        .setItems(
            new String[] {
              "Editar horario",
              row.getBoolean("enabled") ? "Pausar horario" : "Activar horario",
              "Eliminar"
            },
            (d, which) -> {
              if (which == 0) {
                edit(a, row);
                return;
              }
              if (which == 1) {
                try {
                  JSONObject changed =
                      new JSONObject(row.toString()).put("enabled", !row.getBoolean("enabled"));
                  FocusSchedules.update(a, changed, row);
                  open(a);
                } catch (Exception e) {
                  error(a, e);
                }
                return;
              }
              new AlertDialog.Builder(a)
                  .setTitle("Eliminar horario")
                  .setMessage(
                      "Dejará de aplicar sus reglas, incluso si está activo ahora. Las demás"
                          + " sesiones conservan su protección.")
                  .setNegativeButton("Cancelar", (x, w) -> open(a))
                  .setPositiveButton(
                      "Eliminar",
                      (x, w) -> {
                        try {
                          FocusSchedules.delete(a, row);
                          open(a);
                        } catch (Exception e) {
                          error(a, e);
                        }
                      })
                  .show();
            })
        .setNegativeButton("Volver", (d, w) -> open(a))
        .show();
  }

  static void edit(Activity a, JSONObject existing) {
    try {
      JSONObject state = FocusProfiles.read(a);
      JSONObject profile =
          existing == null
              ? new JSONObject(FocusProfiles.profile(state, state.getString("active")).toString())
              : existing.getJSONObject("profile");
      LinearLayout form = new LinearLayout(a);
      form.setOrientation(LinearLayout.VERTICAL);
      int pad = (int) (20 * a.getResources().getDisplayMetrics().density);
      form.setPadding(pad, 0, pad, 0);
      EditText name = new EditText(a);
      name.setHint("Nombre del horario");
      name.setSingleLine(true);
      if (existing != null) name.setText(existing.getString("name"));
      form.addView(name);
      TextView info = new TextView(a);
      info.setText(a.getString(R.string.focus_schedule_profile, profile.getString("name")));
      form.addView(info);
      int[] times = {
        existing == null ? 9 * 60 : existing.getInt("startMinute"),
        existing == null ? 17 * 60 : existing.getInt("endMinute")
      };
      for (int i = 0; i < 2; i++) {
        final int slot = i;
        Button button = new Button(a);
        button.setText(
            a.getString(
                i == 0 ? R.string.focus_schedule_start : R.string.focus_schedule_end,
                time(times[i])));
        form.addView(button);
        button.setOnClickListener(
            v ->
                new TimePickerDialog(
                        a,
                        (view, h, m) -> {
                          times[slot] = h * 60 + m;
                          button.setText(
                              a.getString(
                                  slot == 0
                                      ? R.string.focus_schedule_start
                                      : R.string.focus_schedule_end,
                                  time(times[slot])));
                        },
                        times[slot] / 60,
                        times[slot] % 60,
                        true)
                    .show());
      }
      CheckBox[] days = new CheckBox[7];
      Set<Integer> selected = new HashSet<>();
      if (existing != null) {
        JSONArray saved = existing.getJSONArray("days");
        for (int i = 0; i < saved.length(); i++) selected.add(saved.getInt(i));
      }
      for (int i = 0; i < 7; i++) {
        days[i] = new CheckBox(a);
        days[i].setText(DAYS[i]);
        days[i].setChecked(existing == null ? i < 5 : selected.contains(i + 1));
        form.addView(days[i]);
      }
      EditText zone = new EditText(a);
      zone.setSingleLine(true);
      zone.setHint("Zona horaria, por ejemplo Europe/Madrid");
      zone.setText(existing == null ? TimeZone.getDefault().getID() : existing.getString("zone"));
      form.addView(zone);
      TextView rules = new TextView(a);
      rules.setText(R.string.focus_schedule_rules);
      form.addView(rules);
      TextView issue = new TextView(a);
      form.addView(issue);
      ScrollView scroll = new ScrollView(a);
      scroll.addView(form);
      AlertDialog dialog =
          new AlertDialog.Builder(a)
              .setTitle(existing == null ? "Nuevo horario" : "Editar horario")
              .setView(scroll)
              .setNegativeButton("Cancelar", (d, w) -> open(a))
              .setPositiveButton("Guardar horario", null)
              .create();
      dialog.setOnShowListener(
          d ->
              dialog
                  .getButton(AlertDialog.BUTTON_POSITIVE)
                  .setOnClickListener(
                      v -> {
                        try {
                          JSONArray chosen = new JSONArray();
                          for (int i = 0; i < 7; i++) if (days[i].isChecked()) chosen.put(i + 1);
                          JSONObject row =
                              new JSONObject()
                                  .put(
                                      "id",
                                      existing == null
                                          ? UUID.randomUUID().toString()
                                          : existing.getString("id"))
                                  .put("name", name.getText().toString().trim())
                                  .put(
                                      "enabled", existing == null || existing.getBoolean("enabled"))
                                  .put("profile", profile)
                                  .put("days", chosen)
                                  .put("startMinute", times[0])
                                  .put("endMinute", times[1])
                                  .put("zone", zone.getText().toString().trim());
                          FocusSchedules.update(a, row, existing);
                          dialog.dismiss();
                          open(a);
                        } catch (Exception e) {
                          issue.setText(e.getMessage());
                          issue.setAccessibilityLiveRegion(
                              android.view.View.ACCESSIBILITY_LIVE_REGION_POLITE);
                        }
                      }));
      dialog.show();
    } catch (Exception e) {
      error(a, e);
    }
  }

  static String time(int minute) {
    return String.format(Locale.ROOT, "%02d:%02d", minute / 60, minute % 60);
  }

  static void error(Activity a, Exception e) {
    new AlertDialog.Builder(a)
        .setTitle("Revisa el horario")
        .setMessage(e.getMessage())
        .setPositiveButton("Volver", (d, w) -> FocusShield.open(a))
        .show();
  }
}

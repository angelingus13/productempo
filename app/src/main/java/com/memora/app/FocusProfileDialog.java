package com.memora.app;

import android.app.*;
import android.widget.*;
import org.json.*;

final class FocusProfileDialog {
  static void open(Activity a) {
    try {
      JSONObject state = FocusProfiles.read(a);
      JSONArray rows = state.getJSONArray("profiles");
      String[] names = new String[rows.length()];
      for (int i = 0; i < names.length; i++) {
        JSONObject row = rows.getJSONObject(i);
        names[i] =
            row.getString("name")
                + (row.getString("id").equals(state.getString("active")) ? " · En uso" : "");
      }
      new AlertDialog.Builder(a)
          .setTitle("Perfiles de enfoque")
          .setItems(
              names,
              (d, which) -> {
                try {
                  actions(a, rows.getJSONObject(which));
                } catch (Exception e) {
                  error(a, e);
                }
              })
          .setPositiveButton("Nuevo perfil", (d, w) -> name(a, null, false))
          .setNegativeButton("Volver", (d, w) -> FocusShield.open(a))
          .show();
    } catch (Exception e) {
      error(a, e);
    }
  }

  private static void actions(Activity a, JSONObject row) throws Exception {
    String id = row.getString("id");
    new AlertDialog.Builder(a)
        .setTitle(row.getString("name"))
        .setItems(
            new String[] {"Usar este perfil", "Cambiar nombre", "Duplicar", "Eliminar"},
            (d, which) -> {
              if (which == 0) {
                new AlertDialog.Builder(a)
                    .setTitle("Cambiar perfil")
                    .setMessage(
                        "Este perfil sustituirá la selección del Pomodoro, incluso si está en"
                            + " marcha. Una sesión de bloqueo independiente conservará su propia"
                            + " copia de reglas.")
                    .setNegativeButton("Cancelar", (x, w) -> open(a))
                    .setPositiveButton(
                        "Usar perfil",
                        (x, w) -> {
                          try {
                            FocusProfiles.activate(a, id);
                            FocusShield.open(a);
                          } catch (Exception e) {
                            error(a, e);
                          }
                        })
                    .show();
              } else if (which == 1) name(a, id, false);
              else if (which == 2) name(a, id, true);
              else
                new AlertDialog.Builder(a)
                    .setTitle("Eliminar perfil")
                    .setMessage(
                        "Se eliminará esta lista guardada. Para borrar el perfil en uso, activa"
                            + " otro primero.")
                    .setNegativeButton("Cancelar", (x, w) -> open(a))
                    .setPositiveButton(
                        "Eliminar",
                        (x, w) -> {
                          try {
                            FocusProfiles.delete(a, id);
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

  private static void name(Activity a, String id, boolean duplicate) {
    EditText input = new EditText(a);
    input.setSingleLine(true);
    input.setHint("Nombre del perfil");
    try {
      if (id != null) {
        String original = FocusProfiles.profile(FocusProfiles.read(a), id).getString("name");
        input.setText(duplicate ? a.getString(R.string.focus_profile_copy, original) : original);
      }
    } catch (Exception e) {
      error(a, e);
      return;
    }
    AlertDialog dialog =
        new AlertDialog.Builder(a)
            .setTitle(
                id == null
                    ? "Nuevo perfil vacío"
                    : duplicate ? "Duplicar perfil" : "Nombre del perfil")
            .setView(input)
            .setNegativeButton("Cancelar", (d, w) -> open(a))
            .setPositiveButton("Guardar", null)
            .create();
    dialog.setOnShowListener(
        d ->
            dialog
                .getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(
                    v -> {
                      try {
                        if (id == null) FocusProfiles.create(a, input.getText().toString(), null);
                        else if (duplicate) FocusProfiles.create(a, input.getText().toString(), id);
                        else FocusProfiles.rename(a, id, input.getText().toString());
                        dialog.dismiss();
                        open(a);
                      } catch (Exception e) {
                        input.setError(
                            e.getMessage() == null ? "No se pudo guardar" : e.getMessage());
                      }
                    }));
    dialog.show();
  }

  private static void error(Activity a, Exception e) {
    new AlertDialog.Builder(a)
        .setTitle("No se pudo cambiar el perfil")
        .setMessage(e.getMessage() == null ? "Tu selección anterior se conserva." : e.getMessage())
        .setPositiveButton("Volver", (d, w) -> FocusShield.open(a))
        .show();
  }
}

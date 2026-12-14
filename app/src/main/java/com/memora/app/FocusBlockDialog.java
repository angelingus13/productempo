package com.memora.app;

import android.app.*;
import android.widget.*;
import org.json.*;

final class FocusBlockDialog {
  static void open(Activity a) {
    try {
      long remaining = FocusBlockSession.remaining(a);
      if (remaining > 0) {
        JSONObject session = FocusBlockSession.read(a);
        AlertDialog active =
            new AlertDialog.Builder(a)
                .setTitle("Bloqueo independiente")
                .setMessage(message(a, session, remaining))
                .setNegativeButton("Volver", (d, w) -> FocusShield.open(a))
                .setPositiveButton(
                    "Finalizar sesión",
                    (d, w) ->
                        new AlertDialog.Builder(a)
                            .setTitle("Finalizar bloqueo")
                            .setMessage(
                                "Terminará esta sesión independiente. Si hay un Pomodoro de trabajo"
                                    + " activo, seguirá usando el perfil seleccionado.")
                            .setNegativeButton("Continuar enfocándome", (x, y) -> open(a))
                            .setPositiveButton(
                                "Finalizar",
                                (x, y) -> {
                                  try {
                                    FocusBlockSession.stop(a, session.getString("id"));
                                    FocusShield.open(a);
                                  } catch (Exception e) {
                                    error(a, e);
                                  }
                                })
                            .show())
                .create();
        android.os.Handler handler = new android.os.Handler(android.os.Looper.getMainLooper());
        Runnable refresh =
            new Runnable() {
              @Override
              public void run() {
                if (!active.isShowing() || a.isDestroyed() || a.isFinishing()) return;
                try {
                  JSONObject current = FocusBlockSession.read(a);
                  long left =
                      session.getString("id").equals(current.optString("id"))
                          ? FocusBlockSession.remaining(a)
                          : 0;
                  active.setMessage(
                      left > 0
                          ? message(a, session, left)
                          : a.getString(R.string.focus_block_finished));
                  active.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(left > 0);
                } catch (Exception failure) {
                  active.setMessage(
                      "No se puede comprobar esta sesión. Vuelve a abrir la protección.");
                  active.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
                }
                handler.postDelayed(this, 1000);
              }
            };
        active.setOnDismissListener(d -> handler.removeCallbacks(refresh));
        active.show();
        handler.post(refresh);
        return;
      }
      if (!FocusShield.prefs(a).getBoolean("enabled", false)
          || !FocusShield.prefs(a).getBoolean("consent", false)
          || !FocusShield.permission(a)
          || !FocusShieldService.connected())
        throw new IllegalStateException(
            "Activa la protección y conecta el servicio de accesibilidad antes de iniciar una"
                + " sesión.");
      EditText minutes = new EditText(a);
      minutes.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
      minutes.setText(R.string.focus_block_default_minutes);
      minutes.setHint("Minutos (1–1440)");
      AlertDialog dialog =
          new AlertDialog.Builder(a)
              .setTitle("Proteger un periodo completo")
              .setMessage(
                  "Se utilizará una copia del perfil seleccionado. El bloqueo continuará aunque"
                      + " pauses el Pomodoro o empiece un descanso. Podrás finalizarlo desde aquí.")
              .setView(minutes)
              .setNegativeButton("Cancelar", (d, w) -> FocusShield.open(a))
              .setPositiveButton("Iniciar bloqueo", null)
              .create();
      dialog.setOnShowListener(
          d ->
              dialog
                  .getButton(AlertDialog.BUTTON_POSITIVE)
                  .setOnClickListener(
                      v -> {
                        try {
                          int duration = Integer.parseInt(minutes.getText().toString().trim());
                          if (!FocusShield.prefs(a).getBoolean("enabled", false)
                              || !FocusShield.permission(a)
                              || !FocusShieldService.connected())
                            throw new IllegalStateException(
                                "La protección cambió. Vuelve a revisar los permisos.");
                          FocusBlockSession.start(a, duration);
                          dialog.dismiss();
                          FocusShield.open(a);
                        } catch (NumberFormatException e) {
                          minutes.setError("Introduce minutos enteros entre 1 y 1440");
                        } catch (Exception e) {
                          minutes.setError(e.getMessage());
                        }
                      }));
      dialog.show();
    } catch (Exception e) {
      error(a, e);
    }
  }

  private static String message(Activity a, JSONObject session, long remaining) throws Exception {
    int minutes = (int) Math.min(1440, (remaining + 59999) / 60000);
    return a.getResources()
        .getQuantityString(
            R.plurals.focus_block_remaining,
            minutes,
            session.getJSONObject("profile").getString("name"),
            minutes);
  }

  private static void error(Activity a, Exception e) {
    AlertDialog.Builder message =
        new AlertDialog.Builder(a)
            .setTitle("Revisa la protección")
            .setMessage(e.getMessage())
            .setPositiveButton("Volver", (d, w) -> FocusShield.open(a));
    try {
      FocusBlockSession.read(a);
    } catch (Exception invalid) {
      message.setNeutralButton(
          "Descartar sesión inválida",
          (d, w) -> {
            try {
              FocusBlockSession.stop(a);
              FocusShield.open(a);
            } catch (Exception failure) {
              Toast.makeText(a, "No se pudo descartar la sesión", Toast.LENGTH_LONG).show();
            }
          });
    }
    message.show();
  }
}

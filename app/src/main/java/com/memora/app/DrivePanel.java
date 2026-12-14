package com.memora.app;

import android.app.AlertDialog;
import android.content.Intent;
import java.util.concurrent.*;
import org.json.JSONObject;

/** Native account controls; no access token, profile or Drive payload passes through JavaScript. */
final class DrivePanel implements AutoCloseable {
  private final SuiteActivity activity;
  private final DriveAuthorization authorization;
  private final ExecutorService worker = Executors.newSingleThreadExecutor();
  private DriveAccount.Session session;
  private AlertDialog dialog;
  private JSONObject reviewTicket;
  private SyncReviewDialog reviewDialog;
  private boolean busy, closed;
  private long epoch;
  private String status = "Conecta tu cuenta y decide cuándo sincronizar.";

  DrivePanel(SuiteActivity activity) {
    this.activity = activity;
    authorization = new DriveAuthorization(activity, activity.billing);
  }

  void show() {
    if (closed || activity.isFinishing() || activity.isDestroyed()) return;
    if (dialog != null) dialog.dismiss();
    String message =
        "Tareas, hábitos, agenda y repasos en la carpeta privada de Productempo de tu Google Drive."
            + " El temporizador en marcha y los permisos se quedan en este teléfono.\n\n";
    if (!BuildConfig.DRIVE_OAUTH_ENABLED)
      message +=
          "En preparación. Esta versión todavía no tiene configurada la conexión con Google. No se"
              + " subirá ningún dato.";
    else if (!activity.billing.allowed())
      message +=
          "La sincronización forma parte de Productempo Plus. Tus funciones y datos locales siguen"
              + " disponibles.";
    else
      message +=
          (session == null
                  ? ""
                  : ("Cuenta: "
                      + (session.email.isEmpty() ? session.displayName : session.email)
                      + "\n\n"))
              + status;
    AlertDialog.Builder builder =
        new AlertDialog.Builder(activity)
            .setTitle("Tus dispositivos")
            .setMessage(message)
            .setNegativeButton("Cerrar", null);
    if (BuildConfig.DRIVE_OAUTH_ENABLED && activity.billing.allowed()) {
      builder.setPositiveButton(
          busy
              ? "En curso…"
              : session == null
                  ? "Conectar Google Drive"
                  : reviewTicket != null ? "Revisar cambios" : "Sincronizar ahora",
          (d, w) -> {
            if (session == null) connect();
            else if (reviewTicket != null) review();
            else sync();
          });
    } else if (BuildConfig.DRIVE_OAUTH_ENABLED)
      builder.setPositiveButton("Restaurar compras", (d, w) -> activity.billing.restore());
    if (session != null || busy) builder.setNeutralButton("Desconectar", (d, w) -> disconnect());
    dialog = builder.create();
    dialog.show();
    if (busy && dialog.getButton(AlertDialog.BUTTON_POSITIVE) != null)
      dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
  }

  private void connect() {
    if (closed || busy) return;
    busy = true;
    long attempt = ++epoch;
    status = "Esperando el permiso de Google…";
    authorization.connect(
        new DriveAuthorization.Callback() {
          public void connected(DriveAccount.Session verified) {
            if (!current(attempt)) {
              verified.close();
              return;
            }
            worker.execute(
                () -> {
                  try {
                    verified.bind(activity.store);
                    activity.runOnUiThread(
                        () -> {
                          if (!current(attempt)) {
                            verified.close();
                            return;
                          }
                          session = verified;
                          busy = false;
                          status =
                              "Cuenta conectada. Pulsa Sincronizar ahora para combinar tus datos.";
                          show();
                        });
                  } catch (Exception failure) {
                    verified.close();
                    activity.runOnUiThread(
                        () ->
                            finish(
                                attempt,
                                "No se pudo vincular esta cuenta. Si usaste otra cuenta o"
                                    + " restauraste una copia, hace falta revisar esa vinculación"
                                    + " antes de continuar."));
                  }
                });
          }

          public void failed(String message) {
            finish(attempt, message);
          }
        });
  }

  private void sync() {
    if (closed || busy || session == null) return;
    busy = true;
    long attempt = ++epoch;
    DriveAccount.Session active = session;
    status = "Comprobando y combinando tus datos…";
    show();
    worker.execute(
        () -> {
          try {
            JSONObject result = DriveSync.run(activity, activity.store, active);
            JSONObject candidate = result.optJSONObject("reviewTicket");
            if (!result.optBoolean("ready")
                && "published_conflict"
                    .equals(SyncCoordinator.pending(activity.store).optString("status"))) {
              JSONObject ticket = SyncPublishedReview.open(activity.store);
              boolean supported = true;
              for (int i = 0; i < ticket.getJSONArray("conflicts").length(); i++)
                if (!SyncReviewDialog.canPresent(ticket.getJSONArray("conflicts").getJSONObject(i)))
                  supported = false;
              if (supported) candidate = ticket;
            }
            if (candidate != null) {
              for (int i = 0; i < candidate.getJSONArray("conflicts").length(); i++) {
                if (!SyncReviewDialog.canPresent(
                    candidate.getJSONArray("conflicts").getJSONObject(i))) {
                  candidate = null;
                  break;
                }
              }
            }
            final JSONObject review = candidate;
            String message =
                review != null
                    ? "Hay cambios distintos en este teléfono y en Drive. Puedes"
                        + " revisarlos antes de continuar."
                    : !result.optBoolean("ready")
                        ? "Hay cambios incompatibles entre versiones. Se han conservado las"
                            + " alternativas. La revisión de conflictos aún no está disponible en"
                            + " esta versión."
                        : result.optBoolean("remindersPending")
                            ? "Datos sincronizados. Queda reintentar los recordatorios de este"
                                + " teléfono."
                            : result.optBoolean("unchanged")
                                ? "Todo está al día. No hizo falta subir otra versión."
                                : "Sincronización completada.";
            activity.runOnUiThread(
                () -> {
                  if (!current(attempt)) return;
                  if (activity.web != null)
                    activity.web.evaluateJavascript("if(window.refresh)refresh()", null);
                  reviewTicket = review;
                  finish(attempt, message);
                });
          } catch (Exception failure) {
            String message =
                failure instanceof DriveSnapshots.Failure
                        && ((DriveSnapshots.Failure) failure).status == 401
                    ? "Google necesita renovar el permiso. Desconecta y vuelve a conectar la misma"
                        + " cuenta."
                    : "No se pudo completar la sincronización. Tus datos siguen guardados y"
                        + " cualquier subida pendiente se comprobará al reintentar. Si cambió la"
                        + " cuenta o restauraste una copia, hace falta revisar la vinculación.";
            activity.runOnUiThread(() -> finish(attempt, message));
          }
        });
  }

  private void review() {
    if (closed || busy || session == null || reviewTicket == null) return;
    JSONObject ticket = reviewTicket;
    DriveAccount.Session active = session;
    long attempt = ++epoch;
    reviewDialog =
        new SyncReviewDialog(
            activity,
            ticket.optJSONArray("conflicts"),
            choices -> {
              if (!current(attempt)) return;
              busy = true;
              worker.execute(
                  () -> {
                    try {
                      active.resolveReview(activity.store, ticket, choices);
                      SyncAlarms.recoverNow(activity);
                      activity.runOnUiThread(
                          () -> {
                            if (!current(attempt)) return;
                            reviewTicket = null;
                            if (activity.web != null)
                              activity.web.evaluateJavascript("if(window.refresh)refresh()", null);
                            finish(
                                attempt,
                                "before_upload".equals(ticket.optString("mode"))
                                    ? "Decisiones preparadas. Pulsa Sincronizar para enviarlas y"
                                          + " actualizar los datos de este teléfono."
                                    : "Revisión guardada en este teléfono. Sincroniza para"
                                          + " compartir tus decisiones.");
                          });
                    } catch (Exception failure) {
                      activity.runOnUiThread(
                          () -> {
                            if (!current(attempt)) return;
                            reviewTicket = null;
                            finish(
                                attempt,
                                "No se aplicó la revisión. Los datos o la sesión pudieron cambiar."
                                    + " Vuelve a sincronizar para revisar el estado actual.");
                          });
                    }
                  });
            },
            () -> {
              if (current(attempt)) show();
            });
    if ("before_upload".equals(ticket.optString("mode"))) reviewDialog.showBeforeUpload();
    else reviewDialog.show();
  }

  private boolean current(long attempt) {
    return !closed && epoch == attempt && !activity.isFinishing() && !activity.isDestroyed();
  }

  private void finish(long attempt, String message) {
    if (!current(attempt)) return;
    busy = false;
    status = message;
    show();
  }

  void disconnect() {
    epoch++;
    busy = false;
    authorization.disconnect();
    session = null;
    reviewTicket = null;
    if (reviewDialog != null) reviewDialog.close();
    status =
        "Cuenta desconectada en este teléfono. Tus datos locales y los archivos de Drive se"
            + " conservan. El permiso de Google se gestiona por separado.";
    show();
  }

  boolean result(int request, int result, Intent data) {
    return authorization.result(request, result, data);
  }

  @Override
  public void close() {
    closed = true;
    epoch++;
    authorization.close();
    session = null;
    reviewTicket = null;
    if (reviewDialog != null) reviewDialog.close();
    if (dialog != null) dialog.dismiss();
    worker.shutdown();
  }
}

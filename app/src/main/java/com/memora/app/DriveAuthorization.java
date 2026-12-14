package com.memora.app;

import android.app.Activity;
import android.content.Intent;
import com.google.android.gms.auth.api.identity.*;
import com.google.android.gms.common.api.Scope;
import java.io.IOException;
import java.util.Collections;
import java.util.concurrent.*;

/** Native authorization adapter. Owner forwards its result and closes it with the Activity. */
final class DriveAuthorization implements AutoCloseable {
  static final int REQUEST = 812;
  static final String SCOPE = "https://www.googleapis.com/auth/drive.appdata";

  interface Callback {
    void connected(DriveAccount.Session session);

    void failed(String message);
  }

  private final Activity activity;
  private final PlusBilling billing;
  private final AuthorizationClient client;
  private final ExecutorService worker = Executors.newSingleThreadExecutor();
  private Callback callback;
  private volatile long generation;
  private volatile boolean closed;
  private DriveAccount.Session session;

  DriveAuthorization(Activity activity, PlusBilling billing) {
    this.activity = activity;
    this.billing = billing;
    client = Identity.getAuthorizationClient(activity);
  }

  void connect(Callback callback) {
    if (closed) {
      callback.failed("La pantalla de conexión ya se cerró.");
      return;
    }
    if (!BuildConfig.DRIVE_OAUTH_ENABLED) {
      callback.failed("La conexión de Drive está pendiente de configurar para esta versión.");
      return;
    }
    if (!billing.allowed()) {
      callback.failed("La sincronización necesita Productempo Plus.");
      return;
    }
    if (this.callback != null) {
      callback.failed("Ya hay una solicitud de conexión abierta.");
      return;
    }
    if (session != null) {
      session.close();
      session = null;
    }
    this.callback = callback;
    long attempt = ++generation;
    AuthorizationRequest request =
        AuthorizationRequest.builder()
            .setRequestedScopes(Collections.singletonList(new Scope(SCOPE)))
            .build();
    client
        .authorize(request)
        .addOnSuccessListener(
            result -> {
              if (!current(attempt)) return;
              if (result.hasResolution()) {
                try {
                  activity.startIntentSenderForResult(
                      result.getPendingIntent().getIntentSender(), REQUEST, null, 0, 0, 0);
                } catch (Exception ignored) {
                  fail(attempt, "No se pudo abrir el permiso de Google Drive.");
                }
              } else finish(attempt, result);
            })
        .addOnFailureListener(
            ignored ->
                fail(
                    attempt,
                    "Google no pudo autorizar Drive. Comprueba la conexión y la configuración de"
                        + " esta app."));
  }

  boolean result(int request, int resultCode, Intent data) {
    if (request != REQUEST) return false;
    long attempt = generation;
    if (!current(attempt)) return true;
    if (resultCode != Activity.RESULT_OK || data == null) {
      fail(attempt, "Conexión cancelada. Tus datos siguen en el dispositivo.");
      return true;
    }
    try {
      finish(attempt, client.getAuthorizationResultFromIntent(data));
    } catch (Exception ignored) {
      fail(attempt, "No se pudo completar la autorización de Drive.");
    }
    return true;
  }

  private void finish(long attempt, AuthorizationResult result) {
    if (!result.getGrantedScopes().contains(SCOPE)) {
      fail(attempt, "Falta el permiso de carpeta privada de Drive.");
      return;
    }
    String token = result.getAccessToken();
    worker.execute(
        () -> {
          DriveAccount.Session verified = null;
          try {
            verified =
                DriveAccount.open(
                    token,
                    () -> {
                      if (closed || generation != attempt || !billing.allowed())
                        throw new IOException(
                            "La conexión o el acceso Plus ya no están disponibles");
                    });
            DriveAccount.Session ready = verified;
            activity.runOnUiThread(
                () -> {
                  if (!current(attempt)) {
                    ready.close();
                    return;
                  }
                  if (session != null) session.close();
                  session = ready;
                  Callback target = callback;
                  callback = null;
                  target.connected(ready);
                });
          } catch (Exception ignored) {
            if (verified != null) verified.close();
            activity.runOnUiThread(
                () ->
                    fail(
                        attempt,
                        "No se pudo verificar la cuenta de Drive. No se han sincronizado datos."));
          }
        });
  }

  private boolean current(long attempt) {
    return !closed
        && callback != null
        && generation == attempt
        && !activity.isFinishing()
        && !activity.isDestroyed();
  }

  private void fail(long attempt, String message) {
    if (!current(attempt)) return;
    Callback target = callback;
    callback = null;
    target.failed(message);
  }

  void disconnect() {
    generation++;
    callback = null;
    if (session != null) {
      session.close();
      session = null;
    }
  }

  @Override
  public void close() {
    closed = true;
    disconnect();
    worker.shutdownNow();
  }
}

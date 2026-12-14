package com.memora.app;

import android.app.*;
import android.content.*;
import android.widget.Toast;
import java.io.*;
import java.util.concurrent.*;
import org.json.*;

final class FocusBackupUi implements AutoCloseable {
  static final int EXPORT = 831, IMPORT = 832;
  private final Activity activity;
  private final ExecutorService worker = Executors.newSingleThreadExecutor();
  private volatile boolean closed;
  private boolean busy;

  FocusBackupUi(Activity activity) {
    this.activity = activity;
  }

  void open() {
    if (closed || busy) return;
    new AlertDialog.Builder(activity)
        .setTitle("Copias de protección")
        .setItems(
            new String[] {
              "Exportar perfiles y horarios",
              "Restaurar una copia",
              "Recuperar configuración anterior"
            },
            (d, which) -> {
              if (which == 0)
                activity.startActivityForResult(
                    new Intent(Intent.ACTION_CREATE_DOCUMENT)
                        .setType("application/json")
                        .addCategory(Intent.CATEGORY_OPENABLE)
                        .putExtra(Intent.EXTRA_TITLE, "productempo-proteccion.json"),
                    EXPORT);
              else
                new AlertDialog.Builder(activity)
                    .setTitle(which == 1 ? "Restaurar protección" : "Recuperar protección anterior")
                    .setMessage(
                        "Reemplazará solo los perfiles y horarios de protección. Se desactivará la"
                            + " protección, se pausarán los horarios y terminará el bloqueo"
                            + " independiente. Revisa las apps de este teléfono antes de"
                            + " reactivarlo. Tus tareas, hábitos y agenda se conservan.")
                    .setNegativeButton("Cancelar", null)
                    .setPositiveButton(
                        which == 1 ? "Elegir copia" : "Recuperar",
                        (x, w) -> {
                          if (which == 1)
                            activity.startActivityForResult(
                                new Intent(Intent.ACTION_OPEN_DOCUMENT)
                                    .setType("*/*")
                                    .addCategory(Intent.CATEGORY_OPENABLE),
                                IMPORT);
                          else
                            run(
                                () -> FocusBackup.recover(activity),
                                "Configuración anterior recuperada. La protección está"
                                    + " desactivada.");
                        })
                    .show();
            })
        .setNegativeButton("Volver", (d, w) -> FocusShield.open(activity))
        .show();
  }

  boolean result(int request, int result, Intent data) {
    if (request != EXPORT && request != IMPORT) return false;
    if (result != Activity.RESULT_OK || data == null || data.getData() == null || closed)
      return true;
    if (request == EXPORT)
      run(
          () -> {
            byte[] bytes = FocusBackup.export(activity);
            try (OutputStream out =
                activity.getContentResolver().openOutputStream(data.getData(), "wt")) {
              if (out == null) throw new IOException("No se pudo abrir el destino");
              out.write(bytes);
              out.flush();
            }
          },
          "Copia de protección guardada.");
    else
      run(
          () -> {
            JSONObject root;
            try (InputStream in = activity.getContentResolver().openInputStream(data.getData())) {
              root = FocusBackup.read(in);
            }
            if (!closed) FocusBackup.restore(activity, root);
          },
          "Perfiles y horarios restaurados. Revisa las apps y activa la protección cuando"
              + " quieras.");
    return true;
  }

  private interface Operation {
    void run() throws Exception;
  }

  private void run(Operation action, String success) {
    if (closed || busy) return;
    busy = true;
    Toast.makeText(activity, "Procesando copia de protección…", Toast.LENGTH_SHORT).show();
    worker.execute(
        () -> {
          String failure = null;
          try {
            if (!closed) action.run();
          } catch (Exception e) {
            failure = e.getMessage();
            if (failure == null) failure = "No se pudo procesar la copia";
          }
          final String problem = failure;
          activity.runOnUiThread(
              () -> {
                busy = false;
                if (closed || activity.isDestroyed() || activity.isFinishing()) return;
                new AlertDialog.Builder(activity)
                    .setTitle(problem == null ? "Copia procesada" : "No se pudo procesar la copia")
                    .setMessage(problem == null ? success : problem)
                    .setPositiveButton("Volver", (d, w) -> FocusShield.open(activity))
                    .show();
              });
        });
  }

  @Override
  public void close() {
    closed = true;
    worker.shutdown();
  }
}

package com.memora.app;

import android.app.*;
import android.widget.*;
import java.util.*;
import java.util.function.Consumer;
import org.json.*;

/** One explicit choice per conflict; no default choice and no writes before final confirmation. */
final class SyncReviewDialog implements AutoCloseable {
  private final Activity activity;
  private final JSONArray conflicts, choices = new JSONArray();
  private final Consumer<JSONArray> accepted;
  private final Runnable cancelled;
  private AlertDialog dialog;
  private boolean closed;
  private boolean beforeUpload;

  SyncReviewDialog(
      Activity activity, JSONArray conflicts, Consumer<JSONArray> accepted, Runnable cancelled) {
    this.activity = activity;
    this.conflicts = conflicts;
    this.accepted = accepted;
    this.cancelled = cancelled;
  }

  void show() {
    show(0);
  }

  void showBeforeUpload() {
    beforeUpload = true;
    show(0);
  }

  static boolean canPresent(JSONObject conflict) {
    if (!"field_conflict".equals(conflict.optString("reason"))) return false;
    Set<String> supported =
        new HashSet<>(Arrays.asList("title", "notes", "priority", "tags", "archived"));
    return supported.containsAll(Arrays.asList(conflict.optString("fields").split(",")));
  }

  private void show(int index) {
    if (closed || activity.isDestroyed() || activity.isFinishing()) return;
    try {
      if (index == conflicts.length()) {
        dialog =
            new AlertDialog.Builder(activity)
                .setTitle("Guardar decisiones")
                .setMessage(
                    beforeUpload
                        ? "Tus decisiones quedarán preparadas. Pulsa Sincronizar para enviarlas a"
                              + " Drive. Los datos de este teléfono se actualizarán tras verificar"
                              + " la subida."
                        : "Se aplicarán las opciones elegidas y se conservarán los demás cambios"
                              + " compatibles. Después podrás sincronizar para compartir tus"
                              + " decisiones.")
                .setPositiveButton(
                    "Guardar revisión",
                    (d, w) -> {
                      closed = true;
                      accepted.accept(choices);
                    })
                .setNegativeButton("Cancelar", (d, w) -> cancel())
                .setOnCancelListener(d -> cancel())
                .create();
        dialog.show();
        return;
      }
      JSONObject conflict = conflicts.getJSONObject(index);
      if (!canPresent(conflict))
        throw new IllegalStateException(
            "Este conflicto necesita una vista detallada antes de elegir");
      int padding = (int) (20 * activity.getResources().getDisplayMetrics().density);
      LinearLayout content = new LinearLayout(activity);
      content.setOrientation(LinearLayout.VERTICAL);
      content.setPadding(padding, 0, padding, 0);
      TextView hint = new TextView(activity);
      hint.setText(
          activity.getString(R.string.sync_review_hint, conflict.optString("label", "Elemento")));
      content.addView(hint);
      RadioGroup options = new RadioGroup(activity);
      options.setOrientation(RadioGroup.VERTICAL);
      String[] sides = {"local", "remote", "base"},
          labels = {"Este teléfono", "Versión subida a Drive", "Versión anterior"};
      int[] ids = {R.id.sync_choice_local, R.id.sync_choice_remote, R.id.sync_choice_base};
      for (int i = 0; i < sides.length; i++) {
        RadioButton option = new RadioButton(activity);
        option.setId(ids[i]);
        option.setText(
            activity.getString(
                R.string.sync_review_option,
                labels[i],
                describe(conflict.getJSONObject(sides[i]))));
        option.setPadding(0, padding, 0, padding);
        options.addView(option);
      }
      content.addView(options);
      ScrollView scroll = new ScrollView(activity);
      scroll.addView(content);
      dialog =
          new AlertDialog.Builder(activity)
              .setTitle("Revisar cambio " + (index + 1) + " de " + conflicts.length())
              .setView(scroll)
              .setPositiveButton("Continuar", null)
              .setNegativeButton("Cancelar", (d, w) -> cancel())
              .setOnCancelListener(d -> cancel())
              .create();
      dialog.show();
      Button next = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
      next.setEnabled(false);
      options.setOnCheckedChangeListener(
          (group, id) -> next.setEnabled(id == ids[0] || id == ids[1] || id == ids[2]));
      next.setOnClickListener(
          v -> {
            try {
              int selected = -1;
              for (int i = 0; i < ids.length; i++) {
                if (options.getCheckedRadioButtonId() == ids[i]) selected = i;
              }
              if (selected < 0) return;
              choices.put(index, new JSONObject().put("index", index).put("side", sides[selected]));
              dialog.dismiss();
              show(index + 1);
            } catch (Exception failure) {
              cancel();
            }
          });
    } catch (Exception failure) {
      dialog =
          new AlertDialog.Builder(activity)
              .setTitle("Revisión pendiente")
              .setMessage(
                  "No se ha aplicado ningún cambio. Esta relación entre registros necesita una"
                      + " revisión adicional.")
              .setPositiveButton("Volver", (d, w) -> cancel())
              .setOnCancelListener(d -> cancel())
              .create();
      dialog.show();
    }
  }

  static String describe(JSONObject cell) throws Exception {
    if (!cell.optBoolean("present")) return "No conservar este elemento nuevo.";
    Object value = cell.get("value");
    if (!(value instanceof JSONObject)) return String.valueOf(value);
    JSONObject row = (JSONObject) value;
    if (row.optBoolean("deleted")) return "Eliminar este elemento.";
    if (row.has("topic") && row.has("reviews"))
      return "Progreso del tema:\n"
          + describe(row.getJSONObject("topic"))
          + "\nCambios en el historial: "
          + row.getJSONObject("reviews").length();
    JSONObject fields = row.optJSONObject("fields");
    if (fields == null) fields = row;
    SortedSet<String> keys = new TreeSet<>();
    fields.keys().forEachRemaining(keys::add);
    StringBuilder text = new StringBuilder();
    for (String key : keys) {
      if (text.length() > 0) text.append('\n');
      Object item = fields.get(key);
      text.append(label(key)).append(": ");
      if (item == JSONObject.NULL) text.append("Sin valor");
      else if (key.equals("priority") && item instanceof Number)
        text.append(
            ((Number) item).intValue() == 1
                ? "Alta"
                : ((Number) item).intValue() == 2 ? "Media" : "Baja");
      else if (item instanceof JSONArray) {
        JSONArray array = (JSONArray) item;
        for (int i = 0; i < array.length(); i++) {
          if (i > 0) text.append(", ");
          text.append(array.get(i));
        }
        if (array.length() == 0) text.append("Ninguno");
      } else if (item instanceof Boolean) text.append((Boolean) item ? "Sí" : "No");
      else text.append(item);
    }
    return text.length() == 0 ? "Sin valor guardado." : text.toString();
  }

  private static String label(String key) {
    switch (key) {
      case "title":
        return "Título";
      case "notes":
        return "Notas";
      case "date":
        return "Día";
      case "time":
        return "Hora";
      case "repeat":
        return "Repetición";
      case "priority":
        return "Prioridad";
      case "tags":
        return "Etiquetas";
      case "archived":
        return "Archivado";
      case "step":
        return "Paso de repaso";
      case "nextDue":
        return "Próximo repaso";
      case "completedCount":
        return "Repasos completados";
      case "intervals":
        return "Intervalos";
      case "active":
        return "Activo";
      case "done":
        return "Completado";
      case "target":
        return "Meta";
      case "days":
        return "Días";
      case "unit":
        return "Unidad";
      case "start":
        return "Inicio";
      case "end":
        return "Fin";
      case "negative":
        return "Hábito a evitar";
      case "reminderHour":
        return "Hora del aviso";
      case "reminderMinute":
        return "Minuto del aviso";
      default:
        return key;
    }
  }

  private void cancel() {
    close();
    cancelled.run();
  }

  @Override
  public void close() {
    closed = true;
    if (dialog != null) dialog.dismiss();
  }
}

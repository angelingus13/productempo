package com.memora.app;

import java.util.*;
import org.json.*;

/**
 * Explicit choices over a frozen three-way comparison. Caller must guard its local/remote revision.
 */
final class SyncReview {
  private final JSONObject base, local, remote;
  private final JSONArray conflicts;

  SyncReview(JSONObject base, JSONObject local, JSONObject remote) throws Exception {
    SyncMerge.Result result = SyncMerge.merge(base, local, remote);
    this.base = copy(base);
    this.local = copy(local);
    this.remote = copy(remote);
    conflicts = result.conflicts();
  }

  JSONArray conflicts() throws Exception {
    return new JSONArray(conflicts.toString());
  }

  static boolean selectable(JSONObject conflict) {
    return Arrays.asList(
            "field_conflict",
            "identity_collision",
            "delete_or_restore_conflict",
            "concurrent_study")
        .contains(conflict.optString("reason"));
  }

  SyncMerge.Result resolve(JSONArray selections) throws Exception {
    if (selections.length() != conflicts.length())
      throw new IllegalArgumentException("Debes revisar todos los conflictos");
    Map<Integer, String> choices = new HashMap<>();
    for (int i = 0; i < selections.length(); i++) {
      JSONObject choice = selections.getJSONObject(i);
      Object raw = choice.get("index");
      if (!(raw instanceof Number) || !raw.toString().matches("[0-9]+"))
        throw new IllegalArgumentException("Selección inválida");
      int index = choice.getInt("index");
      String side = choice.getString("side");
      if (!raw.toString().equals(String.valueOf(index))
          || index < 0
          || index >= conflicts.length()
          || choices.put(index, side) != null
          || !Arrays.asList("base", "local", "remote").contains(side))
        throw new IllegalArgumentException("Selección duplicada o desconocida");
      if (!selectable(conflicts.getJSONObject(index)))
        throw new IllegalStateException(
            "Este conflicto de relaciones necesita una revisión adicional");
    }
    // Study progress and the associated review log cannot be picked from different histories.
    Set<String> progress =
        new HashSet<>(Arrays.asList("intervals", "step", "nextDue", "active", "completedCount"));
    for (int i = 0; i < conflicts.length(); i++) {
      JSONObject study = conflicts.getJSONObject(i);
      if (!study.getString("reason").equals("concurrent_study")) continue;
      for (int j = 0; j < conflicts.length(); j++) {
        JSONObject other = conflicts.getJSONObject(j);
        boolean sameTopic = study.getString("id").equals(other.getString("id"));
        Set<String> fields = new HashSet<>(Arrays.asList(other.optString("fields").split(",")));
        fields.retainAll(progress);
        if (((sameTopic && (!fields.isEmpty() || other.optString("fields").equals("$record")))
                || reviewOf(other.getString("id"), study.getString("id")))
            && !choices.get(i).equals(choices.get(j)))
          throw new IllegalArgumentException(
              "El progreso y el historial de repaso deben elegirse de la misma versión");
      }
    }
    JSONObject left = copy(local), right = copy(remote);
    for (int i = 0; i < conflicts.length(); i++) {
      JSONObject conflict = conflicts.getJSONObject(i);
      if (conflict.getString("reason").equals("concurrent_study")) continue;
      String id = conflict.getString("id"), side = choices.get(i);
      JSONObject cell = conflict.getJSONObject(side);
      if (conflict.getString("reason").equals("field_conflict")) {
        JSONObject fields = cell.getJSONObject("value");
        String[] names = conflict.getString("fields").split(",");
        for (JSONObject branch : new JSONObject[] {left, right}) {
          JSONObject target =
              branch.getJSONObject("records").getJSONObject(id).getJSONObject("fields");
          for (String name : names) target.remove(name);
          Iterator<String> keys = fields.keys();
          while (keys.hasNext()) {
            String key = keys.next();
            target.put(key, fields.get(key));
          }
        }
      } else {
        JSONObject selected =
            cell.getBoolean("present") ? cell.getJSONObject("value") : tombstone(id);
        left.getJSONObject("records").put(id, copy(selected));
        right.getJSONObject("records").put(id, copy(selected));
      }
    }
    for (int i = 0; i < conflicts.length(); i++) {
      JSONObject conflict = conflicts.getJSONObject(i);
      if (!conflict.getString("reason").equals("concurrent_study")) continue;
      String topic = conflict.getString("id");
      JSONObject source = source(choices.get(i)).getJSONObject("records");
      Set<String> reviewIds = new TreeSet<>();
      for (JSONObject original : new JSONObject[] {base, local, remote}) {
        JSONObject rows = original.getJSONObject("records");
        Iterator<String> keys = rows.keys();
        while (keys.hasNext()) {
          String id = keys.next();
          JSONObject row = rows.getJSONObject(id);
          if (row.getString("type").equals("review")
              && !row.optBoolean("deleted")
              && topic.equals(row.getJSONObject("fields").getString("topic"))) reviewIds.add(id);
        }
      }
      for (JSONObject branch : new JSONObject[] {left, right}) {
        JSONObject rows = branch.getJSONObject("records");
        for (String id : reviewIds)
          rows.put(id, source.has(id) ? copy(source.getJSONObject(id)) : tombstone(id));
        JSONObject chosen = source.optJSONObject(topic);
        if (chosen == null || chosen.optBoolean("deleted"))
          rows.put(topic, chosen == null ? tombstone(topic) : copy(chosen));
        else {
          JSONObject current = rows.optJSONObject(topic);
          if (current == null || current.optBoolean("deleted")) rows.put(topic, copy(chosen));
          else {
            JSONObject target = current.getJSONObject("fields"),
                original = chosen.getJSONObject("fields");
            for (String field : progress) {
              target.remove(field);
              if (original.has(field)) target.put(field, original.get(field));
            }
          }
        }
      }
    }
    // Re-run the complete merge, including dangling links and duplicate logical record checks.
    return SyncMerge.merge(base, left, right);
  }

  private JSONObject source(String side) {
    return side.equals("base") ? base : side.equals("local") ? local : remote;
  }

  private boolean reviewOf(String id, String topic) throws Exception {
    for (JSONObject original : new JSONObject[] {base, local, remote}) {
      JSONObject row = original.getJSONObject("records").optJSONObject(id);
      if (row != null
          && row.getString("type").equals("review")
          && !row.optBoolean("deleted")
          && topic.equals(row.getJSONObject("fields").getString("topic"))) return true;
    }
    return false;
  }

  private JSONObject tombstone(String id) throws Exception {
    for (JSONObject original : new JSONObject[] {base, local, remote}) {
      JSONObject row = original.getJSONObject("records").optJSONObject(id);
      if (row != null)
        return new JSONObject().put("type", row.getString("type")).put("deleted", true);
    }
    throw new IllegalArgumentException("No se puede retirar una identidad desconocida");
  }

  private static JSONObject copy(JSONObject value) throws Exception {
    return new JSONObject(value.toString());
  }
}

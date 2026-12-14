package com.memora.app;

import java.math.BigDecimal;
import java.util.*;
import org.json.*;

/**
 * Three-way merge of complete, account-scoped, canonical documents. No I/O or clock arbitration.
 */
final class SyncMerge {
  private static final Object MISSING = new Object();
  private static final Set<String> TYPES =
      new HashSet<>(
          Arrays.asList(
              "task",
              "habit",
              "event",
              "project",
              "log",
              "session",
              "topic",
              "review",
              "plan",
              "template",
              "filter",
              "category",
              "preferences"));
  private static final Set<String> LOCAL_FIELDS =
      new HashSet<>(
          Arrays.asList(
              "id",
              "kind",
              "alarm",
              "elapsedEnd",
              "clockBoot",
              "accessToken",
              "refreshToken",
              "purchaseToken"));
  private static final int MAX_RECORDS = 20000, MAX_CHARS = 8 * 1024 * 1024;

  static final class Result {
    private final JSONObject merged;
    private final JSONArray conflicts;

    Result(JSONObject merged, JSONArray conflicts) {
      this.merged = merged;
      this.conflicts = conflicts;
    }

    boolean ready() {
      return conflicts.length() == 0;
    }

    JSONArray conflicts() throws Exception {
      return new JSONArray(conflicts.toString());
    }

    JSONObject document() throws Exception {
      if (!ready())
        throw new IllegalStateException(
            "Hay cambios incompatibles que necesitan revisión. No se ha aplicado ninguno.");
      return new JSONObject(merged.toString());
    }
  }

  static Result merge(JSONObject base, JSONObject local, JSONObject remote) throws Exception {
    validate(base);
    validate(local);
    validate(remote);
    if (!base.getString("space").equals(local.getString("space"))
        || !base.getString("space").equals(remote.getString("space")))
      throw new IllegalArgumentException("Los datos pertenecen a espacios distintos");
    JSONObject b = base.getJSONObject("records"),
        l = local.getJSONObject("records"),
        r = remote.getJSONObject("records");
    // Missing an existing record is not proof of deletion: explicit tombstones are required.
    for (String id : keys(b))
      if (!l.has(id) || !r.has(id))
        throw new IllegalArgumentException("Documento incompleto: falta un registro de la base");
    SortedSet<String> ids = keys(b, l, r);
    if (ids.size() > MAX_RECORDS)
      throw new IllegalArgumentException("Demasiados registros al combinar");
    JSONObject merged = new JSONObject();
    JSONArray conflicts = new JSONArray();
    for (String id : ids) {
      Object before = value(b, id), left = value(l, id), right = value(r, id);
      if (typeChanged(before, left) || typeChanged(before, right) || typeChanged(left, right)) {
        conflict(conflicts, id, "$record", "type_changed", before, left, right);
        continue;
      }
      Object selected;
      if (equal(left, right)) selected = left;
      else if (equal(left, before)) selected = right;
      else if (equal(right, before)) selected = left;
      else if (live(before) && live(left) && live(right)) {
        JSONObject record = (JSONObject) before;
        selected =
            new JSONObject()
                .put("type", record.getString("type"))
                .put(
                    "fields",
                    mergeFields(
                        id,
                        record.getString("type"),
                        record.getJSONObject("fields"),
                        ((JSONObject) left).getJSONObject("fields"),
                        ((JSONObject) right).getJSONObject("fields"),
                        conflicts));
      } else {
        conflict(
            conflicts,
            id,
            "$record",
            before == MISSING ? "identity_collision" : "delete_or_restore_conflict",
            before,
            left,
            right);
        continue;
      }
      if (selected != MISSING) merged.put(id, copy(selected));
    }
    JSONObject out =
        new JSONObject()
            .put("version", 1)
            .put("space", base.getString("space"))
            .put("records", merged);
    detectConcurrentReviews(b, l, r, conflicts);
    detectDuplicates(merged, conflicts);
    if (out.toString().length() > MAX_CHARS)
      throw new IllegalArgumentException("Documento combinado demasiado grande");
    return new Result(out, conflicts);
  }

  private static JSONObject mergeFields(
      String id, String type, JSONObject b, JSONObject l, JSONObject r, JSONArray conflicts)
      throws Exception {
    List<Set<String>> groups = new ArrayList<>();
    // These fields form one invariant. Never synthesize a schedule/progress state from two
    // alternatives.
    if (type.equals("task"))
      groups.add(set("date", "time", "repeat", "anchor", "done", "completed", "nextId"));
    if (type.equals("habit"))
      groups.add(set("start", "target", "unit", "negative", "days", "ruleHistory"));
    if (type.equals("event"))
      groups.add(set("date", "start", "end", "repeat", "until", "reminder"));
    if (type.equals("topic"))
      groups.add(set("intervals", "step", "nextDue", "active", "completedCount"));
    if (type.equals("topic")) groups.add(set("reminderHour", "reminderMinute"));
    if (type.equals("log")) groups.add(set("habit", "date", "value"));
    if (type.equals("review")) groups.add(keys(b, l, r));
    if (type.equals("session")) groups.add(keys(b, l, r));
    if (type.equals("plan")) groups.add(set("date", "scope", "priorities"));
    Set<String> grouped = new HashSet<>();
    for (Set<String> group : groups) grouped.addAll(group);
    for (String field : keys(b, l, r)) if (!grouped.contains(field)) groups.add(set(field));
    JSONObject result = new JSONObject();
    for (Set<String> group : groups) {
      JSONObject before = pick(b, group), left = pick(l, group), right = pick(r, group), selected;
      if (equal(left, right)) selected = left;
      else if (equal(left, before)) selected = right;
      else if (equal(right, before)) selected = left;
      else {
        conflict(
            conflicts,
            id,
            android.text.TextUtils.join(",", new TreeSet<>(group)),
            "field_conflict",
            before,
            left,
            right);
        continue;
      }
      for (String field : keys(selected)) result.put(field, copy(selected.get(field)));
    }
    return result;
  }

  private static Map<String, JSONObject> changedReviews(JSONObject base, JSONObject branch)
      throws Exception {
    Map<String, JSONObject> changes = new TreeMap<>();
    for (String id : keys(base, branch)) {
      Object before = value(base, id), after = value(branch, id);
      if (equal(before, after)) continue;
      Object origin = live(after) ? after : before;
      if (!live(origin) || !((JSONObject) origin).getString("type").equals("review")) continue;
      String topic = ((JSONObject) origin).getJSONObject("fields").getString("topic");
      changes.computeIfAbsent(topic, key -> new JSONObject()).put(id, cell(after));
    }
    return changes;
  }

  private static void detectConcurrentReviews(
      JSONObject base, JSONObject local, JSONObject remote, JSONArray conflicts) throws Exception {
    Map<String, JSONObject> left = changedReviews(base, local),
        right = changedReviews(base, remote);
    for (String topic : left.keySet())
      if (right.containsKey(topic) && !equal(left.get(topic), right.get(topic)))
        conflict(
            conflicts,
            topic,
            "study",
            "concurrent_study",
            value(base, topic),
            new JSONObject()
                .put("topic", cell(value(local, topic)))
                .put("reviews", left.get(topic)),
            new JSONObject()
                .put("topic", cell(value(remote, topic)))
                .put("reviews", right.get(topic)));
  }

  private static void detectDuplicates(JSONObject records, JSONArray conflicts) throws Exception {
    Map<String, String> seen = new HashMap<>();
    for (String id : keys(records)) {
      JSONObject record = records.getJSONObject(id);
      if (!live(record)) continue;
      String type = record.getString("type"), natural = null;
      JSONObject f = record.getJSONObject("fields");
      if (type.equals("review")) {
        String topic = f.getString("topic");
        Object parent = value(records, topic);
        if (!live(parent) || !((JSONObject) parent).getString("type").equals("topic"))
          conflicts.put(
              new JSONObject()
                  .put("id", id)
                  .put("otherId", topic)
                  .put("reason", "review_without_topic")
                  .put("record", record));
      }
      if (type.equals("log") && f.has("habit") && f.has("date"))
        natural = new JSONArray().put(type).put(f.get("habit")).put(f.get("date")).toString();
      if (type.equals("plan") && f.has("scope") && f.has("date"))
        natural = new JSONArray().put(type).put(f.get("scope")).put(f.get("date")).toString();
      if (natural != null) {
        String previous = seen.putIfAbsent(natural, id);
        if (previous != null)
          conflicts.put(
              new JSONObject()
                  .put("id", id)
                  .put("otherId", previous)
                  .put("reason", "duplicate_logical_record")
                  .put("local", records.get(previous))
                  .put("remote", record));
      }
    }
  }

  private static void conflict(
      JSONArray out, String id, String fields, String reason, Object b, Object l, Object r)
      throws Exception {
    out.put(
        new JSONObject()
            .put("id", id)
            .put("fields", fields)
            .put("reason", reason)
            .put("base", cell(b))
            .put("local", cell(l))
            .put("remote", cell(r)));
  }

  private static JSONObject cell(Object v) throws Exception {
    return v == MISSING
        ? new JSONObject().put("present", false)
        : new JSONObject().put("present", true).put("value", copy(v));
  }

  private static boolean typeChanged(Object a, Object b) throws Exception {
    return a instanceof JSONObject
        && b instanceof JSONObject
        && !((JSONObject) a).getString("type").equals(((JSONObject) b).getString("type"));
  }

  private static boolean live(Object v) {
    return v instanceof JSONObject && !((JSONObject) v).optBoolean("deleted", false);
  }

  private static Set<String> set(String... keys) {
    return new TreeSet<>(Arrays.asList(keys));
  }

  private static SortedSet<String> keys(JSONObject... objects) {
    SortedSet<String> result = new TreeSet<>();
    for (JSONObject o : objects) {
      Iterator<String> it = o.keys();
      while (it.hasNext()) result.add(it.next());
    }
    return result;
  }

  private static Object value(JSONObject o, String key) throws Exception {
    return o.has(key) ? o.get(key) : MISSING;
  }

  private static JSONObject pick(JSONObject o, Set<String> fields) throws Exception {
    JSONObject selected = new JSONObject();
    for (String field : fields) if (o.has(field)) selected.put(field, o.get(field));
    return selected;
  }

  private static Object copy(Object v) throws Exception {
    if (v instanceof JSONObject) return new JSONObject(v.toString());
    if (v instanceof JSONArray) return new JSONArray(v.toString());
    return v;
  }

  private static boolean equal(Object a, Object b) throws Exception {
    if (a == MISSING || b == MISSING) return a == b;
    if (a == JSONObject.NULL || b == JSONObject.NULL) return a == b;
    if (a instanceof JSONObject && b instanceof JSONObject) {
      JSONObject x = (JSONObject) a, y = (JSONObject) b;
      if (!keys(x).equals(keys(y))) return false;
      for (String k : keys(x)) if (!equal(x.get(k), y.get(k))) return false;
      return true;
    }
    if (a instanceof JSONArray && b instanceof JSONArray) {
      JSONArray x = (JSONArray) a, y = (JSONArray) b;
      if (x.length() != y.length()) return false;
      for (int i = 0; i < x.length(); i++) if (!equal(x.get(i), y.get(i))) return false;
      return true;
    }
    if (a instanceof Number && b instanceof Number)
      return new BigDecimal(a.toString()).compareTo(new BigDecimal(b.toString())) == 0;
    return a.equals(b);
  }

  private static void validate(JSONObject doc) throws Exception {
    if (!keys(doc).equals(set("version", "space", "records"))
        || !(doc.get("version") instanceof Number)
        || doc.getInt("version") != 1
        || !doc.get("version").toString().equals("1"))
      throw new IllegalArgumentException("Versión o estructura de sincronización no compatible");
    if (!(doc.get("space") instanceof String))
      throw new IllegalArgumentException("Espacio no válido");
    String space = doc.getString("space");
    if (!space.matches("[a-zA-Z0-9_-]{1,128}"))
      throw new IllegalArgumentException("Espacio no válido");
    JSONObject records = doc.getJSONObject("records");
    if (records.length() > MAX_RECORDS) throw new IllegalArgumentException("Demasiados registros");
    for (String id : keys(records)) {
      if (!id.matches("[a-zA-Z0-9_-]{1,128}"))
        throw new IllegalArgumentException("Identidad global inválida");
      JSONObject record = records.getJSONObject(id);
      if (!TYPES.contains(record.getString("type")))
        throw new IllegalArgumentException("Tipo no sincronizable");
      if (record.has("deleted")) {
        if (!keys(record).equals(set("type", "deleted"))
            || !Boolean.TRUE.equals(record.get("deleted")))
          throw new IllegalArgumentException("Marca de borrado inválida");
      } else {
        if (!keys(record).equals(set("type", "fields")))
          throw new IllegalArgumentException("Registro inválido");
        JSONObject f = record.getJSONObject("fields");
        for (String name : keys(f))
          if (LOCAL_FIELDS.contains(name))
            throw new IllegalArgumentException("Campo local en sincronización: " + name);
        if (record.getString("type").equals("review")
            && (!(f.opt("topic") instanceof String)
                || !f.getString("topic").matches("[a-zA-Z0-9_-]{1,128}")))
          throw new IllegalArgumentException("Vínculo de repaso inválido");
        bounded(f, 0);
      }
    }
    if (doc.toString().length() > MAX_CHARS)
      throw new IllegalArgumentException("Documento demasiado grande");
  }

  private static void bounded(Object v, int depth) throws Exception {
    if (depth > 12) throw new IllegalArgumentException("Datos demasiado anidados");
    if (v instanceof JSONObject) {
      JSONObject o = (JSONObject) v;
      if (o.length() > 200) throw new IllegalArgumentException("Demasiados campos");
      for (String key : keys(o)) {
        if (Arrays.asList("accessToken", "refreshToken", "purchaseToken").contains(key))
          throw new IllegalArgumentException("Credencial no sincronizable");
        if (key.length() > 128) throw new IllegalArgumentException("Campo demasiado largo");
        bounded(o.get(key), depth + 1);
      }
    } else if (v instanceof JSONArray) {
      JSONArray a = (JSONArray) v;
      if (a.length() > 10000) throw new IllegalArgumentException("Lista demasiado grande");
      for (int i = 0; i < a.length(); i++) bounded(a.get(i), depth + 1);
    } else if (v instanceof String) {
      if (((String) v).length() > 200000)
        throw new IllegalArgumentException("Texto demasiado grande");
    } else if (v instanceof Number) {
      if (!Double.isFinite(((Number) v).doubleValue()))
        throw new IllegalArgumentException("Número inválido");
    } else if (v != JSONObject.NULL && !(v instanceof Boolean))
      throw new IllegalArgumentException("Valor no compatible");
  }
}

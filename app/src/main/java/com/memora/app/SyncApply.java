package com.memora.app;

import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import java.util.*;
import org.json.*;

/** Applies a resolved canonical document, only against the exact local capture used to merge it. */
final class SyncApply {
  private final SuiteStore store;
  private final JSONObject records, identities;
  private final Map<String, String> localIds = new HashMap<>();
  private final Set<String> usedItemIds = new HashSet<>();
  private long topicSequence, historySequence;

  private SyncApply(SuiteStore store, JSONObject records, JSONObject identities) throws Exception {
    this.store = store;
    this.records = records;
    this.identities = identities;
    topicSequence = sequence("topics");
    historySequence = sequence("history");
    for (String key : keys(identities)) {
      JSONObject entry = identities.getJSONObject(key);
      if (entry.optBoolean("retired")) continue;
      JSONArray pair = new JSONArray(key);
      String type = pair.getString(0),
          local = pair.getString(1),
          global = entry.getString("global");
      if (records.has(global) && !records.getJSONObject(global).getString("type").equals(type))
        throw new IllegalArgumentException("La identidad cambió de tipo");
      localIds.putIfAbsent(global, local);
      if (type.equals("topic")) topicSequence = Math.max(topicSequence, Long.parseLong(local));
      else if (type.equals("review"))
        historySequence = Math.max(historySequence, Long.parseLong(local));
      else if (!type.equals("category") && !type.equals("preferences")) usedItemIds.add(local);
    }
  }

  static JSONObject apply(SuiteStore store, JSONObject lease, JSONObject incoming)
      throws Exception {
    String space = lease.getString("space"), generation = lease.getString("generation");
    if (!space.equals(incoming.getString("space")))
      throw new IllegalArgumentException("Respuesta de otro espacio");
    SQLiteDatabase db = store.helper.getWritableDatabase();
    db.beginTransaction();
    try {
      if (!SyncIdentity.current(store, space, generation))
        throw new IllegalStateException("La sincronización cambió; vuelve a prepararla");
      JSONObject fresh = SyncIdentity.capture(store, space),
          current = fresh.getJSONObject("document");
      if (!EditorDrafts.equal(current, lease.getJSONObject("document"))) {
        if (EditorDrafts.equal(current, incoming)) {
          db.setTransactionSuccessful();
          return fresh;
        }
        throw new IllegalStateException(
            "Tus datos locales cambiaron mientras se preparaba la sincronización");
      }
      JSONObject resolved = SyncMerge.merge(current, current, incoming).document();
      JSONObject previous = store.snapshot(),
          state = store.metadata(SyncIdentity.KEY),
          previousState = new JSONObject(state.toString());
      SyncApply adapter =
          new SyncApply(
              store, resolved.getJSONObject("records"), state.getJSONObject("identities"));
      JSONObject converted = adapter.convert(previous);
      SuiteStore.validateLegacy(converted);
      JSONArray items = converted.getJSONArray("items");
      Set<String> itemIds = new HashSet<>();
      for (int i = 0; i < items.length(); i++) {
        JSONObject item = items.getJSONObject(i);
        if (!itemIds.add(item.getString("id")))
          throw new IllegalArgumentException("Dos registros usan el mismo identificador local");
        SuiteValidation.item(item);
      }
      JSONObject settings = converted.getJSONObject("meta").optJSONObject("settings");
      if (settings != null) SuiteValidation.metadata("settings", settings);
      store.helper.importJson(converted.toString());
      db.delete("suite_items", null, null);
      for (int i = 0; i < items.length(); i++) store.save(items.getJSONObject(i));
      if (settings != null) store.meta("settings", settings);
      store.meta(SyncIdentity.KEY, state);
      JSONObject after = SyncIdentity.capture(store, space);
      // Detect normalization, lost fields, invalid natural IDs, and lossy mappings before commit.
      if (!EditorDrafts.equal(after.getJSONObject("document"), resolved))
        throw new IllegalArgumentException("La conversión perdería información; no se ha aplicado");
      state = store.metadata(SyncIdentity.KEY);
      state.put("alarmsPending", true);
      store.meta(SyncIdentity.KEY, state);
      store.meta(
          "sync_recovery", new JSONObject().put("backup", previous).put("registry", previousState));
      db.setTransactionSuccessful();
      return after;
    } finally {
      db.endTransaction();
    }
  }

  private long sequence(String table) {
    long max = 0;
    try (Cursor c =
        store.helper.getReadableDatabase().rawQuery("SELECT MAX(id) FROM " + table, null)) {
      if (c.moveToFirst()) max = c.getLong(0);
    }
    try (Cursor c =
        store
            .helper
            .getReadableDatabase()
            .rawQuery("SELECT seq FROM sqlite_sequence WHERE name=?", new String[] {table})) {
      if (c.moveToFirst()) max = Math.max(max, c.getLong(0));
    }
    return max;
  }

  private static SortedSet<String> keys(JSONObject o) {
    SortedSet<String> keys = new TreeSet<>();
    Iterator<String> it = o.keys();
    while (it.hasNext()) keys.add(it.next());
    return keys;
  }

  private static boolean live(JSONObject row) {
    return !row.optBoolean("deleted");
  }

  private String reference(String global, String type, boolean requireLive) throws Exception {
    if (global.isEmpty()) return "";
    if (!records.has(global)) throw new IllegalArgumentException("Falta un registro vinculado");
    JSONObject row = records.getJSONObject(global);
    if (!row.getString("type").equals(type) || (requireLive && !live(row)))
      throw new IllegalArgumentException("Vínculo incompatible o eliminado");
    return localIds.get(global);
  }

  private void allocate() throws Exception {
    for (String global : keys(records)) {
      JSONObject row = records.getJSONObject(global);
      String type = row.getString("type");
      JSONObject f = live(row) ? row.getJSONObject("fields") : new JSONObject();
      String required = null;
      if (live(row) && type.equals("category")) required = f.getString("name");
      if (live(row) && type.equals("plan"))
        required = "plan-" + f.getString("scope") + "-" + f.getString("date");
      if (required != null
          && localIds.containsKey(global)
          && !required.equals(localIds.get(global))) {
        for (String key : keys(identities)) {
          JSONObject entry = identities.getJSONObject(key);
          if (global.equals(entry.getString("global"))) entry.put("retired", true);
        }
        localIds.remove(global);
      }
      if (localIds.containsKey(global)) continue;
      String local;
      if (type.equals("topic")) {
        if (topicSequence >= 9007199254740991L)
          throw new IllegalStateException("No quedan identificadores de temas");
        local = String.valueOf(++topicSequence);
      } else if (type.equals("review")) {
        if (historySequence >= 9007199254740991L)
          throw new IllegalStateException("No quedan identificadores de repasos");
        local = String.valueOf(++historySequence);
      } else if (type.equals("category"))
        local = live(row) ? f.getString("name") : "deleted-" + global;
      else if (type.equals("preferences")) local = "settings";
      else if (type.equals("plan") && live(row))
        local = "plan-" + f.getString("scope") + "-" + f.getString("date");
      else {
        local = "sync-" + global;
        while (usedItemIds.contains(local)) local = "sync-" + UUID.randomUUID();
      }
      String key = new JSONArray().put(type).put(local).toString();
      if (identities.has(key) && !global.equals(identities.getJSONObject(key).getString("global")))
        throw new IllegalArgumentException("Colisión con una identidad local");
      identities.put(key, new JSONObject().put("type", type).put("global", global));
      localIds.put(global, local);
      if (!Arrays.asList("topic", "review", "category", "preferences").contains(type))
        usedItemIds.add(local);
    }
  }

  private JSONObject convert(JSONObject previous) throws Exception {
    allocate();
    JSONArray topics = new JSONArray(),
        history = new JSONArray(),
        categories = new JSONArray(),
        items = new JSONArray();
    JSONObject meta = new JSONObject(previous.getJSONObject("meta").toString());
    Set<String> categoryNames = new HashSet<>();
    boolean preferencesSeen = false;
    for (String global : keys(records)) {
      JSONObject row = records.getJSONObject(global);
      String type = row.getString("type"), local = localIds.get(global);
      if (!live(row)) {
        if (type.equals("preferences"))
          throw new IllegalArgumentException(
              "Restablece los ajustes en lugar de eliminar su registro");
        continue;
      }
      JSONObject fields = new JSONObject(row.getJSONObject("fields").toString());
      if (type.equals("category")) {
        String name = fields.getString("name");
        if (name.trim().isEmpty() || !categoryNames.add(name))
          throw new IllegalArgumentException("Categoría vacía o duplicada");
        categories.put(name);
        continue;
      }
      if (type.equals("preferences")) {
        if (preferencesSeen) throw new IllegalArgumentException("Hay varios registros de ajustes");
        preferencesSeen = true;
        JSONObject settings = meta.optJSONObject("settings");
        if (settings == null) settings = new JSONObject();
        Set<String> allowed =
            new HashSet<>(
                Arrays.asList(
                    "work",
                    "shortBreak",
                    "longBreak",
                    "cycles",
                    "auto",
                    "daily",
                    "weekly",
                    "theme"));
        for (String key : allowed) settings.remove(key);
        for (String key : keys(fields)) {
          if (!allowed.contains(key))
            throw new IllegalArgumentException("Ajuste remoto no permitido");
          settings.put(key, fields.get(key));
        }
        meta.put("settings", settings);
        continue;
      }
      if (type.equals("topic")) {
        String category = fields.getString("categoryId");
        fields.remove("categoryId");
        fields
            .put("category", reference(category, "category", true))
            .put("id", Long.parseLong(local));
        SuiteValidation.bool(fields, "active");
        SuiteValidation.integer(fields, "createdAt", 1, 9007199254740991L);
        topics.put(fields);
        continue;
      }
      if (type.equals("review")) {
        String topic = reference(fields.getString("topic"), "topic", true);
        if (topic.isEmpty()) throw new IllegalArgumentException("Repaso sin tema");
        fields.remove("topic");
        fields.put("topicId", Long.parseLong(topic)).put("id", Long.parseLong(local));
        SuiteValidation.integer(fields, "completedAt", 0, 9007199254740991L);
        history.put(fields);
        continue;
      }
      fields.put("id", local).put("kind", type);
      if (fields.has("project"))
        fields.put("project", reference(fields.getString("project"), "project", false));
      if (fields.has("taskId"))
        fields.put("taskId", reference(fields.getString("taskId"), "task", false));
      if (fields.has("nextId"))
        fields.put("nextId", reference(fields.getString("nextId"), "task", false));
      if (type.equals("log"))
        fields.put("habit", reference(fields.getString("habit"), "habit", false));
      if (type.equals("filter") && fields.optString("filter").startsWith("project:"))
        fields.put(
            "filter",
            "project:" + reference(fields.getString("filter").substring(8), "project", false));
      if (fields.has("link") && !fields.getString("link").isEmpty()) {
        String link = fields.getString("link");
        int split = link.indexOf(':');
        String target = split < 0 ? "" : link.substring(0, split);
        if (!Arrays.asList("topic", "task", "habit").contains(target) || split == link.length() - 1)
          throw new IllegalArgumentException("Vínculo de agenda inválido");
        fields.put("link", target + ":" + reference(link.substring(split + 1), target, false));
      }
      if (type.equals("plan")) {
        JSONArray source = fields.getJSONArray("priorities"), mapped = new JSONArray();
        for (int i = 0; i < source.length(); i++)
          mapped.put(reference(source.getString(i), "task", false));
        fields.put("priorities", mapped);
      }
      if (type.equals("task") || type.equals("event"))
        fields.put(
            "alarm",
            fields.optBoolean("done")
                ? 0
                : SuiteRecurrence.nextAlarm(fields, System.currentTimeMillis()));
      items.put(fields);
    }
    return new JSONObject()
        .put("version", 6)
        .put("topics", topics)
        .put("history", history)
        .put("categories", categories)
        .put("items", items)
        .put("meta", meta);
  }
}

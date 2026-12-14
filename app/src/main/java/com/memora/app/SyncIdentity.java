package com.memora.app;

import android.database.sqlite.SQLiteDatabase;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.*;

/**
 * Outbound canonical adapter. Account authorization and inbound writes are deliberately separate.
 */
final class SyncIdentity {
  static final String KEY = "sync_private";
  private final String space;
  private final JSONObject identities, records = new JSONObject();
  private static final Map<String, Set<String>> FIELDS = new HashMap<>();

  static {
    allow(
        "task",
        "title created priority date time repeat tags notes subtasks anchor done completed"
            + " project nextId");
    allow("habit", "title created start target unit days negative time notes archived ruleHistory");
    allow("event", "title created date start end repeat until category color link notes reminder");
    allow("project", "title created archived");
    allow("log", "date value notes habit");
    allow("session", "title date ended minutes project tags taskId");
    allow("filter", "title created query filter");
    allow("plan", "scope date goals priorities wins next");
    allow("template", "title created steps");
  }

  private static void allow(String type, String fields) {
    FIELDS.put(type, new HashSet<>(Arrays.asList(fields.split(" "))));
  }

  private SyncIdentity(String space, JSONObject identities) {
    this.space = space;
    this.identities = identities;
  }

  static JSONObject capture(SuiteStore store, String space) throws Exception {
    if (space == null || !space.matches("[a-zA-Z0-9_-]{1,128}"))
      throw new IllegalArgumentException("Espacio inválido");
    SQLiteDatabase db = store.helper.getWritableDatabase();
    db.beginTransaction();
    try {
      JSONObject state = store.metadata(KEY);
      if (state.length() != 0
          && (state.optInt("version") != 1
              || !(state.opt("space") instanceof String)
              || !state.optString("generation").matches("[0-9a-f-]{36}")
              || !(state.opt("identities") instanceof JSONObject)
              || !Arrays.asList("ready", "needs_review").contains(state.optString("status"))))
        throw new IllegalStateException("Estado de sincronización incompleto o no compatible");
      if (state.has("space") && !space.equals(state.getString("space")))
        throw new IllegalStateException(
            "Desconecta y revisa los datos antes de cambiar de espacio");
      if (state.optString("status").equals("needs_review"))
        throw new IllegalStateException("Revisa la sincronización después de restaurar una copia");
      if (!state.has("space"))
        state
            .put("version", 1)
            .put("space", space)
            .put("generation", UUID.randomUUID().toString())
            .put("status", "ready")
            .put("identities", new JSONObject());
      SyncIdentity adapter = new SyncIdentity(space, state.getJSONObject("identities"));
      JSONObject document = adapter.convert(store.snapshot());
      // Structural/relationship conflicts must not commit a partially constructed registry.
      SyncMerge.merge(document, document, document).document();
      JSONObject captured =
          new JSONObject()
              .put("space", space)
              .put("generation", state.getString("generation"))
              .put("document", document);
      store.meta(KEY, state);
      db.setTransactionSuccessful();
      return captured;
    } finally {
      db.endTransaction();
    }
  }

  static boolean current(SuiteStore store, String space, String generation) throws Exception {
    JSONObject state = store.metadata(KEY);
    return state.optString("status").equals("ready")
        && space.equals(state.optString("space"))
        && generation.equals(state.optString("generation"));
  }

  static void pauseAfterRestore(SuiteStore store) throws Exception {
    JSONObject state = store.metadata(KEY);
    if (!state.has("space")) return;
    state.put("status", "needs_review").put("generation", UUID.randomUUID().toString());
    store.meta(KEY, state);
  }

  private String identity(String type, String local, String natural) throws Exception {
    String key = new JSONArray().put(type).put(local).toString();
    String naturalId =
        natural == null
            ? null
            : UUID.nameUUIDFromBytes(
                    (space + "\n" + type + "\n" + natural).getBytes(StandardCharsets.UTF_8))
                .toString();
    if (identities.has(key)
        && naturalId != null
        && !naturalId.equals(identities.getJSONObject(key).getString("global"))) {
      JSONObject previous =
          new JSONObject(identities.getJSONObject(key).toString()).put("retired", true);
      identities.put(
          new JSONArray().put("retired").put(previous.getString("global")).toString(), previous);
      identities.remove(key);
    }
    if (!identities.has(key))
      identities.put(
          key,
          new JSONObject()
              .put("global", naturalId == null ? UUID.randomUUID().toString() : naturalId)
              .put("type", type));
    return identities.getJSONObject(key).getString("global");
  }

  private String reference(String type, String local) throws Exception {
    return local.isEmpty() ? "" : identity(type, local, null);
  }

  private void put(String id, String type, JSONObject fields) throws Exception {
    JSONObject record = new JSONObject().put("type", type).put("fields", fields);
    if (records.has(id) && !EditorDrafts.equal(records.get(id), record))
      throw new IllegalStateException(
          "Dos registros locales representan el mismo dato con valores distintos");
    records.put(id, record);
  }

  private JSONObject convert(JSONObject snapshot) throws Exception {
    JSONArray topics = snapshot.getJSONArray("topics"),
        items = snapshot.getJSONArray("items"),
        history = snapshot.getJSONArray("history"),
        categories = snapshot.getJSONArray("categories");
    // Allocate all independently identified targets before translating links or natural keys.
    for (int i = 0; i < topics.length(); i++)
      identity("topic", topics.getJSONObject(i).getString("id"), null);
    for (int i = 0; i < items.length(); i++) {
      JSONObject item = items.getJSONObject(i);
      String type = item.getString("kind");
      if (!type.equals("log") && !type.equals("plan")) identity(type, item.getString("id"), null);
    }
    for (int i = 0; i < categories.length(); i++) {
      String name = categories.getString(i);
      put(identity("category", name, name), "category", new JSONObject().put("name", name));
    }
    for (int i = 0; i < topics.length(); i++) {
      JSONObject original = topics.getJSONObject(i), fields = new JSONObject(original.toString());
      String id = fields.getString("id");
      fields.remove("id");
      String category = fields.optString("category");
      fields.remove("category");
      fields.put("categoryId", category.isEmpty() ? "" : identity("category", category, category));
      put(identity("topic", id, null), "topic", fields);
    }
    for (int i = 0; i < history.length(); i++) {
      JSONObject fields = new JSONObject(history.getJSONObject(i).toString());
      String id = fields.getString("id"), topic = fields.getString("topicId");
      fields.remove("id");
      fields.remove("topicId");
      fields.put("topic", reference("topic", topic));
      put(identity("review", id, null), "review", fields);
    }
    for (int i = 0; i < items.length(); i++) {
      JSONObject item = items.getJSONObject(i);
      String type = item.getString("kind"), local = item.getString("id");
      Set<String> allowed = FIELDS.get(type);
      if (allowed == null)
        throw new IllegalArgumentException("Tipo local no compatible con sincronización: " + type);
      JSONObject fields = new JSONObject();
      Iterator<String> names = item.keys();
      while (names.hasNext()) {
        String name = names.next();
        if (Arrays.asList("id", "kind", "alarm").contains(name)) continue;
        if (!allowed.contains(name))
          throw new IllegalArgumentException("Campo local no compatible: " + type + "." + name);
        fields.put(name, item.get(name));
      }
      if (fields.has("project"))
        fields.put("project", reference("project", fields.getString("project")));
      if (fields.has("nextId")) fields.put("nextId", reference("task", fields.getString("nextId")));
      if (fields.has("taskId")) fields.put("taskId", reference("task", fields.getString("taskId")));
      if (type.equals("filter") && fields.optString("filter").startsWith("project:"))
        fields.put(
            "filter", "project:" + reference("project", fields.getString("filter").substring(8)));
      if (fields.has("link") && !fields.getString("link").isEmpty()) {
        String link = fields.getString("link");
        int split = link.indexOf(':');
        String target = split < 0 ? "" : link.substring(0, split);
        if (!Arrays.asList("topic", "task", "habit").contains(target) || split == link.length() - 1)
          throw new IllegalArgumentException("Vínculo de agenda no compatible");
        fields.put("link", target + ":" + reference(target, link.substring(split + 1)));
      }
      if (type.equals("plan")) {
        JSONArray priorities = fields.getJSONArray("priorities"), mapped = new JSONArray();
        for (int n = 0; n < priorities.length(); n++)
          mapped.put(reference("task", priorities.getString(n)));
        fields.put("priorities", mapped);
      }
      String natural = null;
      if (type.equals("log")) {
        String habit = reference("habit", fields.getString("habit"));
        fields.put("habit", habit);
        natural = new JSONArray().put(habit).put(fields.getString("date")).toString();
      }
      if (type.equals("plan"))
        natural =
            new JSONArray().put(fields.getString("scope")).put(fields.getString("date")).toString();
      put(identity(type, local, natural), type, fields);
    }
    JSONObject settings = snapshot.getJSONObject("meta").optJSONObject("settings");
    if (settings != null) {
      JSONObject portable = new JSONObject();
      for (String key :
          Arrays.asList(
              "work", "shortBreak", "longBreak", "cycles", "auto", "daily", "weekly", "theme"))
        if (settings.has(key)) portable.put(key, settings.get(key));
      put(identity("preferences", "settings", "settings"), "preferences", portable);
    }
    // Previously observed deletions and unresolved links stay explicit; never drop a known
    // identity.
    Iterator<String> keys = identities.keys();
    while (keys.hasNext()) {
      JSONObject entry = identities.getJSONObject(keys.next());
      String id = entry.getString("global");
      if (!records.has(id))
        records.put(id, new JSONObject().put("type", entry.getString("type")).put("deleted", true));
    }
    return new JSONObject().put("version", 1).put("space", space).put("records", records);
  }
}

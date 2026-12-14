package com.memora.app;

import android.database.sqlite.SQLiteDatabase;
import org.json.*;

/** Resolves edits made during an already verified publication, guarded against stale review UI. */
final class SyncPublishedReview {
  static JSONObject open(SuiteStore store) throws Exception {
    SQLiteDatabase db = store.helper.getWritableDatabase();
    db.beginTransaction();
    try {
      JSONObject pending = pending(store),
          lease = SyncIdentity.capture(store, pending.getJSONObject("lease").getString("space"));
      SyncReview review = review(pending, lease);
      JSONArray conflicts = review.conflicts();
      for (int i = 0; i < conflicts.length(); i++) {
        JSONObject conflict = conflicts.getJSONObject(i);
        String id = conflict.getString("id");
        for (JSONObject document :
            new JSONObject[] {
              lease.getJSONObject("document"),
              pending.getJSONObject("document"),
              pending.getJSONObject("lease").getJSONObject("document")
            }) {
          JSONObject row = document.getJSONObject("records").optJSONObject(id);
          if (row != null && row.optJSONObject("fields") != null) {
            String title = row.getJSONObject("fields").optString("title");
            if (!title.isEmpty()) {
              conflict.put("label", title);
              break;
            }
          }
        }
      }
      JSONObject ticket =
          new JSONObject()
              .put("token", pending.getString("token"))
              .put("lease", lease)
              .put("conflicts", conflicts);
      db.setTransactionSuccessful();
      return ticket;
    } finally {
      db.endTransaction();
    }
  }

  static void apply(SuiteStore store, JSONObject ticket, JSONArray selections) throws Exception {
    SQLiteDatabase db = store.helper.getWritableDatabase();
    db.beginTransaction();
    try {
      JSONObject pending = pending(store),
          fresh = SyncIdentity.capture(store, pending.getJSONObject("lease").getString("space"));
      if (!pending.getString("token").equals(ticket.getString("token"))
          || !EditorDrafts.equal(fresh, ticket.getJSONObject("lease")))
        throw new IllegalStateException(
            "Los datos cambiaron durante la revisión; vuelve a abrirla");
      JSONObject resolved = review(pending, fresh).resolve(selections).document();
      SyncApply.apply(store, fresh, resolved);
      JSONObject state = store.metadata(SyncIdentity.KEY);
      state
          .put("base", pending.getJSONObject("document"))
          .put("baseRevision", pending.getString("committedRevision"))
          .put(
              "lastAck",
              new JSONObject()
                  .put("token", pending.getString("token"))
                  .put("revision", pending.getString("committedRevision")));
      if (pending.has("publication"))
        state.put("baseFileId", pending.getJSONObject("publication").getString("fileId"));
      state.remove("pending");
      store.meta(SyncIdentity.KEY, state);
      db.setTransactionSuccessful();
    } finally {
      db.endTransaction();
    }
  }

  private static SyncReview review(JSONObject pending, JSONObject lease) throws Exception {
    return new SyncReview(
        pending.getJSONObject("lease").getJSONObject("document"),
        lease.getJSONObject("document"),
        pending.getJSONObject("document"));
  }

  private static JSONObject pending(SuiteStore store) throws Exception {
    JSONObject pending = SyncCoordinator.pending(store);
    if (!"published_conflict".equals(pending.optString("status")))
      throw new IllegalStateException("No hay una publicación confirmada pendiente de revisar");
    JSONObject lease = pending.getJSONObject("lease");
    if (!SyncIdentity.current(store, lease.getString("space"), lease.getString("generation")))
      throw new IllegalStateException("La cuenta o la copia restaurada cambió");
    return pending;
  }
}

package com.memora.app;

import android.database.sqlite.SQLiteDatabase;
import org.json.*;

/** Decisions become a durable upload; neither local data nor the common base advances early. */
final class SyncUploadReview {
  static void apply(SuiteStore store, JSONObject ticket, JSONArray choices) throws Exception {
    SQLiteDatabase db = store.helper.getWritableDatabase();
    JSONObject state, lease, pending;
    db.beginTransaction();
    try {
      state = store.metadata(SyncIdentity.KEY);
      JSONObject saved = state.getJSONObject("uploadReview");
      if (state.has("pending")
          || !"ready".equals(state.optString("status"))
          || !saved.getString("token").equals(ticket.getString("token")))
        throw new IllegalStateException("La revisión ya no está vigente");
      lease = SyncIdentity.capture(store, saved.getJSONObject("lease").getString("space"));
      if (!EditorDrafts.equal(lease, saved.getJSONObject("lease"))
          || !EditorDrafts.equal(lease, ticket.getJSONObject("lease")))
        throw new IllegalStateException(
            "Los datos cambiaron; vuelve a sincronizar para revisarlos");
      JSONObject resolved =
          new SyncReview(
                  saved.getJSONObject("base"),
                  lease.getJSONObject("document"),
                  saved.getJSONObject("remote"))
              .resolve(choices)
              .document();
      JSONObject envelope =
          new JSONObject()
              .put("version", 1)
              .put("operation", saved.getString("token"))
              .put("parents", saved.getJSONArray("parents"))
              .put("document", resolved);
      DriveSnapshots.validate(envelope);
      pending =
          new JSONObject()
              .put("token", saved.getString("token"))
              .put("revision", "append")
              .put("lease", lease)
              .put("document", resolved)
              .put("status", "prepared")
              .put(
                  "publication",
                  new JSONObject()
                      .put("fileId", saved.getString("fileId"))
                      .put("envelope", envelope));
      state = store.metadata(SyncIdentity.KEY);
      db.setTransactionSuccessful();
    } finally {
      db.endTransaction();
    }
    // Shared rollback validation and compare-before-commit also catch edits during preparation.
    SyncCoordinator.persistPrepared(store, lease, state, pending);
  }
}

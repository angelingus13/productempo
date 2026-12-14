package com.memora.app;

import android.database.sqlite.SQLiteDatabase;
import java.util.UUID;
import org.json.JSONObject;

/**
 * Durable local journal. Only a verified account/conditional-write transport may acknowledge it.
 */
final class SyncCoordinator {
  private SyncCoordinator() {}

  static JSONObject prepare(SuiteStore store, String space, JSONObject remote, String revision)
      throws Exception {
    return prepare(store, space, remote, revision, null, null);
  }

  static JSONObject prepareDrive(
      SuiteStore store, String space, DriveBranches.Result history, String fileId)
      throws Exception {
    if (!history.ready())
      return new JSONObject().put("ready", false).put("conflicts", history.conflicts());
    DriveSnapshots.fileId(fileId);
    if (history.containsVersion(fileId))
      throw new IllegalArgumentException("El identificador reservado ya está en el historial");
    return prepare(store, space, history.document(), "append", history, fileId);
  }

  private static JSONObject prepare(
      SuiteStore store,
      String space,
      JSONObject remote,
      String revision,
      DriveBranches.Result history,
      String fileId)
      throws Exception {
    revision(revision, true);
    SQLiteDatabase db = store.helper.getWritableDatabase();
    JSONObject lease, expectedState, pending;
    db.beginTransaction();
    try {
      lease = SyncIdentity.capture(store, space);
      JSONObject state = store.metadata(SyncIdentity.KEY);
      if (state.has("pending"))
        throw new IllegalStateException(
            "Hay una operación pendiente; comprueba su resultado antes de continuar");
      JSONObject base = state.optJSONObject("base");
      if (history != null && base != null) {
        if (!state.has("baseFileId"))
          throw new IllegalStateException(
              "La base anterior no tiene identidad de Drive; requiere revisión");
        history.requireVersion(state.getString("baseFileId"), base);
      }
      if (base == null)
        base =
            new JSONObject().put("version", 1).put("space", space).put("records", new JSONObject());
      SyncMerge.Result merge = SyncMerge.merge(base, lease.getJSONObject("document"), remote);
      if (!merge.ready()) {
        JSONObject review =
            new JSONObject().put("ready", false).put("conflicts", merge.conflicts());
        if (history != null) {
          JSONObject ticket =
              new JSONObject()
                  .put("mode", "before_upload")
                  .put("token", UUID.randomUUID().toString())
                  .put("lease", lease)
                  .put("base", base)
                  .put("remote", remote)
                  .put("parents", history.heads())
                  .put("fileId", fileId)
                  .put("conflicts", merge.conflicts());
          org.json.JSONArray conflicts = ticket.getJSONArray("conflicts");
          for (int i = 0; i < conflicts.length(); i++) {
            JSONObject conflict = conflicts.getJSONObject(i);
            JSONObject row =
                lease
                    .getJSONObject("document")
                    .getJSONObject("records")
                    .optJSONObject(conflict.optString("id"));
            if (row != null && row.optJSONObject("fields") != null)
              conflict.put("label", row.getJSONObject("fields").optString("title", "Elemento"));
          }
          state.put("uploadReview", ticket);
          store.meta(SyncIdentity.KEY, state);
          review.put("reviewTicket", copy(ticket));
        }
        db.setTransactionSuccessful();
        return review;
      }
      pending =
          new JSONObject()
              .put("token", UUID.randomUUID().toString())
              .put("revision", revision)
              .put("lease", lease)
              .put("document", merge.document())
              .put("status", "prepared");
      if (history != null) {
        JSONObject envelope =
            new JSONObject()
                .put("version", 1)
                .put("operation", pending.getString("token"))
                .put("parents", history.heads())
                .put("document", pending.getJSONObject("document"));
        DriveSnapshots.validate(envelope);
        pending.put(
            "publication", new JSONObject().put("fileId", fileId).put("envelope", envelope));
      }
      expectedState = copy(state);
      db.setTransactionSuccessful();
    } finally {
      db.endTransaction();
    }
    return persistPrepared(store, lease, expectedState, pending);
  }

  static JSONObject persistPrepared(
      SuiteStore store, JSONObject lease, JSONObject expectedState, JSONObject pending)
      throws Exception {
    SQLiteDatabase db = store.helper.getWritableDatabase();
    String space = lease.getString("space");
    // Test the complete mapping and round trip with a real rollback. This must not nest inside
    // the transaction that persists the upload journal: a failed nested transaction poisons it.
    db.beginTransaction();
    try {
      SyncApply.apply(store, lease, pending.getJSONObject("document"));
    } finally {
      db.endTransaction(); // Deliberately never marked successful, including on successful apply.
    }
    db.beginTransaction();
    try {
      if (!EditorDrafts.equal(expectedState, store.metadata(SyncIdentity.KEY))
          || !EditorDrafts.equal(lease, SyncIdentity.capture(store, space)))
        throw new IllegalStateException(
            "Los datos cambiaron durante la preparación; vuelve a combinar");
      expectedState.remove("uploadReview");
      expectedState.put("pending", pending);
      store.meta(SyncIdentity.KEY, expectedState);
      db.setTransactionSuccessful();
      return copy(pending).put("ready", true);
    } finally {
      db.endTransaction();
    }
  }

  /**
   * Reads the same payload after process restart; callers must not prepare a replacement blindly.
   */
  static JSONObject pending(SuiteStore store) throws Exception {
    JSONObject state = readyState(store);
    return state.has("pending") ? copy(state.getJSONObject("pending")) : new JSONObject();
  }

  /**
   * Called only after a conditional remote write (or verified read-back of this exact operation). A
   * timeout is not acknowledgement. Edits made during upload are merged, never overwritten.
   */
  static JSONObject acknowledge(SuiteStore store, String token, String committedRevision)
      throws Exception {
    revision(committedRevision, false);
    SQLiteDatabase db = store.helper.getWritableDatabase();
    db.beginTransaction();
    try {
      JSONObject state = readyState(store);
      if (!state.has("pending")) {
        JSONObject receipt = state.optJSONObject("lastAck");
        if (receipt == null
            || !token.equals(receipt.optString("token"))
            || !committedRevision.equals(receipt.optString("revision")))
          throw new IllegalStateException(
              "La confirmación no corresponde a una operación pendiente");
        db.setTransactionSuccessful();
        return new JSONObject().put("ready", true).put("alreadyApplied", true);
      }
      JSONObject pending = state.getJSONObject("pending"), lease = pending.getJSONObject("lease");
      if (pending.has("publication")
          && !committedRevision.equals(pending.getJSONObject("publication").getString("fileId")))
        throw new IllegalStateException("La confirmación corresponde a otro archivo de Drive");
      if (!token.equals(pending.getString("token"))
          || !SyncIdentity.current(store, lease.getString("space"), lease.getString("generation")))
        throw new IllegalStateException("La operación pertenece a otra generación");
      if (pending.has("committedRevision")
          && !committedRevision.equals(pending.getString("committedRevision")))
        throw new IllegalStateException("La revisión confirmada cambió");
      JSONObject fresh = SyncIdentity.capture(store, lease.getString("space"));
      SyncMerge.Result merge =
          SyncMerge.merge(
              lease.getJSONObject("document"),
              fresh.getJSONObject("document"),
              pending.getJSONObject("document"));
      if (!merge.ready()) {
        // Keep the published payload and its old base until explicit conflict resolution.
        state = store.metadata(SyncIdentity.KEY);
        pending.put("status", "published_conflict").put("committedRevision", committedRevision);
        state.put("pending", pending);
        store.meta(SyncIdentity.KEY, state);
        db.setTransactionSuccessful();
        return new JSONObject().put("ready", false).put("conflicts", merge.conflicts());
      }
      SyncApply.apply(store, fresh, merge.document());
      state = store.metadata(SyncIdentity.KEY);
      // Base is what the remote actually accepted, not later local edits awaiting another upload.
      state
          .put("base", pending.getJSONObject("document"))
          .put("baseRevision", committedRevision)
          .put("lastAck", new JSONObject().put("token", token).put("revision", committedRevision));
      state.remove("pending");
      if (pending.has("publication"))
        state.put("baseFileId", pending.getJSONObject("publication").getString("fileId"));
      store.meta(SyncIdentity.KEY, state);
      db.setTransactionSuccessful();
      return new JSONObject().put("ready", true).put("alreadyApplied", false);
    } finally {
      db.endTransaction();
    }
  }

  /** Only after transport proves the write did NOT commit (e.g. conditional-write rejection). */
  static void discardRejected(SuiteStore store, String token) throws Exception {
    SQLiteDatabase db = store.helper.getWritableDatabase();
    db.beginTransaction();
    try {
      JSONObject state = readyState(store), pending = state.getJSONObject("pending");
      if (pending.has("publication"))
        throw new IllegalStateException(
            "Una publicación de Drive debe verificarse, no descartarse por un fallo de red");
      if (!token.equals(pending.getString("token"))
          || !"prepared".equals(pending.getString("status")))
        throw new IllegalStateException("No se puede descartar una operación ya publicada");
      state.remove("pending");
      store.meta(SyncIdentity.KEY, state);
      db.setTransactionSuccessful();
    } finally {
      db.endTransaction();
    }
  }

  private static JSONObject readyState(SuiteStore store) throws Exception {
    JSONObject state = store.metadata(SyncIdentity.KEY);
    if (!"ready".equals(state.optString("status")))
      throw new IllegalStateException(
          "La sincronización requiere revisar la cuenta o la copia restaurada");
    return state;
  }

  private static void revision(String value, boolean allowEmpty) {
    if (value == null || value.length() > 256 || (!allowEmpty && value.isEmpty()))
      throw new IllegalArgumentException("Revisión remota inválida");
  }

  private static JSONObject copy(JSONObject value) throws Exception {
    return new JSONObject(value.toString());
  }
}

package com.memora.app;

import org.json.JSONObject;

/** Resumes a persisted immutable publication. Account/Plus checks belong to the calling session. */
final class SyncPublication {
  private SyncPublication() {}

  static JSONObject resume(android.content.Context context, SuiteStore store, DriveSnapshots drive)
      throws Exception {
    JSONObject result = resume(store, drive);
    if (result.optBoolean("ready")) result.put("remindersPending", !SyncAlarms.recoverNow(context));
    return result;
  }

  static JSONObject resume(SuiteStore store, DriveSnapshots drive) throws Exception {
    return resume(store, drive, null);
  }

  static JSONObject resume(
      android.content.Context context,
      SuiteStore store,
      DriveSnapshots drive,
      DriveAccount.Session session)
      throws Exception {
    JSONObject result = resume(store, drive, session);
    if (result.optBoolean("ready")) result.put("remindersPending", !SyncAlarms.recoverNow(context));
    return result;
  }

  private static JSONObject resume(
      SuiteStore store, DriveSnapshots drive, DriveAccount.Session session) throws Exception {
    JSONObject pending = SyncCoordinator.pending(store);
    if (!pending.has("publication"))
      throw new IllegalStateException("No hay una publicación preparada");
    JSONObject lease = pending.getJSONObject("lease"),
        publication = pending.getJSONObject("publication");
    if (!SyncIdentity.current(store, lease.getString("space"), lease.getString("generation")))
      throw new IllegalStateException("La cuenta o la copia local cambió");
    String fileId = publication.getString("fileId");
    JSONObject envelope = publication.getJSONObject("envelope");
    if (!pending.getString("token").equals(envelope.getString("operation"))
        || !EditorDrafts.equal(
            pending.getJSONObject("document"), envelope.getJSONObject("document")))
      throw new IllegalStateException("La publicación pendiente no coincide con su registro local");
    drive.publish(fileId, envelope);
    // publish verifies read-back. A lost response or failed check leaves exactly the same pending
    // row.
    return session == null
        ? SyncCoordinator.acknowledge(store, pending.getString("token"), fileId)
        : session.confirm(store, pending.getString("token"), fileId);
  }
}

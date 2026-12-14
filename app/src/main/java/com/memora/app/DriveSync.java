package com.memora.app;

import android.content.Context;
import org.json.JSONObject;

/** One user-requested sync on a worker thread. Never starts consent or retries invisibly. */
final class DriveSync {
  static JSONObject run(Context context, SuiteStore store, DriveAccount.Session session)
      throws Exception {
    session.requireCurrent(store);
    DriveSnapshots drive = new DriveSnapshots(session.http());
    JSONObject pending = SyncCoordinator.pending(store);
    if (pending.length() > 0) {
      if (!pending.has("publication"))
        throw new IllegalStateException("Hay una operación anterior que necesita revisión");
      return SyncPublication.resume(context, store, drive, session);
    }
    DriveBranches.Result history = DriveHistory.load(session.space, drive);
    session.requireCurrent(store);
    if (!history.ready())
      return new JSONObject().put("ready", false).put("conflicts", history.conflicts());
    JSONObject state = store.metadata(SyncIdentity.KEY);
    if (state.has("baseFileId")) {
      history.requireVersion(state.getString("baseFileId"), state.getJSONObject("base"));
      JSONObject local = SyncIdentity.capture(store, session.space).getJSONObject("document");
      if (history.heads().length() == 1
          && EditorDrafts.equal(local, history.document())
          && EditorDrafts.equal(local, state.getJSONObject("base")))
        return new JSONObject()
            .put("ready", true)
            .put("unchanged", true)
            .put("remindersPending", !SyncAlarms.recoverNow(context));
    }
    String fileId = drive.reserveId();
    session.requireCurrent(store);
    JSONObject prepared = SyncCoordinator.prepareDrive(store, session.space, history, fileId);
    if (!prepared.getBoolean("ready")) return prepared;
    session.requireCurrent(store);
    return SyncPublication.resume(context, store, drive, session);
  }
}

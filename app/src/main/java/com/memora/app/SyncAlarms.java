package com.memora.app;

import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import org.json.*;

/** Retryable device side effects after the data transaction has committed. */
final class SyncAlarms {
  interface Scheduler {
    void cancelItem(String id) throws Exception;

    void cancelTopic(long id) throws Exception;

    void item(JSONObject item, long when) throws Exception;

    void topic(Topic topic) throws Exception;
  }

  private static final AtomicBoolean queued = new AtomicBoolean();
  private static final ExecutorService worker =
      Executors.newSingleThreadExecutor(
          r -> {
            Thread thread = new Thread(r, "productempo-sync-alarms");
            thread.setDaemon(true);
            return thread;
          });

  static void request(Context context) {
    Context app = context.getApplicationContext();
    if (!queued.compareAndSet(false, true)) return;
    worker.execute(
        () -> {
          try {
            recoverNow(app);
          } finally {
            queued.set(false);
          }
        });
  }

  static boolean recoverNow(Context context) {
    SuiteStore store = new SuiteStore(context);
    try {
      reconcile(
          store,
          new Scheduler() {
            public void cancelItem(String id) {
              SuiteAlarm.schedule(context, id, "", 0);
            }

            public void cancelTopic(long id) {
              NotificationScheduler.cancel(context, id);
            }

            public void item(JSONObject item, long when) throws Exception {
              SuiteAlarm.schedule(
                  context, item.getString("id"), item.optString("title", "Recordatorio"), when);
            }

            public void topic(Topic topic) {
              NotificationScheduler.schedule(context, topic);
            }
          },
          System.currentTimeMillis());
      return true;
    } catch (Exception failure) {
      android.util.Log.w(
          "Productempo", "Los recordatorios sincronizados siguen pendientes de reintento");
      return false;
    } finally {
      store.helper.close();
    }
  }

  static void reconcile(SuiteStore store, Scheduler scheduler, long now) throws Exception {
    SQLiteDatabase db = store.helper.getWritableDatabase();
    db.beginTransaction();
    try {
      JSONObject state = store.metadata(SyncIdentity.KEY);
      if (!state.optBoolean("alarmsPending")) {
        db.setTransactionSuccessful();
        return;
      }
      JSONObject identities = state.getJSONObject("identities");
      Set<String> itemIds = new TreeSet<>();
      Set<Long> topicIds = new TreeSet<>();
      Iterator<String> keys = identities.keys();
      while (keys.hasNext()) {
        String key = keys.next();
        JSONObject identity = identities.getJSONObject(key);
        if (identity.optBoolean("retired")) continue;
        JSONArray pair = new JSONArray(key);
        String type = pair.getString(0), id = pair.getString(1);
        if (!type.equals(identity.getString("type")))
          throw new IllegalStateException("Identidad de recordatorio inválida");
        if (type.equals("topic")) topicIds.add(Long.parseLong(id));
        else if (Arrays.asList("task", "habit", "event").contains(type)) itemIds.add(id);
      }
      // The identity ledger retains removed IDs across multiple syncs, unlike the latest backup.
      for (String id : itemIds) scheduler.cancelItem(id);
      for (long id : topicIds) scheduler.cancelTopic(id);
      JSONArray reminders = store.reminders();
      for (int i = 0; i < reminders.length(); i++) {
        JSONObject item = reminders.getJSONObject(i);
        long when = SuiteRecurrence.nextAlarm(item, now);
        if (item.optLong("alarm") != when) {
          item.put("alarm", when);
          store.save(item);
        }
        scheduler.item(item, when);
      }
      for (Topic topic : store.helper.getAllActive()) scheduler.topic(topic);
      state.put("alarmsPending", false);
      store.meta(SyncIdentity.KEY, state);
      db.setTransactionSuccessful();
    } finally {
      db.endTransaction();
    }
    // If any call fails, SQLite keeps the flag. OS operations already performed are idempotent.
  }
}

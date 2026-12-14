package com.memora.app;

import static org.junit.Assert.*;

import android.content.Context;
import java.util.*;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class SyncAlarmsTest {
  Context context;
  SuiteStore store;
  long now = SuiteRecurrence.at("2026-09-27", "12:00");

  class Scheduler implements SyncAlarms.Scheduler {
    Set<String> cancelled = new HashSet<>(), scheduled = new HashSet<>();
    Set<Long> cancelledTopics = new HashSet<>(), topics = new HashSet<>();
    boolean fail;

    public void cancelItem(String id) {
      cancelled.add(id);
    }

    public void cancelTopic(long id) {
      cancelledTopics.add(id);
    }

    public void item(JSONObject item, long when) throws Exception {
      if (fail) throw new IllegalStateException("Android unavailable");
      if (when > 0) scheduled.add(item.getString("id"));
    }

    public void topic(Topic topic) {
      topics.add(topic.id);
    }
  }

  @Before
  public void setup() {
    context = RuntimeEnvironment.getApplication();
    context.deleteDatabase("memora.db");
    store = new SuiteStore(context);
  }

  @After
  public void close() {
    store.helper.close();
  }

  JSONObject task(String id) throws Exception {
    return new JSONObject()
        .put("id", id)
        .put("kind", "task")
        .put("title", "Tarea")
        .put("date", "2026-09-28")
        .put("time", "10:00");
  }

  void pending() throws Exception {
    SyncIdentity.capture(store, "space-a");
    JSONObject state = store.metadata(SyncIdentity.KEY);
    state.put("alarmsPending", true);
    store.meta(SyncIdentity.KEY, state);
  }

  @Test
  public void clearsOldIdsAcrossMultipleBatchesAndOnlySchedulesCurrentRecords() throws Exception {
    store.save(task("old"));
    pending();
    store.helper.getWritableDatabase().delete("suite_items", "id=?", new String[] {"old"});
    store.save(task("current"));
    pending();
    Scheduler scheduler = new Scheduler();
    SyncAlarms.reconcile(store, scheduler, now);
    assertEquals(new HashSet<>(Arrays.asList("old", "current")), scheduler.cancelled);
    assertEquals(Collections.singleton("current"), scheduler.scheduled);
    assertFalse(store.metadata(SyncIdentity.KEY).getBoolean("alarmsPending"));
    assertEquals(SuiteRecurrence.at("2026-09-28", "10:00"), store.item("current").getLong("alarm"));
  }

  @Test
  public void failureRetainsFlagAndRetryIsSafe() throws Exception {
    store.save(task("current"));
    pending();
    Scheduler failing = new Scheduler();
    failing.fail = true;
    try {
      SyncAlarms.reconcile(store, failing, now);
      fail();
    } catch (IllegalStateException expected) {
    }
    assertTrue(store.metadata(SyncIdentity.KEY).getBoolean("alarmsPending"));
    assertEquals(0, store.item("current").optLong("alarm"));
    Scheduler retry = new Scheduler();
    SyncAlarms.reconcile(store, retry, now);
    assertFalse(store.metadata(SyncIdentity.KEY).getBoolean("alarmsPending"));
    assertTrue(retry.scheduled.contains("current"));
    Scheduler again = new Scheduler();
    SyncAlarms.reconcile(store, again, now);
    assertTrue(again.cancelled.isEmpty());
    assertTrue(again.scheduled.isEmpty());
  }

  @Test
  public void completedTasksAndPausedDeviceTimerArePreserved() throws Exception {
    store.save(task("done").put("done", true));
    JSONObject timer =
        new JSONObject().put("phase", "work").put("duration", 25).put("running", false);
    store.meta("timer", timer);
    pending();
    Scheduler scheduler = new Scheduler();
    SyncAlarms.reconcile(store, scheduler, now);
    assertTrue(scheduler.scheduled.isEmpty());
    assertTrue(EditorDrafts.equal(timer, store.metadata("timer")));
  }

  @Test
  public void cancelsDeletedTopicsAndSchedulesOnlyActiveTopics() throws Exception {
    Topic topic = new Topic();
    topic.title = "Tema";
    topic.category = "Estudio";
    topic.nextDue = "2026-09-28";
    topic.active = true;
    topic.reminderHour = 18;
    store.helper.insertTopic(topic);
    pending();
    store.helper.deleteTopic(1);
    topic.id = 0;
    topic.title = "Actual";
    store.helper.insertTopic(topic);
    pending();
    Scheduler scheduler = new Scheduler();
    SyncAlarms.reconcile(store, scheduler, now);
    assertEquals(new HashSet<>(Arrays.asList(1L, 2L)), scheduler.cancelledTopics);
    assertEquals(Collections.singleton(2L), scheduler.topics);
  }

  @Test
  public void nativeTimerAndItemNamedTimerHaveIndependentPendingIntents() throws Exception {
    android.app.PendingIntent timer = SuiteAlarm.timerPending(context),
        item = SuiteAlarm.pending(context, "timer", "Una tarea");
    assertNotEquals(timer, item);
    assertTrue(Shadows.shadowOf(item).getSavedIntent().getBooleanExtra("item_alarm", false));
    assertFalse(Shadows.shadowOf(timer).getSavedIntent().getBooleanExtra("item_alarm", false));
    SuiteAlarm.schedule(context, "timer", "Una tarea", now + 86400000);
    SuiteAlarm.schedule(context, "timer", "", 0);
    assertFalse(Shadows.shadowOf(timer).isCanceled());
  }

  @Test
  public void noPendingSyncDoesNotCreateRegistryOrTouchScheduler() throws Exception {
    Scheduler scheduler = new Scheduler();
    SyncAlarms.reconcile(store, scheduler, now);
    assertEquals(0, store.metadata(SyncIdentity.KEY).length());
    assertTrue(scheduler.cancelled.isEmpty());
  }
}

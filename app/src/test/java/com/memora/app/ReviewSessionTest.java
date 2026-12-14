package com.memora.app;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class ReviewSessionTest {
    private ActivityController<SuiteActivity> controller;
    private SuiteActivity.Bridge bridge;
    private Context context;
    private DatabaseHelper db;
    private long id;

    @Before public void setup() {
        context = RuntimeEnvironment.getApplication();
        context.deleteDatabase("memora.db");
        controller = Robolectric.buildActivity(SuiteActivity.class).create();
        bridge = controller.get().new Bridge();
        db = controller.get().store.helper;
        id = addTopic("Formación de los relieves");
    }

    @After public void close() {
        controller.destroy();
    }

    private long addTopic(String title) {
        Topic topic = new Topic();
        topic.title = title;
        topic.notes = "Recuerda tres ejemplos";
        topic.intervals = "1,6,14";
        topic.step = 1;
        topic.completedCount = 3;
        topic.nextDue = DateUtil.today();
        topic.reminderHour = 18;
        topic.reminderMinute = 15;
        topic.active = true;
        return db.insertTopic(topic);
    }

    private JSONObject call(String action, JSONObject payload) throws Exception {
        return new JSONObject(bridge.call(action, payload.toString()));
    }

    private JSONObject review(String grade) throws Exception {
        JSONObject result = call("review", new JSONObject().put("id", id).put("grade", grade));
        assertTrue(result.toString(), result.optBoolean("ok"));
        assertEquals(id, result.getLong("id"));
        assertFalse(result.getString("undoToken").isEmpty());
        assertFalse(result.has("reminderWarning"));
        return result;
    }

    private PendingIntent alarm() {
        return PendingIntent.getBroadcast(context, (int) id, new Intent(context, NotificationReceiver.class),
                PendingIntent.FLAG_NO_CREATE | PendingIntent.FLAG_IMMUTABLE);
    }

    @Test public void allGradesPersistAndUndoRestoresTheWholeTopic() throws Exception {
        String[] grades = {"again", "hard", "good", "easy"};
        int[] steps = {0, 1, 2, 2};
        int[] days = {1, 3, 6, 9};
        JSONObject before = TopicEdits.snapshot(db.getTopic(id));
        try (DatabaseHelper reader = new DatabaseHelper(context)) {
            for (int i = 0; i < grades.length; i++) {
                JSONObject result = review(grades[i]);
                Topic saved = reader.getTopic(id);
                assertEquals(steps[i], saved.step);
                assertEquals(4, saved.completedCount);
                assertTrue(result.getBoolean("active"));
                assertEquals(DateUtil.addDays(DateUtil.today(), days[i]), result.getString("nextDue"));
                assertEquals(saved.nextDue, result.getString("nextDue"));
                assertEquals(1, reader.countHistory());
                assertFalse(reader.exportJson().contains(result.getString("undoToken")));
                JSONObject restored = call("undoReview", result);
                assertTrue(restored.toString(), restored.optBoolean("ok"));
                assertEquals(before.getString("nextDue"), restored.getString("nextDue"));
                assertTrue(EditorDrafts.equal(before, TopicEdits.snapshot(reader.getTopic(id))));
                assertEquals(0, reader.countHistory());
            }
        }
    }

    @Test public void tokenOnlyWorksOnceForTheLastGradeInThisWebView() throws Exception {
        JSONObject first = review("hard");
        JSONObject last = review("hard");
        long otherId = addTopic("Otro tema");
        assertTrue(call("undoReview", first).has("error"));
        assertTrue(call("undoReview", new JSONObject().put("id", id)).has("error"));
        assertTrue(call("undoReview", new JSONObject(last.toString()).put("id", otherId)).has("error"));
        SuiteActivity.Bridge other = controller.get().new Bridge();
        assertTrue(new JSONObject(other.call("undoReview", last.toString())).has("error"));
        assertEquals(2, db.countHistory());
        assertTrue(call("undoReview", last).getBoolean("ok"));
        assertTrue(call("undoReview", last).has("error"));
        assertTrue(call("undoReview", first).has("error"));
        assertEquals(1, db.countHistory());
        assertEquals(4, db.getTopic(id).completedCount);
        assertEquals(3, db.getTopic(otherId).completedCount);
    }

    @Test public void laterReviewInAnotherScreenInvalidatesReceiptEvenAfterGlobalUndo() throws Exception {
        JSONObject receipt = review("easy");
        try (DatabaseHelper other = new DatabaseHelper(context)) {
            long otherId = addTopic("Segundo tema");
            other.complete(otherId);
            assertTrue(call("undoReview", receipt).has("error"));
            assertEquals(otherId, other.undoLastCompletion().id);
            assertTrue(call("undoReview", receipt).has("error"));
            assertEquals(1, db.countHistory());
            assertEquals(4, db.getTopic(id).completedCount);
        }
    }

    @Test public void undoRefusesEditedTopicsChangedHistoryAndReimportedRows() throws Exception {
        JSONObject receipt = review("again");
        Topic topic = db.getTopic(id);
        topic.nextDue = DateUtil.addDays(DateUtil.today(), 30);
        db.updateTopic(topic);
        assertTrue(call("undoReview", receipt).has("error"));
        assertEquals(topic.nextDue, db.getTopic(id).nextDue);

        receipt = review("good");
        db.getWritableDatabase().execSQL("UPDATE history SET previous_step=99");
        assertTrue(call("undoReview", receipt).has("error"));

        receipt = review("hard");
        db.importJson(db.exportJson());
        assertTrue(call("undoReview", receipt).has("error"));
        assertEquals(3, db.countHistory());
        db.deleteTopic(id);
        assertTrue(call("undoReview", receipt).has("error"));
        assertNull(db.getTopic(id));
    }

    @Test public void failedWritesRollBackBothHistoryAndProgress() throws Exception {
        String original = db.exportJson();
        assertTrue(call("review", new JSONObject().put("id", id).put("grade", "unknown")).has("error"));
        db.getWritableDatabase().execSQL("CREATE TRIGGER stop_review BEFORE UPDATE ON topics "
                + "BEGIN SELECT RAISE(ABORT, 'test'); END");
        assertTrue(call("review", new JSONObject().put("id", id).put("grade", "again")).has("error"));
        assertEquals(original, db.exportJson());
        db.getWritableDatabase().execSQL("DROP TRIGGER stop_review");
        JSONObject receipt = review("good");
        String saved = db.exportJson();
        db.getWritableDatabase().execSQL("CREATE TRIGGER stop_undo BEFORE DELETE ON history "
                + "BEGIN SELECT RAISE(ABORT, 'test'); END");
        assertTrue(call("undoReview", receipt).has("error"));
        assertEquals(saved, db.exportJson());
        db.getWritableDatabase().execSQL("DROP TRIGGER stop_undo");
        assertTrue(call("undoReview", receipt).getBoolean("ok"));
        assertEquals(original, db.exportJson());
    }

    @Test public void completionAndUndoReplaceAlarmsIncludingInactiveTopics() throws Exception {
        Topic topic = db.getTopic(id);
        topic.step = 3;
        db.updateTopic(topic);
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        new NotificationReceiver().onReceive(context, new Intent().putExtra("topic_id", id));
        assertNotNull(alarm());
        assertEquals(1, shadowOf(manager).getAllNotifications().size());

        JSONObject finished = review("good");
        assertFalse(finished.getBoolean("active"));
        assertNull(alarm());
        assertTrue(shadowOf(manager).getAllNotifications().isEmpty());
        assertTrue(call("undoReview", finished).getBoolean("active"));
        Intent restored = shadowOf(alarm()).getSavedIntent();
        assertEquals(topic.nextDue, restored.getStringExtra("expected_due"));
        assertEquals(topic.reminderHour, restored.getIntExtra("expected_hour", -1));
        assertEquals(topic.reminderMinute, restored.getIntExtra("expected_minute", -1));

        review("good");
        JSONObject reopened = review("again");
        assertNotNull(alarm());
        assertFalse(call("undoReview", reopened).getBoolean("active"));
        assertNull(alarm());
    }

    @Test public void easyFinishesThePlanAndSyncReflectsItsUndoWithoutExportingTheToken() throws Exception {
        Topic topic = db.getTopic(id);
        topic.step = 3;
        db.updateTopic(topic);
        JSONObject finished = review("easy");
        assertFalse(finished.getBoolean("active"));
        assertNull(alarm());
        SuiteStore store = controller.get().store;
        JSONObject records = SyncIdentity.capture(store, "tests")
                .getJSONObject("document").getJSONObject("records");
        assertFalse(records.toString().contains(finished.getString("undoToken")));
        String topicKey = null, reviewKey = null;
        for (java.util.Iterator<String> it = records.keys(); it.hasNext();) {
            String key = it.next();
            String type = records.getJSONObject(key).getString("type");
            if ("topic".equals(type)) topicKey = key;
            if ("review".equals(type)) reviewKey = key;
        }
        assertNotNull(topicKey);
        assertNotNull(reviewKey);
        assertFalse(records.getJSONObject(topicKey).getJSONObject("fields").getBoolean("active"));
        assertEquals(topicKey, records.getJSONObject(reviewKey).getJSONObject("fields").getString("topic"));

        assertTrue(call("undoReview", finished).getBoolean("active"));
        JSONObject after = SyncIdentity.capture(store, "tests")
                .getJSONObject("document").getJSONObject("records");
        assertTrue(after.getJSONObject(reviewKey).getBoolean("deleted"));
        JSONObject restored = after.getJSONObject(topicKey).getJSONObject("fields");
        assertTrue(restored.getBoolean("active"));
        assertEquals(topic.step, restored.getInt("step"));
        assertEquals(topic.completedCount, restored.getInt("completedCount"));
        assertEquals(topic.nextDue, restored.getString("nextDue"));
    }
}

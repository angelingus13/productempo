package com.memora.app;

import android.content.Context;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import java.util.TimeZone;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class HardeningRegressionTest {
    Context context;
    @Before public void setup() { context = RuntimeEnvironment.getApplication(); context.deleteDatabase("memora.db"); }

    @Test public void futureHabitGetsReminderBeyondTwoWeekHorizon() throws Exception {
        JSONObject h = new JSONObject().put("kind", "habit").put("start", "2027-01-01")
            .put("time", "09:00").put("days", "0,1,2,3,4,5,6");
        assertEquals(SuiteRecurrence.at("2027-01-01", "09:00"),
            SuiteRecurrence.nextAlarm(h, SuiteRecurrence.at("2026-09-20", "08:00")));
    }
    @Test public void dateTimeParserRejectsTrailingGarbage() throws Exception {
        try { SuiteRecurrence.at("2026-09-20", "09:00INVALID"); fail("Trailing data accepted"); }
        catch (IllegalArgumentException expected) { }
    }
    @Test public void nonexistentSpringTimeMovesForwardWithoutLosingAlarm() throws Exception {
        TimeZone old = TimeZone.getDefault();
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("Europe/Madrid"));
            assertEquals(SuiteRecurrence.at("2026-03-29", "03:30"), SuiteRecurrence.at("2026-03-29", "02:30"));
        } finally { TimeZone.setDefault(old); }
    }
    @Test public void invalidTimerBackupCannotReplaceUserData() throws Exception {
        SuiteStore s = new SuiteStore(context);
        try {
            s.save(new JSONObject().put("id", "keep").put("kind", "task").put("title", "Conservar"));
            JSONObject backup = s.snapshot();
            backup.getJSONObject("meta").put("settings", new JSONObject().put("work", 0));
            boolean rejected = false;
            try { s.restore(backup.toString()); } catch (Exception expected) { rejected = true; }
            assertTrue("Zero work duration accepted", rejected);
            assertEquals("keep", s.snapshot().getJSONArray("items").getJSONObject(0).getString("id"));
        } finally { s.helper.close(); }
    }
    @Test public void failedSqlWriteIsNeverReportedAsSuccess() throws Exception {
        SuiteStore s = new SuiteStore(context);
        try {
            s.helper.getWritableDatabase().execSQL("CREATE TRIGGER reject_item BEFORE INSERT ON suite_items BEGIN SELECT RAISE(ABORT, 'write rejected'); END");
            boolean rejected = false;
            try { s.save(new JSONObject().put("id", "x").put("kind", "task").put("title", "Test")); }
            catch (Exception expected) { rejected = true; }
            assertTrue("Failed SQL write was silently accepted", rejected);
        } finally { s.helper.close(); }
    }

    private JSONObject recurringTask() throws Exception {
        return new JSONObject().put("id","parent").put("kind","task").put("title","Repasar")
            .put("date","2026-01-31").put("time","09:00").put("repeat","monthly");
    }
    @Test public void recurringTaskCompletionIsAtomicWhenParentWriteFails() throws Exception {
        SuiteStore s=new SuiteStore(context);
        try {
            s.save(recurringTask());
            s.helper.getWritableDatabase().execSQL("CREATE TRIGGER reject_parent BEFORE INSERT ON suite_items WHEN NEW.id='parent' BEGIN SELECT RAISE(ABORT, 'simulated failure'); END");
            try { SuiteTasks.setCompleted(s,"parent",true,1000);fail("Write failure ignored"); }catch(android.database.sqlite.SQLiteException expected){}
            assertEquals(1,s.snapshot().getJSONArray("items").length());assertFalse(s.item("parent").optBoolean("done"));
        }finally{s.helper.close();}
    }
    @Test public void recurringTaskRetryAndReopenDoNotDuplicateNextOccurrence() throws Exception {
        SuiteStore s=new SuiteStore(context);
        try {
            s.save(recurringTask());SuiteTasks.setCompleted(s,"parent",true,1000);SuiteTasks.setCompleted(s,"parent",true,1001);
            String id=s.item("parent").getString("nextId");assertEquals("2026-02-28",s.item(id).getString("date"));
            SuiteTasks.setCompleted(s,"parent",false,1002);SuiteTasks.setCompleted(s,"parent",true,1003);
            assertEquals(2,s.snapshot().getJSONArray("items").length());
            SuiteTasks.setCompleted(s,id,true,1004);assertEquals("2026-03-31",s.item(s.item(id).getString("nextId")).getString("date"));
        }finally{s.helper.close();}
    }
    private JSONObject expiredTimer() throws Exception {
        return new JSONObject().put("running",true).put("phase","work").put("duration",2)
            .put("start",1000).put("end",121000).put("remaining",120000).put("count",0);
    }
    @Test public void timerLogRollsBackIfPhaseTransitionCannotBeSaved() throws Exception {
        SuiteStore s=new SuiteStore(context);
        try {
            s.meta("timer",expiredTimer());
            s.helper.getWritableDatabase().execSQL("CREATE TRIGGER reject_timer BEFORE INSERT ON suite_meta WHEN NEW.key='timer' BEGIN SELECT RAISE(ABORT, 'simulated failure'); END");
            try{SuiteTimer.update(s,"tick",121000);fail("Write failure ignored");}catch(android.database.sqlite.SQLiteException expected){}
            assertEquals(0,s.snapshot().getJSONArray("items").length());assertTrue(s.metadata("timer").getBoolean("running"));
        }finally{s.helper.close();}
    }
    @Test public void pauseAtDeadlineRecordsWorkExactlyOnce() throws Exception {
        SuiteStore s=new SuiteStore(context);
        try {
            s.meta("timer",expiredTimer());SuiteTimer.update(s,"pause",121001);SuiteTimer.update(s,"tick",121002);
            assertEquals(1,s.snapshot().getJSONArray("items").length());assertEquals("break",s.metadata("timer").getString("phase"));assertFalse(s.metadata("timer").getBoolean("running"));
        }finally{s.helper.close();}
    }
    @Test public void pauseResumePreservesRemainingTimeAndSessionIdentity() throws Exception {
        SuiteStore s=new SuiteStore(context);
        try {
            s.meta("timer",expiredTimer());SuiteTimer.update(s,"pause",31000);assertEquals(90000,s.metadata("timer").getLong("remaining"));
            SuiteTimer.update(s,"start",100000);assertEquals(190000,s.metadata("timer").getLong("end"));assertEquals(1000,s.metadata("timer").getLong("start"));
            SuiteTimer.update(s,"tick",190000);assertEquals(1,s.snapshot().getJSONArray("items").length());
        }finally{s.helper.close();}
    }
    @Test public void restoredRunningTimerIsPausedAndDoesNotInventCompletedWork() throws Exception {
        SuiteStore s=new SuiteStore(context);
        try {
            s.meta("timer",expiredTimer());String backup=s.snapshot().toString();s.restore(backup);
            assertFalse(s.metadata("timer").getBoolean("running"));SuiteTimer.update(s,"tick",System.currentTimeMillis());
            assertEquals(0,s.snapshot().getJSONArray("items").length());
        }finally{s.helper.close();}
    }
    @Test public void recurringEventReturnsToRequestedHourAfterDstGap() throws Exception {
        TimeZone old=TimeZone.getDefault();
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("Europe/Madrid"));
            JSONObject e=new JSONObject().put("kind","event").put("date","2026-03-28").put("start","02:30").put("repeat","daily").put("reminder",0);
            assertEquals(SuiteRecurrence.at("2026-03-30","02:30"),SuiteRecurrence.nextAlarm(e,SuiteRecurrence.at("2026-03-29","04:00")));
        }finally{TimeZone.setDefault(old);}
    }
    @Test public void staleDeletedReminderCannotShowNotification() {
        new SuiteAlarm().onReceive(context,new android.content.Intent().putExtra("id","deleted").putExtra("title","Obsolete"));
        android.app.NotificationManager manager=context.getSystemService(android.app.NotificationManager.class);
        assertEquals(0,org.robolectric.Shadows.shadowOf(manager).size());
    }
}

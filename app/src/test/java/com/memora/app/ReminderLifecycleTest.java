package com.memora.app;
import android.content.*;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import java.util.TimeZone;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class) @Config(sdk=28)
public class ReminderLifecycleTest {
    Context context;SuiteStore store;TimeZone original;String date;
    @Before public void setup() throws Exception {
        original=TimeZone.getDefault();TimeZone.setDefault(TimeZone.getTimeZone("Europe/Madrid"));
        context=RuntimeEnvironment.getApplication();context.deleteDatabase("memora.db");store=new SuiteStore(context);
        date=DateUtil.addDays(DateUtil.today(),3);
        store.save(new JSONObject().put("id","event").put("kind","event").put("title","Cita")
            .put("date",date).put("start","10:00").put("end","11:00").put("repeat","none").put("reminder",0).put("alarm",0));
    }
    @After public void close(){store.helper.close();TimeZone.setDefault(original);}
    @Test public void timezoneChangeRecalculatesWallClockReminder() throws Exception {
        long start=System.currentTimeMillis(), end=start+1500000;
        store.meta("timer",new JSONObject().put("phase","work").put("duration",25).put("remaining",1500000).put("count",0).put("running",true).put("start",start).put("end",end));
        SuiteAlarm.restore(context);long before=store.item("event").getLong("alarm");
        TimeZone.setDefault(TimeZone.getTimeZone("America/New_York"));
        new BootReceiver().onReceive(context,new Intent(Intent.ACTION_TIMEZONE_CHANGED));
        long after=store.item("event").getLong("alarm");
        assertNotEquals(before,after);assertEquals(SuiteRecurrence.at(date,"10:00"),after);
        assertEquals(date,store.item("event").getString("date"));
        assertEquals(end,store.metadata("timer").getLong("end"));
        assertTrue(store.metadata("timer").getBoolean("running"));
    }
    @Test public void applicationUpdateRestoresPendingReminder() throws Exception {
        new BootReceiver().onReceive(context,new Intent(Intent.ACTION_MY_PACKAGE_REPLACED));
        assertEquals(SuiteRecurrence.at(date,"10:00"),store.item("event").getLong("alarm"));
    }
    @Test public void unrelatedAndNullBroadcastsDoNotChangeReminders() throws Exception {
        new BootReceiver().onReceive(context,new Intent("unrelated"));new BootReceiver().onReceive(context,null);
        assertEquals(0,store.item("event").getLong("alarm"));
    }
}

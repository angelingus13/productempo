package com.memora.app;
import android.content.Context;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class) @Config(sdk=28)
public class TimerClockTest {
    SuiteStore store;
    @Before public void setup() throws Exception {
        Context c=RuntimeEnvironment.getApplication();c.deleteDatabase("memora.db");store=new SuiteStore(c);
        SuiteTimer.configure(store,new JSONObject().put("phase","work").put("duration",2).put("remaining",120000).put("count",0).put("running",false));
        TimerClock.update(store,"start",1000000,5000,7);
    }
    @After public void close(){store.helper.close();}
    @Test public void movingWallClockForwardDoesNotFinishEarly() throws Exception {
        TimerClock.update(store,"tick",4600000,15000,7);
        assertEquals(0,store.snapshot().getJSONArray("items").length());
        TimerClock.update(store,"pause",4600000,15000,7);
        assertEquals(110000,store.metadata("timer").getLong("remaining"));
        assertFalse(store.metadata("timer").has("elapsedEnd"));
    }
    @Test public void movingWallClockBackwardDoesNotExtendSession() throws Exception {
        TimerClock.update(store,"pause",500000,15000,7);
        assertEquals(110000,store.metadata("timer").getLong("remaining"));
    }
    @Test public void monotonicDeadlineCompletesExactlyOnceAfterClockChange() throws Exception {
        TimerClock.update(store,"tick",9000000,125000,7);TimerClock.update(store,"tick",9000001,125001,7);
        assertEquals(1,store.snapshot().getJSONArray("items").length());
        assertEquals("break",store.metadata("timer").getString("phase"));
    }
    @Test public void rebootDoesNotReuseOldElapsedClock() throws Exception {
        TimerClock.update(store,"tick",1010000,5000,8);
        assertEquals(1120000,store.metadata("timer").getLong("end"));
        assertEquals(115000,store.metadata("timer").getLong("elapsedEnd"));
        assertEquals(8,store.metadata("timer").getInt("clockBoot"));
    }
    @Test public void importedTimerIsPausedAndHasNoForeignClockAnchor() throws Exception {
        store.restore(store.snapshot().toString());JSONObject timer=store.metadata("timer");
        assertFalse(timer.getBoolean("running"));assertFalse(timer.has("elapsedEnd"));assertFalse(timer.has("clockBoot"));
    }
}

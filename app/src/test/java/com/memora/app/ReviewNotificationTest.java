package com.memora.app;

import android.app.*;
import android.content.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;
import java.util.TimeZone;

@RunWith(RobolectricTestRunner.class) @Config(sdk=28)
public class ReviewNotificationTest {
    Context context; DatabaseHelper db; Topic topic; NotificationManager manager;
    TimeZone original;
    @Before public void setup() {
        original=TimeZone.getDefault();TimeZone.setDefault(TimeZone.getTimeZone("Europe/Madrid"));
        context=RuntimeEnvironment.getApplication();context.deleteDatabase("memora.db");db=new DatabaseHelper(context);
        manager=context.getSystemService(NotificationManager.class);manager.cancelAll();
        topic=new Topic();topic.title="Título actual";topic.category="Ciencias";topic.intervals="1,3,7";topic.nextDue=DateUtil.today();topic.active=true;topic.createdAt=1;topic.reminderHour=18;
        topic.id=db.insertTopic(topic);
    }
    @After public void close(){db.close();TimeZone.setDefault(original);}
    void deliver(){new NotificationReceiver().onReceive(context,new Intent().putExtra("topic_id",topic.id).putExtra("title","Título antiguo"));}
    @Test public void deletedTopicNeverNotifies(){db.deleteTopic(topic.id);deliver();assertEquals(0,shadowOf(manager).getAllNotifications().size());}
    @Test public void inactiveAndRescheduledTopicsNeverNotify(){
        topic.active=false;db.updateTopic(topic);deliver();assertEquals(0,shadowOf(manager).getAllNotifications().size());
        topic.active=true;topic.nextDue=DateUtil.addDays(DateUtil.today(),1);db.updateTopic(topic);deliver();assertEquals(0,shadowOf(manager).getAllNotifications().size());
    }
    @Test public void changedReminderTimeRejectsOldDelivery(){
        new NotificationReceiver().onReceive(context,new Intent().putExtra("topic_id",topic.id)
            .putExtra("expected_due",topic.nextDue).putExtra("expected_hour",9).putExtra("expected_minute",0));
        assertEquals(0,shadowOf(manager).getAllNotifications().size());
    }
    @Test public void deliveryUsesCurrentTitleAndOpensSuite(){
        deliver();Notification notification=shadowOf(manager).getAllNotifications().get(0);
        assertEquals("Repaso pendiente: Título actual",notification.extras.getString(Notification.EXTRA_TITLE));
        assertEquals(SuiteActivity.class.getName(),shadowOf(notification.contentIntent).getSavedIntent().getComponent().getClassName());
    }
    @Test public void overdueReminderUsesNextPreferredHourWithoutChangingDueDate(){
        topic.nextDue="2026-01-01";
        long before=DateUtil.alarmMillis("2026-09-22",10,0);
        assertEquals(DateUtil.alarmMillis("2026-09-22",18,0),NotificationScheduler.nextTime(topic,topic.nextDue,before));
        long after=DateUtil.alarmMillis("2026-09-22",19,0);
        assertEquals(DateUtil.alarmMillis("2026-09-23",18,0),NotificationScheduler.nextTime(topic,topic.nextDue,after));
        assertEquals("2026-01-01",topic.nextDue);
    }
    @Test public void reminderKeepsWallClockHourAcrossDaylightSavingChange(){
        long now=DateUtil.alarmMillis("2026-10-24",19,0);
        long next=NotificationScheduler.nextTime(topic,"2026-10-24",now);
        assertEquals(DateUtil.alarmMillis("2026-10-25",18,0),next);
        assertEquals(24*60*60*1000L,next-now);
    }
    @Test public void pastDateConversionNeverMovesToCurrentTime(){
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        assertEquals(946684800000L,DateUtil.alarmMillis("2000-01-01",0,0));
    }
    @Test(expected=IllegalArgumentException.class) public void invalidAlarmHourIsRejected(){
        DateUtil.alarmMillis("2026-09-22",25,0);
    }

}

package com.memora.app;

import android.app.AlarmManager;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

public final class NotificationScheduler {
    public static final String CHANNEL_ID = "memora_revisiones";

    private NotificationScheduler() {}

    public static void ensureChannel(Context context) {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationManager nm = context.getSystemService(NotificationManager.class);
            NotificationChannel ch = new NotificationChannel(
                    CHANNEL_ID, "Recordatorios de repaso",
                    NotificationManager.IMPORTANCE_DEFAULT);
            ch.setDescription("Avisos de revisiones programadas");
            nm.createNotificationChannel(ch);
        }
    }

    public static void schedule(Context context, Topic t) {
        if (t == null || !t.active) return;
        scheduleAt(context, t, t.nextDue);
    }

    /** A committed review must not be submitted a second time if Android refuses the alarm. */
    static boolean replace(Context context, Topic topic) {
        try {
            cancel(context, topic.id);
            context.getSystemService(NotificationManager.class).cancel((int)(topic.id % Integer.MAX_VALUE));
            schedule(context, topic);
            return true;
        } catch (RuntimeException unavailable) {
            android.util.Log.w("Productempo", "No se pudo actualizar el aviso de repaso");
            return false;
        }
    }

    public static void scheduleAt(Context context, Topic t, String alarmDate) {
        if (t == null || !t.active) return;
        ensureChannel(context);

        Intent i = new Intent(context, NotificationReceiver.class);
        i.putExtra("topic_id", t.id);
        i.putExtra("expected_due", t.nextDue);
        i.putExtra("expected_hour", t.reminderHour);
        i.putExtra("expected_minute", t.reminderMinute);
        i.putExtra("title", t.title);
        i.putExtra("category", t.category == null ? "" : t.category);

        PendingIntent pi = PendingIntent.getBroadcast(
                context, (int)(t.id % Integer.MAX_VALUE), i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        AlarmManager am = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        long when = nextTime(t, alarmDate, System.currentTimeMillis());
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, when, pi);
    }

    static long nextTime(Topic t, String requestedDate, long now) {
        String today = DateUtil.fromMillis(now);
        String date = requestedDate.compareTo(today) < 0 ? today : requestedDate;
        long when = DateUtil.alarmMillis(date, t.reminderHour, t.reminderMinute);
        if (when <= now) when = DateUtil.alarmMillis(DateUtil.addDays(date, 1), t.reminderHour, t.reminderMinute);
        return when;
    }

    public static void cancel(Context context, long id) {
        Intent i = new Intent(context, NotificationReceiver.class);
        PendingIntent pi = PendingIntent.getBroadcast(
                context, (int)(id % Integer.MAX_VALUE), i,
                PendingIntent.FLAG_NO_CREATE | PendingIntent.FLAG_IMMUTABLE);
        if (pi != null) {
            AlarmManager am = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
            am.cancel(pi);
            pi.cancel();
        }
    }

    public static void rescheduleAll(Context context) {
        DatabaseHelper db = new DatabaseHelper(context);
        try { for (Topic t : db.getAllActive()) schedule(context, t); }
        finally { db.close(); }
    }
}

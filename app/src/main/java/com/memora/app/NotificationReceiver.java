package com.memora.app;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

public class NotificationReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        long topicId = intent.getLongExtra("topic_id", 0);
        DatabaseHelper db = new DatabaseHelper(context);
        try {
            Topic t = db.getTopic(topicId);
            // Alarm cancellation and delivery can race. Read the current topic first.
            if (t == null || !t.active || DateUtil.compare(t.nextDue, DateUtil.today()) > 0) return;
            if (intent.hasExtra("expected_due") &&
                (!t.nextDue.equals(intent.getStringExtra("expected_due")) || t.reminderHour != intent.getIntExtra("expected_hour", -1)
                || t.reminderMinute != intent.getIntExtra("expected_minute", -1))) {
                NotificationScheduler.schedule(context, t);
                return;
            }
            NotificationScheduler.ensureChannel(context);
            Intent open = new Intent(context, SuiteActivity.class);
            PendingIntent content = PendingIntent.getActivity(context, (int)(topicId % Integer.MAX_VALUE), open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(context, NotificationScheduler.CHANNEL_ID)
                : new Notification.Builder(context);
            b.setSmallIcon(com.memora.app.R.drawable.ic_launcher)
                .setContentTitle("Repaso pendiente: " + t.title)
                .setContentText(t.category == null || t.category.isEmpty() ? "Toca repasar hoy." : t.category + " · toca repasar hoy.")
                .setContentIntent(content).setAutoCancel(true);
            NotificationManager nm = (NotificationManager)context.getSystemService(Context.NOTIFICATION_SERVICE);
            try { nm.notify((int)(topicId % Integer.MAX_VALUE), b.build()); }
            catch (SecurityException denied) { android.util.Log.i("Productempo", "Permiso de notificaciones no disponible"); }
            NotificationScheduler.scheduleAt(context, t, DateUtil.addDays(DateUtil.today(), 1));
        } finally { db.close(); }
    }
}

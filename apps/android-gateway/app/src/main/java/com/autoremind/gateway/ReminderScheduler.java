package com.autoremind.gateway;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import java.time.ZonedDateTime;

public final class ReminderScheduler {
    private ReminderScheduler() { }
    public static boolean hasExactAlarmAccess(Context context) {
        AlarmManager alarms = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        return alarms != null && (Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms());
    }
    public static boolean schedule(Context context, ReminderPreferences prefs) {
        AlarmManager alarms = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (alarms == null) return false;
        if (!hasExactAlarmAccess(context)) return false;
        ZonedDateTime due = prefs.nextOccurrence();
        if (due == null) return false;
        long time = due.toInstant().toEpochMilli();
        Intent intent = new Intent(context, ReminderReceiver.class);
        PendingIntent operation = PendingIntent.getBroadcast(context, 711, intent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        try {
            alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time, operation);
            return true;
        } catch (SecurityException denied) {
            return false;
        }
    }
    public static void cancel(Context context) {
        Intent intent = new Intent(context, ReminderReceiver.class);
        PendingIntent operation = PendingIntent.getBroadcast(context, 711, intent, PendingIntent.FLAG_NO_CREATE | PendingIntent.FLAG_IMMUTABLE);
        AlarmManager alarms = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (operation != null && alarms != null) alarms.cancel(operation);
    }
}

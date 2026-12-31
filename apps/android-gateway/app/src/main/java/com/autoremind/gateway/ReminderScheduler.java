package com.autoremind.gateway;

import android.Manifest;
import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import java.time.Instant;
import java.time.ZonedDateTime;

/** Keeps one exact alarm per running reminder. */
public final class ReminderScheduler {
    static final String EXTRA_ID = "reminder";
    private static final int REQUEST_BASE = 1000, LEGACY_REQUEST = 711;
    private ReminderScheduler() { }

    public static boolean hasExactAlarmAccess(Context context) {
        AlarmManager alarms = context.getSystemService(AlarmManager.class);
        return alarms != null && (Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms());
    }

    public static boolean canSend(Context context) {
        return context.checkSelfPermission(Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED;
    }

    public static ZonedDateTime next(ReminderStore store, Reminder r) {
        return Scheduling.nextOpen(Instant.now(), r.hour, r.minute, Scheduling.INDIA, r.days,
                r.endDate, r.skipDate, store.reservedDate(r.phone), store.quietDays());
    }

    /**
     * Schedules, stops or cancels one reminder to match its saved state. When force is false, an
     * alarm that was due moments ago is left alone because it may still be on its way.
     */
    public static void sync(Context context, ReminderStore store, Reminder r, boolean force) {
        if (!r.enabled || !r.consent || store.paused()) { cancel(context, r.id); return; }
        if (r.sendLimitReached()) {
            r.enabled = false;
            store.save(r);
            cancel(context, r.id);
            store.addResult(r.title(), "Completed: send limit reached; automation stopped");
            return;
        }
        ZonedDateTime due = next(store, r);
        if (due == null) {
            r.enabled = false;
            store.save(r);
            cancel(context, r.id);
            store.addResult(r.title(), "Completed: the plan has no remaining send day; automation stopped");
            return;
        }
        if (!force && !Scheduling.safeToRearm(r.armedAt, System.currentTimeMillis())) return;
        // Re-arming after a reboot or force stop must not silently swallow today's send.
        if (Scheduling.missedToday(r.armedAt, System.currentTimeMillis(), store.reservedDate(r.phone))) noteMissed(context, store, r);
        long time = due.toInstant().toEpochMilli();
        try {
            if (!hasExactAlarmAccess(context)) throw new SecurityException("Exact alarms are not allowed");
            context.getSystemService(AlarmManager.class).setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time,
                    operation(context, r.id, PendingIntent.FLAG_UPDATE_CURRENT));
            r.armedAt = time;
            store.save(r);
        } catch (SecurityException denied) {
            store.addResult(r.title(), "Failed: could not schedule the next reminder");
            Notifications.failure(context, r, context.getString(R.string.schedule_failed));
        }
    }

    static void noteMissed(Context context, ReminderStore store, Reminder r) {
        java.time.LocalDate today = java.time.LocalDate.now(Scheduling.INDIA);
        if (today.equals(r.missedDate) || today.equals(store.reservedDate(r.phone))) return;
        r.missedDate = today;
        store.save(r);
        store.addResult(r.title(), "Missed: the phone could not send on time");
        Notifications.failure(context, r, context.getString(R.string.missed_notice));
    }

    public static void syncAll(Context context, boolean force) {
        ReminderStore store = new ReminderStore(context);
        cancelRequest(context, LEGACY_REQUEST);
        for (Reminder r : store.all()) sync(context, store, r, force);
        SubscriptionReceiver.schedule(context, store);
        ReminderWidget.refresh(context);
    }

    public static void cancel(Context context, int id) { cancelRequest(context, REQUEST_BASE + id); }

    private static void cancelRequest(Context context, int request) {
        PendingIntent operation = PendingIntent.getBroadcast(context, request, new Intent(context, ReminderReceiver.class),
                PendingIntent.FLAG_NO_CREATE | PendingIntent.FLAG_IMMUTABLE);
        AlarmManager alarms = context.getSystemService(AlarmManager.class);
        if (operation != null && alarms != null) alarms.cancel(operation);
    }

    private static PendingIntent operation(Context context, int id, int flag) {
        Intent intent = new Intent(context, ReminderReceiver.class).putExtra(EXTRA_ID, id);
        return PendingIntent.getBroadcast(context, REQUEST_BASE + id, intent, flag | PendingIntent.FLAG_IMMUTABLE);
    }
}

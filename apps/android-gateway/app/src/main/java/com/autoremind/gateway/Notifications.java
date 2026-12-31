package com.autoremind.gateway;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;

/** Local notifications. Recipient numbers are masked. */
final class Notifications {
    private static final String STATUS = "status", RENEWALS = "renewals";
    private static final int SENT_BASE = 2000, FAILED_BASE = 3000, RENEWAL_BASE = 4000, REPORT_BASE = 5000, SUMMARY = 6000;
    private Notifications() { }

    static boolean allowed(Context context) {
        return Build.VERSION.SDK_INT < 33
                || context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED;
    }

    static void sent(Context context, Reminder r) {
        Intent done = new Intent(context, ActionReceiver.class).putExtra(ReminderScheduler.EXTRA_ID, r.id);
        Notification.Action action = new Notification.Action.Builder(null, context.getString(R.string.mark_done),
                PendingIntent.getBroadcast(context, r.id, done, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE)).build();
        show(context, STATUS, SENT_BASE + r.id, context.getString(R.string.notify_sent_title),
                context.getString(r.bySms ? R.string.notify_sent_text : R.string.notify_email_text, r.title()), action);
    }

    static void failure(Context context, Reminder r, String reason) {
        show(context, STATUS, FAILED_BASE + r.id, context.getString(R.string.notify_failed_title),
                r.title() + " · " + reason, null);
    }

    static void noReport(Context context, Reminder r) {
        show(context, STATUS, REPORT_BASE + r.id, context.getString(R.string.no_report_title),
                context.getString(R.string.no_report_text, r.title()), null);
    }

    static void summary(Context context, String text) {
        show(context, STATUS, SUMMARY, context.getString(R.string.weekly_summary), text, null);
    }

    static void renewal(Context context, Subscription s, String text) {
        show(context, RENEWALS, RENEWAL_BASE + s.id, s.name, text, null);
    }

    static void dismissSent(Context context, int id) {
        context.getSystemService(NotificationManager.class).cancel(SENT_BASE + id);
    }

    private static void show(Context context, String channel, int id, String title, String text, Notification.Action action) {
        if (!allowed(context)) return;
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        manager.createNotificationChannel(new NotificationChannel(channel,
                context.getString(channel.equals(STATUS) ? R.string.channel_status : R.string.channel_renewals),
                NotificationManager.IMPORTANCE_DEFAULT));
        PendingIntent open = PendingIntent.getActivity(context, 0, new Intent(context, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder builder = new Notification.Builder(context, channel).setSmallIcon(R.drawable.ic_bolt)
                .setContentTitle(title).setContentText(text).setStyle(new Notification.BigTextStyle().bigText(text))
                .setContentIntent(open).setAutoCancel(true);
        if (action != null) builder.addAction(action);
        manager.notify(id, builder.build());
    }
}

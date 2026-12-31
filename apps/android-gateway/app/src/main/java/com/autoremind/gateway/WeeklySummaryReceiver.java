package com.autoremind.gateway;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import java.time.Instant;
import java.time.LocalDate;

/** Sunday evening: the week's sends and the renewals of the next seven days. */
public final class WeeklySummaryReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        ReminderStore store = new ReminderStore(context);
        if (!store.weeklySummary()) return;
        LocalDate today = LocalDate.now(Scheduling.INDIA);
        ActivityStats week = ActivityStats.of(ActivityLog.parse(store.history()), today.minusDays(6), 7);
        StringBuilder text = new StringBuilder(context.getString(R.string.summary_counts, week.sent, week.failed));
        for (Subscription s : store.subscriptions()) {
            long left = s.daysLeft(today);
            if (left >= 0 && left <= 7) text.append('\n').append(s.name).append(" · ").append(
                    left == 0 ? context.getString(R.string.renews_today) : context.getString(R.string.renews_in, left));
        }
        Notifications.summary(context, text.toString());
        schedule(context, store);
    }

    static void schedule(Context context, ReminderStore store) {
        AlarmManager alarms = context.getSystemService(AlarmManager.class);
        if (alarms == null) return;
        PendingIntent operation = PendingIntent.getBroadcast(context, 2, new Intent(context, WeeklySummaryReceiver.class),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        if (!store.weeklySummary()) { alarms.cancel(operation); return; }
        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,
                Scheduling.nextWeeklySummary(Instant.now()).toInstant().toEpochMilli(), operation);
    }
}

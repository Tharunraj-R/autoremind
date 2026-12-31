package com.autoremind.gateway;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import java.time.Instant;
import java.time.LocalDate;

/** Checks renewals once a day at 9:00 IST. */
public final class SubscriptionReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        ReminderStore store = new ReminderStore(context);
        LocalDate today = LocalDate.now(Scheduling.INDIA);
        for (Subscription s : store.subscriptions()) {
            if (!s.due(today)) continue;
            long left = s.daysLeft(today);
            String when = left == 0 ? context.getString(R.string.renews_today) : context.getString(R.string.renews_in, left);
            Notifications.renewal(context, s, s.amount.isEmpty() ? when : when + " · " + s.amount);
        }
        schedule(context, store);
    }

    static void schedule(Context context, ReminderStore store) {
        AlarmManager alarms = context.getSystemService(AlarmManager.class);
        PendingIntent operation = PendingIntent.getBroadcast(context, 1, new Intent(context, SubscriptionReceiver.class),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        if (alarms == null) return;
        if (store.subscriptions().isEmpty()) { alarms.cancel(operation); return; }
        // A renewal alert does not need to be exact.
        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,
                Scheduling.nextOccurrence(Instant.now(), 9, 0, Scheduling.INDIA).toInstant().toEpochMilli(), operation);
    }
}

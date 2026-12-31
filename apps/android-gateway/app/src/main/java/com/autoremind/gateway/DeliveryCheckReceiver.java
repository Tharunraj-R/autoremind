package com.autoremind.gateway;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import java.time.LocalDate;

/** An hour after the carrier accepts a reminder, says so if no delivery report has arrived. */
public final class DeliveryCheckReceiver extends BroadcastReceiver {
    private static final String EXTRA_DATE = "date";
    private static final int REQUEST_BASE = 5000;
    private static final long WAIT_MILLIS = 60 * 60_000L;

    static void schedule(Context context, int id) {
        AlarmManager alarms = context.getSystemService(AlarmManager.class);
        if (alarms == null) return;
        Intent check = new Intent(context, DeliveryCheckReceiver.class).putExtra(ReminderScheduler.EXTRA_ID, id)
                .putExtra(EXTRA_DATE, LocalDate.now(Scheduling.INDIA).toString());
        // An alert does not need an exact alarm. A reboot drops it.
        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, System.currentTimeMillis() + WAIT_MILLIS,
                PendingIntent.getBroadcast(context, REQUEST_BASE + id, check,
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
    }

    @Override public void onReceive(Context context, Intent intent) {
        ReminderStore store = new ReminderStore(context);
        int id = intent.getIntExtra(ReminderScheduler.EXTRA_ID, -1);
        Reminder r = store.get(id);
        String date = intent.getStringExtra(EXTRA_DATE);
        if (r == null || date == null || !store.deliveryCheck() || date.equals(store.deliveredDate(id))) return;
        store.addResult(r.title(), "No delivery report after one hour");
        Notifications.noReport(context, r);
    }
}

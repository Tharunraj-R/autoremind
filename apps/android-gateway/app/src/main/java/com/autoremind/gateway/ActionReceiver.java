package com.autoremind.gateway;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** "Mark as done": the subscription is cancelled, so this reminder stops. */
public final class ActionReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        markDone(context, intent.getIntExtra(ReminderScheduler.EXTRA_ID, -1));
    }

    static void markDone(Context context, int id) {
        ReminderStore store = new ReminderStore(context);
        Reminder r = store.get(id);
        if (r == null) return;
        r.enabled = false;
        r.done = true;
        store.save(r);
        ReminderScheduler.cancel(context, id);
        store.addResult(r.title(), "Marked as done; reminders stopped");
        Notifications.dismissSent(context, id);
        ReminderWidget.refresh(context);
    }
}

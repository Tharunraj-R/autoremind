package com.autoremind.gateway;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import java.time.LocalDate;

/** Runs when a reminder's alarm fires. */
public final class ReminderReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        ReminderStore store = new ReminderStore(context);
        Reminder r = store.get(intent.getIntExtra(ReminderScheduler.EXTRA_ID, -1));
        if (r == null || !r.enabled || store.paused()) return;
        if (!r.consent) {
            r.enabled = false;
            store.save(r);
            store.addResult(r.title(), "Skipped: recipient consent is not active; automation stopped");
            return;
        }
        // A very late alarm is not sent on its own; the user is asked in the app.
        if (Scheduling.tooLate(r.armedAt, System.currentTimeMillis())) ReminderScheduler.noteMissed(context, store, r);
        else {
            PendingResult pending = goAsync();
            Sender.attempt(context, store, r, LocalDate.now(Scheduling.INDIA), () -> { if (pending != null) pending.finish(); });
        }
        // Read again: a permission failure stops the reminder.
        Reminder latest = store.get(r.id);
        if (latest != null) ReminderScheduler.sync(context, store, latest, true);
        ReminderWidget.refresh(context);
    }
}

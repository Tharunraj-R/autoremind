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
        LocalDate today = LocalDate.now(Scheduling.INDIA);
        if (!Scheduling.isSendDay(today, r.days, r.endDate, r.skipDate)) {
            store.addResult(r.title(), "Skipped: today is not a send day in your plan");
        } else if (!SmsBudget.allows(store.smsLimit(), store.smsUsedThisMonth(), SmsBudget.parts(MessageTemplate.render(r.message, today, r.endDate)))) {
            store.addResult(r.title(), "Skipped: monthly SMS limit reached");
            Notifications.failure(context, r, context.getString(R.string.limit_reached));
        } else if (!store.reserveToday(r.phone)) {
            store.addResult(r.title(), "Skipped: already attempted for this number today; no duplicate sent");
        } else {
            send(context, store, r, today);
        }
        // Read again: a permission failure above stops the reminder.
        Reminder latest = store.get(r.id);
        if (latest != null) ReminderScheduler.sync(context, store, latest, true);
        ReminderWidget.refresh(context);
    }

    private static void send(Context context, ReminderStore store, Reminder r, LocalDate today) {
        boolean permission = ReminderScheduler.canSend(context);
        String message = MessageTemplate.render(r.message, today, r.endDate);
        if (permission) store.addSmsUsed(SmsBudget.parts(message));
        SmsAttempt.send(new AndroidSmsTransport(context, r.id), permission, r.consent, r.phone,
                message, r.sim < 0 ? null : r.sim, new SmsTransport.Callback() {
            @Override public void onSubmitted() { store.addResult(r.title(), "Handed to Android SMS API"); }
            @Override public void onFailure(String safeReason) {
                store.addResult(r.title(), "Failed: " + safeReason);
                Notifications.failure(context, r, safeReason);
                if (!permission) { r.enabled = false; store.save(r); }
            }
        });
    }
}

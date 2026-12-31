package com.autoremind.gateway;

import android.Manifest;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import java.time.LocalDate;

public final class ReminderReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        ReminderPreferences prefs = new ReminderPreferences(context);
        if (!prefs.enabled()) { prefs.addResult("Skipped: automation is disabled"); return; }
        if (!prefs.consent()) { prefs.addResult("Skipped: recipient consent is not active; automation stopped"); prefs.setEnabled(false); ReminderScheduler.cancel(context); return; }
        LocalDate today = LocalDate.now(Scheduling.INDIA);
        if (!Scheduling.isSendDay(today, prefs.days(), prefs.endDate(), prefs.skipDate())) {
            prefs.addResult("Skipped: today is not a send day in your plan");
            scheduleNext(context, prefs);
            return;
        }
        if (!prefs.reserveToday(Scheduling.INDIA)) {
            prefs.addResult("Skipped: a scheduled reminder was already reserved for today; no duplicate sent");
            scheduleNext(context, prefs);
            return;
        }
        boolean permission = context.checkSelfPermission(Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED;
        SmsAttempt.send(new AndroidSmsTransport(context), permission, prefs.consent(), prefs.recipient(), MessageTemplate.render(prefs.message(), today, prefs.endDate()), prefs.subscriptionId() < 0 ? null : prefs.subscriptionId(), new SmsTransport.Callback() {
            @Override public void onSubmitted() { prefs.addResult("Handed to Android SMS API"); }
            @Override public void onFailure(String safeReason) { prefs.addResult("Failed: " + safeReason); if (!permission) prefs.setEnabled(false); }
        });
        if (!prefs.enabled() || !prefs.consent()) {
            ReminderScheduler.cancel(context);
        } else {
            scheduleNext(context, prefs);
        }
    }

    private static void scheduleNext(Context context, ReminderPreferences prefs) {
        if (prefs.nextOccurrence() == null) {
            prefs.addResult("Completed: the plan has no remaining send day; automation stopped");
            prefs.setEnabled(false);
            ReminderScheduler.cancel(context);
        } else if (!ReminderScheduler.schedule(context, prefs)) {
            prefs.addResult("Skipped: could not schedule next reminder; exact alarm access may be unavailable");
        }
    }
}

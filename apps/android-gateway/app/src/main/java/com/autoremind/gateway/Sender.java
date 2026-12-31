package com.autoremind.gateway;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import java.time.LocalDate;

/** The one path for a reminder's SMS: quiet day, monthly limit, daily reservation, then send. */
final class Sender {
    private Sender() { }

    /** whenDone runs on the main thread once any email has finished, so a receiver can stay alive. */
    static void attempt(Context context, ReminderStore store, Reminder r, LocalDate today, Runnable whenDone) {
        String message = store.sign(MessageTemplate.render(r.messageFor(r.sentCount), today, r.endDate));
        if (store.quietDays().contains(today) || !Scheduling.isSendDay(today, r.days, r.endDate, r.skipDate)) {
            store.addResult(r.title(), "Skipped: today is not a send day in your plan");
            whenDone.run();
            return;
        }
        email(context, store, r, message, whenDone);
        sms(context, store, r, message);
    }

    private static void email(Context context, ReminderStore store, Reminder r, String message, Runnable whenDone) {
        MailAccount account = new MailAccount(context);
        if (r.email.isEmpty() || !r.consent) { whenDone.run(); return; }
        String label = r.title() + " (email)";
        if (!account.configured()) {
            store.addResult(label, "Failed: no sender mail account is set up");
            whenDone.run();
            return;
        }
        // Reserved before sending, so an uncertain result is not tried again today.
        if (!store.reserveEmailToday(r.email)) { whenDone.run(); return; }
        String subject = context.getString(R.string.email_subject);
        Handler main = new Handler(Looper.getMainLooper());
        new Thread(() -> {
            String problem = null;
            try { account.send(r.email, subject, message); }
            catch (java.io.IOException | RuntimeException error) { problem = String.valueOf(error.getMessage()); }
            String failed = problem;
            main.post(() -> {
                store.addResult(label, failed == null ? "Email sent" : "Failed: email not sent (" + failed + ")");
                if (failed != null) Notifications.failure(context, r, context.getString(R.string.mail_not_sent));
                whenDone.run();
            });
        }).start();
    }

    private static void sms(Context context, ReminderStore store, Reminder r, String message) {
        int sim = r.sim >= 0 ? r.sim : store.defaultSim();
        if (!SmsBudget.allows(store.smsLimit(), store.smsUsedThisMonth(), SmsBudget.parts(message))) {
            store.addResult(r.title(), "Skipped: monthly SMS limit reached");
            Notifications.failure(context, r, context.getString(R.string.limit_reached));
            return;
        }
        if (!store.reserveToday(r.phone)) {
            store.addResult(r.title(), "Skipped: already attempted for this number today; no duplicate sent");
            return;
        }
        boolean permission = ReminderScheduler.canSend(context);
        if (permission) {
            store.addSmsUsed(SmsBudget.parts(message));
            r.sentCount++;
            store.save(r);
        }
        SmsAttempt.send(new AndroidSmsTransport(context, r.id), permission, r.consent, r.phone, message,
                sim < 0 ? null : sim, new SmsTransport.Callback() {
            @Override public void onSubmitted() { store.addResult(r.title(), "Handed to Android SMS API"); }
            @Override public void onFailure(String safeReason) {
                store.addResult(r.title(), "Failed: " + safeReason);
                Notifications.failure(context, r, safeReason);
                if (!permission) { r.enabled = false; store.save(r); }
            }
        });
    }
}

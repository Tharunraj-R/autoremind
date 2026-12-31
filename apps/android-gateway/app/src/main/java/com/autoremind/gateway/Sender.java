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
        if (r.dryRun) {
            store.addResult(r.title(), "Dry run: nothing was sent");
            whenDone.run();
            return;
        }
        email(context, store, r, message, whenDone);
        if (r.bySms) sms(context, store, r, message);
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
        if (!store.reserveEmailToday(r.email)) {
            if (!r.bySms) store.addResult(label, "Skipped: already attempted for this address today; no duplicate sent");
            whenDone.run();
            return;
        }
        // Without an SMS the email is the send that counts towards rotation and the limit.
        if (!r.bySms) {
            r.sentCount++;
            store.save(r);
        }
        deliver(context, store, r, account, message, whenDone);
    }

    /**
     * The user's own "send again", for an email the server definitely did not take. Returns false
     * when it is no longer allowed.
     */
    static boolean retryEmail(Context context, ReminderStore store, Reminder r, Runnable whenDone) {
        MailAccount account = new MailAccount(context);
        String message = store.emailRetry(r.id, r.email);
        if (message == null || !r.consent || r.dryRun || store.paused() || !account.configured()
                || !store.reserveEmailToday(r.email)) return false;
        store.clearEmailRetry(r.id);
        deliver(context, store, r, account, message, whenDone);
        return true;
    }

    private static void deliver(Context context, ReminderStore store, Reminder r, MailAccount account,
                                String message, Runnable whenDone) {
        String label = r.title() + " (email)";
        String subject = context.getString(R.string.email_subject);
        Handler main = new Handler(Looper.getMainLooper());
        new Thread(() -> {
            String problem = null;
            boolean refused = false;
            try { account.send(r.email, subject, message); }
            catch (SmtpClient.NotSent error) { problem = String.valueOf(error.getMessage()); refused = true; }
            catch (java.io.IOException | RuntimeException error) { problem = String.valueOf(error.getMessage()); }
            String failed = problem;
            boolean notSent = refused;
            main.post(() -> {
                if (notSent) {
                    store.releaseEmail(r.email);
                    store.setEmailRetry(r.id, r.email, message);
                }
                store.addResult(label, failed == null ? "Email sent" : "Failed: email not sent (" + failed + ")");
                if (failed != null) Notifications.failure(context, r, context.getString(R.string.mail_not_sent));
                else if (!r.bySms) Notifications.sent(context, r);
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

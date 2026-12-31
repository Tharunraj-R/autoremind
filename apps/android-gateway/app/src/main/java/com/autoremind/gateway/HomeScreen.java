package com.autoremind.gateway;

import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** The engine's state, the next send, today's progress and what is coming. */
final class HomeScreen {
    private static final int UPCOMING = 3;
    private final MainActivity app;
    private Plan.Slot soonest;

    HomeScreen(MainActivity app) {
        this.app = app;
        Ui.click(app, R.id.quickEmail, app::addEmailReminder);
        Ui.click(app, R.id.quickMail, app::setUpMail);
        Ui.click(app, R.id.quickSubscription, () -> app.editSubscription(new Subscription()));
        Ui.click(app, R.id.quickQuiet, app::editQuietDays);
        Ui.click(app, R.id.quickImport, app::pickSubscriptionFile);
        Ui.click(app, R.id.quickBackup, app::promptBackup);
        Ui.click(app, R.id.weekCard, () -> app.showPage(2));
        Ui.click(app, R.id.usageCard, app::editSmsLimit);
        Gestures.press(app.findViewById(R.id.pauseButton));
    }

    void show() {
        ReminderStore store = app.store;
        LocalDate today = LocalDate.now(Scheduling.INDIA);
        List<Reminder> all = store.all(), active = new ArrayList<>();
        for (Reminder r : all) if (r.enabled && r.consent) active.add(r);
        List<Plan.Slot> slots = Plan.between(active, Instant.now(), today, today.plusDays(15), store.quietDays(), store::reservedDate);
        soonest = store.paused() || slots.isEmpty() ? null : slots.get(0);

        boolean sms = ReminderScheduler.canSend(app), alarm = ReminderScheduler.hasExactAlarmAccess(app);
        boolean needsSms = active.isEmpty();
        for (Reminder r : active) needsSms |= r.bySms;
        boolean ready = alarm && (sms || !needsSms) && Notifications.allowed(app) && app.batteryUnrestricted();
        Insight.Engine engine = Insight.engine(ready, store.paused(), active.size());
        int text = engine == Insight.Engine.OPERATIONAL ? R.string.operational : engine == Insight.Engine.PAUSED ? R.string.paused
                : engine == Insight.Engine.STOPPED ? R.string.stopped : R.string.check_setup;
        int color = app.getColor(engine == Insight.Engine.OPERATIONAL ? R.color.primary
                : engine == Insight.Engine.STOPPED ? R.color.text_muted : R.color.warning);
        TextView pill = app.findViewById(R.id.statusPill);
        pill.setText(app.getString(R.string.pill, app.getString(text)));
        pill.setTextColor(color);
        pill.setOnClickListener(v -> app.showPage(ready ? 1 : 3));
        ((OrbView) app.findViewById(R.id.orb)).show(engine);

        ((TextView) app.findViewById(R.id.heroTime)).setText(soonest == null ? "--:--"
                : soonest.at.format(DateTimeFormatter.ofPattern("hh:mm a", Locale.ENGLISH)));
        tick();

        boolean running = !active.isEmpty() || store.paused();
        TextView pause = app.findViewById(R.id.pauseButton);
        pause.setText(running ? (store.paused() ? R.string.resume : R.string.pause)
                : all.isEmpty() ? R.string.new_reminder_heading : R.string.open_schedule);
        pause.setCompoundDrawablesRelativeWithIntrinsicBounds(running && !store.paused() ? R.drawable.ic_pause : 0, 0, 0, 0);
        pause.setOnClickListener(v -> {
            if (running) app.togglePause();
            else if (all.isEmpty()) app.addReminder();
            else app.showPage(1);
        });

        today(all, today);
        upcoming(slots, today);

        TextView health = app.findViewById(R.id.healthValue);
        health.setText(ready ? R.string.all_good : R.string.check_setup);
        health.setTextColor(app.getColor(ready ? R.color.primary : R.color.warning));
        app.findViewById(R.id.healthRow).setOnClickListener(v -> app.showPage(3));

        ActivityStats week = ActivityStats.of(ActivityLog.parse(store.history()), today.minusDays(6), 7);
        number(R.id.homeSent, week.sent);
        number(R.id.homeFailed, week.failed);
        number(R.id.homePlanned, Plan.between(active, Instant.now(), today, today.plusDays(6), store.quietDays(), store::reservedDate).size());
        preview(soonest != null ? soonest.reminder : all.isEmpty() ? null : all.get(0), today);
        renewals(today);
        usage();
    }

    /** The countdown chip; refreshes the whole screen once the send time has passed. */
    void tick() {
        TextView countdown = app.findViewById(R.id.heroCountdown);
        if (soonest == null) { countdown.setText(R.string.not_scheduled); return; }
        long seconds = (soonest.at.toInstant().toEpochMilli() - System.currentTimeMillis()) / 1000;
        if (seconds <= 0) { app.refresh(); return; }
        countdown.setText(app.getString(R.string.in_time, Insight.countdown(seconds)));
    }

    /** How many of today's sends are behind us. */
    private void today(List<Reminder> all, LocalDate today) {
        int total = 0, done = 0;
        for (Reminder r : all) {
            boolean used = today.equals(app.store.reservedDate(r));
            boolean planned = r.enabled && r.consent && !app.store.quietDays().contains(today)
                    && Scheduling.isSendDay(today, r.days, r.endDate, r.skipDate);
            if (!used && !planned) continue;
            total++;
            boolean passed = !today.atTime(r.hour, r.minute).atZone(Scheduling.INDIA).toInstant().isAfter(Instant.now());
            if (used || r.dryRun && passed) done++;
        }
        ((TextView) app.findViewById(R.id.todayDate)).setText(today.format(DateTimeFormatter.ofPattern("EEE, MMM d", Locale.getDefault())));
        ProgressBar bar = app.findViewById(R.id.todayBar);
        bar.setMax(Math.max(1, total));
        bar.setProgress(done, true);
        ((TextView) app.findViewById(R.id.todayCount)).setText(app.getString(R.string.of_count, done, total));
    }

    private void upcoming(List<Plan.Slot> slots, LocalDate today) {
        LinearLayout list = app.findViewById(R.id.upcomingList);
        list.removeAllViews();
        int shown = Math.min(UPCOMING, slots.size());
        for (int i = 0; i < shown; i++) {
            Plan.Slot slot = slots.get(i);
            LocalDate day = slot.at.toLocalDate();
            String detail = app.channel(slot.reminder) + " • " + (day.equals(today) ? app.getString(R.string.day_today)
                    : day.equals(today.plusDays(1)) ? app.getString(R.string.day_tomorrow)
                    : day.format(DateTimeFormatter.ofPattern("EEE, d MMM", Locale.getDefault())));
            View row = TimelineRow.create(app, list, slot.reminder, slot.at.getHour(), slot.at.getMinute(), detail,
                    app.store.paused() ? R.color.warning : R.color.primary, i == 0, i == shown - 1);
            row.setOnClickListener(v -> app.openDetail(slot.reminder.id));
            list.addView(row);
        }
        app.findViewById(R.id.upcomingEmpty).setVisibility(shown == 0 ? View.VISIBLE : View.GONE);
    }

    private void number(int id, int value) { ((TextView) app.findViewById(id)).setText(String.valueOf(value)); }

    /** The exact text the next send will carry. */
    private void preview(Reminder r, LocalDate today) {
        View card = app.findViewById(R.id.previewCard);
        card.setVisibility(r == null ? View.GONE : View.VISIBLE);
        if (r == null) return;
        LocalDate day = soonest != null && soonest.reminder.id == r.id ? soonest.at.toLocalDate() : today;
        String text = app.store.sign(MessageTemplate.render(r.messageFor(r.sentCount), day, r.endDate));
        ((TextView) app.findViewById(R.id.previewText)).setText(text);
        ((TextView) app.findViewById(R.id.previewInfo)).setText(r.bySms
                ? app.getString(R.string.preview_info, r.title(), SmsBudget.parts(text)) : r.title() + " · " + app.channel(r));
        card.setOnClickListener(v -> app.openDetail(r.id));
    }

    /** The three subscriptions that renew soonest. */
    private void renewals(LocalDate today) {
        List<Subscription> items = app.store.subscriptions();
        java.math.BigDecimal monthly = java.math.BigDecimal.ZERO;
        for (Subscription s : items) monthly = monthly.add(s.monthlyCost());
        items.removeIf(s -> s.daysLeft(today) < 0);
        items.sort(java.util.Comparator.comparingLong(s -> s.daysLeft(today)));
        LinearLayout list = app.findViewById(R.id.renewalList);
        list.removeAllViews();
        for (Subscription s : items.subList(0, Math.min(3, items.size()))) {
            View row = app.getLayoutInflater().inflate(R.layout.row_entry, list, false);
            long left = s.daysLeft(today);
            ((ImageView) row.findViewById(R.id.rowIcon)).setImageResource(R.drawable.ic_calendar);
            ((TextView) row.findViewById(R.id.rowTitle)).setText(s.name);
            ((TextView) row.findViewById(R.id.rowSubtitle)).setText((left == 0 ? app.getString(R.string.renews_today)
                    : app.getString(R.string.renews_in, left)) + (s.amount.isEmpty() ? "" : " · " + s.amount));
            row.setOnClickListener(v -> app.editSubscription(s));
            list.addView(row);
        }
        TextView info = app.findViewById(R.id.renewalInfo);
        info.setVisibility(items.isEmpty() || monthly.signum() > 0 ? View.VISIBLE : View.GONE);
        info.setText(items.isEmpty() ? app.getString(R.string.renewals_empty) : app.getString(R.string.spend,
                monthly.toPlainString(), monthly.multiply(java.math.BigDecimal.valueOf(12)).toPlainString()));
    }

    private void usage() {
        int used = app.store.smsUsedThisMonth(), limit = app.store.smsLimit();
        ((TextView) app.findViewById(R.id.usageText)).setText(limit > 0
                ? app.getString(R.string.limit_used, used, limit) : app.getString(R.string.limit_none, used));
        ProgressBar bar = app.findViewById(R.id.usageBar);
        bar.setVisibility(limit > 0 ? View.VISIBLE : View.GONE);
        bar.setMax(Math.max(1, limit));
        bar.setProgress(Math.min(used, limit));
    }
}

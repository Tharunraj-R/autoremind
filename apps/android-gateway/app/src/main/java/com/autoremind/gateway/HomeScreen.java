package com.autoremind.gateway;

import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** The next send, the coming week and whether the phone is ready. */
final class HomeScreen {
    private final MainActivity app;
    private Plan.Slot soonest;

    HomeScreen(MainActivity app) {
        this.app = app;
        // "Auto" in white, "Remind" in green.
        android.text.SpannableString brand = new android.text.SpannableString(app.getString(R.string.app_name));
        brand.setSpan(new android.text.style.ForegroundColorSpan(app.getColor(R.color.text_primary)), 0, 4,
                android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        ((TextView) app.findViewById(R.id.brand)).setText(brand);
        Ui.click(app, R.id.quickEmail, app::addEmailReminder);
        Ui.click(app, R.id.quickMail, app::setUpMail);
        Ui.click(app, R.id.quickSubscription, () -> app.editSubscription(new Subscription()));
        Ui.click(app, R.id.quickQuiet, app::editQuietDays);
        Ui.click(app, R.id.quickImport, app::pickSubscriptionFile);
        Ui.click(app, R.id.quickBackup, app::promptBackup);
        Ui.click(app, R.id.weekCard, () -> app.showPage(2));
        Ui.click(app, R.id.usageCard, app::editSmsLimit);
    }

    void show() {
        ReminderStore store = app.store;
        LocalDate today = LocalDate.now(Scheduling.INDIA);
        List<Reminder> all = store.all();
        List<Reminder> active = new java.util.ArrayList<>();
        for (Reminder r : all) if (r.enabled && r.consent) active.add(r);
        List<Plan.Slot> slots = Plan.between(active, Instant.now(), today, today.plusDays(15), store.quietDays(), store::reservedDate);
        soonest = store.paused() || slots.isEmpty() ? null : slots.get(0);

        boolean sms = ReminderScheduler.canSend(app), alarm = ReminderScheduler.hasExactAlarmAccess(app);
        boolean setup = sms && alarm && Notifications.allowed(app) && app.batteryUnrestricted();
        TextView pill = app.findViewById(R.id.statusPill);
        int pillText = !setup ? R.string.check_setup : store.paused() ? R.string.paused : active.isEmpty() ? R.string.stopped : R.string.running;
        int color = app.getColor(pillText == R.string.running ? R.color.primary
                : pillText == R.string.stopped ? R.color.text_muted : R.color.warning);
        pill.setText(app.getString(R.string.pill, app.getString(pillText)));
        pill.setTextColor(color);
        pill.setOnClickListener(v -> app.showPage(setup ? 1 : 3));

        Reminder shown = soonest != null ? soonest.reminder : !active.isEmpty() ? active.get(0) : all.isEmpty() ? null : all.get(0);
        ((TextView) app.findViewById(R.id.heroTime)).setText(soonest == null ? "--:--"
                : soonest.at.format(DateTimeFormatter.ofPattern("hh:mm", Locale.ENGLISH)));
        ((TextView) app.findViewById(R.id.heroZone)).setText(soonest == null ? ""
                : soonest.at.format(DateTimeFormatter.ofPattern("a", Locale.ENGLISH)) + "  ·  IST");
        tick();

        View row = app.findViewById(R.id.heroRow);
        row.setVisibility(shown == null ? View.GONE : View.VISIBLE);
        if (shown != null) {
            String detail = soonest != null ? day(soonest.at.toLocalDate()) + " · " + app.repeatText(shown.days)
                    : app.getString(store.paused() && !active.isEmpty() ? R.string.paused : R.string.stopped);
            icon(row, shown);
            fill(row, shown.title(), shown.dryRun ? detail + " · " + app.getString(R.string.safety_dry) : detail);
            row.setOnClickListener(v -> app.showPage(1));
        }
        Button pause = app.findViewById(R.id.pauseButton);
        boolean running = !active.isEmpty() || store.paused();
        pause.setText(running ? (store.paused() ? R.string.resume : R.string.pause)
                : all.isEmpty() ? R.string.new_reminder : R.string.open_schedule);
        pause.setCompoundDrawablesRelativeWithIntrinsicBounds(running && !store.paused() ? R.drawable.ic_pause : 0, 0, 0, 0);
        pause.setOnClickListener(v -> {
            if (running) app.togglePause();
            else if (all.isEmpty()) app.addReminder();
            else app.showPage(1);
        });

        Set<LocalDate> marked = new HashSet<>();
        for (Plan.Slot slot : slots) marked.add(slot.at.toLocalDate());
        WeekStrip.fill((LinearLayout) app.findViewById(R.id.homeWeek), today,
                soonest == null ? today : soonest.at.toLocalDate(), marked, app::openSchedule);

        View next = app.findViewById(R.id.nextCard);
        boolean second = soonest != null && slots.size() > 1;
        next.setVisibility(second ? View.VISIBLE : View.GONE);
        if (second) {
            Plan.Slot slot = slots.get(1);
            fill(app.findViewById(R.id.nextRow), slot.reminder.title(), day(slot.at.toLocalDate()) + ", "
                    + slot.at.format(DateTimeFormatter.ofPattern("hh:mm a", Locale.ENGLISH)) + " · " + channel(slot.reminder));
            icon(app.findViewById(R.id.nextRow), slot.reminder);
            next.setOnClickListener(v -> app.openSchedule(slot.at.toLocalDate()));
        }

        ActivityStats week = ActivityStats.of(ActivityLog.parse(store.history()), today.minusDays(6), 7);
        number(R.id.homeSent, week.sent);
        number(R.id.homeFailed, week.failed);
        number(R.id.homePlanned, Plan.between(active, Instant.now(), today, today.plusDays(6), store.quietDays(), store::reservedDate).size());
        preview(shown, today);
        renewals(today);
        usage();

        TextView line = app.findViewById(R.id.statusLine);
        line.setText(app.getString(R.string.status_line,
                app.getString(sms ? R.string.sms_ready : R.string.sms_not_ready),
                app.getString(alarm ? R.string.scheduler_ready : R.string.scheduler_not_ready)));
        line.setTextColor(app.getColor(sms && alarm ? R.color.text_primary : R.color.warning));
        line.setOnClickListener(v -> app.showPage(3));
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
        ((TextView) app.findViewById(R.id.previewInfo)).setText(r.bySms ? app.getString(R.string.preview_info, r.title(), SmsBudget.parts(text)) : r.title() + " · " + channel(r));
        card.setOnClickListener(v -> app.edit(r.id));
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
            fill(row, s.name, (left == 0 ? app.getString(R.string.renews_today) : app.getString(R.string.renews_in, left))
                    + (s.amount.isEmpty() ? "" : " · " + s.amount));
            ((ImageView) row.findViewById(R.id.rowIcon)).setImageResource(R.drawable.ic_calendar);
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
        android.widget.ProgressBar bar = app.findViewById(R.id.usageBar);
        bar.setVisibility(limit > 0 ? View.VISIBLE : View.GONE);
        bar.setMax(Math.max(1, limit));
        bar.setProgress(Math.min(used, limit));
    }

    /** Refreshes the countdown, and the whole screen once the send time has passed. */
    void tick() {
        TextView countdown = app.findViewById(R.id.heroCountdown);
        if (soonest == null) { countdown.setText(R.string.no_schedule); return; }
        long seconds = (soonest.at.toInstant().toEpochMilli() - System.currentTimeMillis()) / 1000;
        if (seconds <= 0) { app.refresh(); return; }
        countdown.setText(app.getString(R.string.in_time,
                String.format(Locale.ENGLISH, "%02d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60)));
    }

    private String day(LocalDate date) {
        LocalDate today = LocalDate.now(Scheduling.INDIA);
        if (date.equals(today)) return app.getString(R.string.day_today);
        if (date.equals(today.plusDays(1))) return app.getString(R.string.day_tomorrow);
        return date.format(DateTimeFormatter.ofPattern("EEE, d MMM", Locale.getDefault()));
    }

    private String channel(Reminder r) {
        if (!r.bySms) return app.getString(R.string.email_channel);
        return app.getString(r.email.isEmpty() ? R.string.sms : R.string.sms_and_email);
    }

    private void icon(View row, Reminder r) {
        ((ImageView) row.findViewById(R.id.rowIcon)).setImageResource(r.bySms ? R.drawable.ic_chat : R.drawable.ic_mail);
    }

    private void fill(View row, String title, String subtitle) {
        ((TextView) row.findViewById(R.id.rowTitle)).setText(title);
        ((TextView) row.findViewById(R.id.rowSubtitle)).setText(subtitle);
    }
}

package com.autoremind.gateway;

import android.view.View;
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

        android.text.SpannableString next = new android.text.SpannableString(soonest == null ? "--:--"
                : soonest.at.format(DateTimeFormatter.ofPattern("hh:mm a", Locale.ENGLISH)));
        if (soonest != null) next.setSpan(new android.text.style.RelativeSizeSpan(0.6f), next.length() - 2, next.length(), 0);
        ((TextView) app.findViewById(R.id.heroTime)).setText(next);
        tick();

        boolean running = !active.isEmpty() || store.paused();
        TextView pause = app.findViewById(R.id.pauseButton);
        pause.setText(running ? (store.paused() ? R.string.resume : R.string.pause)
                : all.isEmpty() ? R.string.new_reminder_heading : R.string.open_schedule);
        pause.setCompoundDrawablesRelativeWithIntrinsicBounds(!running ? R.drawable.ic_next_circle : store.paused() ? R.drawable.ic_play_circle : R.drawable.ic_pause_circle, 0, 0, 0);
        pause.setOnClickListener(v -> {
            if (running) app.togglePause();
            else if (all.isEmpty()) app.addReminder();
            else app.showPage(1);
        });

        today(all, today);
        upcoming(all, slots, today);

        TextView health = app.findViewById(R.id.healthValue);
        health.setText(ready ? R.string.all_good : R.string.check_setup);
        health.setTextColor(app.getColor(ready ? R.color.primary : R.color.warning));
        app.findViewById(R.id.healthRow).setOnClickListener(v -> app.showPage(3));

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

    /** The next sends, then stopped reminders with a grey dot so the timeline shows everything saved. */
    private void upcoming(List<Reminder> all, List<Plan.Slot> slots, LocalDate today) {
        LinearLayout list = app.findViewById(R.id.upcomingList);
        list.removeAllViews();
        int planned = Math.min(UPCOMING, slots.size());
        List<Reminder> stopped = new ArrayList<>();
        for (Reminder r : all) if (!(r.enabled && r.consent) && !r.done && planned + stopped.size() < UPCOMING) stopped.add(r);
        int shown = planned + stopped.size();
        for (int i = 0; i < shown; i++) {
            Reminder r;
            String detail;
            int hour, minute, dot;
            if (i < planned) {
                Plan.Slot slot = slots.get(i);
                r = slot.reminder;
                hour = slot.at.getHour();
                minute = slot.at.getMinute();
                LocalDate day = slot.at.toLocalDate();
                detail = day.equals(today) ? app.getString(R.string.day_today)
                        : day.equals(today.plusDays(1)) ? app.getString(R.string.day_tomorrow)
                        : day.format(DateTimeFormatter.ofPattern("EEE, d MMM", Locale.getDefault()));
                dot = app.store.paused() ? R.color.warning : R.color.primary;
            } else {
                r = stopped.get(i - planned);
                hour = r.hour;
                minute = r.minute;
                detail = app.getString(R.string.stopped);
                dot = R.color.text_muted;
            }
            View row = TimelineRow.create(app, list, r, hour, minute, app.channel(r) + " • " + detail,
                    dot, i == 0, i == shown - 1);
            int id = r.id;
            row.setOnClickListener(v -> app.openDetail(id));
            list.addView(row);
        }
        app.findViewById(R.id.upcomingEmpty).setVisibility(shown == 0 ? View.VISIBLE : View.GONE);
    }
}

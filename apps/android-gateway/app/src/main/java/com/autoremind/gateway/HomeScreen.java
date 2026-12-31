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
                    + slot.at.format(DateTimeFormatter.ofPattern("hh:mm a", Locale.ENGLISH)) + " · " + app.getString(R.string.sms));
            next.setOnClickListener(v -> app.openSchedule(slot.at.toLocalDate()));
        }

        TextView line = app.findViewById(R.id.statusLine);
        line.setText(app.getString(R.string.status_line,
                app.getString(sms ? R.string.sms_ready : R.string.sms_not_ready),
                app.getString(alarm ? R.string.scheduler_ready : R.string.scheduler_not_ready)));
        line.setTextColor(app.getColor(sms && alarm ? R.color.text_primary : R.color.warning));
        line.setOnClickListener(v -> app.showPage(3));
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

    private void fill(View row, String title, String subtitle) {
        ((ImageView) row.findViewById(R.id.rowIcon)).setImageResource(R.drawable.ic_chat);
        ((TextView) row.findViewById(R.id.rowTitle)).setText(title);
        ((TextView) row.findViewById(R.id.rowSubtitle)).setText(subtitle);
    }
}

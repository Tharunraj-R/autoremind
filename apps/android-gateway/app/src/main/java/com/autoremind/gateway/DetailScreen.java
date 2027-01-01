package com.autoremind.gateway;

import android.app.AlertDialog;
import android.view.Menu;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.TextView;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** One reminder: the journey of today's attempt or the next one, the message and its actions. */
final class DetailScreen {
    private static final DateTimeFormatter STORED = DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.ENGLISH);
    private final MainActivity app;
    int id;

    DetailScreen(MainActivity app) {
        this.app = app;
        Ui.click(app, R.id.detailBack, app::closeDetail);
        app.findViewById(R.id.detailMore).setOnClickListener(this::menu);
        Ui.click(app, R.id.detailEdit, () -> app.edit(id));
        Gestures.press(app.findViewById(R.id.detailToggle));
        Gestures.press(app.findViewById(R.id.detailEdit));
        Ui.click(app, R.id.detailSkip, () -> { Reminder r = app.store.get(id); if (r != null) app.toggleSkip(r); });
        Ui.click(app, R.id.detailDuplicate, () -> { Reminder r = app.store.get(id); if (r != null) app.duplicate(r); });
        Ui.click(app, R.id.detailDelete, () -> app.confirmDelete(id));
    }

    void show() {
        ReminderStore store = app.store;
        Reminder r = store.get(id);
        if (r == null) { app.closeDetail(); return; }
        LocalDate today = LocalDate.now(Scheduling.INDIA);
        boolean active = r.enabled && r.consent;
        ((ImageView) app.findViewById(R.id.detailIcon)).setImageResource(r.bySms ? R.drawable.ic_chat : R.drawable.ic_mail);
        ((TextView) app.findViewById(R.id.detailTitle)).setText(r.title());
        ((TextView) app.findViewById(R.id.detailSub)).setText(app.channel(r) + " • " + r.recipient()
                + " • " + app.repeatText(r.days) + (r.dryRun ? " • " + app.getString(R.string.safety_dry) : ""));

        LinearLayout steps = app.findViewById(R.id.journey);
        steps.removeAllViews();
        Insight.Journey journey = Insight.journey(ActivityLog.parse(store.history()), r.title(), today.format(STORED));
        ZonedDateTime next = active && !store.paused() ? ReminderScheduler.next(store, r) : null;
        String time = java.time.LocalTime.of(r.hour, r.minute).format(DateTimeFormatter.ofPattern("hh:mm a", Locale.ENGLISH));
        if (journey != null) {
            String date = today.format(Ui.date());
            step(steps, app.getString(R.string.step_scheduled), date + ", " + time, R.color.primary, true, false);
            if (!journey.failed.isEmpty()) {
                step(steps, app.getString(R.string.status_failed), date + ", " + journey.failed + "\n" + journey.reason, R.color.error, true, true);
            } else {
                boolean sent = !journey.sent.isEmpty();
                step(steps, app.getString(journey.dryRun ? R.string.step_dry : R.string.status_sent),
                        sent ? date + ", " + journey.sent : app.getString(R.string.step_waiting), sent ? R.color.primary : R.color.stroke, sent, journey.dryRun);
                boolean delivered = !journey.delivered.isEmpty();
                // Email has no delivery report, and a dry run delivers nothing.
                if (!journey.dryRun && r.bySms) step(steps, app.getString(R.string.status_delivered),
                        delivered ? date + ", " + journey.delivered : app.getString(R.string.step_no_report),
                        delivered ? R.color.primary : R.color.stroke, delivered, true);
            }
        } else {
            step(steps, app.getString(R.string.step_scheduled), next == null
                    ? app.getString(store.paused() && active ? R.string.paused : r.done ? R.string.done : R.string.stopped)
                    : next.format(Ui.when()), next == null ? R.color.text_muted : R.color.primary, next != null, false);
            step(steps, app.getString(R.string.status_sent), app.getString(R.string.step_waiting), R.color.stroke, false, !r.bySms);
            if (r.bySms) step(steps, app.getString(R.string.status_delivered), app.getString(R.string.step_waiting), R.color.stroke, false, true);
        }

        String message = store.sign(MessageTemplate.render(
                r.messageFor(r.sentCount), next == null ? today : next.toLocalDate(), r.endDate));
        ((TextView) app.findViewById(R.id.detailMessage)).setText(message);
        extras(r, today, active, message);
        TextView toggle = app.findViewById(R.id.detailToggle);
        Ui.iconText(toggle, active ? R.drawable.ic_pause : R.drawable.ic_bolt, active ? R.string.pause : R.string.start);
        Ui.iconText(app.findViewById(R.id.detailEdit), R.drawable.ic_edit, R.string.edit);
        toggle.setOnClickListener(v -> {
            Reminder latest = store.get(id);
            if (latest == null) return;
            if (active) app.stop(latest); else app.start(latest);
        });
    }

    /** The next three send dates, a few facts, and Skip when there is something to skip. */
    private void extras(Reminder r, LocalDate today, boolean active, String message) {
        ReminderStore store = app.store;
        StringBuilder next = new StringBuilder();
        if (active && !store.paused()) {
            List<Plan.Slot> slots = Plan.between(Collections.singletonList(r), Instant.now(), today, today.plusDays(60),
                    store.quietDays(), store::reservedDate);
            for (Plan.Slot slot : slots.subList(0, Math.min(3, slots.size()))) {
                if (next.length() > 0) next.append('\n');
                next.append(slot.at.format(Ui.when()));
            }
        }
        ((TextView) app.findViewById(R.id.detailNext)).setText(next.length() > 0 ? next.toString()
                : app.getString(store.paused() && active ? R.string.paused : R.string.next_sends_empty));

        StringBuilder facts = new StringBuilder(app.getString(R.string.sent_so_far, r.sentCount));
        if (r.bySms) facts.append('\n').append(app.getString(R.string.sms_each, SmsBudget.parts(message)));
        facts.append('\n').append(app.repeatText(r.days));
        ((TextView) app.findViewById(R.id.detailFacts)).setText(facts);

        TextView skip = app.findViewById(R.id.detailSkip);
        skip.setEnabled(active);
        skip.setAlpha(active ? 1f : 0.4f);
        skip.setText(r.skipDate != null && !r.skipDate.isBefore(today) ? R.string.undo_skip : R.string.skip_next);
    }

    private void step(LinearLayout parent, String title, String detail, int color, boolean done, boolean last) {
        View row = app.getLayoutInflater().inflate(R.layout.row_step, parent, false);
        ((TextView) row.findViewById(R.id.stepTitle)).setText(title);
        ((TextView) row.findViewById(R.id.stepDetail)).setText(detail);
        View dot = row.findViewById(R.id.stepDot);
        if (last && done && color == R.color.primary) dot.setBackgroundResource(R.drawable.ic_check_dot);
        else dot.getBackground().mutate().setTint(app.getColor(color));
        row.findViewById(R.id.stepLine).setVisibility(last ? View.GONE : View.VISIBLE);
        row.setAlpha(done ? 1f : 0.6f);
        Fonts.apply(row);
        parent.addView(row);
    }

    private void menu(View anchor) {
        Reminder r = app.store.get(id);
        if (r == null) return;
        LocalDate today = LocalDate.now(Scheduling.INDIA);
        PopupMenu popup = new PopupMenu(app, anchor);
        Menu menu = popup.getMenu();
        if (r.enabled && r.consent) menu.add(0, 1, 0, r.skipDate != null && !r.skipDate.isBefore(today) ? R.string.undo_skip : R.string.skip_next);
        if (!r.done) menu.add(0, 2, 1, R.string.mark_done);
        menu.add(0, 3, 2, R.string.duplicate);
        menu.add(0, 4, 3, R.string.delete);
        popup.setOnMenuItemClickListener(item -> {
            // Read again: it may have changed while the menu was open.
            Reminder latest = app.store.get(r.id);
            if (latest == null) return true;
            if (item.getItemId() == 1) app.toggleSkip(latest);
            else if (item.getItemId() == 2) new AlertDialog.Builder(app).setTitle(R.string.mark_done).setMessage(R.string.mark_done_help)
                    .setNegativeButton(android.R.string.cancel, null)
                    .setPositiveButton(R.string.mark_done, (d, w) -> { ActionReceiver.markDone(app, r.id); app.refresh(); }).show();
            else if (item.getItemId() == 3) app.duplicate(latest);
            else app.confirmDelete(r.id);
            return true;
        });
        popup.show();
    }
}

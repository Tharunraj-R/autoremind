package com.autoremind.gateway;

import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Menu;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.TextView;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** A week of planned sends, grouped by day, with each reminder's actions. */
final class ScheduleScreen {
    private static final int DAY_SECTIONS = 3;
    private final MainActivity app;
    /** The first of the seven days shown, and the one tapped. */
    private LocalDate start, selected;
    /** 0 all, 1 running, 2 stopped. */
    private int filter;
    private String search = "";

    ScheduleScreen(MainActivity app) {
        this.app = app;
        select(LocalDate.now(Scheduling.INDIA));
        Ui.click(app, R.id.weekPrevious, () -> { select(selected.minusDays(7)); show(); });
        Ui.click(app, R.id.weekNext, () -> { select(selected.plusDays(7)); show(); });
        Ui.click(app, R.id.monthLabel, () -> {
            DatePickerDialog picker = new DatePickerDialog(app, (view, y, m, d) -> { select(LocalDate.of(y, m + 1, d)); show(); },
                    selected.getYear(), selected.getMonthValue() - 1, selected.getDayOfMonth());
            picker.getDatePicker().setMinDate(System.currentTimeMillis() - 1000);
            picker.show();
        });
        EditText input = app.findViewById(R.id.searchInput);
        input.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable s) { search = s.toString().trim().toLowerCase(Locale.ROOT); show(); }
        });
        Ui.click(app, R.id.searchButton, () -> {
            boolean open = input.getVisibility() == View.VISIBLE;
            input.setVisibility(open ? View.GONE : View.VISIBLE);
            if (open) input.setText("");
            else input.requestFocus();
        });
        View filterButton = app.findViewById(R.id.filterButton);
        filterButton.setOnClickListener(v -> {
            PopupMenu menu = new PopupMenu(app, v);
            int[] names = {R.string.filter_all, R.string.running, R.string.stopped};
            for (int i = 0; i < names.length; i++) menu.getMenu().add(1, i, i, names[i]).setChecked(i == filter);
            menu.getMenu().setGroupCheckable(1, true, true);
            menu.setOnMenuItemClickListener(item -> { filter = item.getItemId(); show(); return true; });
            menu.show();
        });
    }

    /** Shows the week containing this day; weeks are counted from today, and the past is in Activity. */
    void select(LocalDate day) {
        LocalDate today = LocalDate.now(Scheduling.INDIA);
        selected = day.isBefore(today) ? today : day;
        start = today.plusDays((selected.toEpochDay() - today.toEpochDay()) / 7 * 7);
    }

    void show() {
        ReminderStore store = app.store;
        LocalDate today = LocalDate.now(Scheduling.INDIA);
        if (selected.isBefore(today)) select(today);
        List<Reminder> all = store.all(), matching = new ArrayList<>();
        for (Reminder r : all) {
            boolean active = r.enabled && r.consent;
            if (filter == 1 && !active || filter == 2 && active) continue;
            if (!search.isEmpty() && !(r.title() + " " + r.phone + " " + r.email).toLowerCase(Locale.ROOT).contains(search)) continue;
            matching.add(r);
        }
        List<Plan.Slot> slots = Plan.between(matching, Instant.now(), start, start.plusDays(6), store.quietDays(), store::reservedDate);

        ((TextView) app.findViewById(R.id.monthLabel)).setText(app.getString(R.string.month_value,
                selected.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.getDefault()))));
        View previous = app.findViewById(R.id.weekPrevious);
        previous.setEnabled(start.isAfter(today));
        previous.setAlpha(start.isAfter(today) ? 1f : 0.3f);
        Set<LocalDate> marked = new HashSet<>();
        for (Plan.Slot slot : slots) marked.add(slot.at.toLocalDate());
        WeekStrip.fill((LinearLayout) app.findViewById(R.id.scheduleWeek), start, selected, marked, day -> { select(day); show(); });

        LinearLayout list = app.findViewById(R.id.reminderList);
        list.removeAllViews();
        int sections = 0;
        LocalDate shown = null;
        for (Plan.Slot slot : slots) {
            LocalDate day = slot.at.toLocalDate();
            if (day.isBefore(selected)) continue;
            if (!day.equals(shown)) {
                if (++sections > DAY_SECTIONS) break;
                shown = day;
                String label = day.format(DateTimeFormatter.ofPattern("EEE, d MMM yyyy", Locale.getDefault()));
                heading(list, day.equals(today) ? app.getString(R.string.today_suffix, label) : label);
            }
            list.addView(row(list, slot.reminder, slot.at.getHour(), slot.at.getMinute(), today));
        }
        // Reminders with nothing planned this week still need their actions.
        List<Reminder> idle = new ArrayList<>(matching);
        for (Plan.Slot slot : slots) idle.remove(slot.reminder);
        if (!idle.isEmpty()) {
            heading(list, app.getString(R.string.not_this_week));
            for (Reminder r : idle) list.addView(row(list, r, r.hour, r.minute, today));
        }
        TextView empty = app.findViewById(R.id.emptyText);
        empty.setVisibility(list.getChildCount() == 0 ? View.VISIBLE : View.GONE);
        empty.setText(all.isEmpty() ? R.string.no_reminders : R.string.no_match);
    }

    private void heading(LinearLayout list, String text) {
        TextView title = (TextView) app.getLayoutInflater().inflate(R.layout.row_heading, list, false);
        title.setText(text);
        list.addView(title);
    }

    private View row(LinearLayout parent, Reminder r, int hour, int minute, LocalDate today) {
        ReminderStore store = app.store;
        View row = app.getLayoutInflater().inflate(R.layout.row_schedule, parent, false);
        java.time.LocalTime time = java.time.LocalTime.of(hour, minute);
        ((TextView) row.findViewById(R.id.scheduleTime)).setText(time.format(DateTimeFormatter.ofPattern("hh:mm", Locale.ENGLISH)));
        ((TextView) row.findViewById(R.id.scheduleAmPm)).setText(time.format(DateTimeFormatter.ofPattern("a", Locale.ENGLISH)));
        ((TextView) row.findViewById(R.id.scheduleTitle)).setText(r.title());
        String to = app.getString(R.string.preview_to, r.recipient());
        ((android.widget.ImageView) row.findViewById(R.id.scheduleIcon)).setImageResource(r.bySms ? R.drawable.ic_chat : R.drawable.ic_mail);
        ((TextView) row.findViewById(R.id.scheduleTo)).setText(r.dryRun ? to + " · " + app.getString(R.string.safety_dry) : to);
        boolean active = r.enabled && r.consent;
        TextView badge = row.findViewById(R.id.scheduleBadge);
        int label = active ? (store.paused() ? R.string.paused : R.string.active_badge) : r.done ? R.string.done : R.string.stopped;
        badge.setText(label);
        badge.setTextColor(app.getColor(label == R.string.active_badge || label == R.string.done ? R.color.primary
                : label == R.string.paused ? R.color.warning : R.color.text_muted));
        row.findViewById(R.id.scheduleMain).setOnClickListener(v -> app.edit(r.id));
        row.findViewById(R.id.scheduleMore).setOnClickListener(v -> menu(v, r, active, today));
        View late = row.findViewById(R.id.scheduleSendMissed);
        boolean missed = active && !store.paused() && today.equals(r.missedDate) && !DailyReservation.used(today, store.reservedDate(r));
        late.setVisibility(missed ? View.VISIBLE : View.GONE);
        late.setOnClickListener(v -> app.confirmMissed(r.id));
        return row;
    }

    private void menu(View anchor, Reminder r, boolean active, LocalDate today) {
        PopupMenu popup = new PopupMenu(app, anchor);
        Menu menu = popup.getMenu();
        menu.add(0, 1, 0, active ? R.string.stop : R.string.start);
        if (active) menu.add(0, 2, 1, r.skipDate != null && !r.skipDate.isBefore(today) ? R.string.undo_skip : R.string.skip_next);
        if (!r.done) menu.add(0, 3, 2, R.string.mark_done);
        menu.add(0, 4, 3, R.string.edit);
        menu.add(0, 5, 4, R.string.duplicate);
        popup.setOnMenuItemClickListener(item -> {
            // Read again: it may have changed while the menu was open.
            Reminder latest = app.store.get(r.id);
            if (latest == null) return true;
            if (item.getItemId() == 1) { if (active) app.stop(latest); else app.start(latest); }
            else if (item.getItemId() == 2) app.toggleSkip(latest);
            else if (item.getItemId() == 3) new AlertDialog.Builder(app).setTitle(R.string.mark_done).setMessage(R.string.mark_done_help)
                    .setNegativeButton(android.R.string.cancel, null)
                    .setPositiveButton(R.string.mark_done, (d, w) -> { ActionReceiver.markDone(app, r.id); app.refresh(); }).show();
            else if (item.getItemId() == 5) app.duplicate(latest);
            else app.edit(r.id);
            return true;
        });
        popup.show();
    }
}

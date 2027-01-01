package com.autoremind.gateway;

import android.app.DatePickerDialog;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.TextView;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** A week at a time: the chosen day's sends on a timeline. Tap for details, swipe to act. */
final class ScheduleScreen {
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
        Ui.click(app, R.id.schedulePause, app::togglePause);
        Ui.click(app, R.id.scheduleQuiet, app::editQuietDays);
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
        app.findViewById(R.id.filterButton).setOnClickListener(v -> {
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

        ((TextView) app.findViewById(R.id.monthLabel)).setText(
                selected.format(DateTimeFormatter.ofPattern(selected.getYear() == today.getYear() ? "MMMM" : "MMMM yyyy", Locale.getDefault())));
        View previous = app.findViewById(R.id.weekPrevious);
        previous.setVisibility(start.isAfter(today) ? View.VISIBLE : View.INVISIBLE);
        // Only reminders that will really send are counted; the timeline also shows stopped ones.
        List<Plan.Slot> live = new ArrayList<>();
        if (!store.paused()) for (Plan.Slot slot : slots) if (slot.reminder.enabled && slot.reminder.consent) live.add(slot);
        int texts = 0;
        for (Plan.Slot slot : live) if (slot.reminder.bySms && !slot.reminder.dryRun) texts += SmsBudget.parts(store.sign(MessageTemplate.render(
                slot.reminder.messageFor(slot.reminder.sentCount), slot.at.toLocalDate(), slot.reminder.endDate)));
        app.findViewById(R.id.weekSummaryCard).setVisibility(all.isEmpty() ? View.GONE : View.VISIBLE);
        ((TextView) app.findViewById(R.id.weekSummary)).setText(live.isEmpty() ? app.getString(R.string.week_empty)
                : app.getString(R.string.week_summary, live.size(), texts, live.get(0).at.format(Ui.when())));
        showAll(matching);
        boolean running = store.paused();
        for (Reminder r : all) running |= r.enabled && r.consent;
        TextView pause = app.findViewById(R.id.schedulePause);
        pause.setText(store.paused() ? R.string.resume_all : R.string.pause_all);
        pause.setEnabled(running);
        pause.setAlpha(running ? 1f : 0.4f);
        Set<LocalDate> marked = new HashSet<>();
        for (Plan.Slot slot : slots) marked.add(slot.at.toLocalDate());
        WeekStrip.fill((LinearLayout) app.findViewById(R.id.scheduleWeek), start, selected, marked, day -> { select(day); show(); });

        LinearLayout list = app.findViewById(R.id.reminderList);
        list.removeAllViews();
        List<Plan.Slot> day = new ArrayList<>();
        for (Plan.Slot slot : slots) if (slot.at.toLocalDate().equals(selected)) day.add(slot);
        for (int i = 0; i < day.size(); i++) {
            Plan.Slot slot = day.get(i);
            list.addView(row(list, slot.reminder, slot.at.getHour(), slot.at.getMinute(), today, i == 0, i == day.size() - 1));
        }
        // Reminders with nothing planned this week still need their actions.
        List<Reminder> idle = new ArrayList<>(matching);
        for (Plan.Slot slot : slots) idle.remove(slot.reminder);
        if (!idle.isEmpty()) {
            TextView title = (TextView) app.getLayoutInflater().inflate(R.layout.row_heading, list, false);
            title.setText(R.string.not_this_week);
            list.addView(title);
            for (int i = 0; i < idle.size(); i++)
                list.addView(row(list, idle.get(i), idle.get(i).hour, idle.get(i).minute, today, i == 0, i == idle.size() - 1));
        }
        TextView empty = app.findViewById(R.id.emptyText);
        empty.setVisibility(list.getChildCount() == 0 ? View.VISIBLE : View.GONE);
        empty.setText(all.isEmpty() ? R.string.no_reminders : matching.isEmpty() ? R.string.no_match : R.string.nothing_today);
        Fonts.apply(app.findViewById(R.id.pageSchedule));
    }

    /** Every saved reminder and its state, whichever day is selected. */
    private void showAll(List<Reminder> reminders) {
        LinearLayout list = app.findViewById(R.id.allList);
        list.removeAllViews();
        for (Reminder r : reminders) {
            View item = app.getLayoutInflater().inflate(R.layout.row_entry, list, false);
            boolean active = r.enabled && r.consent;
            int state = r.done ? R.string.done : !active ? R.string.stopped : app.store.paused() ? R.string.paused : R.string.running;
            ((ImageView) item.findViewById(R.id.rowIcon)).setImageResource(r.bySms ? R.drawable.ic_chat : R.drawable.ic_mail);
            ((TextView) item.findViewById(R.id.rowTitle)).setText(r.title());
            ((TextView) item.findViewById(R.id.rowSubtitle)).setText(
                    LocalTime.of(r.hour, r.minute).format(DateTimeFormatter.ofPattern("hh:mm a", Locale.ENGLISH))
                    + " • " + app.repeatText(r.days) + " • " + app.getString(state));
            item.setOnClickListener(v -> app.openDetail(r.id));
            list.addView(item);
        }
        app.findViewById(R.id.allCard).setVisibility(reminders.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private View row(LinearLayout parent, Reminder r, int hour, int minute, LocalDate today, boolean first, boolean last) {
        ReminderStore store = app.store;
        boolean active = r.enabled && r.consent;
        String detail = app.channel(r) + " • " + r.recipient();
        if (r.dryRun) detail += " • " + app.getString(R.string.safety_dry);
        if (!active) detail += " • " + app.getString(r.done ? R.string.done : R.string.stopped);
        else if (store.paused()) detail += " • " + app.getString(R.string.paused);
        View row = TimelineRow.create(app, parent, r, hour, minute, detail,
                !active ? R.color.text_muted : store.paused() ? R.color.warning : R.color.primary, first, last);
        Gestures.swipe(row.findViewById(R.id.scheduleMain), () -> app.openDetail(r.id), () -> app.edit(r.id), () -> app.swipedAway(r.id));
        View main = row.findViewById(R.id.scheduleMain);
        main.setBackgroundResource(last ? 0 : R.drawable.bg_row_divider);
        float density = app.getResources().getDisplayMetrics().density;
        ((android.view.ViewGroup) main).getChildAt(0).getLayoutParams().height = Math.round(94 * density);
        View late = row.findViewById(R.id.scheduleSendMissed);
        boolean missed = active && !store.paused() && today.equals(r.missedDate) && !DailyReservation.used(today, store.reservedDate(r));
        late.setVisibility(missed ? View.VISIBLE : View.GONE);
        late.setOnClickListener(v -> app.confirmMissed(r.id));
        return row;
    }
}

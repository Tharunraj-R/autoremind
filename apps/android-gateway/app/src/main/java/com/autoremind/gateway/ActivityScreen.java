package com.autoremind.gateway;

import android.app.AlertDialog;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.TextView;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

/** Seven days of attempts: a chart, totals and a timeline. */
final class ActivityScreen {
    private static final int WEEKS = 8;
    private final MainActivity app;
    private int weeksAgo;
    /** 0 all, 1 sent, 2 pending, 3 failed. */
    private int filter;
    private static final int[] FILTERS = {R.id.filterAll, R.id.filterSent, R.id.filterPending, R.id.filterFailed};

    ActivityScreen(MainActivity app) {
        this.app = app;
        for (int i = 0; i < FILTERS.length; i++) {
            int which = i;
            Ui.click(app, FILTERS[i], () -> { filter = which; show(); });
        }
        app.findViewById(R.id.rangeButton).setOnClickListener(v -> {
            PopupMenu menu = new PopupMenu(app, v);
            for (int i = 0; i < WEEKS; i++) menu.getMenu().add(0, i, i, range(first(i)));
            menu.setOnMenuItemClickListener(item -> { weeksAgo = item.getItemId(); show(); return true; });
            menu.show();
        });
    }

    private static LocalDate first(int weeks) { return LocalDate.now(Scheduling.INDIA).minusDays(6 + 7L * weeks); }

    private static String range(LocalDate first) {
        LocalDate last = first.plusDays(6);
        String start = first.format(DateTimeFormatter.ofPattern(first.getMonth() == last.getMonth() ? "d" : "d MMM", Locale.getDefault()));
        return start + " – " + last.format(DateTimeFormatter.ofPattern("d MMM yyyy", Locale.getDefault()));
    }

    void show() {
        LocalDate first = first(weeksAgo);
        ActivityStats stats = ActivityStats.of(ActivityLog.parse(app.store.history()), first, 7);
        ((TextView) app.findViewById(R.id.rangeButton)).setText(app.getString(R.string.month_value, range(first)));
        String[] days = new String[7];
        for (int i = 0; i < 7; i++) days[i] = first.plusDays(i).format(DateTimeFormatter.ofPattern("EEE", Locale.getDefault()));
        ((BarChartView) app.findViewById(R.id.chart)).show(stats.perDay, days);
        ((TextView) app.findViewById(R.id.statSent)).setText(String.valueOf(stats.sent));
        ((TextView) app.findViewById(R.id.statPending)).setText(String.valueOf(stats.pending));
        ((TextView) app.findViewById(R.id.statFailed)).setText(String.valueOf(stats.failed));

        LinearLayout list = app.findViewById(R.id.activityList);
        list.removeAllViews();
        List<Reminder> reminders = app.store.all();
        List<ActivityLog.Entry> chosen = new java.util.ArrayList<>();
        for (ActivityLog.Entry entry : stats.entries) if (matches(entry.status)) chosen.add(entry);
        for (int i = 0; i < FILTERS.length; i++) app.findViewById(FILTERS[i]).setSelected(i == filter);
        for (int i = 0; i < chosen.size(); i++) {
            View row = row(list, chosen.get(i), reminders);
            // The line joining the dots stops at the last one.
            if (i == chosen.size() - 1) row.findViewById(R.id.timelineLine).setVisibility(View.GONE);
            list.addView(row);
        }
        app.findViewById(R.id.activityEmpty).setVisibility(chosen.isEmpty() ? View.VISIBLE : View.GONE);
        ActivityStats all = ActivityStats.of(ActivityLog.parse(app.store.history()), first(WEEKS - 1), 7 * WEEKS);
        int finished = all.sent + all.failed;
        ((TextView) app.findViewById(R.id.insightText)).setText(finished == 0 ? app.getString(R.string.insights_empty)
                : app.getString(R.string.insights, Math.round(100f * all.sent / finished), all.sent, all.failed));
        Fonts.apply(app.findViewById(R.id.pageActivity));
    }

    private boolean matches(ActivityLog.Status status) {
        if (filter == 1) return status == ActivityLog.Status.SENT || status == ActivityLog.Status.DELIVERED;
        if (filter == 2) return status == ActivityLog.Status.PENDING;
        return filter == 0 || status == ActivityLog.Status.FAILED;
    }

    private View row(LinearLayout parent, ActivityLog.Entry entry, List<Reminder> reminders) {
        View row = app.getLayoutInflater().inflate(R.layout.row_timeline, parent, false);
        boolean email = entry.label.endsWith(" (email)");
        String name = entry.label.replaceFirst(" \\((email|test)\\)$", "");
        Reminder match = null;
        for (Reminder r : reminders) if (r.title().equals(name)) match = r;
        ActivityLog.Status status = entry.status;
        int text = status == ActivityLog.Status.FAILED ? R.string.status_failed
                : status == ActivityLog.Status.PENDING ? R.string.status_pending
                : status == ActivityLog.Status.DELIVERED ? R.string.status_delivered
                : status == ActivityLog.Status.SENT ? (email ? R.string.status_emailed : R.string.status_accepted) : R.string.status_note;
        int color = app.getColor(status == ActivityLog.Status.FAILED ? R.color.error
                : status == ActivityLog.Status.PENDING ? R.color.warning
                : status == ActivityLog.Status.INFO ? R.color.text_muted : R.color.primary);
        TextView state = row.findViewById(R.id.timelineStatus);
        state.setText(text);
        state.setTextColor(color);
        row.findViewById(R.id.timelineDot).getBackground().mutate().setTint(color);
        ((TextView) row.findViewById(R.id.timelineTime)).setText(entry.time);
        String title = entry.label.isEmpty() ? app.getString(R.string.app_name) : entry.label;
        ((TextView) row.findViewById(R.id.timelineTitle)).setText(title);

        TextView to = row.findViewById(R.id.timelineTo);
        String address = match == null ? "" : email ? match.email : match.recipient();
        to.setVisibility(status == ActivityLog.Status.INFO || address.isEmpty() ? View.GONE : View.VISIBLE);
        to.setText(app.getString(R.string.preview_to, address));

        TextView detail = row.findViewById(R.id.timelineDetail);
        detail.setVisibility(status == ActivityLog.Status.FAILED || status == ActivityLog.Status.INFO ? View.VISIBLE : View.GONE);
        detail.setText(status == ActivityLog.Status.FAILED ? app.getString(R.string.reason, failure(entry)) : entry.detail);

        Reminder reminder = match;
        row.setOnClickListener(v -> details(entry, title, email ? reminder : null));
        return row;
    }

    private static String failure(ActivityLog.Entry entry) {
        for (String event : entry.events) {
            int gap = event.indexOf("  ");
            String state = gap < 0 ? event : event.substring(gap + 2);
            if (ActivityLog.statusOf(state) == ActivityLog.Status.FAILED) return state.replaceFirst("^Failed: ", "");
        }
        return entry.detail;
    }

    private void details(ActivityLog.Entry entry, String title, Reminder emailed) {
        StringBuilder text = new StringBuilder(entry.date).append("\n\n").append(String.join("\n", entry.events));
        for (Reminder r : app.store.all()) {
            if (r.title().equals(entry.label)) {
                text.append("\n\n").append(app.getString(R.string.current_message)).append('\n').append(r.message);
                break;
            }
        }
        AlertDialog.Builder dialog = new AlertDialog.Builder(app).setTitle(title).setMessage(text)
                .setPositiveButton(android.R.string.ok, null);
        // Offered only when the mail server definitely did not take today's email.
        LocalDate today = LocalDate.now(Scheduling.INDIA);
        if (emailed != null && entry.status == ActivityLog.Status.FAILED && today.equals(ActivityStats.date(entry))
                && app.store.emailRetry(emailed.id, emailed.email) != null)
            dialog.setNeutralButton(R.string.retry_email, (d, w) -> confirmRetry(emailed.id));
        dialog.show();
    }

    private void confirmRetry(int id) {
        Reminder r = app.store.get(id);
        if (r == null) return;
        new AlertDialog.Builder(app).setTitle(R.string.retry_email).setMessage(app.getString(R.string.retry_email_help, r.email))
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.retry_email, (d, w) -> {
                    Reminder latest = app.store.get(id);
                    if (latest == null || !Sender.retryEmail(app, app.store, latest, app::refresh))
                        Ui.toast(app, R.string.retry_not_possible);
                }).show();
    }
}

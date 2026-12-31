package com.autoremind.gateway;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Counts the send attempts of a run of days. */
final class ActivityStats {
    private static final DateTimeFormatter STORED = DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.ENGLISH);
    final int[] perDay;
    int sent, pending, failed;
    /** The entries inside the range, newest first, including plain notes. */
    final List<ActivityLog.Entry> entries = new ArrayList<>();

    private ActivityStats(int days) { perDay = new int[days]; }

    static ActivityStats of(List<ActivityLog.Entry> all, LocalDate first, int days) {
        ActivityStats stats = new ActivityStats(days);
        for (ActivityLog.Entry entry : all) {
            LocalDate date = date(entry);
            if (date == null || date.isBefore(first) || !date.isBefore(first.plusDays(days))) continue;
            stats.entries.add(entry);
            if (entry.status == ActivityLog.Status.INFO) continue;
            stats.perDay[(int) (date.toEpochDay() - first.toEpochDay())]++;
            if (entry.status == ActivityLog.Status.FAILED) stats.failed++;
            else if (entry.status == ActivityLog.Status.PENDING) stats.pending++;
            else stats.sent++;
        }
        return stats;
    }

    /** A spreadsheet file of the entries. Cells that could run as formulas are defused. */
    static String csv(List<ActivityLog.Entry> entries) {
        StringBuilder text = new StringBuilder("date,time,reminder,status,detail\r\n");
        for (ActivityLog.Entry e : entries) {
            text.append(cell(e.date)).append(',').append(cell(e.time)).append(',').append(cell(e.label)).append(',')
                    .append(cell(e.status.name().toLowerCase(Locale.ROOT))).append(',').append(cell(e.detail)).append("\r\n");
        }
        return text.toString();
    }

    private static String cell(String value) {
        if (!value.isEmpty() && "=+-@".indexOf(value.charAt(0)) >= 0) value = "'" + value;
        return "\"" + value.replace("\"", "\"\"") + "\"";
    }

    static LocalDate date(ActivityLog.Entry entry) {
        try { return LocalDate.parse(entry.date, STORED); }
        catch (DateTimeParseException unknown) { return null; }
    }
}

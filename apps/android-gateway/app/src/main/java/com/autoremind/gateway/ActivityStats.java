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

    static LocalDate date(ActivityLog.Entry entry) {
        try { return LocalDate.parse(entry.date, STORED); }
        catch (DateTimeParseException unknown) { return null; }
    }
}

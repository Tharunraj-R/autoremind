package com.autoremind.gateway;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;

public final class Scheduling {
    public static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");
    private Scheduling() { }
    public static ZonedDateTime nextOccurrence(Instant now, int hour, int minute, ZoneId zone) {
        ZonedDateTime local = now.atZone(zone);
        ZonedDateTime candidate = local.toLocalDate().atTime(hour, minute).atZone(zone);
        return candidate.isAfter(local) ? candidate : candidate.plusDays(1);
    }
    /** Every weekday; bit 0 is Monday and bit 6 is Sunday. */
    public static final int ALL_DAYS = 0x7F;

    public static boolean isSendDay(LocalDate day, int daysMask, LocalDate endDate, LocalDate skipDate) {
        if ((daysMask & (1 << (day.getDayOfWeek().getValue() - 1))) == 0) return false;
        if (endDate != null && day.isAfter(endDate)) return false;
        return !day.equals(skipDate);
    }

    /** The next Sunday 6:00 PM IST. */
    public static ZonedDateTime nextWeeklySummary(Instant now) {
        ZonedDateTime next = nextOccurrence(now, 18, 0, INDIA);
        while (next.getDayOfWeek() != java.time.DayOfWeek.SUNDAY) next = next.plusDays(1);
        return next;
    }

    private static final long LATE_LIMIT_MILLIS = 60 * 60_000L;

    /** True when an alarm arrives so long after its time that sending would surprise the user. */
    public static boolean tooLate(long armedAt, long now) { return armedAt > 0 && now - armedAt > LATE_LIMIT_MILLIS; }

    /** True when today's armed send has clearly passed without an attempt. */
    public static boolean missedToday(long armedAt, long now, LocalDate reservedDate) {
        if (armedAt <= 0 || now - armedAt <= DELIVERY_GRACE_MILLIS) return false;
        LocalDate today = Instant.ofEpochMilli(now).atZone(INDIA).toLocalDate();
        return Instant.ofEpochMilli(armedAt).atZone(INDIA).toLocalDate().equals(today) && !DailyReservation.used(today, reservedDate);
    }

    /** nextUnreserved, also passing over the user's quiet days. */
    public static ZonedDateTime nextOpen(Instant now, int hour, int minute, ZoneId zone, int daysMask, LocalDate endDate,
                                         LocalDate skipDate, LocalDate reservedDate, java.util.Set<LocalDate> quiet) {
        ZonedDateTime next = nextUnreserved(now, hour, minute, zone, daysMask, endDate, skipDate, reservedDate);
        while (next != null && quiet.contains(next.toLocalDate())) {
            next = nextUnreserved(next.toInstant(), hour, minute, zone, daysMask, endDate, skipDate, reservedDate);
        }
        return next;
    }

    private static final long DELIVERY_GRACE_MILLIS = 10 * 60_000L;

    /** False just after an alarm was due, so re-arming cannot replace a delayed one still on its way. */
    public static boolean safeToRearm(long armedAt, long now) {
        return armedAt > now || now - armedAt > DELIVERY_GRACE_MILLIS;
    }

    /** Like nextOccurrence, but never returns a date on or before the last attempt. */
    public static ZonedDateTime nextUnreserved(Instant now, int hour, int minute, ZoneId zone,
                                               int daysMask, LocalDate endDate, LocalDate skipDate, LocalDate reservedDate) {
        ZonedDateTime next = nextOccurrence(now, hour, minute, zone, daysMask, endDate, skipDate);
        while (next != null && DailyReservation.used(next.toLocalDate(), reservedDate)) {
            next = nextOccurrence(next.toInstant(), hour, minute, zone, daysMask, endDate, skipDate);
        }
        return next;
    }

    /** Next allowed send time, or null when no day is selected or the end date leaves none. */
    public static ZonedDateTime nextOccurrence(Instant now, int hour, int minute, ZoneId zone,
                                               int daysMask, LocalDate endDate, LocalDate skipDate) {
        LocalDate day = nextOccurrence(now, hour, minute, zone).toLocalDate();
        // Two weeks covers one skipped date on a once-a-week schedule.
        for (int i = 0; i < 15; i++, day = day.plusDays(1)) {
            if (isSendDay(day, daysMask, endDate, skipDate)) return day.atTime(hour, minute).atZone(zone);
        }
        return null;
    }
}

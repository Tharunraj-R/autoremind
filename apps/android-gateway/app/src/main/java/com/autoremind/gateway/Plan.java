package com.autoremind.gateway;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Function;

/** The sends that are planned on a range of days, for the calendar views. Schedules nothing itself. */
final class Plan {
    static final class Slot {
        final Reminder reminder;
        final ZonedDateTime at;
        private Slot(Reminder reminder, ZonedDateTime at) { this.reminder = reminder; this.at = at; }
    }
    private Plan() { }

    /** Future sends on the days first to last inclusive, earliest first. */
    static List<Slot> between(List<Reminder> reminders, Instant now, LocalDate first, LocalDate last,
                              Set<LocalDate> quiet, Function<Reminder, LocalDate> reserved) {
        LocalDate today = now.atZone(Scheduling.INDIA).toLocalDate();
        List<Slot> result = new ArrayList<>();
        for (Reminder r : reminders) {
            if (r.done) continue;
            // Counted from today so that a send limit also applies to later weeks.
            int left = r.maxSends > 0 && !r.sendLimitReached() ? r.maxSends - r.sentCount : Integer.MAX_VALUE;
            LocalDate used = reserved.apply(r);
            for (LocalDate day = today; !day.isAfter(last) && left > 0; day = day.plusDays(1)) {
                if (quiet.contains(day) || DailyReservation.used(day, used) || !Scheduling.isSendDay(day, r.days, r.endDate, r.skipDate)) continue;
                ZonedDateTime at = day.atTime(r.hour, r.minute).atZone(Scheduling.INDIA);
                if (!at.toInstant().isAfter(now)) continue;
                left--;
                if (!day.isBefore(first)) result.add(new Slot(r, at));
            }
        }
        result.sort(java.util.Comparator.comparing((Slot s) -> s.at.toInstant()).thenComparingInt(s -> s.reminder.id));
        return result;
    }
}

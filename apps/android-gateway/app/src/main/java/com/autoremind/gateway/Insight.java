package com.autoremind.gateway;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Screen facts worked out from saved state; no Android calls, so it is unit tested. */
final class Insight {
    enum Engine { OPERATIONAL, PAUSED, STOPPED, ATTENTION }
    private Insight() { }

    static Engine engine(boolean ready, boolean paused, int running) {
        if (!ready) return Engine.ATTENTION;
        if (paused) return Engine.PAUSED;
        return running > 0 ? Engine.OPERATIONAL : Engine.STOPPED;
    }

    /** "2d 3h", "2h 14m" or, in the last hour, "14m 05s". */
    static String countdown(long seconds) {
        long left = Math.max(0, seconds);
        if (left >= 86_400) return left / 86_400 + "d " + left % 86_400 / 3600 + "h";
        if (left >= 3600) return left / 3600 + "h " + left % 3600 / 60 + "m";
        return String.format(Locale.ENGLISH, "%dm %02ds", left / 60, left % 60);
    }

    /** What happened to one attempt, as far as the history shows. Times are empty when unknown. */
    static final class Journey {
        String date = "", sent = "", delivered = "", failed = "", reason = "";
        boolean dryRun;
    }

    /** The newest attempt on this date for a reminder's history label, or null when there is none. */
    static Journey journey(List<ActivityLog.Entry> entries, String title, String date) {
        for (ActivityLog.Entry entry : entries) {
            if (!entry.date.equals(date) || !(entry.label.equals(title) || entry.label.equals(title + " (email)"))) continue;
            Journey journey = new Journey();
            journey.date = date;
            // Oldest first, so the first report of each kind gives its time.
            List<String> events = new ArrayList<>(entry.events);
            java.util.Collections.reverse(events);
            for (String event : events) {
                int gap = event.indexOf("  ");
                if (gap < 0) continue;
                String time = event.substring(0, gap), state = event.substring(gap + 2);
                ActivityLog.Status status = ActivityLog.statusOf(state);
                if (state.startsWith("Dry run")) { journey.dryRun = true; journey.sent = time; }
                else if (status == ActivityLog.Status.FAILED) {
                    journey.failed = time;
                    journey.reason = state.replaceFirst("^Failed: ", "");
                } else if (status == ActivityLog.Status.DELIVERED) journey.delivered = time;
                else if (journey.sent.isEmpty() && (status == ActivityLog.Status.SENT || status == ActivityLog.Status.PENDING))
                    journey.sent = time;
            }
            if (journey.sent.isEmpty() && journey.delivered.isEmpty() && journey.failed.isEmpty()) continue;
            return journey;
        }
        return null;
    }
}

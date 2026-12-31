package com.autoremind.gateway;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Turns stored history lines into one Activity row per reminder per day. */
public final class ActivityLog {
    /** Ordered so that a later, stronger report replaces a weaker one. */
    public enum Status { INFO, PENDING, SENT, DELIVERED, FAILED }

    public static final class Entry {
        public final String date, time, label, detail;
        public Status status;
        /** Every stored report for this row, newest first. */
        public final List<String> events = new ArrayList<>();
        private Entry(String date, String time, String label, Status status, String detail) {
            this.date = date; this.time = time; this.label = label; this.status = status; this.detail = detail;
            events.add(time + "  " + detail);
        }
    }
    private ActivityLog() { }

    /** Input and output are newest first. Lines from version 1 have no label. */
    public static List<Entry> parse(String history) {
        Map<String, Entry> sends = new LinkedHashMap<>();
        List<Entry> result = new ArrayList<>();
        for (String line : history.split("\\n")) {
            // Converted version 1 lines read "date | · state".
            String[] parts = line.replace(" | · ", " · ").split(" (?:·|\\|) ", 3);
            if (parts.length < 2) continue;
            String stamp = parts[0];
            int comma = stamp.lastIndexOf(", ");
            String date = comma < 0 ? stamp : stamp.substring(0, comma), time = comma < 0 ? "" : stamp.substring(comma + 2);
            String label = parts.length == 3 ? parts[1] : "", state = parts[parts.length - 1];
            Status status = statusOf(state);
            if (status == Status.INFO) {
                result.add(new Entry(date, time, label, status, state));
                continue;
            }
            String key = date + "|" + label;
            Entry known = sends.get(key);
            if (known == null) {
                known = new Entry(date, time, label, status, state);
                sends.put(key, known);
                result.add(known);
            } else {
                known.events.add(time + "  " + state);
                if (status.ordinal() > known.status.ordinal()) known.status = status;
            }
        }
        return result;
    }

    static Status statusOf(String state) {
        if (state.startsWith("Carrier submission failed") || state.startsWith("Failed:") || state.startsWith("Test SMS failed")) return Status.FAILED;
        if (state.equals("Delivery report: delivered")) return Status.DELIVERED;
        if (state.equals("Email sent") || state.startsWith("Carrier accepted") || state.startsWith("Delivery pending")) return Status.SENT;
        if (state.startsWith("Handed to Android") || state.startsWith("Test SMS handed")) return Status.PENDING;
        return Status.INFO;
    }
}

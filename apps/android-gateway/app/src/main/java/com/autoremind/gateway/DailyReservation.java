package com.autoremind.gateway;

import java.time.LocalDate;

public final class DailyReservation {
    public interface Store { String read(); boolean write(String date); }
    private final Store store;
    public DailyReservation(Store store) { this.store = store; }
    /** A day on or before the last attempt is used up, so turning the date back cannot send again. */
    static boolean used(LocalDate day, LocalDate last) { return last != null && !day.isAfter(last); }

    public synchronized boolean reserve(LocalDate day) {
        String last = store.read();
        if (!last.isEmpty() && used(day, LocalDate.parse(last))) return false;
        return store.write(day.toString());
    }
}

package com.autoremind.gateway;

import java.time.LocalDate;

public final class DailyReservation {
    public interface Store { String read(); boolean write(String date); }
    private final Store store;
    public DailyReservation(Store store) { this.store = store; }
    public synchronized boolean reserve(LocalDate day) {
        String key = day.toString();
        if (key.equals(store.read())) return false;
        return store.write(key);
    }
}

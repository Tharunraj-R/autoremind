package com.autoremind.gateway;

import android.content.Context;
import android.content.SharedPreferences;
import android.annotation.SuppressLint;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

public final class ReminderPreferences {
    private static final String FILE = "reminder_settings";
    private final SharedPreferences prefs;
    public ReminderPreferences(Context context) { prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE); }
    public boolean enabled() { return prefs.getBoolean("enabled", false); }
    public boolean consent() { return prefs.getBoolean("consent", false); }
    public String recipient() { return prefs.getString("recipient", ""); }
    public String message() { return prefs.getString("message", "dai subscription cancel pannu da time mudiya podhu apro 11000 gali"); }
    public int hour() { return prefs.getInt("hour", 9); }
    public int minute() { return prefs.getInt("minute", 0); }
    public int subscriptionId() { return prefs.getInt("subscription", -1); }
    public boolean save(String phone, String msg, int h, int m, boolean hasConsent, int sim) {
        return prefs.edit().putString("recipient", phone.trim()).putString("message", msg.trim()).putInt("hour", h).putInt("minute", m).putBoolean("consent", hasConsent).putInt("subscription", sim).commit();
    }
    public boolean setEnabled(boolean value) { return prefs.edit().putBoolean("enabled", value).commit(); }
    public boolean setConsent(boolean value) { return prefs.edit().putBoolean("consent", value).commit(); }
    public boolean reservedToday(ZoneId zone) {
        return ZonedDateTime.now(zone).toLocalDate().toString().equals(prefs.getString("reserved_date", ""));
    }
    @SuppressLint("ApplySharedPref")
    public void clearReservationToday() { prefs.edit().remove("reserved_date").commit(); }
    public boolean reserveToday(ZoneId zone) {
        synchronized (prefs) {
            return new DailyReservation(new DailyReservation.Store() {
                @Override public String read() { return prefs.getString("reserved_date", ""); }
                @Override public boolean write(String date) { return prefs.edit().putString("reserved_date", date).commit(); }
            }).reserve(ZonedDateTime.now(zone).toLocalDate());
        }
    }
    public String nextTime() {
        return Scheduling.nextOccurrence(Instant.now(), hour(), minute(), Scheduling.INDIA)
                .format(DateTimeFormatter.ofPattern("EEE, dd MMM yyyy 'at' hh:mm a 'IST'", Locale.ENGLISH));
    }
    public void addResult(String state) {
        String old = prefs.getString("history", "");
        String timestamp = ZonedDateTime.now(Scheduling.INDIA).format(DateTimeFormatter.ofPattern("dd MMM yyyy, hh:mm a", Locale.ENGLISH));
        String line = timestamp + " · " + state;
        String next = (line + (old.isEmpty() ? "" : "\n" + old));
        if (next.length() > 3000) next = next.substring(0, 3000);
        if (state.startsWith("Carrier accepted") || state.startsWith("Delivery ")) {
            prefs.edit().putString("history", next).apply();
        } else {
            SharedPreferences.Editor editor = prefs.edit().putString("history", next);
            if (state.equals("Handed to Android SMS API") || state.equals("Test SMS handed to Android API")) {
                editor.putInt("success_count", prefs.getInt("success_count", 0) + 1);
            } else if (state.startsWith("Carrier submission failed") || state.startsWith("Failed:") || state.startsWith("Test SMS failed:")) {
                editor.putInt("failure_count", prefs.getInt("failure_count", 0) + 1);
            }
            editor.apply();
        }
    }
    public String history() {
        String stored = prefs.getString("history", "");
        StringBuilder display = new StringBuilder();
        DateTimeFormatter formatter = DateTimeFormatter.ofPattern("dd MMM yyyy, hh:mm a", Locale.ENGLISH);
        for (String line : stored.split("\\n")) {
            if (display.length() > 0) display.append('\n');
            if (line.length() > 20 && line.charAt(4) == '-' && line.charAt(10) == 'T') {
                int end = line.indexOf('Z');
                if (end > 0) {
                    try {
                        String remainder = line.substring(end + 1).replaceFirst("^.*?\\s", " | ");
                        line = Instant.parse(line.substring(0, end + 1)).atZone(Scheduling.INDIA).format(formatter) + remainder;
                    } catch (java.time.DateTimeException ignored) { }
                }
            }
            display.append(line);
        }
        return display.toString();
    }
    public int successCount() { return prefs.getInt("success_count", 0); }
    public int failureCount() { return prefs.getInt("failure_count", 0); }
}

package com.autoremind.gateway;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * The backup file: reminders, subscriptions and the dates each number was last attempted.
 * Restored reminders come back stopped and without consent, so nothing sends until confirmed again.
 */
public final class Backup {
    private static final String FORMAT = "autoremind-backup";
    public final List<Reminder> reminders = new ArrayList<>();
    public final List<Subscription> subscriptions = new ArrayList<>();
    public final List<LocalDate> quietDays = new ArrayList<>();
    /** Reservation key to date. */
    public final Map<String, LocalDate> reservations = new LinkedHashMap<>();

    public String export() {
        try {
            JSONArray r = new JSONArray(), s = new JSONArray();
            for (Reminder item : reminders) r.put(item.toJson());
            for (Subscription item : subscriptions) s.put(item.toJson());
            JSONObject days = new JSONObject();
            for (Map.Entry<String, LocalDate> e : reservations.entrySet()) days.put(e.getKey(), e.getValue().toString());
            JSONArray quiet = new JSONArray();
            for (LocalDate day : quietDays) quiet.put(day.toString());
            return new JSONObject().put("format", FORMAT).put("version", 1).put("quiet", quiet)
                    .put("reminders", r).put("subscriptions", s).put("reservations", days).toString(2);
        } catch (JSONException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    /** Throws IllegalArgumentException for anything that is not a complete, valid backup. */
    public static Backup parse(String text) {
        try {
            JSONObject root = new JSONObject(text);
            if (!FORMAT.equals(root.getString("format")) || root.getInt("version") != 1) throw new IllegalArgumentException("Not a backup");
            Backup backup = new Backup();
            JSONArray r = root.getJSONArray("reminders"), s = root.getJSONArray("subscriptions");
            if (r.length() > Reminder.MAX_REMINDERS || s.length() > 200) throw new IllegalArgumentException("Too many entries");
            for (int i = 0; i < r.length(); i++) {
                Reminder item = Reminder.fromJson(r.getJSONObject(i));
                boolean addressed = item.bySms ? Validation.isPhoneValid(item.phone) : SmtpClient.isAddress(item.email);
                if (!addressed || item.hour < 0 || item.hour > 23 || item.minute < 0 || item.minute > 59)
                    throw new IllegalArgumentException("Invalid reminder");
                item.id = i + 1;
                item.enabled = false;
                item.consent = false;
                item.armedAt = 0;
                item.missedDate = null;
                item.sim = -1; // SIM ids differ between phones.
                backup.reminders.add(item);
            }
            for (int i = 0; i < s.length(); i++) backup.subscriptions.add(Subscription.fromJson(s.getJSONObject(i)));
            JSONArray quiet = root.optJSONArray("quiet");
            if (quiet != null) for (int i = 0; i < quiet.length(); i++) backup.quietDays.add(LocalDate.parse(quiet.getString(i)));
            JSONObject days = root.getJSONObject("reservations");
            for (java.util.Iterator<String> keys = days.keys(); keys.hasNext(); ) {
                String key = keys.next();
                if (key.startsWith("reserved_")) backup.reservations.put(key, LocalDate.parse(days.getString(key)));
            }
            return backup;
        } catch (JSONException | DateTimeParseException invalid) {
            throw new IllegalArgumentException("Not a valid backup", invalid);
        }
    }
}

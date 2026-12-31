package com.autoremind.gateway;

import android.content.Context;
import android.content.SharedPreferences;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONException;

/** App-private storage for reminders, subscriptions, daily reservations and history. */
public final class ReminderStore {
    private static final String FILE = "reminder_settings";
    private final SharedPreferences prefs;

    public ReminderStore(Context context) {
        prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE);
        migrate();
    }

    /** Carries the old single reminder and today's duplicate protection into the new layout. */
    private void migrate() {
        if (prefs.contains("reminders")) return;
        Reminder old = Reminder.fromLegacy(prefs.getAll());
        JSONArray list = new JSONArray();
        SharedPreferences.Editor editor = prefs.edit();
        if (old != null) {
            list.put(old.toJson());
            String reserved = prefs.getString("reserved_date", "");
            if (!reserved.isEmpty()) editor.putString(reservationKey(old.phone), reserved);
        }
        editor.putString("reminders", list.toString()).commit();
    }

    public List<Reminder> all() {
        List<Reminder> result = new ArrayList<>();
        try {
            JSONArray list = new JSONArray(prefs.getString("reminders", "[]"));
            for (int i = 0; i < list.length(); i++) result.add(Reminder.fromJson(list.getJSONObject(i)));
        } catch (JSONException corrupt) {
            // Fail closed: an unreadable list sends nothing.
            result.clear();
        }
        return result;
    }

    public Reminder get(int id) {
        for (Reminder r : all()) if (r.id == id) return r;
        return null;
    }

    /** Inserts when id is 0, otherwise replaces. Returns false if the write failed or the list is full. */
    public boolean save(Reminder reminder) {
        List<Reminder> list = all();
        int index = -1, highest = 0;
        for (int i = 0; i < list.size(); i++) {
            highest = Math.max(highest, list.get(i).id);
            if (list.get(i).id == reminder.id) index = i;
        }
        if (index >= 0) list.set(index, reminder);
        else {
            if (list.size() >= Reminder.MAX_REMINDERS) return false;
            reminder.id = highest + 1;
            list.add(reminder);
        }
        return write(list);
    }

    public boolean delete(int id) {
        List<Reminder> list = all();
        list.removeIf(r -> r.id == id);
        return write(list);
    }

    private boolean write(List<Reminder> list) {
        JSONArray json = new JSONArray();
        for (Reminder r : list) json.put(r.toJson());
        return prefs.edit().putString("reminders", json.toString()).commit();
    }

    public boolean paused() { return prefs.getBoolean("paused", false); }
    public boolean setPaused(boolean value) { return prefs.edit().putBoolean("paused", value).commit(); }

    /** Reservations follow the number, so no second reminder can text it again the same day. */
    static String reservationKey(String phone) { return "reserved_" + PhoneNumbers.key(phone); }

    public LocalDate reservedDate(String phone) {
        // Version 3.0 stored all digits; take whichever record is later.
        LocalDate latest = null;
        for (String key : new String[]{reservationKey(phone), "reserved_" + phone.replaceAll("\\D", "")}) {
            String stored = prefs.getString(key, "");
            if (!stored.isEmpty() && (latest == null || LocalDate.parse(stored).isAfter(latest))) latest = LocalDate.parse(stored);
        }
        return latest;
    }

    /** The last day this reminder's channel was used: the number for SMS, else the address. */
    public LocalDate reservedDate(Reminder r) {
        if (r.bySms) return reservedDate(r.phone);
        String stored = prefs.getString("reserved_mail_" + r.email.toLowerCase(Locale.ROOT), "");
        return stored.isEmpty() ? null : LocalDate.parse(stored);
    }

    public boolean reserveToday(String phone) {
        String key = reservationKey(phone);
        if (DailyReservation.used(LocalDate.now(Scheduling.INDIA), reservedDate(phone))) return false;
        return new DailyReservation(new DailyReservation.Store() {
            @Override public String read() { return prefs.getString(key, ""); }
            @Override public boolean write(String date) { return prefs.edit().putString(key, date).commit(); }
        }).reserve(LocalDate.now(Scheduling.INDIA));
    }

    public List<Subscription> subscriptions() {
        List<Subscription> result = new ArrayList<>();
        try {
            JSONArray list = new JSONArray(prefs.getString("subscriptions", "[]"));
            for (int i = 0; i < list.length(); i++) result.add(Subscription.fromJson(list.getJSONObject(i)));
        } catch (JSONException corrupt) {
            result.clear();
        }
        return result;
    }

    /** Inserts when id is 0, replaces otherwise. */
    public void saveSubscription(Subscription item) {
        List<Subscription> list = subscriptions();
        int index = -1, highest = 0;
        for (int i = 0; i < list.size(); i++) {
            highest = Math.max(highest, list.get(i).id);
            if (list.get(i).id == item.id) index = i;
        }
        if (index >= 0) list.set(index, item);
        else { item.id = highest + 1; list.add(item); }
        writeSubscriptions(list);
    }

    public void deleteSubscription(int id) {
        List<Subscription> list = subscriptions();
        list.removeIf(s -> s.id == id);
        writeSubscriptions(list);
    }

    private void writeSubscriptions(List<Subscription> list) {
        JSONArray json = new JSONArray();
        for (Subscription s : list) json.put(s.toJson());
        prefs.edit().putString("subscriptions", json.toString()).commit();
    }

    public String ownerName() { return prefs.getString("owner_name", ""); }
    public void setOwnerName(String name) { prefs.edit().putString("owner_name", name).commit(); }
    public boolean signMessages() { return prefs.getBoolean("sign_messages", false); }
    public void setSignMessages(boolean value) { prefs.edit().putBoolean("sign_messages", value).commit(); }
    /** The text as it will be sent, with the owner's name added when that is switched on. */
    public String sign(String text) { return signed(text, signMessages() ? ownerName() : ""); }
    static String signed(String text, String owner) { return owner.isEmpty() ? text : text + " - " + owner; }

    public int defaultSim() { return prefs.getInt("default_sim", -1); }
    public String defaultSimLabel() { return prefs.getString("default_sim_label", ""); }
    public void setDefaultSim(int id, String label) {
        prefs.edit().putInt("default_sim", id).putString("default_sim_label", id < 0 ? "" : label).commit();
    }

    /** One automatic email per address per day, however many reminders use it. */
    boolean reserveEmailToday(String address) {
        String key = "reserved_mail_" + address.toLowerCase(Locale.ROOT);
        return new DailyReservation(new DailyReservation.Store() {
            @Override public String read() { return prefs.getString(key, ""); }
            @Override public boolean write(String date) { return prefs.edit().putString(key, date).commit(); }
        }).reserve(LocalDate.now(Scheduling.INDIA));
    }

    /** Undone only when the server definitely did not take the email. */
    void releaseEmail(String address) {
        // Today opens up again; earlier days stay used.
        prefs.edit().putString("reserved_mail_" + address.toLowerCase(Locale.ROOT),
                LocalDate.now(Scheduling.INDIA).minusDays(1).toString()).commit();
    }

    /** The text of today's refused email, or null when there is nothing to send again. */
    String emailRetry(int id, String address) {
        String today = LocalDate.now(Scheduling.INDIA) + "\n" + address + "\n";
        String stored = prefs.getString("retry_mail_" + id, "");
        return stored.startsWith(today) ? stored.substring(today.length()) : null;
    }
    void setEmailRetry(int id, String address, String message) {
        prefs.edit().putString("retry_mail_" + id, LocalDate.now(Scheduling.INDIA) + "\n" + address + "\n" + message).commit();
    }
    void clearEmailRetry(int id) { prefs.edit().remove("retry_mail_" + id).commit(); }

    public boolean deliveryCheck() { return prefs.getBoolean("delivery_check", true); }
    public void setDeliveryCheck(boolean value) { prefs.edit().putBoolean("delivery_check", value).commit(); }
    String deliveredDate(int id) { return prefs.getString("delivered_" + id, ""); }
    void markDelivered(int id) { prefs.edit().putString("delivered_" + id, LocalDate.now(Scheduling.INDIA).toString()).commit(); }
    public boolean weeklySummary() { return prefs.getBoolean("weekly_summary", true); }
    public void setWeeklySummary(boolean value) { prefs.edit().putBoolean("weekly_summary", value).commit(); }

    public java.util.TreeSet<LocalDate> quietDays() {
        java.util.TreeSet<LocalDate> days = new java.util.TreeSet<>();
        for (String text : prefs.getString("quiet_days", "").split(",")) if (!text.isEmpty()) days.add(LocalDate.parse(text));
        return days;
    }
    /** Past dates are dropped as the list is saved. */
    public void setQuietDays(java.util.Set<LocalDate> days) {
        LocalDate today = LocalDate.now(Scheduling.INDIA);
        StringBuilder text = new StringBuilder();
        for (LocalDate day : days) if (!day.isBefore(today)) text.append(text.length() == 0 ? "" : ",").append(day);
        prefs.edit().putString("quiet_days", text.toString()).commit();
    }
    public boolean lockEnabled() { return prefs.getBoolean("app_lock", false); }
    public void setLockEnabled(boolean value) { prefs.edit().putBoolean("app_lock", value).commit(); }
    public int smsLimit() { return prefs.getInt("sms_limit", 0); }
    public void setSmsLimit(int limit) { prefs.edit().putInt("sms_limit", limit).commit(); }
    public int smsUsedThisMonth() { return prefs.getInt(monthKey(), 0); }
    public void addSmsUsed(int parts) { prefs.edit().putInt(monthKey(), smsUsedThisMonth() + parts).commit(); }
    private static String monthKey() { return "sms_" + java.time.YearMonth.now(Scheduling.INDIA); }

    public Backup backup() {
        Backup backup = new Backup();
        backup.reminders.addAll(all());
        backup.subscriptions.addAll(subscriptions());
        backup.quietDays.addAll(quietDays());
        for (java.util.Map.Entry<String, ?> e : prefs.getAll().entrySet()) {
            if (e.getKey().startsWith("reserved_") && !e.getKey().equals("reserved_date") && e.getValue() instanceof String)
                backup.reservations.put(e.getKey(), LocalDate.parse((String) e.getValue()));
        }
        return backup;
    }

    /** Replaces reminders and subscriptions. Duplicate protection is only ever moved later. */
    public boolean restore(Backup backup) {
        SharedPreferences.Editor editor = prefs.edit();
        for (java.util.Map.Entry<String, LocalDate> e : backup.reservations.entrySet()) {
            String current = prefs.getString(e.getKey(), "");
            if (current.isEmpty() || LocalDate.parse(current).isBefore(e.getValue())) editor.putString(e.getKey(), e.getValue().toString());
        }
        editor.commit();
        writeSubscriptions(backup.subscriptions);
        java.util.TreeSet<LocalDate> quiet = quietDays();
        quiet.addAll(backup.quietDays);
        setQuietDays(quiet);
        return write(backup.reminders);
    }

    public void addResult(String label, String state) {
        String old = prefs.getString("history", "");
        String timestamp = ZonedDateTime.now(Scheduling.INDIA).format(DateTimeFormatter.ofPattern("dd MMM yyyy, hh:mm a", Locale.ENGLISH));
        String next = timestamp + " · " + (label.isEmpty() ? "" : label + " · ") + state + (old.isEmpty() ? "" : "\n" + old);
        // Room for several weeks of the Activity chart; cut at a line end.
        if (next.length() > 40_000) next = next.substring(0, next.lastIndexOf('\n', 40_000));
        SharedPreferences.Editor editor = prefs.edit().putString("history", next);
        if (state.equals("Handed to Android SMS API") || state.equals("Test SMS handed to Android API")) {
            editor.putInt("success_count", successCount() + 1);
        } else if (state.startsWith("Carrier submission failed") || state.startsWith("Failed:") || state.startsWith("Test SMS failed:")) {
            editor.putInt("failure_count", failureCount() + 1);
        }
        editor.apply();
    }

    /** Newest first. Lines stored by early versions start with an ISO instant and are reformatted. */
    public String history() {
        DateTimeFormatter formatter = DateTimeFormatter.ofPattern("dd MMM yyyy, hh:mm a", Locale.ENGLISH);
        StringBuilder display = new StringBuilder();
        for (String line : prefs.getString("history", "").split("\\n")) {
            if (display.length() > 0) display.append('\n');
            int end = line.indexOf('Z');
            if (line.length() > 20 && line.charAt(4) == '-' && line.charAt(10) == 'T' && end > 0) {
                try {
                    line = Instant.parse(line.substring(0, end + 1)).atZone(Scheduling.INDIA).format(formatter)
                            + line.substring(end + 1).replaceFirst("^.*?\\s", " | ");
                } catch (java.time.DateTimeException ignored) { }
            }
            display.append(line);
        }
        return display.toString();
    }
    public void clearHistory() { prefs.edit().remove("history").apply(); }
    public int successCount() { return prefs.getInt("success_count", 0); }
    public int failureCount() { return prefs.getInt("failure_count", 0); }
}

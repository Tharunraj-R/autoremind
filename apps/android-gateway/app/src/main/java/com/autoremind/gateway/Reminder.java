package com.autoremind.gateway;

import java.time.LocalDate;
import java.util.Map;
import org.json.JSONException;
import org.json.JSONObject;

/** One recipient with their own message, schedule and consent. */
public final class Reminder {
    public static final int MAX_REMINDERS = 10;
    /** Day masks offered as repeat choices; bit 0 is Monday. */
    public static final int WEEKDAYS = 0x1F, WEEKENDS = 0x60;
    public static final String DEFAULT_MESSAGE = "dai subscription cancel pannu da time mudiya podhu apro 11000 gali";

    public int id;
    public String name = "", phone = "", message = DEFAULT_MESSAGE;
    public int hour = 9, minute = 0, days = Scheduling.ALL_DAYS, sim = -1;
    public LocalDate endDate, skipDate;
    public boolean consent, enabled, done;
    public long armedAt;
    /** Extra messages, one per line, used in turn after the main one. */
    public String variants = "";
    /** Optional address that is emailed at the same time as the SMS. */
    public String email = "";
    /** Stop after this many sends; zero means no limit. */
    public int maxSends, sentCount;
    /** The day a send was missed and is waiting for the user's decision. */
    public LocalDate missedDate;
    /** Safety mode: the schedule runs and is logged, but no SMS or email leaves the phone. */
    public boolean dryRun;
    /** False for a reminder that only emails. Email is on whenever an address is set. */
    public boolean bySms = true;

    public java.util.List<String> messages() {
        java.util.List<String> all = new java.util.ArrayList<>();
        all.add(message);
        for (String line : variants.split("\\n")) if (!line.trim().isEmpty()) all.add(line.trim());
        return all;
    }

    public String messageFor(int count) {
        java.util.List<String> all = messages();
        return all.get(Math.floorMod(count, all.size()));
    }

    public boolean sendLimitReached() { return maxSends > 0 && sentCount >= maxSends; }

    /** Last four digits only, for lists and notifications. */
    public String maskedPhone() {
        String digits = phone.trim();
        return digits.length() < 4 ? "" : "•••• " + digits.substring(digits.length() - 4);
    }

    public String title() { return !name.trim().isEmpty() ? name.trim() : bySms ? maskedPhone() : email; }

    /** Where it goes, for lists. */
    public String recipient() { return bySms ? phone : email; }

    public JSONObject toJson() {
        try {
            return new JSONObject().put("id", id).put("name", name).put("phone", phone).put("message", message)
                    .put("hour", hour).put("minute", minute).put("days", days).put("sim", sim)
                    .put("endDate", text(endDate)).put("skipDate", text(skipDate))
                    .put("consent", consent).put("enabled", enabled).put("done", done).put("armedAt", armedAt)
                    .put("email", email).put("variants", variants).put("maxSends", maxSends).put("sentCount", sentCount).put("missedDate", text(missedDate)).put("dryRun", dryRun).put("sms", bySms);
        } catch (JSONException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    public static Reminder fromJson(JSONObject json) {
        Reminder r = new Reminder();
        r.id = json.optInt("id"); r.name = json.optString("name"); r.phone = json.optString("phone");
        r.message = json.optString("message", DEFAULT_MESSAGE);
        r.hour = json.optInt("hour", 9); r.minute = json.optInt("minute"); r.days = json.optInt("days", Scheduling.ALL_DAYS);
        r.sim = json.optInt("sim", -1);
        r.endDate = date(json.optString("endDate")); r.skipDate = date(json.optString("skipDate"));
        r.consent = json.optBoolean("consent"); r.enabled = json.optBoolean("enabled"); r.done = json.optBoolean("done");
        r.armedAt = json.optLong("armedAt");
        r.email = json.optString("email"); r.variants = json.optString("variants"); r.maxSends = json.optInt("maxSends"); r.sentCount = json.optInt("sentCount");
        r.missedDate = date(json.optString("missedDate"));
        r.dryRun = json.optBoolean("dryRun");
        r.bySms = json.optBoolean("sms", true);
        return r;
    }

    /** The single reminder of version 2.1 and earlier, or null when nothing was ever saved. */
    public static Reminder fromLegacy(Map<String, ?> old) {
        Object phone = old.get("recipient");
        if (!(phone instanceof String) || ((String) phone).isEmpty()) return null;
        Reminder r = new Reminder();
        r.id = 1;
        r.phone = (String) phone;
        r.message = string(old, "message", DEFAULT_MESSAGE);
        r.hour = number(old, "hour", 9); r.minute = number(old, "minute", 0);
        r.days = number(old, "days", Scheduling.ALL_DAYS); r.sim = number(old, "subscription", -1);
        r.endDate = date(string(old, "end_date", "")); r.skipDate = date(string(old, "skip_date", ""));
        r.consent = Boolean.TRUE.equals(old.get("consent"));
        r.enabled = Boolean.TRUE.equals(old.get("enabled"));
        return r;
    }

    private static String string(Map<String, ?> map, String key, String fallback) {
        Object value = map.get(key);
        return value instanceof String ? (String) value : fallback;
    }
    private static int number(Map<String, ?> map, String key, int fallback) {
        Object value = map.get(key);
        return value instanceof Integer ? (Integer) value : fallback;
    }
    private static String text(LocalDate day) { return day == null ? "" : day.toString(); }
    private static LocalDate date(String text) { return text == null || text.isEmpty() ? null : LocalDate.parse(text); }
}

package com.autoremind.gateway;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import org.json.JSONException;
import org.json.JSONObject;

/** A subscription to watch. Renewal alerts stay on this phone and send no SMS. */
public final class Subscription {
    public int id;
    public String name = "", amount = "";
    public LocalDate renewal;
    /** Months between renewals: 0 for once, 1 monthly, 12 yearly. */
    public int cycleMonths = 1;
    public int notifyDays = 3;

    /** The renewal date on or after today; a one-off date is returned unchanged. */
    public LocalDate upcoming(LocalDate today) {
        LocalDate day = renewal;
        // Counted from the first date so that the 31st does not drift to the 28th.
        for (int k = 1; cycleMonths > 0 && day.isBefore(today); k++) day = renewal.plusMonths((long) k * cycleMonths);
        return day;
    }

    public long daysLeft(LocalDate today) { return ChronoUnit.DAYS.between(today, upcoming(today)); }

    public boolean due(LocalDate today) {
        long left = daysLeft(today);
        return left >= 0 && left <= notifyDays;
    }

    /** The amount as a monthly figure; zero for one-off items or an amount without a number. */
    public BigDecimal monthlyCost() {
        java.util.regex.Matcher number = java.util.regex.Pattern.compile("\\d+(\\.\\d+)?").matcher(amount.replace(",", ""));
        if (cycleMonths <= 0 || !number.find()) return BigDecimal.ZERO;
        return new BigDecimal(number.group()).divide(BigDecimal.valueOf(cycleMonths), 2, RoundingMode.HALF_UP);
    }

    public JSONObject toJson() {
        try {
            return new JSONObject().put("id", id).put("name", name).put("amount", amount)
                    .put("renewal", renewal.toString()).put("cycle", cycleMonths).put("notify", notifyDays);
        } catch (JSONException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    public static Subscription fromJson(JSONObject json) throws JSONException {
        Subscription s = new Subscription();
        s.id = json.getInt("id"); s.name = json.optString("name"); s.amount = json.optString("amount");
        s.renewal = LocalDate.parse(json.getString("renewal"));
        s.cycleMonths = json.optInt("cycle", 1); s.notifyDays = json.optInt("notify", 3);
        return s;
    }
}

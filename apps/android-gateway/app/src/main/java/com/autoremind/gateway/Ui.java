package com.autoremind.gateway;

import android.app.Activity;
import android.widget.Toast;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** Small helpers shared by the screens. */
final class Ui {
    private Ui() { }
    static DateTimeFormatter date() { return DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.getDefault()); }
    static DateTimeFormatter when() { return DateTimeFormatter.ofPattern("EEE, dd MMM · hh:mm a 'IST'", Locale.getDefault()); }
    static void click(Activity activity, int id, Runnable action) { activity.findViewById(id).setOnClickListener(v -> action.run()); }
    static void toast(Activity activity, int text) { Toast.makeText(activity, text, Toast.LENGTH_LONG).show(); }

    /** The first reason this reminder cannot send, as a string resource, or 0 when it is complete. */
    static int contentProblem(Reminder r) {
        java.time.LocalDate today = java.time.LocalDate.now(Scheduling.INDIA);
        if (r.bySms && !Validation.isPhoneValid(r.phone)) return R.string.need_phone;
        if (!r.bySms && r.email.isEmpty()) return R.string.need_email;
        for (String message : r.messages()) {
            if (!Validation.isMessageValid(MessageTemplate.render(message, today, r.endDate))) return R.string.need_message;
            if (MessageTemplate.needsEndDate(message) && r.endDate == null) return R.string.need_end_date;
        }
        if (r.days == 0) return R.string.need_day;
        if (!r.email.isEmpty() && !SmtpClient.isAddress(r.email)) return R.string.need_email;
        if (!r.consent) return R.string.need_consent;
        return 0;
    }
}

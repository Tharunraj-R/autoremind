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

    /** A button label with its icon beside it, centred together rather than pinned to the edge. */
    static void iconText(android.widget.TextView view, int icon, int label) { labelled(view, icon, label, false); }

    /** The same, with the icon after the label. */
    static void textIcon(android.widget.TextView view, int label, int icon) { labelled(view, icon, label, true); }

    private static void labelled(android.widget.TextView view, int icon, int label, boolean trailing) {
        android.graphics.drawable.Drawable drawable = view.getContext().getDrawable(icon).mutate();
        int size = Math.round(view.getTextSize() * 1.3f);
        drawable.setBounds(0, 0, size, size);
        drawable.setTint(view.getCurrentTextColor());
        String words = view.getContext().getString(label);
        android.text.SpannableString text = new android.text.SpannableString(trailing ? words + "    " : "    " + words);
        int at = trailing ? text.length() - 1 : 0;
        text.setSpan(new android.text.style.ImageSpan(drawable) {
            @Override public void draw(android.graphics.Canvas canvas, CharSequence t, int start, int end, float x,
                                       int top, int y, int bottom, android.graphics.Paint paint) {
                android.graphics.Paint.FontMetricsInt metrics = paint.getFontMetricsInt();
                canvas.save();
                canvas.translate(x, y + (metrics.ascent + metrics.descent - size) / 2f);
                getDrawable().draw(canvas);
                canvas.restore();
            }
        }, at, at + 1, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        view.setText(text);
        view.setContentDescription(view.getContext().getString(label));
    }
}

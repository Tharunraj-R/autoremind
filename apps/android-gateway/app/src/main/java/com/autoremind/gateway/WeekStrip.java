package com.autoremind.gateway;

import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Set;
import java.util.function.Consumer;

/** Seven tappable days with a dot under those that have a send. */
final class WeekStrip {
    private WeekStrip() { }

    private static LinearLayout.LayoutParams spaced(float density) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -2, 1);
        params.setMarginEnd(Math.round(5 * density));
        return params;
    }

    static void fill(LinearLayout strip, LocalDate first, LocalDate selected, Set<LocalDate> marked, Consumer<LocalDate> tapped) {
        strip.removeAllViews();
        float density = strip.getResources().getDisplayMetrics().density;
        for (int i = 0; i < 7; i++) {
            LocalDate day = first.plusDays(i);
            boolean chosen = day.equals(selected), dot = marked.contains(day);
            String name = day.format(DateTimeFormatter.ofPattern("EEE", Locale.getDefault()));
            SpannableString text = new SpannableString(name + "\n" + day.getDayOfMonth() + "\n" + (dot ? "●" : " "));
            int dotStart = text.length() - 1;
            if (dot) text.setSpan(new ForegroundColorSpan(strip.getContext().getColor(R.color.primary)),
                    dotStart, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            int number = name.length() + 1;
            text.setSpan(new Fonts.Serif(), number, dotStart - 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            text.setSpan(new RelativeSizeSpan(1.45f), number, dotStart - 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            TextView cell = new TextView(strip.getContext());
            cell.setText(text);
            cell.setGravity(Gravity.CENTER);
            cell.setTextSize(12);
            cell.setMinHeight(Math.round(68 * density));
            cell.setBackgroundResource(chosen ? R.drawable.bg_day_selected : R.drawable.bg_day);
            cell.setTextColor(strip.getContext().getColor(R.color.text_primary));
            cell.setContentDescription(day.format(Ui.date()));
            cell.setOnClickListener(v -> tapped.accept(day));
            strip.addView(cell, spaced(density));
        }
    }
}

package com.autoremind.gateway;

import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** One reminder on a vertical timeline, shared by Home and Schedule. */
final class TimelineRow {
    private TimelineRow() { }

    static View create(MainActivity app, ViewGroup parent, Reminder r, int hour, int minute, String detail,
                       int dotColor, boolean first, boolean last) {
        View row = app.getLayoutInflater().inflate(R.layout.row_schedule, parent, false);
        ((TextView) row.findViewById(R.id.scheduleTime)).setText(
                LocalTime.of(hour, minute).format(DateTimeFormatter.ofPattern("hh:mm a", Locale.ENGLISH)));
        ((ImageView) row.findViewById(R.id.scheduleIcon)).setImageResource(r.bySms ? R.drawable.ic_chat : R.drawable.ic_mail);
        ((TextView) row.findViewById(R.id.scheduleTitle)).setText(r.title());
        ((TextView) row.findViewById(R.id.scheduleTo)).setText(detail);
        ((ImageView) row.findViewById(R.id.scheduleIcon)).setColorFilter(app.getColor(r.bySms ? R.color.text_primary : R.color.primary));
        row.findViewById(R.id.scheduleDot).getBackground().mutate().setTint(app.getColor(dotColor));
        row.findViewById(R.id.lineTop).setVisibility(first ? View.INVISIBLE : View.VISIBLE);
        row.findViewById(R.id.lineBottom).setVisibility(last ? View.INVISIBLE : View.VISIBLE);
        Fonts.apply(row);
        return row;
    }
}

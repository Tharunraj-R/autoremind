package com.autoremind.gateway;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

/** One bar per day with its count above and the day below. */
public final class BarChartView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF bar = new RectF();
    private int[] values = new int[0];
    private String[] labels = new String[0];

    public BarChartView(Context context, AttributeSet attrs) { super(context, attrs); }

    void show(int[] counts, String[] names) {
        values = counts.clone();
        labels = names.clone();
        StringBuilder spoken = new StringBuilder();
        for (int i = 0; i < values.length; i++) spoken.append(labels[i]).append(' ').append(values[i]).append(", ");
        setContentDescription(spoken);
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        if (values.length == 0) return;
        float density = getResources().getDisplayMetrics().density;
        float text = 12 * getResources().getDisplayMetrics().scaledDensity;
        float column = getWidth() / (float) values.length, width = Math.min(column * 0.46f, 22 * density);
        float bottom = getHeight() - text * 1.8f, top = text * 1.6f;
        int highest = 1;
        for (int value : values) highest = Math.max(highest, value);
        paint.setTextSize(text);
        paint.setTypeface(Fonts.plain());
        paint.setTextAlign(Paint.Align.CENTER);
        for (int i = 0; i < values.length; i++) {
            float x = column * i + column / 2;
            // An empty day keeps a stub so the week reads as seven days.
            float height = values[i] == 0 ? 3 * density : (bottom - top) * values[i] / highest;
            paint.setColor(getContext().getColor(values[i] == 0 ? R.color.stroke : R.color.primary));
            bar.set(x - width / 2, bottom - height, x + width / 2, bottom);
            canvas.drawRoundRect(bar, 4 * density, 4 * density, paint);
            paint.setColor(getContext().getColor(R.color.text_muted));
            if (values[i] > 0) canvas.drawText(String.valueOf(values[i]), x, bottom - height - 5 * density, paint);
            canvas.drawText(labels[i], x, getHeight() - text * 0.4f, paint);
        }
    }
}

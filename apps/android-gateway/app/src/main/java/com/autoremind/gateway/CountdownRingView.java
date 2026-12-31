package com.autoremind.gateway;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.SweepGradient;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.view.View;
import java.util.Locale;

/** Ring that fills over the last 24 hours before the next send, with a countdown inside. */
public final class CountdownRingView extends View {
    private static final long DAY_MILLIS = 86_400_000L;
    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG), arc = new Paint(Paint.ANTI_ALIAS_FLAG),
            big = new Paint(Paint.ANTI_ALIAS_FLAG), small = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF bounds = new RectF();
    private long remaining = -1;

    public CountdownRingView(Context context, AttributeSet attrs) {
        super(context, attrs);
        float stroke = dp(12);
        for (Paint p : new Paint[]{track, arc}) { p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(stroke); p.setStrokeCap(Paint.Cap.ROUND); }
        track.setColor(context.getColor(R.color.stroke));
        big.setColor(context.getColor(R.color.text_primary)); big.setTextAlign(Paint.Align.CENTER);
        big.setTypeface(Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)); big.setTextSize(dp(28));
        small.setColor(context.getColor(R.color.text_muted)); small.setTextAlign(Paint.Align.CENTER); small.setTextSize(dp(12));
    }

    /** Milliseconds until the next send; negative shows the idle state. */
    public void setRemaining(long millis) {
        remaining = millis;
        setContentDescription(millis < 0 ? getContext().getString(R.string.stopped)
                : getContext().getString(R.string.until_next) + " " + format(millis));
        invalidate();
    }

    static String format(long millis) {
        long seconds = millis / 1000, days = seconds / 86400;
        if (days > 0) return String.format(Locale.ROOT, "%dd %02dh", days, seconds % 86400 / 3600);
        return String.format(Locale.ROOT, "%02d:%02d:%02d", seconds / 3600, seconds % 3600 / 60, seconds % 60);
    }

    @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        float inset = track.getStrokeWidth(), size = Math.min(w, h) - 2 * inset;
        bounds.set((w - size) / 2, (h - size) / 2, (w + size) / 2, (h + size) / 2);
        int primary = getContext().getColor(R.color.primary), accent = getContext().getColor(R.color.accent);
        arc.setShader(new SweepGradient(w / 2f, h / 2f, new int[]{accent, primary, accent}, null));
    }

    @Override protected void onDraw(Canvas canvas) {
        canvas.drawOval(bounds, track);
        float x = bounds.centerX(), y = bounds.centerY();
        if (remaining >= 0) {
            float fraction = 1f - Math.min(remaining, DAY_MILLIS) / (float) DAY_MILLIS;
            canvas.save();
            canvas.rotate(-90, x, y);
            canvas.drawArc(bounds, 0, Math.max(2f, 360f * fraction), false, arc);
            canvas.restore();
        }
        canvas.drawText(remaining < 0 ? "--:--:--" : format(remaining), x, y + dp(6), big);
        canvas.drawText(getContext().getString(remaining < 0 ? R.string.stopped : R.string.until_next), x, y + dp(30), small);
    }

    private float dp(float value) { return value * getResources().getDisplayMetrics().density; }
}

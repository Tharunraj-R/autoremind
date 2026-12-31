package com.autoremind.gateway;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.SweepGradient;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.util.AttributeSet;
import android.view.View;
import java.util.Locale;

/** Ring showing the next send time; the arc fills over the last 24 hours before it. */
public final class CountdownRingView extends View {
    private static final long DAY_MILLIS = 86_400_000L;
    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG), arc = new Paint(Paint.ANTI_ALIAS_FLAG),
            dot = new Paint(Paint.ANTI_ALIAS_FLAG), big = new Paint(Paint.ANTI_ALIAS_FLAG), small = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF bounds = new RectF();
    private final Drawable icon;
    private String time = "", subtitle = "";
    private long remaining = -1;

    public CountdownRingView(Context context, AttributeSet attrs) {
        super(context, attrs);
        for (Paint p : new Paint[]{track, arc}) { p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(dp(7)); p.setStrokeCap(Paint.Cap.ROUND); }
        track.setColor(context.getColor(R.color.stroke));
        dot.setColor(context.getColor(R.color.text_primary));
        dot.setShadowLayer(dp(8), 0, 0, context.getColor(R.color.primary));
        big.setColor(context.getColor(R.color.text_primary)); big.setTextAlign(Paint.Align.CENTER);
        big.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL)); big.setTextSize(dp(34));
        small.setColor(context.getColor(R.color.text_muted)); small.setTextAlign(Paint.Align.CENTER); small.setTextSize(dp(12));
        icon = context.getDrawable(R.drawable.ic_calendar).mutate();
        icon.setTint(context.getColor(R.color.text_primary));
    }

    /** Sets the labels; millis until the send is negative when nothing is scheduled. */
    public void show(String time, String subtitle, long millis) {
        this.time = time;
        this.subtitle = subtitle;
        remaining = millis;
        setContentDescription(time + " " + subtitle);
        invalidate();
    }

    static String format(long millis) {
        long seconds = millis / 1000, days = seconds / 86400;
        if (days > 0) return String.format(Locale.ROOT, "%dd %02dh", days, seconds % 86400 / 3600);
        return String.format(Locale.ROOT, "%02d:%02d:%02d", seconds / 3600, seconds % 3600 / 60, seconds % 60);
    }

    @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        float inset = dp(12), size = Math.min(w, h) - 2 * inset;
        bounds.set((w - size) / 2, (h - size) / 2, (w + size) / 2, (h + size) / 2);
        int primary = getContext().getColor(R.color.primary), deep = getContext().getColor(R.color.primary_deep);
        arc.setShader(new SweepGradient(w / 2f, h / 2f, new int[]{deep, primary, deep}, null));
    }

    @Override protected void onDraw(Canvas canvas) {
        canvas.drawOval(bounds, track);
        float x = bounds.centerX(), y = bounds.centerY();
        if (remaining >= 0) {
            float sweep = Math.max(4f, 360f * (1f - Math.min(remaining, DAY_MILLIS) / (float) DAY_MILLIS));
            canvas.save();
            canvas.rotate(-90, x, y);
            canvas.drawArc(bounds, 0, sweep, false, arc);
            canvas.restore();
            double angle = Math.toRadians(sweep - 90);
            canvas.drawCircle(x + (float) Math.cos(angle) * bounds.width() / 2, y + (float) Math.sin(angle) * bounds.width() / 2, dp(6), dot);
        }
        int half = Math.round(dp(16)), top = Math.round(y - dp(68));
        icon.setBounds(Math.round(x) - half, top, Math.round(x) + half, top + 2 * half);
        icon.draw(canvas);
        canvas.drawText(time, x, y + dp(8), big);
        canvas.drawText(subtitle, x, y + dp(34), small);
        if (remaining >= 0) canvas.drawText(format(remaining), x, y + dp(54), small);
    }

    private float dp(float value) { return value * getResources().getDisplayMetrics().density; }
}

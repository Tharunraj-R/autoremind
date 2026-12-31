package com.autoremind.gateway;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.LinearInterpolator;

/** A glass core inside two rings whose colour and motion show the engine's state. */
public final class OrbView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF oval = new RectF();
    private Insight.Engine engine = Insight.Engine.STOPPED;
    private ValueAnimator spin;
    private float angle;

    public OrbView(Context context, AttributeSet attrs) { super(context, attrs); }

    void show(Insight.Engine state) {
        if (engine == state && spin != null) return;
        engine = state;
        setContentDescription(state.name().toLowerCase(java.util.Locale.ROOT));
        animate(isShown());
        invalidate();
    }

    /** Turns only while operational (or slowly when attention is needed) and on screen. */
    private void animate(boolean visible) {
        if (spin != null) { spin.cancel(); spin = null; }
        if (!visible || engine == Insight.Engine.PAUSED || engine == Insight.Engine.STOPPED) return;
        spin = ValueAnimator.ofFloat(angle, angle + 360);
        spin.setDuration(engine == Insight.Engine.OPERATIONAL ? 14_000 : 30_000);
        spin.setInterpolator(new LinearInterpolator());
        spin.setRepeatCount(ValueAnimator.INFINITE);
        spin.addUpdateListener(a -> { angle = (float) a.getAnimatedValue(); invalidate(); });
        spin.start();
    }

    @Override public void onVisibilityAggregated(boolean visible) {
        super.onVisibilityAggregated(visible);
        animate(visible);
    }
    @Override protected void onDetachedFromWindow() {
        animate(false);
        super.onDetachedFromWindow();
    }

    @Override protected void onDraw(Canvas canvas) {
        float cx = getWidth() / 2f, cy = getHeight() / 2f, radius = Math.min(cx, cy) * 0.52f;
        int bright, mid, deep;
        if (engine == Insight.Engine.OPERATIONAL) { bright = 0xFFB8FFE0; mid = 0xFF2BB57F; deep = 0xFF04241A; }
        else if (engine == Insight.Engine.STOPPED) { bright = 0xFFD5DEDA; mid = 0xFF54665F; deep = 0xFF0C1411; }
        else { bright = 0xFFFFEDB0; mid = 0xFFB98A1C; deep = 0xFF241A04; }

        paint.setStyle(Paint.Style.FILL);
        paint.setShader(new RadialGradient(cx, cy, radius * 1.6f, (mid & 0xFFFFFF) | 0x55000000, mid & 0xFFFFFF, Shader.TileMode.CLAMP));
        canvas.drawCircle(cx, cy, radius * 1.6f, paint);

        ring(canvas, cx, cy, radius * 1.55f, 0.46f, -32 + angle, true);
        ring(canvas, cx, cy, radius * 1.42f, 0.62f, 48 - angle * 0.6f, true);
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(new RadialGradient(cx - radius * 0.35f, cy - radius * 0.4f, radius * 1.6f,
                new int[]{bright, mid, deep}, new float[]{0f, 0.38f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawCircle(cx, cy, radius, paint);
        ring(canvas, cx, cy, radius * 1.55f, 0.46f, -32 + angle, false);
        ring(canvas, cx, cy, radius * 1.42f, 0.62f, 48 - angle * 0.6f, false);
    }

    /** Half of a metal ring: the back half is drawn before the core, the front half after. */
    private void ring(Canvas canvas, float cx, float cy, float radius, float flat, float tilt, boolean back) {
        canvas.save();
        canvas.rotate(tilt, cx, cy);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(radius * 0.075f);
        paint.setShader(new SweepGradient(cx, cy, new int[]{0xFF56605C, 0xFFE9F1EE, 0xFF3A4440, 0xFFBFCBC6, 0xFF56605C}, null));
        oval.set(cx - radius, cy - radius * flat, cx + radius, cy + radius * flat);
        canvas.drawArc(oval, back ? 180 : 0, 180, false, paint);
        paint.setShader(null);
        canvas.restore();
    }
}

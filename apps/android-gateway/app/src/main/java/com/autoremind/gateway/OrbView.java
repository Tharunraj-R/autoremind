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
        float cx = getWidth() / 2f, cy = getHeight() / 2f, radius = Math.min(cx, cy) * 0.50f;
        // Glass highlight, body, depth and the light that bounces back off the lower edge.
        int shine, body, deep, bounce, rim;
        if (engine == Insight.Engine.OPERATIONAL) { shine = 0xFF9FF5CC; body = 0xFF1E8A63; deep = 0xFF021A12; bounce = 0xFF7DF2BC; rim = shine; }
        else if (engine == Insight.Engine.ATTENTION) { shine = 0xFF9FF5CC; body = 0xFF1E8A63; deep = 0xFF021A12; bounce = 0xFF7DF2BC; rim = shine; }
        else { shine = 0xFF9DB8AD; body = 0xFF34514A; deep = 0xFF050D0B; bounce = 0xFF7E9990; rim = shine; }

        paint.setStyle(Paint.Style.FILL);
        fill(canvas, cx, cy, radius * 1.75f, cx, cy, radius * 1.75f,
                new int[]{alpha(body, 0x66), alpha(body, 0x22), alpha(body, 0)}, new float[]{0f, 0.55f, 1f});

        ring(canvas, cx, cy, radius * 1.90f, 0.46f, -24 + angle, true);
        ring(canvas, cx, cy, radius * 1.72f, 0.74f, 50 - angle * 0.6f, true);

        paint.setStyle(Paint.Style.FILL);
        fill(canvas, cx, cy, radius, cx - radius * 0.3f, cy - radius * 0.35f, radius * 1.45f,
                new int[]{shine, body, deep}, new float[]{0f, 0.36f, 1f});
        fill(canvas, cx, cy, radius, cx + radius * 0.2f, cy + radius * 0.72f, radius * 0.85f,
                new int[]{alpha(bounce, 0xE0), alpha(bounce, 0x40), alpha(bounce, 0)}, new float[]{0f, 0.45f, 1f});
        fill(canvas, cx, cy, radius, cx, cy, radius,
                new int[]{0, 0, alpha(rim, 0x99)}, new float[]{0f, 0.86f, 1f});
        // The window reflected in the glass.
        fill(canvas, cx - radius * 0.34f, cy - radius * 0.46f, radius * 0.3f, cx - radius * 0.34f, cy - radius * 0.46f, radius * 0.3f,
                new int[]{0xF2FFFFFF, 0x55FFFFFF, 0x00FFFFFF}, new float[]{0f, 0.35f, 1f});
        ring(canvas, cx, cy, radius * 1.90f, 0.46f, -24 + angle, false);
        ring(canvas, cx, cy, radius * 1.72f, 0.74f, 50 - angle * 0.6f, false);
        paint.setColor(0xFF000000);
    }

    private static int alpha(int color, int alpha) { return (color & 0xFFFFFF) | alpha << 24; }

    private void fill(Canvas canvas, float x, float y, float radius, float lightX, float lightY, float reach,
                      int[] colors, float[] stops) {
        paint.setColor(0xFF000000);
        paint.setShader(new RadialGradient(lightX, lightY, reach, colors, stops, Shader.TileMode.CLAMP));
        canvas.drawCircle(x, y, radius, paint);
    }

    /** Half of a bevelled metal band: the back half is drawn before the core, the front half after. */
    private void ring(Canvas canvas, float cx, float cy, float radius, float flat, float tilt, boolean back) {
        canvas.save();
        canvas.rotate(tilt, cx, cy);
        oval.set(cx - radius, cy - radius * flat, cx + radius, cy + radius * flat);
        paint.setStyle(Paint.Style.STROKE);
        paint.setColor(0xFF000000);
        paint.setStrokeWidth(radius * 0.11f);
        paint.setShader(new SweepGradient(cx, cy, new int[]{0xFF1C2320, 0xFF7C8883, 0xFF121715, 0xFF5E6964, 0xFF1C2320}, null));
        canvas.drawArc(oval, back ? 180 : 0, 180, false, paint);
        oval.offset(0, -radius * 0.014f);
        paint.setStrokeWidth(radius * 0.045f);
        paint.setShader(new SweepGradient(cx, cy, new int[]{0xFF77827D, 0xFFF6FBF8, 0xFF39423E, 0xFFD3DCD8, 0xFF77827D}, null));
        canvas.drawArc(oval, back ? 180 : 0, 180, false, paint);
        paint.setShader(null);
        canvas.restore();
    }
}

package com.autoremind.gateway;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

/** The decorative ringed globe on the Home card. */
public final class OrbView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF oval = new RectF();

    public OrbView(Context context, AttributeSet attrs) { super(context, attrs); }

    @Override protected void onDraw(Canvas canvas) {
        float cx = getWidth() / 2f, cy = getHeight() / 2f, radius = Math.min(cx, cy) * 0.56f;

        canvas.save();
        canvas.rotate(-18, cx, cy);
        ring(canvas, cx, cy, radius, 180);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFF178A5E);
        canvas.drawCircle(cx, cy, radius, paint);
        // Faint bands mark it as a globe.
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(radius * 0.035f);
        paint.setColor(0x33BFFFE4);
        for (float band : new float[]{-0.45f, 0f, 0.45f}) {
            float half = (float) Math.sqrt(1 - band * band) * radius, y = cy + band * radius;
            oval.set(cx - half, y - half * 0.2f, cx + half, y + half * 0.2f);
            canvas.drawArc(oval, 0, 180, false, paint);
        }
        ring(canvas, cx, cy, radius, 0);
        canvas.restore();
    }

    /** Half of the ring: 180 draws the part behind the globe, 0 the part in front. */
    private void ring(Canvas canvas, float cx, float cy, float radius, int start) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(radius * 0.09f);
        paint.setColor(start == 0 ? 0xFF7CF7C4 : 0xFF1C6E4C);
        oval.set(cx - radius * 1.62f, cy - radius * 0.46f, cx + radius * 1.62f, cy + radius * 0.46f);
        canvas.drawArc(oval, start, 180, false, paint);
    }
}

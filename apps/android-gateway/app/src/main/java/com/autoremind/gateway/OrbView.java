package com.autoremind.gateway;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;

/** The decorative ringed globe on the Home card. */
public final class OrbView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF oval = new RectF();

    public OrbView(Context context, AttributeSet attrs) { super(context, attrs); }

    @Override protected void onDraw(Canvas canvas) {
        float cx = getWidth() / 2f, cy = getHeight() / 2f, radius = Math.min(cx, cy) * 0.56f;

        paint.setStyle(Paint.Style.FILL);
        paint.setShader(new RadialGradient(cx, cy, radius * 1.75f, 0x6635E6A0, 0x0035E6A0, Shader.TileMode.CLAMP));
        canvas.drawCircle(cx, cy, radius * 1.75f, paint);

        canvas.save();
        canvas.rotate(-18, cx, cy);
        ring(canvas, cx, cy, radius, 180);
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(new RadialGradient(cx - radius * 0.4f, cy - radius * 0.45f, radius * 1.7f,
                new int[]{0xFF9CFFD6, 0xFF1FB57C, 0xFF06301F}, new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawCircle(cx, cy, radius, paint);
        // Faint bands give the globe some depth.
        paint.setShader(null);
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
        paint.setShader(null);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(radius * 0.09f);
        paint.setColor(start == 0 ? 0xFF7CF7C4 : 0x8035E6A0);
        oval.set(cx - radius * 1.62f, cy - radius * 0.46f, cx + radius * 1.62f, cy + radius * 0.46f);
        canvas.drawArc(oval, start, 180, false, paint);
    }
}

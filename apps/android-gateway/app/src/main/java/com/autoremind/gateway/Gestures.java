package com.autoremind.gateway;

import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

/** Haptics, press feedback and row swiping. */
final class Gestures {
    private Gestures() { }

    static void tick(View view) { view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); }

    /** Shrinks slightly while held. Leaves the click itself to the view. */
    @SuppressWarnings("ClickableViewAccessibility")
    static void press(View view) {
        view.setOnTouchListener((v, event) -> {
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) { tick(v); v.animate().scaleX(0.92f).scaleY(0.92f).setDuration(80); }
            else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) v.animate().scaleX(1f).scaleY(1f).setDuration(120);
            return false;
        });
    }

    /** A tap opens; dragging a quarter of the width right or left runs that action. */
    @SuppressWarnings("ClickableViewAccessibility")
    static void swipe(View row, Runnable tapped, Runnable right, Runnable left) {
        row.setOnClickListener(v -> tapped.run());
        int slop = ViewConfiguration.get(row.getContext()).getScaledTouchSlop();
        float[] start = new float[2];
        boolean[] dragging = new boolean[1];
        row.setOnTouchListener((v, event) -> {
            float dx = event.getRawX() - start[0], dy = event.getRawY() - start[1];
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    start[0] = event.getRawX();
                    start[1] = event.getRawY();
                    dragging[0] = false;
                    return false;
                case MotionEvent.ACTION_MOVE:
                    if (!dragging[0] && Math.abs(dx) > slop && Math.abs(dx) > Math.abs(dy) * 1.5f) {
                        dragging[0] = true;
                        v.getParent().requestDisallowInterceptTouchEvent(true);
                        v.setPressed(false);
                    }
                    if (dragging[0]) {
                        v.setTranslationX(dx);
                        v.setAlpha(1f - Math.min(0.5f, Math.abs(dx) / v.getWidth()));
                    }
                    return dragging[0];
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    if (!dragging[0]) return false;
                    v.animate().translationX(0).alpha(1f).setDuration(180);
                    if (event.getActionMasked() == MotionEvent.ACTION_UP && Math.abs(dx) > v.getWidth() / 4f) {
                        tick(v);
                        (dx > 0 ? right : left).run();
                    }
                    return true;
                default:
                    return false;
            }
        });
    }
}

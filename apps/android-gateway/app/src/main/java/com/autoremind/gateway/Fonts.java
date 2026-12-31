package com.autoremind.gateway;

import android.graphics.Typeface;
import android.text.TextPaint;
import android.text.style.MetricAffectingSpan;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

/**
 * Sets the app's two faces: serif for views tagged "serif", Roboto for the rest. Some phones replace
 * the named families with their own, so the system font files are loaded directly, with fallbacks.
 */
final class Fonts {
    private static final String TAG = "serif";
    private static Typeface regular, italic, sans, sansBold;

    private Fonts() {}

    /** The regular sans face, for text drawn on a canvas. */
    static Typeface plain() { return sans(false); }

    static void apply(View view) {
        if (view instanceof TextView) {
            TextView text = (TextView) view;
            Typeface current = text.getTypeface();
            if (TAG.equals(view.getTag())) text.setTypeface(current != null && current.isItalic() ? italic() : regular());
            else text.setTypeface(sans(current != null && current.isBold()));
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) apply(group.getChildAt(i));
        }
    }

    /** The same face for part of a text. */
    static final class Serif extends MetricAffectingSpan {
        @Override public void updateDrawState(TextPaint paint) { paint.setTypeface(regular()); }
        @Override public void updateMeasureState(TextPaint paint) { paint.setTypeface(regular()); }
    }

    private static Typeface sans(boolean bold) {
        if (bold) {
            if (sansBold == null) sansBold = roboto(600);
            return sansBold;
        }
        if (sans == null) sans = roboto(400);
        return sans;
    }

    private static Typeface roboto(int weight) {
        try {
            Typeface face = new Typeface.Builder("/system/fonts/Roboto-Regular.ttf")
                    .setFontVariationSettings("'wght' " + weight).setWeight(weight).build();
            if (face != null) return face;
        } catch (RuntimeException unreadable) {
            // Falls through to the platform face.
        }
        return Typeface.create(Typeface.SANS_SERIF, weight >= 600 ? Typeface.BOLD : Typeface.NORMAL);
    }

    private static Typeface regular() {
        if (regular == null) regular = load("NotoSerif-Regular.ttf", Typeface.NORMAL);
        return regular;
    }

    private static Typeface italic() {
        if (italic == null) italic = load("NotoSerif-Italic.ttf", Typeface.ITALIC);
        return italic;
    }

    private static Typeface load(String file, int style) {
        try {
            return Typeface.createFromFile("/system/fonts/" + file);
        } catch (RuntimeException missing) {
            return Typeface.create(Typeface.SERIF, style);
        }
    }
}

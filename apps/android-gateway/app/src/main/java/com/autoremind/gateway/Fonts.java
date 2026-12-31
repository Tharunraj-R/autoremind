package com.autoremind.gateway;

import android.graphics.Typeface;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

/**
 * Applies the serif face to views tagged "serif". Some phones replace the named "serif" family with
 * their own sans font, so the system's Noto Serif file is loaded directly, with that family as fallback.
 */
final class Fonts {
    private static final String TAG = "serif";
    private static Typeface regular, italic;

    private Fonts() {}

    static void apply(View view) {
        if (view instanceof TextView && TAG.equals(view.getTag())) {
            TextView text = (TextView) view;
            boolean slanted = text.getTypeface() != null && text.getTypeface().isItalic();
            text.setTypeface(slanted ? italic() : regular());
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) apply(group.getChildAt(i));
        }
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

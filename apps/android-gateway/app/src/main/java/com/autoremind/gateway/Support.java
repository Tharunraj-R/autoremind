package com.autoremind.gateway;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.widget.TextView;

/**
 * The optional "Buy Me a Coffee" link. It only hands a fixed address to the browser when tapped:
 * no payment is taken in the app and nothing about the user or their reminders is sent.
 */
final class Support {
    static final String URL = "https://www.buymeacoffee.com/shadow_tr";

    private Support() { }

    static void bind(Activity activity) {
        TextView button = activity.findViewById(R.id.supportButton);
        Ui.textIcon(button, R.string.support_button, R.drawable.ic_external);
        button.setContentDescription(activity.getString(R.string.support_button_description));
        button.setOnClickListener(view -> open(activity));
        Gestures.press(button);
    }

    private static void open(Activity activity) {
        try {
            activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(URL)).addCategory(Intent.CATEGORY_BROWSABLE));
        } catch (ActivityNotFoundException noBrowser) {
            Ui.toast(activity, R.string.support_no_browser);
        }
    }
}

package com.autoremind.gateway;

import android.app.Activity;
import android.os.Bundle;
import android.graphics.Color;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

public final class SettingsActivity extends Activity {
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout page = new LinearLayout(this); page.setOrientation(LinearLayout.VERTICAL); page.setPadding(28, 36, 28, 24); page.setBackgroundColor(Color.rgb(8,11,18));
        TextView title = new TextView(this); title.setText(R.string.settings_title); title.setTextSize(26); title.setTextColor(Color.WHITE); title.setGravity(Gravity.CENTER_VERTICAL); page.addView(title);
        add(page, R.string.settings_schedule); add(page, R.string.settings_exact_alarm);
        add(page, R.string.settings_sms_permission); add(page, R.string.settings_sim);
        add(page, R.string.settings_local_mode); add(page, R.string.settings_duplicates);
        setContentView(page);
    }
    private void add(LinearLayout page, int text) { TextView line = new TextView(this); line.setText(text); line.setTextColor(Color.rgb(203,213,225)); line.setTextSize(16); line.setPadding(0,20,0,8); page.addView(line); }
}

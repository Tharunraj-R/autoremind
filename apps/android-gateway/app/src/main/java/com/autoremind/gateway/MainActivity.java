package com.autoremind.gateway;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.TimePickerDialog;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.content.pm.PackageManager;
import android.telephony.SubscriptionInfo;
import android.telephony.SubscriptionManager;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.Spinner;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;
import java.time.Instant;
import java.time.ZonedDateTime;

public final class MainActivity extends Activity {
    private static final int SMS_PERMISSION = 40, PHONE_PERMISSION = 41;
    private ReminderPreferences prefs;
    private EditText phone, message;
    private CheckBox consent;
    private TextView status, next, permissions, history, counters;
    private Spinner sims;
    private int hour = 9, minute = 0;
    private boolean testWaitingForPermission;
    private final List<Integer> subscriptionIds = new ArrayList<>();

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state); setContentView(R.layout.activity_main);
        prefs = new ReminderPreferences(this);
        phone=findViewById(R.id.recipientInput); message=findViewById(R.id.messageInput); consent=findViewById(R.id.consentCheck);
        status=findViewById(R.id.statusText); next=findViewById(R.id.nextText); permissions=findViewById(R.id.permissionText);
        history=findViewById(R.id.historyText); counters=findViewById(R.id.countersText); sims=findViewById(R.id.simSpinner);
        phone.setText(prefs.recipient()); message.setText(prefs.message()); consent.setChecked(prefs.consent()); hour=prefs.hour(); minute=prefs.minute();
        findViewById(R.id.timeButton).setOnClickListener(v -> new TimePickerDialog(this, (view,h,m) -> {hour=h; minute=m; ((Button)findViewById(R.id.timeButton)).setText(String.format(java.util.Locale.ROOT,"%02d:%02d",h,m));}, hour, minute, true).show());
        ((Button)findViewById(R.id.timeButton)).setText(String.format(java.util.Locale.ROOT,"%02d:%02d",hour,minute));
        findViewById(R.id.settingsButton).setOnClickListener(v -> startActivity(new Intent(this, SettingsActivity.class)));
        findViewById(R.id.startButton).setOnClickListener(v -> startAutomation());
        findViewById(R.id.stopButton).setOnClickListener(v -> { prefs.setEnabled(false); ReminderScheduler.cancel(this); refresh(); });
        findViewById(R.id.testButton).setOnClickListener(v -> confirmTest());
        consent.setOnCheckedChangeListener((button, checked) -> {
            prefs.setConsent(checked);
            if (!checked && prefs.enabled()) { prefs.setEnabled(false); ReminderScheduler.cancel(this); }
            refresh();
        });
        findViewById(R.id.simButton).setOnClickListener(v -> {
            if (checkSelfPermission(Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED) requestPermissions(new String[]{Manifest.permission.READ_PHONE_STATE},PHONE_PERMISSION);
            else updateSims();
        });
        updateSims(); refresh();
    }
    @Override protected void onResume() { super.onResume(); if (prefs != null) refresh(); }
    private void startAutomation() {
        if (!Validation.canEnable(phone.getText().toString(), message.getText().toString(), consent.isChecked())) { toast(getString(R.string.choose_valid_and_consent)); return; }
        if (checkSelfPermission(Manifest.permission.SEND_SMS) != PackageManager.PERMISSION_GRANTED) { requestPermissions(new String[]{Manifest.permission.SEND_SMS}, SMS_PERMISSION); return; }
        if (!saveConfiguration()) return;
        if (Build.VERSION.SDK_INT >= 31 && !((android.app.AlarmManager)getSystemService(ALARM_SERVICE)).canScheduleExactAlarms()) {
            new AlertDialog.Builder(this).setTitle(R.string.allow_exact_alarms).setMessage(R.string.exact_alarm_help).setNegativeButton(android.R.string.cancel,null).setPositiveButton(R.string.open_settings,(d,w)->startActivity(new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:"+getPackageName())))).show(); return;
        }
        ZonedDateTime due = Scheduling.nextOccurrence(Instant.now(), hour, minute, Scheduling.INDIA);
        if (prefs.reservedToday(Scheduling.INDIA) && due.toLocalDate().equals(ZonedDateTime.now(Scheduling.INDIA).toLocalDate())) {
            new AlertDialog.Builder(this).setTitle(R.string.same_day_reminder_title)
                    .setMessage(R.string.same_day_reminder_confirmation)
                    .setNegativeButton(R.string.keep_tomorrow, (d,w) -> enableAutomation(false))
                    .setPositiveButton(R.string.allow_today, (d,w) -> enableAutomation(true)).show();
            return;
        }
        enableAutomation(false);
    }
    private void enableAutomation(boolean allowSecondToday) {
        if (allowSecondToday) prefs.clearReservationToday();
        prefs.setEnabled(true);
        ReminderScheduler.cancel(this);
        if (!ReminderScheduler.schedule(this,prefs)) { prefs.setEnabled(false); toast(getString(R.string.schedule_failed)); }
        refresh();
    }
    private boolean saveConfiguration() {
        int sim = sims.getVisibility()==View.VISIBLE && sims.getSelectedItemPosition() < subscriptionIds.size() ? subscriptionIds.get(sims.getSelectedItemPosition()) : -1;
        if (!prefs.save(phone.getText().toString(),message.getText().toString(),hour,minute,consent.isChecked(),sim)) { toast(getString(R.string.settings_save_failed)); return false; }
        return true;
    }
    private void confirmTest() {
        if (!Validation.canEnable(phone.getText().toString(),message.getText().toString(),consent.isChecked())) { toast(getString(R.string.confirm_consent_first)); return; }
        new AlertDialog.Builder(this).setTitle(R.string.send_real_sms).setMessage(R.string.test_sms_warning).setNegativeButton(android.R.string.cancel,null).setPositiveButton(R.string.send_sms,(d,w)->{
            if (checkSelfPermission(Manifest.permission.SEND_SMS) != PackageManager.PERMISSION_GRANTED) { testWaitingForPermission=true; requestPermissions(new String[]{Manifest.permission.SEND_SMS}, SMS_PERMISSION); return; }
            Integer selectedSim = sims.getVisibility()==View.VISIBLE && sims.getSelectedItemPosition()<subscriptionIds.size()
                    ? subscriptionIds.get(sims.getSelectedItemPosition()) : null;
            new AndroidSmsTransport(this).send(phone.getText().toString().trim(),message.getText().toString().trim(),selectedSim,new SmsTransport.Callback(){
                public void onSubmitted(){prefs.addResult("Test SMS handed to Android API");runOnUiThread(()->{refresh();toast(getString(R.string.api_accepted));});}
                public void onFailure(String reason){prefs.addResult("Test SMS failed: "+reason);runOnUiThread(()->{refresh();toast(reason);});}
            });
        }).show();
    }
    @Override public void onRequestPermissionsResult(int requestCode,String[] perms,int[] results) {
        super.onRequestPermissionsResult(requestCode,perms,results);
        if (requestCode==SMS_PERMISSION && results.length>0 && results[0]==PackageManager.PERMISSION_GRANTED) {
            if (testWaitingForPermission) { testWaitingForPermission=false; confirmTest(); }
            else startAutomation();
        } else if (requestCode==SMS_PERMISSION) { testWaitingForPermission=false; }
        else if (requestCode==PHONE_PERMISSION) updateSims();
        refresh();
    }
    @SuppressWarnings("MissingPermission") private void updateSims() {
        if (checkSelfPermission(Manifest.permission.READ_PHONE_STATE)!=PackageManager.PERMISSION_GRANTED) { toast(getString(R.string.sim_permission_needed)); return; }
        try {
            List<SubscriptionInfo> active= getSystemService(SubscriptionManager.class).getActiveSubscriptionInfoList();
            if (active==null || active.size()<2) return;
            List<String> labels=new ArrayList<>(); subscriptionIds.clear();
            for(SubscriptionInfo info:active){labels.add(getString(R.string.sim_label,info.getDisplayName(),info.getSimSlotIndex()));subscriptionIds.add(info.getSubscriptionId());}
            sims.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,labels)); sims.setVisibility(View.VISIBLE);
        } catch (SecurityException ignored) { sims.setVisibility(View.GONE); }
    }
    private void refresh() {
        boolean permissionGranted=checkSelfPermission(Manifest.permission.SEND_SMS)==PackageManager.PERMISSION_GRANTED;
        boolean eligible=permissionGranted && ReminderScheduler.hasExactAlarmAccess(this);
        if (prefs.enabled() && !eligible) { prefs.setEnabled(false); ReminderScheduler.cancel(this); }
        boolean active=prefs.enabled() && prefs.consent() && eligible;
        status.setText(active?R.string.running_local:R.string.stopped); status.setTextColor(getColor(active?R.color.success:R.color.text_primary));
        next.setText(active?getString(R.string.next_reminder,prefs.nextTime()):getString(R.string.no_schedule));
        permissions.setText(getString(R.string.sms_permission_status,getString(permissionGranted?R.string.granted:R.string.not_granted))); permissions.setTextColor(getColor(permissionGranted?R.color.success:R.color.error));
        counters.setText(getString(R.string.handoff_counters,prefs.successCount(),prefs.failureCount()));
        if (prefs.history().isEmpty()) history.setText(R.string.no_attempts); else history.setText(prefs.history());
        ((Button)findViewById(R.id.startButton)).setEnabled(!active);
        ((Button)findViewById(R.id.stopButton)).setEnabled(active);
        phone.setEnabled(!active); message.setEnabled(!active); findViewById(R.id.timeButton).setEnabled(!active); findViewById(R.id.simButton).setEnabled(!active);
    }
    private void toast(String text){android.widget.Toast.makeText(this,text,android.widget.Toast.LENGTH_LONG).show();}
}

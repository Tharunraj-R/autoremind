package com.autoremind.gateway;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.telephony.SmsMessage;
import android.text.Editable;
import android.text.TextWatcher;
import android.widget.LinearLayout;
import android.widget.ToggleButton;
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
import java.util.Locale;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;

public final class MainActivity extends Activity {
    private static final int SMS_PERMISSION = 40, PHONE_PERMISSION = 41;
    private static final int[] DAY_IDS = {R.id.day0, R.id.day1, R.id.day2, R.id.day3, R.id.day4, R.id.day5, R.id.day6};
    private static final int[] PAGES = {R.id.pageHome, R.id.pageSetup, R.id.pageHistory};
    private static final int[] TABS = {R.id.tabHome, R.id.tabSetup, R.id.tabHistory};
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.ENGLISH);
    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("EEE, dd MMM 'at' hh:mm a 'IST'", Locale.ENGLISH);

    private ReminderPreferences prefs;
    private EditText phone, message;
    private CheckBox consent;
    private Spinner sims;
    private CountdownRingView ring;
    private int hour = 9, minute = 0;
    private boolean testWaitingForPermission, active;
    private ZonedDateTime due;
    private final List<Integer> subscriptionIds = new ArrayList<>();
    private final Handler ticker = new Handler(Looper.getMainLooper());
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (due != null && !due.toInstant().isAfter(Instant.now())) refresh();
            else updateRing();
            ticker.postDelayed(this, 1000);
        }
    };

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state); setContentView(R.layout.activity_main);
        prefs = new ReminderPreferences(this);
        phone = findViewById(R.id.recipientInput); message = findViewById(R.id.messageInput);
        consent = findViewById(R.id.consentCheck); sims = findViewById(R.id.simSpinner); ring = findViewById(R.id.ring);
        phone.setText(prefs.recipient()); message.setText(prefs.message()); consent.setChecked(prefs.consent());
        hour = prefs.hour(); minute = prefs.minute();
        for (int i = 0; i < TABS.length; i++) { int page = i; click(TABS[i], () -> showPage(page)); }
        showPage(state == null ? 0 : state.getInt("page"));
        click(R.id.timeButton, () -> new TimePickerDialog(this, (view, h, m) -> { hour = h; minute = m; saveDraft(); refresh(); }, hour, minute, true).show());
        for (int i = 0; i < DAY_IDS.length; i++) {
            ToggleButton chip = findViewById(DAY_IDS[i]);
            chip.setChecked((prefs.days() & (1 << i)) != 0);
            chip.setOnCheckedChangeListener((button, checked) -> { prefs.setDays(selectedDays()); refresh(); });
        }
        click(R.id.endDateButton, this::pickEndDate);
        click(R.id.presetButton, this::pickTemplate);
        click(R.id.startButton, this::startAutomation);
        click(R.id.stopButton, () -> { prefs.setEnabled(false); ReminderScheduler.cancel(this); refresh(); });
        click(R.id.skipButton, this::toggleSkip);
        click(R.id.testButton, this::confirmTest);
        click(R.id.clearButton, () -> new AlertDialog.Builder(this).setTitle(R.string.clear_history).setMessage(R.string.clear_history_warning)
                .setNegativeButton(android.R.string.cancel, null).setPositiveButton(R.string.clear, (d, w) -> { prefs.clearHistory(); refresh(); }).show());
        consent.setOnCheckedChangeListener((button, checked) -> {
            prefs.setConsent(checked);
            if (!checked && prefs.enabled()) { prefs.setEnabled(false); ReminderScheduler.cancel(this); }
            refresh();
        });
        // Consent belongs to one recipient, so editing the number withdraws it.
        phone.addTextChangedListener(afterChange(() -> {
            if (!phone.getText().toString().trim().equals(prefs.recipient())) consent.setChecked(false);
            refresh();
        }));
        message.addTextChangedListener(afterChange(this::refresh));
        click(R.id.simButton, () -> {
            if (checkSelfPermission(Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED) requestPermissions(new String[]{Manifest.permission.READ_PHONE_STATE}, PHONE_PERMISSION);
            else updateSims();
        });
        click(R.id.checkDetails, () -> showPage(1));
        click(R.id.checkConsent, () -> showPage(1));
        click(R.id.checkSms, () -> { if (!smsGranted()) requestPermissions(new String[]{Manifest.permission.SEND_SMS}, SMS_PERMISSION); });
        click(R.id.checkAlarm, () -> { if (!ReminderScheduler.hasExactAlarmAccess(this)) openExactAlarmSettings(); });
        click(R.id.checkBattery, () -> startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)));
        updateSims();
    }
    @Override protected void onResume() { super.onResume(); refresh(); ticker.post(tick); }
    @Override protected void onPause() { ticker.removeCallbacks(tick); saveDraft(); super.onPause(); }
    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        for (int i = 0; i < PAGES.length; i++) if (findViewById(PAGES[i]).getVisibility() == View.VISIBLE) state.putInt("page", i);
    }
    private void showPage(int page) {
        for (int i = 0; i < PAGES.length; i++) {
            findViewById(PAGES[i]).setVisibility(i == page ? View.VISIBLE : View.GONE);
            findViewById(TABS[i]).setSelected(i == page);
        }
    }
    private void click(int id, Runnable action) { findViewById(id).setOnClickListener(v -> action.run()); }
    private static TextWatcher afterChange(Runnable action) {
        return new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(Editable s) { action.run(); }
        };
    }
    private int selectedDays() {
        int mask = 0;
        for (int i = 0; i < DAY_IDS.length; i++) if (((ToggleButton) findViewById(DAY_IDS[i])).isChecked()) mask |= 1 << i;
        return mask;
    }
    private void pickEndDate() {
        LocalDate shown = prefs.endDate() != null ? prefs.endDate() : LocalDate.now(Scheduling.INDIA).plusDays(7);
        DatePickerDialog dialog = new DatePickerDialog(this, (view, y, m, d) -> { prefs.setEndDate(LocalDate.of(y, m + 1, d)); refresh(); },
                shown.getYear(), shown.getMonthValue() - 1, shown.getDayOfMonth());
        dialog.setTitle(R.string.pick_end_date);
        dialog.setButton(DatePickerDialog.BUTTON_NEUTRAL, getString(R.string.remove_end_date), (d, w) -> { prefs.setEndDate(null); refresh(); });
        dialog.show();
    }
    private void pickTemplate() {
        String[] templates = {getString(R.string.template_original), getString(R.string.template_polite), getString(R.string.template_countdown)};
        new AlertDialog.Builder(this).setTitle(R.string.templates_title).setItems(templates, (d, which) -> message.setText(templates[which])).show();
    }
    private void toggleSkip() {
        LocalDate skipped = prefs.skipDate();
        if (skipped != null && !skipped.isBefore(LocalDate.now(Scheduling.INDIA))) prefs.setSkipDate(null);
        else if (due != null) {
            prefs.setSkipDate(due.toLocalDate());
            if (prefs.nextOccurrence() == null) { prefs.setSkipDate(null); toast(getString(R.string.skip_last)); return; }
        }
        ReminderScheduler.cancel(this);
        if (!ReminderScheduler.schedule(this, prefs)) { prefs.setEnabled(false); toast(getString(R.string.schedule_failed)); }
        refresh();
    }
    private boolean smsGranted() { return checkSelfPermission(Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED; }
    private void openExactAlarmSettings() {
        if (Build.VERSION.SDK_INT >= 31) startActivity(new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:" + getPackageName())));
    }
    private String renderedMessage() {
        return MessageTemplate.render(message.getText().toString(), LocalDate.now(Scheduling.INDIA), prefs.endDate());
    }
    /** Toasts the first content problem and returns false, or returns true when the message can be sent. */
    private boolean checkContent() {
        if (!Validation.canEnable(phone.getText().toString(), renderedMessage(), consent.isChecked())) { toast(getString(R.string.choose_valid_and_consent)); return false; }
        if (MessageTemplate.needsEndDate(message.getText().toString()) && prefs.endDate() == null) { toast(getString(R.string.need_end_date)); return false; }
        return true;
    }
    private void startAutomation() {
        if (!checkContent()) return;
        if (selectedDays() == 0) { toast(getString(R.string.need_day)); return; }
        if (checkSelfPermission(Manifest.permission.SEND_SMS) != PackageManager.PERMISSION_GRANTED) { requestPermissions(new String[]{Manifest.permission.SEND_SMS}, SMS_PERMISSION); return; }
        if (!saveConfiguration()) return;
        if (Build.VERSION.SDK_INT >= 31 && !((android.app.AlarmManager)getSystemService(ALARM_SERVICE)).canScheduleExactAlarms()) {
            new AlertDialog.Builder(this).setTitle(R.string.allow_exact_alarms).setMessage(R.string.exact_alarm_help).setNegativeButton(android.R.string.cancel,null).setPositiveButton(R.string.open_settings,(d,w)->openExactAlarmSettings()).show(); return;
        }
        prefs.setSkipDate(null);
        ZonedDateTime due = prefs.nextOccurrence();
        if (due == null) { toast(getString(R.string.no_send_day)); return; }
        if (prefs.reservedToday(Scheduling.INDIA)) toast(getString(R.string.today_already_used));
        prefs.setEnabled(true);
        ReminderScheduler.cancel(this);
        if (!ReminderScheduler.schedule(this,prefs)) { prefs.setEnabled(false); toast(getString(R.string.schedule_failed)); }
        refresh();
    }
    private boolean saveConfiguration() {
        if (!saveDraft()) { toast(getString(R.string.settings_save_failed)); return false; }
        return true;
    }
    private int selectedSim() {
        if (sims.getVisibility() == View.VISIBLE && sims.getSelectedItemPosition() >= 0 && sims.getSelectedItemPosition() < subscriptionIds.size())
            return subscriptionIds.get(sims.getSelectedItemPosition());
        // Without the permission the list is unknown, so keep the saved choice.
        return checkSelfPermission(Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED ? -1 : prefs.subscriptionId();
    }
    private boolean saveDraft() {
        return prefs.save(phone.getText().toString(), message.getText().toString(), hour, minute, consent.isChecked(), selectedSim());
    }
    private void confirmTest() {
        if (!checkContent()) return;
        new AlertDialog.Builder(this).setTitle(R.string.send_real_sms).setMessage(R.string.test_sms_warning).setNegativeButton(android.R.string.cancel,null).setPositiveButton(R.string.send_sms,(d,w)->{
            if (checkSelfPermission(Manifest.permission.SEND_SMS) != PackageManager.PERMISSION_GRANTED) { testWaitingForPermission=true; requestPermissions(new String[]{Manifest.permission.SEND_SMS}, SMS_PERMISSION); return; }
            int sim = selectedSim();
            SmsAttempt.send(new AndroidSmsTransport(this), smsGranted(), consent.isChecked(), phone.getText().toString(), renderedMessage(), sim < 0 ? null : sim, new SmsTransport.Callback(){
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
        else if (requestCode==PHONE_PERMISSION) {
            if (checkSelfPermission(Manifest.permission.READ_PHONE_STATE)==PackageManager.PERMISSION_GRANTED) updateSims();
            else toast(getString(R.string.sim_permission_needed));
        }
        refresh();
    }
    @SuppressWarnings("MissingPermission") private void updateSims() {
        if (checkSelfPermission(Manifest.permission.READ_PHONE_STATE)!=PackageManager.PERMISSION_GRANTED) return;
        try {
            List<SubscriptionInfo> active= getSystemService(SubscriptionManager.class).getActiveSubscriptionInfoList();
            if (active==null || active.size()<2) return;
            List<String> labels=new ArrayList<>(); subscriptionIds.clear();
            for(SubscriptionInfo info:active){labels.add(getString(R.string.sim_label,info.getDisplayName(),info.getSimSlotIndex()));subscriptionIds.add(info.getSubscriptionId());}
            sims.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,labels)); sims.setSelection(Math.max(0, subscriptionIds.indexOf(prefs.subscriptionId()))); sims.setVisibility(View.VISIBLE);
        } catch (SecurityException ignored) { sims.setVisibility(View.GONE); }
    }
    private void refresh() {
        boolean eligible = smsGranted() && ReminderScheduler.hasExactAlarmAccess(this);
        if (prefs.enabled() && (!eligible || prefs.nextOccurrence() == null)) { prefs.setEnabled(false); ReminderScheduler.cancel(this); }
        active = prefs.enabled() && prefs.consent() && eligible;
        // While stopped, preview the plan as currently edited; a past skip no longer matters.
        due = active ? prefs.nextOccurrence() : null;

        TextView status = findViewById(R.id.statusText);
        status.setText(active ? R.string.running_local : R.string.stopped);
        status.setTextColor(getColor(active ? R.color.success : R.color.text_primary));
        ((TextView) findViewById(R.id.nextText)).setText(due != null ? getString(R.string.next_reminder, due.format(WHEN)) : getString(R.string.no_schedule));
        updateRing();

        LocalDate today = LocalDate.now(Scheduling.INDIA);
        LocalDate sendDay = due != null ? due.toLocalDate() : today;
        String preview = MessageTemplate.render(message.getText().toString().trim(), sendDay, prefs.endDate());
        ((TextView) findViewById(R.id.previewText)).setText(preview);
        String number = phone.getText().toString().trim();
        ((TextView) findViewById(R.id.previewRecipient)).setText(Validation.isPhoneValid(number)
                ? getString(R.string.preview_to, "•••• " + number.substring(number.length() - 4)) : getString(R.string.preview_no_recipient));
        int[] length = SmsMessage.calculateLength(renderedMessage(), false);
        ((TextView) findViewById(R.id.lengthText)).setText(getString(R.string.length_info, message.length(), length == null ? 1 : length[0]));
        ((Button) findViewById(R.id.timeButton)).setText(String.format(Locale.ROOT, "%02d:%02d", hour, minute));
        ((Button) findViewById(R.id.endDateButton)).setText(prefs.endDate() == null ? getString(R.string.no_end_date) : getString(R.string.end_date, prefs.endDate().format(DATE)));

        check(R.id.checkDetails, R.string.check_details, Validation.isPhoneValid(number) && Validation.isMessageValid(renderedMessage())
                && (prefs.endDate() != null || !MessageTemplate.needsEndDate(preview)));
        check(R.id.checkConsent, R.string.check_consent, consent.isChecked());
        check(R.id.checkSms, R.string.check_sms, smsGranted());
        check(R.id.checkAlarm, R.string.check_alarm, ReminderScheduler.hasExactAlarmAccess(this));
        PowerManager power = getSystemService(PowerManager.class);
        check(R.id.checkBattery, R.string.check_battery, power != null && power.isIgnoringBatteryOptimizations(getPackageName()));

        LocalDate skipped = prefs.skipDate();
        Button skip = findViewById(R.id.skipButton);
        skip.setText(skipped != null && !skipped.isBefore(today) ? getString(R.string.undo_skip, skipped.format(DATE)) : getString(R.string.skip_next));
        skip.setVisibility(active ? View.VISIBLE : View.GONE);
        findViewById(R.id.startButton).setVisibility(active ? View.GONE : View.VISIBLE);
        findViewById(R.id.stopButton).setVisibility(active ? View.VISIBLE : View.GONE);

        findViewById(R.id.lockedText).setVisibility(active ? View.VISIBLE : View.GONE);
        for (int id : new int[]{R.id.recipientInput, R.id.messageInput, R.id.presetButton, R.id.timeButton, R.id.endDateButton, R.id.simButton, R.id.simSpinner}) lock(id);
        for (int id : DAY_IDS) lock(id);

        ((TextView) findViewById(R.id.countersText)).setText(getString(R.string.handoff_counters, prefs.successCount(), prefs.failureCount()));
        showHistory();
    }
    private void lock(int id) {
        View view = findViewById(id);
        view.setEnabled(!active);
        view.setAlpha(active ? 0.5f : 1f);
    }
    private void updateRing() {
        ring.setRemaining(due == null ? -1 : Math.max(0, due.toInstant().toEpochMilli() - System.currentTimeMillis()));
    }
    private void check(int id, int label, boolean ok) {
        TextView row = findViewById(id);
        row.setText(getString(ok ? R.string.check_ok : R.string.check_todo, getString(label)));
        row.setTextColor(getColor(ok ? R.color.success : R.color.warning));
    }
    private void showHistory() {
        LinearLayout list = findViewById(R.id.historyList);
        list.removeAllViews();
        String stored = prefs.history();
        for (String line : (stored.isEmpty() ? getString(R.string.no_attempts) : stored).split("\n")) {
            HistoryKind kind = HistoryKind.of(line);
            TextView row = new TextView(this);
            row.setText(line);
            row.setTextSize(13);
            row.setPadding(0, Math.round(10 * getResources().getDisplayMetrics().density), 0, 0);
            row.setTextColor(getColor(kind == HistoryKind.SUCCESS ? R.color.success : kind == HistoryKind.FAILURE ? R.color.error : R.color.text_muted));
            list.addView(row);
        }
    }
    private void toast(String text){android.widget.Toast.makeText(this,text,android.widget.Toast.LENGTH_LONG).show();}
}

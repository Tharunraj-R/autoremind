package com.autoremind.gateway;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.app.LocaleManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.LocaleList;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.Settings;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZonedDateTime;

public final class MainActivity extends Activity {
    private static final int SMS_PERMISSION = 40, NOTIFY_PERMISSION = 42, SAVE_BACKUP = 50, OPEN_BACKUP = 51;
    private static final int[] PAGES = {R.id.pageHome, R.id.pageSubs, R.id.pageHistory, R.id.pageSettings};
    private static final int[] TABS = {R.id.tabHome, R.id.tabSubs, R.id.tabHistory, R.id.tabSettings};
    private ReminderStore store;
    private CountdownRingView ring;
    private ZonedDateTime soonest;
    private final Handler ticker = new Handler(Looper.getMainLooper());
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (soonest != null && !soonest.toInstant().isAfter(Instant.now())) refresh();
            else updateRing();
            ticker.postDelayed(this, 1000);
        }
    };

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_main);
        store = new ReminderStore(this);
        ring = findViewById(R.id.ring);
        for (int i = 0; i < TABS.length; i++) { int page = i; Ui.click(this, TABS[i], () -> showPage(page)); }
        showPage(state == null ? 0 : state.getInt("page"));
        Ui.click(this, R.id.addReminderButton, () -> {
            if (store.all().size() >= Reminder.MAX_REMINDERS) Ui.toast(this, R.string.reminder_limit);
            else edit(0);
        });
        Ui.click(this, R.id.pauseButton, () -> {
            store.setPaused(!store.paused());
            store.addResult("", store.paused() ? "Paused all reminders" : "Resumed reminders");
            ReminderScheduler.syncAll(this, true);
            refresh();
        });
        Ui.click(this, R.id.addSubButton, () -> editSubscription(new Subscription()));
        Ui.click(this, R.id.clearButton, () -> new AlertDialog.Builder(this).setTitle(R.string.clear_history).setMessage(R.string.clear_history_warning)
                .setNegativeButton(android.R.string.cancel, null).setPositiveButton(R.string.clear, (d, w) -> { store.clearHistory(); refresh(); }).show());
        Ui.click(this, R.id.checkSms, () -> requestPermissions(new String[]{Manifest.permission.SEND_SMS}, SMS_PERMISSION));
        Ui.click(this, R.id.checkAlarm, this::openExactAlarmSettings);
        Ui.click(this, R.id.checkNotify, this::askNotifications);
        Ui.click(this, R.id.checkBattery, () -> startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)));
        ((TextView) findViewById(R.id.versionText)).setText(getString(R.string.version_info, AppUpdater.installedVersion(this)));
        Ui.click(this, R.id.updateButton, this::checkForUpdate);
        Ui.click(this, R.id.backupButton, () -> new AlertDialog.Builder(this).setTitle(R.string.backup).setMessage(R.string.backup_warning)
                .setNegativeButton(android.R.string.cancel, null).setPositiveButton(R.string.backup, (d, w) -> pickFile(
                        new Intent(Intent.ACTION_CREATE_DOCUMENT).putExtra(Intent.EXTRA_TITLE, "autoremind-backup.json"), SAVE_BACKUP)).show());
        Ui.click(this, R.id.restoreButton, () -> pickFile(new Intent(Intent.ACTION_OPEN_DOCUMENT), OPEN_BACKUP));
        findViewById(R.id.languageButton).setVisibility(Build.VERSION.SDK_INT >= 33 ? View.VISIBLE : View.GONE);
        Ui.click(this, R.id.languageButton, this::chooseLanguage);
    }

    @Override protected void onResume() {
        super.onResume();
        // A force stop cancels alarms without telling the app, so restore them whenever it is opened.
        ReminderScheduler.syncAll(this, false);
        refresh();
        ticker.post(tick);
    }
    @Override protected void onPause() { ticker.removeCallbacks(tick); super.onPause(); }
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

    private void edit(int id) { startActivity(new Intent(this, EditActivity.class).putExtra(ReminderScheduler.EXTRA_ID, id)); }

    private void openExactAlarmSettings() {
        if (Build.VERSION.SDK_INT >= 31 && !ReminderScheduler.hasExactAlarmAccess(this))
            startActivity(new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:" + getPackageName())));
    }
    private void askNotifications() {
        if (!Notifications.allowed(this)) requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, NOTIFY_PERMISSION);
    }

    private void start(Reminder r) {
        int problem = Ui.contentProblem(r);
        if (problem != 0) { Ui.toast(this, problem); edit(r.id); return; }
        if (!ReminderScheduler.canSend(this)) { requestPermissions(new String[]{Manifest.permission.SEND_SMS}, SMS_PERMISSION); return; }
        if (!ReminderScheduler.hasExactAlarmAccess(this)) {
            new AlertDialog.Builder(this).setTitle(R.string.allow_exact_alarms).setMessage(R.string.exact_alarm_help)
                    .setNegativeButton(android.R.string.cancel, null)
                    .setPositiveButton(R.string.open_settings, (d, w) -> openExactAlarmSettings()).show();
            return;
        }
        r.skipDate = null;
        r.done = false;
        if (ReminderScheduler.next(store, r) == null) { Ui.toast(this, R.string.no_send_day); return; }
        if (LocalDate.now(Scheduling.INDIA).equals(store.reservedDate(r.phone))) Ui.toast(this, R.string.today_already_used);
        r.enabled = true;
        store.save(r);
        ReminderScheduler.sync(this, store, r, true);
        askNotifications();
        ReminderWidget.refresh(this);
        refresh();
    }

    private void stop(Reminder r) {
        r.enabled = false;
        store.save(r);
        ReminderScheduler.cancel(this, r.id);
        ReminderWidget.refresh(this);
        refresh();
    }

    private void toggleSkip(Reminder r) {
        LocalDate today = LocalDate.now(Scheduling.INDIA);
        if (r.skipDate != null && !r.skipDate.isBefore(today)) r.skipDate = null;
        else {
            ZonedDateTime due = ReminderScheduler.next(store, r);
            if (due == null) return;
            r.skipDate = due.toLocalDate();
            if (ReminderScheduler.next(store, r) == null) { Ui.toast(this, R.string.skip_last); return; }
        }
        store.save(r);
        ReminderScheduler.sync(this, store, r, true);
        ReminderWidget.refresh(this);
        refresh();
    }

    private void refresh() {
        boolean eligible = ReminderScheduler.canSend(this) && ReminderScheduler.hasExactAlarmAccess(this);
        LocalDate today = LocalDate.now(Scheduling.INDIA);
        LinearLayout list = findViewById(R.id.reminderList);
        list.removeAllViews();
        soonest = null;
        int running = 0;
        for (Reminder r : store.all()) {
            if (r.enabled && !eligible) { r.enabled = false; store.save(r); ReminderScheduler.cancel(this, r.id); }
            boolean active = r.enabled && r.consent;
            ZonedDateTime due = active ? ReminderScheduler.next(store, r) : null;
            if (active) running++;
            if (due != null && !store.paused() && (soonest == null || due.isBefore(soonest))) soonest = due;

            View card = getLayoutInflater().inflate(R.layout.item_reminder, list, false);
            ((TextView) card.findViewById(R.id.itemTitle)).setText(r.title());
            TextView state = card.findViewById(R.id.itemState);
            int label = active ? (store.paused() ? R.string.paused : R.string.running) : r.done ? R.string.done : R.string.stopped;
            state.setText(label);
            state.setTextColor(getColor(label == R.string.running || label == R.string.done ? R.color.success
                    : label == R.string.paused ? R.color.warning : R.color.text_muted));
            ((TextView) card.findViewById(R.id.itemNext)).setText(due == null
                    ? getString(R.string.no_schedule) : getString(R.string.next_reminder, due.format(Ui.when())));
            ((TextView) card.findViewById(R.id.itemMessage)).setText(
                    MessageTemplate.render(r.message, due == null ? today : due.toLocalDate(), r.endDate));
            ((TextView) card.findViewById(R.id.itemRecipient)).setText(getString(R.string.preview_to, r.maskedPhone()));

            Button toggle = card.findViewById(R.id.itemToggle);
            toggle.setText(active ? R.string.stop : R.string.start);
            toggle.setOnClickListener(v -> { if (active) stop(r); else start(r); });
            Button skip = card.findViewById(R.id.itemSkip);
            skip.setVisibility(active ? View.VISIBLE : View.GONE);
            skip.setText(r.skipDate != null && !r.skipDate.isBefore(today) ? R.string.undo_skip : R.string.skip_next);
            skip.setOnClickListener(v -> toggleSkip(r));
            Button done = card.findViewById(R.id.itemDone);
            done.setVisibility(r.done ? View.GONE : View.VISIBLE);
            done.setOnClickListener(v -> new AlertDialog.Builder(this).setTitle(R.string.mark_done).setMessage(R.string.mark_done_help)
                    .setNegativeButton(android.R.string.cancel, null)
                    .setPositiveButton(R.string.mark_done, (d, w) -> { ActionReceiver.markDone(this, r.id); refresh(); }).show());
            card.findViewById(R.id.itemEdit).setOnClickListener(v -> edit(r.id));
            list.addView(card);
        }
        findViewById(R.id.emptyText).setVisibility(list.getChildCount() == 0 ? View.VISIBLE : View.GONE);

        TextView status = findViewById(R.id.statusText);
        status.setText(store.paused() ? getString(R.string.paused) : running == 0 ? getString(R.string.stopped) : getString(R.string.running_count, running));
        status.setTextColor(getColor(store.paused() ? R.color.warning : running > 0 ? R.color.success : R.color.text_primary));
        Button pause = findViewById(R.id.pauseButton);
        pause.setText(store.paused() ? R.string.resume_all : R.string.pause_all);
        pause.setVisibility(running > 0 || store.paused() ? View.VISIBLE : View.GONE);
        ((TextView) findViewById(R.id.nextText)).setText(soonest == null
                ? getString(R.string.no_schedule) : getString(R.string.next_reminder, soonest.format(Ui.when())));
        updateRing();

        check(R.id.checkSms, R.string.check_sms, ReminderScheduler.canSend(this));
        check(R.id.checkAlarm, R.string.check_alarm, ReminderScheduler.hasExactAlarmAccess(this));
        check(R.id.checkNotify, R.string.check_notify, Notifications.allowed(this));
        PowerManager power = getSystemService(PowerManager.class);
        check(R.id.checkBattery, R.string.check_battery, power != null && power.isIgnoringBatteryOptimizations(getPackageName()));

        showSubscriptions();
        ((TextView) findViewById(R.id.countersText)).setText(getString(R.string.handoff_counters, store.successCount(), store.failureCount()));
        showHistory();
    }

    private void updateRing() {
        ring.setRemaining(soonest == null ? -1 : Math.max(0, soonest.toInstant().toEpochMilli() - System.currentTimeMillis()));
    }
    private void check(int id, int label, boolean ok) {
        TextView row = findViewById(id);
        row.setText(getString(ok ? R.string.check_ok : R.string.check_todo, getString(label)));
        row.setTextColor(getColor(ok ? R.color.success : R.color.warning));
    }

    private void showSubscriptions() {
        LinearLayout list = findViewById(R.id.subList);
        list.removeAllViews();
        LocalDate today = LocalDate.now(Scheduling.INDIA);
        for (Subscription s : store.subscriptions()) {
            long left = s.daysLeft(today);
            String when = left < 0 ? getString(R.string.expired) : left == 0 ? getString(R.string.renews_today) : getString(R.string.renews_in, left);
            TextView row = new TextView(this);
            row.setText(getString(R.string.sub_row, s.name, s.amount.isEmpty() ? "" : " · " + s.amount, when, s.upcoming(today).format(Ui.date())));
            row.setTextColor(getColor(s.due(today) ? R.color.warning : R.color.text_primary));
            row.setTextSize(15);
            row.setBackgroundResource(R.drawable.bg_card);
            int pad = Math.round(16 * getResources().getDisplayMetrics().density);
            row.setPadding(pad, pad, pad, pad);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
            params.topMargin = pad / 2;
            row.setOnClickListener(v -> editSubscription(s));
            list.addView(row, params);
        }
    }

    private void editSubscription(Subscription item) {
        View form = getLayoutInflater().inflate(R.layout.dialog_subscription, null);
        EditText name = form.findViewById(R.id.subName), amount = form.findViewById(R.id.subAmount), notify = form.findViewById(R.id.subNotify);
        Button date = form.findViewById(R.id.subDate);
        Spinner cycle = form.findViewById(R.id.subCycle);
        int[] months = {1, 12, 0};
        cycle.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item,
                new String[]{getString(R.string.monthly), getString(R.string.yearly), getString(R.string.once)}));
        LocalDate[] renewal = {item.renewal != null ? item.renewal : LocalDate.now(Scheduling.INDIA).plusMonths(1)};
        name.setText(item.name);
        amount.setText(item.amount);
        notify.setText(String.valueOf(item.notifyDays));
        cycle.setSelection(item.cycleMonths == 12 ? 1 : item.cycleMonths == 0 ? 2 : 0);
        date.setText(renewal[0].format(Ui.date()));
        date.setOnClickListener(v -> new DatePickerDialog(this, (view, y, m, d) -> {
            renewal[0] = LocalDate.of(y, m + 1, d);
            date.setText(renewal[0].format(Ui.date()));
        }, renewal[0].getYear(), renewal[0].getMonthValue() - 1, renewal[0].getDayOfMonth()).show());
        Button remind = form.findViewById(R.id.subRemind);
        remind.setVisibility(item.id == 0 ? View.GONE : View.VISIBLE);
        AlertDialog.Builder dialog = new AlertDialog.Builder(this).setTitle(R.string.subscription).setView(form)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.save, (d, w) -> {
                    if (name.getText().toString().trim().isEmpty()) { Ui.toast(this, R.string.need_name); return; }
                    item.name = name.getText().toString().trim();
                    item.amount = amount.getText().toString().trim();
                    item.renewal = renewal[0];
                    item.cycleMonths = months[cycle.getSelectedItemPosition()];
                    String days = notify.getText().toString();
                    item.notifyDays = days.isEmpty() ? 3 : Math.min(60, Integer.parseInt(days));
                    store.saveSubscription(item);
                    SubscriptionReceiver.schedule(this, store);
                    askNotifications();
                    refresh();
                });
        if (item.id != 0) dialog.setNeutralButton(R.string.delete, (d, w) -> {
            store.deleteSubscription(item.id);
            SubscriptionReceiver.schedule(this, store);
            refresh();
        });
        AlertDialog shown = dialog.show();
        remind.setOnClickListener(v -> { shown.dismiss(); remindBySms(item); });
    }

    /** Opens a prefilled reminder; the number and consent are still entered by hand. */
    private void remindBySms(Subscription item) {
        if (store.all().size() >= Reminder.MAX_REMINDERS) { Ui.toast(this, R.string.reminder_limit); return; }
        LocalDate renewal = item.upcoming(LocalDate.now(Scheduling.INDIA));
        startActivity(new Intent(this, EditActivity.class)
                .putExtra(EditActivity.EXTRA_NAME, item.name)
                .putExtra(EditActivity.EXTRA_MESSAGE, getString(R.string.sub_message, item.name))
                .putExtra(EditActivity.EXTRA_END_DATE, renewal.toString()));
    }

    private void pickFile(Intent intent, int request) {
        try {
            startActivityForResult(intent.addCategory(Intent.CATEGORY_OPENABLE).setType(request == SAVE_BACKUP ? "application/json" : "*/*"), request);
        } catch (android.content.ActivityNotFoundException none) {
            Ui.toast(this, R.string.backup_failed);
        }
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null || data.getData() == null) return;
        if (requestCode == SAVE_BACKUP) saveBackup(data.getData());
        else if (requestCode == OPEN_BACKUP) readBackup(data.getData());
    }

    private void saveBackup(Uri file) {
        try (java.io.OutputStream out = getContentResolver().openOutputStream(file, "wt")) {
            out.write(store.backup().export().getBytes(java.nio.charset.StandardCharsets.UTF_8));
            Ui.toast(this, R.string.backup_saved);
        } catch (java.io.IOException | RuntimeException error) {
            Ui.toast(this, R.string.backup_failed);
        }
    }

    private void readBackup(Uri file) {
        Backup backup;
        try (java.io.InputStream in = getContentResolver().openInputStream(file)) {
            java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            for (int n; (n = in.read(buffer)) > 0; ) {
                bytes.write(buffer, 0, n);
                if (bytes.size() > 200_000) throw new java.io.IOException("Too large");
            }
            backup = Backup.parse(new String(bytes.toByteArray(), java.nio.charset.StandardCharsets.UTF_8));
        } catch (java.io.IOException | RuntimeException error) {
            Ui.toast(this, R.string.restore_invalid);
            return;
        }
        new AlertDialog.Builder(this).setTitle(R.string.restore)
                .setMessage(getString(R.string.restore_confirm, backup.reminders.size(), backup.subscriptions.size()))
                .setNegativeButton(android.R.string.cancel, null).setPositiveButton(R.string.restore, (d, w) -> {
                    for (Reminder r : store.all()) ReminderScheduler.cancel(this, r.id);
                    store.restore(backup);
                    store.addResult("", "Restored a backup; reminders are stopped");
                    ReminderScheduler.syncAll(this, true);
                    refresh();
                }).show();
    }

    private void showHistory() {
        LinearLayout list = findViewById(R.id.historyList);
        list.removeAllViews();
        String stored = store.history();
        for (String line : (stored.isEmpty() ? getString(R.string.no_attempts) : stored).split("\\n")) {
            HistoryKind kind = HistoryKind.of(line);
            TextView row = new TextView(this);
            row.setText(line);
            row.setTextSize(13);
            row.setPadding(0, Math.round(10 * getResources().getDisplayMetrics().density), 0, 0);
            row.setTextColor(getColor(kind == HistoryKind.SUCCESS ? R.color.success : kind == HistoryKind.FAILURE ? R.color.error : R.color.text_muted));
            list.addView(row);
        }
    }

    @SuppressWarnings("NewApi") // The button is hidden before API 33.
    private void chooseLanguage() {
        String[] tags = {"", "en", "ta"};
        String[] names = {getString(R.string.language_system), "English", "தமிழ்"};
        new AlertDialog.Builder(this).setTitle(R.string.language).setItems(names, (d, which) ->
                getSystemService(LocaleManager.class).setApplicationLocales(LocaleList.forLanguageTags(tags[which]))).show();
    }

    private void checkForUpdate() {
        Button button = findViewById(R.id.updateButton);
        button.setEnabled(false);
        button.setText(R.string.checking_update);
        new Thread(() -> {
            AppUpdater.Release release = null;
            boolean failed = false;
            try { release = AppUpdater.findNewer(this); }
            catch (java.io.IOException | org.json.JSONException error) { failed = true; }
            AppUpdater.Release found = release;
            boolean error = failed;
            runOnUiThread(() -> {
                button.setEnabled(true);
                button.setText(R.string.check_update);
                if (isFinishing() || isDestroyed()) return;
                if (found == null) Ui.toast(this, error ? R.string.update_check_failed : R.string.up_to_date);
                else new AlertDialog.Builder(this).setTitle(R.string.update_available)
                        .setMessage(getString(R.string.update_prompt, found.tag.replace("android-v", "v")))
                        .setNegativeButton(android.R.string.cancel, null)
                        .setPositiveButton(R.string.update_install, (d, w) -> installUpdate(found)).show();
            });
        }).start();
    }
    private void installUpdate(AppUpdater.Release release) {
        if (!getPackageManager().canRequestPackageInstalls()) {
            startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + getPackageName())));
            return;
        }
        Ui.toast(this, R.string.update_downloading);
        new Thread(() -> {
            try { AppUpdater.install(getApplicationContext(), release); }
            catch (java.io.IOException | SecurityException error) { runOnUiThread(() -> Ui.toast(this, R.string.update_download_failed)); }
        }).start();
    }

    @Override public void onRequestPermissionsResult(int requestCode, String[] perms, int[] results) {
        super.onRequestPermissionsResult(requestCode, perms, results);
        if (requestCode == SMS_PERMISSION && results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) Ui.toast(this, R.string.permission_granted_start);
        refresh();
    }
}

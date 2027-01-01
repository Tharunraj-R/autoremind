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
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;

public final class MainActivity extends Activity {
    private static final int SMS_PERMISSION = 40, NOTIFY_PERMISSION = 42, SAVE_BACKUP = 50, OPEN_BACKUP = 51, EDIT = 52, UNLOCK = 53, IMPORT_SUBS = 54, EXPORT = 55;
    static final int PICK_CONTACT = 56;
    private static final int[] PAGES = {R.id.pageHome, R.id.pageSchedule, R.id.pageActivity, R.id.pageSettings, R.id.pageDetail};
    private static final int[] TABS = {R.id.tabHome, R.id.tabSchedule, R.id.tabActivity, R.id.tabSettings};
    ReminderStore store;
    private HomeScreen home;
    private ScheduleScreen schedule;
    private ActivityScreen activity;
    private DetailScreen detail;
    private QuickSheet sheet;
    /** The tab to return to from a reminder's details. */
    private int tab;
    private boolean unlocking;
    private final Handler ticker = new Handler(Looper.getMainLooper());
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            home.tick();
            ticker.postDelayed(this, 1000);
        }
    };

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_main);
        Fonts.apply(findViewById(android.R.id.content));
        store = new ReminderStore(this);
        home = new HomeScreen(this);
        schedule = new ScheduleScreen(this);
        activity = new ActivityScreen(this);
        detail = new DetailScreen(this);
        if (state != null) detail.id = state.getInt("detail");
        for (int i = 0; i < TABS.length; i++) { int page = i; Ui.click(this, TABS[i], () -> showPage(page)); Gestures.press(findViewById(TABS[i])); }
        Gestures.press(findViewById(R.id.addReminderButton));
        showPage(state == null ? 0 : state.getInt("page"));
        Ui.click(this, R.id.addReminderButton, this::addReminder);
        Ui.click(this, R.id.importSubButton, this::pickSubscriptionFile);
        android.widget.Switch delivery = findViewById(R.id.deliverySwitch);
        delivery.setChecked(store.deliveryCheck());
        delivery.setOnCheckedChangeListener((button, checked) -> store.setDeliveryCheck(checked));
        android.widget.Switch weekly = findViewById(R.id.weeklySwitch);
        weekly.setChecked(store.weeklySummary());
        weekly.setOnCheckedChangeListener((button, checked) -> {
            store.setWeeklySummary(checked);
            WeeklySummaryReceiver.schedule(this, store);
        });
        Ui.click(this, R.id.limitButton, this::editSmsLimit);
        Ui.click(this, R.id.quietButton, this::editQuietDays);
        Ui.click(this, R.id.ownerButton, () -> SenderSettings.owner(this, store, this::refresh));
        Ui.click(this, R.id.simDefaultButton, () -> SenderSettings.sim(this, store, this::refresh));
        Ui.click(this, R.id.mailButton, () -> SenderSettings.mail(this, this::refresh));
        Ui.click(this, R.id.mailTestButton, () -> SenderSettings.testMail(this));
        android.widget.Switch sign = findViewById(R.id.signSwitch);
        sign.setChecked(store.signMessages());
        sign.setOnCheckedChangeListener((button, checked) -> {
            if (checked && store.ownerName().isEmpty()) { button.setChecked(false); Ui.toast(this, R.string.need_owner); return; }
            store.setSignMessages(checked);
            refresh();
        });
        android.widget.Switch lock = findViewById(R.id.lockSwitch);
        lock.setChecked(store.lockEnabled());
        lock.setOnCheckedChangeListener((button, checked) -> {
            if (checked && !getSystemService(android.app.KeyguardManager.class).isDeviceSecure()) {
                button.setChecked(false);
                Ui.toast(this, R.string.lock_needs_screen_lock);
                return;
            }
            store.setLockEnabled(checked);
            if (checked) AppLock.unlocked();
        });
        Ui.click(this, R.id.addSubButton, () -> editSubscription(new Subscription()));
        Ui.click(this, R.id.clearButton, () -> new AlertDialog.Builder(this).setTitle(R.string.clear_history).setMessage(R.string.clear_history_warning)
                .setNegativeButton(android.R.string.cancel, null).setPositiveButton(R.string.clear, (d, w) -> { store.clearHistory(); refresh(); }).show());
        Ui.click(this, R.id.checkSms, () -> requestPermissions(new String[]{Manifest.permission.SEND_SMS}, SMS_PERMISSION));
        Ui.click(this, R.id.checkAlarm, this::openExactAlarmSettings);
        Ui.click(this, R.id.checkNotify, this::askNotifications);
        // The app's own page, where Battery usage can be set to unrestricted.
        Ui.click(this, R.id.checkBattery, () -> startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()))));
        ((TextView) findViewById(R.id.versionText)).setText(getString(R.string.version_info, AppUpdater.installedVersion(this)));
        Ui.click(this, R.id.updateButton, this::checkForUpdate);
        Support.bind(this);
        Ui.click(this, R.id.backupButton, this::promptBackup);
        Ui.click(this, R.id.exportButton, () -> pickFile(
                new Intent(Intent.ACTION_CREATE_DOCUMENT).putExtra(Intent.EXTRA_TITLE, "autoremind-history.csv"), EXPORT));
        Ui.click(this, R.id.restoreButton, () -> pickFile(new Intent(Intent.ACTION_OPEN_DOCUMENT), OPEN_BACKUP));
        findViewById(R.id.languageButton).setVisibility(Build.VERSION.SDK_INT >= 33 ? View.VISIBLE : View.GONE);
        Ui.click(this, R.id.languageButton, this::chooseLanguage);
    }

    @Override protected void onResume() {
        super.onResume();
        requireUnlock();
        // A force stop cancels alarms without telling the app, so restore them whenever it is opened.
        ReminderScheduler.syncAll(this, false);
        WeeklySummaryReceiver.schedule(this, store);
        refresh();
        ticker.post(tick);
        if (sheet != null && AppLock.required(this)) sheet.dismiss();
    }
    @Override protected void onStart() { super.onStart(); AppLock.onStart(); }
    @Override protected void onStop() { AppLock.onStop(); super.onStop(); }

    /** Hides the screen until the phone's own lock check succeeds. */
    @SuppressWarnings("deprecation") // Works from API 26 and offers fingerprint where set up.
    private void requireUnlock() {
        boolean required = AppLock.required(this);
        findViewById(android.R.id.content).setVisibility(required ? View.INVISIBLE : View.VISIBLE);
        if (!required || unlocking) return;
        Intent check = getSystemService(android.app.KeyguardManager.class)
                .createConfirmDeviceCredentialIntent(getString(R.string.app_name), getString(R.string.unlock_prompt));
        if (check == null) return;
        unlocking = true;
        startActivityForResult(check, UNLOCK);
    }

    void editSmsLimit() {
        EditText input = new EditText(this);
        input.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        input.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(4)});
        input.setHint(R.string.limit_hint);
        if (store.smsLimit() > 0) input.setText(String.valueOf(store.smsLimit()));
        new AlertDialog.Builder(this).setTitle(R.string.sms_limit).setView(input).setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.save, (d, w) -> {
                    String text = input.getText().toString();
                    store.setSmsLimit(text.isEmpty() ? 0 : Integer.parseInt(text));
                    refresh();
                }).show();
    }

    @Override protected void onPause() { ticker.removeCallbacks(tick); super.onPause(); }
    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        for (int i = 0; i < PAGES.length; i++) if (findViewById(PAGES[i]).getVisibility() == View.VISIBLE) state.putInt("page", i);
        state.putInt("detail", detail.id);
    }
    void showPage(int page) {
        if (page < TABS.length) tab = page;
        for (int i = 0; i < PAGES.length; i++) {
            View view = findViewById(PAGES[i]);
            boolean show = i == page;
            if (show && view.getVisibility() != View.VISIBLE) {
                view.setAlpha(0f);
                view.setTranslationY(24 * getResources().getDisplayMetrics().density);
                view.animate().alpha(1f).translationY(0f).setDuration(220);
            }
            view.setVisibility(show ? View.VISIBLE : View.GONE);
        }
        for (int i = 0; i < TABS.length; i++) findViewById(TABS[i]).setSelected(i == tab);
    }

    void openDetail(int id) {
        detail.id = id;
        detail.show();
        findViewById(R.id.pageDetail).scrollTo(0, 0);
        showPage(TABS.length);
    }

    void closeDetail() {
        if (findViewById(R.id.pageDetail).getVisibility() == View.VISIBLE) showPage(tab);
    }

    @SuppressWarnings({"deprecation", "GestureBackNavigation"}) // The app targets API 35, where this is still delivered.
    @Override public void onBackPressed() {
        if (findViewById(R.id.pageDetail).getVisibility() == View.VISIBLE) closeDetail();
        else super.onBackPressed();
    }

    /** A left swipe: pause a running reminder or delete it, after asking. */
    void swipedAway(int id) {
        Reminder r = store.get(id);
        if (r == null) return;
        if (!r.enabled) { confirmDelete(id); return; }
        new AlertDialog.Builder(this).setTitle(r.title()).setMessage(R.string.swipe_help)
                .setNegativeButton(android.R.string.cancel, null)
                .setNeutralButton(R.string.delete, (d, w) -> confirmDelete(id))
                .setPositiveButton(R.string.pause, (d, w) -> {
                    Reminder latest = store.get(id);
                    if (latest != null) stop(latest);
                }).show();
    }

    void confirmDelete(int id) {
        new AlertDialog.Builder(this).setTitle(R.string.delete).setMessage(R.string.delete_reminder_help)
                .setNegativeButton(android.R.string.cancel, null).setPositiveButton(R.string.delete, (d, w) -> {
                    ReminderScheduler.cancel(this, id);
                    store.delete(id);
                    ReminderWidget.refresh(this);
                    closeDetail();
                    refresh();
                }).show();
    }

    /** Continues what the bottom sheet started, in the full editor. */
    void editDraft(Reminder draft) {
        startActivityForResult(new Intent(this, EditActivity.class)
                .putExtra(EditActivity.EXTRA_DRAFT, draft.toJson().toString()), EDIT);
    }

    String channel(Reminder r) {
        if (!r.bySms) return getString(R.string.email_channel);
        return getString(r.email.isEmpty() ? R.string.sms : R.string.sms_and_email);
    }

    void openSchedule(LocalDate day) {
        schedule.select(day);
        schedule.show();
        showPage(1);
    }

    void togglePause() {
        store.setPaused(!store.paused());
        store.addResult("", store.paused() ? "Paused all reminders" : "Resumed reminders");
        ReminderScheduler.syncAll(this, true);
        refresh();
    }

    boolean batteryUnrestricted() {
        PowerManager power = getSystemService(PowerManager.class);
        return power != null && power.isIgnoringBatteryOptimizations(getPackageName());
    }

    void promptBackup() {
        new AlertDialog.Builder(this).setTitle(R.string.backup).setMessage(R.string.backup_warning)
                .setNegativeButton(android.R.string.cancel, null).setPositiveButton(R.string.backup, (d, w) -> pickFile(
                        new Intent(Intent.ACTION_CREATE_DOCUMENT).putExtra(Intent.EXTRA_TITLE, "autoremind-backup.json"), SAVE_BACKUP)).show();
    }

    void pickSubscriptionFile() { pickFile(new Intent(Intent.ACTION_OPEN_DOCUMENT), IMPORT_SUBS); }

    /** A new reminder with the same message and plan. The number and consent are entered fresh. */
    void duplicate(Reminder source) {
        if (store.all().size() >= Reminder.MAX_REMINDERS) { Ui.toast(this, R.string.reminder_limit); return; }
        startActivityForResult(new Intent(this, EditActivity.class)
                .putExtra(EditActivity.EXTRA_COPY_OF, source.id), EDIT);
    }

    void addEmailReminder() { openSheet(true); }

    void setUpMail() { SenderSettings.mail(this, this::refresh); }

    void addReminder() { openSheet(false); }

    private void openSheet(boolean emailOnly) {
        if (store.all().size() >= Reminder.MAX_REMINDERS) { Ui.toast(this, R.string.reminder_limit); return; }
        sheet = new QuickSheet(this, emailOnly);
        sheet.show();
    }

    void edit(int id) { startActivityForResult(new Intent(this, EditActivity.class).putExtra(ReminderScheduler.EXTRA_ID, id), EDIT); }

    private void openExactAlarmSettings() {
        if (Build.VERSION.SDK_INT >= 31 && !ReminderScheduler.hasExactAlarmAccess(this))
            startActivity(new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:" + getPackageName())));
    }
    private void askNotifications() {
        if (!Notifications.allowed(this)) requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, NOTIFY_PERMISSION);
    }

    void start(Reminder r) {
        int problem = Ui.contentProblem(r);
        if (problem != 0) { Ui.toast(this, problem); edit(r.id); return; }
        if (!r.dryRun && !r.email.isEmpty() && !new MailAccount(this).configured()) { Ui.toast(this, R.string.need_mail_account); showPage(3); return; }
        if (r.bySms && !ReminderScheduler.canSend(this)) { requestPermissions(new String[]{Manifest.permission.SEND_SMS}, SMS_PERMISSION); return; }
        if (!ReminderScheduler.hasExactAlarmAccess(this)) {
            new AlertDialog.Builder(this).setTitle(R.string.allow_exact_alarms).setMessage(R.string.exact_alarm_help)
                    .setNegativeButton(android.R.string.cancel, null)
                    .setPositiveButton(R.string.open_settings, (d, w) -> openExactAlarmSettings()).show();
            return;
        }
        r.skipDate = null;
        r.done = false;
        r.missedDate = null;
        // Starting again after the limit is a fresh run.
        if (r.sendLimitReached()) r.sentCount = 0;
        r.armedAt = 0;
        if (ReminderScheduler.next(store, r) == null) { Ui.toast(this, R.string.no_send_day); return; }
        if (DailyReservation.used(LocalDate.now(Scheduling.INDIA), store.reservedDate(r))) Ui.toast(this, R.string.today_already_used);
        r.enabled = true;
        store.save(r);
        ReminderScheduler.sync(this, store, r, true);
        askNotifications();
        ReminderWidget.refresh(this);
        refresh();
    }

    void stop(Reminder r) {
        r.enabled = false;
        store.save(r);
        ReminderScheduler.cancel(this, r.id);
        ReminderWidget.refresh(this);
        refresh();
    }

    void toggleSkip(Reminder r) {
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

    void refresh() {
        boolean sms = ReminderScheduler.canSend(this), alarm = ReminderScheduler.hasExactAlarmAccess(this);
        for (Reminder r : store.all()) {
            if (r.enabled && (!alarm || r.bySms && !sms)) { r.enabled = false; store.save(r); ReminderScheduler.cancel(this, r.id); }
        }
        home.show();
        schedule.show();
        activity.show();
        if (findViewById(R.id.pageDetail).getVisibility() == View.VISIBLE) detail.show();

        check(R.id.checkSms, R.string.check_sms, ReminderScheduler.canSend(this));
        check(R.id.checkAlarm, R.string.check_alarm, ReminderScheduler.hasExactAlarmAccess(this));
        check(R.id.checkNotify, R.string.check_notify, Notifications.allowed(this));
        check(R.id.checkBattery, R.string.check_battery, batteryUnrestricted());

        showSubscriptions();
        java.math.BigDecimal monthly = java.math.BigDecimal.ZERO;
        for (Subscription s : store.subscriptions()) monthly = monthly.add(s.monthlyCost());
        TextView spend = findViewById(R.id.spendText);
        spend.setVisibility(monthly.signum() > 0 ? View.VISIBLE : View.GONE);
        spend.setText(getString(R.string.spend, monthly.toPlainString(), monthly.multiply(java.math.BigDecimal.valueOf(12)).toPlainString()));
        ((TextView) findViewById(R.id.limitText)).setText(store.smsLimit() > 0
                ? getString(R.string.limit_used, store.smsUsedThisMonth(), store.smsLimit())
                : getString(R.string.limit_none, store.smsUsedThisMonth()));
        MailAccount account = new MailAccount(this);
        ((Button) findViewById(R.id.ownerButton)).setText(getString(R.string.owner_value,
                store.ownerName().isEmpty() ? getString(R.string.not_set) : store.ownerName()));
        ((Button) findViewById(R.id.simDefaultButton)).setText(getString(R.string.sim_value,
                store.defaultSim() < 0 ? getString(R.string.phone_default_sim) : store.defaultSimLabel()));
        ((Button) findViewById(R.id.mailButton)).setText(getString(R.string.mail_value,
                account.configured() ? account.address() : getString(R.string.not_set)));
        findViewById(R.id.mailTestButton).setVisibility(account.configured() ? View.VISIBLE : View.GONE);
        ((Button) findViewById(R.id.quietButton)).setText(getString(R.string.quiet_count, store.quietDays().size()));
        Fonts.apply(findViewById(android.R.id.content));
    }

    void confirmMissed(int id) {
        new AlertDialog.Builder(this).setTitle(R.string.send_missed).setMessage(R.string.send_missed_help)
                .setNegativeButton(R.string.dont_send, (d, w) -> {
                    Reminder r = store.get(id);
                    if (r != null) { r.missedDate = null; store.save(r); }
                    refresh();
                })
                .setPositiveButton(R.string.send_sms, (d, w) -> {
                    Reminder r = store.get(id);
                    // Read again: it may have been stopped while the dialog was open.
                    if (r != null && r.enabled && r.consent && !store.paused()) {
                        Sender.attempt(this, store, r, LocalDate.now(Scheduling.INDIA), this::refresh);
                        r = store.get(id);
                        r.missedDate = null;
                        store.save(r);
                        ReminderScheduler.sync(this, store, r, true);
                    }
                    refresh();
                }).show();
    }

    void editQuietDays() {
        java.util.TreeSet<LocalDate> days = store.quietDays();
        List<LocalDate> list = new ArrayList<>(days);
        String[] labels = new String[list.size()];
        for (int i = 0; i < labels.length; i++) labels[i] = "✕  " + list.get(i).format(Ui.date());
        new AlertDialog.Builder(this).setTitle(R.string.quiet_days)
                .setItems(labels, (d, which) -> { days.remove(list.get(which)); saveQuietDays(days); })
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.add_date, (d, w) -> {
                    LocalDate now = LocalDate.now(Scheduling.INDIA);
                    new DatePickerDialog(this, (view, y, m, day) -> { days.add(LocalDate.of(y, m + 1, day)); saveQuietDays(days); },
                            now.getYear(), now.getMonthValue() - 1, now.getDayOfMonth()).show();
                }).show();
    }
    private void saveQuietDays(java.util.Set<LocalDate> days) {
        store.setQuietDays(days);
        ReminderScheduler.syncAll(this, true);
        refresh();
    }

    String repeatText(int days) {
        if (days == Scheduling.ALL_DAYS) return getString(R.string.daily);
        if (days == Reminder.WEEKDAYS) return getString(R.string.weekdays);
        if (days == Reminder.WEEKENDS) return getString(R.string.weekends);
        int[] names = {R.string.day0, R.string.day1, R.string.day2, R.string.day3, R.string.day4, R.string.day5, R.string.day6};
        List<String> chosen = new ArrayList<>();
        for (int i = 0; i < names.length; i++) if ((days & (1 << i)) != 0) chosen.add(getString(names[i]));
        return String.join(", ", chosen);
    }

    private void check(int id, int label, boolean ok) {
        TextView row = findViewById(id);
        row.setText(getString(ok ? R.string.check_ok : R.string.check_todo, getString(label)));
        row.setTextColor(getColor(ok ? R.color.primary : R.color.warning));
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

    void editSubscription(Subscription item) {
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
        startActivityForResult(new Intent(this, EditActivity.class)
                .putExtra(EditActivity.EXTRA_NAME, item.name)
                .putExtra(EditActivity.EXTRA_MESSAGE, getString(R.string.sub_message, item.name))
                .putExtra(EditActivity.EXTRA_END_DATE, renewal.toString()), EDIT);
    }

    private void pickFile(Intent intent, int request) {
        try {
            startActivityForResult(intent.addCategory(Intent.CATEGORY_OPENABLE).setType(request == SAVE_BACKUP ? "application/json" : request == EXPORT ? "text/csv" : "*/*"), request);
        } catch (android.content.ActivityNotFoundException none) {
            Ui.toast(this, R.string.backup_failed);
        }
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == UNLOCK) {
            unlocking = false;
            if (resultCode == RESULT_OK) AppLock.unlocked();
            else finish();
            return;
        }
        if (resultCode != RESULT_OK || data == null) return;
        if (requestCode == PICK_CONTACT) { pickedContact(data.getData()); return; }
        if (requestCode == EDIT) {
            Reminder saved = store.get(data.getIntExtra(ReminderScheduler.EXTRA_ID, 0));
            if (saved != null) start(saved);
            return;
        }
        if (data.getData() == null) return;
        if (requestCode == SAVE_BACKUP) saveBackup(data.getData());
        else if (requestCode == EXPORT) exportHistory(data.getData());
        else if (requestCode == OPEN_BACKUP) readBackup(data.getData());
        else if (requestCode == IMPORT_SUBS) importSubscriptions(data.getData());
    }

    private void pickedContact(Uri contact) {
        if (contact == null || sheet == null) return;
        String[] columns = {android.provider.ContactsContract.CommonDataKinds.Phone.NUMBER,
                android.provider.ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME};
        try (android.database.Cursor cursor = getContentResolver().query(contact, columns, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) sheet.contact(PhoneNumbers.clean(cursor.getString(0)), cursor.getString(1));
        }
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
        try {
            backup = Backup.parse(readText(file));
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

    private void exportHistory(Uri file) {
        try (java.io.OutputStream out = getContentResolver().openOutputStream(file, "wt")) {
            out.write(ActivityStats.csv(ActivityLog.parse(store.history())).getBytes(java.nio.charset.StandardCharsets.UTF_8));
            Ui.toast(this, R.string.export_saved);
        } catch (java.io.IOException | RuntimeException error) {
            Ui.toast(this, R.string.export_failed);
        }
    }

    private String readText(Uri file) throws java.io.IOException {
        try (java.io.InputStream in = getContentResolver().openInputStream(file)) {
            java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            for (int n; (n = in.read(buffer)) > 0; ) {
                bytes.write(buffer, 0, n);
                if (bytes.size() > 200_000) throw new java.io.IOException("Too large");
            }
            return new String(bytes.toByteArray(), java.nio.charset.StandardCharsets.UTF_8);
        }
    }

    private void importSubscriptions(Uri file) {
        CsvImport found;
        try {
            found = CsvImport.parse(readText(file), store.subscriptions());
        } catch (java.io.IOException | RuntimeException error) {
            Ui.toast(this, R.string.import_failed);
            return;
        }
        if (found.items.isEmpty()) {
            new AlertDialog.Builder(this).setTitle(R.string.import_subscriptions).setMessage(R.string.import_help)
                    .setPositiveButton(android.R.string.ok, null).show();
            return;
        }
        new AlertDialog.Builder(this).setTitle(R.string.import_subscriptions)
                .setMessage(getString(R.string.import_confirm, found.items.size(), found.skipped))
                .setNegativeButton(android.R.string.cancel, null).setPositiveButton(R.string.save, (d, w) -> {
                    for (Subscription item : found.items) store.saveSubscription(item);
                    SubscriptionReceiver.schedule(this, store);
                    askNotifications();
                    refresh();
                }).show();
    }

    @android.annotation.TargetApi(33) // The button is shown only on Android 13 and newer.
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
            int problem = 0;
            try { release = AppUpdater.findNewer(this); }
            catch (AppUpdater.NoReleaseException none) { problem = R.string.update_none_published; }
            catch (java.io.IOException | org.json.JSONException error) { problem = R.string.update_check_failed; }
            AppUpdater.Release found = release;
            int message = problem != 0 ? problem : R.string.up_to_date;
            runOnUiThread(() -> {
                button.setEnabled(true);
                button.setText(R.string.check_update);
                if (isFinishing() || isDestroyed()) return;
                if (found == null) Ui.toast(this, message);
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
        if (requestCode == SenderSettings.PHONE_PERMISSION) {
            if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) SenderSettings.sim(this, store, this::refresh);
            else Ui.toast(this, R.string.sim_permission_needed);
        }
        if (requestCode == SMS_PERMISSION && results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) Ui.toast(this, R.string.permission_granted_start);
        refresh();
    }
}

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
import android.widget.ImageView;
import android.widget.TextView;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class MainActivity extends Activity {
    private static final int SMS_PERMISSION = 40, NOTIFY_PERMISSION = 42, SAVE_BACKUP = 50, OPEN_BACKUP = 51, EDIT = 52, UNLOCK = 53;
    private static final int[] PAGES = {R.id.pageHome, R.id.pageSchedule, R.id.pageActivity, R.id.pageSettings};
    private static final int[] TABS = {R.id.tabHome, R.id.tabSchedule, R.id.tabActivity, R.id.tabSettings};
    private ReminderStore store;
    private CountdownRingView ring;
    private static final int[] FILTERS = {R.id.filterAll, R.id.filterSent, R.id.filterPending, R.id.filterFailed};
    private static final DateTimeFormatter LOG_DATE = DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.ENGLISH);
    private ZonedDateTime soonest;
    private Reminder soonestReminder;
    private int filter;
    private boolean unlocking;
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
        // "Auto" in white, "Remind" in green.
        android.text.SpannableString brand = new android.text.SpannableString(getString(R.string.app_name));
        brand.setSpan(new android.text.style.ForegroundColorSpan(getColor(R.color.text_primary)), 0, 4, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        ((TextView) findViewById(R.id.brand)).setText(brand);
        for (int i = 0; i < TABS.length; i++) { int page = i; Ui.click(this, TABS[i], () -> showPage(page)); }
        showPage(state == null ? 0 : state.getInt("page"));
        Ui.click(this, R.id.addReminderButton, this::addReminder);
        Ui.click(this, R.id.addReminderButton2, this::addReminder);
        Ui.click(this, R.id.viewSchedule, () -> showPage(1));
        Ui.click(this, R.id.attention, () -> showPage(3));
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
        for (int i = 0; i < FILTERS.length; i++) { int which = i; Ui.click(this, FILTERS[i], () -> { filter = which; showActivity(); }); }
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
        // The app's own page, where Battery usage can be set to unrestricted.
        Ui.click(this, R.id.checkBattery, () -> startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()))));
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
        requireUnlock();
        // A force stop cancels alarms without telling the app, so restore them whenever it is opened.
        ReminderScheduler.syncAll(this, false);
        refresh();
        ticker.post(tick);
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

    private void editSmsLimit() {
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

    private void showEvent(ActivityLog.Entry entry, String title) {
        StringBuilder text = new StringBuilder(entry.date).append("\n\n").append(String.join("\n", entry.events));
        for (Reminder r : store.all()) {
            if (r.title().equals(entry.label)) {
                text.append("\n\n").append(getString(R.string.current_message)).append('\n').append(r.message);
                break;
            }
        }
        new AlertDialog.Builder(this).setTitle(title).setMessage(text).setPositiveButton(android.R.string.ok, null).show();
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

    private void addReminder() {
        if (store.all().size() >= Reminder.MAX_REMINDERS) Ui.toast(this, R.string.reminder_limit);
        else edit(0);
    }
    private void edit(int id) { startActivityForResult(new Intent(this, EditActivity.class).putExtra(ReminderScheduler.EXTRA_ID, id), EDIT); }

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
        if (!r.email.isEmpty() && !new MailAccount(this).configured()) { Ui.toast(this, R.string.need_mail_account); showPage(3); return; }
        if (!ReminderScheduler.canSend(this)) { requestPermissions(new String[]{Manifest.permission.SEND_SMS}, SMS_PERMISSION); return; }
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
        soonestReminder = null;
        int running = 0;
        List<Reminder> upcoming = new ArrayList<>();
        for (Reminder r : store.all()) {
            if (r.enabled && !eligible) { r.enabled = false; store.save(r); ReminderScheduler.cancel(this, r.id); }
            boolean active = r.enabled && r.consent;
            ZonedDateTime due = active ? ReminderScheduler.next(store, r) : null;
            if (active) running++;
            if (due != null && !store.paused() && (soonest == null || due.isBefore(soonest))) { soonest = due; soonestReminder = r; }
            if (!r.done) upcoming.add(r);
            list.addView(card(r, active, due, today, list));
        }
        findViewById(R.id.emptyText).setVisibility(list.getChildCount() == 0 ? View.VISIBLE : View.GONE);

        TextView status = findViewById(R.id.statusText);
        status.setText(store.paused() ? getString(R.string.paused) : running == 0 ? getString(R.string.stopped) : getString(R.string.active_automation));
        status.setTextColor(getColor(store.paused() ? R.color.warning : running > 0 ? R.color.primary : R.color.text_muted));
        Button pause = findViewById(R.id.pauseButton);
        pause.setText(store.paused() ? R.string.resume : R.string.pause);
        pause.setVisibility(running > 0 || store.paused() ? View.VISIBLE : View.GONE);
        updateRing();

        ((TextView) findViewById(R.id.statSent)).setText(String.valueOf(store.successCount()));
        ((TextView) findViewById(R.id.statScheduled)).setText(String.valueOf(running));
        ((TextView) findViewById(R.id.statFailed)).setText(String.valueOf(store.failureCount()));
        showUpcoming(upcoming);

        boolean sms = ReminderScheduler.canSend(this), alarm = ReminderScheduler.hasExactAlarmAccess(this), notify = Notifications.allowed(this);
        check(R.id.checkSms, R.string.check_sms, sms);
        check(R.id.checkAlarm, R.string.check_alarm, alarm);
        check(R.id.checkNotify, R.string.check_notify, notify);
        PowerManager power = getSystemService(PowerManager.class);
        boolean battery = power != null && power.isIgnoringBatteryOptimizations(getPackageName());
        check(R.id.checkBattery, R.string.check_battery, battery);
        findViewById(R.id.attention).setVisibility(sms && alarm && notify && battery ? View.GONE : View.VISIBLE);

        showSubscriptions();
        showActivity();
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
    }

    private View card(Reminder r, boolean active, ZonedDateTime due, LocalDate today, LinearLayout parent) {
        View card = getLayoutInflater().inflate(R.layout.item_reminder, parent, false);
        ((TextView) card.findViewById(R.id.itemTitle)).setText(r.title());
        TextView state = card.findViewById(R.id.itemState);
        int label = active ? (store.paused() ? R.string.paused : R.string.running) : r.done ? R.string.done : R.string.stopped;
        state.setText(label);
        state.setTextColor(getColor(label == R.string.running || label == R.string.done ? R.color.primary
                : label == R.string.paused ? R.color.warning : R.color.text_muted));
        ((TextView) card.findViewById(R.id.itemNext)).setText(due == null
                ? getString(R.string.no_schedule) : getString(R.string.next_reminder, due.format(Ui.when())));
        ((TextView) card.findViewById(R.id.itemMessage)).setText(
                store.sign(MessageTemplate.render(r.messageFor(r.sentCount), due == null ? today : due.toLocalDate(), r.endDate)));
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
        Button late = card.findViewById(R.id.itemSendMissed);
        boolean missed = active && !store.paused() && today.equals(r.missedDate) && !today.equals(store.reservedDate(r.phone));
        late.setVisibility(missed ? View.VISIBLE : View.GONE);
        late.setOnClickListener(v -> confirmMissed(r.id));
        return card;
    }

    private void confirmMissed(int id) {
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

    private void editQuietDays() {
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

    /** Up to three reminders: running ones in send order, then stopped ones. */
    private void showUpcoming(List<Reminder> reminders) {
        reminders.sort(java.util.Comparator.comparingLong(r -> {
            ZonedDateTime due = r.enabled ? ReminderScheduler.next(store, r) : null;
            return due == null ? Long.MAX_VALUE : due.toEpochSecond();
        }));
        LinearLayout list = findViewById(R.id.upcomingList);
        list.removeAllViews();
        for (Reminder r : reminders.subList(0, Math.min(3, reminders.size()))) {
            View row = getLayoutInflater().inflate(R.layout.row_entry, list, false);
            ((ImageView) row.findViewById(R.id.rowIcon)).setImageResource(R.drawable.ic_chat);
            ((TextView) row.findViewById(R.id.rowTitle)).setText(r.title());
            ((TextView) row.findViewById(R.id.rowSubtitle)).setText(getString(R.string.row_schedule, repeatText(r.days), clock(r.hour, r.minute)));
            boolean next = soonestReminder != null && soonestReminder.id == r.id;
            badge(row.findViewById(R.id.rowBadge), next ? getString(R.string.next_badge) : r.enabled ? "›" : getString(R.string.stopped),
                    next ? R.color.primary : R.color.text_muted);
            row.findViewById(R.id.rowTime).setVisibility(View.GONE);
            row.setOnClickListener(v -> showPage(1));
            list.addView(row);
        }
        findViewById(R.id.upcomingEmpty).setVisibility(reminders.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private String repeatText(int days) {
        if (days == Scheduling.ALL_DAYS) return getString(R.string.daily);
        int[] names = {R.string.day0, R.string.day1, R.string.day2, R.string.day3, R.string.day4, R.string.day5, R.string.day6};
        List<String> chosen = new ArrayList<>();
        for (int i = 0; i < names.length; i++) if ((days & (1 << i)) != 0) chosen.add(getString(names[i]));
        return String.join(", ", chosen);
    }
    private static String clock(int hour, int minute) {
        return java.time.LocalTime.of(hour, minute).format(DateTimeFormatter.ofPattern("hh:mm a", Locale.ENGLISH));
    }
    private void badge(TextView view, String text, int color) {
        view.setText(text);
        view.setTextColor(getColor(color));
    }

    private void updateRing() {
        if (soonest == null) ring.show("--:--", getString(R.string.no_schedule), -1);
        else ring.show(clock(soonest.getHour(), soonest.getMinute()), getString(R.string.ring_subtitle, soonestReminder.title()),
                Math.max(0, soonest.toInstant().toEpochMilli() - System.currentTimeMillis()));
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
        startActivityForResult(new Intent(this, EditActivity.class)
                .putExtra(EditActivity.EXTRA_NAME, item.name)
                .putExtra(EditActivity.EXTRA_MESSAGE, getString(R.string.sub_message, item.name))
                .putExtra(EditActivity.EXTRA_END_DATE, renewal.toString()), EDIT);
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
        if (requestCode == UNLOCK) {
            unlocking = false;
            if (resultCode == RESULT_OK) AppLock.unlocked();
            else finish();
            return;
        }
        if (resultCode != RESULT_OK || data == null) return;
        if (requestCode == EDIT) {
            Reminder saved = store.get(data.getIntExtra(ReminderScheduler.EXTRA_ID, 0));
            if (saved != null) start(saved);
            return;
        }
        if (data.getData() == null) return;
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

    /** One card per day, filtered by the selected chip. */
    private void showActivity() {
        for (int i = 0; i < FILTERS.length; i++) findViewById(FILTERS[i]).setSelected(i == filter);
        LinearLayout list = findViewById(R.id.activityList);
        list.removeAllViews();
        LinearLayout day = null;
        String date = null;
        for (ActivityLog.Entry entry : ActivityLog.parse(store.history())) {
            ActivityLog.Status status = entry.status;
            if (filter == 1 && status != ActivityLog.Status.SENT && status != ActivityLog.Status.DELIVERED) continue;
            if (filter == 2 && status != ActivityLog.Status.PENDING) continue;
            if (filter == 3 && status != ActivityLog.Status.FAILED) continue;
            if (!entry.date.equals(date)) {
                date = entry.date;
                day = (LinearLayout) getLayoutInflater().inflate(R.layout.card_day, list, false);
                ((TextView) day.findViewById(R.id.dayTitle)).setText(dayTitle(date));
                list.addView(day);
            }
            View row = getLayoutInflater().inflate(R.layout.row_entry, day, false);
            ((ImageView) row.findViewById(R.id.rowIcon)).setImageResource(status == ActivityLog.Status.INFO ? R.drawable.ic_info : R.drawable.ic_chat);
            ((TextView) row.findViewById(R.id.rowTitle)).setText(entry.label.isEmpty() ? getString(R.string.sms) : entry.label);
            ((TextView) row.findViewById(R.id.rowSubtitle)).setText(entry.detail);
            ((TextView) row.findViewById(R.id.rowTime)).setText(entry.time);
            TextView badge = row.findViewById(R.id.rowBadge);
            if (status == ActivityLog.Status.INFO) badge.setVisibility(View.GONE);
            else if (status == ActivityLog.Status.FAILED) badge(badge, getString(R.string.status_failed), R.color.error);
            else if (status == ActivityLog.Status.PENDING) badge(badge, getString(R.string.status_pending), R.color.warning);
            else badge(badge, getString(status == ActivityLog.Status.DELIVERED ? R.string.status_delivered : R.string.status_sent), R.color.primary);
            String title = ((TextView) row.findViewById(R.id.rowTitle)).getText().toString();
            row.setOnClickListener(v -> showEvent(entry, title));
            day.addView(row);
        }
        findViewById(R.id.activityEmpty).setVisibility(list.getChildCount() == 0 ? View.VISIBLE : View.GONE);
    }

    private String dayTitle(String stored) {
        try {
            LocalDate day = LocalDate.parse(stored, LOG_DATE), today = LocalDate.now(Scheduling.INDIA);
            String text = day.format(Ui.date());
            if (day.equals(today)) return getString(R.string.today, text);
            return day.equals(today.minusDays(1)) ? getString(R.string.yesterday, text) : text;
        } catch (java.time.DateTimeException other) {
            return stored;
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
        if (requestCode == SenderSettings.PHONE_PERMISSION) {
            if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) SenderSettings.sim(this, store, this::refresh);
            else Ui.toast(this, R.string.sim_permission_needed);
        }
        if (requestCode == SMS_PERMISSION && results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) Ui.toast(this, R.string.permission_granted_start);
        refresh();
    }
}

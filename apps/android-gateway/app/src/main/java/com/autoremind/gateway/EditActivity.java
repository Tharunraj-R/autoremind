package com.autoremind.gateway;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.database.Cursor;
import android.provider.ContactsContract.CommonDataKinds.Phone;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.telephony.SmsMessage;
import android.telephony.SubscriptionInfo;
import android.telephony.SubscriptionManager;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.PopupMenu;
import android.widget.Spinner;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.ToggleButton;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.json.JSONException;
import org.json.JSONObject;

/** Creates or edits one reminder. A running reminder is read-only until stopped. */
public final class EditActivity extends Activity {
    private static final int SMS_PERMISSION = 40, PHONE_PERMISSION = 41, PICK_CONTACT = 50;
    /** Prefill for a new reminder created from a subscription. */
    static final String EXTRA_COPY_OF = "copyOf", EXTRA_DRAFT = "draft";
    static final String EXTRA_NAME = "name", EXTRA_MESSAGE = "message", EXTRA_END_DATE = "endDate";
    private static final int[] DAY_IDS = {R.id.day0, R.id.day1, R.id.day2, R.id.day3, R.id.day4, R.id.day5, R.id.day6};
    private ReminderStore store;
    private Reminder draft;
    private EditText name, phone, message, variants, maxSends, email;
    private String consentEmail = "";
    private String savedPhone = "";
    private CheckBox consent;
    private Spinner sims;
    private String consentPhone = "";
    private boolean locked;
    /** True while the day chips are shown for a hand-picked repeat. */
    private boolean customDays;
    /** The Email channel is switched on; the address may still be empty. */
    private boolean byEmail;
    private final List<Integer> subscriptionIds = new ArrayList<>();

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_edit);
        store = new ReminderStore(this);
        Reminder saved = store.get(getIntent().getIntExtra(ReminderScheduler.EXTRA_ID, 0));
        draft = saved != null ? saved : new Reminder();
        if (saved == null && getIntent().hasExtra(EXTRA_END_DATE)) {
            draft.name = getIntent().getStringExtra(EXTRA_NAME);
            draft.message = getIntent().getStringExtra(EXTRA_MESSAGE);
            draft.endDate = LocalDate.parse(getIntent().getStringExtra(EXTRA_END_DATE));
        }
        Reminder source = saved == null ? store.get(getIntent().getIntExtra(EXTRA_COPY_OF, 0)) : null;
        if (source != null) {
            // Only the message and plan carry over; a recipient needs their own consent.
            draft.message = source.message;
            draft.variants = source.variants;
            draft.hour = source.hour;
            draft.minute = source.minute;
            draft.days = source.days;
            draft.endDate = source.endDate;
            draft.maxSends = source.maxSends;
            draft.dryRun = source.dryRun;
            draft.bySms = source.bySms;
            byEmail = !source.bySms;
        }
        if (saved == null && getIntent().hasExtra(EXTRA_DRAFT)) {
            try { draft = Reminder.fromJson(new JSONObject(getIntent().getStringExtra(EXTRA_DRAFT))); }
            catch (JSONException ignored) { }
        }
        if (state != null) {
            try { draft = Reminder.fromJson(new JSONObject(state.getString("draft", ""))); }
            catch (JSONException ignored) { }
        }
        locked = saved != null && saved.enabled;
        byEmail = state != null ? state.getBoolean("byEmail") : byEmail || !draft.bySms || !draft.email.isEmpty();
        name = findViewById(R.id.nameInput); phone = findViewById(R.id.recipientInput); message = findViewById(R.id.messageInput);
        variants = findViewById(R.id.variantsInput); maxSends = findViewById(R.id.maxSendsInput);
        variants.setText(draft.variants);
        maxSends.setText(draft.maxSends > 0 ? String.valueOf(draft.maxSends) : "");
        savedPhone = saved == null ? "" : saved.phone;
        email = findViewById(R.id.emailInput);
        email.setText(draft.email);
        consentEmail = draft.email;
        consent = findViewById(R.id.consentCheck); sims = findViewById(R.id.simSpinner);
        name.setText(draft.name); phone.setText(draft.phone); message.setText(draft.message); consent.setChecked(draft.consent);
        consentPhone = draft.phone;

        Ui.click(this, R.id.timeButton, () -> new TimePickerDialog(this, (view, h, m) -> { draft.hour = h; draft.minute = m; refresh(); },
                draft.hour, draft.minute, false).show());
        customDays = draft.days != Scheduling.ALL_DAYS && draft.days != Reminder.WEEKDAYS && draft.days != Reminder.WEEKENDS;
        findViewById(R.id.repeatButton).setOnClickListener(this::pickRepeat);
        findViewById(R.id.safetyButton).setOnClickListener(this::pickSafety);
        Ui.click(this, R.id.moreButton, () -> {
            View more = findViewById(R.id.moreSection);
            more.setVisibility(more.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE);
        });
        // Options already in use are not hidden.
        if (!draft.variants.isEmpty() || draft.endDate != null || draft.maxSends > 0)
            findViewById(R.id.moreSection).setVisibility(View.VISIBLE);
        for (int i = 0; i < DAY_IDS.length; i++) {
            int bit = 1 << i;
            ToggleButton chip = findViewById(DAY_IDS[i]);
            chip.setChecked((draft.days & bit) != 0);
            chip.setOnCheckedChangeListener((button, checked) -> draft.days = checked ? draft.days | bit : draft.days & ~bit);
        }
        Ui.click(this, R.id.contactButton, this::pickContact);
        Ui.click(this, R.id.endDateButton, this::pickEndDate);
        Ui.click(this, R.id.presetButton, this::pickTemplate);
        Ui.click(this, R.id.emailButton, this::email);
        Ui.click(this, R.id.simButton, () -> {
            if (checkSelfPermission(Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED)
                requestPermissions(new String[]{Manifest.permission.READ_PHONE_STATE}, PHONE_PERMISSION);
            else updateSims();
        });
        Ui.click(this, R.id.backButton, this::finish);
        Ui.click(this, R.id.smsChannel, () -> toggleChannel(true));
        Ui.click(this, R.id.emailChannel, () -> toggleChannel(false));
        Ui.click(this, R.id.mailSetupButton, () -> SenderSettings.mail(this, this::refresh));
        Ui.click(this, R.id.whatsappChannel, () -> Ui.toast(this, R.string.whatsapp_unavailable));
        ((TextView) findViewById(R.id.editTitle)).setText(saved == null ? R.string.new_reminder_heading : R.string.edit_title);
        // The switch only asks for one test; it never stays on or schedules anything.
        Switch test = findViewById(R.id.testSwitch);
        test.setOnCheckedChangeListener((button, checked) -> {
            if (!checked) return;
            test.setChecked(false);
            confirmTest();
        });
        Ui.click(this, R.id.saveButton, () -> save(false));
        Ui.click(this, R.id.saveStartButton, () -> save(true));
        Ui.click(this, R.id.deleteButton, () -> new AlertDialog.Builder(this).setTitle(R.string.delete).setMessage(R.string.delete_reminder_help)
                .setNegativeButton(android.R.string.cancel, null).setPositiveButton(R.string.delete, (d, w) -> {
                    ReminderScheduler.cancel(this, draft.id);
                    store.delete(draft.id);
                    ReminderWidget.refresh(this);
                    finish();
                }).show());
        consent.setOnCheckedChangeListener((button, checked) -> {
            if (checked) {
                consentPhone = phone.getText().toString().trim();
                consentEmail = email.getText().toString().trim();
            }
        });
        // Consent belongs to one recipient, so editing the number withdraws it.
        phone.addTextChangedListener(afterChange(() -> {
            if (!phone.getText().toString().trim().equals(consentPhone)) consent.setChecked(false);
        }));
        email.addTextChangedListener(afterChange(() -> {
            if (!email.getText().toString().trim().equals(consentEmail)) consent.setChecked(false);
        }));
        message.addTextChangedListener(afterChange(this::refresh));
        updateSims();
        refresh();
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        read();
        state.putString("draft", draft.toJson().toString());
        state.putBoolean("byEmail", byEmail);
    }

    private static TextWatcher afterChange(Runnable action) {
        return new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(Editable s) { action.run(); }
        };
    }

    private void read() {
        draft.name = name.getText().toString().trim();
        draft.phone = phone.getText().toString().trim();
        draft.message = message.getText().toString().trim();
        draft.consent = consent.isChecked();
        draft.email = byEmail ? email.getText().toString().trim() : "";
        draft.variants = variants.getText().toString().trim();
        String limit = maxSends.getText().toString();
        draft.maxSends = limit.isEmpty() ? 0 : Integer.parseInt(limit);
        if (sims.getVisibility() == View.VISIBLE && sims.getSelectedItemPosition() >= 0 && sims.getSelectedItemPosition() < subscriptionIds.size())
            draft.sim = subscriptionIds.get(sims.getSelectedItemPosition());
    }

    /** Starting is left to the main screen, which checks consent, permissions and the plan. */
    private void save(boolean thenStart) {
        read();
        if (draft.bySms && !Validation.isPhoneValid(draft.phone)) { Ui.toast(this, R.string.need_phone); return; }
        if (byEmail && draft.email.isEmpty()) { Ui.toast(this, R.string.need_email); return; }
        if (draft.message.isEmpty()) { Ui.toast(this, R.string.need_message); return; }
        if (!draft.email.isEmpty() && !SmtpClient.isAddress(draft.email)) { Ui.toast(this, R.string.need_email); return; }
        if (draft.days == 0) { Ui.toast(this, R.string.need_day); return; }
        // A new person starts a new count.
        if (!draft.phone.equals(savedPhone)) draft.sentCount = 0;
        if (!store.save(draft)) { Ui.toast(this, R.string.settings_save_failed); return; }
        if (thenStart) setResult(RESULT_OK, new Intent().putExtra(ReminderScheduler.EXTRA_ID, draft.id));
        finish();
    }

    private void refresh() {
        String rendered = MessageTemplate.render(message.getText().toString(), LocalDate.now(Scheduling.INDIA), draft.endDate);
        int[] length = SmsMessage.calculateLength(rendered, false);
        ((TextView) findViewById(R.id.lengthText)).setText(draft.bySms
                ? getString(R.string.length_info, message.length(), length == null ? 1 : length[0])
                : getString(R.string.length_email, message.length()));
        Ui.iconText(findViewById(R.id.whatsappChannel), R.drawable.ic_whatsapp, R.string.whatsapp);
        Ui.iconText(findViewById(R.id.smsChannel), R.drawable.ic_chat, R.string.sms);
        Ui.iconText(findViewById(R.id.emailChannel), R.drawable.ic_mail, R.string.email_channel);
        findViewById(R.id.smsChannel).setSelected(draft.bySms);
        findViewById(R.id.emailChannel).setSelected(byEmail);
        for (int id : new int[]{R.id.phoneRow, R.id.simButton, R.id.testRow}) findViewById(id).setVisibility(draft.bySms ? View.VISIBLE : View.GONE);
        if (!draft.bySms) findViewById(R.id.simSpinner).setVisibility(View.GONE);
        findViewById(R.id.emailInput).setVisibility(byEmail ? View.VISIBLE : View.GONE);
        findViewById(R.id.mailSetupButton).setVisibility(byEmail && !new MailAccount(this).configured() ? View.VISIBLE : View.GONE);
        ((Button) findViewById(R.id.timeButton)).setText(java.time.LocalTime.of(draft.hour, draft.minute)
                .format(java.time.format.DateTimeFormatter.ofPattern("hh:mm a", Locale.ENGLISH)));
        int repeat = customDays ? R.string.custom : draft.days == Reminder.WEEKDAYS ? R.string.weekdays
                : draft.days == Reminder.WEEKENDS ? R.string.weekends : R.string.daily;
        ((Button) findViewById(R.id.repeatButton)).setText(repeat);
        findViewById(R.id.dayRow).setVisibility(customDays ? View.VISIBLE : View.GONE);
        ((Button) findViewById(R.id.safetyButton)).setText(getString(R.string.safety_value,
                getString(draft.dryRun ? R.string.safety_dry : R.string.safety_live)));
        ((Button) findViewById(R.id.endDateButton)).setText(draft.endDate == null
                ? getString(R.string.no_end_date) : getString(R.string.end_date, draft.endDate.format(Ui.date())));
        findViewById(R.id.lockedText).setVisibility(locked ? View.VISIBLE : View.GONE);
        findViewById(R.id.saveButton).setVisibility(locked ? View.GONE : View.VISIBLE);
        findViewById(R.id.saveStartButton).setVisibility(locked ? View.GONE : View.VISIBLE);
        findViewById(R.id.deleteButton).setVisibility(draft.id == 0 ? View.GONE : View.VISIBLE);
        for (int id : new int[]{R.id.nameInput, R.id.recipientInput, R.id.emailInput, R.id.contactButton, R.id.consentCheck, R.id.messageInput, R.id.variantsInput, R.id.maxSendsInput, R.id.presetButton,
                R.id.smsChannel, R.id.emailChannel, R.id.timeButton, R.id.repeatButton, R.id.safetyButton, R.id.endDateButton, R.id.simButton, R.id.simSpinner}) lock(id);
        for (int id : DAY_IDS) lock(id);
        Fonts.apply(findViewById(android.R.id.content));
    }
    /** SMS and Email switch independently, but one of them stays on. */
    private void toggleChannel(boolean sms) {
        if (locked) return;
        if (sms ? draft.bySms && !byEmail : byEmail && !draft.bySms) { Ui.toast(this, R.string.need_channel); return; }
        // Consent was given for the channels shown, so changing them asks again.
        consent.setChecked(false);
        if (sms) draft.bySms = !draft.bySms;
        else byEmail = !byEmail;
        refresh();
        if (sms && draft.bySms) updateSims();
    }

    private void pickRepeat(View anchor) {
        PopupMenu menu = new PopupMenu(this, anchor);
        int[] names = {R.string.daily, R.string.weekdays, R.string.weekends, R.string.custom};
        int[] masks = {Scheduling.ALL_DAYS, Reminder.WEEKDAYS, Reminder.WEEKENDS};
        for (int i = 0; i < names.length; i++) menu.getMenu().add(0, i, i, names[i]);
        menu.setOnMenuItemClickListener(item -> {
            customDays = item.getItemId() == masks.length;
            if (!customDays) {
                int mask = masks[item.getItemId()];
                for (int i = 0; i < DAY_IDS.length; i++) ((ToggleButton) findViewById(DAY_IDS[i])).setChecked((mask & (1 << i)) != 0);
            }
            refresh();
            return true;
        });
        menu.show();
    }

    private void pickSafety(View anchor) {
        String[] modes = {getString(R.string.safety_live), getString(R.string.safety_dry)};
        TextView help = new TextView(this);
        help.setText(R.string.safety_help);
        int pad = Math.round(20 * getResources().getDisplayMetrics().density);
        help.setPadding(pad, pad, pad, 0);
        new AlertDialog.Builder(this).setCustomTitle(help)
                .setSingleChoiceItems(modes, draft.dryRun ? 1 : 0, (dialog, which) -> {
                    draft.dryRun = which == 1;
                    refresh();
                    dialog.dismiss();
                }).show();
    }

    private void lock(int id) {
        View view = findViewById(id);
        view.setEnabled(!locked);
        view.setAlpha(locked ? 0.5f : 1f);
    }

    /** The system picker shares only the chosen number, so no contacts permission is needed. */
    private void pickContact() {
        try {
            startActivityForResult(new Intent(Intent.ACTION_PICK, Phone.CONTENT_URI), PICK_CONTACT);
        } catch (ActivityNotFoundException none) {
            Ui.toast(this, R.string.no_contacts_app);
        }
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != PICK_CONTACT || resultCode != RESULT_OK || data == null || data.getData() == null) return;
        try (Cursor cursor = getContentResolver().query(data.getData(), new String[]{Phone.NUMBER, Phone.DISPLAY_NAME}, null, null, null)) {
            if (cursor == null || !cursor.moveToFirst()) return;
            // Changing the number unticks consent, which must be confirmed for this person.
            phone.setText(PhoneNumbers.clean(cursor.getString(0)));
            if (name.getText().toString().trim().isEmpty()) name.setText(cursor.getString(1));
        }
    }

    private void pickEndDate() {
        LocalDate shown = draft.endDate != null ? draft.endDate : LocalDate.now(Scheduling.INDIA).plusDays(7);
        DatePickerDialog dialog = new DatePickerDialog(this, (view, y, m, d) -> { draft.endDate = LocalDate.of(y, m + 1, d); refresh(); },
                shown.getYear(), shown.getMonthValue() - 1, shown.getDayOfMonth());
        dialog.setButton(DatePickerDialog.BUTTON_NEUTRAL, getString(R.string.remove_end_date), (d, w) -> { draft.endDate = null; refresh(); });
        dialog.show();
    }
    private void pickTemplate() {
        String[] templates = {getString(R.string.template_original), getString(R.string.template_polite), getString(R.string.template_countdown)};
        new AlertDialog.Builder(this).setTitle(R.string.templates_title).setItems(templates, (d, which) -> message.setText(templates[which])).show();
    }

    /** Opens the mail app with the text filled in; the user picks the address and taps Send. */
    private void email() {
        read();
        if (draft.message.isEmpty()) { Ui.toast(this, R.string.need_message); return; }
        Intent mail = new Intent(Intent.ACTION_SENDTO, android.net.Uri.parse("mailto:" + android.net.Uri.encode(draft.email)))
                .putExtra(Intent.EXTRA_SUBJECT, getString(R.string.email_subject))
                .putExtra(Intent.EXTRA_TEXT, store.sign(MessageTemplate.render(draft.message, LocalDate.now(Scheduling.INDIA), draft.endDate)));
        try {
            startActivity(mail);
        } catch (ActivityNotFoundException none) {
            Ui.toast(this, R.string.no_mail_app);
        }
    }

    @Override protected void onStart() { super.onStart(); AppLock.onStart(); }
    @Override protected void onStop() { AppLock.onStop(); super.onStop(); }
    @Override protected void onResume() {
        super.onResume();
        // The main screen underneath asks for the screen lock.
        if (AppLock.required(this)) finish();
    }

    private void confirmTest() {
        read();
        int problem = Ui.contentProblem(draft);
        if (problem != 0) { Ui.toast(this, problem); return; }
        new AlertDialog.Builder(this).setTitle(R.string.send_real_sms).setMessage(R.string.test_sms_warning)
                .setNegativeButton(android.R.string.cancel, null).setPositiveButton(R.string.send_sms, (d, w) -> sendTest()).show();
    }
    private void sendTest() {
        if (!ReminderScheduler.canSend(this)) { requestPermissions(new String[]{Manifest.permission.SEND_SMS}, SMS_PERMISSION); return; }
        String label = draft.title() + " (test)";
        String text = store.sign(MessageTemplate.render(draft.messageFor(draft.sentCount), LocalDate.now(Scheduling.INDIA), draft.endDate));
        int sim = draft.sim >= 0 ? draft.sim : store.defaultSim();
        if (!SmsBudget.allows(store.smsLimit(), store.smsUsedThisMonth(), SmsBudget.parts(text))) { Ui.toast(this, R.string.limit_reached); return; }
        // A test is today's message to this number, so it is recorded before sending like any other.
        if (!store.reserveToday(draft.phone)) { Ui.toast(this, R.string.test_already_sent); return; }
        store.addSmsUsed(SmsBudget.parts(text));
        SmsAttempt.send(new AndroidSmsTransport(this, label), true, draft.consent, draft.phone, text, sim < 0 ? null : sim,
                new SmsTransport.Callback() {
                    @Override public void onSubmitted() { store.addResult(label, "Test SMS handed to Android API"); Ui.toast(EditActivity.this, R.string.api_accepted); }
                    @Override public void onFailure(String reason) { store.addResult(label, "Test SMS failed: " + reason); Ui.toast(EditActivity.this, R.string.test_failed); }
                });
    }

    @SuppressWarnings("MissingPermission") private void updateSims() {
        if (checkSelfPermission(Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED) return;
        try {
            List<SubscriptionInfo> active = getSystemService(SubscriptionManager.class).getActiveSubscriptionInfoList();
            if (active == null || active.size() < 2) return;
            List<String> labels = new ArrayList<>();
            subscriptionIds.clear();
            for (SubscriptionInfo info : active) {
                labels.add(getString(R.string.sim_label, info.getDisplayName(), info.getSimSlotIndex() + 1));
                subscriptionIds.add(info.getSubscriptionId());
            }
            sims.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, labels));
            sims.setSelection(Math.max(0, subscriptionIds.indexOf(draft.sim)));
            sims.setVisibility(draft.bySms ? View.VISIBLE : View.GONE);
        } catch (SecurityException ignored) {
            sims.setVisibility(View.GONE);
        }
    }

    @Override public void onRequestPermissionsResult(int requestCode, String[] perms, int[] results) {
        super.onRequestPermissionsResult(requestCode, perms, results);
        if (requestCode != PHONE_PERMISSION) return;
        if (checkSelfPermission(Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED) updateSims();
        else Ui.toast(this, R.string.sim_permission_needed);
    }
}

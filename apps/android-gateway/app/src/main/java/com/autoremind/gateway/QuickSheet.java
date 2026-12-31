package com.autoremind.gateway;

import android.app.Dialog;
import android.app.TimePickerDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.graphics.drawable.ColorDrawable;
import android.provider.ContactsContract.CommonDataKinds.Phone;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.PopupMenu;
import android.widget.Switch;
import android.widget.TextView;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * A new reminder from a bottom sheet. Saving never starts it; the user presses Start afterwards.
 * Anything beyond the basics continues in the full editor.
 */
final class QuickSheet {
    private final MainActivity app;
    private final Reminder draft;
    private final Dialog dialog;
    private final EditText name, phone, email, message;
    private final CheckBox consent;
    private boolean byEmail;

    QuickSheet(MainActivity app, boolean emailOnly) {
        this.app = app;
        draft = new Reminder();
        draft.bySms = !emailOnly;
        byEmail = emailOnly;
        dialog = new Dialog(app, R.style.Sheet);
        dialog.setContentView(R.layout.sheet_new);
        Fonts.apply(dialog.getWindow().getDecorView());
        Window window = dialog.getWindow();
        window.setBackgroundDrawable(new ColorDrawable(0));
        window.setGravity(Gravity.BOTTOM);
        window.setLayout(-1, -2);
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);

        name = dialog.findViewById(R.id.sheetName);
        phone = dialog.findViewById(R.id.sheetPhone);
        email = dialog.findViewById(R.id.sheetEmail);
        message = dialog.findViewById(R.id.sheetMessage);
        consent = dialog.findViewById(R.id.sheetConsent);
        message.setText(draft.message);
        // Consent belongs to the recipient shown when it was ticked.
        TextWatcher withdraw = new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable s) { consent.setChecked(false); }
        };
        phone.addTextChangedListener(withdraw);
        email.addTextChangedListener(withdraw);

        Ui.iconText(dialog.findViewById(R.id.sheetWhatsapp), R.drawable.ic_whatsapp, R.string.whatsapp);
        Ui.iconText(dialog.findViewById(R.id.sheetSms), R.drawable.ic_chat, R.string.sms);
        Ui.iconText(dialog.findViewById(R.id.sheetMail), R.drawable.ic_mail, R.string.email_channel);
        click(R.id.sheetSms, () -> toggle(true));
        click(R.id.sheetMail, () -> toggle(false));
        click(R.id.sheetWhatsapp, () -> Ui.toast(app, R.string.whatsapp_unavailable));
        click(R.id.sheetContact, () -> {
            try { app.startActivityForResult(new Intent(Intent.ACTION_PICK, Phone.CONTENT_URI), MainActivity.PICK_CONTACT); }
            catch (ActivityNotFoundException none) { Ui.toast(app, R.string.no_contacts_app); }
        });
        click(R.id.sheetTime, () -> new TimePickerDialog(app, (view, h, m) -> { draft.hour = h; draft.minute = m; refresh(); },
                draft.hour, draft.minute, false).show());
        dialog.findViewById(R.id.sheetRepeat).setOnClickListener(this::pickRepeat);
        ((Switch) dialog.findViewById(R.id.sheetDry)).setOnCheckedChangeListener((button, checked) -> {
            Gestures.tick(button);
            draft.dryRun = checked;
        });
        click(R.id.sheetSave, this::save);
        click(R.id.sheetMore, () -> {
            read();
            dialog.dismiss();
            app.editDraft(draft);
        });
        refresh();
    }

    void show() { dialog.show(); }
    void dismiss() { dialog.dismiss(); }

    void contact(String number, String contactName) {
        phone.setText(number);
        if (name.getText().toString().trim().isEmpty()) name.setText(contactName);
    }

    private void click(int id, Runnable action) { dialog.findViewById(id).setOnClickListener(v -> action.run()); }

    private void toggle(boolean sms) {
        if (sms ? draft.bySms && !byEmail : byEmail && !draft.bySms) { Ui.toast(app, R.string.need_channel); return; }
        consent.setChecked(false);
        if (sms) draft.bySms = !draft.bySms;
        else byEmail = !byEmail;
        Gestures.tick(dialog.findViewById(R.id.sheetSms));
        refresh();
    }

    private void pickRepeat(View anchor) {
        PopupMenu menu = new PopupMenu(app, anchor);
        int[] names = {R.string.daily, R.string.weekdays, R.string.weekends};
        int[] masks = {Scheduling.ALL_DAYS, Reminder.WEEKDAYS, Reminder.WEEKENDS};
        for (int i = 0; i < names.length; i++) menu.getMenu().add(0, i, i, names[i]);
        menu.setOnMenuItemClickListener(item -> { draft.days = masks[item.getItemId()]; refresh(); return true; });
        menu.show();
    }

    private void refresh() {
        dialog.findViewById(R.id.sheetSms).setSelected(draft.bySms);
        dialog.findViewById(R.id.sheetMail).setSelected(byEmail);
        dialog.findViewById(R.id.sheetPhoneRow).setVisibility(draft.bySms ? View.VISIBLE : View.GONE);
        email.setVisibility(byEmail ? View.VISIBLE : View.GONE);
        ((Button) dialog.findViewById(R.id.sheetTime)).setText(LocalTime.of(draft.hour, draft.minute)
                .format(DateTimeFormatter.ofPattern("hh:mm a", Locale.ENGLISH)));
        ((TextView) dialog.findViewById(R.id.sheetRepeat)).setText(app.repeatText(draft.days));
    }

    private void read() {
        draft.name = name.getText().toString().trim();
        draft.phone = phone.getText().toString().trim();
        draft.email = byEmail ? email.getText().toString().trim() : "";
        draft.message = message.getText().toString().trim();
        draft.consent = consent.isChecked();
    }

    private void save() {
        read();
        if (byEmail && draft.email.isEmpty()) { Ui.toast(app, R.string.need_email); return; }
        int problem = Ui.contentProblem(draft);
        if (problem != 0) { Ui.toast(app, problem); return; }
        if (!app.store.save(draft)) {
            Ui.toast(app, app.store.all().size() >= Reminder.MAX_REMINDERS ? R.string.reminder_limit : R.string.settings_save_failed);
            return;
        }
        Gestures.tick(dialog.findViewById(R.id.sheetSave));
        dialog.dismiss();
        Ui.toast(app, R.string.saved_not_started);
        app.refresh();
        app.openDetail(draft.id);
    }
}

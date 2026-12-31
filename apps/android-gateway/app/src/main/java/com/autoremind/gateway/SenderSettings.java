package com.autoremind.gateway;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.pm.PackageManager;
import android.telephony.SubscriptionInfo;
import android.telephony.SubscriptionManager;
import android.text.InputType;
import android.widget.EditText;
import android.widget.LinearLayout;
import java.util.ArrayList;
import java.util.List;

/** Dialogs for who sends: owner name, SIM and mail account. */
final class SenderSettings {
    static final int PHONE_PERMISSION = 43;
    private SenderSettings() { }

    static void owner(Activity activity, ReminderStore store, Runnable changed) {
        EditText name = field(activity, R.string.owner_hint, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS, store.ownerName());
        name.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(30)});
        new AlertDialog.Builder(activity).setTitle(R.string.owner_name).setView(form(activity, name))
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.save, (d, w) -> { store.setOwnerName(name.getText().toString().trim()); changed.run(); }).show();
    }

    @SuppressWarnings("MissingPermission")
    static void sim(Activity activity, ReminderStore store, Runnable changed) {
        if (activity.checkSelfPermission(Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED) {
            activity.requestPermissions(new String[]{Manifest.permission.READ_PHONE_STATE}, PHONE_PERMISSION);
            return;
        }
        List<String> labels = new ArrayList<>();
        List<Integer> ids = new ArrayList<>();
        labels.add(activity.getString(R.string.phone_default_sim));
        ids.add(-1);
        List<SubscriptionInfo> active = activity.getSystemService(SubscriptionManager.class).getActiveSubscriptionInfoList();
        if (active != null) for (SubscriptionInfo info : active) {
            labels.add(activity.getString(R.string.sim_label, info.getDisplayName(), info.getSimSlotIndex() + 1));
            ids.add(info.getSubscriptionId());
        }
        new AlertDialog.Builder(activity).setTitle(R.string.sending_sim)
                .setSingleChoiceItems(labels.toArray(new String[0]), Math.max(0, ids.indexOf(store.defaultSim())), (d, which) -> {
                    store.setDefaultSim(ids.get(which), labels.get(which));
                    d.dismiss();
                    changed.run();
                }).show();
    }

    static void mail(Activity activity, Runnable changed) {
        MailAccount account = new MailAccount(activity);
        EditText address = field(activity, R.string.mail_address, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS, account.address());
        EditText password = field(activity, R.string.mail_password, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD, "");
        EditText host = field(activity, R.string.mail_host, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI, account.host());
        EditText port = field(activity, R.string.mail_port, InputType.TYPE_CLASS_NUMBER, String.valueOf(account.port()));
        AlertDialog.Builder dialog = new AlertDialog.Builder(activity).setTitle(R.string.mail_account).setMessage(R.string.mail_help)
                .setView(form(activity, address, password, host, port)).setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.save, (d, w) -> {
                    String from = address.getText().toString().trim(), server = host.getText().toString().trim();
                    // Google shows app passwords in groups of four with spaces.
                    String secret = password.getText().toString().replace(" ", "");
                    String number = port.getText().toString();
                    if (!SmtpClient.isAddress(from) || secret.isEmpty() || server.isEmpty() || number.isEmpty()) { Ui.toast(activity, R.string.mail_incomplete); return; }
                    if (!account.save(from, secret, server, Integer.parseInt(number))) Ui.toast(activity, R.string.settings_save_failed);
                    changed.run();
                });
        if (account.configured()) dialog.setNeutralButton(R.string.delete, (d, w) -> { account.remove(); changed.run(); });
        dialog.show();
    }

    /** Sends to the owner's own address, so no one else is contacted. */
    static void testMail(Activity activity) {
        MailAccount account = new MailAccount(activity);
        if (!account.configured()) { Ui.toast(activity, R.string.need_mail_account); return; }
        Ui.toast(activity, R.string.mail_sending);
        String subject = activity.getString(R.string.email_subject), body = activity.getString(R.string.mail_test_body);
        new Thread(() -> {
            String problem = null;
            try { account.send(account.address(), subject, body); }
            catch (java.io.IOException | RuntimeException error) { problem = String.valueOf(error.getMessage()); }
            String failed = problem;
            activity.runOnUiThread(() -> {
                if (activity.isFinishing() || activity.isDestroyed()) return;
                new AlertDialog.Builder(activity).setTitle(R.string.mail_account)
                        .setMessage(failed == null ? activity.getString(R.string.mail_test_ok) : activity.getString(R.string.mail_test_failed, failed))
                        .setPositiveButton(android.R.string.ok, null).show();
            });
        }).start();
    }

    private static EditText field(Activity activity, int hint, int type, String value) {
        EditText input = new EditText(activity);
        input.setHint(hint);
        input.setInputType(type);
        input.setText(value);
        return input;
    }
    private static LinearLayout form(Activity activity, EditText... fields) {
        LinearLayout form = new LinearLayout(activity);
        form.setOrientation(LinearLayout.VERTICAL);
        int pad = Math.round(20 * activity.getResources().getDisplayMetrics().density);
        form.setPadding(pad, 0, pad, 0);
        for (EditText f : fields) form.addView(f);
        return form;
    }
}

package com.autoremind.gateway;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.telephony.SmsManager;

public final class SmsResultReceiver extends BroadcastReceiver {
    public static final String ACTION_SENT = "com.autoremind.gateway.SMS_SENT";
    public static final String ACTION_DELIVERED = "com.autoremind.gateway.SMS_DELIVERED";

    @SuppressWarnings("InlinedApi") // A compile-time constant, safe on older versions.
    @Override public void onReceive(Context context, Intent intent) {
        ReminderStore store = new ReminderStore(context);
        Reminder r = store.get(intent.getIntExtra(ReminderScheduler.EXTRA_ID, -1));
        String testLabel = intent.getStringExtra(AndroidSmsTransport.EXTRA_LABEL);
        String label = r != null ? r.title() : testLabel == null ? "" : testLabel;
        if (ACTION_DELIVERED.equals(intent.getAction())) {
            if (r != null && getResultCode() == android.app.Activity.RESULT_OK) store.markDelivered(r.id);
            store.addResult(label, SmsCallbackStatus.deliveryResult(getResultCode(), android.app.Activity.RESULT_OK));
            return;
        }
        int code = getResultCode();
        store.addResult(label, SmsCallbackStatus.sentResult(code, android.app.Activity.RESULT_OK, SmsManager.RESULT_ERROR_NONE));
        if (r == null) return;
        if (code == android.app.Activity.RESULT_OK) {
            Notifications.sent(context, r);
            if (store.deliveryCheck()) DeliveryCheckReceiver.schedule(context, r.id);
        }
        else Notifications.failure(context, r, context.getString(R.string.carrier_failed, code));
    }
}

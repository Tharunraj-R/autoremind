package com.autoremind.gateway;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.telephony.SmsManager;
import android.util.Log;

public final class SmsResultReceiver extends BroadcastReceiver {
    public static final String ACTION_SENT = "com.autoremind.gateway.SMS_SENT";
    public static final String ACTION_DELIVERED = "com.autoremind.gateway.SMS_DELIVERED";
    @Override public void onReceive(Context context, Intent intent) {
        if (ACTION_DELIVERED.equals(intent.getAction())) {
            String result = SmsCallbackStatus.deliveryResult(getResultCode(), android.app.Activity.RESULT_OK);
            new ReminderPreferences(context).addResult(result);
            Log.i("AutoRemind", result);
        } else {
            String result = SmsCallbackStatus.sentResult(getResultCode(), android.app.Activity.RESULT_OK, SmsManager.RESULT_ERROR_NONE);
            new ReminderPreferences(context).addResult(result);
            Log.i("AutoRemind", result);
        }
    }
}

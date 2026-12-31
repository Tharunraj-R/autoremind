package com.autoremind.gateway;

import android.app.PendingIntent;
import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.content.pm.PackageManager;
import android.telephony.SmsManager;
import android.telephony.SubscriptionInfo;
import android.telephony.SubscriptionManager;
import android.telephony.TelephonyManager;
import java.util.ArrayList;
import java.util.List;

public final class AndroidSmsTransport implements SmsTransport {
    private final Context context;
    private final int reminderId;
    static final String EXTRA_LABEL = "label";
    private String label = "";
    /** A test message: results are filed under this label instead of a reminder. */
    AndroidSmsTransport(Context context, String label) {
        this(context, -1);
        this.label = label;
    }
    /** Results are attributed to this reminder. */
    public AndroidSmsTransport(Context context, int reminderId) {
        this.context = context.getApplicationContext();
        this.reminderId = reminderId;
    }
    @SuppressWarnings("deprecation")
    @Override public void send(String recipient, String message, Integer subscriptionId, Callback callback) {
        try {
            if (subscriptionId != null) {
                if (context.checkSelfPermission(Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED) {
                    callback.onFailure("SIM selection permission is no longer available"); return;
                }
                List<SubscriptionInfo> active = context.getSystemService(SubscriptionManager.class).getActiveSubscriptionInfoList();
                boolean found = false;
                if (active != null) for (SubscriptionInfo info : active) if (info.getSubscriptionId() == subscriptionId) { found = true; break; }
                if (!found) { callback.onFailure("Selected SIM is not active"); return; }
            } else {
                TelephonyManager telephony = context.getSystemService(TelephonyManager.class);
                if (telephony == null || telephony.getSimState() != TelephonyManager.SIM_STATE_READY) {
                    callback.onFailure("No ready SIM is available"); return;
                }
            }
            SmsManager manager;
            if (subscriptionId != null) {
                if (Build.VERSION.SDK_INT >= 31) manager = context.getSystemService(SmsManager.class).createForSubscriptionId(subscriptionId);
                else manager = SmsManager.getSmsManagerForSubscriptionId(subscriptionId);
            } else if (Build.VERSION.SDK_INT >= 31) {
                manager = context.getSystemService(SmsManager.class);
            } else {
                manager = SmsManager.getDefault();
            }
            ArrayList<String> parts = manager.divideMessage(message);
            ArrayList<PendingIntent> sent = new ArrayList<>();
            ArrayList<PendingIntent> delivered = new ArrayList<>();
            for (int i = 0; i < parts.size(); i++) {
                Intent sentIntent = new Intent(context, SmsResultReceiver.class).setAction(SmsResultReceiver.ACTION_SENT);
                sentIntent.putExtra("part", i).putExtra(ReminderScheduler.EXTRA_ID, reminderId).putExtra(EXTRA_LABEL, label);
                int flags = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
                sent.add(PendingIntent.getBroadcast(context, (int) (System.nanoTime() + i), sentIntent, flags));
                Intent deliveredIntent = new Intent(context, SmsResultReceiver.class).setAction(SmsResultReceiver.ACTION_DELIVERED).putExtra(ReminderScheduler.EXTRA_ID, reminderId).putExtra(EXTRA_LABEL, label);
                delivered.add(PendingIntent.getBroadcast(context, (int) (System.nanoTime() + i + parts.size()), deliveredIntent, flags));
            }
            manager.sendMultipartTextMessage(recipient, null, parts, sent, delivered);
            callback.onSubmitted();
        } catch (SecurityException ex) {
            callback.onFailure("SMS permission was denied");
        } catch (RuntimeException ex) {
            callback.onFailure("Android could not submit this SMS; it was not retried");
        }
    }
}

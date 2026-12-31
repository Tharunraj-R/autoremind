package com.autoremind.gateway;

import android.telephony.SmsMessage;

/** The optional monthly cap on SMS parts, counted before sending so it errs on the side of less. */
final class SmsBudget {
    private SmsBudget() { }

    /** A limit of zero means no limit. */
    static boolean allows(int limit, int used, int parts) { return limit <= 0 || used + parts <= limit; }

    static int parts(String message) {
        int[] length = SmsMessage.calculateLength(message, false);
        return length == null ? 1 : Math.max(1, length[0]);
    }
}

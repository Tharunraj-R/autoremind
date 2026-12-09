package com.autoremind.gateway;

/** Maps Android SMS callback results to user-facing status history. */
public final class SmsCallbackStatus {
    private SmsCallbackStatus() { }
    public static String sentResult(int resultCode, int resultOk, int errorNone) {
        if (resultCode == resultOk || resultCode == errorNone) return "Carrier accepted SMS part";
        return "Carrier submission failed (" + resultCode + ")";
    }
    public static String deliveryResult(int resultCode, int resultOk) {
        return resultCode == resultOk ? "Delivery report: delivered" : "Delivery pending (report not confirmed)";
    }
}

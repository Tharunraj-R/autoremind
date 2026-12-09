package com.autoremind.gateway;

/** Applies local consent/permission/content gates before calling an injectable SMS transport. */
public final class SmsAttempt {
    private SmsAttempt() { }
    public static void send(SmsTransport transport, boolean permissionGranted, boolean consent, String recipient,
                            String message, Integer subscriptionId, SmsTransport.Callback callback) {
        if (!permissionGranted) { callback.onFailure("SMS permission was denied"); return; }
        if (!consent || !Validation.isPhoneValid(recipient) || !Validation.isMessageValid(message)) {
            callback.onFailure("Consent or reminder settings are invalid"); return;
        }
        transport.send(recipient.trim(), message.trim(), subscriptionId, callback);
    }
}

package com.autoremind.gateway;

public interface SmsTransport {
    interface Callback { void onSubmitted(); void onFailure(String safeReason); }
    void send(String recipient, String message, Integer subscriptionId, Callback callback);
}

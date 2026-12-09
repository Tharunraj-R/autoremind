package com.autoremind.gateway;

import java.util.regex.Pattern;

public final class Validation {
    private static final Pattern PHONE = Pattern.compile("\\+?[1-9]\\d{7,14}");
    private Validation() { }
    public static boolean isPhoneValid(String phone) { return phone != null && PHONE.matcher(phone.trim()).matches(); }
    public static boolean isMessageValid(String message) {
        return message != null && !message.trim().isEmpty() && message.length() <= 1600;
    }
    public static boolean canEnable(String phone, String message, boolean consent) {
        return consent && isPhoneValid(phone) && isMessageValid(message);
    }
}

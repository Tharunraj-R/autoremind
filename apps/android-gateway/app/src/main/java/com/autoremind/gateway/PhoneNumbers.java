package com.autoremind.gateway;

/** Tidies numbers copied from contacts, which often hold spaces, brackets or a trunk zero. */
public final class PhoneNumbers {
    private PhoneNumbers() { }
    public static String clean(String raw) {
        if (raw == null) return "";
        String text = raw.replaceAll("[\\s\\-().]", "");
        if (text.startsWith("00")) return "+" + text.substring(2);
        return text.startsWith("0") ? text.substring(1) : text;
    }

    /** The last ten digits, so the same person with and without a country code counts once. */
    public static String key(String phone) {
        String digits = phone.replaceAll("\\D", "");
        return digits.length() > 10 ? digits.substring(digits.length() - 10) : digits;
    }
}

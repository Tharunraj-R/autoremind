package com.autoremind.gateway;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/** Fills the {days} placeholder with the number of days left until the end date. */
public final class MessageTemplate {
    public static final String DAYS = "{days}";
    private MessageTemplate() { }

    public static boolean needsEndDate(String template) { return template.contains(DAYS); }

    /** Leaves the placeholder untouched when there is no end date. */
    public static String render(String template, LocalDate today, LocalDate endDate) {
        if (endDate == null) return template;
        long left = Math.max(0, ChronoUnit.DAYS.between(today, endDate));
        return template.replace(DAYS, Long.toString(left));
    }
}

package com.autoremind.gateway;

import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;

public final class Scheduling {
    public static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");
    private Scheduling() { }
    public static ZonedDateTime nextOccurrence(Instant now, int hour, int minute, ZoneId zone) {
        ZonedDateTime local = now.atZone(zone);
        ZonedDateTime candidate = local.toLocalDate().atTime(hour, minute).atZone(zone);
        return candidate.isAfter(local) ? candidate : candidate.plusDays(1);
    }
}

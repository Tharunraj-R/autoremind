package com.autoremind.gateway;

import static org.junit.Assert.*;
import org.junit.Test;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.LocalDate;

public class CoreLogicTest {
    @Test public void smsSentCallbackResultCodesClassifySuccessAndFailure() {
        assertEquals("Carrier accepted SMS part", SmsCallbackStatus.sentResult(-1, -1, 0));
        assertEquals("Carrier accepted SMS part", SmsCallbackStatus.sentResult(0, -1, 0));
        assertEquals("Carrier submission failed (2)", SmsCallbackStatus.sentResult(2, -1, 0));
    }
    @Test public void smsDeliveryCallbackDistinguishesDeliveredAndPending() {
        assertEquals("Delivery report: delivered", SmsCallbackStatus.deliveryResult(-1, -1));
        assertEquals("Delivery pending (report not confirmed)", SmsCallbackStatus.deliveryResult(0, -1));
    }
    @Test public void validatesInternationalRecipient() {
        assertTrue(Validation.isPhoneValid("+12025550123"));
        assertFalse(Validation.isPhoneValid("123"));
        assertFalse(Validation.isPhoneValid("+0123456789"));
    }
    @Test public void validatesSmsLengthAndContent() {
        assertTrue(Validation.isMessageValid("Hello"));
        assertFalse(Validation.isMessageValid("  "));
        assertFalse(Validation.isMessageValid("x".repeat(5000)));
    }
    @Test public void nextOccurrenceUsesIndiaZoneAndMovesPastCurrentTime() {
        ZoneId india = ZoneId.of("Asia/Kolkata");
        ZonedDateTime now = ZonedDateTime.of(2026, 5, 1, 9, 1, 0, 0, india);
        ZonedDateTime next = Scheduling.nextOccurrence(now.toInstant(), 9, 0, india);
        assertEquals("2026-05-02T09:00+05:30[Asia/Kolkata]", next.toString());
        assertEquals(Instant.parse("2026-05-02T03:30:00Z"), next.toInstant());
    }
    @Test public void changedScheduleTimeProducesUpdatedOccurrence() {
        Instant now = Instant.parse("2026-12-09T21:20:00Z"); // 02:50 IST
        ZonedDateTime changed = Scheduling.nextOccurrence(now, 2, 51, Scheduling.INDIA);
        assertEquals("2026-12-10T02:51+05:30[Asia/Kolkata]", changed.toString());
        ZonedDateTime old = Scheduling.nextOccurrence(now, 2, 35, Scheduling.INDIA);
        assertEquals("2026-12-11T02:35+05:30[Asia/Kolkata]", old.toString());
        assertNotEquals(old.toInstant(), changed.toInstant());
    }
    @Test public void defaultScheduleIsNineIndiaTime() {
        ZonedDateTime next = Scheduling.nextOccurrence(Instant.parse("2026-12-08T03:00:00Z"), 9, 0, ZoneId.of("Asia/Kolkata"));
        assertEquals(9, next.getHour());
        assertEquals(ZoneId.of("Asia/Kolkata"), next.getZone());
    }
    @Test public void consentIsRequiredToEnable() {
        assertTrue(Validation.canEnable("+12025550123", "Reminder", true));
        assertFalse(Validation.canEnable("+12025550123", "Reminder", false));
    }
    @Test public void dailyReservationPersistsBeforeAttemptAndBlocksDuplicates() {
        final String[] stored = {""};
        DailyReservation reservation = new DailyReservation(new DailyReservation.Store() {
            public String read() { return stored[0]; }
            public boolean write(String value) { stored[0] = value; return true; }
        });
        LocalDate day = LocalDate.of(2026, 12, 9);
        assertTrue(reservation.reserve(day));
        assertEquals(day.toString(), stored[0]);
        assertFalse(reservation.reserve(day));
        assertTrue(reservation.reserve(day.plusDays(1)));
    }
    @Test public void changingConfigurationDoesNotClearSameDayDuplicateReservation() {
        final String[] stored = {"2026-12-09"};
        DailyReservation reservation = new DailyReservation(new DailyReservation.Store() {
            public String read() { return stored[0]; }
            public boolean write(String value) { stored[0] = value; return true; }
        });
        assertFalse(reservation.reserve(LocalDate.of(2026, 12, 9)));
        assertEquals("2026-12-09", stored[0]);
        assertTrue(reservation.reserve(LocalDate.of(2026, 12, 10)));
    }
    @Test public void reservationStorageFailureFailsClosed() {
        DailyReservation reservation = new DailyReservation(new DailyReservation.Store() {
            public String read() { return ""; }
            public boolean write(String value) { return false; }
        });
        assertFalse(reservation.reserve(LocalDate.of(2026, 12, 9)));
    }
    @Test public void cloudCommandsRequireFreshApprovedSingleUseCommandAndCloudMode() {
        java.util.Set<String> reserved = new java.util.HashSet<>();
        CloudCommandGuard guard = new CloudCommandGuard(reserved::add);
        Instant now = Instant.parse("2026-12-09T03:00:00Z");
        CloudCommandGuard.Command command = new CloudCommandGuard.Command("unique-1", "+12025550123", "Reminder", now.plusSeconds(60));
        assertFalse(guard.accept(command, now, true, true, command.recipient, command.message, true));
        assertFalse(guard.accept(command, now, false, false, command.recipient, command.message, true));
        assertTrue(guard.accept(command, now, false, true, command.recipient, command.message, true));
        assertFalse(guard.accept(command, now, false, true, command.recipient, command.message, true));
        CloudCommandGuard.Command expired = new CloudCommandGuard.Command("unique-2", command.recipient, command.message, now.minusSeconds(1));
        assertFalse(guard.accept(expired, now, false, true, command.recipient, command.message, true));
        CloudCommandGuard.Command arbitrary = new CloudCommandGuard.Command("unique-3", "+12025550124", command.message, now.plusSeconds(30));
        assertFalse(guard.accept(arbitrary, now, false, true, command.recipient, command.message, true));
    }
    @Test public void smsTransportIsMockableAndPermissionDenialDoesNotCallIt() {
        final boolean[] called = {false};
        SmsTransport mock = (recipient, message, sim, callback) -> { called[0]=true; callback.onSubmitted(); };
        final String[] result = {""};
        SmsTransport.Callback callback = new SmsTransport.Callback() {
            public void onSubmitted() { result[0]="submitted"; }
            public void onFailure(String reason) { result[0]=reason; }
        };
        SmsAttempt.send(mock, false, true, "+12025550123", "Reminder", null, callback);
        assertFalse(called[0]);
        assertTrue(result[0].contains("permission"));
        SmsAttempt.send(mock, true, true, "+12025550123", "Reminder", null, callback);
        assertTrue(called[0]);
        assertEquals("submitted", result[0]);
    }
    @Test public void smsTransportFailureDoesNotRetry() {
        final int[] calls = {0};
        SmsTransport mock = (recipient, message, sim, callback) -> { calls[0]++; callback.onFailure("ambiguous"); };
        SmsTransport.Callback callback = new SmsTransport.Callback() { public void onSubmitted() { fail(); } public void onFailure(String reason) { assertEquals("ambiguous", reason); } };
        SmsAttempt.send(mock, true, true, "+12025550123", "Reminder", null, callback);
        assertEquals(1, calls[0]);
    }
    private static ZonedDateTime plan(String now, int days, String end, String skip) {
        return Scheduling.nextOccurrence(Instant.parse(now), 9, 0, Scheduling.INDIA, days,
                end == null ? null : LocalDate.parse(end), skip == null ? null : LocalDate.parse(skip));
    }
    @Test public void repeatDaysMoveToTheNextSelectedWeekday() {
        int mondayOnly = 1;
        // 2027-01-01 is a Friday; 04:00Z is 09:30 IST.
        assertEquals(LocalDate.of(2027, 1, 4), plan("2027-01-01T04:00:00Z", mondayOnly, null, null).toLocalDate());
        assertNull(plan("2027-01-01T04:00:00Z", 0, null, null));
    }
    @Test public void endDateIsInclusiveThenStops() {
        assertEquals(LocalDate.of(2027, 1, 2), plan("2027-01-01T04:00:00Z", Scheduling.ALL_DAYS, "2027-01-02", null).toLocalDate());
        assertNull(plan("2027-01-02T04:00:00Z", Scheduling.ALL_DAYS, "2027-01-02", null));
    }
    @Test public void skippedDateIsPassedOver() {
        assertEquals(LocalDate.of(2027, 1, 3), plan("2027-01-01T04:00:00Z", Scheduling.ALL_DAYS, null, "2027-01-02").toLocalDate());
        assertEquals(LocalDate.of(2027, 1, 11), plan("2027-01-01T04:00:00Z", 1, null, "2027-01-04").toLocalDate());
        assertFalse(Scheduling.isSendDay(LocalDate.of(2027, 1, 2), Scheduling.ALL_DAYS, null, LocalDate.of(2027, 1, 2)));
    }
    @Test public void reservedDayIsNeverScheduledAgain() {
        Instant beforeNine = Instant.parse("2027-01-01T02:00:00Z"); // 07:30 IST
        LocalDate today = LocalDate.of(2027, 1, 1);
        assertEquals(today.plusDays(1), Scheduling.nextUnreserved(beforeNine, 9, 0, Scheduling.INDIA,
                Scheduling.ALL_DAYS, null, null, today).toLocalDate());
        assertNull(Scheduling.nextUnreserved(beforeNine, 9, 0, Scheduling.INDIA,
                Scheduling.ALL_DAYS, today, null, today));
    }
    @Test public void daysPlaceholderCountsDownAndNeverGoesNegative() {
        LocalDate end = LocalDate.of(2027, 1, 10);
        assertEquals("9 days left", MessageTemplate.render("{days} days left", LocalDate.of(2027, 1, 1), end));
        assertEquals("0 days left", MessageTemplate.render("{days} days left", LocalDate.of(2027, 1, 12), end));
        assertEquals("{days} days left", MessageTemplate.render("{days} days left", LocalDate.of(2027, 1, 1), null));
    }
    @Test public void historyLinesAreGroupedForDisplay() {
        assertEquals(HistoryKind.SUCCESS, HistoryKind.of("x · Handed to Android SMS API"));
        assertEquals(HistoryKind.SUCCESS, HistoryKind.of("x · Delivery report: delivered"));
        assertEquals(HistoryKind.FAILURE, HistoryKind.of("x · Carrier submission failed (2)"));
        assertEquals(HistoryKind.FAILURE, HistoryKind.of("x · Test SMS failed: no SIM"));
        assertEquals(HistoryKind.NOTICE, HistoryKind.of("x · Delivery pending (report not confirmed)"));
    }
}

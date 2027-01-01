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
        // The phone's date turned back.
        assertFalse(reservation.reserve(day));
        assertFalse(reservation.reserve(day.minusDays(30)));
        assertEquals(day.plusDays(1).toString(), stored[0]);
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
    @Test public void onlyHigherWellFormedReleaseTagsAreOffered() {
        assertTrue(UpdateRules.isNewer("android-v2.1.0", "2.0.0"));
        assertTrue(UpdateRules.isNewer("android-v2.10.0", "2.9.9"));
        assertFalse(UpdateRules.isNewer("android-v2.1.0", "2.1.0"));
        assertFalse(UpdateRules.isNewer("android-v2.0.0", "2.1.0"));
        assertFalse(UpdateRules.isNewer("v9.0.0", "2.1.0"));
    }
    @Test public void updatesDownloadOnlyFromTheReleaseRepository() {
        String base = "https://github.com/" + UpdateRules.REPOSITORY + "/releases/download/android-v2.1.0/";
        assertTrue(UpdateRules.isTrustedDownload(base + "AutoRemind.apk"));
        assertFalse(UpdateRules.isTrustedDownload(base.replace("https", "http") + "AutoRemind.apk"));
        assertFalse(UpdateRules.isTrustedDownload("https://example.com/AutoRemind.apk"));
    }
    @Test public void rearmingWaitsWhileADueAlarmMayStillArrive() {
        long now = 100_000_000L;
        assertTrue(Scheduling.safeToRearm(now + 1, now));
        assertFalse(Scheduling.safeToRearm(now - 60_000, now));
        assertTrue(Scheduling.safeToRearm(now - 3_600_000, now));
    }
    @Test public void daysPlaceholderCountsDownAndNeverGoesNegative() {
        LocalDate end = LocalDate.of(2027, 1, 10);
        assertEquals("9 days left", MessageTemplate.render("{days} days left", LocalDate.of(2027, 1, 1), end));
        assertEquals("0 days left", MessageTemplate.render("{days} days left", LocalDate.of(2027, 1, 12), end));
        assertEquals("{days} days left", MessageTemplate.render("{days} days left", LocalDate.of(2027, 1, 1), null));
    }
    @Test public void oldSingleReminderIsCarriedOver() {
        java.util.Map<String, Object> old = new java.util.HashMap<>();
        old.put("recipient", "+12025550123"); old.put("consent", true); old.put("enabled", false); old.put("hour", 8);
        old.put("end_date", "2027-02-01"); old.put("skip_date", "");
        Reminder r = Reminder.fromLegacy(old);
        assertEquals(1, r.id);
        assertEquals(8, r.hour);
        assertTrue(r.consent);
        assertFalse(r.enabled);
        assertEquals(LocalDate.of(2027, 2, 1), r.endDate);
        assertNull(r.skipDate);
        assertNull(Reminder.fromLegacy(new java.util.HashMap<String, Object>()));
    }
    @Test public void reminderSurvivesStorage() {
        Reminder r = new Reminder();
        r.id = 3; r.name = "Ravi"; r.phone = "+12025550123"; r.days = 5; r.consent = true; r.done = true;
        r.endDate = LocalDate.of(2027, 3, 4);
        Reminder copy = Reminder.fromJson(r.toJson());
        assertEquals("Ravi", copy.title());
        assertEquals(5, copy.days);
        assertTrue(copy.consent && copy.done && !copy.enabled);
        assertEquals(r.endDate, copy.endDate);
        assertNull(copy.skipDate);
    }
    @Test public void reservationFollowsTheNumberNotItsFormatting() {
        assertEquals(ReminderStore.reservationKey("+12025550123"), ReminderStore.reservationKey("12025550123"));
    }
    @Test public void subscriptionRollsForwardWithoutDrifting() {
        Subscription s = new Subscription();
        s.renewal = LocalDate.of(2027, 1, 31); s.cycleMonths = 1; s.notifyDays = 3;
        assertEquals(LocalDate.of(2027, 2, 28), s.upcoming(LocalDate.of(2027, 2, 1)));
        assertEquals(LocalDate.of(2027, 3, 31), s.upcoming(LocalDate.of(2027, 3, 1)));
        assertTrue(s.due(LocalDate.of(2027, 1, 28)));
        assertFalse(s.due(LocalDate.of(2027, 1, 27)));
        s.cycleMonths = 0;
        assertFalse(s.due(LocalDate.of(2027, 2, 1)));
    }
    @Test public void restoredRemindersNeedConsentAgain() {
        Backup backup = new Backup();
        Reminder r = new Reminder();
        r.id = 7; r.phone = "+12025550123"; r.consent = true; r.enabled = true; r.sim = 2;
        backup.reminders.add(r);
        backup.reservations.put("reserved_2025550123", LocalDate.of(2027, 1, 1));
        Backup restored = Backup.parse(backup.export());
        Reminder copy = restored.reminders.get(0);
        assertEquals(1, copy.id);
        assertFalse(copy.consent);
        assertFalse(copy.enabled);
        assertEquals(-1, copy.sim);
        assertEquals(LocalDate.of(2027, 1, 1), restored.reservations.get("reserved_2025550123"));
    }
    @Test public void damagedOrForeignBackupsAreRejected() {
        for (String bad : new String[]{"", "{}", "[1]", "{\"format\":\"other\",\"version\":1}"}) {
            assertThrows(IllegalArgumentException.class, () -> Backup.parse(bad));
        }
    }
    @Test public void contactNumbersAreTidiedAndMatchedAcrossCountryCodes() {
        assertEquals("+919876543210", PhoneNumbers.clean("+91 98765-43210"));
        assertEquals("9876543210", PhoneNumbers.clean("098765 43210"));
        assertEquals("+12025550123", PhoneNumbers.clean("00 1 (202) 555.0123"));
        assertEquals(ReminderStore.reservationKey("+919876543210"), ReminderStore.reservationKey("9876543210"));
    }
    @Test public void activityShowsOneRowPerSendWithItsStrongestStatus() {
        java.util.List<ActivityLog.Entry> rows = ActivityLog.parse(
                "01 Jan 2027, 09:01 AM · Ravi · Delivery report: delivered\n"
                + "01 Jan 2027, 09:00 AM · Ravi · Carrier accepted SMS part\n"
                + "01 Jan 2027, 09:00 AM · Ravi · Handed to Android SMS API\n"
                + "31 Dec 2026, 09:00 AM · Ravi · Handed to Android SMS API\n"
                + "31 Dec 2026, 08:00 AM · Paused all reminders");
        assertEquals(3, rows.size());
        assertEquals(ActivityLog.Status.DELIVERED, rows.get(0).status);
        assertEquals("09:01 AM", rows.get(0).time);
        assertEquals(ActivityLog.Status.PENDING, rows.get(1).status);
        assertEquals("31 Dec 2026", rows.get(1).date);
        assertEquals(ActivityLog.Status.INFO, rows.get(2).status);
    }
    @Test public void activityReadsVersionOneLines() {
        java.util.List<ActivityLog.Entry> rows = ActivityLog.parse("09 Dec 2026, 02:35 AM | · Handed to Android SMS API");
        assertEquals(ActivityLog.Status.PENDING, rows.get(0).status);
        assertEquals("Handed to Android SMS API", rows.get(0).detail);
    }
    @Test public void activityKeepsFailuresAndTestsApart() {
        java.util.List<ActivityLog.Entry> rows = ActivityLog.parse(
                "01 Jan 2027, 10:00 AM · Carrier submission failed (2)\n"
                + "01 Jan 2027, 09:00 AM · Ravi · Handed to Android SMS API");
        assertEquals(2, rows.size());
        assertEquals(ActivityLog.Status.FAILED, rows.get(0).status);
        assertEquals("", rows.get(0).label);
        assertEquals("Ravi", rows.get(1).label);
    }
    @Test public void monthlyLimitCountsEveryPart() {
        assertTrue(SmsBudget.allows(0, 500, 3));
        assertTrue(SmsBudget.allows(10, 8, 2));
        assertFalse(SmsBudget.allows(10, 9, 2));
    }
    @Test public void subscriptionCostIsNormalisedToAMonth() {
        Subscription s = new Subscription();
        s.amount = "Rs 1,200"; s.cycleMonths = 12;
        assertEquals("100.00", s.monthlyCost().toPlainString());
        s.amount = "199"; s.cycleMonths = 1;
        assertEquals("199.00", s.monthlyCost().toPlainString());
        s.cycleMonths = 0;
        assertEquals(0, s.monthlyCost().signum());
        s.cycleMonths = 1; s.amount = "free";
        assertEquals(0, s.monthlyCost().signum());
    }
    @Test public void messagesRotateAndSkipBlankLines() {
        Reminder r = new Reminder();
        r.message = "one"; r.variants = "two\n\n  three ";
        assertEquals("one", r.messageFor(0));
        assertEquals("two", r.messageFor(1));
        assertEquals("three", r.messageFor(2));
        assertEquals("one", r.messageFor(3));
    }
    @Test public void sendLimitStopsAtTheChosenCount() {
        Reminder r = new Reminder();
        r.sentCount = 50;
        assertFalse(r.sendLimitReached());
        r.maxSends = 3; r.sentCount = 2;
        assertFalse(r.sendLimitReached());
        r.sentCount = 3;
        assertTrue(r.sendLimitReached());
        assertEquals(3, Reminder.fromJson(r.toJson()).sentCount);
    }
    @Test public void quietDaysArePassedOver() {
        java.util.Set<LocalDate> quiet = new java.util.HashSet<>();
        quiet.add(LocalDate.of(2027, 1, 2));
        quiet.add(LocalDate.of(2027, 1, 3));
        ZonedDateTime next = Scheduling.nextOpen(Instant.parse("2027-01-01T04:00:00Z"), 9, 0, Scheduling.INDIA,
                Scheduling.ALL_DAYS, null, null, null, quiet);
        assertEquals(LocalDate.of(2027, 1, 4), next.toLocalDate());
    }
    @Test public void lateAndMissedSendsAreDetected() {
        long nine = Instant.parse("2027-01-01T03:30:00Z").toEpochMilli(), hour = 3_600_000L;
        LocalDate today = LocalDate.of(2027, 1, 1);
        assertFalse(Scheduling.tooLate(nine, nine + hour / 2));
        assertTrue(Scheduling.tooLate(nine, nine + 2 * hour));
        assertTrue(Scheduling.missedToday(nine, nine + 2 * hour, null));
        assertFalse(Scheduling.missedToday(nine, nine + 2 * hour, today));
        assertFalse(Scheduling.missedToday(nine, nine + 60_000, null));
        assertFalse(Scheduling.missedToday(nine, nine + 26 * hour, null));
    }
    private static String converse(String replies, String to) throws java.io.IOException {
        java.io.StringWriter sent = new java.io.StringWriter();
        SmtpClient.converse(new java.io.BufferedReader(new java.io.StringReader(replies)), sent,
                "me@example.com", "secret-pass", to, "Reminder", "Hello");
        return sent.toString();
    }
    private static final String OK = "220 hi\n250-server\n250 ok\n334 u\n334 p\n235 in\n250 ok\n250 ok\n354 go\n250 queued\n221 bye\n";
    @Test public void emailFollowsTheSmtpConversation() throws java.io.IOException {
        String sent = converse(OK, "friend@example.com");
        assertTrue(sent.startsWith("EHLO autoremind\r\nAUTH LOGIN\r\n"));
        assertTrue(sent.contains("RCPT TO:<friend@example.com>\r\n"));
        assertTrue(sent.contains("SGVsbG8=\r\n.\r\n"));
        assertFalse(sent.contains("secret-pass"));
    }
    @Test public void emailErrorsAreReportedWithoutSecrets() {
        java.io.IOException refused = assertThrows(java.io.IOException.class,
                () -> converse("220 hi\n250 ok\n334 u\n334 p\n535 bad credentials secret-pass\n", "friend@example.com"));
        assertEquals("Mail server replied 535", refused.getMessage());
    }
    @Test public void emailAddressesCannotSmuggleCommands() {
        assertFalse(SmtpClient.isAddress("a@b.com\r\nRCPT TO:<x@y.com>"));
        assertFalse(SmtpClient.isAddress("no-at-sign"));
        assertThrows(java.io.IOException.class, () -> converse(OK, "a@b.com>\r\nDATA"));
    }
    @Test public void ownerNameIsAddedOnlyWhenGiven() {
        assertEquals("Pay up - Ravi", ReminderStore.signed("Pay up", "Ravi"));
        assertEquals("Pay up", ReminderStore.signed("Pay up", ""));
        assertEquals(ActivityLog.Status.SENT, ActivityLog.statusOf("Email sent"));
    }
    private static Reminder planned(int hour) {
        Reminder r = new Reminder();
        r.id = 1; r.phone = "+12025550123"; r.hour = hour;
        return r;
    }
    private static final Instant NOON = ZonedDateTime.of(2027, 1, 1, 12, 0, 0, 0, Scheduling.INDIA).toInstant();
    private static java.util.List<Plan.Slot> week(Reminder r, java.util.Set<LocalDate> quiet, LocalDate reserved) {
        return Plan.between(java.util.Collections.singletonList(r), NOON, LocalDate.of(2027, 1, 1), LocalDate.of(2027, 1, 7),
                quiet, r2 -> reserved);
    }
    @Test public void planListsOnlyFutureOpenDays() {
        assertEquals(6, week(planned(9), java.util.Collections.emptySet(), null).size());
        assertEquals(7, week(planned(15), java.util.Collections.emptySet(), null).size());
        assertEquals(5, week(planned(15), java.util.Collections.singleton(LocalDate.of(2027, 1, 3)), LocalDate.of(2027, 1, 1)).size());
        Reminder done = planned(15);
        done.done = true;
        assertTrue(week(done, java.util.Collections.emptySet(), null).isEmpty());
    }
    @Test public void planStopsAtTheSendLimit() {
        Reminder r = planned(15);
        r.maxSends = 3; r.sentCount = 1;
        assertEquals(2, week(r, java.util.Collections.emptySet(), null).size());
    }
    @Test public void activityStatsCountOneWeek() {
        String history = "02 Jan 2027, 09:00 AM · A · Failed: no signal\n"
                + "01 Jan 2027, 09:00 AM · B · Handed to Android SMS API\n"
                + "01 Jan 2027, 08:00 AM · A · Carrier accepted SMS part\n"
                + "01 Jan 2027, 07:00 AM · Paused all reminders\n"
                + "20 Dec 2026, 09:00 AM · A · Carrier accepted SMS part";
        ActivityStats stats = ActivityStats.of(ActivityLog.parse(history), LocalDate.of(2027, 1, 1), 7);
        assertEquals(1, stats.sent);
        assertEquals(1, stats.pending);
        assertEquals(1, stats.failed);
        assertArrayEquals(new int[]{2, 1, 0, 0, 0, 0, 0}, stats.perDay);
        assertEquals(4, stats.entries.size());
    }
    @Test public void emailOnlyReminderNeedsNoNumber() throws org.json.JSONException {
        Reminder r = new Reminder();
        r.bySms = false; r.email = "friend@example.com";
        assertEquals("friend@example.com", r.title());
        assertEquals("friend@example.com", r.recipient());
        assertFalse(Reminder.fromJson(r.toJson()).bySms);
        assertTrue(Reminder.fromJson(new org.json.JSONObject()).bySms);
        Backup backup = new Backup();
        backup.reminders.add(r);
        assertEquals("friend@example.com", Backup.parse(backup.export()).reminders.get(0).email);
    }
    @Test public void turningTheDateBackSchedulesNothingUpToTheLastAttempt() {
        LocalDate last = LocalDate.of(2027, 1, 20);
        ZonedDateTime next = Scheduling.nextUnreserved(NOON, 15, 0, Scheduling.INDIA, Scheduling.ALL_DAYS, null, null, last);
        assertEquals(last.plusDays(1), next.toLocalDate());
        assertTrue(week(planned(15), java.util.Collections.emptySet(), last).isEmpty());
        assertNull(Scheduling.nextUnreserved(NOON, 15, 0, Scheduling.INDIA, Scheduling.ALL_DAYS, last, null, last));
    }
    @Test public void engineStateAndCountdownReadCorrectly() {
        assertEquals(Insight.Engine.ATTENTION, Insight.engine(false, true, 2));
        assertEquals(Insight.Engine.PAUSED, Insight.engine(true, true, 2));
        assertEquals(Insight.Engine.STOPPED, Insight.engine(true, false, 0));
        assertEquals(Insight.Engine.OPERATIONAL, Insight.engine(true, false, 1));
        assertEquals("2h 14m", Insight.countdown(2 * 3600 + 14 * 60 + 9));
        assertEquals("14m 05s", Insight.countdown(845));
        assertEquals("1d 2h", Insight.countdown(93_600));
        assertEquals("0m 00s", Insight.countdown(-5));
    }
    @Test public void journeyFollowsOneAttempt() {
        java.util.List<ActivityLog.Entry> entries = ActivityLog.parse("01 Jan 2027, 09:01 AM · A · Delivery report: delivered\n"
                + "01 Jan 2027, 09:00 AM · A · Carrier accepted SMS part\n01 Jan 2027, 09:00 AM · A · Handed to Android SMS API\n"
                + "01 Jan 2027, 08:00 AM · B · Failed: no signal\n01 Jan 2027, 07:00 AM · C · Dry run: nothing was sent");
        Insight.Journey a = Insight.journey(entries, "A", "01 Jan 2027");
        assertEquals("09:00 AM", a.sent);
        assertEquals("09:01 AM", a.delivered);
        assertEquals("no signal", Insight.journey(entries, "B", "01 Jan 2027").reason);
        assertTrue(Insight.journey(entries, "C", "01 Jan 2027").dryRun);
        assertNull(Insight.journey(entries, "A", "02 Jan 2027"));
    }
    @Test public void historyExportQuotesCellsAndDefusesFormulas() {
        String csv = ActivityStats.csv(ActivityLog.parse("01 Jan 2027, 09:00 AM · =SUM(\"A\") · Failed: no, signal"));
        assertTrue(csv.startsWith("date,time,reminder,status,detail\r\n"));
        assertTrue(csv.contains("\"'=SUM(\"\"A\"\")\",\"failed\",\"Failed: no, signal\""));
    }
    @Test public void csvImportReadsRowsAndSkipsBadOnes() {
        Subscription saved = new Subscription();
        saved.name = "Prime";
        CsvImport result = CsvImport.parse("name,amount,date,cycle,notify\n\"Music, family\",179,2027-02-01,monthly,5\n"
                + "Cloud,1300,15/03/2027,Yearly\nPrime,299,2027-02-01\nBroken,1,31-02-2027\n",
                java.util.Collections.singletonList(saved));
        assertEquals(2, result.items.size());
        assertEquals(2, result.skipped);
        assertEquals("Music, family", result.items.get(0).name);
        assertEquals(5, result.items.get(0).notifyDays);
        assertEquals(12, result.items.get(1).cycleMonths);
        assertEquals(LocalDate.of(2027, 3, 15), result.items.get(1).renewal);
    }
    @Test public void weeklySummaryRunsOnSundayEvening() {
        ZonedDateTime next = Scheduling.nextWeeklySummary(NOON);
        assertEquals(LocalDate.of(2027, 1, 3), next.toLocalDate());
        assertEquals(18, next.getHour());
    }
    @Test public void dryRunIsSavedWithTheReminder() throws org.json.JSONException {
        Reminder r = planned(9);
        r.dryRun = true;
        assertTrue(Reminder.fromJson(r.toJson()).dryRun);
        assertFalse(Reminder.fromJson(new org.json.JSONObject()).dryRun);
    }
    @Test public void onlyADefiniteRefusalAllowsSendingEmailAgain() {
        assertThrows(SmtpClient.NotSent.class, () -> converse("220 hi\n250 ok\n334 u\n334 p\n535 no\n", "friend@example.com"));
        assertThrows(SmtpClient.NotSent.class, () -> converse(OK.replace("250 queued\n221 bye\n", "554 rejected\n"), "friend@example.com"));
        java.io.IOException unknown = assertThrows(java.io.IOException.class,
                () -> converse(OK.replace("250 queued\n221 bye\n", ""), "friend@example.com"));
        assertFalse(unknown instanceof SmtpClient.NotSent);
    }

    @Test public void supportLinkIsHttpsAndCarriesNoUserData() {
        org.junit.Assert.assertEquals("https://www.buymeacoffee.com/shadow_tr", Support.URL);
        java.net.URI link = java.net.URI.create(Support.URL);
        org.junit.Assert.assertNull(link.getQuery());
        org.junit.Assert.assertNull(link.getFragment());
    }
}

# AutoRemind roadmap

Where the app goes next. Phases are ordered by dependency and have no dates. Only the "Shipped" list exists today.

## Direction

A reminder assistant that is obvious at a glance, never sends twice by accident, and never sends to someone who has not agreed.

## Shipped in Android 2.0

- Home, Setup and History tabs with a dark visual theme.
- Countdown ring, next-message preview and readiness checklist.
- Repeat days, optional end date, `{days}` countdown placeholder and skip next send.
- Message templates and an SMS segment counter.
- Colour-coded attempt history.
- Strictly one scheduled attempt per day: the "Allow another today" override is removed.
- Editing the recipient number withdraws consent until it is confirmed again.

## Phase 1: prove it on real phones

- Run a device checklist: reboot, Doze, dual SIM, permission revoked, delayed alarm, small screen and large font.
- Notify the sender when a send fails or the plan completes.
- Add instrumented UI tests with a fake SMS transport.

**Done when:** a week of scheduled sends on a test phone matches the history, with no duplicates.

## Phase 2: faster to use

- Home screen widget with the countdown.
- Quick Settings tile to pause and resume.
- Tamil and English interface.
- Light theme and accessibility pass (TalkBack, contrast, touch targets).

## Phase 3: more than one reminder

- Several reminders, each with its own recipient, consent record, schedule and history.
- Reservation keyed by reminder and date, plus a global daily send limit.
- Consent record with date and method, and one-tap withdrawal.
- Migration that keeps the current single reminder and its reservation.

**Done when:** no reminder can send without its own current consent.

## Phase 4: cloud and WhatsApp in one view

Needs explicit approval before anything is wired or deployed.

- Read-only status from the Python service: last request, webhook delivery status, errors.
- Authenticated relay with short-lived, single-use, device-bound commands, as described in the README.
- Exactly one active schedule mode, local or cloud, enforced on both sides.

**Costs to check first:** relay hosting and Meta template message charges.

## Phase 5: experiments

- Suggest a send time from past delivery reports, computed on the device. Never change it without confirmation.
- Draft message variants for the sender to approve. Nothing generated is sent unreviewed.
- Recipient opt-out by replying STOP. This needs permission to receive SMS, which widens what the app can read.

## Not planned

- Bulk or marketing messaging.
- Automating the WhatsApp consumer app or bypassing platform rules.
- Silent retries of uncertain sends.

## Standing constraints

- Android may delay alarms because of battery policy, force stop or a powered-off phone.
- Google Play restricts the SMS permission, so distribution stays by direct APK install.
- A handoff to Android is not proof of delivery.

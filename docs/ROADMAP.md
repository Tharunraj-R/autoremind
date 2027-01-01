# AutoRemind roadmap

Where the app goes next. Phases are ordered by dependency and have no dates. Only the "Shipped" list exists today.

## Direction

A reminder assistant that is obvious at a glance, never sends twice by accident, and never sends to someone who has not agreed.

## Shipped in Android 3.0

- Up to 10 reminders, each with its own recipient, consent, schedule and history label.
- One scheduled attempt per number per day.
- Sent and failed notifications, and "Mark as done".
- Home screen widget, Quick Settings pause tile, Tamil and English.
- Subscription renewal tracker with on-phone alerts.
- Countdown, repeat days, end date, `{days}`, skip next, templates and in-app update.

## Added in 3.1

- Contact picker, backup and restore, and SMS reminders created from a subscription.

## Added in 4.x

- Green dashboard design with Schedule and Activity screens.
- App lock, monthly SMS limit, subscription spend summary, Activity details and email hand-off.

## Added in 4.2

- Missed-send prompt, quiet days, rotating messages, send limit per reminder and a green app icon.

## Added in 4.3

- Owner name and signature, sending SIM choice, sender mail account and automatic email alongside SMS.

## Added in 5.0

- New Home, Schedule, Activity and editor design.
- Dry run per reminder, delivery report alert, manual email resend, CSV subscription import and weekly summary.

## Added in 5.1

- Home dashboard cards, Activity filters, success rate and history export, and Duplicate reminder.

## Added in 5.2

- Email as its own channel: email-only, SMS-only or both, with no SMS permission needed for email.

## Added in 5.3

- New Home with a status orb, live countdown, today's progress and upcoming timeline.
- Reminder Detail with the delivery journey, swipe to edit, pause or delete, and a quick New reminder sheet. A reminder saved from the sheet stays stopped until started.

## Added in 5.4

- Visual redesign across the app, including Activity, Settings, the editor and dialogs: near-black surfaces, light ribbon, glass orb, logo, serif headings and new icons. Home ends at System Health; its former cards remain on Schedule, Activity and Settings.

## Added in 5.5

- Home cards return below the timeline; Reminder Detail shows the next send dates, facts and actions; Schedule shows a week summary.

## Added in 5.6

- Schedule lists every reminder and adds Pause all and Quiet days; the week summary no longer counts stopped reminders.

## Added in 5.7

- Optional **Support AutoRemind** card in Settings that opens Buy Me a Coffee in the browser. No payment SDK, tracker or new permission; every feature stays free.

## Next: prove it on real phones

- Run a device checklist: reboot, Doze, dual SIM, permission revoked, delayed alarm, small screen and large font.
- Have a Tamil speaker review the translation.
- Record consent date and method.
- Light theme and accessibility pass (TalkBack, contrast, touch targets).
- Instrumented UI tests with a fake SMS transport.

**Done when:** a week of scheduled sends on a test phone matches the history, with no duplicates.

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

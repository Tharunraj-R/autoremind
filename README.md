# AutoRemind

AutoRemind submits one approved WhatsApp template through Meta's official WhatsApp Cloud API. GitHub Actions runs it daily at 9:00 AM Asia/Kolkata (`03:30 UTC`) and supports manual dispatch. GitHub schedules are best effort and can run late.

The configured reminder is `dai subscription cancel pannu da time mudiya podhu apro 11000 gali`. Live sending and recipient consent are both off by default. An API acceptance response does not confirm delivery.

## Requirements and local setup

- Python 3.12
- A Meta business/app setup with WhatsApp Cloud API access
- A currently approved template compatible with the configured message parameter
- The recipient's explicit, current consent
- A GitHub repository with Actions enabled for hosted scheduling and persistent state

```powershell
py -3.12 -m venv .venv
.\.venv\Scripts\python.exe -m pip install -r requirements.txt
Copy-Item .env.example .env
```

Use the virtual environment interpreter for local commands. The dependency list includes `tzdata` for IANA timezone support on Windows. Keep `.env` private; it is ignored by Git. Never put tokens or real phone numbers in source, `config.json`, issue reports, or logs.

Local dry-run validates the configuration and does not reserve the daily slot or call any API:

```powershell
.\.venv\Scripts\python.exe -m src.main --dry-run
```

The normal local invocation is guarded and will not send with the example settings:

```powershell
.\.venv\Scripts\python.exe -m src.main
```

## Configuration and safeguards

`config.json` holds the reminder text, schedule, timezone, and persistent `enabled` switch. Do not put credentials or recipient numbers there. Set the following locally in `.env` or in GitHub Actions secrets/variables:

| Name | GitHub storage | Purpose |
| --- | --- | --- |
| `WHATSAPP_ACCESS_TOKEN` | Secret | Meta access token |
| `WHATSAPP_PHONE_NUMBER_ID` | Secret | Registered Cloud API sending number ID |
| `WHATSAPP_RECIPIENT_NUMBER` | Secret | Recipient in international digits, optionally with `+` |
| `WHATSAPP_API_VERSION` | Variable | Explicit supported Graph API version, such as `vNN.N`; verify with Meta before use |
| `WHATSAPP_TEMPLATE_NAME` | Variable | Approved template name |
| `WHATSAPP_TEMPLATE_LANGUAGE` | Variable | Approved language, for example `en_US` |
| `RECIPIENT_CONSENT` | Variable | `true` only while consent is current; otherwise `false` |
| `LIVE_SEND_ENABLED` | Variable | Must be deliberately set to `true` to allow sending; default is `false` |

Both `RECIPIENT_CONSENT=true` and `LIVE_SEND_ENABLED=true` are required, along with `enabled: true` and all valid credentials/template settings. The application submits only an approved template request and does not bypass WhatsApp policies. The API version has no assumed default; configure one Meta currently supports.

## Stop or resume automation

To stop immediately, turn off `LIVE_SEND_ENABLED` and/or `RECIPIENT_CONSENT` in the Actions variables, and disable the GitHub Actions workflow. Set `enabled` to `false` in `config.json` to keep the app disabled if the workflow is later re-enabled. For local control:

```powershell
.\.venv\Scripts\python.exe -m src.main --disable
.\.venv\Scripts\python.exe -m src.main --enable
```

Stop sending immediately if the recipient withdraws consent: set `RECIPIENT_CONSENT=false` and disable the workflow. Resume only after consent is renewed and the other deployment checks are satisfied. A reservation already written for today is retained even if sending was stopped afterward.

## Durable duplicate prevention

Before a live request, the application reserves a file in `.autoremind-state/` through the GitHub Contents API. The filename contains the delivery date in the configured timezone and a SHA-256 hash of the recipient, so the recipient number is not written into the ledger. The reservation is created without a file SHA; the workflow does not overwrite an existing day's reservation. A repeated scheduled or manual run sees the existing reservation and skips sending. The workflow concurrency group also serializes its own runs.

The reservation is written **before** contacting WhatsApp and is never cleared automatically. A failed state read/write stops the run without sending. If the WhatsApp outcome is ambiguous (for example, a timeout), the date remains reserved and the app does not retry. Check Meta delivery/status information and resolve the date's state through a deliberate operator process before considering another attempt.

This is an at-most-one **attempt** per recipient and local calendar date for runs using this repository ledger. It does not guarantee message delivery. It depends on GitHub Contents API availability, `GITHUB_TOKEN` with repository `contents: write`, and all send paths using this ledger. GitHub's API and branch protection policies can prevent the reservation commit, in which case sending fails closed. The workflow has minimal `contents: write` permission for this feature; tokens are not logged. A user with repository write access can still alter or delete the ledger. It is not a transactional external lock against runs from other repositories or other sending systems.

Dry-runs, disabled runs, and runs without current consent do not consume the slot. A rejected/failed API request after reservation does consume it to avoid blind retries.

## GitHub Actions deployment requirements

1. Push the project to a GitHub repository when ready; this audit does not publish or deploy it.
2. Configure the three WhatsApp secrets and the repository variables listed above. Set `WHATSAPP_API_VERSION` explicitly to a version supported by your Meta app.
3. Confirm the approved template, recipient's consent, Meta account permissions, and applicable message charges.
4. Keep `LIVE_SEND_ENABLED` unset or `false` while validating. The workflow's `GITHUB_TOKEN` needs the configured `contents: write` permission to commit state files.
5. Obtain live-send approval before setting `LIVE_SEND_ENABLED=true`; no live message is sent as part of this repository's tests or dry-runs.
6. Enable the workflow. Use `workflow_dispatch` for a manual run; it uses the same daily reservation as scheduled runs.

Meta may charge for WhatsApp messages under current account, market, category, and pricing rules. GitHub Actions usage limits also apply. Scheduled runs may be delayed, and inactive public repositories may have scheduled workflows disabled by GitHub. This project does not receive delivery webhooks; monitor message status through the Meta integration.

## Troubleshooting

- **No message request:** check `enabled`, consent, live-send setting, and whether today's reservation already exists.
- **Persistent state unavailable:** check Actions `contents: write` permission, branch protection, GitHub API availability, and workflow logs. The application intentionally sends nothing when it cannot reserve.
- **Missing settings:** verify secret/variable names and that the API version is explicitly set.
- **HTTP error or timeout:** verify Meta permissions, number ID, recipient eligibility, template name/language, and account limits. Errors do not include response bodies or credentials; ambiguous outcomes are not retried.
- **Accepted but not received:** API acceptance is not delivery confirmation. Check Meta message status and recipient eligibility/consent.

## Meta delivery status webhook (local receiver)

Configure these values in the private local `.env` file (or inject them from a secret manager): `META_APP_SECRET` (used to verify POST signatures) and `WEBHOOK_VERIFY_TOKEN` (a private token you choose and enter in Meta). Never commit `.env` or share either value. Both are required; the server fails closed if either is missing.

Start the receiver from the repository root. It listens only on `127.0.0.1:5000`, with Flask debug mode and the automatic reloader disabled. It has no message sending endpoint.

```powershell
Copy-Item .env.example .env # only if .env does not already exist
# Edit .env locally and set META_APP_SECRET and WEBHOOK_VERIFY_TOKEN.
.\.venv\Scripts\python.exe -m src.webhook
```

In a separate PowerShell window, start a Cloudflare Quick Tunnel manually:

```powershell
cloudflared tunnel --url http://127.0.0.1:5000
```

In Meta Developer Platform, set the callback URL to the temporary `https://….trycloudflare.com/webhook` URL printed by cloudflared, enter the exact `WEBHOOK_VERIFY_TOKEN`, and subscribe to WhatsApp message status events (`messages`). Complete verification while the receiver and tunnel are running. Quick Tunnel URLs change between sessions; neither a tunnel nor server is started automatically by another project process.

The receiver checks `X-Hub-Signature-256` with HMAC-SHA256 against the raw request bytes. It accepts requests up to 1 MiB and rejects larger bodies. Valid signed WhatsApp events are acknowledged, while logs contain only known status names and bounded numeric diagnostic codes. Application code does not log query strings, tokens, phone numbers, message content, event IDs, or raw payloads. `GET /health` returns only `{"status":"ok"}`. The Flask development server is intended for local diagnosis; persistent public operation requires a secured production WSGI deployment and secret management. Webhook events do not trigger sends, retries, or changes to the daily reservation.

`src.webhook` loads the repository-root `.env` when imported and does not replace environment variables already set by the shell or hosting platform. Startup fails closed if either webhook secret is missing. Signature checks compute HMAC-SHA256 using the exact raw request body bytes before JSON parsing, the App Secret encoded as UTF-8, and compare the lowercase hexadecimal digest after requiring the exact `sha256=` prefix and 64 lowercase hex characters. Comparison is constant-time. Logs report only one of `SIGNATURE_HEADER_MISSING`, `SIGNATURE_FORMAT_INVALID`, `SIGNATURE_DIGEST_MISMATCH`, or `SIGNATURE_VALID`; they never include signature material or request data. POST diagnostics also include the fixed endpoint, body length, event category (`messages` or `statuses`), delivery status, and HTTP response status. Failed delivery events may include bounded numeric Meta error codes. Werkzeug access logging is disabled to avoid printing the verification token in a GET URL.

For local diagnosis, run from the repository root. Start the receiver in one PowerShell window:

```powershell
.\.venv\Scripts\python.exe -m src.webhook
```

In a second PowerShell window, send four synthetic requests to `127.0.0.1` using the private `.env` secret. This does not contact Meta or the Cloudflare tunnel and prints only scenario names and HTTP statuses:

```powershell
.\.venv\Scripts\python.exe .\scripts\diagnose_webhook_signature.py
```

Expected results are HTTP 200 for the valid synthetic signature and HTTP 401 for missing, malformed, and mismatched signatures. Check the receiver terminal for the matching safe reason codes. Never paste secrets, signature values, or real payloads into logs or support requests.


## Native Android SMS gateway

`apps/android-gateway/` is a separate native Java/XML application inside this repository. It does not replace the Python WhatsApp backend or its GitHub Actions schedule. Android local scheduling is offline and uses `AlarmManager` in the `Asia/Kolkata` time zone. SMS is disabled until the user starts it in the app and grants the requested permissions. Recipient number, message, schedule, consent, enable state, SIM preference, local day reservation, and attempt history are stored in app-private preferences. No phone number or SMS content is sent to the Python backend.

### Development setup and build

The module targets compile SDK 37 (already installed), Android Build Tools 36.0.0, AGP 9.1.1, Gradle 9.3.1, and Java 25 to run Gradle. Java source/bytecode compatibility is 17. Minimum Android version is API 26. Set `JAVA_HOME` to `D:\Android\Studio\jbr`, `ANDROID_HOME` to `D:\Android\Sdk`, and `GRADLE_USER_HOME` to `D:\Android\Gradle`. Run commands from `apps/android-gateway/`:

```powershell
..\..\.venv\Scripts\python.exe -m pytest -q
.\gradlew.bat --version
.\gradlew.bat :app:dependencies
.\gradlew.bat :app:testDebugUnitTest
.\gradlew.bat :app:lintDebug
.\gradlew.bat :app:assembleDebug
```

The debug APK is generated at `apps/android-gateway/app/build/outputs/apk/debug/app-debug.apk`. APK installation is manual: copy it to the phone, enable installation for the file manager/browser used, then open it. Do not install or enable automation until consent, recipient, SIM, carrier charges, and device restrictions are understood.

### Permissions and operation

The application requests `SEND_SMS`, reboot notification, exact-alarm access, and `READ_PHONE_STATE` only when the user asks to choose a SIM. It does not request contacts, location, incoming SMS, storage/media, or accessibility access; contacts are chosen through the system picker. Internet access is used for email and app updates, and notification and install-package permissions for alerts and updates. Android 12+ requires the user to allow exact alarms in system settings. SMS runtime permission is requested when Start is pressed or before a confirmed test send. Refusing permission leaves automation stopped. A dual-SIM list is shown when available and permission is granted; otherwise Android's default SMS subscription is used.

To start, enter the recipient in international format, review/edit the message and daily time, check the consent box, and choose **Start Automation**. The status changes to Running only after the configuration has been saved and the alarm scheduled. **Stop Automation** cancels the scheduled alarm. **Send Test SMS** always shows a confirmation that it sends a real SMS and may incur carrier charges. It uses the configured recipient/message and does not change the recurring schedule. Attempt history records local handoff and later SMS sent/delivery callbacks; carrier delivery reports may be unavailable. The counter is not a delivery guarantee.

The app reserves the local date synchronously before transmission, makes no blind retries, and skips accumulated missed days. A failed/ambiguous attempt consumes that day's reservation. Reboot and time-zone/time changes reschedule enabled automation. Android may delay exact alarms due to revoked permission, force-stop, battery policies, device shutdown, missing cellular service, SIM removal, or OEM restrictions. Keep the phone powered, connected to cellular service, and allow AutoRemind to run in the background. A scheduled local alarm requires no internet or laptop.

### Cloud integration boundary and security

Cloud scheduling is not implemented or enabled. The future design is GitHub Actions → existing Python backend → authenticated HTTPS relay → Android Gateway outbound authenticated polling. The relay would issue device-bound commands with unique IDs, short expiry, and replay protection; the Android side would accept only the locally approved recipient/message and reserve the local date before sending. Durable command-ID storage, authentication, TLS validation, key rotation/Android Keystore credentials, stale-command rejection, and atomic local/cloud mode exclusion are required before any remote SMS feature is connected. There is no public endpoint and no arbitrary-message command path in this local-only build. No provider, account, or relay has been selected or deployed. Do not run both schedules for the same recipient.

### Android troubleshooting

- **No scheduled status:** verify consent, valid international recipient/message, SMS permission, and exact-alarm access.
- **Time appears delayed:** inspect Android exact-alarm permission and battery/background restrictions; this app cannot override force-stop or a powered-off phone.
- **No SMS or failed attempt:** check SIM readiness/default SIM, carrier plan, cellular signal, SMS capability, and app permission; calling Android's API does not guarantee carrier submission or delivery.
- **SIM selector is absent:** connect/activate multiple SIMs and use its optional Phone state permission. The default SIM remains available if permission is declined.
- **No retry after a failed attempt:** this is deliberate duplicate protection. Resolve the outcome and wait for the next local day; do not clear the reservation when the prior outcome is ambiguous.
- **Build tools missing:** the wrapper downloads Gradle and AGP dependencies on first build. Keep Gradle cache on D: and use the normal approved development network.

Carrier charges and any future cloud hosting costs depend on the operator and services selected. Local mode has no recurring cloud component.

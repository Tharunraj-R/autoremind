# AutoRemind Android release signing

The Android app keeps application ID `com.autoremind.gateway`, uses version name `5.7.0` and version code `50700`. Increase the version code for every future update; keep it greater than every version already distributed. The release build reads signing configuration only from process environment variables.

## Using the app

- **Home:** a status orb (green running, grey stopped, amber paused or setup needed), the next send with a live countdown and Pause, today's progress, up to three upcoming or stopped reminders, last seven days, quick actions, the next message, upcoming renewals and System Health.
- **Schedule:** pick a day in the week strip or the month label to see that day's sends on a timeline, with search and an All/Running/Stopped filter. Tap a row for details, swipe right to edit, or swipe left to pause or delete. Under the day are a summary of the week, **Pause all**, **Quiet days**, every saved reminder, and subscription renewal alerts with **Import from CSV file** (`name,amount,yyyy-MM-dd,monthly|yearly|once,alert days`; only name and date are required).
- **Support AutoRemind (Settings):** an optional **Buy Me a Coffee** button that opens https://www.buymeacoffee.com/shadow_tr in your browser when you tap it. The app takes no payment and sends no data with the link.
- **Reminder Detail:** the Scheduled, Sent and Delivered steps, the message, Start or Pause, Edit, the next three send dates, a few facts, and Skip next, Duplicate and Delete. Its ⋮ menu has Skip next, Mark as done, Duplicate (message and plan only; the number and consent are entered fresh) and Delete.
- **New reminder:** the centre **+** opens a sheet for an SMS or email reminder with a consent box. Saving does not start it. **More options** opens the full editor.
- **Activity:** any of the last eight weeks as a chart, Sent/Pending/Failed totals and a timeline. Tap a row for every report. Filter by status, see the eight-week success rate and export the stored history as CSV.
- **Settings:** readiness checklist, English or Tamil (Android 13+), backup and restore, and updates. A backup file is not encrypted; restored reminders come back stopped and need consent again.
- **Editor:** channel (SMS, email or both), name, number or email address and consent, message, time, repeat (daily, weekdays, weekends or chosen days) and safety mode. **Dry run** follows the schedule and records it in Activity but sends no SMS or email. Extra messages, end date, send limit, SIM and test SMS are under **More options**. The WhatsApp option is shown as unavailable.
- **Safety and extras:** optional app lock (phone screen lock), monthly SMS limit, subscription spend totals, tap an Activity row for details, and **Email this message**, which opens your mail app for you to send.
- **Control:** rotate several messages, stop after a set number of sends, and mark quiet days. A send more than an hour late is not sent automatically; the app asks first. A test SMS counts as that day's message to the number. No date on or before the last attempt sends again, so turning the date back cannot repeat a message; if a send happens while the date is wrongly set ahead, that number stays blocked until the real date passes it.
- **Sender:** owner name (optionally added to messages), which SIM sends, and a mail account. A reminder with the Email channel is emailed at its set time, with or without an SMS, at most once per address per day, using SMTP over TLS. Use an app password; it is encrypted with an Android Keystore key and left out of backups.
- **Alerts:** an optional notice when no delivery report arrives about an hour after the carrier accepts a reminder (some carriers never report, and a reboot drops the pending check), and an optional Sunday 6 PM summary of the week. Both use inexact alarms.
- **Email again:** offered in Activity only when the mail server definitely refused today's email. An uncertain result, such as a lost connection after the message was sent, is never retried.
- **Outside the app:** home screen countdown widget, Quick Settings pause tile, and notifications for sent and failed reminders.

Up to 10 reminders, each with its own consent. A number receives at most one scheduled SMS per day, even if several reminders use it. Changing a number clears its consent. Write `{days}` to count down to the end date.

Future plans are in [docs/ROADMAP.md](../../docs/ROADMAP.md).

## Releases and in-app update

**Setup → Check for updates** reads the latest release of the public repository `Tharunraj-R/autoremind-releases`, which holds APKs only. Android asks for confirmation before installing and accepts only an APK signed with the same key as the installed app. This check and download use the internet, as email sending does.

To publish, raise `versionCode` and `versionName` in `app/build.gradle`, then run from the repository root:

```powershell
powershell -ExecutionPolicy Bypass -File scripts\release.ps1 -Install
```

It asks for the keystore password, builds and verifies the signed APK, publishes release `android-v<version>` if you give a GitHub token (fine-grained, Contents read and write, release repository only), and with `-Install` installs it on the connected phone.

## Create and protect the permanent signing key

Create a JKS key once and keep a secure offline backup. Losing this key prevents updates to APKs signed with it. Do not commit, email, or put the key in cloud source control. Keep the keystore and its passwords under the owner's control. The alias used below is `autoremind-release`.

From the repository root, run `keytool -genkeypair -v -keystore apps/android-gateway/autoremind-release.jks -alias autoremind-release -keyalg RSA -keysize 3072 -validity 10000 -dname "CN=AutoRemind Release, OU=Android, O=AutoRemind, C=IN"`. Keytool prompts for the keystore password without echoing it. Use the same password for the private key when prompted (press Enter to reuse the store password).

## Build, test, lint, and verify

In PowerShell, enter passwords as secure prompts and build in that same session so they are not stored in shell history or project files:

```powershell
$storeSecret = Read-Host 'Keystore password' -AsSecureString
$keySecret = Read-Host 'Key password' -AsSecureString
$storePtr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($storeSecret)
$keyPtr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($keySecret)
try {
    $env:AUTOREMIND_RELEASE_STORE_FILE = (Resolve-Path 'apps/android-gateway/autoremind-release.jks').Path
    $env:AUTOREMIND_RELEASE_STORE_PASSWORD = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($storePtr)
    $env:AUTOREMIND_RELEASE_KEY_PASSWORD = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($keyPtr)
    $env:AUTOREMIND_RELEASE_KEY_ALIAS = 'autoremind-release'
    Set-Location 'apps/android-gateway'
    .\gradlew.bat :app:testDebugUnitTest :app:lintRelease :app:assembleRelease --console=plain
    if ($LASTEXITCODE -ne 0) { throw 'Gradle release checks failed.' }
    Set-Location ../..
    New-Item -ItemType Directory -Force release | Out-Null
    Copy-Item apps/android-gateway/app/build/outputs/apk/release/app-release.apk release/AutoRemind-v2.0.0.apk -Force
    apksigner verify --verbose --print-certs release/AutoRemind-v2.0.0.apk
    Get-FileHash release/AutoRemind-v2.0.0.apk -Algorithm SHA256
} finally {
    [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($storePtr)
    [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($keyPtr)
    Remove-Item Env:AUTOREMIND_RELEASE_STORE_FILE,Env:AUTOREMIND_RELEASE_STORE_PASSWORD,Env:AUTOREMIND_RELEASE_KEY_PASSWORD,Env:AUTOREMIND_RELEASE_KEY_ALIAS -ErrorAction SilentlyContinue
}
```

Store the SHA-256 value with the delivered APK. Never use test credentials or a different signing key for an update. The APK uses SMS and exact-alarm capabilities; SMS may incur carrier charges. Android/Google Play Protect can warn on sideloaded apps requesting SMS access, particularly apps installed outside Play. Do not disable Play Protect. Review the package and install only on devices whose owner consents. This APK is not a Play Store submission; apps distributed through Google Play may need to meet current SMS permission and distribution policies.

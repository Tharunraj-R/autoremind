# AutoRemind Android release signing

The Android app keeps application ID `com.autoremind.gateway`, uses version name `4.3.0` and version code `40300`. Increase the version code for every future update; keep it greater than every version already distributed. The release build reads signing configuration only from process environment variables.

## Using the app

- **Home:** next send ring, Pause, sent/scheduled/failed totals, upcoming reminders and New reminder.
- **Schedule:** a card per reminder (Start, Stop, Skip next, Mark as done, Edit) and subscription renewal alerts.
- **Activity:** one row per send with Sent, Pending, Delivered or Failed, grouped by day, with filters.
- **Settings:** readiness checklist, English or Tamil (Android 13+), backup and restore, and updates. A backup file is not encrypted; restored reminders come back stopped and need consent again.
- **Editor:** name, number and consent, message, time, repeat days, end date, SIM and test mode. SMS only; the WhatsApp option is shown as unavailable.
- **Safety and extras:** optional app lock (phone screen lock), monthly SMS limit, subscription spend totals, tap an Activity row for details, and **Email this message**, which opens your mail app for you to send.
- **Control:** rotate several messages, stop after a set number of sends, and mark quiet days. A send more than an hour late is not sent automatically; the app asks first.
- **Sender:** owner name (optionally added to messages), which SIM sends, and a mail account. A reminder with an email address is emailed at the same time as its SMS, at most once per address per day, using SMTP over TLS. Use an app password; it is encrypted with an Android Keystore key and left out of backups.
- **Outside the app:** home screen countdown widget, Quick Settings pause tile, and notifications for sent and failed reminders.

Up to 10 reminders, each with its own consent. A number receives at most one scheduled SMS per day, even if several reminders use it. Changing a number clears its consent. Write `{days}` to count down to the end date.

Future plans are in [docs/ROADMAP.md](../../docs/ROADMAP.md).

## Releases and in-app update

**Setup → Check for updates** reads the latest release of the public repository `Tharunraj-R/autoremind-releases`, which holds APKs only. Android asks for confirmation before installing and accepts only an APK signed with the same key as the installed app. Internet is used only for this check and download.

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

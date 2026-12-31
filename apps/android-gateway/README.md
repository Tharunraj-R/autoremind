# AutoRemind Android release signing

The Android app keeps application ID `com.autoremind.gateway`, uses version name `2.0.0` and version code `20000`. Increase the version code for every future update; keep it greater than every version already distributed. The release build reads signing configuration only from process environment variables.

## Using the app

- **Home:** countdown to the next send, message preview, readiness checklist (tap an item to fix it), Start, Stop and Skip next send.
- **Setup:** recipient and consent, message and templates, time, repeat days, end date, SIM and test SMS. Fields are locked while automation is running.
- **History:** handoff and failure totals and recent attempts.

Write `{days}` in the message to insert the days left until the end date. Automation stops by itself after the last send day. Changing the recipient number clears the consent box.

Future plans are in [docs/ROADMAP.md](../../docs/ROADMAP.md).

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

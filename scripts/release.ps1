# Builds the signed APK, optionally publishes it and installs it on a connected phone.
# Passwords and the token are read at the prompt and never written to disk.
param([switch]$Install)
$ErrorActionPreference = 'Stop'
$root = Split-Path $PSScriptRoot -Parent
$app = Join-Path $root 'apps\android-gateway'
$sdk = if ($env:ANDROID_HOME) { $env:ANDROID_HOME } else { 'D:\Android\Sdk' }
$jdk = 'D:\Android\Studio\jbr'
$env:ANDROID_HOME = $sdk
$env:JAVA_HOME = $jdk
if (-not $env:GRADLE_USER_HOME) { $env:GRADLE_USER_HOME = 'D:\Android\Gradle' }

if ((Get-Content "$app\app\build.gradle" -Raw) -notmatch "versionName '([\d.]+)'") { throw 'versionName not found.' }
$version = $Matches[1]

function Read-Secret($prompt) {
    $secure = Read-Host $prompt -AsSecureString
    [Net.NetworkCredential]::new('', $secure).Password
}

try {
    $env:AUTOREMIND_RELEASE_STORE_FILE = "$app\autoremind-release.jks"
    $env:AUTOREMIND_RELEASE_STORE_PASSWORD = Read-Secret 'Keystore password'
    $key = Read-Secret 'Key password (Enter if same)'
    $env:AUTOREMIND_RELEASE_KEY_PASSWORD = if ($key) { $key } else { $env:AUTOREMIND_RELEASE_STORE_PASSWORD }
    $env:AUTOREMIND_RELEASE_KEY_ALIAS = 'autoremind-release'
    Push-Location $app
    try {
        .\gradlew.bat "-Dorg.gradle.java.home=$jdk" :app:testDebugUnitTest :app:assembleRelease --console=plain
        if ($LASTEXITCODE -ne 0) { throw 'Build failed.' }
    } finally { Pop-Location }
} finally {
    Remove-Item Env:AUTOREMIND_RELEASE_* -ErrorAction SilentlyContinue
}

New-Item -ItemType Directory -Force "$root\release" | Out-Null
$apk = "$root\release\AutoRemind-v$version.apk"
Copy-Item "$app\app\build\outputs\apk\release\app-release.apk" $apk -Force
$signer = Get-ChildItem "$sdk\build-tools\*\apksigner.bat" | Sort-Object FullName | Select-Object -Last 1
& $signer.FullName verify $apk
if ($LASTEXITCODE -ne 0) { throw 'Signature verification failed.' }
Write-Host "Signed APK: $apk"

$token = Read-Secret 'GitHub token to publish (Enter to skip)'
if ($token) {
    [Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12
    $headers = @{ Authorization = "Bearer $token"; Accept = 'application/vnd.github+json'; 'User-Agent' = 'AutoRemind' }
    $body = @{ tag_name = "android-v$version"; name = "AutoRemind $version"; draft = $true } | ConvertTo-Json
    $repo = 'https://api.github.com/repos/Tharunraj-R/autoremind-releases'
    # Draft first so the app never sees a release without its APK.
    $release = Invoke-RestMethod "$repo/releases" -Method Post -Headers $headers -Body $body -ContentType 'application/json'
    $upload = ($release.upload_url -replace '\{.*$', '') + "?name=AutoRemind-v$version.apk"
    Invoke-RestMethod $upload -Method Post -Headers $headers -InFile $apk -ContentType 'application/vnd.android.package-archive' | Out-Null
    Invoke-RestMethod "$repo/releases/$($release.id)" -Method Patch -Headers $headers -Body '{"draft":false}' -ContentType 'application/json' | Out-Null
    Write-Host "Published android-v$version"
}

if ($Install) {
    & "$sdk\platform-tools\adb.exe" install -r $apk
    if ($LASTEXITCODE -ne 0) { throw 'Install failed. See the adb message above.' }
}

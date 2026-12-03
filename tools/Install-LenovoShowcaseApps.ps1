#Requires -Version 7.0
[CmdletBinding()]
param(
    [string]$Serial = 'emulator-5554',
    [switch]$ResetOktiPins
)

Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'

$sdk = Join-Path $env:LOCALAPPDATA 'Android\Sdk'
$adb = Join-Path $sdk 'platform-tools\adb.exe'
$bt = Get-ChildItem (Join-Path $sdk 'build-tools') -Directory | Sort-Object Name -Descending | Select-Object -First 1
$plat = Get-ChildItem (Join-Path $sdk 'platforms') -Directory | Sort-Object Name -Descending | Select-Object -First 1
if (-not $bt -or -not $plat) { throw "Android SDK build-tools/platforms not found under $sdk" }

$aapt2 = Join-Path $bt.FullName 'aapt2.exe'
$d8 = Join-Path $bt.FullName 'd8.bat'
$zipalign = Join-Path $bt.FullName 'zipalign.exe'
$apksigner = Join-Path $bt.FullName 'apksigner.bat'
$androidJar = Join-Path $plat.FullName 'android.jar'
$keystore = Join-Path $env:USERPROFILE '.android\debug.keystore'

# Locate JDK 17+ javac & keytool
$javac = $null
foreach ($cand in @(
    "$env:JAVA_HOME\bin\javac.exe",
    "C:\Program Files\Eclipse Adoptium\jdk-17*\bin\javac.exe",
    "C:\Program Files\Java\jdk-*\bin\javac.exe",
    "C:\Program Files\Android\Android Studio\jbr\bin\javac.exe"
)) {
    $found = Get-Item $cand -ErrorAction SilentlyContinue | Select-Object -First 1
    if ($found) { $javac = $found.FullName; break }
}
if (-not $javac) {
    $cmd = Get-Command javac.exe -ErrorAction SilentlyContinue
    if ($cmd) { $javac = $cmd.Source }
}
if (-not $javac) { throw "javac.exe not found; set JAVA_HOME." }
$keytool = Join-Path (Split-Path $javac -Parent) 'keytool.exe'

if (-not (Test-Path $keystore)) {
    New-Item -ItemType Directory -Force -Path (Split-Path $keystore -Parent) | Out-Null
    & $keytool -genkeypair -v -keystore $keystore -storepass android -alias androiddebugkey -keypass android -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Android Debug,O=Android,C=US" | Out-Null
}

$workDir = Join-Path $env:TEMP 'OktiLenovoShowcaseStubs'
if (Test-Path $workDir) { Remove-Item -Recurse -Force $workDir }
New-Item -ItemType Directory -Force -Path (Join-Path $workDir 'src\ua\oktirus\demo') | Out-Null
New-Item -ItemType Directory -Force -Path (Join-Path $workDir 'classes') | Out-Null
New-Item -ItemType Directory -Force -Path (Join-Path $workDir 'dex') | Out-Null

# Compile ONE shared ultra-lightweight Activity class used by all 14 Lenovo TV showcase stubs
$stubJava = @'
package ua.oktirus.demo;

import android.app.Activity;
import android.os.Bundle;
import android.widget.Toast;

public final class StubActivity extends Activity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        CharSequence label = getApplicationInfo().loadLabel(getPackageManager());
        Toast.makeText(this, label + " — демо-іконка Lenovo TV", Toast.LENGTH_SHORT).show();
        finish();
    }
}
'@
$javaFile = Join-Path $workDir 'src\ua\oktirus\demo\StubActivity.java'
[System.IO.File]::WriteAllText($javaFile, $stubJava, [System.Text.UTF8Encoding]::new($false))

& $javac --release 11 -classpath $androidJar -d (Join-Path $workDir 'classes') $javaFile
if ($LASTEXITCODE -ne 0) { throw "javac failed ($LASTEXITCODE)" }

& $d8 --min-api 24 --lib $androidJar --output (Join-Path $workDir 'dex') (Join-Path $workDir 'classes\ua\oktirus\demo\StubActivity.class')
if ($LASTEXITCODE -ne 0) { throw "d8 failed ($LASTEXITCODE)" }
$dexFile = Join-Path $workDir 'dex\classes.dex'

# Exact Lenovo TV app catalog (6 primary dock apps + 8 archive apps, matching CatalogData.KNOWN_APPS)
$apps = @(
    @{ Pkg = 'ua.oktirus.demo.uakino';      Label = 'UAKino' },
    @{ Pkg = 'ua.oktirus.demo.lampa';       Label = 'Lampa' },
    @{ Pkg = 'ua.oktirus.demo.kodi';        Label = 'Kodi' },
    @{ Pkg = 'ua.oktirus.demo.smarttube';   Label = 'SmartTube' },
    @{ Pkg = 'ua.oktirus.demo.youtube';     Label = 'YouTube' },
    @{ Pkg = 'ua.oktirus.demo.megogo';      Label = 'MEGOGO' },
    @{ Pkg = 'ua.oktirus.demo.sweettv';     Label = 'SWEET.TV' },
    @{ Pkg = 'ua.oktirus.demo.kyivstar';    Label = 'Київстар ТБ' },
    @{ Pkg = 'ua.oktirus.demo.netflix';     Label = 'Netflix' },
    @{ Pkg = 'ua.oktirus.demo.spotify';     Label = 'Spotify' },
    @{ Pkg = 'ua.oktirus.demo.crunchyroll'; Label = 'Crunchyroll' },
    @{ Pkg = 'ua.oktirus.demo.vlc';         Label = 'VLC' },
    @{ Pkg = 'ua.oktirus.demo.plex';        Label = 'Plex' },
    @{ Pkg = 'ua.oktirus.demo.xplore';      Label = 'X-plore' }
)

& $adb start-server | Out-Null
& $adb -s $Serial wait-for-device

Add-Type -AssemblyName System.IO.Compression.FileSystem

$installed = 0
foreach ($app in $apps) {
    $pkg = $app.Pkg
    $label = $app.Label
    $appDir = Join-Path $workDir $pkg
    New-Item -ItemType Directory -Force -Path $appDir | Out-Null

    $manifestXml = @"
<?xml version="1.0" encoding="utf-8"?>
<manifest xmlns:android="http://schemas.android.com/apk/res/android"
    package="$pkg"
    android:versionCode="1"
    android:versionName="1.0">
    <uses-sdk android:minSdkVersion="24" android:targetSdkVersion="35" />
    <uses-feature android:name="android.software.leanback" android:required="false" />
    <uses-feature android:name="android.hardware.touchscreen" android:required="false" />
    <application android:label="$label">
        <activity
            android:name="ua.oktirus.demo.StubActivity"
            android:label="$label"
            android:exported="true"
            android:theme="@android:style/Theme.Translucent.NoTitleBar">
            <intent-filter>
                <action android:name="android.intent.action.MAIN" />
                <category android:name="android.intent.category.LAUNCHER" />
                <category android:name="android.intent.category.LEANBACK_LAUNCHER" />
            </intent-filter>
        </activity>
    </application>
</manifest>
"@
    $manifestPath = Join-Path $appDir 'AndroidManifest.xml'
    [System.IO.File]::WriteAllText($manifestPath, $manifestXml, [System.Text.UTF8Encoding]::new($false))

    $rawApk = Join-Path $appDir 'raw.apk'
    $alignedApk = Join-Path $appDir 'aligned.apk'
    $signedApk = Join-Path $appDir "$pkg.apk"

    & $aapt2 link -o $rawApk -I $androidJar --manifest $manifestPath --min-sdk-version 24 --target-sdk-version 35
    if ($LASTEXITCODE -ne 0) { throw "aapt2 link failed for $pkg" }

    # Add compiled classes.dex into APK archive
    $zip = [System.IO.Compression.ZipFile]::Open($rawApk, [System.IO.Compression.ZipArchiveMode]::Update)
    try {
        [System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile($zip, $dexFile, 'classes.dex', [System.IO.Compression.CompressionLevel]::Optimal) | Out-Null
    } finally {
        $zip.Dispose()
    }

    & $zipalign -f -p 4 $rawApk $alignedApk | Out-Null
    if ($LASTEXITCODE -ne 0) { throw "zipalign failed for $pkg" }

    & $apksigner sign --ks $keystore --ks-pass pass:android --key-pass pass:android --out $signedApk $alignedApk | Out-Null
    if ($LASTEXITCODE -ne 0) { throw "apksigner failed for $pkg" }

    $res = (& $adb -s $Serial install -r $signedApk 2>&1) -join ' '
    if ($LASTEXITCODE -ne 0) { throw "adb install failed for ${pkg}: $res" }
    $installed++
    Write-Host ("  [{0,2}/{1}] Встановлено: {2,-14} ({3})" -f $installed, $apps.Count, $label, $pkg) -ForegroundColor Green
}

if ($ResetOktiPins) {
    # Remove ONLY the saved 'pins' key in Okti TV prefs so AppManager auto-pins the 6 Lenovo apps
    # without deleting installed themes or user settings!
    & $adb -s $Serial shell am force-stop ua.oktirus.tv.okti | Out-Null
    $prefCheck = (& $adb -s $Serial shell "run-as ua.oktirus.tv.okti ls shared_prefs" 2>$null) -join "`n"
    foreach ($pf in ($prefCheck -split "`r?`n")) {
        $pf = $pf.Trim()
        if ($pf -like '*.xml') {
            $xml = (& $adb -s $Serial shell "run-as ua.oktirus.tv.okti cat shared_prefs/$pf" 2>$null) -join "`n"
            if ($xml -match 'name="pins"') {
                $clean = [regex]::Replace($xml, '<string name="pins">.*?</string>\s*', '', 'Singleline')
                $tmpXml = Join-Path $workDir $pf
                [System.IO.File]::WriteAllText($tmpXml, $clean, [System.Text.UTF8Encoding]::new($false))
                & $adb -s $Serial push $tmpXml "/data/local/tmp/$pf" | Out-Null
                & $adb -s $Serial shell "run-as ua.oktirus.tv.okti cp /data/local/tmp/$pf shared_prefs/$pf && rm -f /data/local/tmp/$pf" | Out-Null
                Write-Host "Скинуто збережені pins у shared_prefs/$pf — Okti TV автоматично закріпить 6 застосунків Lenovo!" -ForegroundColor Cyan
            }
        }
    }
}

Write-Host "Готово! Встановлено $installed демо-іконок Lenovo TV на $Serial." -ForegroundColor Cyan

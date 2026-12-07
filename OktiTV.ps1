#Requires -Version 7.0
<#
.SYNOPSIS
    Єдина панель керування Okti TV Launcher: збірка APK, перепакування тем та запуск Android TV емулятора.
.DESCRIPTION
    Об'єднує збірку Core APK (ASCII staging + unit tests + lint + assembleDebug),
    перепакування .zip-паків тем та керування Android TV
    емулятором (запуск із -gpu host, очищення lock/crash-дампів, user_rotation=0,
    встановлення APK, розгортання тем, зупинка емулятора, підключення до Orca).

    Без параметра -Action відкриває інтерактивне меню з вибором дії.
    Із параметром -Action виконує вибрану дію напряму без запитів.
.PARAMETER Action
    Дія для прямого запуску з CLI:
      Menu         - інтерактивне меню (за замовчуванням)
      Build        - зібрати APK (тести + lint + debug APK)
      Emulator     - запустити/перевикористати емулятор і відкрити Okti TV
      BuildAndRun  - зібрати APK, встановити в емулятор і запустити Okti TV
      FullDeploy   - перезапустити емулятор, зібрати APK, встановити APK і теми та запустити
      PushThemes   - залити й розпакувати .zip-паки тем у запущений емулятор
      PackThemes   - перепакувати .zip-паки тем через tools/pack_theme.py
      StopEmulator - коректно зупинити запущений емулятор
.PARAMETER AvdName
    Назва AVD у %USERPROFILE%\.android\avd. За замовчуванням: OktiTV_AndroidTV.
.PARAMETER GpuMode
    Режим GPU емулятора: host (рекомендовано для NVIDIA/дискретного GPU), auto,
    swiftshader_indirect або angle_indirect. За замовчуванням: host.
.PARAMETER AndroidSdk
    Шлях до Android SDK. За замовчуванням: %LOCALAPPDATA%\Android\Sdk.
.PARAMETER InstallApk
    При -Action Emulator додатково встановлює найсвіжіший APK.
.PARAMETER PushThemes
    При -Action Emulator додатково розгортає всі локальні .zip-паки тем.
.PARAMETER KillExisting
    При запуску емулятора попередньо зупиняє вже відкритий екземпляр.
.PARAMETER AttachOrca
    Після запуску емулятора підключає його до Orca (`orca emulator attach`).
.PARAMETER NoLaunchApp
    Не відкривати Okti TV після старту емулятора.
.PARAMETER BootTimeoutSeconds
    Максимальний час очікування завантаження Android TV у секундах (30..600, за замовчуванням: 120).
.EXAMPLE
    .\OktiTV.ps1
    Відкриває інтерактивне меню вибору.
.EXAMPLE
    .\OktiTV.ps1 -Action Build
    Виконує повну збірку APK, unit-тести та lintDebug.
.EXAMPLE
    .\OktiTV.ps1 -Action BuildAndRun
    Збирає свіжий APK, піднімає або перевикористовує емулятор, встановлює APK і відкриває Okti TV.
.EXAMPLE
    .\OktiTV.ps1 -Action FullDeploy -GpuMode host
    Чистий перезапуск емулятора + збірка APK + встановлення APK і всіх локальних тем.
#>
[CmdletBinding()]
param(
    [Parameter(Position = 0)]
    [ValidateSet('Menu', 'Build', 'Emulator', 'BuildAndRun', 'FullDeploy', 'PushThemes', 'PackThemes', 'StopEmulator')]
    [string]$Action = 'Menu',

    [Parameter()]
    [ValidateNotNullOrEmpty()]
    [string]$AvdName = 'OktiTV_AndroidTV',

    [Parameter()]
    [ValidateSet('host', 'auto', 'swiftshader_indirect', 'angle_indirect')]
    [string]$GpuMode = 'host',

    [Parameter()]
    [ValidateNotNullOrEmpty()]
    [string]$AndroidSdk = (Join-Path $env:LOCALAPPDATA 'Android\Sdk'),

    [Parameter()]
    [switch]$InstallApk,

    [Parameter()]
    [switch]$PushThemes,

    [Parameter()]
    [string]$VerifyThemePacksDir,

    [Parameter()]
    [switch]$KillExisting,

    [Parameter()]
    [switch]$AttachOrca,

    [Parameter()]
    [switch]$NoLaunchApp,

    [Parameter()]
    [ValidateRange(30, 600)]
    [int]$BootTimeoutSeconds = 120
)

Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'

$PackageName = 'ua.oktirus.tv.okti'
$MainActivity = 'ua.oktirus.tv.okti/.MainActivity'
$ProjectRoot = $PSScriptRoot
$AdbExe = Join-Path $AndroidSdk 'platform-tools\adb.exe'
$EmulatorExe = Join-Path $AndroidSdk 'emulator\emulator.exe'
$AvdDir = Join-Path $env:USERPROFILE ".android\avd\$AvdName.avd"

function Invoke-Adb {
    [CmdletBinding()]
    param(
        [Parameter(Mandatory)]
        [string[]]$Arguments,

        [Parameter()]
        [switch]$AllowFailure
    )

    if (-not (Test-Path -LiteralPath $AdbExe)) {
        throw "Не знайдено adb.exe: $AdbExe"
    }

    $previousEap = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    try {
        $output = & $AdbExe @Arguments 2>&1
        $exitCode = $LASTEXITCODE
    } finally {
        $ErrorActionPreference = $previousEap
    }

    if (-not $AllowFailure -and $exitCode -ne 0) {
        $rendered = ($output | Out-String).Trim()
        throw "Команда adb завершилася з кодом ${exitCode}: adb $($Arguments -join ' ')`n$rendered"
    }

    return [PSCustomObject]@{
        ExitCode = $exitCode
        Lines    = @($output | ForEach-Object { $_.ToString() })
        Text     = (($output | ForEach-Object { $_.ToString() }) -join "`n").Trim()
    }
}

function Get-OnlineEmulatorSerial {
    [CmdletBinding()]
    param()

    if (-not (Test-Path -LiteralPath $AdbExe)) {
        return $null
    }

    $result = Invoke-Adb -Arguments @('devices') -AllowFailure
    if ($result.ExitCode -ne 0) {
        return $null
    }

    foreach ($line in $result.Lines) {
        if ($line -match '^(emulator-\d+)\s+device\b') {
            return $Matches[1]
        }
    }
    return $null
}

function Get-AllEmulatorSerials {
    [CmdletBinding()]
    param()

    if (-not (Test-Path -LiteralPath $AdbExe)) {
        return @()
    }

    $result = Invoke-Adb -Arguments @('devices') -AllowFailure
    if ($result.ExitCode -ne 0) {
        return @()
    }

    $serials = [System.Collections.Generic.List[string]]::new()
    foreach ($line in $result.Lines) {
        if ($line -match '^(emulator-\d+)\s+\S+') {
            $serials.Add($Matches[1])
        }
    }
    return $serials.ToArray()
}

function Stop-OktiEmulator {
    [CmdletBinding()]
    param()

    $serials = @(Get-AllEmulatorSerials)
    if ($serials.Count -gt 0) {
        foreach ($serial in $serials) {
            Write-Host "Зупиняю запущений емулятор $serial..." -ForegroundColor Yellow
            $null = Invoke-Adb -Arguments @('-s', $serial, 'emu', 'kill') -AllowFailure
        }

        $deadline = (Get-Date).AddSeconds(12)
        while ((Get-Date) -lt $deadline) {
            if (@(Get-AllEmulatorSerials).Count -eq 0) {
                break
            }
            Start-Sleep -Milliseconds 500
        }
    }

    $qemuProcesses = @(Get-Process -Name 'qemu-system-*' -ErrorAction SilentlyContinue)
    if ($qemuProcesses.Count -gt 0) {
        Write-Host "Завершую залишкові процеси qemu-system ($($qemuProcesses.Count))..." -ForegroundColor Yellow
        $qemuProcesses | Stop-Process -Force -ErrorAction SilentlyContinue
        Start-Sleep -Seconds 1
    }

    if ($serials.Count -eq 0 -and $qemuProcesses.Count -eq 0) {
        Write-Host 'Запущених емуляторів не знайдено.' -ForegroundColor DarkGray
    } else {
        Write-Host 'Емулятор зупинено.' -ForegroundColor Green
    }
}

function Clear-EmulatorStaleState {
    [CmdletBinding()]
    param()

    $pathsToClean = @(
        (Join-Path $AvdDir 'hardware-qemu.ini.lock'),
        (Join-Path $AvdDir 'multiinstance.lock'),
        (Join-Path $AvdDir 'snapshots'),
        (Join-Path $env:TEMP 'AndroidEmulator')
    )

    foreach ($target in $pathsToClean) {
        if (Test-Path -LiteralPath $target) {
            Remove-Item -LiteralPath $target -Recurse -Force -ErrorAction SilentlyContinue
        }
    }
}

function Find-LatestApk {
    [CmdletBinding()]
    param(
        [Parameter()]
        [switch]$Optional
    )

    $releasesDir = Join-Path $ProjectRoot 'releases'
    if (-not (Test-Path -LiteralPath $releasesDir)) {
        if ($Optional) { return $null }
        throw "Теку релізів не знайдено: $releasesDir. Спочатку запустіть збірку (пункт 1 або -Action Build)."
    }

    $apk = Get-ChildItem -LiteralPath $releasesDir -Filter 'OktiTV-*-debug.apk' -File |
        Sort-Object -Property LastWriteTime -Descending |
        Select-Object -First 1

    if (-not $apk) {
        if ($Optional) { return $null }
        throw "Не знайдено OktiTV-*-debug.apk у $releasesDir. Спочатку запустіть збірку (пункт 1 або -Action Build)."
    }

    return $apk
}

function Invoke-OktiBuild {
    [CmdletBinding()]
    param([switch]$PrepareThemes)

    $platformJar = Join-Path $AndroidSdk 'platforms\android-34\android.jar'
    if (-not (Test-Path -LiteralPath $platformJar)) {
        throw "Потрібна Android SDK platform 34: $platformJar"
    }
    if (-not (Get-Command -Name 'java' -ErrorAction SilentlyContinue)) {
        throw 'Потрібен JDK 17 у PATH.'
    }

    $aapt = Join-Path $AndroidSdk 'build-tools\34.0.0\aapt.exe'
    if (-not (Test-Path -LiteralPath $aapt)) {
        throw "Потрібні Android build-tools 34.0.0: $aapt"
    }

    $env:ANDROID_HOME = $AndroidSdk
    $stageRoot = Join-Path $env:LOCALAPPDATA ('OktiTVLauncherBuild\' + (Get-Date -Format 'yyyyMMdd-HHmmss') + '-' + [guid]::NewGuid().ToString('N').Substring(0, 8))
    $buildRoot = Join-Path $stageRoot 'project'

    New-Item -ItemType Directory -Path $buildRoot -Force | Out-Null
    Write-Host "Готую ASCII staging-збірку: $buildRoot" -ForegroundColor DarkGray

    Get-ChildItem -LiteralPath $ProjectRoot -Force |
        Where-Object Name -NotIn @('.git', '.gradle', 'build', 'releases', 'verification', 'local.properties') |
        ForEach-Object {
            Copy-Item -LiteralPath $_.FullName -Destination $buildRoot -Recurse -Force
        }

    $verifDir = Join-Path $ProjectRoot 'verification'
    $releasesDir = Join-Path $ProjectRoot 'releases'
    New-Item -ItemType Directory -Path $verifDir, $releasesDir -Force | Out-Null

    $packedThemesDir = $VerifyThemePacksDir
    if ($PrepareThemes) {
        $packedThemesDir = Join-Path $stageRoot 'theme-packs'
        Invoke-PackThemes -DeployDir $packedThemesDir
    } elseif ($packedThemesDir) {
        $packedThemesDir = $ExecutionContext.SessionState.Path.GetUnresolvedProviderPathFromPSPath($packedThemesDir)
    }
    $gradleArgs = @('--no-daemon')
    if ($packedThemesDir) {
        $gradleArgs += "-Dokti.packedThemesDir=$packedThemesDir"
    } else {
        Write-Host 'Збираю Core APK. Для перевірки ZIP-паків передайте -VerifyThemePacksDir.' -ForegroundColor DarkGray
    }
    $gradleArgs += @('testDebugUnitTest', 'lintDebug', 'assembleDebug')

    Push-Location -LiteralPath $buildRoot
    try {
        Write-Host 'Запускаю Gradle: testDebugUnitTest, lintDebug, assembleDebug...' -ForegroundColor Cyan
        $buildLog = Join-Path $verifDir 'native-build.log'

        $oldEap = $ErrorActionPreference
        $ErrorActionPreference = 'Continue'
        try {
            & ./gradlew.bat @gradleArgs *> $buildLog
            $gradleExit = $LASTEXITCODE
        } finally {
            $ErrorActionPreference = $oldEap
        }

        if ($gradleExit -ne 0) {
            throw "Збірка Okti TV завершилася з кодом $gradleExit. Лог: $buildLog"
        }

        $apk = Join-Path $buildRoot 'app\build\outputs\apk\debug\app-debug.apk'
        if (-not (Test-Path -LiteralPath $apk)) {
            throw 'Збірка не створила app-debug.apk.'
        }

        $badging = (& $aapt dump badging $apk) -join "`n"
        if ($LASTEXITCODE -ne 0 -or $badging -notmatch "package: name='([^']+)' versionCode='(\d+)' versionName='([^']+)'") {
            throw 'Не вдалося перевірити метадані версії APK через aapt.'
        }

        $apkPackage = $Matches[1]
        $versionCode = [int]$Matches[2]
        $versionName = $Matches[3]
        if ($apkPackage -ne $PackageName) {
            throw "Неочікуваний applicationId в APK: $apkPackage"
        }

        $fileVersion = $versionName -replace '[^A-Za-z0-9._-]', '-'
        $outputApk = Join-Path $releasesDir "OktiTV-$fileVersion-debug.apk"
        Copy-Item -LiteralPath $apk -Destination $outputApk -Force

        $lintHtml = Join-Path $buildRoot 'app\build\reports\lint-results-debug.html'
        if (Test-Path -LiteralPath $lintHtml) {
            Copy-Item -LiteralPath $lintHtml -Destination (Join-Path $verifDir 'native-lint.html') -Force
        }
        $lintXml = Join-Path $buildRoot 'app\build\reports\lint-results-debug.xml'
        if (Test-Path -LiteralPath $lintXml) {
            Copy-Item -LiteralPath $lintXml -Destination (Join-Path $verifDir 'native-lint.xml') -Force
        }
        $testResults = Join-Path $buildRoot 'app\build\test-results\testDebugUnitTest'
        if (Test-Path -LiteralPath $testResults) {
            Get-ChildItem -LiteralPath $testResults -Filter '*.xml' | Copy-Item -Destination $verifDir -Force
        }
        $uiResults = Join-Path $buildRoot 'app\build\reports\native-ui'
        if (Test-Path -LiteralPath $uiResults) {
            Copy-Item -LiteralPath $uiResults -Destination $verifDir -Recurse -Force
        }

        $fileHash = (Get-FileHash -LiteralPath $outputApk -Algorithm SHA256).Hash
        $fileBytes = (Get-Item -LiteralPath $outputApk).Length

        $manifest = [ordered]@{
            file          = [System.IO.Path]::GetFileName($outputApk)
            bytes         = $fileBytes
            sha256        = $fileHash
            package       = $apkPackage
            versionCode   = $versionCode
            versionName   = $versionName
            signing       = 'local Android debug key; Okti TV Core build'
            debuggable    = $true
            build_staging = $buildRoot
            built_at      = (Get-Date -Format 'o')
        }

        $manifest | ConvertTo-Json -Depth 4 | Set-Content -LiteralPath (Join-Path $releasesDir 'build-manifest.json') -Encoding utf8

        Write-Host "SUCCESS: $outputApk" -ForegroundColor Green
        Write-Host "SHA256:  $fileHash" -ForegroundColor DarkGray
        Write-Host "Size:    $fileBytes bytes ($([math]::Round($fileBytes / 1MB, 2)) MB)" -ForegroundColor DarkGray
    } finally {
        Pop-Location
    }
    if ($PrepareThemes) { return $packedThemesDir }
}

function Invoke-PackThemes {
    [CmdletBinding()]
    param([string]$DeployDir)

    $packScript = Join-Path $ProjectRoot 'tools\pack_theme.py'
    if (-not (Test-Path -LiteralPath $packScript)) {
        throw "Не знайдено скрипт пакування тем: $packScript"
    }

    $pythonCmd = Get-Command -Name 'python' -ErrorAction SilentlyContinue
    if (-not $pythonCmd) {
        throw 'Потрібен Python 3 у PATH для запуску tools/pack_theme.py.'
    }

    Write-Host 'Перепаковую .zip-паки тем...' -ForegroundColor Cyan
    $packArgs = @($packScript)
    if ($DeployDir) { $packArgs += @('--prepare-deploy', $DeployDir) }
    & $pythonCmd.Source @packArgs | Out-Host
    if ($LASTEXITCODE -ne 0) {
        throw "pack_theme.py завершився з кодом $LASTEXITCODE."
    }
    Write-Host 'Усі паки тем перепаковано.' -ForegroundColor Green
}

function Install-OktiApk {
    [CmdletBinding()]
    param(
        [Parameter(Mandatory)]
        [string]$Serial,

        [Parameter(Mandatory)]
        [string]$ApkPath
    )

    Write-Host "Встановлюю APK: $([System.IO.Path]::GetFileName($ApkPath))..." -ForegroundColor Cyan
    $res = Invoke-Adb -Arguments @('-s', $Serial, 'install', '-r', $ApkPath)
    if ($res.Text -notmatch 'Success') {
        throw "Встановлення APK не повернуло Success:`n$($res.Text)"
    }
    Write-Host 'APK успішно встановлено.' -ForegroundColor Green
}

function Publish-ThemePacks {
    [CmdletBinding()]
    param(
        [Parameter(Mandatory)]
        [string]$Serial,

        [string]$ThemesDirectory
    )

    $themesDir = if ($ThemesDirectory) { $ThemesDirectory } else { Join-Path $ProjectRoot 'releases\themes' }
    if (-not (Test-Path -LiteralPath $themesDir)) {
        throw "Теку паків тем не знайдено: $themesDir"
    }

    $zips = @(Get-ChildItem -LiteralPath $themesDir -Filter 'theme-*.zip' -File | Sort-Object -Property Name)
    if ($zips.Count -eq 0) {
        throw "У $themesDir не знайдено жодного файлу theme-*.zip"
    }

    $tarCmd = Get-Command -Name 'tar.exe' -ErrorAction SilentlyContinue
    if (-not $tarCmd) {
        throw 'Потрібна системна утиліта tar.exe (Windows 11) для передачі паків тем в емулятор.'
    }

    Add-Type -AssemblyName 'System.IO.Compression.FileSystem'

    $tempRoot = Join-Path $env:TEMP ('okti-theme-push-' + [guid]::NewGuid().ToString('N').Substring(0, 8))
    New-Item -ItemType Directory -Path $tempRoot -Force | Out-Null

    try {
        foreach ($zip in $zips) {
            $extractDir = Join-Path $tempRoot $zip.BaseName
            New-Item -ItemType Directory -Path $extractDir -Force | Out-Null
            [System.IO.Compression.ZipFile]::ExtractToDirectory($zip.FullName, $extractDir, $true)

            $manifestPath = Join-Path $extractDir 'theme.json'
            if (-not (Test-Path -LiteralPath $manifestPath)) {
                throw "У $($zip.Name) відсутній theme.json"
            }

            $manifest = Get-Content -LiteralPath $manifestPath -Raw -Encoding utf8 | ConvertFrom-Json
            $themeId = if ($manifest.PSObject.Properties.Name -contains 'meta' -and $null -ne $manifest.meta -and $manifest.meta.PSObject.Properties.Name -contains 'id') {
                [string]$manifest.meta.id
            } elseif ($manifest.PSObject.Properties.Name -contains 'id') {
                [string]$manifest.id
            } else {
                ''
            }
            if ([string]::IsNullOrWhiteSpace($themeId) -or $themeId -notmatch '^[a-z0-9_-]+$') {
                throw "Некоректний theme id '$themeId' у $($zip.Name)"
            }

            $tarPath = Join-Path $tempRoot "$themeId.tar"
            $previousEap = $ErrorActionPreference
            $ErrorActionPreference = 'Continue'
            try {
                $tarOut = & $tarCmd.Source -cf $tarPath -C $extractDir . 2>&1
                $tarExit = $LASTEXITCODE
            } finally {
                $ErrorActionPreference = $previousEap
            }
            if ($tarExit -ne 0) {
                throw "Помилка tar для $($zip.Name) (код $tarExit): $(($tarOut | Out-String).Trim())"
            }

            $remoteTmpTar = "/data/local/tmp/okti-theme-$themeId.tar"
            $remoteDownloadZip = "/sdcard/Download/$($zip.Name)"

            Write-Host "Розгортаю тему '$themeId' ($($zip.Name))..." -ForegroundColor Cyan
            $null = Invoke-Adb -Arguments @('-s', $Serial, 'push', $zip.FullName, $remoteDownloadZip)
            $null = Invoke-Adb -Arguments @('-s', $Serial, 'push', $tarPath, $remoteTmpTar)

            $unpackCmd = "run-as $PackageName sh -c 'rm -rf files/themes/$themeId && mkdir -p files/themes/$themeId && tar -xf - -C files/themes/$themeId' < $remoteTmpTar && rm -f $remoteTmpTar"
            $null = Invoke-Adb -Arguments @('-s', $Serial, 'shell', $unpackCmd)
        }
        Write-Host "Усі паки тем ($($zips.Count)) розгорнуто." -ForegroundColor Green
    } finally {
        if (Test-Path -LiteralPath $tempRoot) {
            Remove-Item -LiteralPath $tempRoot -Recurse -Force -ErrorAction SilentlyContinue
        }
    }
}

function Start-OktiEmulator {
    [CmdletBinding()]
    param(
        [Parameter()]
        [switch]$DoInstallApk,

        [Parameter()]
        [switch]$DoPushThemes,

        [Parameter()]
        [string]$ThemesDirectory,

        [Parameter()]
        [switch]$DoKillExisting,

        [Parameter()]
        [switch]$DoAttachOrca,

        [Parameter()]
        [switch]$SkipLaunchApp
    )

    if (-not (Test-Path -LiteralPath $AdbExe)) {
        throw "Не знайдено adb.exe: $AdbExe"
    }
    if (-not (Test-Path -LiteralPath $EmulatorExe)) {
        throw "Не знайдено emulator.exe: $EmulatorExe"
    }
    if (-not (Test-Path -LiteralPath $AvdDir)) {
        throw "Не знайдено AVD '$AvdName' за шляхом: $AvdDir"
    }

    $apkFile = $null
    if ($DoInstallApk) {
        $apkFile = Find-LatestApk
    }

    $null = Invoke-Adb -Arguments @('start-server')

    if ($DoKillExisting) {
        Stop-OktiEmulator
    }

    $serial = Get-OnlineEmulatorSerial
    if ($serial) {
        Write-Host "Виявлено вже запущений емулятор: $serial (перевикористовую)." -ForegroundColor Cyan
    } else {
        Write-Host "Очищаю lock-файли та старі crash-дампи для '$AvdName'..." -ForegroundColor DarkGray
        Clear-EmulatorStaleState

        $emuArgs = @(
            '-avd', $AvdName,
            '-no-snapshot-load',
            '-no-boot-anim',
            '-gpu', $GpuMode
        )

        Write-Host "Запускаю Android TV емулятор '$AvdName' (-gpu $GpuMode)..." -ForegroundColor Cyan
        $emulatorProcess = Start-Process -FilePath $EmulatorExe -ArgumentList $emuArgs -PassThru

        $deadline = (Get-Date).AddSeconds($BootTimeoutSeconds)
        Write-Host "Очікую завантаження Android TV (таймаут ${BootTimeoutSeconds} с)..." -ForegroundColor Cyan

        while ((Get-Date) -lt $deadline) {
            if ($emulatorProcess.HasExited) {
                throw "Процес емулятора передчасно завершився з кодом $($emulatorProcess.ExitCode). Спробуйте -GpuMode auto."
            }

            if (-not $serial) {
                $serial = Get-OnlineEmulatorSerial
            }

            if ($serial) {
                $bootCheck = Invoke-Adb -Arguments @('-s', $serial, 'shell', 'getprop', 'sys.boot_completed') -AllowFailure
                if ($bootCheck.ExitCode -eq 0 -and $bootCheck.Text.Trim() -eq '1') {
                    break
                }
            }

            Start-Sleep -Seconds 2
        }

        if (-not $serial) {
            throw "Емулятор не з'явився в adb devices за ${BootTimeoutSeconds} с."
        }

        $finalBoot = Invoke-Adb -Arguments @('-s', $serial, 'shell', 'getprop', 'sys.boot_completed') -AllowFailure
        if ($finalBoot.ExitCode -ne 0 -or $finalBoot.Text.Trim() -ne '1') {
            throw "Android TV ($serial) не завершив завантаження за ${BootTimeoutSeconds} с."
        }

        Write-Host "Android TV ($serial) готовий." -ForegroundColor Green
    }

    $null = Invoke-Adb -Arguments @('-s', $serial, 'shell', 'settings', 'put', 'system', 'user_rotation', '0')

    if ($DoInstallApk) {
        Install-OktiApk -Serial $serial -ApkPath $apkFile.FullName
    }

    if ($DoPushThemes) {
        $pkgCheck = Invoke-Adb -Arguments @('-s', $serial, 'shell', 'pm', 'path', $PackageName) -AllowFailure
        if ($pkgCheck.ExitCode -ne 0 -or [string]::IsNullOrWhiteSpace($pkgCheck.Text)) {
            throw "Застосунок $PackageName ще не встановлений на $serial. Спочатку встановіть APK."
        }
        Publish-ThemePacks -Serial $serial -ThemesDirectory $ThemesDirectory
    }

    if (-not $SkipLaunchApp) {
        $pkgCheck = Invoke-Adb -Arguments @('-s', $serial, 'shell', 'pm', 'path', $PackageName) -AllowFailure
        if ($pkgCheck.ExitCode -ne 0 -or [string]::IsNullOrWhiteSpace($pkgCheck.Text)) {
            throw "Застосунок $PackageName не встановлений на $serial. Оберіть встановлення APK."
        }

        if ($DoInstallApk -or $DoPushThemes) {
            $null = Invoke-Adb -Arguments @('-s', $serial, 'shell', 'am', 'force-stop', $PackageName) -AllowFailure
        }

        Write-Host "Запускаю Okti TV ($MainActivity)..." -ForegroundColor Cyan
        $null = Invoke-Adb -Arguments @('-s', $serial, 'shell', 'am', 'start', '-n', $MainActivity)
    }

    if ($DoAttachOrca) {
        $orcaCmd = Get-Command -Name 'orca' -ErrorAction SilentlyContinue
        if (-not $orcaCmd) {
            Write-Warning 'Команду orca не знайдено у PATH — пропускаю підключення до Orca.'
        } else {
            Write-Host "Підключаю $serial до Orca..." -ForegroundColor Cyan
            & $orcaCmd.Source emulator attach $serial --focus
            if ($LASTEXITCODE -ne 0) {
                Write-Warning "orca emulator attach завершилася з кодом $LASTEXITCODE."
            }
        }
    }

    Write-Host ''
    Write-Host "Готово! Пристрій: $serial" -ForegroundColor Green
    Write-Host 'Керування у вікні Android Emulator: Стрілки (D-pad), Enter (OK), Esc (Назад), Ctrl+M або F2 (Меню).' -ForegroundColor Gray
}

function Invoke-SelectedAction {
    [CmdletBinding()]
    param(
        [Parameter(Mandatory)]
        [string]$SelectedAction
    )

    switch ($SelectedAction) {
        'Build' {
            Invoke-OktiBuild
        }
        'Emulator' {
            Start-OktiEmulator -DoInstallApk:$InstallApk -DoPushThemes:$PushThemes -DoKillExisting:$KillExisting -DoAttachOrca:$AttachOrca -SkipLaunchApp:$NoLaunchApp
        }
        'BuildAndRun' {
            $themesDirectory = Invoke-OktiBuild -PrepareThemes:$PushThemes
            Start-OktiEmulator -DoInstallApk -DoPushThemes:$PushThemes -ThemesDirectory $themesDirectory -DoKillExisting:$KillExisting -DoAttachOrca:$AttachOrca -SkipLaunchApp:$NoLaunchApp
        }
        'FullDeploy' {
            $themesDirectory = Invoke-OktiBuild -PrepareThemes
            Start-OktiEmulator -DoInstallApk -DoPushThemes -ThemesDirectory $themesDirectory -DoKillExisting -DoAttachOrca:$AttachOrca -SkipLaunchApp:$NoLaunchApp
        }
        'PushThemes' {
            $null = Invoke-Adb -Arguments @('start-server')
            Start-Sleep -Milliseconds 400
            $serial = Get-OnlineEmulatorSerial
            if (-not $serial) {
                throw 'Немає запущеного емулятора. Спочатку запустіть емулятор (пункт 2 або 4).'
            }
            Publish-ThemePacks -Serial $serial
            $null = Invoke-Adb -Arguments @('-s', $serial, 'shell', 'am', 'force-stop', $PackageName) -AllowFailure
            $null = Invoke-Adb -Arguments @('-s', $serial, 'shell', 'am', 'start', '-n', $MainActivity)
            Write-Host "Okti TV перезапущено на $serial із оновленими темами." -ForegroundColor Green
        }
        'PackThemes' {
            Invoke-PackThemes
        }
        'StopEmulator' {
            Stop-OktiEmulator
        }
        default {
            throw "Невідома дія: $SelectedAction"
        }
    }
}

function Show-InteractiveMenu {
    [CmdletBinding()]
    param()

    while ($true) {
        $latestApk = Find-LatestApk -Optional
        $apkStatus = if ($latestApk) {
            "$($latestApk.Name) ($([math]::Round($latestApk.Length / 1MB, 2)) МБ, $($latestApk.LastWriteTime.ToString('dd.MM HH:mm')))"
        } else {
            'не зібрано'
        }
        $emuSerial = Get-OnlineEmulatorSerial
        $emuStatus = if ($emuSerial) { "$emuSerial (online)" } else { 'не запущено' }

        Write-Host ''
        Write-Host '============================================================' -ForegroundColor DarkCyan
        Write-Host '  Okti TV Launcher — Панель керування' -ForegroundColor Cyan
        Write-Host '============================================================' -ForegroundColor DarkCyan
        Write-Host "  APK:      $apkStatus" -ForegroundColor Gray
        Write-Host "  Емулятор: $emuStatus  |  AVD: $AvdName  |  GPU: $GpuMode" -ForegroundColor Gray
        Write-Host '------------------------------------------------------------' -ForegroundColor DarkGray
        Write-Host '  1) Зібрати APK (тести + lint + debug APK)' -ForegroundColor White
        Write-Host '  2) Запустити емулятор і відкрити Okti TV' -ForegroundColor White
        Write-Host '  3) Зібрати APK -> встановити в емулятор -> запустити' -ForegroundColor White
        Write-Host '  4) Повний деплой (збірка + чистий старт + APK і теми)' -ForegroundColor White
        Write-Host '  5) Залити теми (.zip) у запущений емулятор' -ForegroundColor White
        Write-Host '  6) Перепакувати .zip-паки тем' -ForegroundColor White
        Write-Host '  7) Зупинити запущений емулятор' -ForegroundColor White
        Write-Host '  0) Вихід' -ForegroundColor DarkGray
        Write-Host '============================================================' -ForegroundColor DarkCyan

        $rawChoice = Read-Host 'Оберіть дію [0-7]'
        if ($null -eq $rawChoice) {
            return
        }
        $choice = $rawChoice.Trim()
        $mapped = switch ($choice) {
            '1' { 'Build' }
            '2' { 'Emulator' }
            '3' { 'BuildAndRun' }
            '4' { 'FullDeploy' }
            '5' { 'PushThemes' }
            '6' { 'PackThemes' }
            '7' { 'StopEmulator' }
            '0' { return }
            'q' { return }
            'Q' { return }
            default { $null }
        }

        if (-not $mapped) {
            Write-Host "Невірний вибір '$choice'. Введіть цифру від 0 до 7." -ForegroundColor Yellow
            continue
        }

        Write-Host ''
        try {
            Invoke-SelectedAction -SelectedAction $mapped
        } catch {
            Write-Host "Помилка: $($_.Exception.Message)" -ForegroundColor Red
        }
    }
}

if ($Action -eq 'Menu') {
    Show-InteractiveMenu
} else {
    Invoke-SelectedAction -SelectedAction $Action
}

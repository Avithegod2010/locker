# Installs a newer signed release APK from this project on the connected test phone.
# Safe by design:
#  - only the release APK path is considered (never debug or unsigned artifacts)
#  - the APK must be signed with Locker's permanent certificate
#  - it only installs when the APK versionCode is strictly higher than the installed one
#  - if no device or no newer APK exists, it exits without changing anything
#
# Usage: powershell -NoProfile -ExecutionPolicy Bypass -File scripts/auto-install-latest.ps1

$ErrorActionPreference = "Stop"
$root = Split-Path $PSScriptRoot -Parent
$logDir = Join-Path $root "build"
New-Item -ItemType Directory -Force -Path $logDir | Out-Null
$log = Join-Path $logDir "auto-install.log"

function Write-Log([string]$message) {
    $line = "$(Get-Date -Format 'yyyy-MM-dd HH:mm:ss')  $message"
    Add-Content -Path $log -Value $line
    Write-Output $line
}

try {
    $apk = Join-Path $root "app\build\outputs\apk\release\app-release.apk"
    if (-not (Test-Path $apk)) {
        Write-Log "No release APK at $apk; nothing to install."
        exit 0
    }

    $sdk = if ($env:ANDROID_HOME) { $env:ANDROID_HOME } else { 'C:\Dev\android-sdk' }
    $adb = Join-Path $sdk 'platform-tools\adb.exe'
    if (-not (Test-Path $adb)) {
        Write-Log "adb not found at $adb."
        exit 0
    }

    $devices = & $adb devices -l 2>&1 | Where-Object { $_ -match '\sdevice\s' }
    if (-not $devices) {
        Write-Log "No authorised device connected."
        exit 0
    }
    # Prefer the Samsung phone used for Locker testing; fall back to the first device.
    $deviceLine = $devices | Where-Object { $_ -match 'SM_S942B|m1sxins' } | Select-Object -First 1
    if (-not $deviceLine) { $deviceLine = $devices | Select-Object -First 1 }
    $serial = ($deviceLine -split '\s+')[0]
    Write-Log "Using device $serial"

    $aapt = Get-ChildItem (Join-Path $sdk 'build-tools') -Recurse -Filter 'aapt2.exe' -ErrorAction SilentlyContinue |
        Sort-Object FullName | Select-Object -Last 1 -ExpandProperty FullName
    if (-not $aapt) {
        Write-Log "aapt2 not found; cannot read the APK version."
        exit 0
    }
    $badging = & $aapt dump badging $apk 2>&1 | Select-Object -First 1
    $apkCode = [int]([regex]::Match($badging, "versionCode='(\d+)'").Groups[1].Value)
    $apkName = [regex]::Match($badging, "versionName='([^']+)'").Groups[1].Value
    if ($apkCode -le 0) {
        Write-Log "Could not read the APK versionCode."
        exit 0
    }

    $apksigner = Get-ChildItem (Join-Path $sdk 'build-tools') -Recurse -Filter 'apksigner.bat' -ErrorAction SilentlyContinue |
        Sort-Object FullName | Select-Object -Last 1 -ExpandProperty FullName
    if (-not $apksigner) {
        Write-Log "apksigner not found; refusing to install an unverified APK."
        exit 0
    }
    $certLine = & $apksigner verify --print-certs $apk 2>&1 | Select-String 'SHA-256 digest' | Select-Object -First 1
    $cert = ([regex]::Match($certLine, '([0-9a-fA-F]{64})').Groups[1].Value).ToLowerInvariant()
    if ($cert -ne '96fb04402dbea1109402e6755e1b1187f393d632f0835d4a790b0ad083420867') {
        Write-Log "APK certificate does not match Locker's permanent fingerprint; refusing."
        exit 0
    }

    $installedLine = & $adb -s $serial shell dumpsys package app.locker.vault 2>&1 |
        Select-String 'versionCode=' | Select-Object -First 1
    $installedCode = 0
    if ($installedLine) {
        $installedCode = [int]([regex]::Match($installedLine.Line, 'versionCode=(\d+)').Groups[1].Value)
    }

    if ($apkCode -le $installedCode) {
        Write-Log "Installed versionCode $installedCode is current (APK $apkCode, $apkName)."
        exit 0
    }

    Write-Log "Installing $apkName (code $apkCode) over $installedCode..."
    $result = & $adb -s $serial install -r $apk 2>&1
    Write-Log ($result -join ' ')
    exit 0
} catch {
    Write-Log "Auto-install failed: $($_.Exception.Message)"
    exit 0
}

# Installs the newest Locker build on the connected phone.
#
#   powershell -File scripts/install-last-build.ps1
#   powershell -File scripts/install-last-build.ps1 -RequestId req-20261207-180353-150979
#   powershell -File scripts/install-last-build.ps1 -Apk "E:\path\to\app.apk"
#
# Always uses `adb install -r` so the vault is never wiped. Never uninstalls.
param(
    [string]$Apk,
    [string]$RequestId,
    [switch]$NoReconnect
)

$ErrorActionPreference = 'Stop'

$adb = if ($env:ANDROID_HOME) {
    Join-Path $env:ANDROID_HOME 'platform-tools\adb.exe'
} else {
    'C:\Dev\android-sdk\platform-tools\adb.exe'
}
if (-not (Test-Path $adb)) {
    throw "adb not found at $adb. Set ANDROID_HOME or install the Android SDK."
}

function Resolve-Apk {
    if ($Apk) {
        if (-not (Test-Path $Apk)) { throw "APK not found: $Apk" }
        return (Resolve-Path $Apk).Path
    }
    $dir = if ($RequestId) { "E:\cloud-build\out\locker\$RequestId" } else { 'E:\cloud-build\out\locker' }
    if (-not (Test-Path $dir)) {
        throw "No build output at $dir. Download the build first: cloud-apk download <id>"
    }
    $candidate = Get-ChildItem $dir -Recurse -Filter *.apk -File |
        Sort-Object LastWriteTime -Descending |
        Select-Object -First 1
    if (-not $candidate) {
        throw "No APK under $dir. Run: cloud-apk download <id>"
    }
    return $candidate.FullName
}

function Get-OnlineDevice {
    $lines = & $adb devices 2>$null
    $devices = @()
    foreach ($line in $lines) {
        if ($line -match '^(\S+)\s+device(\s|$)') { $devices += $matches[1] }
    }
    # Prefer the direct host:port transport over the mDNS hostname serial.
    $direct = $devices | Where-Object { $_ -match ':\d+$' } | Select-Object -First 1
    if ($direct) { return $direct }
    return ($devices | Select-Object -First 1)
}

function Connect-WirelessDevice {
    # The mDNS port changes between sessions; discover the current one.
    $services = & $adb mdns services 2>$null
    foreach ($line in $services) {
        if ($line -match '_adb-tls-connect\._tcp\s+(\S+)') {
            $address = $matches[1]
            & $adb connect $address | Out-Null
            Start-Sleep -Seconds 2
            $online = Get-OnlineDevice
            if ($online) { return $online }
        }
    }
    return $null
}

$apkPath = Resolve-Apk
Write-Host "APK: $apkPath"
Write-Host ("Size: {0:N1} MB" -f ((Get-Item $apkPath).Length / 1MB))

$serial = Get-OnlineDevice
if (-not $serial -and -not $NoReconnect) {
    Write-Host 'No device online; trying wireless ADB discovery...'
    $serial = Connect-WirelessDevice
}
if (-not $serial) {
    throw 'No phone connected. Enable wireless debugging and try again.'
}

Write-Host "Device: $serial"
$result = & $adb -s $serial install -r $apkPath 2>&1
$result | ForEach-Object { Write-Host $_ }
if (($result -join "`n") -notmatch 'Success') {
    throw "Install failed: $($result -join ' ')"
}

$package = & $adb -s $serial shell "dumpsys package app.locker.vault | grep versionName" 2>$null
if ($package) {
    Write-Host ("Installed: {0}" -f ($package -join ' ').Trim())
}

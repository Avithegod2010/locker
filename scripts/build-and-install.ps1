# Builds Locker in the cloud and installs the result on the phone in one step.
#
#   powershell -File scripts/build-and-install.ps1
#   powershell -File scripts/build-and-install.ps1 -Kind debug-apk
#   powershell -File scripts/build-and-install.ps1 -Kind release-apk-signed -SigningProfile locker
#
# Signed release builds update the installed app in place (vault preserved).
# Debug builds install as a separate app.locker.vault.debug package.
param(
    [string]$Kind = 'release-apk-signed',
    [string]$SigningProfile = 'locker',
    [string[]]$ExtraArgs
)

$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot

$buildArgs = @('build', '--kind', $Kind)
if ($Kind -like '*-signed') {
    if (-not $SigningProfile) { throw "Kind $Kind needs -SigningProfile." }
    $buildArgs += @('--signing-profile', $SigningProfile)
}
if ($ExtraArgs) { $buildArgs += $ExtraArgs }

Push-Location $root
try {
    $output = & cloud-apk @buildArgs 2>&1
    $output | ForEach-Object { Write-Host $_ }
    if ($LASTEXITCODE -ne 0) { throw "cloud-apk build failed (exit $LASTEXITCODE)." }

    $text = $output -join "`n"
    $matches = [regex]::Matches($text, 'req-\d{8}-\d{6}-[a-z0-9]+')
    if ($matches.Count -eq 0) { throw 'Could not find the build request id in the output.' }
    $requestId = $matches[$matches.Count - 1].Value

    & powershell -NoProfile -ExecutionPolicy Bypass -File (Join-Path $PSScriptRoot 'install-last-build.ps1') -RequestId $requestId
    if ($LASTEXITCODE -ne 0) { throw "Install failed (exit $LASTEXITCODE)." }
}
finally {
    Pop-Location
}

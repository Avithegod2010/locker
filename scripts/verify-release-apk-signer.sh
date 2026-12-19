#!/usr/bin/env bash
# Verify precisely one APK signer against the published Locker certificate.
set -euo pipefail
apk=${1:?usage: bash scripts/verify-release-apk-signer.sh APK}
[[ -f "$apk" && -s "$apk" && ! -L "$apk" ]] || { echo 'Missing or invalid APK' >&2; exit 1; }
root=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)
expected=$(cat "$root/locker-release-cert.sha256")
[[ $expected =~ ^[a-f0-9]{64}$ ]] || { echo 'Invalid release signer pin' >&2; exit 1; }
signer=${APKSIGNER_BIN:-}
if [[ -z $signer ]]; then
  signer=$(command -v apksigner || true)
  if [[ -z $signer ]]; then
    sdk=${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}
    [[ -n $sdk && -d "$sdk/build-tools" ]] || { echo 'Android build-tools unavailable' >&2; exit 1; }
    signer=$(find "$sdk/build-tools" -name apksigner -type f | sort -V | tail -n 1)
  fi
fi
command -v "$signer" >/dev/null || { echo 'apksigner unavailable' >&2; exit 1; }
output=$(LC_ALL=C "$signer" verify --print-certs "$apk") || { echo 'APK signature verification failed' >&2; exit 1; }
cert=$(printf '%s\n' "$output" | sed -nE 's/^[[:space:]]*(Signer #[0-9]+|V[0-9]+ Signer):?[[:space:]]+certificate SHA-256 digest:[[:space:]]*([[:xdigit:]]{64})[[:space:]]*$/\2/ip')
[[ ${cert,,} == "$expected" ]] || { echo 'APK does not have exactly the pinned Locker signer' >&2; exit 1; }
printf '%s\n' "$expected"

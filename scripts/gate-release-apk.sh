#!/usr/bin/env bash
set -euo pipefail
apk=${1:?usage: bash scripts/gate-release-apk.sh APK SHA256 [signed|manual-unsigned]}
expected=${2:?expected APK SHA-256 is required}
mode=${3:-signed}
root=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)
[[ $expected =~ ^[a-f0-9]{64}$ && $apk == *.apk && -f "$apk" && -s "$apk" && ! -L "$apk" ]] || {
  echo 'Missing APK or invalid SHA-256' >&2; exit 1;
}
verify_hash() {
  local actual
  actual=$(sha256sum -- "$apk" | awk '{print $1}')
  [[ $actual == "$expected" ]] || { echo 'Staged APK hash does not match the package digest' >&2; return 1; }
}
verify_hash
case "$mode" in
  signed) cert=$(bash "$root/verify-release-apk-signer.sh" "$apk") ;;
  manual-unsigned) cert=unsigned ;;
  *) echo 'Unknown APK gate mode' >&2; exit 1 ;;
esac
bash "$root/scan-release-artifacts.sh" "$apk" >&2
verify_hash
printf '%s\n' "$cert"

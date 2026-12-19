#!/usr/bin/env bash
set -euo pipefail
cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.."
scratch=$(mktemp -d)
trap 'rm -rf -- "$scratch"' EXIT
export PIN APK APKSIGNER_BIN GITLEAKS_BIN
PIN=$(cat scripts/locker-release-cert.sha256)
APK="$scratch/test.apk"
APKSIGNER_BIN="$scratch/signer"
GITLEAKS_BIN="$scratch/scanner"
printf '%s\n' 'synthetic APK test' > "$scratch/AndroidManifest.xml"
(cd "$scratch"; zip -q test.apk AndroidManifest.xml)
sha=$(sha256sum "$APK" | awk '{print $1}')
cat > "$APKSIGNER_BIN" <<'MOCK'
#!/usr/bin/env bash
set -eu
[[ $1 == verify && $2 == --print-certs && $3 == "$APK" ]]
case ${SIGN_FIXTURE:-ok} in
  wrong) printf 'Signer #1 certificate SHA-256 digest: %064d\n' 0 ;;
  fail) printf 'Signer #1 certificate SHA-256 digest: %s\n' "$PIN"; exit 1 ;;
  multiple) printf 'Signer #1 certificate SHA-256 digest: %s\nSigner #2 certificate SHA-256 digest: %s\n' "$PIN" "$PIN" ;;
  *) printf 'Signer #1 certificate SHA-256 digest: %s\n' "$PIN" ;;
esac
MOCK
cat > "$GITLEAKS_BIN" <<'MOCK'
#!/usr/bin/env bash
set -eu
[[ $1 == dir && -f "$2/AndroidManifest.xml" ]]
case ${SCAN_FIXTURE:-ok} in
  fail) exit 2 ;;
  change) printf 'test change\n' >> "$APK" ;;
esac
MOCK
chmod +x "$APKSIGNER_BIN" "$GITLEAKS_BIN"
gate() { bash scripts/gate-release-apk.sh "$@"; }
must_fail() { if "$@" > "$scratch/result.log" 2>&1; then echo "Expected guard failure" >&2; exit 1; fi; }
[[ $(gate "$APK" "$sha") == "$PIN" ]]
SIGN_FIXTURE=wrong must_fail gate "$APK" "$sha"
SIGN_FIXTURE=fail must_fail gate "$APK" "$sha"
SIGN_FIXTURE=multiple must_fail gate "$APK" "$sha"
SCAN_FIXTURE=fail must_fail gate "$APK" "$sha"
GITLEAKS_BIN="$scratch/missing" must_fail gate "$APK" "$sha"
must_fail gate "$scratch/missing.apk" "$sha"
must_fail gate "$APK" "$(printf '%064d' 0)"
[[ $(SIGN_FIXTURE=fail gate "$APK" "$sha" manual-unsigned) == unsigned ]]
SCAN_FIXTURE=change must_fail gate "$APK" "$sha"
printf '%s\n' 'invalid Zip' > "$APK"
must_fail gate "$APK" "$(sha256sum "$APK" | awk '{print $1}')"
echo 'Offline release guard fixtures passed.'

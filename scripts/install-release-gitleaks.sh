#!/usr/bin/env bash
set -euo pipefail
scratch=${RUNNER_TEMP:?RUNNER_TEMP is required}
version=8.30.1
archive="gitleaks_${version}_linux_x64.tar.gz"
base="https://github.com/gitleaks/gitleaks/releases/download/v${version}"
curl -fsSL --retry 3 -o "$scratch/$archive" "$base/$archive"
curl -fsSL --retry 3 -o "$scratch/gitleaks_checksums.txt" "$base/gitleaks_${version}_checksums.txt"
expected=$(awk -v name="$archive" '$2 == name || $2 == "*" name {print $1}' "$scratch/gitleaks_checksums.txt")
actual=$(sha256sum -- "$scratch/$archive" | awk '{print $1}')
[[ $expected =~ ^[a-f0-9]{64}$ && $actual == "$expected" ]] || { echo 'Gitleaks checksum verification failed' >&2; exit 1; }
tar -xzf "$scratch/$archive" -C "$scratch" gitleaks
chmod +x "$scratch/gitleaks"

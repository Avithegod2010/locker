# Testing

This file is the record for automated and manual checks. Results below were
executed locally on 2026-12-06; nothing here implies a device run or a GitHub
Actions run. Do not read a listed suite as a device verification.

**Current policy (Dec 2026):** compilation and unit tests run on the private
`Avithegod2010/APK-Builder` through `cloud-apk`; the local Gradle commands below
are historical and must not be used. The focused security review, its new test
suites and its verification status are in
[SECURITY-REVIEW-DEC-2026.md](SECURITY-REVIEW-DEC-2026.md).

## Unit test suites under `app/src/test`

Cryptography and encoding:

- `core/CryptoTest.kt` — AES-256-GCM round-trip and tamper rejection, Argon2id
  determinism, SHA-256, wiping
- `RecoveryCodeTest.kt`, `RecoveryCodeFormatTest.kt` — numeric check digit,
  legacy Base32 keys, five-group display/verification
- `RecoverySharesTest.kt` — Shamir 2-of-3 reconstruction
- `TotpTest.kt` — RFC 6238 vectors

Parsing, audit and history:

- `ImportParsingTest.kt`, `PasswordImportTest.kt` — CSV / Bitwarden / ZIP parsing
- `PasswordAuditTest.kt`, `PasswordGeneratorTest.kt`, `PasswordHistoryTest.kt`,
  `ItemHistoryTest.kt`
- `PdfTextIndexTest.kt`, `PdfRangesGeometryTest.kt`, `PageQuadTest.kt`
- `MediaExportTest.kt`, `VideoTranscodeTest.kt`, `SilenceGateTest.kt`,
  `AutoCaptureGateTest.kt`
- `CalculatorEngineTest.kt`, `CollectionLocksTest.kt`, `RestoreDiffTest.kt`
- `TrialVaultTest.kt`, `TrialContentTest.kt`, `TrialWindowTest.kt`

New JVM tests for 1.12.0:

- `BackupArchiveVerificationTest.kt` — synthetic v1 archives: valid full verify,
  wrong password, record authentication failure, truncation, checksum mismatch,
  duplicate ids, manifest count mismatch, orphan file, unknown collection,
  resource limits
- `RestoreJournalTest.kt` — phase semantics (`needsRecovery`, `needsRollback`),
  JSON round-trip, malformed journal rejection, no vault content in the journal
- `TrialSafetyTest.kt` — sample-only gating of real data / import / share /
  autofill, warnings only in sample-only mode, no leaked password or recovery code
- `AutofillMatchingTest.kt` — exact host and reverse-DNS matches; tail, suffix,
  parent/subdomain tricks rejected; local/private destinations rejected;
  userinfo/whitespace/malformed hosts rejected

## Commands

Windows (PowerShell), with the toolchain environment from the project brief:

```powershell
$env:JAVA_HOME='C:\Dev\jdk\jdk-17.0.20+8'
$env:GRADLE_USER_HOME='C:\Dev\.gradle'
$env:ANDROID_HOME='C:\Dev\android-sdk'

.\gradlew.bat :app:testDebugUnitTest --no-daemon --max-workers=1
.\gradlew.bat :app:assembleRelease --no-daemon --max-workers=1
```

If the host runs out of memory, stop unrelated Gradle/Java processes and retry
with `"-Dorg.gradle.jvmargs=-Xmx1280m -XX:MaxMetaspaceSize=320m"`. R8 stays
disabled on this host; do not enable it to make a test pass.

macOS / Linux (adapt JDK and SDK paths to the machine):

```bash
export JAVA_HOME=/path/to/jdk-17
export ANDROID_HOME=/path/to/android-sdk
./gradlew :app:testDebugUnitTest --no-daemon --max-workers=1
./gradlew :app:assembleRelease --no-daemon --max-workers=1
```

## Results actually executed (Windows host, 2026-12-06)

| Check | Scope | Status | Evidence / notes |
| --- | --- | --- | --- |
| `:app:testDebugUnitTest` | All JVM unit tests | PASS | `build-net-tests.log` exit 0; 31 suites, 182 tests, 0 failures, 0 errors (includes `WhatsNewTest` and `UpdateClientTest`) |
| `BackupArchiveVerificationTest` | Full archive verification | PASS | 10 tests including valid archive, wrong password, tamper, truncation, checksum, duplicates, count mismatch, orphan file, unknown collection, limits |
| `RestoreJournalTest` | Journal phases | PASS | 6 tests |
| `TrialSafetyTest` | Sample-only gates | PASS | 7 tests |
| `AutofillMatchingTest` | Strict association rules | PASS | 12 tests |
| `:app:assembleRelease` | Signed release APK | PASS | `build-gate-release.log` exit 0; 62,461,805 bytes; SHA-256 `69a8f50c...2243`; signing certificate matches the permanent fingerprint; INTERNET/ACCESS_NETWORK_STATE present but network features are off by default |
| Lint | Project lint | TASK PASS / findings remain | `build-net-lint.log` exit 0 but `lint-results-debug.txt` reports 9 errors and 43 warnings. The same 9 pre-existing findings remain (`themes.xml`, `Mp4Trimmer.kt`, `AndroidManifest.xml`, `VideoPlayerScreen.kt`); the network/update code adds warnings, not errors. `abortOnError=false` means the task succeeds — this is **not** a clean lint report. |
| Gitleaks history + worktree scan | Secret scan | NOT RUN LOCALLY | pre-commit hook reported "no leaks found" on each commit; CI is authoritative |
| GitHub Actions unit-test run | CI | NOT VERIFIED | branch not pushed; check before tagging |

One earlier full run found a real defect: the verifier rejected the end record's
legitimately empty id. That was fixed in commit `776a207`, after which the
targeted suite and then the full suite passed. `NOT YET RUN` / `PENDING` mean
exactly that; no device or CI result is claimed here.

## Checks that require a real device or emulator

These cannot be proved by JVM unit tests. None of the 1.12.0 items below has
been verified yet.

Previously exercised on the Samsung SM-S942B (Android 17) test device in older
releases: onboarding and recovery code, trial sample content / tour / countdown
/ delete, hidden vault, decoy, recovery shares, imports, QR transfer, photo
redaction, diagnostics, per-item biometric gate, lock / auto-lock, PDF tools and
text indexing, skip-silence toggle, scanner auto-capture, and 480p video shrink
with playback.

Outstanding for 1.12.0:

- Fresh-install restore from the welcome screen: verify → new password → new
  recovery code confirmation, with a disposable archive.
- Full verification UI: healthy report and a deliberately damaged copy of a
  disposable archive.
- Backup & recovery status panel: last backup, last full verification, size,
  generic error banner, sample-only warning.
- Interrupted restore: force-stop at `db_swapped` and `files_swapped`, then
  confirm startup recovery finishes or rolls back (disposable vault only).
- Auto-backup retention: use two disposable folders. Verify automatic snapshots in the
  first folder, switch folders, and confirm that same-name files in the second folder
  and older backups tracked by name alone are kept. A normal rotation in the second
  folder should retain the newly verified copy and respect the keep limit for backups
  whose document metadata can still be confirmed. No pruning should occur when the new
  snapshot cannot be confirmed in the provider's listing. Automatic backup in a hidden
  test vault must not prune main-vault copies or enroll hidden snapshots for pruning.
- Sample-only gates in the UI: no real data, import, share or autofill while the
  public demo password is in force.
- Autofill strict matching against a real app and a real saved website.
- Erase only the disposable test vault afterwards and leave the app at welcome.

Device notes: screenshot protection can make the phone display appear black in
`screencap`; DeX may redirect `uiautomator dump` to the external display. Always
re-check the resumed activity before trusting taps, and install test builds with
`adb install -r`. Use `pm clear` only for disposable test data.

## Before a stable release

1. On the exact commit, require Android unit tests, lint, the debug build, and
   the repository secret scan. The offline APK-gate fixtures only verify the
   gate's control flow; they are not proof of a real signature.
2. On an Android test profile/device, install the previous stable signed build
   and seed a disposable vault with dummy text, a password, and encrypted media.
   Upgrade in place to the signed candidate without clearing data. Verify vault
   unlock, content and thumbnails, and Android/Chrome Autofill with dummy data.
3. In a separate disposable profile, restore a synthetic backup. Exercise Merge
   with newer and older versions of the same item, an archive without a profile,
   and interrupted recovery. Do not test recovery against your only vault.
4. Record the candidate APK hash, signer, build commit, and device/OS results.
   A subsequent build is not byte-identical evidence unless the hashes match.
   Stable publication separately validates the exact staged signed APK and
   rejects a scan or signer failure before upload.

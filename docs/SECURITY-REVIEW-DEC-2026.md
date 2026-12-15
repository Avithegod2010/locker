# Focused security & reliability review — December 2026

Scope: issue #19 items that touch security paths (theme/security preference restore,
biometric re-enrolment, autofill), plus a focused audit of temporary plaintext files,
backup/recovery, encryption/storage and verification. Current source: `1.15.0`
(commit `e0f08b6`), branch `ci/fix-release-cert`. No version bump, tag, publish, merge,
signing-key change, format migration or user-data deletion was performed.

This is **not** a certification or an independent penetration test. Steps that were not
actually run are marked `UNTESTED`.

## Verification status

| Check | Status |
| --- | --- |
| Cloud compile of current working tree | Dispatched `req-20261212-063912-28a936` (debug APK): `GRADLE_OK: true`; artifact upload failed on GitHub artifact-storage quota, so no APK was downloaded. Baseline source compiled before the edits in this review. |
| Cloud unit tests of the edited tree | **PASS at Gradle level.** `req-20261212-081031-0af131` (final snapshot, run https://github.com/Avithegod2010/APK-Builder/actions/runs/48950990420): `:app:testDebugUnitTest` `BUILD SUCCESSFUL in 2m 54s`, `GRADLE_OK: true`. The GitHub job is nevertheless marked `failure` because the **artifact upload** step hit the repository's Actions artifact-storage quota; no test report artifact was downloaded. The immediately prior run executed 227 tests with 2 failures, both incorrect expectations in the new tests (a one-label Android package suffix is allowed by the existing rule; `clean()` re-creates empty working dirs). Both expectations were corrected. |
| Requested named suites | `CryptoTest`, `EncryptedFileReaderTest`, `BackupArchiveVerificationTest`, `RestoreJournalTest`, `SettingsBackupTest`, `AutofillMatchingTest` are all part of `:app:testDebugUnitTest`, which passed in the final run. New: `AutofillCandidatesTest`, `SensitiveCacheCleanerTest`. |
| Real-device flows (autofill, restore, camera, PDF, video) | **UNTESTED** in this review. See the checklist at the end. |
| Download links / release notes | Not updated: no verified current release artifact exists. |

## Findings and changes

### 1. Temporary plaintext files

Inventory of deliberate plaintext working paths:

| Path | Purpose | Lifetime / cleanup |
| --- | --- | --- |
| `cache/sanitize/img_*.tmp` | EXIF-stripped image before encryption | `EncryptedFileStore.importFile` `finally`; startup/lock sweep |
| `cache/camera/capture_*.jpg`, scanner `scan_*`/`scan_raw_*` | Camera capture and document scanning | Caller `finally` plus startup/lock sweep |
| `cache/share/<id>_<ts>_<name>` | Explicit share/export/PDF-tool handoff to another app | 120 s timer, on lock, on wipe, on startup; owner-only permissions |
| `cache/pdf-tool-*.pdf`, `redacted-*.png`, `edited/img_*` | External-tool working files | Caller `finally` plus startup/lock sweep |
| `cache/shrink_*`, `trim_*`, `audio_*` | Video shrink/trim/audio export outputs | Caller `finally` plus startup/lock sweep |
| `cache/restore`, `files/restore_tmp`, `files/restore_staging` | Backup restore staging (already-encrypted blobs) | Restore journal recovery; startup/lock sweep for the cache copy |
| `cache/memo_*.m4a` | Unsaved voice memo recovery | **Deliberately excluded** from the sweep: `VoiceRecordingController` recovers these |

Finding: the old `EncryptedFileStore.clearSensitiveCaches()` (pre-change lines 406–412)
only cleared `share`, `camera`, `sanitize` and `restore`. Editor, scanner, PDF-tool and
media-export working files could survive process restart until manually overwritten.
Change: `core/SensitiveCacheCleaner.kt:17` defines the known deny-list and
`EncryptedFileStore.kt:414` calls it from `clearSensitiveCaches()`, which is already invoked
on lock (`SessionManager.lock()`), on app start (`LockerApp.onCreate()` / `AppContainer.init`)
and on wipe. `decryptToShareCache()` now sets owner-only permissions on the plaintext copy
(`EncryptedFileStore.kt:308`). Regression test: `SensitiveCacheCleanerTest`.

This does **not** claim that plaintext never touches disk. A process kill between writing
and cleanup can leave a working file until the next launch; deletion on flash is not
physical erasure.

### 2. Autofill

Finding: `LockerAutofillService.onFillRequest` returned `null` when the vault was locked,
so a user saw no Locker option at all (issue #19 point 5). The previous code also treated a
package name that merely resembled a website as an association.

Changes:
- `core/AutofillCandidates.kt` — pure filter that excludes deleted, archived,
  biometric-protected and collection-hidden items and then applies host/package/origin
  identity checks.
- `autofill/AutofillResponseFactory.kt` — one dataset builder shared by the service and the
  unlock activity; the pre-auth presentation contains no item data.
- `autofill/AutofillAuthActivity.kt` + `AndroidManifest.xml` — non-exported activity
  launched only through a PendingIntent created by Locker. It authenticates against the
  **main** vault (password or the device-bound biometric key), then returns a `FillResponse`
  via `AutofillManager.EXTRA_AUTHENTICATION_RESULT`. It cancels if the session is no longer
  unlocked, or if a decoy/hidden space is active. The vault lock is never bypassed.
- `LockerAutofillService.kt:262` — `FillResponse.Builder.setAuthentication(...)` offers a
  static "Unlock Locker" action when locked instead of silently returning no suggestions.
- `core/AutofillAssociations.kt`, `autofill/AppSigningIdentity.kt`,
  `core/AppPreferences.kt:101`, `SecuritySettingsScreen.kt:294` — explicit user-approved
  associations: the app's signing-certificate SHA-256 is captured at approval and verified
  again on every fill. Repackaging under a different key silently revokes the association.
  Package-name resemblance alone is no longer sufficient to receive an unrelated site's login.
- Browser/WebView matching uses the visited origin; the browser package is never used as a
  domain identity. Hidden, decoy and sample-only spaces remain excluded.

Regression tests: `AutofillCandidatesTest`, existing `AutofillMatchingTest` unchanged.

### 3. Backup and recovery / issue #19

- Theme/custom themes/dynamic colour are encoded by `SettingsBackup.encode` (`themeId`,
  `followSystem`, `light/darkThemeId`, `customThemesJson`, `dynamicColor`, `accentId`) and
  applied via `restoreThemeState` before cosmetic fields. No defect was found in the current
  source; the user's report is consistent with a build before those fields were added.
  `SettingsBackupTest` now asserts that these fields are present and that cosmetic settings
  do not need consent.
- Biometrics are **not** restored: keys are device-bound. A restore reports
  `biometricReEnrollNeeded`, and both restore UIs now say to enrol again in Security. A
  dedicated deep link/one-tap re-enrol flow is still outstanding.
- Finding: `SettingsBackup.apply` used to restore `networkEnabled` and `autoBackupEnabled`
  silently (called from `RestoreCoordinator.kt:333/433` and `BackupManager.kt:504`), which
  could turn on connectivity or backups on a device the user never configured, and could
  downgrade a deliberately hardened screenshot/auto-lock policy. Change:
  `SettingsBackup.kt:65–83` gates seven security/network keys behind explicit per-restore
  opt-in (`RestoreRequest.applyDevicePreferences`, default `false`), with a checkbox in both
  restore UIs. Cosmetic preferences still restore by default.
- Restore journal phases and rollback are unchanged; no destructive format migration was
  attempted. Incorrect credentials, altered/truncated archives, duplicate ids, size limits and
  interrupted phases are covered by existing `BackupArchiveVerificationTest` and
  `RestoreJournalTest`; process-kill and low-storage behaviour remains **UNTESTED** on device.

### 4. Encryption and storage review (no format change)

- `Crypto.encrypt` uses a fresh 12-byte SecureRandom nonce per message
  (`core/Crypto.kt:75`); stream chunks use an 8-byte random prefix plus a 4-byte index and
  AAD binding item id, index and kind (`data/EncryptedFileFormat.kt:37`). No nonce reuse
  was found for a given key.
- Per-file keys are random 32-byte values wrapped by the master key; `EncryptedFileStore`
  and `EncryptedFileReader` wipe their copies on completion/close/lock.
- Chunk length, count, table consistency, plaintext size and SHA-256 are validated before a
  plaintext byte is released (`EncryptedFileReader.kt:107–170`,
  `EncryptedFileStore.decryptToOutput`). Readers are closed on lock via `activeReaders`.
- No unsupported format migration was made; format `LKR1` v1 and backup v1/v2 KDF remain
  readable.
- Unencrypted metadata, stated accurately: SQLite stores opaque ids, item types,
  timestamps and AES-GCM ciphertext only (`data/VaultDb.kt:26`); an SQLite rollback/WAL or
  `-shm` file, if present, mirrors those pages (`VaultDb.closeDatabase` deletes `-wal`/`-shm`).
  `restore/journal.json` stores phase/operation/timestamp, never item data.
  `diagnostics/crash.log` stores stack traces in app-private storage; exception messages are
  not sanitised, so no claim is made that they never contain user strings.
  `ThumbnailCache` is in-memory only and cleared on lock.

### 5. Dependencies and components

Manifest: autofill service is protected by `BIND_AUTOFILL_SERVICE`; the new auth activity is
`exported="false"` and reachable only through a PendingIntent created by Locker; the
biometric activity, recorder service, widget and FileProvider are not exported; the tile
requires `BIND_QUICK_SETTINGS_TILE`. Network permissions are declared but gated in-app.
A CVE scan of dependency versions was **not** performed in this review.

## Remaining risks

1. No real-device verification of the new autofill unlock activity across browsers/WebViews,
   native apps, unsupported forms or expired sessions; Android's autofill Presentation API
   behaviour (especially keyboard/blob editors) must be checked on API 26, 30 and 35.
2. The system may cache a filled dataset in its own autofill UI after the activity returns;
   Locker cannot clear that. Test with a locked vault and a screen-off cycle.
3. Explicit associations are stored as non-secret preferences; an attacker with root can edit
   them, but they still cannot sign with the approved app's key or read the vault.
4. Temporary plaintext working files remain possible on disk after an abrupt kill until the
   next launch; not physically erased.
5. Biometric re-enrolment after restore is communicated but not one-tap.
6. Network/security preferences from a backup are ignored unless the user opts in; users may
   expect them to carry over. This is intentional and documented.
7. Artifact upload quota blocked the cloud build artifact; only compile/log verification was
   possible for the baseline, and unit tests for the edited tree are reported below.

## Real-device testing checklist (SM-S942B or emulator, label each pass/fail/untested)

- [ ] Autofill enabled in system settings; vault locked; password form in Chrome shows
      "Unlock Locker", authenticates with password and with biometric, fills exactly one
      matching login; cancel leaves the form untouched and the vault locked.
- [ ] Autofill in a native app (exact host/reversed DNS), an unrelated app, a WebView with a
      different origin, a local/private address and a form with no password field.
- [ ] Archived, deleted, biometric-gated and collection-locked items never appear; hidden and
      decoy vaults are never offered; sample-only mode offers nothing.
- [ ] Lock the vault while the auth activity is open and while a fill is in progress; no
      dataset is returned after the lock; process restart shows no leftover plaintext cache.
- [ ] Restore a backup made with a custom light-blue theme, `followSystem` on/off, dynamic
      colour on/off; confirm the theme survives and that a biometric-enabled backup asks for
      re-enrolment.
- [ ] Restore with the consent checkbox off: network, auto-backup and lock policies stay as
      on the device; with it on: they are applied and reported.
- [ ] Wrong backup password, modified archive, truncated file, insufficient storage, duplicate
      ids, and kill during staged/db_swapped/files_swapped phases; confirm journal recovery.
- [ ] Camera capture, scan, PDF tool, image edit, video shrink/trim/audio export followed by
      normal save, cancellation, exception and lock; list the cache directory before/after.
- [ ] Screen-off/on, external display change, back gesture and TalkBack on every new screen.
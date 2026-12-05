# Locker 1.12.0 — Recovery & Reliability

This is a **release candidate**, not a published release. Build and verification status is
recorded in `docs/TESTING.md` and the final agent report. Nothing has been pushed, tagged or
published.

## Restore works on a new phone

- The welcome screen now offers three distinct paths: create a vault, **restore a vault**, or
  explore sample data.
- Restoration selects a `.locker` file through Android's Storage Access Framework, asks for the
  **backup password**, fully verifies the archive, shows a safe summary, checks free storage,
  then adopts the **original vault master key**.
- You choose a **new vault password** and get a **new recovery code**. The old recovery code is
  not stored inside backups and cannot be recovered from one.
- No original device, Android Keystore or biometric enrollment is required.
- Same-vault merge, same-vault replace and fresh-install restore are separate operations.
  An archive from an unrelated vault is rejected instead of being mixed into the live vault.

## Restoration is recoverable

- Every record is authenticated and the archive checksum is checked before any data changes.
- Replacement records and encrypted files are staged, with the old vault kept aside.
- A journal records which step completed, so a crash, cancellation or reboot can finish or roll
  back a partial restore on the next launch.
- Restore, backup and full wipe share a per-vault lock so they cannot interleave.

## Backups are fully verified

- “Verify” now decrypts and authenticates *every* record, checks the end checksum, record ids,
  duplicate ids, manifest counts, payload references, file sizes and resource limits.
- Header-only inspection is no longer presented as verification.
- Automatic backups pass full verification before being trusted. Retention only deletes
  snapshots previously verified for this vault, never unrelated files in the folder.
- The Backup & Recovery Centre shows last successful backup, last full verification, size,
  destination and actionable generic errors.

## Trial vault safety

- The sample-only vault is clearly marked **DEMO MODE** and blocks real-data import, sharing and
  autofill until you set your own password and confirm a recovery code.
- Existing trial data is never deleted automatically. A warning covers backups made with the
  publicly documented sample password.

## Security hardening

- Constant-time verifier comparisons in the duress and hidden-vault paths.
- Failed password guesses through decoy, hidden and collection gates now count toward the
  committed attempt counter, with mutex-protected increments and progressive backoff.
- Autofill removes package-name tail matching. It uses strict host or reverse-DNS matching only,
  rejects local/private destinations, and offers no dataset for unverified associations.
- Temporary encrypted/plaintext working files are cleaned at startup, on lock and on failure.
- Dependency updates are grouped weekly through Dependabot.

## Community, updates and release notes in the app

- After an upgrade, Locker shows a short **What's new** summary — highlights,
  improvements, bug fixes and security changes — followed by the **Community &
  Support** page. The version already seen is remembered so this runs once.
- **Community & Support** links to the Telegram community
  (`https://t.me/avithegod_github`), GitHub bug reports and feature requests,
  the source code, other projects and app sharing.
- **About → Check for updates** can read the latest GitHub release and download
  the signed APK inside the app when you turn on the network switch. The APK is
  checked against the release SHA-256 before installation. Network access is off
  by default, can be toggled from the home screen, and is used only for updates
  and explicit cloud backup.

## Compatibility

- Application ID `app.locker.vault` and the release signing certificate are unchanged.
- Android 8.0 (API 26) support is preserved.
- Backup format v1 remains readable; KDF v1 and v2 archives are accepted.
- No `INTERNET` permission, no account, no cloud and no analytics.

## Before using this as a release

- Run the device checklist in `docs/TESTING.md`, especially cross-device restore, interrupted
  restore, wrong backup password, hidden/decoy isolation and trial migration.
- Obtain explicit approval before publishing, tagging, merging or closing issue #6.

## Release-candidate artifact

- Path: `app/build/outputs/apk/release/app-release.apk` (not committed, not published)
- Size: 62,461,805 bytes
- APK SHA-256: `69a8f50c89058725128a7203832181508f91252c48a087ac25e6b7e391ab2243`
- Signing certificate SHA-256: `96fb04402dbea1109402e6755e1b1187f393d632f0835d4a790b0ad083420867`
  (verified with `apksigner verify --print-certs`; matches the permanent Locker fingerprint)
- Permissions: INTERNET and ACCESS_NETWORK_STATE (optional, user-switched), REQUEST_INSTALL_PACKAGES (in-app update installer), USE_BIOMETRIC, CAMERA, RECORD_AUDIO, DETECT_SCREEN_RECORDING
- R8 remains disabled on this host; CI can opt in with `-PlockerMinifyRelease=true`.

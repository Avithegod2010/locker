# Security Policy

Locker is a local-only vault. It has no account system, no cloud service and no analytics. An `INTERNET` permission is declared but network access is off by default and gated by an in-app switch; it is used only for update checks/downloads and an explicit cloud-backup folder. Security issues are handled through GitHub's private vulnerability reporting.

## Reporting

Please use **Security → Report a vulnerability** on this repository. Do not open a public issue for an exploitable flaw. Include the app version, Android version, reproduction steps, and impact.

## Design summary

- Argon2id password KDF: v2 uses 96 MiB, 4 passes, 4 lanes and a 16-byte random
  salt; legacy v1 (64 MiB, 3 passes, 4 lanes) upgrades after a successful unlock
- AES-256-GCM for records, with AAD binding item IDs/types
- Per-file random keys and 128 KiB authenticated file chunks
- Recovery keys independently wrap the master key; paper shares split the recovery code 2-of-3
- Backups are separately encrypted `.locker` archives; format v1 is fully
  verified before any restore mutation (see below)
- Android Keystore-backed biometric key with authentication required
- Network access is optional and **off by default**. When enabled, it is used only for the signed APK update feed and for cloud backup through Android's system DocumentsProvider. The app has no account, no telemetry, and never uploads vault contents or credentials.
- Android system backup and device transfer remain disabled
- Screenshot protection, screen-recording detection, external-display locking, secure clipboard, and auto-lock
- Android 8.0 / API 26 minimum; application id `app.locker.vault` and the release
  signing fingerprint below are unchanged. Local release builds have R8
  disabled for memory reasons.

## Backup verification and restore

`BackupManager.inspect()` reads only the header and manifest; it is **not**
verification. `BackupArchive.verify()` / `BackupManager.verify()` decrypt and
authenticate every record, validate manifest counts and payload references,
check duplicate ids and file sizes, verify the end SHA-256 checksum, and enforce
resource limits. Verification is read-only and happens before merge, replace or
fresh-install restore. The automatic backup runner verifies a snapshot fully
before trusting it and only deletes names previously verified for this vault.
Restore mutations are staged, bracketed by a non-sensitive journal
(`staged` → `db_swapped` → `files_swapped` → `committed`), and recovered or
rolled back at startup. See [docs/BACKUP-FORMAT.md](docs/BACKUP-FORMAT.md) and
[docs/RECOVERY.md](docs/RECOVERY.md).

## Password guessing and verifiers

Duress (decoy) and hidden lock-screen verifiers are compared with
`MessageDigest.isEqual` rather than a short-circuiting byte comparison, so a
guess does not disclose how much of it matched. Wrong guesses through the decoy,
hidden and per-collection lock paths increment the real vault's synchronously
committed failed-attempt counter, guarded by a mutex so concurrent guesses
cannot lose an increment. Progressive backoff and the optional erase-after-N
rule apply. These verifiers are salted SHA-256 for the fake-space dispatch; they
never protect real vault data.

## Autofill associations

Because autofill does not use the network and cannot prove domain ownership in an asset-links style, a native app is
trusted only when the canonical host exactly equals its package name or reversed
DNS labels. There is no package-tail, parent-domain, subdomain or wildcard trust,
and no dataset is offered for an unverified or local/private destination. A
website-like package name is **not** treated as proof of ownership. For apps that
do not match, the user can explicitly approve an association in Security →
Privacy; Locker records the app's signing-certificate fingerprint at approval and
checks it again on every request, so a repackaged or updated app under a
different key loses the association automatically. In a browser/WebView the
visited origin is used, never the browser's package name. If the vault is locked,
Locker offers one non-secret "Unlock Locker" action; datasets are built only by
the authentication activity after the real vault key is verified. Locked
collections, archived/deleted items and biometric-gated items stay excluded.

## Sample-only vaults

While a trial vault still holds only sample data and no personal password has
been set, `TrialSafety` blocks storing private data, imports, sharing and
autofill, and shows a banner plus a backup warning: a backup made with the
public demo password is not protected. Setting a personal password clears the
sample-only state. No data is deleted automatically, on expiry or when a
migration prompt is declined.

## Known unresolved items

- KDF v1 parameters (3 / 64 MiB / 4) are weaker than v2 (4 / 96 MiB / 4); older
  vaults upgrade on unlock, but old backups keep their KDF version. Legacy
  fast verifiers for duress/hidden dispatch are salted SHA-256; they do not
  protect real vault data.
- Collection locks are enforced in the UI, not cryptographically: there is no
  second key for a locked collection.
- Temporary decrypted files used for an explicit external action (share/export,
  PDF tools, camera capture, scans, media trim/export and image editing) live in
  the app-private cache. They are removed on normal completion, on failure, on
  lock, at app start and on wipe; deletion on flash is not physical erasure, and
  a kill between write and cleanup can leave a file until the next launch.
- No independent audit or external penetration test has been performed, and
  1.12.0 has not yet been verified on a device. See
  [docs/SECURITY-AUDIT.md](docs/SECURITY-AUDIT.md) and
  [docs/TESTING.md](docs/TESTING.md).
- A fresh-install restore cannot recover the original recovery code; a new one
  is issued and must be confirmed.

## What is out of scope

- Physical access to an unlocked device
- Malicious system software, root, or a compromised OS
- Forgotten password **and** recovery key (the vault is intentionally unrecoverable)
- Denial of service against the local app
- Remote wipe, cloud recovery or guaranteed physical erasure of temporary files

## Release signing

Every published APK is signed with the same long-lived certificate. The 1.12.0
work does not change the application id, this fingerprint, `minSdk 26`, or the
release signing setup. Verify it before installing a build you did not make:

- Application ID: `app.locker.vault`
- Certificate SHA-256: `96fb04402dbea1109402e6755e1b1187f393d632f0835d4a790b0ad083420867`
- Colon form: `96:FB:04:40:2D:BE:A1:10:94:02:E6:75:5E:1B:11:87:F3:93:D6:32:F0:83:5D:4A:79:0B:0A:D0:83:42:08:67`

See [docs/verify-download.md](docs/verify-download.md) for the `apksigner`
command and the Obtainium setup. A download with a different fingerprint
should not be installed.

## Personal data

The repository contains source code and documentation only. Signing keys, local SDK paths, user vaults, screenshots, and build artifacts are ignored and must never be committed. For what the app stores on-device and what is encrypted, see [PRIVACY.md](PRIVACY.md).

# Privacy

Locker is a local-first Android vault. There is no account, no cloud service, no
sync, and no telemetry. Everything is encrypted on the device before it is
written to disk.

## What leaves the device

**Nothing, unless you enable network access and start an update or cloud backup.**

- Network access is **off by default**, controlled by a switch on the home screen
  and in **Updates**.
- When enabled, Locker reads the public GitHub release metadata and may download
  the signed APK. It sends no vault data, no account identifier and no telemetry.
- A cloud backup writes the same encrypted `.locker` archive through Android's
  system folder picker (for example Google Drive). The provider only receives
  encrypted bytes; Locker does not connect a Google account or handle OAuth
  tokens.
- Android backup and device transfer remain disabled, and there is no analytics,
  crash-upload or advertising SDK.

## What is stored on the device

| Data | How it is stored |
| --- | --- |
| Item payloads (secrets, notes, things, file/photo metadata) | JSON encrypted with AES-256-GCM under the 256-bit vault master key; AAD binds the item id and type |
| File, photo, video and PDF bodies | 128 KiB AES-256-GCM chunks under a random per-file key, itself wrapped by the master key |
| Profile name/label | Encrypted inside the vault database, not in system preferences |
| SQLite database | Only ids, item types, timestamps and ciphertext blobs — no plaintext titles, usernames, notes, passwords or file contents |
| Key material | Only **wrapped** copies of the master key: a password wrap, a recovery wrap, and an optional Android Keystore-backed biometric payload. A display copy of the recovery code is encrypted under the master key |
| Preferences | Non-secret settings, trial flags, failed-attempt counters, and automatic-backup status (timestamps, size, generic error text, file names verified for this vault) |
| Backups | Encrypted `.locker` archives written to a folder you choose. Counts, sizes, type and creation time live inside the encrypted manifest; the suggested file name is a timestamp |
| Diagnostics | An app-private, size-capped crash log viewable under **About → Diagnostics** and exportable as plain text through the system picker. It is never uploaded |

The vault master key exists in memory only while the vault is unlocked and is
zeroed on lock. The backup password copy used for an automatic snapshot is held
only for the duration of that backup and wiped afterwards; a biometric-only
unlock does not make that password available.

## Temporary decrypted files

Some features need a decrypted file for an external consumer:

- Opening a file in another app decrypts it to a short-lived, app-private cache
  copy.
- Sharing or exporting a file produces a temporary decrypted copy and shows a
  warning first.
- Import sanitising, camera capture and restore staging use app-private cache or
  files directories.

These caches are cleared when the vault locks, and the share cache is scoped to
the item. **App-private deletion is not physical erasure.** On flash storage,
removing a file does not guarantee that its bytes are immediately gone: copies
may persist until the storage is overwritten, and the OS may keep journal or
snapshot copies. Locker does not perform secure physical wiping and cannot
promise it on Android.

## What is not implemented

- No account, built-in cloud service, sync, remote wipe or cross-device sharing
  service. Cloud backup is a user-chosen folder through the system picker.
- No analytics, telemetry, advertising identifiers or crash upload.
- No guaranteed physical erasure of decrypted temporary files.
- No independent security audit or certification; see
  [docs/SECURITY-AUDIT.md](docs/SECURITY-AUDIT.md).

## Your controls

You choose the vault password and recovery code, the backup password, the
backup destination, and **whether the app may use the network at all**. The
Internet switch is on the home screen and in **Updates**; turning it off stops
update checks, downloads and cloud backup from running. A typed confirmation is
required for a full wipe, and you can erase the trial vault from
**Security → Danger zone**. See [docs/RECOVERY.md](docs/RECOVERY.md) for what a
backup can and cannot restore.

Note that the switch is an **app-level control**, not an Android permission
revocation: the OS permission remains declared so the optional features can work
when you enable them.

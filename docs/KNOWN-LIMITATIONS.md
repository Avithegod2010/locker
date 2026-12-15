# Known limitations

## 1.16.0 notes

- **Imports keep the original file.** Photos and videos are encrypted byte-for-byte as
  imported; EXIF and video metadata are no longer stripped at import. Metadata stays
  encrypted inside the vault item, and only the categories selected by the user are
  removed from shared, exported, opened or stripped copies.
- **Video metadata removal is MP4/MOV-only.** Photos use lossless ExifInterface tag
  removal with orientation preserved. Videos use an in-place MP4/MOV box editor;
  unsupported containers or malformed files fail cleanly instead of producing a copy
  with metadata left in, so sharing with removal selected is unavailable for those
  files.
- **Stored metadata removal changes the vault copy.** **Remove metadata** on an existing
  photo or video rebuilds the item's encrypted file, thumbnail, hash and in-app details
  from the stripped copy; that change cannot be undone from the item.

Consolidated from the project brief and the 1.12.0 branch. "Not implemented"
means there is no code path for it in this version; "not verified" means the
code exists but no check has been recorded.

## 1.12.0 additions

- **No device verification yet for 1.12.0.** Fresh-install restore, interrupted
  restore, full-verification UI, sample-only gates and strict autofill matching
  have not been exercised on a phone. Automated results are recorded in
  [TESTING.md](TESTING.md) by the main agent; `NOT YET RUN` is not a pass.
- **`inspect()` is not verification.** `BackupManager.inspect()` reads only the
  header/manifest. Only `BackupArchive.verify()` / `BackupManager.verify()`
  authenticate every record and the checksum. Do not rely on a header preview as
  proof that an archive is intact.
- **No independent audit or external penetration test.** The code uses standard
  primitives, and review PR suggestions were incorporated, but that is not a
  certification; see [SECURITY-AUDIT.md](SECURITY-AUDIT.md).
- **Autofill has no automatic unverified associations.** With no always-on
  network permission there is no asset-links style proof. Matching is exact host,
  exact reverse-DNS, the visited browser origin, or an association the user
  explicitly approved and that is re-bound to the app's signing certificate. A
  login saved for `example.com` is not offered merely because a package ends in
  a similar label; no parent-domain, subdomain, suffix or wildcard trust exists.
  When nothing matches, no dataset is offered.
- **Fresh-install restore cannot recover the original recovery code.** The
  archive carries the original master key, not the old recovery wrap. The
  restored vault gets a **new** password wrap and a **new** recovery code, which
  must be confirmed; old paper shares no longer apply.
- **Local R8 is disabled.** The 8 GB build host repeatedly ran out of native
  memory, so local release APKs are larger and unminified. CI can opt in to R8.
  Signing, permissions and behaviour are unchanged.
- **Temporary decrypted files are not physically erased.** Viewing/sharing uses
  short-lived app-private cache copies; deletion on flash is not a secure wipe.
- **KDF v1 parameters are weaker than v2** (3 / 64 MiB / 4 vs 4 / 96 MiB / 4).
  Old vaults upgrade after a successful unlock, but old backups retain their
  recorded KDF version. Legacy decoy/hidden dispatch verifiers are salted
  SHA-256; they protect only the fake-space choice, not real vault data.

## Product depth still deferred

- No batch document/media tools beyond PDF tools and video shrink: no manual
  scan corner adjustment and no custom video resolution or bitrate settings.
- Per-collection locks are enforced in the UI, not cryptographically. Locked
  items are filtered from lists, search, autofill, archive, trash, health, tags
  and the widget until unlocked for the session. Someone who can read the
  SQLite file still needs the master key, but the lock adds no second key.
- When the vault is locked, autofill offers a non-secret unlock action and builds
  datasets only after authentication. Inline suggestions with a locked vault and
  a per-fill biometric prompt while the vault is already unlocked are not
  implemented. Protected items and items in locked collections are excluded.
- The hidden vault is a separate space, not a per-collection flag. Items cannot
  be moved between the main, hidden and decoy spaces.
- QR transfer is static and limited to text items; animated or whole-vault
  transfer is not implemented. TOTP QR import reads an image from the picker.
- Tamper detection is best-effort and does not resist an attacker who can
  rewrite app-private preferences.
- The duress password opens a decoy vault; it does not erase the real vault.
  Deleting the duress password deletes the decoy only.
- Automatic backups are triggered on unlock (no WorkManager scheduling), run at
  most once a day, and only after a password unlock — not after a biometric-only
  unlock.
- No scheduled reminders, push notifications or Wear OS companion; expiries
  appear in **Password health** when the app is opened.
- English UI only; no tablet two-pane layout and no i18n.

## Not implemented at all

- Passkeys.
- SQLCipher full-database encryption.
- Shamir sharing of the raw vault key (Shamir is used only for the recovery
  code).
- Cloud sync, account, remote wipe or any network-based recovery.
- Automatic backup-restore scheduling (the restore preview/diff does exist, and
  Obtainium/signing instructions are in `verify-download.md`).

## Build and distribution

- Release APKs on the local host are unminified because of memory limits.
- There is no independent reproducibility build; verify the published APK with
  the signing fingerprint and the release-note SHA-256 as described in
  [docs/verify-download.md](verify-download.md).
- Application id `app.locker.vault`, minimum SDK 26 (Android 8.0) and the
  permanent signing certificate are unchanged by the 1.12.0 work.

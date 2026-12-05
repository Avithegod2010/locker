# Recovery and restoring a vault

This guide covers **cross-device / fresh-install restore** from an encrypted
`.locker` backup, plus the recovery code and paper shares. It applies to the
in-progress 1.12.0 work on this branch; the restore flow has **not yet been
verified on a physical device**. Automated results are recorded in
[TESTING.md](TESTING.md) by the main agent.

## Know which credential you have

| You have | What you can do |
| --- | --- |
| Vault password | Unlock this vault on this device; create backups |
| Recovery code (or 2 of 3 paper shares) | Unlock an **existing** vault whose wrapped key is on this device |
| Backup password + `.locker` file | Verify the archive and restore it into a fresh install or merge/replace in an unlocked vault |

A backup password is required for **every** backup format version. Format v1
archives support KDF version 1 and version 2. The original vault's recovery code
is **not inside the backup** — a fresh-install restore cannot recover it, and
your old paper shares will not open the restored vault.

## Before you leave the old device

1. If the vault is still a trial/sample-only vault, set your own password first.
   Backups made while the public demo password is in force are not protected:
   anyone who knows that password can open them. Delete such copies.
2. In **Settings → Backup & restore**, choose **Create encrypted backup** and set
   a backup password of at least 10 characters. Do not reuse the vault password
   unless you are willing to store one secret in two places.
3. Keep the resulting `Locker-YYYYMMDD-HHMM.locker` file somewhere you can reach
   from the other device. If network access is enabled, you can instead write the
   archive to a cloud folder through Android's folder picker; the archive stays
   encrypted and vault contents are never uploaded.
4. Record the original vault's recovery code from **Security → Recovery key**, or
   regenerate the three paper shares from **Security → Recovery shares** (any two
   reconstruct the code). Print or write them down; the app does not store the
   shares.

## Fresh-install restore, step by step

Use this when you changed phone, reinstalled Locker, or otherwise have no
existing wrapped vault key on the device. No original device, Android Keystore
key, or biometric enrolment is needed.

1. Install Locker and open it to the **welcome** screen.
2. Choose **Restore a vault**.
3. Choose the `.locker` file and enter its **backup password**, then tap
   **Verify backup**. The app performs a full, read-only verification: every
   record is decrypted and authenticated, references are checked, and the
   end-of-archive checksum is validated. A header-only preview is **not** this
   check. Stop if it reports a problem.
4. Review the shown counts (items, collections, file records, bytes, format and
   KDF versions).
5. Choose a **new vault password** (at least 10 characters) and confirm it. The
   backup password is not reused as the vault password.
6. Tap **Restore vault**. The archive's original master key is adopted unchanged,
   so every encrypted item and file remains decryptable; only the password wrap
   and the recovery wrap are new.
7. When setup continues, **write down and confirm the new recovery code**. This
   code replaces the original one. Old shares no longer apply; generate new
   shares if you use them.

There is a free-space check before mutation (staging needs headroom for copies
and database/WAL pages). A restore is locked per vault space with a mutex.

## Restoring into an existing vault

On a device that already has the vault unlocked, **Settings → Backup & restore**
offers two different operations:

- **Merge** — adds missing items and keeps newer copies. It never deletes
  current items.
- **Replace** — destructive; the current contents are replaced by the archive
  and must be confirmed.

Both require the backup password and a full verification before any mutation.
An archive from another vault is rejected here; use the fresh-install flow
instead. The item-level diff is shown for review before you commit.

## If a restore is interrupted

A restore changes one SQLite file and a directory of encrypted blobs; a single
database transaction cannot cover both. Locker stages encrypted copies first and
records a small, non-sensitive journal with phases:

`staged` → `db_swapped` → `files_swapped` → `committed`

The old vault database and files are kept aside until the new ones are in place.
On the next app start, startup recovery reads that journal and either finishes
the swap or rolls it back before the UI reads vault data:

- A `staged`-only journal is discarded (nothing was mutated).
- `db_swapped` or `files_swapped` restores the old database/files from the
  staging copies.
- An interrupted **fresh-install** restore is discarded, because a fresh install
  starts with no user data to lose.
- `committed` means cleanup only.

Do not delete the app's `restore_staging` directory or clear app data while a
restore is in progress. If the restore returns an error, the message is generic
by design; on the next launch the journal decides what to finish or reverse.

## Drill (recommended)

1. On the source vault, create a backup and verify it with **Verify any .locker
   backup** under Backup & restore. This is read-only.
2. **Verify latest snapshot** / the automatic snapshot check runs the same full
   verification on the newest daily snapshot without touching the vault. The
   Backup & recovery status panel shows the last successful backup, last full
   verification, size and any generic error.
3. For a full rehearsal, restore a **copy** of the backup into a disposable
   install, confirm the new password and recovery code, then erase only that
   disposable test vault. Never drill against a user vault.

## What is not implemented

- The original recovery code or paper shares are not recoverable from a backup;
  fresh-install restore always issues a new code.
- There is no cloud restore, no automatic cross-device transfer, and no way to
  restore without the backup password.
- Header-only `inspect()` is not verification and is not a substitute for the
  **Verify** action.
- The 1.12.0 restore flow has not yet been checked on a real phone.

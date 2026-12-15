# Issue #19 implementation notes

Source: GitHub issue #19, "Future some new feature and some improvement read description look imag".
Build: branch `feat/issue-19-beta`, beta pipeline (`release-candidate.yml`), version 1.15.0 / 18.

## Requested items

| # | Request | Status | Where |
| --- | --- | --- | --- |
| 1 | Theme chosen before backup was lost after restore; biometric unlock was not available after restore | Implemented for theme; biometric is explained, not copied | `SettingsBackup`, `RestoreCoordinator`, `RestoreVaultScreen` |
| 2 | Create a custom folder from the home + button | Implemented | `SaveToLockerSheet` (`AddKind.FOLDER`), `HomeScreen` |
| 3 | Option to import a contact file | Implemented | `ContactImport` (vCard parser), `LegacyScreen`, plus-sheet "Import contacts" |
| 4 | Plus button inside an opened folder to add items | Implemented | `CollectionDetailScreen` FAB, `Routes`/`LockerNavHost` with folder preselection |
| 5 | Autofill did not offer saved logins | Fixed by the issue-7 working-tree changes | `LockerAutofillService`, `AutofillCandidates`, `AutofillAssociations`, `AutofillResponseFactory` |

### Item 1 details

Backups now carry an optional portable settings record (theme, true black, timers, sort,
generator options, network switch, folder-only home and related values). Restoring a backup
applies them, so the selected theme no longer resets. Biometric keys are hardware-bound and cannot
be exported; the restore flow states that biometric unlock must be enrolled again instead of
silently leaving a broken toggle. Older archives without the record still restore as before.

### Item 2 details

The plus sheet now has a **Folder** option. It opens the existing collection dialog and then opens
the newly created folder.

### Item 3 details

- `app/src/main/java/app/locker/vault/core/ContactImport.kt` parses vCard 2.1/3.0/4.0 files:
  `FN` with `N` fallback, `ORG`/`TITLE`, `TEL`, `EMAIL`, `URL`, `NOTE`, `ADR`, folded lines,
  quoted-printable values and backslash escapes. The file is capped at 2 MB of text and 500
  contacts.
- The Contacts screen has an import icon and the plus sheet has **Import contacts**. Both open the
  system picker, parse every selected file and store each contact through the existing encrypted
  trusted-contact store.
- `ContactImportTest` covers a basic card, multiple/empty cards, folded lines, `N` fallback,
  escapes, quoted printable, deduplication and non-vCard input.

### Item 4 details

Opening a collection now shows an add FAB. It opens the same Save-to-Locker sheet; Photo, File,
Note, Thing and Secret flows receive the folder id and preselect it. Voice memo and Document scan
open their own flows (no folder preselection yet). Contact opens the Contacts screen because
trusted contacts are stored outside collections. Choosing Folder inside a collection creates a
subcollection.

### Item 5 details

The uncommitted issue-7 changes were included in this branch. Autofill now compares the saved
site with the browser's visited `webDomain` instead of the browser package name, supports exact
host and reverse-DNS matching for native apps, and can use user-approved associations bound to the
calling app's signing certificate. When the vault is locked it offers a non-secret unlock action
and builds datasets only after authentication.

## Other working-tree changes included

The branch also contains the pending issue-7 work that was already in the working tree:
portable settings backup, autofill authentication/associations, sensitive cache cleanup,
secret-scan dependency audit and the related tests and docs. They are included because issue #19
items 1 and 5 depend on them.

## Personal-data audit before the public build

- The personal first name in `AGENTS.md`, `docs/NEXT-WORK.md` and `docs/PHASE-6-8-PLAN.md` was
  replaced with neutral wording.
- No real email addresses, phone numbers, home addresses, private IPs, device serial numbers or
  keystores are tracked. The `258314859+Avithegod2010@users.noreply.github.com` identity is the
  GitHub noreply address. The `192.168.1.x` values and `@gmail.com` strings are sample fixtures.
- `git grep -i anish` on the branch returns nothing. Gitleaks `--staged` reported no leaks before
  the commit.
- Earlier commits in the public history still contain the old `AGENTS.md` wording; history was
  not rewritten.

## Verification

### Beta pipeline (public repo, nothing published)

- Workflow: `.github/workflows/release-candidate.yml` dispatched on `feat/issue-19-beta`.
- Successful run: `49491216961` at commit `9a24a96` (run `https://github.com/Avithegod2010/locker/actions/runs/49491216961`).
- Steps: version check, mandatory unit tests, Android lint, debug build, signed release candidate,
  permission set, signing certificate, artifact upload and "nothing was published" all passed.
- Artifact: `Locker-1.15.0-rc.apk`, 59.25 MB, version 1.15.0 / 18,
  SHA-256 `7f63bc6aeee3e9a9cf1b3a6eb06eaf3de695d1dd4756b0de8749de7e0150a029`,
  certificate `96fb04402dbea1109402e6755e1b1187f393d632f0835d4a790b0ad083420867`.
- No tag or release was created.

Two pipeline fixes were needed to get there: the stale offline-permission gate was replaced with a
permission allowlist check (see above), and `release-candidate.yml` now extracts the 64-hex
signing digest from `apksigner` instead of capturing the label.

### Device checks (SM-S942B, Android 17 / API 37)

| Check | Result | Evidence |
| --- | --- | --- |
| Install over 1.15.0 with the same vault | PASS | `adb install -r`, vault unlocked, 40 existing items intact |
| Plus sheet shows Folder and Import contacts | PASS | Both rows present in the Save to Locker sheet |
| Import contacts from a .vcf | PASS | `contacts_test.vcf` imported "Test Contact One" (phone, email, note) and "Test Contact Two" (org, phone) into Contacts |
| Create a folder from the plus button | PASS | `Issue19Folder` created and opened automatically |
| Folder screen has an add button | PASS | FAB "Add to folder" present |
| Create an item from inside a folder | PASS | FAB → Note → saved `FolderNote`; it appears in `Issue19Folder` (1 item), proving the folder was preselected |
| Theme restored from backup on device | UNTESTED | covered by `SettingsBackupTest`; device backup/restore run not performed |
| Autofill in a browser on device | UNTESTED | covered by `AutofillMatchingTest` / `AutofillCandidatesTest`; browser run not performed |

The vault now contains the two imported test contacts and the `Issue19Folder` folder with its note.

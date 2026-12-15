# Issue #7 implementation report

Status: implemented on `feat/issue-7-improvements`. Not merged, tagged, published or commented.
Automated checks passed locally; device behaviour is **not yet verified**.

## Root causes and fixes

### 1. Autofill did not work
Root cause: `LockerAutofillService` compared the saved website with the **browser's package
name** (`AutofillMatching.matches(domain, packageName)`), never with the visited web origin.
For a browser this can never match, so no dataset was offered. Native apps also failed whenever
the package used the normal Android suffix convention (`com.example.app` for `example.com`).

Fix:
- The service now compares the saved site with the visited `webDomain` (`matchesDomain`), and
  falls back to package association only when there is no web origin (`matches`).
- `matchesDomain` allows exact hosts and same-registrable-domain subdomains, and treats shared
  hosting suffixes (`github.io`, `pages.dev`, `blogspot.com`, …) as separate sites.
- `matches` allows the exact host, exact reverse DNS, or one conventional Android suffix label.
- Field detection walks every window, respects visibility, and recognises web-password input
  variations. Any unexpected failure still calls the system callback.

### 2. Video player froze / volume stuck / no fullscreen
Root causes: no lifecycle pause/resume, a 500 ms poll that recomposed the whole screen, no
brightness/volume controls, and no fullscreen/orientation handling.

Fix:
- Lifecycle observer pauses on STOP/PAUSE and resumes only if playback was active.
- Position is updated/saved from player events instead of a polling loop.
- Fullscreen toggle hides system bars, requests sensor landscape, and restores both on exit.
- Brightness and volume panels plus vertical side gestures; audio focus and noisy handling.

### 3. Backups did not include app settings
Fix: an optional `TYPE_SETTINGS` record is written into new archives and ignored by older ones.
It carries only portable settings (theme, true black, lock/clipboard timers, sort, haptics,
trash, generator options, network switch, folder-only home, auto-backup on/keep). It never
contains verifiers, wrapped keys, biometric payloads, calculator passcodes, saved searches,
failed-attempt counters or device-specific folder URIs. Apply clamps values, ignores unknown
keys, disables auto-backup until a local folder is chosen, and reports that biometric unlock
must be enrolled again. Old backups without the record restore exactly as before.

### 4. Notes could not be imported
Fix: local preview-first import for `.txt`, `.md`/`.markdown`, Google Keep Takeout JSON, and
simple JSON arrays. Duplicates are skipped by default (title + body hash), a destination folder
can be chosen, errors are generic, and files are read only through the system picker. No
proprietary format is claimed without testing.

### 5. Folder-only home layout
Fix: **General → Home layout → Show folders only**. It lists collections plus an **Unfiled**
row; opening a folder uses the existing collection screen. Search and filters switch back to
the normal item list. No item, collection or tag is moved, hidden or deleted by the mode.

## Automated verification actually run

| Check | Result |
| --- | --- |
| `:app:compileDebugKotlin` | PASS |
| `:app:testDebugUnitTest` | PASS — 33 suites, 200 tests, 0 failures |
| `AutofillMatchingTest` | 14 tests, 0 failures |
| `NoteImportTest` | 13 tests, 0 failures |
| `SettingsBackupTest` | 3 tests, 0 failures |
| `:app:assembleRelease` | PASS — signed APK, unchanged certificate |
| `:app:lintDebug` | Task passes; 9 pre-existing errors and 43 warnings remain (none new after fixing the fullscreen constant) |

## Requires physical-device testing

- Autofill in Chrome/Firefox and native apps, locked/unlocked vault, cancellation, disabled service.
- Video: fullscreen rotation, brightness/volume gestures and panels, long video, backgrounding,
  repeated playback, multiple formats, audio focus.
- Settings restore on a clean install and across devices; biometric re-enrollment.
- Note import with real TXT/MD/Keep exports, duplicates and multiple files.
- Folder-only mode with existing collections, locked collections, search and filters.
- Old `.locker` backups still restore; corrupted/invalid-password backups still fail safely.

## Remaining limitations

- Browser matching uses a small multi-part/public-suffix list, not a full Public Suffix List.
- Native app matching remains a package heuristic; an app can choose a colliding package name.
- Settings restore does not include the backup folder URI, calculator passcode, saved searches
  or the destructive wipe threshold.
- Video brightness behaviour depends on the OEM window implementation.
- No instrumentation tests were added for SAF pickers, autofill or ExoPlayer lifecycle.

## Proposed changelog

```
Unreleased

Added
- Import notes from TXT, Markdown, Google Keep Takeout JSON and simple JSON arrays, with preview,
  duplicate skipping and a destination folder.
- Folder-only home layout with an Unfiled row; search and filters still show items.
- Video fullscreen, brightness and volume panels and side gestures.
- Portable app settings inside encrypted backups (theme, timers, sort, generator, network,
  folder-only); biometrics require re-enrollment.

Fixed
- Autofill now matches the visited website instead of the browser package name, and supports
  common native package naming.
- Video playback pauses/resumes with the app lifecycle and no longer recomposes the screen
  every 500 ms.
- Restores keep working for older backups without a settings record.

Security
- Settings export excludes verifiers, wrapped keys, biometric payloads, calculator passcodes,
  saved searches and device-specific paths.
```

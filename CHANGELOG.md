# Changelog

All notable changes to Locker are recorded here. Versions follow the release tags on GitHub.

## 1.17.0

- **Restore fixes** - restoring a fresh install now runs to completion on the app scope and finalizes the commit before the recovery-key screen is shown, so it no longer jumps back to onboarding or wipes the restored vault. A pre-existing or already-committed vault is never discarded by a failed or interrupted restore, and an interrupted same-vault restore rolls back both the database and the files together. Stale restore errors clear when a new backup file is chosen.
- **Chrome autofill** - detects Chrome's third-party autofill delegation setting across Play, Beta, Dev, Canary and Chromium channels, shows the status in **Security > Privacy** with a deep link to Chrome's Autofill services setting, limits compatibility mode to Chrome versions that still support it, and classifies Chrome HTML username/password inputs. Autofill never borrows a web origin from a different fill context; username hints are narrowed to login fields.
- **Dedicated Import screen** - a new **Import** entry in Settings and the drawer hosts separate **Contacts** (vCard), **Notes** and **Passwords** tabs with preview, duplicate handling and error reporting. ZIP password imports cap entry count and total expanded bytes; contact import reports write failures and keeps the selection; note import accepts opaque document names; CSV errors no longer echo possible data rows; importing contacts from an opened folder uses the new hub.
- **Voice memo player** - adds a mute/unmute button and a labelled volume slider with percentage readout, remembered per recording and applied from the first frame.
- Version 1.17.0 (versionCode 20).

## 1.16.0

- **App icon picker** - choose **Blue** (folder and lock, default) or **Dark** (black and grey)
  in **Appearance > App icon**. New adaptive vector icons with a monochrome layer; launcher
  aliases, shortcuts, the widget and disguises stay in sync.
- **Imports keep originals** - importing a photo no longer strips or rewrites EXIF; the original
  bytes are encrypted unchanged.
- **Metadata choices on share, export and open with** - photos and videos ask which details to
  leave out: photos (location/GPS, camera and device, date and time, editing app, other details)
  and videos (location/GPS, creation date, device and app, title and other tags). **Don't ask
  again** saves the choice; defaults live in **Security > Privacy > Sharing**, and the welcome
  guide asks once during setup.
- **Remove metadata from stored media** - item details and the overflow menu can strip selected
  categories from an existing encrypted photo or video. Photos are edited losslessly with
  orientation preserved; videos use an in-place MP4/MOV box editor that zero-fills removed
  metadata and header timestamps.
- **Encrypted tools** - PDF compress, extract, redact, merge and page rendering, plus video trim,
  compress and audio-track export, now read directly from the encrypted vault without a decrypted
  working copy.
- **Autofill fixes and approved associations** - browser autofill matches the visited website
  origin, detects fields across windows, can offer to save a submitted login, and supports
  user-approved app-to-site associations bound to the app's signing certificate. A locked vault
  offers a non-secret unlock action.
- **Video player** - pause/resume with the app lifecycle, event-driven position updates,
  fullscreen with portrait restore, brightness and volume controls, side gestures, audio focus
  and noisy-audio handling.
- **Backups carry settings** - new archives include portable settings (theme, true black, timers,
  sort, haptics, trash, generator options, network switch, folder-only home, auto-backup flags)
  and restore applies them; biometric unlock still has to be enrolled again.
- **More imports and folders** - import notes from TXT, Markdown, Google Keep Takeout JSON or
  simple JSON arrays; import contacts from vCard files; create a folder from the home + sheet and
  add items from inside an opened folder; choose a folder-only home layout.
- **Fixes** - long settings values no longer squash titles (for example **Import TOTP QR**), the
  add button stays inside the folder screen, and the orphaned old camera path and unused helpers
  were removed.
- **Security** - duress password verifiers are compared in constant time; wrong guesses through
  decoy, hidden and collection locks now count toward erase-after-attempts; a full wipe erases
  alternate vaults even when they were not loaded; pending main-vault attempts survive process
  death; Bouncy Castle updated to 1.87; unused code and resources removed; dependency review and
  Dependabot configuration added.
- **Toolchain** - Android Gradle Plugin 9.5.3 with built-in Kotlin, Gradle 9.9.4, Kotlin 2.5.0,
  Compose BOM 2026.12.00, compileSdk 37.1, CameraX 1.7 and Navigation 2.10.2.
- Version 1.16.0 (versionCode 19).

## 1.15.0

- **Welcome guide** — a four-step tour after onboarding: what Locker can do, a live theme
  picker, how security and privacy work, then the current release and a **Community & support**
  button. Skippable, and replayable from **General → Show welcome guide**.
- **Blue app icon** — the launcher icon is now a filled blue squircle with the white Locker
  shield. The shield is scaled into the adaptive-icon safe zone so launcher masks no longer clip
  its top or bottom.
- **Complete update notes** — the post-update screen lists every release between the last version
  you saw and this one, then opens the support page. The 1.14.0 gallery notes are reissued for
  anyone who updated through the build that had no catalogue entry.
- Version 1.15.0 (versionCode 18).

## 1.14.0

- **Private gallery** — a dedicated **Photos** destination with a date-grouped, square grid of
  encrypted thumbnails, an albums strip built from your collections, a Favourites view, and
  multi-select with albums and trash.
- **Timeline rail** — a slim draggable scrollbar on the right edge jumps through months and shows
  the month it lands on, so long libraries can be scrubbed instead of flicked.
- **Album cards** — one cover, the album name and the count below it, with no text over the photo.
- **Media details** — camera, lens, aperture, shutter, ISO, focal length, flash, GPS coordinates and
  altitude, plus video codec, bitrate, frame rate and audio. GPS is stored encrypted with the item
  and is still stripped from shared or exported copies.
- **Full-screen viewer** — swipe between photos, pinch or double-tap to zoom, pan while zoomed,
  swipe up for details (date, dimensions, size, duration, file name, albums), favourite, share,
  export a decrypted copy, or move to trash. Videos open in the encrypted player.
- **Capture-date timeline** — photo and video imports now read the real capture date from EXIF and
  media metadata before EXIF is stripped, so the timeline is correct. EXIF orientation is applied
  when decoding, so camera photos no longer open sideways.
- **Import feedback** — per-item progress while encrypting, up to 50 photos or videos per pick, and
  duplicates are detected by content hash and skipped instead of stored twice.
- **Photos in the item list** — photos and videos stay in **Photos** by default. **General →
  Gallery → Show photos in the item list** keeps them in sync with the home list and search.
- **Blur previews** — optional blur on gallery thumbnails until they are opened or revealed with
  the eye button.
- **Slideshow** — start from the gallery, pause and resume, cycle the interval, shuffle, and keep
  the screen on.
- **Recorder fix** — pausing a voice memo now freezes the waveform completely; the strip no longer
  keeps scrolling while the timer is stopped.
- **Top bar** — the encryption shortcut is a solid shield instead of an outline with a heart.
- Version 1.14.0 (versionCode 17).

## Unreleased — 1.13.0

- **Autofill:** the visited website is now read from any node in the assist structure, and a
  saved login is matched against that origin instead of the browser package name. A save prompt
  is also offered after a submitted login form.
- **Import notes:** the entry is available in **About → Data** and **Security → Data**.
- **Home layout:** the folder-only switch is under **General → Home layout**.
- **Video:** exiting fullscreen restores portrait instead of leaving the player sideways.
- Version 1.13.0 (versionCode 15).

## Unreleased — 1.12.0

Version **1.12.0** (versionCode **14**) on the release-candidate branch. No
1.12.0 release has been published. Automated results are recorded in
[docs/TESTING.md](docs/TESTING.md); no on-device verification for 1.12.0 has
been recorded.

### Added

- **Post-update "What's new"** — after an upgrade the app shows a short summary
  of highlights, improvements, bug fixes and security changes, followed by the
  community page. The version seen is stored locally so the flow runs once.
- **Community & Support page** — Telegram community, GitHub bug reports and
  feature requests, community discussion, source code, other projects and app
  sharing, reachable from **About**.
- **Update centre** — **About → Check for updates** can read the latest public
  GitHub release and download the signed APK when network access is enabled. A
  download is only offered when the remote version is strictly newer, so an
  older build is never installed as an "update". The APK is checked against the
  release SHA-256 before installation, behind a development warning.
- **Internet switch** — located in the navigation drawer, off by default; it
  controls update checks/downloads and cloud backup only.
- **Fresh-install restore from the welcome screen** — **Restore a vault** adopts
  the archive's original master key, so items and files stay decryptable without
  the old device, Keystore or biometrics. You choose a new vault password and
  receive a new recovery code, which must be confirmed; the original recovery
  code and paper shares are not in the backup.
- **Full, read-only archive verification** — `BackupArchive.verify()` and
  `BackupManager.verify()` authenticate every record, check the manifest,
  record ids/duplicates, item references and file sizes, validate the end
  checksum, and enforce resource limits. Available as **Verify backup**,
  **Verify any .locker backup** and **Verify latest snapshot**. Header-only
  `inspect()` is explicitly not verification.
- **Recoverable restore** — encrypted staging, a non-sensitive
  `RestoreJournal` (`staged` → `db_swapped` → `files_swapped` → `committed`),
  the old vault kept aside, and startup recovery that finishes or reverses an
  interrupted swap. Restore runs under a per-space mutex.
- **Backup & recovery status** — last successful backup, last full verification,
  size, destination and a generic error banner in **Backup & restore**.
- **Sample-only safety gates** — a demo vault with only sample data cannot store
  private items, import, share or use autofill, with a clear backup warning
  while the public demo password is in force. No data is auto-deleted.
- **Restore review** — after opening a `.locker` archive, the preview lists the
  items that will be added, replaced, or removed instead of showing counts only.
  The full list is shown in a review dialog before Merge or Replace is
  committed; merge never removes current items.
- **Themed icon** — Android 13+ monochrome adaptive icon
  (`ic_launcher_monochrome`) so Locker matches the system themed-icon treatment.
- **Download verification** — Obtainium setup and a plain "verify your download"
  guide with the permanent signing certificate SHA-256, plus the same
  fingerprint in `SECURITY.md`.

### Changed

- **Autofill matching is strict** — a saved website is offered only on an exact
  host or exact reverse-DNS package match. Package-tail, parent-domain and
  subdomain trust is removed, and no dataset is offered for an unverified or
  local destination. Locked collections and biometric-gated items remain
  excluded.
- **Automatic backups verify before trusting a snapshot** — every daily snapshot
  is fully verified, and only file names verified for this vault are eligible
  for retention deletion.
- **Documentation** — new recovery, backup-format, crypto, threat-model,
  security-review, privacy, testing and known-limitations guides under `docs/`.

### Fixed

- **Interrupted restores** — a crash or force-stop during a restore is finished
  or rolled back on the next launch instead of leaving a mix of old and new
  database/files. Fresh-install failures discard the partial state.
- **Failed guesses through alternate lock screens** are no longer free attempts
  against the real vault's erase-after-N rule (see Security).

### Security

- **Constant-time verifier comparisons** — duress/decoy and hidden password
  verifiers now use `MessageDigest.isEqual` rather than a short-circuiting
  comparison.
- **Failed-attempt accounting** — wrong guesses on the decoy, hidden and
  per-collection lock paths increment one synchronously committed counter,
  guarded by a mutex against concurrent guesses, with progressive backoff.
- **Dependabot** — weekly grouped Gradle and GitHub Actions dependency updates.
  Full-history Gitleaks and CI secret scanning were already present on main.

No independent audit or external penetration test is claimed; see
[docs/SECURITY-AUDIT.md](docs/SECURITY-AUDIT.md).

## 1.11.0

- **PDF tools** — from the PDF viewer: extract a page range into a new document, merge two vault PDFs, re-compress, or redact a page. Redaction is destructive by design: the page is re-rendered with black boxes burned in and the document is rebuilt, so the covered text is gone rather than hidden. Results are saved as new encrypted items; originals are never modified.
- **PDF text search** — imported PDFs are indexed on-device, and any PDF that was not (older imports, image-only scans) now has a **Make searchable** action in the viewer. Recognised text lives inside the encrypted item payload, so global search finds documents by their contents.
- **Skip silence in voice memos** — an optional toggle pauses the recorder during sustained quiet and resumes when you speak again, using separate pause/resume thresholds so breaths do not cause chattering.
- **Save a video's audio track** — videos gain an **Audio** action that lifts the audio stream into an M4A and saves it as a new vault item, without re-encoding.
- PDF merge/split/compress output is rasterised, so the result is larger and not selectable; this is the trade-off for redaction actually removing text.

## 1.10.0

- **Trial vault starter content** — a trial vault now opens with six clearly tagged `Sample` items (a welcome note, an example login, a Wi-Fi entry, two real-world things, and a note about collections) so the first screen is not empty.
- **First-run tour** — three short coach marks explain local-only encryption, the sample tag, and how to keep or delete the trial. Dismissing it is remembered.
- **Trial countdown and explicit delete** — the trial banner and lock screen show the days left in a 7-day window. When it ends nothing is deleted: the vault keeps every item and asks you to set a password or delete it. **Delete trial** removes only that trial vault, behind a typed confirmation.
- **Per-collection locks** — mark any collection as *Require unlock*. Its contents are withheld from the home list, search, smart folders, autofill, the widget, archive, trash, password health, and the tag manager until you unlock it with biometrics or your vault password. Unlocking lasts for the session only and is cleared on lock; locked collections show a lock badge and can be locked again from the collection screen.
- **Autofill no longer suggests unrelated logins** — when nothing matched the current app or website, the service used to offer five arbitrary secrets. It now returns nothing instead, and never offers items from a locked collection.

## 1.9.0

- **Temporary trial vault** — a first-run shortcut creates a vault with the public default password `Qwerty1234567`, skipping password and recovery setup for a quick look.
- **Persistent trial reminders** — a home banner, lock-screen badge, drawer notice, and Security warning stay visible until a real password is set.
- **One-tap conversion** — changing the vault password clears the trial state and keeps every item.
- **Generated vault password** — normal onboarding can generate, reveal, and copy a strong password before creating the vault.

## 1.8.0

- **Recovery shares** — split the numeric recovery code into three paper shares with a 2-of-3 threshold; any two reconstruct it.
- **Tamper detection** — a fingerprint of the encrypted database is recorded on lock and checked on unlock. A replaced or rolled-back `vault.db` raises an in-app warning (best-effort detection, not cryptographic prevention).
- **Hidden vault (travel mode)** — a separate encrypted space with its own keys, database, files, recovery key, and password, opened by entering its password on the lock screen.
- **Decoy realism** — the decoy is seeded with a more lived-in set of backdated notes, logins, and things, and its password can be changed independently inside the decoy.
- **Encrypted QR transfer** — send a text item to another device as a passphrase-protected QR image, decoded fully offline.

## 1.6.0

- **Item templates** for logins, Wi-Fi, bank accounts, insurance policies, ID/passport, and notes.
- **Previous versions** for secrets and notes: the last 10 encrypted snapshots can be restored; the current version is saved first.
- **Per-item biometric gate**: require a fresh fingerprint before a protected item's contents, copies, or attachments are shown. Protected items are excluded from autofill.
- **Import expansion**: Bitwarden JSON, Dashlane/ZIP CSV exports, and TOTP QR images (single `otpauth://` links and Google Authenticator migration QR codes).
- **Autofill polish**: better field and domain/package matching, and saving an autofilled password updates the matching login instead of creating a duplicate.
- **Photo redaction**: draw black boxes over a photo and save the result as a new encrypted item; the original is untouched.
- **Local diagnostics**: app-private crash log with build details and a text export through the system picker.
- **Release script** and this changelog.

## 1.5.0

- **Password history** for the previous 10 passwords per login.
- **Expiry dates** with Active / Expires soon / Expired badges and a password-health dashboard.
- **Tag manager** to rename, merge, or delete tags without deleting items.
- **Printable recovery-kit PDF** generated fully on-device.
- Shared five-group recovery-code formatting and Group 2 + Group 4 verification.
- **Unit-test CI** on GitHub Actions.

## 1.4.1

- Fixed the 1.4.0 onboarding blocker: numeric recovery keys now use five 5-digit groups and verify Group 2 + Group 4.
- Verified the 1.4.0 feature set end-to-end: duress/decoy vault, Notes and Calendar disguises, voice memo, document scanner, video trim, smart folders, and the new shield-and-keypad icon.

## 1.4.0

- Voice memos, document scanning to PDF, video as a first-class type with trim-in-place, smart folders, a share target, Quick Settings lock tile, and screen-off auto-lock.
- Onboarding recovery-code review, duress/decoy vault, launcher disguises, and the blue shield-and-keypad icon.

## 1.3.1

- Hotfix release for the 1.3.0 scanner and recorder crash paths.

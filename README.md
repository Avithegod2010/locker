<div align="center">

<h1>Locker</h1>

<p><strong>Your offline Android vault for passwords, notes, documents and photos.</strong></p>

<p><strong><a href="https://github.com/Avithegod2010/locker/releases/download/v1.17.0/Locker-1.17.0-release.apk">⬇️ Download APK v1.17.0</a></strong> · <a href="#quick-start">🚀 Quick start</a> · <a href="#whats-new-1-17-0">✨ What's new</a> · <a href="#backups-and-recovery">🗝️ Backups and recovery</a> · <a href="docs/verify-download.md">🔐 Verify your download</a> · <a href="SECURITY.md">🛡️ Security policy</a></p>

<picture>
  <source media="(prefers-reduced-motion: reduce)" srcset="locker-hero.png" />
  <img src="locker-hero.gif" width="820" alt="Locker’s blue keypad shield set into an illustrated vault door" />
</picture>

<sub>Android 8.0 or newer · On-device encryption · No account required · <a href="https://github.com/Avithegod2010/locker/releases/tag/v1.17.0">Release notes</a></sub>

</div>

<a name="quick-start"></a>

## 🚀 Quick start

1. Install the APK and create a vault password of at least 10 characters.
2. Save the recovery code somewhere you can reach if you lose access to the vault.
3. Add a login, note, file or photo. Enable biometric unlock or Android Autofill in **Security** if you want them.
4. Export an encrypted `.locker` backup. Keep a copy you can reach from another device.

> [!TIP]
> Open the trial vault to explore sample entries. Set your own password before adding personal data.

<a name="whats-new-1-17-0"></a>

## ✨ What's new in 1.17.0

> [!NOTE]
> 1.17.0 (versionCode 20) is the current release.

- **Restore that finishes** — restoring a fresh install from a backup now completes to your
  recovery key screen instead of jumping back to the welcome screen. Your items, collections and
  theme are kept, a committed or pre-existing vault is never discarded by a failed restore, and
  interrupted same-vault restores roll back both the database and the files together.
- **Chrome autofill guidance** — Chrome is detected across install channels and **Security >
  Privacy** shows whether Chrome is set to use Android autofill, with a shortcut to Chrome's
  Autofill services setting. Chrome compatibility mode is limited to versions that still support
  it, HTML username/password fields are classified from their attributes, and autofill never
  borrows a web origin from another fill context.
- **Dedicated Import screen** — **Import** in Settings and the drawer has separate **Contacts**,
  **Notes** and **Passwords** tabs with preview, duplicate handling and clear errors. ZIP
  password imports cap entry count and total expanded size, failed contact writes are reported
  without losing your selection, note import handles opaque document names, CSV errors never echo
  possible data rows, and importing contacts from a folder uses the new hub.
- **Voice memo volume** — the encrypted voice memo player has a mute/unmute button and a labelled
  volume slider with a percentage readout, remembered for each recording.
- Version 1.17.0 (versionCode 20).

<a name="whats-new-1-16-0"></a>

## ✨ Earlier: 1.16.0

> [!NOTE]
> 1.16.0 (versionCode 19) shipped before 1.17.0.

- **App icon picker** - choose **Blue** (folder and lock, the default) or **Dark** (black and
  grey) in **Appearance → App icon**. Disguises still take priority, and shortcuts and the widget
  follow the active icon.
- **Your metadata, your choice** - photos and videos are now imported unchanged, with their
  original metadata encrypted inside the vault item. When you share, export or open a photo or
  video in another app, a sheet lets you tick exactly which details to leave out (for example
  location/GPS, camera and device, date and time, editing app, other details; videos also have
  title and tags). **Don't ask again** remembers the choice for next time.
- **Privacy > Sharing** - set the default categories to remove for photos and videos, or turn
  **Ask every time** back on. The welcome guide asks once during setup whether to ask every time,
  remove all details, or keep details.
- **Remove metadata from existing items** - a photo or video already in the vault has a **Remove
  metadata** action in its menu and details that strips the selected categories from the stored
  encrypted copy. Photos keep their orientation; videos are edited in place without re-encoding.
- **Encrypted tools** - PDF compress, extract, redact, merge and page rendering, plus video trim,
  compress and audio-track export, now read directly from the encrypted vault instead of writing
  a decrypted working copy to the cache.
- **Autofill** - browsers match the visited website origin; user-approved app-to-site associations
  are bound to the app's signing certificate; a locked vault offers a non-secret unlock action.
- **More control** - brand-new video playback controls (fullscreen, brightness, volume, gesture
  controls), backups that carry portable settings such as your theme, note import from TXT,
  Markdown and Google Keep Takeout JSON, contact import from vCard, folders from the + sheet and
  inside opened folders, and a folder-only home layout.
- **Fixes and hardening** - long settings values no longer squash titles (**Import TOTP QR** wraps
  correctly), wrong guesses on decoy/hidden/collection locks count toward erase-after-attempts,
  verifiers are compared in constant time, and a full wipe covers unloaded alternate vaults.
- Version 1.16.0 (versionCode 19).

<a name="whats-new-1-15-0"></a>

## ✨ Earlier: 1.15.0

> [!NOTE]
> 1.15.0 (versionCode 18) shipped before 1.16.0.

- **Welcome guide** — after onboarding, a short four-step tour: what Locker can do, a live theme
  picker, how security and privacy work, then this release and a **Community & support** button.
  Skip it any time, or replay it from **General → Show welcome guide**.
- **Blue app icon** — a filled blue icon with the white Locker shield, sized to stay inside the
  adaptive-icon safe zone so launchers no longer clip it.
- **Full upgrade notes** — after an update, every release you skipped is shown before the support
  page, including the 1.14.0 gallery notes for anyone who came through the earlier build.

<a name="whats-new-1-14-0"></a>

## ✨ Earlier: 1.14.0

> [!NOTE]
> 1.14.0 (versionCode 17) shipped before 1.15.0.

- **Private gallery** — **Photos** in the drawer opens a Google-Photos-style grid of encrypted
  photos and videos, grouped by the month they were taken. Videos carry a duration badge.
- **Timeline rail** — drag the slim bar on the right edge to scrub through months; a small bubble
  shows the month you land on.
- **Albums** — simpler cards now: a single cover with the name and count underneath, plus a
  Favourites album. Long-press in the grid to select several items and add them to an album or move
  them to trash.
- **Richer details** — swipe up in the viewer for date, dimensions, size, duration, file name,
  albums, camera and lens, aperture, shutter, ISO, focal length, flash, GPS coordinates with
  altitude, and video codec, bitrate, frame rate and audio. GPS stays encrypted inside the item and
  is removed from shared or exported copies.
- **Full-screen viewer** — swipe between items, pinch or double-tap to zoom, pan while zoomed, and
  swipe up for details. From there you can favourite, share, export a decrypted copy, file it into
  an album, or move it to trash. Videos play in the encrypted player.
- **Correct timeline** — imports read the real capture date from EXIF and video metadata before the
  EXIF block is stripped, and camera orientation is applied when decoding, so photos open the
  right way up and old photos land in the right month.
- **Synced list, by choice** — photos and videos live in **Photos** by default. **General →
  Gallery → Show photos in the item list** lists them on Home and in search too. A second switch
  blurs gallery previews until they are opened or revealed.
- **Better import** — up to 50 items per pick, per-item encryption progress, and duplicate files
  are skipped by content hash instead of being stored twice.
- **Slideshow** — open it from the gallery, then pause, change the interval or shuffle; the screen
  stays awake.
- **Voice memo fix** — pausing now freezes the waveform instead of scrolling it, and the top-bar
  shield is a solid icon without the heart.

<a name="whats-new-1-12-0"></a>

## ✨ Earlier: 1.12.0

> [!NOTE]
> 1.12.0 (versionCode 14) shipped with recovery and reliability improvements.

- **Restore on a fresh install** — from the welcome screen, choose **Restore a
  vault**, verify a `.locker` archive with its backup password, then set a new
  vault password. The archive's original master key is adopted unchanged, so
  items and files stay readable without the original device, Keystore or
  biometrics. The restored vault gets a **new recovery code** that you must save
  and confirm; the original code and paper shares are not in the backup.
- **Full backup verification** — **Verify backup**, **Verify any .locker
  backup** and **Verify latest snapshot** now authenticate every record, check
  counts, references and file sizes, and validate the end checksum before an
  archive is trusted. A header-only preview is **not** verification.
- **Backup & recovery status** — the Backup & restore screen shows the last
  successful backup, last full verification, size and any generic error, plus a
  clear warning while a sample-only vault still uses the public demo password.
- **Sample-only safety** — a trial vault holding only sample data is marked
  **DEMO MODE · sample data only** and cannot store private items, import, share
  or use autofill until you set your own password. Nothing is auto-deleted, and
  backups made with the public password are flagged as unprotected.
- **Stricter autofill matching** — a saved website is only offered to an app on
  an exact host or exact reverse-DNS package match. Package-tail, parent-domain
  and subdomain shortcuts are gone, and no dataset is offered for an unverified
  association.
- **What's new after an update** — after each upgrade, Locker shows a short,
  readable summary of new features, improvements, fixes and security changes.
- **Community & Support** — a dedicated page with the
  [Telegram community](https://t.me/avithegod_github), bug reports, feature
  suggestions, the source code and ways to support the project.
- **Update centre** — **About → Check for updates** reads the latest public
  GitHub release and downloads the signed APK in-app when the drawer's Internet
  switch is on. Downloads are offered only for strictly newer versions, and the
  APK's SHA-256 is checked before the installer opens. Network access is off by
  default.

Details: [recovery](docs/RECOVERY.md) · [backup format](docs/BACKUP-FORMAT.md) ·
[crypto](docs/CRYPTO-SPEC.md) · [threat model](docs/THREAT-MODEL.md) ·
[known limitations](docs/KNOWN-LIMITATIONS.md) · [privacy](PRIVACY.md)

<a name="verify-download"></a>

## 🔐 Install and verify your download

The APK is published on **GitHub Releases** and can be kept up to date with
**[Obtainium](https://github.com/ImranR98/Obtainium)**. Add the repository URL
`https://github.com/Avithegod2010/locker` as a GitHub source and filter for
`Locker-.*-release\.apk`; Obtainium reads the same signed asset as the release
page. No account or Play Store is involved.

Every release is signed with the same permanent certificate:

| Check | Value |
| --- | --- |
| Application ID | `app.locker.vault` |
| Signing certificate SHA-256 | `96fb04402dbea1109402e6755e1b1187f393d632f0835d4a790b0ad083420867` |
| SHA-256, colon form | `96:FB:04:40:2D:BE:A1:10:94:02:E6:75:5E:1B:11:87:F3:93:D6:32:F0:83:5D:4A:79:0B:0A:D0:83:42:08:67` |

Compare the fingerprint with `apksigner verify --print-certs` before installing
an APK you did not build yourself, and compare the APK's SHA-256 with the value
in the release notes. Android will also refuse to update an installed Locker
with an APK signed by a different key, so a bad download cannot overwrite your
vault.

**[Full install, Obtainium, and verification guide →](docs/verify-download.md)**

<a name="features"></a>

## ✨ Features

| 🔑 Passwords | 📁 Files and notes | 🗝️ Backup and restore |
| --- | --- | --- |
| Generate passwords, fill saved logins, keep one-time codes and import entries from other password managers. | Scan documents to PDF, capture photos and voice memos, and find items with tags and search. | Export an encrypted backup, fully verify it, then merge, replace, or restore on a fresh install. |

<details>
<summary>See all features</summary>

- **Five vault types** — Secret (passwords), Note, Thing (real-world item), File, and Photo.
- **Welcome guide** — a first-run tour of features, a live theme picker, privacy design and the current release, with a support page. Skippable and replayable from **General**.
- **Temporary trial vault** — try Locker with sample items before setting up your own vault. Set a private password before adding personal data.
- **Generated vault password** — during normal onboarding, generate a strong password, reveal it, and copy it before creating the vault.
- **Strong encryption at rest** — every payload and file is authenticated and encrypted. Plaintext is never written to the vault database or vault file directory.
- **Numeric recovery code** — 24 random digits plus a check digit that catches typos, independently wrapping the vault key. Older Base32 recovery keys still unlock the same vault, and the code can be rotated from Security. Onboarding and the Security dialog share the same five-group formatting, and you can save a printable one-page **recovery kit PDF** with the key and step-by-step instructions. **Recovery shares** split the code into three paper shares; any two reconstruct it.
- **Hidden vault (travel mode)** — set a separate hidden password and enter it at the lock screen to open an independent encrypted vault with its own keys, database, files, recovery key, and items. The real vault stays locked and untouched.
- **Tamper detection** — the encrypted database's fingerprint is recorded on a clean lock and checked on the next unlock; a replaced or rolled-back `vault.db` raises a warning (best-effort, not cryptographic prevention).
- **Encrypted QR transfer** — export a text item as a passphrase-protected QR image and import it on another device, with no network involved. Large files use the encrypted `.locker` backup instead.
- **Backup and restore** — create one encrypted `.locker` archive, preview it, review the items that will be added, replaced, or removed, then merge or replace. Whole-archive integrity is verified before anything is changed. On a fresh install, **Restore a vault** from the welcome screen adopts the archive's original key so items and files remain readable, and issues a new recovery code.
- **Biometric unlock** — hardware-backed Android Keystore key that requires a fresh authentication, running in a dedicated secure activity.
- **Vault password changes** — re-wraps the vault key without touching any items; Argon2id parameters auto-upgrade on unlock.
- **Passwords** — TOTP codes, custom fields, password health, offline audit, a configurable generator (length, digits, symbols, look-alike filter), tags, and website fields.
- **Password history** — the previous 10 passwords for each login are kept encrypted with the item. You can reveal, copy, or restore an old password from the item screen; restoring pushes the current password into history.
- **Previous versions** — secrets and notes keep their last 10 encrypted title/notes/login snapshots. Restore an earlier version from the item screen; the current version is saved first so you can switch back.
- **Item templates** — start a login, Wi-Fi network, bank account, insurance policy, ID/passport, or note from a structured template. Custom fields stay editable, and you can attach photos to any item.
- **Per-item biometric gate** — require a fresh fingerprint before a protected secret, note, or file shows its contents, allows copies, or opens attachments. Protected items are deliberately excluded from autofill.
- **Expiry dates and dashboard** — give a secret or thing an optional expiry date (passports, insurance, cards, renewals). The item shows an Active / Expires soon / Expired card, and **Password health** lists everything expired or expiring within 30 days.
- **Tag manager** — rename a tag everywhere from the drawer, merge it into an existing tag by renaming, or delete it from all items without touching the items themselves.
- **Password-manager import** — offline import from Bitwarden (CSV and JSON), 1Password (CSV and .1pux), KeePass XML, LastPass, KeePassXC, Dashlane/ZIP CSV, Chrome/Edge, Firefox, Samsung Internet, and other CSV exports. You preview every row (with automatic duplicate detection) and choose what to import; folders that match an existing collection are filed there automatically, and TOTP secrets and notes come along. **Import TOTP QR** reads a single `otpauth://` link or a Google Authenticator migration QR from a screenshot or photo.
- **Notes import** - offline preview-first import of `.txt`, `.md`/`.markdown`, Google Keep Takeout JSON and simple JSON arrays, with duplicate skipping and an optional destination folder.
- **App icon** - choose **Blue** (folder and lock, default) or **Dark** (black and grey) in **Appearance > App icon**. Both are adaptive vector icons with a monochrome layer, and launcher disguises still take priority.
- **Launcher disguise** - show the app as Calculator, Calendar, or Notes on the home screen. All three are usable: Calculator is a working calculator (enter the passcode and press `=`), Notes is a working notepad, and Calendar is a real month view — long-press the title in Notes or Calendar to enter the passcode. Your vault password is still required afterwards. Only one icon is shown at a time; if your launcher caches the old icon, use **Refresh launcher icon** in Security. Shortcuts and the home-screen widget follow the active alias.
- **Duress password (non-destructive)** — an optional second password that opens a separate decoy vault with its own keys, database, and files. Your real vault stays encrypted and untouched, and your normal password still opens it. Resetting the duress password rebuilds the decoy with fresh example entries.
- **In-app video recording** — the secure camera has Photo and Video modes, records MP4 with optional audio (microphone permission is requested on first video use), and saves the clip straight into the encrypted vault with no gallery copy. Videos get encrypted thumbnails, resume where you left off, remember playback speed, can be trimmed in place with an automatic “(original)” copy kept in the vault, can export their audio track as an M4A vault item, and can be re-encoded on-device to a 720p or 480p copy.
- **Voice memos** — record encrypted audio notes with a live waveform, pause and resume mid-recording, optionally skip silence automatically, then play them back with a waveform scrubber and 0.5×–2× speed.
- **Document scanner** — capture several pages, straighten the detected page without manual corner dragging, optionally auto-capture once the page is steady, reorder pages, and save one encrypted PDF straight into the vault.
- **PDF tools** - extract a page range, merge two vault PDFs, compress, or redact a page. Redaction rebuilds the page with the covered text burned out, and every result is a new encrypted item while the original stays untouched. Output pages are raster images, so PDF tools trade selectable text for guaranteed removal. PDF and media tools read their inputs directly from the encrypted vault without writing a decrypted working copy to the cache.
- **PDF text search** — documents are indexed on-device at import, and the viewer can index an older or image-only PDF on demand. The recognised text is stored encrypted, so search finds documents by their contents.
- **Media** — a private gallery of encrypted photos and videos with month grouping, albums from
  collections, a pager viewer with pinch zoom and a swipe-up details sheet, plus multi-select photo
  and video import, encrypted video playback, a secure in-app camera, PDF viewer, OCR search,
  rotation, draw-and-save photo redaction, and a slideshow. Photos and videos are imported
  unchanged with their original metadata encrypted inside the item. When sharing, exporting or
  opening media in another app, choose which categories to remove (location/GPS, camera and
  device, date and time, editing app, other details; videos also title and tags), or save
  defaults in **Security > Privacy > Sharing**. Existing photos and videos have a **Remove
  metadata** action that strips selected categories from the stored copy. Photos keep their
  orientation; videos are edited in place without re-encoding.
- **Local diagnostics** — an app-private crash log with build details, visible under **About → Diagnostics** and exportable as a plain text file through the system picker. Diagnostics itself never sends anything; network access is off by default and used only for updates and backups you start.
- **Nested collections and smart folders** — collections can contain subcollections; any search (`type:secret tag:bank`) can be saved as a smart folder, renamed, given an icon, and pinned to Home.
- **Daily automatic backups** — optional encrypted `.locker` snapshots into a folder you choose, at most once a day after a password unlock, rotating the last N archives. Every automatic snapshot is read back and verified before it replaces the previous one, and **Verify latest snapshot** runs a restore drill without touching the vault. Fully offline.
- **Quick-capture widget actions** — the home-screen widget can open a new note or the camera, and lock the vault.
- **Collections, tags, Important, and Archive** — group items, cut across collections with tags, bulk-select, and hide things without deleting them.
- **Per-collection locks** — mark a collection as *Require unlock*. Its items are withheld from home, search, smart folders, autofill, archive, trash, password health, the tag manager, and the widget until you confirm with biometrics or your vault password. Unlocking lasts only for the current session, is cleared on lock, and can be undone with the lock button inside the collection. Child collections inherit the lock.
- **Search and filters** — search across titles, usernames, notes, locations, filenames, OCR text, tags, custom fields, types, and collections; supports `type:`, `tag:`, `before:`, and `after:`.
- **Share target and open-with** — send files, photos, videos, PDFs, or text to Locker from any app, or open supported files directly.
- **Autofill** - fill saved logins in other apps while the vault is unlocked. In browsers Locker matches the visited website origin; native apps match only an exact host, exact reverse-DNS package, or an association you explicitly approved that is bound to the app's signing certificate. No dataset is offered for an unverified association, and a locked vault offers a non-secret unlock action first. Saving an autofilled password updates the matching login instead of creating a duplicate.
- **Quick Settings tile, shortcuts, and a home-screen widget** — lock instantly, jump to a new note or secret, or open/lock from the launcher.
- **Haptics** — subtle tactile feedback on cards, chips, and primary actions, with a toggle in Appearance.
- **Files** — import any document, open it after decryption, share a temporary decrypted copy (with warning), or export it through the system file picker.
- **Legacy** — encrypted emergency contacts and notes for people you trust.
- **Trash** — soft delete, restore, delete forever, and optional automatic purge after 30 days.
- **Security controls** — auto-lock, screen-off lock, screenshot protection, screen-recording and external-display locks, secure sensitive screens, clipboard timeout, optional erase-after-failed-attempts, and a typed-confirmation vault wipe. A short hint under **Prevent screenshots** explains the Samsung One UI keyboard fade that affects protected apps while typing. Rooted or test-build devices show a warning because screenshot and Keystore guarantees are weaker there.
- **Appearance** — dark, light, or system theme, eight accent palettes, an optional pure-black OLED background, and an optional wallpaper-based Material You colour scheme.
- **Encrypted local profile** — name/label are stored inside the vault, not in system preferences.

</details>

<a name="backups-and-recovery"></a>

## 🗝️ Backups and recovery

| If you want to… | Use |
| --- | --- |
| Recover access to this vault after forgetting the password | The saved **recovery code** |
| Move your vault to another device or reinstall | **Restore a vault** from the welcome screen with an encrypted **.locker backup** and its password; then save the new recovery code |
| Merge or replace in a vault that already exists | **Settings → Backup & restore**, after a full verification |
| Check an automatic backup | **Verify latest snapshot** — a full read-only check that does not modify the vault |

<a name="security-design"></a>

## 🛡️ Security design

Locker encrypts vault items and files on-device. Network access is **off by default**; when you enable it, it is used only for update checks/downloads and for cloud backup through the system folder picker. Vault contents and credentials are never uploaded. See the [security policy](SECURITY.md) and [privacy policy](PRIVACY.md).

> [!IMPORTANT]
> Save your recovery code outside the vault. If you lose both your password and your recovery code, you lose access to the vault.

<details>
<summary>Encryption and storage details</summary>

| Layer | Implementation |
| --- | --- |
| Vault master key | 256-bit random value generated with `SecureRandom`; only in memory while unlocked; defensive copies are used for in-flight writes and wiped afterwards |
| Password KDF | Argon2id, 96 MiB memory, 4 iterations, 4 lanes, 16-byte random salt; minimum 10-character password; older v1 vaults upgrade automatically |
| Backup format | `.locker` archive with Argon2id-derived backup key, wrapped master key, authenticated manifest, chunked AES-256-GCM records, and a whole-archive hash |
| Master key wrapping | AES-256-GCM, authenticated AAD, fresh nonce |
| Recovery key | 24 random digits + SHA-256 check digit (legacy 32-byte Crockford Base32 keys remain valid), stretched with Argon2id; an encrypted display copy is kept for retrieval while unlocked |
| Duress password | A separate vault space with its own wrapped keys, database, and encrypted files; the dispatcher unlocks the decoy while the real vault remains encrypted and reachable with the normal password. Failed decoy attempts use a decoy-only counter and cannot trigger the real vault's erase-after-N rule |
| Hidden vault | A second independent vault space with its own keys, database, files, and recovery key, opened by its own password at the lock screen |
| Recovery shares | Shamir 2-of-3 over GF(256) of the 25-digit recovery code; shares carry an index and checksum and are never stored by the app |
| Tamper evidence | SHA-256 fingerprint of the encrypted database stored after a clean lock and compared on unlock |
| Collection locks | A `requireLock` flag inside each collection's encrypted payload; unlocked ids live in memory only and are cleared when the vault locks |
| QR transfer | AES-256-GCM under an Argon2id-derived one-time passphrase; the payload contains no plaintext |
| Automatic backups | Encrypted `.locker` archives written to a user-picked SAF folder; the vault password copy used for the snapshot is held only for the length of the backup and wiped afterwards |
| Launcher disguise | Activity aliases and `PackageManager` component states; the vault password is always required |
| Item payloads | JSON encrypted with AES-256-GCM; AAD binds item id and type |
| File bodies | 128 KiB AES-256-GCM chunks, random per-file key, random 8-byte nonce prefix + 32-bit chunk counter, AAD binds file id / chunk index / file-vs-thumbnail; whole-file size and SHA-256 are verified after decryption |
| File keys | Wrapped by the vault master key with AES-256-GCM and store-bound AAD |
| Thumbnails | Encrypted with the file key |
| Profile | Encrypted in the vault database |
| Biometrics | AES-256-GCM key in Android Keystore, `setUserAuthenticationRequired(true)`, confirmation required, invalidated by new biometric enrollment |
| Database | SQLite stores only ids, item types, timestamps, and encrypted payload blobs |
| Diagnostics | Crash reports stay in an app-private file, capped in size, removable from **About → Diagnostics** |
| Backups | Android backup and device transfer are disabled |
| Network | `INTERNET` and `ACCESS_NETWORK_STATE` are declared but off by default; used only for update checks/downloads and backups you start; no account, sync or telemetry |

The 32-byte master key is zeroed when the vault locks. Long-running operations hold private copies, so a lock during a large import cannot corrupt the file key. Decrypted metadata is cleared from the in-memory repository, short-lived decrypted share/camera caches are cleared, and the thumbnail cache is evicted. Attempts are committed synchronously for the optional erase-after-failed-attempts feature.

### Losing access

There is no server and no password reset. If you lose both your password and your recovery key, the vault cannot be recovered. That is the trade-off for local-only, zero-knowledge storage.

</details>

<a name="build"></a>

## 🛠️ Build

<details>
<summary>Build, test and sign an Android APK</summary>

Requirements:

- JDK 17
- Android SDK 35 (compileSdk)
- Android Gradle Plugin 8.7.3 (downloaded by Gradle)
- Android 8.0 (API 26) or newer device

```powershell
# Windows
.\gradlew.bat :app:assembleDebug

# macOS / Linux
./gradlew :app:assembleDebug
```

If Gradle cannot find the Android SDK, set its path in your local `local.properties`.

Run the unit tests:

```powershell
.\gradlew.bat :app:testDebugUnitTest
```

The same command runs in GitHub Actions on every push and pull request (`.github/workflows/android.yml`), and the HTML report is uploaded as a build artifact.

Install the debug build:

```powershell
adb install -r app\build\outputs\apk\debug\app-debug.apk
```

### Release signing

A local release keystore was generated for this project:

- `keystore/locker-release.jks`
- `keystore.properties` (contains the store/key password)

Both are intentionally ignored by `.gitignore`. **Back them up somewhere safe**; every future update of the installed release app must be signed with this key. The signed APK is written to:

```
app/build/outputs/apk/release/app-release.apk
```

Build it with:

```powershell
.\gradlew.bat :app:assembleRelease
```

The release variant has `DEV_BUILD=false` and defaults screenshot protection to **on**.

The **1.3.1 hotfix, 1.4.0, 1.4.1, 1.5.0, 1.6.0, 1.8.0, and 1.9.0** are packaged with R8 disabled (`isMinifyEnabled = false`) because the build host repeatedly ran out of native memory under concurrent Gradle builds. Signing, behavior, and permissions are identical — the APK is simply larger and not obfuscated. Later releases will return to the minified configuration.

### Building the release in GitHub Actions

The release APK can be built on a GitHub runner (4 vCPU, 16 GB) instead of the dev machine, which avoids the local Gradle memory limits and takes a couple of minutes once the caches are warm.

`.github/workflows/release.yml` runs in two ways:

- **Tag push** (`v*`) — builds, signs, and publishes a GitHub release with the APK, its SHA-256, and the signing certificate fingerprint in the notes.
- **Manual run** (`Actions → Release APK → Run workflow`) — builds and uploads the APK as an artifact without publishing. Tick **R8** to produce a minified build for testing.

Required repository secrets:

| Secret | Value |
| --- | --- |
| `KEYSTORE_BASE64` | `base64 -w0 keystore/locker-release.jks` |
| `KEYSTORE_STORE_PASSWORD` | keystore store password |
| `KEY_ALIAS` | key alias |
| `KEY_KEY_PASSWORD` | key password |

The workflow refuses to publish a tagged release when the signing secrets are missing, so a tag can never produce an unsigned "release".

How it stays fast:

- Gradle dependencies, the wrapper, and the build cache are restored by `gradle/actions/setup-gradle`; the first run populates them, later runs reuse them.
- The release job builds only `:app:assembleRelease` — no `clean`, no debug variant, no duplicate packaging.
- Unit tests are **not** repeated here; `android.yml` already runs them on every push and pull request, so check that run is green before tagging.
- A newer run for the same tag cancels the older one.

R8 is still off by default for local builds. The CI workflow can opt in with `-PlockerMinifyRelease=true`, which roughly halves the download size; test a minified artifact on a device (unlock, OCR a PDF, play a video) before publishing one as a release.

### One-command release

`scripts/release.ps1` bumps `versionCode`/`versionName` when needed, runs the unit tests, builds the signed APK, computes its SHA-256, commits, tags, pushes, and publishes the GitHub release:

```powershell
.\scripts\release.ps1 -Version 1.6.0 -NotesFile "$env:TEMP\locker-notes-1.6.0.md"
```

Add `-DryRun` to stop after the build and hash, or `-SkipTests` when the tests already ran. The working tree must be clean before the script starts.

`BuildConfig.DEV_BUILD` is true only for debug builds. The screenshot-protection preference defaults to **on** in both debug and release; turn it off from Security when you need to capture screenshots during development.

</details>

<details>
<summary>Source layout, device checks and known limitations</summary>

### Project structure

```
app/src/main/java/app/locker/vault/
  core/                 Argon2/AES toolbox, recovery key, preferences, lock session
  data/                 SQLite wrapper, encrypted file store, repository, models
  ui/theme/             Material 3 colour schemes and Plus Jakarta Sans typography
  ui/components/        shared cards, fields, icons, search, biometric helper, thumbnail cache
  ui/navigation/        NavHost and routes
  ui/screens/           onboarding, lock, home, editor, detail, viewer, collections,
                        trash, legacy, settings
```

### Verified on device

> [!NOTE]
> The entries below describe earlier releases. The 1.12.0 restore, verification,
> sample-only and autofill changes have **not** yet been verified on a device.
> Check [docs/TESTING.md](docs/TESTING.md) for the current status.

The signed release build (version 1.6.0; R8 disabled because the build host hit native memory limits under concurrent builds) was installed with `adb install -r` on an Android 17 Samsung phone (SM-S942B) and exercised end-to-end with a temporary vault:

- fresh install → create vault → numeric recovery key shown in five 5-digit groups → Group 2 and Group 4 verified → onboarding completed; data survived a `-r` reinstall
- **Bank template** filled the title, notes, and structured bank/account fields
- editing a note created a **Previous versions** snapshot; restoring it returned the earlier text and kept the newer version in the list
- **per-item biometric gate** hid a protected secret behind a lock card; the Android prompt appeared, and cancelling returned to the locked card with the content still hidden
- **Bitwarden JSON** imported 2 logins and skipped the 1 non-login item; folder, TOTP, notes, and favourite state mapped correctly
- **Google Authenticator migration QR** imported the account and produced a live refreshing 6-digit code
- **photo redaction** saved a new item; the exported copy had a solid black box over the redacted line and the rest of the image unchanged, and the new item kept its PNG type
- **Diagnostics** showed the build/device details and exported a text file with no crash reports
- the temporary vault was erased afterwards; the app was left at onboarding

Unit tests pass for AES-256-GCM round-trip/tamper rejection, Argon2id determinism, SHA-256, RFC 6238 TOTP vectors, numeric recovery codes (including legacy Base32 keys), Shamir 2-of-3 recovery shares, CSV/Bitwarden/ZIP import parsing, Google Authenticator migration QR parsing, item-history retention, password-generator guarantees, the calculator engine, and the predictable-password detector.

Version **1.8.0** was installed over 1.6.0 and verified on the same phone:

- recovery shares generated on-device; shares 1 + 2 reconstructed the original key exactly
- hidden vault opened with its own password, kept a note separate from the real vault, and survived an independent password change plus a force-stop
- decoy opened with the richer backdated content; its changed password and the real password continued to open their respective vaults
- encrypted QR transfer exported a note as a PNG, then imported that image with its passphrase and created a matching item
- tamper detection produced no warning after clean locks or force-stops; the warning path itself was not adversarially simulated
- the temporary real vault, hidden vault, and decoy were erased afterwards, leaving the app at onboarding

Version **1.11.0** was installed over 1.9.0 (versionCode 13) and verified on the same phone:

- creating a trial vault produced the six `Sample` items, the three-step tour, and a `7 days left` banner
- the tour advanced and stayed dismissed; the lock screen showed `Temporary vault · 7 days left`
- a collection created with **Require unlock** showed `Locked`; moving a login into it removed the item from Home
- tapping its chip raised the biometric prompt with the collection name, and the password fallback unlocked it (`Private · 1 shown`)
- force-stopping the app and unlocking again hid the item once more, confirming the unlock is session-only
- importing a PDF produced an item with `Text searchable` already set, and **Compress** saved `sample (small)` as a second PDF while the original stayed untouched
- the voice recorder showed the **Skip silence** toggle
- the trial vault was then deleted through **Delete trial** with the typed confirmation, leaving the app at the welcome screen

Work landed after 1.11.0, verified on the same phone:

- scanner auto-capture stayed at `0 page(s)` on an empty scene after the detector was tightened, and the toggle reads `Auto-capture on`
- a 24.7 MB clip produced a **2.3 MB** `(480p)` copy that opens in the player, and the original video stayed untouched
- this also proved the fix for exports being cancelled when the screen sleeps: the transcode now runs on the app scope

Version **1.9.0** was verified on the same phone:

- created a trial vault from the welcome screen with the public default password
- the home banner, lock-screen badge, drawer notice, and Security banner all showed the reminder
- setting a permanent password cleared every reminder; the default password then failed and the new one unlocked the vault
- generated a strong password during normal onboarding, revealed and copied it, created the vault, and unlocked it with the generated password
- app data was cleared afterwards and the app left at the welcome screen

Version 1.3.x had previously been exercised on the same device for the calculator disguise, in-app video recording, voice memos, document scanning, password import, smart folders, and the icon set. Version 1.2.0 was exercised for the numeric recovery code, launcher disguises, accent themes, and true-black mode. Version 1.1.0 was exercised for vault creation, release-mode unlocking, recovery-key retrieval/rotation, encrypted notes and secrets with live TOTP, encrypted photo/video import and playback, `.locker` backup/merge/replace, and raw `vault.db` inspection proving that no plaintext item fields are stored.

### Known limitations / next steps

A consolidated list, including the 1.12.0 additions, is in
[docs/KNOWN-LIMITATIONS.md](docs/KNOWN-LIMITATIONS.md).

- Intentionally **local-only**; there is no cloud sync, account, or cross-device sharing.
- A fresh-install restore cannot recover the original recovery code; the restored vault gets a new one that must be confirmed. Header-only backup inspection is not full verification.
- No scheduled reminders and no Wear OS companion yet.
- Collections support nesting, saved searches, icons, Home pins, and per-collection locks; smart rules beyond saved queries are not implemented. A locked collection is withheld from lists and search until unlocked for the session, and child collections inherit the lock.
- Passkeys, animated or whole-vault QR transfer, manual CSV column remapping, 1Password JSON, live-camera QR scanning, and tablet two-pane layouts are not implemented yet. QR transfer is a static image and limited to text items; TOTP QR import reads an image through the system picker.
- PDF tools and video audio export re-rasterise or remux rather than transcode: PDF output loses its selectable text unless it is re-indexed, and there is no resolution/bitrate re-encode for video or audio.
- Scanner captures are straightened from an automatically detected page shape and can auto-capture when the page is steady and fills the frame without touching its edges; there is no manual four-corner adjustment.
- Videos can be re-encoded to a 720p or 480p copy in the vault; there is no custom resolution or bitrate control, and the copy is re-encoded on device, so it takes as long as the clip.
- The hidden vault is a separate encrypted space opened by its own lock-screen password, not a per-collection visibility flag. Items are not moved between the real and hidden spaces.
- Tamper detection is best-effort: it catches a replaced or rolled-back `vault.db` unless an attacker can also rewrite app-private preferences.
- Automatic backups are triggered on unlock (no WorkManager scheduling), run at most once a day, and only after a password unlock (not after a biometric-only unlock).
- Password history and expiry dates are stored per item; there are no push notifications or reminders for upcoming expiries — they appear in **Password health** when you open the app.
- The duress password opens a decoy vault; it does not erase the real vault. Deleting the duress password deletes the decoy only.
- Autofill is designed for the unlocked vault and does not yet offer inline suggestions or a per-fill biometric prompt; items marked **Require biometrics** and items in a locked collection are excluded from autofill. When nothing matches the current app or site, no dataset is offered.
- English UI only.
- Legacy is an encrypted emergency-contact/notes page; it does not automatically transmit anything to contacts.

### Fonts

Plus Jakarta Sans is bundled under the SIL Open Font License. The license text is in `app/src/main/assets/licenses/OFL-PlusJakartaSans.txt`.

</details>

## Project links

[Changelog](CHANGELOG.md) · [Security policy](SECURITY.md) · [Privacy](PRIVACY.md) · [Recovery](docs/RECOVERY.md) · [Testing](docs/TESTING.md) · [MIT license](LICENSE)

Built with Kotlin, Jetpack Compose and Material You. Inspired by [Ente Locker](https://ente.com/locker/).

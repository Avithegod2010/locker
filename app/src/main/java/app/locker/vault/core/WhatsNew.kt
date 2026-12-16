package app.locker.vault.core

/**
 * Release notes shown once after an upgrade. Entries are data, not UI code, so the flow can
 * reuse the same screen for future versions. The list is deliberately short and user-focused:
 * extensive technical detail stays in CHANGELOG.md and docs/.
 */
data class WhatsNewRelease(
    val versionName: String,
    val versionCode: Int,
    val title: String,
    val intro: String,
    val highlights: List<String>,
    val improvements: List<String>,
    val fixes: List<String>,
    val security: List<String>,
    /**
     * True when the notes were written after that release shipped (for example, 1.14.0 had no
     * catalogued entry when it was installed). Such a release is repeated once for the next
     * upgrade so nobody misses its changelog.
     */
    val reissued: Boolean = false
)

object WhatsNew {
    private val entries = listOf(
        WhatsNewRelease(
            versionName = "1.17.0",
            versionCode = 20,
            title = "Restore that finishes, Chrome autofill, and volume control",
            intro = "Locker 1.17 fixes restoring a vault from a backup, guides Chrome to use Android autofill, adds a dedicated Import screen, and gives voice memos an in-player volume control.",
            highlights = listOf(
                "Restoring a backup completes to your recovery key instead of jumping back to the welcome screen",
                "Your items, collections and theme are kept after a fresh-install restore",
                "Chrome autofill shows whether Chrome is using Android autofill and opens Chrome's Autofill services setting",
                "One Import screen in Settings and the drawer with separate Contacts, Notes and Passwords tabs",
                "Voice memos have a mute button and volume slider, remembered for each recording"
            ),
            improvements = listOf(
                "Contacts, notes and passwords preview before writing to the encrypted vault",
                "ZIP password imports cap the entry count and total expanded size",
                "Voice memo volume ignores invalid stored values and the slider exposes accessibility semantics"
            ),
            fixes = listOf(
                "A fresh-install restore can no longer roll back or discard a vault after it was committed",
                "Interrupted same-vault restores roll back both the database and files together",
                "Contacts import reports write failures instead of counting them as skipped and keeps your selection",
                "CSV import errors no longer echo possible data rows, and note import accepts files with opaque document names",
                "Importing contacts from an opened folder now opens the new Import hub"
            ),
            security = listOf(
                "Autofill never borrows a web origin from another fill context",
                "Chrome compatibility filtering is limited to versions that still support it"
            )
        ),
        WhatsNewRelease(
            versionName = "1.16.0",
            versionCode = 19,
            title = "Your icon, your metadata",
            intro = "Locker 1.16 lets you pick a blue or dark app icon and choose which photo and video details leave the vault. Imported originals now stay untouched, and the PDF and media tools read straight from the encrypted vault.",
            highlights = listOf(
                "Choose the Blue (default) or Dark app icon in Appearance > App icon",
                "Imported photos and videos stay unchanged; tick which details to leave out when you share, export or open them",
                "Save your sharing choices in Security > Privacy > Sharing, or answer once during setup",
                "Remove selected details from an existing vault photo or video"
            ),
            improvements = listOf(
                "Autofill matches the website you are visiting and supports app associations you approve for the app's signing certificate",
                "PDF and media tools work directly on the encrypted vault without a decrypted working copy",
                "Backups carry portable settings such as your theme, and restoring applies them",
                "Import notes from TXT, Markdown or Google Keep Takeout JSON; add contacts from vCard files; create folders from the + sheet and inside folders",
                "Folder-only home layout, plus fullscreen video with brightness and volume controls"
            ),
            fixes = listOf(
                "Long settings values no longer squash titles such as Import TOTP QR",
                "Video playback pauses with the app, returns to portrait after fullscreen and no longer freezes",
                "The add button now works inside an opened folder"
            ),
            security = listOf(
                "Wrong guesses on decoy, hidden and collection lock screens now count toward erase-after-attempts",
                "Password verifiers are compared in constant time, and a full wipe erases alternate vaults that were not loaded"
            )
        ),
        WhatsNewRelease(
            versionName = "1.15.0",
            versionCode = 18,
            title = "A guided start and a new look",
            intro = "Locker 1.15 adds a welcome guide, a blue filled app icon, and shows every change since your last update before the support page.",
            highlights = listOf(
                "New welcome guide: what you can do, choose a theme, see how privacy works, then what's new and support",
                "Blue filled launcher icon with the Locker shield centred inside the icon",
                "Updates now show every release you skipped, followed by the community & support page"
            ),
            improvements = listOf(
                "Show the welcome guide again at any time from General",
                "Media details cover camera, lens, aperture, shutter, ISO, focal length, flash, GPS, altitude and video codec, bitrate, frame rate and audio",
                "The timeline rail, simpler album cards and richer details from the gallery release are included"
            ),
            fixes = listOf(
                "Upgrade notes no longer show only the newest release",
                "Long changelogs stay readable and scroll normally"
            ),
            security = listOf(
                "The welcome guide never shows vault contents and can be skipped",
                "GPS stays encrypted inside the item and is removed from shared or exported files"
            )
        ),
        WhatsNewRelease(
            versionName = "1.14.0",
            versionCode = 17,
            title = "Your private gallery",
            intro = "Photos and videos now live in their own encrypted gallery, with albums, a timeline rail and much richer details.",
            highlights = listOf(
                "Photos tab with a month-grouped grid, albums from collections and a Favourites album",
                "Full-screen viewer with pinch zoom, swiping between items and swipe-up details",
                "Timeline rail to scrub through months on long libraries",
                "Photos stay out of the item list by default; one switch keeps them in sync"
            ),
            improvements = listOf(
                "Imports read the real capture date and open photos the right way up",
                "Up to 50 items per pick, per-item progress and duplicate skipping",
                "Optional blurred previews and a slideshow with pause, interval and shuffle"
            ),
            fixes = listOf(
                "Pausing a voice memo now freezes the waveform completely",
                "The top-bar encryption shortcut is a solid shield"
            ),
            security = listOf(
                "The gallery respects per-collection locks and per-item biometric gates",
                "GPS is stored encrypted and stripped from shared or exported copies"
            ),
            reissued = true
        ),
        WhatsNewRelease(
            versionName = "1.13.1",
            versionCode = 16,
            title = "Switch apps without losing Locker",
            intro = "Locker now stays in the recent-apps list, so you can switch to a browser and come straight back.",
            highlights = listOf(
                "Locker appears in Recents again",
                "Screen previews stay blank thanks to screenshot protection"
            ),
            improvements = emptyList(),
            fixes = listOf(
                "Removed the manifest flag that hid the app from the recents switcher"
            ),
            security = emptyList()
        ),
        WhatsNewRelease(
            versionName = "1.13.0",
            versionCode = 15,
            title = "Autofill, video and folders",
            intro = "This update fixes the issues reported for autofill, video playback and finding the new import and folder options.",
            highlights = listOf(
                "Autofill now reads the website address from browsers and matches your saved sites",
                "New Import notes entry in both About and Security",
                "Folder-only home layout under General → Home layout"
            ),
            improvements = listOf(
                "Video fullscreen returns to portrait correctly",
                "Autofill can offer to save a login after you submit a form",
                "Browser and in-app forms are detected more reliably"
            ),
            fixes = listOf(
                "Autofill no longer compares a website with the browser's package name",
                "The website origin is read from any node, not only the first window",
                "Import notes and folder layout are visible in this build"
            ),
            security = listOf(
                "Locked collections and biometric-protected items stay excluded from autofill"
            )
        ),
        WhatsNewRelease(
            versionName = "1.12.0",
            versionCode = 14,
            title = "Recovery & reliability",
            intro = "This update focuses on getting your vault back when you need it, and on making backups you can actually trust.",
            highlights = listOf(
                "Restore a vault from the welcome screen after changing phone or reinstalling",
                "Full backup verification: every record is checked before you restore",
                "Restores are staged and recoverable if the app is interrupted"
            ),
            improvements = listOf(
                "Backup & recovery status shows your last backup, last verification and size",
                "Automatic snapshots are only trusted after a complete check",
                "Demo mode is now clearly marked and keeps sample data separate"
            ),
            fixes = listOf(
                "Restoring into a freshly created vault no longer fails on a master-key mismatch",
                "A damaged or truncated backup is reported instead of being partly restored",
                "Lock-screen guesses through the decoy and hidden vaults are counted correctly"
            ),
            security = listOf(
                "Password verifiers are compared in constant time",
                "Autofill uses strict domain matching and no longer guesses from package names",
                "Unverified app-to-website associations no longer receive credentials"
            )
        )
    )

    /**
     * Notes for a user moving from [previousVersionCode] to [currentVersionCode].
     * A fresh install (previous 0) shows nothing: there was no earlier version to update from.
     */
    fun forUpgrade(previousVersionCode: Int, currentVersionCode: Int): List<WhatsNewRelease> {
        if (previousVersionCode <= 0 || previousVersionCode >= currentVersionCode) return emptyList()
        return entries.filter { release ->
            release.versionCode in (previousVersionCode + 1)..currentVersionCode ||
                (release.reissued && release.versionCode == previousVersionCode)
        }.sortedBy { it.versionCode }
            .ifEmpty {
                listOf(
                    WhatsNewRelease(
                        versionName = "",
                        versionCode = currentVersionCode,
                        title = "What's new",
                        intro = "This update brings reliability and security improvements. Full details are in the changelog.",
                        highlights = emptyList(),
                        improvements = emptyList(),
                        fixes = emptyList(),
                        security = emptyList()
                    )
                )
            }
    }

    fun all(): List<WhatsNewRelease> = entries
}

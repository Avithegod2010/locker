# Locker — device, accessibility and behaviour matrix

Last updated: 2026-12-14.

**How to read this file:** `PASS` means the check was actually run on the build named below and
behaved correctly. `FAIL` includes the observed error. `UNTESTED` means it was not run; it is
never a guess or an inference from code.

## Build under test

| Item | Value |
| --- | --- |
| Version | 1.15.0 / versionCode 18 |
| Source | `feat/issue-19-beta`, commit `9a24a96` |
| Build | Public repo `release-candidate.yml` beta pipeline, run `49491216961` |
| APK | `Locker-1.15.0-rc.apk`, 59.25 MB |
| APK SHA-256 | `7f63bc6aeee3e9a9cf1b3a6eb06eaf3de695d1dd4756b0de8749de7e0150a029` |
| Signing certificate | `96fb04402dbea1109402e6755e1b1187f393d632f0835d4a790b0ad083420867` |
| Unit tests | Run `49491216961`: `:app:testDebugUnitTest` passed in the RC pipeline |

Previous build: `release.yml` run `49031485429`, commit `a1d3e6d`,
APK SHA-256 `03f923126d2ffb7cac7f32dfbc6388dee6bc958931d54c030ae400fa2bb27a7e`.

Nothing was tagged, released or published for this build.

## Devices available

| Device | Model | OS | API | Display | Role |
| --- | --- | --- | --- | --- | --- |
| SM-S942B | Samsung Galaxy S24 Ultra-class | Android 17 | 37 | 1080 × 2340, 480 dpi | Only connected device |

No emulator binary, system images or AVDs are installed on this machine, and no tablet or
second phone is available. Rows for other API levels are therefore untested, not "expected to work".

## Summary

| Area | Verified | Untested |
| --- | --- | --- |
| Install and signature | Yes | — |
| PDF viewer and tools | Yes (render, OCR searchable, compress, merge, extract, redact) | lock mid-tool, cache inspection |
| Video player | — | All rows (no video item in the test vault) |
| Recorder | — | All rows on this build |
| Autofill | — | All rows |
| Accessibility | — | All rows |

## Install and update

| Check | Environment | Result | Evidence |
| --- | --- | --- | --- |
| `adb install -r` over 1.15.0 | SM-S942B | PASS | Streamed install Success; versionName 1.15.0 |
| Certificate matches the permanent key | apksigner | PASS | `96fb…0867` |
| Vault survives the reinstall | SM-S942B | PASS | 38 items before; unlocked with the same password |

## PDF

| Check | Environment | Result | Evidence |
| --- | --- | --- | --- |
| Render from the encrypted proxy descriptor | SM-S942B, portrait | PASS | `Scan_20261207_184409` (32 MB), pages 1–2 rendered |
| OCR index / "Text searchable" | SM-S942B | PASS | Viewer showed the indexed text preview |
| Compress | SM-S942B | PASS | 32.0 MB → 4.1 MB, new item `… (small)` |
| Merge two encrypted PDFs | SM-S942B | PASS | 4.1 MB + 10.4 MB → 9.8 MB, `… (merged)` |
| Extract page range | SM-S942B | PASS | `1` → `… (pages)`; item count 38 → 39 |
| Redact a page | SM-S942B | PASS | box burned into page 1, all pages rebuilt, `… (redacted)` |
| No plaintext `cache/share` during tools | SM-S942B | UNTESTED | release APK is not debuggable; the decrypt call is gone in code |
| Lock the vault mid-tool | SM-S942B | UNTESTED | not run |
| Corrupt chunk fails cleanly | SM-S942B | UNTESTED | covered by JVM tests, not re-run on device |

## Issue #19 flows (1.15.0 RC)

| Check | Environment | Result | Evidence |
| --- | --- | --- | --- |
| Plus sheet shows Folder and Import contacts | SM-S942B, portrait | PASS | Both rows in Save to Locker |
| Import contacts from `.vcf` | SM-S942B | PASS | Two contacts created with phone/email/org/note |
| Create folder from plus button | SM-S942B | PASS | `Issue19Folder` created and opened |
| Add item from inside the folder | SM-S942B | PASS | `FolderNote` saved into `Issue19Folder` via the folder FAB |
| Theme restored from backup | SM-S942B | UNTESTED | unit-tested only |
| Autofill in a browser | SM-S942B | UNTESTED | unit-tested only |

## Video player

| Check | Environment | Result | Evidence |
| --- | --- | --- | --- |
| Open, play, pause, seek | — | UNTESTED | no video item in the test vault |
| Brightness and volume gestures | — | UNTESTED | same |
| Double-tap seek, horizontal scrub | — | UNTESTED | same |
| Subtitle and audio track selection | — | UNTESTED | same, and no sample with multiple tracks |
| Speed presets, fit/fill/zoom | — | UNTESTED | same |
| Control lock | — | UNTESTED | same |
| Fullscreen → portrait rotation | — | UNTESTED | same |
| Headphone unplug, screen lock during playback | — | UNTESTED | same |
| Position restore, replay at end | — | UNTESTED | same |

Blocked by a separate import problem: a generated 4 s MP4 selected through **Add to Locker → File**
shows the correct preview (`video/mp4`, 63.8 KB) but returns to the list without creating a visible
item in any collection or search. The import path is outside the Phase 7 tools and is not proven
related to them.

## Voice recorder

These were verified on earlier builds, but not on this one, so they are untested here.

| Check | Environment | Result | Evidence |
| --- | --- | --- | --- |
| Start, stop, pause, resume | — | UNTESTED | — |
| Recording continues with the screen off | — | UNTESTED | — |
| Notification actions | — | UNTESTED | — |
| Silence gate | — | UNTESTED | — |
| Preview from the encrypted item | — | UNTESTED | — |
| Rename, discard confirm, recovered memo | — | UNTESTED | — |
| Long memo waveform coverage | — | UNTESTED | — |
| 30 fps waveform on a low-end device | — | UNTESTED | no low-end device |

## Autofill

| Check | Environment | Result | Evidence |
| --- | --- | --- | --- |
| Dataset offered for a saved site in Chrome | — | UNTESTED | — |
| Fill username/password | — | UNTESTED | — |
| No dataset when nothing matches | — | UNTESTED | — |
| Biometric gate for a protected item | — | UNTESTED | — |

## Accessibility

| Check | Environment | Result | Evidence |
| --- | --- | --- | --- |
| TalkBack: player controls | — | UNTESTED | — |
| TalkBack: recorder settings and review card | — | UNTESTED | — |
| TalkBack: PDF tools and save/discard | — | UNTESTED | — |
| Font scale 1.3 and 2.0, no clipping | — | UNTESTED | — |
| Light and dark × each accent | — | UNTESTED | — |
| 48 dp touch targets | — | UNTESTED | — |

## Platform and form-factor coverage

| Row | Result | Why |
| --- | --- | --- |
| API 26 / Android 8 | UNTESTED | no image or device |
| API 29 / Android 10 | UNTESTED | no image or device |
| API 31 / Android 12 | UNTESTED | no image or device |
| API 34 / Android 14 | UNTESTED | no image or device |
| API 35 / Android 15 | UNTESTED | no image or device |
| API 36 / Android 16 | UNTESTED | no image or device |
| API 37 / Android 17 | Partial | only the rows above were run |
| Tablet / large screen | UNTESTED | no device or image |
| DeX / external display | UNTESTED | available on this phone, not exercised in this pass |
| Low-end device | UNTESTED | only a flagship is available |
| Portrait / landscape | Partial | PDF viewer in portrait only; player and recorder not rotated |

## What cannot be verified here

- Multiple API levels: the host has no emulator binary, system images or AVDs, and creating them
  needs a multi-GB download and approval.
- Tablets, a low-end phone and a second physical device: none are connected.
- Player and recorder rows: the vault has no video, and the MP4 import described above does not
  persist; the recorder was not re-run on this build.
- Cache inspection: the installed APK is a release build, so `run-as` cannot read app-private
  storage. The phase 7 claim that no plaintext input is written is code-verified and covered by
  JVM reader tests, not device-inspected.

## Evidence locations

- Cloud run: `https://github.com/Avithegod2010/locker/actions/runs/49031485429`
- On-device UI dumps used for the PDF rows: `/sdcard/d10.xml` (the four tool outputs) and the
  earlier `/sdcard/p*.xml` / `/sdcard/e*.xml` dumps on the SM-S942B.
- Phase 7 implementation notes: `docs/PHASE-7-ENCRYPTED-TOOLS.md`.

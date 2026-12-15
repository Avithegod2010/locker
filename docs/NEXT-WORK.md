# Locker — next work package (phases 6–8)

> **Plan status (2026-12-07):** the detailed, file-level plan is in
> [`docs/PHASE-6-8-PLAN.md`](PHASE-6-8-PLAN.md). Nothing from it has been implemented yet; the
> two benchmark dependencies and the photo corpus are pending maintainer approval.

This file is the handoff for the next session. Read `AGENTS.md` first. The current branch is
`feat/secure-media-upgrade` at `c7b9513` (or newer). The app now streams encrypted video,
audio and PDFs, has a Compose Media3 player, a 30 fps studio waveform and an app-scoped
recorder. Version is still 1.13.1 / code 16; nothing has been pushed or released.

## Non-negotiable rules for the next session

- **Android builds are cloud-only.** Use `cloud-apk` (`~/.config/opencode/scripts/cloud-apk/`)
  with `Avithegod2010/APK-Builder`. Never run Gradle, `gradlew`, `assembleDebug`,
  `bundleRelease` or a local EAS build. Do not fall back to local compilation if a cloud build
  fails — diagnose and report.
- Signing: `cloud-apk build --kind release-apk-signed --signing-profile locker` now works; the
  builder has both `tvtools` and `locker` profiles. Never print or commit a keystore/password.
- The client sends `source.snapshot`; the builder accepts it. Use `--snapshot` for uncommitted
  work. The `.gitleaks.toml` file trips the snapshot secret scan (it contains regexes), so the
  reviewed override is `--allow-secrets`.
- Do not publish, tag, merge or bump the version without explicit maintainer approval.
- Every new third-party library must be >300 GitHub stars, permissive (MIT/Apache/BSD),
  maintained within 24 months, offline, and work with minSdk 26 / compileSdk 35.
- Preserve MIT, encryption, no telemetry/Firebase/accounts, and the encrypted `content://`
  model. Never add plaintext internal caches.
- Test on a real device; never claim a device pass from compilation alone.

---

## Phase 6 — OpenCV scanner benchmark and Tesseract OCR benchmark

### 6A. OpenCV document detection

Goal: decide with measurements whether OpenCV replaces the current `PageQuadDetector` /
`DocumentScan` pipeline, not to rewrite the scanner UI.

Current state:
- CameraX + a hand-written PageQuadDetector; unit tests in `PageQuadTest`.
- Scanner screen: `ui/screens/scanner/DocumentScannerScreen.kt`.
- No OpenCV dependency.

Protocol:
1. Collect 25–40 real document photos: white paper, receipts, low light, shadow, angled
   (>30°), coloured background, creased page, partial page, text-heavy and image-heavy.
2. Build an **experimental** branch/variant that uses OpenCV only for edge/quad detection
   (keep the existing crop/warp/UI). Do not ship it if the benchmark fails.
3. Measure per image: corner accuracy (mean px error against manually marked corners), success
   rate (quad found within tolerance), detection time (ms), peak native memory, APK size delta
   per ABI, and 16 KiB page compatibility.
4. Same protocol for the existing detector.
5. Decide ADOPT / REJECT / DEFER with a table in `docs/SCANNER-OCR-BENCHMARK.md`.

OpenCV build constraints:
- `org.opencv:opencv` pulls large native libs. Measure the release APK with ABI splits and
  without. If the size delta is unacceptable, reject even if accuracy improves.
- Verify 16 KiB page-size compatibility of the native `.so` files.
- Build on the cloud builder; install the experimental APK on the SM-S942B (or emulator only
  for smoke tests, labelled as such).

### 6B. Tesseract OCR

Goal: a fully open-source OCR path to replace bundled ML Kit, or a documented decision to keep
ML Kit.

Current state:
- `core/Ocr.kt` uses bundled ML Kit `text-recognition` (offline, but closed source).
- OCR text is stored inside the encrypted item payload; PDF indexing uses a proxy FD.

Protocol:
1. Build an experimental variant with `cz.adaptech.tesseract4android:tesseract4android` and
   `tessdata_fast` for English, Hindi and Russian.
2. Use the same sample set: printed English, Hindi, Russian, receipts, screenshots, low light,
   angled pages, multi-column pages.
3. Measure character/word accuracy (normalised edit distance or CER/WER against ground truth),
   processing time per page, peak memory, APK size and language-data size.
4. Compare against the current ML Kit results gathered from the identical samples.
5. Only migrate if accuracy is acceptable for search indexing and the APK/licence story is
   better. Otherwise document the gap and propose a separate fully-FOSS build variant.

Acceptance:
- `docs/SCANNER-OCR-BENCHMARK.md` with tables, methodology, raw sample list, exact artifact
  versions, build IDs and a clear recommendation.
- No production dependency added before the numbers exist.
- If adopted: encrypted indexing still works and no model is downloaded at runtime.

---

## Phase 7 — Remove the remaining internal plaintext paths

Current explicit plaintext paths:
1. `PdfTools` (extract/merge/compress/redact) takes `File` sources; the viewer decrypts on
   demand into `cache/share` before opening the tools.
2. Video trim (`Mp4Trimmer`), compress (`VideoTranscode`) and audio export (`MediaExport`) take
   a decrypted `File`.
3. Share/Export writes a short-lived decrypted copy for another app. This is an explicit export
   and may stay, but must remain clearly separated.

Goal: internal processing should read through `EncryptedFileReader` / the proxy
`ParcelFileDescriptor` instead of a plaintext file.

Design questions to answer:
- `MediaExtractor` accepts a `FileDescriptor`; `MediaMuxer` writes to a path/FD. Can trim read
  through the proxy FD and write to an output that is encrypted immediately?
- `PdfRenderer` already works through the proxy FD. Can `PdfDocument`/`PdfTools` be refactored
  to accept a `ParcelFileDescriptor` or an `EncryptedFileReader`?
- For outputs, the result must be imported into the vault and the temporary output deleted.
  Define whether output temp files are acceptable (they are new content, not vault content).
- Session revocation: a tool holding a reader must fail when the vault locks.
- Large files: bounded memory, no whole-file buffering.

Acceptance:
- A written design + code for at least PDF tools and one media tool (prefer trim), with tests:
  corrupted chunks fail, lock mid-operation fails, output matches the plaintext control.
- A clear statement of which paths still need a file and why.
- No claim of "disk-free" unless verified.

---

## Phase 8 — Device, accessibility and matrix verification

Goal: replace "implemented" with "verified" for the player/recorder surfaces.

Checklist:
- Android 8/API 26, 10, 12, 14, 15, 16. At minimum API 26 and API 35/36.
- Phones and tablets; portrait and landscape; DeX/external display if available.
- TalkBack: player controls, tabs, recorder settings, review card, save/discard.
- Large font scale (1.3 / 2.0): no clipped timer, controls or review card.
- Light and dark theme with each accent (especially lime/amber contrast).
- Video: brightness gesture magnitude, double-tap seek, horizontal scrub, subtitle/audio
  tracks, speed, fit/fill/zoom, control lock, fullscreen → portrait, headphone unplug, lock
  during playback, position restore, replay-at-end.
- Recorder: start/stop, pause/resume, screen-off, notification actions, silence gate,
  low-storage stop, preview playback, rename, discard confirm, recovered memo, long memo
  waveform coverage, 30 fps smoothness on a low-end device.
- PDF: render via proxy FD, OCR index, tools, redaction verification.
- Autofill in a real browser with the vault unlocked.

Deliverable:
- `docs/DEVICE-MATRIX.md` with pass/fail/untested per row, device/OS, build SHA, and evidence
  (screen recording or logcat). Anything not run must say **untested**, never "works".

---

## Priorities

1. Phase 6A scanner benchmark (largest user-visible gain).
2. Phase 6B OCR benchmark.
3. Phase 7 PDF tools + trim streaming.
4. Phase 8 matrix/accessibility.

Do not bundle all four into one change. Land each with its own cloud build, test evidence and
commit. Do not bump the version or publish.

---

## Prompt for the next session

```text
You are continuing Locker, an offline Android vault in this repository.
Read AGENTS.md and docs/NEXT-WORK.md before touching code.

Current state: branch feat/secure-media-upgrade at c7b9513 (or newer). Video/audio/PDF stream
from the encrypted vault; no plaintext internal caches for viewing. The media screens use a
studio dark design with the user's accent, a 30 fps bar waveform, a Compose Media3 player, and
an app-scoped voice recorder. Version 1.13.1 / code 16. Nothing pushed or released.

Rules:
- Build only with cloud-apk (Avithegod2010/APK-Builder). Never run Gradle locally. Use
  --snapshot and --allow-secrets for the .gitleaks.toml false positive. Signed builds use
  --signing-profile locker. Install artifacts on the SM-S942B over wireless ADB.
- Do not publish, tag, merge or bump the version without asking the maintainer.
- New libraries: >300 GitHub stars, permissive, maintained <24 months, offline, minSdk 26.
- Preserve encryption, MIT, no telemetry/accounts, and the encrypted content:// model.
- Test on a real device; label anything unverified as untested.

Task: execute phases 6, 7 and 8 from docs/NEXT-WORK.md in that order.
1. Build an experimental OpenCV edge-detection variant and benchmark it against PageQuadDetector
   on a gathered sample set; measure accuracy, time, memory, APK delta and 16 KiB compatibility.
2. Benchmark Tesseract4Android (EN/HI/RU) against the existing ML Kit OCR on the same samples.
   Write docs/SCANNER-OCR-BENCHMARK.md with tables and a clear adopt/reject decision.
3. Design and implement streaming sources for PDF tools and at least one media tool so they no
   longer need a plaintext input file. Add security tests (corrupt chunk, lock mid-operation).
4. Produce docs/DEVICE-MATRIX.md with real pass/fail evidence for the player, recorder, PDF and
   accessibility checks. Mark untested rows honestly.

Work incrementally, one phase per commit, each with a cloud build ID and test evidence. Ask
before adding a large native dependency or changing the version. Report exactly which items are
implemented, measured, device-tested, and still unverified.
```


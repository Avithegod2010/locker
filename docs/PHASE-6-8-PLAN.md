# Locker — phases 6–8 implementation plan

**Status (updated 2026-12-13):** Phase 7 is implemented in `e0b03b3`, compiled and unit-tested
on the builder, and device-checked for PDF render, compress and merge. The signed APK was built
through the public repository's non-publishing release workflow because the private builder's
artifact upload is blocked by the account quota. Trim, audio export, PDF extract/redact and
lock-mid-tool remain untested. Phases 6A/6B remain plan-only and approval-gated. No dependency was
added and no version was bumped.
Written 2026-12-07 against branch `feat/secure-media-upgrade` at `33dc0b3`, version 1.13.1 / code 16.

This plan answers the questions in `docs/NEXT-WORK.md` with concrete file-level work, so the next
session can start without re-deriving decisions. Anything that needs the maintainer's approval is listed in
[§5 Open decisions](#5-open-decisions).

---

## 0. Reality check

| Constraint | Fact on this machine |
| --- | --- |
| Builds | Cloud only through `cloud-apk` → `Avithegod2010/APK-Builder`. `--arg` passes Gradle args, `--build-type` and `--flavor` select variants. |
| Devices | One phone online: Samsung SM-S942B (wireless ADB). |
| Emulators | No `emulator.exe`, no system images, no AVDs installed. |
| Cameras / photos | No camera and no real document-photo corpus in the repo. |
| Local Android compile | Prohibited by the global rules and the brief. |

Consequence: Phase 8 cannot honestly cover API 26/29/31/34/36 without installing emulator images
or adding devices. Phase 6A cannot claim real-photo accuracy without a photographed corpus. Both
are handled explicitly below instead of being papered over.

---

## 1. Phase 6A — OpenCV document-detection benchmark

### 1.1 Goal

Decide **ADOPT / REJECT / DEFER** for replacing `PageQuadDetector` edge/quad detection with
OpenCV, using measurements, without rewriting the scanner UI and without shipping the dependency.

Non-goals: no scanner redesign, no change to `DocumentScan` crop/warp, no production dependency
before a decision.

### 1.2 Baseline to beat

`app/src/main/java/app/locker/vault/data/PageQuad.kt`

- Background = average of the four frame corners.
- Content = pixels whose Manhattan RGB distance from the background exceeds 90.
- Corners = extreme content pixels on the two diagonals.
- Accepts only when coverage is 0.25–0.85, opposite edges are within 2.2×, area ≥ 20% of the
  frame, all corners are ≥ 2% inside the border, and the mean-edge aspect is 0.45–2.2.
- Pure Kotlin, no native code, already unit-tested (`PageQuadTest`).

Known weaknesses to probe: low-contrast receipts, strong shadow gradients, pages touching the
frame edge, busy backgrounds, creased pages, two-page spreads.

### 1.3 Dependency

| Item | Value |
| --- | --- |
| Coordinate | `org.opencv:opencv:4.13.0` |
| Licence | Apache-2.0 |
| Project | `opencv/opencv`, ~91.9k stars, pushed 2026-12-07 |
| minSdk | 21 (OK for 26) |
| Why 4.13 and not 5.1.0 | 4.x has the stable `org.opencv.*` Java API and proven Android AARs. 5.x is a new major; only consider it if 4.13 fails the 16 KiB gate and 5.1 passes. |
| Isolated in | a new **`benchmark` build type** (see 1.4); never present in `debug` or `release`. |

OpenCV native payload is the risk: expect roughly 10–20 MB per ABI of `libopencv_java4.so` plus
Java glue. The measurement exists to decide whether that is acceptable.

### 1.4 Build isolation (the important part)

Do **not** add a product flavour: a flavour would make every `assembleRelease` produce a second
APK and slow every future cloud build. Use a build type, which `cloud-apk --build-type benchmark`
can select explicitly:

```kotlin
// app/build.gradle.kts (sketch, not applied)
android {
    buildTypes {
        create("benchmark") {
            initWith(getByName("debug"))
            applicationIdSuffix = ".benchmark"
            versionNameSuffix = "-benchmark"
            matchingFallbacks += listOf("debug")
            buildConfigField("boolean", "BENCHMARK", "true")
        }
    }
    sourceSets["benchmark"].java.srcDir("src/benchmark/java")
}
dependencies {
    "benchmarkImplementation"("org.opencv:opencv:4.13.0")
}
```

- Benchmark-only sources live in `app/src/benchmark/java/…`; Kotlin never compiles them in
  `debug`/`release`, so the OpenCV symbols are never referenced there.
- Benchmark runs are **debug-signed** via the builder's existing debug profile:
  `cloud-apk build --kind debug-apk --build-type benchmark --snapshot --allow-secrets`.
- A guard test or Gradle check asserts `org.opencv` is absent from the `release` runtime
  classpath (`./gradlew :app:dependencies --configuration releaseRuntimeClasspath` on the cloud
  builder, or grep the release APK for `libopencv`), so a future edit cannot leak it into release.

### 1.5 Benchmark harness

Add `app/src/benchmark/java/app/locker/vault/benchmark/BenchmarkActivity.kt`:

- `android:exported="false"`, started only by adb:
  `adb shell am start -n app.locker.vault.benchmark/app.locker.vault.benchmark.BenchmarkActivity --es mode scan`
- No Compose; a plain `TextView` progress surface and `FLAG_KEEP_SCREEN_ON`.
- Modes: `scan`, `ocr`, `all`.
- Writes one JSON object per image to
  `filesDir/benchmark/<build-type>-<timestamp>.jsonl`, and mirrors a summary to logcat tag
  `LockerBench`. Pull with `adb pull /data/data/app.locker.vault.benchmark/files/benchmark/…`
  (debug build, so `run-as` also works).
- Records: image id, category, detector name, found/not-found, four corners, per-corner error,
  mean error, elapsed ms, native-heap delta, build fingerprint, device model, API level.
- Repeats each image 3× warm to separate first-call JNI/OpenCV init from steady state.

A tiny host helper (`scripts/benchmark-report.mjs`, no dependencies) aggregates JSONL into the
Markdown tables for `docs/SCANNER-OCR-BENCHMARK.md`.

### 1.6 Corpus and ground truth

Because no camera exists here, the default corpus is **synthetic and exactly labelled**:

`app/src/benchmark/java/app/locker/vault/benchmark/CorpusGenerator.kt`

- Deterministic seed (`20261207`), 1280×960, PNG cached in `cacheDir/benchmark-corpus/`.
- Start from a clean "page" bitmap, apply `Matrix.setPolyToPoly` to a chosen quad, then composite:
  desk/background colour, soft drop shadow, one of several light gradients, optional fold line,
  optional JPEG-like blur/noise.
- Truth corners are the post-warp quad coordinates, which are known exactly by construction.
- 12 categories × 3 variants = 36 positives, plus 4 negatives (no page / page cropped at border),
  ~40 images total:
  white paper on dark desk, white paper on light desk, receipt (thin, low contrast), low light,
  hard shadow, angled ~15°, angled ~30°, angled ~45°, coloured background, creased page,
  partial page (cropped, expected `null`), text-heavy page, image-heavy page, two-page spread,
  cluttered desk, text on patterned background.
- Optional real corpus: if photos are later pushed to
  `filesDir/benchmark/real/` with `truth.json` (`{"file":"x.jpg","corners":[[x,y],…]}`), the same
  harness runs on them. **Synthetic measurements are labelled synthetic in the report; real-photo
  accuracy stays `untested` until that corpus exists.**

### 1.7 Candidate OpenCV pipeline (experimental, one file)

`app/src/benchmark/java/app/locker/vault/benchmark/OpenCvQuadDetector.kt`

1. `OpenCVLoader.initLocal()` (4.13 embeds natives; no OpenCV Manager).
2. Downscale longest side to ~1000 px.
3. Gray → Gaussian blur → Canny (two threshold pairs) or adaptive threshold for receipts.
4. `Imgproc.findContours(RETR_EXTERNAL, CHAIN_APPROX_SIMPLE)`.
5. Keep the largest 3–5 contours above 15% frame area; `approxPolyDP` at 2–5% of perimeter.
6. Accept a 4-point convex quad; order corners by angle; reuse `PageQuad.looksLikeAPage`,
   area/aspect/border checks so both detectors share the same acceptance semantics.
7. Fallback: `HoughLinesP` intersection when `approxPolyDP` yields ≠ 4 points.
8. Return null when nothing passes. Every stage wrapped so a native failure is "no detection".

The baseline is measured through the identical harness (call `PageQuadDetector.detect` on the same
ARGB pixels) so timing includes the same decode/resize overhead.

### 1.8 Measurements

| Metric | How |
| --- | --- |
| Corner accuracy | Mean Euclidean error over the four matched corners, in px and as % of image diagonal. |
| Success rate | All four corners within 2% / 3% / 5% of diagonal, reported separately; plus `null` correctness on negatives. |
| Detection time | Median and p95 of 3 warm runs per image, 1280×960 and 1000-px downscale. |
| Peak memory | `Debug.getNativeHeapAllocatedSize()` delta around detection + `Debug.MemoryInfo` native PSS before/after; absolute peak sampled by a watchdog thread. |
| APK delta | `benchmark` APK size minus a control `benchmark` build with the OpenCV dependency disabled via `-PlockerNoOpenCv`; report per ABI, uncompressed `.so` sizes, and total. |
| 16 KiB pages | For every ABI: `llvm-readelf -l libopencv_java4.so` → all `LOAD` segments `Align 0x4000`; plus `zipalign -c -P 16 -v 4 app.apk`. Any `0x1000` = fail. Confirm with Play Console's 16 KB check if an upload is ever made. |
| Cold start | First detection after process start, reported separately. |

Artifacts: both APKs, raw JSONL, the aggregation script output, and the cloud build IDs.

### 1.9 Decision gates (proposed)

**ADOPT** only if all hold on the synthetic corpus:

- success rate (3% tolerance) ≥ baseline + 10 percentage points, and ≥ 85% overall;
- no category regresses by > 5 points;
- median detection ≤ 250 ms at 1280×960 on the SM-S942B;
- peak native delta ≤ 64 MB;
- release-style APK delta ≤ 8 MB per ABI;
- 16 KiB page alignment passes for every ABI;
- `release` classpath stays free of OpenCV.

**REJECT** on any hard fail (16 KiB, crash, > 20 MB/ABI). **DEFER** when accuracy wins but size or
time is borderline, with the numbers recorded.

Note: OpenCV 4.13 ships Java+Kotlin; confirm at implementation time whether `initLocal()` exists in
this artifact and whether the AAR is 16 KiB-aligned. If not, test 5.1.0; if neither passes, REJECT
on platform grounds regardless of accuracy.

### 1.10 Tasks

1. Add the `benchmark` build type + source set + conditional dependency.
2. Add `BenchmarkActivity`, manifest entry, corpus generator, report writer.
3. Add `OpenCvQuadDetector`.
4. Add `PageQuadDetector` adapter + shared metrics/ordering.
5. Cloud-build the benchmark APK; install on SM-S942B; run `scan`.
6. Run the control build without OpenCV; record sizes and 16 KiB results.
7. Aggregate into `docs/SCANNER-OCR-BENCHMARK.md` with build IDs, tables, verdict.
8. If ADOPT: write a separate follow-up plan for productionising (ABI splits, R8 rules, licence
   notices, OpenCV init lifecycle) — **do not** land it in the same change.

Estimated: 1–2 days plus 3–5 cloud builds.

---

## 2. Phase 6B — Tesseract OCR benchmark

### 2.1 Goal

Decide whether a fully open-source OCR path can replace bundled ML Kit `text-recognition`, or
document why ML Kit stays.

Important finding to include: the current code uses `TextRecognizerOptions.DEFAULT_OPTIONS`, i.e.
the **Latin-script** model. It cannot read Devanagari (Hindi) or Cyrillic (Russian) today. So the
real question is not only accuracy — Tesseract adds language coverage the app does not have.

### 2.2 Dependency

| Item | Value |
| --- | --- |
| Coordinate | `cz.adaptech.tesseract4android:tesseract4android:4.9.0` (standard) or `…-openmp:4.9.0` (multi-thread) |
| Repository | JitPack (`https://jitpack.io`), because it is not on Maven Central |
| Licence | Apache-2.0 |
| Project | `adaptech-cz/Tesseract4Android`, 953 stars, pushed 2026-02-05 |
| Engine | Tesseract 5.5.1 + Leptonica 1.85.0 |
| minSdk | 21 |
| Models | `tessdata_fast` `eng`, `hin`, `rus` |
| Model licence | Apache-2.0 |
| Model source | `tesseract-ocr/tessdata_fast`, 628 stars, last push 2024-08-01 |

**Rule deviation to approve:** the 24-month maintenance rule fails for the traineddata repos
(`tessdata_fast` 2024-08; `tessdata`/`tessdata_best` 2024-03). They are versioned model data, not
code, and Tesseract 4/5 models are frozen by design. Options: (a) accept as a documented data
exception, (b) use the models shipped in a maintained OCR wrapper, (c) reject. This needs the maintainer.

Also add the JitPack repository only to the benchmark build type if Gradle allows repository
scoping; otherwise add it project-wide but document it, since no release dependency uses JitPack.

### 2.3 Harness

Same `BenchmarkActivity`, `mode=ocr`:

- Inputs: the same synthetic pages (so exact ground-truth text is known), plus public-domain
  sentence corpora rendered in EN/HI/RU at 3 sizes, plus receipt-style and multi-column layouts.
- Two engines: `Ocr` (ML Kit, Latin) and `TesseractEngine` (EN / HI / RU, `tessdata_fast` copied
  from assets to `filesDir/tessdata` once).
- Per image: engine, language, elapsed ms (3 runs), native heap delta, recognised text.
- Ground truth is the source string, so CER/WER are exact via Levenshtein:
  `CER = editDistance(chars) / truth.length`, `WER = editDistance(words) / truth.words`.
- Normalise whitespace and Unicode NFC; do not strip diacritics for Hindi/Russian.
- Report per language and per layout, plus time and size.

### 2.4 Measurements and gates

Metrics: CER, WER, pages/min, median ms/page at 1200-px render, peak native memory, APK delta
(lib + Java), traineddata size per language (fast: eng ≈ 4 MB, hin ≈ 1.4 MB, rus ≈ 2.1 MB —
verify), 16 KiB alignment of `libtesseract.so`/`libleptonica.so`.

Proposed gate to migrate:

- EN CER ≤ ML Kit CER + 2 points on printed text, and ≤ 8% absolute;
- HI/RU readable enough for search (CER ≤ 15% on clean rendered text) — this is new capability;
- median ≤ 1.5 s/page at 1200 px on the SM-S942B;
- APK + models delta ≤ 15 MB total, or a separate FOSS build variant is offered instead;
- 16 KiB page alignment passes;
- no model downloaded at runtime; models stay in the APK or first-run private copy.

Otherwise: keep ML Kit, document the gap, and propose a separate `foss` build variant for the
fully-open-source audience.

### 2.5 Tasks

1. Add JitPack + benchmark-only Tesseract dependency + assets.
2. Add `TesseractEngine` (init, setImage, getUTF8Text, confidence) and model provisioning.
3. Add the OCR corpus generator with exact UTF-8 ground truth for EN/HI/RU.
4. Add CER/WER calculation (pure Kotlin, unit-tested on the host).
5. Build, install, run `mode=ocr`; collect ML Kit and Tesseract on identical images.
6. Write `docs/SCANNER-OCR-BENCHMARK.md` (shared with 6A) with tables and the verdict.
7. If adopted: separate plan for productionisation (asset delivery, ABI splits, licence file).

Estimated: 1–2 days plus 3–5 cloud builds.

---

## 3. Phase 7 — remove remaining internal plaintext paths

This is the phase that can start immediately: **no new dependency**, pure refactor, testable on the
one available device.

### 3.1 Current plaintext paths

| Path | File | Today |
| --- | --- | --- |
| PDF tools input | `PdfViewerScreen.openTools()` → `decryptToShareCache` → `PdfToolsSheet(sourceFile)` | Decrypts the whole PDF to `cache/share` before tools open. |
| PDF merge inputs | `PdfToolsSheet` merge branch | Decrypts every extra PDF to `cache/share`. |
| Video trim input | `VideoPlayerScreen.cachedSource()` → `Mp4Trimmer.trim(File…)` | Decrypts the whole video to `cache/share`. |
| Video compress input | same → `VideoTranscode.export(File…)` | Decrypts to `cache/share`. |
| Audio export input | same → `MediaExport.extractAudio(File…)` | Decrypts to `cache/share`. |
| Share/export | `ItemDetailScreen` → `decryptToShareCache` | Explicit export to another app; may stay, documented. |

### 3.2 Design

**Core abstraction — `data/RandomAccessByteSource.kt`**

```kotlin
interface RandomAccessByteSource : Closeable {
    val size: Long
    fun read(offset: Long, destination: ByteArray, offsetInBuffer: Int, length: Int): Int
    fun isOpen(): Boolean
}
```

Adapters: `ReaderByteSource(EncryptedFileReader)` and `FileByteSource(File)` (for tests and for the
explicit export path). `EncryptedFileReader` already throws `IOException` after close, so lock
revocation is inherited.

**PDF source — `data/PdfSource.kt`**

```kotlin
fun interface PdfSource {
    /** Opens a fresh descriptor. The renderer takes ownership and closes it. */
    fun open(): ParcelFileDescriptor?
}

class FilePdfSource(file: File) : PdfSource
class EncryptedPdfSource(
    private val repository: VaultRepository,
    private val item: VaultItem
) : PdfSource {
    override fun open(): ParcelFileDescriptor? {
        val reader = repository.openStreamingReader(item) ?: return null
        return try { EncryptedProxyFile.open(appContext, reader) }
        catch (t: Throwable) { reader.close(); null }
    }
}
```

A **fresh descriptor per renderer** is required: `PdfRenderer` owns and closes the descriptor it is
given, and the merge path opens renderers repeatedly. `EncryptedProxyFile` already closes the
reader in `onRelease`, so nothing leaks.

**`PdfTools` refactor**

- Change every public function to take `PdfSource`:
  `pageCount`, `renderPage`, `extractPages`, `compress`, `redactPage`, `merge(List<PdfSource>)`.
- Keep `File` convenience overloads (delegate to `FilePdfSource`) so host tests and any untouched
  caller still work.
- `withRenderer(source)` calls `source.open()` and returns null on failure; `PdfRenderer` closes
  the descriptor.
- Outputs stay `File` in `cacheDir` — outputs are new content, not vault content — then
  `repository.importFile(Uri.fromFile(out))` and `out.delete()`. Document this in the KDoc and in
  the report.

**UI**

- `PdfViewerScreen`: delete `tempFile`/`preparingTools` decryption; hold a `PdfSource` built from
  the current item. Tools open instantly; no "preparing" spinner.
- `PdfToolsSheet`: replace `sourceFile: File` with `source: PdfSource`; merge builds one
  `EncryptedPdfSource` per selected item. Redaction preview uses the same source.
- `VideoPlayerScreen`: replace `cachedSource()` for trim/compress/audio with a helper that opens
  `reader` + `EncryptedProxyFile`, runs the operation, and closes both in `finally`. Keep
  `cachedSource()` only for the separate, explicit share/export path if still needed.

**Media tools**

- `Mp4Trimmer.trim(input: ParcelFileDescriptor, output: File, …)`: `MediaExtractor.setDataSource(fd)`
  and `MediaMetadataRetriever.setDataSource(fd)`; keep a `File` overload delegating to
  `ParcelFileDescriptor.open`.
- `MediaExport.extractAudio(input: ParcelFileDescriptor, output: File)` the same way.
- `VideoTranscode`: converting it is a follow-on. It needs two passes (video-only encode then mux
  with the original audio) and both passes read the source; a proxy FD can be reopened per pass,
  so the design is feasible, but it is larger than trim. Plan: convert trim and audio export now,
  and either convert transcode in the same phase if the extractor accepts the proxy FD cleanly, or
  document it as the one internal tool still requiring a decrypted input.

### 3.3 Failure behaviour

- Vault locks mid-operation → `EncryptedFileReader.read` throws `IOException("Vault is locked")`,
  the proxy read fails, `PdfRenderer`/`MediaExtractor` fails, the tool returns `false`/`null`, the
  UI shows "Could not …" and deletes partial output. No crash, no plaintext left behind.
- Corrupt chunk → same path; existing `EncryptedFileReaderTest` covers authentication failure.
- Partial output → always deleted on failure (`finally`).

### 3.4 Tests

Host (JVM, no Android):

- `RandomAccessByteSourceTest`: a reader-backed source returns exactly the file bytes; after
  `close()` every read throws; a source whose reader is closed mid-read fails on the next read.
- `PdfSourceRevocationTest`: fake `PdfSource` returns `null` after revocation; `PdfTools` returns
  `false`/`null` rather than throwing (test via a pure gate helper, because `PdfRenderer` is an
  Android stub in unit tests).
- Re-run `EncryptedFileReaderTest` as-is (corrupt, truncated, reordered, revoked).
- `MediaExportTest` / `VideoTranscodeTest` stay green; add a pure buffer/track-mapping test for the
  FD-based trimmer where logic is extractable.

Device (SM-S942B, required and recorded):

- Open a PDF → tools → compress/extract/redact/merge; confirm no file appears in `cache/share`
  during the run (`adb shell run-as … ls -l cache/share`) and results import correctly.
- Lock the vault from the notification/shade mid-compress → operation fails cleanly, no crash.
- Trim a video, export audio → confirm output plays, no plaintext input in `cache/share`.
- Corrupt one chunk of a test vault file and confirm the tool fails rather than rendering garbage.

### 3.5 Commits

1. `refactor(pdf): read tools through an encrypted source` (abstraction + PdfTools + UI + tests)
2. `refactor(media): trim and audio export read through the encrypted proxy` (+ tests)
3. `docs: state the remaining plaintext paths` (report update; include whether transcode still
   needs a file and why)

Estimated: 1–2 days plus 2 cloud builds.

---

## 4. Phase 8 — device, accessibility and matrix verification

### 4.1 What can be verified honestly

| Environment | Status |
| --- | --- |
| SM-S942B, current Android (API 36/37) | Available — all rows. |
| API 26, 29, 31, 34, 35 phones | **Untested** unless emulator images are installed or devices added. |
| Tablet / large screen | **Untested** unless an emulator image or device is added. |
| Low-end device (30 fps waveform) | **Untested** — current phone is flagship. |
| DeX / external display | Available on the current phone; verify with `am display move-stack`. |

Install emulator images only with approval: they are multi-GB and the host has ~8 GB RAM, so run
one API at a time, on `E:`, headless, with a small AVD.

### 4.2 Matrix rows (suggested schema)

`Area | Check | Environment | Result (PASS/FAIL/UNTESTED) | Evidence | Build SHA`

**Video player**

- open/play/pause/seek; brightness gesture magnitude; double-tap seek ±10 s; horizontal scrub
- subtitle track select/disable (needs a test file with tracks); audio track switch
- speed presets; fit/fill/zoom; control lock
- fullscreen → rotate to portrait and back; position restore after leaving; replay at end
- headphone unplug pauses; screen lock during playback pauses
- encrypted source only: confirm no plaintext in `cache/share`

**Recorder**

- start/stop; pause/resume; screen-off continues; notification actions
- silence gate on/off; low-storage stop (fill a small partition or simulate)
- preview from the encrypted item; rename; discard confirm; recovered memo after process kill
- long memo (≥ 5 min) waveform coverage; 30 fps smoothness (flagship only; low-end untested)

**PDF**

- render via proxy FD; OCR index; extract/merge/compress/redact; redaction removes text
- tools after Phase 7: no decrypted input file

**Accessibility**

- TalkBack: player controls, tabs, recorder settings, review card, save/discard, PDF tools
- font scale 1.3 and 2.0: timer, controls, review card, matrix rows
- light and dark theme × each accent, especially lime/amber contrast (use the luminance-based
  `Studio.onAccent` already shipped)
- 48 dp targets on player/recorder icons

**Autofill**

- real browser (Chrome) with the vault unlocked: match, fill, no unmatched dataset

### 4.3 Procedure

- Capture device facts: `getprop ro.build.version.sdk`, `ro.product.model`, build fingerprint.
- Use `uiautomator dump` for structure, `screencap -p` for visuals, `screenrecord` for motion,
  `logcat` for failures. Note the DeX display caveat and screenshot protection from `AGENTS.md`.
- Toggle font scale with `adb shell settings put system font_scale 1.3` (restore 1.0).
- Enable TalkBack deliberately and restore afterwards.
- Each row cites the build SHA/cloud build ID and one evidence artifact.
- Anything not executed is **UNTESTED**, never "works".

### 4.4 Deliverable

`docs/DEVICE-MATRIX.md` with the table above, the device inventory, the exact build IDs, and a
short "cannot verify here" section explaining the emulator/device gap.

Estimated: 1 day on the current phone; +1–2 days if emulator images are approved.

---

## 5. Open decisions

1. **Approve the two benchmark dependencies?** OpenCV 4.13.0 and Tesseract4Android 4.9.0, isolated
   in a `benchmark` build type. Current answer: plan only.
2. **Accept the tessdata 24-month rule deviation?** `tessdata_fast` last changed 2024-08 (data,
   not code). Alternative: reject Tesseract, or ship models from another maintained source.
3. **Real photo corpus?** Synthetic corpus is ready to build; real-photo accuracy needs 25–40
   photos + hand-marked corners supplied by the maintainer, or it stays `untested`.
4. **APK budget:** is ≤ 8 MB per ABI (OpenCV) and ≤ 15 MB total (Tesseract + models) acceptable,
   or should either be a separate optional build variant?
5. **16 KiB page size:** hard gate (recommended, required for Play from 2025) or advisory?
6. **Emulator images for API 26/29/31/34/35 and a tablet?** Approve multi-GB downloads/runs on
   `E:` so Phase 8 can cover more than one device.

## 6. Recommended sequence

1. **Phase 7** first — no dependency, no approval needed, removes real plaintext today.
2. **Phase 8** on the SM-S942B for the surfaces that exist, with honest `untested` rows.
3. **Phase 6A**, then **6B**, once dependencies and the corpus decision are approved. Benchmarks
   are measurement work; starting them before the refactor only delays the security win.

Every phase: one cloud build ID, one commit, device evidence, no version bump, no push.

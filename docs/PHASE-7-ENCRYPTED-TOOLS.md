# Phase 7 — encrypted tool inputs

Status: implemented and committed (`e0b03b3`). Cloud **compile and unit tests passed**; the
artifact upload was blocked by GitHub's Actions artifact-storage quota, so no APK was downloaded
or installed and no device check has run. No dependency, version bump, push, tag or release.

Baseline: 1.15.0 / versionCode 18. Branch at the time of writing: `ci/fix-release-cert`.

## What changed

The PDF tools and the media tools used to call `decryptToShareCache` first, which wrote a
full plaintext copy into `cache/share`. They now read through the authenticated encrypted vault:

| Tool | Before | After |
| --- | --- | --- |
| PDF compress / extract / redact / page render | `PdfTools(file)` from a decrypted cache copy | `PdfSource` opens a fresh encrypted proxy descriptor per renderer |
| PDF merge | decrypted every document to the cache | one `EncryptedPdfSource` per document, read in place |
| Video trim | `Mp4Trimmer(File)` from a decrypted cache copy | `Mp4Trimmer(ParcelFileDescriptor)` over the encrypted proxy |
| Audio export | `MediaExport(File)` from a decrypted cache copy | `MediaExport(ParcelFileDescriptor)` over the encrypted proxy |
| Video compress | `VideoTranscode(File)` from a decrypted cache copy | `VideoTranscode(ParcelFileDescriptor)`, second pass uses `dup()` |
| Trim "replace original" backup | re-imported the decrypted file | `VaultRepository.duplicateItem` re-encrypts chunk by chunk |

The player no longer keeps a decrypted `workFile` for its whole lifetime; the reader and proxy
descriptor exist only for the duration of one operation.

## Design notes

### `PdfSource`

`PdfRenderer` takes ownership of the descriptor passed to it and closes the renderer's
descriptor, so a single descriptor cannot be reused across renders and merge passes. `PdfSource`
therefore hands out a **fresh** descriptor for every renderer:

- `FilePdfSource` opens a plaintext file (new tool outputs, unit fixtures).
- `EncryptedPdfSource` calls `VaultRepository.openStreamingReader(itemId)`, wraps it in
  `EncryptedProxyFile` (a seekable FUSE descriptor), and closes the reader if that fails.

A vault lock closes every registered reader, so the next chunk read fails with `IOException`,
the renderer fails, and the tool returns `false`/`null` instead of writing a partial document.

### Duplicating a vault item

Ciphertext cannot simply be byte-copied: every chunk is authenticated with AAD that includes
the item id. `EncryptedFileStore.duplicate` reads the source through a registered
`EncryptedFileReader`, decrypts one 128 KiB chunk at a time in memory and immediately
re-encrypts it under the new item id with the same file key. No plaintext is written, memory
stays bounded, and a lock aborts the copy. The thumbnail is skipped because its AAD also binds
the old id.

### Outputs

Tool outputs are new content, not vault content: they are written to an app-private cache file,
imported with `repository.importFile(Uri.fromFile(out))` and then deleted. The existing
`SensitiveCacheCleaner` removes `pdf-tool-`, `shrink_`, `trim_` and `audio_` leftovers on
lock or wipe. The output is plaintext only for the lifetime of the import, which is the same
trade the app already makes for every camera capture and import.

## What still writes a plaintext file

- `decryptToShareCache` remains only for **explicit external actions**: share, export a copy,
  and the photo viewer's external open. That is a deliberate, user-initiated export, not an
  internal processing path. It is still documented as such in the code.
- Tool **outputs** as described above.
- Nothing else in the PDF or media tool path decrypts to disk.

## Tests

- `PdfSourceTest` (new, JVM): an unavailable or locked source reports 0 pages, renders null and
  builds nothing instead of throwing.
- `EncryptedFileReaderTest` (existing): corrupt chunk, truncated file, reordered chunks, wrong
  key, and reads after close all fail with `IOException`. That close case is exactly the
  vault-lock path the tools now rely on.
- `MediaExportTest`, `VideoTranscodeTest`, `PdfRangesGeometryTest`, `PdfTextIndexTest` stay
  green.

Device verification is required for the native consumers, because `MediaExtractor` and
`PdfRenderer` reading a proxy descriptor cannot be proven in a JVM unit test.

## Verification checklist

| Check | Result | Evidence |
| --- | --- | --- |
| Main sources compile (incl. duplicate fix) | PASS | run `49026421375`, `GRADLE_OK: true` |
| Unit test suite compiles and passes | PASS | run `49026421375`, `:app:testDebugUnitTest` BUILD SUCCESSFUL |
| Release APK uploaded / installed | BLOCKED | `Failed to CreateArtifact: Artifact storage quota has been hit` |
| PDF renders from the encrypted blob | UNTESTED | needs the APK |
| PDF compress / extract / redact / merge | UNTESTED | needs the APK |
| No `cache/share` file appears during a PDF tool run | UNTESTED | needs the APK |
| Video trim reads the encrypted item | UNTESTED | needs the APK |
| Audio export reads the encrypted item | UNTESTED | needs the APK |
| Video compress reads the encrypted item | UNTESTED | needs the APK |
| Trim "replace original" backup is readable | UNTESTED | needs the APK |
| Lock mid-tool fails cleanly (no crash, no output) | UNTESTED | needs the APK |

## Build blocker

`req-20261212-200547-f05852` / run `49020198957`: Gradle finished (`GRADLE_OK: true`) and the
workflow verified one artifact, then `actions/upload-artifact` failed with
`Artifact storage quota has been hit`.

`req-20261212-205938-58b183` / run `49025663486` repeated the release build with the duplicate
fix; `GRADLE_OK: true`, same upload failure.

`req-20261212-210656-ea728f` / run `49026421375` ran `:app:testDebugUnitTest`; BUILD SUCCESSFUL,
same upload failure. The test suite therefore passes even though the report artifact was lost.

Next attempt: wait for the 6–12 hour recalculation, then rebuild with `--retention 1`.

The account held **2.36 GB** of Actions artifacts on 2026-12-13 against a 500 MB free limit:
TV-Tools 1.30 GB, chat-launcher 520 MB, app-lister 187 MB, photogrambot 99 MB, locker 73 MB.
Artifacts must be deleted (or expire) before any upload can succeed; waiting alone does not free
live artifacts. Builds should use `--retention 1` from now on.

## Known limits

- `MediaExtractor` over a FUSE proxy descriptor is the main platform risk. If a device or codec
  rejects it, the tool reports failure; it never silently falls back to a decrypted file.
- PDF tools still rasterise pages, so extracted/merged/compressed output has no selectable text;
  that is unchanged and intentional (it is what makes redaction real).
- A tool output is plaintext until the import finishes, then deleted. It is app-private and
  owner-only, but it exists.

# `.locker` backup format, version 1

This document describes the binary layout that Locker writes and reads today.
There is one parser — `data/BackupArchive.kt` — shared by full verification and
restoration, so an archive that passes verification is decoded by the same code
that restores it. Nothing in the parser writes to the vault.

## Header

All integers are big-endian (Java `DataOutputStream`). Length-prefixed blobs are
a 4-byte length followed by that many bytes.

| Field | Bytes | Notes |
| --- | --- | --- |
| Magic | 8 | ASCII `LKRBAK01` |
| Format version | 4 | int, currently `1` |
| KDF version | 4 | int, `1` or `2` |
| Salt | 4 + 16 | Length-prefixed; 16 random bytes |
| Wrapped master key | 4 + n | Length-prefixed; AES-256-GCM blob under the backup-derived key, AAD `locker:backup:master:v1` |
| Encrypted manifest | 4 + n | Length-prefixed; AES-256-GCM blob under the backup-derived key, AAD `locker:backup:manifest:v1` |
| Record nonce prefix | 4 | Random prefix shared by all record chunks |
| Creation time | 8 | Milliseconds; the authoritative value also lives in the manifest |

The backup-derived key is Argon2id over the **backup password** and the salt,
using the parameters of the KDF version recorded in the header. The master key
inside the header is the vault's own 256-bit master key; it is never regenerated
during a fresh-install restore.

The manifest is a JSON object with `format`, `createdAt`, `itemCount`,
`collectionCount`, `legacyCount`, `fileCount`, `thumbCount`, `totalBytes` and
`vaultName`. Counts and sizes are checked against the records during full
verification; the manifest is not trusted on its own.

## Records

After the header, the body is a sequence of records. Each record starts with a
1-byte type, a 2-byte id length, the id bytes, and an 8-byte plaintext size. The
body is then one or more authenticated chunks: a 4-byte ciphertext length
followed by the ciphertext (including its 128-bit GCM tag).

| Type | Name | Body |
| --- | --- | --- |
| 1 | Item | JSON row: `type`, `createdAt`, `updatedAt`, `deletedAt`, base64 `payload` |
| 2 | Collection | JSON row: `createdAt`, base64 `payload` |
| 3 | Legacy | JSON row: `createdAt`, `updatedAt`, base64 `payload` |
| 4 | Profile | JSON row with base64 `payload`, id must be `profile` |
| 5 | File | Raw encrypted file body, stored under the item id |
| 6 | Thumbnail | Raw encrypted thumbnail body, stored under the item id |
| 7 | End | SHA-256 digest of all preceding record plaintext, as 64 lowercase hex bytes |

Format v1 writes all metadata records (types 1–4) before file records (5–6), and
the end record last.

### Chunk encryption and AAD

- Chunk size is 128 KiB of plaintext.
- Nonce = the 4-byte header prefix + 8 bytes: a 4-byte record counter and a
  4-byte chunk index.
- AAD = `locker:backup:record:v1:<type>:<id>:<counter>:<chunk>` (UTF-8).
- Primitive: AES-256-GCM, 128-bit tag. Every chunk is authenticated separately;
  a failed chunk aborts verification.
- The end record's own payload is excluded from the running digest, then
  compared in constant time with the recomputed plaintext digest.

Item payloads are separately encrypted under the vault master key with AAD
`locker:item:<id>:<type>`; full verification decrypts them to validate
collection ids, parent item ids, thumbnail expectations and file-backed items.

## Version compatibility

- Format version must be `1`; a different value is rejected as unsupported.
- KDF versions `1` and `2` are accepted. Version 1 uses Argon2id with 3
  iterations / 64 MiB / 4 lanes; version 2 uses 4 iterations / 96 MiB / 4 lanes.
  New writes use version 2.
- A magic mismatch means the file is not a Locker backup.
- The backup password is required for every version; there is no passwordless
  or key-file-only archive.

## Integrity checks performed by full verification

`BackupArchive.verify()` is read-only and checks, in one pass:

- magic, format, KDF version, bounded header lengths, salt length;
- password unwrap of the master key and the encrypted manifest;
- manifest format, counts and total byte size against the records actually read;
- record ids: non-blank, at most 512 bytes, no ISO control characters, no
  duplicates per kind;
- every chunk's GCM authentication tag and record length;
- item payload decryptability, known item type, known collection references,
  known parent item ids, file/thumbnail expectations;
- no file or thumbnail record without a matching item;
- the end-record SHA-256 plaintext digest;
- resource limits, so a hostile archive cannot exhaust memory or disk:
  200,000 items, 20,000 collections, 200,000 legacy records, 1,000,000 records,
  512 GiB total, 8 GiB per file, 16 MiB metadata per record, 64 GiB per record.

Report codes are generic (`Issue` values such as `WRONG_PASSWORD`,
`CHECKSUM_MISMATCH`, `DUPLICATE_ID`, `LIMIT_EXCEEDED`); they deliberately carry
no titles, ids or file contents.

`BackupManager.inspect()` is **header-only** and is not verification. Use
**Verify backup**, **Verify any .locker backup**, or **Verify latest snapshot**
for the full check.

## Relationship to the vault database

Only ids, item types, timestamps and ciphertext blobs live in SQLite. Backups
carry the encrypted item/file payloads plus the wrapped master key needed to
decrypt them on another device. See [CRYPTO-SPEC.md](CRYPTO-SPEC.md) for the
key hierarchy and [RECOVERY.md](RECOVERY.md) for the restore steps.

## Not implemented

- No whole-vault streaming/animated format, no partial-file restore, and no
  archive format version 2.
- No algorithm invention: the format uses only Argon2id, AES-256-GCM and
  SHA-256 from the standard/Bouncy Castle toolbox.
- Full verification has unit-test coverage with synthetic fixtures, but the
  1.12.0 restore flow has not yet been verified on a device.

# Crypto specification

Locker uses standard, well-known primitives only. There is no custom cipher,
no homemade KDF and no algorithm invention. The implementation lives in
`core/Crypto.kt`, `core/KeyMaterialStore.kt`, `core/Shamir.kt`,
`core/RecoveryShares.kt`, `data/EncryptedFileStore.kt`, `data/BackupManager.kt`
and `data/BackupArchive.kt`. This is a description of the code, not a
certification; no independent audit has been performed.

## Primitives

| Purpose | Primitive |
| --- | --- |
| Password / recovery-secret KDF | Argon2id (Bouncy Castle, version 1.3) |
| Authenticated encryption | AES-256-GCM, 128-bit tag, via JCE `Cipher` |
| Hashing / digest | SHA-256 (`MessageDigest`) |
| Constant-time equality | `MessageDigest.isEqual` |
| Paper recovery shares | Shamir 2-of-3 over GF(256) |

## KDF parameters

| Version | Iterations | Memory | Parallelism | Output |
| --- | --- | --- | --- | --- |
| v1 | 3 | 64 MiB | 4 lanes | 32 bytes |
| v2 (current) | 4 | 96 MiB | 4 lanes | 32 bytes |

- Salt is 16 random bytes per wrap.
- New vaults and new wraps use v2. Older v1 vaults are transparently upgraded
  after a successful unlock by re-wrapping under current parameters.
- Backup archives record their KDF version in the header and accept v1 or v2;
  KDF v1 fixtures keep verification tests fast.
- Argon2id accepts either a UTF-16 `CharArray` password or a random recovery
  secret (`ByteArray`).

## AES-256-GCM conventions

- 12-byte nonce for ordinary blobs (`Crypto.encrypt`); the return value is
  `nonce || ciphertext || tag` with a fresh random nonce for every message.
- Authentication failure returns `null` rather than throwing; the caller maps it
  to a generic error.
- Streaming/file records use an 8-byte random prefix plus a 4-byte chunk index
  (files) or a 4-byte record counter plus a 4-byte chunk index (backups),
  giving a 12-byte nonce; each 128 KiB chunk is independently authenticated.
- Every encryption context supplies AAD. Known contexts:

| Context | AAD string |
| --- | --- |
| Vault master key, password wrap | `locker:master:password:v1` |
| Vault master key, recovery wrap | `locker:master:recovery:v1` |
| Encrypted recovery-code display copy | `locker:recovery:display-copy:v1` |
| Item payload | `locker:item:<id>:<type>` |
| Per-file key wrap | `locker:filekey:<itemId>` |
| File / thumbnail chunk | `locker:chunk:<kind>:<index>:<itemId>` |
| Backup wrapped master key | `locker:backup:master:v1` |
| Backup encrypted manifest | `locker:backup:manifest:v1` |
| Backup record chunk | `locker:backup:record:v1:<type>:<id>:<counter>:<chunk>` |

The backup end record carries a lowercase-hex SHA-256 digest of all preceding
record plaintexts; verification compares it in constant time with a freshly
computed digest. See [BACKUP-FORMAT.md](BACKUP-FORMAT.md).

## Key hierarchy

```
vault master key (32 random bytes, memory-only while unlocked)
├── AES-256-GCM wrap under Argon2id(password, salt)      -> password unlock
├── AES-256-GCM wrap under Argon2id(recoverySecret, salt)-> recovery unlock
├── AES-256-GCM encrypted display copy of the recovery code
├── Android Keystore biometric key (user auth required)  -> optional unlock
└── per-file random keys, each wrapped with AAD locker:filekey:<id>
    └── 128 KiB AES-256-GCM file/thumbnail chunks

backup:
backup password --Argon2id(salt)--> backup key
   ├── wraps the same vault master key (AAD locker:backup:master:v1)
   ├── encrypts the manifest (AAD locker:backup:manifest:v1)
   └── encrypts every record chunk (Record AAD above)
```

Only wrapped copies of the master key are persisted. The master key is zeroed on
lock, and working copies used for long-running operations are wiped afterwards.
The backup password copy used by the automatic backup runner is wiped when the
backup finishes.

## Fresh-install restore

`KeyMaterialStore.adoptMasterKey` **adopts** the archive's original master key:
it does not generate a new one. It writes a new password wrap and a new recovery
wrap, and returns a **new recovery code**. Every encrypted item and file remains
decryptable; the original recovery code and paper shares are not carried in the
archive and cannot be recovered from it. Full verification runs before any
mutation. See [RECOVERY.md](RECOVERY.md).

## Recovery shares

The numeric recovery code is split with a 2-of-3 Shamir scheme over GF(256).
Each share carries an index and a checksum; any two reconstruct the code, one
share reveals nothing. Shares are displayed for the user to copy or print and
are not stored by the app.

## Verifier comparisons

Duress (decoy) and hidden lock-screen verifiers use `MessageDigest.isEqual`
rather than a short-circuiting byte comparison, so the comparison does not leak
how much of a guess matched. New verifiers are salted SHA-256 and protect only
the fake-space dispatch; legacy Argon2 verifiers still match. These are not the
wrap that protects real vault data.

## Platform notes

- Android 8.0 / API 26 minimum; Kotlin/JCE `AES/GCM/NoPadding` and Bouncy Castle
  are available across that range.
- Network access is off by default; the `INTERNET` permission is used only by the optional updater. All derivation and encryption happens on-device.
- Application id is `app.locker.vault`; the release signing certificate is
  unchanged.
- R8 is disabled for local release builds because of host memory limits.

## Not implemented

- No passkeys, no post-quantum KDF, no SQLCipher full-database encryption.
- No Shamir sharing of the raw vault key (only of the recovery code).
- No cryptographically enforced per-collection second key; collection locks are
  UI-layer filters.
- No independent audit or external penetration test; automated test coverage is
  listed in [TESTING.md](TESTING.md).

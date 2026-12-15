# Threat model

This is a working, informal model for the local-only design. It is not a
certification and not the result of an external penetration test. See
[SECURITY-AUDIT.md](SECURITY-AUDIT.md) for the review status.

## Assets

| Asset | Why it matters |
| --- | --- |
| Vault master key (32 random bytes) | Decrypts every item and file; memory-only while unlocked |
| Vault password, backup password | Wrap the master key / derive the archive key; loss of either blocks the corresponding path |
| Recovery code and 2-of-3 paper shares | Independent wrap of the master key |
| Item payloads | Passwords, TOTP seeds, notes, real-world things |
| File bodies | Photos, videos, PDFs, scans, voice memos |
| Android Keystore biometric key | Optional hardware-backed unlock path |
| Metadata | Item ids, item types, timestamps, database/backup structure |
| App-private state | Preferences, failed-attempt counters, restore journal, crash log |

## Adversaries and protections

| Adversary | Protection |
| --- | --- |
| Opportunistic thief with a **locked** device | Argon2id password KDF; no account or remote reset; screenshot protection on by default; optional erase-after-N-attempts; launcher disguise does not bypass the password |
| Casual snoop with momentary unlocked-device access | Auto-lock, screen-off lock, secure screens, clipboard timeout, per-item biometric gate, per-collection locks (UI gate — see gaps) |
| Another app on the same device | Android app sandbox; no exported network path; `INTERNET` is declared but gated by an off-by-default in-app switch; Android backup and device transfer disabled |
| Offline attacker holding `vault.db`, the file directory, or a `.locker` file | AES-256-GCM with AAD binding item id/type and file id/chunk index/kind; only ciphertext + ids/types/timestamps on disk; per-file keys wrapped by the master key |
| Attacker with a stolen or modified backup file | Full verification authenticates every record and the end checksum, checks manifest counts and references, and enforces resource limits before mutation |
| Someone guessing the decoy/hidden password to reach the real vault | Separate vault spaces; constant-time verifier comparison; failed guesses on decoy, hidden and collection paths counted through the real vault's counter with a mutex and synchronously committed counter; progressive backoff |
| Malicious app trying to receive autofill credentials | Strict association: exact canonical host or exact reverse-DNS package only; no package-tail, parent-domain, subdomain or wildcard trust; no dataset for unverified/local destinations; locked collections and biometric-gated items excluded |
| Attacker who rolls back or swaps `vault.db` | Best-effort tamper fingerprint recorded on clean lock and checked on unlock |
| Crash or power loss during restore | Staged encrypted copy, non-sensitive journal with `staged`/`db_swapped`/`files_swapped`/`committed`, old vault kept aside, startup recovery finishes or reverses the swap |

## Out of scope

- Physical access to an **unlocked** device.
- Root, custom ROM, malicious system software or a compromised OS. Backups,
  Keystore guarantees and screenshot protection are all weaker there.
- Forgetting both the vault password and the recovery key: the vault is
  intentionally unrecoverable.
- Denial of service against the local app, and hardware fault injection.

## Known gaps

- **Collection locks are UI-layer gates**, not a second key. Anyone who can read
  the SQLite file still needs the master key, but the lock itself adds no
  cryptographic separation.
- **Temporary decrypted files** for viewing/sharing live in app-private cache;
  deletion on flash is not physical erasure. See [PRIVACY.md](../PRIVACY.md).
- **Legacy fast verifiers** for duress/hidden dispatch are salted SHA-256; they
  protect only which decoy space opens, never the real vault key. KDF v1
  parameters (3 / 64 MiB / 4) are weaker than v2 (4 / 96 MiB / 4); older vaults
  upgrade after a successful unlock, but old backups retain their KDF version.
- **Autofill** cannot prove domain ownership offline: there is no asset-links
  style verification, so an association is trusted only when it matches exactly,
  and no dataset is offered otherwise. No inline suggestions and no per-fill
  biometric.
- **Tamper detection** is best-effort and does not resist an attacker who can
  rewrite app-private preferences.
- **No independent audit or external penetration test** has been performed. The
  code uses standard primitives but has not been formally reviewed.
- **1.12.0 device verification is outstanding**, including fresh-install
  restore and interrupted-restore recovery. Automated results are recorded in
  [TESTING.md](TESTING.md) by the main agent.
- Release builds on the local host have **R8 disabled** because of memory
  limits; the APK is larger and unobfuscated. This is not a crypto weakness, but
  it removes code-obfuscation friction.
- No passkeys, no SQLCipher full-database encryption and no Shamir sharing of the
  raw vault key.

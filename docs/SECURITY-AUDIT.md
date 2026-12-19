# Security review status

This is a summary of security review items incorporated into the 1.12.0 branch,
not an independent audit or a penetration-test report. No certification is
claimed.

## Fixes incorporated from review PRs #3 and #4

| Item | What changed |
| --- | --- |
| Constant-time verifier comparison | Duress/decoy verifier in `SessionManager` and hidden verifier in `LockerApp` now compare with `MessageDigest.isEqual` instead of a short-circuiting byte comparison, so a wrong guess does not reveal how much of it matched. Wiping of derived buffers happens in `finally` blocks. |
| Failed-attempt counting across all lock paths | Wrong guesses offered through the decoy, hidden and per-collection lock screens are counted against the real vault's failed-attempt counter. `bumpAttempt()` increments and commits synchronously before the comparison, and an `attemptLock` mutex prevents two concurrent guesses from losing an increment. Progressive backoff and the optional erase-after-N rule apply. |
| Dependency patching | `.github/dependabot.yml` was added: weekly grouped Gradle and GitHub Actions updates. |

## Already present on main before this branch

- Full-history Gitleaks in CI, plus a working-tree scan and a release-artifact
  scan; GitHub secret scanning and push protection. Details in
  [SECURITY-SCANNING.md](../SECURITY-SCANNING.md).
- Strict autofill association rules, full archive verification with resource
  limits, and sample-only safety gates are features of this branch rather than
  findings from those PRs.

## What was not applied

- A PR #3 suggestion to delete binary images was **skipped**. No binary assets
  were deleted as part of these security fixes; the repository's existing
  images remain. This document does not speculate about the reviewer's rationale.
- No finding was silently downgraded or disabled to make a check pass. Lint is
  configured with `abortOnError = false` in the existing build file, and R8
  remains disabled locally for memory reasons; neither change was made to hide a
  security warning.

## Gitleaks and CI caveat

The secret-scan workflows are configured to cover all branches and tags, the
working tree, and release artifacts. **This documentation pass did not run
Gitleaks, the unit tests, lint, or a release build**, and no clean-scan result is
asserted here. CI remains the authoritative gate; see
[TESTING.md](TESTING.md) for the placeholder results table the main agent fills.

## Informal OWASP MASVS mapping

Reference: OWASP Mobile Application Security Verification Standard (MASVS). This
mapping is for orientation only; it is not a conformance claim.

| Area | Reviewed | Gap / note |
| --- | --- | --- |
| Storage (MASVS-STORAGE) | AES-256-GCM for items and files; wrapped keys; SQLite holds only ids/types/timestamps/ciphertext; offline encrypted backups | Temporary decrypted cache files on flash; no guaranteed physical erasure |
| Cryptography (MASVS-CRYPTO) | Argon2id v1/v2, AES-256-GCM with AAD, SHA-256, standard libraries only | KDF v1 params are weaker than v2; old backups keep their KDF version; no independent cryptographic review |
| Authentication (MASVS-AUTH) | Password/recovery unlock, constant-time decoy/hidden verifiers, failed-attempt counting, Android Keystore biometrics | No per-fill biometric for autofill; forgotten password plus recovery key is unrecoverable by design |
| Network (MASVS-NETWORK) | Network access off by default; `INTERNET`/`ACCESS_NETWORK_STATE` used only by the optional updater; no account, telemetry or vault upload | Verification is local outside an explicit update check |
| Platform interaction (MASVS-PLATFORM) | Strict autofill host/package matching; no dataset for unverified associations; screenshot protection; offline QR transfer | No asset-links style verification is possible offline; locked collections are UI-layer only |
| Code quality and resilience (MASVS-CODE) | Pure helper tests for crypto, parsing, backup verification, restore journal, trial safety and autofill; dependabot for patching | R8 disabled on the local host; no device verification for 1.12.0 yet |
| Testing (MASVS-TESTING) | JVM unit-test suites exist; CI runs them on push/PR | No independent audit, no external penetration test, no 1.12.0 on-device results at the time of writing |

## Open security work

- Independent review / penetration test (not performed).
- Device verification of fresh-install restore, interrupted-restore recovery and
  autofill strict matching (not performed for 1.12.0).
- Cryptographic separation for collection locks, passkeys and SQLCipher are not
  implemented; see [KNOWN-LIMITATIONS.md](KNOWN-LIMITATIONS.md).
- Report vulnerabilities privately through **Security → Report a vulnerability**
  as described in [SECURITY.md](../SECURITY.md).

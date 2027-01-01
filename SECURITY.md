# Security Policy

## Supported Versions

| Version | Supported |
|---------|-----------|
| 2.3.x   | Yes       |
| 2.2.x   | Upgrade to 2.3.0 |
| 2.1.x   | Upgrade to 2.3.0 |
| 2.0.x   | Upgrade to 2.3.0 |
| 1.3.x   | Upgrade to 2.3.0 |
| 1.2.x   | Upgrade to 2.3.0 |
| 1.1.x   | Upgrade to 2.3.0 |
| 1.0.x   | Upgrade to 2.3.0 |

## Security Design Summary

- **Zero Network Permissions**: `android.permission.INTERNET` and `android.permission.ACCESS_NETWORK_STATE` are explicitly removed via `tools:node="remove"` in `app/src/main/AndroidManifest.xml`.
- **No Cloud Backups**: `android:allowBackup="false"` is combined with strict `data_extraction_rules.xml` and `backup_rules.xml` exclusions.
- **No Third-Party SDKs**: Only official AndroidX / Google libraries (`Compose`, `Media3`, `Biometric`, `Lifecycle`, `AppCompat`, `Core`) are compiled into the app.
- **Authenticated Chunked Encryption (`FCV1`)**:
  - Key derivation: `PBKDF2WithHmacSHA256` (`600,000` iterations for new/rotated keys; bounds-checked `210,000..2,000,000` for legacy `v1.0.0` compatibility, 32-byte random salt) -> AES-256-GCM wrapped 256-bit Master Vault Key (MVK).
  - Per-file keys: `HMAC-SHA256(MVK, fileSalt || "FCV1-FEK")`.
  - Chunk encryption: 64 KiB AES-256-GCM chunks with unique 12-byte nonces (`noncePrefix || chunkIndex`) and 13-byte authenticated AAD (`"FCV1" || chunkIndex || isFinal`).
- **Stealth Multi-Vault Isolation (`v2.0.0`)**:
  - Up to 10 independent vaults share random-UUID `blobs/` while isolating headers (`slots/<uuid>.hdr`), encrypted catalogs (`slots/<uuid>.idx`), per-vault storage usage counters, and backups.
  - Password unlock evaluates all headers concurrently on `Dispatchers.Default` without storing any password or hash.
  - Duplicate passwords across vaults are rejected (with a neutral error during password rotation to preserve plausible deniability).
  - Hardware biometrics strictly bind to the primary vault only; secondary vaults never bind biometric keys.
- **Hardware-Authenticated Biometrics**: Requires `BIOMETRIC_STRONG` (`CryptoObject`, `StrongBox` with TEE fallback, `setUnlockedDeviceRequired(true)`, GCM AAD `"FCV1_MVK_BIO"`) or API 30+ hardware-gated `DEVICE_CREDENTIAL`. Unauthenticated fallback keys are disallowed.
- **OpSec Hardening & Integrity Auditing (`v2.3.0`)**:
  - **Per-vault encrypted preferences**: display/sort/UI preferences live strictly inside each vault's encrypted `index.enc` / `slots/<uuid>.idx` (never leaking hidden vault state into global `vault_prefs.json`).
  - **Monotonic brute-force lockout**: combines `SystemClock.elapsedRealtime()` with `BOOT_COUNT` to resist wall-clock rollback attacks.
  - **Offline Failed Unlock Log**: zero-camera, strictly local 20-event ring buffer shown only inside the primary vault.
  - **Deep GCM Scrub & Backup Audit**: **Vault Doctor** verifies `FCV1` AES-256-GCM chunk authentication tags across local blobs and external SAF backups strictly within the active vault's `VaultIndex` (never scanning `blobs/` or `thumbs/` globally).
- **MVK-Sealed Ephemeral RAM Resume (`v2.1.0`)**: Instant `0s` lock on `ACTION_SCREEN_OFF` is preserved even during active transfers (stopping decrypted media playback unconditionally). Passive locks seal only minimal opaque IDs/offsets in RAM using AES-256-GCM under `(MVK, AAD = "FCV1_RESUME:<vaultId>")` with a 120-second `elapsedRealtime()` reaper; zero plaintext `vaultId`, filenames, `searchQuery`, or disk activity logs (`mtime` remains untouched on read-only viewing). Wrong-vault unlocks silently wipe the checkpoint.
- **RAM-Only Viewers & Kernel `memfd` PDF Rendering**: Media players, image viewer, DOCX/XLSX/TXT readers, and the native `PdfRenderer` viewer operate strictly in memory without writing plaintext temp files to disk (using kernel `Os.memfd_create` on API 30+ for PDFs).
- **Android / Google Side-Channel Protections**: `FLAG_SECURE` applied to `MainActivity` and every `Dialog` / `ModalBottomSheet` window via `HardenDialogWindow`, `IME_FLAG_NO_PERSONALIZED_LEARNING` on all text inputs, `OutlinedSecureTextField` (anti-clipboard), Autofill/ContentCapture/Assistant/non-tool Accessibility (`ACCESSIBILITY_DATA_SENSITIVE_YES`) blocked, `allowAudioPlaybackCapture="false"` + `ALLOW_CAPTURE_BY_NONE`, `SurfaceView.setSecure(true)`, `EmojiCompatInitializer` and `ProfileInstallReceiver` stripped, `taskAffinity=""` + `singleTop`, `VISIBILITY_SECRET` foreground transfer notifications (zero filenames exposed), and R8 minification enabled in release builds.

## Verifying a Build

```bash
./gradlew testDebugUnitTest assembleDebug assembleRelease

# Confirm INTERNET and ACCESS_NETWORK_STATE are absent in merged manifests
grep -nE "INTERNET|ACCESS_NETWORK_STATE|allowBackup|usesCleartextTraffic|uses-permission" \
  app/build/intermediates/merged_manifest/release/processReleaseMainManifest/AndroidManifest.xml
```

## Reporting a Vulnerability

If you discover a security or cryptographic issue:

1. **Do not open a public GitHub issue** containing exploit details.
2. Report it privately using **GitHub Security Advisories** (*Security -> Advisories -> Report a vulnerability*) on this repository.
3. Include a clear description, affected version, reproduction steps, and (if possible) a proposed fix.

Please allow reasonable time for triage and a patched release before public disclosure.

# Changelog

All notable changes to **Encrypted Files** will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [1.1.0] - 2026-12-24

### Security
- **Eliminated unauthenticated Keystore fallback**: Removed `setUserAuthenticationRequired(false)` and silent downgrades from Class 3 biometrics. Biometric unlock now strictly requires hardware-enforced `BIOMETRIC_STRONG` (`CryptoObject` with `StrongBox` attempt + TEE fallback, `setUnlockedDeviceRequired(true)`, and GCM AAD `"FCV1_MVK_BIO"`) or API 30+ hardware-gated `DEVICE_CREDENTIAL`.
- **Blocked Android & Google OS side channels**:
  - Injected `IME_FLAG_NO_PERSONALIZED_LEARNING` and stripped `TYPE_TEXT_FLAG_AUTO_CORRECT` globally via `InterceptPlatformTextInput` so Gboard and third-party IMEs stay in incognito mode.
  - Blocked Google Autofill (`IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS`), Android System Intelligence / ContentCapture (`IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS`), Google Assistant / Gemini screen context (`onProvideAssistData` / `onProvideAssistContent`), and non-tool Accessibility scraping (API 34+ `ACCESSIBILITY_DATA_SENSITIVE_YES`).
  - Blocked decrypted audio capture (`android:allowAudioPlaybackCapture="false"` + Media3 `ALLOW_CAPTURE_BY_NONE`).
  - Explicitly marked Media3 `PlayerView`'s `SurfaceView` secure (`setSecure(true)`) and `DialogProperties(securePolicy = SecureFlagPolicy.SecureOn)`.
  - Migrated all Master Password inputs to `OutlinedSecureTextField` (disables clipboard copy/cut even when revealed, clears `TextFieldState` immediately on submit and dispose).
  - Removed `EmojiCompatInitializer` (eliminates cold-start Binder IPC to Google Play Services Fonts) and stripped exported `ProfileInstallReceiver` from the merged manifest.
  - Added `android:taskAffinity=""` and `android:launchMode="singleTop"` to `MainActivity` to mitigate StrandHogg task hijacking on Android 8–9.
- **Path traversal & URI hardening**: Enforced strict UUID-`.fcv` regex validation and canonical directory containment in `VaultRepository.resolveBlobFile`, `parseIndex`, `inspectBackupTree`, and `EncryptedVaultDataSource.open`. Capped `vault_header.json` restore reads to 64 KiB and rejected negative backup file sizes.
- **Strengthened KDF & unlock protection**: Raised default `PBKDF2-HMAC-SHA256` cost to `600,000` iterations (preserving compatibility with `v1.0.0` `210,000`-iteration vaults), enforced strict `kdfIterations` bounds (`210,000..2,000,000`) to block downgrade/DoS headers, raised minimum new Master Password length to `8` characters, added persisted exponential backoff against brute-force unlock attempts, and revoked biometric bindings on Master Password change.
- **Enabled R8 release hardening**: Turned on `isMinifyEnabled = true` and `isShrinkResources = true` for `release` builds with minimal keep rules.
- **Improved memory hygiene**: Zeroed `index.enc` plaintext byte buffers in `finally`, recycled decoded `Bitmap` instances on `ImageViewerDialog` dispose, added a 64 MiB safety cap for in-memory image decoding, and masked image `contentDescription`.

### Fixed
- **Auto-lock background & lifecycle bypasses**: Added a real background coroutine timer for delayed auto-lock (`30 sec` / `2 min`), paused decrypted audio immediately on background, enforced lock on `ACTION_SCREEN_OFF`, bounded the system picker grace window to 60s, guaranteed post-transfer locking when a transfer completes in background, and added a monotonic `sessionEpoch` guard so `lockVault()` cancels in-flight jobs and discards stale coroutine results.
- **FCV1 header validation & 64-bit overflow**: Verified header reserved bytes are zero, asserted `plaintextLength <= fileSize - HEADER_SIZE - GCM_TAG_BYTES` with `Math.addExact`/`Math.multiplyExact` in `RandomAccessReader`, and rejected negative lengths in `readAt`.
- **Atomic backup metadata writes**: Staged `vault_header.json` / `index.enc` to a `.tmp` safety copy before overwriting existing backup files via `"wt"` so mid-write USB disconnects never leave a backup without its header.
- **Plaintext export confirmation & import notice**: Added explicit confirmation dialogs before exporting unencrypted files/folders and clarified that imported originals remain untouched on external storage.

## [1.0.0] - 2026-12-24

### Added
- **Encrypted local vault (`FCV1` format)** using pure JVM `AES-256-GCM` chunked encryption (64 KiB chunks), per-file `HMAC-SHA256` keys, unique per-chunk nonces, authenticated AAD, and `PBKDF2-HMAC-SHA256` (210,000 iterations) key wrapping.
- **Zero-network privacy hardening**: explicit manifest removal of `INTERNET` and `ACCESS_NETWORK_STATE`, `android:allowBackup="false"`, cloud/device-transfer exclusion rules, `usesCleartextTraffic="false"`, and `FLAG_SECURE`.
- **100% internal RAM-only media players**:
  - Custom Media3 `EncryptedVaultDataSource` (`vault://`) with `O(1)` random-access chunk seek (including multi-GB files > 2.14 GB).
  - Fullscreen video player, docked audio mini-player bar, and expandable audio control sheet.
  - In-memory image viewer with pinch-to-zoom, pan, and double-tap zoom.
- **Recursive bulk folder import** via Storage Access Framework (`OpenDocumentTree` + `DocumentsContract`) preserving nested subfolders, skipping `.nomedia`, with cycle protection and live progress reporting.
- **Incremental encrypted backup & full vault restore (50 GB+ ready)**: copies only new or changed encrypted `.fcv` blobs with resumable transfers, removes orphaned blobs, strips device-local biometric keys from backups, verifies Master Password before restoring, and checks storage headroom.
- **On-demand plaintext export** for single files (`CreateDocument`) and nested folder trees (`OpenDocumentTree`) using constant-memory streaming decryption with cancellation support.
- **Full-screen Settings screen**:
  - Master Password rotation (instant MVK re-wrap without re-encrypting vault files).
  - Biometric unlock (`AndroidKeyStore` Class 3 `CryptoObject` with Class 2 / device credential fallback) and auto-prompt toggle.
  - Configurable background auto-lock delay (`Immediate`, `30 sec`, `2 min`).
  - Live encrypted storage overview, backup trigger, and verified privacy/player summary.
- **Visual identity**: renamed app to **Encrypted Files**, added obsidian-midnight Material 3 theme, Home hero summary card, and adaptive + Android 13+ monochrome themed launcher icons.
- **Unit test suite** (`14` tests covering `FCV1` round-trips, seeking, >2 GB-safe streaming decryption/cancellation, tampering, truncation, password rotation, recursive folder planning, and incremental backup diffing).

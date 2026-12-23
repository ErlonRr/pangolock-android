# Changelog

All notable changes to **Encrypted Files** will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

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

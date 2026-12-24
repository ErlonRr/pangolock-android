# Encrypted Files

**A zero-network, offline-first encrypted local vault for Android with integrated RAM-only audio, video, and image playback.**

![Version](https://img.shields.io/badge/version-1.2.0-2DD4BF)
![Android](https://img.shields.io/badge/Android-API%2026%2B-3DDC84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-2.2.10-7F52FF?logo=kotlin&logoColor=white)
![Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4)
![Media3](https://img.shields.io/badge/Media3-ExoPlayer-00BFA5)
![Network](https://img.shields.io/badge/INTERNET%20Permission-None-0F766E)
![License](https://img.shields.io/badge/License-MIT-blue)

---

## Overview

**Encrypted Files** stores private videos, audio recordings, photos, and documents inside Android's sandboxed app storage (`filesDir/vault/`), encrypted with **AES-256-GCM** using a chunked streaming format (`FCV1`).

It is built specifically for users who do **not** want to trust third-party gallery/vault apps with cloud sync, analytics, ads, or opaque native SDKs:

- **Zero network capability** — `android.permission.INTERNET` and `android.permission.ACCESS_NETWORK_STATE` are explicitly stripped via `tools:node="remove"` in the manifest.
- **Zero exported receivers & zero Play Services font IPC** — `EmojiCompatInitializer`, `ProfileInstallerInitializer`, and `ProfileInstallReceiver` are stripped from the merged manifest.
- **Zero analytics, ads, or third-party SDKs** — depends exclusively on official AndroidX / Google libraries (`Compose`, `Media3`, `Biometric`, `Lifecycle`, `AppCompat`, `Core`) and `JUnit` for unit tests.
- **No cloud backup leakage** — `android:allowBackup="false"` plus explicit `dataExtractionRules` and `fullBackupContent` excluding every domain.
- **OS & Google side-channel hardening** — incognito keyboard (`IME_FLAG_NO_PERSONALIZED_LEARNING`), `OutlinedSecureTextField` (no clipboard copy/cut even when revealed), Autofill/ContentCapture/Assistant/Accessibility scraping blocked, `allowAudioPlaybackCapture="false"`, `SurfaceView.setSecure(true)`, and `FLAG_SECURE`.
- **R8 release hardening** — `isMinifyEnabled = true` and `isShrinkResources = true` enabled for release builds.

> **Language note:** The cryptographic engine, codebase, and documentation are in English. The current Android UI copy is in Italian (`v1.0.0`).

---

## Features

- **Encrypted Nested Vault**
  - Create custom folders and nested subfolders with breadcrumb navigation.
  - All metadata (folder tree, filenames, MIME types, sizes, durations) lives inside an encrypted catalog (`index.enc`).
  - Encrypted blobs are stored under random UUID filenames (`blobs/<uuid>.fcv`) — no original filenames or extensions on disk.
  - Global live search and quick filter chips (`All`, `Video`, `Audio`, `Photos`, `Files`) with counts.

- **100% Internal Streaming Media Players (RAM-Only)**
  - **Video Player**: Fullscreen AndroidX Media3 (`ExoPlayer`) backed by a custom `EncryptedVaultDataSource` (`vault://<blob>`). Supports O(1) random-access seek on multi-GB files, live `1×–4×` pinch-to-zoom & pan, Fit/Fill toggle, and dynamic system-bar insets (`navigationBarsPadding` / `statusBarsPadding`) with zero plaintext written to disk.
  - **Audio Player**: Integrated Media3 playback with a docked mini-player bar and an expandable player sheet (seek slider, `-10s` / `+10s`, play/pause, stop).
  - **Swipeable Image Viewer**: Decoded directly in RAM via `BitmapFactory.decodeByteArray` with horizontal swipe navigation, pinch-to-zoom, pan, and double-tap zoom (`1× ↔ 2.5×`). Byte buffers are zeroed (`Arrays.fill`) and bitmaps recycled on close or lock.
  - **PDF Viewer**: Native Android `PdfRenderer` fed via `StorageManager.openProxyFileDescriptor` directly from `ChunkedVaultCrypto.RandomAccessReader` — zero temporary plaintext files on disk and zero third-party PDF libraries.

- **Lightweight Encrypted Thumbnails & File Management**
  - Optional `256×256` WebP encrypted thumbnails (`vault/thumbs/<id>.fct`, ~15–25 KB each) cached in a bounded 16 MiB RAM LRU cache cleared on lock.
  - Multi-select (long-press), bulk delete, move between nested folders, sorting (`Newest`, `Name A–Z`, `Size`, `Type`), and 1-tap List / 2-column Grid toggle.
  - **Share to Encrypted Files**: Accepts `ACTION_SEND` / `ACTION_SEND_MULTIPLE` intents and queues shared items until the vault is unlocked.

- **Recursive Bulk Folder Import**
  - Import entire nested directory trees via Storage Access Framework (`OpenDocumentTree` + `DocumentsContract`) while preserving subfolder structure and skipping `.nomedia` files.
  - Includes cycle/depth protection, batched encrypted index updates, per-file error resilience, and live progress reporting.

- **Incremental Encrypted Backup & Restore (50 GB+ Ready)**
  - Avoids monolithic ZIP files (no 4 GB FAT32 USB limits, no duplicate 50 GB scratch space).
  - Copies only new or size-mismatched encrypted `.fcv` blobs via 256 KiB streaming buffers to internal storage, SD cards, or external USB-C SSDs/flash drives.
  - Fully resumable if cancelled or interrupted; removes orphaned backup blobs and writes `index.enc` and sanitized `vault_header.json` last.
  - Device-local biometric bindings are stripped from backups so you can restore on a fresh install or another device using your Master Password.
  - Restore verifies the Master Password *before* copying data and checks available storage headroom.

- **On-Demand Plaintext Export**
  - Export any single file (`CreateDocument`) or an entire nested folder tree (`OpenDocumentTree`) using constant-memory 64 KiB streaming decryption (`ChunkedVaultCrypto.decryptStream`) with cancellation support.

- **Dedicated Settings & Biometric Unlock**
  - **Master Password rotation**: Re-wraps only the 32-byte Master Vault Key with a fresh salt and IV — instant even on a 50 GB vault, preserving existing biometric bindings.
  - **Biometric Unlock**: Uses `AndroidKeyStore` AES-256-GCM keys with `BiometricPrompt` Class 3 (`BIOMETRIC_STRONG` + `CryptoObject`), gracefully falling back to Class 2 / device credential gated Keystore keys on devices that require it.
  - **Auto-prompt biometrics on launch** (toggleable) and configurable **auto-lock delay** (`Immediate`, `30 sec`, `2 min`).
  - Screen stays awake (`FLAG_KEEP_SCREEN_ON`) and background auto-lock pauses automatically during active bulk transfers.

---

## Cryptographic Architecture (`FCV1`)

All cryptographic primitives use standard JVM/Android APIs (`javax.crypto`, `java.security.SecureRandom`, `AndroidKeyStore`). No custom ciphers.

### Key Hierarchy

```text
Master Password
   └─ PBKDF2-HMAC-SHA256 (600,000 iterations for new/rotated keys; 210,000 legacy read support)
        └─ Key Encryption Key (KEK, 256-bit)
             └─ AES-256-GCM (12-byte random IV, AAD = "FCV1_MVK_PWD")
                  └─ Master Vault Key (MVK, 256-bit random)
                       └─ HMAC-SHA256(MVK, fileSalt || "FCV1-FEK")
                            └─ Per-File Encryption Key (FEK, 256-bit, unique per file)
```

- Neither the Master Password nor the plaintext MVK is ever persisted to disk.
- The active MVK is held exclusively in RAM inside `VaultSession` and wiped with zeros (`Arrays.fill`) on lock.
- Optional biometric unlock wraps the same MVK under an `AndroidKeyStore` AES-256-GCM key (`setInvalidatedByBiometricEnrollment(true)` for Class 3 strong keys).

### `FCV1` Binary File Layout

| Offset | Size | Field | Description |
|--------|------|-------|-------------|
| `0..3` | 4 B | Magic | ASCII `"FCV1"` |
| `4..5` | 2 B | Version | Big-endian `Short` (`1`) |
| `6..9` | 4 B | `chunkSize` | Big-endian `Int` (default `65,536` = 64 KiB) |
| `10..17` | 8 B | `plaintextLength` | Big-endian `Long` (supports files > 2 GB / multi-GB video) |
| `18..33` | 16 B | `fileSalt` | Random salt per file |
| `34..37` | 4 B | `noncePrefix` | Random 32-bit prefix per file |
| `38..43` | 6 B | Reserved | Zero bytes |
| `44..` | variable | Chunks | Sequential AES-256-GCM ciphertext + 16-byte authentication tag |

- **Per-chunk nonce (12 bytes)**: `noncePrefix (4B) || chunkIndex (8B big-endian)` — strictly unique per chunk per file.
- **Per-chunk AAD (13 bytes)**: `"FCV1" (4B) || chunkIndex (8B big-endian) || isFinal (1B: 1 or 0)` — prevents chunk reordering, splicing, or truncation.
- **Zero-byte files** contain one authenticated empty final chunk (16-byte GCM tag).
- **Random-access seek** computes exact chunk offset in `O(1)` time: `44 + chunkIndex * (chunkSize + 16)`.

---

## Verify the Zero-Network Guarantee

Build the project and inspect the merged Android manifest yourself:

```bash
./gradlew assembleDebug assembleRelease

# Debug manifest check
grep -nE "INTERNET|ACCESS_NETWORK_STATE|allowBackup|usesCleartextTraffic|uses-permission" \
  app/build/intermediates/merged_manifest/debug/processDebugMainManifest/AndroidManifest.xml

# Release manifest check
grep -nE "INTERNET|ACCESS_NETWORK_STATE|allowBackup|usesCleartextTraffic|uses-permission" \
  app/build/intermediates/merged_manifest/release/processReleaseMainManifest/AndroidManifest.xml
```

Expected permissions in the merged manifest:
- `android.permission.USE_BIOMETRIC`
- `android.permission.USE_FINGERPRINT`
- `<package>.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` (internal AndroidX broadcast protection)

Neither `INTERNET` nor `ACCESS_NETWORK_STATE` is present.

---

## Building from Source

### Prerequisites
- **JDK 17+** (or Android Studio's bundled JBR)
- **Android SDK 36** (`platforms;android-36`, `build-tools;36.0.0`)
- Android device or emulator running **Android 8.0 (API 26)** or newer

### Commands

```bash
# Run unit tests
./gradlew testDebugUnitTest

# Build debug APK
./gradlew assembleDebug
# Output: app/build/outputs/apk/debug/app-debug.apk

# Build unsigned release APK
./gradlew assembleRelease
# Output: app/build/outputs/apk/release/app-release-unsigned.apk

# Install debug build over USB
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

### Signed Release APK (Recommended for Daily Use)

Generate a private release keystore once (keep it safe and **never** commit it):

```bash
keytool -genkeypair -v -keystore release.jks -alias encryptedfiles \
  -keyalg RSA -keysize 4096 -validity 10000
```

Create a gitignored `keystore.properties` in the project root:

```properties
storeFile=release.jks
storePassword=YOUR_STORE_PASSWORD
keyAlias=encryptedfiles
keyPassword=YOUR_KEY_PASSWORD
```

Then build the signed, R8-minified release APK (~3 MB):

```bash
./gradlew assembleRelease
# Output: app/build/outputs/apk/release/app-release.apk
```

---

## Project Structure

```text
app/src/
├── main/
│   ├── AndroidManifest.xml          # Strips INTERNET/ACCESS_NETWORK_STATE, disables backup
│   ├── java/com/localvault/encryptedfiles/
│   │   ├── MainActivity.kt          # FLAG_SECURE, SAF pickers, BiometricPrompt, lifecycle lock
│   │   ├── crypto/
│   │   │   ├── ChunkedVaultCrypto.kt    # Pure JVM FCV1 streaming AEAD + O(1) random-access reader
│   │   │   ├── VaultHeaderCrypto.kt     # Pure JVM PBKDF2-HMAC-SHA256 + MVK wrap/rotation
│   │   │   ├── VaultKeyManager.kt       # vault_header.json persistence & portable export
│   │   │   ├── BiometricHelper.kt       # Class 3 / Class 2 / device credential availability
│   │   │   ├── BiometricKeyWrapper.kt   # AndroidKeyStore key wrapping
│   │   │   └── VaultSession.kt          # In-RAM MVK holder with zero-wipe
│   │   ├── data/
│   │   │   ├── VaultModels.kt           # Folder, item, media type & filter models
│   │   │   ├── VaultRepository.kt       # Encrypted index, bulk import, backup, restore, export
│   │   │   ├── TreeImportPlanner.kt     # Pure JVM recursive folder traversal planner
│   │   │   ├── BackupSyncPlanner.kt     # Pure JVM incremental backup diff planner
│   │   │   └── VaultPreferences.kt      # Non-secret UI preferences (auto-lock, auto-prompt)
│   │   ├── player/
│   │   │   ├── EncryptedVaultDataSource.kt  # Custom Media3 DataSource (vault:// scheme)
│   │   │   └── VaultPlayerController.kt     # ExoPlayer state & lifecycle controller
│   │   └── ui/
│   │       ├── VaultTheme.kt            # Obsidian-midnight Material 3 color palette & typography
│   │       ├── VaultViewModel.kt        # State management & transfer orchestration
│   │       ├── VaultSetupScreen.kt      # First-run setup & restore from backup dialog
│   │       ├── VaultUnlockScreen.kt     # Auto-biometric & Master Password unlock screen
│   │       ├── VaultHomeScreen.kt       # Hero card, nested folders, filters, search, progress card
│   │       ├── SettingsScreen.kt        # Biometrics, auto-lock, password rotation, backup, privacy
│   │       ├── MediaPlayers.kt          # Video dialog, audio mini-player/sheet, zoomable image viewer
│   │       └── FormatUtils.kt           # File size & duration formatting
│   └── res/                             # Adaptive & monochrome icons, backup exclusion rules, themes
└── test/java/com/localvault/encryptedfiles/
    ├── crypto/ChunkedVaultCryptoTest.kt
    ├── crypto/VaultHeaderCryptoTest.kt
    ├── data/BackupSyncPlannerTest.kt
    └── data/TreeImportPlannerTest.kt
```

---

## Threat Model & Limitations

### Protected Against
- Other non-privileged apps reading media files, thumbnails, or folder structure.
- System media scanners (Gallery / Google Photos) indexing private files.
- Accidental cloud backup uploads (Google Auto Backup / device-to-device transfer).
- Network exfiltration (no `INTERNET` permission in the OS manifest).
- Ciphertext tampering, chunk reordering, or truncation (authenticated AES-256-GCM with chunk index AAD).
- Screenshots, screen recordings, and app-switcher previews (`FLAG_SECURE`).

### Not Protected Against
- **Uninstalling or clearing app data without a backup**: Android permanently deletes `filesDir/vault/`. Always maintain an incremental encrypted backup on external storage or a PC.
- **Forgetting the Master Password**: There is no recovery key, cloud account, or backdoor.
- **Rooted devices / physical compromise while unlocked**: A compromised OS or active debugger can inspect RAM while the vault is unlocked.
- **File size / count leakage**: Individual encrypted blob sizes closely reflect original plaintext sizes (plus 44-byte header and 16-byte tag per 64 KiB chunk).
- **Backup snapshots after password rotation**: Rotating your Master Password updates the local vault header; previously exported backups remain locked with the old password until you run an incremental backup update.

---

## Security

See [SECURITY.md](SECURITY.md) for the security overview, independent verification steps, and vulnerability reporting instructions.

## Changelog

See [CHANGELOG.md](CHANGELOG.md) for release notes.

## License

Released under the [MIT License](LICENSE).

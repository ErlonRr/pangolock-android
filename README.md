<div align="center">

<img src="docs/pangolock-icon.png" alt="Pangolock — Encrypted Files" width="144" />

<h1>Pangolock — Encrypted Files</h1>

<p><strong>A 100% offline encrypted local vault for Android.</strong><br/>
Named <strong>Pangolock</strong> on your phone for everyday discretion, with built-in RAM-only players and readers.</p>

<p>
  <img src="https://img.shields.io/badge/100%25_No_Internet-0F766E?style=flat-square&logo=wifi&logoColor=white" alt="100% No Internet" />
  <img src="https://img.shields.io/badge/100%25_Local-0B1626?style=flat-square" alt="100% Local" />
  <img src="https://img.shields.io/badge/No_Analytics-0F766E?style=flat-square" alt="No Analytics" />
  <img src="https://img.shields.io/badge/100%25_Built--in_Player_·_Viewer_·_Reader-155E75?style=flat-square" alt="100% Built-in Player, Viewer, Reader" />
</p>

<p>
  <img src="https://img.shields.io/badge/Version-2.1.0-2DD4BF?style=flat-square" alt="Version 2.1.0" />
  <img src="https://img.shields.io/badge/AES--256--GCM-FCV1-38BDF8?style=flat-square" alt="AES-256-GCM" />
  <img src="https://img.shields.io/badge/Stealth-Multi--Vault-0EA5E9?style=flat-square" alt="Stealth Multi-Vault" />
  <img src="https://img.shields.io/badge/Languages-7-334155?style=flat-square" alt="7 Languages" />
  <img src="https://img.shields.io/badge/Android-8.0%2B_(API_26%2B)-3DDC84?style=flat-square&logo=android&logoColor=white" alt="Android 8.0+" />
  <img src="https://img.shields.io/badge/License-MIT-3B82F6?style=flat-square" alt="MIT License" />
</p>

</div>

---

## Why Pangolock?

- **Discreet by name & design** — Appears on your phone launcher as **Pangolock** (not *"Encrypted Files"*), with a minimal dark armored-pangolin icon that doesn't draw attention.
- **Physically offline** — `INTERNET` and `ACCESS_NETWORK_STATE` permissions are explicitly stripped from the manifest. Android itself blocks any network access.
- **Zero external apps needed** — Watch videos, listen to audio, browse photos, and read PDF, DOCX, XLSX, and TXT files entirely inside the app in RAM — no gallery history, no temp files on disk.
- **Stealth Multi-Vault** — Keep up to 10 completely separate vaults unlocked only by their own Master Password. Biometrics open only the primary vault.
- **Zero third-party SDKs** — Built exclusively with standard AndroidX, Media3, and JVM/Android cryptographic APIs. No ads, no analytics, no cloud accounts.

---

## Features

### 100% Built-in RAM-Only Players & Readers
- **Video Player (Media3 / ExoPlayer)** — Streams directly from encrypted chunks (`vault://`) with `O(1)` seek on multi-GB videos, frosted Play/Pause overlay, `-10s` / `+10s` fade seek zones, horizontal swipe to switch videos, `1×–4×` pinch-to-zoom & pan, Fit/Fill, playback speed (`0.75×–2×`), 1-tap rotate, touch-lock, and automatic screen-on only while playing.
- **Audio Player** — Integrated Media3 playback with a docked mini-player bar and expandable player sheet (`-10s` / `+10s`, seek slider, play/pause, stop).
- **Photo Viewer** — Decoded directly in RAM with 3-slot `±1` neighbor preload for instant swiping, `1×–5×` pinch-to-zoom, double-tap zoom, clamped panning, tap-to-toggle vertical side-fade `<` / `>` buttons, and quick Favorite / Info / Delete actions.
- **PDF Viewer** — Native Android `PdfRenderer` backed by kernel `Os.memfd_create` on API 30+ (proxy descriptor fallback on older Android), smooth vertical scroll + pinch-to-zoom, **Night / dark-invert mode**, tappable jump-to-page, and overlay fast scroller.
- **Document Reader (`DOCX`, `XLSX`, `TXT`/code)** — Zero-dependency RAM-only parser with ZIP-bomb & XXE limits, inline **search highlighting** with `↑ / ↓` match jump, font-size controls, **Sepia reading mode**, DOCX headings/bullets/tables, multi-sheet XLSX tables, and fast scroller.

### Stealth Multi-Vault (`v2.0.0+`)
- **Up to 10 independent vaults** sharing random-UUID `blobs/` while isolating headers (`slots/<uuid>.hdr`), encrypted catalogs (`slots/<uuid>.idx`), per-vault storage usage counters, and backups.
- **Hidden trigger** — Tap `Pangolock v2.1.0 ⓘ` at the bottom of **either the Unlock screen or Settings** once for harmless app info, or **5× rapidly** to create a new hidden vault (or restore an encrypted backup into one).
- **Primary-only biometrics** — Hardware fingerprint/face unlock always opens the primary vault only; secondary vaults never bind biometric keys.
- **Parallel constant-timing unlock** — Evaluates all vault headers concurrently without storing any password or hash. Prevents duplicate passwords across vaults.

### Encrypted Previews & Smart Organization
- **Folder-scoped recursive filters & always-visible breadcrumbs** — Filter chips (`All`, `Favorites`, `Video`, `Audio`, `Photos`, `Files`) and search operate recursively inside the current folder subtree by default, with live subtree counts, relative subfolder paths, and a 1-tap `This folder ↔ All vault` switch.
- **Pixel-safe overlay fast scroller** — Single-edge draggable scrollbar (configurable **Right / Left**) with floating `% + context` pill, zero layout-width loss, and bounded gesture exclusion.
- **Smart organization** — Sorting (`Newest`, `Name A–Z`, `Size`, `Type`), 3-mode view toggle (`List → 2-col Cards → 3-col Compact Grid`), recursive folder sizes, Favorites (`★`), multi-select, and hierarchical Move picker.
- **Encrypted thumbnails** — Lightweight `256×256` WebP previews (photos, videos, PDF, DOCX, XLSX, TXT) encrypted in `vault/thumbs/` and cached in a bounded 16 MiB RAM LRU cache cleared on lock.
- **Share to Pangolock** — Accepts `ACTION_SEND` and `ACTION_SEND_MULTIPLE` intents and queues shared files until unlocked.

### 50 GB+ Offline Background Transfers & Backups
- **Background transfer service** (`VaultTransferService`) with `PARTIAL_WAKE_LOCK` and privacy-safe `VISIBILITY_SECRET` notification (zero filenames exposed) keeps large imports, backups, restores, and exports running with the screen locked or app switched.
- **Recursive bulk folder import** — Import entire nested directory trees via Storage Access Framework while preserving folder structure.
- **Incremental encrypted backup & restore** — Copies only new or changed `.fcv` blobs via 256 KiB streaming buffers to internal storage, SD cards, or USB-C drives. Fully resumable, strips device-local biometric keys, verifies Master Password before restoring, and avoids 4 GB ZIP limits.
- **On-demand plaintext export** — Stream-decrypt any single file or nested folder tree when you need an unencrypted copy.

### Hardened Against OS Side Channels
- **`FLAG_SECURE` everywhere** — Applied to `MainActivity` and every `Dialog` / `ModalBottomSheet` window via `HardenDialogWindow` (blocks screenshots, screen recordings, and app-switcher previews).
- **OS & Google scraping blocked** — Incognito keyboard (`IME_FLAG_NO_PERSONALIZED_LEARNING`), anti-clipboard `OutlinedSecureTextField`, blocked Autofill, ContentCapture, Assistant/Gemini screen context, non-tool Accessibility (`ACCESSIBILITY_DATA_SENSITIVE_YES`), and `allowAudioPlaybackCapture="false"`.
- **No cloud backup leakage** — `android:allowBackup="false"` plus strict `dataExtractionRules` and `fullBackupContent` exclusions.
- **Hardware-gated biometrics & auto-lock** — Class 3 `BIOMETRIC_STRONG` (`CryptoObject`, `StrongBox` with TEE fallback) or API 30+ `DEVICE_CREDENTIAL`, configurable auto-lock delay (`Immediate`, `30 sec`, `2 min`), instant lock on `ACTION_SCREEN_OFF` (stopping decrypted media even during transfers), `EmojiCompatInitializer` & `ProfileInstallReceiver` stripped, and R8 release minification enabled.
- **MVK-sealed RAM resume checkpoint (2-min TTL)** — Instant screen-off lock (`0s`) stays intact; passive locks seal only minimal opaque pointers in RAM under `(MVK, AAD = vaultId)` (zero filenames, zero `searchQuery`, zero disk writes) so re-unlocking the same vault returns to the exact video timestamp (**paused**), PDF page, or document scroll. Unlocking a different vault silently destroys the checkpoint.
- **Opt-in Panic Shake-to-Lock** — Shake twice firmly to lock immediately and burn the resume checkpoint (OFF by default, zero extra permissions).

### 7 Languages Built In
Automatically follows your system language (with Android 13+ per-app language picker support), falling back to English:

`English` · `Italiano` · `Español` · `Français` · `Deutsch` · `简体中文` · `Русский`

---

## Encryption Overview (`FCV1`)

All cryptography uses standard JVM/Android APIs (`javax.crypto`, `SecureRandom`, `AndroidKeyStore`) — no custom ciphers:

```text
Master Password
   └─ PBKDF2-HMAC-SHA256 (600,000 iterations; 32-byte random salt)
        └─ Key Encryption Key (KEK, 256-bit)
             └─ AES-256-GCM (12-byte random IV, AAD = "FCV1_MVK_PWD")
                  └─ Master Vault Key (MVK, 256-bit random)
                       └─ HMAC-SHA256(MVK, fileSalt || "FCV1-FEK")
                            └─ Per-File Key (FEK) → 64 KiB AES-256-GCM chunks
```

- Every chunk uses a strictly unique 12-byte nonce (`noncePrefix || chunkIndex`) and 13-byte authenticated AAD (`"FCV1" || chunkIndex || isFinal`) to prevent reordering, splicing, or truncation.
- Original filenames and folder paths exist only inside the encrypted catalog (`index.enc` / `slots/<uuid>.idx`). Blobs on disk use random UUIDs.
- The active MVK stays strictly in RAM inside `VaultSession` and is wiped with zeros (`Arrays.fill`) on lock.

---

## Verify the Zero-Network Guarantee

Build the project and inspect the merged Android manifest yourself:

```bash
./gradlew assembleDebug assembleRelease

# Inspect merged release manifest permissions & backup flags
grep -nE "INTERNET|ACCESS_NETWORK_STATE|allowBackup|usesCleartextTraffic|uses-permission" \
  app/build/intermediates/merged_manifest/release/processReleaseMainManifest/AndroidManifest.xml
```

Expected permissions in the merged manifest:
- `android.permission.FOREGROUND_SERVICE`
- `android.permission.FOREGROUND_SERVICE_DATA_SYNC`
- `android.permission.WAKE_LOCK`
- `android.permission.POST_NOTIFICATIONS`
- `android.permission.USE_BIOMETRIC`
- `android.permission.USE_FINGERPRINT`
- `com.localvault.pangolock.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`

Neither `INTERNET` nor `ACCESS_NETWORK_STATE` is present.

---

## Build from Source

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

# Build release APK
./gradlew assembleRelease
# Output: app/build/outputs/apk/release/app-release-unsigned.apk (or app-release.apk if signed)

# Install over USB
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

### Signed Release APK (Recommended for Daily Use)

Generate a private keystore once (keep it safe and **never** commit it):

```bash
keytool -genkeypair -v -keystore release.jks -alias pangolock \
  -keyalg RSA -keysize 4096 -validity 10000
```

Create a gitignored `keystore.properties` in the project root:

```properties
storeFile=release.jks
storePassword=YOUR_STORE_PASSWORD
keyAlias=pangolock
keyPassword=YOUR_KEY_PASSWORD
```

Then build the signed, R8-minified release APK (~3.6 MB) with `./gradlew assembleRelease`.

> **Upgrading from `v1.3.0` (`Encrypted Files`):** Version `2.0.0` renames `applicationId` to `com.localvault.pangolock`, so it installs side-by-side cleanly as a separate app. Take an incremental encrypted backup from `v1.3.0`, restore it inside **Pangolock** (`FCV1` backups are 100% compatible), verify your files, and then uninstall the old `com.localvault.encryptedfiles` app.

---

## Good to Know (Threat Model)

- **Uninstalling deletes local data** — Android permanently removes `filesDir/vault/` on uninstall or Clear Data. Keep an incremental encrypted backup on external storage or a PC.
- **No password recovery** — There is no cloud account, reset link, or backdoor.
- **Unlocked / rooted devices** — A compromised OS or active debugger can inspect RAM while a vault is unlocked.
- **Backup snapshots after password rotation** — Rotating your Master Password updates the local vault header immediately; older backups stay encrypted under the previous password until you run an incremental backup update.

---

## More Documentation

- [SECURITY.md](SECURITY.md) — Security design details, verification steps, and vulnerability reporting.
- [CHANGELOG.md](CHANGELOG.md) — Full release history through `v2.1.0`.
- [LICENSE](LICENSE) — MIT License.

# Changelog

All notable changes to **Pangolock (Encrypted Files)** will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [2.3.0] - 2027-01-01

### Added
- **50 GB+ Engine & Media Performance**:
  - Off-main-thread `recomputeVisibleState` (`Dispatchers.Default`) with cancellable `recomputeJob`, 120 ms search debounce, and cached vault metrics.
  - Analytical `O(N)` storage size calculation and `O(F+N)` memoized cycle-safe `computeRecursiveFolderStats`.
  - Off-main-thread `ImageDecoder` decoding (API 28+, automatic EXIF rotation, 4096 px OOM cap, software allocator) with sampled `BitmapFactory` fallback on API 26–27.
  - 32 MiB byte-budget image preload (`±1` neighbors) with zero synchronous `Bitmap.recycle()`.
  - Single-pass video `MediaMetadataRetriever` extraction, byte-level import progress reporting, and bounded 8-chunk LRU cache + reusable zeroed scratch cipher buffer in `ChunkedVaultCrypto.RandomAccessReader`.
- **Vault Doctor (stealth-safe)**:
  - Storage breakdown by media type + Top-25 largest files (zero I/O).
  - Quick, Deep AES-GCM chunk-tag integrity audit, and external SAF backup integrity verification (password-verified).
  - 2-phase SHA-256 duplicate finder strictly scoped to the active vault's `VaultIndex` (never scans `blobs/` or `thumbs/` globally).
  - Stale `.tmp`/`.bak` cleanup and active-vault-only thumbnail maintenance.
- **Encrypted Private Notes & Immersive Reader**:
  - Full-screen hardened `.txt`/`.md` note editor (`≤ 256 KiB`) strictly in RAM under `FLAG_SECURE` and incognito IME — create new notes from the Add sheet or edit existing notes from the reader menu.
  - Tap-to-immerse chrome toggle in `PdfViewerDialog` and `DocumentViewerDialog`, plus streamlined reader top bar (`Close`, `Search`, `Aa` style popover, `⋮` overflow menu).
- **File Manager Parity**:
  - Cycle-safe hierarchical **Move folder…** action on `FolderCard`.
  - Floating obsidian bottom action dock during multi-select (`Favorite`, `Move`, `Export`, `Delete`, plus `Rename`/`Info` for single selection), giving 3-col Compact Grid full parity.
  - **Batch plaintext export** of selected items with explicit unencrypted-copy warning dialog.
- **Flagship Full-Screen Media Gestures**:
  - **Pull-down-to-dismiss** on unzoomed Photos and Videos (smooth scale + backdrop fade, release past `120dp` closes).
  - **Continuous `±1` swipe carousel** and **90° rotation** in `ImageViewerDialog`.
  - **Vertical edge drags** for screen brightness (left 30%, restored on dispose) and media volume (right 30%) with in-tree frosted obsidian HUD pills (never Toast/Popup), plus **press-and-hold temporary `2×` speed** (`2× ▸▸` pill) in `VideoPlayerDialog`.
- **Micro-Polish & Localization**:
  - Subtle system-respecting haptics on unlock/lock (`CONFIRM`/`REJECT`, API 30+), long-press selection, and fast-scroller boundary ticks — **strictly never** on the 5-tap stealth footer.
  - Collapsible `VaultHeroCard` persisted per vault.
  - Localized all remaining hardcoded UI strings and added 60 new `v2.3.0` keys across `en`, `it`, `es`, `fr`, `de`, `zh`, and `ru` (421 keys verified identical).
  - **In-app Language selector in Settings**: switch between **System default** and any of the 7 built-in languages (`English`, `Italiano`, `Español`, `Français`, `Deutsch`, `简体中文`, `Русский`) directly inside Pangolock on Android 8–16 via `AppCompatDelegate.setApplicationLocales` (keeps the vault unlocked across switches; `AppLocalesMetadataHolderService` persists locale on API 26–32).
- **Unit tests**: extended `ChunkedVaultCryptoTest` (+3 tests) and `VaultOrganizerTest` (+4 tests).

### Security
- **Per-vault encrypted preferences**: view, sort, hero-collapse, and filter-scope preferences are now persisted strictly inside each vault's encrypted `index.enc` / `slots/<uuid>.idx` so hidden vault settings never bleed into global `vault_prefs.json`.
- **Monotonic brute-force lockout**: unlock lockout now combines `SystemClock.elapsedRealtime()` with `Settings.Global.BOOT_COUNT` to resist wall-clock rollback tampering.
- **Offline Failed Unlock Log (Primary vault only)**: strictly local, zero-camera ring buffer of the last 20 failed unlock events with discreet banner and clearable log dialog.

## [2.2.0] - 2027-01-01

### Added
- **Verified delete-originals-after-import (zero extra permissions)**:
  - New Settings policy **Originals after import**: **`Keep`**, **`Ask`** *(default)*, or **`Auto delete`**.
  - Strict anti-data-loss ordering: originals are queued for deletion **only after** `FCV1` encryption completes, the encrypted `.fcv` blob is verified on disk (`>= HEADER_SIZE + GCM_TAG_BYTES`), and the encrypted catalog (`index.enc` / `slots/<uuid>.idx`) is committed atomically.
  - Supports **SAF direct deletion** (`DocumentsContract.deleteDocument`) for file and folder-tree imports, plus a single native Android 11+ **`MediaStore.createDeleteRequest`** confirmation fallback for Gallery / `MediaDocumentsProvider` URIs.
  - **Bottom-up empty folder pruning** (`TreeImportPlanner.pruneEmptyFoldersBottomUp`): when importing folder trees and deleting originals, only genuinely empty subfolders are removed; folders containing failed or skipped items (including `.nomedia`) stay intact.
  - Reports an honest summary if any shared (`ACTION_SEND`) or source-app-protected file could not be removed.
- **Unit tests**: added `pruneEmptyFoldersBottomUp` tests in `TreeImportPlannerTest`.
- **Full 7-language localization**: added 18 new `v2.2.0` strings across `en`, `it`, `es`, `fr`, `de`, `zh`, and `ru`.

## [2.1.0] - 2026-12-28

### Added
- **Pixel-safe overlay fast scroller (`VaultFastScroller`)**: single-edge draggable overlay scrollbar (0dp layout width) with inward floating `% + smart context` pill (date/letter/size/type on Home, page number on PDFs, line/row number on documents), `systemGestureExclusion()` strictly bounded to the 64dp thumb box, and configurable **Right / Left** side in Settings. Rendered strictly as an in-tree `Box` overlay (never an unhardened `Popup` window).
- **Recursive folder-scoped filters & persistent breadcrumbs**: inside any folder, filter chips (`All`, `Favorites`, `Video`, `Audio`, `Photos`, `Files`) and search now operate recursively across the current folder subtree with live subtree counts, relative subfolder path labels, always-visible breadcrumbs, and a 1-tap **`This folder` ↔ `All vault`** toggle.
- **MVK-sealed ephemeral RAM resume checkpoint (2-minute TTL)**: passive locks (`onScreenOff` / background auto-lock) seal `{folder, filter, scroll, viewer item, video timestamp / PDF page / doc scroll}` in RAM using **AES-256-GCM under `(MVK, AAD = vaultId)`** with a hard `elapsedRealtime()` coroutine TTL reaper and zero plaintext `vaultId`, filenames, or `searchQuery`. Unlocking the same vault within 2 minutes resumes smoothly (**videos always resume paused**); unlocking a different vault (e.g., coerced Primary unlock) fails GCM auth silently and destroys the checkpoint. Manual Lock and Panic Shake burn it immediately.
- **Activity-aware screen-on policy**: videos keep their dialog window awake strictly while `isPlaying == true` (cleared immediately on pause/end/dispose); PDFs and documents add an optional bounded **Reading screen-on tolerance** (`System / 2 min / 3 min` inactivity timer); photos always respect OS display timeout.
- **Video player upgrades**: playback speed (`0.75× / 1× / 1.25× / 1.5× / 2×`), 1-tap landscape/portrait rotate button (always restored on exit), and screen touch-lock with floating unlock pill.
- **PDF & Document viewer upgrades**: PDF **Night / dark-invert mode**, tappable **`Pag. X / Y (%)`** jump-to-page dialog, true in-document **search highlighting** with `↑ / ↓` match navigation (`3/14`) without hiding context, and **Sepia reading mode** for TXT/DOCX.
- **Smart organization & quick viewer actions**:
  - **Favorites (`★`)** stored strictly inside per-vault encrypted `index.enc` (zero `mtime` mutation on read-only viewing).
  - **3-mode view toggle**: `List → 2-col Cards → 3-col Compact Grid`.
  - **Hierarchical `MoveDestinationDialog`** with indented paths and inline search + **recursive folder sizes** on `FolderCard`.
  - **3-slot RAM image preload (`±1` neighbors)** for instant photo swiping (zeroed on close/lock).
  - **Per-folder in-RAM scroll position memory** during the unlocked session.
  - **In-viewer Favorite, File Info (with resolution/pages), and Delete** actions (internal blob UUID paths never exposed).
  - **Opt-in Panic Shake-to-Lock** (OFF by default; accelerometer registered strictly while unlocked, zero manifest permissions).
- **Unit tests**: added `ResumeCheckpointCryptoTest` (seal/unseal, wrong-vault AAD, wrong MVK, TTL expiry, wipe) and extended `VaultOrganizerTest` (cycle-safe subtree traversal, recursive stats, hierarchical tree, relative paths).
- **Full 7-language localization**: localized all 31 new `v2.1.0` strings across `en`, `it`, `es`, `fr`, `de`, `zh`, and `ru`.

### Security
- **Fixed media playback on screen-off during active transfers**: `onScreenOff()` now unconditionally stops `playerController` and closes active media/document viewers even when an import, backup, restore, or export is running; `onAppStopped()` unconditionally pauses media during transfers.

## [2.0.0] - 2026-12-24

### Added
- **Stealth multi-vault architecture (up to 10 independent vaults)**:
  - Tap the footer `"Pangolock v2.0.0 ⓘ"` (shown at the bottom of **both the Unlock screen and Settings**) once for harmless app info, or **5× rapidly** to open hidden vault creation (or restore an encrypted backup into a brand-new hidden vault).
  - **Primary-only biometrics**: hardware biometric unlock always opens only the primary vault; secondary vaults never bind biometrics and have no visible selector or Settings toggle.
  - **Parallel constant-timing password unlock**: evaluates all vault headers concurrently on `Dispatchers.Default` to pick the matching vault without timing leaks or storing any password/hash.
  - **Duplicate-password collision prevention**: prevents creating, restoring, or rotating a vault to a password already used by another vault (using a neutral error message during password rotation to preserve plausible deniability).
  - **Shared random-UUID `blobs/` with isolated indices & backups**: each vault has its own encrypted header (`slots/<uuid>.hdr`), index (`slots/<uuid>.idx`), per-vault storage usage calculation (never leaks hidden vault sizes), standalone incremental encrypted backup, and password-verified deletion for secondary vaults.
- **Full 7-language localization**: added all new multi-vault strings across `en`, `it`, `es`, `fr`, `de`, `zh`, and `ru`.

### Changed
- **Full rebrand & package rename to Pangolock**: renamed user-facing strings across all 7 languages plus `applicationId`, `namespace`, Kotlin packages, `PangolockTheme` / `Theme.Pangolock`, `rootProject.name = "Pangolock"`, biometric Keystore aliases, and `VaultTransferService` actions/WakeLock tag from `com.localvault.encryptedfiles` to `com.localvault.pangolock`. Existing `FCV1` encrypted backups remain 100% compatible.
- **Redesigned dark-geometric app icon**: replaced the shield launcher icon with the new faceted obsidian-and-cyan armored pangolin artwork (`ic_launcher_foreground.png` + matching radial `ic_launcher_background.xml`), hexagonal pangolin monochrome icon for Android 13+ Material You, and matching notification status icon (`ic_stat_vault.xml`).
- **Simplified `README.md`**: added centered **Pangolock** hero icon, SEO-friendly title (**Pangolock — Encrypted Files**), prominent top privacy/feature badges, and scannable `v2.0.0` documentation.

## [1.3.0] - 2026-12-24

### Added
- **Full 7-language localization**: Localized the entire app, notifications, and biometric prompts into **English** (default fallback), **Italian**, **Spanish**, **French**, **German**, **Simplified Chinese**, and **Russian**, with Android 13+ per-app language picker support (`res/xml/locales_config.xml`).
- **First-run biometric unlock onboarding**: Prompts new users immediately after creating a vault to enable hardware-backed biometric unlock (when available) and notes that encrypted previews are enabled by default in Settings.
- **Offline background transfer engine (`VaultTransferService`)**: Added a `dataSync` foreground service with a bounded `PARTIAL_WAKE_LOCK` (6-hour safety timeout) so multi-GB imports, encrypted backups, restores, and exports continue reliably when switching apps or locking the screen, preventing Android's Cached Apps Freezer and Doze from pausing transfers. Includes Android 15+ `onTimeout` graceful cancellation and a privacy-safe `VISIBILITY_SECRET` progress notification (zero filenames or folder paths exposed) with an inline **Cancel** action. Zero network permissions retained.
- **RAM-only internal document viewers & encrypted previews (`PDF`, `DOCX`, `XLSX`, `TXT`/code)**: Added zero-dependency `DocumentParser` (with ZIP-bomb & XXE limits) and `DocumentViewerDialog` with in-document search, font-size controls, DOCX headings/bullets/tables, and multi-sheet XLSX tables; hardened `PdfViewerDialog` with kernel `Os.memfd_create` on API 30+ and conflict-free pinch-to-zoom alongside smooth vertical scrolling; added encrypted WebP thumbnail previews for PDF, DOCX, XLSX, and plain-text files inside `ThumbnailStore`.

### Security
- **Dialog & Sheet window hardening (`HardenDialogWindow`)**: Explicitly applied `FLAG_SECURE`, `IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS`, `IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS`, and API 34+ `ACCESSIBILITY_DATA_SENSITIVE_YES` to every separate Android `Window` opened by `Dialog` and `ModalBottomSheet` overlays (document viewers, PDF/image/video/audio players, settings/password/restore/onboarding/file-action dialogs).

### Changed
- **Package & identifier rename**: Renamed `applicationId`, `namespace`, Kotlin packages, theme symbols (`EncryptedFilesTheme` / `Theme.EncryptedFiles`), project name (`EncryptedFiles`), and biometric Keystore aliases from `com.localvault.filescrypted` to `com.localvault.encryptedfiles`. Existing `FCV1` encrypted backups remain 100% compatible.
- **High-contrast Settings switches**: Improved OFF-state visibility on dark obsidian cards using a light thumb, elevated track, and visible border (`vaultSwitchColors()`).

### Fixed
- **PDF & Image recycled-bitmap crash**: Removed synchronous `Bitmap.recycle()` calls inside Compose `DisposableEffect` in `PdfPageCard` and `ImageViewerDialog` that caused `Canvas: trying to use a recycled bitmap` crashes during `RecordingCanvas` drawing; cached `asImageBitmap()` cleanly via `remember`.

## [1.2.0] - 2026-12-24

### Added
- **Minimal video player with fade seek, swipe next/prev & pinch-to-zoom**: Replaced Media3's default XML controls with a sleek Compose overlay (`view_vault_player.xml` with `TextureView`): single frosted center Play/Pause button, soft left/right gradient `-10s` / `+10s` tap & double-tap fade seek zones, horizontal swipe to switch to the next/previous video (with live hint pill), smooth `1×–4×` pinch-to-zoom & pan, Fit/Fill toggle, and dynamic Pixel 10 Pro navigation-bar clearance.
- **Lightweight encrypted thumbnails (with lazy generation for existing vaults)**: Added `ThumbnailStore` generating `256×256` WebP thumbnails (~15–25 KB) encrypted in `vault/thumbs/<id>.fct` and served through a bounded **16 MiB RAM LRU cache** (cleared on lock). Automatically generated both during import AND lazily in RAM for previously imported photos and videos (via an in-RAM `MediaDataSource` for video frames, bounded concurrency). Toggleable from Settings.
- **RAM-only internal PDF viewer**: Added `PdfViewerDialog` backed by Android's native `PdfRenderer` and `StorageManager.openProxyFileDescriptor` streaming directly from `ChunkedVaultCrypto.RandomAccessReader` — zero third-party libraries and zero plaintext temporary files on disk.
- **Essential file management UX**:
  - **Multi-select mode** (long-press or menu) with contextual top bar to select all, move to another folder, or delete in bulk.
  - **Move files** across nested folders or back to root via `MoveDestinationDialog`.
  - **Sorting & view modes**: sort by `Newest`, `Name A–Z`, `Size`, or `Type`, plus a persisted 1-tap **List / 2-column Grid** toggle.
  - **Gesture-first image gallery**: redesigned `ImageViewerDialog` with unified conflict-free horizontal swipe (live drag feedback & hint pill), smooth `1×–5×` pinch-to-zoom, double-tap zoom around the tap point, clamped panning, removed bottom navigation buttons, and added tap-to-toggle vertical inward-fading shadow-box `<` / `>` outer side controls with `"X / N"` counter.
- **Share to Encrypted Files**: Registered `ACTION_SEND` and `ACTION_SEND_MULTIPLE` intent filters so files shared from other apps can be imported directly into the vault (automatically queued until unlocked).
- **Optional signed release build support**: `app/build.gradle.kts` now reads an optional gitignored root `keystore.properties` file to produce personally signed, R8-minified release APKs cleanly.

### Fixed
- **Pixel 10 Pro virtual navigation bar overlap**: Applied dynamic `navigationBarsPadding()` and `statusBarsPadding()` insets to `VideoPlayerDialog`, `ImageViewerDialog`, `PdfViewerDialog`, `AudioPlayerSheet`, and `DockedAudioMiniPlayer` so controls never collide with system bars or gesture pills.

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

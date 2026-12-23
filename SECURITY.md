# Security Policy

## Supported Versions

| Version | Supported |
|---------|-----------|
| 1.0.x   | Yes       |

## Security Design Summary

- **Zero Network Permissions**: `android.permission.INTERNET` and `android.permission.ACCESS_NETWORK_STATE` are explicitly removed via `tools:node="remove"` in `app/src/main/AndroidManifest.xml`.
- **No Cloud Backups**: `android:allowBackup="false"` is combined with strict `data_extraction_rules.xml` and `backup_rules.xml` exclusions.
- **No Third-Party SDKs**: Only official AndroidX / Google libraries (`Compose`, `Media3`, `Biometric`, `Lifecycle`, `AppCompat`, `Core`) are compiled into the app.
- **Authenticated Chunked Encryption (`FCV1`)**:
  - Key derivation: `PBKDF2WithHmacSHA256` (210,000 iterations, 32-byte random salt) -> AES-256-GCM wrapped 256-bit Master Vault Key (MVK).
  - Per-file keys: `HMAC-SHA256(MVK, fileSalt || "FCV1-FEK")`.
  - Chunk encryption: 64 KiB AES-256-GCM chunks with unique 12-byte nonces (`noncePrefix || chunkIndex`) and 13-byte authenticated AAD (`"FCV1" || chunkIndex || isFinal`).
- **RAM-Only Playback**: Video, audio, and images are decrypted exclusively in memory; no plaintext temporary files are written to disk or cache directories.
- **Window Protection**: `FLAG_SECURE` prevents screenshots, screen recording, and recent-apps preview capture.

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

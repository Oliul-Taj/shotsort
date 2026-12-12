# Changelog

## Unreleased
* **Android 10+ baseline:** `minSdk = 29` (compile/target SDK 36). Documented in [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) §5.
* Fix: on Android 10 the app now shows the runtime storage permission dialog (new `StorageAccess` helper used by the Sort and Clean tabs) instead of silently failing; Android 11+ keeps using All files access.
* Removed obsolete pre-Android-10 code paths. CI now compiles the Android app and runs its unit tests on every push/PR.

## 2.0.0 (2026-12-12): ShotSort, first complete 3-platform release
* New name and icon: **ShotSort**, File and media sorting toolkit + cleaner.
* Android: Material 3 bottom navigation with **Sort**, **Clean & Ad Shield** and **System** tabs; safe on-device junk scan (confirm + log, never touches apps); Ad Shield (Private DNS helper, no root); device architecture & health panel; adaptive launcher icon; edge-to-edge; targetSdk/compileSdk 36; package `app.shotsort`; optional CI/local signing that is never stored in git.
* Windows: `ShotSort-windows.exe` (portable sorter + safe temp clean, CSV report, dry run).
* Linux: one-command bundle `ShotSort-v2.0.0-linux.tar.gz` (sorter + phone cleaner).
* Release workflow builds APK, AAB, EXE, Linux bundle and SHA256SUMS on every `v*` tag.
* Docs: architecture (Mermaid), privacy policy, Play Console data safety, store listing, publish checklist.

## 1.0.0 — 2026-12-12 — first public release

### Sorting (main feature)
* Android app (Sorter Agent 2.0.0 codebase): offline ML Kit OCR + face detection, topic folders, series grouping, Excel report, daily Word log, optional Gemini pass for Unclear items, optional WhatsApp duplicate review.
* Linux / PC version: offline RapidOCR (or tesseract), the same reports, systemd user timer.
* Generic naming "<your name> - <device name> Sorter Agent"; default never-touch folders are now generic (banking, private, family, personal).

### Safe cleaning (built-in feature)
* Phone cleaner rewritten around a strict "zero user apps touched" guarantee:
  * cleaning modes can no longer issue any package-changing command (hard guard in the adb wrapper);
  * tracker turn-off is now **opt-in** (`--trackers`), never part of `--all`, allowlist-only, system packages only, never user-installed, always `-k`;
  * old-APK deletion from Download removed (now report-only);
  * deletions limited to `/sdcard`; `..` paths and `pm clear` always refused;
  * 48 offline guard tests with a fake adb.
* Personal config/paths removed; config dir is configurable via `PHONE_CLEANUP_CONFIG`.

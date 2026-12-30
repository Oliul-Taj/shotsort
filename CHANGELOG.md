# Changelog

## 2.1.0 (2026-12-30)
* **Sorting no longer stops at 400 images (Android).** Each run used to stop at the batch limit (400 by default) and queue a "Continue" run. That follow-up was queued with WorkManager's KEEP policy while the current run was still active, so it was dropped and the remaining images were never sorted. A run now sorts every unsorted image. The Linux sorter had a similar per-run limit (1,000 by default) and now also sorts all unsorted images in one run.
* **Simpler Sort screen (Android).** One short line for the last run, a **Sort now** button and a **History** button. Reports are behind one **Reports** button, and the Unclear and WhatsApp items only appear when there is something to review.
* **Run history (Android and Linux).** Every finished run's summary is saved. On Android, open **History** on the Sort screen, or tap a summary notification. The list stays after notifications are swiped away, and each summary now gets its own notification instead of replacing the previous one. On Linux, run `sorter-agent history`.
* **First-run flow (Android).** The first launch asks to scan, shows a summary (images, already sorted, new, documents, videos, audio, archives, installer files), then asks permission to sort. If you agree, all new images are sorted and the result shows sorted and unsorted counts. Later launches scan again and show "Already sorted: N · New: M" with a button to sort the new ones.
* **AI for unsorted items (Android).** When items stay unsorted, the app offers a free Gemini API key with step-by-step instructions for aistudio.google.com/apikey. Settings also accepts a custom OpenAI-compatible endpoint, key and model. Keys are stored only on the phone and are not written to logs or reports.
* **Notifications and Log (Android).** A **Notifications** button lists every past summary. A **Log** button shows a statement-style list of every scan, sort, AI pass and clean, with time, sorted/unsorted/cleaned counts and space freed, plus "Operating since".
* **Day and night mode (Android).** Follows the phone setting, with a manual Day / Night choice in Settings.
* **Protection scan (Android).** On the Clean tab, checks installed apps for known spyware names, accessibility or device-admin control, overlay or notification access from unknown installers, and lists browsers and AI apps that may send usage data. Each finding shows the app, who installed it and the install and update dates. Blocking disables a user app only after confirmation and can be undone; if Android does not allow it, App info opens instead. System apps are never disabled.
* **New logo** in the app icon and README.
* **macOS.** The desktop sorter runs on a Mac: scans screenshots on the Desktop, finds Homebrew Tesseract, uses Notification Center and launchd for the schedule. Not tested on real Mac hardware.

* **Deep clean (Android).** A new scan on the Clean tab finds app and thumbnail caches, extra copies of exact duplicates, near-duplicate images, tiny (blank or broken) screenshots, and files of 50 MB or more not changed in 90 days. It shows a preview with sizes first. Only ticked categories are deleted, after a confirmation dialog, and one copy of every duplicate group is kept. Deletions are written to the cleaner log and to History.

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

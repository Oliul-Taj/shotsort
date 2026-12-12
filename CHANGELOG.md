# Changelog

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

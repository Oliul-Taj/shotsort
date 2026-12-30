<p align="center"><img src="assets/shotsort-icon.svg" width="128" alt="ShotSort icon"></p>

<h1 align="center">ShotSort</h1>
<p align="center"><b>File and media sorting toolkit + cleaner</b><br>Android · Windows · Linux · macOS · zero user apps touched · 100% local by default</p>

<p align="center"><b><a href="docs/WHY_SHOTSORT.md">New to this? Plain-English Guide &amp; Comparison</a></b>: what ShotSort does in everyday words, and how it compares to Google Photos, Files by Google and typical cleaners.</p>

ShotSort is a set of small tools I wrote in December 2026 because my phone and laptop were full of screenshots, photos of notes and old downloads mixed together. The Android app reads each screenshot with on-device OCR and moves it into a topic folder, and it keeps an Excel catalog and a daily Word log of what it moved. The Windows and Linux versions sort Screenshots, Pictures, Documents and Downloads into dated category folders. A separate cleaner clears caches and leftover files without uninstalling any app. Everything runs locally unless you add your own AI key.

## Status and comparison

- **Status:** Live release [`v2.1.0`](https://github.com/Oliul-Taj/shotsort/releases/tag/v2.1.0) (Android APK, Windows, and Linux packages). v2.1.0 adds a simpler Sort screen, a saved run history, sorting of all unsorted images in one run, and a deep clean with preview. Runs 100% locally with no hosted cloud service.
- **Collaboration:** Collaboration is invited — open an issue or pull request, or reach out via my [GitHub profile](https://github.com/Oliul-Taj).
- **Comparison:** Unlike cloud-backed [Google Photos](https://photos.google.com/), manual [Files by Google](https://files.google.com/), or rule-only desktop sorters like [organize](https://github.com/tfeldmann/organize), ShotSort combines local English/Bangla OCR keyword classification, session grouping, Excel/Word cataloging, and a guarded cache cleaner across Android, Windows, and Linux.
- **Measured benchmark:** Running `linux/sorter_agent/core.py` (`Classifier.classify`) on mixed English and Bangla OCR snippets via [`benchmarks/bench_classifier.py`](benchmarks/bench_classifier.py) classifies 5,000 items in 3,071.10 ms (1.63k items/s, 0.61 ms/item) completely offline.

![ShotSort local classifier benchmark](assets/benchmark-classifier.png)

- **Side-by-side with organize:** [`benchmarks/compare_shotsort.py`](benchmarks/compare_shotsort.py) sorts the same 44 labelled images (40 screenshots and document photos on 10 topics, plus 4 with little or no text) with the ShotSort Linux agent (offline OCR pass) and [organize](https://github.com/tfeldmann/organize) 3.4.0 using filename rules. Rerun on the v2.1.0 source: ShotSort put 43 of 44 in the right folder (97.7%); organize with filename keyword rules got 6 of 44 (13.6%), and organize with screenshot/camera type rules got none, because the file names carry no topic. ShotSort took 21.4 s, mostly OCR, against 0.3 to 0.4 s for organize.

![ShotSort vs organize on the same labelled images](assets/compare-shotsort.png)

![Terminal output of the ShotSort vs organize comparison](assets/compare-shotsort-terminal.png)

## Quick Download (v2.1.0)

| Platform | File | How to use |
|---|---|---|
| **Android** | [ShotSort-v2.1.0-android.apk](https://github.com/Oliul-Taj/shotsort/releases/download/v2.1.0/ShotSort-v2.1.0-android.apk) | Open on the phone → allow "Install unknown apps" → install |
| **Windows** | [ShotSort-v2.1.0-windows.exe](https://github.com/Oliul-Taj/shotsort/releases/download/v2.1.0/ShotSort-v2.1.0-windows.exe) | Double-click (no install, no admin). SmartScreen: More info → Run anyway |
| **Linux** | [ShotSort-v2.1.0-linux.tar.gz](https://github.com/Oliul-Taj/shotsort/releases/download/v2.1.0/ShotSort-v2.1.0-linux.tar.gz) | `tar xzf ShotSort-v2.1.0-linux.tar.gz && cd ShotSort-v2.1.0-linux && ./install.sh` |
| Google Play bundle | [ShotSort-v2.1.0-android.aab](https://github.com/Oliul-Taj/shotsort/releases/download/v2.1.0/ShotSort-v2.1.0-android.aab) | For Play Console upload ([checklist](docs/play-store/PUBLISH_CHECKLIST.md)) |

All files: [Releases](https://github.com/Oliul-Taj/shotsort/releases) · verify with `SHA256SUMS.txt` · Architecture: [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) · Play Store kit: [docs/play-store/](docs/play-store/) · Privacy: [docs/PRIVACY_POLICY.md](docs/PRIVACY_POLICY.md)

### Safety guarantees
* **Never uninstalls or clears any app.** Cleaning never disables an app. The Protection scan can disable a user app only after you confirm a finding, and Unblock turns it back on. It does not block websites ahead of time; it only lists real matches. The PC cleaner hard-blocks package changes ([SAFETY.md](docs/SAFETY.md), 48 tests).
* **Your files stay yours:** on-device OCR, no ads, no accounts, no analytics. Optional Gemini only with your own key, only for "Unclear" items.
* Cleaning deletes junk only after you confirm, and logs every deletion.

## The Android app (3 tabs) · Android 10+ (API 29)
1. **Sort**: a stats screen. The first launch asks to scan, shows what it found, and asks before sorting. Later launches show "Already sorted: N · New: M" and sort every new image in one run. **Notifications** lists every past summary, and **Log** lists every operation with its time, counts and space freed.
2. **Clean & Ad Shield**: safe junk scan (thumbnail caches, logs, update leftovers, empty folders, old APKs) plus **Deep clean** and a **Protection** scan (spyware names, accessibility or device-admin control, unknown installers, browser and AI-app tracking; block only after confirmation). Deep clean previews app and thumbnail caches, extra duplicate copies, near-duplicate images, tiny screenshots and large files not changed in 90 days, and deletes only the categories you tick and confirm + **Ad Shield**: one tap sets up system-wide ad blocking via Private DNS (AdGuard / Mullvad / Quad9), no root.
3. **System**: device architecture & health (CPU ABI, Android/API, RAM, storage, battery temperature/health).

## Windows
`ShotSort-windows.exe`: menu on double-click, or `-DryRun` / `-Sort [-Move] [-Source <folder>] [-Recurse]` / `-Clean`. Sorts Screenshots, Pictures, Documents and Downloads into `sorted\<Category>\<yyyy-MM>`, writes a CSV report to `Documents\ShotSort Reports`. Safe clean = only your old %TEMP% files and crash dumps (never browsers, cookies, passwords or apps).

## macOS

The Linux sorter is plain Python and also runs on a Mac from Terminal. **Not yet tested on real Mac hardware**; it was checked on Linux with the macOS paths and platform switched on.

```bash
# 1. Python 3 (from python.org or Homebrew) and, optionally, Tesseract for offline OCR
brew install python tesseract

# 2. Install ShotSort (no sudo). Installs sorter-agent into ~/.local/bin
git clone https://github.com/Oliul-Taj/shotsort.git
cd shotsort/linux && ./install.sh
```

* macOS saves screenshots to the **Desktop** by default, so on a Mac the sorter scans `Desktop` (only files whose names start with "Screenshot" or "Screen Shot") and `Pictures/Screenshots`. Change the folders with `sorter-agent settings`.
* Run a sort with `sorter-agent run`. Past run summaries: `sorter-agent history`.
* Summaries appear in Notification Center.
* The optional schedule uses a launchd agent (`~/Library/LaunchAgents/com.shotsort.sorter-agent.plist`) instead of systemd.
* If macOS asks for permission to access Desktop or Documents, allow it (System Settings → Privacy & Security → Files and Folders).
* `~/.local/bin` must be on PATH. If `sorter-agent` is not found, run `export PATH="$HOME/.local/bin:$PATH"`.

## What's inside

| Part | What it does | Where |
|---|---|---|
| **Sorter Agent for Android** (main feature) | Reads screenshots and camera photos with on-device OCR, sorts them into topic folders (Programming, Electronics, Business, ...), groups screenshot series of the same video/post, and writes an Excel report plus a daily Word log. | [android/](android/) |
| **Sorter Agent for Linux / PC** (main feature) | The same sorter for a laptop or desktop: offline OCR, topic folders, reports, optional systemd timer. | [linux/](linux/) |
| **Safe Phone Cleaner** (built-in feature) | An adb script that clears hidden space on an Android phone: app caches, thumbnail caches and junk logs. It **cannot** uninstall or disable your apps. | [cleaner/](cleaner/) |

The sorter names itself **"<your name> - <device name> Sorter Agent"** from your own account/device name. No personal name is hard-coded anywhere.

## Sorting (main feature)

* Sorts screenshots and camera photos (only camera photos that clearly show text such as notes, notices or slides) into `sorted/<Topic>/` folders. Photos of people stay where they are.
* **Copy** (default) or **move**: you choose. Hidden folders and banking/private folders are never opened (editable never-touch list).
* Series of screenshots from one video/post become **one report row**: source app, channel/page, link if visible, topic, summary, keywords.
* **Reports:** `Sorting Report.xlsx` (4 sheets) and a new `Sorter Log <date>.docx` every day, written even if a run fails midway.
* Unsure items go to `sorted/Unclear/`; an **optional** second pass can ask Gemini about only those (needs your own API key, off by default).
* Optional WhatsApp exact-duplicate review: older copies move to a holding folder and nothing is deleted until you tick files and confirm.

Quick start:

```bash
# Linux / PC
cd linux && ./install.sh        # no sudo; installs to ~/.local
sorter-agent run

# Android: build it yourself (JDK 17 + Android SDK 34), then install the APK
cd android && ./gradlew assembleDebug
```

Details: [linux/README.md](linux/README.md), [android/README.md](android/README.md).

## Safe cleaning (built-in feature)

```bash
cd cleaner && ./install.sh                 # installs ~/.local/bin/phone-cleanup (no sudo)
phone-cleanup --dry-run                    # report only, changes nothing
phone-cleanup --quick                      # app caches + thumbnail caches
phone-cleanup --deep                       # + junk logs / bug reports / empty folders (backed up, asks y/N)
```

Needs `adb` (auto-installed in `~/.local/bin` if missing) and USB or Wireless debugging on the phone. Works on Linux, macOS and WSL.

### Zero User Apps Touched

* Cleaning modes (`--quick`, `--deep`, `--all`) **never run any package command** except read-only `pm list` and `pm trim-caches`. They cannot uninstall, disable, hide, suspend or clear (`pm clear`) any app, and cannot wipe app data, so you stay logged in to everything.
* A hard guard in the script refuses `pm uninstall`, `pm disable*`, `pm clear`, `pm hide`, `pm suspend`, `cmd package`, deletions outside `/sdcard`, and any path with `..`.
* The **optional** `--trackers` mode is OFF by default and is never part of `--all`. It accepts only an exact allowlist of ad/telemetry **system** packages, only if Android reports them as system and *not* user-installed, never anything protected (Facebook, Messenger, Instagram, WhatsApp, Telegram, LinkedIn, banking and wallet apps, ...) or in your keep-list, and always uses `pm uninstall -k --user 0` (data kept, reversible with `--restore`).
* 48 offline tests prove it with a fake phone: `bash cleaner/tests/test_guards.sh`.

Read the full explanation in [docs/SAFETY.md](docs/SAFETY.md).

## Privacy

* The sorters run **offline**. Offline OCR is bundled (Android ML Kit) or downloaded **once** at install (Linux RapidOCR).
* The only network feature is the **optional, off-by-default** Gemini pass for *Unclear* items, using **your own** API key stored only on your device. WhatsApp files, banking/private folders and photos of people are never sent.
* No telemetry, no accounts, no analytics. The repo contains no keys, tokens or personal data (and `.gitignore` blocks keystores and `keystore.properties`).

## Contributing

Changes go through pull requests into `main` with review. See [CONTRIBUTING.md](CONTRIBUTING.md).

## License

MIT, see [LICENSE](LICENSE). Copyright (c) 2026 Oliul Taj.

# ShotSort architecture

ShotSort is a privacy-first **file and media sorting toolkit + cleaner** for Android, Windows and Linux. Everything runs locally; the only optional network call is a user-supplied (BYOK) Gemini key for items the offline pass could not classify.

## 1. Three-platform overview

```mermaid
flowchart LR
  subgraph Repo["GitHub: Oliul-Taj/shotsort"]
    SRC[Source code] --> CI[GitHub Actions release.yml]
  end
  CI --> APK[ShotSort-vX-android.apk<br/>pilot install]
  CI --> AAB[ShotSort-vX-android.aab<br/>Google Play]
  CI --> EXE[ShotSort-vX-windows.exe<br/>portable]
  CI --> TGZ[ShotSort-vX-linux.tar.gz<br/>sorter + cleaner]
  APK --> PHONE[Android phone<br/>Sort / Clean & Ad Shield / System]
  EXE --> WIN[Windows PC<br/>sort folders + safe temp clean]
  TGZ --> LNX[Linux PC<br/>sorter-agent + phone-cleanup]
  LNX -- adb USB / Wi-Fi --> PHONE
```

| Component | Tech | Path |
|---|---|---|
| Android app | Kotlin, Material 3, WorkManager, ML Kit (on-device) | `android/` |
| Windows sorter | PowerShell core embedded in a csc.exe-compiled launcher | `windows/` |
| Linux sorter | Python 3 (stdlib + optional RapidOCR/tesseract), systemd user timer | `linux/` |
| ADB Safe Cleaner | Bash + adb, guard-tested | `cleaner/` |

## 2. Android app

```mermaid
flowchart TB
  subgraph UI["UI layer (MainActivity + bottom navigation)"]
    T1[Sort tab] --- T2[Clean & Ad Shield tab] --- T3[System tab]
    S[Settings / Onboarding] --- H[Help] --- D[Duplicates review]
  end
  subgraph Domain["Domain / engine"]
    E[Engine: scan → OCR → classify → group] --> RP[Reports: XLSX + DOCX]
    AI[AiPass: optional Gemini BYOK<br/>Unclear items only]
    SC[SafeClean: junk scan + guarded delete]
    DI[DeviceInfo: ABI, RAM, storage, battery]
  end
  subgraph Platform["Android platform"]
    WM[WorkManager workers] --- MK[ML Kit OCR + face detection<br/>bundled, offline]
    PD[Private DNS setting<br/>Ad Shield] --- FS[(Shared storage<br/>All files access)]
  end
  T1 --> E --> WM
  T1 --> AI
  T2 --> SC --> FS
  T2 --> PD
  T3 --> DI
  E --> MK
  E --> FS
```

* **Pattern:** activity + tab presenters (`CleanTab`, `SystemTab`) over plain Kotlin domain objects (MVVM-style separation: views never touch files directly; `Engine`, `SafeClean`, `DeviceInfo` are UI-free and unit-tested where pure).
* **Sort tab:** run now / schedule, Unclear queue, WhatsApp duplicate review, open Excel/Word reports.
* **Clean & Ad Shield tab:** junk scan (thumbnail caches, logs/bug reports/update leftovers, empty folders, old APK installers; duplicates report-only) with confirm-before-delete and a `Cleaner Log.txt`. **Ad Shield** copies a filtering DNS hostname (AdGuard / Mullvad / Quad9) and opens Android's network settings to set **Private DNS**: system-wide ad blocking without root or VPN.
* **System tab:** CPU ABIs (`Build.SUPPORTED_ABIS`), device/Android/API level, RAM (`ActivityManager.MemoryInfo`), storage (`StatFs`), battery level/temperature/health (`BatteryManager`).
* **Storage & permission boundary:** `MANAGE_EXTERNAL_STORAGE` for shared storage only. No access to `/data/data`, other apps' private data, contacts, SMS, location, camera or microphone.

## 3. Safety invariants

```mermaid
flowchart LR
  REQ[Any cleaner action] --> G1{Inside shared storage?}
  G1 -- no --> X[Refuse]
  G1 -- yes --> G2{Matches a junk rule?}
  G2 -- no --> X
  G2 -- yes --> G3{Not a never-touch folder?}
  G3 -- no --> X
  G3 -- yes --> G4{User confirmed?}
  G4 -- no --> X
  G4 -- yes --> DEL[Delete + log]
```

1. **Zero user-app deletion.** The Android app contains no package-management code. The ADB cleaner's normal modes cannot run `pm uninstall/disable/hide/suspend/clear` or `cmd package`.
2. **5-guard ADB wrapper** (`cleaner/phone_cleanup.sh`): (1) package-command block in `sh()`, (2) deletes only under `/sdcard/` and never `..`/`/data/*`, (3) exact allowlist for the optional `--trackers` mode, (4) system-only and not user-installed (`pm list -s` / `-3`), (5) protected list + user keep-list; always `-k` (data kept) and restorable. 48 automated tests.
3. **Privacy-first local execution.** OCR/face detection on-device; no analytics, ads, accounts or telemetry (ML Kit transport services removed in the manifest).
4. **Optional BYOK Gemini.** Off by default; only *Unclear* screenshots are sent; never WhatsApp media, never-touch (banking/private) folders or photos of people. Key stays in app-private storage.

## 4. AI & On-Device ML Architecture

ShotSort is designed around a **local-first intelligence model** so every user gets automatic organization out of the box without exposing credentials, incurring recurring API costs, or uploading personal media.

### 4.1 Default Offline Intelligence (Automatic, Zero API Key)
* **On-device OCR & rule-based classification:** Out of the box, ShotSort automatically extracts text locally (bundled Google ML Kit OCR on Android; optional RapidOCR/Tesseract on Linux), detects app/source context, classifies screenshots and documents by topic, and generates structured spreadsheet/Word reports with zero network calls and zero API keys.
* **On-device privacy filtering:** Bundled ML Kit face detection runs locally on Android so personal photos containing people are recognized on-device and kept strictly local.

### 4.2 Optional Cloud AI Pass (Bring Your Own Key — Gemini)
* **Opt-in only:** For ambiguous items placed in the *Unclear* queue, ShotSort includes an optional Gemini AI pass that is **disabled by default**.
* **Zero shared keys:** Users who wish to enable it provide their own personal Gemini API key in Settings (stored exclusively in app-private storage). No maintainer API key is bundled in the repository or compiled builds, ensuring zero credential exposure and zero cross-user billing risk.
* **Strict exclusion boundary:** Even when enabled, WhatsApp media, protected/banking folders, and photos containing people are hard-excluded and never transmitted off the device.

### 4.3 Hardware-Accelerated On-Device ML (NPU-Capable Devices — Roadmap)
* **Zero-hassle local AI on modern flagships:** Contemporary smartphones equipped with dedicated neural processing units (NPUs)—such as the **Samsung Galaxy S24 series and newer**, Google Pixel 8/9+ series, and recent flagship Snapdragon, Tensor, and Exynos chipsets—can execute on-device ML models locally with low latency, low power overhead, and complete data privacy.
* **Planned tiered execution (v2.1+):** Future releases are structured to query device ML capability at runtime and automatically leverage hardware-accelerated on-device models (such as Google ML Kit on-device image labeling and Android AICore / Gemini Nano where supported) with **no API key required**, while falling back seamlessly to the lightweight offline OCR and rule-based engine on older or entry-level devices.

See also [SAFETY.md](SAFETY.md), [PRIVACY_POLICY.md](PRIVACY_POLICY.md) and [play-store/](play-store/).

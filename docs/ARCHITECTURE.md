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

## 5. Android Version Adaptability (Android 10–16)

ShotSort supports **Android 10 (API 29) and newer**: `minSdk = 29`, `compileSdk = 36`, `targetSdk = 36`. One APK/AAB adapts at runtime to each Android release; version-specific behaviour is isolated in a few small places (`StorageAccess`, `Notifications`, `DeviceInfo`, `Ui` insets).

### 5.1 Compatibility matrix

| Android | API | Role | Storage access | Notifications / background | Other adaptations |
|---|---|---|---|---|---|
| **10** | 29 | **Minimum SDK** | Legacy shared storage (`requestLegacyExternalStorage="true"`) + runtime `READ/WRITE_EXTERNAL_STORAGE` dialog | Foreground service type `DATA_SYNC` | MediaStore-aware moves; Private DNS available for Ad Shield |
| **11** | 30 | Supported | Scoped storage enforced → **All files access** (`MANAGE_EXTERNAL_STORAGE`, `Environment.isExternalStorageManager()`) | Same | Permission opens the app's "All files access" screen |
| **12 / 12L** | 31–32 | Supported | All files access | Same | Hardware SoC detection (`Build.SOC_MANUFACTURER`, `Build.SOC_MODEL`); Material You dynamic-colour compatible theme |
| **13** | 33 | Supported | All files access | Runtime `POST_NOTIFICATIONS` checked before any sort alert | Per-app language / themed icon (monochrome icon provided) |
| **14** | 34 | Supported | All files access | Strict foreground-service type declaration (`dataSync`) | Edge-to-edge preparation |
| **15–16** | 35–36 | **Target SDK** | All files access | Same | Mandatory edge-to-edge (system-bar insets handled in `Ui` / `MainActivity`); Play Store API-level compliance; NPU / AICore readiness on modern flagships (see §4.3) |

### 5.2 Formal notes per version

* **Android 10 (API 29), minimum.** Scoped storage is introduced but apps may opt out with `android:requestLegacyExternalStorage="true"`, which ShotSort declares. Storage is granted through the standard **runtime permission dialog** for `READ_EXTERNAL_STORAGE` and `WRITE_EXTERNAL_STORAGE` (declared with `maxSdkVersion="29"`); `StorageAccess.hasStorageAccess()` returns true only when **both** are granted, and `requestStorageAccess()` shows the dialog (result handled in `MainActivity.onRequestPermissionsResult`) so users never hit silent file errors. File moves go through MediaStore first (`RELATIVE_PATH` update) with a plain-file fallback. The scheduled run uses a `DATA_SYNC` foreground service. Private DNS (Ad Shield) is available from Android 9, so it is available on every supported version. *Validation note:* the legacy-storage opt-out is honoured by Android 10 itself; it is ignored from Android 11 on, which is exactly why the app switches to All files access there. Please confirm on a real Android 10 device before each release (see [play-store/PUBLISH_CHECKLIST.md](play-store/PUBLISH_CHECKLIST.md)).
* **Android 11 (API 30).** Scoped storage is enforced for every app. ShotSort requests **All files access** (`MANAGE_EXTERNAL_STORAGE`) through `ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION` (fallback `ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION`) and checks it with `Environment.isExternalStorageManager()`. The permission is justified in the Play declaration ([play-store/STORE_LISTING.md](play-store/STORE_LISTING.md)).
* **Android 12 / 12L (API 31–32).** The System tab reads the real chipset (`Build.SOC_MANUFACTURER` / `Build.SOC_MODEL`); older versions fall back to `Build.HARDWARE`. The Material 3 DayNight theme works with Material You dynamic colour.
* **Android 13 (API 33).** `POST_NOTIFICATIONS` is a runtime permission: it is requested at start-up and `Notifications.canPost()` is checked before every alert. Sorting still runs if notifications are denied.
* **Android 14 (API 34).** Foreground services must declare a type: the app declares `dataSync` in the manifest and passes `FOREGROUND_SERVICE_TYPE_DATA_SYNC` when starting work. Edge-to-edge is prepared via window-insets handling.
* **Android 15–16 (API 35–36), target.** Apps targeting API 35+ are drawn edge-to-edge; `Ui` and `MainActivity` apply system-bar and bottom-navigation insets. `targetSdk = 36` meets Google Play's API-level requirement. On NPU-equipped flagships the planned tiered ML path (AICore / on-device models) is feature-detected at runtime and falls back to the offline OCR engine elsewhere.

### 5.3 Verification

* `./gradlew testDebugUnitTest` (compile + all unit tests) runs on every push and pull request in [ci.yml](../.github/workflows/ci.yml); `release.yml` additionally builds the APK and AAB.
* Manual device matrix before each Play release: Android 10, 12, 14 and 16 (storage prompt, Sort now, Clean scan, Ad Shield, System tab, notification permission).

See also [SAFETY.md](SAFETY.md), [PRIVACY_POLICY.md](PRIVACY_POLICY.md) and [play-store/](play-store/).

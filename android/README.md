# Sorter Agent for Android (v2.1.0)

Package `com.sorteragent.app`, **Android 10+ (minSdk 29, API 29)**, compileSdk/targetSdk 36. Storage: runtime READ/WRITE prompt on Android 10, All files access on Android 11+; see [docs/ARCHITECTURE.md](../docs/ARCHITECTURE.md#5-android-version-adaptability-android-1016). The release APK is built for **arm64-v8a**, which covers practically all modern Android phones.

The app sorts screenshots and camera photos into topic folders. It is offline first and keeps a full Excel report plus a daily Word log.
It names itself **"<your name> - <device name> Sorter Agent"**:

* The name is asked at onboarding.
* The device name is read from *Settings → About phone → Device name* (or the model if that is not set).
* Both can be changed in Settings.

## Install (on the phone)
1. Copy the APK you built (`app/build/outputs/apk/...`) to the phone and open it. Allow "Install unknown apps" for your file manager when asked.
2. Open **Sorter Agent** and answer the setup screen. It lists exactly where files and reports will be kept. Then press **Save and start**.
3. Grant **All files access** when the app asks (Settings → Apps → Special app access → All files access). It needs this to read screenshots and camera folders and to write `Documents/Sorter Report`.
4. Allow notifications so you get the run summary.

Sorter Agent installs like any other app. **It never uninstalls or clears another app.** Cleaning does not disable apps. The Protection scan disables a user app only after you confirm that finding, and Unblock reverses it (see [docs/SAFETY.md](../docs/SAFETY.md)).

### MIUI tips (Redmi)
On MIUI, a scheduled run that is killed in the background still writes the report at the start of the next run. To keep runs from being killed:

* Settings → Apps → Manage apps → Sorter Agent → **Autostart: on**.
* Battery saver: **No restrictions**.
* In Recents, long-press the app → lock it, if runs are being killed.

## Where your files are kept
| What | Where (internal storage) |
|---|---|
| Sorted screenshots | `DCIM/Screenshots/sorted/<Topic>/`, `Pictures/Screenshots/sorted/<Topic>/` |
| Sorted camera photos (notes, notices, slides only) | `DCIM/Camera/sorted/<Topic>/` |
| Items it was unsure about | `<folder>/sorted/Unclear/` |
| **Sorting report (Excel)** | `Documents/Sorter Report/Sorting Report.xlsx` |
| **Daily activity log (Word)** | `Documents/Sorter Report/Daily Logs/Sorter Log <yyyy-MM-dd>.docx` |
| Guide | `Documents/Sorter Report/WHERE ARE MY FILES.txt` |
| WhatsApp duplicates waiting for approval | `Sorter Holding/WhatsApp duplicates/<date>/` |

The same list is shown in onboarding and in **Help — where are my files?**

## How a run works
1. **Pass 1 (always offline, using ML Kit OCR and face detection bundled in the APK).**
   * Each new image is copied (the default) or moved to `<folder>/sorted/<Topic>`.
   * Images it is unsure about go to `sorted/Unclear`.
   * Photos of people stay in place.
   * Camera photos are only sorted when they clearly show readable notes, notices or slides.
   * Sequential screenshots of one video or post become one report row.
2. **Pass 2 (optional, off by default).** This runs only after pass 1 has sorted everything, and only if you set AI mode to *Ask me* or *Automatic* **and** entered your own Gemini API key.
   * Only the Unclear items are sent to Gemini Flash-Lite.
   * Those items are re-sorted and their report rows are **updated in place**, not duplicated.
   * The INTERNET permission exists only for this optional pass.
3. **WhatsApp duplicates (optional, off by default).**
   * Only exact duplicates count: same content, not just the same name.
   * The newest copy is kept and older copies go to `Sorter Holding/`.
   * Nothing is deleted until you tick files on the **Review and approve** screen and confirm. Every file can be restored.
   * Chats are never read and WhatsApp files are never sent to Gemini. You can list WhatsApp folders to never touch.
4. **Reports and notification.**
   * The xlsx, the daily docx and the guide are written in a `finally` step at the end of every run, even if pass 2, WhatsApp or the schedule failed or was skipped.
   * A notification shows the summary.

Never-touch list: banking and private folders are never opened. Defaults include `*bank*`, `*bkash*`, `*nagad*`, `*rocket*`, `*wallet*`, `*finance*`, `*private*`, `Personal`, `Family`, `Pictures/Banking` and `Android/data`. Screenshots taken in bank or finance apps are skipped. Hidden folders are always skipped.

**Every option can be changed later in Settings:**

* copy or move
* name and device
* screenshot and camera folders
* never-touch list
* batch size
* AI mode, key and model, and the per-run limit
* schedule (time and days, or off)
* WhatsApp folders and never-touch list

## Report contents
`Sorting Report.xlsx` has four sheets:

* **Sorting Report**, with these columns:
  * #, Date & time
  * Phone location (original), Sorted to, Source folder
  * Source app, Channel / page name, Link (if visible)
  * Topic, Category, Content summary, Keywords
  * Images in row, Files, Read by, Sort day
* **Unclear queue**
* **Summary**, including your interest profile.
* **Where files are**

## Build from source
Requires JDK 17+ and Android SDK 36.
```
./gradlew testDebugUnitTest          # unit tests; sample reports are written to app/build/test-sample/
./gradlew assembleRelease            # app/build/outputs/apk/release/app-arm64-v8a-release.apk
./gradlew assembleDebug -Pabis=x86_64   # emulator build
```
Release signing is optional and uses **your own** key: create `keystore/keystore.properties` (keys `storeFile`, `storePassword`, `keyAlias`, `keyPassword`) next to `keystore/<your>.jks`.
The `keystore/` folder is git-ignored. **Never commit a keystore or its password file.** Without it, `assembleRelease` produces an unsigned APK you can sign yourself with `apksigner`.
Debug builds (`assembleDebug`) are signed automatically with the Android debug key.

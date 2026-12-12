# Google Play store listing (ready to paste)

**App name (≤30):** ShotSort: Sort & Clean

**Short description (≤80):**
```
Sort screenshots & photos by topic, clean junk safely, block ads. All on-device.
```
(79 characters)

**Full description (≤4000):**
```
ShotSort keeps your phone tidy without giving your files to anyone.

SORT (main feature)
• Reads screenshots and note/slide photos on your device and sorts them into topic folders: Programming, Electronics, Study, Business, Shopping and more.
• Groups screenshot series from the same video or post into one entry.
• Writes an Excel report and a daily Word log so you can find anything later.
• Copy (default) or move: your choice. Photos of people stay where they are.
• Banking and private folders are never opened. You can edit the never-touch list.
• Schedule automatic sorting or tap Sort now.

CLEAN & AD SHIELD
• Finds hidden junk: thumbnail caches, logs and bug reports, update leftovers, empty folders and old installer files. Shows duplicate photos for review.
• Nothing is deleted until you confirm. Every deletion is logged.
• Never uninstalls, disables or clears any app. ShotSort has no code to do that.
• Ad Shield: block ads in apps and browsers system-wide, with no root and no VPN. One tap copies a trusted ad-blocking DNS (AdGuard, Mullvad, Quad9) and opens Android's Private DNS setting with step-by-step help.

SYSTEM
• Device architecture & health: CPU ABI, Android version/API level, RAM, storage and battery temperature/health at a glance.

PRIVACY FIRST
• Works offline. No ads, no accounts, no analytics, no tracking.
• Optional: add your own Gemini key to classify only the items ShotSort was unsure about.
• Open source: github.com/Oliul-Taj/shotsort
```

**Requires:** Android 10 or newer (API 29+). Works on Android 10–16.

**Category:** Tools · **Tags:** File manager, Productivity, Utilities
**Contact email:** (your support email) · **Website:** https://github.com/Oliul-Taj/shotsort
**Privacy policy:** https://github.com/Oliul-Taj/shotsort/blob/main/docs/PRIVACY_POLICY.md

## Content rating (IARC questionnaire)
Category **Utility, Productivity, Communication or Other**. Answer **No** to violence, sexual content, profanity, drugs, gambling, user-generated content sharing, location sharing and purchases → expected rating **Everyone / PEGI 3**.

## Graphics
| Asset | Spec | Source |
|---|---|---|
| App icon | 512×512 PNG, 32-bit, ≤1 MB, full square (Play rounds it) | `assets/shotsort-icon-512.png` |
| Feature graphic | 1024×500 PNG/JPG, no transparency | Create from the icon + "File and media sorting toolkit + cleaner" |
| Phone screenshots | 2–8, 16:9 or 9:16, 320–3840 px per side (recommend 1080×1920) | Sort tab, report, Clean scan result, Ad Shield, System tab |
| 7"/10" tablet screenshots | optional | same screens on a tablet emulator |

## All files access (MANAGE_EXTERNAL_STORAGE) declaration
Play Console → App content → **Permissions declaration form** → All files access.
* **Core feature:** "File management / organization": the app's core purpose is organizing the user's screenshots, photos and documents across shared-storage folders (DCIM, Pictures, Documents, Download) into sorted folders and writing reports there, plus cleaning user-confirmed junk files across shared storage.
* **Why scoped storage / MediaStore is insufficient:** the app must move/copy files between arbitrary user-chosen folders, create folder trees, read non-media files (reports, installers, logs) and remove empty folders and junk directories (e.g. `.thumbnails`, `MIUI/debug_log`) that MediaStore and SAF cannot enumerate or remove in bulk.
* **Video:** record a 30 s screen capture: onboarding → grant access → Sort now → sorted folders/report → Clean scan → confirm.

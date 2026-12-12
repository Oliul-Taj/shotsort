# ShotSort Privacy Policy

_Last updated: 12 December 2026_

ShotSort ("the app") is an open-source file and media sorting toolkit and cleaner published by Oliul Taj. This policy explains what the app does with your data. Short version: **your files stay on your device.**

## Data the app processes
* **Photos, screenshots and files in your shared storage**: read on your device to sort them into folders, build reports and find junk files. Processing (text recognition, face detection to leave people photos alone) happens **on-device**.
* **Device information** (model, Android version, CPU architecture, RAM, storage, battery): shown on the System tab only. It is never stored or sent.
* **Settings you enter** (your name for the agent title, folder rules, schedule, an optional Gemini API key): stored privately on your device.

## Data we collect
**None.** The app has no analytics, advertising, crash reporting, accounts or telemetry. The developer receives no data from you.

## Optional Gemini feature (off by default)
If you turn on AI mode **and** enter your own Google Gemini API key, the app sends only screenshots that the offline pass marked *Unclear* to Google's Gemini API to classify them. It never sends WhatsApp media, files in never-touch folders (banking, private, etc.) or photos of people. Data sent is governed by Google's terms for your key. You can turn this off or delete the key at any time in Settings.

## Ad Shield
Ad Shield only copies a DNS hostname (e.g. `dns.adguard-dns.com`) to your clipboard and opens Android settings. If you choose to enable Private DNS, your device's DNS lookups go to that provider under its own privacy policy. ShotSort does not see or route your traffic.

## Permissions
* **All files access**: to read your screenshot/camera folders, write sorted folders and reports, and clean junk you confirm.
* **Notifications**: run summaries. **Run at startup / foreground service**: scheduled sorting.
* **Internet**: used only by the optional Gemini feature.

## Deleting your data
Everything the app creates lives on your device: sorted folders, `Documents/Sorter Report`, `Sorter Holding`. Delete those folders, or uninstall the app to remove its settings and key. Cleaning deletes only files you select, and every deletion is listed in `Cleaner Log.txt`.

## Children
The app is not directed at children and collects no personal data from anyone.

## Changes
Updates to this policy are published in this repository with the date above.

## Contact
Questions or requests: open an issue at https://github.com/Oliul-Taj/shotsort/issues (or use the developer email shown on the Google Play listing).

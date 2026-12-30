# Sorter Agent for Linux (v2.1.0)

This tool sorts your screenshots and camera photos into topic folders. It is **offline first** and keeps a full report of everything it does.
It names itself **"<your name> - <computer name> Sorter Agent"**. The name comes from your account name (or `$USER`) and the hostname, and you can change both.

## Install (no sudo)

```bash
cd linux
./install.sh              # installs to ~/.local, downloads offline OCR once, then asks the setup questions
#   ./install.sh --no-ocr    skip the RapidOCR download (uses `tesseract` if you have it)
#   ./install.sh --no-setup  install only; run `sorter-agent setup` later
```

* Program files go to `~/.local/share/sorter-agent/`. That folder has its own Python venv, so your system Python is never changed.
* The command is `~/.local/bin/sorter-agent`. If `~/.local/bin` is not on your PATH, add it or use the full path.
* A menu entry called "Sorter Agent (sort now)" is added.
* To remove it, run `~/.local/share/sorter-agent/uninstall.sh`. Your sorted files and reports are **kept**.

Requirements: Python 3.8 or newer. Optional extras:

* `python3-venv`, used for the RapidOCR download.
* `tesseract` as a fallback OCR engine.
* `notify-send` for desktop notifications.
* `systemd --user` for the schedule.

## Where your files are kept

| What | Where (inside your home folder) |
|---|---|
| Sorted screenshots | `Pictures/Screenshots/sorted/<Topic>/` |
| Sorted camera photos (notes, notices, slides only) | `Pictures/Camera/sorted/<Topic>/`, `Pictures/DCIM/Camera/sorted/<Topic>/` |
| Items it was unsure about | `<folder>/sorted/Unclear/` |
| **Sorting report (Excel)** | `Documents/Sorter Report/Sorting Report.xlsx` |
| **Daily activity log (Word)** | `Documents/Sorter Report/Daily Logs/Sorter Log <yyyy-MM-dd>.docx` |
| Guide | `Documents/Sorter Report/WHERE ARE MY FILES.txt` |
| WhatsApp duplicates waiting for approval | `Sorter Holding/WhatsApp duplicates/<date>/` |
| Settings | `~/.config/sorter-agent/config.json` (only you can read it; holds your Gemini key) |
| Memory of processed files | `~/.local/state/sorter-agent/` |

You can print this table at any time with `sorter-agent where`.

## Commands

```
sorter-agent setup        first-run questions
sorter-agent settings     change ANY option later (copy/move, folders, never-touch list, AI, schedule, WhatsApp, OCR, CLIP, notifications)
sorter-agent run          sort now
sorter-agent ai           pass 2 now: ask Gemini about the Unclear items (only with your key)
sorter-agent duplicates   review WhatsApp duplicates, approve deletion or restore
sorter-agent report       rebuild the reports
sorter-agent schedule     re-apply the timer from settings
sorter-agent status       show settings and which OCR and people engines are active
sorter-agent where        where files are kept
```

## How a run works

1. **Pass 1 (always offline).**
   * Each new image is read with offline OCR: RapidOCR, then tesseract, then none.
   * It is copied (the default) or moved (if you chose that) to `<folder>/sorted/<Topic>`.
   * Images it is unsure about go to `sorted/Unclear`.
   * Photos of people stay where they are. People are detected with CLIP from `~/.local/share/sorter-agent/clipenv` if present, otherwise OpenCV, otherwise nothing.
   * Camera photos are only sorted when they clearly show text such as notes, notices or slides.
   * Several screenshots taken in a row from the same video or post become **one report row**.
2. **Pass 2 (optional).** This runs only after pass 1 has sorted everything, and only if you set AI mode to `ask` or `auto` **and** entered your own Gemini API key.
   * Only the Unclear items are sent to Gemini Flash-Lite.
   * Those items are re-sorted and their existing report rows are **updated in place**, not duplicated.
   * Nothing is ever sent to Gemini during pass 1. WhatsApp files are never sent.
3. **WhatsApp duplicates (optional, off by default).**
   * Only exact duplicates count: identical content, not just the same name.
   * The newest copy is kept and older copies go to `Sorter Holding/WhatsApp duplicates/`.
   * Nothing is deleted until you tick files in `sorter-agent duplicates` and confirm. Chats are never read.
4. **Reports and notification.**
   * The report files are written at the end of every run, even if pass 2, WhatsApp or the timer failed or was skipped.
   * A desktop notification shows a summary.

### Never-touch folders
Banking and private folders are never opened. The default list includes `Personal`, `Family`, `Pictures/Banking`, `*bank*`, `*bkash*`, `*nagad*` and similar rules. Hidden folders are always skipped. Rule syntax:

* `Personal` matches a folder named exactly Personal.
* `*bank*` matches any folder whose name contains "bank".
* `Pictures/Banking` matches that exact path.

Edit the list in `sorter-agent settings`.

### The report
`Sorting Report.xlsx` has four sheets.

* **Sorting Report** has one row per image, or per series of screenshots. Its columns are #, Date & time, Original location, Sorted to, Source folder, Source app, Channel/page name, Link (if visible), Topic, Category, Content summary, Keywords, Images in row, Files, Read by and Sort day.
* **Unclear queue**
* **Summary**, including your interest profile.
* **Where files are**

`Sorter Log <date>.docx` is a new Word file each day. It covers runs, counts, files handled, unclear items, WhatsApp actions, errors and where everything is kept.

### Schedule
This is optional. `sorter-agent settings` → "Run automatically?" creates a `systemd --user` timer (`sorter-agent.timer`) at the time and days you pick. To check it: `systemctl --user list-timers sorter-agent.timer`.

## Privacy
* Pass 1 runs fully offline. The only network access is the one-time RapidOCR download at install, plus pass 2 if you enable it with your key.
* Your Gemini key is stored only in `~/.config/sorter-agent/config.json` (mode 600).
* No PDF/Word sorting, no telemetry.

## Tests
`cd ~/.local/share/sorter-agent && python3 -m unittest discover -s tests`. The end-to-end test needs tesseract or RapidOCR; without either it is skipped.

## Python dependencies

The sorter itself uses only the Python standard library. Optional packages are declared in [`pyproject.toml`](pyproject.toml):

- `pip install ".[ocr]"` installs RapidOCR and Pillow for offline OCR.
- `pip install ".[clip]"` installs torch, transformers and Pillow for the optional CLIP classifier.

`install.sh` installs RapidOCR and Pillow into a private environment unless you pass `--no-ocr`.

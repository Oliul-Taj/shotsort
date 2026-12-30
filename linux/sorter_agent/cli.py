"""sorter-agent command line: setup | run | ai | duplicates | settings | schedule | report | where | help | status"""
from __future__ import annotations

import argparse
import os
import subprocess
import sys
from dataclasses import asdict
from pathlib import Path

from . import __version__, config, engine, reports, systemd, vision
from .core import DAY_NAMES, DEFAULT_EXCLUSIONS, human
from .reports import Locations


def ask(q, default=""):
    try:
        a = input(f"{q}" + (f" [{default}]" if default != "" else "") + ": ").strip()
    except EOFError:
        a = ""
    return a or default


def yn(q, default=False):
    a = ask(q + (" (Y/n)" if default else " (y/N)"), "").lower()
    return default if not a else a.startswith("y")


def where_text(cfg):
    loc = Locations(cfg.root)
    return loc.guide_text(cfg.agent(), cfg.all_source_folders())


def wizard(cfg: config.Config, first=True):
    """Onboarding (first=True) and Settings share this: every option can be changed later."""
    print(f"\n=== {'Welcome — set up' if first else 'Settings for'} your Sorter Agent ===")
    if first:
        print("I sort your screenshots and camera photos by topic, fully offline, and keep a report of everything I do.")
        print("\nWhere I keep things:\n" + where_text(cfg))
    cfg.user_name = ask("Your name", cfg.user_name or cfg.detected_user())
    cfg.device_name = ask("Device name", cfg.device_name or cfg.detected_device())
    print(f"→ I'll call myself: {config.Config(**{**asdict(cfg)}).agent()}")
    print("\nCopy or move? Copy keeps originals in place and adds a sorted copy (recommended).")
    cfg.move_files = ask("Type copy or move", "move" if cfg.move_files else "copy").lower().startswith("m")
    print(f"\nScreenshot folders (inside {cfg.root}), comma-separated. Sorted files go to <folder>/sorted/<Topic>.")
    cfg.screenshot_folders = [x.strip().strip("/") for x in ask("Screenshot folders", ", ".join(cfg.screenshot_folders)).split(",") if x.strip()]
    cfg.scan_camera = yn("Also sort camera photos (only ones with readable notes/notices/slides; people photos stay)?", cfg.scan_camera)
    if cfg.scan_camera:
        cfg.camera_folders = [x.strip().strip("/") for x in ask("Camera folders", ", ".join(cfg.camera_folders)).split(",") if x.strip()]
    print("\nNever-touch folders. 'Personal' = folder named Personal · '*bank*' = name contains bank · 'Pictures/Banking' = that folder.")
    ex = ask("Never-touch list (comma-separated, 'default' to reset)", ", ".join(cfg.exclusions))
    cfg.exclusions = list(DEFAULT_EXCLUSIONS) if ex.lower() == "default" else [x.strip() for x in ex.split(",") if x.strip()]
    print("\nAI help for unclear items (optional). Pass 1 is always offline; unsure items go to sorted/Unclear.")
    print("Only AFTER everything else is sorted, and only if you allow it with your own Gemini key, those items are sent to Gemini Flash-Lite.")
    cfg.ai_mode = ask("AI mode: off / ask / auto", cfg.ai_mode).lower()
    if cfg.ai_mode not in ("off", "ask", "auto"):
        cfg.ai_mode = "off"
    if cfg.ai_mode != "off":
        k = ask("Gemini API key (blank = keep current)", "")
        if k:
            cfg.gemini_key = k
        if not cfg.gemini_key:
            print("No key → AI stays off.")
            cfg.ai_mode = "off"
        cfg.gemini_model = ask("Gemini model", cfg.gemini_model)
    print("\nSchedule planner (optional): runs automatically with a systemd user timer.")
    s = cfg.sched
    s.enabled = yn("Run automatically?", s.enabled)
    if s.enabled:
        hm = ask("Time (HH:MM, 24h)", f"{s.hour:02d}:{s.minute:02d}")
        try:
            s.hour, s.minute = (int(x) for x in hm.split(":"))
        except ValueError:
            pass
        days = ask("Days (e.g. Mon,Wed,Fri; blank = every day)", ",".join(s.days))
        s.days = [d for d in DAY_NAMES if d.lower() in [x.strip().lower()[:3] for x in days.split(",")]]
    cfg.schedule = asdict(s)
    print("\nWhatsApp duplicates (sensitive): exact duplicates only, newest kept, older copies to holding; delete only after you approve.")
    cfg.whatsapp_enabled = yn("Check a WhatsApp media folder for duplicates?", cfg.whatsapp_enabled)
    if cfg.whatsapp_enabled:
        cfg.whatsapp_folders = [x.strip().strip("/") for x in ask("WhatsApp media folders (inside home, comma-separated)", ", ".join(cfg.whatsapp_folders)).split(",") if x.strip()]
        cfg.whatsapp_never_touch = [x.strip() for x in ask("WhatsApp folders to never touch (comma-separated)", ", ".join(cfg.whatsapp_never_touch)).split(",") if x.strip()]
    if not first or yn("\nShow advanced options (OCR engine, people detection, notifications)?", False):
        o = ask("Offline OCR engine: auto / rapidocr / tesseract / none", cfg.ocr_backend).lower()
        cfg.ocr_backend = o if o in ("auto", "rapidocr", "tesseract", "none") else "auto"
        cfg.use_clip = yn("Use CLIP for people detection if ~/.local/share/sorter-agent/clipenv exists?", cfg.use_clip)
        cfg.notify = yn("Desktop notification with a summary after each run?", cfg.notify)
        try:
            cfg.batch_limit = max(1, int(ask("Max images per run", str(cfg.batch_limit))))
            if cfg.ai_mode != "off":
                cfg.ai_max_per_run = max(1, int(ask("Max unclear items sent to Gemini per run", str(cfg.ai_max_per_run))))
        except ValueError:
            pass
    cfg.onboarded = True
    config.save(cfg)
    print("\nSaved. " + systemd.apply(cfg))
    print("\n" + where_text(cfg))


def cmd_duplicates(cfg, store):
    held = store.held()
    loc = Locations(cfg.root)
    if not held:
        print("No WhatsApp duplicates waiting for approval.")
        return
    print(f"{len(held)} older copies ({human(sum(h['size'] for h in held))}) wait in {loc.hold_root}. The newest copy is still in WhatsApp.\n")
    for i, h in enumerate(held, 1):
        print(f"{i:3d}. {loc.rel(h['original'])} ({human(h['size'])})\n     kept: {loc.rel(h['kept'])}")
    a = ask("\nType 'delete all', 'delete 1,3,5', 'restore all', 'restore 2' or press Enter to keep waiting", "")
    if not a:
        return
    verb, _, sel = a.partition(" ")
    chosen = held if sel.strip() == "all" else [held[int(x) - 1] for x in sel.replace(" ", "").split(",") if x.isdigit() and 0 < int(x) <= len(held)]
    if verb == "delete" and chosen:
        if ask(f"Permanently delete {len(chosen)} file(s) ({human(sum(h['size'] for h in chosen))})? Type YES", "") == "YES":
            print(f"Deleted {engine.delete_approved(cfg, store, chosen, engine.today())} file(s).")
    elif verb == "restore" and chosen:
        print(f"Restored {engine.restore(cfg, store, chosen, engine.today())} file(s).")
    reports.write_all(store, cfg, engine.today(), cfg.agent())


def main(argv=None):
    ap = argparse.ArgumentParser(prog="sorter-agent", description="Offline-first screenshot/photo sorter with xlsx + daily docx reports.")
    ap.add_argument("--version", action="version", version=__version__)
    sub = ap.add_subparsers(dest="cmd")
    r = sub.add_parser("run", help="sort now (pass 1 offline → optional pass 2 → WhatsApp → reports → notification)")
    r.add_argument("--trigger", default="Manual")
    for n, h in [("setup", "first-run onboarding"), ("settings", "change any option"), ("ai", "pass 2: ask Gemini about unclear items now"),
                 ("duplicates", "review/approve WhatsApp duplicates"), ("schedule", "apply the schedule from settings"),
                 ("report", "rebuild the reports now"), ("where", "show where files and reports are kept"),
                 ("status", "show settings and engines"), ("history", "list past run summaries"), ("help", "how it works")]:
        sub.add_parser(n, help=h)
    a = ap.parse_args(argv)
    cfg, store = config.load(), config.Store()
    if a.cmd in (None, "help"):
        ap.print_help()
        print("\n" + where_text(cfg))
        print("How a run works: 1) offline pass sorts into <folder>/sorted/<Topic>, unsure → sorted/Unclear, people photos stay;\n"
              "2) optional Gemini pass only after that, only with your key; 3) optional WhatsApp duplicate check; 4) reports + notification.")
        if not cfg.onboarded:
            print("\nFirst time? Run: sorter-agent setup")
        return 0
    if a.cmd in ("setup", "settings"):
        wizard(cfg, first=a.cmd == "setup" or not cfg.onboarded)
        return 0
    if a.cmd == "where":
        print(where_text(cfg)); return 0
    if a.cmd == "status":
        print(f"{cfg.agent()}  (v{__version__})\nMode: {'move' if cfg.move_files else 'copy'} · AI: {cfg.ai_mode if cfg.ai_allowed else 'off'} · "
              f"Schedule: {cfg.sched.describe()} · WhatsApp: {'on' if cfg.whatsapp_enabled else 'off'}\n"
              f"OCR engine: {vision.ocr_backend(cfg.ocr_backend)} · CLIP: {'yes' if vision.CLIP_PY.exists() and cfg.use_clip else 'no'}\n"
              f"Config: {config.CONFIG_DIR / 'config.json'} · State: {config.STATE_DIR}")
        return 0
    if a.cmd == "history":
        import json, time
        hf = config.STATE_DIR / "history.jsonl"
        rows = []
        if hf.exists():
            for line in hf.read_text(encoding="utf-8").splitlines():
                try: rows.append(json.loads(line))
                except Exception: pass
        if not rows:
            print("No runs saved yet.")
        for r in reversed(rows[-50:]):
            print(time.strftime("%Y-%m-%d %H:%M", time.localtime(r["t"] / 1000)), "·", r.get("title", ""))
            for l in str(r.get("text", "")).splitlines():
                print("    " + l)
            print()
        return 0
    if a.cmd == "schedule":
        print(systemd.apply(cfg)); return 0
    if a.cmd == "report":
        p = reports.write_all(store, cfg, engine.today(), cfg.agent())
        print("\n".join(p) or f"Reports updated in {Locations(cfg.root).report_dir}"); return 0
    if a.cmd == "duplicates":
        cmd_duplicates(cfg, store); return 0
    if a.cmd == "ai":
        b = engine.pass2_blocker(cfg)
        if b:
            print(b)
        rec = engine.pass2(cfg, store, progress=lambda i, n: print(f"\rAsking Gemini {i}/{n}", end="", flush=True))
        store.add_run(engine.today(), rec)
        print("\n" + engine.finish(cfg, store, engine.today(), f"{cfg.agent()}: Gemini pass finished",
                                   [f"Gemini clarified {rec.ai_resolved} unclear item(s); report rows updated."] + rec.notes + rec.errors[:3]))
        return 0
    if a.cmd == "run":
        if not cfg.onboarded and sys.stdin.isatty():
            wizard(cfg, first=True)
        tty = sys.stdin.isatty()
        prompt = (lambda n: yn(f"{n} unclear item(s) left after offline sorting. Ask Gemini to read them?", False)) if tty else None
        prog = (lambda i, n: print(f"\rReading image {i}/{n}", end="", flush=True)) if tty else None
        print("\n" + engine.run_all(cfg, store, a.trigger, prog, prompt))
        return 0
    return 0


if __name__ == "__main__":
    sys.exit(main())

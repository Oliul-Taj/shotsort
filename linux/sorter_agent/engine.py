"""The run: pass 1 (offline) → pass 2 (Gemini, optional, only after pass 1) → WhatsApp duplicates → reports → notification."""
from __future__ import annotations
import sys

import datetime as _dt
import hashlib
import os
import shutil
import socket
import subprocess
import time
from dataclasses import replace
from pathlib import Path

from . import gemini, reports, vision
from .config import Config, Store
from .core import (LEAVE, UNCLEAR, UNCLEAR_D, Classifier, RunRecord, ShotItem, decide, detect_source, excerpt, find_link, group,
                   has_meaningful_text, human, is_bank_package, is_excluded, mask_numbers, meaningful_words, merge_pass2,
                   package_from_filename, parse_rules, plan_duplicates, shot_time_ms)
from .reports import Locations

IMG_EXT = {".jpg", ".jpeg", ".png", ".webp"}
today = lambda: _dt.date.today().isoformat()
now_ms = lambda: int(time.time() * 1000)


def _key(p: Path):
    st = p.stat()
    return f"{p}|{st.st_size}|{int(st.st_mtime)}"


def _unique(d: Path, name: str) -> Path:
    t = d / name
    if not t.exists():
        return t
    stem, ext, i = t.stem, t.suffix, 1
    while (d / f"{stem} ({i}){ext}").exists():
        i += 1
    return d / f"{stem} ({i}){ext}"


def place(src: Path, dest_dir: Path, move: bool) -> Path:
    dest_dir.mkdir(parents=True, exist_ok=True)
    t = _unique(dest_dir, src.name)
    if move:
        shutil.move(str(src), str(t))
    else:
        shutil.copy2(str(src), str(t))
    return t


def pass1(cfg: Config, store: Store, trigger: str, progress=None):
    started = now_ms()
    loc = Locations(cfg.root)
    rules = parse_rules(cfg.exclusions)
    processed = store.processed()
    errors, notes, scanned, sorted_to = [], [], {}, {}
    excluded = left = unclear = 0
    backend = vision.ocr_backend(cfg.ocr_backend)
    if backend == "none":
        notes.append("No offline OCR engine found (install.sh can add RapidOCR; or install tesseract). Screenshots went to Unclear.")
    cam = set(cfg.camera_folders) if cfg.scan_camera else set()
    cands = []
    for folder in dict.fromkeys(cfg.all_source_folders()):
        d = Path(cfg.root) / folder
        if not d.is_dir():
            continue
        if is_excluded(folder, rules):
            excluded += 1
            notes.append(f"Skipped never-touch folder: {folder}")
            continue
        for f in d.iterdir():
            if f.is_file() and f.suffix.lower() in IMG_EXT and not f.name.startswith(".") and _key(f) not in processed:
                if sys.platform == "darwin" and folder.strip("/") == "Desktop" and not f.name.lower().startswith(("screenshot", "screen shot")):
                    continue  # on macOS the Desktop holds other files too; only screenshots are sorted there
                cands.append((folder, f))
    cands.sort(key=lambda t: shot_time_ms(t[1]))
    # v2.1: one run sorts every unsorted image. The old per-run cap (batch_limit) left the rest for a later run.
    batch = cands
    clf = Classifier.default()
    people = vision.people_scores([str(f) for _, f in batch], cfg.use_clip)
    new_items = []
    try:
        for i, (folder, f) in enumerate(batch, 1):
            if progress:
                progress(i, len(batch))
            scanned[folder] = scanned.get(folder, 0) + 1
            try:
                if is_bank_package(package_from_filename(f.name)):
                    processed.add(_key(f)); excluded += 1
                    continue
                is_cam = folder in cam
                text = vision.read_text(str(f), backend) if backend != "none" else ""
                pp = people.get(str(f), 0.0)
                has_people = pp >= 0.6 if is_cam else (pp >= 0.6 and (not has_meaningful_text(text) or pp >= 0.85))
                src, chan = detect_source(f.name, text)
                c = clf.classify(text, src) if text.strip() else None
                dec = decide(is_cam, has_people, text, c)
                if dec == LEAVE:
                    left += 1; processed.add(_key(f))
                    continue
                cat = UNCLEAR if dec == UNCLEAR_D else c.category
                dest = Path(loc.sorted_dir(folder, cat))
                orig, t_ms, k = str(f), shot_time_ms(f), _key(f)
                target = place(f, dest, cfg.move_files)
                processed.add(k)
                if cfg.move_files:
                    processed.add(_key(target))
                sorted_to[str(dest)] = sorted_to.get(str(dest), 0) + 1
                unclear += dec == UNCLEAR_D
                sig = sorted(set(meaningful_words(text)))[:25]
                new_items.append(ShotItem(f.name, str(target), t_ms, "Camera" if is_cam else src, mask_numbers(chan) if chan else None, cat,
                                          c.topic if c else "(no readable text)", c.keywords if c else [], sig, orig, folder, find_link(text),
                                          None if (c and c.category == "Finance") else excerpt(text), f"Offline OCR ({backend})", dec == UNCLEAR_D))
            except Exception as e:  # noqa
                errors.append(f"{f.name}: {type(e).__name__} {e}".strip())
    finally:
        if new_items:
            store.save_entries(store.entries() + group(new_items, today()))
        store.save_processed(processed)
    remaining = len(cands) - len(batch)
    if remaining:
        notes.append(f"{remaining} image(s) wait for the next run (batch limit {cfg.batch_limit}).")
    rec = RunRecord(started, now_ms(), "Move" if cfg.move_files else "Copy", trigger, scanned, sorted_to, left, excluded, unclear,
                    errors=errors, notes=notes)
    total_unclear = sum(1 for e in store.entries() for s in e.items if s.unclear)
    return rec, remaining, total_unclear


def online(host="generativelanguage.googleapis.com") -> bool:
    try:
        socket.create_connection((host, 443), timeout=5).close()
        return True
    except OSError:
        return False


def pass2_blocker(cfg: Config):
    if not cfg.gemini_key.strip():
        return "Gemini pass skipped: no API key set (sorter-agent settings). Unclear items stay in sorted/Unclear."
    if cfg.ai_mode == "off":
        return "Gemini pass skipped: AI is turned off in settings."
    if not online():
        return "Gemini pass skipped: no internet. Unclear items stay queued for next time."
    return None


def pass2(cfg: Config, store: Store, trigger="Pass 2 (Gemini)", progress=None, call=gemini.call) -> RunRecord:
    started = now_ms()
    mode = "Move" if cfg.move_files else "Copy"
    b = pass2_blocker(cfg) if call is gemini.call else None
    if b:
        return RunRecord(started, started, mode, trigger, notes=[b])
    loc = Locations(cfg.root)
    entries = store.entries()
    queue = [s for e in entries for s in e.items if s.unclear and s.source != "Camera" and s.category != "Finance" and Path(s.path).exists()][: cfg.ai_max_per_run]
    errors, notes, sorted_to, updated = [], [], {}, {}
    for i, s in enumerate(queue, 1):
        if progress:
            progress(i, len(queue))
        try:
            code, body = call(cfg.gemini_key, cfg.gemini_model, s.path, " | ".join(x for x in (s.topic, s.summary) if x))
            if code in (401, 403):
                errors.append(f"Gemini rejected the API key (HTTP {code}). Pass 2 stopped."); break
            if code == 429:
                notes.append("Gemini quota/rate limit reached (HTTP 429). Remaining items stay queued."); break
            if not 200 <= code < 300:
                errors.append(f"{s.file_name}: Gemini HTTP {code}"); continue
            r = gemini.parse(body)
            if not r:
                errors.append(f"{s.file_name}: Gemini reply not understood"); continue
            dest = Path(loc.sorted_dir(s.source_folder, r["category"]))
            target = place(Path(s.path), dest, move=True)     # moves OUR copy out of sorted/Unclear
            sorted_to[str(dest)] = sorted_to.get(str(dest), 0) + 1
            updated[s.original_path] = replace(s, path=str(target),
                source=(r["source_app"] or s.source) if s.source in ("Unknown source", "Browser") else s.source,
                channel=s.channel or r["channel"], link=s.link or r["link"], category=r["category"], topic=r["topic"],
                keywords=r["keywords"] or s.keywords, summary=r["summary"], read_by="Gemini Flash-Lite (pass 2)", unclear=False)
        except Exception as e:  # noqa
            errors.append(f"{s.file_name}: {type(e).__name__} {e}".strip())
    if updated:
        store.save_entries(merge_pass2(entries, updated))
    left = sum(1 for e in entries for s in e.items if s.unclear) - len(updated)
    if left > 0:
        notes.append(f"{left} item(s) still in the Unclear queue.")
    notes.insert(0, f"Gemini read {len(queue)} unclear item(s) after the offline pass; {len(updated)} re-sorted and their report rows updated.")
    return RunRecord(started, now_ms(), "Gemini re-sort", trigger, {}, sorted_to, ai_resolved=len(updated), errors=errors, notes=notes)


def _sha256(p: Path) -> str:
    h = hashlib.sha256()
    with open(p, "rb") as f:
        for chunk in iter(lambda: f.read(1 << 18), b""):
            h.update(chunk)
    return h.hexdigest()


def whatsapp(cfg: Config, store: Store, day: str, trigger: str) -> RunRecord:
    started = now_ms()
    loc = Locations(cfg.root)
    rules = parse_rules(cfg.exclusions) + parse_rules(cfg.whatsapp_never_touch)
    files, skipped, errors, lines, notes = [], 0, [], [], []
    for folder in cfg.whatsapp_folders:
        base = Path(cfg.root) / folder
        if not base.is_dir():
            continue
        for dirpath, dirnames, filenames in os.walk(base):
            rel = os.path.relpath(dirpath, cfg.root)
            if is_excluded(rel, rules):
                skipped += 1; dirnames[:] = []
                continue
            for n in filenames:
                p = Path(dirpath) / n
                if not n.startswith(".") and p.is_file() and p.stat().st_size > 0:
                    files.append(p)
    by_size = {}
    for p in files:
        by_size.setdefault(p.stat().st_size, []).append(p)
    infos = []
    for g in by_size.values():
        if len(g) > 1:
            for p in g:
                try:
                    st = p.stat(); infos.append((str(p), st.st_size, st.st_mtime, _sha256(p)))
                except OSError:
                    errors.append(f"{p.name}: could not read")
    plan = plan_duplicates(infos)
    held = store.held(); n_held = 0; nbytes = 0
    Path(loc.hold_root).mkdir(parents=True, exist_ok=True)
    for g in plan:
        for old in g["older"]:
            target = Path(f"{loc.hold_root}/{day}/{loc.rel(old[0])}")
            try:
                target.parent.mkdir(parents=True, exist_ok=True)
                if target.exists():
                    raise FileExistsError(str(target))
                shutil.move(old[0], target)
                n_held += 1; nbytes += old[1]
                held.append({"original": old[0], "held": str(target), "kept": g["keep"][0], "size": old[1], "day": day})
                lines.append(f"Held {loc.rel(old[0])} ({human(old[1])}) — kept newest: {loc.rel(g['keep'][0])}")
            except Exception as e:  # noqa
                errors.append(f"Could not move duplicate {Path(old[0]).name} to holding: {e}")
    store.save_held(held); store.add_dup_lines(day, lines)
    if skipped:
        notes.append(f"WhatsApp: {skipped} never-touch/hidden folder(s) skipped.")
    if n_held:
        notes.append(f"WhatsApp: {n_held} older duplicate(s) wait in {loc.rel(loc.hold_root)}/{day} for your approval before deletion.")
    notes.insert(0, f"WhatsApp: checked {len(files)} media file(s), hashed {len(infos)} same-size candidate(s).")
    return RunRecord(started, now_ms(), "WhatsApp check", trigger, {}, {}, 0, skipped, 0, 0,
                     sum(len(g["older"]) for g in plan), n_held, nbytes, 0, [loc.hold_root], errors, notes)


def delete_approved(cfg: Config, store: Store, holds: list, day: str) -> int:
    loc = Locations(cfg.root); n = 0; lines = []
    remaining = store.held()
    for h in holds:
        p = Path(h["held"])
        try:
            if p.exists():
                p.unlink()
            n += 1
            remaining = [x for x in remaining if x["held"] != h["held"]]
            lines.append(f"Deleted after approval: {loc.rel(h['original'])} ({human(h['size'])})")
        except OSError as e:
            lines.append(f"Could not delete {p.name}: {e}")
    store.save_held(remaining); store.add_dup_lines(day, lines)
    t = now_ms()
    store.add_run(day, RunRecord(t, t, "Delete", "Your approval", duplicates_deleted=n))
    return n


def restore(cfg: Config, store: Store, holds: list, day: str) -> int:
    loc = Locations(cfg.root); n = 0; lines = []
    remaining = store.held()
    for h in holds:
        src, dst = Path(h["held"]), Path(h["original"])
        if src.exists() and not dst.exists():
            dst.parent.mkdir(parents=True, exist_ok=True)
            shutil.move(str(src), str(dst)); n += 1
            remaining = [x for x in remaining if x["held"] != h["held"]]
            lines.append(f"Restored to WhatsApp folder: {loc.rel(h['original'])}")
    store.save_held(remaining); store.add_dup_lines(day, lines)
    return n


def notify(cfg: Config, title: str, body: str):
    if not cfg.notify:
        return
    if sys.platform == "darwin":
        # macOS: Notification Center through osascript. The text is passed as arguments, so quotes are safe.
        try:
            subprocess.run(["osascript", "-e", "on run argv", "-e", "display notification (item 2 of argv) with title (item 1 of argv)",
                            "-e", "end run", title, body[:500]], timeout=10, capture_output=True)
        except Exception:  # noqa
            pass
        return
    if not shutil.which("notify-send"):
        return
    env = dict(os.environ)
    env.setdefault("DBUS_SESSION_BUS_ADDRESS", f"unix:path=/run/user/{os.getuid()}/bus")
    env.setdefault("DISPLAY", ":0")
    try:
        subprocess.run(["notify-send", "-a", "Sorter Agent", "-i", "folder-pictures", title, body], env=env, timeout=10)
    except Exception:  # noqa
        pass


def finish(cfg: Config, store: Store, day: str, title: str, lines: list) -> str:
    """Reports are ALWAYS written, whatever happened before."""
    try:
        problems = reports.write_all(store, cfg, day, cfg.agent())
    except Exception as e:  # noqa
        problems = [f"Reports failed: {e}"]
    loc = Locations(cfg.root)
    text = "\n".join(lines + problems + [f"Report: {loc.xlsx}", f"Today's log: {loc.daily_log(day)}"])
    try:
        import json, time
        from .config import STATE_DIR
        STATE_DIR.mkdir(parents=True, exist_ok=True)
        hf = STATE_DIR / "history.jsonl"
        with open(hf, "a", encoding="utf-8") as fh:
            fh.write(json.dumps({"t": int(time.time() * 1000), "title": title, "text": text}, ensure_ascii=False) + "\n")
    except Exception:  # noqa  history is best-effort and never blocks a run
        pass
    notify(cfg, title, text)
    return text


def run_all(cfg: Config, store: Store, trigger="Manual", progress=None, allow_ai_prompt=None) -> str:
    """allow_ai_prompt: callable(n)->bool used in 'ask' mode from a terminal; None = scheduled (sends a notification instead)."""
    day, lines = today(), []
    try:
        p1 = None
        try:
            rec, remaining, total_unclear = pass1(cfg, store, trigger, progress)
            store.add_run(day, rec); p1 = (remaining, total_unclear)
            lines.append(f"Scanned {sum(rec.scanned_by_folder.values())}, sorted {sum(rec.sorted_by_folder.values())} ({rec.mode.lower()}), "
                         f"left {rec.left_in_place} in place, {rec.unclear_queued} to Unclear" + (f", {len(rec.errors)} error(s)" if rec.errors else ""))
        except Exception as e:  # noqa
            t = now_ms(); store.add_run(day, RunRecord(t, t, "-", trigger, errors=[f"Offline sorting failed: {type(e).__name__} {e}"]))
            lines.append(f"Offline sorting stopped: {e}")
        if p1 and p1[0] == 0 and p1[1] > 0:       # pass 2 strictly after pass 1 has nothing left
            go = cfg.ai_allowed and (cfg.ai_mode == "auto" or (cfg.ai_mode == "ask" and allow_ai_prompt and allow_ai_prompt(p1[1])))
            if go:
                try:
                    r = pass2(cfg, store); store.add_run(day, r)
                    lines.append(f"Gemini clarified {r.ai_resolved} of {p1[1]} unclear item(s). " + " ".join(r.notes))
                except Exception as e:  # noqa
                    t = now_ms(); store.add_run(day, RunRecord(t, t, "-", "Pass 2 (Gemini)", errors=[f"Gemini pass failed: {e}"]))
                    lines.append(f"Gemini pass failed: {e}")
            elif cfg.ai_allowed and cfg.ai_mode == "ask":
                lines.append(f"{p1[1]} unclear item(s): run `sorter-agent ai` to ask Gemini about them.")
            else:
                lines.append(f"{p1[1]} item(s) wait in sorted/Unclear (offline only).")
        if cfg.whatsapp_enabled:
            try:
                r = whatsapp(cfg, store, day, trigger); store.add_run(day, r)
                lines.append(f"WhatsApp: {r.duplicates_held} exact duplicate(s) ({human(r.duplicate_bytes)}) moved to holding — run `sorter-agent duplicates` to approve.")
            except Exception as e:  # noqa
                t = now_ms(); store.add_run(day, RunRecord(t, t, "-", trigger, errors=[f"WhatsApp duplicate check failed: {e}"]))
                lines.append(f"WhatsApp check failed: {e}")
        if p1 and p1[0] > 0:
            lines.append(f"{p1[0]} more image(s) wait for the next run.")
    finally:
        text = finish(cfg, store, day, f"{cfg.agent()}: run finished", lines)
    return text

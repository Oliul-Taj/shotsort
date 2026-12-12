"""Sorting Report.xlsx + daily 'Sorter Log <date>.docx' + WHERE ARE MY FILES.txt (same layout as Android)."""
from __future__ import annotations

import datetime as _dt
import os
from pathlib import Path

from .core import UNCLEAR, ReportEntry, RunRecord, human
from .writers import Docx, Xlsx


class Locations:
    def __init__(self, root: str):
        self.root = str(root).rstrip("/")

    report_dir = property(lambda s: f"{s.root}/Documents/Sorter Report")
    xlsx = property(lambda s: f"{s.report_dir}/Sorting Report.xlsx")
    log_dir = property(lambda s: f"{s.report_dir}/Daily Logs")
    where_file = property(lambda s: f"{s.report_dir}/WHERE ARE MY FILES.txt")
    hold_root = property(lambda s: f"{s.root}/Sorter Holding/WhatsApp duplicates")

    def daily_log(self, day): return f"{self.log_dir}/Sorter Log {day}.docx"
    def sorted_dir(self, folder, cat): return f"{self.root}/{folder.strip('/')}/sorted/{cat}"
    def rel(self, p): return str(p)[len(self.root):].lstrip("/") if str(p).startswith(self.root) else str(p)

    def guide(self, folders):
        return [
            ("Sorted screenshots / photos", "\n".join(f"{f.strip('/')}/sorted/<Topic>/" for f in folders)),
            ("Items waiting for a decision", "\n".join(f"{f.strip('/')}/sorted/Unclear/" for f in folders)),
            ("Sorting report (Excel)", self.rel(self.xlsx)),
            ("Daily activity logs (Word)", f"{self.rel(self.log_dir)}/Sorter Log <yyyy-MM-dd>.docx"),
            ("WhatsApp duplicates waiting for your approval", f"{self.rel(self.hold_root)}/<date>/  (deleted only after you approve the list)"),
            ("This guide", self.rel(self.where_file)),
        ]

    def guide_text(self, agent, folders):
        lines = [f"{agent}: where your files are", f"(paths are inside {self.root})", ""]
        for k, v in self.guide(folders):
            lines.append(f"{k}:")
            lines += [f"  {x}" for x in v.splitlines()]
            lines.append("")
        lines += ["Photos of people stay where they were. Private and banking folders are never opened.",
                  "Nothing is deleted without your approval. Copy mode keeps every original in place."]
        return "\n".join(lines) + "\n"


def sort_columns(location_header="Phone location (original)"):
    return ["#", "Date & time", location_header, "Sorted to", "Source folder", "Source app", "Channel / page name",
            "Link (if visible)", "Topic", "Category", "Content summary", "Keywords", "Images in row", "Files", "Read by", "Sort day"]


WIDTHS = [5, 17, 42, 42, 18, 14, 20, 30, 36, 18, 50, 30, 8, 40, 16, 11]
_fmt = lambda ms: _dt.datetime.fromtimestamp(ms / 1000).strftime("%Y-%m-%d %H:%M")
_hm = lambda ms: _dt.datetime.fromtimestamp(ms / 1000).strftime("%H:%M")


def profile(entries):
    cat, kw, src, total = {}, {}, {}, 0
    for e in entries:
        n = len(e.items)
        total += n
        cat[e.category] = cat.get(e.category, 0) + n
        src[e.source] = src.get(e.source, 0) + n
        if e.category != "Finance":
            for k in e.keywords:
                kw[k] = kw.get(k, 0) + 1
    top = lambda m, k: sorted(m.items(), key=lambda kv: (-kv[1], kv[0]))[:k]
    cats = top(cat, 30)
    interest = [c for c in cats if c[0] not in ("Other", "Social_Chat", "Finance", UNCLEAR)]
    status = []
    for i, (c, n) in enumerate(interest[:3]):
        pct = n * 100 // total if total else 0
        level = "Strong" if i == 0 and pct >= 25 else "Regular" if pct >= 10 else "Occasional"
        status.append(f"{level} interest: {c.replace('_', ' ')} ({n} images, {pct}%)")
    return cats, top(kw, 20), top(src, 12), total, status or ["Not enough content yet to estimate interests."]


def row(i, e: ReportEntry, loc: Locations):
    f, l = e.items[0], e.items[-1]
    time = f"{_fmt(f.time_ms)} → {_hm(l.time_ms)}" if e.is_group else _fmt(f.time_ms)
    orig = (loc.rel(f.original_path).rsplit("/", 1)[0] + f"/  ({len(e.items)} files)") if e.is_group else loc.rel(f.original_path)
    if f.path == f.original_path:
        to = "(left in place)"
    else:
        to = loc.rel(f.path).rsplit("/", 1)[0] + "/" if e.is_group else loc.rel(f.path)
    summ = e.summary or ("Finance-related (details withheld)" if e.category == "Finance" else ", ".join(e.keywords[:6]))
    read_by = " + ".join(dict.fromkeys(x.read_by for x in e.items))
    return [i, time, orig, to, f.source_folder, e.source, e.channel or "", e.link or "", e.topic,
            "Unclear (waiting)" if e.category == UNCLEAR else e.category.replace("_", " "), summ or "", ", ".join(e.keywords),
            len(e.items), "\n".join(x.file_name for x in e.items), read_by, e.run_day]


def write_sorting_xlsx(entries, agent, loc: Locations, folders, path, location_header="Original location"):
    x = Xlsx(agent)
    ordered = sorted(entries, key=lambda e: e.items[0].time_ms)
    ordered = sorted(ordered, key=lambda e: e.run_day, reverse=True)
    main = x.sheet("Sorting Report", sort_columns(location_header), WIDTHS)
    for i, e in enumerate(ordered, 1):
        main.append(row(i, e, loc))
    uq = x.sheet("Unclear queue", ["#", "Date & time", location_header, "Waiting in", "Source app", "Offline guess", "Why unclear"], [5, 17, 45, 45, 14, 36, 40])
    n = 0
    for e in ordered:
        for s in e.items:
            if s.unclear:
                n += 1
                uq.append([n, _fmt(s.time_ms), loc.rel(s.original_path), loc.rel(s.path), s.source, s.topic,
                           "Offline reading was not confident. Pass 2 (Gemini) can clarify it if you add a key and allow it; otherwise sort it by hand."])
    cats, kws, srcs, total, status = profile(entries)
    sm = x.sheet("Summary", ["Item", "Value"], [34, 70])
    sm += [["Generated by", agent], ["Last updated", _dt.datetime.now().strftime("%Y-%m-%d %H:%M")], ["Report rows", len(ordered)],
           ["Images indexed", total], ["Still unclear", n]]
    sm += [["Interest profile", s] for s in status]
    sm += [[f"Category: {c.replace('_', ' ')}", k] for c, k in cats]
    sm += [[f"Source: {c}", k] for c, k in srcs]
    if kws:
        sm.append(["Top keywords", ", ".join(f"{a} ({b})" for a, b in kws)])
    wh = x.sheet("Where files are", ["What", f"Where (inside {loc.root})"], [40, 80])
    wh += [[k, v] for k, v in loc.guide(folders)]
    x.save(path, "Sorting Report")


def write_daily_log(day, runs: list[RunRecord], day_entries, dup_lines, agent, loc: Locations, folders, path):
    d = Docx(author=agent)
    d.title(f"Sorter Activity Log — {day}")
    d.labeled("Generated by", agent)
    d.labeled("Last updated", _dt.datetime.now().strftime("%Y-%m-%d %H:%M"))
    d.labeled("This file", loc.rel(loc.daily_log(day)))
    tot = lambda a: sum(getattr(r, a) for r in runs)
    scanned, sorted_ = {}, {}
    for r in runs:
        for k, v in r.scanned_by_folder.items():
            scanned[k] = scanned.get(k, 0) + v
        for k, v in r.sorted_by_folder.items():
            sorted_[k] = sorted_.get(k, 0) + v
    errors = [e for r in runs for e in r.errors]
    d.h1("Today at a glance")
    modes = "/".join(dict.fromkeys(r.mode for r in runs if r.mode in ("Copy", "Move")))
    d.bullet(f"Runs today: {len(runs)}" + (f" (sorting mode: {modes})" if modes else ""))
    d.bullet(f"Images scanned: {sum(scanned.values())}")
    first_sorted = sum(sum(r.sorted_by_folder.values()) for r in runs if r.mode in ("Copy", "Move"))
    verb = {"Copy": "copied", "Move": "moved"}.get(modes, "copied/moved")
    d.bullet(f"Files {verb} into sorted folders (offline pass): {first_sorted}")
    d.bullet(f"Left in place (photos of people / no readable content): {tot('left_in_place')}")
    d.bullet(f"Skipped without opening (private / banking / never-touch folders): {tot('excluded_skipped')}")
    d.bullet(f"Put in the Unclear queue (pass 1): {tot('unclear_queued')}")
    d.bullet(f"Clarified by Gemini (pass 2): {tot('ai_resolved')}")
    d.bullet(f"WhatsApp exact duplicates found: {tot('duplicates_found')}, moved to holding: {tot('duplicates_held')} ({human(tot('duplicate_bytes'))}), deleted after your approval: {tot('duplicates_deleted')}")
    d.bullet(f"Errors: {len(errors)}")
    d.h1("Runs")
    if not runs:
        d.text("No runs recorded today.")
    else:
        d.table(["Started", "Finished", "Trigger", "Mode", "Scanned", "Sorted", "Unclear", "Gemini", "Errors"],
                [[_hm(r.started_ms), _hm(r.finished_ms), r.trigger, r.mode, str(sum(r.scanned_by_folder.values())), str(sum(r.sorted_by_folder.values())),
                  str(r.unclear_queued), str(r.ai_resolved), str(len(r.errors))] for r in runs], [800, 800, 1700, 800, 1000, 900, 1000, 900, 800])
    d.h1("What was scanned")
    if scanned:
        d.table(["Folder", "Images examined"], [[k, str(v)] for k, v in scanned.items()], [7000, 2600])
    else:
        d.text("Nothing new to scan.")
    d.h1("Where each output went")
    if sorted_:
        d.table(["Destination folder", "Files"], [[loc.rel(k), str(v)] for k, v in sorted(sorted_.items())], [7600, 2000])
    else:
        d.text("No files were copied or moved today.")
    items = sorted(((e, s) for e in day_entries for s in e.items), key=lambda t: t[1].time_ms)
    d.h1(f"Files handled today ({len(items)})")
    if not items:
        d.text("None.")
    else:
        d.table(["Time", "File", "From", "To", "Topic / category"],
                [[_hm(s.time_ms), s.file_name, loc.rel(s.original_path).rsplit("/", 1)[0],
                  "(left in place)" if s.path == s.original_path else loc.rel(s.path).rsplit("/", 1)[0],
                  f"{e.topic} [{'Unclear' if s.unclear else s.category.replace('_', ' ')}]"] for e, s in items[:300]],
                [700, 2600, 2000, 2300, 2000])
        if len(items) > 300:
            d.text(f"…and {len(items) - 300} more. Every file is listed in {loc.rel(loc.xlsx)}.", italic=True)
    unclear = [s for _, s in items if s.unclear]
    d.h1("Unclear queue")
    if not unclear:
        d.text("Nothing is waiting.")
    else:
        d.text(f"{len(unclear)} item(s) wait in the sorted/Unclear folders. Pass 2 (Gemini, optional) or you can decide them.")
        for s in unclear[:100]:
            d.bullet(loc.rel(s.path))
    d.h1("WhatsApp duplicates")
    if not dup_lines:
        d.text("No WhatsApp duplicate work today (or the WhatsApp feature is off).")
    for l in dup_lines[:300]:
        d.bullet(l)
    d.h1("Errors")
    if not errors:
        d.text("No errors.")
    for e in errors:
        d.bullet(e)
    notes = list(dict.fromkeys(n for r in runs for n in r.notes))
    if notes:
        d.h1("Notes")
        for n in notes:
            d.bullet(n)
    d.h1("Reports and files written")
    for o in dict.fromkeys([o for r in runs for o in r.outputs] + [loc.xlsx, loc.daily_log(day)]):
        d.bullet(loc.rel(o))
    d.h1("Where to find everything")
    for k, v in loc.guide(folders):
        d.labeled(k, v.replace("\n", "; "))
    d.save(path, f"Sorter Activity Log {day}")


def _atomic(path, fn):
    p = Path(path)
    p.parent.mkdir(parents=True, exist_ok=True)
    tmp = p.with_name("." + p.name + ".tmp")
    fn(str(tmp))
    os.replace(tmp, p)


def write_all(store, cfg, day, agent) -> list[str]:
    """Writes all three report files independently; returns problems (empty = all OK)."""
    loc = Locations(cfg.root)
    folders = cfg.all_source_folders()
    problems = []
    try:
        entries = store.entries()
    except Exception as e:  # noqa
        entries, _ = [], problems.append(f"Could not read stored rows: {e}")
    try:
        _atomic(loc.xlsx, lambda p: write_sorting_xlsx(entries, agent, loc, folders, p))
    except Exception as e:  # noqa
        problems.append(f"Sorting Report.xlsx not written: {e}")
    try:
        _atomic(loc.daily_log(day), lambda p: write_daily_log(day, store.runs(day), [e for e in entries if e.run_day == day],
                                                              store.dup_lines(day), agent, loc, folders, p))
    except Exception as e:  # noqa
        problems.append(f"Daily log not written: {e}")
    try:
        _atomic(loc.where_file, lambda p: Path(p).write_text(loc.guide_text(agent, folders), encoding="utf-8"))
    except Exception as e:  # noqa
        problems.append(f"Guide not written: {e}")
    return problems

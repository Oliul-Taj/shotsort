"""Pure logic shared with the Android app (same rules, same report layout)."""
from __future__ import annotations

import datetime as _dt
import json
import math
import os
import re
from dataclasses import dataclass, field, asdict
from pathlib import Path
from typing import Optional

DATA = Path(__file__).with_name("data")
UNCLEAR = "Unclear"
CATEGORIES = ["Educational", "Tech_Educational", "University", "Programming", "Electronics_Robotics",
              "Jobs_Career", "News", "Shopping", "Finance", "Social_Chat", "Other"]

# ----------------------------------------------------------------- text utils
STOP = set("""the and for with that this from your you are was were have has had but not all any can will just into about
they them their there what when where which who how why our out its it's his her she him been more most some such than then
too very also only over here each other these those would could should may might must shall being does did doing one two get
got make made like now new see use using used via per""".split()) | {"এবং", "করে", "একটি", "থেকে", "জন্য", "হয়", "এই", "আর", "কি", "না", "যে", "তার", "তা", "হবে", "ছিল"}
UI_NOISE = set("""follow following followers like likes liked comment comments share shares reply replies views view subscribe
subscribed subscribers send message messages home search reels reel stories story post posts sponsored suggested more translate
edit save saved report notifications menu profile explore shorts library watch live ago hours minutes days weeks yesterday today
seen online typing sent delivered read tap swipe open close cancel done next back skip http https www com html video photo photos
audio original sound remix lte volte wifi pm am google play instagram facebook youtube linkedin telegram whatsapp tiktok twitter
messenger chrome repost retweet quote bookmark""".split()) | {"see more"}
_WORD = re.compile(r"[^\W\d_][\w+#.\-]{2,}", re.UNICODE)


def normalize(s: str) -> str:
    return re.sub(r"\s+", " ", s.lower()).strip()


def words(text: str) -> list[str]:
    out = []
    for m in _WORD.finditer(text.lower()):
        w = m.group(0).strip(".-")
        if len(w) >= 3:
            out.append(w)
    return out


def meaningful_words(text: str) -> list[str]:
    return [w for w in words(text) if w not in STOP and w not in UI_NOISE and not all(c.isdigit() or c == "." for c in w)]


def has_meaningful_text(text: str, min_words: int = 6) -> bool:
    return len(set(meaningful_words(text))) >= min_words


def mask_numbers(s: str) -> str:
    def rep(m):
        d = "".join(c for c in m.group(0) if c.isdigit())
        return "•" * (len(d) - 2) + d[-2:] if len(d) >= 7 else m.group(0)
    return re.sub(r"(?<!\d)(\d[\d \-]{6,}\d)(?!\d)", rep, s)


def jaccard(a: set, b: set) -> float:
    if not a and not b:
        return 1.0
    u = len(a | b)
    return 0.0 if u == 0 else len(a & b) / u


def top_keywords(text: str, n: int = 6, boost: set = frozenset()) -> list[str]:
    counts: dict[str, float] = {}
    for w in meaningful_words(text):
        if len(w) < 4 and w not in boost:
            continue
        counts[w] = counts.get(w, 0.0) + (3.0 if w in boost else 1.0)
    return [k for k, _ in sorted(counts.items(), key=lambda kv: (-kv[1], kv[0]))[:n]]


def topic(text: str, keywords: list[str]) -> str:
    best, best_s = None, 0.0
    for line in (l.strip() for l in text.splitlines()):
        if not 12 <= len(line) <= 140:
            continue
        ws, mw = words(line), meaningful_words(line)
        letters = sum(c.isalpha() for c in line) / max(len(line), 1)
        s = len(mw) + 2.0 * sum(1 for w in mw if w in keywords)
        if not 3 <= len(ws) <= 14:
            s -= 3
        if letters < 0.6:
            s -= 3
        if s > best_s:
            best, best_s = line, s
    return mask_numbers(best or (", ".join(keywords[:3]) or "(no clear topic)"))


def excerpt(text: str, max_len: int = 220) -> Optional[str]:
    lines = [l.strip() for l in text.splitlines()]
    lines = [l for l in lines if len(words(l)) >= 3 and sum(c.isalpha() for c in l) / max(len(l), 1) >= 0.55 and len(meaningful_words(l)) >= 2]
    if not lines:
        return None
    out = ""
    for l in lines:
        if len(out) + len(l) > max_len:
            if not out:
                out = l[:max_len] + "…"
            break
        out = (out + " / " if out else "") + l
    return mask_numbers(out)


# ----------------------------------------------------------------- classifier
@dataclass
class Classification:
    category: str
    score: float
    keywords: list
    topic: str


SOURCE_PRIOR = {"LinkedIn": ("Jobs_Career", 1.5), "WhatsApp": ("Social_Chat", 2.0), "Messenger": ("Social_Chat", 2.0),
                "Telegram": ("Social_Chat", 0.5), "Discord": ("Social_Chat", 1.0), "Daraz": ("Shopping", 3.0),
                "Google Classroom": ("University", 3.0), "Coursera": ("Educational", 3.0), "Udemy": ("Educational", 3.0),
                "GitHub": ("Programming", 3.0)}


class Classifier:
    def __init__(self, keywords: dict[str, list[str]]):
        self.keywords = {k: [w.lower().strip() for w in v if w.strip()] for k, v in keywords.items()}
        self.all_keywords = {p for v in self.keywords.values() for kw in v for p in kw.split(" ")}
        self.patterns = {c: [(kw, re.compile(r"(?<![^\W_])" + re.escape(kw) + r"(?![^\W_])")) for kw in kws] for c, kws in self.keywords.items()}

    @classmethod
    def default(cls) -> "Classifier":
        return cls(json.loads((DATA / "default_keywords.json").read_text(encoding="utf-8")))

    def scores(self, text: str, source: Optional[str] = None) -> dict[str, float]:
        low = normalize(text)
        res = {}
        for cat, pats in self.patterns.items():
            s = 0.0
            for kw, rx in pats:
                n = len(rx.findall(low))
                if n:
                    s += (2.0 if " " in kw else 1.0) * (1 + math.log(n))
            res[cat] = s
        if source in SOURCE_PRIOR and SOURCE_PRIOR[source][0] in res:
            c, b = SOURCE_PRIOR[source]
            res[c] += b
        return res

    def classify(self, text: str, source: Optional[str] = None) -> Classification:
        sc = self.scores(text, source)
        best = max(sc.items(), key=lambda kv: kv[1]) if sc else None
        cat = "Other" if best is None or best[1] < 1.0 else best[0]
        kws = [mask_numbers(k) for k in top_keywords(text, 6, self.all_keywords)]
        kws = [k for k in kws if any(c.isalpha() for c in k)]
        tp = "Finance-related screenshot (details withheld)" if cat == "Finance" else topic(text, kws)
        return Classification(cat, best[1] if best else 0.0, kws, tp)


# ----------------------------------------------------------------- source detection
PACKAGES = {"com.instagram.android": "Instagram", "com.facebook.katana": "Facebook", "com.facebook.lite": "Facebook Lite",
            "com.facebook.orca": "Messenger", "com.google.android.youtube": "YouTube", "com.linkedin.android": "LinkedIn",
            "com.zhiliaoapp.musically": "TikTok", "com.twitter.android": "X (Twitter)", "com.whatsapp": "WhatsApp",
            "org.telegram.messenger": "Telegram", "com.android.chrome": "Chrome", "org.mozilla.firefox": "Firefox",
            "com.google.android.gm": "Gmail", "com.google.android.apps.classroom": "Google Classroom", "com.reddit.frontpage": "Reddit",
            "com.discord": "Discord", "com.daraz.android": "Daraz", "com.openai.chatgpt": "ChatGPT", "com.github.android": "GitHub",
            "org.coursera.android": "Coursera", "com.udemy.android": "Udemy", "com.google.android.apps.messaging": "Messages"}
BANK_HINTS = ["bank", "bkash", "nagad", "rocket", "dbbl", "upay", "konasl", "mfs", "wallet", "pay."]
_FILE_PKG = re.compile(r"_([a-z][a-z0-9_]*(?:\.[a-z0-9_]+)+)\.(?:jpe?g|png|webp)$", re.I)
_URL = re.compile(r"(?i)\b((?:https?://|www\.)[^\s<>\"']{3,200}|(?:youtu\.be|instagram\.com|facebook\.com|fb\.watch|linkedin\.com|github\.com|t\.me|x\.com|twitter\.com|tiktok\.com)/[^\s<>\"']{1,200})")


def package_from_filename(name: str) -> Optional[str]:
    m = _FILE_PKG.search(name)
    return m.group(1).lower() if m else None


def is_bank_package(pkg: Optional[str]) -> bool:
    return bool(pkg) and any(h in pkg for h in BANK_HINTS)


def find_link(text: str) -> Optional[str]:
    m = _URL.search(text)
    if not m:
        return None
    v = m.group(0).rstrip(".,)];:")
    return v if len(v) >= 6 else None


def detect_source(file_name: str, ocr: str) -> tuple[str, Optional[str]]:
    pkg = package_from_filename(file_name)
    src = PACKAGES.get(pkg) if pkg else None
    if pkg and not src:
        parts = [p for p in pkg.split(".") if p not in {"com", "org", "android", "app", "apps", "net", "io"}]
        src = parts[-1].capitalize() if parts else pkg
    low = ocr.lower()
    if not src:
        if "instagram" in low:
            src = "Instagram"
        elif ("subscribe" in low and ("views" in low or "subscribers" in low)) or "youtube" in low:
            src = "YouTube"
        elif "linkedin" in low:
            src = "LinkedIn"
        elif "tiktok" in low:
            src = "TikTok"
        elif "whatsapp" in low or "end-to-end encrypted" in low:
            src = "WhatsApp"
        elif "telegram" in low:
            src = "Telegram"
        elif "facebook" in low:
            src = "Facebook"
        elif re.search(r"https?://|www\.|\.com/|\.org/", low):
            src = "Browser"
        else:
            src = "Unknown source"
    return src, find_channel(src, ocr)


def find_channel(source: str, ocr: str) -> Optional[str]:
    lines = [l.strip() for l in ocr.splitlines() if l.strip()]
    ok = lambda s: 2 <= len(s) <= 40 and sum(c.isalnum() for c in s) >= 2 and s.lower() not in UI_NOISE
    for l in lines:
        m = re.match(r"^(@?[\w. ]{2,40}?)\s*[•·]\s*(Follow|Following|Subscribe)\b", l, re.I)
        if m and ok(m.group(1).strip()):
            return m.group(1).strip()
    for i, l in enumerate(lines):
        low = l.lower()
        if "subscribers" in low and i > 0:
            name = re.sub(r"[\d.,]+[kKmM]?\s*$", "", l.split("subscribers")[0]).strip()
            if ok(name):
                return name
            if ok(lines[i - 1]):
                return lines[i - 1]
        if low in ("follow", "following", "subscribe") and i > 0 and ok(lines[i - 1]):
            return lines[i - 1]
    for l in lines:
        if re.fullmatch(r"@[A-Za-z0-9_.]{2,30}", l):
            return l
    return None


# ----------------------------------------------------------------- models
@dataclass
class ShotItem:
    file_name: str
    path: str
    time_ms: int
    source: str
    channel: Optional[str]
    category: str
    topic: str
    keywords: list
    text_sig: list
    original_path: str = ""
    source_folder: str = ""
    link: Optional[str] = None
    summary: Optional[str] = None
    read_by: str = "Offline OCR"
    unclear: bool = False

    def to_dict(self):
        return asdict(self)

    @staticmethod
    def from_dict(d):
        return ShotItem(**d)


@dataclass
class ReportEntry:
    run_day: str
    source: str
    channel: Optional[str]
    category: str
    topic: str
    keywords: list
    items: list
    summary: Optional[str]

    @property
    def is_group(self):
        return len(self.items) > 1

    @property
    def link(self):
        return next((i.link for i in self.items if i.link), None)

    def to_dict(self):
        d = asdict(self)
        d["items"] = [i.to_dict() for i in self.items]
        return d

    @staticmethod
    def from_dict(d):
        d = dict(d)
        d["items"] = [ShotItem.from_dict(i) for i in d["items"]]
        return ReportEntry(**d)


@dataclass
class RunRecord:
    started_ms: int
    finished_ms: int
    mode: str
    trigger: str
    scanned_by_folder: dict = field(default_factory=dict)
    sorted_by_folder: dict = field(default_factory=dict)
    left_in_place: int = 0
    excluded_skipped: int = 0
    unclear_queued: int = 0
    ai_resolved: int = 0
    duplicates_found: int = 0
    duplicates_held: int = 0
    duplicate_bytes: int = 0
    duplicates_deleted: int = 0
    outputs: list = field(default_factory=list)
    errors: list = field(default_factory=list)
    notes: list = field(default_factory=list)


# ----------------------------------------------------------------- grouping
GAP_MS = 3 * 60 * 1000


def _similar(a: ShotItem, b: ShotItem, gap=GAP_MS) -> bool:
    if a.source != b.source or a.source_folder != b.source_folder or a.source == "Camera" or a.unclear != b.unclear:
        return False
    if abs(b.time_ms - a.time_ms) > gap:
        return False
    norm = lambda c: re.sub(r"[^0-9a-z]", "", c.lower()) if c else ""   # OCR may drop spaces: "Robotics BD" == "RoboticsBD"
    same = bool(norm(a.channel)) and norm(a.channel) == norm(b.channel)
    if norm(a.channel) and norm(b.channel) and not same:
        return False
    sim = jaccard(set(a.text_sig), set(b.text_sig))
    return same or sim >= 0.15 or (a.category == b.category and a.category != "Other" and sim >= 0.08)


def group(items: list[ShotItem], run_day: str) -> list[ReportEntry]:
    runs: list[list[ShotItem]] = []
    for it in sorted(items, key=lambda x: x.time_ms):
        if runs and _similar(runs[-1][-1], it):
            runs[-1].append(it)
        else:
            runs.append([it])
    out = []
    for run in runs:
        if len(run) == 1:
            s = run[0]
            out.append(ReportEntry(run_day, s.source, s.channel, s.category, s.topic, s.keywords, run, s.summary))
            continue
        cats: dict[str, int] = {}
        for s in run:
            cats[s.category] = cats.get(s.category, 0) + 1
        cat = max(cats.items(), key=lambda kv: kv[1])[0]
        chans = [s.channel for s in run if s.channel]
        chan = max(set(chans), key=chans.count) if chans else None
        kwc: dict[str, int] = {}
        for s in run:
            for k in s.keywords:
                kwc[k] = kwc.get(k, 0) + 1
        kws = [k for k, _ in sorted(kwc.items(), key=lambda kv: (-kv[1], kv[0]))[:8]]
        tp = next((s.topic for s in run if s.topic != "(no clear topic)"), ", ".join(kws[:3]))
        mins = (run[-1].time_ms - run[0].time_ms) / 60000.0
        extra = " ".join(list(dict.fromkeys(s.summary for s in run if s.summary))[:3])
        summ = f"{len(run)} sequential screenshots over {mins:.1f} min" + (f" covering: {', '.join(kws[:5])}" if kws else "") + "." + (f" {extra}" if extra else "")
        out.append(ReportEntry(run_day, run[0].source, chan, cat, tp, kws, run, summ))
    return out


# ----------------------------------------------------------------- policies
DEFAULT_EXCLUSIONS = ["*private*", "*bank*", "*bkash*", "*nagad*", "*rocket*", "*upay*", "*wallet*", "*dbbl*", "*finance*",
                      "Personal", "Family", "Pictures/Banking", "Android/data", "Android/obb"]


def parse_rules(text_or_list) -> list[str]:
    lines = text_or_list.splitlines() if isinstance(text_or_list, str) else list(text_or_list)
    return [l.strip().strip("/") for l in lines if l.strip() and not l.strip().startswith("#")]


def is_excluded(rel_dir: str, rules: list[str]) -> bool:
    rel = rel_dir.replace("\\", "/").strip("/")
    segs = [s for s in rel.split("/") if s]
    if any(s.startswith(".") for s in segs):
        return True
    low = rel.lower()
    for r in rules:
        r = r.lower().strip("/")
        if not r:
            continue
        if "/" in r:
            if low == r or low.startswith(r + "/"):
                return True
        elif r.startswith("*") and r.endswith("*") and len(r) > 2:
            if any(r.strip("*") in s.lower() for s in segs):
                return True
        elif any(s.lower() == r for s in segs):
            return True
    return False


SORT, UNCLEAR_D, LEAVE = "SORT", "UNCLEAR", "LEAVE_IN_PLACE"
MIN_SCORE = 2.0


def decide(is_camera: bool, has_people: bool, text: str, c: Optional[Classification]) -> str:
    """Pass-1 decision, fully offline (identical to the Android app)."""
    if has_people:
        return LEAVE
    if is_camera:
        if not has_meaningful_text(text, 12):
            return LEAVE
        return SORT if c and c.category != "Other" and c.score >= MIN_SCORE else LEAVE
    if c and c.category == "Finance":
        return SORT
    if not has_meaningful_text(text):
        return UNCLEAR_D
    if c is None or c.category == "Other" or c.score < MIN_SCORE:
        return UNCLEAR_D
    return SORT


def agent_name(user: Optional[str], device: Optional[str]) -> str:
    clean = lambda s: re.sub(r"\s+", " ", s).strip() if s and s.strip() and s.strip().lower() != "unknown" else None
    return f"{clean(user) or 'User'} - {clean(device) or 'Device'} Sorter Agent"


DAY_NAMES = ["Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"]


@dataclass
class Schedule:
    enabled: bool = False
    hour: int = 21
    minute: int = 0
    days: list = field(default_factory=list)   # "Mon".."Sun"; empty = every day

    def next_run(self, now: _dt.datetime) -> Optional[_dt.datetime]:
        if not self.enabled:
            return None
        for i in range(8):
            c = (now + _dt.timedelta(days=i)).replace(hour=self.hour, minute=self.minute, second=0, microsecond=0)
            if c <= now:
                continue
            if not self.days or DAY_NAMES[c.weekday()] in self.days:
                return c
        return None

    def on_calendar(self) -> str:
        d = ",".join(x for x in DAY_NAMES if x in self.days)
        return f"{d + ' ' if d and len(self.days) < 7 else ''}*-*-* {self.hour:02d}:{self.minute:02d}:00"

    def describe(self) -> str:
        if not self.enabled:
            return "Off (run manually)"
        t = f"{self.hour:02d}:{self.minute:02d}"
        if not self.days or len(self.days) == 7:
            return f"Every day at {t}"
        return ", ".join(x for x in DAY_NAMES if x in self.days) + f" at {t}"


_NAME_DATE = re.compile(r"(20\d{2})-?(\d{2})-?(\d{2})[-_ ]?(\d{2})[-:]?(\d{2})[-:]?(\d{2})")


def shot_time_ms(p: Path) -> int:
    m = _NAME_DATE.search(p.name)
    if m:
        try:
            return int(_dt.datetime(*map(int, m.groups())).timestamp() * 1000)
        except ValueError:
            pass
    return int(p.stat().st_mtime * 1000)


def human(n: int) -> str:
    if n >= 1 << 30:
        return f"{n / (1 << 30):.2f} GB"
    if n >= 1 << 20:
        return f"{n / (1 << 20):.1f} MB"
    if n >= 1 << 10:
        return f"{n / (1 << 10):.0f} KB"
    return f"{n} B"


def plan_duplicates(files: list[tuple]) -> list[dict]:
    """files: (path, size, mtime, sha256). Exact duplicates only; newest kept."""
    groups: dict[tuple, list] = {}
    for f in files:
        if f[1] > 0:
            groups.setdefault((f[1], f[3]), []).append(f)
    out = []
    for g in groups.values():
        if len(g) < 2:
            continue
        g = sorted(g, key=lambda f: (-f[2], len(f[0]), f[0]))
        out.append({"hash": g[0][3], "keep": g[0], "older": g[1:], "bytes": sum(x[1] for x in g[1:])})
    return sorted(out, key=lambda x: -x["bytes"])


def merge_pass2(entries: list[ReportEntry], updated: dict[str, ShotItem]) -> list[ReportEntry]:
    """Pass 2 updates EXISTING rows in place; never adds rows."""
    out = []
    for e in entries:
        if not any(i.original_path in updated for i in e.items):
            out.append(e)
            continue
        items = [updated.get(i.original_path, i) for i in e.items]
        resolved = [i for i in items if not i.unclear]
        if not resolved:
            e.items = items
            out.append(e)
            continue
        lead = resolved[0]
        cats = [i.category for i in resolved]
        cat = max(set(cats), key=cats.count)
        kws = list(dict.fromkeys(k for i in resolved for k in i.keywords))[:8]
        summ = (f"{len(items)} sequential screenshots. " + " ".join(list(dict.fromkeys(i.summary for i in resolved if i.summary))[:3])).strip() if len(items) > 1 else lead.summary
        out.append(ReportEntry(e.run_day, lead.source, lead.channel or e.channel, UNCLEAR if any(i.unclear for i in items) else cat,
                               lead.topic, kws or e.keywords, items, summ))
    return out

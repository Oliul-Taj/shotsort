#!/usr/bin/env python3
"""ShotSort (Linux agent, offline OCR pass) vs organize (tfeldmann/organize) with filename rules.

Both tools sort the same labelled set of rendered screenshots and document photos (dataset.py).
File names follow phone patterns and contain no topic words.

organize has no OCR, so its rules can only use the file name, extension and metadata. Two rule sets:
  organize, type rules   - screenshots (name starts with Screenshot) and camera photos (IMG_) into two folders.
  organize, keyword rules- a generous set of topic words matched against the file name.

Needs: Pillow, RapidOCR (pip install rapidocr-onnxruntime) or tesseract, organize-tool.
Usage: python3 compare_shotsort.py --shotsort /path/to/shotsort/linux
"""
import argparse, json, os, shutil, subprocess, sys, time
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
from dataset import ITEMS  # noqa: E402

from PIL import Image, ImageDraw, ImageFont  # noqa: E402

FONT = next((p for p in ["/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf",
                         "/usr/share/fonts/truetype/liberation/LiberationSans-Regular.ttf"] if os.path.exists(p)), None)

TYPE_RULES = """
rules:
  - name: screenshots
    locations: {src}
    subfolders: false
    filters:
      - name:
          startswith: Screenshot
    actions:
      - move: {src}/sorted/Screenshots/
  - name: camera photos
    locations: {src}
    subfolders: false
    filters:
      - name:
          startswith: IMG_
    actions:
      - move: {src}/sorted/Camera/
"""

KEYWORDS = {
    "Educational": ["lecture", "lesson", "notes", "chapter", "tutorial"],
    "Tech_Educational": ["linux", "machine", "learning", "chatgpt", "cybersecurity"],
    "University": ["notice", "routine", "university", "assignment", "admission"],
    "Programming": ["python", "javascript", "git", "code", "algorithm"],
    "Electronics_Robotics": ["arduino", "esp32", "pcb", "circuit", "robot"],
    "Jobs_Career": ["job", "hiring", "cv", "career", "internship"],
    "News": ["news", "election", "flood", "budget"],
    "Shopping": ["order", "sale", "price", "cart", "daraz"],
    "Finance": ["bkash", "nagad", "bank", "payment", "invoice"],
    "Social_Chat": ["whatsapp", "chat", "messenger"],
}
KEYWORD_RULES_HEAD = "rules:\n"
KEYWORD_RULE = """  - name: {cat}
    locations: {src}
    subfolders: false
    filters:
      - name:
          contains:
{words}
    actions:
      - move: {src}/sorted/{cat}/
"""


def render(path: Path, lines, camera):
    img = Image.new("RGB", (1080, 1400), "#f4f1e8" if camera else "white")
    d = ImageDraw.Draw(img)
    f = ImageFont.truetype(FONT, 44) if FONT else ImageFont.load_default()
    y = 90
    for l in lines:
        d.text((60, y), l, fill="black", font=f)
        y += 72
    img.save(path)


def build(src: Path):
    if src.exists():
        shutil.rmtree(src)
    src.mkdir(parents=True)
    for name, _, lines in ITEMS:
        render(src / name, lines, name.startswith("IMG_"))


def outcome(src: Path):
    """file name -> folder it ended up in ('' if left in place)."""
    res = {}
    for name, _, _ in ITEMS:
        hits = [p for p in src.rglob(name)]
        if not hits:
            res[name] = "missing"
        elif hits[0].parent == src:
            res[name] = ""
        else:
            res[name] = hits[0].parent.name
    return res


def score(res):
    correct = 0
    per = {}
    for name, want, _ in ITEMS:
        got = res[name]
        # left in place counts as Unclear only for items whose label is Unclear
        ok = (got == want) or (want == "Unclear" and got in ("", "Unclear"))
        correct += ok
        per.setdefault(want, [0, 0])
        per[want][0] += ok
        per[want][1] += 1
    return {"correct": correct, "total": len(ITEMS), "accuracy_pct": round(100 * correct / len(ITEMS), 1),
            "per_topic": {k: f"{v[0]}/{v[1]}" for k, v in per.items()}}


def run_shotsort(shotsort: Path, src: Path, work: Path):
    home = src.parent
    cfg_dir, state = work / "ss-config", work / "ss-state"
    cfg_dir.mkdir(parents=True, exist_ok=True)
    (cfg_dir / "config.json").write_text(json.dumps({
        "onboarded": True, "root": str(home), "move_files": True, "screenshot_folders": [src.name],
        "scan_camera": False, "camera_folders": [], "ai_mode": "off", "notify": False,
        "whatsapp_enabled": False, "use_clip": False}))
    env = dict(os.environ, SORTER_AGENT_CONFIG=str(cfg_dir), SORTER_AGENT_STATE=str(state), HOME=str(home))
    t0 = time.perf_counter()
    r = subprocess.run([sys.executable, "-m", "sorter_agent", "run"], cwd=shotsort, env=env,
                       capture_output=True, text=True, timeout=1800)
    return time.perf_counter() - t0, r.stdout + r.stderr


def run_organize(cfg_text: str, work: Path, tag: str):
    cfg = work / f"organize-{tag}.yaml"
    cfg.write_text(cfg_text)
    t0 = time.perf_counter()
    r = subprocess.run([shutil.which("organize") or str(Path(sys.executable).parent / "organize"), "run", str(cfg)], capture_output=True, text=True, timeout=600)
    if r.returncode != 0 or "validation error" in r.stdout + r.stderr:
        sys.exit("organize failed:\n" + r.stdout + r.stderr)
    return time.perf_counter() - t0, r.stdout + r.stderr


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--shotsort", required=True)
    ap.add_argument("--work", default=str(HERE / "work"))
    a = ap.parse_args()
    work = Path(a.work).resolve()
    work.mkdir(parents=True, exist_ok=True)
    results, outputs = {}, {}

    src = work / "ss-home" / "Inbox"
    build(src)
    t, out = run_shotsort(Path(a.shotsort).resolve(), src, work)
    outputs["shotsort"] = out
    results["ShotSort (offline OCR)"] = {**score(outcome(src)), "seconds": round(t, 2)}

    src = work / "org-type" / "Inbox"
    build(src)
    t, out = run_organize(TYPE_RULES.format(src=src), work, "type")
    outputs["organize-type"] = out
    results["organize (type rules)"] = {**score(outcome(src)), "seconds": round(t, 2)}

    src = work / "org-kw" / "Inbox"
    build(src)
    rules = KEYWORD_RULES_HEAD + "".join(
        KEYWORD_RULE.format(cat=c, src=src, words="\n".join(f"            - {w}" for w in ws)) for c, ws in KEYWORDS.items())
    t, out = run_organize(rules, work, "keywords")
    outputs["organize-keywords"] = out
    results["organize (filename keywords)"] = {**score(outcome(src)), "seconds": round(t, 2)}

    for k, v in outputs.items():
        (work / f"{k}.txt").write_text(v)
    (HERE / "compare_shotsort_results.json").write_text(json.dumps(results, indent=2))
    print(f"{len(ITEMS)} labelled images ({sum(1 for i in ITEMS if i[1] != 'Unclear')} with a topic, "
          f"{sum(1 for i in ITEMS if i[1] == 'Unclear')} unclear)")
    print(f"{'tool':32}{'correct':>9}{'accuracy':>10}{'time (s)':>10}")
    for k, v in results.items():
        print(f"{k:32}{str(v['correct']) + '/' + str(v['total']):>9}{str(v['accuracy_pct']) + '%':>10}{v['seconds']:>10}")
    for k, v in results.items():
        print(f"  {k}: " + ", ".join(f"{t} {c}" for t, c in v["per_topic"].items()))


if __name__ == "__main__":
    main()

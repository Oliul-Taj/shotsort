"""Offline text reading and people detection, using whatever is available (all optional, no sudo):
   OCR: RapidOCR (pip, in the venv) → Tesseract CLI → none.   People: CLIP (~/.local/share/sorter-agent/clipenv) → OpenCV faces → none."""
from __future__ import annotations
import sys

import json
import os
import shutil
import subprocess
from pathlib import Path

_rapid = None


def ocr_backend(pref="auto") -> str:
    global _rapid
    if pref in ("auto", "rapidocr"):
        try:
            if _rapid is None:
                from rapidocr_onnxruntime import RapidOCR  # type: ignore
                _rapid = RapidOCR()
            return "rapidocr"
        except Exception:  # noqa
            if pref == "rapidocr":
                return "none"
    if pref in ("auto", "tesseract") and shutil.which("tesseract"):
        return "tesseract"
    return "none"


def read_text(path: str, backend: str) -> str:
    if backend == "rapidocr":
        res, _ = _rapid(path)
        if not res:
            return ""
        # sort boxes top-to-bottom, then left-to-right, join into lines
        boxes = sorted(res, key=lambda r: (round(min(p[1] for p in r[0]) / 18), min(p[0] for p in r[0])))
        lines, cur, last_y = [], [], None
        for b in boxes:
            y = round(min(p[1] for p in b[0]) / 18)
            if last_y is not None and y != last_y:
                lines.append(" ".join(cur)); cur = []
            cur.append(b[1]); last_y = y
        if cur:
            lines.append(" ".join(cur))
        return "\n".join(lines)
    if backend == "tesseract":
        r = subprocess.run(["tesseract", path, "-", "--psm", "3"], capture_output=True, text=True, timeout=120)
        return r.stdout
    return ""


# macOS: Homebrew installs tesseract in /opt/homebrew/bin (Apple silicon) or /usr/local/bin (Intel).
if sys.platform == "darwin":
    os.environ["PATH"] = os.environ.get("PATH", "") + ":/opt/homebrew/bin:/usr/local/bin"

CLIP_PY = Path.home() / ".local/share/sorter-agent/clipenv/bin/python"
_CLIP_SCRIPT = r'''
import json, sys, os
os.environ.setdefault("HF_HOME", os.path.expanduser("~/.protected/huggingface"))
os.environ.setdefault("HF_HUB_OFFLINE", "1")
import torch
from PIL import Image
from transformers import CLIPModel, CLIPProcessor
name = "openai/clip-vit-base-patch32"
m = CLIPModel.from_pretrained(name); p = CLIPProcessor.from_pretrained(name)
labels = ["a photo of a person or people", "a selfie", "a group photo of people", "a screenshot of text", "a photo of a document or notes", "a photo of a place or object"]
out = {}
for path in json.load(sys.stdin):
    try:
        img = Image.open(path).convert("RGB")
        x = p(text=labels, images=img, return_tensors="pt", padding=True)
        with torch.no_grad():
            pr = m(**x).logits_per_image.softmax(dim=1)[0].tolist()
        out[path] = sum(pr[:3])
    except Exception:
        out[path] = None
print(json.dumps(out))
'''


def people_scores(paths: list[str], use_clip=True) -> dict:
    """Returns {path: probability that it is a photo of people} or {} when no detector is available."""
    if not paths:
        return {}
    if use_clip and CLIP_PY.exists():
        try:
            r = subprocess.run([str(CLIP_PY), "-c", _CLIP_SCRIPT], input=json.dumps(paths), capture_output=True, text=True, timeout=60 + 5 * len(paths))
            if r.returncode == 0:
                return {k: v for k, v in json.loads(r.stdout.strip().splitlines()[-1]).items() if v is not None}
        except Exception:  # noqa
            pass
    try:
        import cv2  # type: ignore
        casc = cv2.CascadeClassifier(cv2.data.haarcascades + "haarcascade_frontalface_default.xml")
        out = {}
        for p in paths:
            img = cv2.imread(p, cv2.IMREAD_GRAYSCALE)
            if img is None:
                continue
            h, w = img.shape[:2]
            faces = casc.detectMultiScale(img, 1.2, 6, minSize=(max(40, w // 12), max(40, h // 12)))
            area = max((fw * fh for (_, _, fw, fh) in faces), default=0) / float(w * h)
            out[p] = 0.9 if area > 0.02 else (0.5 if len(faces) else 0.0)
        return out
    except Exception:  # noqa
        return {}

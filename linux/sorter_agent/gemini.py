"""Pass 2 protocol for Gemini Flash-Lite (user's own key). Used only for the Unclear queue, only after pass 1."""
from __future__ import annotations

import base64
import os
import io
import json
import re
import urllib.error
import urllib.request
from typing import Optional

from .core import CATEGORIES, mask_numbers


DEFAULT_BASE = "https://generativelanguage.googleapis.com"


def endpoint(model):
    # SORTER_AGENT_GEMINI_BASE exists only for offline testing against a local mock server.
    base = (os.environ.get("SORTER_AGENT_GEMINI_BASE") or DEFAULT_BASE).rstrip("/")
    return f"{base}/v1beta/models/{model.strip()}:generateContent"


def prompt(hint: str) -> str:
    return ("You are helping sort a phone/computer screenshot for a personal report. Read the image carefully and extract text precisely.\n"
            "Reply with ONLY a JSON object with these keys:\n"
            '"source_app" (app the screenshot was taken in, e.g. Instagram, Facebook, YouTube, LinkedIn, Chrome, or null),\n'
            '"channel" (page / channel / account name if visible, else null),\n'
            '"link" (URL if visible on screen, else null),\n'
            f'"category" (exactly one of: {", ".join(CATEGORIES)}),\n'
            '"topic" (short title, max 12 words),\n"summary" (1-2 sentences describing the content),\n'
            '"keywords" (up to 6 lowercase keywords),\n"text" (the main readable text, precisely, max 600 characters).\n'
            "Do not include account numbers, card numbers, phone numbers or passwords anywhere.\n"
            f"Offline OCR guess (may be wrong or empty): {hint[:800]}")


def image_b64(path: str) -> tuple[str, str]:
    try:
        from PIL import Image  # type: ignore
        img = Image.open(path).convert("RGB")
        img.thumbnail((1280, 1280))
        buf = io.BytesIO()
        img.save(buf, "JPEG", quality=80)
        return base64.b64encode(buf.getvalue()).decode(), "image/jpeg"
    except Exception:  # noqa
        data = open(path, "rb").read()
        mime = "image/png" if path.lower().endswith(".png") else "image/webp" if path.lower().endswith(".webp") else "image/jpeg"
        return base64.b64encode(data).decode(), mime


def request_body(b64: str, mime: str, hint: str) -> str:
    return json.dumps({"contents": [{"role": "user", "parts": [{"text": prompt(hint)}, {"inline_data": {"mime_type": mime, "data": b64}}]}],
                       "generationConfig": {"temperature": 0.1, "responseMimeType": "application/json", "maxOutputTokens": 700}})


def parse(resp: str) -> Optional[dict]:
    try:
        t = json.loads(resp)["candidates"][0]["content"]["parts"][0]["text"].strip()
        t = re.sub(r"^```(json)?|```$", "", t.strip()).strip()
        o = json.loads(t[t.index("{"): t.rindex("}") + 1])
    except Exception:  # noqa
        return None
    s = lambda k: (str(o.get(k)).strip() if o.get(k) not in (None, "", "null") else None)
    cat0 = s("category") or "Other"
    cat = next((c for c in CATEGORIES if c.lower() == cat0.lower() or c.replace("_", " ").lower() == cat0.lower()), "Other")
    kws = [mask_numbers(str(k).lower().strip()) for k in (o.get("keywords") or []) if str(k).strip()][:6]
    return {"source_app": s("source_app"), "channel": mask_numbers(s("channel")) if s("channel") else None, "link": s("link"),
            "category": cat, "topic": mask_numbers(s("topic") or "(no clear topic)"),
            "summary": mask_numbers(s("summary")) if s("summary") else None, "keywords": kws}


def call(key: str, model: str, path: str, hint: str, timeout=60) -> tuple[int, str]:
    b64, mime = image_b64(path)
    req = urllib.request.Request(endpoint(model), data=request_body(b64, mime, hint).encode(), method="POST",
                                 headers={"Content-Type": "application/json", "x-goog-api-key": key})
    try:
        with urllib.request.urlopen(req, timeout=timeout) as r:
            return r.status, r.read().decode()
    except urllib.error.HTTPError as e:
        return e.code, e.read().decode(errors="replace")

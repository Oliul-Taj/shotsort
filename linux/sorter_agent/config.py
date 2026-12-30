"""User options (every one changeable later with `sorter-agent settings`) and on-disk state."""
from __future__ import annotations

import json
import os
import sys
import pwd
import socket
from dataclasses import asdict, dataclass, field
from pathlib import Path

from .core import DEFAULT_EXCLUSIONS, ReportEntry, RunRecord, Schedule, agent_name


def _xdg(var, default):
    return Path(os.environ.get(var) or (Path.home() / default))


def default_screenshot_folders():
    """macOS saves screenshots to the Desktop by default; Linux usually uses Pictures/Screenshots."""
    if sys.platform == "darwin":
        return ["Desktop", "Pictures/Screenshots"]
    return ["Pictures/Screenshots"]

CONFIG_DIR = Path(os.environ.get("SORTER_AGENT_CONFIG") or (_xdg("XDG_CONFIG_HOME", ".config") / "sorter-agent"))
STATE_DIR = Path(os.environ.get("SORTER_AGENT_STATE") or (_xdg("XDG_STATE_HOME", ".local/state") / "sorter-agent"))


@dataclass
class Config:
    onboarded: bool = False
    root: str = str(Path.home())
    user_name: str = ""
    device_name: str = ""
    move_files: bool = False                       # copy by default
    screenshot_folders: list = field(default_factory=lambda: default_screenshot_folders())
    scan_camera: bool = True
    camera_folders: list = field(default_factory=lambda: ["Pictures/Camera", "Pictures/DCIM/Camera"])
    exclusions: list = field(default_factory=lambda: list(DEFAULT_EXCLUSIONS))
    batch_limit: int = 1000
    ai_mode: str = "off"                           # off | ask | auto  (pass 2 only)
    gemini_key: str = ""
    gemini_model: str = "gemini-flash-lite-latest"
    ai_max_per_run: int = 60
    ocr_backend: str = "auto"                      # auto | rapidocr | tesseract | none
    use_clip: bool = True                          # people detection via ~/.local/share/sorter-agent/clipenv if present
    schedule: dict = field(default_factory=lambda: asdict(Schedule()))
    whatsapp_enabled: bool = False
    whatsapp_folders: list = field(default_factory=list)
    whatsapp_never_touch: list = field(default_factory=list)
    notify: bool = True

    @property
    def sched(self) -> Schedule:
        return Schedule(**self.schedule)

    def all_source_folders(self):
        return list(self.screenshot_folders) + (list(self.camera_folders) if self.scan_camera else [])

    @property
    def ai_allowed(self):
        return self.ai_mode != "off" and bool(self.gemini_key.strip())

    # names read from the machine at runtime
    def detected_user(self):
        try:
            gecos = pwd.getpwuid(os.getuid()).pw_gecos.split(",")[0].strip()
        except Exception:  # noqa
            gecos = ""
        return gecos or os.environ.get("USER") or ""

    def detected_device(self):
        try:
            pretty = Path("/etc/machine-info").read_text()
            for l in pretty.splitlines():
                if l.startswith("PRETTY_HOSTNAME="):
                    v = l.split("=", 1)[1].strip().strip('"')
                    if v:
                        return v
        except Exception:  # noqa
            pass
        return socket.gethostname()

    def agent(self):
        return agent_name(self.user_name or self.detected_user(), self.device_name or self.detected_device())


def load() -> Config:
    f = CONFIG_DIR / "config.json"
    if f.exists():
        try:
            d = json.loads(f.read_text())
            known = {k: v for k, v in d.items() if k in Config.__dataclass_fields__}
            return Config(**known)
        except Exception:  # noqa
            pass
    return Config()


def save(cfg: Config):
    CONFIG_DIR.mkdir(parents=True, exist_ok=True)
    f = CONFIG_DIR / "config.json"
    tmp = f.with_suffix(".tmp")
    tmp.write_text(json.dumps(asdict(cfg), indent=2))
    os.chmod(tmp, 0o600)          # the Gemini key lives here
    os.replace(tmp, f)


class Store:
    def __init__(self, d: Path = STATE_DIR):
        self.d = Path(d)
        self.d.mkdir(parents=True, exist_ok=True)

    def _r(self, name, default):
        try:
            return json.loads((self.d / name).read_text())
        except Exception:  # noqa
            return default

    def _w(self, name, data):
        tmp = self.d / (name + ".tmp")
        tmp.write_text(json.dumps(data))
        os.replace(tmp, self.d / name)

    def processed(self): return set(self._r("processed.json", []))
    def save_processed(self, s): self._w("processed.json", sorted(s)[-100000:])
    def entries(self): return [ReportEntry.from_dict(x) for x in self._r("entries.json", [])]
    def save_entries(self, l): self._w("entries.json", [e.to_dict() for e in l])
    def runs(self, day): return [RunRecord(**x) for x in self._r(f"runs-{day}.json", [])]
    def add_run(self, day, r: RunRecord): self._w(f"runs-{day}.json", [asdict(x) for x in self.runs(day)] + [asdict(r)])
    def dup_lines(self, day): return self._r(f"dups-{day}.json", [])
    def add_dup_lines(self, day, lines):
        if lines:
            self._w(f"dups-{day}.json", self.dup_lines(day) + list(lines))
    def held(self): return self._r("held.json", [])
    def save_held(self, l): self._w("held.json", l)

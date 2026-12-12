"""Optional schedule planner → systemd --user timer (no sudo)."""
from __future__ import annotations

import shutil
import subprocess
import sys
from pathlib import Path

UNIT_DIR = Path.home() / ".config/systemd/user"
SERVICE, TIMER = "sorter-agent.service", "sorter-agent.timer"


def _ctl(*args):
    if not shutil.which("systemctl"):
        return 1, "systemctl not found"
    r = subprocess.run(["systemctl", "--user", *args], capture_output=True, text=True)
    return r.returncode, (r.stdout + r.stderr).strip()


def apply(cfg, launcher: str | None = None) -> str:
    s = cfg.sched
    if not s.enabled:
        _ctl("disable", "--now", TIMER)
        for n in (TIMER,):
            (UNIT_DIR / n).unlink(missing_ok=True)
        _ctl("daemon-reload")
        return "Schedule off: the timer was removed (run manually with `sorter-agent run`)."
    launcher = launcher or str(Path.home() / ".local/bin/sorter-agent")
    UNIT_DIR.mkdir(parents=True, exist_ok=True)
    (UNIT_DIR / SERVICE).write_text(f"""[Unit]
Description=Sorter Agent run (offline sort + reports)

[Service]
Type=oneshot
ExecStart={launcher} run --trigger Schedule
Nice=10
IOSchedulingClass=idle
""")
    (UNIT_DIR / TIMER).write_text(f"""[Unit]
Description=Sorter Agent schedule ({s.describe()})

[Timer]
OnCalendar={s.on_calendar()}
Persistent=true

[Install]
WantedBy=timers.target
""")
    c1, o1 = _ctl("daemon-reload")
    c2, o2 = _ctl("enable", "--now", TIMER)
    if c2 != 0:
        return f"Timer files written to {UNIT_DIR}, but systemctl said: {o2 or o1}. Run `systemctl --user enable --now {TIMER}` when logged in."
    return f"Scheduled: {s.describe()} (systemd user timer {TIMER})."

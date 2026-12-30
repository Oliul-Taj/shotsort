"""Optional schedule planner → systemd --user timer (no sudo)."""
from __future__ import annotations
import os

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
    if sys.platform == "darwin":
        return _apply_launchd(s, launcher)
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


def _apply_launchd(s, launcher):
    """macOS: a per-user launchd agent that runs the sorter at the chosen time. Untested on real Mac hardware."""
    import plistlib
    agents = Path.home() / "Library/LaunchAgents"
    plist = agents / "com.shotsort.sorter-agent.plist"
    uid = os.getuid()
    try:
        subprocess.run(["launchctl", "bootout", "gui/%d" % uid, str(plist)], capture_output=True)
    except OSError:
        pass
    if not s.enabled:
        plist.unlink(missing_ok=True)
        return "Schedule off: the launchd agent was removed (run manually with sorter-agent run)."
    days = sorted(s.days) if getattr(s, "days", None) else []
    times = []
    if days:
        names = ["Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"]
        for d in days:  # launchd: Sunday=0 .. Saturday=6
            if d in names:
                times.append({"Hour": s.hour, "Minute": s.minute, "Weekday": (names.index(d) + 1) % 7})
    else:
        times.append({"Hour": s.hour, "Minute": s.minute})
    agents.mkdir(parents=True, exist_ok=True)
    log = Path.home() / "Library/Logs/sorter-agent.log"
    with open(plist, "wb") as fh:
        plistlib.dump({"Label": "com.shotsort.sorter-agent", "ProgramArguments": [launcher, "run", "--trigger", "Schedule"],
                       "StartCalendarInterval": times, "StandardOutPath": str(log), "StandardErrorPath": str(log)}, fh)
    try:
        r = subprocess.run(["launchctl", "bootstrap", "gui/%d" % uid, str(plist)], capture_output=True, text=True)
    except OSError as e:
        return "Schedule file written to %s, but launchctl could not run: %s" % (plist, e)
    if r.returncode != 0:
        return "Schedule file written to %s, but launchctl said: %s" % (plist, (r.stderr or r.stdout).strip())
    return "Scheduled: %s (launchd agent %s)." % (s.describe(), plist)

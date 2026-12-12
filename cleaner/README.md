# Safe Phone Cleaner

An adb-based storage cleaner for Android (made for Xiaomi / Redmi / POCO on MIUI or HyperOS, works on any Android). Runs on Linux, macOS and WSL.

```bash
./install.sh                 # -> ~/.local/bin/phone-cleanup
phone-cleanup --dry-run      # read-only report: free space, biggest space users, estimate
phone-cleanup --quick        # app caches + thumbnail caches
phone-cleanup --deep         # + junk logs / bug reports / empty folders (junk backed up first, y/N)
phone-cleanup --all          # same as the recommended menu option: clean hidden space
phone-cleanup --trackers     # OPTIONAL: turn off allowlisted SYSTEM ad/telemetry packages (reversible)
phone-cleanup --restore      # bring those back
phone-cleanup -w             # pair / connect over Wireless debugging
phone-cleanup --serial ID    # choose a device when several are connected
```

* It auto-detects the connected phone (USB or Wi-Fi). If `adb` is missing it downloads Google's platform-tools into `~/.local` (no sudo).
* **Zero user apps touched.** See [../docs/SAFETY.md](../docs/SAFETY.md). Cleaning never changes packages; `--trackers` is opt-in, allowlist-only, system-packages-only.
* `~/.config/phone_cleanup/keep.txt`: one package name per line that must never be turned off (set `PHONE_CLEANUP_CONFIG` to use another folder).
* Backups and restore files: `~/Phone_Backups/<model>_<date>/`.
* Phone setup: Developer options -> USB debugging ON (Xiaomi: also "USB debugging (Security settings)"), authorize the computer when asked.

Tests: `bash tests/test_guards.sh`.

#!/usr/bin/env bash
# Fake "adb" used by tests/test_guards.sh. Emulates a phone and logs every shell command.
# Env: FAKE_DIR (system.txt, user.txt, log.txt live here)
LOG="${FAKE_DIR:?}/log.txt"
args=("$@")
[ "${args[0]:-}" = "-s" ] && args=("${args[@]:2}")
case "${args[0]:-}" in
  devices) printf 'List of devices attached\nFAKE123\tdevice\n'; exit 0 ;;
  version) echo "Android Debug Bridge version fake"; exit 0 ;;
  connect|pair|mdns) exit 0 ;;
  pull) exit 0 ;;
  shell) ;;
  *) exit 0 ;;
esac
cmd="${args[1]:-}"
echo "$cmd" >> "$LOG"
case "$cmd" in
  "getprop ro.product.brand") echo Xiaomi ;;
  "getprop ro.product.model") echo "Test Phone" ;;
  "getprop ro.build.version.release") echo 12 ;;
  "pm list packages -s --user 0") sed 's/^/package:/' "$FAKE_DIR/system.txt" ;;
  "pm list packages -3 --user 0") sed 's/^/package:/' "$FAKE_DIR/user.txt" ;;
  "pm list packages --user 0"|"pm list packages -u --user 0") cat "$FAKE_DIR/system.txt" "$FAKE_DIR/user.txt" | sed 's/^/package:/' ;;
  "pm uninstall -k --user 0 "*) echo Success ;;
  "df -k /data") printf 'Filesystem 1K-blocks Used Available Use%% Mounted\n/dev/x 100000000 50000000 50000000 50%% /data\n' ;;
  "dumpsys diskstats") printf 'App Size: 1000\nApp Data Size: 2000\nApp Cache Size: 3000\n' ;;
  du\ -sk*) echo "0 x" ;;
esac
exit 0

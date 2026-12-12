#!/usr/bin/env bash
# Offline guard tests for phone_cleanup.sh. No phone needed: a fake adb emulates one and logs
# every command the cleaner sends. The tests prove that NO user-installed app can be
# uninstalled, disabled or cleared, whatever mode or answer is used.
#   bash cleaner/tests/test_guards.sh
set -u
HERE="$(cd "$(dirname "$0")" && pwd)"
SCRIPT="$HERE/../phone_cleanup.sh"
TMP="$(mktemp -d)"; trap 'rm -rf "$TMP"' EXIT
PASS=0; FAIL=0
t() { if eval "$2"; then PASS=$((PASS+1)); echo "  ok   $1"; else FAIL=$((FAIL+1)); echo "  FAIL $1"; fi; }

mkdir -p "$TMP/bin" "$TMP/home" "$TMP/fake"
cp "$HERE/fake_adb.sh" "$TMP/bin/adb"; chmod +x "$TMP/bin/adb"
export FAKE_DIR="$TMP/fake" HOME="$TMP/home" PATH="$TMP/bin:$PATH" NO_COLOR=1
LOG="$FAKE_DIR/log.txt"

# A phone with user-installed social / banking apps AND user-installed look-alikes of tracker names.
cat > "$FAKE_DIR/user.txt" <<'EOF'
com.facebook.katana
com.facebook.orca
com.instagram.android
com.linkedin.android
com.whatsapp
org.telegram.messenger
com.bKash.customerapp
com.example.mybank
com.xiaomi.mipicks
com.facebook.services
EOF
# System packages (the user-installed look-alikes above are NOT in this list).
cat > "$FAKE_DIR/system.txt" <<'EOF'
com.miui.msa.global
com.miui.analytics
com.facebook.system
com.facebook.appmanager
com.miui.daemon
com.android.settings
com.mi.healthglobal
EOF
run() { : > "$LOG"; "$SCRIPT" "$@" >"$TMP/out.txt" 2>&1; }
changed() { grep -E 'pm (uninstall|clear|disable|hide|suspend|enable|install)|cmd package' "$LOG"; }

echo "== cleaning modes never issue package-changing commands =="
for mode in --dry-run --quick --deep --all; do
  run $mode < <(yes y)
  t "$mode: no package-changing command" '! changed >/dev/null'
  t "$mode: no pm clear (app data wipe)" '! grep -q "pm clear" "$LOG"'
done
run --all < <(yes y); t "--all: tracker removal is not part of it" '! grep -q "pm uninstall" "$LOG"'

echo "== --trackers only touches allowlisted SYSTEM packages =="
printf 'com.miui.daemon\n' > "$HOME/.config/phone_cleanup/keep.txt"   # keep-list entry must survive
run --trackers < <(yes y)
removed="$(grep -o 'pm uninstall -k --user 0 [A-Za-z0-9._]*' "$LOG" | awk '{print $NF}' | sort)"
t "removes system tracker com.miui.msa.global"       'grep -qx com.miui.msa.global <<<"$removed"'
t "removes system tracker com.miui.analytics"        'grep -qx com.miui.analytics <<<"$removed"'
t "uses -k (keeps data) for every removal"           '! grep "pm uninstall" "$LOG" | grep -qv -- "-k --user 0"'
t "never removes user-installed com.facebook.katana" '! grep -qx com.facebook.katana <<<"$removed"'
t "never removes user-installed Messenger"           '! grep -qx com.facebook.orca <<<"$removed"'
t "never removes Instagram / LinkedIn / WhatsApp"    '! grep -qE "instagram|linkedin|whatsapp|telegram|bKash|mybank" <<<"$removed"'
t "never removes user-installed look-alike mipicks"  '! grep -qx com.xiaomi.mipicks <<<"$removed"'
t "never removes user-installed look-alike fb services" '! grep -qx com.facebook.services <<<"$removed"'
t "keep-list entry com.miui.daemon is respected"     '! grep -qx com.miui.daemon <<<"$removed"'
t "Mi Health (protected) never removed"              '! grep -qx com.mi.healthglobal <<<"$removed"'
t "answering n removes nothing"                      'run --trackers < <(yes n); ! grep -q "pm uninstall" "$LOG"'
t "unreadable system list => removes nothing"        ': > "$FAKE_DIR/system.txt"; run --trackers < <(yes y); ! grep -q "pm uninstall" "$LOG"'

echo "== guard functions (sourced, no phone) =="
cat > "$FAKE_DIR/system.txt" <<'EOF'
com.miui.analytics
EOF
export PHONE_CLEANUP_SOURCE_ONLY=1 PHONE_CLEANUP_CONFIG="$TMP/cfg"
# shellcheck disable=SC1090
source "$SCRIPT"
ADB=(adb -s FAKE123); SERIAL=FAKE123
for p in com.facebook.katana com.facebook.orca com.facebook.lite com.instagram.android com.linkedin.android com.whatsapp org.telegram.messenger com.bKash.customerapp com.twitter.android com.android.chrome com.example.mybank com.example.wallet; do
  t "is_protected $p" 'is_protected "$p"'
done
for cmd in "pm uninstall com.facebook.katana" "pm uninstall -k --user 0 com.linkedin.android" "pm disable-user com.instagram.android" "pm clear com.whatsapp" "pm hide com.x.y" "pm suspend com.x.y" "cmd package uninstall com.x.y" "rm -rf /data/data/com.whatsapp" "rm -rf /system/app" "rm -f /sdcard/../data/x"; do
  : > "$LOG"; sh "$cmd" >/dev/null 2>&1
  t "sh() refuses: $cmd" '[ ! -s "$LOG" ]'
done
SYS_PKGS=$'com.miui.analytics'; USER_PKGS=$'com.facebook.katana\ncom.miui.msa.global'
RF="$TMP/restore.txt"; : > "$RF"
: > "$LOG"; tracker_off com.facebook.katana "$RF" >/dev/null 2>&1;  t "tracker_off refuses katana (protected, not allowlisted, user app)" '! grep -q "pm uninstall" "$LOG"'
: > "$LOG"; tracker_off com.miui.msa.global "$RF" >/dev/null 2>&1;  t "tracker_off refuses allowlisted pkg that is user-installed" '! grep -q "pm uninstall" "$LOG"'
: > "$LOG"; tracker_off 'com.miui.analytics;rm -rf /sdcard' "$RF" >/dev/null 2>&1; t "tracker_off refuses injection-style names" '! grep -q "pm uninstall" "$LOG"'
: > "$LOG"; tracker_off com.random.userapp "$RF" >/dev/null 2>&1;   t "tracker_off refuses packages not on the allowlist" '! grep -q "pm uninstall" "$LOG"'
: > "$LOG"; tracker_off com.miui.analytics "$RF" >/dev/null 2>&1;   t "tracker_off accepts allowlisted system pkg (-k)" 'grep -q "pm uninstall -k --user 0 com.miui.analytics" "$LOG"'

echo; echo "passed: $PASS  failed: $FAIL"
[ "$FAIL" -eq 0 ]

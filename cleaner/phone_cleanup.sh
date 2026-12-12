#!/usr/bin/env bash
# =============================================================================
#  phone_cleanup — safe storage cleaner for Android phones over adb
#                  (made for Xiaomi / Redmi / POCO on MIUI or HyperOS, works on any Android)
#
#  phone_cleanup                 connect (USB or Wi-Fi), dry-run report, then menu
#  phone_cleanup --wireless (-w) pair / connect over Wireless debugging (Android 11+)
#  phone_cleanup --dry-run  (-n) report only, change nothing
#  phone_cleanup --all           clean hidden space: app caches + thumbnails + junk logs
#  phone_cleanup --quick         app caches + thumbnail caches only
#  phone_cleanup --deep          quick + junk logs / bugreports / empty folders
#                                   (junk is backed up to ~/Phone_Backups first, asks y/N)
#  phone_cleanup --trackers      OPTIONAL: turn off the exact allowlisted SYSTEM ad / telemetry
#                                   packages (pm uninstall -k --user 0, data kept, one y/N)
#  phone_cleanup --restore [F]   bring back trackers turned off earlier (restore file F)
#  phone_cleanup --serial ID     use this device when several are connected
#  phone_cleanup --help    (-h)
#
#  ZERO USER APPS TOUCHED
#  * This tool can never uninstall, disable, hide, suspend or clear (pm clear) a
#    user-installed app. Facebook, Messenger, Instagram, WhatsApp, Telegram, LinkedIn,
#    banking / wallet apps and every other app you installed are never touched.
#  * Cleaning (--quick / --deep / --all) only removes caches, thumbnails and junk logs.
#    It never runs any package command except the harmless read-only "pm list".
#  * Tracker turn-off (--trackers) is OFF by default and never part of --all. It only
#    accepts exact package names from a fixed allowlist AND only packages Android reports
#    as SYSTEM (pm list packages -s) and NOT user-installed (pm list packages -3), and
#    never anything on the protected list or in your keep-list.
#  * App DATA is never cleared (no "pm clear"), so apps stay logged in.
#
#  Keep-list (never turned off): ~/.config/phone_cleanup/keep.txt
#  Backups + restore files:      ~/Phone_Backups/<model>_<date>/
# =============================================================================
set -uo pipefail
SELF="$(readlink -f "${BASH_SOURCE[0]}")"
CFG="${PHONE_CLEANUP_CONFIG:-$HOME/.config/phone_cleanup}"; mkdir -p "$CFG"
KEEP_FILE="$CFG/keep.txt"; LAST_IP_FILE="$CFG/last_ip"
[ -f "$KEEP_FILE" ] || printf '%s\n' "# one package name per line — phone_cleanup never turns these off (add your own)" > "$KEEP_FILE"

C='\033[0;36m'; G='\033[0;32m'; Y='\033[1;33m'; R='\033[0;31m'; B='\033[1m'; X='\033[0m'
[ -t 1 ] || { C=; G=; Y=; R=; B=; X=; }
section() { printf "\n${C}${B}━━ %s ━━${X}\n" "$1"; }
warn()    { printf "${Y}  ⚠ %s${X}\n" "$*"; }
ok()      { printf "${G}  ✓ %s${X}\n" "$*"; }
info()    { printf "    %s\n" "$*"; }
die()     { printf "${R}  ✗ %s${X}\n" "$*"; exit 1; }
human()   { numfmt --to=iec --suffix=B "${1:-0}" 2>/dev/null || echo "${1}B"; }
ask()     { local a; read -r -p "  → $1 [y/N] " a; [[ "${a,,}" == y || "${a,,}" == yes ]]; }
q()       { local s=${1//\'/\'\\\'\'}; printf "'%s'" "$s"; }      # single-quote for the phone's shell

ACTION=menu; WIRELESS=0; SERIAL=""; RESTORE_FILE=""
while [ $# -gt 0 ]; do
  case "$1" in
    -w|--wireless) WIRELESS=1 ;;
    -n|--dry-run)  ACTION=dry ;;
    --all)         ACTION=all ;;
    --quick)       ACTION=quick ;;
    --deep)        ACTION=deep ;;
    --trackers|--debloat) ACTION=trackers ;;
    --restore)     ACTION=restore; [ -n "${2:-}" ] && [ "${2:0:1}" != - ] && { RESTORE_FILE="$2"; shift; } ;;
    --serial)      SERIAL="${2:-}"; shift ;;
    -h|--help)     sed -n '2,36p' "$SELF" | sed 's/^# \{0,1\}//'; exit 0 ;;
    *) die "Unknown option: $1 (try --help)" ;;
  esac; shift
done

# ---- never-touch rules --------------------------------------------------------
# Exact packages that can never be removed, disabled, or cleared — even if someone
# adds them to the tracker list or answers y. Do NOT use a broad "facebook" pattern:
# that would also block the preinstalled Facebook *services* (services/system/appmanager),
# which are safe bloat and are listed by their exact names below.
PROTECTED_PKGS=(
  com.facebook.katana
  com.facebook.orca
  com.facebook.lite
  com.instagram.android
  com.linkedin.android
  com.whatsapp
  com.whatsapp.w4b
  org.telegram.messenger
  com.mi.healthglobal
  free.vpn.unblock.proxy.turbovpn
  com.bKash.customerapp
  com.google.android.apps.nbu.paisa.user
  com.xiaomi.payment
  org.mipay.android.manager
  com.twitter.android
  com.snapchat.android
  com.zhiliaoapp.musically
  com.discord
  com.viber.voip
  com.skype.raider
  com.reddit.frontpage
  com.google.android.youtube
  com.google.android.gm
  com.google.android.apps.photos
  com.android.chrome
)
# Extra name-pattern safety net for banks / core system / messengers (deny-list only).
PROTECT_RE='bank|desco|nesco|dpdc|wasa|bkash|nagad|rocket|upay|pay|wallet|finance|money|paisa|dbbl|brac|islami|ific|ebl|ucb|cellfin|tap\.|securitycenter|systemui|miui\.home|launcher|com\.android\.phone|com\.android\.mms|telephony|contacts|dialer|incallui|google\.android\.gms|google\.android\.gsf|xiaomi\.account|packageinstaller|permissioncontroller|com\.android\.settings|providers\.|cloudservice|com\.android\.vending|inputmethod|whatsapp|telegram|facebook\.katana|facebook\.orca|facebook\.lite|instagram\.android|linkedin\.android|twitter|snapchat|tiktok|musically|discord|reddit|viber|skype|youtube|google\.android\.gm|google\.android\.apps\.photos|android\.chrome'
in_keep() { grep -v '^[[:space:]]*#' "$KEEP_FILE" 2>/dev/null | awk '{print $1}' | grep -qx "$1"; }
is_protected() {
  local p="${1,,}" x
  in_keep "$1" && return 0
  for x in "${PROTECTED_PKGS[@]}"; do [ "${x,,}" = "$p" ] && return 0; done
  [[ "$p" =~ $PROTECT_RE ]]
}

# ---- tracker / ad / data-collection list (exact names, Nov 15 approved, minus Mi Health)
# These are the only packages --trackers can ever turn off. No user-installed apps.
# "package|what it is"
TRACKERS=(
  "com.miui.msa.global|MIUI System Ads (MSA): ads in Cleaner, Security, Themes, Downloads"
  "com.miui.analytics|MIUI Analytics: usage data collection"
  "com.facebook.services|Facebook preinstalled background service (not the Facebook app)"
  "com.facebook.system|Facebook App Installer (not the Facebook app)"
  "com.facebook.appmanager|Facebook App Manager (not the Facebook app)"
  "com.xiaomi.mipicks|GetApps (Xiaomi app store, shows ads)"
  "com.miui.yellowpage|Yellow Pages / caller business info"
  "com.miui.hybrid|Quick apps (instant web apps)"
  "com.miui.hybrid.accessory|Quick apps helper"
  "com.mi.globalminusscreen|App vault (left-swipe screen on the home screen)"
  "com.xiaomi.glgm|Xiaomi Games"
  "com.duokan.phone.remotecontroller|Mi Remote (IR remote)"
  "com.miui.fm|FM Radio app"
  "com.caf.fmradio|FM Radio service"
  "com.xiaomi.barrage|Floating notifications (barrage)"
  "com.google.android.apps.subscriptions.red|Google One promo app"
  "com.miui.daemon|MIUI daemon: background usage/telemetry reporting"
  "com.miui.bugreport|MIUI bug report / feedback uploader"
  "com.xiaomi.joyose|Joyose: Xiaomi cloud tuning / game data collection"
  "com.miui.miservice|Services & feedback"
)

# ---- adb: find or install in user space ---------------------------------------
ensure_adb() {
  export PATH="$HOME/.local/bin:$PATH"
  command -v adb >/dev/null 2>&1 && return 0
  section "adb not found — installing Google platform-tools (no sudo)"
  mkdir -p "$HOME/.local/opt" "$HOME/.local/bin"
  local z; z=$(mktemp --suffix=.zip)
  curl -fsSL -o "$z" https://dl.google.com/android/repository/platform-tools-latest-linux.zip || die "download failed (internet?)"
  unzip -qo "$z" -d "$HOME/.local/opt" && rm -f "$z"
  ln -sf "$HOME/.local/opt/platform-tools/adb" "$HOME/.local/bin/adb"
  command -v adb >/dev/null 2>&1 || die "adb install failed"
  ok "adb installed: $(adb version | head -1)"
}

# ---- connection --------------------------------------------------------------
devices() { adb devices 2>/dev/null | awk 'NR>1 && NF>=2 {print $1"\t"$2}'; }
wireless_setup() {
  section "Wireless debugging (Android 11+)"
  info "On the phone: Settings → Additional settings → Developer options → Wireless debugging → ON"
  info "Phone and laptop must be on the same Wi-Fi."
  local last; last=$(cat "$LAST_IP_FILE" 2>/dev/null || true)
  if ask "Pair this laptop first? (only needed once per phone)"; then
    info "On the phone tap 'Pair device with pairing code'. It shows IP:port and a 6-digit code."
    local pip code; read -r -p "    pairing IP:port (e.g. 192.168.0.105:37099): " pip
    read -r -p "    6-digit code: " code
    adb pair "$pip" "$code" || warn "pairing failed — check the code/port (they change every time)"
  fi
  info "Now use the IP address & Port shown at the top of the Wireless debugging screen"
  info "(this port is different from the pairing port)."
  local mdns; mdns=$(adb mdns services 2>/dev/null | awk '/_adb-tls-connect/{print $NF}' | head -1)
  [ -n "$mdns" ] && info "found on the network: $mdns"
  local def="${mdns:-$last}" cip
  read -r -p "    connect IP:port${def:+ [$def]}: " cip; cip="${cip:-$def}"
  [ -z "$cip" ] && die "no address given"
  adb connect "$cip" | sed 's/^/    /'
  sleep 1
  devices | grep -q "^$cip"$'\t'"device" && { echo "$cip" > "$LAST_IP_FILE"; ok "connected over Wi-Fi: $cip"; SERIAL="$cip"; }
}
pick_device() {
  local tries=0 list n
  while :; do
    mapfile -t list < <(devices)
    n=${#list[@]}
    if [ -n "$SERIAL" ]; then
      printf '%s\n' "${list[@]}" | grep -q "^$SERIAL"$'\t'"device" && break
      [ $tries -eq 0 ] && [[ "$SERIAL" == *:* ]] && adb connect "$SERIAL" >/dev/null 2>&1
    elif [ "$n" -eq 1 ] && [[ "${list[0]}" == *$'\t'device ]]; then SERIAL="${list[0]%%$'\t'*}"; break
    elif [ "$n" -gt 1 ]; then
      section "Several devices connected — pick one"
      local i=1 l; for l in "${list[@]}"; do
        local s=${l%%$'\t'*} st=${l#*$'\t'} m=""
        [ "$st" = device ] && m=$(adb -s "$s" shell getprop ro.product.model 2>/dev/null | tr -d '\r')
        printf "   %d) %-28s %-12s %s\n" $i "$s" "$st" "$m"; i=$((i+1)); done
      local p; read -r -p "  → number: " p
      [[ "$p" =~ ^[0-9]+$ ]] && [ "$p" -ge 1 ] && [ "$p" -le "$n" ] && SERIAL="${list[$((p-1))]%%$'\t'*}"
      continue
    fi
    if printf '%s\n' "${list[@]}" | grep -q $'\tunauthorized'; then
      warn "Phone is 'unauthorized': unlock it and tap Allow on 'Allow USB debugging?' (tick Always allow)"
    elif [ "$n" -eq 0 ] && [ $tries -eq 0 ]; then
      warn "No phone found."
      info "USB: plug in, unlock, Developer options → USB debugging ON (Xiaomi: also"
      info "     'USB debugging (Security settings)'), pick 'File transfer' in the USB notification."
      local last; last=$(cat "$LAST_IP_FILE" 2>/dev/null || true)
      if [ -n "$last" ] && ask "Try the last Wi-Fi phone ($last)?"; then adb connect "$last" >/dev/null 2>&1; SERIAL="$last"; continue; fi
      ask "Connect over Wi-Fi (Wireless debugging) instead?" && { wireless_setup; continue; }
    fi
    tries=$((tries+1)); [ $tries -gt 24 ] && die "No authorized phone after 2 minutes. Fix the above and run again."
    sleep 5
  done
  ADB=(adb -s "$SERIAL")
}
# run on the phone. HARD GUARD: this wrapper (used for everything except the one
# audited tracker call below) refuses every package-changing command, so cleaning
# code paths can never uninstall / disable / hide / suspend / clear any app.
# Only read-only "pm list ..." and "pm trim-caches" are allowed through it.
sh() {
  case "$*" in
    *"pm clear"*|*"pm uninstall"*|*"pm disable"*|*"pm hide"*|*"pm suspend"*|*"pm enable"*|*"pm install"*|*"cmd package"*|*"pm set-"*|*"am force-stop"*|*"pm revoke"*|*"pm reset"*|*"settings put"*|*"/data/data"*|*"/data/app"*|*".."*)
      warn "refusing: '$*' (package / system changes are blocked in this wrapper)" >&2; return 99 ;;
  esac
  case "$*" in   # deletions are only ever allowed inside the shared storage (/sdcard)
    *"rm "*) case "$*" in *"/sdcard/"*) ;; *) warn "refusing rm outside /sdcard: $*" >&2; return 99 ;; esac ;;
  esac
  "${ADB[@]}" shell "$@" 2>/dev/null | tr -d '\r'
}

# ---- measurements ------------------------------------------------------------
du_b() { local p t=0 k; for p in "$@"; do k=$(sh "du -sk $(q "$p") 2>/dev/null" | awk '{print $1}' | tail -1); t=$((t + ${k:-0}*1024)); done; echo $t; }
df_data() { sh "df -k /data" | awk 'NR==2{print $2*1024, $3*1024, $4*1024}'; }
thumb_dirs() { sh "find /sdcard/ -maxdepth 3 -type d -name .thumbnails ! -path '*/Android/*' 2>/dev/null"; }
GALLERY_CACHE=/sdcard/Android/data/com.miui.gallery/files/gallery_disk_cache
JUNK_PATHS=(/sdcard/MIUI/debug_log /sdcard/MIUI/BugReportCache /sdcard/bugreports /sdcard/ramdump
            /sdcard/Download/downloaded_rom /sdcard/downloaded_rom /sdcard/.dlprovider /sdcard/.fe_tmp
            /sdcard/MIUI/.cache /sdcard/tencent/msflogs /sdcard/Android/data/com.miui.cleaner/cache)
STD_DIRS='^/sdcard/(Android|DCIM|Pictures|Movies|Music|Download|Documents|Alarms|Audiobooks|Notifications|Podcasts|Recordings|Ringtones)$'
empty_dirs() { sh "find /sdcard/ -mindepth 1 -maxdepth 2 -type d -empty 2>/dev/null" | sed 's#^/sdcard//#/sdcard/#' \
               | grep -Ev "$STD_DIRS" | grep -Ev '/Android/|WhatsApp|Telegram|/DCIM/|/\.Trash|trash' ; }
junk_existing() { local p; for p in "${JUNK_PATHS[@]}"; do sh "[ -e $(q "$p") ] && echo y" | grep -q y && echo "$p"; done; }

# snapshot FILE : disk totals + segments + top items (bytes)
snapshot() {
  local out="$1" size used avail
  read -r size used avail < <(df_data)
  { printf 'disk\t%s\t%s\t%s\n' "$size" "$used" "$avail"
    sh "dumpsys diskstats" | python3 -c '
import sys,re
t=sys.stdin.read()
for k,lab in (("App Size","Apps"),("App Data Size","App data"),("App Cache Size","Cache")):
    m=re.search(k+r": (\d+)",t); print("seg\t%s\t%s"%(lab, m.group(1) if m else 0))'
    local mt; mt=$(thumb_dirs)
    printf 'item\tCamera (DCIM/Camera)\t%s\n'     "$(du_b /sdcard/DCIM/Camera)"
    printf 'item\tScreenshots\t%s\n'              "$(du_b /sdcard/DCIM/Screenshots /sdcard/Pictures/Screenshots)"
    printf 'item\tWhatsApp media\t%s\n'           "$(du_b /sdcard/Android/media/com.whatsapp/WhatsApp/Media /sdcard/WhatsApp/Media)"
    printf 'item\tTelegram\t%s\n'                 "$(du_b /sdcard/Android/media/org.telegram.messenger /sdcard/Telegram)"
    printf 'item\tDownload\t%s\n'                 "$(du_b /sdcard/Download)"
    printf 'item\tYouTube offline videos\t%s\n'   "$(du_b /sdcard/Android/data/com.google.android.youtube/files/offline)"
    printf 'item\tGallery thumbnail cache\t%s\n'  "$(du_b "$GALLERY_CACHE")"
    local -a td=(); [ -n "$mt" ] && mapfile -t td <<< "$mt"
    printf 'item\t.thumbnails caches\t%s\n'       "$( [ ${#td[@]} -gt 0 ] && du_b "${td[@]}" || echo 0)"
    local -a jk=(); mapfile -t jk < <(junk_existing)
    printf 'item\tJunk logs / bugreports\t%s\n'   "$( [ ${#jk[@]} -gt 0 ] && du_b "${jk[@]}" || echo 0)"
    printf 'item\tMusic + Movies\t%s\n'           "$(du_b /sdcard/Music /sdcard/Movies)"
  } > "$out"
}

# ---- terminal ring + bars (python3 stdlib) -------------------------------------
chart() {   # chart BEFORE AFTER|"" FREED_ESTIMATE
  local color=1; { [ -t 1 ] && [ -z "${NO_COLOR:-}" ]; } || color=0
  COLS=$(tput cols 2>/dev/null || echo 80) python3 - "$1" "${2:-}" "${3:-0}" "$color" <<'PY'
import sys, os, math
bf, af, est, color = sys.argv[1], sys.argv[2], int(sys.argv[3] or 0), sys.argv[4] == "1"
cols = int(os.environ.get("COLS", "80") or 80)
def load(f):
    d = {"disk": (1, 0, 1), "seg": {}, "item": {}}
    for l in open(f):
        p = l.rstrip("\n").split("\t")
        if p[0] == "disk": d["disk"] = tuple(int(float(x)) for x in p[1:4])
        elif len(p) == 3 and p[2].lstrip("-").isdigit(): d[p[0]][p[1]] = int(p[2])
    return d
Bd = load(bf)
if af: Ad = load(af)
else:
    Ad = {"seg": dict(Bd["seg"]), "item": dict(Bd["item"])}
    s, u, a = Bd["disk"]; Ad["disk"] = (s, max(0, u - est), a + est)
    Ad["seg"]["Cache"] = max(0, Ad["seg"].get("Cache", 0) - est)
GB = 1024**3
def fmt(b): return f"{b/GB:.1f}G" if b >= GB/10 else f"{b/1024**2:.0f}M"
PAL = {"Apps": 39, "App data": 141, "Cache": 208, "Photos & videos": 76, "Other / system": 245, "free": 238}
def segs(D):
    size, used, avail = D["disk"]
    media = D["item"].get("Camera (DCIM/Camera)", 0) + D["item"].get("Screenshots", 0)
    out = [("Apps", D["seg"].get("Apps", 0)), ("App data", D["seg"].get("App data", 0)),
           ("Cache", D["seg"].get("Cache", 0)), ("Photos & videos", media)]
    tot = sum(v for _, v in out)
    if tot > used: out = [(k, v * used / tot) for k, v in out]; tot = used
    out.append(("Other / system", max(0, used - tot)))
    return [(k, v) for k, v in out if v > 0] + [("free", avail)]
def fg(c): return f"\033[38;5;{c}m" if color else ""
def bg(c): return f"\033[48;5;{c}m" if color else ""
RST = "\033[0m" if color else ""
def ring(D, R):
    sg = segs(D); tot = sum(v for _, v in sg) or 1; bounds = []; acc = 0
    for k, v in sg: acc += v; bounds.append((acc / tot, k))
    def px(x, y):
        r = math.hypot(x, y)
        if r > R or r < R * 0.55: return None
        f = ((math.atan2(x, -y) / (2 * math.pi)) + 1) % 1
        for b, k in bounds:
            if f <= b: return k
        return bounds[-1][1]
    rows = []
    for row in range(-R, R, 2):
        line = ""
        for c in range(-R, R):
            x = c + .5; t, b = px(x, row + .5), px(x, row + 1.5)
            if color:
                if t is None and b is None: line += " "
                elif t is None: line += fg(PAL[b]) + "▄" + RST
                elif b is None: line += fg(PAL[t]) + "▀" + RST
                else: line += fg(PAL[t]) + bg(PAL[b]) + "▀" + RST
            else:
                k = t or b; line += " " if k is None else ("░" if k == "free" else "█")
        rows.append(line)
    return rows, 2 * R
sb, ub, ab = Bd["disk"]; sa, ua, aa = Ad["disk"]
tag = "" if af else " (estimate)"
print(f"\n  Phone storage  before → after{tag}")
if cols >= 60:
    R = 10 if cols >= 70 else 8
    rb, W = ring(Bd, R); ra, _ = ring(Ad, R); gap = " " * 8
    for l1, l2 in zip(rb, ra): print("   " + l1 + gap + l2)
    c = lambda t: t.center(W)
    print("   " + c("BEFORE") + gap + c("AFTER"))
    print("   " + c(f"{fmt(ub)} used {100*ub/sb:.0f}%") + gap + c(f"{fmt(ua)} used {100*ua/sa:.0f}%"))
    print("   " + c(f"{fmt(ab)} free") + gap + c(f"{fmt(aa)} free"))
    print("   " + "  ".join(f"{fg(PAL[k])}■{RST} {k}" for k, _ in segs(Bd)))
else:
    print(f"   before: {fmt(ub)} used / {fmt(ab)} free    after: {fmt(ua)} used / {fmt(aa)} free")
BW = max(10, min(30, cols - 50))
items = sorted(Bd["item"].items(), key=lambda x: -x[1])
items = [(k, v) for k, v in items if v > 0][:11]
mx = max([v for _, v in items] or [1])
print(f"\n  Biggest space users{tag}:")
for k, v in items:
    a = Ad["item"].get(k, v); n = max(1, round(BW * v / mx)); na = round(BW * a / mx)
    bar = (fg(33) + "█" * na + RST + fg(33) + "░" * (n - na) + RST) if color else "#" * na + "-" * (n - na)
    d = f"  -{fmt(v - a)}" if v - a >= 1024**2 else ""
    print(f"   {k[:24]:<24} {bar}{' ' * (BW - n)} {fmt(a):>6}{d}")
print("   (app sizes/cache come from Android's daily storage stats; free space is live)")
PY
}

# ---- dry-run report -------------------------------------------------------------
report() {
  section "Phone"
  local brand model android miui hyper inc
  brand=$(sh getprop ro.product.brand); model=$(sh getprop ro.product.model)
  android=$(sh getprop ro.build.version.release); inc=$(sh getprop ro.build.version.incremental)
  miui=$(sh getprop ro.miui.ui.version.name); hyper=$(sh getprop ro.mi.os.version.name)
  info "$brand $model  •  Android $android  •  ${hyper:+HyperOS $hyper }${miui:+MIUI $miui }($inc)  •  $SERIAL"
  MODEL_TAG=$(echo "${model:-phone}" | tr ' /' '__')
  section "Measuring (takes ~20 s)…"
  SNAP_B=$(mktemp); snapshot "$SNAP_B"
  local size used avail; read -r _ size used avail < <(grep '^disk' "$SNAP_B")
  info "Storage /data: $(human "$used") used of $(human "$size")  •  free $(human "$avail")"
  section "What 'System' / 'Other' usually is on Xiaomi"
  info "The OS partitions + reserved space (fixed, ~12-20 GB) plus hidden caches, thumbnails,"
  info "logs and temp files that the Settings app lumps into 'System'. Caches are what this tool clears."
  section "Space users"
  awk -F'\t' '$1=="seg"{print $2"\t"$3}' "$SNAP_B" | while IFS=$'\t' read -r lab b; do
    printf "    %-26s %10s\n" "$lab" "$(human "$b")"; done
  awk -F'\t' '$1=="item"{print $2"\t"$3}' "$SNAP_B" | sort -t$'\t' -k2 -nr | while IFS=$'\t' read -r lab b; do
    printf "    %-26s %10s\n" "$lab" "$(human "$b")"; done
  local e; e=$(empty_dirs | wc -l); info "Empty folders (outside media/chat apps): $e"
  local apk; apk=$(sh "ls /sdcard/Download/*.apk /sdcard/Download/*.xapk 2>/dev/null" | wc -l); info "Leftover APK installers in Download: $apk (reported only, never deleted)"
  QUICK_EST=$(( $(awk -F'\t' '$2=="Cache"{print $3}' "$SNAP_B") + $(awk -F'\t' '$2==".thumbnails caches"{print $3}' "$SNAP_B") ))
  printf "\n  ${B}Quick clean would free about %s${X} (caches; more if Android's stats are stale)\n" "$(human "$QUICK_EST")"
  chart "$SNAP_B" "" "$QUICK_EST"
}

BK_DIR() { local d; d="$HOME/Phone_Backups/${MODEL_TAG:-phone}_$(date +%F)"; mkdir -p "$d"; echo "$d"; }

# ---- 1) quick clean ---------------------------------------------------------------
quick_clean() {
  section "1) Quick clean — app caches + thumbnail caches (no app data, logins kept)"
  info "clearing all app caches (pm trim-caches)… can take 1-3 minutes"
  sh "pm trim-caches 999G" >/dev/null; ok "app caches cleared"
  local d; while read -r d; do [ -z "$d" ] && continue
    case "$d" in */.thumbnails) ;; *) warn "skipping unexpected path $d"; continue ;; esac
    info "removing $d ($(human "$(du_b "$d")"))"; sh "rm -rf $(q "$d")"; done < <(thumb_dirs)
  ok "thumbnail caches removed (they rebuild on their own)"
  local g; g=$(du_b "$GALLERY_CACHE")
  if [ "$g" -gt 0 ]; then
    info "MIUI Gallery thumbnail cache: $(human "$g") — safe, Gallery rebuilds it (slower first open)"
    ask "Delete the Gallery thumbnail cache too?" && { sh "rm -rf $(q "$GALLERY_CACHE")/*"; ok "Gallery cache cleared"; }
  fi
}

# ---- 2) deep clean: backup → verify → ask → delete exactly the backed-up files ------
backup_then_delete() {   # backup_then_delete LABEL PATH...
  local label="$1"; shift; [ $# -eq 0 ] && return 0
  local bk; bk=$(BK_DIR); local man="$bk/deleted_manifest.tsv" p ok_paths=() files=()
  section "$label"
  for p in "$@"; do
    local rel=${p#/sdcard/} pc lc pb lb
    mkdir -p "$bk/sdcard/$(dirname "$rel")"
    "${ADB[@]}" pull -a "$p" "$bk/sdcard/$(dirname "$rel")/" >/dev/null 2>&1
    pc=$(sh "find $(q "$p") -type f 2>/dev/null | wc -l"); lc=$(find "$bk/sdcard/$rel" -type f 2>/dev/null | wc -l)
    pb=$(sh "find $(q "$p") -type f -exec stat -c %s {} + 2>/dev/null" | awk '{s+=$1} END{print s+0}')
    lb=$(find "$bk/sdcard/$rel" -type f -printf '%s\n' 2>/dev/null | awk '{s+=$1} END{print s+0}')
    if [ "$pc" = "$lc" ] && [ "$pb" = "$lb" ]; then
      [ -e "$bk/sdcard/$rel" ] || mkdir -p "$bk/sdcard/$rel"
      printf "    %-50s %4s files %9s  backed up ✓\n" "$p" "$pc" "$(human "$pb")"; ok_paths+=("$p")
    else warn "$p: backup mismatch (phone $pc/$pb vs laptop $lc/$lb) — will NOT delete"; fi
  done
  [ ${#ok_paths[@]} -eq 0 ] && return 0
  info "backup: $bk/sdcard/"
  ask "Delete these ${#ok_paths[@]} item(s) from the PHONE? (copies stay on the laptop)" || { info "kept on phone"; return 0; }
  for p in "${ok_paths[@]}"; do
    mapfile -t files < <(cd "$bk/sdcard" && find "${p#/sdcard/}" -type f 2>/dev/null)
    local f; for f in "${files[@]}"; do sh "rm -f $(q "/sdcard/$f")"; printf '%s\t%s\t/sdcard/%s\n' "$(date '+%F %T')" "file" "$f" >> "$man"; done
    sh "[ -d $(q "$p") ] && find $(q "$p") -depth -type d -empty -delete 2>/dev/null; [ -f $(q "$p") ] && [ ! -s $(q "$p") ] && rm -f $(q "$p")"
    printf '%s\t%s\t%s\n' "$(date '+%F %T')" "path" "$p" >> "$man"
  done
  ok "deleted from phone; list in $man"
}
deep_clean() {
  quick_clean
  local -a jk em
  mapfile -t jk < <(junk_existing)
  backup_then_delete "2) Junk logs, bug reports, OTA leftovers" "${jk[@]}"
  mapfile -t em < <(empty_dirs)
  if [ ${#em[@]} -gt 0 ]; then
    section "Empty folders"; printf '    %s\n' "${em[@]}"
    local bk; bk=$(BK_DIR); printf '%s\n' "${em[@]}" > "$bk/empty_folders.txt"
    if ask "Remove these ${#em[@]} empty folders? (list saved in $bk/empty_folders.txt)"; then
      local d; for d in "${em[@]}"; do sh "rmdir $(q "$d")"; done; ok "removed (rmdir refuses anything not empty)"
    fi
  fi
  # Your Download folder (including old APK installers) is never deleted by this tool.
}

# ---- OPTIONAL: turn off ad / telemetry SYSTEM packages (exact allowlist, never user apps) ----
# Every possible removal goes through tracker_off(), the ONLY place that runs a package command.
PKG_RE='^[A-Za-z][A-Za-z0-9_]*(\.[A-Za-z0-9_]+)+$'
tracker_off() {   # tracker_off PKG RESTOREFILE ; returns 0 only if turned off
  local p="$1" rf="$2" e known=0
  [[ "$p" =~ $PKG_RE ]]                    || { warn "refusing invalid package name: $p"; return 1; }
  is_protected "$p"                        && { warn "refusing protected package $p"; return 1; }
  for e in "${TRACKERS[@]}"; do [ "${e%%|*}" = "$p" ] && { known=1; break; }; done
  [ "$known" = 1 ]                         || { warn "refusing $p: not on the fixed tracker allowlist"; return 1; }
  grep -qx "$p" <<< "$SYS_PKGS"            || { warn "refusing $p: not reported as a SYSTEM package"; return 1; }
  grep -qx "$p" <<< "$USER_PKGS"           && { warn "refusing $p: it is a user-installed app"; return 1; }
  [ -n "$SYS_PKGS" ] && [ -n "$USER_PKGS$SYS_PKGS" ] || { warn "refusing $p: could not read package lists"; return 1; }
  # The one and only package-changing command. -k keeps app data; --user 0 is reversible.
  local out; out=$("${ADB[@]}" shell "pm uninstall -k --user 0 $p" 2>/dev/null | tr -d '\r')
  if [ "$out" = Success ]; then
    echo "adb shell cmd package install-existing $p" >> "$rf"
    ok "off: $p (data kept)"; return 0
  fi
  warn "could not turn off $p"; return 1
}
trackers() {
  section "OPTIONAL: turn off ad / telemetry system packages (reversible, data kept)"
  SYS_PKGS=$(sh "pm list packages -s --user 0" | sed 's/^package://' | sort -u)
  USER_PKGS=$(sh "pm list packages -3 --user 0" | sed 's/^package://' | sort -u)
  [ -n "$SYS_PKGS" ] || { warn "could not read the system package list; changing nothing"; return 1; }
  local pkgs; pkgs=$(sh "pm list packages --user 0" | sed 's/^package://')
  local bk; bk=$(BK_DIR); local rf="$bk/debloat_restore.txt"
  local e p d n=0 i
  local -a cand=() cdesc=() skipped=() already=() useralso=()
  [ -f "$rf" ] || printf '# phone_cleanup restore file — %s %s\n# restore all: phone_cleanup --restore %q\n' "$MODEL_TAG" "$SERIAL" "$rf" > "$rf"
  info "Only this exact allowlist can be turned off, and only if Android says it is a SYSTEM"
  info "package. User-installed apps (Facebook, Instagram, LinkedIn, WhatsApp, banks...) are never touched."
  local allu; allu=$(sh "pm list packages -u --user 0" | sed 's/^package://')
  for e in "${TRACKERS[@]}"; do
    p=${e%%|*}; d=${e#*|}
    if is_protected "$p"; then skipped+=("$p — $d (kept/protected)"); continue; fi
    if grep -qx "$p" <<< "$USER_PKGS"; then useralso+=("$p — installed by you, never touched"); continue; fi
    if grep -qx "$p" <<< "$pkgs" && grep -qx "$p" <<< "$SYS_PKGS"; then
      cand+=("$p"); cdesc+=("$d")
    elif grep -qx "$p" <<< "$allu"; then already+=("$p — already off"); fi
  done
  [ ${#skipped[@]} -gt 0 ] && { info "Skipped (protected):"; printf '    %s\n' "${skipped[@]}"; }
  [ ${#useralso[@]} -gt 0 ] && { info "Skipped (user-installed):"; printf '    %s\n' "${useralso[@]}"; }
  [ ${#already[@]} -gt 0 ] && { info "Already off:"; printf '    %s\n' "${already[@]}"; }
  if [ ${#cand[@]} -eq 0 ]; then info "No trackers left to turn off."; return 0; fi
  section "Exact list that will be turned off"
  for i in "${!cand[@]}"; do printf "    %2d) %s — %s\n" $((i+1)) "${cand[$i]}" "${cdesc[$i]}"; done
  info "Command: pm uninstall -k --user 0  (keeps data). Undo with --restore."
  if ask "Turn off these ${#cand[@]} system package(s)?"; then
    for p in "${cand[@]}"; do tracker_off "$p" "$rf" && n=$((n+1)); done
    ok "$n package(s) turned off. Restore file: $rf"
  else info "Nothing changed."; fi
}
do_all() {
  section "Clean hidden space (caches, thumbnails, junk) — no apps are touched"
  deep_clean
}

# ---- 4) restore ----------------------------------------------------------------------
restore() {
  section "4) Restore apps turned off earlier"
  local f="$RESTORE_FILE"
  if [ -z "$f" ]; then
    local -a rfs; mapfile -t rfs < <(ls -t "$HOME"/Phone_Backups/*/debloat_restore.txt 2>/dev/null)
    [ ${#rfs[@]} -eq 0 ] && die "no restore file found in ~/Phone_Backups"
    local i=1 r; for r in "${rfs[@]}"; do printf "   %d) %s (%s apps)\n" $i "$r" "$(grep -c install-existing "$r")"; i=$((i+1)); done
    read -r -p "  → number [1]: " i; i=${i:-1}; f=${rfs[$((i-1))]:-}
  fi
  [ -f "$f" ] || die "restore file not found: $f"
  local p a all=0
  while read -r p; do
    if [ $all -eq 0 ]; then read -r -p "  → restore $p ? [y/N/a=all] " a </dev/tty
      case "${a,,}" in a|all) all=1 ;; y|yes) ;; *) continue ;; esac; fi
    [[ "$p" =~ $PKG_RE ]] || { warn "skipping invalid package name: $p"; continue; }
    "${ADB[@]}" shell "cmd package install-existing $p" 2>/dev/null | grep -q -i 'installed' && ok "restored $p" || warn "failed: $p"
  done < <(grep -o 'install-existing [A-Za-z0-9._]*' "$f" | awk '{print $2}')
}

# ---- after-chart ------------------------------------------------------------------------
after() {
  section "Result"
  SNAP_A=$(mktemp); snapshot "$SNAP_A"
  local fb fa; fb=$(awk -F'\t' '$1=="disk"{print $4}' "$SNAP_B"); fa=$(awk -F'\t' '$1=="disk"{print $4}' "$SNAP_A")
  printf "  Free before: %s   after: %s   ${G}${B}freed: %s${X}\n" "$(human "$fb")" "$(human "$fa")" "$(human $((fa - fb)))"
  chart "$SNAP_B" "$SNAP_A" 0
  rm -f "$SNAP_B"; SNAP_B=$SNAP_A
}

# Allow "source phone_cleanup.sh" for the offline guard tests (tests/test_guards.sh)
[ "${PHONE_CLEANUP_SOURCE_ONLY:-}" = 1 ] && return 0 2>/dev/null

# =============================================================================
#  MAIN
# =============================================================================
ensure_adb
[ $WIRELESS -eq 1 ] && wireless_setup
pick_device
report
case "$ACTION" in
  dry)     exit 0 ;;
  all)     do_all;      after; exit 0 ;;
  quick)   quick_clean; after; exit 0 ;;
  deep)    deep_clean;  after; exit 0 ;;
  trackers) trackers;   after; exit 0 ;;
  restore) restore;     exit 0 ;;
esac
while true; do
  echo; echo -e "  ${B}What next?${X}"
  echo "   1) recommended : clean hidden space (caches, thumbnails, junk — junk is backed up first)"
  echo "   2) quick clean : only app caches + thumbnail caches (logins and data kept)"
  echo "   3) deep clean  : 2 + junk logs, bug reports, empty folders (backed up first, asks y/N)"
  echo "   4) restore     : turn back on trackers that were turned off earlier"
  echo "   5) optional    : turn off allowlisted SYSTEM ad/telemetry packages (never user apps)"
  echo "   q) quit        : change nothing more"
  read -r -p "  → type 1 (recommended), 2, 3, 4, 5 or q: " ans
  case "${ans,,}" in
    1|one|recommended)     do_all; after ;;
    2|two)                quick_clean; after ;;
    3|three)              deep_clean;  after ;;
    4|four)               restore ;;
    5|five|trackers)      trackers; after ;;
    q|quit|"")            rm -f "${SNAP_B:-}"; exit 0 ;;
    *) echo "    please type 1, 2, 3, 4, 5 or q" ;;
  esac
done

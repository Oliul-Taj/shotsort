#!/usr/bin/env bash
# Builds the ready-to-run Linux bundle: ShotSort-v<ver>-linux.tar.gz
#   bash linux/package-linux.sh [VERSION] [OUT_DIR]
set -euo pipefail
VER="${1:-2.0.0}"; OUT="${2:-dist}"
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
NAME="ShotSort-v${VER}-linux"
case "$OUT" in /*) DEST="$OUT" ;; *) DEST="$ROOT/$OUT" ;; esac
STAGE="$(mktemp -d)/$NAME"
mkdir -p "$STAGE" "$DEST"
cp -r "$ROOT/linux" "$STAGE/sorter"; rm -f "$STAGE/sorter/package-linux.sh"; find "$STAGE" -name __pycache__ -prune -exec rm -rf {} +
mkdir -p "$STAGE/cleaner"; cp "$ROOT/cleaner/phone_cleanup.sh" "$ROOT/cleaner/README.md" "$STAGE/cleaner/"
cp "$ROOT/LICENSE" "$ROOT/docs/SAFETY.md" "$STAGE/"
cp "$ROOT/assets/shotsort-icon-512.png" "$STAGE/shotsort-icon.png"
cat > "$STAGE/install.sh" <<'SH'
#!/usr/bin/env bash
# ShotSort one-command installer for Linux (no sudo). Installs:
#   sorter-agent   - screenshot / photo sorter with reports  (~/.local/bin/sorter-agent)
#   phone-cleanup  - safe Android cleaner over adb           (~/.local/bin/phone-cleanup)
set -euo pipefail
HERE="$(cd "$(dirname "$0")" && pwd)"
mkdir -p "$HOME/.local/bin"
install -m 755 "$HERE/cleaner/phone_cleanup.sh" "$HOME/.local/bin/phone-cleanup"
echo "Installed phone-cleanup (try: phone-cleanup --dry-run)"
bash "$HERE/sorter/install.sh" "$@"
echo
echo "ShotSort is ready:  sorter-agent run   |   phone-cleanup --dry-run"
SH
chmod +x "$STAGE/install.sh" "$STAGE/cleaner/phone_cleanup.sh" "$STAGE/sorter/install.sh" "$STAGE/sorter/uninstall.sh"
cat > "$STAGE/README.txt" <<TXT
ShotSort v${VER} for Linux - File and media sorting toolkit + cleaner

  tar xzf $NAME.tar.gz && cd $NAME && ./install.sh

Then:  sorter-agent run          sort screenshots/photos into topic folders + Excel/Word reports
       phone-cleanup --dry-run   preview hidden-space cleanup on an Android phone (adb)
Safety: see SAFETY.md (zero user apps touched). Source: https://github.com/Oliul-Taj/shotsort
TXT
tar -C "$(dirname "$STAGE")" -czf "$DEST/$NAME.tar.gz" "$NAME"
echo "$DEST/$NAME.tar.gz"

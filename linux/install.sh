#!/usr/bin/env bash
# Sorter Agent (Linux) installer — no sudo needed. Installs into ~/.local only.
#   ./install.sh            install + offline OCR (RapidOCR in a private venv) + first-run setup
#   ./install.sh --no-ocr   skip the RapidOCR download (uses tesseract if present)
#   ./install.sh --no-setup don't start the setup questions
set -euo pipefail
SRC="$(cd "$(dirname "$0")" && pwd)"
DEST="${SORTER_AGENT_DEST:-$HOME/.local/share/sorter-agent}"
BIN="$HOME/.local/bin"
WANT_OCR=1; WANT_SETUP=1
for a in "$@"; do case "$a" in --no-ocr) WANT_OCR=0;; --no-setup) WANT_SETUP=0;; esac; done

command -v python3 >/dev/null || { echo "python3 is required"; exit 1; }
python3 - <<'PY' || { echo "Python 3.8 or newer is required"; exit 1; }
import sys; sys.exit(0 if sys.version_info >= (3, 8) else 1)
PY

echo "→ Installing to $DEST"
mkdir -p "$DEST" "$BIN" "$HOME/.local/share/applications"
rm -rf "$DEST/sorter_agent"
cp -r "$SRC/sorter_agent" "$SRC/tests" "$SRC/README.md" "$SRC/uninstall.sh" "$DEST/"
PY=python3
if [ ! -x "$DEST/venv/bin/python" ]; then
  if python3 -m venv --system-site-packages "$DEST/venv" >/dev/null 2>&1; then echo "→ Private Python environment created"
  else echo "! python3-venv is not available; using the system Python (offline OCR falls back to tesseract if installed)"; rm -rf "$DEST/venv"; fi
fi
[ -x "$DEST/venv/bin/python" ] && PY="$DEST/venv/bin/python"

if [ "$WANT_OCR" = 1 ] && [ "$PY" != python3 ]; then
  if "$PY" -c "import rapidocr_onnxruntime" 2>/dev/null; then echo "→ Offline OCR (RapidOCR) already installed"
  else
    echo "→ Downloading the offline OCR engine (RapidOCR, ~100 MB once; afterwards everything runs offline)…"
    if "$PY" -m pip install -q --disable-pip-version-check rapidocr-onnxruntime pillow; then echo "→ Offline OCR ready"
    else echo "! Could not download RapidOCR now (offline?). Re-run ./install.sh later; tesseract will be used if installed."; fi
  fi
fi

cat > "$BIN/sorter-agent" <<SH
#!/bin/sh
PYTHONPATH="$DEST\${PYTHONPATH:+:\$PYTHONPATH}" exec "$PY" -m sorter_agent "\$@"
SH
chmod +x "$BIN/sorter-agent"

cat > "$HOME/.local/share/applications/sorter-agent.desktop" <<DESK
[Desktop Entry]
Type=Application
Name=Sorter Agent
Comment=Sort screenshots and photos by topic, offline, with reports
Exec=sh -c '"$BIN/sorter-agent" run; echo; echo "Press Enter to close"; read x'
Icon=folder-pictures
Terminal=true
Categories=Utility;
DESK

echo
echo "Installed. Command: sorter-agent   (in $BIN)"
case ":$PATH:" in *":$BIN:"*) ;; *) echo "Note: add $BIN to PATH (log out/in on Ubuntu usually does it)";; esac
echo "OCR engine: $("$BIN/sorter-agent" status 2>/dev/null | sed -n 's/^OCR engine: \([^ ]*\).*/\1/p')"
if [ "$WANT_SETUP" = 1 ] && [ -t 0 ]; then "$BIN/sorter-agent" setup; else echo "Next: sorter-agent setup"; fi

#!/usr/bin/env bash
# Installs the phone cleaner command (no sudo): ~/.local/bin/phone-cleanup
set -euo pipefail
HERE="$(cd "$(dirname "$0")" && pwd)"
mkdir -p "$HOME/.local/bin"
install -m 755 "$HERE/phone_cleanup.sh" "$HOME/.local/bin/phone-cleanup"
echo "Installed: $HOME/.local/bin/phone-cleanup   (try: phone-cleanup --dry-run)"
case ":$PATH:" in *":$HOME/.local/bin:"*) ;; *) echo "Note: add $HOME/.local/bin to your PATH";; esac

#!/usr/bin/env bash
# Removes the program, timer and launcher. Your sorted folders, reports (~/Documents/Sorter Report) and settings stay.
set -u
systemctl --user disable --now sorter-agent.timer 2>/dev/null || true
rm -f "$HOME/.config/systemd/user/sorter-agent.timer" "$HOME/.config/systemd/user/sorter-agent.service"
systemctl --user daemon-reload 2>/dev/null || true
rm -f "$HOME/.local/bin/sorter-agent" "$HOME/.local/share/applications/sorter-agent.desktop"
rm -rf "${SORTER_AGENT_DEST:-$HOME/.local/share/sorter-agent}"
echo "Removed. Kept: sorted folders, ~/Documents/Sorter Report, ~/.config/sorter-agent (delete by hand if you want)."

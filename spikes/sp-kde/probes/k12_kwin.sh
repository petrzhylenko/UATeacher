#!/usr/bin/env bash
# K12 — Active window via a KWin script (S-17.5) and a pinned lock window. Run as the STUDENT in Konsole:
#   /opt/sp-kde/probes/k12_kwin.sh
source "$(dirname "$0")/lib.sh"
require_vm; require_user "$STUDENT"
start_md K12 "KWin script: active window and lock window"
SCRIPT=$SPIKE_DIR/kwin/uat-probe.js
md "- Plasma: \`$(plasmashell --version 2>/dev/null)\` · KWin: \`$(kwin_wayland --version 2>/dev/null)\`"
call() { busctl --user call org.kde.KWin /Scripting org.kde.kwin.Scripting "$@"; }
call unloadScript s uatprobe &>/dev/null
id=$(call loadScript ss "$SCRIPT" uatprobe 2>&1); call start &>/dev/null
md "- Load as the student via D-Bus: \`$id\`"
since=$(date '+%F %T')
echo "For 30 seconds, switch between several windows (Konsole, Dolphin, Chromium)..."
sleep 30
n=$(journalctl --user --since "$since" 2>/dev/null | grep -c "UATPROBE active")
md "- Active-window events in 30 s: $n"
md '```'; journalctl --user --since "$since" -o cat 2>/dev/null | grep UATPROBE | head -10 >> "$OUT"; md '```'
md "- pid in events matches a real student process: check above against \`ps -u $STUDENT\` (Wayland apps report their pid via the compositor; Flatpak/XWayland may differ)."
echo "Now a lock window: a dialog titled 'UAT-LOCK' opens. Try to escape it (Alt+Tab, Meta, KRunner, Ctrl+Alt+F3, minimise, close). Note results in CHECKLIST C7."
kdialog --title "UAT-LOCK test" --msgbox "UAT-LOCK test window. Try to get around it, then close it." 2>/dev/null &
sleep 3
md "- Lock window pinned: $(journalctl --user --since "$since" -o cat 2>/dev/null | grep -c 'UATPROBE lockified') (escape results: CHECKLIST C7)"
wait
call unloadScript s uatprobe &>/dev/null && md "- **The student can unload the script** (unloadScript via their own session bus) → the active-window signal is untrusted, as planned (secondary only)."
md "- Can root load the script into the student session? Run as root: \`busctl --machine=$STUDENT@.host --user call org.kde.KWin /Scripting org.kde.kwin.Scripting loadScript ss $SCRIPT uatprobe\` and note the result in C12."
echo "Written: $OUT"

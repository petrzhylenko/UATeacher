#!/usr/bin/env bash
# K11 — Sessions and processes outside the desktop (S-17.3, S-17.10). Run as root, with the student logged in
# to Plasma AND, for one run, also logged in on a text console (Ctrl+Alt+F3).
source "$(dirname "$0")/lib.sh"
require_vm; require_root
start_md K11 "student sessions and user services"
md '```'; loginctl list-sessions --no-legend >> "$OUT"; md '```'
md "- Linger for student: \`$(loginctl show-user "$STUDENT" -p Linger --value 2>/dev/null)\`"
md "- Student user manager: \`$(systemctl is-active "user@$(id -u "$STUDENT").service")\`"
md "- Student can start a transient user unit that keeps running: $(as_student sh -c 'XDG_RUNTIME_DIR=/run/user/$(id -u) systemd-run --user --unit=uat-k11 sleep 300 >/dev/null 2>&1 && echo "**yes** (unit uat-k11)" || echo no')"
md "- Processes per cgroup slice for the student:"
md '```'; ps -u "$STUDENT" -o pid=,cgroup= | awk '{print $2}' | sed 's|.*/\(app[^/]*\|session-[^/]*\|[^/]*\.service\)$|\1|' | sort | uniq -c | sort -rn | head -25 >> "$OUT"; md '```'
md "- \`sshd\` active: $(systemctl is-active sshd 2>/dev/null) (should be off on the student PC, or the student denied)"
md "- Timers: CLOCK_MONOTONIC stops during suspend, CLOCK_BOOTTIME does not → test in CHECKLIST C8 which one the agent must use for durations (D2)."
as_student sh -c 'XDG_RUNTIME_DIR=/run/user/$(id -u) systemctl --user stop uat-k11' 2>/dev/null
echo "Written: $OUT"

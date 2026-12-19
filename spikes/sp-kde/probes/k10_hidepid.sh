#!/usr/bin/env bash
# K10 — /proc hidepid=invisible for the student (ARCH-04 §4 rule 6, TS1). Temporary remount, reverted at the end.
# Run as root while the student is logged in: sudo /opt/sp-kde/probes/k10_hidepid.sh
source "$(dirname "$0")/lib.sh"
require_vm; require_root
start_md K10 "/proc hidepid"
getent group uatproc >/dev/null || groupadd -r uatproc
before=$(as_student sh -c 'ls -d /proc/[0-9]* | wc -l')
mount -o remount,hidepid=invisible,gid=uatproc /proc || { md "remount failed"; exit 1; }
after=$(as_student sh -c 'ls -d /proc/[0-9]* | wc -l')
own=$(pgrep -u "$STUDENT" | wc -l)
md "- PIDs visible to the student: before $before · with hidepid $after (student owns $own)"
md "- Root sees all: $(ls -d /proc/[0-9]* | wc -l)"
md "- Student can still read the backend-like process cmdline of root: $(as_student cat /proc/1/cmdline &>/dev/null && echo '**yes**' || echo no)"
md "- polkit check as student still works (pkcheck on own process): $(as_student sh -c 'pkcheck --action-id org.freedesktop.login1.power-off --process $$ >/dev/null 2>&1; echo rc=$?')"
read -rp "Now, in the student session: open System Monitor, KRunner, Dolphin, Chromium, lock/unlock the screen. Note any breakage in CHECKLIST C10, then press Enter to revert... "
mount -o remount,hidepid=0 /proc
md "- Reverted to hidepid=0. Persisting would be an fstab/systemd mount option; agentd and polkitd need the exempt group (\`uatproc\`)."
echo "Written: $OUT"

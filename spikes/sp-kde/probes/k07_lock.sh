#!/usr/bin/env bash
# K07 — Lock approaches for LOCKED mode (S-17.4, S-17.7). Run as root while the student is logged in.
#   sudo k07_lock.sh gate-on     install a PAM account gate for the student (SDDM + console), then lock
#   sudo k07_lock.sh session     try loginctl lock-session / terminate-session on the student's session
#   sudo k07_lock.sh gate-off    unlock and remove the gate
# Manual parts (overlay, keyboard escapes, unsaved work) are in CHECKLIST C7.
source "$(dirname "$0")/lib.sh"
require_vm; require_root
GATE=/usr/local/libexec/uat-login-gate
FLAG=/run/uateacher/locked
LINE="account    required     pam_exec.so quiet $GATE"
case ${1:-} in
  gate-on)
    start_md K07 "lock approaches"
    mkdir -p /usr/local/libexec /run/uateacher
    cat > "$GATE" <<SH
#!/bin/sh
# Deny login for the student while the agent's lock flag exists.
[ "\$PAM_USER" = "$STUDENT" ] && [ -e $FLAG ] && exit 1
exit 0
SH
    chmod 755 "$GATE"
    for f in /etc/pam.d/sddm /etc/pam.d/login; do
      [[ -f $f ]] || continue
      grep -qF "$GATE" "$f" || { cp "$f" "$f.uat-k07.bak"; sed -i "0,/^account/s||$LINE\naccount|" "$f"; }
    done
    touch "$FLAG"
    md "- PAM gate installed in \`/etc/pam.d/sddm\` and \`/etc/pam.d/login\`; lock flag \`$FLAG\` set."
    md "- Now test (CHECKLIST C7): log the student out, try to log in at SDDM and on a text console (Ctrl+Alt+F3). Expected: denied. Parent login still works."
    echo "Gate on. Test logins now, then: sudo $0 gate-off"
    ;;
  session)
    OUT="$RESULTS/K07.md"; [[ -f $OUT ]] || start_md K07 "lock approaches"
    sid=$(loginctl list-sessions --no-legend | awk -v u="$STUDENT" '$3==u {print $1; exit}')
    [[ -n $sid ]] || { echo "Student is not logged in."; exit 1; }
    md "- Student session \`$sid\` type \`$(loginctl show-session "$sid" -p Type --value)\`"
    loginctl lock-session "$sid" && md "- \`loginctl lock-session\`: KDE screen locker shown — but the student unlocks it with their own password, so it is **not** a parental lock (confirm in C7)."
    read -rp "Unlock the student screen, open an unsaved text in KWrite, then press Enter to terminate the session... "
    loginctl terminate-session "$sid" && md "- \`loginctl terminate-session\`: session ended. Unsaved KWrite text lost? → record in C7 (this is why S-17.8 auto-save hand-off runs before the lock)."
    sleep 2; md "- Student processes 2 s after terminate: $(pgrep -u "$STUDENT" | wc -l) (user@ service / lingering processes?)"
    ;;
  gate-off)
    rm -f "$FLAG" "$GATE"
    for f in /etc/pam.d/sddm /etc/pam.d/login; do [[ -f $f.uat-k07.bak ]] && mv "$f.uat-k07.bak" "$f"; done
    echo "Gate removed."
    ;;
  *) echo "usage: $0 gate-on|session|gate-off"; exit 2 ;;
esac

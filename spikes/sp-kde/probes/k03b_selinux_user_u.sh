#!/usr/bin/env bash
# K03b — SELinux confined student: map the student to user_u and turn off user_exec_content.
#   sudo k03b_selinux_user_u.sh apply    -> then log in as the student in Plasma and run, in Konsole:
#        bash /opt/sp-kde/probes/exec_matrix.sh ~/uat-exec-test "SELinux user_u, ~/" >> /var/tmp/sp-kde-results/K03b.md
#        bash /opt/sp-kde/probes/exec_matrix.sh /tmp/uat-x "SELinux user_u, /tmp" >> /var/tmp/sp-kde-results/K03b.md
#      and work through CHECKLIST C3 (does Plasma, Chromium, the app work normally?)
#   sudo k03b_selinux_user_u.sh revert
source "$(dirname "$0")/lib.sh"
require_vm; require_root
case ${1:-} in
  apply)
    start_md K03b "SELinux user_u for the student"
    md "SELinux mode: \`$(getenforce)\`"
    semanage login -a -s user_u "$STUDENT" 2>/dev/null || semanage login -m -s user_u "$STUDENT"
    setsebool -P user_exec_content off
    md "Applied: \`semanage login -a -s user_u $STUDENT\`, \`setsebool -P user_exec_content off\`"
    md ""; md "| Method | binary | ./script | sh script | python3 script | ld.so binary |"; md "|---|---|---|---|---|---|"
    echo "Applied. Log the student out and in again, then run the two exec_matrix lines from this file's header."
    ;;
  revert)
    semanage login -d "$STUDENT" 2>/dev/null; setsebool -P user_exec_content on
    echo "Reverted (log the student out and in again)."
    ;;
  *) echo "usage: $0 apply|revert"; exit 2 ;;
esac

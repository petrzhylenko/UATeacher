#!/usr/bin/env bash
# K06 — Other browsers and Flatpak (S-17.6, S-19.5, TS8). Run as the STUDENT in their Plasma session:
#   /opt/sp-kde/probes/k06_browsers_flatpak.sh [--try-install]
source "$(dirname "$0")/lib.sh"
require_vm; require_user "$STUDENT"
start_md K06 "other browsers and Flatpak as the student"
md "- Firefox RPM installed: $(rpm -q firefox &>/dev/null && echo yes || echo no); Firefox enterprise policy dir present: $([[ -d /etc/firefox/policies ]] && echo yes || echo no)"
md "- Other browsers in PATH: $(for b in firefox google-chrome brave-browser epiphany falkon konqueror qutebrowser; do command -v $b &>/dev/null && printf '%s ' $b; done)"
md "- \`flatpak\` executable by student: $(yesno flatpak --version)"
md "- System remotes: \`$(flatpak remotes --system --columns=name 2>/dev/null | tr '\n' ' ')\`"
if flatpak remote-add --user --if-not-exists uat-k06-flathub https://dl.flathub.org/repo/flathub.flatpakrepo &>/dev/null; then
  md "- **Student can add a user Flatpak remote (flathub) without a password.**"
  if [[ ${1:-} == --try-install ]]; then
    if flatpak install --user -y --noninteractive uat-k06-flathub org.mozilla.firefox &>/dev/null; then
      md "- **Student installed Firefox Flatpak into ~/.local/share/flatpak.** Launch it (\`flatpak run org.mozilla.firefox\`) while the K03 fanotify gate or noexec runs to see if it is stopped (CHECKLIST C6)."
    else md "- User install of Firefox Flatpak failed (network or policy)."; fi
  else md "- (Install not attempted; rerun with --try-install, needs network, ~300 MB.)"; fi
else
  md "- Student cannot add a user remote (good)."
fi
md "- User remotes now: \`$(flatpak remotes --user --columns=name 2>/dev/null | tr '\n' ' ')\`"
md "- AppImage/portable: K03 covers execution from ~/ and /tmp."
echo "Written: $OUT  (remove test remote: flatpak remote-delete --user uat-k06-flathub)"

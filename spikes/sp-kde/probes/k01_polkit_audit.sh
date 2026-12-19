#!/usr/bin/env bash
# K01 — What privileged actions can the student do from their own active session? (TS6, TS7, TS8, TS11)
# Run as the STUDENT in Konsole inside their Plasma session:  /opt/sp-kde/probes/k01_polkit_audit.sh
source "$(dirname "$0")/lib.sh"
require_vm; require_user "$STUDENT"
start_md K01 "polkit actions available to the student session"

md "Groups: \`$(id -Gn)\`  ·  session: \`$(loginctl show-session "$XDG_SESSION_ID" -p Type -p Active -p Remote --value 2>/dev/null | tr '\n' ' ')\`"
md ""
md "| Action | Implicit (any/inactive/active) | pkcheck now | Risk if allowed |"
md "|---|---|---|---|"
while IFS='|' read -r action risk; do
  [[ -z $action || $action == \#* ]] && continue
  if ! pkaction --action-id "$action" &>/dev/null; then
    md "| \`$action\` | not installed | — | $risk |"; continue
  fi
  implicit=$(pkaction --action-id "$action" --verbose | awk -F': *' '/implicit any/{a=$2}/implicit inactive/{i=$2}/implicit active/{c=$2}END{print a"/"i"/"c}')
  out=$(pkcheck --action-id "$action" --process $$ 2>&1); rc=$?
  case $rc in
    0) res="**ALLOWED**" ;;
    *) if grep -qi "authentication" <<<"$out"; then res="needs auth"; else res="denied (rc=$rc)"; fi ;;
  esac
  md "| \`$action\` | $implicit | $res | $risk |"
done <<'LIST'
org.freedesktop.timedate1.set-time|clock change (TS6)
org.freedesktop.timedate1.set-timezone|wall-clock shift of time windows (TS6)
org.freedesktop.timedate1.set-ntp|disable NTP before a clock change
org.freedesktop.timedate1.set-local-rtc|RTC tricks
org.kde.kcontrol.kcmclock.save|KDE clock settings helper (TS6)
org.freedesktop.login1.set-user-linger|user services survive logout (agent must see them)
org.freedesktop.login1.reboot|reboot to escape a lock (then BIOS/GRUB, TS7)
org.freedesktop.login1.power-off|power off during learning time
org.freedesktop.login1.suspend|suspend to pause timers
org.freedesktop.login1.hibernate|hibernate to pause timers
org.freedesktop.login1.inhibit-block-shutdown|block shutdown
org.freedesktop.Flatpak.app-install|system-wide app install (TS8)
org.freedesktop.Flatpak.runtime-install|system runtime install (TS8)
org.freedesktop.Flatpak.modify-repo|add system remotes (TS8)
org.freedesktop.packagekit.package-install|install RPMs, e.g. via Discover (TS8)
org.freedesktop.packagekit.system-update|updates without the parent
org.freedesktop.udisks2.filesystem-mount|mount USB drives (run binaries from USB, TS8)
org.freedesktop.udisks2.encrypted-unlock|unlock encrypted USB drives
org.freedesktop.NetworkManager.network-control|disconnect network (agent goes offline)
org.freedesktop.NetworkManager.settings.modify.system|change system network/proxy/DNS
org.freedesktop.NetworkManager.settings.modify.own|own VPN/proxy profiles (TS9)
org.freedesktop.systemd1.manage-units|stop system services (TS5)
org.freedesktop.accounts.user-administration|create users
org.freedesktop.hostname1.set-hostname|cosmetic
LIST
md ""
md "Notes: 'needs auth' = a password dialog would appear; for the student that must be an ADMIN password (check the dialog in CHECKLIST C1). Rules in /etc/polkit-1/rules.d can override the implicit values."

echo "== Direct attempts without password prompts (expected: all fail)"
md ""; md "Direct attempts with \`--no-ask-password\`:"; md ""
try() { local label=$1; shift; if "$@" &>/dev/null; then md "- $label: **SUCCEEDED** — revert it"; else md "- $label: failed (good)"; fi; }
orig_tz=$(timedatectl show -p Timezone --value)
try "timedatectl set-timezone Pacific/Kiritimati" timedatectl --no-ask-password set-timezone Pacific/Kiritimati
[[ $(timedatectl show -p Timezone --value) != "$orig_tz" ]] && timedatectl --no-ask-password set-timezone "$orig_tz" 2>/dev/null
try "timedatectl set-ntp false" timedatectl --no-ask-password set-ntp false
try "timedatectl set-time +1 day" timedatectl --no-ask-password set-time "$(date -d '+1 day' '+%F %T')"
try "loginctl enable-linger" loginctl --no-ask-password enable-linger
try "systemctl stop docker" systemctl --no-ask-password stop docker
echo "Written: $OUT"

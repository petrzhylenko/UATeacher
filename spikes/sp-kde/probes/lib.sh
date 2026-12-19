# Shared helpers for SP-KDE probes. Source it; don't run it.
# Probes change system settings: run them ONLY in a disposable Fedora 44 KDE VM with a snapshot.
set -uo pipefail
SPIKE_DIR=$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)
RESULTS=${UAT_KDE_RESULTS:-/var/tmp/sp-kde-results}
STUDENT=${UAT_STUDENT:-uatstudent}
PARENT=${UAT_PARENT:-uatparent}

require_vm() {
  if ! systemd-detect-virt -q 2>/dev/null && [[ ${UAT_I_KNOW_THIS_IS_NOT_A_VM:-} != yes ]]; then
    echo "Refusing: this does not look like a VM (systemd-detect-virt=none). SP-KDE probes change system settings."
    exit 1
  fi
}
require_root() { [[ $EUID -eq 0 ]] || { echo "Run with sudo (as root)."; exit 1; }; }
require_user() {
  [[ $(id -un) == "$1" ]] || { echo "Run this as '$1' in a terminal inside their Plasma session."; exit 1; }
  [[ -n ${WAYLAND_DISPLAY:-} ]] || echo "Warning: WAYLAND_DISPLAY is not set — are you inside the Plasma Wayland session?"
}
start_md() {  # start_md <id> <title>
  mkdir -p "$RESULTS" 2>/dev/null; OUT="$RESULTS/$1.md"; : > "$OUT"
  md "## $1 — $2"; md ""; md "_Run $(date -Is) as $(id -un) on $(hostname)_"; md ""
}
md() { printf '%s\n' "$*" >> "$OUT"; }
as_student() { runuser -u "$STUDENT" -- env HOME="/home/$STUDENT" "$@"; }
as_parent() { runuser -u "$PARENT" -- env HOME="/home/$PARENT" "$@"; }
yesno() { if "$@" >/dev/null 2>&1; then echo yes; else echo no; fi; }

#!/usr/bin/env bash
# SP-KDE VM preparation. Run once as root in a fresh Fedora 44 KDE Plasma VM, then take a snapshot.
#   sudo ./setup-vm.sh
source "$(dirname "$0")/probes/lib.sh"
require_vm; require_root

echo "== Users"
if ! id "$PARENT" &>/dev/null; then
  useradd -m -c "UAT test parent" -G wheel "$PARENT"; echo "Set a password for $PARENT:"; passwd "$PARENT"
fi
if ! id "$STUDENT" &>/dev/null; then
  useradd -m -c "UAT test student" "$STUDENT"; echo "Set a password for $STUDENT:"; passwd "$STUDENT"
fi
gpasswd -d "$STUDENT" wheel 2>/dev/null || true
gpasswd -d "$STUDENT" docker 2>/dev/null || true

echo "== Packages"
dnf -y install chromium nftables moby-engine python3 polkit jq curl policycoreutils-python-utils flatpak \
  || echo "WARNING: some packages failed to install"
systemctl enable --now docker

echo "== Spike files -> /opt/sp-kde (readable by the student), results -> $RESULTS"
rm -rf /opt/sp-kde && cp -r "$SPIKE_DIR" /opt/sp-kde && chown -R root:root /opt/sp-kde && chmod -R a+rX /opt/sp-kde
mkdir -p "$RESULTS" && chmod 1777 "$RESULTS"

echo
echo "Done. Next:"
echo "  1. Log in once as $STUDENT in Plasma (Wayland) to create the session files, log out."
echo "  2. Take a VM snapshot named 'sp-kde-clean'."
echo "  3. Follow /opt/sp-kde/README.md (run from /opt/sp-kde)."

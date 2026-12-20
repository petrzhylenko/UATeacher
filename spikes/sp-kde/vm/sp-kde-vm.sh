#!/usr/bin/env bash
# SP-KDE disposable VM on this host (libvirt user session: no root needed after the packages are installed).
#
#   sp-kde-vm.sh create     unattended Fedora 44 KDE install (~20–40 min, needs internet)
#   sp-kde-vm.sh viewer     open the VM screen
#   sp-kde-vm.sh snapshot   take snapshot 'sp-kde-clean' (after the student's first Plasma login)
#   sp-kde-vm.sh restore    go back to 'sp-kde-clean'
#   sp-kde-vm.sh results    shut the VM down and copy /var/tmp/sp-kde-results out to the repo
#   sp-kde-vm.sh destroy    delete the VM and its disk
#   sp-kde-vm.sh status
#
# Host packages (once):  sudo dnf install virt-install libvirt-daemon-kvm qemu-kvm virt-viewer guestfs-tools passt
set -euo pipefail

NAME=sp-kde
CONN=qemu:///session
HERE=$(cd "$(dirname "$0")" && pwd)
SPIKE=$(cd "$HERE/.." && pwd)
REPO=$(cd "$SPIKE/../.." && pwd)
STATE=${XDG_DATA_HOME:-$HOME/.local/share}/uateacher-spikes/sp-kde
DISK=$STATE/$NAME.qcow2
CREDS=$STATE/credentials.txt
LOCATION=https://download.fedoraproject.org/pub/fedora/linux/releases/44/Everything/x86_64/os/
OUTDIR=$REPO/docs/architecture/spikes/sp-kde-results

v() { virsh -c "$CONN" "$@"; }
need() { command -v "$1" >/dev/null || { echo "Missing '$1'. Install: sudo dnf install virt-install libvirt-daemon-kvm qemu-kvm virt-viewer guestfs-tools passt"; exit 1; }; }
exists() { v dominfo "$NAME" &>/dev/null; }
genpw() { python3 -c 'import secrets,string; a=string.ascii_lowercase+string.digits; print("".join(secrets.choice(a) for _ in range(12)))'; }
hashpw() { openssl passwd -6 "$1"; }

cmd_create() {
  need virt-install; need virsh; need openssl
  exists && { echo "VM '$NAME' already exists (sp-kde-vm.sh destroy first)."; exit 1; }
  mkdir -p "$STATE"; chmod 700 "$STATE"

  local ppw spw
  ppw=$(genpw); spw=$(genpw)
  umask 077
  printf 'SP-KDE test VM (disposable, NAT only)\nuatparent (admin, sudo): %s\nuatstudent (no sudo):    %s\n' "$ppw" "$spw" > "$CREDS"

  WORK=$(mktemp -d); trap 'rm -rf "$WORK"' EXIT
  local work=$WORK
  sed -e "s|@PARENT_HASH@|$(hashpw "$ppw")|" -e "s|@STUDENT_HASH@|$(hashpw "$spw")|" "$HERE/ks.cfg.in" > "$work/ks.cfg"
  tar --exclude=__pycache__ --exclude=vm -C "$SPIKE/.." -czf "$work/sp-kde.tar.gz" sp-kde

  local osinfo=fedora44
  osinfo-query os short-id="$osinfo" 2>/dev/null | grep -q "$osinfo" || osinfo=linux2024

  echo "Creating '$NAME' (4 vCPU, 8 GB RAM, 40 GB disk). Install log: virt-install console below; Ctrl+] detaches, install continues."
  virt-install --connect "$CONN" \
    --name "$NAME" --osinfo "$osinfo" \
    --vcpus 4 --memory 8192 \
    --disk "path=$DISK,size=40,format=qcow2,bus=virtio" \
    --network "type=user,model=virtio,backend.type=passt" \
    --graphics spice --video virtio --channel spicevmc \
    --location "$LOCATION" \
    --initrd-inject "$work/ks.cfg" --initrd-inject "$work/sp-kde.tar.gz" \
    --extra-args "inst.ks=file:/ks.cfg inst.text console=ttyS0,115200" \
    --noautoconsole --wait -1
  echo
  echo "Installed. Credentials: $CREDS"
  echo "Next: sp-kde-vm.sh viewer → log in once as uatstudent (Plasma Wayland), log out → sp-kde-vm.sh snapshot"
}

cmd_viewer() { need virt-viewer; exists || { echo "No VM."; exit 1; }
  v domstate "$NAME" | grep -q running || v start "$NAME"; virt-viewer --connect "$CONN" "$NAME" & disown; }

cmd_snapshot() { v snapshot-create-as "$NAME" sp-kde-clean "Fresh install, student logged in once" --atomic; v snapshot-list "$NAME"; }

cmd_restore() { v snapshot-revert "$NAME" sp-kde-clean --force; echo "Reverted to sp-kde-clean."; }

cmd_results() {
  need virt-copy-out
  if v domstate "$NAME" | grep -q running; then
    v shutdown "$NAME"; echo -n "Waiting for shutdown"
    for _ in $(seq 60); do v domstate "$NAME" | grep -q 'shut off' && break; sleep 2; echo -n .; done; echo
  fi
  local tmp; tmp=$(mktemp -d)
  virt-copy-out -a "$DISK" /var/tmp/sp-kde-results "$tmp"
  mkdir -p "$OUTDIR"; cp -r "$tmp/sp-kde-results/." "$OUTDIR/"; rm -rf "$tmp"
  echo "Copied to $OUTDIR:"; ls -1 "$OUTDIR"
}

cmd_destroy() {
  exists || { echo "No VM."; exit 0; }
  v destroy "$NAME" 2>/dev/null || true
  v undefine "$NAME" --snapshots-metadata --remove-all-storage
  rm -f "$CREDS"; echo "Deleted."
}

cmd_status() { exists && { v dominfo "$NAME" | grep -E 'Name|State'; v snapshot-list "$NAME"; } || echo "No VM."; }

case ${1:-} in
  create|viewer|snapshot|restore|results|destroy|status) "cmd_$1" ;;
  *) sed -n '2,12p' "$0"; exit 1 ;;
esac

# SP-KDE — device control on Fedora 44 / KDE Plasma / Wayland

Spike from [ARCH-03](../../docs/architecture/03-epics.md) (SP-KDE, R4). Timebox: 4 days. Runs before ARCH-10 (Desktop agent). Spike code (D-20): never part of the agent.

**Question:** which mechanisms can a root agent on Fedora 44 KDE Wayland rely on to see what the student runs, stop what isn't allowed, control the browser, lock the session, and keep the student away from local services — and what can the student do to get around them?

**Output:** `docs/architecture/spikes/SP-KDE.md` with findings and recommendations; it feeds ARCH-10 and S-17.x, S-19.1, S-19.5, S-19.8, and the bypass checklist S-17.10.

> ⚠ **Run only in a disposable VM with a snapshot.** The probes change PAM, SELinux, nftables, /proc mount options and Chromium policies. They revert what they change, and refuse to run when `systemd-detect-virt` reports no VM — but restore the snapshot afterwards anyway.

## What each probe answers

| Probe | Run as | Question | Feeds |
|---|---|---|---|
| K01 `k01_polkit_audit.sh` | student, in Konsole | Which privileged actions (clock, timezone, suspend, Flatpak/RPM install, USB mount, network, linger) can the student do without an admin password? | TS6–TS8, S-19.5 |
| K02 `k02_process_events.py` | root | Do netlink exec events plus `/proc` give every process, its executable and its `app-*.scope` (app id)? Scan cost? | S-17.3 |
| K03 `k03_exec_block.sh` | root | Can unknown executables be stopped: kill-after-exec race vs. fanotify exec gate vs. `noexec` mounts? What gets through (scripts, `ld.so` trick)? | D-35, TS8, S-17.4 |
| K03b `k03b_selinux_user_u.sh` | root + student | Does a confined SELinux `user_u` student with `user_exec_content=off` block execution from home/tmp, and does Plasma still work? | D-35 |
| K05 `k05_chromium_policy.sh` | root | Do root-owned managed policies (URL allowlist, no incognito, no DevTools, no extensions, no proxy/DoH) hold against command-line flags? | S-17.6, TS9, TS10 |
| K06 `k06_browsers_flatpak.sh` | student, in Konsole | Other browsers present? Can the student add Flathub and install Firefox as a user Flatpak? | S-17.6, S-19.5, TS8 |
| K07 `k07_lock.sh` | root | Lock options: KDE locker (student can unlock), terminate session (unsaved work), PAM login gate while locked | S-17.4, S-17.7, S-17.8 |
| K09 `k09_nft_docker.sh` | root | Do nftables `skuid` rules block the student from a host port **and** a Docker-published port? Which rule variant works with Docker's NAT? | D-25, D-27, TS2, TS3 |
| K10 `k10_hidepid.sh` | root | Does `/proc` `hidepid=invisible` hide other users' processes without breaking Plasma or polkit? | TS1 |
| K11 `k11_sessions.sh` | root | Console sessions, user services and linger: what can run outside the Plasma session? | S-17.3, S-17.10 |
| K12 `k12_kwin.sh` | student, in Konsole | Active window from a KWin script (Plasma 6 API); a pinned full-screen lock window; can the student unload the script? | S-17.5, S-17.7 |
| `CHECKLIST.md` | you | Manual checks C1–C15 (dialogs, escapes, suspend clock, USB, reboot durability) | all |

## Steps

### 1. VM — automated (recommended, ~30 min unattended)
On a Fedora host with KVM, `vm/sp-kde-vm.sh` creates the VM in the libvirt **user session** (no root after the packages): unattended Fedora 44 KDE install from the Fedora mirror (`vm/ks.cfg.in`), users `uatparent` (wheel) and `uatstudent` (no sudo) with random passwords, the same packages and `/opt/sp-kde` as `setup-vm.sh`, results folder with `CHECKLIST.md`. Default btrfs layout on purpose (fanotify behavior must match the real PC).

```bash
sudo dnf install virt-install libvirt-daemon-kvm qemu-kvm virt-viewer guestfs-tools passt   # once
vm/sp-kde-vm.sh create      # passwords → ~/.local/share/uateacher-spikes/sp-kde/credentials.txt
vm/sp-kde-vm.sh viewer      # log in once as uatstudent (Plasma Wayland), log out
vm/sp-kde-vm.sh snapshot    # sp-kde-clean; skip step 2 below, go to step 3
# … step 3 (probes + checklist), then inside the VM: /opt/sp-kde/collect.sh
vm/sp-kde-vm.sh results     # shuts the VM down, copies results to docs/architecture/spikes/sp-kde-results/
vm/sp-kde-vm.sh restore     # or destroy
```
Root terminal in the VM: virt-viewer → Send key → Ctrl+Alt+F3, log in as `uatparent`, use `sudo` (K07 ends the student's Plasma session, so don't use a terminal inside it for root probes).

### 1b. VM — manual (you, ~45 min)
- Fedora 44 **KDE Plasma** edition ISO; 4 vCPU, 8 GB RAM, 40 GB disk, NAT network; USB passthrough if you want to do C13.
- Install with default partitioning; create your own admin user as usual.
- Copy this folder into the VM (e.g. `git clone` the repository, or a shared folder).

### 2. Prepare (root, ~10 min)

```bash
sudo ./setup-vm.sh          # users uatparent (admin) + uatstudent (no sudo), chromium, docker, nftables; copies to /opt/sp-kde
```

Log in once as `uatstudent` in Plasma, log out, and **take a snapshot** (`sp-kde-clean`).

### 3. Run the probes (~3 h together with the checklist)
Log in as `uatstudent` in Plasma. Keep a root terminal available (Ctrl+Alt+F3 as your admin user, or `ssh` from the host, or a second VM console). Results go to `/var/tmp/sp-kde-results/`.

```bash
# as the student, in Konsole inside Plasma
/opt/sp-kde/probes/k01_polkit_audit.sh
/opt/sp-kde/probes/k06_browsers_flatpak.sh          # add --try-install to test a Firefox Flatpak install
/opt/sp-kde/probes/k12_kwin.sh

# as root (while the student stays logged in)
sudo python3 -I /opt/sp-kde/probes/k02_process_events.py --seconds 60   # open/close apps as the student meanwhile
sudo /opt/sp-kde/probes/k03_exec_block.sh
sudo /opt/sp-kde/probes/k05_chromium_policy.sh --keep                  # then CHECKLIST C5, then delete the policy file
sudo /opt/sp-kde/probes/k09_nft_docker.sh
sudo /opt/sp-kde/probes/k10_hidepid.sh
sudo /opt/sp-kde/probes/k11_sessions.sh
sudo /opt/sp-kde/probes/k07_lock.sh session
sudo /opt/sp-kde/probes/k07_lock.sh gate-on   # test logins (C7), then:
sudo /opt/sp-kde/probes/k07_lock.sh gate-off

# last, because it changes the student's login (C3):
sudo /opt/sp-kde/probes/k03b_selinux_user_u.sh apply    # student logs in again, runs the two lines in the script header
sudo /opt/sp-kde/probes/k03b_selinux_user_u.sh revert
```

Fill in `CHECKLIST.md` (copy it to `/var/tmp/sp-kde-results/CHECKLIST.md`) as you go.

### 4. Send results

```bash
/opt/sp-kde/collect.sh      # -> /var/tmp/sp-kde-results/SUMMARY.md
```

Copy `SUMMARY.md` out of the VM and give it to Claude (or put it in `docs/architecture/spikes/`). It contains only VM test users, pids, paths and versions. Then restore the snapshot.

## What happens next
I write `docs/architecture/spikes/SP-KDE.md` from the results: which mechanism the agent uses for detection, blocking, browser control and locking, the firewall rule shape, required polkit/SELinux/mount hardening for `uateacher-setup` (S-19.8), and the updated bypass checklist (S-17.10). Then ARCH-10.

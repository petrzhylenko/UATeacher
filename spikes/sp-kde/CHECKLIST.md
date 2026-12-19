## SP-KDE manual checklist

Copy to `/var/tmp/sp-kde-results/CHECKLIST.md` and fill in the answers in place (`collect.sh` includes it).
Write what you saw, briefly; "?" is fine if you couldn't test it.

| # | Check | How | Result |
|---|---|---|---|
| C1 | Password dialogs for the student | As the student: System Settings → Date & Time → change the time; Discover → install an app; menu → Shut down / Suspend. Which password is asked (student's own or admin)? Can the student suspend or power off? | |
| C2 | Student account basics | `id` shows no `wheel`, no `docker`. `sudo -l` refuses. | |
| C3 | SELinux `user_u` (after `k03b apply`, fresh student login) | Does Plasma start normally? Chromium, Dolphin, Konsole, audio, microphone? Paste the two exec_matrix rows into K03b.md. Anything broken? | |
| C5 | Chromium policies in a normal window (after `k05 --keep`) | `chrome://policy` lists the policies as "Mandatory/Machine"? Incognito disabled? DevTools (F12) disabled? Guest/add person hidden? Now edit the policy file to also allow `localhost`: how long until an **open** Chromium applies it (seconds / needs restart)? | |
| C6 | Firefox Flatpak (if `k06 --try-install` worked) | `flatpak run org.mozilla.firefox` while `fanotify_gate.py` runs (as root: `python3 -I probes/fanotify_gate.py --uid $(id -u uatstudent) --seconds 120 /home /tmp /dev/shm`). Blocked? What does the student see? | |
| C7 | Lock approaches | (a) `k07 session`: KDE locker — student unlocks with own password? Unsaved KWrite text after terminate-session: lost? (b) `k07 gate-on`: student login at SDDM denied? On Ctrl+Alt+F3 denied? Parent login works? Message shown to the student? (c) `k12` UAT-LOCK window: can the student escape with Alt+Tab, Meta, Alt+Space (KRunner), Alt+F4, Ctrl+Alt+Del, Ctrl+Alt+F3, System Monitor → kill? | |
| C8 | Clock and suspend | As the student run `python3 -c "import time;print(time.monotonic(), time.clock_gettime(time.CLOCK_BOOTTIME))"`, suspend for ~2 min (if allowed), wake, run again. Which clock advanced by the suspend time? | |
| C9 | Firewall rule durability | Load the winning K09 variant, `systemctl restart docker`, reboot: do the rules survive and still block the student? (`nft list ruleset`) | |
| C10 | hidepid side effects (during `k10`) | System Monitor, KRunner, Dolphin, Chromium, screen lock/unlock, Bluetooth/audio applets: anything broken? | |
| C11 | Console session | Student logs in on Ctrl+Alt+F3 while also in Plasma: listed by `loginctl`? Can run programs there that the agent would need to see? | |
| C12 | Root loads the KWin script into the student session | As root: the busctl `--machine=uatstudent@.host` command printed at the end of K12. Works? | |
| C13 | USB drive | As the student, plug in a USB stick (VM USB passthrough) with a copied binary: mounted automatically? Binary runs? Does it run while the fanotify gate is active (gate marks only existing mounts!)? | |
| C14 | Other login sessions | SDDM session menu: which sessions are offered (Plasma Wayland, X11, others)? | |
| C15 | Your impression | Which lock approach would you accept as a parent? Anything the student could do that we haven't covered? | |

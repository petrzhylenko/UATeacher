#!/usr/bin/env python3
"""K02 — Process visibility for the agent (S-17.3): netlink proc connector events, /proc scan cost, cgroup scopes.

Run as root while the student is logged in to Plasma with a few apps open:
  sudo python3 -I /opt/sp-kde/probes/k02_process_events.py [--seconds 60]
During the listening time, as the student: open/close apps (Dolphin, Konsole, Chromium, a game if any).
"""
import argparse, os, pwd, select, socket, struct, subprocess, sys, time
from pathlib import Path

RESULTS = Path(os.environ.get("UAT_KDE_RESULTS", "/var/tmp/sp-kde-results"))
STUDENT = os.environ.get("UAT_STUDENT", "uatstudent")
NETLINK_CONNECTOR, CN_IDX_PROC, CN_VAL_PROC = 11, 1, 1
PROC_CN_MCAST_LISTEN, PROC_EVENT_EXEC = 1, 0x00000002


def proc_listen_socket():
    s = socket.socket(socket.AF_NETLINK, socket.SOCK_DGRAM, NETLINK_CONNECTOR)
    s.bind((0, CN_IDX_PROC))
    op = struct.pack("=I", PROC_CN_MCAST_LISTEN)
    cn = struct.pack("=IIIIHH", CN_IDX_PROC, CN_VAL_PROC, 0, 0, len(op), 0) + op
    s.send(struct.pack("=IHHII", 16 + len(cn), 3, 0, 0, 0) + cn)  # NLMSG_DONE
    return s


def parse_events(data):
    """Yield (what, pid) for each proc event in a netlink datagram."""
    off = 0
    while off + 16 <= len(data):
        nl_len = struct.unpack_from("=I", data, off)[0]
        if nl_len < 16:
            break
        ev = off + 16 + 20  # nlmsghdr + cn_msg
        if ev + 16 <= off + nl_len:
            what, _cpu, _ts = struct.unpack_from("=IIQ", data, ev)
            if what == PROC_EVENT_EXEC:
                pid, _tgid = struct.unpack_from("=II", data, ev + 16)
                yield what, pid
        off += (nl_len + 3) & ~3


def proc_info(pid):
    try:
        uid = int(next(l for l in open(f"/proc/{pid}/status") if l.startswith("Uid:")).split()[1])
        exe = os.readlink(f"/proc/{pid}/exe")
        cmd = open(f"/proc/{pid}/cmdline", "rb").read().replace(b"\0", b" ").decode(errors="replace").strip()
        cg = open(f"/proc/{pid}/cgroup").read().strip().split("::")[-1]
        return uid, exe, cmd, cg
    except (OSError, StopIteration):
        return None


def scan_all():
    out = []
    for d in os.listdir("/proc"):
        if d.isdigit():
            info = proc_info(int(d))
            if info:
                out.append((int(d), *info))
    return out


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--seconds", type=int, default=60)
    args = ap.parse_args()
    if os.geteuid() != 0:
        sys.exit("Run as root.")
    if subprocess.run(["systemd-detect-virt", "-q"]).returncode != 0 and os.environ.get("UAT_I_KNOW_THIS_IS_NOT_A_VM") != "yes":
        sys.exit("Refusing: not a VM.")
    suid = pwd.getpwnam(STUDENT).pw_uid
    RESULTS.mkdir(parents=True, exist_ok=True)
    L = ["## K02 — process events, /proc scan, cgroups", ""]

    # 1. /proc scan cost
    t0 = time.perf_counter(); cpu0 = time.process_time()
    for _ in range(20):
        procs = scan_all()
    scan_ms = (time.perf_counter() - t0) / 20 * 1000
    cpu_ms = (time.process_time() - cpu0) / 20 * 1000
    L += [f"- Full /proc scan: {len(procs)} processes, {scan_ms:.1f} ms wall, {cpu_ms:.1f} ms CPU per scan (Python; Rust will be faster).", ""]

    # 2. Student processes and their cgroup scopes
    sp = [p for p in procs if p[1] == suid]
    L += [f"Student processes now: {len(sp)}. Cgroup of each distinct executable:", "",
          "| exe | cgroup (scope) |", "|---|---|"]
    seen = set()
    for pid, uid, exe, cmd, cg in sorted(sp, key=lambda p: p[2]):
        if exe in seen:
            continue
        seen.add(exe)
        L.append(f"| `{exe}` | `{cg}` |")
    L.append("")

    # 3. Exec events
    print(f"Listening for exec events for {args.seconds}s — open and close apps as {STUDENT} now.")
    s = proc_listen_socket()
    events, missed = [], 0
    end = time.monotonic() + args.seconds
    while time.monotonic() < end:
        r, _, _ = select.select([s], [], [], 0.5)
        if not r:
            continue
        data = s.recv(65536)
        t = time.monotonic()
        for _what, pid in parse_events(data):
            info = proc_info(pid)
            if info is None:
                missed += 1
                continue
            if info[0] == suid:
                events.append((t, pid, info[1], info[3]))
    L += [f"Exec events by the student: {len(events)}; events where the process was already gone before we read /proc: {missed}.", "",
          "| exe | cgroup at exec |", "|---|---|"]
    seen = set()
    for _t, _pid, exe, cg in events:
        if (exe, cg.split("/")[-1][:40]) in seen:
            continue
        seen.add((exe, cg.split("/")[-1][:40]))
        L.append(f"| `{exe}` | `{cg}` |")
        if len(seen) > 40:
            break
    L += ["", "Questions for the findings: does each app get its own `app-*.scope` with a stable app id (desktop file name)? "
          "Do Flatpak apps show `app-flatpak-<id>-*.scope`? Are short-lived processes missed?", ""]
    out = RESULTS / "K02.md"
    out.write_text("\n".join(L) + "\n", encoding="utf-8")
    print(f"Written: {out}")


if __name__ == "__main__":
    main()

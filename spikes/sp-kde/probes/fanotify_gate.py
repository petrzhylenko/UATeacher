#!/usr/bin/env python3
"""fanotify exec gate (used by K03): deny execve() of files on the given mounts for one UID.

  sudo python3 -I fanotify_gate.py --uid 1001 --seconds 60 /home /tmp /dev/shm

Uses FAN_OPEN_EXEC_PERM with mount marks. If this process dies, the kernel allows pending events.
"""
import argparse, ctypes, os, select, struct, sys, time

FAN_CLOEXEC, FAN_CLASS_CONTENT = 0x1, 0x4
FAN_MARK_ADD, FAN_MARK_MOUNT = 0x1, 0x0
FAN_OPEN_EXEC_PERM = 0x00040000
FAN_ALLOW, FAN_DENY = 0x01, 0x02
AT_FDCWD = -100
META = struct.Struct("=IBBHQii")  # event_len, vers, reserved, metadata_len, mask, fd, pid
RESP = struct.Struct("=iI")


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--uid", type=int, required=True)
    ap.add_argument("--seconds", type=int, default=60)
    ap.add_argument("--log", default="")
    ap.add_argument("mounts", nargs="+")
    a = ap.parse_args()
    libc = ctypes.CDLL(None, use_errno=True)
    libc.fanotify_mark.argtypes = [ctypes.c_int, ctypes.c_uint, ctypes.c_uint64, ctypes.c_int, ctypes.c_char_p]
    fd = libc.fanotify_init(FAN_CLASS_CONTENT | FAN_CLOEXEC, os.O_RDONLY | getattr(os, "O_LARGEFILE", 0))
    if fd < 0:
        sys.exit(f"fanotify_init failed: {os.strerror(ctypes.get_errno())}")
    for m in a.mounts:
        if libc.fanotify_mark(fd, FAN_MARK_ADD | FAN_MARK_MOUNT, FAN_OPEN_EXEC_PERM, AT_FDCWD, m.encode()) < 0:
            sys.exit(f"fanotify_mark {m} failed: {os.strerror(ctypes.get_errno())}")
    log = open(a.log, "a") if a.log else sys.stdout
    allowed = denied = 0
    lat = []
    end = time.monotonic() + a.seconds
    print(f"gate ready on {a.mounts} for uid {a.uid}", flush=True)
    while time.monotonic() < end:
        r, _, _ = select.select([fd], [], [], 0.5)
        if not r:
            continue
        buf = os.read(fd, 4096)
        off = 0
        while off + META.size <= len(buf):
            ev_len, _v, _r, _ml, mask, efd, pid = META.unpack_from(buf, off)
            t0 = time.perf_counter()
            try:
                path = os.readlink(f"/proc/self/fd/{efd}")
            except OSError:
                path = "?"
            try:
                uid = int(next(l for l in open(f"/proc/{pid}/status") if l.startswith("Uid:")).split()[1])
            except (OSError, StopIteration):
                uid = -1
            verdict = FAN_DENY if uid == a.uid else FAN_ALLOW
            os.write(fd, RESP.pack(efd, verdict))
            os.close(efd)
            lat.append((time.perf_counter() - t0) * 1e6)
            if verdict == FAN_DENY:
                denied += 1
                print(f"DENY uid={uid} pid={pid} {path}", file=log, flush=True)
            else:
                allowed += 1
            off += ev_len
    lat.sort()
    p50 = lat[len(lat) // 2] if lat else 0
    print(f"SUMMARY allowed={allowed} denied={denied} decision_us_p50={p50:.0f}", file=log, flush=True)


if __name__ == "__main__":
    main()

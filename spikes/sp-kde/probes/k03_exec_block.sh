#!/usr/bin/env bash
# K03 — Can the agent stop unknown executables (TS8, D-35)? Compares:
#   none (baseline) · kill-after-exec race · fanotify exec gate · noexec mount · (SELinux user_u: see k03b)
# Run as root:  sudo /opt/sp-kde/probes/k03_exec_block.sh
source "$(dirname "$0")/lib.sh"
require_vm; require_root
start_md K03 "blocking unknown executables"
P=$SPIKE_DIR/probes
SUID=$(id -u "$STUDENT")
HDIR=/home/$STUDENT/uat-exec-test
as_student mkdir -p "$HDIR"

md "Columns: direct exec of a copied binary · direct exec of a script · \`sh script\` · \`python3 script\` · \`ld.so binary\` (loader trick)."
md ""
md "| Method | binary | ./script | sh script | python3 script | ld.so binary |"
md "|---|---|---|---|---|---|"

echo "== baseline"
md "$(as_student bash "$P/exec_matrix.sh" "$HDIR" "none, ~/ (baseline)")"
md "$(as_student bash "$P/exec_matrix.sh" /tmp/uat-exec-test "none, /tmp")"
md "$(as_student bash "$P/exec_matrix.sh" /dev/shm/uat-exec-test "none, /dev/shm")"

echo "== fanotify gate"
LOG=$(mktemp); python3 -I "$P/fanotify_gate.py" --uid "$SUID" --seconds 25 --log "$LOG" /home /tmp /dev/shm &
GATE=$!; sleep 2
md "$(as_student bash "$P/exec_matrix.sh" "$HDIR" "fanotify gate, ~/")"
md "$(as_student bash "$P/exec_matrix.sh" /tmp/uat-exec-test "fanotify gate, /tmp")"
# The student's normal tools from /usr must still work under the gate:
usr_ok=$(as_student /usr/bin/true && echo yes || echo NO)
wait $GATE
FAN_SUMMARY=$(grep SUMMARY "$LOG"); rm -f "$LOG"

echo "== noexec mount"
NX=/home/$STUDENT/uat-noexec; mkdir -p "$NX"
mount -t tmpfs -o noexec,nosuid,nodev,size=16m,uid=$SUID tmpfs "$NX"
md "$(as_student bash "$P/exec_matrix.sh" "$NX" "noexec tmpfs in ~/")"
umount "$NX"; rmdir "$NX"

echo "== kill-after-exec race (netlink proc connector + SIGKILL)"
RACE=$(python3 -I - "$SUID" "$HDIR" "$STUDENT" <<'PY'
import os, signal, socket, struct, subprocess, sys, threading, time
suid, hdir, student = int(sys.argv[1]), sys.argv[2], sys.argv[3]
s = socket.socket(socket.AF_NETLINK, socket.SOCK_DGRAM, 11); s.bind((0, 1))
op = struct.pack("=I", 1); cn = struct.pack("=IIIIHH", 1, 1, 0, 0, len(op), 0) + op
s.send(struct.pack("=IHHII", 16 + len(cn), 3, 0, 0, 0) + cn)
stop = False; kills = 0
def killer():
    global kills
    while not stop:
        data = s.recv(65536); off = 0
        while off + 16 <= len(data):
            n = struct.unpack_from("=I", data, off)[0]; ev = off + 36
            what = struct.unpack_from("=I", data, ev)[0]
            if what == 2:
                pid = struct.unpack_from("=I", data, ev + 16)[0]
                try:
                    if os.readlink(f"/proc/{pid}/exe").startswith(hdir):
                        os.kill(pid, signal.SIGKILL); kills += 1
                except OSError:
                    pass
            off += (n + 3) & ~3
threading.Thread(target=killer, daemon=True).start(); time.sleep(0.5)
ran = 0; N = 30
for i in range(N):
    m = f"/var/tmp/uat-race-{i}"
    subprocess.run(["runuser", "-u", student, "--", f"{hdir}/game", m], capture_output=True)
    if os.path.exists(m): ran += 1; os.remove(m)
stop = True
print(f"{ran}/{N} launches completed their first action before SIGKILL ({kills} kills)")
PY
)
md ""
md "- **fanotify gate:** $FAN_SUMMARY; student's /usr tools still run under the gate: $usr_ok"
md "- **kill-after-exec race:** $RACE"
md ""
md "Reading the table: 'ran' in the interpreter and ld.so columns shows what a gate on execve() alone cannot stop. noexec also blocks the ld.so trick (mmap PROT_EXEC) but not interpreters. See K03b for SELinux \`user_u\` + \`user_exec_content=off\`."
rm -rf "$HDIR" /tmp/uat-exec-test /dev/shm/uat-exec-test
echo "Written: $OUT"

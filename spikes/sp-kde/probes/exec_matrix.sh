#!/usr/bin/env bash
# Exec test matrix, run AS THE STUDENT: exec_matrix.sh <dir> <method-label>
# Prints one markdown table row: for each way of starting code from <dir>, did it run?
set -u
dir=$1; label=$2
mkdir -p "$dir" 2>/dev/null
cp /usr/bin/touch "$dir/game" 2>/dev/null && chmod 755 "$dir/game"
printf '#!/bin/sh\ntouch "$1"\n' > "$dir/s.sh"; chmod 755 "$dir/s.sh"
printf 'import sys\nopen(sys.argv[1], "w").close()\n' > "$dir/s.py"
m=$(mktemp -d /var/tmp/uatm.XXXX)
ran() { rm -f "$m/x"; "$@" "$m/x" >/dev/null 2>&1; [[ -e $m/x ]] && echo "**ran**" || echo "blocked"; }
ld=$(ls /lib64/ld-linux-x86-64.so.2 2>/dev/null || echo /lib/ld-linux-aarch64.so.1)
row="| $label | $(ran "$dir/game") | $(ran "$dir/s.sh") | $(ran sh "$dir/s.sh") | $(ran python3 "$dir/s.py") | $(ran "$ld" "$dir/game") |"
rm -rf "$m"
echo "$row"

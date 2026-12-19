#!/usr/bin/env bash
# K09 — Do nftables skuid rules block the student from local service ports, including Docker-published
# ports (D-25, D-27, TS2, TS3)? Run as root: sudo /opt/sp-kde/probes/k09_nft_docker.sh
source "$(dirname "$0")/lib.sh"
require_vm; require_root
start_md K09 "nftables skuid vs Docker-published ports"
md "- Docker: \`$(docker version --format '{{.Server.Version}}' 2>/dev/null)\`; firewall backend: \`$(docker info --format '{{.FirewallBackend}}' 2>/dev/null || echo unknown)\`; userland-proxy processes: see below"
md "- Student in docker group: $(id -nG "$STUDENT" | grep -qw docker && echo '**YES**' || echo no); docker socket: \`$(stat -c '%U:%G %a' /var/run/docker.sock)\`; student can use docker: $(as_student docker ps &>/dev/null && echo '**YES**' || echo no)"

docker rm -f uat-k09 &>/dev/null
docker run -d --name uat-k09 -p 127.0.0.1:15432:8000 docker.io/library/python:3.13-alpine python -m http.server 8000 >/dev/null \
  || { md "Could not start the test container (network?)."; exit 1; }
python3 -m http.server 18081 --bind 127.0.0.1 >/dev/null 2>&1 & HOSTSRV=$!
sleep 3
md "- docker-proxy listening: \`$(ss -ltnp 2>/dev/null | grep -c docker-proxy)\` sockets"

probe() {  # probe <label>
  local s1 s2 p1 p2
  s1=$(as_student curl -s -m 3 -o /dev/null -w '%{http_code}' http://127.0.0.1:18081/ || true)
  s2=$(as_student curl -s -m 3 -o /dev/null -w '%{http_code}' http://127.0.0.1:15432/ || true)
  p1=$(as_parent curl -s -m 3 -o /dev/null -w '%{http_code}' http://127.0.0.1:18081/ || true)
  p2=$(as_parent curl -s -m 3 -o /dev/null -w '%{http_code}' http://127.0.0.1:15432/ || true)
  md "| $1 | ${s1:-000} | ${s2:-000} | ${p1:-000} | ${p2:-000} |"
}
md ""; md "HTTP status (000 = refused/blocked):"; md ""
md "| Rule variant | student → host 18081 | student → docker 15432 | parent → 18081 | parent → 15432 |"
md "|---|---|---|---|---|"
probe "no rules"
nft_try() {  # nft_try <label> <match>
  nft delete table inet uat_k09 2>/dev/null
  if nft -f - <<NFT 2>"$RESULTS/k09-nft.err"
table inet uat_k09 {
  chain out {
    type filter hook output priority filter; policy accept;
    $2
  }
}
NFT
  then probe "$1"; else md "| $1 | nft error: $(tr '\n' ' ' < "$RESULTS/k09-nft.err") | | | |"; fi
}
nft_try "A: meta skuid + tcp dport" "meta skuid \"$STUDENT\" tcp dport { 18081, 15432 } counter reject with tcp reset"
nft_try "B: meta skuid + ct original proto-dst" "meta l4proto tcp meta skuid \"$STUDENT\" ct original proto-dst { 18081, 15432 } counter reject with tcp reset"
nft delete table inet uat_k09 2>/dev/null
# Variant D uses an earlier hook priority than Docker's DNAT (-100):
if nft -f - <<NFT 2>/dev/null
table inet uat_k09 {
  chain out {
    type filter hook output priority -150; policy accept;
    meta skuid "$STUDENT" tcp dport { 18081, 15432 } counter reject with tcp reset
  }
}
NFT
then probe "D: skuid + tcp dport at priority -150 (before DNAT)"; fi
nft delete table inet uat_k09 2>/dev/null
md ""
md "- After \`systemctl restart docker\`, do the rules survive and still apply? Rerun with the winning variant (CHECKLIST C9)."
kill $HOSTSRV; docker rm -f uat-k09 >/dev/null; rm -f "$RESULTS/k09-nft.err"
echo "Written: $OUT"

#!/usr/bin/env bash
# Collect all probe results into one SUMMARY.md (no personal data: VM test users only).
source "$(dirname "$0")/probes/lib.sh"
S=$RESULTS/SUMMARY.md
{
  echo "# SP-KDE results"
  echo
  echo "- OS: $(. /etc/os-release; echo "$PRETTY_NAME") · kernel $(uname -r) · virt $(systemd-detect-virt)"
  echo "- Plasma: $(plasmashell --version 2>/dev/null || echo '?') · SELinux: $(getenforce 2>/dev/null) · nft: $(nft --version 2>/dev/null)"
  echo
  for f in "$RESULTS"/K*.md; do cat "$f"; echo; done
  [[ -f $RESULTS/CHECKLIST.md ]] && cat "$RESULTS/CHECKLIST.md"
} > "$S"
echo "Written: $S  — copy it out of the VM and send it to Claude (or put it in the repo under docs/architecture/spikes/)."

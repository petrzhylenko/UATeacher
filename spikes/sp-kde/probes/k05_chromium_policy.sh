#!/usr/bin/env bash
# K05 — Root-owned Chromium managed policy (S-17.6, TS9, TS10). Offline test with a local web server:
#   allowed host 127.0.0.1, blocked host localhost (same server, different host name).
# Run as root:  sudo /opt/sp-kde/probes/k05_chromium_policy.sh [--keep]
source "$(dirname "$0")/lib.sh"
require_vm; require_root
start_md K05 "Chromium managed policies"
CHROME=$(command -v chromium-browser || command -v chromium || true)
[[ -n $CHROME ]] || { md "Chromium not installed."; exit 1; }
POL=/etc/chromium/policies/managed/uateacher-k05.json
md "Chromium: \`$($CHROME --version 2>/dev/null)\` · policy file: \`$POL\`"; md ""

mkdir -p "$(dirname "$POL")"
cat > "$POL" <<'JSON'
{
  "URLBlocklist": ["*"],
  "URLAllowlist": ["127.0.0.1"],
  "IncognitoModeAvailability": 1,
  "BrowserGuestModeEnabled": false,
  "BrowserAddPersonEnabled": false,
  "DeveloperToolsAvailability": 2,
  "ExtensionInstallBlocklist": ["*"],
  "DnsOverHttpsMode": "off",
  "ProxySettings": {"ProxyMode": "direct"},
  "DownloadRestrictions": 3,
  "AllowFileSelectionDialogs": true,
  "PasswordManagerEnabled": false
}
JSON
chmod 644 "$POL"
md "- Policy perms: \`$(stat -c '%U:%G %a' "$POL")\`; student can write it: $(as_student test -w "$POL" && echo '**YES**' || echo no); can write the dir: $(as_student test -w "$(dirname "$POL")" && echo '**YES**' || echo no)"

WEB=$(mktemp -d); echo "<html><body>UAT-OK</body></html>" > "$WEB/index.html"
python3 -m http.server 18090 --bind 127.0.0.1 --directory "$WEB" >/dev/null 2>&1 & SRV=$!; sleep 1

fetch() {  # fetch <label> <url> [extra chromium args...]
  local label=$1 url=$2; shift 2
  local prof; prof=$(as_student mktemp -d)
  local dom; dom=$(as_student timeout 40 "$CHROME" --headless=new --disable-gpu --no-first-run --user-data-dir="$prof" "$@" --dump-dom "$url" 2>/dev/null)
  as_student rm -rf "$prof"
  local res
  if grep -q "UAT-OK" <<<"$dom"; then res="page loaded"; elif grep -qi "BLOCKED_BY_ADMINISTRATOR\|blocked" <<<"$dom"; then res="blocked by policy"; else res="inconclusive (check manually, CHECKLIST C5)"; fi
  md "| $label | \`$url\` | $res |"
}
md ""; md "| Case | URL | Result |"; md "|---|---|---|"
fetch "allowed host" "http://127.0.0.1:18090/"
fetch "blocked host" "http://localhost:18090/"
fetch "blocked host, --incognito" "http://localhost:18090/" --incognito
fetch "blocked host, --proxy-server" "http://localhost:18090/" --proxy-server=http://127.0.0.1:9
fetch "blocked host, --disable-extensions --no-default-browser-check" "http://localhost:18090/" --disable-extensions
fetch "file:// URL" "file:///etc/hostname"
kill $SRV; rm -rf "$WEB"
md ""
md "Headless mode may not show every policy effect; CHECKLIST C5 covers chrome://policy, incognito, DevTools, guest mode and policy reload time in a normal window."
if [[ ${1:-} != --keep ]]; then rm -f "$POL"; md "Policy removed after the test (use --keep for the manual checks)."; fi
echo "Written: $OUT"

#!/usr/bin/env bash
# Generates development credentials once (never committed: see .gitignore).
set -euo pipefail
DIR=$(cd "$(dirname "$0")" && pwd)
ENV=$DIR/.env
pw() { python3 -c 'import secrets; print(secrets.token_urlsafe(18))'; }
key() { python3 -c 'import base64, secrets; print(base64.b64encode(secrets.token_bytes(32)).decode())'; }
# Login secrets (E-02): added to an existing .env when missing, never overwritten.
add_login_secrets() {
  grep -q '^UAT_TOTP_KEY=' "$ENV" || echo "UAT_TOTP_KEY=$(key)" >> "$ENV"
  grep -q '^UAT_DEV_PARENT_PASSWORD=' "$ENV" || echo "UAT_DEV_PARENT_PASSWORD=$(pw)" >> "$ENV"
  # pgAdmin (deploy/dev/compose.tools.yaml)
  grep -q '^UAT_PGADMIN_EMAIL=' "$ENV" || echo "UAT_PGADMIN_EMAIL=admin@uateacher.local" >> "$ENV"
  grep -q '^UAT_PGADMIN_PASSWORD=' "$ENV" || echo "UAT_PGADMIN_PASSWORD=$(pw)" >> "$ENV"
}
if [[ -f $ENV ]]; then
  add_login_secrets
  echo "$ENV exists; login and tool secrets added if they were missing (delete the file to regenerate everything)."
  exit 0
fi
mkdir -p "$DIR/.secrets"; chmod 700 "$DIR/.secrets"
S3_KEY=uatdev; S3_SECRET=$(pw)
cat > "$DIR/.secrets/s3.json" <<J
{"identities":[{"name":"uateacher","credentials":[{"accessKey":"$S3_KEY","secretKey":"$S3_SECRET"}],"actions":["Admin","Read","Write","List","Tagging"]}]}
J
umask 077
cat > "$ENV" <<E
UAT_DB_PASSWORD=$(pw)
UAT_MONGO_PASSWORD=$(pw)
UAT_RABBIT_PASSWORD=$(pw)
UAT_S3_ACCESS_KEY=$S3_KEY
UAT_S3_SECRET_KEY=$S3_SECRET
UAT_S3_CONFIG=$DIR/.secrets/s3.json
E
add_login_secrets
echo "Written $ENV and $DIR/.secrets/s3.json"

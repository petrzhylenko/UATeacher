#!/usr/bin/env bash
# Generates development credentials once (never committed: see .gitignore).
set -euo pipefail
DIR=$(cd "$(dirname "$0")" && pwd)
ENV=$DIR/.env
[[ -f $ENV ]] && { echo "$ENV exists; delete it to regenerate."; exit 0; }
pw() { python3 -c 'import secrets; print(secrets.token_urlsafe(18))'; }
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
echo "Written $ENV and $DIR/.secrets/s3.json"

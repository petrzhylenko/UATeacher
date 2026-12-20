# Local development stores

```bash
deploy/dev/init-secrets.sh          # once: random dev passwords -> deploy/dev/.env and .secrets/s3.json (git-ignored)
docker compose --env-file deploy/dev/.env -f deploy/stores/compose.yaml up -d --wait
cd backend && ./gradlew :app:bootRun --args='--spring.profiles.active=dev'
cd web && npm install && npm run dev    # http://127.0.0.1:5173 (proxies /api to the backend on 8081)
```

The backend reads the same `.env` values (`UAT_*`) from the environment; `bootRun` loads `deploy/dev/.env` automatically.

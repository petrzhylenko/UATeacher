# Local development stores

```bash
deploy/dev/init-secrets.sh          # once: random dev passwords -> deploy/dev/.env and .secrets/s3.json (git-ignored)
docker compose --env-file deploy/dev/.env -f deploy/stores/compose.yaml up -d --wait
cd backend && ./gradlew :app:bootRun --args='--spring.profiles.active=dev'
cd web && npm install && npm run dev    # http://127.0.0.1:5173 (proxies /api to the backend on 8081)
```

The backend reads the same `.env` values (`UAT_*`) from the environment; `bootRun` loads the repo-root `.env` and
`deploy/dev/.env` automatically (both git-ignored).

## Logging in (E-02)

- Parent console: http://127.0.0.1:5173/ — e-mail `parent@uateacher.local`, password `UAT_DEV_PARENT_PASSWORD` from
  `deploy/dev/.env`. The first login sets up an authenticator app (QR code); later logins ask for its code.
- Student app: http://127.0.0.1:5173/student — the username and password set in the onboarding wizard.
- The backend listens on two loopback connectors: 8081 (parent API) and 8080 (student API); the dev proxy sends
  `/api/student` to 8080 and the rest to 8081.
- To skip the parent login while developing: `--uat.auth.mode=DEV_STUB` (dev profile only).
- Run `deploy/dev/init-secrets.sh` again after pulling this change: it adds `UAT_TOTP_KEY` and
  `UAT_DEV_PARENT_PASSWORD` to an existing `.env`.

## Telegram bot (E-18)

- Put the bot token from @BotFather in a git-ignored `.env` (repo root or `deploy/dev/`): `TELEGRAM_BOT_TOKEN=...`;
  optionally `TELEGRAM_BOT_USERNAME=...` (without `@`) so the console can name the bot. The dev profile then polls the
  bot (`uat.telegram.mode: bot`, outbound long polling only); set `UAT_TELEGRAM_MODE=off` to run without it.
- Console → «Telegram» → «Отримати код для підключення», then send the code to the bot in a private chat.
- Notifications are sent every 5 seconds; the daily report goes out at 20:00 in the household's time zone
  (`uat.reports.daily-hour`). Tests always use the in-memory fake (`uat.telegram.mode: fake`).

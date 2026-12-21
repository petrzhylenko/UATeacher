# UATeacher

An AI tutor that follows the Ukrainian school curriculum (НУШ). Parents upload official programs and textbooks;
the system extracts learning outcomes and lessons for review, builds the curriculum graph and, later, teaches and
checks the student.

| Path | What |
|---|---|
| `backend/` | Java 25 / Spring Boot 4 multi-module backend (see `CLAUDE.md` for the layout) |
| `web/` | React parent console (Ukrainian UI) |
| `contracts/` | JSON schemas shared between processes and with the model |
| `agent/` | the desktop agent (planned) |
| `deploy/` | local stores (Postgres, MongoDB, RabbitMQ, SeaweedFS) and dev setup |
| `docs/architecture/` | requirements, domain model, ERD, API, events, security, testing, decisions log |

## Quick start

```bash
deploy/dev/init-secrets.sh
docker compose --env-file deploy/dev/.env -f deploy/stores/compose.yaml up -d --wait
(cd backend && ./gradlew :app:bootRun --args='--spring.profiles.active=dev')
(cd web && npm install && npm run dev)      # http://127.0.0.1:5173
./check                                      # all tests and linters
```

No real student data, textbooks or model outputs are ever committed (D-58).

# UATeacher — notes for Claude Code

AI tutor for Ukrainian school curricula: parent console (web) + Java backend; a Rust desktop agent comes later.
Architecture documents are in `docs/architecture/` (start with `00a-decisions-log.md`); change them only as
proposals or decisions-log entries.

## Commands

```bash
./check            # the quality gate: backend gradle check (incl. Testcontainers ITs), contracts, web
./check --fast     # without the integration tests
cd backend && ./gradlew spotlessApply     # format (palantir) before committing
cd backend && ./gradlew :app:test -PrealDocs --tests '*RealDocumentsParsingTest'   # parent's real PDFs, local only
```

Local stack: `deploy/dev/README.md` (stores in Docker, `:app:bootRun --args='--spring.profiles.active=dev'`, `web: npm run dev`).

## Backend layout (D-91…D-99)

Multi-module Gradle, package by layer; base package `ua.uateacher.<module>` (`app` is `ua.uateacher`):

| Module | Holds |
|---|---|
| `common` | enums, value objects, `ErrorCode`/`ExceptionUtils`, `RequestContext` (ScopedValue), utils |
| `contract` | generated from `contracts/openapi/parent-api.yaml`: API DTO records (`contract.model`) and Spring API interfaces (`contract.api`) |
| `persistence` | `jpa.entity`, `jpa.repository`, `jpa.converter` (Postgres, Flyway migrations per schema); `mongo.document`, `mongo.repository` |
| `integration` | LLM providers (`ClaudeProvider`, `FakeLlmProvider`), PDF parsing, S3 |
| `messaging` | RabbitMQ topology, outbox, producer classes |
| `service` | interfaces in `service`, `XxxServiceImpl` in `service.impl`, validators in `service.validation`, MapStruct mappers |
| `api` | thin REST controllers implementing `contract.api` interfaces, `@RabbitListener` classes, MCP tools, filters, problem handler |
| `app` | Spring Boot main, configuration, integration tests |

API-first (D-99): change the parent API in `contracts/openapi/parent-api.yaml` first, then implement the regenerated
interface (`./gradlew :contract:openApiGenerate`; web: `npm run gen:api`, git-ignored output). Never hand-write API
DTOs, routes or web API types; every IT response is checked against the YAML (`OpenApiConformance`).

Rules (also enforced by `ArchitectureTest`):
- Controllers implement the generated `contract.api` interface and delegate to service interfaces; no logic, no repositories.
- JPA: writable FK id column + read-only `@ManyToOne(fetch = LAZY) @JoinColumn(insertable = false, updatable = false)`; JPQL first, native SQL only for Postgres features.
- Validation in validator classes; failures through `ExceptionUtils.throwIf/throwException(ErrorCode, ...)`.
- `@Slf4j` everywhere: INFO state changes, DEBUG details, WARN/ERROR with the exception. Never log personal data or secrets.
- `Objects.isNull/nonNull/requireNonNullElse`, `StringUtils.hasText`; Lombok `@UtilityClass` for helper classes.

## Hard constraints

- The repository is public: never commit student data, textbook PDFs, page images, model outputs or secrets.
  Real PDFs live in `backend/app/src/test/resources/docs` (git-ignored); dev secrets in `deploy/dev/.env` (git-ignored).
- Nothing personal reaches an LLM prompt; the student's name never goes to the model.
- Tests use the fake LLM provider; never call a real model from tests.
- UI strings are Ukrainian via i18n keys; problem details are English without personal data.

## Git workflow (GitFlow)

- `main` holds stable releases only (tagged `vX.Y.Z`); `develop` is the integration branch with `X.Y.Z-SNAPSHOT`
  versions. Both are protected: changes only through pull requests, never direct pushes.
- One task — one branch — one PR, however small. Branches: `feature/UATCHR-NNNN-short-description` from and into
  `develop`; `hotfix/...` from and into `main` (then a separate PR into `develop`); `release/X.Y.Z` from `develop`
  into `main`.
- Commits and PR titles follow Conventional Commits with the task key: `type(scope): [UATCHR-NNNN] description`
  (e.g. `feat(planning): [UATCHR-0028] planner first cut`), in English, one logical change per commit.
- PRs start as drafts and use `.github/pull_request_template.md`; they are merged with a merge commit, only by the
  maintainer. Run `./check` before pushing.
- User-visible changes go into `CHANGELOG.md` under Unreleased (Keep a Changelog).
- No scope creep: a bug found along the way is reported, not fixed in the same branch.

# ARCH-04 — Technical Architecture

**Status:** Accepted 2026-12-22 as the working baseline; later changes go in as decisions-log entries
**Depends on:** [ARCH-00](00-requirements-analysis.md), [Decisions log](00a-decisions-log.md), [ARCH-01](01-domain-model.md), [ARCH-02](02-erd.md), [ARCH-03](03-epics.md)
**Next:** ARCH-05 Security & Privacy, ARCH-06 REST API, ARCH-07 Event Contracts, ARCH-08 Testing Strategy, ARCH-09 Prompts & AI Evaluation, ARCH-10 Desktop Agent (all before M0 code, OQ-15)

---

## 1. Scope

This document defines how UATeacher is built and run:
- the **runtime topology** on the student PC (Q-X1, T3): processes, Linux users, ports, sockets;
- **trust zones and security boundaries** between root, services, the student session and the parent;
- the **repository layout**, build, and the local `check` command (OQ-10, OQ-11, OQ-13);
- the **backend internal structure** (module layout, persistence, messaging);
- **contracts** between backend, web app and desktop agent;
- **secrets and keys**, configuration, packaging, install and first start (OQ-18), upgrades, backups, observability and resources;
- what must stay true so the backend can later **move to a home server or VPS**.

It does not define the threat model in detail (ARCH-05), endpoint catalogs (ARCH-06), event payloads (ARCH-07), tests (ARCH-08), prompts (ARCH-09) or the agent internals (ARCH-10).

---

## 2. Main constraints

| # | Constraint | Source |
|---|---|---|
| C1 | Backend, all four stores, the agent and the student's browser run on **one PC**: Fedora 44, KDE Plasma, Wayland, 32 GB+ RAM | Q-X1, Q-D1, O1 |
| C2 | The **student is the main local adversary**. They use a dedicated account with no sudo and must not be able to read or change data, secrets, policies or services | Q-D2, T3, R4 |
| C3 | Spec stack: Java/Spring backend, React web, PostgreSQL + MongoDB + MinIO + RabbitMQ, Rust daemon + Tauri UI | P1 rejected, P4 |
| C4 | "Offline" = no internet. Everything local keeps working; Claude, cloud STT/TTS and Telegram are unavailable | T3 |
| C5 | Solo developer + Claude Code. Few moving parts, one command to build and check | Q-X2, OQ-13 |
| C6 | Later move of the backend to a home server or VPS must not need a redesign | T3 |
| C7 | Ukrainian UI, household timezone `Europe/Kyiv` | Q-P4, X2 |

---

## 3. Runtime topology

### 3.1 Deployment diagram (student PC)

```mermaid
flowchart TB
  subgraph PC["Student PC — Fedora 44 / KDE Plasma / Wayland"]
    subgraph Root["Zone A · root"]
      AGENTD["uateacher-agentd<br/>(Rust, systemd system service)"]
      NFT["nftables rules"]
    end
    subgraph Svc["Zone B · service users"]
      BE["uateacher-backend<br/>(Spring Boot, JVM)<br/>user: uat-backend"]
      DK["Docker Engine<br/>(uateacher-stores.service)"]
      PG[("PostgreSQL")]
      MG[("MongoDB")]
      S3[("MinIO")]
      MQ[("RabbitMQ")]
    end
    subgraph Stu["Zone C · student session (user: student)"]
      CHR["Chromium (managed)<br/>student web app"]
      TRAY["uateacher-tray<br/>(Tauri)"]
    end
    subgraph Adm["Zone D · parent / admin session"]
      ADMB["Browser<br/>parent console"]
    end
  end
  EXT["Claude API · STT/TTS · Telegram<br/>(outbound HTTPS only)"]

  CHR -->|"HTTP 127.0.0.1:8080"| BE
  ADMB -->|"HTTP 127.0.0.1:8081<br/>(parent console; blocked for student UID)"| BE
  AGENTD -->|"mTLS 127.0.0.1:9443<br/>device API (agent is client)"| BE
  TRAY <-->|"Unix socket<br/>SO_PEERCRED"| AGENTD
  BE --> PG & MG & S3 & MQ
  BE -->|outbound| EXT
  AGENTD -.->|enforces| Stu
```

### 3.2 Processes and Linux users

| Process | Runs as | Started by | Listens on | Notes |
|---|---|---|---|---|
| `uateacher-agentd` | `root` | systemd system unit | Unix socket `/run/uateacher/agent.sock` (0660, group `uat-tray`) | Enforcement, policy store, usage tracking, provisioning commands (S-19.8). Detail in ARCH-10 |
| `uateacher-backend` | `uat-backend` (system user, nologin) | systemd system unit, hardened (§9.3) | `127.0.0.1:8080` student web + REST; `127.0.0.1:8081` parent console + parent REST; `127.0.0.1:9443` device API (mTLS) | Serves the SPA too (D-26) |
| PostgreSQL | container (Docker, `userns-remap`) | `uateacher-stores.service` → `docker compose` (D-25) | `127.0.0.1:5432` | |
| MongoDB | container | same | `127.0.0.1:27017` | Auth enabled |
| MinIO | container | same | `127.0.0.1:9000` (API only; console disabled) | Accessed only via the S3 API; status verified in M0 (P6) |
| RabbitMQ | container | same | `127.0.0.1:5672` (management UI off in prod) | |
| Chromium (managed) | `student` | student session | — | Root-owned managed policies (Q-D4) |
| `uateacher-tray` | `student` | autostart in the student session | — | Talks only to agentd. If it is killed, agentd still enforces (fail closed) |
| Parent browser | parent's own Linux session on the student PC (OQ-19) | — | — | Parent console on 8081 only |

All UATeacher system services are grouped in `uateacher.slice` (systemd) with memory limits and a lower `CPUWeight` than the interactive session (§13).

### 3.3 Ports summary

| Port | Bound to | Who may connect | Protection |
|---|---|---|---|
| 8080 | 127.0.0.1 | Any local user; serves the student app and **student** API only | App login, `STUDENT` role, CSRF |
| 8081 | 127.0.0.1 | Parent Linux sessions only; **nftables deny for the student UID** | Parent login with password + TOTP, `PARENT` role, CSRF |
| 9443 | 127.0.0.1 | agentd only | mTLS: client certificate issued at device enrollment |
| 5432, 27017, 9000, 5672 | 127.0.0.1 | `uat-backend` only | Credentials + nftables `skuid` deny for the student UID (D-27) |

There is **no network-facing port** (OQ-19). Parents away from the PC use Telegram. Parent login is accepted only on 8081, student login only on 8080: the student's browser cannot even reach the parent login page.

`http://localhost` counts as a secure context in Chromium, so microphone and camera APIs (M3, M4) work without local TLS on 8080.

---

## 4. Trust zones and security boundaries

| Zone | Contains | Trusted for | Must not be able to |
|---|---|---|---|
| **A · root** | agentd, nftables, setup and provisioning | Enforcement, creating the Linux student user, holding the device private key and the parent TOTP verifier copy | — (fully trusted; a root compromise is out of scope, mitigated by BIOS/GRUB/LUKS, S-19.5) |
| **B · services** | backend, 4 stores | All domain state, policy signing key, API keys | Change device enforcement directly (only via signed policies the agent verifies) |
| **C · student** | Chromium, tray | Using the app with the `STUDENT` role | Read DB files or secrets; connect to store ports; alter policies, grants, usage, audit; stop agentd; mark tasks done (D4, W2) |
| **D · parent** | Parent's own Linux session on the student PC | Parent role in the app; Linux admin (sudo) for install | — |
| **External** | Claude, STT/TTS, Telegram | Processing what we send them (DPA, R7) | Reach any local port (outbound only; Telegram by long polling, D-21) |

**Boundary rules**
1. **B ← C:** the only path from the student zone to services is the student web app on 8080, through authentication and role checks. The parent console port (8081), store ports and the device API port are blocked for the student UID at the firewall, not only by passwords.
2. **A ↔ B:** agentd is always the **client** (D-28). It pulls policies, grants and provisioning commands, and verifies the backend's Ed25519 signature before acting. The backend never opens a connection to agentd, so a compromised web layer cannot push unsigned commands.
3. **C → A:** the tray talks to agentd over a Unix socket. agentd checks the peer UID (`SO_PEERCRED`) and accepts only display and request messages from the student (status, emergency-unlock code entry). It never accepts policy changes from the socket.
4. **Docker:** the Docker daemon runs as root and membership in the `docker` group is root-equivalent. The student account must never be in it (checked by `uateacher-setup` and the bypass checklist, S-17.10). Docker writes its own firewall rules; SP-KDE verifies that the `skuid` rules still apply to loopback traffic to published ports.
5. **Files:** service data under `/var/lib/uateacher/<svc>` (0700, owned by the service UID); secrets under `/etc/uateacher/credentials` (root 0600, handed to services by systemd `LoadCredential=`); agent state under `/var/lib/uateacher-agent` (root 0700). The student's home is not readable by services and vice versa.
6. **Process visibility:** evaluate mounting `/proc` with `hidepid=invisible` (+ an exempt group for agentd/polkit) in SP-KDE, so the student cannot see service command lines. Secrets are never passed on command lines anyway.

The full threat model (student as adversary, prompt injection, data flows) is ARCH-05.

---

## 5. Repository layout (monorepo, OQ-11)

```
uateacher/
├── backend/                 Gradle (Kotlin DSL) project, Java 25
│   ├── app/                 Spring Boot application = the modular monolith (D-22)
│   │   └── src/main/java/ua/uateacher/<module>/...
│   └── contracts-java/      Java records + validators generated/checked against contracts/
├── web/                     Vite + React + TypeScript (student app + parent console, one codebase)
├── agent/                   Rust workspace (M2): agentd, tray (Tauri), shared crates
├── contracts/               Source of truth for cross-process contracts (D-24)
│   ├── events/              JSON Schemas of integration events (ARCH-07)
│   ├── policy/              Signed policy snapshot schema (ARCH-10)
│   ├── device-api/          OpenAPI of the agent ↔ backend API (schema-first)
│   ├── seeds/               JSON Schemas for seed files (curriculum, rubrics)
│   └── ai/                  JSON Schemas of AI proposal outputs (ARCH-09)
├── deploy/
│   ├── dev/                 compose.yaml for local development
│   ├── stores/              compose.yaml for the stores (production; same file as dev, D-25)
│   ├── systemd/             backend, agent, slice units
│   ├── nftables/            uateacher.nft
│   ├── rpm/                 spec files for uateacher-server and uateacher-agent
│   └── setup/               uateacher-setup (first install), backup scripts
├── spikes/                  Spike code (never imported by production code, D-20)
├── docs/architecture/       ARCH documents
├── scripts/                 check, hooks, dev helpers
├── CLAUDE.md
└── check                    → scripts/check (OQ-13)
```

### 5.1 The `check` command (OQ-13)

`./check` is the single quality gate, run by a `pre-push` git hook (installed with `scripts/install-hooks`):

| Step | Command | Runs when |
|---|---|---|
| Backend | `./gradlew -p backend check` (compile, Spotless, unit + Testcontainers tests, Modulith verify, ArchUnit) | Always |
| Contracts | schema lint + sample validation; generated code up to date | Always |
| Web | `npm --prefix web run check` (ESLint, Prettier, type check, Vitest) | Always |
| Agent | `cargo fmt --check && cargo clippy -D warnings && cargo test` | Once `agent/` exists (M2) |

`./check --fast` skips Testcontainers tests for quick local loops; the hook always runs the full set. Hosted CI can later call the same script unchanged.

---

## 6. Backend internal structure

### 6.1 One deployable, modules as packages (D-22)

One Spring Boot application. Each bounded context from ARCH-01 §2.1 is a top-level package = a Spring Modulith module:

```
ua.uateacher
├── platform      (shared kernel: ids, clock, actor, audit, media, outbox/inbox, json-schema)
├── iam  ├── profile  ├── curriculum  ├── content  ├── knowledge  ├── assessment
├── work ├── tutoring ├── planning    ├── device   ├── comms      └── ai
```

Inside every module the same layout:

```
<module>/
├── api/            public: query and command interfaces, DTOs   (@NamedInterface "api")
├── events/         public: integration event types (generated from contracts/events)
├── domain/         aggregates, value objects, domain services — plain Java, no Spring
├── application/    use cases: transactions, authorization, audit, event publishing
├── infrastructure/ persistence (JDBC, Mongo), external adapters
└── web/            REST controllers (student, parent, admin routes)
```

Rules (verified by `ApplicationModules.verify()` + ArchUnit in `./check`):
- Other modules may use only `api` and `events` of a module, following the allowed dependencies in ARCH-01 §2.2.
- `domain` depends on nothing outside the JDK and `platform` kernel types.
- Controllers never touch repositories directly; they call `application`.
- No module reads another module's tables or Mongo collections (E2, M3).

### 6.2 Persistence (D-23)

| Store | Access technology | Notes |
|---|---|---|
| PostgreSQL | **Spring Data JDBC** for aggregates, **`JdbcClient`** for queries and read models; **Flyway** with one location per schema (E1) | No JPA: no lazy loading or dirty checking around append-only tables and state machines. Optimistic locking via `version` (E6) |
| MongoDB | Spring Data MongoDB (`MongoTemplate`) | Collections owned per module (M3); TTL indexes for transcripts (OQ-7) |
| Object storage | **AWS SDK v2 S3 client** behind `platform.media` (D-29) | Works with MinIO or any S3-compatible store (P6) |
| RabbitMQ | Spring Modulith event externalization + Spring AMQP consumers | Outbox = Modulith event publication registry in Postgres; inbox = `platform.inbox_message` |

Connection pooling: HikariCP, small pool (≈10), single backend instance.

### 6.3 Messaging topology

- In-process first: a module publishes a domain event inside its transaction (Spring Modulith). The registry stores it in Postgres (outbox).
- Events marked `@Externalized` go to RabbitMQ after commit: one topic exchange `uat.events`, routing key = event type (`work.task.submitted`, …), one durable queue per consumer, a dead-letter exchange `uat.dlx`.
- Consumers are idempotent through the inbox table (ARCH-01 §2.2 rule 3).
- Long-running AI jobs (extraction, evaluation, generation) run as **queue consumers** with bounded concurrency (default 2) so they never block HTTP threads and are resumed after an outage (S-05.4).
- Scheduled jobs (nightly planner, decay, purge, reports) use Spring scheduling with a Postgres lock (ShedLock) so a restart or a future second instance can't double-run them.

### 6.4 Web layer and authentication

- REST + JSON, Problem Details for errors (T-01.3.4). Endpoint conventions and catalog in ARCH-06.
- **Session authentication** with an HttpOnly, SameSite=Strict cookie; sessions stored in Postgres (Spring Session JDBC) so they survive restarts; CSRF token for state-changing requests.
- Route groups and connectors: `/api/student/**` on 8080; `/api/parent/**` and `/api/admin/**` on 8081 only; `/device/**` on 9443 (mTLS, no cookies). A request to a route group on the wrong connector is rejected (tested).
- The SPA is built into the backend jar and served from `/` (D-26). Same origin → no CORS configuration.
- OpenAPI for the web API is generated from code (springdoc) and the TypeScript client is generated from it (D-24).

### 6.5 Web app structure

```
web/src/
├── app/            routing, auth guard, role switch (student | parent)
├── student/        student screens (today, boards, task runner, map, reading, chat)
├── parent/         console screens (onboarding wizard, curriculum, content review, progress, plan, device)
├── shared/         design system (Radix-based), page viewer, knowledge map, i18n
└── api/            generated client + TanStack Query hooks
```

One bundle with lazy-loaded role areas; the student role never downloads parent screens' data, and the API enforces roles regardless of the UI.

---

## 7. Contracts between parts (D-24)

| Contract | Between | Style | Source of truth | Generated for |
|---|---|---|---|---|
| Web REST API | backend ↔ web | Code-first OpenAPI | Spring controllers | TypeScript client |
| Device API | backend ↔ agentd | **Schema-first** OpenAPI | `contracts/device-api/` | Java (server stubs or records), Rust (client types) |
| Policy snapshot | backend → agentd | Schema-first JSON Schema, signed (D-10) | `contracts/policy/` | Java, Rust |
| Integration events | module ↔ module (via RabbitMQ) | Schema-first JSON Schema | `contracts/events/` | Java |
| AI outputs | LLM → backend validators | JSON Schema | `contracts/ai/` | Java (validation) |
| Tray ↔ agentd | tray ↔ agentd | Rust types in a shared crate | `agent/crates/ipc` | Rust only |

Versioning: every schema has a major version. Device API and policy: the backend supports the current and previous major version; the agent refuses unknown majors and keeps the last good policy (D-10). Events: additive changes within a major; a new major means a new event type version and a migration period with both.

---

## 8. Secrets and keys

| Secret / key | Created by | Stored at | Readable by | Rotation |
|---|---|---|---|---|
| Postgres, Mongo, MinIO, RabbitMQ passwords | `uateacher-setup` (random) | `/etc/uateacher/credentials/` | root → `LoadCredential` to backend and the container | On demand (script) |
| Claude API key, STT/TTS key, Telegram bot token | Parent enters in setup | same | backend | When the provider key changes |
| **Policy signing key** (Ed25519 private) | setup | same | backend | Yearly or on suspicion; the agent accepts the new key via a signed key-rotation message (ARCH-10) |
| **Local CA** (mTLS) private key | setup | `/etc/uateacher/ca/` root 0600 | root only (used by setup to sign certs) | 5 years |
| Backend TLS cert (9443) | setup, signed by local CA | credentials dir | backend | Yearly (script) |
| **Device private key** (Ed25519) + client cert | agentd at enrollment | `/var/lib/uateacher-agent/` root 0600 | agentd | On re-enrollment |
| Parent TOTP secrets | Parent enrollment (T-02.2.3) | Postgres, encrypted with the TOTP data key | backend; a verifier copy is pushed to agentd in signed policy form for offline unlock (D3) | On parent request |
| TOTP data key, session/CSRF keys | setup | credentials dir | backend | On demand |

Rules: secrets never in the repo, environment files, command lines or logs; logs mask known secret patterns; backups of `/etc/uateacher` are encrypted (§11).

---

## 9. Packaging, install and first start

### 9.1 Packages

| Package | Contents |
|---|---|
| `uateacher-server` (RPM, noarch) | backend jar (with SPA), systemd units, stores compose file, nftables rules, `uateacher-setup`, backup scripts. Requires `java-25-openjdk-headless`, Docker Engine with the compose plugin, `nftables` |
| `uateacher-agent` (RPM, x86_64; M2) | agentd, tray, systemd unit, autostart entry, Chromium managed policy templates |

Built locally (`rpmbuild` in a Fedora 44 container), signed with a project GPG key, installed from a local repo directory with `dnf`. Store images are pinned **by digest** in the stores compose file; development uses the same file (dev/prod parity).

### 9.2 First install and onboarding (OQ-18, S-02.5, S-19.8)

```mermaid
sequenceDiagram
  actor P as Parent (Linux admin)
  participant S as uateacher-setup (root)
  participant B as Backend
  participant A as agentd (root)
  P->>S: sudo dnf install uateacher-server uateacher-agent<br/>sudo uateacher-setup
  S->>S: create users, dirs, secrets, local CA, certs, nftables
  S->>S: start stores (docker compose via systemd), start backend (Flyway migrations)
  S->>B: bootstrap: household + first parent account (T-02.1.3)
  S->>A: enroll device locally (one-time enrollment code)
  A->>B: mTLS enrollment, device key registered
  S-->>P: print parent console URL (http://127.0.0.1:8081)
  P->>B: log in → onboarding wizard (app part, S-02.5)
  B->>B: create student account, enrollments, availability, consents
  P->>B: confirm OS steps (password / TOTP re-check)
  B->>B: create signed provisioning command
  A->>B: pull commands (long poll)
  A->>A: verify signature → create Linux user "student" (no sudo),<br/>install Chromium policies, autostart tray, apply first policy
  A->>B: report result → wizard shows checklist (BIOS/GRUB/LUKS)
```

Until M2, the app part of the wizard runs alone and the Linux student account is created by hand from a checklist.

### 9.3 Backend systemd hardening

`User=uat-backend`, `NoNewPrivileges=yes`, `ProtectSystem=strict`, `ProtectHome=yes`, `PrivateTmp=yes`, `PrivateDevices=yes`, `ReadWritePaths=/var/lib/uateacher/backend`, `LoadCredential=` per secret, `RestrictAddressFamilies=AF_INET AF_INET6 AF_UNIX`, `SystemCallFilter=@system-service`, `Slice=uateacher.slice`, `Restart=on-failure`. Verified with `systemd-analyze security` (target score ≤ 3.0).

### 9.4 Configuration

- Spring profiles: `dev`, `test`, `prod`.
- Non-secret config: `/etc/uateacher/backend.yaml` (root:uat-backend 0640) — ports, AI model IDs (pinned), budgets, feature flags (`voice`, `camera`, `photo`).
- Secrets only from `$CREDENTIALS_DIRECTORY`. Startup fails with a clear message when one is missing (T-01.2.4).

---

## 10. Upgrades

1. `dnf upgrade uateacher-server` runs a pre-upgrade hook: Postgres dump to `/var/lib/uateacher/backup/pre-upgrade/`.
2. The backend restarts; Flyway runs migrations at startup (single instance). A failed migration stops the service; the admin restores from the dump (documented in the runbook, S-19.4).
3. Store image upgrades are explicit (new digest in a new RPM version), never automatic.
4. Agent ↔ backend: the backend supports the current and previous device-API major (§7), so agent and server RPMs can be upgraded in either order.

---

## 11. Backups (S-19.3)

| What | How | When | Kept |
|---|---|---|---|
| PostgreSQL | `pg_dump -Fc` | Nightly + before upgrades | 14 nightly, 8 weekly |
| MongoDB | `mongodump --gzip` (derived data, but transcripts and raw AI outputs are not reproducible) | Nightly | 14 |
| Object storage | `mc mirror` / S3 sync of permanent buckets (`documents`, `reports`, `illustrations`); `media-raw` excluded | Nightly | Mirror |
| `/etc/uateacher` | tar | On change + weekly | 8 |

Target (OQ-21): **local only for now**, in `/var/lib/uateacher/backup` (root 0700). Archives are still encrypted with `age`, so moving them off the PC later needs no change. Restore is drilled once before the pilot (M2 exit). RPO 24 h.

⚠ **Risk accepted for now:** a disk failure or theft loses all data, including grades, evidence and audit history. **Revisit before the pilot starts (M2 exit)**: add an external disk, NAS or cloud copy.

---

## 12. Observability

- **Logs:** JSON to journald with correlation ID (T-01.7.2); journald retention 30 days; no personal content in logs (only IDs).
- **Metrics:** Micrometer + actuator on 127.0.0.1 only; LLM token and cost metrics per feature (S-05.4).
- **Health:** actuator health of all stores; a watchdog job sends a Telegram alert to parents when a store or the agent heartbeat is down (S-19.6, S-16.7).
- No external monitoring service in the MVP.

---

## 13. Resource budget (32 GB+ RAM)

| Component | Memory limit (start) | CPU |
|---|---|---|
| Backend JVM | heap 2 GB (`MemoryMax` 3 GB) | Weight 50 |
| PostgreSQL | `shared_buffers` 1 GB (`MemoryMax` 2 GB) | Weight 50 |
| MongoDB | WiredTiger cache 1 GB (`MemoryMax` 2 GB) | Weight 50 |
| RabbitMQ | 512 MB | Weight 30 |
| MinIO | 512 MB | Weight 30 |
| agentd | 64 MB | Weight 100 (enforcement must stay responsive) |
| **UATeacher total** | **≈ 8 GB max** | |
| Chromium + KDE session | remaining | Weight 100 (default) |

Re-measured when local camera processing arrives (M4).

---

## 14. Portability to a home server or VPS (C6)

Kept true from day one so the move is configuration, not redesign:
1. agentd reaches the backend only through the **device API URL** and mTLS — never local files, sockets or the DB.
2. The web app uses relative URLs (same origin); the backend URL is the only thing that changes.
3. The backend never assumes it shares a host with the agent (no reading `/proc`, no local enforcement calls).
4. All stores are addressed by URL + credentials from config.
5. Telegram stays long-polling (works behind NAT anywhere).

What would change on a move: TLS certificates (public CA or the local CA on the server), opening 9443 to the agent over the internet or a VPN (WireGuard recommended), and backups.

---

## 15. Development environment

- `deploy/dev/compose.yaml` runs the four stores with the **same compose definitions and image digests** as production (Docker).
- Backend: `./gradlew -p backend bootRun --args='--spring.profiles.active=dev'`.
- Web: Vite dev server on 5173 with a proxy to 8080.
- Tests: Testcontainers on Docker.
- The LLM is replaced by the fake adapter in tests; live calls only in manual runs and golden-set jobs.
- Development is done on a **separate machine** (OQ-20). The student PC only receives built RPMs; dev never touches the student's real data.

---

## 16. Proposals that change the spec (need your decision)

| ID | Proposal | Why | Alternatives | Trade-off |
|---|---|---|---|---|
| **P6** — **accepted 2026-12-19 (OQ-23)** | **Keep MinIO, but strictly behind the S3 API (D-29), and verify the MinIO community edition status before M0.** If community builds are no longer maintained, switch to another S3-compatible store without code changes. | To my knowledge, in 2025 MinIO removed features from the community edition, stopped publishing community binaries and images, and later announced maintenance mode. **This must be verified** (task in M0). Security fixes for a store on a child's PC matter. | (a) MinIO pinned to the last community image; (b) Garage (S3-compatible, lightweight, AGPL); (c) SeaweedFS (Apache 2.0); (d) a filesystem storage adapter behind the same port | Only the deployment and the S3 endpoint change. The spec's "MinIO" becomes "S3-compatible object storage (MinIO by default)". |

---

## 17. Decisions in this document

| # | Decision | Alternatives | Trade-off / risk |
|---|---|---|---|
| D-22 | **One Spring Boot deployable; bounded contexts are Spring Modulith packages in one Gradle project**, boundaries checked by Modulith + ArchUnit | One Gradle module per context; microservices | Simple build and refactoring. Boundaries are enforced by tests rather than the compiler — acceptable because `./check` runs on every push. |
| D-23 | **Spring Data JDBC + `JdbcClient` + Flyway, no JPA** | JPA/Hibernate; jOOQ | Explicit SQL fits append-only tables, partial indexes and views. A bit more mapping code; no codegen step. |
| D-24 | **Schema-first for cross-language/cross-process contracts** (device API, policy, events, AI outputs); **code-first OpenAPI** for the web API with a generated TS client | Everything code-first; everything schema-first | The Rust agent and Java backend share one source of truth. The web API changes often and stays easy to evolve. |
| D-25 | **Stores run as Docker containers from one compose file (pinned digests, `userns-remap`), started by `uateacher-stores.service`; backend and agent are native RPMs** (OQ-22) | Podman Quadlet; all native RPMs (MongoDB is not packaged in Fedora) | Same compose file in dev and prod. Docker adds a root daemon and a root-equivalent `docker` group, so the student must never be in it, and Docker's own firewall rules must be checked against D-27 (SP-KDE). |
| D-26 | **The backend serves the SPA (same origin)** | A separate web server (nginx/Caddy) | One process fewer, no CORS. Static caching handled by Spring. |
| D-27 | **Local isolation:** stores on 127.0.0.1 with credentials from systemd credentials, **plus nftables `meta skuid` deny for the student UID** to store, device-API and parent-console ports | Unix sockets only; passwords only | Defense in depth against a curious student. Rules live in `deploy/nftables` and are verified by the bypass checklist (S-17.10). |
| D-28 | **The agent is always the client** (pull / long-poll over mTLS); OS provisioning goes through **signed commands** | Backend pushes to the agent; agent exposes a local API | No inbound surface on the root daemon from the network side. Small latency for policy changes (seconds). |
| D-29 | **Object storage through the S3 API (AWS SDK v2)** | MinIO Java client | Store can be swapped (P6, later cloud). |
| D-30 | **No network-facing port; separate local ports for the student app (8080) and the parent console (8081)**, the parent port blocked for the student UID (OQ-19) | Console reachable on the home LAN with TLS; one port with role checks only | Smallest attack surface and the student can't reach the parent login. Parents need to be at the PC for console work; Telegram covers the rest. |

---

## 18. Open questions raised by this document (resolved 2026-12-19)

| # | Question | Decision |
|---|---|---|
| OQ-19 | Parent console access | **Student PC only:** parent console on 127.0.0.1:8081, blocked for the student UID (D-30) |
| OQ-20 | Development machine | **Separate machine** |
| OQ-21 | Backup target | **Local only for now** (encrypted). Revisit before the pilot (M2 exit) |
| OQ-22 | Container runtime for the stores | **Docker** (D-25) |
| OQ-23 | P6: object storage | **MinIO behind the S3 API; verify its status in M0** (T-01.6.0), switch to Garage or SeaweedFS if unmaintained |

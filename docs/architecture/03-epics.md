# ARCH-03 — Epics, Stories & Tasks

**Status:** Accepted 2026-12-22 as the working baseline; later changes go in as decisions-log entries
**Depends on:** [ARCH-00](00-requirements-analysis.md), [Decisions log](00a-decisions-log.md), [ARCH-01 Domain Model](01-domain-model.md), [ARCH-02 ERD](02-erd.md)
**Next:** Step 4 of the process, implementation (starts only after this document is approved)

---

## 0. How to read this document

This is step 3 of the agreed process (analysis → domain/ERD → **epics** → implementation).

### 0.1 Hierarchy and IDs

| Level | ID format | Meaning | Size |
|---|---|---|---|
| Milestone | `M0` … `M7` | A shippable state with exit criteria | Weeks |
| Epic | `E-NN` | One capability, usually one bounded context or one technical area | Several stories |
| Story | `S-NN.M` | One user-visible or technically verifiable increment, with acceptance criteria | 2–8 tasks |
| Task | `T-NN.M.K` | One unit of implementation: **one PR, one Claude Code session**, ≤ ~1 day | Small |
| Spike | `SP-x` | A timeboxed experiment. It produces a findings document, not production code | Days |

When a task starts, it gets the next `UATCHR-NNNN` key. Commits use `[UATCHR-NNNN] T-NN.M.K <summary>` (see OQ-12).

### 0.2 Level of detail (rolling wave, D-17)

- **M0 and M1** are broken down to **tasks**. That is the next ~2–3 months of work.
- **M2–M7** are broken down to **stories** only. Their tasks are written just before the milestone starts, when the spike results and M1 lessons are known. Writing them now would mean rewriting them later.

### 0.3 Rules every task follows (Definition of Done)

A task is done when:
1. The code is merged to `main` and the local `check` command is green (OQ-13: no hosted CI yet).
2. **Tests:**
   - Domain logic has unit tests.
   - Persistence and messaging have integration tests (Testcontainers).
   - State machines and the mastery algorithm also have property-based tests.
3. Database changes are Flyway migrations in the module's own folder (E1). Append-only tables get the reject trigger (E7).
4. The module-boundary check passes (`ApplicationModules.verify()` + ArchUnit).
5. Every state-changing command carries an `Actor` and writes to the audit log where ARCH-01 requires it.
6. All user-facing strings are Ukrainian, through i18n keys (Q-P4).
7. No secrets in the repo. Nothing personal goes into LLM prompts beyond what X6 allows.
8. ARCH docs are updated if the task changed a decision. A changed decision goes to the decisions log as a proposal first.

**Task sizing rule for Claude Code (Q-X2):** each task names its inputs (docs, sections, tables) and its "done when". A task can be done without reading the whole architecture. Anything that doesn't fit one session is split.

---

## 1. Milestones

| # | Milestone | Epics | Exit criteria (demo) |
|---|---|---|---|
| **M0** | **Foundations + early spikes** | E-00 (SP-EXTRACT, SP-GRADE), E-01, E-02 (core), E-05 | Empty modular monolith runs locally with all 4 stores. The local `check` command verifies module boundaries. A parent and a student can log in. One logged, schema-validated LLM call works. The two spike reports have been written. |
| **M1** | **Ukrainian Language vertical slice (text only)** | E-03, E-04, E-06, E-07, E-08, E-09, E-10, E-15 (v1), E-18 (minimal) | The parent creates and configures the student account in the onboarding wizard and enrolls the student in grade-4 Ukrainian Language, reviews extracted program and textbook content, and the diagnostic runs. The planner builds a day. The student does typed and widget tasks on the Kanban board. Grading is deterministic + AI. Mastery updates and shows on the knowledge map. The parent gets a Telegram daily report. |
| **M2** | **Device control + install on the student PC** | E-00 (SP-KDE), E-16, E-17, E-19 | Backend runs as hardened system services on the student PC. The agent enforces signed policies on Fedora 44 KDE Wayland. Emergency unlock works online and offline. The onboarding flow also sets up the Linux student account and the device (S-19.8). **Pilot can start here** (Ukrainian Language only). |
| **M3** | **Voice, tutoring & reading** | E-00 (SP-SPEECH), E-11, E-12 | Text and voice tutoring in Mentor, Trainer and Examiner modes. Read-aloud sessions with WCPM and accuracy metrics. Reading profile drives interaction mode. |
| **M4** | **Photo submissions & camera** | E-00 (SP-HANDWRITING, SP-CAMERA), E-14, E-13 | Notebook photo answers are graded, or rechecked when confidence is low. Local presence and reading monitoring, with consent. |
| **M5** | **Parent assistant & full reporting** | E-18 (rest) | Natural-language queries and confirmed write commands in Telegram. Weekly and detailed e-mail reports. |
| **M6** | **Remaining MVP subjects + grade 4→5 transition** | E-20 | Mathematics, Я досліджую світ / Природничі науки, Reading / Literature run end to end. Competency mapping between program versions. Board succession works. |
| **M7** | **Pilot calibration & hardening** | E-21 | Mastery and reading thresholds calibrated on 4–6 pilot weeks. Golden sets green. Privacy and DPA review done. |

**Why this order (D-18):**
- M1 proves the core educational loop (Core A + B) first, which P2 requires.
- M2 comes before voice because the product is the student's *main* education (OQ-3) and runs on the student's own PC (Q-X1). Daily use needs the device rules and a proper install sooner than voice.
- Voice (R3) stays a high risk, but SP-SPEECH can run early in parallel, so the risk is known before M3 starts.

```mermaid
flowchart LR
  M0 --> M1 --> M2 --> M3 --> M4
  M2 --> M5
  M1 --> M6
  M3 --> M6
  M4 --> M7
  M5 --> M7
  M6 --> M7
```

### 1.1 Epic dependencies

```mermaid
flowchart TB
  E01[E-01 Platform] --> E02[E-02 Identity & Profile]
  E01 --> E05[E-05 AI Orchestration]
  E02 --> E03[E-03 Curriculum]
  E03 --> E04[E-04 Content]
  E05 --> E04
  E03 --> E06[E-06 Knowledge]
  E03 --> E07[E-07 Assessment]
  E06 --> E07
  E05 --> E07
  E04 --> E08[E-08 Learning Work]
  E06 --> E08
  E07 --> E08
  E08 --> E15[E-15 Planning]
  E06 --> E15
  E02 --> E18[E-18 Parent Channel]
  E15 --> E16[E-16 Device Policy]
  E16 --> E17[E-17 Desktop Agent]
  E01 --> E19[E-19 Deploy & Ops]
  E08 --> E11[E-11 Tutoring]
  E11 --> E12[E-12 Voice & Reading]
  E07 --> E14[E-14 Photo Submissions]
  E12 --> E13[E-13 Camera]
  E09[E-09 Student App] -.-> E08
  E10[E-10 Parent Console] -.-> E04
```

E-09 and E-10 hold the app shells and shared views. Screens that belong to a domain feature are tasks **inside that feature's story**, so each story is a full vertical increment.

---

## 2. Epic catalog

| Epic | Name | Bounded context / area | Milestone(s) | Main risks addressed |
|---|---|---|---|---|
| E-00 | Spikes | — | M0, M2–M4 | R1, R2, R3, R4, R10 |
| E-01 | Platform foundations | Platform | M0 | R5 |
| E-02 | Identity, profile & consent | BC1, BC2 | M0–M1 | R7 |
| E-03 | Curriculum | BC3 | M1, M6 | R1, R8 |
| E-04 | Content ingestion & validation | BC4 | M1, M6 | R1, R10 |
| E-05 | AI orchestration foundation | AI Orchestration | M0 | R2, R6, R9, R14 |
| E-06 | Knowledge: evidence & mastery | BC5 | M1 | D2, R8 |
| E-07 | Assessment | BC6 | M1 | R2 |
| E-08 | Learning work: boards & tasks | BC7 | M1 | D4 |
| E-09 | Student web app | UI | M1+ | R12 |
| E-10 | Parent web console | UI | M1+ | R11 |
| E-11 | Tutoring sessions | BC8 | M3 | R6, R9 |
| E-12 | Voice & reading | BC8 | M3 | R3, R7 |
| E-13 | Camera presence & reading monitoring | BC8 / BC10 | M4 | R7 |
| E-14 | Photo submissions | BC6 / BC7 | M4 | R2, R10 |
| E-15 | Planning | BC9 | M1, M2 | R13 |
| E-16 | Device policy backend | BC10 | M2 | R4 |
| E-17 | Desktop agent (Rust daemon + Tauri UI) | Agent | M2 | R4 |
| E-18 | Parent channel | BC11 | M1, M5 | R6, R11 |
| E-19 | Deployment & operations on the student PC | Ops | M2 | T3, R4, R7 |
| E-20 | Subject expansion & grade transition | BC3/BC4/BC7 | M6 | R8 |
| E-21 | Pilot & calibration | All | M7 | R2, R3, R12 |

---

## 3. M0 — Foundations + early spikes

### E-00 Spikes (M0 part)

Each spike writes `docs/architecture/spikes/SP-<name>.md` with: question, method, data, results, recommendation, and the decisions it changes. Spike code lives in `spikes/` and is never merged into production modules.

#### SP-EXTRACT — Ukrainian program and textbook PDF extraction (R1, R10). Timebox: 3 days

**Question:** can we get usable competencies from a program PDF and usable materials from a textbook PDF? With which pipeline?

| Task | Description | Done when |
|---|---|---|
| T-00.1.1 | Collect inputs: the public Типова освітня програма for grades 3–4 (Ukrainian Language strand), and one grade-4 Ukrainian Language textbook PDF. Use any available edition as a stand-in until O2 is answered | PDFs in a local, git-ignored folder. Their editions are recorded in the spike doc |
| T-00.1.2 | Hand-label a ground truth: ~20 program outcomes and ~3 textbook lessons (theory, exercises, page refs) | A labeled JSON file exists |
| T-00.1.3 | Compare page text from the PDF text layer, Tesseract `ukr`, and Claude vision on 20 pages, including tables and exercise layouts | A table of character error rate and failure notes per method |
| T-00.1.4 | LLM extraction of program outcomes into the proposal JSON (node path, outcome text, sourceRef, confidence) | Precision and recall against the ground truth. Count of quotes that are not verbatim |
| T-00.1.5 | LLM extraction of textbook lessons → materials + proposed competency links | Link accuracy against the ground truth |
| T-00.1.6 | Write the findings document and recommend a pipeline (affects S-04.2 – S-04.4) | Document reviewed by you |

#### SP-GRADE — LLM grading consistency for Ukrainian Language (R2). Timebox: 3 days

**Question:** does per-criterion structured grading reach acceptable agreement? What θ and which model?

| Task | Description | Done when |
|---|---|---|
| T-00.2.1 | Build a mini golden set: 30 answers to 6 grade-4 tasks (spelling, a short sentence, a short free-text answer), graded by you per criterion | A golden JSON file exists |
| T-00.2.2 | Draft rubric and prompt v0. Run each answer 5× on 2 models | Raw outputs are stored |
| T-00.2.3 | Measure agreement with the golden set (MAE in points, grade exact ±1), spread between samples, how often the verbatim-quote check passes, cost and latency | A metrics table exists |
| T-00.2.4 | Recommend the model, the starting θ (default 0.75), the recheck sample count, and the rubric shape | Document reviewed. Results feed S-07.4, S-07.5 and S-07.9 |

---

### E-01 Platform foundations

#### S-01.1 Repository, build and CI
*Done when:* a clean checkout builds and tests with one command, and the same command (run by a pre-push hook) enforces formatting and module boundaries.

| Task | Description | Done when |
|---|---|---|
| T-01.1.1 | Monorepo layout: `backend/`, `web/`, `agent/` (placeholder), `contracts/`, `deploy/`, `spikes/`, `docs/`. Root README and `.gitignore` | Layout committed |
| T-01.1.2 | Backend skeleton: Spring Boot + Spring Modulith, with 13 empty module packages (`iam`, `profile`, `curriculum`, `content`, `knowledge`, `assessment`, `work`, `tutoring`, `planning`, `device`, `comms`, `ai`, `platform`) and the allowed dependencies from ARCH-01 §2.2 | `ApplicationModules.verify()` test is green. An ArchUnit rule fails on a forbidden dependency (proved by a test) |
| T-01.1.3 | Web skeleton: Vite + React + TypeScript, router, i18n with the `uk` locale, ESLint and Prettier | `npm run build` and `npm test` work |
| T-01.1.4 | Local `check` command (OQ-13): backend build + tests (with Testcontainers), web build + tests, format checks, wired into a pre-push git hook. Hosted CI later | A push with a failing check is refused by the hook |
| T-01.1.5 | `CLAUDE.md` with repo conventions: module rules, task workflow, DoD (§0.3), commit format, where the ARCH docs are | File committed |

#### S-01.2 Local development environment
*Done when:* `deploy/dev/compose.yaml` starts PostgreSQL, MongoDB, MinIO and RabbitMQ. The app connects to all four, and tests run against Testcontainers.

| Task | Description | Done when |
|---|---|---|
| T-01.2.1 | Stores compose file (`deploy/stores/compose.yaml`, used in dev and prod, D-25) with the 4 stores, health checks, images pinned by digest, ports on 127.0.0.1 only | `docker compose up` gets all 4 healthy |
| T-01.2.2 | Flyway setup: one migration location per module schema (E1), schemas created, naming convention | Empty migrations run in order on a fresh DB |
| T-01.2.3 | Shared Testcontainers test base (singleton containers) for Postgres, Mongo, MinIO and RabbitMQ | A sample integration test per store passes in CI |
| T-01.2.4 | Configuration profiles (`dev`, `test`, `prod`). Secrets only from env or files, never in the repo | Startup fails clearly when a secret is missing |

#### S-01.3 Platform kernel
*Done when:* the shared kernel types are available to every module and covered by tests.

| Task | Description | Done when |
|---|---|---|
| T-01.3.1 | UUIDv7 ID generator and typed ID wrappers (X1) | IDs are time-ordered (test) |
| T-01.3.2 | `Clock` abstraction and household timezone helper, `Europe/Kyiv` DST-aware (X2) | Tests cover the DST switch days |
| T-01.3.3 | `Actor` model (X4) and request-scoped actor and household context | Actor is available in services. Tests pass |
| T-01.3.4 | Error model: RFC 9457 problem+json, domain exceptions → HTTP mapping | Contract test |
| T-01.3.5 | JSON Schema validation utility for `jsonb` payloads (E8), with schemas loaded from `contracts/` | Valid and invalid sample tests |

#### S-01.4 Audit log with hash chain (D-16)
*Done when:* any module can append audit entries, entries cannot be changed, and chain verification detects tampering.

| Task | Description | Done when |
|---|---|---|
| T-01.4.1 | `platform.audit_log` migration + append-only trigger (E7) | An UPDATE or DELETE fails (test) |
| T-01.4.2 | `AuditService.record(actor, action, target, payload)` with hash chaining | Entries are chained. Concurrent appends stay consistent |
| T-01.4.3 | Chain verification job and endpoint (admin) | A tampered row is detected (test) |

#### S-01.5 Events: outbox, RabbitMQ, inbox
*Done when:* a module publishes an integration event in the same transaction as its state change, and a consumer processes it exactly once in effect.

| Task | Description | Done when |
|---|---|---|
| T-01.5.1 | `contracts` package: event envelope (id, type, version, occurredAt, actor, householdId, payload) and naming rules | The envelope is documented in code. JSON schema exists |
| T-01.5.2 | Outbox through the Spring Modulith event publication registry + RabbitMQ externalization. Exchange and queue topology as code | An event reaches the queue after commit and is not sent after rollback (test) |
| T-01.5.3 | Inbox / dedup helper for idempotent consumers (`platform.inbox`) | A duplicate delivery is processed once (test) |
| T-01.5.4 | Retry and dead-letter policy, and an admin view of failed events | A poison message lands in the DLQ (test) |

#### S-01.6 Media assets (MinIO)
*Done when:* binaries go through `MediaAsset`, with a retention class and `delete_after` (X7).

| Task | Description | Done when |
|---|---|---|
| T-01.6.0 | Verify the MinIO community edition status (maintained? security fixes? image source). If unmaintained, pick Garage or SeaweedFS (P6, OQ-23) and record it in the decisions log | Decision recorded |
| T-01.6.1 | S3 client (AWS SDK v2) against the chosen store, buckets as in ARCH-02 §16, created at startup | Buckets exist (test) |
| T-01.6.2 | `platform.media_asset` migration + `MediaService` (put, get, presigned read, sha256, retention class) | Round-trip test |
| T-01.6.3 | Purge job: delete expired objects, set `deleted_at`, write an audit entry | An expired asset is removed and audited (test) |

#### S-01.7 Mongo conventions and observability

| Task | Description | Done when |
|---|---|---|
| T-01.7.1 | Mongo access helpers: `_id` = Postgres UUID (E10), TTL index helper, collection-per-module ownership | Sample repository test |
| T-01.7.2 | Structured JSON logs with correlation ID (HTTP → event → consumer), actuator health for all 4 stores | The correlation ID shows up across an event hop (test) |

---

### E-02 Identity, profile & consent

#### S-02.1 Household and accounts
*Done when:* a household with parents and one student can be created from the command line, and accounts are stored safely.

| Task | Description | Done when |
|---|---|---|
| T-02.1.1 | Migrations for `iam` (household, user_account, parent, role) and `profile.student` (ARCH-02 §5) | Migrations applied. Constraints tested |
| T-02.1.2 | Password hashing (Argon2id) and the account domain service | Unit tests |
| T-02.1.3 | Bootstrap CLI command: create household and first parent only. The student account is created by the parent in the onboarding flow (S-02.5); a dev-only seed may create a test student | Running it twice is idempotent |

#### S-02.2 Web authentication and roles
*Done when:* parents and the student log into the same web app and see only their role's routes. The API enforces roles.

| Task | Description | Done when |
|---|---|---|
| T-02.2.1 | Session login (HttpOnly cookie, CSRF), logout, session timeout. Two connectors: student app on 127.0.0.1:8080, parent console on 127.0.0.1:8081 (D-30); parent login only on 8081, student login only on 8080; parent login requires TOTP | Integration tests incl. wrong-connector rejection |
| T-02.2.2 | Role authorization (`PARENT`, `STUDENT`, `ADMIN`), household scoping of every query | A cross-household access test fails as expected |
| T-02.2.3 | Parent TOTP enrollment (secret encrypted at rest, QR code), used later for offline emergency unlock | TOTP verification test |
| T-02.2.4 | Web: login page, role-based routing, "who am I" endpoint | Manual demo + component test |

#### S-02.3 Student profile and availability (M1)

| Task | Description | Done when |
|---|---|---|
| T-02.3.1 | Migrations and service: `student_profile`, `availability_window`, workload caps per subject | Tests |
| T-02.3.2 | Console page: edit availability and caps | Demo |

#### S-02.4 Consent records (M1; required before any sensor feature)

| Task | Description | Done when |
|---|---|---|
| T-02.4.1 | `profile.consent` with versioned consent texts (Ukrainian), grant and revoke, audit | Tests |
| T-02.4.2 | `ConsentGuard` API that other modules call before sensor features | Without consent → refused (test) |
| T-02.4.3 | Console page: consent list, grant or revoke with the text shown | Demo |

#### S-02.5 Student onboarding flow, app part (M1) — *requested 2026-12-19, designed in [ARCH-11](11-student-onboarding.md)*
*Requirement (from you):* the app is first started under the **admin (parent) account**. Its first step is a guided flow in which the parent creates the student account and configures everything the student needs: settings and permissions. The student cannot use the app before this flow is finished.

*Acceptance:*
- On first start (household has no student), a parent is sent straight into a step-by-step wizard after TOTP setup. Steps are saved as drafts and can be resumed; invalid input can be saved and is marked `INVALID` (D-76).
- Steps: (1) student data (name, birth date, grade), (2) student login credentials, (3) subjects and curriculum enrollments — a subject without an active curriculum becomes a **pending enrollment** (D-72), (4) availability and workload caps, (5) consents (none required, D-74) and the required data-processing notice (P10), (6) review and finish; optional Telegram linking (P11).
- Finish (step-up) re-validates every step and creates the student, the `STUDENT` login, enrollments, availability and consents **in one transaction** (D-71). Until then no student exists; discard clears the draft. Only a password hash is ever stored in a draft (D-75).
- Each step is validated by the module that owns the data (BC1, BC2, BC3); the wizard owns only its progress state. Every step save is audited with the parent as actor (step key and status, never field values).
- Finishing publishes `profile.student.onboarded`. Diagnostics start from `curriculum.enrollment.changed (STARTED)` per active enrollment (D-73).

| Task | Description | Done when |
|---|---|---|
| T-02.5.1 | `profile.onboarding_run` migration, run service (lifecycle, step storage with per-step JSON schema), first-start detection in `/me` | Tests incl. unique `IN_PROGRESS` |
| T-02.5.2 | Step validators delegating to profile, iam, curriculum; username suggestion (transliteration, КМУ №55) and availability check; password policy (OQ-46) and hashing on save | Unit tests |
| T-02.5.3 | `curriculum.enrollment` change (`PENDING_CURRICULUM`, nullable curriculum subject, widened unique index) + `start` command + new `change` values; work/planning/assessment refuse pending enrollments | Tests |
| T-02.5.4 | Finish command: re-validation, single transaction across module APIs, outbox events, audit; discard | Integration test incl. fault injection (nothing created on failure) |
| T-02.5.5 | Wizard UI: stepper, save/resume, per-step forms, availability templates, data notice, review page, step-up dialog, Ukrainian copy, SSE reload (`onboarding.updated`) | Demo + component tests |
| T-02.5.6 | Console home "next actions" (pending subjects, Telegram, device setup in M2, abandoned-draft banner after 30 days) and the pending-enrollment start dialog | Demo |
| T-02.5.7 | Playwright smoke flow (ARCH-11 §10) | Passes in `./check --all` |

The **OS part** of this flow (creating the Linux student account, device enrollment, initial device policy) is story S-19.8 in M2. See OQ-18 and ARCH-11 §9.

---

### E-05 AI orchestration foundation

#### S-05.1 LLM provider abstraction
*Done when:* modules call a provider-neutral port, with the Claude adapter behind it and model IDs pinned in config.

| Task | Description | Done when |
|---|---|---|
| T-05.1.1 | ~~Choose Spring AI or the Anthropic Java SDK~~ Decided: **Spring AI** (OQ-36, ARCH-09 D-68). Set up the Spring AI Anthropic starter with pinned model IDs in config | Config loads; one manual live call |
| T-05.1.2 | `LlmPort` (text, structured output, vision input) + Claude adapter (Spring AI) + fake adapter for tests. **Feature check:** JSON-schema structured output, effort, cache breakpoints, image input, refusal stop reason + fallback, usage with cache tokens; gaps closed with the Anthropic Java SDK inside the adapter (D-68) | Contract tests with the fake. Feature check recorded in the decisions log |

#### S-05.2 Model invocation log and prompt registry
*Done when:* every LLM call is traceable (X5): model, prompt version, tokens, cost, latency, outcome.

| Task | Description | Done when |
|---|---|---|
| T-05.2.1 | `ai.model_invocation` migration + recording decorator around `LlmPort` | Every call writes a row (test) |
| T-05.2.2 | Raw model output to Mongo `ai_analysis_results` (kept forever, OQ-8) | Test |
| T-05.2.3 | Prompt registry: templates under `backend/src/main/resources/prompts/<name>/<version>`, content hash recorded per call | Changing a template without a version bump fails a test |

#### S-05.3 Structured output and safety
*Done when:* AI output is accepted only after it passes schema validation. Personal data is minimized.

| Task | Description | Done when |
|---|---|---|
| T-05.3.1 | Structured-output helper: JSON schema → validate → retry once → `FAILED_TECHNICAL` | Tests with malformed fake outputs |
| T-05.3.2 | Prompt minimization filter (X6): student name → role word, blocked fields list | Test proves the name never reaches the adapter |
| T-05.3.3 | Prompt-injection guard rails: untrusted text (PDF, student input) is wrapped and labeled. No tool or command access from extraction or evaluation prompts | Injection test cases from ARCH-00 §3.2 produce no domain change |

#### S-05.4 Budget, degradation, golden-set harness

| Task | Description | Done when |
|---|---|---|
| T-05.4.1 | Per-student daily token budget and cost telemetry per feature | When the budget is exceeded, calls are refused with a clear reason (test) |
| T-05.4.2 | Degradation: when the provider is down, AI jobs are queued (RabbitMQ) and resumed | Simulated outage test |
| T-05.4.3 | Golden-set harness: run a dataset through an evaluator prompt, report agreement metrics. Manual Gradle task | Harness runs on the SP-GRADE set |

**M0 total:** 2 spikes and 59 tasks (10 of them spike tasks).

---

## 4. M1 — Ukrainian Language vertical slice (text only)

**Scope boundaries for M1:** typed text and interactive widgets only. No voice, photos, camera or device agent. The Telegram side is notifications and the daily report only. A single subject (Ukrainian Language) for grade 4. The curriculum fragment can be seeded by hand while O2 is open.

### E-03 Curriculum

#### S-03.1 Subject catalog and curriculum versions
*Acceptance:* a curriculum version moves `DRAFT → ACTIVE → RETIRED`. An ACTIVE version can't be changed through any API (C-invariants, ARCH-01 §3.2).

| Task | Description | Done when |
|---|---|---|
| T-03.1.1 | Migrations: `curriculum.subject`, `curriculum`, `curriculum_version`, `curriculum_subject` + seed of the MVP subject catalog | Tests |
| T-03.1.2 | Version lifecycle service with immutability guard | Edit an ACTIVE version → refused (test) |

#### S-03.2 Nodes, competencies, dependency DAG
*Acceptance:* the node tree and competencies can be edited in DRAFT only. Each competency has a sourceRef. Activation fails if the dependency graph has a cycle or a dangling reference.

| Task | Description | Done when |
|---|---|---|
| T-03.2.1 | Migrations: `curriculum_node` (path), `competency`, `competency_dependency` | Tests |
| T-03.2.2 | Domain service: add, move and delete nodes and competencies in DRAFT | Tests |
| T-03.2.3 | DAG validation (cycle detection, REQUIRED vs RECOMMENDED), run on every change and on activation | Property test with random graphs |
| T-03.2.4 | Query API for other modules: competency by ID, prerequisites, dependents, subtree | API tests |

#### S-03.3 Curriculum seed import
*Acceptance:* a hand-curated YAML or JSON fragment (grade-4 Ukrainian Language, 1–2 sections, 15–30 competencies, with dependencies and sourceRefs) imports into a DRAFT version.

| Task | Description | Done when |
|---|---|---|
| T-03.3.1 | Seed file format (JSON schema in `contracts/`) and importer | Importing an invalid file → clear errors |
| T-03.3.2 | Write the seed fragment from the public program (edition noted, see O2) | Seed imports and activates |

#### S-03.4 Enrollment
*Acceptance:* the parent enrolls the student in subject S, curriculum version V, grade G, or creates a pending enrollment (subject and grade only) that is started later (ARCH-11 §3.3). Two active versions per student are allowed (Q-S1b). An `EnrollmentChanged` event is published.

| Task | Description | Done when |
|---|---|---|
| T-03.4.1 | `curriculum.enrollment` migration + service + event | Tests |
| T-03.4.2 | Console page: enrollments list, enroll and end an enrollment | Demo |
| T-03.4.3 | Start a pending enrollment (`POST /enrollments/{id}/start`, parent picks version and textbook; never automatic, OQ-47); "можна розпочати" marker when a matching version is active; cancel a pending enrollment | Tests + demo |

#### S-03.5 Console: curriculum viewer and draft editor

| Task | Description | Done when |
|---|---|---|
| T-03.5.1 | Tree view of nodes and competencies with source page links | Demo |
| T-03.5.2 | Draft editing (rename, move, add dependency) and the Activate button with validation errors shown | Demo + component tests |

---

### E-04 Content ingestion & validation

The pipeline details depend on the SP-EXTRACT results.

#### S-04.1 Document registry and upload
*Acceptance:* the parent uploads a PDF and chooses its type (CT3). The same file is detected by sha256. The status moves `UPLOADED → PROCESSING`.

| Task | Description | Done when |
|---|---|---|
| T-04.1.1 | Migrations: `platform.document`, `platform.document_version` (OQ-6), status machine | Tests |
| T-04.1.2 | Upload API (multipart → MediaAsset), `DocumentUploaded` event | Integration test |
| T-04.1.3 | Console upload page: type, subject and grade hints, progress, status list | Demo |

#### S-04.2 Parsing pipeline
*Acceptance:* an uploaded document is parsed asynchronously into page text and page images. Failures end in `FAILED` with a reason.

| Task | Description | Done when |
|---|---|---|
| T-04.2.1 | Page rendering to images (MinIO) + text-layer extraction → Mongo `parsed_documents` | Test on a sample PDF |
| T-04.2.2 | OCR fallback for pages with no usable text (method chosen in SP-EXTRACT) → `ocr_results` | Test on a scanned page |
| T-04.2.3 | Consumer of `DocumentUploaded`, retries, status updates, `DocumentProcessingCompleted` | Integration test |

#### S-04.3 Program extraction → curriculum proposals
*Acceptance:* a PROGRAM document produces ContentProposals (nodes, competencies, dependencies), each with confidence, issues and a verbatim sourceRef. Nothing reaches the curriculum without review (CT1).

| Task | Description | Done when |
|---|---|---|
| T-04.3.1 | `content.extraction_run`, `content.content_proposal` migrations | Tests |
| T-04.3.2 | Program extraction prompt v1 + schema + verbatim-quote check → proposals | Golden test against the SP-EXTRACT labels |
| T-04.3.3 | AI pre-validation: confidence and issues (duplicates, compound outcomes, missing prerequisites) | Tests |

#### S-04.4 Textbook extraction → materials and competency links
*Acceptance:* a TEXTBOOK document produces proposals for LearningMaterials (lesson, theory, exercise, reading text) with page refs, plus proposed MaterialCompetency links limited by CT4.

| Task | Description | Done when |
|---|---|---|
| T-04.4.1 | Textbook extraction prompt v1 + schema → Mongo `extracted_educational_content` + proposals | Golden test |
| T-04.4.2 | Competency-link proposal step, restricted to enrolled curriculum subjects (CT4) | Test |

#### S-04.5 Review and apply
*Acceptance:* the parent approves, edits or rejects each proposal. Applying writes to the BC3 DRAFT version (program) or to LearningMaterial + MaterialCompetency (textbook), with an audit entry. The document becomes `ACTIVE` when the review is complete.

| Task | Description | Done when |
|---|---|---|
| T-04.5.1 | Review commands and status machine `PENDING → APPROVED/EDITED/REJECTED → APPLIED` | Tests |
| T-04.5.2 | Apply to curriculum DRAFT through the BC3 API (not its tables) | Test |
| T-04.5.3 | `content.learning_material`, `material_competency` migrations + apply for textbooks. Text snapshot in Postgres (D-07) | Tests |
| T-04.5.4 | Console review screen: list sorted by risk, side-by-side page image with the source highlighted, bulk approve for high-confidence items | Demo |

#### S-04.6 Textbook page viewer
*Acceptance:* the student and the parent can open a material's PDF pages from the app (Q-C2). Page access is authorized per household.

| Task | Description | Done when |
|---|---|---|
| T-04.6.1 | Page image API, streamed by the backend (no presigned URLs, D-43) | Authorization test |
| T-04.6.2 | Shared React page-viewer component (zoom, page navigation, highlight) | Component test |

---

### E-06 Knowledge: evidence & mastery

#### S-06.1 Evidence store
*Acceptance:* evidence is append-only. It is created idempotently from `EvaluationCompleted` and revoked atomically when an evaluation is superseded.

| Task | Description | Done when |
|---|---|---|
| T-06.1.1 | `knowledge.competency_evidence` migration + append-only trigger (revocation columns allowed) | Tests |
| T-06.1.2 | Consumer of `EvaluationCompleted` → evidence rows (keyed by evaluation ID) | Duplicate delivery → no duplicates (test) |
| T-06.1.3 | Revocation of a superseded evaluation's evidence | Test |

#### S-06.2 Mastery algorithm v1
*Acceptance:* a pure, versioned function implements ARCH-01 §5.2 exactly, including the stricter MASTERED rule (OQ-2). Constants come from the `mastery_algorithm` table.

| Task | Description | Done when |
|---|---|---|
| T-06.2.1 | `knowledge.mastery_algorithm` config migration + seed v1 | Tests |
| T-06.2.2 | `MasteryCalculator` (score, confidence, half-life, retention, level) | Table-driven tests for every rule in §5.2 |
| T-06.2.3 | Property tests: one exercise never gives MASTERED, hints never raise q, SELF_REPORT never changes the level | Green |

#### S-06.3 Projection and events
*Acceptance:* `student_competency` updates on each evidence change, is rebuilt in full on command, and publishes `MasteryChanged` / `KnowledgeGapDetected`.

| Task | Description | Done when |
|---|---|---|
| T-06.3.1 | `student_competency` + `_history` migrations, incremental update | Tests |
| T-06.3.2 | Full rebuild command (all, or per student) | Rebuild = incremental result (test) |
| T-06.3.3 | Event publishing on level change and gap detection | Tests |

#### S-06.4 Decay
| Task | Description | Done when |
|---|---|---|
| T-06.4.1 | Nightly retention job, `DECAYING` flag, `CompetencyDecaying` event | Clock-controlled tests |

#### S-06.5 Gating and overrides
*Acceptance:* `canStart(student, task)` follows ARCH-01 §5.3 with PROFICIENT as the bar (OQ-4). A parent gating override unblocks access only and is audited.

| Task | Description | Done when |
|---|---|---|
| T-06.5.1 | Gating query API | Tests incl. DECAYING and the EQUIVALENT lineage |
| T-06.5.2 | `gating_override` migration + parent command + audit | Tests |
| T-06.5.3 | Console: override action from a blocked competency or task | Demo |

#### S-06.6 Knowledge map
| Task | Description | Done when |
|---|---|---|
| T-06.6.1 | `knowledge.v_knowledge_map` read model + API | Tests |
| T-06.6.2 | Shared React knowledge-map grid (GitHub-style), with a competency detail drawer: level, evidence list, "why" explanation | Demo in both apps |

---

### E-07 Assessment

#### S-07.1 Rubrics, grade scale, error taxonomy
*Acceptance:* rubric and grade-scale versions are immutable (A2). The grade scale v1 bands from ARCH-01 §6.5 apply, with a pass threshold of 71. The Ukrainian Language error taxonomy is seeded.

| Task | Description | Done when |
|---|---|---|
| T-07.1.1 | Migrations: rubric, rubric_version, rubric_criterion (types DETERMINISTIC, COMPUTED, AI), grade_scale(_version) + seed v1 | Tests |
| T-07.1.2 | Error taxonomy migration + Ukrainian Language seed (spelling, punctuation, grammar, vocabulary, comprehension, …) | Seed loads |
| T-07.1.3 | Rubric seed for M1 task types (spelling exercise, sentence building, short answer) | Seed loads |

#### S-07.2 Deterministic checkers
*Acceptance:* key-checked items are scored by code. Ukrainian text is normalized (apostrophe variants `'` `ʼ` `’`, letter case where allowed, whitespace, `ґ`).

| Task | Description | Done when |
|---|---|---|
| T-07.2.1 | Checkers: SINGLE_CHOICE, MULTI_CHOICE, ORDERING, MATCHING, NUMERIC | Table tests |
| T-07.2.2 | FILL_BLANK and spelling forms with accepted variants and normalization rules | Table tests with tricky Ukrainian cases |

#### S-07.3 AI evaluation pipeline
*Acceptance:* ARCH-01 §6.2 steps 2–4. The proposal is validated (codes, ranges, verbatim quotes). DETERMINISTIC and COMPUTED criteria are overwritten by code. Total, grade12 and outcome are computed by code (A1).

| Task | Description | Done when |
|---|---|---|
| T-07.3.1 | `assessment.evaluation`, `evaluation_criterion_score`, `evaluation_error` migrations | Tests |
| T-07.3.2 | Evaluation prompt v1 + EvaluationProposal schema (from SP-GRADE) | Golden test passes the agreed bar |
| T-07.3.3 | Proposal validator (all rules of step 3) | Each rule has a rejecting test |
| T-07.3.4 | Scoring in code: totals, band, completion criteria → outcome | Tests |

#### S-07.4 Confidence gate, recheck, lifecycle
*Acceptance:* below θ → AUTO_RECHECK (n=3, median per criterion, spread ≤ 10). Still uncertain → INCONCLUSIVE and the parent is notified. The effective evaluation follows the supersede rules. `TaskEvaluated` and `EvaluationCompleted` are published in one transaction.

| Task | Description | Done when |
|---|---|---|
| T-07.4.1 | Confidence gate + recheck orchestration | Tests with the fake LLM |
| T-07.4.2 | Effective-evaluation rule, supersede, events | Tests |
| T-07.4.3 | Consumer of `LearningTaskSubmitted` → full pipeline (async) | End-to-end integration test |

#### S-07.5 Parent re-evaluation request
*Acceptance:* one request per attempt. It always uses the recheck method, and its result replaces the effective one in either direction (T2). No grade-editing API exists (A4).

| Task | Description | Done when |
|---|---|---|
| T-07.5.1 | `re_evaluation_request` migration + command + limit | Tests |
| T-07.5.2 | Console: "request re-evaluation" on an evaluation page | Demo |

#### S-07.6 Diagnostic assessment
*Acceptance:* ARCH-01 §6.3. Item selection is deterministic over the DAG. The AI generates items in Examiner mode, and they are graded through the same pipeline. Results become DIAGNOSTIC evidence. `InitialAssessmentCompleted` is published per subject.

| Task | Description | Done when |
|---|---|---|
| T-07.6.1 | `diagnostic_session` migration + selection algorithm | Tests on a sample DAG |
| T-07.6.2 | Item generation prompt v1 (competency + difficulty → item + key + rubric) | Golden spot checks |
| T-07.6.3 | Self-report capture (weight 0) used only as the starting point | Test |
| T-07.6.4 | Student UI: diagnostic flow (Ukrainian copy, no hints, progress) | Demo |

#### S-07.7 Ukrainian Language golden set in CI
| Task | Description | Done when |
|---|---|---|
| T-07.7.1 | Grow the SP-GRADE set to ≥ 60 graded answers, store it in the repo (anonymized) | Committed |
| T-07.7.2 | Regression job: any prompt or model change must keep agreement within the agreed bar | Job documented and green |

---

### E-08 Learning work: boards & tasks

#### S-08.1 Boards and the task aggregate
*Acceptance:* one board per (student, subject). LearningTask holds its items, competencies and materials. Content is frozen after BACKLOG (W6). Answer keys never appear in the student API.

| Task | Description | Done when |
|---|---|---|
| T-08.1.1 | Migrations: subject_board, learning_task, task_item, task_competency, task_material | Tests |
| T-08.1.2 | Aggregate with the content-freeze rule | Tests |
| T-08.1.3 | Student task API, with a contract test proving that `answerKey` is absent | Test |

#### S-08.2 State machine
*Acceptance:* ARCH-01 §7.2. All transitions go through `transition()` with the authority table (W1, W2). History is written in the same transaction.

| Task | Description | Done when |
|---|---|---|
| T-08.2.1 | Transition table + actor authority + `task_status_history` | Table tests per row |
| T-08.2.2 | Property-based tests over random event sequences (W1–W6) | Green |
| T-08.2.3 | `LearningTaskStatusChanged` / `LearningTaskSubmitted` events | Tests |

#### S-08.3 Task generation
*Acceptance:* the AI proposes a task (items, keys, rubric choice, materials) for given competencies from **validated** materials only. Code validates it and stores the accepted content in Postgres, with the trace in Mongo `generated_exercises` (D-07).

| Task | Description | Done when |
|---|---|---|
| T-08.3.1 | Context pack builder: structural retrieval competency → materials (D-09) | Test |
| T-08.3.2 | Task generation prompt v1 + schema + validator (item types, keys present for DETERMINISTIC, rubric exists) | Tests with the fake LLM + golden spot checks |
| T-08.3.3 | Generation trace in Mongo, `origin` and `model_invocation_id` on the task | Test |
| T-08.3.4 | `WORK.requestTasks(...)` command API (P8) → `work.task.generate` job; idempotent per (student, competencies, reason, deadline) | Tests |

#### S-08.4 Attempts, hints, outcomes
*Acceptance:* the student starts and submits attempts. Drafts autosave. Trainer hints are recorded and refused in Examiner mode (A5). The evaluation outcome drives REVIEW → DONE, REWORK or BLOCKED.

| Task | Description | Done when |
|---|---|---|
| T-08.4.1 | `task_attempt`, `attempt_item_response`, autosave, submit | Tests |
| T-08.4.2 | `hint_event` + hint API (Trainer only) + independence input for evidence | Tests |
| T-08.4.3 | Consumer of `TaskEvaluated` → transition | Tests |

#### S-08.5 Remediation and exam variants
*Acceptance:* after every 3rd consecutive failure → BLOCKED (REMEDIATION) + REMEDIAL tasks for the failed competencies or their weakest prerequisites. Auto-unblock on PROFICIENT (W3). Examiner rework gets a fresh variant (W5).

| Task | Description | Done when |
|---|---|---|
| T-08.5.1 | Remedial task creation on the 3rd failure | Tests |
| T-08.5.2 | Auto-unblock on `MasteryChanged` | Tests |
| T-08.5.3 | Fresh exam variant on rework | Tests |
| T-08.5.4 | Overdue flag (derived) and deadline change logging (W4) | Tests |

#### S-08.6 Student UI: Kanban and task runner
*Acceptance:* the student sees one board per subject. Only allowed actions are offered (start, submit, next attempt). The runner supports the M1 item types. The results page shows grade, criteria, errors, evidence quotes, explanation and next action, or an "under re-check" state.

| Task | Description | Done when |
|---|---|---|
| T-08.6.1 | Kanban board view (columns by status, overdue badge, blocked reason) | Demo |
| T-08.6.2 | Task runner shell: instructions, linked textbook pages, autosave, submit | Demo |
| T-08.6.3 | Item widgets: FREE_TEXT, SINGLE/MULTI_CHOICE, FILL_BLANK | Component tests |
| T-08.6.4 | Item widgets: ORDERING, MATCHING, NUMERIC | Component tests |
| T-08.6.5 | Results page (incl. INCONCLUSIVE state, attempt history) | Demo |
| T-08.6.6 | Trainer hint button with its effect explained in the UI | Demo |

---

### E-09 Student web app (M1 part)

#### S-09.1 Student app shell
| Task | Description | Done when |
|---|---|---|
| T-09.1.1 | Layout, navigation, child-friendly design tokens (readable sizes for grade 4–5), Ukrainian copy style guide | Demo |
| T-09.1.2 | "Today" dashboard: schedule items, open tasks with deadlines, next break | Demo |

### E-10 Parent web console (M1 part)

#### S-10.1 Console shell and progress views
| Task | Description | Done when |
|---|---|---|
| T-10.1.1 | Console layout and navigation (curriculum, content, student, plan, settings) | Demo |
| T-10.1.2 | Student overview: knowledge map, recent evaluations, INCONCLUSIVE list, blocked tasks | Demo |
| T-10.1.3 | Evaluation detail: criteria, errors, evidence, model and prompt versions, history of superseded evaluations | Demo |
| T-10.1.4 | Task history: status timeline with actors and reasons | Demo |

---

### E-15 Planning (v1)

#### S-15.1 Academic calendar
| Task | Description | Done when |
|---|---|---|
| T-15.1.1 | `planning.academic_calendar` migration + service (year, terms, holidays, annual assessment dates) | Tests |
| T-15.1.2 | Console page to edit the calendar | Demo |

#### S-15.2 Planner v1
*Acceptance:* ARCH-01 §9. The greedy allocator follows the priority order, schedules inside the availability and the hard time limits, inserts breaks, never rewrites the past (P2), and is idempotent per inputs hash (P3). Until E-16 exists, the hard limits come from a default policy-settings config read through the same port.

| Task | Description | Done when |
|---|---|---|
| T-15.2.1 | Migrations: plan_run, learning_plan, learning_plan_item, schedule_item | Tests |
| T-15.2.2 | Input gathering through module query APIs + `DeviceLimitsPort` with a default implementation | Tests |
| T-15.2.3 | Greedy allocator: priorities, interleaving, breaks, window end (P1, P4) | Table tests + property tests (no overlap, no limit breach) |
| T-15.2.4 | Task scheduling: BACKLOG → TO_DO through BC7 when scheduled and gating OK | Test |
| T-15.2.6 | Task supply: when new material, gaps, decaying competencies or coverage need tasks that don't exist, call `WORK.requestTasks` (P8) | Tests |
| T-15.2.5 | Missed items → `MISSED` + rescheduled item | Clock-controlled tests |

#### S-15.3 Coverage and triggers
| Task | Description | Done when |
|---|---|---|
| T-15.3.1 | Program coverage computation (planned, mastered, remaining by weeks left) + deviation flag | Tests |
| T-15.3.2 | Triggers (MasteryChanged, TaskStatusChanged, overdue, nightly) with debounce | Tests |
| T-15.3.3 | Console plan view: week calendar, coverage chart, lock item | Demo |

---

### E-18 Parent channel (M1 minimal)

#### S-18.1 Telegram binding and notifications
*Acceptance:* a parent links Telegram with a one-time pairing code (ChannelBinding). Notifications are deduplicated and retried.

| Task | Description | Done when |
|---|---|---|
| T-18.1.1 | Telegram bot adapter (long polling: no inbound webhook needed on the student PC) | Manual test |
| T-18.1.2 | Pairing code flow + `iam.channel_binding` | Tests |
| T-18.1.3 | `comms.notification` + sender with dedup and retries | Tests |
| T-18.1.4 | Notifications: content waiting for review, INCONCLUSIVE evaluation, task blocked | Tests |

#### S-18.2 Daily report
*Acceptance:* every evening, all parents get a report built from Postgres facts (time, tasks done, grades, new gaps, overdue, coverage deviation). The AI only writes a short narrative, and the report also goes out without it if the AI is unavailable.

| Task | Description | Done when |
|---|---|---|
| T-18.2.1 | Report facts query + `comms.report` | Tests |
| T-18.2.2 | Narrative prompt v1 (optional section) + Telegram formatting | Demo |
| T-18.2.3 | Schedule (household timezone) | Clock test |

**M1 total:** 109 tasks. Exit demo as in §1.

---

## 5. M2–M7 — story level

Tasks for these stories are written at the start of each milestone (D-17).

### M2 — Device control + install on the student PC

**SP-KDE (timebox 4 days, runs before ARCH-10, so before M0 code — OQ-15):** Fedora 44 / KDE Plasma / Wayland. Active window via a KWin script + D-Bus. Process tracking through `/proc` and systemd user slices (cgroups). Ways to block or kill launches. Chromium managed policies, blocking Firefox (including Flatpak), a lock-screen approach, and the clock-tamper surface. Output: `spikes/SP-KDE.md`.

**E-16 Device policy backend (BC10)**
- S-16.1 Device enrollment: Ed25519 key, enrollment code, device status, mTLS client certificate.
- S-16.2 App catalog: AppDefinition + match rules, unknown-executable reports, console classification page.
- S-16.3 Policy settings → compile → **signed** PolicyVersion (schemaVersion, monotonic version). Console settings page. Replaces the M1 `DeviceLimitsPort` default.
- S-16.4 Policy grants (extra gaming minutes, unlock app, extend window): signed, scoped, expiring.
- S-16.5 Usage sync: idempotent UsageInterval ingest, daily aggregates, learning vs gaming classification by category + mode (D6).
- S-16.6 Emergency access: Telegram OTP approval flow, offline TOTP records synced later, audit (D3, D4).
- S-16.7 Heartbeat and tamper alerts ("agent offline for 2 h") to all parents.

**E-17 Desktop agent (Rust daemon + Tauri UI)**
- S-17.1 Daemon skeleton: systemd system service, root-only state dir, config, logs, mTLS client to the backend.
- S-17.2 Policy store: signature verification, downgrade refusal, last-known-good, unknown schema major → keep the old policy (D1, D-10).
- S-17.3 Process monitor: `/proc` + cgroup scanning, app matching, UsageInterval generation with agent IDs, offline buffer.
- S-17.4 Enforcement engine: modes (LEARNING, FREE, BREAK, LOCKED), kill or block, windows, max continuous use, breaks, monotonic time (D2).
- S-17.5 KWin integration: active-window signal (secondary), window titles hashed only (OQ-9).
- S-17.6 Browser control: root-owned Chromium managed policies per mode, block other browsers (Q-D3, Q-D4).
- S-17.7 Session UI (Tauri tray): status, countdowns, 15/5-minute warnings, lock overlay, emergency-unlock entry (TOTP offline, request online). IPC over a Unix socket with peer-credential checks.
- S-17.8 Auto-save hand-off: at the window end, tell the web app to save a draft before the lock (Q-D5).
- S-17.9 RPM packaging, install and upgrade scripts, signed packages.
- S-17.10 Bypass test checklist (kill, another session, clock change, Firefox Flatpak, live USB guidance) run on the real PC.

**E-19 Deployment & operations on the student PC (T3)**
- S-19.1 Docker Engine + `uateacher-stores.service` (compose) for PostgreSQL, MongoDB, MinIO, RabbitMQ; service user and hardened unit for the backend; nftables rules (store, device-API and parent-console ports denied for the student UID); check that the student is not in the `docker` group. Bound to localhost or Unix sockets. File permissions so the student account can read nothing.
- S-19.2 Secrets handling (root-only files or systemd credentials), key generation for policy signing and mTLS.
- S-19.3 Backup and restore (Postgres dump, Mongo dump, object-store mirror), encrypted, **local only for now** (OQ-21), with a restore drill. Before the pilot: decide on an off-PC copy.
- S-19.4 Upgrade procedure (Flyway migrations, agent and backend version compatibility).
- S-19.5 Operational checklist: dedicated student account without sudo, BIOS and GRUB passwords, LUKS recommended, Firefox removed or blocked.
- S-19.6 Monitoring: disk, memory, service health, alerts to parents through Telegram.
- S-19.7 Home-server / VPS migration path tested in staging (no "same host" assumptions).
- S-19.8 **Student onboarding flow, OS part** (*requested 2026-12-19*, extends S-02.5): run from the admin account on first start. Creates the dedicated Linux student account without sudo (Q-D2), enrolls the device (S-16.1), applies the initial signed policy and app catalog, installs Chromium managed policies and blocks other browsers, sets up the Tauri UI autostart for the student session, and runs a checklist (BIOS/GRUB password, LUKS) that the parent confirms. Privileged steps run through the root daemon or a polkit-authorized helper, never from the web app directly. Requires `DEVICE_MONITORING` consent (D-74). The command carries no secret; the account is created locked and the parent sets the Linux password locally (OQ-50). Outline and provisioning states: ARCH-11 §9; detail in ARCH-10.

### M3 — Voice, tutoring & reading

**SP-SPEECH (timebox 4 days, can run any time after M0; must finish before M3):** compare 2–3 cloud STT providers on recordings of the student (with consent): word timestamps, Ukrainian child-speech accuracy, the auto-correction effect, latency, and DPA terms. Check TTS voice quality, and alignment with WCPM on real passages. Output: provider choice and reading-metric feasibility (pronunciation and intonation scope).

**E-11 Tutoring sessions**
- S-11.1 LearningSession lifecycle (modes, linked task or schedule item, active seconds, offPlan flag).
- S-11.2 Text tutor in Mentor, Trainer and Examiner modes, grounded through the structural context pack. Off-curriculum answers labeled as such.
- S-11.3 Tutor tools: request a hint (BC7), request a practice task (proposal). No grading or status tools.
- S-11.4 Transcripts in Mongo with a 30-day TTL (OQ-7).
- S-11.5 Student chat UI.

**E-12 Voice & reading**
- S-12.1 Audio capture in the browser, upload as MediaAsset (30-day retention), consent guard (MICROPHONE, CLOUD_SPEECH).
- S-12.2 STT and TTS adapters behind ports, with the provider from SP-SPEECH.
- S-12.3 Voice tutoring loop (STT → tutor → TTS) with the latency budget.
- S-12.4 Reading passages (from validated materials, or generated and approved).
- S-12.5 Read-aloud session: deterministic alignment, word events, metrics (WCPM, accuracy, omissions, substitutions, insertions, pauses). Pronunciation as "suspected" with a confidence value.
- S-12.6 Comprehension questions (AI-generated and AI-evaluated through the assessment pipeline).
- S-12.7 ReadingProfile with hysteresis rules, a versioned threshold config, `ReadingLevelChanged`, interaction modes.
- S-12.8 READING evidence for linked competencies. The planner adds mandatory READING tasks when the reading level is weak.
- S-12.9 VOICE_ANSWER and DICTATION item types.

### M4 — Photo submissions & camera

**SP-HANDWRITING (timebox 2 days):** vision OCR on ~20 photos of the student's notebook (Ukrainian handwriting): accuracy, the confidence signal, retake guidance.
**SP-CAMERA (timebox 2 days):** a local presence and gaze model (browser or agent) on the student PC: CPU load and accuracy. Decide where it runs.

**E-14 Photo submissions**
- S-14.1 PHOTO_WORK item: capture or upload, quality check, retake prompt, 30-day retention.
- S-14.2 Transcription via vision → evaluation pipeline. Quotes are checked against the transcription. Low OCR confidence → automatic recheck (Q-A6).
- S-14.3 The parent sees the photo next to the transcription and the evaluation.

**E-13 Camera presence & reading monitoring**
- S-13.1 Local processing only, no frames stored or sent (Q-V2). Consent types CAMERA_PRESENCE and CAMERA_READING. A visible on-screen indicator.
- S-13.2 Presence aggregates on LearningSession.
- S-13.3 Gaze-on-text ratio on ReadingSession.

### M5 — Parent assistant & full reporting (E-18 rest)
- S-18.3 ParentCommand flow: PROPOSED → Confirm or Cancel buttons → CONFIRMED → executed through the owning module. Expires after 10 minutes (Q-P3).
- S-18.4 Parent Assistant with read tools (progress, plan, usage, evaluations). Prompt-injection tests on Telegram input.
- S-18.5 Write tools as ParentCommands only: reschedule day, grant gaming minutes, policy change, gating override, re-evaluation request, emergency approval.
- S-18.6 Weekly report and on-demand reports.
- S-18.7 Detailed e-mail report (PDF or HTML).
- S-18.8 All-parents notification fan-out for approvals (Q-P2).

### M6 — Remaining MVP subjects + grade 4→5 transition (E-20)
- S-20.1 Mathematics: seed or extract the program, numeric and expression checking (CAS or a symbolic library), math rubrics and golden set.
- S-20.2 Я досліджую світ / Природничі науки: program, materials, rubrics, golden set.
- S-20.3 Reading / Literature: program, links to the reading profile, rubrics.
- S-20.4 Competency mapping between curriculum versions (EQUIVALENT etc.), with parent review (ARCH-01 §3.3).
- S-20.5 Document version replacement (CT5, SUPERSEDED with readable old materials).
- S-20.6 Board succession at the grade 4→5 boundary (kept codes keep their boards, new subjects get new boards).

### M7 — Pilot & calibration (E-21)
- S-21.1 Pilot runbook and weekly review with the parent (R12: tone vs standard).
- S-21.2 Mastery v1 calibration after 4–6 weeks → mastery v2 config + projection rebuild.
- S-21.3 Reading thresholds calibration.
- S-21.4 Golden sets for all MVP subjects green. Model-switch procedure documented.
- S-21.5 Privacy review: data inventory, data-flow map, provider DPAs, retention verified by the purge audit.
- S-21.6 Cost review against the per-day budgets.

---

## 6. Architecture documents still to write

ARCH-01 and ARCH-02 already point to later documents. **All of them are written and approved before any M0 code (OQ-15).** ARCH-09 waits for SP-GRADE and ARCH-10 for SP-KDE; those spikes run first (spike code is not production code).

| Doc | Content | Input from |
|---|---|---|
| ARCH-04 | Technical architecture: repo layout, build, runtime topology on the student PC, security boundaries (T3) | ARCH-00…02 |
| ARCH-05 | Security & privacy: threat model (student as adversary, prompt injection), data inventory | ARCH-00…02, ARCH-04 |
| ARCH-06 | REST API conventions + endpoint catalog | ARCH-01, ARCH-02 |
| ARCH-07 | Event contracts (payload schemas for §13 events) | ARCH-01 §13 |
| ARCH-08 | Testing strategy: test pyramid, golden sets, property tests, the agent bypass checklist | ARCH-04 |
| ARCH-09 | Prompts & AI evaluation: prompt catalog, schemas, versioning, golden-set process | SP-GRADE, SP-EXTRACT |
| ARCH-10 | Desktop agent design: daemon ↔ UI IPC, policy schema, enforcement loop | SP-KDE |

---

## 7. Decisions in this document

| # | Decision | Alternatives | Trade-off / risk |
|---|---|---|---|
| D-17 | **Rolling-wave detail:** tasks for M0–M1 now, stories only for M2–M7 | Break everything down to tasks now | Less up-front certainty about later scope, but no rewrites after the spike results. |
| D-18 | **Milestone order:** slice (M1) → device control + install (M2) → voice (M3) → photos and camera (M4) → parent assistant (M5) → subjects (M6) → pilot (M7) | Voice before device control (closer to the spec's phase order) | Device and install risk (R4, T3) comes earlier. Voice value comes later. SP-SPEECH runs early to keep R3 visible. |
| D-19 | **Vertical stories:** UI work sits in the domain story, not in a separate UI epic. E-09 and E-10 only hold shells and shared views | Separate frontend and backend epics | Each story is demoable on its own. A story can touch backend and web at once, so its tasks are kept small. |
| D-20 | **Spikes are timeboxed and come before the epics they inform.** Spike code never goes into production modules | Build production code directly | A few days per spike. In return R1, R2, R3 and R4 are checked before the expensive work. |
| D-21 | **Telegram long polling, not webhooks** | Webhook with a public endpoint | No inbound internet exposure for the student PC (T3). A little more latency, not noticeable. |

---

## 8. Open questions raised by this document (resolved 2026-12-19)

Answers are recorded in the [decisions log](00a-decisions-log.md).

| # | Question | Decision |
|---|---|---|
| OQ-10 | Backend build tool and Java version | **Gradle (Kotlin DSL), Java 25 LTS** |
| OQ-11 | Repository layout | **Monorepo** |
| OQ-12 | Ticket keys | **`UATCHR-NNNN` assigned when a task starts.** Commit as `[UATCHR-NNNN] T-NN.M.K …` |
| OQ-13 | CI host | **Local only for now:** one `check` command + pre-push hook (T-01.1.4) |
| OQ-14 | Frontend libraries | **Vite + React + TypeScript, TanStack Query, Radix-based headless components, react-i18next** |
| OQ-15 | Architecture docs before M0 code | **All of ARCH-04 … ARCH-10 first** (§6). SP-GRADE and SP-KDE run before ARCH-09 / ARCH-10 |
| OQ-16 | Milestone order (D-18) | **Device control (M2) before voice (M3)** |
| OQ-17 | M1 curriculum source while O2 is open | **Hand-curated seed from the public grade 3–4 program** (S-03.3) |
| OQ-18 | "Admin account" in the onboarding flow | **Both:** Linux admin account for install and first start; the wizard in the parent's app account; OS steps by the root daemon after parent confirmation (S-02.5, S-19.8) |

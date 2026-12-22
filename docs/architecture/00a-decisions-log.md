# UATeacher — Decisions Log

Answers to the open questions in [ARCH-00](00-requirements-analysis.md) §7, and decisions on the proposals in §6.
Date format: YYYY-MM-DD.

| # | Question | Decision | Date | Notes / consequences |
|---|---|---|---|---|
| Q-S1 | Supported grade range | **Grades 2–12** | 2026-12-18 | The domain model must support primary (2–4), basic (5–9) and profile (10–12) school. Curriculum frameworks are configured by data, not hard-coded. |
| Q-S1b | Pilot student's grade | **Grade 4–5 (boundary)** | 2026-12-18 | The pilot covers the switch from primary to basic school. Two curriculum versions may be active for one student during the transition. |
| Q-S2 | First vertical-slice subject | **Ukrainian Language** | 2026-12-18 | Reading and spelling are close to the speech pipeline. Strict grading needs deterministic spelling and grammar checks where possible. |
| Q-S2b | MVP subjects | **Ukrainian Language, Mathematics, Я досліджую світ / Природничі науки, Reading / Literature** | 2026-12-18 | English is not in the MVP. |
| Q-S3 | Source of competencies | **Official programs + textbooks** | 2026-12-18 | The parent uploads the Типова освітня програма or модельна навчальна програма (mon.gov.ua) and the textbooks. Programs define competencies; textbooks are mapped to them. Need a `DocumentType` with `PROGRAM` / `TEXTBOOK` / `WORKBOOK`. |
| Q-S4 | Competency granularity | **One program outcome = one competency** | 2026-12-18 | Split only if clearly compound. Every competency is traceable to the official text (document, page, quote). |
| Q-S5 | Formal grading scale | **Always 12-point** (all grades, including primary) | 2026-12-18 | Internally the rubric is 0–100, mapped to 1–12 by a configurable table. ⚠ This differs from the official primary NUS practice (verbal or level-based). It is a parent choice for this product, not an official grade. Reports should label it so. |
| Q-C1 | Who validates extracted content | **Parent in a web console** | 2026-12-18 | AI pre-validation highlights low-confidence items. ⇒ **P3 (parent web console) is effectively accepted.** |
| Q-C2 | Textbook visibility to student | **Visible** | 2026-12-18 | Lessons and tasks link to exact textbook pages. Needs a PDF page viewer in the student app. |
| Q-A1 | Mastery model | **Deterministic weighted-evidence formula with decay** | 2026-12-18 | Versioned algorithm. `StudentCompetency` is a projection that can be rebuilt from append-only evidence. BKT or IRT later. |
| Q-A2 | Prerequisite gating | **Strict + parent override (audited)** | 2026-12-18 | A gating override unblocks *access* to dependent work. It does not change mastery or grades. |
| Q-A3 | Parent override of grades or task status | **No overrides** | 2026-12-18 | The AI evaluation is final within deterministic rules. A parent may only see the evaluation and its evidence. (Only a re-evaluation request is an open point, see T2.) |
| Q-A4 | Rework limit | **Unlimited** | 2026-12-18 | See tension T1. |
| Q-A5 | Missed deadline | **Flag OVERDUE + planner auto-reschedules + daily report** | 2026-12-18 | `overdue` is a flag, not a state. |
| Q-A6 | Submission formats (MVP) | **Typed text, voice, photo of notebook, interactive widgets** | 2026-12-18 | ⚠ Scope increase: photo of handwritten work moves a §20 "future" item into the MVP. Needs vision OCR of a child's Ukrainian handwriting. Low-confidence photos trigger an automatic re-evaluation. |
| Q-A7 | REVIEW → DONE | **Automatic if confidence ≥ threshold. Otherwise an independent re-evaluation. If still uncertain, the parent is notified (cannot change the grade)** | 2026-12-18 | Need an evaluation status of `INCONCLUSIVE` when the re-evaluation also falls below the threshold. See T2. |
| Q-V1 | Voice processing | **Cloud STT and TTS acceptable** | 2026-12-18 | The child's audio goes to a third-party provider. Needs a provider DPA review, minimal metadata, and audio retention from Q-V3. Provider chosen in the speech spike. |
| Q-V2 | Camera in MVP | **Presence + reading monitoring** | 2026-12-18 | ⚠ Scope increase. Video is processed **locally only** (spec §7.2: no video to the LLM). Clear on-screen indicator, parental consent record. |
| Q-V3 | Media retention | **Raw audio and photos 30 days, then derived metrics only** | 2026-12-18 | Scheduled purge job in MinIO with an audit entry. |
| Q-D1 | OS / DE | **Fedora 44, KDE Plasma, Wayland** | 2026-12-18 | Active window via KWin scripting or D-Bus. Process monitoring via `/proc` and cgroups (systemd user slices) as the primary signal. Packaging: RPM. |
| Q-D2 | Student Linux account | **Dedicated, no sudo** | 2026-12-18 | Operational requirement documented. BIOS and boot-loader password recommended (live-USB bypass). |
| Q-D3 | Browser control | **One managed browser. Other browsers blocked** | 2026-12-18 | |
| Q-D4 | Managed browser / game detection | **Chromium (root-owned managed policies) + parent-maintained app list** | 2026-12-18 | No AI classification for enforcement. Usage log suggests candidates to the parent. Firefox must be blocked (it is the Fedora default). |
| Q-D5 | Time limit reached during a lesson or exam | **Warnings at 15 and 5 min. The planner avoids crossing the boundary. Then auto-save and lock** | 2026-12-18 | |
| Q-P1 | Parent web console | **Yes** (follows from Q-C1) | 2026-12-18 | P3 accepted. Shares the React codebase with the student app (role-based). |
| Q-P2 | Multiple parents | **Equal rights, one approval, all parents notified** | 2026-12-18 | |
| Q-P3 | Parent Assistant confirmations | **All write actions need Confirm / Cancel** | 2026-12-18 | |
| Q-P4 | Language | **Ukrainian everywhere** (i18n-ready code) | 2026-12-18 | |
| Q-X1 | Backend location | **Student PC, isolated system services under a separate root-owned user** | 2026-12-18 | ⚠ See tension T3. |
| Q-X2 | Team | **Solo developer + Claude Code** | 2026-12-18 | Language choice is flexible. Docs and tasks must be small and self-contained for AI-assisted implementation. |

## Proposals

| # | Proposal | Decision | Notes |
|---|---|---|---|
| P1 | Postgres + MinIO only | **Rejected. Keep the spec stack: PostgreSQL + MongoDB + MinIO + RabbitMQ** | Mongo holds derived document and AI data only (never core entities). Postgres→Rabbit uses a transactional outbox. Consumers are idempotent (inbox / dedup table). |
| P2 | Vertical slice first | **Accepted**: Ukrainian Language end to end, then Mathematics, Я досліджую світ / Природничі науки, Reading / Literature | |
| P3 | Parent web console | **Accepted** (via Q-C1) | |
| P4 | Rust root daemon + Tauri UI | **Accepted** | |
| P5 | Extra task states | **Accepted: `CANCELLED` + `BLOCKED`** | |

## Tensions raised by the answers (to resolve in ARCH-01)

- **T1. Unlimited rework + no parent override.** A task the student cannot pass stays in REWORK indefinitely. Proposed handling (deterministic, no override needed): after N failed attempts (default 3), the system *keeps* the task open but automatically creates remedial tasks for the weak competencies, and may move the original to `BLOCKED` until the remedial competencies reach mastery. `CANCELLED` is used only for system replanning (e.g. curriculum change), never as a way out of a failing task.
- **T2. "No overrides" vs. a wrong AI grade.** If the AI makes an obvious mistake, the parent has no remedy. Proposal: the parent can **request a re-evaluation** (new independent evaluation recorded, the original kept). The parent cannot set the grade.
- **T3. Backend on the student PC.** Consequences:
  - The trust boundary is the Linux user separation. All services (Postgres, Mongo, MinIO, RabbitMQ, backend) run as system services under dedicated users, bound to localhost or Unix sockets, with credentials readable only by root or service users. The student account must not be able to read DB files or the TOTP secret.
  - "Offline" means *no internet*. The backend and policy engine still run, but Claude, cloud STT/TTS and Telegram are unavailable. Lessons degrade (queued evaluations), and emergency unlock uses offline TOTP.
  - When the PC is off, there are no Telegram replies or reports. Parents can't query anything.
  - Resource load: the full stack plus Chromium plus a local camera model on one PC. Hardware needs to be checked (RAM, CPU, GPU), see the open item below.
  - Physical-access bypass (live USB, single-user boot) → BIOS password, GRUB password, and ideally disk encryption.
  - Migration to a home server or VPS later must be possible (no assumptions that backend and agent share a host; the agent talks to the backend over authenticated HTTPS / mTLS even locally).
- **T4. 12-point scale for grade 4.** Accepted as product behavior. Reports must say it is a UATeacher grade, not an official school grade.

### Resolutions (2026-12-18)
- **T1: accepted.** After 3 failed attempts: remedial tasks are created automatically for the weak competencies, the original moves to `BLOCKED`, and it reopens automatically once those competencies reach mastery. Attempts stay unlimited.
- **T2: accepted.** A parent can request a re-evaluation. A new independent evaluation is recorded and the original is kept. The parent cannot set the grade. The student cannot request one.
- **O1: resolved.** The student PC has 32 GB+ RAM. Running the full stack locally is feasible.

## Remaining open items

- **O2.** Which program and textbooks the school uses for grade 4 and grade 5 Ukrainian Language (the parent asks the class teacher). Not blocking for ARCH-01/02, but blocking for the first content-ingestion test.
  - *Collected 2026-12-22 (issue #20), grade 4, 2021 editions; the PDFs stay outside the repository (git-ignored `backend/app/src/test/resources/docs`):* Українська мова 4 (Кравцова, part 1), Українська мова 4 (Савчук, part 2), Я досліджую світ 4 (Гільберг, part 1), Математика 4 (workbook). Still open: the program the school follows, grade 5 programs and textbooks, and the school's annual-assessment requirements.

## Answers to ARCH-01 / ARCH-02 open questions (2026-12-18)

| # | Question | Decision | Consequences |
|---|---|---|---|
| OQ-1 | Grade bands / pass threshold | Bands as proposed. **Task passes at ≥ 71 (grade 8)** | `grade_scale_version.pass_threshold_default = 71` |
| OQ-2 | Mastery v1 | Accepted with **stricter MASTERED: ≥ 5 successes on ≥ 3 distinct days** | Calibrate after 4–6 pilot weeks |
| OQ-3 | Supplement or main education | **Main education (сімейна форма навчання)** | Full-day availability. The planner must cover the whole program by year end (coverage tracking). New `planning.academic_calendar`. No school homework entry |
| OQ-4 | Gating level | **PROFICIENT** | |
| OQ-5 | Exam rework variants | **Fresh variant each rework** | |
| OQ-6 | Document registry | **`platform.document`, `platform.document_version`** | Real FKs from curriculum and content |
| OQ-7 | Conversation transcript retention | **30 days** | Mongo TTL index |
| OQ-8 | Raw AI analysis retention | **Forever** | Grading audit and golden-set source |
| OQ-9 | Window titles | **Hash only** | |

## Answers to ARCH-03 open questions (2026-12-19)

| # | Question | Decision | Consequences |
|---|---|---|---|
| OQ-10 | Build tool and Java version | **Gradle (Kotlin DSL), Java 25 LTS** | |
| OQ-11 | Repository layout | **Monorepo** | backend, web, agent, contracts, deploy, spikes, docs in this repo |
| OQ-12 | Ticket keys | **`UATCHR-NNNN` assigned when a task starts.** Commit format `[UATCHR-NNNN] T-NN.M.K <summary>` | ARCH-03 keeps stable `T-` IDs |
| OQ-13 | CI host | **Local only for now** | T-01.1.4 becomes one local `check` command (backend + web) run by a pre-push git hook. Hosted CI later |
| OQ-14 | Frontend libraries | **Vite + React + TypeScript, TanStack Query, Radix-based headless components, react-i18next** | |
| OQ-15 | Architecture docs before M0 code | **All of ARCH-04 … ARCH-10 before any M0 code** | SP-GRADE and SP-KDE run before ARCH-09 and ARCH-10 (spikes are not production code). Process step 4 starts after all docs are approved |
| OQ-16 | Milestone order | **As proposed: device control (M2) before voice (M3)** | D-18 accepted |
| OQ-17 | M1 curriculum while O2 is open | **Hand-curated seed from the public grade 3–4 program** | Replaced or mapped once the school's program is known |
| OQ-18 | "Admin account" in student onboarding | **Both:** install and first start under the Linux admin account; the wizard runs in the parent's app account; OS steps (Linux student user, device, policies) are done by the root daemon after parent confirmation | S-02.5 (app part, M1), S-19.8 (OS part, M2) |

### New requirement (2026-12-19)
- **R-NEW-1. Student onboarding flow.** The app is first started under the admin (parent) account. Its first step is a guided flow where the parent creates the student account and configures everything it needs (profile, credentials, enrollments, availability, consents, permissions; and in M2 the Linux student account, device and policies). See ARCH-03 S-02.5 and S-19.8.

## Answers to ARCH-04 open questions (2026-12-19)

| # | Question | Decision | Consequences |
|---|---|---|---|
| OQ-19 | Parent console access | **Student PC only** | No network-facing port. Parent console on 127.0.0.1:8081, student app on 127.0.0.1:8080; 8081 blocked for the student UID by nftables (D-30). Parent login requires TOTP. Parents away from the PC use Telegram |
| OQ-20 | Development machine | **Separate machine** | The student PC only receives built RPMs |
| OQ-21 | Backup target | **Local only for now** | Encrypted archives in `/var/lib/uateacher/backup`. ⚠ Disk failure loses all data. **Revisit before the pilot (M2 exit)** |
| OQ-22 | Container runtime for the stores | **Docker** (not Podman) | Stores from one compose file (dev = prod), `uateacher-stores.service`. Student must never be in the `docker` group. SP-KDE verifies Docker's firewall rules don't bypass the `skuid` rules |
| OQ-23 / P6 | Object storage | **P6 accepted:** MinIO behind the S3 API; verify its maintenance status in M0 (T-01.6.0), switch to Garage or SeaweedFS if unmaintained | Spec "MinIO" becomes "S3-compatible object storage (MinIO by default)" |

## Answers to ARCH-05 open questions (2026-12-19)

| # | Question | Decision | Consequences |
|---|---|---|---|
| OQ-24 / P7 | Split parent write actions (Telegram vs console-only) | **P7 rejected:** every action available in Telegram with Confirm (spec as is) | Stolen-Telegram threat (TP3) stays Medium, accepted. Mitigations: Confirm, notify all parents, audit, daily report |
| OQ-25 | Raw usage interval retention | **Forever** | |
| OQ-26 | Data export / household erase | **Not now** | Required before any multi-family / SaaS use |
| OQ-27 | Child's name in Telegram | **First name** | Full name and birth date never sent |
| OQ-28 | Child transparency page | **Later** (after the pilot) | Camera indicator still required (Q-V2) |
| OQ-29 | `DEVICE_MONITORING` revoked | **Unenroll the device after a warning** | Usage history kept |

## Answers to ARCH-06 open questions (2026-12-19)

| # | Question | Decision | Consequences |
|---|---|---|---|
| OQ-30 | Who gets the `ADMIN` role | **Every parent** | Equal rights (Q-P2) |
| OQ-31 | Parents see answer keys and rubrics | **Yes, in the console** | Still never sent to the student API (T-08.1.3) |

## Answers to ARCH-07 open questions (2026-12-19)

| # | Question | Decision | Consequences |
|---|---|---|---|
| OQ-32 | Notify parents about dead-lettered messages | **Yes, at most once a day** (Telegram, link to admin view) | |
| OQ-33 / P8 | Planner requests task creation from work | **P8 accepted** | ARCH-01 §2.2: PLAN → WORK `requestTasks`. ARCH-03: T-08.3.4, T-15.2.6. ARCH-01 §13 marked as superseded in detail by ARCH-07 §7 |

## Answers to ARCH-08 open questions (2026-12-19)

| # | Question | Decision | Consequences |
|---|---|---|---|
| OQ-34 | Playwright in the pre-push hook | **No**, only in `./check --all` | Pre-push target < 8 min |
| OQ-35 | Repository visibility | **Treat as public** | Never commit real student data (answers, voice, photos, names); real golden items in a git-ignored private folder (D-58) |

## Answers to ARCH-09 open questions (2026-12-19, partial draft)

| # | Question | Decision | Consequences |
|---|---|---|---|
| OQ-36 | LLM library for the backend | **Spring AI** inside the Claude adapter, behind `LlmPort` (D-68) | T-05.1.1 updated; T-05.1.2 adds a feature check (structured output, effort, caching, images, refusal/fallback, usage). A missing feature is closed with the Anthropic Java SDK for that call path inside the adapter |
| OQ-37 | Retry after invalid AI output | **Retry once with the identical request**, no error feedback (D-61) | |
| OQ-41 | Language of parent-visible AI justifications | **Ukrainian** (D-69) | Production evaluation prompt v1 differs from SP-GRADE v0 here |
| OQ-39 | Batch API for non-urgent work | **Yes, only for nightly `SUMMARIZE_CONTEXT`** (D-70) | Not for extraction or evaluation |
| P9 | Tracing columns on `ai.model_invocation` | **Accepted** | ARCH-02 updated: prompt_hash, schema_version, served_model, effort, attempt, sample_index, cache_write_tokens, stop_reason, refusal_category, provider_request_id |

Still open in ARCH-09: OQ-38 (instruction language, after SP-GRADE), OQ-39b (fallback rule for evaluations, after SP-GRADE), OQ-40 (tutor streaming, M3).

## Answers to ARCH-11 open questions (2026-12-20)

| # | Question | Decision | Consequences |
|---|---|---|---|
| OQ-42 | Enrollment when no curriculum is active yet | **Finish without content: pending enrollment** (`PENDING_CURRICULUM`, D-72) | ARCH-01 C2 and enrollment lifecycle; ARCH-02 `curriculum.enrollment` changed; T-03.4.3 |
| OQ-43 | When the student account is created | **At finish, in one transaction** (D-71) | `profile.onboarding_run` holds drafts; `ONBOARDING_INCOMPLETE` kept only for M2 |
| OQ-44 | Consents required to finish | **None in M1; `DEVICE_MONITORING` before the OS part** (D-74) | ARCH-05 §7.3, S-19.8 |
| OQ-45 | Where the design lives | **New ARCH-11** (D-77) | ARCH-10 stays reserved for the agent |
| OQ-46 | Student password policy | **≥ 8 chars, ≠ username, not a common password, no rotation** | T-02.5.2 |
| OQ-47 | Automatic start of pending enrollments | **No, the parent confirms** | `POST /enrollments/{id}/start` |
| OQ-48 | Abandoned drafts | **Banner after 30 days, no auto-delete** | T-02.5.6 |
| OQ-49 | More than one student | **Out of MVP** | Run model allows it later |
| OQ-50 | Linux password of the student account (M2) | **No secret in the provisioning command**; account created locked, parent sets the password locally | Input for ARCH-10 |
| OQ-51 / P10 | Required data-processing notice in onboarding | **Accepted** (acknowledgement, not a consent; audited with text version) | ARCH-05 §7.2, §7.3 |
| OQ-52 / P11 | Optional Telegram step in the wizard | **Accepted**, skippable | T-02.5.5 |

Other consequences: diagnostics start only from `curriculum.enrollment.changed (STARTED)` (D-73); `profile.student.onboarded` payload changed; SSE `onboarding.updated`. Changes CH-11.1…CH-11.7 applied to ARCH-01/02/03/05/06/07/08.

## Implementation decisions: T-01.1.1 … S-04.6 (2026-12-20) — proposed, for review

The parent asked to build PDF parsing and lesson preparation before the remaining spikes (**OQ-15 gate lifted for E-01, E-03 minimal, E-04, E-05 foundation**). Shortcuts agreed: a dev-only auth stub instead of E-02 (refused in the `prod` profile; real login before anything runs on the student PC), and page text from the PDF text layer with a vision fallback. Everything below is implemented and tested; each item is a proposal until the parent accepts it.

| # | Decision | Why | Consequences |
|---|---|---|---|
| D-78 | `ai` is a **technical foundation module**: gateway, prompt registry, invocation log, raw outputs, validation, prompt guards; no domain state. Domain modules depend on `ai :: api` | Content extraction needs AI; an `ai → content` dependency would be a cycle | ARCH-01 §2.2: CON → AI allowed (also future ASM, TUT, PLN) |
| D-79 | **No foreign keys from platform tables** (`media_asset`, `audit_log`, `document`, `document_version`, `inbox_message`) to module tables | Platform migrates first (E2); FKs into `iam`/`curriculum` would create migration cycles | Integrity of `household_id`/`subject_id` there is enforced by the application |
| D-80 | **SeaweedFS (Apache 2.0) instead of MinIO** behind the S3 API (amends D-29) | MinIO community edition is archived/unmaintained and ships no free images (T-01.6.0) | `deploy/stores/compose.yaml`; any S3 endpoint still works; `:z` mount for SELinux hosts |
| D-81 | Claude adapter on the **official Anthropic Java SDK** (amends D-68 / OQ-36) | T-05.1.2 feature check: structured output (`output_config.format`), effort, cached system blocks, images, refusal stop reason and server-side fallbacks are all first-class in the SDK; using Spring AI only for plain calls would leave two code paths | `ClaudeProvider` behind `LlmProvider`; `FakeLlmProvider` for tests (`uat.ai.provider=fake`) |
| D-82 | **Text-layer quality check** before trusting a page: pages with < 80 letters or < 60 % Cyrillic letters go to vision transcription (`transcribe-page/v1`); cp1251-read-as-Latin-1 text ("Âàæëèâå") is repaired deterministically first | Found on the parent's real textbooks: one book's text layer is entirely mojibake | `TextQuality`; transcriptions in Mongo `ocr_results` |
| D-83 | Page images are **PNG** (150 dpi), not WebP (ARCH-06 §3.10) | The JDK has no WebP encoder; PNG needs no native dependency | `GET …/pages/{n}` returns `image/png`; revisit if storage grows (≈ 0.2–0.8 MB per page) |
| D-84 | **No ShedLock yet** | One backend instance (D-1 deployment) | Add it with a second instance |
| D-85 | PDFBox runs with the **JPEG2000 and JBIG2 ImageIO plugins** (`jai-imageio-jpeg2000`, `jbig2-imageio`) | The parent's textbooks embed both formats; without them pictures are missing from page images | Runtime dependencies only |
| D-86 | `content.document.process` **starts** processing; the work runs in a 2-thread worker pool and the **database status is the durable state** (versions left `PROCESSING` are resumed at startup) | A 160-page book takes minutes — longer than a broker delivery should stay unacknowledged | Failure always ends in `FAILED` + `statusReason`; the parent can `reprocess` |
| D-87 | Extraction in **page chunks** (program 3, textbook 4 pages); lessons cut by a chunk boundary are merged (`CONTINUES_AFTER`/`STARTS_BEFORE`); a chunk whose output is invalid twice is skipped and counted, all chunks invalid → `EXTRACTION_FAILED` | Keeps outputs small and verifiable; one bad chunk does not lose the book | `content.extraction_run` counters shown in the review screen |
| D-88 | Every extracted item carries a **verbatim quote checked deterministically** (normalized apostrophes, dashes, quotes, hyphenation, whitespace); unverified items are flagged `QUOTE_NOT_FOUND` and never bulk-approved | SP-EXTRACT finding; protects against invented content (CT1) | Bulk approve also skips `DUPLICATE`, `AMBIGUOUS_GRADE`, `COMPOUND`, `UNCLEAR_TEXT`, `UNKNOWN_REF` |
| D-89 | Material texts are **sliced from the page text** between quotes, not written by the model; the lesson keeps the full page range text | D-58: the student works with the textbook's own words | `MaterialSlicer` |
| D-90 | Applying a PROGRAM review creates a **DRAFT curriculum version** (one per document version) with nodes from the extracted heading paths; the parent activates it in the curriculum screen | Activation stays an explicit parent step (C3) | `CurriculumDraftService` (`ensureProgramDraft`, `applyCompetency`) |

API additions (ARCH-06 §6.3, to apply on acceptance): `GET /document-versions/{id}` (status, proposal counts, extraction runs), `POST /document-versions/{id}/reprocess`, `GET /document-versions/{id}/file`, `GET /document-versions/{id}/pages`, `GET /document-versions/{id}/pages/{n}/text`, `GET /materials/{id}`, `GET|POST /admin/dead-letters…`; `complete-review` accepts `{ "rejectRemaining": true }`. New codes: `NOT_A_PDF` (415), `DUPLICATE_DOCUMENT`, `PENDING_PROPOSALS`, `ALREADY_APPLIED`, `INVALID_STATE`, `VERSION_NOT_VALID`, `NODE_LEVEL_ORDER`, `COMPETENCY_CODE_EXISTS`, `DEAD_LETTER_RESOLVED`.

### Backend structure (proposed 2026-12-21, chosen by the parent / project owner)

| ID | Decision | Why | Notes |
|---|---|---|---|
| D-91 | The backend is a **multi-module Gradle build laid out by layer**: `common`, `persistence`, `integration`, `messaging`, `service`, `api`, `app`; each module's base package is `ua.uateacher.<module>`, `app` is `ua.uateacher`. This **replaces the Spring Modulith application modules** of ARCH-03 | Easier to read and navigate for one developer; dependency direction enforced by Gradle and by `ArchitectureTest` (ArchUnit) | Spring Modulith stays only for the JDBC event publication registry (outbox) and AMQP externalization |
| D-92 | Postgres access is **Spring Data JPA (Hibernate)** with real entities; relations are mapped read-only (`@ManyToOne(fetch = LAZY) @JoinColumn(insertable = false, updatable = false)`) next to the writable FK id column; queries prefer JPQL, native SQL only for Postgres features (advisory locks, `jsonb`, `ON CONFLICT`, recursive CTEs). Mongo documents live in a separate package (`persistence.mongo`) | Clear JPQL over relations; Flyway remains the schema owner (`ddl-auto: none`, `open-in-view: false`) | jsonb columns use attribute converters with `@ColumnTransformer(write = "?::jsonb")` |
| D-93 | **Service layer as interface + implementation** (`service` / `service.impl`), split into small services; validation in validator classes (`service.validation`); errors from an `ErrorCode` enum (code, HTTP status, message) raised through `ExceptionUtils` (`throwIf`, `throwException`) which logs. Controllers hold no logic | Clean code; one place per rule; every expected failure is logged once | Problem `code` values are unchanged (ARCH-06 §3.5) |
| D-94 | **RabbitMQ through Spring AMQP annotations**: consumers are `@RabbitListener` classes in `api.listener` taking typed messages; producers are explicit classes in `messaging.producer` that write to the transactional outbox (D-21) | Standard Spring idiom; the outbox guarantee is kept | Dead letters: `DeadLetterListener` on `uat.dead-letters` |
| D-95 | **Java 25 features**: request/actor context is a `ScopedValue` (`RequestContext.runAs/callAs`, correlation id mirrored into the logging MDC); document processing runs on virtual threads with a bounded semaphore | No thread-local leaks; cheap blocking I/O | `spring.threads.virtual.enabled: true` |
| D-96 | The app is an **MCP server** (Spring AI, streamable HTTP at `/api/parent/mcp`, behind the parent authentication filter) with **read-only** tools over documents, proposals, curricula and lessons | Lets the parent's own AI tools inspect the console; no tool changes data | Tools call the same services as REST, so household scoping is identical |
| D-97 | Lombok (`@UtilityClass` for helper classes, builders, `@Slf4j` everywhere) and MapStruct mappers; null checks via `Objects.isNull/nonNull/requireNonNullElse`, blank checks via Spring `StringUtils.hasText` | Readability; logs at INFO for state changes, DEBUG for details, WARN/ERROR with the exception; never personal data or secrets in logs | |

### Curriculum editing and API-first (proposed 2026-12-21, chosen by the parent / project owner)

| ID | Decision | Why | Notes |
|---|---|---|---|
| D-98 | **Curriculum editing**: only DRAFT versions of the household's own curricula are editable (`editable` flag on the version); shared catalog curricula are read-only (`SHARED_CURRICULUM_READ_ONLY`). A new edition may **copy** an existing version of the same curriculum (`copyFromVersionId`): subjects, nodes, competencies (as DRAFT, same `lineageKey` and source) and dependencies. Nodes are reordered with `POST /curriculum-nodes/{id}/move {direction: UP\|DOWN}`, which swaps with the neighbour and rewrites the materialized `path` of both subtrees | Changing a curriculum in use = new edition copied from the active one, edited, then activated; lineage keeps the student's progress mapped across editions | Activate / update / delete endpoints answer 204 |
| D-99 | **API-first**: `contracts/openapi/parent-api.yaml` (OpenAPI 3.0) is the source of truth of the parent REST API. The backend `contract` module generates DTO records (`ua.uateacher.contract.model`) and Spring interfaces (`ua.uateacher.contract.api`) with OpenAPI Generator; controllers only implement them (no mapping annotations, statuses from the spec), and services use the generated models (hand-written `common.dto` removed). Domain enums are mapped, not generated. The web generates `src/api/schema.d.ts` with openapi-typescript and calls the API through `openapi-fetch` | One contract for backend and web; routes, parameters, bodies and statuses are checked by both compilers | Guards: `DomainEnumsMatchContractTest` (YAML enums = Java enums), `OpenApiConformance` (every IT response must match the spec), ArchUnit (`@RestController` implements a contract interface). `/api/parent` prefix and binary cache headers in `WebConfig` |

### Student onboarding, first cut (proposed 2026-12-21, chosen by the parent / project owner)

| ID | Decision | Why | Notes |
|---|---|---|---|
| D-100 | **Onboarding wizard first cut** (S-02.5, ARCH-11): a server-side draft run (`profile.onboarding_run`, one `IN_PROGRESS` per household), five saved steps, **Finish** that creates the login, student, profile, availability, enrollments (ACTIVE or PENDING_CURRICULUM), consents, audit rows and outbox events in one transaction, and Discard. **Deferred**: step-up re-authentication, SSE progress, Telegram notices, console-home next actions, and `POST /enrollments/{id}/start` for a pending subject | Delivers the M1 path (a household gets its student) without the infrastructure the deferred parts need | `/me.onboardingComplete` = the household has a student; the console redirects to `/onboarding` until then |
| D-101 | **Deviations from ARCH-11 §8**: one `PUT /onboarding/steps/<step>` path per step instead of `{stepKey}`, so each body has its own schema in the contract; the run `version` travels in the body and comes back in `If-Match` (no `ETag` header); a missing `If-Match` → 428 `PRECONDITION_REQUIRED`, a wrong one → 412 `STALE_VERSION`; Finish with a step that no longer validates → 409 `ONBOARDING_STEPS_INVALID` with fields `steps.<STEP>.<field>` and the new statuses saved; a username taken at the insert → 409 `USERNAME_TAKEN` | API-first (D-99): typed bodies per step in both generated clients | Drafts keep only the Argon2id hash (D-75) and are emptied at completion and discard |

### Web authentication, first cut (proposed 2026-12-21, chosen by the parent / project owner)

| ID | Decision | Why | Notes |
|---|---|---|---|
| D-102 | **Login per ARCH-05 §5.1 / ARCH-06 §4** with Spring Security: server-side sessions in Postgres (Spring Session JDBC, `iam.spring_session`), CSRF double-submit cookie, parent password + TOTP, student username + password, 5 failures → lockout of 5 min doubling (max 1 day), all outcomes audited. Two loopback connectors (student 8080, parent 8081); a path of the other family answers 404. **Deviations**: the first-login TOTP setup runs inside the login challenge (`POST /auth/totp-setup`, `/auth/totp-setup/confirm`) instead of `/me/totp/*`, because the parent has no session before the second factor; one session cookie per connector (`UAT_PARENT_SESSION`, `UAT_STUDENT_SESSION`), because browsers share cookies across ports; the student API has its own contract (`contracts/openapi/student-api.yaml`). The first parent is created with `--uat.bootstrap.parent-email` and `UAT_BOOTSTRAP_PASSWORD` (T-02.1.3). **Deferred**: step-up re-authentication (D-45), notifying parents of repeated failures (needs Telegram), TOTP re-enrollment, and MCP tool calls off the request thread with a real session | M1 needs a real student login; the parent console must not stay open on a stub | Dev keeps `uat.auth.mode=DEV_STUB` as an opt-in (refused in prod). The parent noted on 2026-12-21 that OAuth2 / Google sign-in should be considered later instead of the CSRF token; that is open, not decided |

### Task generation, first cut (proposed 2026-12-22, built on the parent's request)

| ID | Decision | Why | Notes |
|---|---|---|---|
| D-103 | **E-08 first cut** (S-08.1–S-08.3, part of S-08.6). Schema `work`: boards, tasks, items, competencies, materials, status history (append-only trigger), and a W6 trigger that rejects item changes once `content_frozen_at` is set. The state machine and its authority table are a pure class (`TaskStateMachine`); `TaskTransitionService` is the only writer of `status` (W1) and publishes `work.task.statusChanged`. Generation is a **parent request** (`POST /students/{id}/task-generations`, origin `PARENT_REQUEST`) standing in for the planner's `requestTasks` (P8) until E-15: a `work.task_generation_request` row is the job's durable state (QUEUED → RUNNING → SUCCEEDED / FAILED), the `work.task.generate` job builds a context pack (lesson + child materials, enrolled ACTIVE competencies linked to them, CT4; student names replaced by «учень»), calls `generate-task` v1 (TEACHER, PRIMARY tier, structured output `ai/generated-task.v1.schema.json`), validates in code (item types, self-consistent keys for every DETERMINISTIC item, known refs, no answer in visible text), regenerates **once** with the problem codes, and traces every output in Mongo `generated_exercises`. **Deviations**: with no planner the system schedules the new task at once (BACKLOG → TO_DO, new reason `SCHEDULED`), which freezes it; a minimal `assessment` schema (rubric, version, criterion) with one seeded lesson-exercise rubric per subject (a single COMPUTED `RESULT` criterion), because `learning_task.rubric_version_id` is NOT NULL and E-07 is not built; generation v1 supports `SINGLE_CHOICE`, `MULTI_CHOICE`, `ORDERING`, `FILL_BLANK`, `NUMERIC` (DETERMINISTIC) and `FREE_TEXT` (AI); a request left RUNNING by a restart is marked FAILED `INTERRUPTED`. **Deferred**: attempts, start/submit and hints (S-08.4), examiner variants (W5), grading (E-07), remediation (W3), deadlines | Lets the parent produce real tasks from reviewed lessons and the student see them on boards now, without the planner | Parent API: `GET /students`, `GET\|POST /students/{id}/task-generations`, `GET /task-generations/{id}`, `GET /students/{id}/tasks`, `GET /tasks/{id}` (with answer keys, OQ-31). Student API: `GET /boards`, `GET /boards/{id}/tasks`, `GET /tasks/{id}` (never answer keys; BACKLOG and CANCELLED tasks are 404). New codes: `TRANSITION_NOT_ALLOWED` (409), `TRANSITION_FORBIDDEN` (403), `NO_ACTIVE_RUBRIC`, `GENERATION_FAILED`; request `errorCode` values `GENERATION_INVALID`, `NO_ACTIVE_RUBRIC`, `AI_UNAVAILABLE`, `AI_REFUSED`, `AI_ERROR`, `INTERRUPTED`, `STORE_FAILED` |
| D-104 | **Attempts, first cut** (T-08.4.1, T-08.4.3). `work.task_attempt` (DRAFT → SUBMITTED → EVALUATED, at most one DRAFT per task by a partial unique index) and `work.attempt_item_response` (a trigger rejects changes once the attempt is not a DRAFT). `POST /tasks/{id}/start` opens attempt n+1 and moves TO_DO / REWORK → IN_PROGRESS (`STARTED`); on an IN_PROGRESS task it **returns the open attempt** instead of a 409, so a second tab or a retried request is harmless. `PUT /attempts/{id}/responses/{itemId}` autosaves one item: the shape is checked against the item (`AnswerValidator`, field codes such as `ONE_ONLY`, `NOT_A_PERMUTATION`, `BLANK_COUNT`, `NOT_FOR_ITEM_TYPE`), only the item type's field is stored, and an empty answer clears the response. `POST /attempts/{id}/submit` → REVIEW (`SUBMITTED`), `work.task.submitted` (no names); unanswered items will count as wrong. Work consumes `assessment.evaluation.completed` (D-48) with the inbox: a first evaluation moves REVIEW → DONE on PASS, otherwise counts the consecutive failure and moves to REWORK, or to BLOCKED (`REMEDIATION`) on every third (W3, T1); a re-evaluation (`supersedesEvaluationId`) moves DONE ↔ REWORK (T2); stale outcomes are ignored with a warning. The task enums of the contracts are now mapped onto the domain enums (D-99), and `GenerationStatus` is renamed `TaskGenerationStatus`. **Deferred**: hints and the independence input (T-08.4.2), the evaluation pipeline itself (E-07: until it exists submitted tasks stay in REVIEW), remedial tasks on BLOCKED (S-08.5), examiner variants (W5), voice / photo answers | The student can now do the work end to end up to grading, and the transition logic is ready for E-07's event | Student API: `POST /tasks/{id}/start`, `GET /tasks/{id}/attempts`, `GET /attempts/{id}`, `PUT /attempts/{id}/responses/{itemId}`, `POST /attempts/{id}/submit` (202); `allowedActions` is `START` / `CONTINUE`, with `currentAttemptId`. Parent `GET /tasks/{id}` adds `attempts` with the student's responses. Errors: a closed attempt → 409 `INVALID_STATE` |

### Grading, first cut (proposed 2026-12-22, built on the parent's request)

| ID | Decision | Why | Notes |
|---|---|---|---|
| D-105 | **E-07 first cut** (S-07.1 partly, S-07.2, S-07.3, S-07.4). Schema `assessment`: grade scale UA_12 v1 (ARCH-01 §6.5 bands, pass 71), error taxonomy (GEN.* for every subject, UKR.* from SP-GRADE, a few MATH.*), `evaluation`, `evaluation_criterion_score`, `evaluation_error`. Assessment consumes `work.task.submitted`: a short transaction stores a PENDING evaluation (one PENDING and one COMPLETED per attempt, partial unique indexes); key-checked items are scored by code (`DeterministicGrader`: choice, ordering and numeric all or nothing, fill-blank per blank; `UkrainianText` normalizes apostrophes, case, spaces, trailing punctuation and Latin look-alikes but keeps г/ґ, и/і, е/є apart); answered open questions go to `evaluate-answer` v1 (ASSESSMENT, PRIMARY tier, structured output `ai/evaluation-proposal.v1.schema.json`), validated in code (refs, half-point ranges, taxonomy codes, verbatim quotes) with one retry carrying the problem codes; confidence < 0.75 → three samples on the RECHECK tier at effort xhigh, median per item, accepted if the median confidence ≥ 0.75 and the samples move the total by ≤ 10 points. Totals, grade, outcome and next action are computed by code (A1); work moves the task on `assessment.evaluation.completed`. **Deviations**: the model scores **items**, not rubric criteria: a criterion is its share of the points of the items tagged with it (the seeded rubric has one COMPUTED `RESULT` criterion), and per-item results are kept in `evaluation.item_results` (not in ARCH-02); the recheck is recorded in the same evaluation (`rechecked`, `sample_count`, `sample_spread`), not as an AUTO_RECHECK row; `failure_code` records why an evaluation is FAILED_TECHNICAL; GEN.* error codes have no subject; no FKs from assessment into work (work migrates later and references assessment); an unanswered open question scores 0 without a model call; a FAILED_TECHNICAL or INCONCLUSIVE evaluation publishes `assessment.evaluation.inconclusive` (reason TECHNICAL, LOW_CONFIDENCE or SAMPLES_DISAGREE) and the task stays in REVIEW until the parent asks for another check (`POST /attempts/{id}/evaluations`, job `assessment.evaluation.run`; not the one-per-attempt re-evaluation of S-07.5); a PENDING evaluation found at startup becomes FAILED_TECHNICAL `INTERRUPTED`. **Deferred**: parent re-evaluation (S-07.5), diagnostics (S-07.6), the golden set in CI (S-07.7), rubric seeds per task type and SP-GRADE's agreed thresholds, the knowledge consumer of `evidenceInputs`, notifying parents of inconclusive results (comms) | Submitted work gets a grade and feedback, and the board moves, without waiting for the remaining E-07 stories | Student API: `GET /attempts/{id}/evaluation` (scores per item, mistakes with the student-facing explanation, no keys or justifications). Parent API: `attempts[].evaluation` in `GET /tasks/{id}` (criteria, per-item points with justification and quotes, errors, confidence, recheck, `retryable`), `POST /attempts/{id}/evaluations` (202; 409 `EVALUATION_NOT_RETRYABLE`). The RECHECK tier is configured as `claude-opus-5-5`; a stronger model is a configuration change |

### Knowledge, first cut (proposed 2026-12-22, built on the parent's request)

| ID | Decision | Why | Notes |
|---|---|---|---|
| D-106 | **E-06 first cut** (S-06.1, S-06.2, S-06.3, S-06.4, S-06.6; not S-06.5 gating). Schema `knowledge` per ARCH-02 §8: `mastery_algorithm` (v1 seeded with the ARCH-01 §5.2 constants, one ACTIVE), `competency_evidence` (append-only trigger: only an ACTIVE row may be revoked, nothing deleted; unique per source and competency), `student_competency`, `student_competency_history` (append-only), view `v_knowledge_map`. Knowledge consumes `assessment.evaluation.completed` on its own single-active-consumer queue (`knowledge.evaluation-completed`, inbox-deduplicated): one evidence row per evidence input, the superseded evaluation's evidence revoked in the same transaction, then the projection of each touched competency recomputed by the pure `MasteryCalculator` (common) in that transaction (K2) and `knowledge.mastery.changed` / `knowledge.gap.detected` (with the REQUIRED dependents) / `knowledge.competency.decaying` published through the outbox. A nightly job (03:30 Kyiv) recomputes PROFICIENT and MASTERED rows so fading skills get the DECAYING flag; a new ACTIVE algorithm version rebuilds the projection at startup (K4). Parent API `GET /students/{id}/knowledge-map`, `GET /students/{id}/competencies/{competencyId}`; student API `GET /knowledge-map`, `GET /competencies/{competencyId}`; no API sets mastery (K3). **Interpretations**: the EQUIVALENT predecessors of a competency are the competencies sharing its `lineage_key` (no mapping table yet), and evidence for one member recomputes every member; the evidence score is the task total / 100 (no per-competency criteria yet) and independence 1.0 (no hints yet, T-08.4.2); exercise type is the task type; H grows only after a success on a different day than the previous success (the first success has no previous one); success, day, exercise-type and independent-success counts are over successes (q ≥ 0.8); `nextReviewDue` = last success + H; the projection stores `reasons` (the rules that keep a competency below the next level, with current and needed values) for the parent's "why"; history is written on a level or flag change, for a new row and on every rebuild. **Deferred**: gating and overrides (S-06.5), a rebuild command in the API (the startup rebuild covers K4), row locking between the decay job and the consumer (single active consumer serializes events only) | Grades now feed a per-competency picture of what the student knows, explainable to the parent, which planning and gating build on | The calculator is covered by table-driven tests for every §5.2 rule and property tests (one exercise never gives MASTERED, hints never raise q, self-reports never change the result); ITs cover evidence from a graded task, the map and detail in both apps, idempotency, the append-only trigger, revocation on supersede, rebuild = incremental and the decaying event. Also fixed: assessment's startup recovery of PENDING evaluations now runs in a system context, as the outbox requires |

### Prerequisite gating, first cut (proposed 2026-12-22, built on the parent's request)

| ID | Decision | Why | Notes |
|---|---|---|---|
| D-107 | **S-06.5 first cut.** `GatingService.check(student, competencies)` implements ARCH-01 §5.3: every REQUIRED prerequisite of each competency must be PROFICIENT or MASTERED (DECAYING still counts), taking the best level across the prerequisite's EQUIVALENT lineage (shared `lineage_key`), unless an active override exists for the dependent competency. Work calls it synchronously when a generated task leaves BACKLOG: TO_DO when it passes, else BLOCKED with `GATING_BLOCK` (blocked reason PREREQUISITE_GAP) and `knowledge.gap.detected` for each unmet prerequisite (`isPrerequisiteOf` = the task's dependent competencies; the level of a never-assessed prerequisite is NOT_ASSESSED). Work's queue `work.gating-recheck` takes `knowledge.mastery.changed` (only to PROFICIENT or MASTERED) and the new `knowledge.gatingOverride.created`, and moves the student's PREREQUISITE_GAP tasks that now pass BLOCKED → TO_DO (`UNBLOCKED`), under the task row lock and the inbox. `knowledge.gating_override` (ARCH-02 §8, plus `revoked_by_parent_id`; one unrevoked override per student and competency); parent API `GET/POST /students/{id}/gating-overrides`, `POST /gating-overrides/{id}/revoke`, `GET /tasks/{id}/gating` (unmet prerequisites with levels, and the student id). Creating and revoking are audited (`GATING_OVERRIDE_CREATED/REVOKED`, ids only: the parent's reason stays in the override). Console: a blocked task lists the missing prerequisites with «Дозволити … без цих вмінь» (reason required); the knowledge page lists overrides with «Скасувати дозвіл». **Interpretations**: revoking an override does not pull back tasks already unblocked (only BACKLOG → TO_DO and BLOCKED → TO_DO are checked, as §5.3 says); RECOMMENDED dependencies give no planner warning yet (no planner); remediation blocks (W3) still need remedial tasks from planning. **Deferred**: notifying the other parents of an override (comms), the override action in the knowledge-map detail, `valid_to` in the console (the API accepts it) | Work on a skill waits for what it builds on, and the parent keeps the final word without touching the mastery record (Q-A2, K3) | ITs: a blocked task reopens by itself once evidence makes the prerequisite proficient; an override unblocks, leaves the prerequisite NOT_ASSESSED, is audited without the reason, refuses a duplicate, can be revoked once and does not re-block; progress on an older edition counts even when decaying |

### Planning, first cut (proposed 2026-12-22, built on the parent's request)

| ID | Decision | Why | Notes |
|---|---|---|---|
| D-108 | **E-15 first cut** (S-15.2, parts of S-15.3 and S-15.4; not the calendar S-15.1 or `learning_plan`). Schema `planning`: `plan_run` (trigger, inputs hash, algorithm version, horizon, summary JSON with counts, supply requests and coverage) and `schedule_item` (TASK_WORK and BREAK items for now; a trigger rejects deleting an item and changing its times, type, links or run, so only status and actuals move: P2). `PlannerService.run(student, trigger)` runs in one transaction under a per-student advisory lock: past PLANNED items become COMPLETED (a break, or the task reached REVIEW / DONE) or MISSED; the open tasks (BACKLOG, TO_DO, IN_PROGRESS, REWORK) are ordered by ARCH-01 §9 priority (remedial > overdue > deadline in the horizon > decaying competency > new), then deadline, creation and id, and placed by the pure `PlanAllocator` (common) into the allowed windows of the next 7 days (Europe/Kyiv): the device window ∩ the student's LEARNING_AVAILABLE windows, or the whole device window when the student has none, minus UNAVAILABLE windows; sessions of at most 45 minutes with 15-minute breaks, the profile's daily cap counting today's work already done, subjects interleaved within a priority class, longer tasks split, nothing across a window (P1, P4). A SHA-256 over the algorithm version, date, limits, windows and the tasks' minutes, priority and deadline makes a run with unchanged inputs return the previous run (P3); otherwise future PLANNED items the parent did not lock are CANCELLED (kept, not deleted) and replaced, and a new item for a task with an unlinked MISSED item points to it (`rescheduled_from_id`). A BACKLOG task that gets time moves to TO_DO (`SCHEDULED`) when gating allows, else to BLOCKED (`GATING_BLOCK`) with gap events. **Supply (P8)**: a GAP or decaying competency with no open task gets a task requested from the teacher agent on its first linked ACTIVE lesson (gaps first: origin REMEDIAL, difficulty 2; reviews: origin PLANNER, difficulty 3), at most 2 per run and once per lesson a day. **Coverage (P5)**: per enrollment, competencies at PROFICIENT or above against the share of the academic year passed (1 September – 31 May until the calendar exists); more than 20 points behind (after the first tenth of the year) is a deviation, published in `planning.plan.generated`. Triggers: queue `planning.triggers` (single active consumer, inbox) on mastery changed, gap detected, decaying, task created and task status changed; a nightly run at 04:00 Kyiv; the parent's «Перепланувати». Events `planning.plan.generated`, `planning.schedule.updated` (no names). **Interpretations / deviations**: the parent's `POST /students/{id}/plan-runs` answers **200 with the finished run** (the run is deterministic and takes milliseconds) instead of 202; the device limits come from configuration (`uat.planning.*`, 45/15, 08:00–21:00) through `DeviceLimitsPort` until device policy exists, and the 45/15 defaults are below the device's 180-minute continuous limit on purpose for a 4th-grade child; no debounce: P3 makes repeated triggers cheap; no `btree_gist` exclusion constraint (overlaps are prevented by the lock and the allocator); generated tasks are still scheduled at once by task generation (D-103), so the planner's BACKLOG step only applies to tasks put back in BACKLOG; event triggers are off in the test profile (`uat.planning.triggers: false`) so runs do not race other tests. **Deferred**: the calendar and holidays (S-15.1), `learning_plan` and per-subject weekly targets, lessons / readings / assessments as schedule items, parent locking and moving items in the console, RECOMMENDED-prerequisite warnings, notifying parents of a deviation (comms), the desktop agent's schedule feed | The student gets a concrete day plan that respects availability, limits and priorities, missed work comes back by itself, gaps get remedial work without the parent asking, and the parent sees whether the year's program is on track | Parent API: `POST /students/{id}/plan-runs`, `GET /plan-runs/{id}`, `GET /students/{id}/schedule?from&to` (latest run with coverage, items without CANCELLED). Student API: `GET /schedule?from&to`. Console page «План» (days, breaks, missed items, coverage table, «Перепланувати»); student «Мій розклад». Tests: allocator table and property tests (windows, limits, breaks, cap with work already done, ordering, interleaving); ITs: placement inside the window without overlaps and BACKLOG → TO_DO, P3 idempotency, a missed item kept and rescheduled with the P2 trigger refusing to move it, a gap getting one remedial task that then comes first, and an event-triggered run |

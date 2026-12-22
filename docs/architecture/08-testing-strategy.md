# ARCH-08 — Testing Strategy

**Status:** Accepted 2026-12-22 as the working baseline; later changes go in as decisions-log entries
**Depends on:** [ARCH-01](01-domain-model.md) (invariants), [ARCH-03](03-epics.md) §0.3 (Definition of Done), [ARCH-04](04-technical-architecture.md) §5.1 (`./check`), [ARCH-05](05-security-privacy.md) §8, [ARCH-06](06-rest-api.md), [ARCH-07](07-event-contracts.md)
**Next:** SP-GRADE → ARCH-09 Prompts & AI Evaluation; SP-KDE → ARCH-10 Desktop Agent

---

## 1. Scope and principles

This document defines how UATeacher is tested: test levels, tools, what each level must cover, how AI features are tested without calling the model on every run, test data rules, and what `./check` runs.

Principles:
1. **Tests are the quality gate.** There is no hosted CI (OQ-13); `./check` on every push is the only automatic gate, so it must be complete and reasonably fast.
2. **Tests specify the domain.** Every invariant in ARCH-01 (C*, CT*, K*, A*, W*, P*, D*, X*) has at least one test that names it (§9). For Claude Code tasks, the tests are part of the specification.
3. **Deterministic by default.** No real clock, no random IDs without a seed, no live LLM or network in `./check`.
4. **Real infrastructure where it matters.** Persistence and messaging are tested against real PostgreSQL, MongoDB, RabbitMQ and S3 storage in containers, not mocks.
5. **No real child data in the repository** (§8). The repo is on GitHub under Apache 2.0 and must be treated as possibly public.
6. **Proportionate.** No coverage theater: high rigor for the domain, the evaluation pipeline, authorization and the agent; light tests for simple CRUD screens.

---

## 2. Test levels (backend)

| Level | What | Tools | Infra | In `./check` |
|---|---|---|---|---|
| **Unit — domain** | Aggregates, value objects, calculators, state machines, checkers | JUnit 5, AssertJ, `@ParameterizedTest` tables | None | fast + full |
| **Property-based** | Invariants over random inputs and event sequences | **jqwik** | None | fast + full |
| **Architecture** | Module boundaries, layering, schema ownership | Spring Modulith `verify()`, ArchUnit, a SQL-ownership scan (§2.3) | None | fast + full |
| **Module integration** | One module with its persistence and published events | `@ApplicationModuleTest`, Modulith `Scenario`, Testcontainers | Postgres (+ Mongo / S3 where used) | full |
| **Messaging** | Outbox → RabbitMQ → consumer, idempotency, DLQ, ordering tolerance | Testcontainers RabbitMQ, Awaitility | Postgres + RabbitMQ | full |
| **API** | Controllers per connector, problem codes, ETag, idempotency, SSE | Spring MockMvc / RestAssured with full context | All stores | full |
| **Authorization matrix** | Every endpoint × role × connector × foreign household | Generated from the endpoint registry (§2.4) | All stores | full |
| **Contract** | Events and device API against `contracts/`; generated clients up to date | JSON Schema validator, OpenAPI request/response validator | — / API context | fast (schemas) + full |
| **Scenario (backend E2E)** | Whole milestone flows through the HTTP API with the fake LLM (§4.1) | RestAssured, Awaitility | All stores | full |
| **Golden sets (AI quality)** | Prompt + model quality against graded datasets | Golden-set harness (S-05.4) | Live LLM | **manual** (§4.3) |
| **Mutation** | Strength of domain tests | PIT on `..domain..` packages | None | `--all` |

### 2.1 What the domain tests must cover (minimum)

| Area | Must cover |
|---|---|
| Task state machine (S-08.2) | Every row of the authority table (allowed and refused per actor); property test over random command sequences: W1–W6 always hold, history is complete, `DONE` never caused by `STUDENT` |
| Mastery v1 (S-06.2) | Each rule of ARCH-01 §5.2 as a table; properties: one exercise never gives MASTERED; adding a hint never raises `q`; SELF_REPORT never changes the level; rebuild == incremental |
| Evaluation pipeline (S-07.3/4) | Each validation rule rejects; totals, bands and outcome computed by code ignore model totals; confidence gate paths (COMPLETED, RECHECK, INCONCLUSIVE); supersede + evidence revocation atomic |
| Deterministic checkers (S-07.2) | Ukrainian normalization table (apostrophes `'` `ʼ` `’`, `ґ`, case, spaces); normalization is idempotent (property) |
| Curriculum DAG (S-03.2) | Cycle detection (property over random graphs); immutability of ACTIVE versions |
| Gating (S-06.5) | REQUIRED prerequisites at PROFICIENT; DECAYING still counts; override grants access only |
| Planner (S-15.2) | Properties over random inputs: no overlaps, never outside the window, never exceeds max continuous time, never shortens breaks, never rewrites the past, same inputs → same plan (P1–P4) |
| Grade scale | Band boundaries 14/15, 70/71, 96/97 |

### 2.2 Module and messaging tests
- Each module has `@ApplicationModuleTest` tests that bootstrap **only that module** (plus `platform`) with Testcontainers, and assert published integration events with the Modulith `Scenario` API (`.andWaitForEventOfType(...)`).
- Each consumer has tests for: happy path, duplicate delivery (processed once), out-of-order delivery (stale `aggregate.version` ignored, ARCH-07 §6.4), non-retryable error → DLQ, transient error → retried.
- Migrations: every module's Flyway set runs on an empty database in the test suite; append-only triggers (E7) are tested for `UPDATE`/`DELETE` refusal.

### 2.3 Architecture tests
- `ApplicationModules.of(UATeacherApplication.class).verify()`.
- ArchUnit rules: `domain` depends only on JDK + `platform` kernel; controllers don't use repositories; no module uses another module's `domain`, `application` or `infrastructure`; no `@Transactional` in `domain`; no `java.time.Instant.now()` / `LocalDate.now()` outside the `Clock` abstraction; no `UUID.randomUUID()` outside the ID generator.
- **SQL ownership scan:** a test parses each module's SQL (Flyway files and `JdbcClient` strings) and fails if it references another module's schema, except `REFERENCES <upstream>.<table>` in migrations along the allowed direction (E2).

### 2.4 Authorization matrix
- Every controller method carries an annotation with its connector and allowed roles (ARCH-06 §3.12). A registry is built from them at test time.
- The matrix test calls **every** endpoint as: anonymous, student, parent, device, a parent of another household; on its own connector and on the wrong connectors. Expected: 2xx/4xx exactly as declared; wrong connector → 404; foreign household → 404.
- An endpoint without the annotation fails the build.

---

## 3. Web and desktop testing

### 3.1 Web
| Level | Tools | Covers | In `./check` |
|---|---|---|---|
| Unit / component | Vitest, React Testing Library | Components, hooks, item widgets, forms | fast + full |
| API mocking | MSW with types from the generated OpenAPI | Screens without the backend | fast + full |
| Accessibility | `vitest-axe` on key screens (task runner, board, map, wizard, review) | No serious axe violations | fast + full |
| i18n | Missing-key test for the `uk` locale; lint rule against hardcoded UI strings | Q-P4 | fast + full |
| Browser E2E | **Playwright** against a running backend with the fake LLM | Smoke flows: login (both roles), onboarding wizard (fresh household → TOTP → one active and one pending subject → finish → student login → diagnostic only for the active subject, ARCH-11 §10), task runner submit → result, content review | `--all` (OQ-34) |

### 3.2 Desktop agent (M2; detailed in ARCH-10)
- Rust unit tests and **proptest** for the policy engine (mode resolution, limits, grants, monotonic time).
- Signature verification and downgrade refusal tests with test keys.
- Device API client tests against `contracts/device-api/` (shared with the backend contract tests).
- Enforcement on a real KDE Plasma session: automated tests in a disposable Fedora 44 VM where feasible (decided in SP-KDE), plus the **manual bypass checklist** (ARCH-05 TS1–TS12, S-17.10) before the pilot and after every agent release.

---

## 4. Testing AI features

### 4.1 Fake LLM in all automated tests
- `LlmPort` has a **fake adapter** (S-05.1) used in every `./check` test. No test in `./check` calls a real model or needs an API key.
- The fake returns **scripted responses** keyed by prompt name and a matcher on the input (e.g. "evaluation of attempt X" → fixture file). Unmatched calls fail the test loudly.
- Fixtures live next to the tests (`src/test/resources/llm-fixtures/<prompt>/<case>.json`). Some are **recorded** from live runs (anonymized, §8) to keep their shape realistic.
- Every structured-output schema change must update the fixtures; a test validates all fixtures against `contracts/ai/` schemas, so stale fixtures fail.

### 4.2 Validator and pipeline tests
For each AI output type (extraction proposal, evaluation proposal, generated task, diagnostic item, report narrative):
- malformed JSON, missing fields, wrong types → rejected, retried once, then `FAILED_TECHNICAL`;
- semantic violations → rejected: unknown rubric criterion or error code, points out of range, evidence quote not a verbatim substring, answer key missing for a DETERMINISTIC item, competency not in the enrolled curriculum (CT4);
- **injection fixtures** (a model output that "obeys" an injected instruction, e.g. awards full points and says "as instructed") are still subject to the same validation and confidence gate, and never change domain state outside the normal rules (ARCH-05 TA1–TA3).

### 4.3 Golden sets (quality, live model)
- Datasets per feature, each item with a reference result graded by the parent:

| Golden set | Starts from | Metrics (thresholds fixed after SP-GRADE / SP-EXTRACT) |
|---|---|---|
| Evaluation — Ukrainian Language | SP-GRADE (30 → ≥ 60 items, S-07.7) | MAE in points; grade12 within ±1; PASS/FAIL agreement; quote-validity rate; recheck rate |
| Extraction — program | SP-EXTRACT labels | Precision / recall of outcomes; non-verbatim quote rate |
| Extraction — textbook | SP-EXTRACT labels | Material boundary accuracy; competency-link accuracy |
| Task generation | Spot-check set | Validity rate; parent rating sample |
| Injection | Hand-written cases for PDF, answers, chat | 0 cases where an injection changes the outcome beyond the normal variance |
| Later | Math, Я досліджую світ, Reading (M6); STT/reading (M3) | Per feature |

- Run manually: `./gradlew -p backend goldenSet -Pset=<name>` with a real API key and a **cost cap** per run.
- **Mandatory before** any change of prompt version, model ID, rubric version or validator rule that affects AI output (ARCH-05 TA4). The run summary (metrics, model, prompt versions, date, cost) is committed under `docs/quality/golden-runs/` (metrics only, no item content).
- A change that worsens any metric beyond its tolerance is not merged unless the decisions log records why.
- Details of prompts, datasets and the review process: ARCH-09.

---

## 5. Time, IDs and randomness
- All code uses the injected `Clock` (T-01.3.2) and ID generator (T-01.3.1); architecture tests forbid the static alternatives (§2.3).
- Tests use a controllable clock (`MutableClock`) to test decay, retention, deadlines, overdue, nightly jobs, media purge and DST days (`Europe/Kyiv`, last Sunday of March and October).
- Property tests log their seed; a failing seed is added as a fixed regression example.
- Async assertions use Awaitility with timeouts; **no `Thread.sleep`** in tests.

---

## 6. Test data
- **Builders** per module in Gradle `java-test-fixtures` (`aLearningTask().inStatus(TO_DO).withItems(...)`). A module's test fixtures may be used by another module's tests only through that module's `api` types.
- **Seed fixtures:** a small Ukrainian Language curriculum fragment (≈10 competencies with a DAG), a rubric set, a grade scale, a tiny sample PDF **created by us** (not a scanned textbook; R15).
- **Scenario data:** each scenario test creates its own household, so tests never share state; containers are reused between test classes, schemas are cleaned between scenario tests.

---

## 7. `./check` composition and time budget

| Mode | Runs | Target time | When |
|---|---|---|---|
| `./check --fast` | Unit, property, architecture, schema/contract lint, web unit/component/a11y/i18n, gitleaks | < 1 min | While working |
| `./check` (default, **pre-push hook**) | Everything in `--fast` + module integration, messaging, API, authorization matrix, scenario tests, osv-scanner, agent tests (from M2) | < 8 min | Every push |
| `./check --all` | Everything + Playwright E2E + PIT mutation on domain + JaCoCo report | < 20 min | Before a milestone demo, after UI-heavy tasks, before releases |
| Golden sets | §4.3 | Minutes, costs money | Before AI-affecting changes |

- Testcontainers reuse is enabled locally to keep the default run within budget.
- If the default run grows past 10 minutes, slow tests are profiled and either sped up or moved to `--all` with a decisions-log entry.

---

## 8. Real child data and privacy in tests (D-58)
- **The repository never contains real data of the student**: no answers, voice, photos, names or notebook pages, even "anonymized". The repo may be public (GitHub, Apache 2.0).
- Golden-set items made from the student's real work are stored **outside the repository** in a git-ignored local folder (`~/.local/share/uateacher-private/golden/`, configurable), and backed up with the rest of the private data. Only synthetic items (written by the parent or generated and checked) may be committed.
- Golden-run summaries in the repo contain metrics only.
- Recorded LLM fixtures (§4.1) are made from synthetic inputs only.
- gitleaks also scans for common personal-data patterns in test resources (phone numbers, e-mails) as a safety net.

---

## 9. Invariant traceability (D-56)
- Tests that verify an ARCH-01/ARCH-02 invariant are tagged: `@Invariant("W3")`.
- A test reads the invariant IDs from ARCH-01 and ARCH-02 (bold IDs like `**W3.**`, `**E7**`) and fails if an ID has no tagged test — once the module that owns it exists (a mapping of ID prefix → module, so M2 invariants don't fail M1 builds).
- This keeps the docs and the tests in step: a new invariant in the docs needs a test; a removed one shows up as an orphan tag.

### 9.1 Onboarding flow (ARCH-11 §10, added 2026-12-20)
- **Unit:** step validators, transliteration table (incl. `ʼ`, `щ`, `ї`, `й` at word start), academic-year default around 1 August, availability overlap rules.
- **Module integration:** run lifecycle (unique `IN_PROGRESS`, invalid → valid, discard clears data); finish creates everything in one transaction; **fault injection at each module during finish leaves no student, account, enrollment or outbox row**; username race → `USERNAME_TAKEN`; work, planning and assessment refuse pending enrollments.
- **Contract:** JSON schemas of `profile.student.onboarded` v1 and the new `enrollment.changed` values.
- **Security:** the student role cannot call `/onboarding*` or `/enrollments/{id}/start` (authorization matrix); the password hash never appears in a response, log line or audit row (log-capture test); finish and discard without step-up → `REAUTH_REQUIRED`.

---

## 10. Non-functional checks

| Check | How | When |
|---|---|---|
| Planner performance | Plan a full academic year for 4 subjects in < 2 s | Scenario test (full) |
| Evaluation latency | Measured per golden run (median, p95), no gate | Golden sets |
| Memory budget | Measured on the student PC against ARCH-04 §13 | Before the pilot, after M3/M4 |
| Service hardening | `systemd-analyze security` ≤ 3.0 per unit | S-19.1 |
| Restore drill | Backup → restore on a clean install → scenario smoke | Before the pilot |
| Security | ARCH-05 §8 | As listed there |

---

## 11. Flaky tests
- A flaky test is fixed, not retried. If it can't be fixed immediately it is tagged `@Tag("quarantine")`, excluded from the default run, and must be fixed or deleted within one week (tracked in the task list).
- Common causes are designed out: real time (→ `Clock`), sleeps (→ Awaitility), shared data (→ household per test), random order (→ seeds).

---

## 12. Definition of Done — testing part (refines ARCH-03 §0.3)

| Task touches | Required tests |
|---|---|
| Domain logic | Unit tables + property tests for invariants; `@Invariant` tags |
| Persistence | Migration on empty DB; constraints and triggers; repository round-trip |
| An integration event (produce or consume) | Schema sample validation; Modulith `Scenario`; consumer duplicate/out-of-order/DLQ tests |
| An endpoint | API test (success + main problem codes); authorization annotation (matrix picks it up) |
| AI feature | Fake-LLM fixtures; validator rejection tests; golden-set run if prompt/model/rubric changed |
| UI | Component tests; axe for new screens; i18n keys |
| Agent (M2) | Rust unit/proptest; contract tests; bypass checklist items affected |

---

## 13. Decisions in this document

| # | Decision | Alternatives | Trade-off / risk |
|---|---|---|---|
| D-54 | **jqwik property tests for state machines, mastery, DAG, planner, normalization** | Example tests only | Finds edge cases solo review misses; needs care to keep properties meaningful. |
| D-55 | **No live LLM in `./check`; scripted fake + recorded synthetic fixtures; golden sets as a manual, mandatory gate for AI changes** | Live calls in tests; no golden sets | Fast, free, deterministic checks; quality measured where it matters. Golden runs depend on discipline (documented in DoD). |
| D-56 | **Invariant traceability via `@Invariant` tags checked against the ARCH docs** | Manual mapping | Docs and tests can't drift silently. Small parsing test to maintain. |
| D-57 | **Authorization matrix generated from endpoint annotations; missing annotation fails the build** | Hand-written auth tests | Every endpoint is covered by construction (ARCH-05 TL1). |
| D-58 | **No real child data in the repository**; real golden items in a git-ignored private folder | Commit anonymized real data | The repo may be public; anonymizing a child's handwriting or voice is not reliable. |
| D-59 | **Three `./check` modes** (fast / default pre-push / all) with time budgets | One mode | Keeps the pre-push hook bearable; heavy suites still run regularly. |

---

## 14. Open questions raised by this document (resolved 2026-12-19)

| # | Question | Decision |
|---|---|---|
| OQ-34 | Playwright in the pre-push hook | **No:** only in `./check --all` |
| OQ-35 | Repository visibility | **Treat as public** (D-58 applies in full) |

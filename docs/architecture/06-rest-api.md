# ARCH-06 — REST API

**Status:** Accepted 2026-12-22 as the working baseline; later changes go in as decisions-log entries
**Depends on:** [ARCH-01](01-domain-model.md), [ARCH-02](02-erd.md), [ARCH-04](04-technical-architecture.md) (connectors, D-24, D-30), [ARCH-05](05-security-privacy.md)
**Next:** ARCH-07 Event Contracts
**Machine-readable contract:** the parent API is defined in [`contracts/openapi/parent-api.yaml`](../../contracts/openapi/parent-api.yaml) (API-first, D-99); where this document and the YAML differ for the parent connector, the YAML is current.

---

## 1. Scope

This document defines:
- the **conventions** every HTTP endpoint follows: paths, JSON, errors, pagination, concurrency, idempotency, async work, server push, uploads and downloads;
- **authentication flows** for the student, the parent and the device;
- the **endpoint catalog** per connector, at resource level (method, path, purpose, milestone);
- the device API surface (its schema lives in `contracts/device-api/`, its behavior in ARCH-10).

Request and response field lists are not repeated here: the web API is code-first (D-24), and its OpenAPI is generated from the controllers. This document fixes the shape and the rules, so each task can implement its endpoints consistently.

---

## 2. Connectors and API families

| Connector | Port (127.0.0.1) | Path prefix | Clients | Auth | Spec |
|---|---|---|---|---|---|
| Student | 8080 | `/api/student/**` | Student web app | Session cookie, role `STUDENT` | Code-first OpenAPI |
| Parent | 8081 | `/api/parent/**`, `/api/admin/**` | Parent console | Session cookie (password + TOTP), role `PARENT` / `ADMIN` | Code-first OpenAPI |
| Device | 9443 | `/device/v1/**` | `uateacher-agentd` | mTLS client certificate | **Schema-first** `contracts/device-api/` |

Each connector serves the SPA's static files at `/`, except the device connector. A request for a path family on the wrong connector gets `404` (not `403`, to reveal nothing), and this is covered by the authorization matrix tests (ARCH-05 §8).

---

## 3. Conventions

### 3.1 Paths and resources
- Lowercase, kebab-case, plural nouns: `/api/parent/curriculum-versions/{id}/nodes`.
- IDs in paths are UUIDv7 strings (X1).
- Nesting at most two levels; deeper resources get their own top-level path (`/api/student/attempts/{id}`, not `/tasks/{t}/attempts/{a}/responses/...`).
- Household scope is **implicit** from the session and never appears in paths (X3). A foreign ID behaves as not found (`404`).

### 3.2 State changes are commands, not field edits (D-37)
- Domain state machines are changed only through **explicit command endpoints**: `POST /api/student/tasks/{id}/start`, `POST /api/student/attempts/{id}/submit`, `POST /api/parent/curriculum-versions/{id}/activate`.
- There is **no** `PATCH {status: ...}` anywhere. `PATCH` and `PUT` are used only for plain data (profile, availability, draft curriculum nodes, policy settings).
- A command endpoint returns the updated resource (`200`) or `202` for async work (§3.8).

### 3.3 Allowed actions (D-38)
Resources with a lifecycle include an `allowedActions` array computed by the domain for the **current actor**:

```json
{ "id": "0193…", "status": "TO_DO", "allowedActions": ["START"], … }
```

The UI shows buttons only for listed actions. The server still checks every command (W1); `allowedActions` is a convenience, never the authority.

### 3.4 JSON
| Item | Rule |
|---|---|
| Field names | `camelCase` |
| Enums | `UPPER_SNAKE` strings exactly as in ARCH-01/02 |
| Instants | ISO-8601 UTC with `Z`: `2026-12-19T14:05:00Z` |
| Local dates and times (schedule, calendar) | `2026-12-19`, `08:30`, interpreted in the household timezone, which is returned in `/me` |
| Durations | Integer seconds, field name ends in `Seconds` |
| Scores | `totalScore` 0–100 integer, `grade12` 1–12, mastery values 0.0–1.0 |
| Nulls | Omitted fields mean "not set"; `null` is not sent |
| Text content | Ukrainian from data; UI strings are localized on the client (§3.5) |

### 3.5 Errors (D-44)
RFC 9457 `application/problem+json`, with a stable machine `code`:

```json
{
  "type": "urn:uateacher:problem:task-transition-not-allowed",
  "title": "Transition not allowed",
  "status": 409,
  "code": "TASK_TRANSITION_NOT_ALLOWED",
  "detail": "Task is in REVIEW",
  "instance": "/api/student/tasks/0193…/start",
  "correlationId": "…",
  "errors": [ { "field": "responses[2].text", "code": "TOO_LONG", "params": { "max": 5000 } } ]
}
```

- The UI translates `code` and `errors[].code` through i18n keys. `title` and `detail` are English, for logs and developers.
- `detail` never contains personal data or internal state beyond what the caller may see.

| Status | Used for |
|---|---|
| 400 | Malformed request, validation errors (`errors[]`) |
| 401 | Not logged in / session expired |
| 403 | Logged in but not allowed; `REAUTH_REQUIRED` for step-up (§4.2); `CONSENT_REQUIRED` for sensor features |
| 404 | Not found, or not visible to this household/role/connector |
| 409 | Domain rule violated (`TASK_TRANSITION_NOT_ALLOWED`, `CURRICULUM_VERSION_IMMUTABLE`, `DAG_CYCLE`, `RE_EVALUATION_LIMIT_REACHED`, onboarding codes in ARCH-11 §6.3, …) |
| 412 / 428 | ETag mismatch / `If-Match` missing (§3.7) |
| 413 / 415 | Upload too large / wrong type |
| 422 | Not used (409 or 400 instead, one convention) |
| 429 | Rate limit (`Retry-After` header) |
| 503 | Dependency unavailable for a synchronous call (e.g. AI provider for a hint) with `Retry-After` |

### 3.6 Lists and pagination (D-39)
- Cursor (keyset) pagination: `?limit=50&cursor=<opaque>` → `{ "items": [...], "nextCursor": "…" }` (no `nextCursor` = last page). Default limit 50, maximum 200.
- Order is stable: by UUIDv7 (creation time) unless the endpoint documents another sort key.
- Filters are explicit, documented query parameters (`?status=IN_REVIEW&subject=UKR_LANGUAGE`). No generic query language.
- Small bounded lists (subjects, boards, enrollments) are returned whole, without pagination.

### 3.7 Optimistic concurrency (D-40)
- Mutable aggregates (profile, availability, curriculum draft nodes, policy settings, academic calendar, onboarding step data) return `ETag: "<version>"` (E6).
- `PUT`/`PATCH`/`DELETE` on them require `If-Match`; mismatch → `412`, missing → `428`.
- Command endpoints on state machines don't need `If-Match`: the domain checks the current state and returns `409` when the transition is not allowed.

### 3.8 Idempotency and async work
- **Idempotency (D-41):** `POST` commands that create something or have external effects accept `Idempotency-Key: <uuid>` (submit attempt, upload, request re-evaluation, create grant, approve emergency). The key and the response are stored for 24 h (`platform.idempotency_key`); a replay returns the stored response. The web client always sends one for these.
- **Async work:** long operations (document processing, extraction, evaluation, plan run) return `202 Accepted` with `Location` of a status resource. The status is also pushed over SSE (§3.9), so clients don't need to poll; polling is the fallback.

### 3.9 Server push (D-42)
- One **Server-Sent Events** stream per session: `GET /api/student/events`, `GET /api/parent/events`.
- Events are small notifications with IDs, not data: `{ "type": "evaluation.completed", "attemptId": "…" }`. The client refetches the resource (TanStack Query invalidation).
- Student event types (M1): `evaluation.completed`, `evaluation.inconclusive`, `task.statusChanged`, `schedule.updated`, `session.lockImminent` (M2: the agent reported a coming lock; the client saves drafts immediately, S-17.8).
- Parent event types (M1): `document.statusChanged`, `proposals.ready`, `evaluation.inconclusive`, `plan.updated`, `onboarding.updated` (`{ runId, version }`, ARCH-11 §6.4); M2 adds `emergency.requested`, `device.tamper`.
- Reconnect with `Last-Event-ID`; missed events within 10 minutes are replayed, otherwise the client refetches all.
- WebSocket is not used in M1/M2. The voice loop (M3) decides in SP-SPEECH whether it needs a bidirectional stream.

### 3.10 Uploads and downloads (D-43)
- **All binary traffic goes through the backend.** No presigned object-store URLs are given to browsers: the object store port is blocked for the student UID (D-27), and proxying keeps authorization in one place.
- Uploads: `multipart/form-data`, streamed to object storage; limits and types per ARCH-05 §5.3; the response is the created resource (document version, media asset).
- Downloads: streaming `GET` with `Content-Type`, `ETag`, `Cache-Control: private`, and `Range` support (audio, PDF). Page images: `GET …/document-versions/{id}/pages/{n}` returns WebP.

### 3.11 Rate limits
| Endpoint group | Limit (initial) |
|---|---|
| Login, TOTP | 5 failures → lockout 5 min, doubling (ARCH-05 §5.1) |
| Hint requests | 10 per attempt |
| Tutor messages (M3) | Per-student daily token budget (S-05.4) |
| Uploads | 30 per hour per user |
| Everything else | 30 requests/s per session (protects the single PC from a runaway client) |

### 3.12 OpenAPI and the generated client
- springdoc generates OpenAPI for the student and parent groups separately.
- The build exports them to `web/src/api/openapi-{student,parent}.json`; `openapi-typescript` generates types; `./check` fails if the generated files are stale.
- Swagger UI is enabled only in the `dev` profile.
- Every controller method declares its **role and connector** (annotation), which feeds the authorization matrix test.

---

## 4. Authentication flows

### 4.1 Student (connector 8080)
```
POST /api/student/auth/login   { username, password }      → 200 + Set-Cookie, body = /me
POST /api/student/auth/logout                                → 204
GET  /api/student/me                                          → { studentId, firstName, grade, timezone, locale, features }
```
- CSRF: the server sets an `XSRF-TOKEN` cookie; the client echoes it as `X-XSRF-TOKEN` on unsafe methods.
- A student exists only after onboarding finishes (ARCH-11, D-71). `403 ONBOARDING_INCOMPLETE` is kept for M2: when the console setting "allow the app before device setup is done" is off and the OS part (S-19.8) is not finished (ARCH-11 §8.3).

### 4.2 Parent (connector 8081)
```
POST /api/parent/auth/login        { email, password }     → 200 { challengeId, totpRequired: true }
POST /api/parent/auth/totp         { challengeId, code }   → 200 + Set-Cookie, body = /me
POST /api/parent/auth/logout                                → 204
GET  /api/parent/me                                         → { parentId, roles, householdId, timezone, onboardingComplete }
POST /api/parent/auth/reauth       { password | totpCode } → 204 (step-up valid 5 min)
```
- First login of a new parent (no TOTP yet): `totpRequired: false, totpSetupRequired: true` → the console goes to TOTP setup before anything else (T-02.2.3).
- **Step-up re-authentication (D-45):** sensitive commands (consents, OS provisioning, policy publish, account changes, device revoke) return `403 REAUTH_REQUIRED` if there was no `reauth` in the last 5 minutes.

### 4.3 Device (connector 9443)
- Enrollment: `POST /device/v1/enrollments` with the one-time enrollment code and a CSR; the only endpoint allowed without a client certificate. Returns the client certificate and the backend's policy-signing public key.
- After that, every request needs the client certificate; the device ID comes from the certificate, never from the request body.

---

## 5. Endpoint catalog — student API (8080)

Prefix `/api/student`. M = milestone.

| Method | Path | Purpose | M |
|---|---|---|---|
| GET | `/me` | Session info | M0 |
| GET | `/today` | Today's schedule items, open tasks with deadlines, next break | M1 |
| GET | `/schedule?from&to` | Schedule items in a range | M1 |
| GET | `/boards` | Subject boards with counts per status | M1 |
| GET | `/boards/{boardId}/tasks?status` | Tasks of a board (cards) | M1 |
| GET | `/tasks/{taskId}` | Task with items (**no answer keys**), materials, `allowedActions` | M1 |
| POST | `/tasks/{taskId}/start` | `TO_DO`/`REWORK` → `IN_PROGRESS`; creates the attempt | M1 |
| GET | `/tasks/{taskId}/attempts` | Attempt history with effective results | M1 |
| GET | `/attempts/{attemptId}` | Attempt with saved responses | M1 |
| PUT | `/attempts/{attemptId}/responses/{itemId}` | Autosave one response (draft only) | M1 |
| POST | `/attempts/{attemptId}/submit` | Submit → `REVIEW`; `202` (evaluation runs async) | M1 |
| POST | `/attempts/{attemptId}/hints` | Trainer hint for an item; refused in Examiner (A5) | M1 |
| GET | `/attempts/{attemptId}/evaluation` | Effective evaluation: grade, criteria, errors, evidence quotes, explanation, next action, or `INCONCLUSIVE` status | M1 |
| GET | `/materials/{materialId}` | Material text and page references | M1 |
| GET | `/document-versions/{id}/pages/{n}` | Page image of an active textbook in an enrolled subject (Q-C2) | M1 |
| GET | `/knowledge-map?subject` | Map cells (competency, level, flags) | M1 |
| GET | `/competencies/{competencyId}` | Level, explanation, recent evidence (child-friendly) | M1 |
| GET | `/diagnostics/current` | Active diagnostic session and next item | M1 |
| POST | `/diagnostics/{sessionId}/self-report` | "What I did recently" (weight 0) | M1 |
| POST | `/diagnostics/{sessionId}/items/{itemId}/answer` | Answer a diagnostic item; returns the next item | M1 |
| GET | `/events` | SSE stream | M1 |
| POST | `/tutoring/sessions` | Start a session (mode, optional task) | M3 |
| POST | `/tutoring/sessions/{id}/messages` | Send a message (text or audio asset) | M3 |
| POST | `/tutoring/sessions/{id}/end` | End the session | M3 |
| POST | `/media` | Upload audio or photo (consent-checked) | M3 |
| GET | `/reading/next` | Next reading passage and interaction mode | M3 |
| POST | `/reading/sessions` | Submit a read-aloud recording; `202` | M3 |
| GET | `/reading/sessions/{id}` | Reading metrics and comprehension result | M3 |

---

## 6. Endpoint catalog — parent API (8081)

Prefix `/api/parent` unless noted. 🔒 = step-up re-authentication required (D-45).

### 6.1 Account, household, onboarding
| Method | Path | Purpose | M |
|---|---|---|---|
| GET | `/me` | Session info | M0 |
| POST | `/me/totp/setup` · `/me/totp/confirm` | TOTP enrollment (QR, confirm with first code) | M0 |
| GET · POST | `/parents` | List parents · invite another parent 🔒 (equal rights, Q-P2) | M1 |
| GET | `/onboarding` | Current run, step statuses and data (never the password hash: `passwordSet`), `allowedActions`; creates the run on first call; `404 ONBOARDING_NOT_AVAILABLE` if a student exists (ARCH-11 §6) | M1 |
| PUT | `/onboarding/steps/{stepKey}` | Save one step's draft (`If-Match`); invalid data is saved with status `INVALID` and `errors[]` (D-76) | M1 |
| POST | `/onboarding/steps/{stepKey}/skip` | Skip an optional step (`NOTIFICATIONS`) | M1 |
| GET | `/onboarding/suggestions/username?firstName=` | Transliterated username suggestion + availability | M1 |
| GET | `/onboarding/options/subjects?grade=` | MVP subjects with active versions and textbooks | M1 |
| POST | `/onboarding/complete` | Finish 🔒 (`If-Match`): re-validates all steps, creates everything in one transaction, publishes `profile.student.onboarded`; `409 ONBOARDING_STEPS_INVALID` on failure | M1 |
| DELETE | `/onboarding` | Discard the run 🔒; clears the draft | M1 |
| GET | `/students` | Students of the household (one in the MVP) | M1 |
| GET · PUT | `/students/{id}/profile` | Profile, grade | M1 |
| PUT | `/students/{id}/credentials` | Reset the student's password 🔒 | M1 |
| GET · PUT | `/students/{id}/availability` | Availability windows and workload caps | M1 |
| GET | `/students/{id}/consents` | Consents with text versions | M1 |
| POST | `/students/{id}/consents` | Grant a consent 🔒 | M1 |
| POST | `/consents/{consentId}/revoke` | Revoke 🔒 (`DEVICE_MONITORING` → unenroll warning, OQ-29) | M1 |

### 6.2 Curriculum and enrollment
| Method | Path | Purpose | M |
|---|---|---|---|
| GET | `/subjects` | Subject catalog | M1 |
| GET · POST | `/curricula` | Curricula · create | M1 |
| POST | `/curricula/{id}/versions` | New DRAFT version | M1 |
| GET | `/curriculum-versions/{id}` | Version with node tree and competencies | M1 |
| POST | `/curriculum-versions/{id}/import` | Import a seed file into DRAFT | M1 |
| POST · PATCH · DELETE | `/curriculum-versions/{id}/nodes`, `/curriculum-nodes/{nodeId}` | Edit nodes (DRAFT only) | M1 |
| POST · PATCH · DELETE | `/curriculum-nodes/{nodeId}/competencies`, `/competencies/{id}` | Edit competencies (DRAFT only) | M1 |
| POST · DELETE | `/competencies/{id}/dependencies`, `/competency-dependencies/{id}` | Edit the DAG; cycles → `409 DAG_CYCLE` | M1 |
| POST | `/curriculum-versions/{id}/activate` | Validate and activate | M1 |
| GET · POST | `/students/{id}/enrollments` | Enrollments · enroll (with a version → `ACTIVE`; without → `PENDING_CURRICULUM`, ARCH-11 §3.3) | M1 |
| POST | `/enrollments/{id}/start` | Start a pending enrollment with `curriculumVersionId`, optional `textbookDocumentId`; never automatic (OQ-47); `409 ENROLLMENT_NOT_PENDING`, `409 CURRICULUM_VERSION_NOT_ACTIVE` | M1 |
| POST | `/enrollments/{id}/end` | End an enrollment (a pending one is cancelled) | M1 |
| GET · POST | `/curriculum-versions/{id}/mappings` | Competency mapping between versions | M6 |

### 6.3 Documents and content review
| Method | Path | Purpose | M |
|---|---|---|---|
| GET · POST | `/documents` | Documents · upload a new document (multipart: file, type, hints) | M1 |
| GET | `/documents/{id}` | Document with versions and status | M1 |
| POST | `/documents/{id}/versions` | Upload a replacement version | M6 |
| GET | `/document-versions/{id}/pages/{n}` | Page image | M1 |
| GET | `/document-versions/{id}/proposals?status&kind&sort=risk` | Proposals for review | M1 |
| POST | `/proposals/{id}/approve` · `/edit` · `/reject` | Review one proposal | M1 |
| POST | `/document-versions/{id}/proposals/bulk-approve` | Approve high-confidence items (filter in body) | M1 |
| POST | `/document-versions/{id}/complete-review` | Finish review → document `ACTIVE` | M1 |
| GET | `/materials?competency&document` | Accepted materials | M1 |

### 6.4 Progress, tasks, assessment
| Method | Path | Purpose | M |
|---|---|---|---|
| GET | `/students/{id}/overview` | Dashboard: map summary, recent evaluations, inconclusive, blocked, overdue | M1 |
| GET | `/students/{id}/knowledge-map?subject` | Map | M1 |
| GET | `/students/{id}/competencies/{cid}` | Level, mastery explanation, evidence list | M1 |
| GET | `/students/{id}/tasks?status&subject&overdue` | Tasks | M1 |
| GET | `/tasks/{taskId}` | Task incl. answer keys and rubric (OQ-31) | M1 |
| GET | `/tasks/{taskId}/history` | Status timeline with actors and reasons | M1 |
| GET | `/evaluations/{id}` | Full evaluation incl. model/prompt versions and superseded chain | M1 |
| POST | `/attempts/{attemptId}/re-evaluation-requests` | One per attempt (T2); `202` | M1 |
| POST | `/students/{id}/gating-overrides` | Unblock access to a competency (audited) | M1 |
| POST | `/gating-overrides/{id}/revoke` | Revoke an override | M1 |
| POST | `/students/{id}/diagnostics` | Start or restart a diagnostic for a subject | M1 |

### 6.5 Planning
| Method | Path | Purpose | M |
|---|---|---|---|
| GET · PUT | `/academic-calendar` | Year, terms, holidays, assessment dates | M1 |
| GET | `/students/{id}/schedule?from&to` | Schedule | M1 |
| POST | `/students/{id}/plan-runs` | Manual replan; `202` | M1 |
| GET | `/plan-runs/{id}` | Run result and explanation | M1 |
| POST | `/schedule-items/{id}/lock` · `/unlock` | Fix an item | M1 |
| POST | `/students/{id}/days/{date}/cancel` | Cancel a day (illness, outage — R13) | M1 |
| GET | `/students/{id}/coverage` | Program coverage by subject | M1 |

### 6.6 Device (M2)
| Method | Path | Purpose |
|---|---|---|
| GET | `/devices` · `/devices/{id}` | Devices, status, last seen, agent version |
| POST | `/devices/{id}/revoke` | Unenroll 🔒 |
| POST | `/devices/{id}/provisioning` | Confirm OS onboarding steps (S-19.8) 🔒; creates a signed command |
| GET · PUT | `/policy-settings` | Settings being edited (`If-Match`) |
| POST | `/policy-settings/publish` | Compile and sign a new PolicyVersion 🔒 |
| GET | `/policy-versions` · `/policy-versions/{v}` | Published versions |
| GET · POST · PATCH | `/apps`, `/apps/{id}` | App catalog |
| GET | `/apps?status=SUGGESTED` | Unknown executables to classify |
| POST | `/apps/{id}/classify` | Set category (fast path from a blocked-app notification) |
| POST | `/devices/{id}/grants` | Grant extra minutes, unlock app, extend window |
| GET | `/usage?from&to&groupBy` | Usage by app, category, mode |
| GET | `/emergency-requests?status` | Requests |
| POST | `/emergency-requests/{id}/approve` · `/deny` | Decide |

### 6.7 Parent channel and reports
| Method | Path | Purpose | M |
|---|---|---|---|
| POST | `/telegram/pairing-codes` | New one-time pairing code | M1 |
| GET · DELETE | `/channel-bindings`, `/channel-bindings/{id}` | Bindings · unbind | M1 |
| GET | `/notifications` | Sent notifications | M1 |
| GET | `/reports` · `/reports/{id}` | Reports | M1 |
| GET | `/events` | SSE stream | M1 |

### 6.8 Admin (`/api/admin`, connector 8081, role `ADMIN`)
| Method | Path | Purpose | M |
|---|---|---|---|
| GET | `/audit?entityType&entityId&from&to` | Audit log | M0 |
| POST | `/audit/verify` | Verify the hash chain | M0 |
| GET | `/events/failed` · POST `/events/failed/{id}/retry` | Dead-lettered events | M0 |
| GET | `/ai/invocations?feature&from&to` | Model invocations, cost | M0 |
| GET | `/health` | Store and dependency health | M0 |

---

## 7. Device API (9443) — surface

Prefix `/device/v1`. Schema-first in `contracts/device-api/device-api.yaml`; behavior, timing and offline rules in ARCH-10. The agent is always the client (D-28).

| Method | Path | Purpose |
|---|---|---|
| POST | `/enrollments` | Enroll with the one-time code + CSR (no client cert) |
| GET | `/policy?known={version}&wait=30` | Long poll: returns a newer signed PolicyVersion or `304` |
| GET | `/commands?wait=30` | Long poll: signed grants, provisioning commands, key rotation |
| POST | `/commands/{id}/result` | Result of a command |
| POST | `/usage` | Batch of usage intervals (idempotent by agent IDs) |
| POST | `/enforcement-events` | Batch of enforcement and tamper events |
| POST | `/unknown-executables` | Report unknown executables |
| POST | `/heartbeat` | Liveness, agent version, current mode, coming lock time |
| POST | `/emergency-requests` | Student asked for emergency unlock (online path) |
| POST | `/emergency-uses` | Offline TOTP unlocks used (synced later) |
| GET | `/time` | Trusted server time (portability, C6) |

Versioning: `/device/v1` changes only additively; a breaking change is `/device/v2`, and the backend serves both for one release (ARCH-04 §7).

---

## 8. Changes to earlier documents

- **ARCH-03 T-04.6.1** said "page image API (presigned, short-lived)". Because of D-27 (object store blocked for the student UID) and D-43, page images are **streamed by the backend**. T-04.6.1 is updated accordingly.
- `platform.idempotency_key` is a new table, added to ARCH-02 §4. Same key with a different request body → `409 IDEMPOTENCY_KEY_REUSED`. Purged after 24 h.
- **2026-12-20, from ARCH-11 (CH-11.4):** onboarding endpoints in §6.1, pending-enrollment start in §6.2, `ONBOARDING_INCOMPLETE` narrowed in §4.1, SSE `onboarding.stepCompleted` renamed `onboarding.updated` in §3.9. New error codes: `ONBOARDING_NOT_AVAILABLE`, `ONBOARDING_NOT_IN_PROGRESS`, `ONBOARDING_STEPS_INVALID`, `USERNAME_TAKEN`, `ENROLLMENT_NOT_PENDING`, `CURRICULUM_VERSION_NOT_ACTIVE` (ARCH-11 §6.3).

---

## 9. Decisions in this document

| # | Decision | Alternatives | Trade-off / risk |
|---|---|---|---|
| D-36 | **No version in web API paths; device API versioned (`/device/v1`)** | Version everything | The SPA ships in the same jar as the API, so they always match. The agent has its own release cycle and needs a stable contract. |
| D-37 | **State changes only through command endpoints**; no `PATCH status` | Generic PATCH on resources | Mirrors the domain's authority table (W1); clear audit and errors. More endpoints. |
| D-38 | **`allowedActions` on lifecycle resources**, computed by the domain for the actor | UI duplicates the rules | One source of truth for what the UI offers; the server still enforces. |
| D-39 | **Cursor pagination**, explicit filters | Offset pagination; a query language | Stable under inserts (UUIDv7 order). Can't jump to page N — not needed. |
| D-40 | **ETag / If-Match on mutable aggregates** | Last write wins | Two parents editing settings can't overwrite each other silently (Q-P2). |
| D-41 | **Idempotency-Key on creating / external-effect commands** | Rely on natural idempotency only | Double clicks and retries after a timeout are safe. A small table. |
| D-42 | **SSE for server push**, events carry IDs only | WebSocket; polling | Simple over plain HTTP, works with the session cookie, auto-reconnect. One-way only; voice in M3 may need more (decided in SP-SPEECH). |
| D-43 | **All binaries proxied by the backend**, no presigned URLs to browsers | Presigned object-store URLs | Required by D-27; one authorization point. Backend handles the bytes (fine at one-household scale). |
| D-44 | **Stable problem `code`s, UI localizes**, English `title`/`detail` | Localized messages from the server | The UI owns the Ukrainian wording; codes are testable. |
| D-45 | **Step-up re-authentication** (password or TOTP, valid 5 min) for sensitive parent commands | TOTP on login only | Protects against an unattended unlocked parent session. One extra prompt for rare actions. |

---

## 10. Open questions raised by this document (resolved 2026-12-19)

| # | Question | Decision |
|---|---|---|
| OQ-30 | Who gets the `ADMIN` role | **Every parent** (equal rights, Q-P2) |
| OQ-31 | Parents see answer keys and rubrics in the console | **Yes** (never in the student API) |

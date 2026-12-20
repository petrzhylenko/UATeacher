# ARCH-11 — Student Onboarding Flow

**Status:** Accepted 2026-12-20 (all proposals accepted; changes in §11 applied). §9 (OS part) is completed in ARCH-10
**Depends on:** [ARCH-01](01-domain-model.md), [ARCH-02](02-erd.md) §5, §6, [ARCH-03](03-epics.md) S-02.5, S-19.8, [ARCH-04](04-technical-architecture.md) §9.2, [ARCH-05](05-security-privacy.md) §consents, [ARCH-06](06-rest-api.md) §4, §6.1, [ARCH-07](07-event-contracts.md) §7.1, §7.2
**Requested:** 2026-12-19 (R-NEW-1, OQ-18). Decisions 2026-12-20: OQ-42…OQ-52 (§13)
**Next:** the OS part (§9) is finished in ARCH-10 after SP-KDE

---

## 1. Scope

The guided first-start flow in which a parent creates the student and configures everything the student needs before using UATeacher. It has two parts:

| Part | Milestone | Where it runs | Story |
|---|---|---|---|
| **App part** — student data, login, subjects, availability, consents | M1 | Parent console (8081), wizard | S-02.5 |
| **OS part** — Linux student account, device policy, browser policies, checklist | M2 | Parent console → signed command → `uateacher-agentd` (root) | S-19.8 |

Out of scope: install and the household/first-parent bootstrap (`uateacher-setup`, T-02.1.3, ARCH-04 §9.2). Also out of scope: inviting a second parent (`POST /parents` after onboarding), and more than one student (the MVP has one; §12 OQ-49).

### 1.1 Principles
1. **No half-made student.** Steps save only a draft. The student, their login, enrollments, availability and consents are created in **one transaction when the parent finishes** (OQ-43).
2. **The wizard owns only its progress.** Each piece of data is validated by the module that owns it (profile, iam, curriculum), through that module's API, both when a step is saved and again at finish.
3. **Missing content never blocks onboarding.** A subject without an active curriculum version becomes a **pending enrollment**. It starts later, when the parent activates it (OQ-42).
4. **No consent is required in M1** (OQ-44). Each consent is shown with its text, and the parent can grant or skip it. The OS part in M2 requires `DEVICE_MONITORING`.
5. **No secret in a draft.** The student's password is hashed (Argon2id) at the moment step 2 is saved; the plain text is never stored.

---

## 2. Preconditions and entry

```mermaid
flowchart TD
  A[uateacher-setup: household + first parent] --> B[Parent logs in on 8081]
  B --> C{TOTP set up?}
  C -- no --> D[TOTP setup, T-02.2.3] --> E
  C -- yes --> E{Household has a student?}
  E -- no --> F[Onboarding wizard, app part]
  E -- yes --> G[Console home]
  F --> H[Finish → student created → StudentOnboarded]
  H --> G
  G -. M2, device enrolled, OS part not done .-> I[Device setup, OS part]
```

- **First-start detection:** `GET /api/parent/me` returns `onboardingComplete=false` while the household has no student. The console then sends every route except logout, TOTP setup and `/onboarding` to the wizard.
- **Parents:** any parent of the household can open, continue or finish the wizard. Two parents editing at once is handled with ETags (§6). In the MVP there is usually only one parent at this stage.
- **Student side:** until a student exists there is no student login to block. `ONBOARDING_INCOMPLETE` (ARCH-06 §4.1) is kept for the case in §8.3.

---

## 3. Steps (app part)

| # | Step key | Content | Required | Owner module (validation) |
|---|---|---|---|---|
| 1 | `STUDENT` | First name, last name, birth date, current grade | Yes | profile |
| 2 | `CREDENTIALS` | App username and password | Yes | iam |
| 3 | `SUBJECTS` | Subjects, grade per subject, curriculum version and textbook if available, otherwise pending | Yes (≥ 1 subject) | curriculum |
| 4 | `AVAILABILITY` | Weekly windows, daily cap, caps per subject | Yes (≥ 1 learning window) | profile |
| 5 | `CONSENTS` | All consent types with their texts: grant or skip each. Data-processing notice (P10) | Notice only (P10) | profile |
| 6 | `REVIEW` | Summary of all steps, edit links, **Finish** (step-up) | — | onboarding |
| (opt) | `NOTIFICATIONS` | Link a Telegram account for daily reports (P11) | No | comms |

The steps can be visited in any order after step 1 is saved. Finish needs all required steps to be `VALID`. The stepper shows each step's status (`NOT_STARTED`, `VALID`, `INVALID`, `SKIPPED` for optional ones).

### 3.1 Step 1 — `STUDENT`
| Field | Rule |
|---|---|
| `firstName` | Required, 1–50 chars, Ukrainian or Latin letters, apostrophe (`'` `ʼ` `’` saved as `ʼ`), hyphen |
| `lastName` | Optional, same rule |
| `birthDate` | Optional. If given: age 6–19 on the day it is entered (warning only, not an error) |
| `currentGrade` | Required, 2–12 (Q-S1) |

The name is shown only to the parents and the student. It is never sent to the AI (ARCH-05: replaced by a role word).

### 3.2 Step 2 — `CREDENTIALS`
| Field | Rule |
|---|---|
| `username` | Required, 3–32 chars, `[a-z0-9._-]`, starts with a letter, unique across `iam.user_account`. **Suggested** from `firstName` by the official Ukrainian transliteration (КМУ №55, 2010): "Олеся" → `olesia` |
| `password` | Required, policy OQ-46: ≥ 8 chars, not equal to the username, not in a small built-in list of common passwords, no forced rotation. Entered twice in the UI only; the API takes it once |

- On save, the server checks uniqueness ("soft" check, can change before finish) and stores only the Argon2id hash in the draft.
- At finish, the username is checked again under the unique constraint. If it was taken in between: `409 USERNAME_TAKEN`, and the wizard opens step 2.
- Step 2 can be saved again without re-entering the password (`password` omitted = keep the stored hash).

### 3.3 Step 3 — `SUBJECTS` (pending enrollments, OQ-42)
For each MVP subject (Q-S2b: Ukrainian Language, Mathematics, Я досліджую світ / Природничі науки, Reading / Literature) the parent can switch it on and choose:

| Field | Rule |
|---|---|
| `subjectCode` | From `curriculum.subject` (seeded catalog) |
| `grade` | Default `currentGrade`; allowed `currentGrade - 1 … currentGrade + 1` (boundary year, Q-S1b) |
| `academicYear` | Default: the current school year in the household timezone (from 1 August: `YYYY/YYYY+1`) |
| `curriculumVersionId` | Optional. Offered only if an **active** curriculum version covers this subject and grade |
| `textbookDocumentId` | Optional; an active `TEXTBOOK` document of that version |

The result for each subject at finish:
- **Version chosen** → enrollment `ACTIVE` → `curriculum.enrollment.changed (STARTED)` → the diagnostic for that subject starts (existing consumers).
- **No version (none exists yet, or the parent did not pick one)** → enrollment `PENDING_CURRICULUM`. No board, no plan, no diagnostic for that subject yet.

The step shows a short Ukrainian note for pending subjects: "Програма ще не завантажена. Предмет почне працювати, коли ви завантажите й перевірите програму." with a link to the curriculum page (opens after onboarding).

**Starting a pending enrollment** (outside the wizard): when a curriculum version that covers a pending subject and grade is activated, the console shows "можна розпочати" on the enrollment, and the parent confirms with `POST /enrollments/{id}/start` (choosing the version and the textbook). The pending enrollment becomes `ACTIVE`, and `enrollment.changed (STARTED)` is published. There is no automatic start, because two versions may cover one grade (Q-S1b) and the textbook is a parent choice (OQ-47).

### 3.4 Step 4 — `AVAILABILITY`
| Field | Rule |
|---|---|
| `windows[]` | `weekday` 1–7, `startTime` < `endTime`, `kind` `LEARNING_AVAILABLE` / `UNAVAILABLE`. Windows of one kind may not overlap on a day. At least one `LEARNING_AVAILABLE` window |
| `dailyLearningCapMinutes` | 15–360, default 180 |
| `subjectCaps` | Optional, minutes per subject ≤ the daily cap |

Templates make the first entry fast: "Школа пн–пт 8:30–14:00" (`UNAVAILABLE`) and "Навчання пн–пт 15:30–18:00" (`LEARNING_AVAILABLE`), both editable.

### 3.5 Step 5 — `CONSENTS`
- All six types from ARCH-02 (`DEVICE_MONITORING`, `MICROPHONE`, `CLOUD_SPEECH`, `CAMERA_PRESENCE`, `CAMERA_READING`, `MEDIA_RETENTION`), each with its current Ukrainian text and version, and the milestone in which its feature arrives ("знадобиться з M2" in user words: "знадобиться, коли з'явиться керування комп'ютером").
- Each one is **Grant** or **Not now**. None is required to finish (OQ-44). Every one can be granted later on the consents page.
- Granting a consent inside the wizard only records the choice in the draft. The consent records are created at finish, under the finish step-up (§6).
- **P10 (accepted 2026-12-20, OQ-51): a required data-processing notice.** One screen states which data goes to the AI provider (task text, answers, material snippets; never the name, birth date or audio, ARCH-05 §6) and that the AI grades the student's work. The parent ticks "Ознайомлений(-а)". This is an **acknowledgement of a notice**, not a consent type: it is stored in the audit log with its text version and does not switch any feature. It is the only required item in this step. Without P10, ARCH-05's "parents informed in onboarding" has no record.

### 3.6 Step 6 — `REVIEW`
- Read-only summary of all steps, with an "Змінити" link to each step.
- Lists what will be created and which subjects stay pending.
- **Finish** calls `POST /onboarding/complete`. It needs step-up re-authentication (D-45), because it creates credentials and consents.

### 3.7 Optional step — `NOTIFICATIONS` (P11, accepted 2026-12-20, OQ-52)
Telegram pairing (existing `iam.channel_binding` flow, pairing code). It can be skipped. Without it, daily reports have nowhere to go, so the console home shows a reminder until a channel is linked. The pairing is a separate command that takes effect at once and is not part of the finish transaction (it concerns the parent, not the student).

---

## 4. State model

### 4.1 Onboarding run
```mermaid
stateDiagram-v2
  [*] --> IN_PROGRESS : first GET /onboarding (no student in household)
  IN_PROGRESS --> IN_PROGRESS : save step
  IN_PROGRESS --> COMPLETED : complete (all required steps VALID, step-up)
  IN_PROGRESS --> DISCARDED : discard (DELETE /onboarding)
  DISCARDED --> [*]
  COMPLETED --> [*]
```
- At most one `IN_PROGRESS` run per household.
- `DISCARDED` deletes the step data (it may hold the password hash) and keeps the row for audit. A new run starts on the next `GET`.
- A `COMPLETED` run is read-only. Its draft data is **cleared at completion**; from then on, the domain tables are the source of truth.

### 4.2 Step status
`NOT_STARTED` → `VALID` | `INVALID` (saved but fails validation; the draft is kept so the parent does not lose input) → `VALID` after a fix. Optional steps can also be `SKIPPED`.

At finish all required steps are **re-validated**, because data can change in between (username taken, curriculum version archived, consent text version replaced). A step that fails becomes `INVALID`, and the response lists it (§6.2).

### 4.3 Enrollment (change to ARCH-01/02)
```
PENDING_CURRICULUM ──start (parent picks version)──▶ ACTIVE ──▶ PAUSED / COMPLETED
PENDING_CURRICULUM ──cancel──▶ (row ended, status COMPLETED with ended_on, no board ever created)
```

---

## 5. Data (changes to ARCH-02)

### 5.1 New table `profile.onboarding_run`
(T-02.5.1 called it `onboarding_progress`; renamed because a row is one run.)
```
profile.onboarding_run
  id uuid PK, household_id FK→iam.household NN
  status       text NN CHECK IN (IN_PROGRESS, COMPLETED, DISCARDED)
  steps        jsonb NN DEFAULT '{}'   -- {stepKey: {status, data, savedAt, savedByParentId}}; cleared at COMPLETED/DISCARDED
  student_id   uuid ? FK→profile.student   -- set at COMPLETED
  started_by_parent_id uuid NN, completed_by_parent_id uuid ?
  started_at, completed_at ?, discarded_at ?
  created_at, updated_at, version        -- version → ETag
  UNIQUE (household_id) WHERE status = 'IN_PROGRESS'
  CHECK (status <> 'COMPLETED' OR student_id IS NOT NULL)
```
- `steps.CREDENTIALS.data` holds `username` and `passwordHash` only.
- `steps` is validated against a JSON schema per step key on write (the same schemas as the API DTOs).

### 5.2 Changes to `curriculum.enrollment`
```
  curriculum_subject_id FK ?          -- was NN; null only while PENDING_CURRICULUM
  status text NN CHECK IN (PENDING_CURRICULUM, ACTIVE, PAUSED, COMPLETED)
  CHECK (status = 'PENDING_CURRICULUM' OR curriculum_subject_id IS NOT NULL)
  UNIQUE (student_id, subject_id) WHERE status IN ('PENDING_CURRICULUM', 'ACTIVE')   -- C2, widened
```
`subject_id` is already on the table (denormalized), so a pending enrollment still knows its subject. Downstream rows (`planning.learning_plan`, boards, diagnostic sessions) refer to an enrollment only after it is `ACTIVE`; their services refuse a pending one (test).

### 5.3 Audit actions (`platform.audit_log`, actor = parent)
`ONBOARDING_STARTED`, `ONBOARDING_STEP_SAVED` (step key and status only, **never** field values), `ONBOARDING_DISCARDED`, `ONBOARDING_COMPLETED` (student ID, enrollment IDs, consent IDs), `DATA_NOTICE_ACKNOWLEDGED` (text version, P10), plus the domain actions that finish already writes (`STUDENT_CREATED`, `CONSENT_GRANTED`, …).

---

## 6. API (changes to ARCH-06 §6.1)

| Method | Path | Purpose | Notes |
|---|---|---|---|
| GET | `/onboarding` | Current run with step statuses, step data (password hash never returned: `passwordSet: true`), `allowedActions` (`SAVE`, `COMPLETE`, `DISCARD`) | Creates the run on first call if the household has no student. `404 ONBOARDING_NOT_AVAILABLE` if a student exists |
| PUT | `/onboarding/steps/{stepKey}` | Save one step's data | `If-Match` required. Returns the run (`200`) with the step's status and field `errors[]` if `INVALID`. Saving invalid data is **allowed** (draft) |
| POST | `/onboarding/steps/{stepKey}/skip` | Skip an optional step | Only `NOTIFICATIONS` |
| GET | `/onboarding/suggestions/username?firstName=` | Transliterated suggestion + availability | Read-only |
| GET | `/onboarding/options/subjects?grade=` | MVP subjects with active versions and textbooks per grade | Read-only |
| POST | `/onboarding/complete` | Finish 🔒 | `If-Match` required. See §6.2 |
| DELETE | `/onboarding` | Discard the run 🔒 | Only `IN_PROGRESS` |
| POST | `/enrollments/{id}/start` | Start a pending enrollment with `curriculumVersionId`, optional `textbookDocumentId` | Belongs to ARCH-06 §6.2; publishes `enrollment.changed (STARTED)` |

### 6.1 Example — `GET /api/parent/onboarding`
```json
{
  "id": "0193…",
  "status": "IN_PROGRESS",
  "steps": {
    "STUDENT":       { "status": "VALID", "data": { "firstName": "Олеся", "currentGrade": 4 } },
    "CREDENTIALS":   { "status": "VALID", "data": { "username": "olesia", "passwordSet": true } },
    "SUBJECTS":      { "status": "VALID", "data": { "subjects": [
                        { "subjectCode": "UKR_LANGUAGE", "grade": 4, "academicYear": "2026/2027", "curriculumVersionId": "0193…" },
                        { "subjectCode": "MATH", "grade": 4, "academicYear": "2026/2027" } ] } },
    "AVAILABILITY":  { "status": "NOT_STARTED" },
    "CONSENTS":      { "status": "NOT_STARTED" },
    "NOTIFICATIONS": { "status": "SKIPPED" }
  },
  "allowedActions": ["SAVE", "DISCARD"]
}
```
`COMPLETE` appears in `allowedActions` only when all required steps are `VALID`.

### 6.2 `POST /onboarding/complete`
1. Step-up check (`403 REAUTH_REQUIRED`), ETag check (`412`), run is `IN_PROGRESS` (`409 ONBOARDING_NOT_IN_PROGRESS`).
2. Re-validate every required step through the owner modules. On failure: `409 ONBOARDING_STEPS_INVALID` with `errors[]` per step and field; the run is updated with the new statuses, and nothing is created.
3. **One database transaction** (all modules share one PostgreSQL; each module writes only its own schema through its API, ARCH-04 §modules):
   - iam: `user_account` (role `STUDENT`, the stored hash)
   - profile: `student`, `student_profile`, `availability_window` rows
   - curriculum: enrollments (`ACTIVE` or `PENDING_CURRICULUM`)
   - profile: consents granted in step 5; audit `DATA_NOTICE_ACKNOWLEDGED`
   - onboarding: run → `COMPLETED`, `student_id` set, `steps` cleared
   - outbox: `profile.student.onboarded`, one `curriculum.enrollment.changed (STARTED)` per active enrollment, one `profile.consent.granted` per consent
4. Response `200`: `{ studentId, activeEnrollmentIds[], pendingEnrollmentIds[] }`. The console goes to the home page, which shows the next actions (upload a program for pending subjects, link Telegram, device setup in M2).

### 6.3 New error codes
| Code | Status | When |
|---|---|---|
| `ONBOARDING_NOT_AVAILABLE` | 404 | The household already has a student |
| `ONBOARDING_NOT_IN_PROGRESS` | 409 | Complete or save on a `COMPLETED`/`DISCARDED` run |
| `ONBOARDING_STEPS_INVALID` | 409 | Re-validation at finish failed (`errors[]` with `field` = `steps.CREDENTIALS.username` etc.) |
| `USERNAME_TAKEN` | 409 (finish) / field error (save) | Username not unique |
| `ENROLLMENT_NOT_PENDING` | 409 | `start` on a non-pending enrollment |
| `CURRICULUM_VERSION_NOT_ACTIVE` | 409 | The chosen version is not active (anymore) |

### 6.4 SSE
`onboarding.stepCompleted` (ARCH-06 §3.9) is renamed `onboarding.updated` with `{ runId, version }`. It comes from an in-module application event (not an integration event, so not in ARCH-07 §7). It lets a second parent's open wizard reload instead of hitting `412`.

---

## 7. Events (changes to ARCH-07 §7.1)

`profile.student.onboarded` v1 payload becomes: `studentId`, `grade`, `activeEnrollmentIds[]`, `pendingSubjectCodes[]`.

Consumers:
- **planning:** enable planning for the student (plans per active enrollment come from `enrollment.changed`).
- **comms:** notify all parents ("Обліковий запис учня створено").
- **assessment: no longer** starts diagnostics from this event. Diagnostics start only from `curriculum.enrollment.changed (STARTED)`, which already exists. This avoids two triggers for one diagnostic, and it covers pending enrollments that start later.

`curriculum.enrollment.changed` gets `change = PENDING_CREATED` and `PENDING_CANCELLED` for completeness. **knowledge** ignores them; **work** does not create a board until `STARTED`.

---

## 8. Behavior details

### 8.1 Concurrency
- Every save and the finish use `If-Match`. A second parent gets `412` and reloads (with the SSE hint, §6.4).
- The partial unique index stops two runs. Two parallel `GET`s that both try to create a run: one insert wins, and the other reads it.

### 8.2 Resume and timeouts
- Drafts do not expire. A run left `IN_PROGRESS` for 30 days shows a banner offering discard. A draft with a password hash is not kept forever without the parent seeing it (OQ-48).
- The session timeout (S-02.2) does not lose data, because every step is saved on "Далі" and on leaving the step.

### 8.3 After completion
- All data is edited on the normal console pages (profile, availability, consents, enrollments). The wizard is not shown again.
- `ONBOARDING_INCOMPLETE` on student login (ARCH-06 §4.1) stays for one case: in M2, the console setting "allow the app before device setup is done" is off (default **on** in M1, where no OS part exists). See §9.4.

### 8.4 Localization and accessibility
All wizard text is Ukrainian (i18n keys, ARCH-06 §3.5). Field errors use `errors[].code` keys. The stepper works with the keyboard alone and announces step status for screen readers (S-02.5 UI task).

---

## 9. OS part (M2, S-19.8) — outline

Detailed design goes in **ARCH-10** after SP-KDE. This section fixes only the parts that the app needs.

### 9.1 Preconditions
- App part `COMPLETED` (a `studentId` exists).
- The device is enrolled (done by `uateacher-setup`, ARCH-04 §9.2).
- `DEVICE_MONITORING` consent granted (OQ-44). If it is missing, the device-setup page asks for it first (step-up).

### 9.2 Steps
| # | Step | Who does it |
|---|---|---|
| 1 | Linux username (default = app username, checked against `^[a-z_][a-z0-9_-]{0,31}$` and existing system users) | Parent in the console |
| 2 | Review of what the agent will do: create the user without sudo, Chromium managed policies, block other browsers (incl. Flatpak Firefox), tray autostart, first policy and app catalog | Parent confirms 🔒 |
| 3 | Signed provisioning command (`POST /devices/{id}/provisioning`) → agentd verifies → runs → reports each sub-step | Backend + agentd |
| 4 | Linux password for the student account: account created locked, the parent sets the password locally (tray/polkit dialog in the admin session) (OQ-50) | Parent, locally |
| 5 | Manual checklist: BIOS/UEFI password, GRUB password, LUKS (recommended), Firefox removed, test login as student. Each item ticked by the parent, with "how to" text | Parent |

### 9.3 Provisioning state (on the device aggregate)
`NOT_STARTED → COMMAND_ISSUED → APPLIED → CHECKLIST_CONFIRMED`, or `FAILED` (with the failing sub-step, retry allowed). Every transition is audited and published to parents' SSE. The command is **idempotent** on the agent side (an existing user with the same name and no sudo is accepted; one in `wheel` is a hard failure).

### 9.4 Student access before the OS part
In M2 the student has no Linux account before step 3, so the student cannot reach the PC session at all. The setting in §8.3 matters only if the parent creates the Linux account by hand before running device setup.

---

## 10. Testing (adds to ARCH-08)

| Level | Cases |
|---|---|
| Unit | Step validators (each field rule above), transliteration suggestions (table of names incl. `ʼ`, `щ`, `ї`, `й` at word start), academic-year default around 1 August, availability overlap rules |
| Module integration | Run lifecycle (create, save invalid → valid, discard clears data, unique `IN_PROGRESS`); finish creates everything in one transaction; **finish failure at any module leaves no student, no account, no enrollment, no outbox row** (fault injection); username race → `USERNAME_TAKEN`; pending enrollment refused by work/planning/assessment services |
| Contract | Event payloads of `profile.student.onboarded` v1 and the new `enrollment.changed` values (JSON schemas) |
| Security | Student role cannot call any `/onboarding` path or `/enrollments/{id}/start` (authorization matrix); the password hash never appears in any response, log line or audit row (log-capture test); finish and discard without step-up → `REAUTH_REQUIRED` |
| E2E (Playwright, `--all`) | Fresh household → TOTP → wizard with one active and one pending subject → finish → student logs in on 8080 → diagnostic starts for the active subject only |
| Manual (M2) | OS part on the SP-KDE VM, then on the real PC (S-17.10) |

---

## 11. Changes to earlier documents (applied 2026-12-20)

| ID | Document | Change |
|---|---|---|
| CH-11.1 | ARCH-01 | Enrollment lifecycle with `PENDING_CURRICULUM` (§4.3); C2 covers pending enrollments |
| CH-11.2 | ARCH-02 §5, §6 | Add `profile.onboarding_run` (§5.1); change `curriculum.enrollment` (§5.2); audit actions (§5.3) |
| CH-11.3 | ARCH-03 S-02.5 | Tasks rewritten (below); S-03.4 gains "start a pending enrollment"; S-19.8 refers to §9 |
| CH-11.4 | ARCH-06 §4.1, §6.1, §6.2, §3.9 | Endpoints, error codes and SSE name from §6 |
| CH-11.5 | ARCH-07 §7.1, §7.2 | `onboarded` payload and consumers; new `change` values (§7) |
| CH-11.6 | ARCH-05 §7.2, §7.3 | P10 notice acknowledgement; no consent required to finish onboarding |
| CH-11.7 | ARCH-08 | Cases from §10 |

**S-02.5 tasks (applied to ARCH-03):**

| Task | Description | Done when |
|---|---|---|
| T-02.5.1 | `profile.onboarding_run` migration, run service (lifecycle, step storage with per-step JSON schema), first-start detection in `/me` | Tests incl. unique `IN_PROGRESS` |
| T-02.5.2 | Step validators delegating to profile, iam, curriculum; username suggestion (transliteration) and availability check; password hashing on save | Unit tests |
| T-02.5.3 | `curriculum.enrollment` change (pending status, nullable version, widened unique index) + `start` command + new `change` values; downstream services refuse pending | Tests |
| T-02.5.4 | Finish command: re-validation, single transaction across module APIs, outbox events, audit; discard | Integration test incl. fault injection |
| T-02.5.5 | Wizard UI: stepper, save/resume, per-step forms, templates, review page, step-up dialog, Ukrainian copy, SSE reload | Demo + component tests |
| T-02.5.6 | Console home "next actions" (pending subjects, Telegram, device setup) and pending-enrollment start dialog | Demo |
| T-02.5.7 | Playwright smoke flow (§10) | Passes in `./check --all` |

---

## 12. Decisions in this document

| # | Decision | Alternatives | Why |
|---|---|---|---|
| D-71 | **Draft-then-commit wizard:** steps save drafts, finish creates everything in one transaction (OQ-43) | Create the student at step 2 | No half-made student or orphan login; discard is trivial |
| D-72 | **Pending enrollments** (`PENDING_CURRICULUM`) let onboarding finish without content; the parent starts them later (OQ-42) | Upload and review inside the wizard; no enrollment step | Content review can take days; the student account should not wait for it |
| D-73 | **Diagnostics start only from `enrollment.changed (STARTED)`**, not from `student.onboarded` | Both triggers | One trigger per diagnostic; also covers pending subjects started later |
| D-74 | **No consent required in M1; `DEVICE_MONITORING` required before the OS part** (OQ-44) | Require it now; never require it | Consent only where a feature needs it; device control cannot work without monitoring (OQ-29) |
| D-75 | **Password hash only in drafts**, drafts cleared at completion and discard | Store the password encrypted until finish | Nothing reversible is kept |
| D-76 | **Invalid drafts can be saved** (status `INVALID`); validation is authoritative only at finish | Reject invalid saves | The parent never loses typed input; finish re-validates anyway |
| D-77 | **Wizard design in ARCH-11** (OQ-45) | Inline in ARCH-03 | One place for a flow that touches six documents |

---

## 13. Open questions

| # | Question | Proposal / answer |
|---|---|---|
| OQ-42 | Enrollment when no curriculum is active yet | **Answered 2026-12-20: finish without content, pending enrollment** (D-72) |
| OQ-43 | When the student account is created | **Answered 2026-12-20: at finish** (D-71) |
| OQ-44 | Consents required to finish | **Answered 2026-12-20: none in M1; `DEVICE_MONITORING` for the OS part in M2** (D-74) |
| OQ-45 | Where the design lives | **Answered 2026-12-20: new ARCH-11** (D-77) |
| OQ-46 | Student password policy | **Answered 2026-12-20: ≥ 8 chars, ≠ username, not in a common-password list; no forced rotation** (a PIN was rejected: the student session is the main bypass target, T3) |
| OQ-47 | Pending enrollment starts automatically when a matching version is activated? | **Answered 2026-12-20: no**, the parent confirms (version and textbook choice) |
| OQ-48 | Abandoned drafts | **Answered 2026-12-20: banner after 30 days, no automatic delete** |
| OQ-49 | More than one student per household | **Answered 2026-12-20: out of MVP**; the run model allows it later (`UNIQUE … IN_PROGRESS` per household stays, `onboardingComplete` becomes per student) |
| OQ-50 | How the Linux password of the student account is set (M2) | **Answered 2026-12-20: the provisioning command carries no secret**; agentd creates the account locked, and the parent sets the password locally (tray/polkit dialog in the admin session). Rejected alternative: the app password sent as a yescrypt hash in the signed command. Detail in ARCH-10 |
| OQ-51 | P10: required data-processing notice acknowledgement in step 5 | **Answered 2026-12-20: accepted** (an acknowledgement, not a consent; ARCH-05 expects parents to be informed in onboarding) |
| OQ-52 | P11: optional Telegram step in the wizard | **Answered 2026-12-20: accepted**, skippable |

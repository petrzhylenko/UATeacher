# ARCH-07 — Event Contracts

**Status:** Accepted 2026-12-22 as the working baseline; later changes go in as decisions-log entries
**Depends on:** [ARCH-01](01-domain-model.md) §2.2 and §13, [ARCH-02](02-erd.md) §4, [ARCH-04](04-technical-architecture.md) §6.3 and §7, [ARCH-05](05-security-privacy.md), [ARCH-06](06-rest-api.md) §3.9
**Next:** ARCH-08 Testing Strategy

---

## 1. Scope

This document defines:
- which messages are **integration events** (public contracts between modules) and which are **jobs** (a module's own async work);
- the **envelope**, naming, schema files and versioning rules;
- **delivery semantics**: outbox, broker topology, retries, dead letters, ordering, idempotency;
- the **event catalog**: every integration event with its producer, consumers, payload and milestone;
- the **job catalog**;
- how events reach the browser (SSE).

Not covered: the device API (HTTP, ARCH-06 §7 / ARCH-10) and Telegram (outbound long polling). Neither uses RabbitMQ.

---

## 2. Event kinds

| Kind | Purpose | Crosses modules? | Exchange | Schema | Example |
|---|---|---|---|---|---|
| **Integration event** | A fact that happened in one module and that other modules react to | Yes | `uat.events` (topic) | Public, `contracts/events/` | `work.task.submitted` |
| **Job** | Async work a module gives to itself (long AI calls, processing, sending) | No | `uat.jobs` (direct) | Private, in the module | `content.extraction.run` |
| **Intra-module domain event** | Fine-grained events inside one module | No | none (in-process, Spring) | Code only | `AttemptDraftSaved` |

**Rule (D-46):** a module reacts to another module's facts **only** through integration events consumed from RabbitMQ. No in-process listeners across module boundaries. This gives every cross-module reaction the same retry, dead-letter and idempotency behavior, and keeps a later split of the monolith possible.

---

## 3. Envelope

Every message on `uat.events` and `uat.jobs` is a JSON envelope:

```json
{
  "id": "0193f5c2-7a1e-7b3c-9d4e-2f6a8b1c0d9e",
  "type": "work.task.submitted",
  "version": 1,
  "occurredAt": "2026-12-19T14:05:00.123Z",
  "householdId": "0193…",
  "actor": { "type": "STUDENT", "id": "0193…" },
  "correlationId": "0193…",
  "causationId": "0193…",
  "aggregate": { "type": "LearningTask", "id": "0193…", "version": 7 },
  "payload": { … }
}
```

| Field | Rule |
|---|---|
| `id` | UUIDv7, unique per message; the consumer dedup key (inbox) |
| `type` | `<module>.<aggregate>.<pastTenseVerb>` for events, `<module>.<job>.<verb>` for jobs; lowercase, dot-separated, camelCase inside a segment |
| `version` | Major schema version of the payload (§5) |
| `occurredAt` | When the fact happened (not when it was sent) |
| `householdId` | Always present (X3) |
| `actor` | Who caused it (X4): `STUDENT`, `PARENT`, `SYSTEM`, `AI_AGENT`, `DEVICE`, `ADMIN` |
| `correlationId` | Carried from the originating HTTP request or job through every hop (T-01.7.2) |
| `causationId` | `id` of the message that caused this one (absent for HTTP-originated) |
| `aggregate` | Owner of the fact; `version` = aggregate version after the change, used for staleness checks (§6.4) |
| `payload` | Type-specific (§7) |

AMQP properties: `message-id` = `id`, `type` = `type`, `content-type` = `application/json`, header `x-event-version` = `version`, `delivery-mode` = persistent.

---

## 4. Payload rules (D-47)

1. **Thin payloads.** IDs plus the facts a consumer needs to *decide* what to do. For anything else, the consumer calls the producer's query API (ARCH-01 §2.2 rule 2).
2. **No personal content.** No names, answers, transcripts, prompts, message texts or media in events. Events end up in dead-letter queues and admin views; they must be safe to show (ARCH-05 §5.5).
3. **Numbers and codes are fine**: scores, levels, enum values, competency IDs, subject codes.
4. Field conventions follow ARCH-06 §3.4 (camelCase, UPPER_SNAKE enums, ISO-8601 UTC).
5. A payload never contains secrets or signed material (policies travel over the device API, not events).

---

## 5. Schemas and versioning (D-50)

- One JSON Schema (draft 2020-12) per event type and major version: `contracts/events/<module>/<type>.v<N>.schema.json`, plus one shared `envelope.v1.schema.json`.
- Java records for payloads live in `backend/contracts-java` and are checked against the schemas in `./check` (sample messages produced by the real code must validate).
- **Compatible changes (same major):** add an optional field; add an enum value. Consumers are **tolerant readers**: ignore unknown fields; treat an unknown enum value as "not for me" (log and acknowledge), never as an error.
- **Breaking changes (new major):** remove or rename a field, change a type or meaning, make a field required. The producer switches to `vN+1`.
- Because producers and consumers ship in **one deployable**, a new major only has to coexist with the old one for **messages still in flight**: consumers accept `vN` and `vN+1` for one release, then `vN` handling is removed. No long dual-publishing period.
- Every event type has an entry in §7; adding an event means adding the schema and the catalog row in the same PR.

---

## 6. Delivery semantics

### 6.1 Outbox (producer side)
- The producer publishes the event inside the same database transaction as the state change, through Spring Modulith's **event publication registry** (the outbox, ARCH-02 §4 decision).
- After commit, the event is sent to RabbitMQ with **publisher confirms**. The publication is marked complete only after the broker confirms.
- Incomplete publications are resubmitted at startup and every minute. Completed publications are purged after 7 days.
- Result: **at-least-once**, never lost after commit, never sent after rollback (T-01.5.2).

### 6.2 Broker topology

```
uat.events   (topic, durable)  ── routing key = event type
uat.jobs     (direct, durable) ── routing key = job type
uat.dlx      (topic, durable)  ── dead letters
```

- **One queue per consumer handler**: `uat.<consumerModule>.<handler>`, e.g. `uat.knowledge.on-evaluation-completed`, bound to exactly the routing keys it handles.
- Queues are **quorum queues** with `x-delivery-limit = 5` and `x-dead-letter-exchange = uat.dlx`; each has a `<queue>.dlq`.
- Topology is declared in code by each consuming module (Spring AMQP `Declarables`), so adding a consumer needs no manual broker setup.

### 6.3 Retries and dead letters
- In-consumer retry with backoff (1 s, 5 s, 30 s) for transient errors (DB lock, AI provider timeout); then the message is rejected and redelivered by the broker up to the delivery limit; then it goes to the DLQ.
- **Non-retryable** errors (schema invalid, unknown major version, domain rule says "impossible") go to the DLQ immediately.
- DLQ messages are visible in `/api/admin/events/failed` with a retry action (ARCH-06 §6.8). A message in any DLQ triggers a Telegram notification to parents, at most one per day, pointing to the admin view (OQ-32).

### 6.4 Idempotency and ordering
- **Every consumer is idempotent** through `platform.inbox_message (consumer, message_id)`: the handler and the inbox insert run in one transaction; a duplicate is acknowledged and skipped (T-01.5.3).
- RabbitMQ keeps FIFO per queue, but redelivery can reorder. Consumers must not depend on order. Two techniques:
  - **Re-read the source:** where possible the handler reads current state from the producer's API instead of applying a delta (e.g. planning replans from current state, ARCH-01 P3).
  - **Staleness check:** where a handler keeps its own copy, it compares `aggregate.version` and ignores older versions.
- Queues whose handlers update per-student projections (`uat.knowledge.*`, `uat.planning.*`) use **single active consumer** to avoid concurrent updates for the same student.

### 6.5 Concurrency and back-pressure
- Default prefetch 10, concurrency 1 per queue; AI jobs concurrency 2 (ARCH-04 §6.3), limited also by the daily token budget (S-05.4).
- When the AI provider is down, AI jobs fail as transient and back off; after the delivery limit they wait in the DLQ until retried (bulk retry action). Integration events keep flowing.

---

## 7. Event catalog

Notation: `[]` list; `?` optional. "C" = consumers with what they do. All payloads also have the envelope fields.

### 7.1 Profile & consent (BC2)

| Type (v1) | Producer | Payload | Consumers | M |
|---|---|---|---|---|
| `profile.student.onboarded` | profile | `studentId`, `grade`, `activeEnrollmentIds[]`, `pendingSubjectCodes[]` | **planning**: enable planning (plans per enrollment come from `enrollment.changed`) · **comms**: notify parents. Assessment does **not** consume it: diagnostics start only from `enrollment.changed (STARTED)` (D-73) | M1 |
| `profile.consent.granted` | profile | `studentId`, `consentId`, `consentType`, `textVersion` | **device**: enable features · **tutoring**: enable voice/camera | M1 |
| `profile.consent.revoked` | profile | `studentId`, `consentId`, `consentType` | **device**: `DEVICE_MONITORING` → start unenroll flow (OQ-29) · **tutoring**: stop sensor features · **comms**: notify all parents | M1 |

### 7.2 Curriculum (BC3)

| Type (v1) | Producer | Payload | Consumers | M |
|---|---|---|---|---|
| `curriculum.version.activated` | curriculum | `curriculumVersionId`, `curriculumId`, `subjectCodes[]`, `gradeFrom`, `gradeTo` | **knowledge**: register competencies for projections · **planning**: replan affected students | M1 |
| `curriculum.enrollment.changed` | curriculum | `enrollmentId`, `studentId`, `subjectCode`, `curriculumVersionId`, `grade`, `change` (`PENDING_CREATED`, `PENDING_CANCELLED`, `STARTED`, `ENDED`); `curriculumVersionId` omitted for `PENDING_*` (ARCH-11 §7) | **work**: create or freeze the subject board on `STARTED`/`ENDED` (§7.1 of ARCH-01), ignores `PENDING_*` · **assessment**: diagnostic needed on `STARTED` · **planning**: replan · **knowledge**: include subject in the map (planning and knowledge act only on `STARTED`/`ENDED`) | M1 |
| `curriculum.mapping.approved` | curriculum | `fromVersionId`, `toVersionId`, `mappingCount` | **knowledge**: rebuild projections with EQUIVALENT lineage · **planning**: replan | M6 |

### 7.3 Content (BC4)

| Type (v1) | Producer | Payload | Consumers | M |
|---|---|---|---|---|
| `content.documentVersion.processed` | content | `documentId`, `documentVersionId`, `documentType`, `outcome` (`EXTRACTED`, `FAILED`), `proposalCount` | **comms**: notify parents "content ready to review" or "processing failed" | M1 |
| `content.documentVersion.activated` | content | `documentId`, `documentVersionId`, `documentType`, `competencyIds[]` (linked materials), `supersededVersionId?` | **work**: new material available for task generation · **planning**: replan (new material changes what can be scheduled) | M1 |

### 7.4 Assessment (BC6)

| Type (v1) | Producer | Payload | Consumers | M |
|---|---|---|---|---|
| `assessment.evaluation.completed` (D-48) | assessment | `evaluationId`, `studentId`, `purpose` (`TASK`, `EXAM`, `DIAGNOSTIC`, `RECHECK`, `PARENT_REQUESTED`), `taskId?`, `attemptId?`, `diagnosticSessionId?`, `outcome` (`PASS`, `FAIL`), `totalScore`, `grade12`, `supersedesEvaluationId?`, `evidenceInputs[]` = {`competencyId`, `score`, `difficulty`, `independence`, `exerciseType`, `demonstratesUnderstanding`}, `evidenceInputsVersion` | **work**: transition the task (REVIEW → DONE / REWORK / BLOCKED; DONE ↔ REWORK on re-evaluation) · **knowledge**: append evidence; revoke the superseded evaluation's evidence · **comms**: include in reports (reads facts later; no immediate notification) | M1 |
| `assessment.evaluation.inconclusive` | assessment | `evaluationId`, `studentId`, `taskId?`, `attemptId?`, `reason` (`LOW_CONFIDENCE`, `SAMPLES_DISAGREE`, `TECHNICAL`) | **comms**: notify parents (can view, cannot grade, Q-A7) | M1 |
| `assessment.diagnostic.completed` | assessment | `diagnosticSessionId`, `studentId`, `subjectCode`, `enrollmentId`, `itemsAnswered` | **planning**: unlock plan generation for the subject · **comms**: notify parents | M1 |

### 7.5 Learning work (BC7)

| Type (v1) | Producer | Payload | Consumers | M |
|---|---|---|---|---|
| `work.task.created` | work | `taskId`, `studentId`, `boardId`, `subjectCode`, `taskType`, `mode`, `origin`, `competencyIds[]`, `difficulty`, `estimatedMinutes`, `deadline?` | **planning**: schedule it | M1 |
| `work.task.submitted` | work | `taskId`, `attemptId`, `attemptNo`, `studentId`, `mode`, `taskType` | **assessment**: run the evaluation pipeline | M1 |
| `work.task.statusChanged` | work | `taskId`, `studentId`, `subjectCode`, `from`, `to`, `reason`, `attemptId?`, `evaluationId?` | **planning**: replan when tasks finish, block or cancel · **comms**: notify parents on `BLOCKED` (remediation) | M1 |
| `work.task.becameOverdue` | work (scheduled check) | `taskId`, `studentId`, `deadline` | **planning**: reschedule (Q-A5) | M1 |

### 7.6 Knowledge (BC5)

| Type (v1) | Producer | Payload | Consumers | M |
|---|---|---|---|---|
| `knowledge.mastery.changed` | knowledge | `studentId`, `competencyId`, `subjectCode`, `fromLevel`, `toLevel`, `masteryScore`, `confidence`, `decaying`, `algorithmVersion` | **work**: auto-unblock remediation-blocked tasks (W3) · **planning**: reprioritize | M1 |
| `knowledge.gap.detected` | knowledge | `studentId`, `competencyId`, `subjectCode`, `masteryScore`, `confidence`, `isPrerequisiteOf[]` | **planning**: prioritize remediation (P1 of the planner priorities) | M1 |
| `knowledge.competency.decaying` | knowledge | `studentId`, `competencyId`, `subjectCode`, `retention`, `level` | **planning**: schedule a review | M1 |
| `knowledge.gatingOverride.created` | knowledge | `overrideId`, `studentId`, `competencyId`, `parentId` | **work**: re-check BLOCKED tasks (BLOCKED → TO_DO) · **comms**: notify all parents | M1 |

The ARCH-01 name `CompetencyAssessed` (evidence appended) is **not** published: no consumer needs it beyond `knowledge.mastery.changed`. It stays an intra-module event.

### 7.7 Planning (BC9)

| Type (v1) | Producer | Payload | Consumers | M |
|---|---|---|---|---|
| `planning.plan.generated` | planning | `planRunId`, `studentId`, `horizonFrom`, `horizonTo`, `trigger`, `coverageDeviation` (bool), `itemsCreated` | **comms**: notify parents when `coverageDeviation` is true | M1 |
| `planning.schedule.updated` | planning | `studentId`, `dates[]`, `planRunId?` | **device**: recompute modes for the agent (M2) · SSE to the student (§9) | M1 |

### 7.8 Tutoring & reading (BC8)

| Type (v1) | Producer | Payload | Consumers | M |
|---|---|---|---|---|
| `tutoring.session.ended` | tutoring | `sessionId`, `studentId`, `mode`, `scheduleItemId?`, `taskId?`, `activeSeconds`, `offPlan` | **planning**: mark the schedule item completed | M3 |
| `tutoring.readingSession.scored` | tutoring | `readingSessionId`, `studentId`, `passageId`, `wcpm`, `accuracy`, `evidenceInputs[]` (as in §7.4), `evidenceInputsVersion` | **knowledge**: append READING evidence · **planning**: mandatory reading tasks when weak | M3 |
| `tutoring.readingLevel.changed` | tutoring | `studentId`, `fromLevel`, `toLevel`, `profileVersion` | **planning**: adjust reading load · **comms**: report | M3 |

### 7.9 Device (BC10)

| Type (v1) | Producer | Payload | Consumers | M |
|---|---|---|---|---|
| `device.policy.published` | device | `deviceId`, `policyVersion`, `publishedByParentId` | **comms**: notify all parents (D4) | M2 |
| `device.grant.issued` | device | `grantId`, `deviceId`, `grantType`, `validFrom`, `validUntil`, `source` (`PARENT_COMMAND`, `EMERGENCY_ACCESS`), `parentId?` | **comms**: notify all parents · **planning**: replan if the window changed | M2 |
| `device.emergency.requested` | device | `requestId`, `deviceId`, `studentId`, `method` | **comms**: send the approval request to all parents in Telegram | M2 |
| `device.emergency.decided` | device | `requestId`, `decision` (`APPROVED`, `DENIED`, `EXPIRED`), `parentId?` | **comms**: notify all parents | M2 |
| `device.emergency.used` | device | `requestId?`, `deviceId`, `method`, `usedAt`, `offline` | **comms**: notify all parents | M2 |
| `device.tamper.detected` | device | `deviceId`, `kind` (`TRAY_MISSING`, `HEARTBEAT_GAP`, `POLICY_REJECTED`, `UNKNOWN_EXECUTABLE`, …), `detectedAt` | **comms**: alert all parents | M2 |

### 7.10 Not events (decided)

| ARCH-01 name | Why not an integration event |
|---|---|
| `DocumentUploaded` | Processing is content's own work → job `content.document.process` |
| `ContentProposalReviewed`, `CurriculumContentValidated` | Applying proposals calls the curriculum API synchronously (T-04.5.2); activation is `content.documentVersion.activated` |
| `LearningTaskEvaluated` | Merged into `assessment.evaluation.completed` (D-48) |
| `ReEvaluationRequested` | Assessment's own work → job `assessment.reEvaluation.run` |
| `CompetencyAssessed` | Intra-module (§7.6) |
| `ParentCommandConfirmed` | The confirmed command is executed synchronously through the target module's API (D-53), with the result written back on the ParentCommand |
| `LearningPlanGenerated` / `ScheduleUpdated` | Renamed to `planning.plan.generated` / `planning.schedule.updated` |

---

## 8. Job catalog (module-private, `uat.jobs`)

Jobs use the same envelope and delivery rules (outbox, quorum queue, inbox, DLQ). Their payload schemas live in the owning module and are not public contracts (D-51).

| Job type | Owner | Started by | Does | M |
|---|---|---|---|---|
| `content.document.process` | content | Upload | Render pages, text layer, OCR → Mongo | M1 |
| `content.extraction.run` | content | Processing done | AI extraction → proposals | M1 |
| `assessment.evaluation.run` | assessment | `work.task.submitted` | Full pipeline (ARCH-01 §6.2) | M1 |
| `assessment.recheck.run` | assessment | Low confidence | Independent multi-sample evaluation | M1 |
| `assessment.reEvaluation.run` | assessment | Parent request | Recheck method, replaces the effective evaluation | M1 |
| `assessment.diagnosticItem.generate` | assessment | Diagnostic flow | Generate the next item | M1 |
| `work.task.generate` | work | Planner request (D-52), remediation | AI task generation | M1 |
| `planning.plan.run` | planning | Triggers (debounced) | Run the planner | M1 |
| `comms.notification.send` | comms | Any notification | Send with dedup and retries | M1 |
| `comms.report.generate` | comms | Schedule | Build and send reports | M1 |
| `tutoring.reading.score` | tutoring | Reading upload | STT, alignment, metrics | M3 |
| `platform.media.purge` | platform | Schedule | Purge expired media (S-01.6) | M0 |

Scheduled triggers (nightly planner, decay, overdue check, reports, purge) are Spring schedules with ShedLock (ARCH-04 §6.3) that enqueue jobs or run directly.

---

## 9. Events to the browser (SSE)

- A platform component consumes selected integration events (queue `uat.platform.sse-bridge`) and maps them to client event types (ARCH-06 §3.9), delivered to the open SSE streams of the right household and role.
- Mapping (M1):

| Integration event | Student SSE | Parent SSE |
|---|---|---|
| `assessment.evaluation.completed` | `evaluation.completed` | — |
| `assessment.evaluation.inconclusive` | `evaluation.inconclusive` | `evaluation.inconclusive` |
| `work.task.statusChanged` | `task.statusChanged` | — |
| `planning.schedule.updated` | `schedule.updated` | `plan.updated` |
| `content.documentVersion.processed` | — | `document.statusChanged`, `proposals.ready` |
| `device.emergency.requested` (M2) | — | `emergency.requested` |
| `device.tamper.detected` (M2) | — | `device.tamper` |

- `session.lockImminent` comes from the device heartbeat (HTTP), not from an event.
- The SSE bridge keeps 10 minutes of events per household in memory for `Last-Event-ID` replay.

---

## 10. Changes to earlier documents

| ID | Change | Why |
|---|---|---|
| **P8** — **accepted 2026-12-19 (OQ-33)**; ARCH-01 §2.2 updated | **Allow planning to ask work to create tasks**: add `WORK.requestTasks(studentId, competencyIds[], taskType, mode, deadline?, reason)` to the PLAN → WORK commands in ARCH-01 §2.2 (today only "reschedule deadline"). Work owns creation (generation, validation, freezing); planning only says *what is needed and by when*. | ARCH-01 says tasks are created with origin `PLANNER`, but the allowed dependencies give planning no way to ask for them. Without this, nobody creates tasks for new material, reviews of decaying competencies, or program coverage. |

**2026-12-20, from ARCH-11 (CH-11.5):** `profile.student.onboarded` payload and consumers changed (§7.1); `curriculum.enrollment.changed` gained `PENDING_CREATED` / `PENDING_CANCELLED` (§7.2). Both are M1 contracts that were not implemented yet, so they stay v1.

D-48 and D-53 also refine ARCH-01 §13 (names and merges listed in §7.10). They don't change behavior, only how it is wired.

---

## 11. Decisions in this document

| # | Decision | Alternatives | Trade-off / risk |
|---|---|---|---|
| D-46 | **Cross-module reactions only via integration events through RabbitMQ**; in-process events stay inside a module | Spring in-process listeners across modules | Uniform retries, DLQ and idempotency; the monolith can be split later. A small latency per hop (ms). |
| D-47 | **Thin payloads, no personal content** | Full state in events | Safe DLQs and logs; consumers call query APIs for detail. Slightly more API calls. |
| D-48 | **One `assessment.evaluation.completed` event carrying `evidenceInputs[]`**, computed by assessment (it can read hint data from work) | Separate TaskEvaluated + EvaluationCompleted; knowledge computes inputs itself | One fact, two consumers, no callbacks from knowledge into assessment and work. The mapping version travels with the data (`evidenceInputsVersion`). |
| D-49 | **Quorum queues with delivery limit + DLX; single active consumer for per-student projections** | Classic queues; competing consumers everywhere | Durable, poison messages isolated; no concurrent projection updates. |
| D-50 | **Major version per event type, additive changes only, one-release overlap for in-flight messages** | Schema registry; long dual publishing | Simple because producers and consumers ship together. |
| D-51 | **Separate `uat.jobs` exchange for module-private async work** | Everything as events | Public contracts stay small and meaningful; jobs can change freely. |
| D-52 | **Planner requests tasks; work creates them** (P8) | Planner creates tasks directly; work decides alone | Keeps task content and freezing in BC7, scheduling logic in BC9. Needs P8. |
| D-53 | **Confirmed ParentCommands execute synchronously via the target module's API** | `ParentCommandConfirmed` event | Immediate result for the parent in Telegram ("done" / "failed: reason"). Comms depends on module APIs, which ARCH-01 already allows. |

---

## 12. Open questions raised by this document (resolved 2026-12-19)

| # | Question | Decision |
|---|---|---|
| OQ-32 | Notify parents about dead-lettered messages | **Yes, at most once a day** |
| OQ-33 | P8: planning requests task creation from work | **Accepted**; ARCH-01 §2.2 and ARCH-03 (T-08.3.4, T-15.2.6) updated |

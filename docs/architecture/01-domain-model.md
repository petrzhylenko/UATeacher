# ARCH-01 — Domain Model & Bounded Contexts

**Status:** Accepted 2026-12-22 as the working baseline; later changes go in as decisions-log entries
**Depends on:** [ARCH-00](00-requirements-analysis.md), [Decisions log](00a-decisions-log.md)
**Next:** [ARCH-02 PostgreSQL ERD & MongoDB schemas](02-erd.md)

---

## 1. Scope

This document defines:
- the **bounded contexts** and how they map to the spec's 15 backend modules (§15),
- the **aggregates and invariants** of each context,
- the core domain mechanisms: the **curriculum model**, the **evidence → mastery** chain, the **task state machine**, **evaluation and re-evaluation**, **prerequisite gating**, **reading proficiency**, and the **device policy model**,
- the **context map**: who depends on whom and how they communicate,
- the architectural decisions, each with alternatives, trade-offs and risks.

It does not define REST/event payloads (ARCH-06/07) or prompts (ARCH-09).

### 1.1 Ubiquitous language (UA ↔ EN)

| Term | Ukrainian | Meaning in the system |
|---|---|---|
| Curriculum (program) | Освітня / навчальна програма | An officially published program, e.g. "Типова освітня програма НУШ 3–4 (Савченко)", or a модельна навчальна програма for grade 5–6 |
| Curriculum version | Редакція програми | A specific edition (year or approval order). Immutable once active |
| Subject | Навчальний предмет / інтегрований курс | A global catalog item: `UKR_LANGUAGE`, `MATH`, `I_EXPLORE_WORLD`, `LIT_READING`, … |
| Curriculum subject | — | A subject *as defined in one curriculum version for one grade range* |
| Competency | Очікуваний результат навчання | One program outcome = one competency (Q-S4). The atomic block in the knowledge map |
| Evidence | Свідчення | One observation of the student's performance on a competency |
| Mastery | Рівень опанування | A deterministic function of evidence. **Never** set directly |
| Task grade | Оцінка за завдання | The 0–100 rubric score of one attempt, shown as 1–12 |
| Enrollment | — | The parent's explicit choice: "student X studies subject S by curriculum version V in grade G" |
| Material | Навчальний матеріал | A part of a textbook (lesson, theory, exercise, reading text) mapped to competencies |

---

## 2. Bounded contexts

### 2.1 Overview and mapping to spec modules

| # | Bounded context | Spec module(s) (§15) | Owns (core concepts) | Kind |
|---|---|---|---|---|
| BC1 | **Identity & Access** | 1. Identity | Household, UserAccount, Role, ChannelBinding, credentials | Generic |
| BC2 | **Student Profile & Consent** | 2. Student Profile | Student, StudentProfile, Availability, Consent | Supporting |
| BC3 | **Curriculum** | 3. Curriculum | Curriculum, CurriculumVersion, Subject, CurriculumSubject, CurriculumNode, Competency, CompetencyDependency, CompetencyMapping, Enrollment | **Core** |
| BC4 | **Content** | 4. Document Processing | SourceDocument, DocumentVersion, ExtractionRun, ContentProposal, LearningMaterial, MaterialCompetency | Supporting |
| BC5 | **Knowledge** | 5. Knowledge Engine | CompetencyEvidence, StudentCompetency (projection), MasteryAlgorithm, GatingOverride, KnowledgeMap (read model) | **Core** |
| BC6 | **Assessment** | 6. Assessment Engine | Rubric, Evaluation, ErrorTaxonomy, GradeScale, DiagnosticSession, ReEvaluationRequest | **Core** |
| BC7 | **Learning Work** | 9. Task Management | SubjectBoard, LearningTask, TaskItem, TaskAttempt, HintEvent, TaskStatusHistory | **Core** |
| BC8 | **Tutoring & Reading** | 8. Learning Engine | LearningSession (Mentor/Trainer/Examiner), ReadingPassage, ReadingSession, ReadingProfile | Core (reading) / Supporting |
| BC9 | **Planning** | 10. Scheduling Engine | PlanRun, ScheduleItem, planning constraints | Core |
| BC10 | **Device Policy** | 11. Policy Engine, 12. Desktop Agent Integration | Device, AppCatalog, PolicyVersion, PolicyGrant, UsageInterval, EmergencyAccess | **Core** (deterministic) |
| BC11 | **Parent Channel** | 13. Bot Gateway, 14. Notification, 15. Reporting | ParentCommand, Notification, Report | Supporting |
| — | **AI Orchestration** (not a domain context) | 7. AI Orchestrator | Agents, prompt assembly, ModelInvocation log, provider abstraction | Application service |
| — | **Platform** (shared kernel, technical) | — | AuditLog, MediaAsset, Outbox/Inbox, IDs, Clock | Technical |

**Note on the AI Orchestrator.** It is deliberately **not** a bounded context. It owns no domain state. It reads context through module APIs and sends typed **proposals** to the module that owns the state (principle "LLM proposes, domain decides"). It persists only technical records: model invocations and conversation transcripts (Mongo).

### 2.2 Context map

```mermaid
flowchart TB
  IAM[BC1 Identity & Access]
  PROF[BC2 Student Profile & Consent]
  CUR[BC3 Curriculum]
  CON[BC4 Content]
  KNOW[BC5 Knowledge]
  ASM[BC6 Assessment]
  WORK[BC7 Learning Work]
  TUT[BC8 Tutoring & Reading]
  PLAN[BC9 Planning]
  DEV[BC10 Device Policy]
  PAR[BC11 Parent Channel]
  AI{{AI Orchestration}}
  PLAT[(Platform: Audit · Media · Outbox)]

  CUR -->|competency graph, enrollments| CON
  CUR --> KNOW
  CUR --> ASM
  CUR --> WORK
  CUR --> PLAN
  CON -->|materials ↔ competencies| WORK
  CON --> TUT
  WORK -.->|TaskSubmitted| ASM
  ASM -.->|TaskEvaluated| WORK
  ASM -.->|EvaluationCompleted → evidence| KNOW
  TUT -.->|ReadingSessionScored → evidence| KNOW
  KNOW -.->|MasteryChanged, GapDetected| WORK
  KNOW -.->|MasteryChanged| PLAN
  WORK -.->|TaskCreated/StatusChanged| PLAN
  DEV -->|hard time limits| PLAN
  PLAN -.->|ScheduleUpdated| DEV
  PAR -->|confirmed commands| DEV
  PAR -->|confirmed commands| PLAN
  PAR -->|re-evaluation, gating override| ASM
  PAR -->|gating override| KNOW

  AI -. proposals .-> CON
  AI -. proposals .-> ASM
  AI -. proposals .-> WORK
  AI -. proposals .-> PAR
  AI -->|reads| KNOW
  AI -->|reads| CUR
```

Solid arrow = synchronous call to the upstream module's API (downstream depends on upstream). Dashed = asynchronous domain event via outbox → RabbitMQ.

**Communication rules**
1. A module changes **only its own** tables. Other modules' state is changed through their API (commands) or by reacting to events.
2. Cross-module reads use the owning module's query API, never its tables.
3. Domain events that cross modules are **integration events**. They are written to the outbox in the same transaction as the state change, published to RabbitMQ, and consumed idempotently (inbox table). Event schemas live in a shared `contracts` package, so that event publisher and consumer don't depend on each other's code. This is what breaks the WORK ⇄ ASM cycle.
4. Module dependencies in code must be **acyclic**. This is verified in CI (Spring Modulith `ApplicationModules.verify()` + ArchUnit).

Allowed compile-time dependencies (→ = "may call API of"):

```
Platform  ← everyone
IAM       ← everyone
PROF      → IAM
CUR       → IAM, PROF
CON       → CUR
KNOW      → CUR
ASM       → CUR, KNOW(read), WORK(read)
WORK      → CUR, CON(read), KNOW(read: gating)
TUT       → CUR, CON(read), WORK(read)
PLAN      → CUR, KNOW(read), WORK(read+command: reschedule deadline, requestTasks — P8, 2026-12-19), DEV(read: limits), PROF(read)
DEV       → PROF(read: consent), IAM
PAR       → all modules (read APIs + commands); nothing depends on PAR
AI        → read APIs of all; issues commands only via owning module APIs
```

---

## 3. BC3 Curriculum (core)

### 3.1 Model

```mermaid
classDiagram
  class Curriculum { name, framework (NUS), authors, kind: STANDARD|MODEL_PROGRAM }
  class CurriculumVersion { edition, approvedBy, status: DRAFT|ACTIVE|RETIRED }
  class Subject { code, name }
  class CurriculumSubject { gradeFrom, gradeTo }
  class CurriculumNode { type: SECTION|TOPIC|SUBTOPIC, title, ordinal }
  class Competency { code, statement, expectedOutcomes, gradeLevel, sourceRef, lineageKey, status }
  class CompetencyDependency { strength: REQUIRED|RECOMMENDED }
  class CompetencyMapping { relation: EQUIVALENT|BROADER|NARROWER|RELATED }
  class Enrollment { grade, academicYear, status }

  Curriculum "1" --> "*" CurriculumVersion
  CurriculumVersion "1" --> "*" CurriculumSubject
  Subject "1" --> "*" CurriculumSubject
  CurriculumSubject "1" --> "*" CurriculumNode
  CurriculumNode "1" --> "*" CurriculumNode : children
  CurriculumNode "1" --> "*" Competency
  Competency "*" --> "*" Competency : CompetencyDependency (prerequisite)
  Competency "*" --> "*" Competency : CompetencyMapping (across versions)
  Enrollment "*" --> "1" CurriculumSubject
```

**Aggregates**
- **CurriculumVersion** (root) contains its CurriculumSubjects, Nodes and Competencies. It is edited only in `DRAFT`, which is filled from approved content proposals (BC4) or by hand. Once `ACTIVE` it is **immutable**. A correction means a new version plus a CompetencyMapping.
- **CompetencyDependency** is its own small aggregate (it can span versions and subjects).
- **Enrollment** (root): the parent's explicit curriculum choice per student and subject. Lifecycle `PENDING_CURRICULUM → ACTIVE → PAUSED | COMPLETED` (ARCH-11 §4.3, D-72): a pending enrollment knows the subject and grade but has no curriculum version yet; the parent starts it by choosing a version. Nothing downstream (board, plan, diagnostic) exists for a pending enrollment.

### 3.2 Invariants
- **C1.** A curriculum version is never auto-selected. An Enrollment is created only by a `PARENT` actor (spec §2.2).
- **C2.** At most one `PENDING_CURRICULUM` or `ACTIVE` enrollment per (student, subject). Grade 4→5 (Q-S1b): the grade 4 enrollment becomes `COMPLETED` and its competencies stay valid as **prerequisites** of grade 5 competencies.
- **C3.** Every competency has a `sourceRef` (document version, page, verbatim quote from the program). No source, no activation. This guards against invented requirements (§4.2).
- **C4.** The dependency graph over all competencies with status `ACTIVE` is a **DAG**. Adding an edge that creates a cycle is rejected (checked in code with a recursive query on insert).
- **C5.** Dependencies may cross versions and subjects (e.g. grade 5 `UKR_LANGUAGE` → grade 4 `UKR_LANGUAGE`, `NATURAL_SCIENCES` → `MATH`).
- **C6.** A competency is attached to a node of type `TOPIC` or `SUBTOPIC` (or `SECTION` if the program has no finer level). Display levels Subject → Section → Topic → Subtopic → Competency come from the node path. Missing levels are allowed.

### 3.3 Competency identity across versions

Three axes of change (ARCH-00 §3.7):

| Change | Effect on progress | Mechanism |
|---|---|---|
| New textbook or edition of a textbook | **None.** Mastery is attached to competencies, not to materials | BC4 re-maps materials to the same competencies |
| New edition of the same program | Progress carries over to equivalent outcomes | `CompetencyMapping(old → new, EQUIVALENT)`, approved by the parent. The mastery projection includes evidence from EQUIVALENT predecessors |
| Parent switches to a different program | Progress carries over only where mapped | Same mapping mechanism. Unmapped new competencies start as `NOT_ASSESSED` and are queued for diagnostics |

`lineageKey` is a convenience: competencies connected by EQUIVALENT mappings share a key, which makes "same skill across versions" queries cheap.

### Decision D-01: Generic `CurriculumNode` tree instead of separate Section/Topic/Subtopic tables
- **Why:** Ukrainian programs don't share one depth. Primary NUS programs group outcomes by content lines (змістові лінії), and grade 5–6 model programs use sections and topics. Fixed tables would force fake levels.
- **Alternatives:** (a) separate tables `section`, `topic`, `subtopic` as listed in spec §13; (b) a materialized path or `ltree`.
- **Trade-off:** a generic tree is flexible, but the type rules move from FK structure to CHECK constraints and code (allowed parent→child types). Spec entity names stay as *node types*, so the domain language is kept.
- **Risks:** recursive queries for the knowledge map. At this scale (≈ hundreds to a few thousand nodes) this is negligible. A `path` column (materialized) can be added for fast subtree reads.

---

## 4. BC4 Content

### 4.1 Model and lifecycle

```
SourceDocument (type: PROGRAM | TEXTBOOK | WORKBOOK | READER | OTHER)
   └── DocumentVersion (immutable PDF + sha256)
          └── ExtractionRun (pipeline version, model, status)
                 └── ContentProposal items  ──(parent review)──▶ applied to:
                        • PROGRAM  → BC3 draft: CurriculumNode, Competency, CompetencyDependency
                        • TEXTBOOK → LearningMaterial + MaterialCompetency
```

`DocumentVersion.status`: `UPLOADED → PROCESSING → EXTRACTED → IN_REVIEW → ACTIVE`, with `→ SUPERSEDED` (a newer version is active) or `→ FAILED`.

`ContentProposal.status`: `PENDING → APPROVED | EDITED | REJECTED → APPLIED`.

### 4.2 Invariants
- **CT1.** Nothing extracted by AI becomes visible to planning, tutoring or assessment until a parent has reviewed it (Q-C1). The AI pre-validation adds `confidence` and `issues[]` to each proposal, and the review UI sorts by risk.
- **CT2.** Each proposal and each resulting material keeps its `sourceRef` (document version, page range, optional bounding box, quote).
- **CT3.** The type of a document is chosen by the parent at upload. The AI may *suggest* subject and grade but never changes the curriculum selection (§2.2).
- **CT4.** A textbook can be linked only to competencies of a CurriculumSubject the student is or was enrolled in, or explicitly chosen by the parent.
- **CT5.** Replacing a textbook: the new DocumentVersion goes through extraction and review. The old one becomes `SUPERSEDED`, but its materials stay readable because existing tasks reference them.

### 4.3 Data placement
- Original PDF and page images → **MinIO** (via `MediaAsset`).
- Raw parse, OCR, layout, extracted content structures → **MongoDB** (derived, reproducible from the PDF).
- Proposals (workflow state) and accepted materials → **PostgreSQL**. LearningMaterial holds the metadata and a reference to its content in Mongo (`content_ref`). The **text that tasks and lessons rely on is also snapshotted into PostgreSQL** where it is used (see D-07).

### Decision D-09: Structural retrieval (competency → material) instead of vector search in the MVP
- **Why:** the AI must be grounded in *validated* content. Every task already targets competencies, and every material is mapped to competencies by a parent-approved link. Following these links gives precise, validated context with no embedding infrastructure.
- **Alternatives:** (a) pgvector embeddings of material chunks; (b) MongoDB vector search (in Community Edition only recently, in preview).
- **Trade-off:** free-form student questions outside the current topic ("why is the sky blue?") get weaker grounding. Mentor mode can fall back to the model's general knowledge, clearly labeled as **not curriculum material** (§6.1: answer without changing the plan).
- **Risks:** low. Semantic search can be added later as pgvector in the existing Postgres (no new store).

---

## 5. BC5 Knowledge (core): evidence → mastery

### 5.1 Concepts

- **CompetencyEvidence**: one append-only observation.

  | Field | Meaning |
  |---|---|
  | `sourceType` | `TASK_EVALUATION`, `EXAM_EVALUATION`, `DIAGNOSTIC`, `READING`, `SELF_REPORT` |
  | `sourceId` | Evaluation or reading-session ID |
  | `score` | 0.0–1.0, from the rubric criteria linked to this competency, or else the total |
  | `difficulty` | 1–5 |
  | `independence` | 0.0–1.0. Computed deterministically from hints: Trainer hints lower it, Examiner has no hints → 1.0 |
  | `exerciseType` | E.g. `FILL_BLANK`, `FREE_TEXT`, `DICTATION`, `READ_ALOUD`, `PHOTO_WORK` |
  | `demonstratesUnderstanding` | true if a reasoning or explanation criterion was scored at or above its threshold |
  | `observedAt` | When it happened |
  | `algorithmInputsVersion` | Version of the mapping that produced the fields above |
  | `status` | `ACTIVE`, or `REVOKED` (when the evaluation it came from was superseded) |

- **StudentCompetency**: a **projection** (cache) of the mastery state: `level`, `masteryScore`, `confidence`, `retention`, `lastEvidenceAt`, `nextReviewDue`, `algorithmVersion`. It can always be rebuilt from evidence.
- **GatingOverride**: the parent unblocks dependent work despite an unmet prerequisite (Q-A2). It changes **access only**, never mastery.

### 5.2 Mastery algorithm v1 (deterministic, versioned)

All constants live in a versioned config (`mastery_algorithm` table). The values below are the **initial proposal**, to be calibrated during the pilot.

For student *s* and competency *c*, take all ACTIVE evidence for *c* and its EQUIVALENT predecessors, with self-report weight 0.

```
w_src  = { EXAM: 1.5, TASK: 1.0, DIAGNOSTIC: 1.0, READING: 1.0, SELF_REPORT: 0.0 }
w_diff = { 1: 0.6, 2: 0.8, 3: 1.0, 4: 1.15, 5: 1.3 }
r_i    = 0.5 ^ (age_days_i / H)          -- recency weight; H = current half-life
q_i    = score_i × (0.5 + 0.5 × independence_i)

masteryScore = Σ (w_src·w_diff·r_i·q_i) / Σ (w_src·w_diff·r_i)
confidence   = 1 − exp( − Σ (w_src·r_i) / 3 )

Half-life H (retention): starts at 14 days; ×1.6 after each successful (q ≥ 0.8)
evidence observed on a *different day* than the previous success; reset to 14 after a failure (q < 0.5);
capped at 180 days.
retention(now) = 0.5 ^ (days_since_last_success / H)
```

**Levels** (in evaluation order):

| Level | Rule | Map color |
|---|---|---|
| `NOT_ASSESSED` | No evidence with weight > 0 | empty |
| `GAP` | confidence ≥ 0.4 and masteryScore < 0.5 | red |
| `DEVELOPING` | masteryScore < 0.7, or confidence < 0.4 | 1 |
| `PROFICIENT` | masteryScore ≥ 0.7 and confidence ≥ 0.5 | 2 |
| `MASTERED` | masteryScore ≥ 0.85, confidence ≥ 0.7, **and** ≥ 5 successes on ≥ 3 distinct days (OQ-2), **and** ≥ 2 distinct exercise types, **and** ≥ 1 success with independence = 1.0, **and** ≥ 1 evidence with `demonstratesUnderstanding`, **and** the latest EXAM evidence (if any) passed | 3 (darkest) |

**Flag `DECAYING`:** level is PROFICIENT or MASTERED but `retention < 0.5`. This schedules a reassessment (§5.3 knowledge decay). If the reassessment fails, the new evidence lowers the level naturally.

These rules meet §5.3 and §10:
- one exercise can never produce MASTERED (it needs repetition, variety and three different days);
- a correct answer without demonstrated understanding cannot produce MASTERED;
- hints lower `q` through independence;
- failed attempts stay in the evidence and keep pulling the score down until outweighed by later successes;
- retention over time is modeled explicitly.

### 5.3 Prerequisite gating (Q-A2: strict + parent override)

```
canStart(student, task) :=
  for every competency c targeted by task:
    for every REQUIRED prerequisite p of c:
      level(p) ∈ {PROFICIENT, MASTERED}  (DECAYING still counts until reassessed)
      OR an active GatingOverride(student, c) exists
```

- Checked deterministically at `BACKLOG → TO_DO` and when unblocking `BLOCKED → TO_DO`. Tasks already in progress are not pulled back.
- If gating fails, BC5 emits `KnowledgeGapDetected(p)`. BC7 creates remedial tasks for *p* and puts the dependent task in `BLOCKED`.
- `RECOMMENDED` dependencies only produce a warning to the planner (priority boost for the prerequisite).

### 5.4 Invariants
- **K1.** Evidence is immutable. Only the `status` (→ `REVOKED`) and `revoked_*` fields may change, enforced by a DB trigger.
- **K2.** `StudentCompetency` is written only by the MasteryCalculator, in the same transaction as the evidence that changes it.
- **K3.** No API exists to set mastery directly: not for AI, not for parents (Q-A3).
- **K4.** A change of `algorithmVersion` triggers a full rebuild of the projection. The old values are kept in `student_competency_history` for comparison.

### Decision D-02: Evidence-based, deterministic mastery
- **Why:** the spec treats task grade and mastery as separate (§10.2), requires several factors (§5.3), and forbids LLM-set thresholds (§6.2). An append-only evidence log with a pure function is the simplest model that satisfies all three and can explain every value to a parent ("mastered because of these 4 results").
- **Alternatives:** (a) Bayesian Knowledge Tracing; (b) IRT / Elo-style ability estimation; (c) the LLM judges mastery.
- **Trade-off:** hand-set constants are less statistically principled than BKT/IRT, but they need no calibration data, which we don't have for one student. (c) breaks §6.2.
- **Risks:** badly chosen constants lead to mastery that is too easy or too hard to reach. Mitigation: versioned config, rebuildable projection, and parent-visible explanations. Calibrate after 4–6 weeks of the pilot.

---

## 6. BC6 Assessment (core)

### 6.1 Concepts

- **Rubric** (template per subject × task type) → **RubricVersion** (immutable) → **RubricCriterion**:

  | Field | Meaning |
  |---|---|
  | `code` | Criterion identifier within the rubric |
  | `maxPoints` | The sum over criteria is 100 |
  | `kind` | `RESULT`, `METHOD`, `REASONING`, `INDEPENDENCE`, `PRESENTATION`, `SPELLING`, `READING_ACCURACY`, … |
  | `scoringMode` | `DETERMINISTIC` (answer keys), `AI` (model judgment), or `COMPUTED` (independence from hints) |
  | `competency` | Optional link to a competency |
  | `passThreshold` | Optional per-criterion minimum |

  The spec's *TaskCriteria* entity = the rubric version bound to a task, plus the task's completion criteria.
- **ErrorTaxonomy**: a per-subject catalog of error codes (e.g. `UKR.ORTH.SOFT_SIGN`, `UKR.ORTH.APOSTROPHE`, `UKR.PUNCT.COMMA_COMPLEX`, `MATH.ARITH.CARRY`). The AI must choose from the catalog, or use `OTHER` with a description (the parent can promote it to the catalog). This allows "repeated mistakes" detection (§10) with a plain SQL count.
- **Evaluation** of one TaskAttempt (or one diagnostic response):

  | Field | Meaning |
  |---|---|
  | `kind` | `PRIMARY`, `AUTO_RECHECK`, or `PARENT_REQUESTED` |
  | `criterionScores[]` | One score per rubric criterion |
  | `errors[]` | Identified errors, with code, item, quote and severity |
  | `totalScore` | 0–100, **computed in code** |
  | `grade12` | Mapped via the GradeScale version |
  | `confidence` | 0.0–1.0 |
  | `explanation` | Feedback for the student |
  | `recommendedNextAction` | `NONE`, `REWORK`, `REMEDIAL`, `ADVANCE`, `REASSESS` |
  | `evidence[]` | Quotes from the student's response |
  | `status` | `PENDING`, `COMPLETED`, `INCONCLUSIVE`, `FAILED_TECHNICAL`, `SUPERSEDED` |
  | `outcome` | `PASS` or `FAIL`, computed from the completion criteria |
  | `modelInvocationIds` | The AI calls that produced it |
  | `promptVersion` | Prompt version used |
- **GradeScale** → **GradeScaleVersion** → bands mapping 0–100 to 1–12 (Q-S5). The default bands are in §6.5.
- **DiagnosticSession**: adaptive initial assessment per enrolled subject (§5.1).
- **ReEvaluationRequest**: from a parent (T2). At most **one per attempt**.

### 6.2 Evaluation pipeline ("LLM proposes, domain decides")

```
TaskSubmitted
  │
  ├─1. Deterministic checks: task items with answer keys
  │     (choice, fill-blank, ordering, numeric, spelling of expected word forms)
  ├─2. AI evaluation (items with check_mode AI/HYBRID): the model returns EvaluationProposal JSON:
  │       per-criterion points + justification, errors (taxonomy codes), evidence quotes,
  │       confidence, recommended next action
  ├─3. Proposal validation (code). Rejected → retry once → FAILED_TECHNICAL:
  │       • every criterion code exists in the rubric version; 0 ≤ points ≤ maxPoints
  │       • DETERMINISTIC and COMPUTED criteria are NOT taken from the model (overwritten by code)
  │       • error codes exist in the taxonomy (or OTHER + text)
  │       • every evidence quote is a verbatim substring of the student's response (anti-hallucination)
  ├─4. Total = Σ points (code). grade12 = band(total). outcome = completion criteria (code)
  ├─5. Confidence gate (Q-A7):
  │       confidence ≥ θ (default 0.75) → COMPLETED
  │       else → AUTO_RECHECK: independent evaluation (stronger model, n=3 samples, median per criterion)
  │              recheck confidence ≥ θ and samples agree (spread ≤ 10 pts) → COMPLETED
  │              else → INCONCLUSIVE: task stays in REVIEW; parent notified (can view, cannot grade);
  │                     the evaluation can be retried later (e.g. after a model or prompt fix)
  └─6. Emit TaskEvaluated(outcome) → BC7 transition; EvaluationCompleted → BC5 evidence
```

**Effective evaluation of an attempt** = the most recent evaluation with status `COMPLETED`. Earlier ones become `SUPERSEDED`, and their evidence is `REVOKED` and replaced by the new evaluation's evidence. All of them stay in history (§10: previous results remain recorded).

**Parent re-evaluation (T2):** creates a `PARENT_REQUESTED` evaluation that always uses the AUTO_RECHECK method (stronger model, multi-sample). Its result replaces the effective one **in either direction** (it can lower a grade as well as raise it). It is limited to one per attempt, which prevents "asking until the grade is good".

### 6.3 Diagnostic assessment (§5.1)
- Item **selection is deterministic**, using the competency DAG:
  1. Start at competencies at the student's grade level for the subject.
  2. On a fail, probe the REQUIRED prerequisites (downward).
  3. On a pass, move to dependents (upward).
  4. Stop for a competency when it has 2 consistent results, or when the item budget per session is used up.
- The AI only **generates** an item for a given competency and difficulty (Examiner mode: no hints) and **proposes** its evaluation. Validation is the same pipeline as §6.2.
- Results become `DIAGNOSTIC` evidence. The student's self-reported recent work (§5.1) becomes `SELF_REPORT` evidence (weight 0). It is only used to choose where to start probing.
- When all enrolled subjects have a completed diagnostic, the system emits `InitialAssessmentCompleted`, which unlocks plan generation for that subject.

### 6.4 Invariants
- **A1.** `totalScore`, `grade12` and `outcome` are always computed by code from validated criterion scores. They are never taken from the model.
- **A2.** RubricVersion and GradeScaleVersion are immutable. An evaluation references the exact versions used.
- **A3.** Every evaluation has an explanation, criterion breakdown, errors (possibly empty), evidence, confidence and a recommended next action (§10.2).
- **A4.** No grade-editing API exists for anyone (Q-A3). A parent can only file a ReEvaluationRequest.
- **A5.** An Examiner-mode attempt with any HintEvent is invalid and rejected at submission. The hint API refuses hints for exam tasks.

### 6.5 Default 12-point scale (proposal, to confirm)

Based on the four Ukrainian levels: початковий 1–3, середній 4–6, достатній 7–9, високий 10–12.

| Points | 0–14 | 15–24 | 25–34 | 35–44 | 45–54 | 55–62 | 63–70 | 71–78 | 79–85 | 86–91 | 92–96 | 97–100 |
|---|---|---|---|---|---|---|---|---|---|---|---|---|
| Grade | 1 | 2 | 3 | 4 | 5 | 6 | 7 | 8 | 9 | 10 | 11 | 12 |

Default pass threshold for a task: **total ≥ 71** (grade 8, OQ-1), plus any per-criterion minimums in the rubric. Configurable per task type.

### Decision D-04: Supersede, never edit, evaluations
- **Why:** re-checks (Q-A7) and parent re-evaluation (T2) must not erase history (§9.4, §10), and mastery must follow the current truth.
- **Alternatives:** (a) update the evaluation in place with an audit log; (b) average all evaluations.
- **Trade-off:** more rows and the need for an "effective evaluation" rule. Averaging would let a wrong evaluation keep polluting the grade.
- **Risks:** evidence revocation must be atomic with the new evaluation. It is done in one transaction inside BC6 → BC5 through the outbox, and BC5's handler is idempotent (keyed by evaluation ID).

---

## 7. BC7 Learning Work (core): boards and the task state machine

### 7.1 Concepts
- **SubjectBoard**: one per (student, subject) (§9.3). At the grade 4→5 transition, a subject that keeps its code (e.g. `UKR_LANGUAGE`, `MATH`) keeps its board. A new subject (`LIT_READING` → `UKR_LITERATURE`, `I_EXPLORE_WORLD` → `NATURAL_SCIENCES`) gets a new board, and the old one becomes read-only.
- **LearningTask** (aggregate root):

  | Group | Fields |
  |---|---|
  | Classification | board, `taskType` (`LESSON_EXERCISE`, `HOMEWORK`, `REMEDIAL`, `REVIEW`, `EXAM`, `READING`), `mode` (`TRAINER` or `EXAMINER`) |
  | Content | title, description, instructions, learning objectives, competency references, linked materials |
  | Planning | difficulty 1–5, priority, estimated minutes, deadline (and original deadline) |
  | Grading | rubric version, completion criteria |
  | State | status, `consecutiveFailures`, `blockedReason`, `origin` (`PLANNER`, `REMEDIAL`, `DIAGNOSTIC_FOLLOWUP`, `PARENT_REQUEST`) |
  | Children | TaskItems, TaskAttempts, TaskStatusHistory |
- **TaskItem**: one question or exercise inside a task.

  | Field | Meaning |
  |---|---|
  | `itemType` | `FREE_TEXT`, `SINGLE_CHOICE`, `MULTI_CHOICE`, `FILL_BLANK`, `ORDERING`, `MATCHING`, `NUMERIC`, `DICTATION`, `VOICE_ANSWER`, `READ_ALOUD`, `PHOTO_WORK` |
  | `prompt` | Content shown to the student |
  | `answerKey` | **Never sent to the student API** |
  | `checkMode` | `DETERMINISTIC`, `AI`, or `HYBRID` |
  | `points` | Weight of the item |
  | `sourceMaterial` | Optional textbook exercise reference (e.g. "Вправа 125, с. 58") |
- **TaskAttempt**: attempt number, timestamps, item responses (text, choice, media assets for voice or photo), HintEvents, status `DRAFT`, `SUBMITTED` or `EVALUATED`.
- **TaskStatusHistory**: append-only (from, to, actor type, actor ID, reason, related attempt or evaluation, timestamp).

### 7.2 State machine (spec §9.4 + P5 + T1 + T2)

```mermaid
stateDiagram-v2
  [*] --> BACKLOG : created (AI_SYSTEM / PLANNER)
  BACKLOG --> TO_DO : scheduled & gating OK (SYSTEM)
  BACKLOG --> BLOCKED : gating fails (SYSTEM)
  TO_DO --> IN_PROGRESS : start (STUDENT)
  TO_DO --> BLOCKED : prerequisite gap found (SYSTEM)
  IN_PROGRESS --> REVIEW : submit attempt (STUDENT)
  REVIEW --> DONE : evaluation PASS (SYSTEM)
  REVIEW --> REWORK : evaluation FAIL, failures mod 3 ≠ 0 (SYSTEM)
  REVIEW --> BLOCKED : evaluation FAIL, every 3rd consecutive failure (SYSTEM, T1)
  REWORK --> IN_PROGRESS : start next attempt (STUDENT)
  BLOCKED --> TO_DO : remedial competencies ≥ PROFICIENT or gating override (SYSTEM)
  DONE --> REWORK : parent re-evaluation → FAIL (SYSTEM, T2)
  REWORK --> DONE : parent re-evaluation → PASS (SYSTEM, T2)
  BACKLOG --> CANCELLED : replanning (SYSTEM)
  TO_DO --> CANCELLED : replanning (SYSTEM)
  BLOCKED --> CANCELLED : replanning (SYSTEM)
  DONE --> [*]
  CANCELLED --> [*]
```

**Transition authority table** (enforced in the domain, not in the UI):

| From → To | STUDENT | SYSTEM (rules) | AI (proposal) | PARENT |
|---|---|---|---|---|
| BACKLOG → TO_DO | – | ✔ | may propose priority/date → planner decides | – |
| TO_DO → IN_PROGRESS | ✔ | – | – | – |
| IN_PROGRESS → REVIEW | ✔ (submit) | – | – | – |
| REVIEW → DONE / REWORK / BLOCKED | – | ✔ (from evaluation outcome) | ✘ (only via evaluation proposal) | ✘ |
| REWORK → IN_PROGRESS | ✔ | – | – | – |
| → BLOCKED, BLOCKED → TO_DO | – | ✔ | – | indirectly, via GatingOverride (BC5) |
| DONE ↔ REWORK | – | ✔ (re-evaluation result only) | – | indirectly, via ReEvaluationRequest |
| → CANCELLED | – | ✔ (replanning, curriculum change) | – | ✘ (Q-A3). Can ask the planner to reschedule instead |

### 7.3 Invariants
- **W1.** All transitions go through `LearningTask.transition(to, actor, reason, ref)`, which checks the authority table and writes TaskStatusHistory in the same transaction. There is no other way to change `status`.
- **W2.** The student can never cause `→ DONE` (§9.3).
- **W3.** Unlimited attempts (Q-A4). After every 3rd consecutive failed evaluation (T1), the task goes to `BLOCKED` with reason `REMEDIATION`. BC7 creates REMEDIAL tasks for the competencies whose criteria failed, or for their weakest prerequisites. The task reopens automatically (`BLOCKED → TO_DO`) when those competencies reach PROFICIENT. `consecutiveFailures` resets on unblock and on PASS.
- **W4.** Overdue is a derived flag (`deadline < now` and status not terminal), not a state (Q-A5). The planner moves `deadline`. `originalDeadline` is kept, and each change is logged in TaskStatusHistory (reason `DEADLINE_RESCHEDULED`) for reporting.
- **W5.** Examiner tasks: a failure leads to REWORK as usual, but the next attempt gets a **freshly generated variant** of the items (same competencies, same rubric version). This prevents memorizing the answers. Earlier variants are kept.
- **W6.** Task content (instructions, items, answer keys) is **frozen** once the task leaves BACKLOG. A different task must be created to change it.

### Decision D-03: State machine with actor-aware authority table in the domain
- **Why:** §9.3–9.4 and §6.2 require deterministic transitions and forbid the student from completing tasks. Putting authority in the aggregate makes it impossible to bypass from the UI, the AI or the Telegram bot.
- **Alternatives:** a Spring State Machine library; validation in the API layer only.
- **Trade-off:** a small hand-written transition table (~15 rows) is simpler and easier to test than a framework.
- **Risks:** a missing transition blocks a real workflow. Mitigation: property-based tests over random event sequences checking the invariants W1–W6.

### Decision D-07: Task content lives in PostgreSQL, generation traces in MongoDB
- **Why:** what the student was asked and the answer key are core facts that grading depends on. The spec says Mongo must not be a second source of truth (§13).
- **Alternative:** keep generated exercises in Mongo (`GeneratedExercises`) and reference them from tasks.
- **Trade-off:** some duplication. Mongo `generated_exercises` keeps the generation trace (prompt, raw output, discarded variants), and Postgres keeps the accepted, frozen content.
- **Risk:** none significant.

---

## 8. BC8 Tutoring & Reading

### 8.1 LearningSession (tutoring)
- A time-boxed interaction in one mode (`MENTOR`, `TRAINER`, `EXAMINER`), optionally tied to a ScheduleItem and a LearningTask.
- It records actual start and end, active seconds, the input mode (`VOICE`, `TEXT`, `MIXED`), the presence summary (camera, Q-V2), and an `offPlan` flag for out-of-curriculum questions (§6.1: answered, the plan is not changed).
- Conversation transcripts are in Mongo `ai_conversation_sessions` (derived). The session row in Postgres is the fact used for time-spent reports.
- Hints are owned by BC7 (HintEvent on the attempt). The Trainer mode asks BC7 for a hint, and BC7 refuses in EXAMINER mode (A5).

### 8.2 Reading
- **ReadingPassage**: the text the student reads (from a validated material or generated and approved), with word count, difficulty and grade.
- **ReadingSession**:

  | Field | Meaning |
  |---|---|
  | passage | The ReadingPassage read |
  | `interactionMode` | Spec §7.1 level used: `BEGINNER` … `ADVANCED` |
  | audio | Media asset (30-day retention, Q-V3) |
  | `wordEvents[]` | Per word: expected, recognized, type (`CORRECT`, `SUBSTITUTED`, `OMITTED`, `INSERTED`, `MISPRONOUNCED_SUSPECTED`, `REPEATED`), start/end times, pause before |
  | metrics | WCPM, accuracy %, omissions, substitutions, insertions, long pauses, comprehension score, pronunciation confidence |
  | camera | `presenceRatio`, `gazeOnTextRatio` (aggregates only, no frames) |
- Alignment of ASR output with the reference text, and all metrics, are **computed in code**. The LLM only generates and evaluates comprehension questions.
- **ReadingProfile** (per student, separate from language competencies, §7.1):
  - `level` and `levelHistory`;
  - deterministic level rules on a rolling window of the last 5 sessions, with **hysteresis** (promotion needs 3 of 5 sessions above the threshold, demotion needs 3 of 5 below) to avoid flapping;
  - thresholds are a versioned config, using WCPM and accuracy norms per grade, to calibrate in the speech spike.
- The reading level controls how much the student reads aloud versus the AI (§7.1). If a deficiency is detected (accuracy < threshold), the planner adds mandatory `READING` tasks (§7.1: "require oral reading").
- A reading session may *also* produce `READING` evidence for linked reading competencies (e.g. "читає вголос вірно, виразно…").

### Decision D-05: Reading proficiency is a separate aggregate, not a competency
- **Why:** §7.1 requires it to be tracked separately and to drive interaction modes in real time across all subjects.
- **Alternative:** model reading as competencies in `LIT_READING`.
- **Trade-off:** two related but different measurements, which reports must explain clearly.
- **Risks:** the thresholds depend on the quality of the speech recognition (R3). Pronunciation events are marked "suspected" with a confidence value until the spike proves the accuracy.

---

## 9. BC9 Planning

- **PlanRun**: one execution of the deterministic planner. It records trigger, inputs hash, algorithm version, horizon, result summary, and an AI explanation (optional, text only).
- **ScheduleItem**:

  | Field | Meaning |
  |---|---|
  | `type` | `LESSON`, `TASK_WORK`, `ASSESSMENT`, `READING`, `REVIEW`, `BREAK` |
  | references | Subject, task, competency |
  | time | Start, end |
  | `status` | `PLANNED`, `IN_PROGRESS`, `COMPLETED`, `MISSED`, `RESCHEDULED`, `CANCELLED` |
  | `rescheduledFromId` | The item this one replaces |
  | `createdByPlanRun` | The PlanRun that created it |
  | `lockedByParent` | Set when a parent fixed the item |
- **Inputs:**
  - enrollments and the competency DAG (BC3);
  - mastery levels, gaps and DECAYING flags (BC5);
  - open tasks, deadlines and priorities (BC7);
  - reading profile (BC8);
  - student availability and workload caps (BC2);
  - **device hard limits** (BC10): allowed window, max continuous use, break lengths.
- **Algorithm v1:** a greedy priority allocator.
  - Priority = gaps on REQUIRED prerequisites > overdue > deadline proximity > DECAYING reviews > new material.
  - Subject interleaving rules apply.
  - A break is inserted whenever accumulated activity reaches the policy limit.
  - Timefold Solver is the upgrade path.
- **Invariants:**
  - **P1.** The planner never schedules outside the device's allowed window, never exceeds max continuous time, and never shortens a break (single source of break truth = BC10 policy, ARCH-00 §3.6).
  - **P2.** Past items are never rewritten. Missed items get status `MISSED` and a new item with `rescheduledFromId`.
  - **P3.** A PlanRun is idempotent for the same inputs hash.
  - **P4.** The planner doesn't cross the daily window end with a lesson or exam (Q-D5).
- **P5 (OQ-3, family education).** UATeacher is the student's *main* education. Consequences:
  - Availability is the full learning day, not "after school". Defaults come from the device window and workload caps.
  - The planner must cover **all ACTIVE competencies of the enrolled curricula by the end of the academic year**. Each PlanRun computes *program coverage* (planned and mastered vs. remaining, by weeks left) and reports any deviation to parents.
  - A new input, **AcademicCalendar** (academic year, term dates, holidays, annual assessment dates at the school where the student is registered), defines the horizon. Annual assessment dates create `ASSESSMENT` milestones.
  - School homework entry is not needed.
- **Triggers:** MasteryChanged, KnowledgeGapDetected, TaskStatusChanged, TaskOverdue, PolicyChanged, parent "reschedule" command, and a nightly run.

---

## 10. BC10 Device Policy (deterministic)

### 10.1 Concepts
- **Device**: an enrolled student PC (Fedora 44, KDE Plasma, Wayland). It has an Ed25519 public key from enrollment, the agent version, last seen time, and status.
- **AppCatalog**: a parent-maintained list (Q-D4) of `AppDefinition`s.
  - Match rules: executable path, flatpak ID, desktop-file ID, process name.
  - Category: `GAME`, `EDUCATIONAL`, `BROWSER_MANAGED`, `BROWSER_OTHER`, `DISTRACTING`, `SYSTEM`, `UATEACHER`, `OTHER`.
  - The agent reports unknown executables, and the parent classifies them.
- **PolicyVersion**: an immutable, **signed** snapshot (JSON, schema-versioned). It contains:
  - allowed window per weekday (default 08:00–21:00);
  - max continuous use (180 min);
  - learning break (15–20 min) and minimum break after gaming (30 min);
  - category rules per **mode** (`LEARNING`, `FREE`, `BREAK`, `LOCKED`);
  - Chromium URL allow and block lists per mode;
  - gaming quotas.

  The backend signs it with a server key. The agent verifies the signature and enforces it.
- **PolicyGrant**: a temporary, signed exception.
  - Type: `EXTRA_GAMING_MINUTES`, `UNLOCK_APP`, `EXTEND_WINDOW`, `EMERGENCY_UNLOCK`.
  - It has a scope, a validity window, the parent who granted it, and its source (`PARENT_COMMAND` or `EMERGENCY_ACCESS`).
- **UsageInterval**: synced from the agent. It has an agent-generated ID (idempotency), app or raw executable, category, mode, foreground flag, start and end. Daily aggregates are derived from it.
- **EmergencyAccessRequest**: requested → approved | denied | expired → used.
  - Method: `TELEGRAM_OTP`, `TOTP_OFFLINE` or `PARENT_PASSWORD`.
  - The code is stored only as a hash.
  - Offline TOTP unlocks are recorded by the agent and synced later (§11.4 step 7).
- **EnforcementEvent**: blocked launch, process terminated, lock applied, tamper detected (e.g. agent heartbeat gap).

### 10.2 Invariants
- **D1.** The agent enforces only policies and grants with a valid server signature and a monotonic, increasing version number. It refuses downgrades.
- **D2.** Offline: the last valid policy is enforced. Grants expire by **monotonic time** since receipt, so changing the clock has no effect. Connectivity loss never adds permissions (§17).
- **D3.** Emergency unlock is always possible: online via Telegram approval, offline via TOTP checked by the daemon. It does not depend on task completion (§11.4).
- **D4.** Every policy change, grant, and emergency request or use is written to the AuditLog with the actor.
- **D5.** Policy changes from the Parent Assistant are executed only after explicit confirmation (Q-P3). The AI can never create a PolicyVersion or a PolicyGrant itself.
- **D6.** Learning time vs gaming vs other time is classified by **category + mode**, deterministically, never by AI (§11.3).

### Decision D-10: Policy as a signed, versioned JSON snapshot
- **Why:** the agent needs one self-contained document it can verify and enforce offline. Signing protects against local tampering (§18: protection against unauthorized policy modifications), even though the backend runs on the same PC (T3).
- **Alternatives:** normalized policy tables synced row by row; an unsigned config file.
- **Trade-off:** editing happens on structured data in the backend (catalog and settings tables), and publishing compiles it into a snapshot. Two representations, but a clean boundary.
- **Risks:** schema evolution between backend and agent versions. Mitigation: a `schemaVersion` field. The agent refuses unknown major versions and keeps enforcing the last known good policy.

---

## 11. BC11 Parent Channel, BC1, BC2 (summary)

- **ParentCommand**: the confirmation flow for every write action (Q-P3). The Parent Assistant (AI) turns natural language into a typed `ParentCommand` with status `PROPOSED`. The bot shows Confirm / Cancel buttons, and only `CONFIRMED` commands are executed through the owning module's API. Then the status becomes `EXECUTED` or `FAILED`, with the result. It expires after 10 minutes.
- **Notification**: recipient, channel (`TELEGRAM`, `EMAIL`), type, payload, dedup key, status, attempts.
- **Report**: type (`DAILY`, `WEEKLY`, `ON_DEMAND`, `DETAILED_EMAIL`), period, generated content (Mongo or MinIO), delivery status. Report *content* is computed from Postgres facts. The AI only writes the narrative.
- **BC1:**
  - `Household` (tenant root, timezone `Europe/Kyiv`, locale `uk`);
  - `UserAccount` (role `PARENT`, `STUDENT` or `ADMIN`; password hash; TOTP secret for parents, encrypted);
  - `ChannelBinding` (Telegram user ID ↔ parent account, verified by a one-time pairing code).
  - All parents have equal rights, any one approval is enough, and all are notified (Q-P2).
- **BC2:**
  - `Student`: name, birth date, current grade. Created only by a parent through the onboarding flow (ARCH-11), together with the student's login, in one transaction.
  - `OnboardingRun`: the wizard's draft and progress per household (ARCH-11 §4.1); it owns no domain data after completion.
  - `StudentProfile`: availability windows, daily workload caps per subject, preferences.
  - `Consent`: type `DEVICE_MONITORING`, `MICROPHONE`, `CLOUD_SPEECH`, `CAMERA_PRESENCE`, `CAMERA_READING`, or `MEDIA_RETENTION`; the parent who granted it; when it was granted and revoked; the consent text version. Every sensor feature checks for an active consent before it starts.

---

## 12. Cross-cutting domain rules

| # | Rule |
|---|---|
| X1 | **IDs:** UUIDv7, generated by the application (time-ordered, safe to create offline in the agent). |
| X2 | **Time:** all instants are `timestamptz` in UTC. Schedule logic uses the household timezone (`Europe/Kyiv`, DST-aware). The agent uses monotonic time for durations. |
| X3 | **Tenant:** `household_id` on every aggregate root, from day one (§2.1 future SaaS). No row-level security in the MVP. |
| X4 | **Actor:** every command carries an `Actor(type, id)`, with type `STUDENT`, `PARENT`, `SYSTEM`, `AI_AGENT` (and agent name), or `DEVICE`. The audit log and status histories store it. |
| X5 | **AI traceability:** any entity created from AI output stores `model_invocation_id`(s) and `prompt_version`. |
| X6 | **Data minimization in prompts:** the student's name is replaced by a role word; no birth date, household data or device data is sent to the LLM unless a feature needs it. |
| X7 | **Media:** every binary goes through `MediaAsset`, with retention class and `delete_after`. Raw audio and photos are kept 30 days (Q-V3). A purge job writes audit entries. |

---

## 13. Domain events (catalog; payload contracts in ARCH-07)

> **Superseded in detail by [ARCH-07](07-event-contracts.md) §7.** Names were normalized (`<module>.<aggregate>.<verb>`), `LearningTaskEvaluated` + `EvaluationCompleted` merged (D-48), and several entries became module-private jobs or synchronous calls (ARCH-07 §7.10). The table below is kept as the original catalog.

| Event | Publisher | Main consumers |
|---|---|---|
| DocumentUploaded, DocumentProcessingCompleted | BC4 | AI (extraction), BC11 (notify parent to review) |
| ContentProposalReviewed, CurriculumContentValidated | BC4 | BC3 (apply), BC7 |
| CurriculumVersionActivated, EnrollmentChanged | BC3 | BC5, BC9, BC6 (diagnostic) |
| InitialAssessmentCompleted | BC6 | BC9 |
| LearningTaskCreated, LearningTaskSubmitted, LearningTaskStatusChanged | BC7 | BC6, BC9, BC11 |
| LearningTaskEvaluated / EvaluationCompleted / EvaluationInconclusive | BC6 | BC7, BC5, BC11 |
| ReEvaluationRequested | BC6 | AI |
| CompetencyAssessed (evidence appended), MasteryChanged, KnowledgeGapDetected, CompetencyDecaying | BC5 | BC7, BC9, BC11 |
| ReadingSessionScored, ReadingLevelChanged | BC8 | BC5, BC9 |
| LearningPlanGenerated, ScheduleUpdated | BC9 | BC10, Student UI, BC11 |
| DevicePolicyUpdated, PolicyGrantIssued | BC10 | Desktop agent (push), BC11 |
| EmergencyAccessRequested, EmergencyAccessApproved, EmergencyAccessUsed | BC10 | BC11 |
| ParentCommandConfirmed | BC11 | target module |

All are delivered at least once and consumed idempotently.

---

## 14. Open questions raised by this document (resolved 2026-12-18)

| # | Question | Decision |
|---|---|---|
| OQ-1 | 12-point bands and task pass threshold | Bands as in §6.5. **Pass at total ≥ 71 (grade 8)** |
| OQ-2 | Mastery v1 constants | Accepted with a **stricter MASTERED: ≥ 5 successes on ≥ 3 distinct days**. Calibrate after the pilot |
| OQ-3 | Supplement or main education | **Main education (сімейна форма навчання)**, see §9 rule P5 |
| OQ-4 | Gating threshold for REQUIRED prerequisites | **PROFICIENT** |
| OQ-5 | Fresh exam variants on rework | **Yes** (W5) |

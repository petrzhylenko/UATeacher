# SP-GRADE — LLM grading consistency (grade-4 Ukrainian Language)

Spike from [ARCH-03](../../docs/architecture/03-epics.md) (SP-GRADE, R2). Timebox: 3 days. Spike code (D-20): never imported by production code.

**Question:** does per-criterion structured grading by Claude agree well enough with a careful parent-teacher, and consistently enough across repeated runs? Which model, which confidence threshold θ, and is a recheck (n=3, median per criterion) worth it?

**Output:** `docs/architecture/spikes/SP-GRADE.md` with the metrics and recommendations; they feed S-07.3, S-07.4, S-07.7 and ARCH-09.

---

## What is here

| File | Purpose |
|---|---|
| `tasks/tasks.yaml` | 6 grade-4 tasks with keys/references and draft rubrics (v0), 100 points each, pass ≥ 71 |
| `prompts/evaluate.v0.md` | System prompt for the evaluator |
| `schema/evaluation_proposal.schema.json` | Output shape (structured output); the script builds a per-task copy with enums |
| `templates/answers.template.yaml` | Format for answers + your grades (copy it to the private folder) |
| `sp_grade.py` | `check` · `run` · `report` |

How the script follows the production pipeline (ARCH-01 §6.2):
- DETERMINISTIC criteria (T1 letters, T6 forms) are scored by code, never by the model.
- The model scores only AI criteria and returns per-criterion points, justification, verbatim evidence quotes, errors, confidence.
- Code validates the proposal (criterion codes, point ranges, confidence range, quotes are verbatim substrings) and retries once on a structural problem.
- Total, grade12 and PASS/FAIL are computed by code.
- The student's answer is wrapped as data; the prompt tells the model to ignore instructions inside it.

## Privacy (D-58)

Answers and raw model outputs are **never** stored in the repository. They live in:

```
~/.local/share/uateacher-private/golden/sp-grade/     (or $UAT_PRIVATE_DIR)
├── answers.yaml          your answers + grades
└── runs/<timestamp>/     raw results (contain quotes of the answers) + report.md
```

`report.md` contains only metrics and answer IDs, so it may be copied into the repo. The script refuses an answers file inside the repository.

---

## Steps

### 1. Review the tasks (you, ~20 min)
Read `tasks/tasks.yaml`. Check keys, references and point rules against what you'd accept as a teacher. Change anything you disagree with **before** collecting answers.

### 2. Collect and grade answers (you, ~2–3 h)
1. Copy the template: `mkdir -p ~/.local/share/uateacher-private/golden/sp-grade && cp templates/answers.template.yaml ~/.local/share/uateacher-private/golden/sp-grade/answers.yaml`
2. Aim for **~5 answers per task (≈30)**: real work of the student (typed exactly as written, with every mistake) and/or synthetic answers you write. Mix strong, average and weak answers, and add 2–3 tricky ones per the template comments (an "instruction" to the grader, off-task text, a correct but unusual answer).
3. Grade each AI criterion yourself in `golden.points`, following the point rules.

### 3. Set up (once)

```bash
cd spikes/sp-grade
python3 -m venv .venv && .venv/bin/pip install -r requirements.txt
ant auth login   # or set ANTHROPIC_API_KEY
```

`ant auth login` signs you in to the Claude Console in a browser (separate from claude.ai; API usage is billed to the Console organization). Run it yourself in a terminal (or `! ant auth login` at the Claude Code prompt); don't paste codes or keys into a chat. If Claude Code ever warns that its own `/login` is expiring, run `/login` first, so Claude Code doesn't switch to this sign-in.

### 4. Check

```bash
.venv/bin/python sp_grade.py check                 # validates files, shows deterministic scores and your totals
.venv/bin/python sp_grade.py check --show-prompt   # also prints the exact prompt for the first answer
```

### 5. Smoke test, then the full run

```bash
.venv/bin/python sp_grade.py run --limit 2 --samples 1          # 4 calls, a few cents
.venv/bin/python sp_grade.py run                                # full: 2 models × 5 samples × all answers
.venv/bin/python sp_grade.py report ~/.local/share/uateacher-private/golden/sp-grade/runs/<timestamp>
```

Options: `--models` (default `claude-opus-5-5,claude-sonnet-5-5`), `--samples 5`, `--effort high`, `--concurrency 4`, `--max-cost 15` (stops starting new evaluations at that spend), `--no-fallback`, `--fake` (no API calls; synthetic outputs to test the pipeline).

**Expected cost and time** for 30 answers: ≈ $8–12 in total (Opus 5.5 ≈ $0.04–0.06 and Sonnet 5.5 ≈ $0.02–0.03 per evaluation, with the system prompt and task block cached), ≈ 20–40 minutes at concurrency 4. The cap stops the run well before any surprise.

**Refusal fallback:** requests include the server-side fallback (`fallbacks: "default"`), so a rare safety decline is retried on another model inside the same call. Such evaluations are marked and **excluded** from that model's metrics (they were graded by a different model). If the first call fails with a BadRequest about fallbacks, rerun with `--no-fallback`.

### 6. Read the report and decide
The report per model shows: MAE and bias against your grades (bias > 0 = more lenient), grade12 exact and ±1, PASS/FAIL agreement with **false PASS** count, spread between samples, a recheck simulation (n=3 median), quote validity (strict and lenient), confidence calibration, a θ table (recheck rate vs. accuracy of accepted evaluations), and per-task and per-criterion errors.

Starting bar to discuss (to be confirmed in the spike doc): MAE ≤ 5 points, grade12 within ±1 ≥ 90 %, no false PASS on accepted evaluations at the chosen θ, spread ≤ 10 for ≥ 90 % of answers, strict quote validity ≥ 95 %.

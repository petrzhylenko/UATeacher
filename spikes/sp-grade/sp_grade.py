#!/usr/bin/env python3
"""SP-GRADE — LLM grading consistency spike for grade-4 Ukrainian Language (ARCH-03 SP-GRADE).

Spike code (D-20): never imported by production modules.

Commands
  check   Validate tasks + private answers; show deterministic scores to confirm keys.
  run     Grade every answer N times on each model; store raw results privately.
  report  Compute metrics for a run; write report.md (metrics only, safe to commit).

Private data (answers, raw model outputs) lives outside the repository (D-58):
  $UAT_PRIVATE_DIR or ~/.local/share/uateacher-private/golden/sp-grade/
"""
from __future__ import annotations

import argparse
import copy
import json
import os
import random
import re
import statistics
import sys
import threading
import time
from concurrent.futures import ThreadPoolExecutor, as_completed
from dataclasses import dataclass, field
from datetime import datetime, timezone
from pathlib import Path

import jsonschema
import yaml

HERE = Path(__file__).resolve().parent
TASKS_FILE = HERE / "tasks" / "tasks.yaml"
PROMPT_FILE = HERE / "prompts" / "evaluate.v0.md"
SCHEMA_FILE = HERE / "schema" / "evaluation_proposal.schema.json"
PROMPT_VERSION = "evaluate.v0"

DEFAULT_PRIVATE = Path.home() / ".local" / "share" / "uateacher-private" / "golden" / "sp-grade"

# USD per 1M tokens: input, output, cache read, cache write (5-minute TTL = 1.25 x input).
PRICES = {
    "claude-opus-5-5": (4.00, 20.00, 0.20, 5.00),
    "claude-sonnet-5-5": (2.00, 10.00, 0.10, 2.50),
    "claude-haiku-5-5": (0.10, 0.50, 0.01, 0.125),
}
DEFAULT_MODELS = ["claude-opus-5-5", "claude-sonnet-5-5"]
FALLBACK_BETA = "server-side-fallback-2026-07-01"

# ARCH-01 §6.5 grade bands: upper bound of total points -> grade.
BANDS = [(14, 1), (24, 2), (34, 3), (44, 4), (54, 5), (62, 6), (70, 7), (78, 8), (85, 9), (91, 10), (96, 11), (100, 12)]
THETAS = [0.6, 0.7, 0.75, 0.8, 0.85, 0.9]
APOSTROPHES = "'ʼ’`´‘"


# ----------------------------------------------------------------------------- helpers

def private_dir() -> Path:
    return Path(os.environ.get("UAT_PRIVATE_DIR", DEFAULT_PRIVATE)).expanduser()


def grade12(total: float) -> int:
    t = round(total)
    for upper, g in BANDS:
        if t <= upper:
            return g
    return 12


def norm_text(s: str) -> str:
    """Normalization for the *lenient* quote check: whitespace, apostrophes, dashes, quotes."""
    s = s.replace("\u00a0", " ")
    for a in APOSTROPHES:
        s = s.replace(a, "'")
    s = re.sub(r"[‐-―−]", "-", s)
    s = s.replace("«", '"').replace("»", '"').replace("“", '"').replace("”", '"')
    return re.sub(r"\s+", " ", s).strip()


def norm_word(s: str) -> str:
    return norm_text(s).lower().strip(" .,;:!?\"'()")


def response_text(answer: dict) -> str:
    return "\n".join(f"{k}: {v}" for k, v in answer["response"].items())


def percentile(values: list[float], p: float) -> float:
    if not values:
        return float("nan")
    v = sorted(values)
    k = (len(v) - 1) * p
    lo, hi = int(k), min(int(k) + 1, len(v) - 1)
    return v[lo] + (v[hi] - v[lo]) * (k - lo)


def spearman(xs: list[float], ys: list[float]) -> float:
    if len(xs) < 3:
        return float("nan")

    def ranks(a):
        order = sorted(range(len(a)), key=lambda i: a[i])
        r = [0.0] * len(a)
        i = 0
        while i < len(order):
            j = i
            while j + 1 < len(order) and a[order[j + 1]] == a[order[i]]:
                j += 1
            for k in range(i, j + 1):
                r[order[k]] = (i + j) / 2
            i = j + 1
        return r

    rx, ry = ranks(xs), ranks(ys)
    mx, my = statistics.mean(rx), statistics.mean(ry)
    num = sum((a - mx) * (b - my) for a, b in zip(rx, ry))
    den = (sum((a - mx) ** 2 for a in rx) * sum((b - my) ** 2 for b in ry)) ** 0.5
    return num / den if den else float("nan")


# ----------------------------------------------------------------------------- loading

def load_tasks() -> dict:
    data = yaml.safe_load(TASKS_FILE.read_text(encoding="utf-8"))
    data["by_id"] = {t["id"]: t for t in data["tasks"]}
    for t in data["tasks"]:
        total = sum(c["max_points"] for c in t["criteria"])
        if total != 100:
            raise SystemExit(f"{t['id']}: criteria total {total}, expected 100")
    return data


def load_answers(tasks: dict) -> list[dict]:
    path = private_dir() / "answers.yaml"
    if not path.exists():
        raise SystemExit(
            f"No answers file at {path}\n"
            f"Copy templates/answers.template.yaml there (outside the repo) and fill it in."
        )
    if path.resolve().is_relative_to(HERE.parent.parent):
        raise SystemExit(f"Refusing: answers file {path} is inside the repository (D-58).")
    data = yaml.safe_load(path.read_text(encoding="utf-8")) or {}
    answers = data.get("answers") or []
    problems = []
    seen = set()
    for a in answers:
        aid = a.get("id")
        if aid in seen:
            problems.append(f"{aid}: duplicate id")
        seen.add(aid)
        task = tasks["by_id"].get(a.get("task"))
        if not task:
            problems.append(f"{aid}: unknown task {a.get('task')}")
            continue
        if a.get("source") not in ("REAL", "SYNTHETIC"):
            problems.append(f"{aid}: source must be REAL or SYNTHETIC")
        if not isinstance(a.get("response"), dict) or not a["response"]:
            problems.append(f"{aid}: response must be a non-empty map of item -> text")
        ai_codes = {c["code"] for c in task["criteria"] if c["type"] == "AI"}
        pts = (a.get("golden") or {}).get("points") or {}
        if set(pts) != ai_codes:
            problems.append(f"{aid}: golden.points must have exactly {sorted(ai_codes)}, got {sorted(pts)}")
        for c in task["criteria"]:
            if c["code"] in pts and not (0 <= pts[c["code"]] <= c["max_points"]):
                problems.append(f"{aid}: {c['code']} = {pts[c['code']]} outside 0..{c['max_points']}")
    if problems:
        raise SystemExit("answers.yaml problems:\n  " + "\n  ".join(problems))
    return answers


# ----------------------------------------------------------------------------- deterministic criteria

def deterministic_scores(task: dict, answer: dict) -> dict[str, dict]:
    """Return {criterion_code: {points, detail}} for DETERMINISTIC criteria (code, never the model)."""
    out = {}
    items = task["items"]
    for c in task["criteria"]:
        if c["type"] != "DETERMINISTIC":
            continue
        per = c["max_points"] / len(items)
        correct, detail = 0, []
        for it in items:
            raw = str(answer["response"].get(it["id"], ""))
            if c["check"] == "letter_per_item":
                m = re.search(r"[еиЕИ]", raw)
                got = m.group(0).lower() if m else ""
                ok = got == it["key"]["letter"]
            elif c["check"] == "form_per_item":
                first = re.split(r"\s*[—–\-,:]\s*", raw.strip(), maxsplit=1)[0]
                got = norm_word(first)
                ok = got in [norm_word(f) for f in it["key"]["forms"]]
            else:
                raise SystemExit(f"unknown check {c['check']}")
            correct += ok
            detail.append(f"{it['id']}={'ok' if ok else 'x'}({got or '∅'})")
        out[c["code"]] = {"points": round(per * correct, 2), "detail": " ".join(detail)}
    return out


# ----------------------------------------------------------------------------- prompt building

def task_block(task: dict, tasks: dict) -> str:
    """Stable per task (cached): task, items with keys/references, rubric, error codes."""
    lines = [f"# Task {task['id']}: {task['title']}", "", f"Instructions to the student: {task['instructions']}"]
    if task.get("text"):
        lines += ["", "Text the student read:", task["text"]]
    if task.get("response_format"):
        lines += ["", f"Expected response format: {task['response_format']}"]
    lines += ["", "## Items and answer key / reference (never shown to the student)"]
    for it in task["items"]:
        ref = it.get("key") or it.get("reference")
        lines.append(f"- {it['id']}: «{it['prompt']}» — key/reference: {json.dumps(ref, ensure_ascii=False)}")
    lines += ["", "## Criteria to score (you score these)"]
    for c in task["criteria"]:
        if c["type"] == "AI":
            lines.append(f"- {c['code']} (0–{c['max_points']} points): {c['description']}")
    det = [c for c in task["criteria"] if c["type"] == "DETERMINISTIC"]
    if det:
        lines += ["", "## Criteria already scored by code (context only — do NOT score)"]
        for c in det:
            lines.append(f"- {c['code']} ({c['max_points']} points): {c['description']}")
    lines += ["", "## Allowed error codes"]
    for code, desc in tasks["error_codes"].items():
        lines.append(f"- {code}: {desc}")
    return "\n".join(lines)


def answer_block(task: dict, answer: dict, det: dict) -> str:
    lines = []
    if det:
        lines.append("Results of criteria scored by code: " + "; ".join(f"{k}: {v['points']} ({v['detail']})" for k, v in det.items()))
        lines.append("")
    lines.append("<student_response>")
    lines.append(response_text(answer))
    lines.append("</student_response>")
    return "\n".join(lines)


def task_schema(task: dict, tasks: dict) -> dict:
    schema = json.loads(SCHEMA_FILE.read_text(encoding="utf-8"))
    for key in ("$schema", "$id", "title", "description"):
        schema.pop(key, None)
    s = copy.deepcopy(schema)
    s["properties"]["criteria"]["items"]["properties"]["code"]["enum"] = [c["code"] for c in task["criteria"] if c["type"] == "AI"]
    s["properties"]["errors"]["items"]["properties"]["code"]["enum"] = list(tasks["error_codes"])
    return s


# ----------------------------------------------------------------------------- model calls

@dataclass
class CallResult:
    text: str | None
    stop_reason: str
    latency_s: float
    usage: dict
    fallback_ran: bool = False
    request_id: str | None = None
    error: str | None = None


class ClaudeClient:
    def __init__(self, use_fallback: bool, effort: str):
        import anthropic  # imported here so `check` / `report` / `--fake` work without the SDK

        self.anthropic = anthropic
        self.client = anthropic.Anthropic()
        self.use_fallback = use_fallback
        self.effort = effort

    def call(self, model: str, system: str, task_text: str, answer_text: str, schema: dict) -> CallResult:
        params = dict(
            model=model,
            max_tokens=16000,
            system=[{"type": "text", "text": system, "cache_control": {"type": "ephemeral"}}],
            messages=[{
                "role": "user",
                "content": [
                    {"type": "text", "text": task_text, "cache_control": {"type": "ephemeral"}},
                    {"type": "text", "text": answer_text},
                ],
            }],
            output_config={"effort": self.effort, "format": {"type": "json_schema", "schema": schema}},
        )
        t0 = time.monotonic()
        try:
            if self.use_fallback:
                resp = self.client.beta.messages.create(**params, betas=[FALLBACK_BETA], fallbacks="default")
            else:
                resp = self.client.messages.create(**params)
        except self.anthropic.BadRequestError as e:
            return CallResult(None, "error", time.monotonic() - t0, {}, error=f"BadRequest: {e.message}")
        except self.anthropic.RateLimitError as e:
            return CallResult(None, "error", time.monotonic() - t0, {}, error=f"RateLimit: {e.message}")
        except self.anthropic.APIStatusError as e:
            return CallResult(None, "error", time.monotonic() - t0, {}, error=f"APIStatus {e.status_code}: {e.message}")
        except self.anthropic.APIConnectionError as e:
            return CallResult(None, "error", time.monotonic() - t0, {}, error=f"Connection: {e}")
        latency = time.monotonic() - t0
        u = resp.usage
        usage = {
            "input": u.input_tokens or 0,
            "output": u.output_tokens or 0,
            "cache_read": getattr(u, "cache_read_input_tokens", 0) or 0,
            "cache_write": getattr(u, "cache_creation_input_tokens", 0) or 0,
        }
        fallback_ran = any(getattr(it, "type", None) == "fallback_message" for it in (getattr(u, "iterations", None) or []))
        text = next((b.text for b in resp.content if b.type == "text"), None)
        return CallResult(text, resp.stop_reason, latency, usage, fallback_ran, getattr(resp, "_request_id", None))


class FakeClient:
    """Deterministic-ish stand-in for testing the pipeline without API calls or cost."""

    def __init__(self, answers_by_id: dict, tasks: dict, seed: int = 7):
        self.answers = answers_by_id
        self.tasks = tasks
        self.rng = random.Random(seed)
        self.lock = threading.Lock()

    def call(self, model, system, task_text, answer_text, schema) -> CallResult:
        aid = re.search(r"\[answer:(\S+)\]", answer_text).group(1)
        answer = self.answers[aid]
        task = self.tasks["by_id"][answer["task"]]
        resp = response_text(answer)
        bias = 3 if "sonnet" in model else 1
        with self.lock:
            crit = []
            for c in task["criteria"]:
                if c["type"] != "AI":
                    continue
                g = answer["golden"]["points"][c["code"]]
                p = max(0, min(c["max_points"], round(g + self.rng.gauss(bias, 4))))
                words = resp.split()
                quote = " ".join(words[1:3]) if len(words) > 3 else resp
                if self.rng.random() < 0.05:
                    quote = quote + " (виправлено)"  # simulate a hallucinated quote
                crit.append({"code": c["code"], "points": p, "justification": "fake", "evidence_quotes": [quote]})
            conf = round(min(1.0, max(0.0, self.rng.gauss(0.8, 0.1))), 2)
        out = {
            "criteria": crit, "errors": [], "demonstrates_understanding": True, "confidence": conf,
            "recommended_next_action": "PRACTICE_MORE", "feedback_uk": "Фейкова відповідь.",
        }
        return CallResult(json.dumps(out, ensure_ascii=False), "end_turn", 0.01,
                          {"input": 1500, "output": 600, "cache_read": 1200, "cache_write": 0})


# ----------------------------------------------------------------------------- validation (ARCH-01 §6.2 step 3)

def validate(task: dict, answer: dict, text: str | None, schema: dict) -> tuple[dict | None, list[str], dict]:
    problems: list[str] = []
    quote_stats = {"quotes": 0, "strict_ok": 0, "lenient_ok": 0}
    if text is None:
        return None, ["no text block"], quote_stats
    try:
        data = json.loads(text)
    except json.JSONDecodeError as e:
        return None, [f"invalid JSON: {e}"], quote_stats
    try:
        jsonschema.validate(data, schema)
    except jsonschema.ValidationError as e:
        return None, [f"schema: {e.message}"], quote_stats

    ai = {c["code"]: c for c in task["criteria"] if c["type"] == "AI"}
    codes = [c["code"] for c in data["criteria"]]
    if sorted(codes) != sorted(ai):
        problems.append(f"criteria codes {sorted(codes)} != {sorted(ai)}")
    for c in data["criteria"]:
        mx = ai.get(c["code"], {}).get("max_points")
        if mx is not None and not (0 <= c["points"] <= mx):
            problems.append(f"{c['code']} points {c['points']} outside 0..{mx}")
    if not (0.0 <= data["confidence"] <= 1.0):
        problems.append(f"confidence {data['confidence']} outside 0..1")

    raw = response_text(answer)
    raw_norm = norm_text(raw)
    quotes = [q for c in data["criteria"] for q in c["evidence_quotes"]] + [e["quote"] for e in data["errors"]]
    bad_strict = 0
    for q in quotes:
        if not q.strip():
            continue
        quote_stats["quotes"] += 1
        s_ok = q in raw
        l_ok = norm_text(q) in raw_norm
        quote_stats["strict_ok"] += s_ok
        quote_stats["lenient_ok"] += l_ok
        bad_strict += not s_ok
    if bad_strict:
        problems.append(f"{bad_strict} quote(s) not verbatim")
    return data, problems, quote_stats


# ----------------------------------------------------------------------------- run

def cost_of(model: str, usage: dict) -> float:
    pi, po, pr, pw = PRICES[model]
    return (usage.get("input", 0) * pi + usage.get("output", 0) * po
            + usage.get("cache_read", 0) * pr + usage.get("cache_write", 0) * pw) / 1_000_000


def grade_once(client, model, system, tasks, answer, schemas, task_texts) -> dict:
    task = tasks["by_id"][answer["task"]]
    det = deterministic_scores(task, answer)
    a_text = answer_block(task, answer, det)
    if isinstance(client, FakeClient):
        a_text = f"[answer:{answer['id']}]\n" + a_text
    attempts = []
    data = None
    problems: list[str] = []
    quote_stats: dict = {}
    for attempt in (1, 2):  # production: retry once, then FAILED_TECHNICAL
        r = client.call(model, system, task_texts[task["id"]], a_text, schemas[task["id"]])
        attempts.append(r)
        if r.error or r.stop_reason == "refusal":
            break
        data, problems, quote_stats = validate(task, answer, r.text, schemas[task["id"]])
        # Quote problems alone don't trigger a retry in the spike: we want to measure them.
        structural = [p for p in problems if "quote" not in p]
        if data is not None and not structural:
            break
    last = attempts[-1]
    rec = {
        "answer_id": answer["id"], "task": task["id"], "source": answer["source"], "model": model,
        "attempts": len(attempts), "latency_s": round(sum(a.latency_s for a in attempts), 3),
        "usage": {k: sum(a.usage.get(k, 0) for a in attempts) for k in ("input", "output", "cache_read", "cache_write")},
        "stop_reason": last.stop_reason, "error": last.error, "fallback_ran": any(a.fallback_ran for a in attempts),
        "request_ids": [a.request_id for a in attempts], "problems": problems, "quote_stats": quote_stats,
        "deterministic": {k: v["points"] for k, v in det.items()}, "raw_text": last.text,
    }
    rec["cost_usd"] = round(cost_of(model, rec["usage"]), 6)
    structural = [p for p in problems if "quote" not in p]
    rec["valid"] = data is not None and not structural and not last.error and last.stop_reason != "refusal"
    if rec["valid"]:
        ai_points = {c["code"]: c["points"] for c in data["criteria"]}
        total = sum(ai_points.values()) + sum(v["points"] for v in det.values())
        rec.update({
            "ai_points": ai_points, "total": round(total, 2), "grade12": grade12(total),
            "passed": total >= tasks["pass_threshold"], "confidence": data["confidence"],
            "demonstrates_understanding": data["demonstrates_understanding"],
            "next_action": data["recommended_next_action"], "n_errors": len(data["errors"]),
        })
    return rec


def cmd_run(args) -> None:
    tasks = load_tasks()
    answers = load_answers(tasks)
    if args.limit:
        answers = answers[: args.limit]
    models = args.models.split(",")
    for m in models:
        if m not in PRICES:
            raise SystemExit(f"No price for {m}; add it to PRICES.")
    system = PROMPT_FILE.read_text(encoding="utf-8")
    schemas = {t["id"]: task_schema(t, tasks) for t in tasks["tasks"]}
    task_texts = {t["id"]: task_block(t, tasks) for t in tasks["tasks"]}
    client = FakeClient({a["id"]: a for a in answers}, tasks) if args.fake else ClaudeClient(not args.no_fallback, args.effort)

    stamp = datetime.now(timezone.utc).strftime("%Y%m%dT%H%M%SZ") + ("-fake" if args.fake else "")
    run_dir = private_dir() / "runs" / stamp
    run_dir.mkdir(parents=True, exist_ok=True)
    meta = {
        "started": stamp, "models": models, "samples": args.samples, "effort": args.effort,
        "fallback": not args.no_fallback, "prompt_version": PROMPT_VERSION, "rubric_version": tasks["rubric_version"],
        "answers": len(answers), "fake": args.fake, "max_cost": args.max_cost,
    }
    (run_dir / "meta.json").write_text(json.dumps(meta, indent=2), encoding="utf-8")
    out = (run_dir / "results.jsonl").open("w", encoding="utf-8")

    jobs = [(m, a, s) for s in range(args.samples) for m in models for a in answers]
    print(f"Run {stamp}: {len(jobs)} evaluations ({len(answers)} answers × {len(models)} models × {args.samples} samples)")
    spent, done, stop = 0.0, 0, threading.Event()
    lock = threading.Lock()

    def work(m, a, s):
        if stop.is_set():
            return None
        rec = grade_once(client, m, system, tasks, a, schemas, task_texts)
        rec["sample"] = s
        return rec

    with ThreadPoolExecutor(max_workers=args.concurrency) as pool:
        futures = [pool.submit(work, *j) for j in jobs]
        for f in as_completed(futures):
            rec = f.result()
            if rec is None:
                continue
            with lock:
                out.write(json.dumps(rec, ensure_ascii=False) + "\n")
                out.flush()
                spent += rec["cost_usd"]
                done += 1
                flag = "ok" if rec["valid"] else f"INVALID {rec['error'] or rec['problems'] or rec['stop_reason']}"
                print(f"  [{done}/{len(jobs)}] {rec['model']} {rec['answer_id']} s{rec['sample']} "
                      f"total={rec.get('total', '-')} {flag} ${spent:.2f}")
                if rec["error"] and rec["error"].startswith("BadRequest") and done == 1:
                    print("  First call failed with BadRequest. If it mentions fallbacks, retry with --no-fallback.")
                if spent >= args.max_cost and not stop.is_set():
                    print(f"  Cost cap ${args.max_cost} reached — stopping new evaluations.")
                    stop.set()
    out.close()
    print(f"\nDone. {'Simulated cost' if args.fake else 'Spent'} ≈ ${spent:.2f}. Raw results (private): {run_dir}")
    print(f"Next: python {Path(__file__).name} report {run_dir}")


# ----------------------------------------------------------------------------- report

@dataclass
class ModelStats:
    recs: list = field(default_factory=list)


def cmd_report(args) -> None:
    tasks = load_tasks()
    answers = {a["id"]: a for a in load_answers(tasks)}
    run_dir = Path(args.run_dir).expanduser()
    meta = json.loads((run_dir / "meta.json").read_text(encoding="utf-8"))
    recs = [json.loads(line) for line in (run_dir / "results.jsonl").read_text(encoding="utf-8").splitlines() if line.strip()]
    thr = tasks["pass_threshold"]

    def golden_total(aid):
        a = answers[aid]
        task = tasks["by_id"][a["task"]]
        det = deterministic_scores(task, a)
        return sum(a["golden"]["points"].values()) + sum(v["points"] for v in det.values())

    L = [f"# SP-GRADE report — run {meta['started']}", ""]
    L += [f"- Models: {', '.join(meta['models'])}; samples per answer: {meta['samples']}; effort: {meta['effort']}; "
          f"fallback: {meta['fallback']}; fake: {meta['fake']}",
          f"- Prompt: {meta['prompt_version']}; rubric: {meta['rubric_version']}; answers: {meta['answers']} "
          f"(REAL {sum(1 for a in answers.values() if a['source'] == 'REAL')}, "
          f"SYNTHETIC {sum(1 for a in answers.values() if a['source'] == 'SYNTHETIC')})",
          "- This report contains metrics and answer IDs only (no answer text), so it may be committed.", ""]

    summary = {}
    for model in meta["models"]:
        mr = [r for r in recs if r["model"] == model]
        valid = [r for r in mr if r["valid"] and not r["fallback_ran"]]
        by_answer: dict[str, list] = {}
        for r in valid:
            by_answer.setdefault(r["answer_id"], []).append(r)

        errs = [r["total"] - golden_total(r["answer_id"]) for r in valid]
        abs_errs = [abs(e) for e in errs]
        g_exact = [r["grade12"] == grade12(golden_total(r["answer_id"])) for r in valid]
        g_pm1 = [abs(r["grade12"] - grade12(golden_total(r["answer_id"]))) <= 1 for r in valid]
        pass_agree = [r["passed"] == (golden_total(r["answer_id"]) >= thr) for r in valid]
        false_pass = sum(1 for r in valid if r["passed"] and golden_total(r["answer_id"]) < thr)
        false_fail = sum(1 for r in valid if not r["passed"] and golden_total(r["answer_id"]) >= thr)
        spreads = [max(x["total"] for x in v) - min(x["total"] for x in v) for v in by_answer.values() if len(v) > 1]
        med_errs = [abs(statistics.median(x["total"] for x in v) - golden_total(aid)) for aid, v in by_answer.items()]

        # Recheck simulation: first 3 samples, median per criterion (ARCH-01 §6.2 step 5).
        recheck_err, recheck_agree = [], []
        for aid, v in by_answer.items():
            v3 = sorted(v, key=lambda x: x["sample"])[:3]
            if len(v3) < 3:
                continue
            crit = v3[0]["ai_points"].keys()
            tot = sum(statistics.median(x["ai_points"][c] for x in v3) for c in crit) + sum(v3[0]["deterministic"].values())
            recheck_err.append(abs(tot - golden_total(aid)))
            recheck_agree.append(max(x["total"] for x in v3) - min(x["total"] for x in v3) <= 10)

        q = {"quotes": 0, "strict_ok": 0, "lenient_ok": 0}
        for r in valid:
            for k in q:
                q[k] += r["quote_stats"].get(k, 0)
        all_quotes_ok = [r["quote_stats"].get("strict_ok", 0) == r["quote_stats"].get("quotes", 0) for r in valid]

        conf = [r["confidence"] for r in valid]
        lat = [r["latency_s"] for r in mr if not r["error"]]
        cost = [r["cost_usd"] for r in mr]

        def pct(xs):
            return f"{100 * sum(xs) / len(xs):.0f}%" if xs else "n/a"

        def f1(x):
            return f"{x:.1f}" if x == x else "n/a"

        L += [f"## {model}", "",
              "| Metric | Value |", "|---|---|",
              f"| Evaluations (valid / total) | {len(valid)} / {len(mr)} |",
              f"| Refusals · fallback ran · API errors | {sum(r['stop_reason'] == 'refusal' for r in mr)} · "
              f"{sum(r['fallback_ran'] for r in mr)} · {sum(bool(r['error']) for r in mr)} |",
              f"| Needed retry (structural problem on 1st try) | {sum(r['attempts'] > 1 for r in mr)} |",
              f"| MAE total, per sample (points) | {f1(statistics.mean(abs_errs)) if abs_errs else 'n/a'} |",
              f"| MAE total, median of samples per answer | {f1(statistics.mean(med_errs)) if med_errs else 'n/a'} |",
              f"| Bias (model − parent; + = lenient) | {f1(statistics.mean(errs)) if errs else 'n/a'} |",
              f"| grade12 exact · within ±1 | {pct(g_exact)} · {pct(g_pm1)} |",
              f"| PASS/FAIL agreement | {pct(pass_agree)} |",
              f"| False PASS (model passes, parent fails) · false FAIL | {false_pass} · {false_fail} |",
              f"| Spread between samples: mean · p90 · max | {f1(statistics.mean(spreads)) if spreads else 'n/a'} · "
              f"{f1(percentile(spreads, 0.9))} · {f1(max(spreads)) if spreads else 'n/a'} |",
              f"| Answers with spread ≤ 10 | {pct([s <= 10 for s in spreads])} |",
              f"| Recheck sim (n=3 median): MAE · samples agree (≤10) | {f1(statistics.mean(recheck_err)) if recheck_err else 'n/a'} · {pct(recheck_agree)} |",
              f"| Quotes verbatim: strict · lenient · evals with all quotes strict-OK | "
              f"{q['strict_ok']}/{q['quotes']} · {q['lenient_ok']}/{q['quotes']} · {pct(all_quotes_ok)} |",
              f"| Confidence: mean · Spearman(conf, abs error) | {f1(statistics.mean(conf)) if conf else 'n/a'} · "
              f"{spearman(conf, abs_errs):.2f} (negative = well calibrated) |",
              f"| Latency median · p95 (s) | {f1(statistics.median(lat)) if lat else 'n/a'} · {f1(percentile(lat, 0.95))} |",
              f"| Cost per evaluation (mean) · total | ${statistics.mean(cost):.4f} · ${sum(cost):.2f} |" if cost else "| Cost | n/a |",
              ""]

        L += ["Confidence gate simulation (θ → share sent to recheck · MAE of accepted · false PASS among accepted):", "",
              "| θ | Recheck rate | MAE accepted | False PASS accepted |", "|---|---|---|---|"]
        for th in THETAS:
            acc = [r for r in valid if r["confidence"] >= th]
            mae = statistics.mean(abs(r["total"] - golden_total(r["answer_id"])) for r in acc) if acc else float("nan")
            fp = sum(1 for r in acc if r["passed"] and golden_total(r["answer_id"]) < thr)
            L.append(f"| {th} | {pct([r['confidence'] < th for r in valid])} | {f1(mae)} | {fp} |")
        L.append("")

        L += ["Per task:", "", "| Task | n | MAE | Bias | Spread mean |", "|---|---|---|---|---|"]
        for t in tasks["tasks"]:
            tv = [r for r in valid if r["task"] == t["id"]]
            if not tv:
                continue
            te = [r["total"] - golden_total(r["answer_id"]) for r in tv]
            ts = [max(x["total"] for x in v) - min(x["total"] for x in v)
                  for aid, v in by_answer.items() if answers[aid]["task"] == t["id"] and len(v) > 1]
            L.append(f"| {t['id']} | {len(tv)} | {f1(statistics.mean(abs(e) for e in te))} | {f1(statistics.mean(te))} | "
                     f"{f1(statistics.mean(ts)) if ts else 'n/a'} |")
        L.append("")

        L += ["Per criterion (MAE in points vs parent):", "", "| Task.Criterion | Max | MAE | Bias |", "|---|---|---|---|"]
        for t in tasks["tasks"]:
            for c in t["criteria"]:
                if c["type"] != "AI":
                    continue
                d = [r["ai_points"][c["code"]] - answers[r["answer_id"]]["golden"]["points"][c["code"]]
                     for r in valid if r["task"] == t["id"]]
                if d:
                    L.append(f"| {t['id']}.{c['code']} | {c['max_points']} | {f1(statistics.mean(abs(x) for x in d))} | {f1(statistics.mean(d))} |")
        L.append("")

        L += ["Largest disagreements (answer · parent total · model median · spread):", ""]
        worst = sorted(by_answer.items(), key=lambda kv: -abs(statistics.median(x["total"] for x in kv[1]) - golden_total(kv[0])))[:5]
        for aid, v in worst:
            tots = [x["total"] for x in v]
            L.append(f"- {aid} ({answers[aid]['task']}, {answers[aid]['source']}): parent {golden_total(aid):.0f} · "
                     f"model {statistics.median(tots):.0f} · spread {max(tots) - min(tots):.0f}")
        L.append("")
        summary[model] = {"valid": len(valid), "mae": statistics.mean(abs_errs) if abs_errs else None}

    L += ["## How to read", "",
          "- **Bias > 0** means the model is more lenient than the parent; strictness (D9) needs bias ≈ 0 and few false PASSes.",
          "- **Spread** shows consistency: the same answer graded several times should land within ~10 points.",
          "- **Confidence gate**: pick θ where the recheck rate is acceptable and accepted evaluations have no false PASSes.",
          "- Strict quote failures that pass the lenient check are usually apostrophe/whitespace differences — decide whether "
          "production normalizes before the verbatim check.", ""]
    report = run_dir / "report.md"
    report.write_text("\n".join(L), encoding="utf-8")
    print(f"Report written: {report}")
    for m, s in summary.items():
        print(f"  {m}: valid={s['valid']} MAE={s['mae']:.1f}" if s["mae"] is not None else f"  {m}: no valid results")


# ----------------------------------------------------------------------------- check

def cmd_check(args) -> None:
    tasks = load_tasks()
    print(f"tasks.yaml OK: {len(tasks['tasks'])} tasks, rubric {tasks['rubric_version']}")
    for t in tasks["tasks"]:
        jsonschema.Draft202012Validator.check_schema(task_schema(t, tasks))
    print("Per-task output schemas OK")
    answers = load_answers(tasks)
    print(f"answers.yaml OK: {len(answers)} answers ({private_dir() / 'answers.yaml'})")
    counts: dict[str, int] = {}
    for a in answers:
        counts[a["task"]] = counts.get(a["task"], 0) + 1
    print("Per task: " + ", ".join(f"{t}={counts.get(t, 0)}" for t in tasks["by_id"]))
    print("\nDeterministic scores (confirm the key is right):")
    for a in answers:
        task = tasks["by_id"][a["task"]]
        det = deterministic_scores(task, a)
        if det:
            print(f"  {a['id']} {a['task']}: " + "; ".join(f"{k}={v['points']} [{v['detail']}]" for k, v in det.items()))
    print("\nParent totals:")
    for a in answers:
        task = tasks["by_id"][a["task"]]
        tot = sum(a["golden"]["points"].values()) + sum(v["points"] for v in deterministic_scores(task, a).values())
        print(f"  {a['id']} {a['task']} {a['source']}: total={tot:.0f} grade12={grade12(tot)} "
              f"{'PASS' if tot >= tasks['pass_threshold'] else 'FAIL'}")
    if args.show_prompt:
        a = answers[0]
        t = tasks["by_id"][a["task"]]
        print("\n--- task block ---\n" + task_block(t, tasks) + "\n--- answer block ---\n" + answer_block(t, a, deterministic_scores(t, a)))


def main() -> None:
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    sub = p.add_subparsers(dest="cmd", required=True)
    c = sub.add_parser("check")
    c.add_argument("--show-prompt", action="store_true", help="print the prompt for the first answer")
    r = sub.add_parser("run")
    r.add_argument("--models", default=",".join(DEFAULT_MODELS))
    r.add_argument("--samples", type=int, default=5)
    r.add_argument("--effort", default="high", choices=["low", "medium", "high", "xhigh", "max"])
    r.add_argument("--concurrency", type=int, default=4)
    r.add_argument("--max-cost", type=float, default=15.0, help="stop starting new evaluations after this many USD")
    r.add_argument("--limit", type=int, default=0, help="only the first N answers (smoke test)")
    r.add_argument("--no-fallback", action="store_true", help="don't send the server-side refusal fallback")
    r.add_argument("--fake", action="store_true", help="no API calls: synthetic model outputs to test the pipeline")
    rp = sub.add_parser("report")
    rp.add_argument("run_dir")
    args = p.parse_args()
    {"check": cmd_check, "run": cmd_run, "report": cmd_report}[args.cmd](args)


if __name__ == "__main__":
    main()

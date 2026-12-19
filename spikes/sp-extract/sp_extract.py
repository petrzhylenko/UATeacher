#!/usr/bin/env python3
"""SP-EXTRACT — Ukrainian program and textbook PDF extraction spike (ARCH-03 SP-EXTRACT, R1, R10).

Spike code (D-20): never imported by production modules.

Commands
  pages             Render configured pages to PNG; save the PDF text layer and (if installed) Tesseract `ukr` text.
  transcribe        Claude vision transcription of the comparison pages (or --all configured pages).
  compare           Character error rate per method against hand-corrected pages (pNNN.gt.txt).
  extract-program   LLM extraction of program outcomes -> proposals JSON.
  extract-textbook  LLM extraction of textbook lessons -> materials + competency links.
  score             Precision/recall/link accuracy of an extraction run against labels.yaml; writes report.md.

All inputs and outputs are private (textbooks are copyrighted, R15; D-58):
  $UAT_EXTRACT_DIR or ~/.local/share/uateacher-private/sp-extract/
"""
from __future__ import annotations

import argparse
import base64
import io
import json
import os
import random
import re
import shutil
import statistics
import subprocess
import sys
import time
from dataclasses import dataclass
from datetime import datetime, timezone
from difflib import SequenceMatcher
from pathlib import Path

import jsonschema
import yaml

HERE = Path(__file__).resolve().parent
REPO = HERE.parent.parent
DEFAULT_PRIVATE = Path.home() / ".local" / "share" / "uateacher-private" / "sp-extract"

PRICES = {  # USD per 1M tokens: input, output, cache read, cache write (5 min)
    "claude-opus-5-5": (4.00, 20.00, 0.20, 5.00),
    "claude-sonnet-5-5": (2.00, 10.00, 0.10, 2.50),
    "claude-haiku-5-5": (0.10, 0.50, 0.01, 0.125),
}
DEFAULT_MODEL = "claude-opus-5-5"
FALLBACK_BETA = "server-side-fallback-2026-07-01"
RENDER_DPI = 200          # stored images, Tesseract
VISION_LONG_EDGE = 1568   # images sent to Claude are downscaled to this long edge
MIN_TEXT_LETTERS = 200    # a text layer with fewer letters counts as "no usable text"
MATCH_RATIO = 0.85        # outcome text similarity for a match
APOSTROPHES = "'ʼ’`´‘"


# ----------------------------------------------------------------------------- paths & config

def private_dir() -> Path:
    p = Path(os.environ.get("UAT_EXTRACT_DIR", DEFAULT_PRIVATE)).expanduser().resolve()
    if p.is_relative_to(REPO):
        raise SystemExit(f"Refusing: private folder {p} is inside the repository (D-58, R15).")
    return p


def load_config() -> dict:
    path = private_dir() / "config.yaml"
    if not path.exists():
        raise SystemExit(f"No config at {path}. Copy templates/config.template.yaml there and fill it in.")
    cfg = yaml.safe_load(path.read_text(encoding="utf-8"))
    for key, doc in cfg["documents"].items():
        f = Path(doc["file"]).expanduser()
        doc["path"] = f if f.is_absolute() else private_dir() / f
        if not doc["path"].exists():
            raise SystemExit(f"{key}: PDF not found at {doc['path']}")
        doc["page_list"] = parse_pages(str(doc["pages"]))
    return cfg


def load_labels() -> dict:
    path = private_dir() / "labels.yaml"
    if not path.exists():
        raise SystemExit(f"No labels at {path}. Copy templates/labels.template.yaml there and fill it in.")
    return yaml.safe_load(path.read_text(encoding="utf-8"))


def parse_pages(spec: str) -> list[int]:
    out: list[int] = []
    for part in spec.replace(" ", "").split(","):
        if "-" in part:
            a, b = part.split("-")
            out.extend(range(int(a), int(b) + 1))
        elif part:
            out.append(int(part))
    return out


def page_dir(doc: str) -> Path:
    d = private_dir() / "pages" / doc
    d.mkdir(parents=True, exist_ok=True)
    return d


def page_file(doc: str, page: int, kind: str) -> Path:
    ext = "png" if kind == "png" else "txt"
    name = f"p{page:03d}.{ext}" if kind == "png" else f"p{page:03d}.{kind}.txt"
    return page_dir(doc) / name


def all_configured_pages(cfg: dict) -> list[tuple[str, int]]:
    pages = {(k, p) for k, d in cfg["documents"].items() for p in d["page_list"]}
    pages |= {(c["doc"], int(c["page"])) for c in cfg.get("compare_pages", [])}
    return sorted(pages)


# ----------------------------------------------------------------------------- text helpers

def norm_ws(s: str) -> str:
    s = s.replace("\u00a0", " ").replace("\u00ad", "")
    for a in APOSTROPHES:
        s = s.replace(a, "'")
    s = re.sub(r"[‐-―−]", "-", s)
    return re.sub(r"\s+", " ", s).strip()


def norm_match(s: str) -> str:
    s = norm_ws(s).lower()
    s = re.sub(r"-\s+", "", s)  # hyphenation across lines
    return re.sub(r"[^\w' ]+", " ", s).strip()


def letters(s: str) -> str:
    return re.sub(r"[^\w]", "", s.lower())


def levenshtein(a: str, b: str) -> int:
    try:
        from rapidfuzz.distance import Levenshtein  # optional, much faster
        return Levenshtein.distance(a, b)
    except ImportError:
        pass
    if len(a) < len(b):
        a, b = b, a
    prev = list(range(len(b) + 1))
    for i, ca in enumerate(a, 1):
        cur = [i]
        for j, cb in enumerate(b, 1):
            cur.append(min(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + (ca != cb)))
        prev = cur
    return prev[-1]


def cer(hyp: str, ref: str) -> float:
    return levenshtein(hyp, ref) / max(1, len(ref))


def quote_ok(quote: str, text: str) -> tuple[bool, bool]:
    """(strict, lenient): verbatim substring, and substring after whitespace/apostrophe/dash normalization."""
    if not quote.strip():
        return False, False
    return quote in text, norm_ws(quote) in norm_ws(text)


# ----------------------------------------------------------------------------- PDF pages

def cmd_pages(args) -> None:
    import pypdfium2 as pdfium

    cfg = load_config()
    has_tess = shutil.which("tesseract") is not None
    if not has_tess:
        print("Tesseract not found — skipping it (install: sudo dnf install tesseract tesseract-langpack-ukr).")
    pdfs = {k: pdfium.PdfDocument(str(d["path"])) for k, d in cfg["documents"].items()}
    for doc, page in all_configured_pages(cfg):
        pdf = pdfs[doc]
        if page > len(pdf):
            print(f"  {doc} p{page}: beyond the last page ({len(pdf)}) — skipped")
            continue
        pg = pdf[page - 1]
        png = page_file(doc, page, "png")
        if not png.exists() or args.force:
            pg.render(scale=RENDER_DPI / 72).to_pil().save(png)
        tl = page_file(doc, page, "textlayer")
        text = pg.get_textpage().get_text_range()
        tl.write_text(text, encoding="utf-8")
        n_letters = len(letters(text))
        tess = ""
        if has_tess:
            out = page_file(doc, page, "tesseract")
            if not out.exists() or args.force:
                r = subprocess.run(["tesseract", str(png), "stdout", "-l", "ukr", "--psm", "3"],
                                   capture_output=True, text=True)
                if r.returncode != 0:
                    print(f"  {doc} p{page}: tesseract failed: {r.stderr.strip()[:200]}")
                else:
                    out.write_text(r.stdout, encoding="utf-8")
            tess = " tesseract✓"
        flag = "" if n_letters >= MIN_TEXT_LETTERS else "  ⚠ no usable text layer"
        print(f"  {doc} p{page}: png✓ textlayer {n_letters} letters{tess}{flag}")
    print(f"\nPages in {private_dir() / 'pages'}")
    print("Next: python sp_extract.py transcribe   (Claude vision on the comparison pages)")


# ----------------------------------------------------------------------------- Claude client

@dataclass
class CallResult:
    text: str | None
    stop_reason: str
    latency_s: float
    usage: dict
    fallback_ran: bool = False
    error: str | None = None


def cost_of(model: str, usage: dict) -> float:
    pi, po, pr, pw = PRICES[model]
    return (usage.get("input", 0) * pi + usage.get("output", 0) * po
            + usage.get("cache_read", 0) * pr + usage.get("cache_write", 0) * pw) / 1_000_000


class ClaudeClient:
    def __init__(self, use_fallback: bool, effort: str):
        import anthropic

        self.anthropic = anthropic
        self.client = anthropic.Anthropic()
        self.use_fallback = use_fallback
        self.effort = effort

    def call(self, model: str, system: str, content: list[dict], schema: dict | None) -> CallResult:
        output_config: dict = {"effort": self.effort}
        if schema is not None:
            output_config["format"] = {"type": "json_schema", "schema": schema}
        params = dict(
            model=model, max_tokens=16000,
            system=[{"type": "text", "text": system, "cache_control": {"type": "ephemeral"}}],
            messages=[{"role": "user", "content": content}],
            output_config=output_config,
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
        u = resp.usage
        usage = {"input": u.input_tokens or 0, "output": u.output_tokens or 0,
                 "cache_read": getattr(u, "cache_read_input_tokens", 0) or 0,
                 "cache_write": getattr(u, "cache_creation_input_tokens", 0) or 0}
        fb = any(getattr(it, "type", None) == "fallback_message" for it in (getattr(u, "iterations", None) or []))
        text = next((b.text for b in resp.content if b.type == "text"), None)
        return CallResult(text, resp.stop_reason, time.monotonic() - t0, usage, fb)


def make_client(args):
    if args.fake:
        return None
    if args.model not in PRICES:
        raise SystemExit(f"No price for {args.model}; add it to PRICES.")
    return ClaudeClient(not args.no_fallback, args.effort)


def image_block(png: Path) -> dict:
    from PIL import Image

    img = Image.open(png)
    scale = VISION_LONG_EDGE / max(img.size)
    if scale < 1:
        img = img.resize((round(img.width * scale), round(img.height * scale)), Image.LANCZOS)
    buf = io.BytesIO()
    img.convert("RGB").save(buf, format="PNG", optimize=True)
    return {"type": "image", "source": {"type": "base64", "media_type": "image/png",
                                         "data": base64.standard_b64encode(buf.getvalue()).decode()}}


def log_usage(kind: str, model: str, r: CallResult, extra: dict) -> float:
    c = cost_of(model, r.usage) if r.usage else 0.0
    rec = {"at": datetime.now(timezone.utc).isoformat(), "kind": kind, "model": model, "usage": r.usage,
           "cost_usd": round(c, 6), "latency_s": round(r.latency_s, 2), "stop_reason": r.stop_reason,
           "fallback_ran": r.fallback_ran, "error": r.error, **extra}
    with (private_dir() / "usage.jsonl").open("a", encoding="utf-8") as f:
        f.write(json.dumps(rec, ensure_ascii=False) + "\n")
    return c


# ----------------------------------------------------------------------------- transcribe & compare

def cmd_transcribe(args) -> None:
    cfg = load_config()
    client = make_client(args)
    system = (HERE / "prompts" / "transcribe_page.v0.md").read_text(encoding="utf-8")
    targets = all_configured_pages(cfg) if args.all else [(c["doc"], int(c["page"])) for c in cfg.get("compare_pages", [])]
    spent = 0.0
    rng = random.Random(3)
    for doc, page in targets:
        png = page_file(doc, page, "png")
        out = page_file(doc, page, "vision")
        if not png.exists():
            print(f"  {doc} p{page}: no image — run `pages` first")
            continue
        if out.exists() and not args.force:
            print(f"  {doc} p{page}: already transcribed (use --force to redo)")
            continue
        if args.fake:
            src = page_file(doc, page, "textlayer").read_text(encoding="utf-8")
            text = "".join(ch if rng.random() > 0.01 else "?" for ch in src)
            out.write_text(text, encoding="utf-8")
            print(f"  {doc} p{page}: fake transcription")
            continue
        r = client.call(args.model, system, [image_block(png), {"type": "text", "text": "Transcribe this page."}], None)
        spent += log_usage("transcribe", args.model, r, {"doc": doc, "page": page})
        if r.error or r.stop_reason in ("refusal", "max_tokens") or r.text is None:
            print(f"  {doc} p{page}: FAILED {r.error or r.stop_reason}")
            continue
        out.write_text(r.text, encoding="utf-8")
        fb = " (fallback model)" if r.fallback_ran else ""
        print(f"  {doc} p{page}: {len(r.text)} chars, {r.latency_s:.1f}s{fb}  ${spent:.2f}")
        if spent >= args.max_cost:
            print(f"Cost cap ${args.max_cost} reached — stopping.")
            break
    print("\nNext: hand-correct one method's output per comparison page and save it as pNNN.gt.txt, then `compare`.")


def cmd_compare(args) -> None:
    cfg = load_config()
    methods = ["textlayer", "tesseract", "vision"]
    rows, per_method = [], {m: [] for m in methods}
    for c in cfg.get("compare_pages", []):
        doc, page = c["doc"], int(c["page"])
        gt_path = page_file(doc, page, "gt")
        if not gt_path.exists():
            rows.append(f"| {doc} p{page} | — | — | — | no gt |")
            continue
        gt = norm_ws(gt_path.read_text(encoding="utf-8"))
        cells = []
        for m in methods:
            p = page_file(doc, page, m)
            if not p.exists():
                cells.append("—")
                continue
            hyp = norm_ws(p.read_text(encoding="utf-8"))
            v = cer(hyp, gt)
            per_method[m].append(v)
            cells.append(f"{100 * v:.1f}%")
        note = c.get("note", "")
        rows.append(f"| {doc} p{page} | " + " | ".join(cells) + f" | {note} |")

    def summary(vals):
        if not vals:
            return "—"
        return f"{100 * statistics.mean(vals):.1f}% (median {100 * statistics.median(vals):.1f}%, worst {100 * max(vals):.1f}%)"

    lines = ["# SP-EXTRACT — transcription comparison (T-00.1.3)", "",
             "Character error rate against the hand-corrected page (whitespace collapsed; lower is better).", "",
             "| Page | Text layer | Tesseract ukr | Claude vision | Note |", "|---|---|---|---|---|", *rows, "",
             "| Method | Pages | Mean CER |", "|---|---|---|"]
    for m in methods:
        lines.append(f"| {m} | {len(per_method[m])} | {summary(per_method[m])} |")
    lines += ["", "Add a `note` to compare_pages entries in config.yaml (e.g. 'table', 'two columns') to label rows.", ""]
    out = private_dir() / "compare.md"
    out.write_text("\n".join(lines), encoding="utf-8")
    print("\n".join(lines))
    print(f"Written: {out}  (page IDs and numbers only — may be copied into the spike doc)")


# ----------------------------------------------------------------------------- page text source

def page_text(doc: str, page: int, source: str) -> tuple[str, str]:
    """Return (text, method used). 'best' = text layer if usable, else vision, else tesseract."""
    def read(kind):
        p = page_file(doc, page, kind)
        return p.read_text(encoding="utf-8") if p.exists() else None

    if source != "best":
        t = read(source)
        if t is None:
            raise SystemExit(f"{doc} p{page}: no {source} text — run `pages` / `transcribe --all` first")
        return t, source
    tl = read("textlayer") or ""
    if len(letters(tl)) >= MIN_TEXT_LETTERS:
        return tl, "textlayer"
    for kind in ("gt", "vision", "tesseract"):
        t = read(kind)
        if t:
            return t, kind
    raise SystemExit(f"{doc} p{page}: no usable text — run `transcribe --all` (or install Tesseract and rerun `pages`)")


def chunks(seq: list, n: int) -> list[list]:
    return [seq[i:i + n] for i in range(0, len(seq), n)]


def new_run(kind: str, args, extra: dict) -> Path:
    stamp = datetime.now(timezone.utc).strftime("%Y%m%dT%H%M%SZ") + ("-fake" if args.fake else "")
    run = private_dir() / "runs" / f"{stamp}-{kind}"
    run.mkdir(parents=True, exist_ok=True)
    meta = {"kind": kind, "started": stamp, "model": args.model, "effort": args.effort, "source": args.source,
            "chunk": args.chunk, "fallback": not args.no_fallback, "fake": args.fake,
            "outcomes": getattr(args, "outcomes", None), **extra}
    (run / "meta.json").write_text(json.dumps(meta, indent=2, ensure_ascii=False), encoding="utf-8")
    return run


def strip_schema(path: Path) -> dict:
    s = json.loads(path.read_text(encoding="utf-8"))
    for k in ("$schema", "$id", "title", "description"):
        s.pop(k, None)
    return s


# ----------------------------------------------------------------------------- extraction

def run_extraction(kind: str, args, doc_key: str, system: str, schema: dict, request: str,
                   list_key: str, fake_fn) -> None:
    cfg = load_config()
    doc = cfg["documents"][doc_key]
    client = make_client(args)
    pages = doc["page_list"]
    run = new_run(kind, args, {"edition": doc.get("edition", ""), "pages": doc["pages"], "prompt": f"{kind}.v0"})
    items, calls, spent, methods = [], [], 0.0, {}
    for group in chunks(pages, args.chunk):
        texts = []
        for p in group:
            t, m = page_text(doc_key, p, args.source)
            methods[p] = m
            texts.append(f"=== page {p} ===\n{t}")
        user = f"{request}\n\n<pages>\n" + "\n\n".join(texts) + "\n</pages>"
        if args.fake:
            data = fake_fn(group)
            r = CallResult(json.dumps(data, ensure_ascii=False), "end_turn", 0.0, {})
        else:
            r = client.call(args.model, system, [{"type": "text", "text": user}], schema)
            spent += log_usage(kind, args.model, r, {"pages": group})
        rec = {"pages": group, "stop_reason": r.stop_reason, "error": r.error, "fallback_ran": r.fallback_ran,
               "latency_s": round(r.latency_s, 2), "usage": r.usage,
               "cost_usd": round(cost_of(args.model, r.usage), 6) if r.usage else 0}
        if r.error or r.stop_reason in ("refusal", "max_tokens") or r.text is None:
            rec["failed"] = True
            print(f"  pages {group}: FAILED {r.error or r.stop_reason}")
        else:
            try:
                data = json.loads(r.text)
                jsonschema.validate(data, schema)
                for it in data[list_key]:
                    it["_chunk_pages"] = group
                    it["_fallback"] = r.fallback_ran
                items.extend(data[list_key])
                print(f"  pages {group}: {len(data[list_key])} {list_key}, {r.latency_s:.1f}s  ${spent:.2f}")
            except (json.JSONDecodeError, jsonschema.ValidationError) as e:
                rec["failed"] = True
                rec["invalid"] = str(e)[:300]
                print(f"  pages {group}: INVALID {str(e)[:120]}")
        calls.append(rec)
        if spent >= args.max_cost:
            print(f"Cost cap ${args.max_cost} reached — stopping.")
            break
    (run / f"{kind}.json").write_text(json.dumps({list_key: items, "calls": calls, "page_methods": methods},
                                                  indent=2, ensure_ascii=False), encoding="utf-8")
    print(f"\n{len(items)} {list_key}; ≈ ${spent:.2f}. Run (private): {run}")
    print(f"Next: python sp_extract.py score {run}")


def cmd_extract_program(args) -> None:
    cfg = load_config()
    system = (HERE / "prompts" / "extract_program.v0.md").read_text(encoding="utf-8")
    schema = strip_schema(HERE / "schema" / "program_outcomes.schema.json")
    request = f"Extract outcomes for: {cfg['documents']['program'].get('request', 'Українська мова, 4 клас')}"

    def fake(group):
        rng = random.Random(sum(group))
        out = []
        for o in load_labels().get("program_outcomes", []):
            if o["page"] in group and rng.random() > 0.15:
                text = o["text"] if rng.random() > 0.1 else o["text"] + " та інше"
                out.append({"code": o.get("code", ""), "node_path": o.get("node_path", []), "outcome_text": text,
                            "source_ref": {"page": o["page"], "quote": o["text"][:60]}, "issues": [],
                            "confidence": round(rng.uniform(0.6, 0.95), 2)})
        if rng.random() < 0.5:
            out.append({"code": "", "node_path": ["Вигадано"], "outcome_text": "вигаданий результат навчання",
                        "source_ref": {"page": group[0], "quote": "вигадана цитата"}, "issues": [], "confidence": 0.5})
        return {"outcomes": out}

    run_extraction("program", args, "program", system, schema, request, "outcomes", fake)


def outcome_choices(args) -> list[dict]:
    """Outcomes offered for competency links: the labeled outcomes (default) or a program extraction run."""
    if args.outcomes == "labels":
        return [{"id": o["id"], "code": o.get("code", ""), "text": o["text"]} for o in load_labels()["program_outcomes"]]
    data = json.loads((Path(args.outcomes).expanduser() / "program.json").read_text(encoding="utf-8"))
    return [{"id": f"X{i + 1:02d}", "code": o["code"], "text": o["outcome_text"]} for i, o in enumerate(data["outcomes"])]


def cmd_extract_textbook(args) -> None:
    system = (HERE / "prompts" / "extract_textbook.v0.md").read_text(encoding="utf-8")
    choices = outcome_choices(args)
    schema = strip_schema(HERE / "schema" / "textbook_lessons.schema.json")
    schema["properties"]["lessons"]["items"]["properties"]["competency_links"]["items"]["enum"] = [c["id"] for c in choices]
    listing = "\n".join(f"- {c['id']}: {c['code'] + ' ' if c['code'] else ''}{c['text']}" for c in choices)
    request = f"Outcomes you may link to (use the id before the colon):\n{listing}\n\nExtract the lessons."

    def fake(group):
        rng = random.Random(sum(group))
        out = []
        for l in load_labels().get("textbook_lessons", []):
            if l["pages"]["first"] in group:
                mats = [{"type": "EXERCISE", "number": n, "page": l["pages"]["first"], "summary_uk": "…", "quote": "…"}
                        for n in l.get("exercises", []) if rng.random() > 0.1]
                links = [x for x in l.get("competency_links", []) if rng.random() > 0.2]
                out.append({"title": l["title"], "pages": l["pages"], "materials": mats, "competency_links": links,
                            "issues": [], "confidence": 0.8})
        return {"lessons": out}

    run_extraction("textbook", args, "textbook", system, schema, request, "lessons", fake)


# ----------------------------------------------------------------------------- scoring

def match_outcomes(pred: list[dict], gold: list[dict]) -> list[tuple[int, int, float]]:
    """Greedy one-to-one matching by code (if both have one) or text similarity >= MATCH_RATIO."""
    cands = []
    for i, p in enumerate(pred):
        for j, g in enumerate(gold):
            pc, gc = norm_match(p.get("code", "")), norm_match(g.get("code", ""))
            ratio = SequenceMatcher(None, norm_match(p["outcome_text"]), norm_match(g["text"])).ratio()
            if (pc and gc and pc == gc) or ratio >= MATCH_RATIO:
                cands.append((ratio + (1 if pc and pc == gc else 0), i, j, ratio))
    used_p, used_g, out = set(), set(), []
    for _, i, j, ratio in sorted(cands, reverse=True):
        if i not in used_p and j not in used_g:
            used_p.add(i)
            used_g.add(j)
            out.append((i, j, ratio))
    return out


def pct(n: int, d: int) -> str:
    return f"{100 * n / d:.0f}% ({n}/{d})" if d else "n/a"


def score_program(run: Path, data: dict, labels: dict, meta: dict) -> list[str]:
    pred = [o for o in data["outcomes"] if not o.get("_fallback")]
    gold = labels.get("program_outcomes", [])
    gold_pages = set(parse_pages(str(meta["pages"])))
    gold = [g for g in gold if g["page"] in gold_pages]
    m = match_outcomes(pred, gold)
    tp = len(m)
    exact_text = sum(1 for i, j, _ in m if norm_match(pred[i]["outcome_text"]) == norm_match(gold[j]["text"]))
    code_ok = sum(1 for i, j, _ in m if norm_match(pred[i].get("code", "")) == norm_match(gold[j].get("code", "")))
    path_ok = sum(1 for i, j, _ in m if [norm_match(x) for x in pred[i]["node_path"]] == [norm_match(x) for x in gold[j].get("node_path", [])])
    leaf_ok = sum(1 for i, j, _ in m if pred[i]["node_path"] and gold[j].get("node_path")
                  and norm_match(pred[i]["node_path"][-1]) == norm_match(gold[j]["node_path"][-1]))
    q_strict = q_len = 0
    for o in pred:
        p = o["source_ref"]["page"]
        try:
            text, _ = page_text("program", p, meta["source"])
        except SystemExit:
            continue
        s, l = quote_ok(o["source_ref"]["quote"], text)
        q_strict += s
        q_len += l
    matched_p = {i for i, _, _ in m}
    conf_tp = [pred[i]["confidence"] for i in matched_p]
    conf_fp = [o["confidence"] for k, o in enumerate(pred) if k not in matched_p]
    prec, rec = (tp / len(pred) if pred else 0), (tp / len(gold) if gold else 0)
    f1 = 2 * prec * rec / (prec + rec) if prec + rec else 0
    L = ["## Program outcomes (T-00.1.4)", "",
         "| Metric | Value |", "|---|---|",
         f"| Extracted · labeled | {len(pred)} · {len(gold)} |",
         f"| Precision · recall · F1 | {pct(tp, len(pred))} · {pct(tp, len(gold))} · {100 * f1:.0f}% |",
         f"| Matched with exactly the same text (normalized) | {pct(exact_text, tp)} |",
         f"| Code correct (among matched) | {pct(code_ok, tp)} |",
         f"| node_path exact · last heading correct | {pct(path_ok, tp)} · {pct(leaf_ok, tp)} |",
         f"| Quotes verbatim: strict · lenient | {pct(q_strict, len(pred))} · {pct(q_len, len(pred))} |",
         f"| Mean confidence: matched · unmatched | {statistics.mean(conf_tp) if conf_tp else float('nan'):.2f} · "
         f"{statistics.mean(conf_fp) if conf_fp else float('nan'):.2f} |",
         f"| Issues flagged (any) | {sum(1 for o in pred if o['issues'])} |",
         f"| Failed calls · fallback ran | {sum(1 for c in data['calls'] if c.get('failed'))} · "
         f"{sum(1 for c in data['calls'] if c.get('fallback_ran'))} |",
         f"| Cost · latency per call (median) | ${sum(c['cost_usd'] for c in data['calls']):.2f} · "
         f"{statistics.median([c['latency_s'] for c in data['calls']]) if data['calls'] else 0:.1f}s |",
         f"| Page text methods | {dict(sorted(_count(data['page_methods'].values()).items()))} |", "",
         "Missed labeled outcomes (ids): " + (", ".join(g["id"] for j, g in enumerate(gold) if j not in {jj for _, jj, _ in m}) or "none"),
         "", f"Unmatched extracted outcomes: {len(pred) - tp} (see {run.name}/program.json; check whether they are real outcomes you did not label).", ""]
    return L


def _count(vals) -> dict:
    out: dict = {}
    for v in vals:
        out[v] = out.get(v, 0) + 1
    return out


def score_textbook(run: Path, data: dict, labels: dict, meta: dict) -> list[str]:
    pred = [l for l in data["lessons"] if not l.get("_fallback")]
    gold = labels.get("textbook_lessons", [])
    gold_pages = set(parse_pages(str(meta["pages"])))
    gold = [g for g in gold if g["pages"]["first"] in gold_pages]
    # Match lessons by start page, then by title similarity.
    pairs, used = [], set()
    for j, g in enumerate(gold):
        best, bi = 0.0, None
        for i, p in enumerate(pred):
            if i in used:
                continue
            s = SequenceMatcher(None, norm_match(p["title"]), norm_match(g["title"])).ratio()
            s += 1 if p["pages"]["first"] == g["pages"]["first"] else 0
            if s > best:
                best, bi = s, i
        if bi is not None and best >= 1.0:
            used.add(bi)
            pairs.append((bi, j))
    bounds = sum(1 for i, j in pairs if pred[i]["pages"] == gold[j]["pages"])
    ex_found = ex_gold = ex_pred = 0
    th_ok = rt_ok = 0
    link_tp = link_pred = link_gold = 0
    jacc = []
    for i, j in pairs:
        p, g = pred[i], gold[j]
        pe = {m["number"].strip(" .") for m in p["materials"] if m["type"] == "EXERCISE"}
        ge = {str(x).strip(" .") for x in g.get("exercises", [])}
        ex_found += len(pe & ge)
        ex_gold += len(ge)
        ex_pred += len(pe)
        th_ok += sum(1 for m in p["materials"] if m["type"] == "THEORY") == g.get("theory", 0)
        rt_ok += sum(1 for m in p["materials"] if m["type"] == "READING_TEXT") == g.get("reading_texts", 0)
        pl, gl = set(p["competency_links"]), set(g.get("competency_links", []))
        link_tp += len(pl & gl)
        link_pred += len(pl)
        link_gold += len(gl)
        if pl or gl:
            jacc.append(len(pl & gl) / len(pl | gl))
    q_strict = q_len = q_n = 0
    for l in pred:
        for mat in l["materials"]:
            try:
                text, _ = page_text("textbook", mat["page"], meta["source"])
            except SystemExit:
                continue
            s, ln = quote_ok(mat["quote"], text)
            q_n += 1
            q_strict += s
            q_len += ln
    return ["## Textbook lessons (T-00.1.5)", "",
            f"Outcomes offered for links: {meta.get('outcomes', 'labels')}", "",
            "| Metric | Value |", "|---|---|",
            f"| Lessons extracted · labeled · matched | {len(pred)} · {len(gold)} · {len(pairs)} |",
            f"| Lesson page range exact | {pct(bounds, len(pairs))} |",
            f"| Exercises: recall · precision | {pct(ex_found, ex_gold)} · {pct(ex_found, ex_pred)} |",
            f"| THEORY count correct · READING_TEXT count correct | {pct(th_ok, len(pairs))} · {pct(rt_ok, len(pairs))} |",
            f"| Competency links: precision · recall | {pct(link_tp, link_pred)} · {pct(link_tp, link_gold)} |",
            f"| Competency links: mean Jaccard per lesson | {100 * statistics.mean(jacc):.0f}% |" if jacc else "| Competency links: mean Jaccard | n/a |",
            f"| Material quotes verbatim: strict · lenient | {pct(q_strict, q_n)} · {pct(q_len, q_n)} |",
            f"| Failed calls · fallback ran | {sum(1 for c in data['calls'] if c.get('failed'))} · "
            f"{sum(1 for c in data['calls'] if c.get('fallback_ran'))} |",
            f"| Cost | ${sum(c['cost_usd'] for c in data['calls']):.2f} |", ""]


def cmd_score(args) -> None:
    run = Path(args.run_dir).expanduser()
    meta = json.loads((run / "meta.json").read_text(encoding="utf-8"))
    labels = load_labels()
    data = json.loads((run / f"{meta['kind']}.json").read_text(encoding="utf-8"))
    L = [f"# SP-EXTRACT report — {meta['kind']} run {meta['started']}", "",
         f"- Edition: {meta.get('edition', '')}; pages {meta['pages']}; model {meta['model']} (effort {meta['effort']}); "
         f"text source {meta['source']}; {meta['chunk']} pages per call; fallback {meta['fallback']}; fake {meta['fake']}",
         "- Metrics and ids only (no textbook text), so this report may be copied into the spike doc.", ""]
    L += score_program(run, data, labels, meta) if meta["kind"] == "program" else score_textbook(run, data, labels, meta)
    (run / "report.md").write_text("\n".join(L), encoding="utf-8")
    print("\n".join(L))
    print(f"Written: {run / 'report.md'}")


# ----------------------------------------------------------------------------- CLI

def main() -> None:
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    sub = p.add_subparsers(dest="cmd", required=True)

    def llm_opts(sp):
        sp.add_argument("--model", default=DEFAULT_MODEL)
        sp.add_argument("--effort", default="high", choices=["low", "medium", "high", "xhigh", "max"])
        sp.add_argument("--max-cost", type=float, default=10.0)
        sp.add_argument("--no-fallback", action="store_true")
        sp.add_argument("--fake", action="store_true", help="no API calls (pipeline test)")

    sp = sub.add_parser("pages")
    sp.add_argument("--force", action="store_true")
    sp = sub.add_parser("transcribe")
    llm_opts(sp)
    sp.add_argument("--all", action="store_true", help="all configured pages, not only compare_pages")
    sp.add_argument("--force", action="store_true")
    sub.add_parser("compare")
    for name in ("extract-program", "extract-textbook"):
        sp = sub.add_parser(name)
        llm_opts(sp)
        sp.add_argument("--source", default="best", choices=["best", "textlayer", "vision", "tesseract", "gt"])
        sp.add_argument("--chunk", type=int, default=3, help="pages per call")
        if name == "extract-textbook":
            sp.add_argument("--outcomes", default="labels", help="'labels' or a program run dir")
    sp = sub.add_parser("score")
    sp.add_argument("run_dir")
    args = p.parse_args()
    {"pages": cmd_pages, "transcribe": cmd_transcribe, "compare": cmd_compare,
     "extract-program": cmd_extract_program, "extract-textbook": cmd_extract_textbook,
     "score": cmd_score}[args.cmd](args)


if __name__ == "__main__":
    main()

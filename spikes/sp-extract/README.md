# SP-EXTRACT — program and textbook PDF extraction (grade 4, Ukrainian Language)

Spike from [ARCH-03](../../docs/architecture/03-epics.md) (SP-EXTRACT, R1, R10). Timebox: 3 days. Spike code (D-20): never imported by production code.

**Question:** can we get usable competencies (expected learning outcomes) from a program PDF and usable materials from a textbook PDF, and with which pipeline (text layer, Tesseract `ukr`, Claude vision; chunk size; model)?

**Output:** `docs/architecture/spikes/SP-EXTRACT.md` with the measurements and a recommended pipeline; it shapes S-04.2 – S-04.4 and ARCH-09.

---

## What is here

| File | Purpose |
|---|---|
| `prompts/transcribe_page.v0.md` | Claude vision: page image → exact text |
| `prompts/extract_program.v0.md` | Page text → outcome proposals (code, node path, text, verbatim source quote, issues, confidence) |
| `prompts/extract_textbook.v0.md` | Page text → lessons with THEORY / EXERCISE / READING_TEXT materials and links to outcomes |
| `schema/*.schema.json` | Structured-output shapes |
| `templates/config.template.yaml` | Which PDFs, editions and pages to use |
| `templates/labels.template.yaml` | Hand-labeled ground truth |
| `sp_extract.py` | `pages` · `transcribe` · `compare` · `extract-program` · `extract-textbook` · `score` |

## Privacy and copyright (D-58, R15)

The textbook is copyrighted: PDFs, page images, page text and model outputs stay outside the repository, in

```
~/.local/share/uateacher-private/sp-extract/      (or $UAT_EXTRACT_DIR)
├── config.yaml, labels.yaml, program.pdf, textbook.pdf
├── pages/<doc>/pNNN.png | .textlayer.txt | .tesseract.txt | .vision.txt | .gt.txt
├── runs/<timestamp>-<kind>/   proposals JSON + report.md
├── compare.md, usage.jsonl
```

`compare.md` and each `report.md` contain only page numbers, ids and metrics, so they can be copied into the spike doc. The script refuses a private folder inside the repository.

---

## Steps

### 1. Inputs (T-00.1.1, you)
- **Program:** the public Типова освітня програма for grades 3–4 (НУШ), Ukrainian Language strand, as PDF.
- **Textbook:** any grade-4 Ukrainian Language textbook PDF (a stand-in until O2 is answered).
- Copy both and `templates/config.template.yaml` into the private folder; fill in editions and page ranges:
  - `program.pages`: the pages with grade-4 outcomes for Ukrainian Language (roughly 3–10 pages).
  - `textbook.pages`: about 3 lessons.
  - `compare_pages`: 20 pages for the OCR comparison; include tables, exercises with gaps, two-column pages, a page with pictures. Add `note:` to label each.

### 2. Set up (once)

```bash
cd spikes/sp-extract
python3 -m venv .venv && .venv/bin/pip install -r requirements.txt
sudo dnf install tesseract tesseract-langpack-ukr     # optional baseline
ant auth login   # or set ANTHROPIC_API_KEY (same as SP-GRADE)
```

### 3. Page text (T-00.1.3)

```bash
.venv/bin/python sp_extract.py pages          # PNG at 200 dpi + text layer (+ Tesseract)
.venv/bin/python sp_extract.py transcribe     # Claude vision on compare_pages (~$1 for 20 pages)
```

Then, for each comparison page, make the ground truth: open the best of the three outputs, correct it by hand against the image, and save it as `pages/<doc>/pNNN.gt.txt` (~5–10 min per page). Then:

```bash
.venv/bin/python sp_extract.py compare        # CER table per page and per method -> compare.md
```

### 4. Labels (T-00.1.2, you, ~2 h)
Copy `templates/labels.template.yaml` to the private folder and fill in **all** grade-4 outcomes on the program pages (~20) and ~3 textbook lessons (page range, number of rule boxes, exercise numbers, reading texts, links to outcome ids). Label before looking at model output, so the labels aren't biased by it.

### 5. Extraction (T-00.1.4, T-00.1.5)

```bash
.venv/bin/python sp_extract.py transcribe --all       # only if some pages have no usable text layer
.venv/bin/python sp_extract.py extract-program        # default: best text per page, 3 pages per call
.venv/bin/python sp_extract.py score ~/.local/share/uateacher-private/sp-extract/runs/<ts>-program
.venv/bin/python sp_extract.py extract-textbook       # links offered from your labeled outcomes
.venv/bin/python sp_extract.py score ~/.local/share/uateacher-private/sp-extract/runs/<ts>-textbook
```

Useful variations (each is a new run, compare the reports):
- `--source vision` / `--source textlayer`: does the text source change extraction quality?
- `--chunk 1` vs `--chunk 5`: pages per call (headings that span pages vs. cost).
- `--model claude-sonnet-5-5`: is the cheaper model good enough here?
- `extract-textbook --outcomes <program run dir>`: links against *extracted* outcomes (the real pipeline) instead of the labeled ones.

Common options: `--model` (default `claude-opus-5-5`), `--effort high`, `--max-cost 10`, `--no-fallback`, `--fake` (no API calls; tests the pipeline).

**Expected cost:** ≈ $3–6 for everything above on Opus 5.5 (a page image is ≈ 2.3k input tokens), plus about half that for each Sonnet comparison run. Every call is logged to `usage.jsonl`.

**Refusal fallback:** as in SP-GRADE, requests include the server-side fallback (`fallbacks: "default"`). Items produced by a fallback model are excluded from scores. `--no-fallback` turns it off.

### 6. What the reports show
- **compare:** character error rate of text layer, Tesseract and Claude vision per page, with your notes (tables, columns, gaps).
- **program:** precision, recall, F1 of outcomes (matched by code, or text similarity ≥ 0.85), exact text, code and heading correctness, verbatim-quote rate (strict and normalized), confidence of matched vs. unmatched, missed ids.
- **textbook:** lesson boundaries, exercise recall and precision, rule-box and reading-text counts, competency-link precision, recall and Jaccard, quote rate.

Starting bar to discuss in the spike doc: outcome recall ≥ 90 % with precision ≥ 90 %, strict quote rate ≥ 95 %, exercise recall ≥ 95 %, link precision ≥ 80 %. Recall matters most: the parent reviews every proposal, but a missing outcome is easy to overlook.

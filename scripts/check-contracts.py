"""Contracts lint: every *.schema.json parses, declares draft 2020-12 and an $id, and $ids are unique."""
import json
import pathlib
import sys

root = pathlib.Path(sys.argv[1])
ids: dict[str, pathlib.Path] = {}
errors: list[str] = []
files = sorted(root.rglob("*.schema.json"))
for f in files:
    try:
        doc = json.loads(f.read_text(encoding="utf-8"))
    except json.JSONDecodeError as e:
        errors.append(f"{f}: invalid JSON: {e}")
        continue
    if doc.get("$schema") != "https://json-schema.org/draft/2020-12/schema":
        errors.append(f"{f}: $schema must be draft 2020-12")
    sid = doc.get("$id")
    if not sid:
        errors.append(f"{f}: missing $id")
    elif sid in ids:
        errors.append(f"{f}: duplicate $id {sid} (also in {ids[sid]})")
    else:
        ids[sid] = f
for e in errors:
    print(e)
print(f"{len(files)} schema(s) checked, {len(errors)} error(s)")
sys.exit(1 if errors else 0)

"""Markdown + JSON reporting for mutation runs and probes."""
from __future__ import annotations

from collections import Counter, defaultdict
import json
from pathlib import Path
from typing import Any
import xml.etree.ElementTree as ET

from .common import utc_stamp


SUGGESTIONS = {
    "boundary": "Boundary/equality case not asserted (off-by-one or exact threshold missing).",
    "equality": "Equality/inequality outcome not asserted for this comparison.",
    "logical": "Combination of boolean conditions or the opposite branch is not covered.",
    "negate": "Negated-condition path is not distinguished by any assertion.",
    "arithmetic": "Arithmetic result is not asserted for this expression.",
    "number": "Literal/constant value is not asserted (boundary or off-by-one literal missing).",
    "string": "Exact string/identifier value is not asserted.",
    "boolean": "Truthy/falsy branch outcome is not asserted.",
}


def _one_line(value: Any, limit: int = 120) -> str:
    text = str(value).replace("\n", " ").replace("\r", " ").replace("|", "\\|")
    text = text.replace("`", "'")
    if len(text) > limit:
        text = text[: limit - 1] + "…"
    return text


def _code(value: Any, limit: int = 60) -> str:
    text = _one_line(value, limit)
    if text == "":
        return "`(empty)`"
    return f"`{text}`"


def parse_jacoco_xml(path: Path) -> dict[str, dict[str, set[int]]]:
    coverage: dict[str, dict[str, set[int]]] = {}
    root = ET.parse(path).getroot()
    for sourcefile in root.iter("sourcefile"):
        name = sourcefile.get("name") or ""
        if not name:
            continue
        entry = coverage.setdefault(name, {"covered": set(), "executable": set()})
        for line in sourcefile.findall("line"):
            try:
                nr = int(line.get("nr", "0"))
            except ValueError:
                continue
            ci = int(line.get("ci", "0") or 0)
            cb = int(line.get("cb", "0") or 0)
            entry["executable"].add(nr)
            if ci > 0 or cb > 0:
                entry["covered"].add(nr)
    return coverage


def coverage_class(record: dict[str, Any], coverage: dict[str, dict[str, set[int]]]) -> str:
    if not coverage:
        return "unknown (no coverage report)"
    name = Path(record["file"]).name
    entry = coverage.get(name)
    if not entry:
        return "file not in coverage report"
    line = int(record["line"])
    if line in entry["covered"]:
        return "executed -> assertion gap"
    if line in entry["executable"]:
        return "not executed -> uncovered behaviour"
    return "line not instrumented by coverage"


def load_jsonl(path: Path) -> list[dict[str, Any]]:
    records: list[dict[str, Any]] = []
    if not path.is_file():
        return records
    with path.open("r", encoding="utf-8") as fh:
        for raw in fh:
            raw = raw.strip()
            if not raw:
                continue
            try:
                records.append(json.loads(raw))
            except json.JSONDecodeError:
                continue
    return records


def generate_report(
    out_dir: Path,
    coverage_xml: Path | None = None,
    report_name: str = "report.md",
    only_ids: set[str] | None = None,
) -> Path:
    baseline_path = out_dir / "baseline.json"
    baseline = json.loads(baseline_path.read_text(encoding="utf-8")) if baseline_path.is_file() else {}
    records = [r for r in load_jsonl(out_dir / "results.jsonl") if r.get("type") == "mutant"]
    if only_ids is not None:
        records = [r for r in records if r.get("id") in only_ids]
    coverage = parse_jacoco_xml(coverage_xml) if coverage_xml else {}

    lines: list[str] = []
    lines.append("# Black-box mutation report")
    lines.append("")
    lines.append(f"Generated: {utc_stamp()}")
    if baseline:
        lines.append(f"Baseline commit: `{baseline.get('commit') or 'unknown'}`")
        lines.append("")
        lines.append("## Baseline test inventory")
        lines.append("")
        inventory = baseline.get("test_inventory", {})
        if inventory:
            lines.append("| Test | Baseline |")
            lines.append("|---|---|")
            for test, status in sorted(inventory.items()):
                lines.append(f"| `{_one_line(test, 140)}` | {status} |")
        else:
            lines.append("No baseline tests recorded.")
        for suite, result in baseline.get("suites", {}).items():
            if result.get("run_status") != "completed":
                lines.append(
                    f"- Baseline suite `{suite}`: **{result.get('run_status')}** — "
                    f"{_one_line(result.get('message', ''), 200)}"
                )
        lines.append("")

    status_counts = Counter(r.get("status", "unknown") for r in records)
    valid = status_counts.get("killed", 0) + status_counts.get("survived", 0)
    killed = status_counts.get("killed", 0)
    score = (100.0 * killed / valid) if valid else None
    lines.append("## Summary")
    lines.append("")
    lines.append(f"- Mutants executed: **{len(records)}**")
    for status in ("killed", "survived", "invalid", "timeout", "error"):
        lines.append(f"- {status}: **{status_counts.get(status, 0)}**")
    if score is not None:
        lines.append(f"- Mutation score (killed / valid): **{score:.1f}%** ({killed}/{valid})")
    if coverage:
        lines.append(f"- Coverage report: `{coverage_xml}`")
    lines.append("")

    if not records:
        lines.append("No mutant results yet.")
        report_path = out_dir / report_name
        report_path.write_text("\n".join(lines) + "\n", encoding="utf-8")
        return report_path

    # Per-file summary.
    per_file: dict[str, Counter] = defaultdict(Counter)
    for r in records:
        per_file[r["file"]][r["status"]] += 1
        per_file[r["file"]]["total"] += 1
    lines.append("## Protection by file")
    lines.append("")
    lines.append("| File | Total | Killed | Survived | Invalid | Timeout | Kill rate |")
    lines.append("|---|---:|---:|---:|---:|---:|---:|")
    for file in sorted(per_file):
        c = per_file[file]
        denom = c["killed"] + c["survived"]
        rate = f"{100.0 * c['killed'] / denom:.0f}%" if denom else "—"
        lines.append(
            f"| `{file}` | {c['total']} | {c['killed']} | {c['survived']} | "
            f"{c['invalid']} | {c['timeout']} | {rate} |"
        )
    lines.append("")

    # Per-test value.
    inventory = baseline.get("test_inventory", {})
    test_kills: dict[str, list[str]] = defaultdict(list)
    test_trigger_runs: dict[str, int] = Counter()
    for r in records:
        if r.get("status") == "killed":
            for test in r.get("triggered", {}):
                test_kills[test].append(r["id"])
                test_trigger_runs[test] += 1
    all_tests = sorted(set(inventory) | set(test_trigger_runs))
    lines.append("## Test value (which tests trigger)")
    lines.append("")
    if all_tests:
        lines.append("| Test | Mutants killed | Mutant IDs |")
        lines.append("|---|---:|---|")
        for test in all_tests:
            ids = test_kills.get(test, [])
            shown = ", ".join(ids[:8]) + (" …" if len(ids) > 8 else "")
            lines.append(f"| `{_one_line(test, 140)}` | {len(ids)} | {shown or '—'} |")
        untriggered = [t for t in all_tests if not test_kills.get(t)]
        if untriggered:
            lines.append("")
            lines.append(
                "Tests that killed no selected mutant: "
                + ", ".join(f"`{_one_line(t, 100)}`" for t in untriggered)
            )
    else:
        lines.append("No baseline tests to compare.")
    lines.append("")

    # Trigger matrix.
    lines.append("## Trigger matrix")
    lines.append("")
    lines.append(
        "| ID | Location | Operator | Change | Status | Triggered tests (why) | Not reached |"
    )
    lines.append("|---|---|---|---|---|---|---|")
    for r in records:
        trig = r.get("triggered", {})
        if trig:
            trig_text = "<br>".join(
                f"`{_one_line(test, 110)}`: {_one_line(info.get('message', ''), 120)}"
                for test, info in sorted(trig.items())
            )
        else:
            trig_text = "—"
        not_reached = r.get("not_reached", [])
        nr_text = ", ".join(_one_line(x, 80) for x in not_reached[:3])
        if len(not_reached) > 3:
            nr_text += f" (+{len(not_reached) - 3})"
        change = f"{r.get('original', '')!r} → {r.get('replacement', '')!r}"
        lines.append(
            f"| `{r['id']}` | `{r['file']}:{r['line']}:{r['column']}` | "
            f"{_one_line(r.get('operator', ''), 60)} | {_code(change, 80)} | "
            f"**{r.get('status')}** | {trig_text or '—'} | {_one_line(nr_text, 120) or '—'} |"
        )
    lines.append("")

    # Trigger reasons with details.
    killed_records = [r for r in records if r.get("triggered")]
    if killed_records:
        lines.append("## Trigger reasons")
        lines.append("")
        for r in killed_records:
            lines.append(
                f"### `{r['id']}` — `{r['file']}:{r['line']}` "
                f"{r.get('operator', '')} ({r.get('original')!r} → {r.get('replacement')!r})"
            )
            lines.append("")
            for test, info in sorted(r["triggered"].items()):
                lines.append(f"- `{test}`: **{_one_line(info.get('message', ''), 300)}**")
                details = (info.get("details") or "").strip()
                if details:
                    excerpt = "\n".join(details.splitlines()[:5])[:500]
                    lines.append("")
                    lines.append("```text")
                    lines.append(excerpt)
                    lines.append("```")
            lines.append("")

    # Incomplete runs: explain why there is no test signal.
    incomplete = [
        r
        for r in records
        if r.get("status") in {"invalid", "timeout", "error"}
    ]
    if incomplete:
        lines.append("## Incomplete mutants (no test signal)")
        lines.append("")
        lines.append("| ID | Location | Status | Reason |")
        lines.append("|---|---|---|---|")
        for r in incomplete:
            reasons: list[str] = []
            if r.get("error"):
                reasons.append(r["error"])
            for suite, result in sorted(r.get("suites", {}).items()):
                if result.get("run_status") != "completed":
                    tail_lines = (result.get("message") or "").strip().splitlines()
                    tail = tail_lines[-1] if tail_lines else result.get("run_status", "")
                    reasons.append(f"{suite}: {result.get('run_status')} — {tail}")
            lines.append(
                f"| `{r['id']}` | `{r['file']}:{r['line']}:{r['column']}` | "
                f"**{r.get('status')}** | {_one_line(' | '.join(reasons), 240) or '—'} |"
            )
        lines.append("")

    # Survivor catalogue = uncovered cases.
    survivors = [r for r in records if r.get("status") == "survived"]
    lines.append("## Surviving mutants = cases not covered")
    lines.append("")
    if not survivors:
        lines.append("No surviving mutant among the executed selection.")
    else:
        lines.append(
            "Each surviving mutant is a behavioural case that no test currently "
            "distinguishes. Coverage classification comes from the optional report."
        )
        lines.append("")
        by_file: dict[str, list[dict[str, Any]]] = defaultdict(list)
        for r in survivors:
            by_file[r["file"]].append(r)
        for file in sorted(by_file):
            lines.append(f"### `{file}`")
            lines.append("")
            lines.append(
                "| Line:Col | ID | Operator | Change | Coverage | Missing case hypothesis |"
            )
            lines.append("|---|---|---|---|---|---|")
            for r in sorted(by_file[file], key=lambda x: (x["line"], x["column"], x["id"])):
                category = r.get("category", "")
                suggestion = SUGGESTIONS.get(
                    category, "No test distinguishes this behaviour."
                )
                change = f"{r.get('original', '')!r} → {r.get('replacement', '')!r}"
                cov = coverage_class(r, coverage)
                lines.append(
                    f"| {r['line']}:{r['column']} | `{r['id']}` | "
                    f"{_one_line(r.get('operator', ''), 50)} | "
                    f"{_code(change, 70)} | {cov} | {suggestion} |"
                )
            lines.append("")
    lines.append("")

    report_path = out_dir / report_name
    report_path.write_text("\n".join(lines), encoding="utf-8")
    return report_path


def write_probe_report(
    out_dir: Path,
    baseline_suites: dict[str, Any],
    probe_result: dict[str, Any],
    patch_text: str,
) -> Path:
    lines: list[str] = []
    lines.append("# Black-box probe report")
    lines.append("")
    lines.append(f"Generated: {utc_stamp()}")
    lines.append("")
    lines.append(f"- Status: **{probe_result.get('status')}**")
    lines.append(f"- Duration: {probe_result.get('duration', 0):.2f}s")
    files = probe_result.get("patched_files", [])
    lines.append(f"- Patched files: {', '.join(f'`{f}`' for f in files) or '—'}")
    lines.append("")
    lines.append("## Patch")
    lines.append("")
    lines.append("```diff")
    lines.append(patch_text.strip())
    lines.append("```")
    lines.append("")
    triggered = probe_result.get("triggered", {})
    lines.append("## Tests that triggered")
    lines.append("")
    if triggered:
        for test, info in sorted(triggered.items()):
            lines.append(f"- `{test}`: **{_one_line(info.get('message', ''), 300)}**")
            details = (info.get("details") or "").strip()
            if details:
                excerpt = "\n".join(details.splitlines()[:8])[:800]
                lines.append("")
                lines.append("```text")
                lines.append(excerpt)
                lines.append("```")
    else:
        lines.append("No test failed for this patch.")
    lines.append("")
    lines.append("## Tests that did not trigger")
    lines.append("")
    for test in probe_result.get("passed", []):
        lines.append(f"- `{test}` (still passed)")
    for test in probe_result.get("skipped", []):
        lines.append(f"- `{test}` (skipped)")
    for test in probe_result.get("not_reached", []):
        lines.append(f"- `{test}` (not reached)")
    if not (
        probe_result.get("passed")
        or probe_result.get("skipped")
        or probe_result.get("not_reached")
    ):
        lines.append("—")
    lines.append("")
    for suite, status in probe_result.get("run_statuses", {}).items():
        if status != "completed":
            lines.append(f"- Suite `{suite}` run status: **{status}**")
    path = out_dir / "probe-report.md"
    path.write_text("\n".join(lines) + "\n", encoding="utf-8")
    return path

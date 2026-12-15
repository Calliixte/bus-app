#!/usr/bin/env python3
"""CLI for the black-box mutation/probe harness.

Examples:
  python3 tools/blackbox/run.py baseline
  python3 tools/blackbox/run.py mutate --files UpdateVersion.kt --max-mutants 20
  python3 tools/blackbox/run.py probe --patch change.patch
  python3 tools/blackbox/run.py report --coverage-xml jacoco.xml
"""
from __future__ import annotations

import argparse
from collections import Counter, defaultdict
from concurrent.futures import ThreadPoolExecutor, as_completed
import json
from pathlib import Path
import queue
import random
import sys
import time
import traceback
from typing import Any

if __package__ in (None, ""):
    sys.path.insert(0, str(Path(__file__).resolve().parents[2]))
    from tools.blackbox.common import (  # type: ignore
        apply_patch,
        collect_kotlin_files,
        evaluate_results,
        git_commit,
        load_config,
        mutation_diff,
        read_text,
        select_suites,
        utc_stamp,
        validate_patch_paths,
    )
    from tools.blackbox.mutators.kotlin import (  # type: ignore
        CATEGORIES,
        Mutation,
        generate_mutations,
    )
    from tools.blackbox.report import (  # type: ignore
        generate_report,
        load_jsonl,
        write_probe_report,
    )
    from tools.blackbox.runners import run_suite  # type: ignore
    from tools.blackbox.sandbox import Sandbox  # type: ignore
else:
    from .common import (
        apply_patch,
        collect_kotlin_files,
        evaluate_results,
        git_commit,
        load_config,
        mutation_diff,
        read_text,
        select_suites,
        utc_stamp,
        validate_patch_paths,
    )
    from .mutators.kotlin import CATEGORIES, Mutation, generate_mutations
    from .report import generate_report, load_jsonl, write_probe_report
    from .runners import run_suite
    from .sandbox import Sandbox


def _resolve_repo(args: argparse.Namespace) -> Path:
    return Path(args.repo).resolve()


def _out_dir(args: argparse.Namespace, repo: Path) -> Path:
    if getattr(args, "out", None):
        return Path(args.out).resolve()
    return repo / "tools" / "blackbox" / "reports"


def _run_suites(
    cfg: dict[str, Any],
    suites_spec: dict[str, dict[str, Any]],
    sandbox: Path,
    timeout_scale: float,
) -> dict[str, dict[str, Any]]:
    results: dict[str, dict[str, Any]] = {}
    for name, spec in suites_spec.items():
        results[name] = run_suite(name, spec, sandbox, timeout_scale)
    return results


def _baseline_problems(suite_results: dict[str, dict[str, Any]]) -> list[str]:
    problems: list[str] = []
    for suite, result in suite_results.items():
        if result.get("run_status") != "completed":
            problems.append(
                f"{suite}: {result.get('run_status')} — "
                f"{(result.get('message') or '').splitlines()[0] if result.get('message') else ''}"
            )
            continue
        tests = result.get("tests", {})
        if not tests:
            problems.append(f"{suite}: no tests reported")
        failed = [tid for tid, detail in tests.items() if detail.get("status") == "failed"]
        if failed:
            for tid in sorted(failed):
                problems.append(f"{suite}::{tid}: baseline test failed")
    return problems


def _inventory(suite_results: dict[str, dict[str, Any]]) -> dict[str, str]:
    inventory: dict[str, str] = {}
    for suite, result in suite_results.items():
        for tid, detail in result.get("tests", {}).items():
            inventory[f"{suite}::{tid}"] = detail.get("status", "unknown")
    return inventory


def _suite_summary(suite_results: dict[str, dict[str, Any]]) -> str:
    parts: list[str] = []
    for suite, result in suite_results.items():
        tests = result.get("tests", {})
        counts = Counter(detail.get("status") for detail in tests.values())
        status = result.get("run_status")
        if status != "completed":
            msg = (result.get("message") or "").splitlines()
            hint = msg[0] if msg else ""
            parts.append(f"{suite}: {status}" + (f" ({hint[:140]})" if hint else ""))
        else:
            rendered = ", ".join(f"{counts[k]} {k}" for k in sorted(counts))
            parts.append(f"{suite}: {rendered or '0 tests'}")
    return "; ".join(parts)


def _compact_suites(suite_results: dict[str, dict[str, Any]]) -> dict[str, Any]:
    compact: dict[str, Any] = {}
    for suite, result in suite_results.items():
        compact[suite] = {
            "run_status": result.get("run_status"),
            "returncode": result.get("returncode"),
            "duration": result.get("duration"),
            "message": result.get("message", ""),
            "output_tail": result.get("output_tail", ""),
            "tests": {
                tid: detail.get("status")
                for tid, detail in result.get("tests", {}).items()
            },
        }
    return compact


def _sample_mutants(
    mutants: list[Mutation], limit: int, seed: int
) -> list[Mutation]:
    ordered = sorted(
        mutants,
        key=lambda m: (m.file, m.start, m.end, m.operator, m.replacement),
    )
    if limit <= 0 or len(ordered) <= limit:
        return ordered
    groups: dict[str, list[Mutation]] = defaultdict(list)
    for mutation in ordered:
        groups[mutation.file].append(mutation)
    for file in groups:
        random.Random(f"{seed}:{file}").shuffle(groups[file])
    files = sorted(groups)
    selected: list[Mutation] = []
    index = 0
    while len(selected) < limit:
        progressed = False
        for file in files:
            bucket = groups[file]
            if index < len(bucket):
                selected.append(bucket[index])
                progressed = True
                if len(selected) >= limit:
                    break
        if not progressed:
            break
        index += 1
    return sorted(
        selected,
        key=lambda m: (m.file, m.start, m.end, m.operator, m.replacement),
    )


def _save_baseline(
    repo: Path,
    out_dir: Path,
    suite_results: dict[str, dict[str, Any]],
) -> dict[str, Any]:
    baseline = {
        "type": "baseline",
        "created_at": utc_stamp(),
        "commit": git_commit(repo),
        "suites": suite_results,
        "test_inventory": _inventory(suite_results),
    }
    out_dir.mkdir(parents=True, exist_ok=True)
    (out_dir / "baseline.json").write_text(
        json.dumps(baseline, indent=2, ensure_ascii=False) + "\n", encoding="utf-8"
    )
    return baseline


def _baseline_from_disk(
    out_dir: Path, suites_spec: dict[str, dict[str, Any]]
) -> dict[str, Any] | None:
    path = out_dir / "baseline.json"
    if not path.is_file():
        return None
    try:
        baseline = json.loads(path.read_text(encoding="utf-8"))
    except (OSError, json.JSONDecodeError):
        return None
    if set(baseline.get("suites", {}).keys()) != set(suites_spec.keys()):
        return None
    if _baseline_problems(baseline.get("suites", {})):
        return None
    return baseline


def _print_baseline(suite_results: dict[str, dict[str, Any]]) -> None:
    print(f"Baseline: {_suite_summary(suite_results)}")
    for suite, result in suite_results.items():
        for tid, detail in sorted(result.get("tests", {}).items()):
            print(f"  [{suite}] {detail.get('status'):7s} {tid}")
            if detail.get("status") == "failed" and detail.get("message"):
                print(f"      {detail['message']}")


def cmd_baseline(args: argparse.Namespace) -> int:
    repo = _resolve_repo(args)
    cfg = load_config(repo, Path(args.config).resolve() if args.config else None)
    suites_spec = select_suites(cfg, args.suite)
    out_dir = _out_dir(args, repo)
    sandbox = Sandbox(repo, cfg, "baseline")
    try:
        results = _run_suites(cfg, suites_spec, sandbox.path, args.timeout_scale)
    finally:
        if args.keep_sandbox:
            print(f"Sandbox kept at: {sandbox.path}")
        else:
            sandbox.cleanup()
    _save_baseline(repo, out_dir, results)
    _print_baseline(results)
    problems = _baseline_problems(results)
    if problems:
        print("Baseline FAILED:")
        for problem in problems:
            print(f"  - {problem}")
        return 1
    print(f"Baseline OK. Test inventory saved to {out_dir / 'baseline.json'}")
    return 0


def _parse_categories(raw: str | None, cfg: dict[str, Any]) -> set[str]:
    if raw:
        parts = [part.strip() for part in raw.split(",") if part.strip()]
    else:
        parts = list(cfg.get("mutation", {}).get("operators", CATEGORIES))
    unknown = [p for p in parts if p not in CATEGORIES]
    if unknown:
        raise SystemExit(
            f"Unknown mutation operator(s): {', '.join(unknown)}. "
            f"Available: {', '.join(CATEGORIES)}"
        )
    return set(parts)


def cmd_mutate(args: argparse.Namespace) -> int:
    repo = _resolve_repo(args)
    cfg = load_config(repo, Path(args.config).resolve() if args.config else None)
    suites_spec = select_suites(cfg, args.suite)
    categories = _parse_categories(args.operators, cfg)
    files = collect_kotlin_files(repo, cfg, args.files)
    if not files:
        print("No production Kotlin files matched the target selection.")
        return 1

    sources: dict[str, str] = {}
    generated: list[Mutation] = []
    per_file_all: dict[str, int] = {}
    for rel in files:
        source = read_text(repo / rel)
        sources[rel] = source
        muts = generate_mutations(source, rel, categories)
        per_file_all[rel] = len(muts)
        generated.extend(muts)

    mut_cfg = cfg.get("mutation", {})
    limit = args.max_mutants
    if limit is None:
        limit = int(mut_cfg.get("default_max_mutants", 50))
    selected = _sample_mutants(generated, limit, args.seed)

    print(
        f"Generated {len(generated)} mutants across {len(files)} file(s); "
        f"selected {len(selected)}"
        + (f" (limit={limit}, seed={args.seed})" if limit and len(generated) > limit else "")
    )
    if args.list:
        for mutation in selected:
            print(
                f"{mutation.id}  {mutation.file}:{mutation.line}:{mutation.column}  "
                f"{mutation.operator}  {mutation.original!r} -> {mutation.replacement!r}"
            )
        return 0
    if not selected:
        print("No mutants selected (all target files may be empty or use excluded syntax).")
        return 0

    out_dir = _out_dir(args, repo)
    out_dir.mkdir(parents=True, exist_ok=True)
    results_path = out_dir / "results.jsonl"
    patches_dir = out_dir / "patches"
    patches_dir.mkdir(parents=True, exist_ok=True)

    if not args.resume:
        results_path.write_text("", encoding="utf-8")
        for old in patches_dir.glob("*.diff"):
            old.unlink()
        existing_ids: set[str] = set()
    else:
        existing_records = [
            r for r in load_jsonl(results_path) if r.get("type") == "mutant"
        ]
        existing_ids = {r["id"] for r in existing_records}

    baseline = _baseline_from_disk(out_dir, suites_spec) if args.resume else None
    workers = args.workers or int(mut_cfg.get("workers", 2))
    workers = max(1, min(workers, len(selected)))
    timeout_scale = args.timeout_scale
    sandboxes: list[Sandbox] = []
    try:
        for index in range(workers):
            sandboxes.append(Sandbox(repo, cfg, f"w{index}"))
        if baseline is None:
            suite_results = _run_suites(
                cfg, suites_spec, sandboxes[0].path, timeout_scale
            )
            _save_baseline(repo, out_dir, suite_results)
            baseline = {
                "suites": suite_results,
                "test_inventory": _inventory(suite_results),
            }
            _print_baseline(suite_results)
            problems = _baseline_problems(suite_results)
            if problems:
                print("Baseline FAILED; refusing to run mutants:")
                for problem in problems:
                    print(f"  - {problem}")
                return 1
        else:
            print(
                f"Reusing baseline ({len(baseline.get('test_inventory', {}))} tests) "
                f"from {out_dir / 'baseline.json'}"
            )
        baseline_suites = baseline["suites"]

        pending = [m for m in selected if m.id not in existing_ids]
        if len(pending) < len(selected):
            print(f"Resume: skipping {len(selected) - len(pending)} already recorded mutants")
        if not pending:
            print("All selected mutants already have results.")

        work_queue: queue.Queue[Sandbox] = queue.Queue()
        for sandbox in sandboxes:
            work_queue.put(sandbox)

        def run_mutant(mutation: Mutation) -> dict[str, Any]:
            sandbox = work_queue.get()
            started = time.monotonic()
            try:
                before = sandbox.backup_file(mutation.file)
                expected = sources[mutation.file]
                if before != expected:
                    raise RuntimeError(
                        f"sandbox source differs from snapshot for {mutation.file}"
                    )
                mutated = mutation.apply(expected)
                sandbox.apply_mutation(mutation.file, expected, mutated)
                try:
                    suite_results = _run_suites(
                        cfg, suites_spec, sandbox.path, timeout_scale
                    )
                finally:
                    sandbox.restore_file(mutation.file, before)
                evaluation = evaluate_results(suite_results, baseline_suites)
                duration = time.monotonic() - started
                record = {
                    "type": "mutant",
                    "id": mutation.id,
                    "file": mutation.file,
                    "line": mutation.line,
                    "column": mutation.column,
                    "category": mutation.category,
                    "operator": mutation.operator,
                    "original": mutation.original,
                    "replacement": mutation.replacement,
                    "description": mutation.description,
                    "diff": mutation_diff(mutation, expected),
                    "duration": duration,
                    "evaluated_at": utc_stamp(),
                    "suites": _compact_suites(suite_results),
                    **evaluation,
                }
                return record
            except Exception as exc:  # keep one bad mutant from stopping the run
                duration = time.monotonic() - started
                return {
                    "type": "mutant",
                    "id": mutation.id,
                    "file": mutation.file,
                    "line": mutation.line,
                    "column": mutation.column,
                    "category": mutation.category,
                    "operator": mutation.operator,
                    "original": mutation.original,
                    "replacement": mutation.replacement,
                    "description": mutation.description,
                    "duration": duration,
                    "evaluated_at": utc_stamp(),
                    "status": "error",
                    "run_statuses": {},
                    "triggered": {},
                    "passed": [],
                    "skipped": [],
                    "not_reached": [],
                    "error": f"{type(exc).__name__}: {exc}",
                    "traceback": traceback.format_exc(),
                }
            finally:
                work_queue.put(sandbox)

        done = len(existing_ids & {m.id for m in selected})
        total = done + len(pending)
        saved_ids: set[str] = set(existing_ids)
        if pending:
            with results_path.open("a", encoding="utf-8") as results_fh:
                with ThreadPoolExecutor(max_workers=workers) as executor:
                    futures = {
                        executor.submit(run_mutant, mutation): mutation
                        for mutation in pending
                    }
                    for future in as_completed(futures):
                        record = future.result()
                        results_fh.write(
                            json.dumps(record, ensure_ascii=False) + "\n"
                        )
                        results_fh.flush()
                        saved_ids.add(record["id"])
                        diff = record.get("diff")
                        if diff:
                            (patches_dir / f"{record['id']}.diff").write_text(
                                diff, encoding="utf-8"
                            )
                        done += 1
                        location = f"{record['file']}:{record['line']}"
                        triggered = record.get("triggered", {})
                        if triggered:
                            sample = next(iter(sorted(triggered)))
                            sample_msg = triggered[sample].get("message", "")
                            detail = (
                                f"triggered {len(triggered)} test(s): "
                                f"{sample.split('::')[-1]} — {sample_msg[:100]}"
                            )
                        elif record.get("run_statuses"):
                            detail = ", ".join(
                                f"{s}={st}"
                                for s, st in record["run_statuses"].items()
                            )
                            if record.get("error"):
                                detail += f" ({record['error'][:120]})"
                            for suite_result in record.get("suites", {}).values():
                                if suite_result.get("run_status") != "completed":
                                    tail = (
                                        suite_result.get("message", "")
                                        .strip()
                                        .splitlines()
                                    )
                                    if tail:
                                        detail += f" | {tail[-1][:120]}"
                                    break
                        else:
                            detail = record.get("error", "")
                        print(
                            f"[{done}/{total}] {record['status']:8s} "
                            f"{location} {record['operator']}  {detail}  "
                            f"({record['duration']:.1f}s)",
                            flush=True,
                        )

        coverage_xml = (
            Path(args.coverage_xml).resolve() if args.coverage_xml else None
        )
        selected_ids = {m.id for m in selected}
        report_path = generate_report(out_dir, coverage_xml, only_ids=selected_ids)
        all_records = [
            r for r in load_jsonl(results_path) if r.get("type") == "mutant"
        ]
        # Keep metrics scoped to the current selection when resuming.
        selected_records = [r for r in all_records if r["id"] in selected_ids]
        counts = Counter(r.get("status", "unknown") for r in selected_records)
        valid = counts.get("killed", 0) + counts.get("survived", 0)
        score = (100.0 * counts.get("killed", 0) / valid) if valid else None
        print(
            "Summary: "
            + ", ".join(
                f"{k}={counts.get(k, 0)}"
                for k in ("killed", "survived", "invalid", "timeout", "error")
            )
            + (f", score={score:.1f}%" if score is not None else "")
        )
        print(f"Report: {report_path}")
        return 0
    finally:
        if args.keep_sandbox:
            for sandbox in sandboxes:
                print(f"Sandbox kept at: {sandbox.path}")
        else:
            for sandbox in sandboxes:
                sandbox.cleanup()


def cmd_probe(args: argparse.Namespace) -> int:
    repo = _resolve_repo(args)
    cfg = load_config(repo, Path(args.config).resolve() if args.config else None)
    suites_spec = select_suites(cfg, args.suite)
    patch_path = Path(args.patch).resolve()
    if not patch_path.is_file():
        raise SystemExit(f"Patch file not found: {patch_path}")
    patch_text = patch_path.read_text(encoding="utf-8")
    patched_files = validate_patch_paths(patch_text, cfg)
    out_dir = _out_dir(args, repo)
    out_dir.mkdir(parents=True, exist_ok=True)
    sandbox = Sandbox(repo, cfg, "probe")
    try:
        baseline_suites = _run_suites(
            cfg, suites_spec, sandbox.path, args.timeout_scale
        )
        _print_baseline(baseline_suites)
        problems = _baseline_problems(baseline_suites)
        if problems:
            print("Baseline FAILED; refusing to probe:")
            for problem in problems:
                print(f"  - {problem}")
            return 1
        apply_patch(patch_text, sandbox.path)
        started = time.monotonic()
        suite_results = _run_suites(
            cfg, suites_spec, sandbox.path, args.timeout_scale
        )
        duration = time.monotonic() - started
        evaluation = evaluate_results(suite_results, baseline_suites)
        status = {
            "killed": "triggered",
            "survived": "not_triggered",
        }.get(evaluation["status"], evaluation["status"])
        result = {
            "type": "probe",
            "id": f"probe-{int(time.time())}",
            "evaluated_at": utc_stamp(),
            "patched_files": patched_files,
            "duration": duration,
            "diff": patch_text,
            **{**evaluation, "status": status},
            "suites": _compact_suites(suite_results),
        }
        (out_dir / "probe.json").write_text(
            json.dumps(result, indent=2, ensure_ascii=False) + "\n",
            encoding="utf-8",
        )
        report_path = write_probe_report(
            out_dir, baseline_suites, result, patch_text
        )
        print(f"Probe status: {status}")
        if result["triggered"]:
            for test, info in sorted(result["triggered"].items()):
                print(f"  triggered {test}: {info.get('message', '')[:200]}")
        print(
            f"  still passed: {len(result['passed'])}, "
            f"not reached: {len(result['not_reached'])}"
        )
        print(f"Report: {report_path}")
        return 0 if status in {"triggered", "not_triggered"} else 1
    finally:
        if args.keep_sandbox:
            print(f"Sandbox kept at: {sandbox.path}")
        else:
            sandbox.cleanup()


def cmd_report(args: argparse.Namespace) -> int:
    repo = _resolve_repo(args)
    out_dir = _out_dir(args, repo)
    if not (out_dir / "results.jsonl").is_file():
        raise SystemExit(f"No results found at {out_dir / 'results.jsonl'}")
    coverage_xml = Path(args.coverage_xml).resolve() if args.coverage_xml else None
    report_path = generate_report(out_dir, coverage_xml)
    print(f"Report: {report_path}")
    return 0


def _add_common_sub(parser: argparse.ArgumentParser) -> None:
    parser.add_argument(
        "--repo",
        default=argparse.SUPPRESS,
        help="Repository root (default: this repo)",
    )
    parser.add_argument(
        "--config",
        default=argparse.SUPPRESS,
        help="Config JSON (default: tools/blackbox/config.json)",
    )
    parser.add_argument(
        "--out",
        default=argparse.SUPPRESS,
        help="Output directory (default: tools/blackbox/reports)",
    )


def build_parser() -> argparse.ArgumentParser:
    parser = argparse.ArgumentParser(
        description="Black-box mutation/probe harness (never reads test sources)."
    )
    parser.add_argument(
        "--repo",
        default=str(Path(__file__).resolve().parents[2]),
        help="Repository root",
    )
    parser.add_argument("--config", default=None, help="Config JSON path")
    parser.add_argument("--out", default=None, help="Output directory")
    sub = parser.add_subparsers(dest="command", required=True)

    def add_suite_options(p: argparse.ArgumentParser) -> None:
        p.add_argument(
            "--suite",
            action="append",
            help="Suite name to run (repeatable; default: all configured suites)",
        )
        p.add_argument(
            "--timeout-scale",
            type=float,
            default=1.0,
            help="Multiply every suite timeout by this factor",
        )
        p.add_argument(
            "--keep-sandbox",
            action="store_true",
            help="Keep disposable snapshots for inspection",
        )

    baseline = sub.add_parser("baseline", help="Run suites cleanly and record inventory")
    _add_common_sub(baseline)
    add_suite_options(baseline)
    baseline.set_defaults(func=cmd_baseline)

    mutate = sub.add_parser("mutate", help="Generate and run automatic mutations")
    _add_common_sub(mutate)
    add_suite_options(mutate)
    mutate.add_argument(
        "--files",
        action="append",
        help="Target file/dir/glob inside production roots (repeatable)",
    )
    mutate.add_argument(
        "--operators",
        help="Comma-separated mutation categories (default: config)",
    )
    mutate.add_argument(
        "--max-mutants",
        type=int,
        default=None,
        help="Maximum mutants to execute; 0 means all (default: config, 50)",
    )
    mutate.add_argument("--seed", type=int, default=0, help="Sampling seed")
    mutate.add_argument(
        "--workers",
        type=int,
        default=None,
        help="Parallel sandboxes (default: config, 2)",
    )
    mutate.add_argument(
        "--resume",
        action="store_true",
        help="Reuse baseline/results and skip already recorded mutant IDs",
    )
    mutate.add_argument(
        "--list",
        action="store_true",
        help="List selected mutants without running suites",
    )
    mutate.add_argument(
        "--coverage-xml",
        help="Optional JaCoCo XML report to classify survivors",
    )
    mutate.set_defaults(func=cmd_mutate)

    probe = sub.add_parser("probe", help="Run an arbitrary production-code patch")
    _add_common_sub(probe)
    add_suite_options(probe)
    probe.add_argument("--patch", required=True, help="Unified diff to apply")
    probe.set_defaults(func=cmd_probe)

    report = sub.add_parser("report", help="Rebuild report from saved results")
    _add_common_sub(report)
    report.add_argument(
        "--coverage-xml",
        help="Optional JaCoCo XML report to classify survivors",
    )
    report.set_defaults(func=cmd_report)
    return parser


def main(argv: list[str] | None = None) -> int:
    parser = build_parser()
    args = parser.parse_args(argv)
    return int(args.func(args))


if __name__ == "__main__":
    raise SystemExit(main())

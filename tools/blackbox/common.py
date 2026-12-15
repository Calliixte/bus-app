"""Shared helpers: config, path safety, files, diffs and result evaluation."""
from __future__ import annotations

import difflib
import fnmatch
import json
import os
from pathlib import Path
import subprocess
import time
from typing import Any

from .mutators.kotlin import Mutation


def load_config(repo_root: Path, config_path: Path | None) -> dict[str, Any]:
    path = config_path or (repo_root / "tools" / "blackbox" / "config.json")
    with path.open("r", encoding="utf-8") as fh:
        cfg = json.load(fh)
    cfg["_path"] = str(path)
    return cfg


def select_suites(cfg: dict[str, Any], wanted: list[str] | None) -> dict[str, dict[str, Any]]:
    all_suites = cfg.get("suites", {})
    if not wanted:
        return all_suites
    unknown = [name for name in wanted if name not in all_suites]
    if unknown:
        raise SystemExit(
            f"Unknown suite(s): {', '.join(unknown)}. Available: {', '.join(all_suites)}"
        )
    return {name: all_suites[name] for name in all_suites if name in wanted}


def _under_any(rel: str, roots: list[str]) -> bool:
    for root in roots:
        root = root.strip("/")
        if rel == root or rel.startswith(root + "/"):
            return True
    return False


def is_forbidden(rel: str, cfg: dict[str, Any]) -> bool:
    return _under_any(rel, cfg.get("forbidden_paths", []))


def is_allowed_mutation_target(rel: str, cfg: dict[str, Any]) -> bool:
    if rel.startswith("/") or ".." in Path(rel).parts:
        return False
    if is_forbidden(rel, cfg):
        return False
    if not rel.endswith(".kt"):
        return False
    roots = cfg.get("production_roots", {}).get("kotlin", [])
    return _under_any(rel, roots)


def is_allowed_probe_path(rel: str, cfg: dict[str, Any]) -> bool:
    if rel.startswith("/") or ".." in Path(rel).parts:
        return False
    if is_forbidden(rel, cfg):
        return False
    return _under_any(rel, cfg.get("probe_roots", []))


def read_text(path: Path) -> str:
    with path.open("r", encoding="utf-8", newline="") as fh:
        return fh.read()


def write_text(path: Path, text: str) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    with path.open("w", encoding="utf-8", newline="") as fh:
        fh.write(text)


def collect_kotlin_files(
    repo_root: Path, cfg: dict[str, Any], patterns: list[str] | None
) -> list[str]:
    roots = cfg.get("production_roots", {}).get("kotlin", [])
    candidates: set[str] = set()
    if not patterns:
        for root in roots:
            base = repo_root / root
            if base.is_dir():
                for path in base.rglob("*.kt"):
                    if path.is_file():
                        rel = path.relative_to(repo_root).as_posix()
                        if is_allowed_mutation_target(rel, cfg):
                            candidates.add(rel)
    else:
        for pattern in patterns:
            normalized = pattern.replace("\\", "/")
            p = Path(normalized)
            if not p.is_absolute():
                direct = repo_root / normalized
                if direct.is_dir():
                    for path in direct.rglob("*.kt"):
                        rel = path.relative_to(repo_root).as_posix()
                        if is_allowed_mutation_target(rel, cfg):
                            candidates.add(rel)
                    continue
                if direct.is_file():
                    rel = direct.resolve().relative_to(repo_root.resolve()).as_posix()
                    if not is_allowed_mutation_target(rel, cfg):
                        raise SystemExit(f"Refusing non-production target: {pattern}")
                    candidates.add(rel)
                    continue
            # Glob expansion relative to repo root.
            matches = [
                Path(p)
                for p in __import__("glob").glob(str(repo_root / normalized), recursive=True)
            ]
            if not matches:
                # Allow short names relative to a production root,
                # e.g. `--files UpdateVersion.kt`.
                for root in roots:
                    base = repo_root / root
                    if not base.is_dir():
                        continue
                    direct = base / normalized
                    if direct.is_file() and ".." not in Path(normalized).parts:
                        matches.append(direct)
                        continue
                    if not any(ch in normalized for ch in "*?["):
                        matches.extend(base.rglob(normalized))
            if not matches:
                raise SystemExit(f"No file matches target pattern: {pattern}")
            for matched in matches:
                if not matched.is_file():
                    continue
                try:
                    rel = matched.resolve().relative_to(repo_root.resolve()).as_posix()
                except ValueError:
                    continue
                if is_allowed_mutation_target(rel, cfg):
                    candidates.add(rel)
    return sorted(candidates)


def file_diff(rel: str, before: str, after: str) -> str:
    diff = difflib.unified_diff(
        before.splitlines(keepends=True),
        after.splitlines(keepends=True),
        fromfile=f"a/{rel}",
        tofile=f"b/{rel}",
        n=3,
    )
    return "".join(diff)


def mutation_diff(mutation: Mutation, source: str) -> str:
    return file_diff(mutation.file, source, mutation.apply(source))


def utc_stamp() -> str:
    return time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime())


def git_commit(repo_root: Path) -> str | None:
    try:
        out = subprocess.run(
            ["git", "rev-parse", "HEAD"],
            cwd=repo_root,
            capture_output=True,
            text=True,
            timeout=5,
        )
        if out.returncode == 0:
            return out.stdout.strip()
    except Exception:
        pass
    return None


def validate_patch_paths(patch_text: str, cfg: dict[str, Any]) -> list[str]:
    """Extract touched paths and refuse any test/forbidden path."""
    touched: set[str] = set()
    for line in patch_text.splitlines():
        if not line.startswith(("--- ", "+++ ")):
            continue
        raw = line[4:].strip()
        if raw.startswith('"') and raw.endswith('"'):
            raw = raw[1:-1]
        raw = raw.split("\t", 1)[0]
        if raw == "/dev/null":
            continue
        if raw.startswith(("a/", "b/")):
            raw = raw[2:]
        touched.add(raw)
    if not touched:
        raise SystemExit("Patch has no file headers")
    bad = [p for p in sorted(touched) if not is_allowed_probe_path(p, cfg)]
    if bad:
        raise SystemExit(
            "Refusing patch: paths outside production probe roots or under tests: "
            + ", ".join(bad)
        )
    return sorted(touched)


def apply_patch(patch_text: str, sandbox: Path) -> None:
    proc = subprocess.run(
        ["git", "apply", "--whitespace=nowarn", "--unsafe-paths", "-"],
        cwd=sandbox,
        input=patch_text,
        text=True,
        capture_output=True,
    )
    if proc.returncode != 0:
        raise SystemExit(f"Failed to apply patch in sandbox:\n{proc.stderr.strip()}")


def is_ignored_rel(rel: str, patterns: list[str]) -> bool:
    rel = rel.strip("/")
    for pattern in patterns:
        pat = pattern.strip("/")
        if fnmatch.fnmatch(rel, pat) or rel == pat or rel.startswith(pat + "/"):
            return True
        if "/" not in pat and pat in rel.split("/"):
            return True
    return False


def evaluate_results(
    suite_results: dict[str, dict[str, Any]],
    baseline_suites: dict[str, dict[str, Any]],
) -> dict[str, Any]:
    """Compare one run against baseline and classify triggered/not reached."""
    triggered: dict[str, dict[str, str]] = {}
    passed: list[str] = []
    skipped: list[str] = []
    not_reached: list[str] = []
    for suite, result in suite_results.items():
        observed = result.get("tests", {})
        for tid, detail in observed.items():
            key = f"{suite}::{tid}"
            status = detail.get("status")
            if status == "failed":
                triggered[key] = {
                    "message": detail.get("message", ""),
                    "details": detail.get("details", ""),
                }
            elif status == "passed":
                passed.append(key)
            elif status == "skipped":
                skipped.append(key)
        baseline_tests = baseline_suites.get(suite, {}).get("tests", {})
        for tid in baseline_tests:
            if tid not in observed:
                not_reached.append(f"{suite}::{tid}")

    run_statuses = {s: r.get("run_status") for s, r in suite_results.items()}
    incomplete = {
        s: st for s, st in run_statuses.items() if st != "completed"
    }
    if any(st in {"compile_error", "build_error"} for st in incomplete.values()):
        status = "invalid"
    elif incomplete:
        status = "timeout"
    elif triggered:
        status = "killed"
    else:
        status = "survived"
    return {
        "status": status,
        "run_statuses": run_statuses,
        "triggered": triggered,
        "passed": sorted(passed),
        "skipped": sorted(skipped),
        "not_reached": sorted(not_reached),
    }

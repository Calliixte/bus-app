"""Gradle/JUnit runner: invokes Gradle, parses JUnit XML reports only."""
from __future__ import annotations

import re
import subprocess
import time
from pathlib import Path
from typing import Any
import xml.etree.ElementTree as ET


def _tail(text: str, limit: int = 4000) -> str:
    text = text.strip()
    if len(text) <= limit:
        return text
    return text[-limit:]


def _compile_error(output: str) -> bool:
    patterns = [
        r"(?m)^e: ",
        r"compilation error",
        r"compiledebugkotlin.*failed",
        r"compile.*kotlin.*failed",
        r"unresolved reference",
        r"kotlin compilation",
    ]
    lower = output.lower()
    return any(re.search(pat, lower) for pat in patterns)


def _parse_xml(paths: list[Path]) -> dict[str, dict[str, str]]:
    tests: dict[str, dict[str, str]] = {}
    for xml_path in paths:
        try:
            root = ET.parse(xml_path).getroot()
        except ET.ParseError:
            continue
        for case in root.iter("testcase"):
            classname = case.get("classname") or case.get("class") or ""
            name = case.get("name") or "?"
            tid = f"{classname}::{name}" if classname else name
            failure = case.find("failure")
            error = case.find("error")
            skipped = case.find("skipped")
            if failure is not None or error is not None:
                node = failure if failure is not None else error
                message = (node.get("message") or "").strip()
                details = (node.text or "").strip()
                if not message:
                    message = details.splitlines()[0] if details else "test failed"
                tests[tid] = {
                    "status": "failed",
                    "message": message[:600],
                    "details": _tail(details),
                    "kind": "failure" if failure is not None else "error",
                }
            elif skipped is not None:
                tests[tid] = {"status": "skipped", "message": "", "details": ""}
            else:
                tests[tid] = {"status": "passed", "message": "", "details": ""}
    return tests


def run(name: str, spec: dict[str, Any], sandbox: Path, timeout_scale: float = 1.0) -> dict[str, Any]:
    cwd = sandbox / spec.get("cwd", ".")
    command = list(spec["command"])
    timeout = float(spec.get("timeout", 600)) * timeout_scale
    results_glob = spec.get("results_glob", "")
    if results_glob:
        for old in cwd.glob(results_glob):
            try:
                old.unlink()
            except OSError:
                pass
    start = time.monotonic()
    timed_out = False
    returncode: int | None = None
    output = ""
    try:
        proc = subprocess.run(
            command,
            cwd=cwd,
            stdout=subprocess.PIPE,
            stderr=subprocess.STDOUT,
            text=True,
            errors="replace",
            timeout=timeout,
        )
        returncode = proc.returncode
        output = proc.stdout or ""
    except subprocess.TimeoutExpired as exc:
        timed_out = True
        raw = exc.stdout or ""
        if isinstance(raw, bytes):
            raw = raw.decode("utf-8", errors="replace")
        output = raw
        output += f"\nTimed out after {timeout:.0f}s"
    except OSError as exc:
        duration = time.monotonic() - start
        return {
            "suite": name,
            "kind": "gradle-junit",
            "run_status": "build_error",
            "returncode": None,
            "duration": duration,
            "tests": {},
            "message": f"Could not run command: {exc}",
            "output_tail": "",
        }
    duration = time.monotonic() - start
    xml_paths = sorted(cwd.glob(results_glob)) if results_glob else []
    tests = _parse_xml(xml_paths)
    failed_count = sum(1 for t in tests.values() if t["status"] == "failed")

    if timed_out:
        status = "timeout"
        message = f"Timed out after {timeout:.0f}s"
    elif returncode == 0:
        if tests:
            status = "completed"
            message = ""
        else:
            status = "build_error"
            message = "Command succeeded but produced no test reports"
    elif failed_count > 0:
        status = "completed"
        message = ""
    else:
        status = "compile_error" if _compile_error(output) else "build_error"
        message = _tail(output, 1200)

    return {
        "suite": name,
        "kind": "gradle-junit",
        "run_status": status,
        "returncode": returncode,
        "duration": duration,
        "tests": tests,
        "message": message,
        "output_tail": _tail(output) if status != "completed" else "",
    }

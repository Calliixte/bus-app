"""Suite adapters. Each adapter only runs commands and reads machine reports."""
from __future__ import annotations

from pathlib import Path
from typing import Any

from . import gradle_junit, python_script


ADAPTERS = {
    "gradle-junit": gradle_junit.run,
    "python-script": python_script.run,
}


def run_suite(
    name: str,
    spec: dict[str, Any],
    sandbox: Path,
    timeout_scale: float = 1.0,
) -> dict[str, Any]:
    kind = spec.get("kind")
    if kind not in ADAPTERS:
        return {
            "suite": name,
            "kind": kind,
            "run_status": "build_error",
            "returncode": None,
            "duration": 0.0,
            "tests": {},
            "message": f"Unsupported suite kind: {kind!r}",
            "output_tail": "",
        }
    return ADAPTERS[kind](name, spec, sandbox, timeout_scale)

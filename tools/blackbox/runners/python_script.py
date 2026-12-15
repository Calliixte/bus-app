"""Black-box adapter for a plain script (single pass/fail oracle).

The script is executed as a subprocess; its source is never inspected.
"""
from __future__ import annotations

import subprocess
import time
from pathlib import Path
from typing import Any


def _tail(text: str, limit: int = 4000) -> str:
    text = text.strip()
    if len(text) <= limit:
        return text
    return text[-limit:]


def run(name: str, spec: dict[str, Any], sandbox: Path, timeout_scale: float = 1.0) -> dict[str, Any]:
    cwd = sandbox / spec.get("cwd", ".")
    command = list(spec["command"])
    timeout = float(spec.get("timeout", 120)) * timeout_scale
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
        output = raw + f"\nTimed out after {timeout:.0f}s"
    except OSError as exc:
        return {
            "suite": name,
            "kind": "python-script",
            "run_status": "build_error",
            "returncode": None,
            "duration": time.monotonic() - start,
            "tests": {},
            "message": f"Could not run command: {exc}",
            "output_tail": "",
        }
    duration = time.monotonic() - start
    if timed_out:
        return {
            "suite": name,
            "kind": "python-script",
            "run_status": "timeout",
            "returncode": returncode,
            "duration": duration,
            "tests": {},
            "message": f"Timed out after {timeout:.0f}s",
            "output_tail": _tail(output),
        }
    lines = [line.strip() for line in output.splitlines() if line.strip()]
    message = lines[-1] if lines else f"exit code {returncode}"
    detail = _tail(output)
    if returncode == 0:
        test = {"status": "passed", "message": "", "details": ""}
    else:
        test = {
            "status": "failed",
            "message": message[:600],
            "details": detail,
            "kind": "failure",
        }
    return {
        "suite": name,
        "kind": "python-script",
        "run_status": "completed",
        "returncode": returncode,
        "duration": duration,
        "tests": {name: test},
        "message": "" if returncode == 0 else message[:600],
        "output_tail": detail if returncode != 0 else "",
    }

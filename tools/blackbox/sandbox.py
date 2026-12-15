"""Disposable repo snapshots so mutations never touch the working tree."""
from __future__ import annotations

import os
from pathlib import Path
import shutil
import tempfile

from .common import is_ignored_rel, read_text, write_text


class Sandbox:
    def __init__(self, repo_root: Path, cfg: dict, label: str = "worker"):
        self.repo_root = repo_root
        self.cfg = cfg
        self.label = label
        self.path = self._create()

    def _create(self) -> Path:
        base = Path("/tmp/opencode")
        if not base.is_dir():
            base = Path(tempfile.gettempdir())
        base.mkdir(parents=True, exist_ok=True)
        target = Path(tempfile.mkdtemp(prefix="blackbox-", dir=base))
        ignore_patterns = self.cfg.get("sandbox_ignore", [])

        def ignore(dirpath: str, names: list[str]) -> set[str]:
            rel_dir = Path(dirpath).resolve().relative_to(self.repo_root.resolve())
            ignored: set[str] = set()
            for name in names:
                rel = (rel_dir / name).as_posix()
                if is_ignored_rel(rel, ignore_patterns):
                    ignored.add(name)
            return ignored

        def copy() -> None:
            shutil.copytree(
                self.repo_root,
                target,
                dirs_exist_ok=True,
                ignore=ignore,
                symlinks=False,
            )

        copy()
        return target

    def cleanup(self) -> None:
        shutil.rmtree(self.path, ignore_errors=True)

    def backup_file(self, rel: str) -> str:
        return read_text(self.path / rel)

    def restore_file(self, rel: str, original: str) -> None:
        write_text(self.path / rel, original)

    def apply_mutation(self, rel: str, original: str, mutated: str) -> None:
        write_text(self.path / rel, mutated)

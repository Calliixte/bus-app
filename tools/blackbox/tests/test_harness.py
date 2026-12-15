"""Self-tests for the black-box harness (fixtures only, never app tests)."""
from __future__ import annotations

import json
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest

REPO_ROOT = Path(__file__).resolve().parents[3]
sys.path.insert(0, str(REPO_ROOT))

from tools.blackbox.common import (  # noqa: E402
    evaluate_results,
    validate_patch_paths,
)
from tools.blackbox.mutators.kotlin import generate_mutations, lex  # noqa: E402
from tools.blackbox.report import parse_jacoco_xml  # noqa: E402
from tools.blackbox.runners import gradle_junit  # noqa: E402

RUN_PY = REPO_ROOT / "tools" / "blackbox" / "run.py"


class KotlinMutatorTest(unittest.TestCase):
    def test_ignores_comments_and_templates(self) -> None:
        source = (
            "fun f(a: Int): Boolean {\n"
            "    // a < 3 && true\n"
            "    /* a > 2 */ val s = \"a < b ${a + 1}\"\n"
            "    if (a >= 10 && a != 4) return true\n"
            "    return false\n"
            "}\n"
        )
        tokens = lex(source)
        self.assertTrue(any(t.kind == "string" for t in tokens))
        self.assertEqual(
            [t.text for t in tokens if t.kind == "op" and t.text in {"<", ">"}], []
        )
        mutations = generate_mutations(source, "app/F.kt")
        originals = {m.original for m in mutations}
        self.assertNotIn("<", originals)
        self.assertNotIn("+", originals)  # inside string template
        self.assertIn(">=", originals)
        self.assertIn("&&", originals)
        self.assertIn("10", originals)
        self.assertIn("true", originals)
        self.assertFalse(any(m.original == '"a < b ${a + 1}"' for m in mutations))

    def test_simple_string_and_template_with_nested_string(self) -> None:
        source = 'val s = "a ${foo("x")} b"\nval plain = "hello"\nval ok = 1 == 2\n'
        tokens = lex(source)
        string_tokens = [t for t in tokens if t.kind == "string"]
        self.assertEqual(len(string_tokens), 2)
        self.assertEqual(string_tokens[0].text, '"a ${foo("x")} b"')
        self.assertEqual(string_tokens[1].text, '"hello"')
        mutations = generate_mutations(source, "app/F.kt", ["string"])
        self.assertEqual(len(mutations), 1)
        self.assertEqual(mutations[0].original, '"hello"')

    def test_apply_and_offsets(self) -> None:
        source = "fun f(x: Int) = x > 3\n"
        mutations = generate_mutations(source, "app/F.kt", ["boundary"])
        self.assertEqual(len(mutations), 1)
        mutant = mutations[0]
        self.assertEqual(mutant.apply(source), "fun f(x: Int) = x >= 3\n")
        self.assertEqual(mutant.line, 1)
        self.assertEqual(mutant.column, 19)

    def test_number_variants(self) -> None:
        source = "val a = 0xFF\nval b = 1_000L\n"
        mutations = generate_mutations(source, "app/F.kt", ["number"])
        replacements = {(m.line, m.replacement) for m in mutations}
        self.assertIn((1, "0x100"), replacements)
        self.assertIn((1, "0xfe"), replacements)
        self.assertIn((2, "1001L"), replacements)
        self.assertIn((2, "999L"), replacements)


class AdapterTest(unittest.TestCase):
    def test_evaluate_not_reached_and_invalid(self) -> None:
        baseline = {
            "s": {
                "tests": {
                    "A": {"status": "passed"},
                    "B": {"status": "passed"},
                }
            }
        }
        result = {
            "s": {
                "run_status": "completed",
                "tests": {"A": {"status": "failed", "message": "boom"}},
            }
        }
        evaluation = evaluate_results(result, baseline)
        self.assertEqual(evaluation["status"], "killed")
        self.assertIn("s::A", evaluation["triggered"])
        self.assertIn("s::B", evaluation["not_reached"])
        self.assertNotIn("s::B", evaluation["passed"])
        invalid = evaluate_results(
            {"s": {"run_status": "compile_error", "tests": {}}}, baseline
        )
        self.assertEqual(invalid["status"], "invalid")

    def test_junit_runner_parses_failures_and_compile_errors(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            sandbox = Path(tmp)
            script = sandbox / "emit.py"
            script.write_text(
                "from pathlib import Path\n"
                "import sys\n"
                "mode = sys.argv[1]\n"
                "if mode == 'compile':\n"
                "    print('e: file://Foo.kt:1:1: error: Compilation error')\n"
                "    sys.exit(1)\n"
                "Path('out').mkdir(exist_ok=True)\n"
                "status = 'failure' if mode == 'fail' else 'passed'\n"
                "failure = '<failure message=\"expected 1 but was 2\">trace line</failure>' if mode == 'fail' else ''\n"
                "Path('out/TEST-X.xml').write_text(\n"
                "    '<testsuite name=\"X\"><testcase classname=\"X\" name=\"ok\"/>'\n"
                "    '<testcase classname=\"X\" name=\"bad\">' + failure + '</testcase></testsuite>')\n",
                encoding="utf-8",
            )
            spec = {
                "kind": "gradle-junit",
                "cwd": ".",
                "command": [sys.executable, "emit.py", "fail"],
                "results_glob": "out/TEST-*.xml",
                "timeout": 20,
            }
            # Also check results_glob is resolved relative to suite cwd.
            nested = sandbox / "sub"
            nested.mkdir()
            (nested / "emit.py").write_text(script.read_text(encoding="utf-8"), encoding="utf-8")
            nested_spec = {
                "kind": "gradle-junit",
                "cwd": "sub",
                "command": [sys.executable, "emit.py", "fail"],
                "results_glob": "out/TEST-*.xml",
                "timeout": 20,
            }
            nested_result = gradle_junit.run("nested", nested_spec, sandbox)
            self.assertEqual(nested_result["run_status"], "completed")
            self.assertEqual(nested_result["tests"]["X::bad"]["status"], "failed")
            result = gradle_junit.run("fake", spec, sandbox)
            self.assertEqual(result["run_status"], "completed")
            self.assertEqual(result["tests"]["X::ok"]["status"], "passed")
            self.assertEqual(result["tests"]["X::bad"]["status"], "failed")
            self.assertIn("expected 1 but was 2", result["tests"]["X::bad"]["message"])

            spec["command"] = [sys.executable, "emit.py", "compile"]
            result = gradle_junit.run("fake", spec, sandbox)
            self.assertEqual(result["run_status"], "compile_error")
            self.assertEqual(result["tests"], {})

    def test_patch_path_validation(self) -> None:
        cfg = {
            "probe_roots": ["android/app/src/main", "src"],
            "forbidden_paths": ["android/app/src/test", "android/tests"],
        }
        good = "--- a/src/x.kt\n+++ b/src/x.kt\n@@ -1 +1 @@\n-a\n+b\n"
        self.assertEqual(validate_patch_paths(good, cfg), ["src/x.kt"])
        bad = "--- a/android/app/src/test/X.kt\n+++ b/android/app/src/test/X.kt\n"
        with self.assertRaises(SystemExit):
            validate_patch_paths(bad, cfg)

    def test_jacoco_parser(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp) / "jacoco.xml"
            path.write_text(
                '<report><package name="p"><sourcefile name="F.kt">'
                '<line nr="3" mi="0" ci="4" mb="0" cb="2"/>'
                '<line nr="4" mi="3" ci="0" mb="0" cb="0"/>'
                "</sourcefile></package></report>",
                encoding="utf-8",
            )
            cov = parse_jacoco_xml(path)
            self.assertIn(3, cov["F.kt"]["covered"])
            self.assertIn(4, cov["F.kt"]["executable"])
            self.assertNotIn(4, cov["F.kt"]["covered"])


class EndToEndFixtureTest(unittest.TestCase):
    def _fixture(self, root: Path) -> None:
        (root / "app").mkdir()
        (root / "tests").mkdir()
        (root / "app" / "Math.kt").write_text(
            "fun double(x: Int): Int {\n"
            "    val unused = 5\n"
            "    if (x > 10) return 1\n"
            "    return 2\n"
            "}\n",
            encoding="utf-8",
        )
        (root / "oracle.py").write_text(
            "from pathlib import Path\n"
            "src = Path('app/Math.kt').read_text()\n"
            "if 'if (x > 10) return 1' not in src:\n"
            "    raise AssertionError('threshold branch changed')\n"
            "if 'return 2' not in src:\n"
            "    raise AssertionError('fallback changed')\n",
            encoding="utf-8",
        )
        cfg = {
            "production_roots": {"kotlin": ["app"]},
            "probe_roots": ["app"],
            "forbidden_paths": ["tests"],
            "sandbox_ignore": [],
            "suites": {
                "oracle": {
                    "kind": "python-script",
                    "cwd": ".",
                    "command": [sys.executable, "oracle.py"],
                    "timeout": 30,
                }
            },
            "mutation": {
                "operators": ["boundary", "number"],
                "default_max_mutants": 0,
                "workers": 2,
            },
        }
        (root / "config.json").write_text(json.dumps(cfg), encoding="utf-8")

    def _run(self, root: Path, out: Path, *args: str) -> subprocess.CompletedProcess:
        return subprocess.run(
            [
                sys.executable,
                str(RUN_PY),
                "--repo",
                str(root),
                "--config",
                str(root / "config.json"),
                "--out",
                str(out),
                *args,
            ],
            capture_output=True,
            text=True,
            timeout=120,
        )

    def test_mutate_probe_and_report(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp) / "repo"
            root.mkdir()
            self._fixture(root)
            out = Path(tmp) / "out"
            proc = self._run(root, out, "mutate", "--max-mutants", "0")
            self.assertEqual(proc.returncode, 0, proc.stderr + proc.stdout)
            records = [
                json.loads(line)
                for line in (out / "results.jsonl").read_text().splitlines()
                if line
            ]
            statuses = [r["status"] for r in records]
            self.assertGreaterEqual(statuses.count("killed"), 5)
            self.assertEqual(statuses.count("survived"), 2)
            survived = [r for r in records if r["status"] == "survived"]
            self.assertTrue(all(r["line"] == 2 for r in survived))
            killed = [r for r in records if r["status"] == "killed"]
            self.assertTrue(all("oracle::oracle" in r["triggered"] for r in killed))
            self.assertTrue(
                any("threshold branch changed" in v["message"] for r in killed for v in r["triggered"].values())
            )
            report = (out / "report.md").read_text(encoding="utf-8")
            self.assertIn("Trigger matrix", report)
            self.assertIn("cases not covered", report)
            self.assertIn("Literal/constant value is not asserted", report)

            # Resume should skip all selected mutants and keep results.
            proc = self._run(root, out, "mutate", "--max-mutants", "0", "--resume")
            self.assertEqual(proc.returncode, 0, proc.stderr + proc.stdout)
            self.assertIn("skipping", proc.stdout)

            # Probe a production patch that triggers the oracle.
            patch = Path(tmp) / "change.patch"
            patch.write_text(
                "--- a/app/Math.kt\n"
                "+++ b/app/Math.kt\n"
                "@@ -1,5 +1,5 @@\n"
                " fun double(x: Int): Int {\n"
                "     val unused = 5\n"
                "-    if (x > 10) return 1\n"
                "+    if (x > 11) return 1\n"
                "     return 2\n"
                " }\n",
                encoding="utf-8",
            )
            proc = self._run(root, out, "probe", "--patch", str(patch))
            self.assertEqual(proc.returncode, 0, proc.stderr + proc.stdout)
            self.assertIn("Probe status: triggered", proc.stdout)
            probe = json.loads((out / "probe.json").read_text())
            self.assertEqual(probe["status"], "triggered")
            self.assertIn("oracle::oracle", probe["triggered"])

            # Probe a test-only patch must be refused.
            bad_patch = Path(tmp) / "bad.patch"
            bad_patch.write_text(
                "--- a/tests/test_x.py\n+++ b/tests/test_x.py\n@@ -1 +1 @@\n-a\n+b\n",
                encoding="utf-8",
            )
            proc = self._run(root, out, "probe", "--patch", str(bad_patch))
            self.assertNotEqual(proc.returncode, 0)
            self.assertIn("Refusing patch", proc.stderr + proc.stdout)


if __name__ == "__main__":
    unittest.main()

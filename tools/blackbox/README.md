# Black-box mutation / probe harness

Deliberately perturbs production code, runs the existing test suites unchanged,
and reports which tests react, which stay green, why, and where behaviour is
uncovered — **without reading test sources**.

The tool only reads:

- production files under the configured roots (`android/app/src/main` by default),
- test **reports** (Gradle JUnit XML) and command stdout/stderr,
- optional runtime coverage XML.

It refuses paths under test directories, runs everything in disposable
snapshots under `/tmp/opencode`, and never edits the working tree.

## Commands

```bash
# Check that suites are green and record the baseline test inventory.
python3 tools/blackbox/run.py baseline

# Run a chosen subset only (useful without Android SDK/JDK 17).
python3 tools/blackbox/run.py baseline --suite widget-metadata

# Generate and execute mutants (default limit: 50, deterministic sampling).
python3 tools/blackbox/run.py mutate --files UpdateVersion.kt --max-mutants 50

# All mutants in a file / all production files (0 = no limit).
python3 tools/blackbox/run.py mutate --files UpdateVersion.kt --max-mutants 0
python3 tools/blackbox/run.py mutate --max-mutants 0 --workers 4

# Probe an arbitrary production-only patch.
python3 tools/blackbox/run.py probe --patch /path/to/change.patch

# Rebuild report after adding an optional JaCoCo XML coverage report.
python3 tools/blackbox/run.py report --coverage-xml app/build/reports/jacoco/.../jacoco.xml

# Resume an interrupted long run.
python3 tools/blackbox/run.py mutate --resume
```

Outputs go to `tools/blackbox/reports/` (gitignored):

- `report.md` — trigger matrix, per-test kill counts, trigger reasons, survivor
  catalogue with missing-case hypotheses and optional coverage classification.
- `results.jsonl` — full machine-readable records (including failures/details).
- `patches/<id>.diff` — exact production patch applied for each mutant.
- `baseline.json` — discovered test inventory and baseline suite results.
- `probe-report.md` / `probe.json` — results of a manual patch probe.

## Suites

Configured in `config.json`:

- `android-jvm`: `./gradlew testDebugUnitTest`, parsed from JUnit XML.
- `widget-metadata`: `python3 android/tests/test_widget_metadata.py`, treated as
  one black-box oracle (exit code + output).

The Android suite needs JDK 17 and the Android SDK (as CI installs); the Python
suite works locally without them. It reuses a persistent Gradle daemon per run
so mutants after the first incremental compile are fast (a few seconds); the
default is one worker to fit modest RAM. You can stop the daemon afterwards with
`cd android && ./gradlew --stop`.

## Mutation categories

Kotlin integer/string/boolean literals, comparison boundaries, equality,
boolean logic, prefix `!` removal, and arithmetic operators. Comments, chars
and strings are lexed out so code inside them is never touched. Generated
mutants that fail compilation are reported as `invalid`, not as killed.

## Limits

- Mutations are generated from production source only; test names are learned
  from JUnit XML or treated as the suite's single oracle.
- The static Python check gives one pass/fail bit, so it can say that suite
  reacted but not which internal check; its output is preserved as the reason.
- JaCoCo classification is optional; without a coverage XML the report marks
  survivors as `unknown (no coverage report)`.
- Equivalent mutants still require manual review of production code.

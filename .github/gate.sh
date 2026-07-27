#!/bin/bash
#
# Step C of the CI gate — the TEST gate.
#
# Wired in the workflow with `if: always()` so it evaluates the test results
# even when the scan step already failed the job on a red quality gate (and
# vice-versa). Fails on any real surefire/failsafe failure or error. Flaky tests
# that passed on retry are recorded as <flakyFailure> with failures="0"/
# errors="0", so they do NOT trip this gate.
#
set -uo pipefail

if $SKIP_TESTS; then
  echo "~> SKIP_TESTS=true — nothing to gate."
  exit 0
fi

.github/github-tools/mvn.test.report.generate || true

FAILED_REPORTS=$(find . -type f \( -path '*/surefire-reports/*.xml' -o -path '*/failsafe-reports/*.xml' \) -print0 2>/dev/null \
  | xargs -0 -r grep -lE 'failures="[1-9][0-9]*"|errors="[1-9][0-9]*"' 2>/dev/null)

if [ -n "$FAILED_REPORTS" ]; then
  echo "::error::Test failures/errors detected — failing the pipeline (the Sonar scan was still submitted). Offending reports:"
  echo "$FAILED_REPORTS" | sed 's/^/  - /'
  exit 1
fi

# Presence guard: a -fae compile-skip produces NO xml for the skipped modules,
# which would otherwise look like "no failures". Require at least one report.
REPORT_COUNT=$(find . -type f \( -path '*/surefire-reports/*.xml' -o -path '*/failsafe-reports/*.xml' \) 2>/dev/null | wc -l)
if [ "$REPORT_COUNT" -eq 0 ]; then
  echo "::error::No surefire/failsafe reports found — tests did not run (possible compile failure). Failing the gate."
  exit 1
fi

echo "All tests passed ($REPORT_COUNT report files scanned) and the Sonar scan was submitted."
exit 0

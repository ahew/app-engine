#!/bin/bash
#
# Step B of the CI gate — submit the SonarCloud analysis and BLOCK on the
# quality gate of the Compute Engine task THIS run creates.
#
# Wired in the workflow with `if: always()` so a failed test/build step can
# never prevent the scan (requirement: always update Sonar regardless of test
# results). `sonar.qualitygate.wait=true` ties the pass/fail decision to this
# run's ceTaskId (recorded in target/sonar/report-task.txt), so:
#   - a red quality gate exits non-zero -> the job fails;
#   - the decision can never be satisfied by a stale server-side analysis.
# The report-task.txt presence check closes the "scan silently didn't run" hole.
#
set -euo pipefail

if $SKIP_SCANS; then
  echo "~> SKIP_SCANS=true — skipping Sonar scan."
  exit 0
fi

# Make this step self-sufficient when Step A was skipped (SKIP_TESTS) and the
# poms were not version-set yet. Harmless (and quiet) when already set.
mvn versions:set -DnewVersion="$ARTIFACT_VERSION" -q || true

mvn -B org.sonarsource.scanner.maven:sonar-maven-plugin:5.0.0.4389:sonar \
  -Dsonar.verbose=true \
  -Dsonar.qualitygate.wait=true \
  -Dsonar.qualitygate.timeout=600 \
  ${SONAR_PROJECT_KEY:+-Dsonar.projectKey="$SONAR_PROJECT_KEY"} \
  ${SONAR_ORG:+-Dsonar.organization="$SONAR_ORG"} \
;

# Stale-analysis guard: prove the gate decision was bound to a fresh CE task
# produced by THIS run. No report-task.txt => the scan did not actually run,
# so we must NOT treat the (absent) gate as passed.
RT=$(find . -path '*/target/sonar/report-task.txt' 2>/dev/null | head -n1)
if [ -z "$RT" ]; then
  echo "::error::No report-task.txt produced — the scan did not run; refusing to treat the quality gate as passed (stale-analysis guard)."
  exit 1
fi
echo "~> Quality gate evaluated for this run's analysis:"
grep -E 'ceTaskId|dashboardUrl' "$RT" | sed 's/^/    /'

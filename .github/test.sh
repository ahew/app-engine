#!/bin/bash
#
# Step A of the CI gate — run the reactor tests and produce coverage.
#
# This step NEVER aborts on a test failure (-fae + -Dmaven.test.failure.ignore=true):
# the whole reactor is exercised so (a) the scan step always has something to
# analyse and (b) the gate step can evaluate every module's reports. A non-zero
# exit here therefore means a BUILD error (compile / plugin / dependency), which
# legitimately fails the job. Test failures are caught later by .github/gate.sh.
#
set -euo pipefail

# --- keep the reactor version consistent with the build job ---
PARENT_VERSION=$(mvn help:evaluate -Dexpression=project.parent.version -q -DforceStdout)
if [[ "$PARENT_VERSION" == *"-PR"* ]]; then
  echo "~> Parent PR version detected ($PARENT_VERSION), purging parent dependency cache"
  mvn dependency:purge-local-repository \
    -DmanualInclude=org.entando:entando-maven-root \
    -DreResolve=false \
    -DactTransitively=false
fi

mvn versions:set -DnewVersion="$ARTIFACT_VERSION"

if $SKIP_TESTS; then
  echo "~> SKIP_TESTS=true — skipping test execution."
  exit 0
fi

# -fae: fail at end (keep exercising the reactor after a failing module).
# -Dmaven.test.failure.ignore=true: a failing/flaky test must not stop the build,
# so the scan step (run with if: always()) always executes and SonarCloud
# re-analyses on every commit. The test gate is re-enforced by .github/gate.sh.
mvn -B -fae -Dmaven.test.failure.ignore=true \
  -Ppre-deployment-verification \
  org.jacoco:jacoco-maven-plugin:prepare-agent \
  verify \
  org.jacoco:jacoco-maven-plugin:report

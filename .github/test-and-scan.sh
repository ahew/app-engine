#!/bin/bash

OPT1="" OPT2=""
if ! $SKIP_TESTS; then
  # ~ TEST setup
  OPT1+="-Ppre-deployment-verification"
  #OPT1+=" -Dsurefire.skipAfterFailure=false"
  #OPT1+=" -Dmaven.test.failure.ignore=false"

  # ~ COVERAGE setup
  OPT2+="org.jacoco:jacoco-maven-plugin:prepare-agent"
  OPT2+=" org.jacoco:jacoco-maven-plugin:report"
fi

OPT3=""
if ! $SKIP_SCANS; then
  # ~ SCAN setup
  OPT3+=" org.sonarsource.scanner.maven:sonar-maven-plugin:5.0.0.4389:sonar"
  OPT3+=" -Dsonar.verbose=true"
else
  SONAR_PROJECT_KEY=""
  SONAR_ORG=""
fi

# Check if parent has PR version and purge if needed
PARENT_VERSION=$(mvn help:evaluate -Dexpression=project.parent.version -q -DforceStdout)
if [[ "$PARENT_VERSION" == *"-PR"* ]]; then
  echo "~> Parent PR version detected ($PARENT_VERSION), purging parent dependency cache"
  mvn dependency:purge-local-repository \
    -DmanualInclude=org.entando:entando-maven-root \
    -DreResolve=false \
    -DactTransitively=false
fi

# ~ version set
mvn versions:set -DnewVersion="$ARTIFACT_VERSION"

_mvn_verify() {
  if $VERBOSE; then
    echo "~> Running mvn verify with options: $*"
  fi

  # -fae + -Dmaven.test.failure.ignore=true: run the whole reactor and do NOT abort on a test
  # failure, so the appended sonar:sonar goal always executes and SonarCloud re-analyzes on every
  # commit (otherwise a single failing/flaky test stops the build before the scan runs).
  mvn -B -fae -Dmaven.test.failure.ignore=true verify "$@"
}

_mvn_verify $OPT1 $OPT2 $OPT3 \
  ${SONAR_PROJECT_KEY:+-Dsonar.projectKey="$SONAR_PROJECT_KEY"} \
  ${SONAR_ORG:+-Dsonar.organization="$SONAR_ORG"} \
;

RV="$?"
.github/github-tools/mvn.test.report.generate

# ---------------------------------------------------------------------------
# Pipeline gate (kept SEPARATE from the scan).
#
# The mvn run above uses -Dmaven.test.failure.ignore=true so a failing/flaky
# test can never stop the reactor before sonar:sonar -> the scan is ALWAYS
# submitted on every push. We therefore re-enforce the test gate here:
#   (a) a non-zero mvn exit = a NON-test failure (compilation, sonar, plugin) -> fail;
#   (b) otherwise scan the surefire/failsafe XML reports and fail on any real
#       failure/error. Flaky tests that passed on retry are recorded as
#       <flakyFailure> with failures="0"/errors="0", so they do NOT trip this.
# ---------------------------------------------------------------------------
if [ "$RV" -ne 0 ]; then
  echo "::error::Maven build failed (exit code $RV) — see the log above."
  exit "$RV"
fi

FAILED_REPORTS=$(find . -type f \( -path '*/surefire-reports/*.xml' -o -path '*/failsafe-reports/*.xml' \) -print0 2>/dev/null \
  | xargs -0 -r grep -lE 'failures="[1-9][0-9]*"|errors="[1-9][0-9]*"' 2>/dev/null)

if [ -n "$FAILED_REPORTS" ]; then
  echo "::error::Test failures/errors detected — failing the pipeline (the Sonar scan was still submitted). Offending reports:"
  echo "$FAILED_REPORTS" | sed 's/^/  - /'
  exit 1
fi

echo "All tests passed and the Sonar scan was submitted."
exit 0

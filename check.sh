#!/usr/bin/env bash
# The same gate CI runs: build, unit tests, ktlint and Android lint.
set -euo pipefail
cd "$(dirname "$0")"
exec ./gradlew assembleDebug testDebugUnitTest ktlintCheck lintDebug "$@"

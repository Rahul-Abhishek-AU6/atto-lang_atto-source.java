#!/usr/bin/env bash
set -euo pipefail
test "$(git hash-object --no-filters tests/fixtures/time-index-guest-v1/kernels.atto)" = "6bd600838bff940ea5dd56edfeba5103ab47e637"
test "$(git hash-object --no-filters tests/fixtures/time-index-guest-v1/main-suffix.atto)" = "284f60205de56dcb7637caf8befdc3641ce513fd"
mvn -B -ntp -Dtest=AttoTimeIndexScalarGuestTest -DfailIfNoTests=true test
echo 'ATTO_TIME_INDEX_GUEST_PASS cases=32 backend=java-jvm'

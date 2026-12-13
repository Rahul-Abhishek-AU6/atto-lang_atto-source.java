#!/usr/bin/env bash
# Re-execute a known guest assertion failure. Not scheduler or native AOT replay.
set -euo pipefail
cd "$(dirname "${BASH_SOURCE[0]}")/.."
source_path=examples/native-replay-stream-contract.atto
test "$(git hash-object "$source_path")" = 5c5bf54637fa0344b41517b4870c4f612e99fe48
test "$(git hash-object stdlib/replay_stream.atto)" = d223d1ac27c0684214173a8d87429f5aae5484ec
tmpdir=$(mktemp -d)
guest=$(mktemp --suffix=.atto examples/replay-failure-XXXXXX)
trap 'rm -f -- "$guest"; rm -rf -- "$tmpdir"' EXIT
# Positive control: the original 80-receipt guest must succeed first.
timeout 900 bash scripts/run-replay-contract-smoke.sh
python3 - "$source_path" "$guest" <<'PY'
import pathlib
import sys
source = pathlib.Path(sys.argv[1]).read_bytes()
old = b'check(w.incarnation() == 7, "generation");'
new = b'check(w.incarnation() == 8, "generation");'
if source.count(old) != 1:
    raise SystemExit("fixture drift")
pathlib.Path(sys.argv[2]).write_bytes(source.replace(old, new))
PY
# Keep the mutation's import relative to the original fixture directory.
timeout 180 mvn -B -ntp -q -DskipTests exec:java -Dexec.args="--check $guest" >"$tmpdir/check.out" 2>"$tmpdir/check.err" || {
  cat "$tmpdir/check.out" "$tmpdir/check.err" >&2
  exit 1
}
if grep -Fq 'REPLAY-' "$tmpdir/check.out" "$tmpdir/check.err"; then
  echo 'compile-only emitted guest marker' >&2
  exit 1
fi
for attempt in 1 2; do
  code=0
  timeout 180 mvn -B -ntp -q -DskipTests exec:java -Dexec.args="$guest" >"$tmpdir/$attempt.out" 2>"$tmpdir/$attempt.err" || code=$?
  # Maven exits 1 for the expected guest failure; timeout/crash is not a witness.
  if [[ "$code" != 1 ]]; then
    cat "$tmpdir/$attempt.out" "$tmpdir/$attempt.err" >&2
    echo "unexpected guest exit: $code" >&2
    exit 1
  fi
  python3 - "$tmpdir/$attempt.out" "$tmpdir/$attempt.err" "$tmpdir/$attempt.witness" <<'PY'
import pathlib
import re
import sys
out, err = [pathlib.Path(p).read_bytes() for p in sys.argv[1:3]]
# Strip only ANSI SGR color codes introduced by Maven.
out, err = [re.sub(rb'\x1b\[[0-9;]*m', b'', data) for data in (out, err)]
passes = [line for line in out.splitlines() if b'REPLAY-PASS' in line]
if passes != [b'REPLAY-PASS|capacity'] or b'REPLAY-PASS' in err:
    raise SystemExit("wrong guest success prefix")
if b'REPLAY-CONTRACT-DONE' in out + err:
    raise SystemExit("unexpected terminal success")
failures = re.findall(rb'REPLAY-FAIL\|([A-Za-z0-9-]+)', out + b'\n' + err)
if not failures or set(failures) != {b'generation'}:
    raise SystemExit("wrong or absent guest failure identity")
pathlib.Path(sys.argv[3]).write_bytes(b'REPLAY-PASS|capacity\nREPLAY-FAIL|generation\n')
PY
done
cmp "$tmpdir/1.witness" "$tmpdir/2.witness"
printf '%s\n' 'GUEST_FAILURE_REPRODUCED (2/2, JVM launcher; not scheduler replay)'

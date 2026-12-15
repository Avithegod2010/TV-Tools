#!/usr/bin/env bash
# Regression test for scripts/scan-release-artifacts.sh.
#
# A release artifact is untrusted input: its name must never become part of a program,
# and a scan that cannot run must never look clean. Run from anywhere:
#   bash scripts/tests/scan-artifacts-test.sh
set -euo pipefail

root="$(cd "$(dirname "$0")/../.." && pwd)"
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT

# A stand-in for Gitleaks: this test is about the script, not the rule engine.
fake="$tmp/gitleaks"
printf '#!/usr/bin/env bash\nexit 0\n' > "$fake"
chmod +x "$fake"
printf 'rules = []\n' > "$tmp/gitleaks.toml"

run_scan() {
  local artifact="$1"
  ( cd "$root" && GITLEAKS_BIN="$fake" GITLEAKS_CONFIG="$tmp/gitleaks.toml" \
      bash scripts/scan-release-artifacts.sh "$artifact" 2>&1 )
}

fail() {
  printf 'FAIL: %s\n' "$1" >&2
  exit 1
}

# 1. A name that used to escape the sed substitution, over a body that must be reported.
hostile="$tmp/x#;e touch PWNED;#.txt"
printf 'pplx-%s\n' "$(printf 'a%.0s' {1..45})" > "$hostile"

status=0
output="$(run_scan "$hostile")" || status=$?

[ "$status" -eq 1 ] || fail "a credential hit must exit 1, got $status"
grep -q '<artifact>' <<<"$output" || fail "the matching path was not replaced with <artifact>"
[ -e "$root/PWNED" ] && fail "the artifact name executed as a command"
[ -e "$tmp/PWNED" ] && fail "the artifact name executed as a command"

# 2. A clean artifact still exits 0.
clean="$tmp/clean artifact.txt"
printf 'nothing to see here\n' > "$clean"
status=0
run_scan "$clean" >/dev/null || status=$?
[ "$status" -eq 0 ] || fail "a clean artifact must exit 0, got $status"

printf 'scan-release-artifacts: hostile artifact names are inert, clean artifacts pass\n'

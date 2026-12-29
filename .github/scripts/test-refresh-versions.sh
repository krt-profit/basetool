#!/usr/bin/env bash
set -euo pipefail

work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
export TRACE="$work/events" GITHUB_REPOSITORY=owner/project GITHUB_RUN_ID=123 GITHUB_RUN_ATTEMPT=1
export APP_EMAIL=fixture@example.invalid GITHUB_SHA SIGNED EXPECTED_HEAD ACTUAL CHANGED REJECT
GITHUB_SHA=$(printf '%040d' 1)
SIGNED=$(printf '%040d' 2)
EXPECTED_HEAD=$(printf '%040d' 3)
ACTUAL=$EXPECTED_HEAD
CHANGED=1
REJECT=no
ref=refs/heads/chore/refresh-versions
runner=.github/scripts/refresh-versions.sh

git() {
  case "$1" in
    ls-remote) printf '%s\n' "$ACTUAL" ;;
    diff) return "$CHANGED" ;;
    fetch) : ;;
    rev-parse) echo "$SIGNED" ;;
    -c)
      echo "$*" >>"$TRACE"
      if [[ "$REJECT" == yes && "$*" == *" --force-with-lease=$ref:"* ]]; then return 1; fi
      ;;
    *) exit 99 ;;
  esac
}
gh() {
  echo "$*" >>"$TRACE"
}
python3() {
  [[ "$*" == *"--expected-head-oid $GITHUB_SHA"* && "${!#}" == gradle/libs.versions.toml ]] || exit 99
  echo "$SIGNED"
}
export -f git gh python3

[[ "$(bash "$runner" snapshot)" == "$EXPECTED_HEAD" ]]
if ACTUAL="$SIGNED" bash "$runner" publish; then exit 1; fi
if EXPECTED_HEAD='' bash "$runner" publish; then exit 1; fi
[[ ! -e "$TRACE" ]]

bash "$runner" publish
grep -Fq -- "--force-with-lease=$ref:$EXPECTED_HEAD origin $SIGNED:$ref" "$TRACE"
grep -Fq 'pr create' "$TRACE"
: >"$TRACE"
if REJECT=yes bash "$runner" publish; then exit 1; fi
grep -Fq -- "--force-with-lease=$ref-build-123-1:$SIGNED origin :$ref-build-123-1" "$TRACE"
if grep -Fq 'pr create' "$TRACE"; then exit 1; fi
: >"$TRACE"
CHANGED=0 bash "$runner" publish
grep -Fq -- "--force-with-lease=$ref:$EXPECTED_HEAD origin :$ref" "$TRACE"
: >"$TRACE"
ACTUAL='' EXPECTED_HEAD=absent bash "$runner" publish
grep -Fq -- "--force-with-lease=$ref: origin $SIGNED:$ref" "$TRACE"

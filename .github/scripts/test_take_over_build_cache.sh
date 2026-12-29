#!/usr/bin/env bash
#
# Profit Basetool - squadron-management web app.
# Copyright (C) 2026 Lucas Greuloch
#
# SPDX-License-Identifier: GPL-3.0-only
set -euo pipefail

export GH_REPO='example/project'
export COMMIT='aa119e340ed745998a87047d194ab9db042ae027'
export ENTRY='6695a92daee24d7898cd8cd90bd614e1'
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT

gh() {
  case "$1" in
    api)
      [[ "$*" == "api --method GET repos/$GH_REPO/actions/workflows/ci.yml/runs -f event=merge_group -f head_sha=$COMMIT" ]] || return 1
      jq -nc --arg repo "$repo" --arg sha "$candidate" --arg event "$event" --arg result "$result" \
        '{workflow_runs: [{repository:{full_name:$repo},head_sha:$sha,event:$event,conclusion:$result,id:42}]}'
      ;;
    run)
      [[ "$*" == "run download 42 --pattern build-cache-* --dir $RUNNER_TEMP/merge-group-build-cache" ]] || return 1
      local dir="$RUNNER_TEMP/merge-group-build-cache/build-cache-backend-1"
      mkdir -p "$dir"
      printf 'fixture' >"$dir/$ENTRY"
      printf 'excluded' >"$dir/extra"
      ;;
    *) return 1 ;;
  esac
}
export -f gh

check_run() {
  export event="$1" repo="$2" candidate="$3" result="$4"
  RUNNER_TEMP="$(mktemp -d "$work/record-XXXXXX")"
  export RUNNER_TEMP
  local target="$RUNNER_TEMP/cache"
  bash .github/scripts/take_over_build_cache.sh "$COMMIT" "$target"
  if [[ "$5" == accept ]]; then
    [[ "$(cat "$target/$ENTRY")" == fixture && ! -f "$target/extra" ]]
  else
    [[ ! -d "$RUNNER_TEMP/merge-group-build-cache" ]]
  fi
}

check_run merge_group "$GH_REPO" "$COMMIT" success accept
check_run pull_request "$GH_REPO" "$COMMIT" success reject
check_run pull_request another/fork "$COMMIT" success reject
check_run merge_group another/fork "$COMMIT" success reject
check_run merge_group "$GH_REPO" "${COMMIT/a/b}" success reject
check_run merge_group "$GH_REPO" "$COMMIT" failure reject

#!/usr/bin/env bash
#
# Profit Basetool - squadron-management web app.
# Copyright (C) 2026 Lucas Greuloch
#
# SPDX-License-Identifier: GPL-3.0-only
#
# Usage: take_over_build_cache.sh <commit sha> <build cache directory>
# Any failure leaves the cache as it is, so the build that follows does the work itself.
set -euo pipefail

sha="${1:?commit sha}"
cache_dir="${2:?build cache directory}"
: "${GH_REPO:?}" "${RUNNER_TEMP:?}"

nothing() {
  echo "::notice title=Full build on main::$1"
  exit 0
}

find_run() {
  gh api --method GET "repos/${GH_REPO}/actions/workflows/ci.yml/runs" \
    -f event=merge_group -f head_sha="$sha" \
    | jq -er --arg repo "$GH_REPO" --arg sha "$sha" '
      .workflow_runs[0]
      | select(.repository.full_name == $repo and .event == "merge_group" and .head_sha == $sha)
      | select(.id | type == "number")
      | "\(.id) \(.conclusion // "pending")"'
}

# The queue merges on the last required check, a moment before that check's run is completed.
run_id=''
conclusion=pending
for _ in 1 2 3 4 5 6; do
  read -r run_id conclusion < <(find_run) || nothing "no merge group tested ${sha}"
  [ "$conclusion" = pending ] || break
  sleep 10
done
[ "$conclusion" = success ] || nothing "merge group run ${run_id} ended with ${conclusion}"

download="${RUNNER_TEMP}/merge-group-build-cache"
gh run download "$run_id" --pattern 'build-cache-*' --dir "$download" \
  || nothing "run ${run_id} left no build cache"

mkdir -p "$cache_dir"
count=0
while IFS= read -r -d '' entry; do
  cp --no-clobber "$entry" "$cache_dir/"
  count=$((count + 1))
done < <(find "$download" -mindepth 2 -maxdepth 2 -type f \
  -regextype posix-extended -regex '.*/[0-9a-f]{32}' -print0)
echo "took over ${count} build-cache entries from merge group run ${run_id}"

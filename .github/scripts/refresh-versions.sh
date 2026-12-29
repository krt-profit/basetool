#!/usr/bin/env bash
set -euo pipefail

branch=chore/refresh-versions
ref=refs/heads/$branch
catalog=gradle/libs.versions.toml
title='chore(deps): refreshVersions proposals'

snapshot() {
  local head
  head=$(git ls-remote --heads origin "$ref" | cut -f1)
  [[ -z "$head" || "$head" =~ ^[0-9a-f]{40}$ ]]
  printf '%s\n' "${head:-absent}"
}

push_ref() {
  local target=$1 expected=$2 commit=$3
  git -c credential.helper= -c 'credential.helper=!gh auth git-credential' \
    push --force-with-lease="$target:$expected" origin "$commit:$target"
}

publish() {
  local expected=${EXPECTED_HEAD:?} pr
  [[ "$(snapshot)" == "$expected" ]] || {
    echo '::error::Version proposal branch changed during generation'
    exit 1
  }
  if [[ "$expected" == absent ]]; then expected=''; fi
  if git diff --quiet -- "$catalog"; then
    if [[ -n "$expected" ]]; then push_ref "$ref" "$expected" ''; fi
    return
  else
    [[ $? == 1 ]] || exit 1
  fi
  staging="chore/refresh-versions-build-$GITHUB_RUN_ID-$GITHUB_RUN_ATTEMPT"
  gh api --method POST "repos/$GITHUB_REPOSITORY/git/refs" \
    -f "ref=refs/heads/$staging" -f "sha=$GITHUB_SHA" --silent
  head=$GITHUB_SHA
  trap 'push_ref "refs/heads/$staging" "$head" ""' EXIT
  signed=$(python3 -I .github/scripts/create_signed_commit.py \
    --repo "$GITHUB_REPOSITORY" --branch "$staging" --expected-head-oid "$GITHUB_SHA" \
    --message "$title" --trailer "Signed-off-by: basetool-maintenance[bot] <$APP_EMAIL>" "$catalog")
  [[ "$signed" =~ ^[0-9a-f]{40}$ ]]
  head=$signed
  git fetch --no-tags origin "refs/heads/$staging"
  [[ "$(git rev-parse FETCH_HEAD)" == "$head" ]]
  push_ref "$ref" "$expected" "$head"
  pr=$(gh pr list --repo "$GITHUB_REPOSITORY" --base main --head "$branch" \
    --state open --json number,headRefOid,isCrossRepository \
    --jq '.[] | select(.isCrossRepository == false) | [.number, .headRefOid] | @tsv')
  if [[ -n "$pr" ]]; then
    [[ "${pr#*$'\t'}" == "$head" ]]
  else
    gh pr create --repo "$GITHUB_REPOSITORY" --base main --head "$branch" --title "$title" \
      --body-file .github/refresh-versions.md --assignee greluc --label dependencies --label automated
  fi
}

case "${1:-}" in
  snapshot) snapshot ;;
  publish) publish ;;
  *) exit 2 ;;
esac

#!/usr/bin/env bash
#
# Profit Basetool - squadron-management web app.
# Copyright (C) 2026 Lucas Greuloch
#
# SPDX-License-Identifier: GPL-3.0-only

set -euo pipefail
jq -e --argjson plan "$PLANNED" '
  . as $selected | keys == ["backend","config","frontend","ingest","keycloak","keycloak-spi"] and
  all(.[]; test("^sha256:[0-9a-f]{64}$")) and
  ($plan | to_entries | all(.[]; .value == $selected[.key]))
' <<<"$DIGESTS" >/dev/null || {
  echo "::error::Signed release indexes do not match the verified plan" >&2
  exit 1
}
mapfile -t tags <<<"${TAGS:?Expected release tags}"
modules=$(jq -er 'keys[]' <<<"$DIGESTS")
while read -r module; do
  image="$IMAGE_PREFIX-$module"
  digest=$(jq -er --arg m "$module" '.[$m]' <<<"$DIGESTS")
  targets=()
  for tag in "${tags[@]}"; do
    [[ "$tag" != stable && "$tag" != testing ]]
    targets+=("$image:$tag")
  done
  bash "$(dirname "$0")/retag.sh" "$image" "$digest" "${targets[@]}"
  printf 'Published %s@%s\n\n' "$image" "$digest" >>"$GITHUB_STEP_SUMMARY"
done <<<"$modules"
printf '%s\n' "$TAGS" >>"$GITHUB_STEP_SUMMARY"

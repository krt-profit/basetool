#!/usr/bin/env bash
#
# Profit Basetool - squadron-management web app.
# Copyright (C) 2026 Lucas Greuloch
#
# SPDX-License-Identifier: GPL-3.0-only

set -euo pipefail

: "${DIGESTS:?DIGESTS must name the six resolved digests}"
: "${IMAGE_PREFIX:?IMAGE_PREFIX must name the image prefix, e.g. ghcr.io/owner/basetool}"
: "${REPO:?REPO must name the repository whose release-images.yml signs}"
: "${GITHUB_OUTPUT:?}"
: "${GITHUB_STEP_SUMMARY:?}"

ATTEMPTS="${ONE_RELEASE_ATTEMPTS:-3}"
DELAY_SECONDS="${ONE_RELEASE_DELAY_SECONDS:-5}"

# Config and keycloak-spi come first: every release-images run builds them itself, so their label is
# the run's commit and the first candidate tried.
MODULES=(config keycloak-spi backend frontend ingest keycloak)

REV_JQ='[.["linux/amd64"], .["linux/arm64"]] | map(.config.Labels["org.opencontainers.image.revision"]) |
  if (all(.[]; type == "string" and length > 0) and (unique | length) == 1) then .[0] else "" end'

revision_of() {
  local ref="$1" out attempt
  for ((attempt = 1; attempt <= ATTEMPTS; attempt++)); do
    if out="$(docker buildx imagetools inspect "${ref}" --format '{{json .Image}}' | jq -r "${REV_JQ}")" \
      && [[ -n "${out}" ]]; then
      printf '%s' "${out}"
      return 0
    fi
    ((attempt < ATTEMPTS)) && sleep $((attempt * DELAY_SECONDS))
  done
  return 1
}

published_by_run() {
  local ref="$1" revision="$2" attempt err
  for ((attempt = 1; attempt <= ATTEMPTS; attempt++)); do
    if err="$(cosign verify "${ref}" \
      --certificate-identity-regexp "^https://github\\.com/${REPO}/\\.github/workflows/release-images\\.yml@refs/(heads/main|tags/v[0-9]+\\.[0-9]+\\.[0-9]+)$" \
      --certificate-oidc-issuer https://token.actions.githubusercontent.com \
      --certificate-github-workflow-sha "${revision}" 2>&1 >/dev/null)"; then
      return 0
    fi
    echo "${ref}: no release-images signature of ${revision} (attempt ${attempt}/${ATTEMPTS}): ${err//$'\n'/ }" >&2
    ((attempt < ATTEMPTS)) && sleep $((attempt * DELAY_SECONDS))
  done
  return 1
}

labels=()
refs=()
revisions=()
for module in "${MODULES[@]}"; do
  digest="$(jq -r --arg m "${module}" '.[$m] // ""' <<<"${DIGESTS}")"
  if ! [[ "${digest}" =~ ^sha256:[0-9a-f]{64}$ ]]; then
    echo "::error::the resolved set holds no manifest digest for basetool-${module}" >&2
    exit 1
  fi
  ref="${IMAGE_PREFIX}-${module}@${digest}"
  if ! revision="$(revision_of "${ref}")"; then
    echo "::error::${ref} carries no org.opencontainers.image.revision label; refusing to promote an artifact whose source commit cannot be shown" >&2
    exit 1
  fi
  echo "basetool-${module}: built from ${revision}"
  labels+=("basetool-${module}")
  refs+=("${ref}")
  revisions+=("${revision}")
done

first_gap=""
tried=" "
for candidate in "${revisions[@]}"; do
  [[ "${tried}" == *" ${candidate} "* ]] && continue
  tried+="${candidate} "
  gap=""
  membership=()
  for i in "${!refs[@]}"; do
    if [[ "${revisions[i]}" == "${candidate}" ]]; then
      membership+=("built from it")
      continue
    fi
    if ! published_by_run "${refs[i]}" "${candidate}"; then
      gap="${labels[i]} is built from ${revisions[i]} and was not published by the release-images run of ${candidate}"
      break
    fi
    membership+=("re-tagged by its run from ${revisions[i]}")
  done
  if [[ -z "${gap}" ]]; then
    origins="$(printf '%s\n' "${revisions[@]}" | jq -Rsc --arg keys "${MODULES[*]}" '
      split("\n") as $values | ($keys | split(" ")) | to_entries |
      map({key: .value, value: $values[.key]}) | from_entries')"
    echo "origins=${origins}" >>"${GITHUB_OUTPUT}"
    echo "revision=${candidate}" >>"${GITHUB_OUTPUT}"
    echo "one release of ${candidate}"
    {
      echo "### One release, six artifacts"
      echo ""
      echo "Every artifact was built from \`${candidate}\` or re-tagged by its release-images run."
      echo ""
      echo "| Artifact | Membership |"
      echo "|---|---|"
      for i in "${!labels[@]}"; do
        echo "| \`${labels[i]}\` | ${membership[i]} |"
      done
    } >>"${GITHUB_STEP_SUMMARY}"
    exit 0
  fi
  [[ -n "${first_gap}" ]] || first_gap="${gap}"
done

echo "::error::the six artifacts are not one release: ${first_gap}. A release is what one release-images run built or re-tagged, and a promotion never mixes two" >&2
exit 1

#!/usr/bin/env bash
#
# Profit Basetool - squadron-management web app.
# Copyright (C) 2026 Lucas Greuloch
#
# SPDX-License-Identifier: GPL-3.0-only
set -euo pipefail

fail() {
  echo "::error::$1; the previous-release exchange-schema comparison is required (REQ-XCH-026)"
  exit 1
}

schemas=ingest/src/main/resources/exchange/v1/schemas
baseline=ingest/build/exchange-baseline

tag=$(git -c versionsort.suffix=- ls-remote --tags --refs --sort=-v:refname origin 'v*' \
  | sed 's#.*refs/tags/##' | grep -E '^v[0-9]+\.[0-9]+\.[0-9]+$' | sed -n 1p) || true
[ -n "$tag" ] || fail "no release tag found on origin"
echo "baseline tag: $tag"
git fetch --depth=1 origin "refs/tags/$tag:refs/tags/$tag" || fail "could not fetch $tag"

mkdir -p "$baseline"
git ls-tree --name-only "$tag" "$schemas/" | while IFS= read -r file; do
  git show "$tag:$file" >"$baseline/${file##*/}"
done
count=$(find "$baseline" -name '*.json' | wc -l)
echo "exchange schemas in $tag: $count"
[ "$count" -gt 0 ] || fail "$tag carries no exchange schema under $schemas"

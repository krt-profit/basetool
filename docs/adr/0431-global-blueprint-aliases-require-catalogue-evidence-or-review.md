# ADR-0431 — Global blueprint aliases require catalogue evidence or review

- **Status:** Accepted — the owner merged the decision and implementation in [PR #3892](https://github.com/krt-profit/basetool/pull/3892) on 2026-12-01.
- **Date:** 2026-12-01
- **Related:** [REQ-INV-014](../specs/blueprint-import-name-matching.md), [issue #3822](https://github.com/krt-profit/basetool/issues/3822)

## Context

Members can identify a product when an extractor supplies an unfamiliar or ambiguous spelling.
Two members may reasonably assign different products to the same spelling. Publishing either
choice immediately changes the interpretation of other members' imports.

## Decision

Store the member's choice under the account that owns the import. Keep one global default per
case-folded spelling and source. An unambiguous catalogue name resolves directly. Other names
can become global through a version-checked catalogue administrator decision. The review queue
shows who proposed each mapping and how many distinct members use it.

## Consequences

Members can resume using their spelling immediately. Rejection or global retargeting leaves their
own choices intact. Existing user-taught spellings require review before they apply to other
accounts. Deleting the member removes the personal row while a published default survives.

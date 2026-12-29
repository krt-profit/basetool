# ADR-0515 — Verify CI tool origins before accepting updates

- **Status:** Accepted
- **Date:** 2026-12-29
- **Deciders:** @greluc
- **Amends:** [ADR-0391](0391-native-tool-versions-are-proposed-weekly-from-their-publishers-digests.md) for platform coverage and independent release verification.
- **Related:** REQ-OPS-034, REQ-OPS-059 · [ADR-0507](0507-ci-trust-boundaries.md) · [Tool updates](../dependency-pins.md#verifying-ci-tools)

## Context

An installed Python distribution can satisfy a version constraint without pip reading the
wheel. A publisher checksum alone also leaves the archive and its checksum under the control
of a single release channel. Both paths influence required checks or the files proposed by
automation.

## Decision

Install the tools in new CPython environments from hash-locked wheels. Check the interpreter,
input pins and installed locations before exposing an environment to the job.

Require the updater to verify both platforms before writing either Gradle file. Check signed
GitHub release attestations for Ruff and shfmt, and the producing workflow's SLSA provenance
for Ruff. Check Node.js release signatures against a separately reviewed keyring. Repeat
verification in the maintenance job before it obtains its token.

## Consequences

The runner's CPython patch version may advance within the selected minor line. GitHub's
release signing service remains the trust anchor for shfmt. A key change, missing evidence
or unsupported verification command blocks the proposal. The maintainer reviews any proposed
exception and the corresponding pin change separately.

## Alternatives considered

- Reuse the runner's installed Python packages. This skips hash checks for satisfied pins.
- Trust the proposal's validation output. This makes the publisher depend on the runner
  that executes the new formatters.

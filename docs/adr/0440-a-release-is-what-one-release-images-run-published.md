# ADR-0440 — A release is what one release-images run published

- **Status:** Accepted · narrowed for 1.31.0 by [ADR-0522](0522-inactive-testing-host-for-1-31-0.md)
- **Date:** 2026-12-07
- **Deciders:** Repository owner (@greluc) — option "the gates ask for the run's signature" and the
  same check in `promote-testing.yml`, chosen 2026-12-07
- **Amends:** [ADR-0210](0210-a-main-push-that-changes-no-image-input-re-tags-the-previous-build.md)
  (Amendment 1, point 4: what reads a re-tagged image's revision)
- **Related:** spec REQ-OPS-036 and REQ-OPS-021, REQ-OPS-022
  ([`deployment-delivery.md`](../specs/deployment-delivery.md)) · REQ-OPS-015 (the signer identity) ·
  `.github/actions/verify-one-release` · `scripts/lib/deploy-release.sh` · runbook
  [`docs/deployment.md`](../deployment.md) → *Promoting to production*

> [ADR-0509](0509-verify-promotion-provenance.md) adds GitHub provenance to both promotion gates.

## Context

REQ-OPS-036 keeps a deploy from applying artifacts of two releases. `promote.yml` and `deploy.sh`
enforced it by requiring the five artifacts (`backend`, `frontend`, `ingest`, `config`,
`keycloak-spi`) to carry one `org.opencontainers.image.revision` label.

ADR-0210 lets a `main` push rebuild only the app images whose inputs changed and re-tag the others
from an earlier `main` build. A re-tag keeps the image config, so a re-tagged image keeps the label
of the commit that **built** it, while `config` and `keycloak-spi` are built by every run and carry
the pushed commit. Every partially rebuilt `main` commit therefore produced a set the label gate
refuses, although it is exactly what that commit would have built.

It happened on 2026-12-07. `0cf8fe1bc` changed backend code only; run 47820013040 built the backend,
`config` and `keycloak-spi` and re-tagged frontend and ingest from `f507d2945`. `promote-testing.yml`
moved the set to `:testing` without a check, and the testing host's `deploy.sh` waited out the
900-second grace and failed: "frontend is built from f507d2945… but backend from 0cf8fe1bc…". A
manual `release-images` run, which always builds everything, worked around it.

Release tags were not affected, but only through one rule: a release commit rebuilds all three app
images (ADR-0210 decision 4), and the tag run re-tags all three from that commit or builds all
three. v1.27.10 passed `promote.yml` that way (main run 47415329162 "the range contains a release
commit", tag run 47415437525 re-tagged all three). `promote.yml` on a `sha-<short>` of an ordinary
`main` commit would have failed like the testing deploy.

The run already records which set it published. `merge` signs every digest it tags, re-tagged ones
included, and the keyless signature's Fulcio certificate carries the run's commit in the GitHub
Workflow SHA extension (OID `1.3.6.1.4.1.57264.1.3`). The certificate of run 47820013040, read from
its Rekor entry, names `0cf8fe1bc54983e90c66e02f0c3c1bb9682c52bf` there. `cosign verify
--certificate-github-workflow-sha` checks that extension.

## Decision

1. **A release is what one `release-images.yml` run published.** The five artifacts are one release
   of commit C when each is built from C (its revision label) or carries a release-images signature,
   under the REQ-OPS-015 identity and issuer, whose GitHub Workflow SHA is C.
2. **C is looked for among the set's own labels, `config` first.** Every run builds `config` and
   `keycloak-spi` itself, so their label is the run's commit; when neither resolves on the host, the
   app images' labels are the candidates. A set of full builds needs no signature lookup.
3. **Both promotions and the host apply the same rule.** `promote.yml` and `promote-testing.yml`
   resolve the five digests once (`.github/actions/resolve-release-digests`), verify each signature,
   and run `.github/actions/verify-one-release` before any tag moves. `deploy.sh`
   (`scripts/lib/deploy-release.sh`) checks the rule after the signature gate, with the existing
   wait, grace and break-glass. The host makes one attempt per lookup, because the next tick
   retries; the workflows retry three times.
4. **`release-images.yml` is unchanged.** Reuse keeps its digests, and no label is rewritten.
5. **With `BASETOOL_COSIGN_VERIFY=false` the host accepts only a set built from one commit**, since it
   cannot look a signature up; `BASETOOL_REQUIRE_ONE_RELEASE=false` stays the gate's own break-glass.

## Consequences

- **A `main` commit that rebuilt only some images can be promoted to testing and production** and is
  deployed without a manual full build.
- **An interrupted promotion is still caught.** A digest left over from the older release carries no
  signature of the newer release's run, unless that run re-tagged the very same digest, and then it
  is the newer release's artifact.
- **The proof is stronger than the label was.** A label is text inside the image; the signature binds
  the digest to the run that tagged it, under the trust root and identity every other gate uses.
- **Unchanged images keep their digests,** so the testing host does not restart them on every `main`
  promotion.
- **The rule depends on an extension Fulcio marks deprecated.** It is still issued for GitHub Actions
  and is what the cosign flag checks. If Fulcio drops it, the gates refuse every partially rebuilt
  set; they do not open. Full builds keep passing without a lookup.
- **Two implementations of one rule**: bash on the host (skopeo, `deploy.sh`'s cosign settings) and
  a composite action in CI (`docker buildx imagetools`, retries). Each has its own test suite;
  `scripts/check-cosign-identity.py` keeps their signer identities equal.
- **A change to `scripts/lib/deploy-release.sh` is a host-script change.** The role has to install it
  on both hosts before the release that carries it is promoted (REQ-OPS-045).

## Alternatives considered

- **Re-tagging writes a new revision label** (new config, new digest, re-signed). Every unchanged
  image would get a new digest on every push and restart on testing, the buildx provenance and SBOM
  attestations in the index would point at the old child digests, the build attestation would
  claim a build that did not happen, and it needs a new tool (crane or regctl).
- **No per-image reuse when the five would not share a label.** `config` and `keycloak-spi` are
  built by every run, so this switches reuse off on `main` (ADR-0210 reverted): about six build jobs
  more per push, and every testing deploy restarts all three apps.
- **An index annotation naming the release commit.** Changes the index digest of every re-tagged
  image, with the same restarts as a new label, and is one more value to trust from the registry.
- **Compare the labels against `config`'s only.** Accepts a stale app image whose label happens to be
  older, which is precisely an interrupted promotion.

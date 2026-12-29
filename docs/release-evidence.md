# Release evidence and offline recovery

The release owner maintains the public `release-evidence.zip` beside the eight CycloneDX
assets of each immutable GitHub Release. Keep it throughout the release's lifetime and for
at least three years after publication, whichever is longer. End of support alone never
authorises deletion. Keep archive access public and restrict publication to the existing
protected release path. Repository administrators keep [immutable releases](https://docs.github.com/en/code-security/concepts/supply-chain-security/immutable-releases)
enabled. Immutability protects individual published assets. An administrator can still
delete the entire release, so the owner checks the inventory and access policy during recovery
drills and before any repository transfer or retirement.

After both limits have elapsed, the owner may approve retirement in writing only after
checking incident and preservation holds. Record the tag, source revision, archive digest,
decision and deletion result in the restricted operations record. Any deletion of the whole
release requires separate approval. CI has no evidence cleanup step. Retain the protected
source tag and reviewed history with the release. Preserve the same retention and access
rules during migration.

## Publication checks

1. Confirm the protected tag points to the approved merge. Inspect **Release Images** for
   this tag. All six index signatures, the registry readback and the four dependency scans
   must succeed. The Trivy summaries count fixable HIGH and CRITICAL findings on the four
   committed CycloneDX JSON files. Each report must identify the exact BOM path and the
   pinned scanner version. Inspect nonzero counts in the security review. They do
   not redefine the separate vulnerability gate or cover operating-system scans.
2. **Release · Publish** waits up to 90 minutes for that tag push in a read-only job.
   It takes only fixed artifacts from that run. The temporary handoff lasts 35 days.
   Active reviewed runtime base pins also require the corresponding four inventories,
   CycloneDX documents and matching image and scan hashes from the base run. Its temporary
   artifacts last 90 days. The writer validates the proofs again against the merge.
3. Check all nine uploaded assets, the immutable flag and the job summary. Verify the
   ZIP's separate [GitHub provenance](../.github/SECURITY.md#verifying-releases) before
   storing a copy. The publisher checks this attestation over the final bytes before any
   draft write. The signed inventory inside covers the Git coordinates, workflow and
   build-tool pins (including the JDK and Buildx setup actions), verified
   dependency manifests, BOM pairs, scan summaries, six OCI indexes, their BuildKit
   references and GitHub Sigstore bundles. The public release omits raw scan reports,
   logs, CI contexts, identities from operators, credentials and configuration exports.
   Source revision, image manifests and artifact hashes identify the bytes. Keep the Git
   history and any executable artifacts under their own recovery policies.
4. If collection, upload or download of temporary proofs fails, the writer ignores any
   files left by the transfer and checks for a signed archive on the release or a draft
   hidden from the reader. Without a verified archive, a missing proof or
   inconclusive image run stops publication. Any digest mismatch or failed signature
   stops publication. Pause promotion, inspect the failed job and retain its public identifiers.
   Fix the producing workflow or restore the original evidence before [retrying](deployment.md#retrying-immutable-publication).
   A retry verifies any existing archive and reuses its exact signature. Never recreate
   expired historical inputs from today's package indexes. If recovery is impossible, use
   a new reviewed release.

## Restore offline

Before disconnecting, preserve the reviewed verifier checkout at the release merge, Python
3.11 or later, a trusted GitHub CLI with the attestation verification flags used by the
verifier, and an independently authenticated
[Sigstore trust root](https://docs.github.com/en/actions/how-tos/secure-your-work/use-artifact-attestations/verify-attestations-offline).
On a trusted connected machine use `gh attestation trusted-root > trusted-root.jsonl`.
Store its checksum separately, keep historical roots for rotations and review trust changes
before a drill. Record the intended tag, tag object, merge and release asset SHA-256 from
the approved release record. Never derive trust from the archive itself.

On a disconnected machine, verify the recorded checksums and run from that trusted checkout.
The object ID equals the merge for a lightweight tag. For an annotated tag supply the tag
object itself. Use a fresh output directory.

```bash
python3 .github/scripts/release_evidence.py release-evidence.zip \
  --tag "$TAG" --merge "$MERGE" --object "$TAG_OBJECT" \
  --trust trusted-root.jsonl --restore restored
```

The verifier checks the release signature against `release-publish.yml` on `main` and every
image signature against `release-images.yml` on the release tag. Each must bind the same
source commit. It checks the signed subjects and every recorded byte digest, validates
dual-platform descriptors and BOM pairs, and restores files only after successful checks.
Retain the original archive with the signatures. A verifier failure means stop and escalate
to the release owner. No registry login, CI log, Galaxy, package index or live download
is part of restoration.

## Rollout and monitoring

Review the two workflow results, archive presence, digest and immutable flag on each release.
The release owner records pass or failure and investigates any missing result before promotion.
After first publication verify an offline copy. On each later release restore an earlier one
as well. Record tag, merge, timestamp, archive digest, verifier version, trust-root checksum
and result in the restricted operations record. This check also applies after trust-root
changes. A fixture exercise covers the verifier before rollout. It cannot certify a past
release lacking this archive. Never retrofit a published release or claim a historical
drill without the original signed evidence.

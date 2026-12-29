# Supply chain incident response

The repository owner coordinates containment, recovery and the decision to reopen publication. One
maintainer can follow the steps in order. Keep a private case log with a UTC timeline, decisions,
approvals, outstanding uncertainties and the next review time. Follow the
[private reporting policy](../.github/SECURITY.md) for suspected compromise. Share only sanitised
status publicly.

## Stop and preserve

1. **Pause immediately.** Reject pending approvals, stop merges including the queue and pause updates.
   The owner suspends affected writers in Actions and cancels queued and running publication jobs.
   Check Release Prepare, Publish, Images and both promotions, including reruns and pending
   environments. Include maintenance and any other workflow that can write to the affected registry,
   tag or branch. Record prior settings. Keep trusted read-only monitoring active. Confirm no writers
   remain and check what already landed. Cancelling a job cannot retract a published artifact.
2. **Contain the impact.** Compare all six digests behind the version, testing and stable tags with
   the last verified release and deployed record. A host timer can still consume an already moved
   tag. If exposure is possible, escalate immediately for an authorised deployment hold or isolation.
   Preserve the last trusted version, backup and rollback anchors. Keep an unaffected running stack
   in place while verification is unavailable.
3. **Preserve evidence before retrying.** Record run IDs and attempts, event and UTC times, source
   and workflow commits, tool and lock revisions, package origin and checksums, claimed and observed
   digests, workflow identity, attestations, scan and required-check results. Mark each missing item.
   Keep public-safe evidence and a checksum manifest in a restricted, write-protected case store
   independent of suspect credentials. Record collector, time and transfer hashes privately. Never
   copy secrets, session material, personal data or raw logs into the case or public artifacts. Keep
   signed public release evidence as immutable release assets throughout the release lifetime and for
   at least three years under the release evidence policy.
   Follow `docs/release-evidence.md` → *Restore offline* in a revision containing the retention
   workflow. With an earlier release, reconstruct the verification chain from preserved signed
   assets. Keep the release excluded if the evidence cannot be restored.
   Suspend expiry of relevant evidence while the case is open.

**Production remains subject to [per-action approval](agents/production-host-access.md).** For
every agent write, including a timer hold, token rotation, restore, rollback and restart, provide
the literal command, target, effect, expected output and rollback. Wait for the owner's explicit
yes in chat for that action alone. Never read credentials. An emergency grants no exemption.

## Scope the incident

Trace from the earliest suspect input through every consuming job, cache, artifact and deployment,
including reused images built at earlier commits. If the boundary is unclear, widen the hold.

| Signal | First comparison | Decision |
| --- | --- | --- |
| Registry or transparency service unavailable | Compare provider status, resolution, signature lookup and the last successful observation. | Retry a read-only check after service recovery. Keep checksum and signature checks enabled. Reject substitute mirrors or stale evidence. |
| Unexpected origin or changed bytes for one version | Compare the reviewed lock and [pins](dependency-pins.md) with the archived package, manifest and independently authenticated upstream record. | Quarantine the input, downstream artifacts and affected caches. Keep both hashes. Never regenerate the trust baseline from disputed bytes. |
| Unexpected signer, App grant or workflow change | Compare issuer, repository, workflow path, ref, commit and subject digest with the protected workflow at the last trusted revision. | Treat apparently valid signatures from the suspect interval as untrusted. Contain the identity and verify the source independently. |
| Missing evidence or required result | Check the exact release, six subjects, workflow attempt and required checks. Distinguish a skipped check or stale collector from a successful verdict. | Restore retained evidence offline and verify its signatures and digest links. If any link remains unknown, exclude that release and select another verified version or rebuild. |

Use [incident response notes](../monitoring/incident-response.md) for deploy failures, drift and
alert delivery. Use `docs/ci-policy-monitor.md` for rulesets, Actions, Apps and environment drift
and `docs/ci-verification.md` for dependencies, checks and provenance. Until each monitor is commissioned, or if its observation is absent or
stale, compare the live configuration and run results directly with the reviewed baseline. Record
the gap. A quiet dashboard cannot clear it.

## Recover with one maintainer

1. From a separate trusted device, review GitHub access, sessions, OAuth grants, App installations,
   token scopes, signing authority, OIDC claims, tag exceptions, required checks and environment
   protections. Confirm who authorised each change. The owner revokes suspect access and replaces
   exposed credentials through the normal protected path. For keyless signing, contain the workflow
   and identity that can request the token. If ownership is uncertain, keep publication suspended
   and recover access through private provider support.
2. Restore the reviewed policy and test it. Use a fresh checkout of a verified commit preceding the
   incident or a reviewed repair. Reacquire pinned tools, controller and inputs from trusted sources,
   verify their signatures and checksums and discard suspect cache entries after preservation.
   Run the ordinary checks and scans on an isolated runner without publication credentials. Compare
   inventories and SBOMs with the approved changes. Explain any differing digest before proceeding.
3. For an exposed machine, provision an isolated clean OS from verified media using the
   [host role](../ansible/README.md) and verified controller. Install approved scripts, compare the
   host manifest and keep deploy and backup timers disabled through recovery. Never boot a suspect
   image to extract configuration. Follow [disaster recovery](backup.md#restoring-disaster-recovery)
   for a trusted snapshot predating exposure, the stopped installation, data restore, erasure
   register and health checks. Defer the timer restart in step 8 until the owner has separately
   cleared deployment and reconciled all six `:stable` digests with the approved release.
   Follow [secret rotation](backup.md#rotate-secrets-after-a-compromise-driven-restore)
   before reopening access. Keep the affected machine isolated for evidence preservation.

### Emergency rollback

If service cannot wait for a new build, the owner can keep publication frozen and request a
single rollback to a verified release predating the incident. Confirm control of the promotion
identity and workflow, check the six digests against retained evidence, repeat required scans and
verify compatibility with the databases, migrations, Keycloak and installed scripts. Record a
second pass over the evidence, approvals and recovery plan. If any check or approval is missing,
keep the hold and use the isolated restore path or a forward repair.

A one-off version selection expires at the next timer tick. For a durable rollback enable only
the [normal promotion path](deployment.md#promoting-to-production) for the approved version, with
all gates and production authorisations intact. Verify deployed digests and health, then return
the writer to its held state. Never move a version tag, skip verification or force an incompatible
installation. Restoring service does not reopen publication.

## Reopen in stages

Record a separate owner decision and UTC timestamp for each stage. If a check fails or becomes
unknown, stop the newly enabled writers and repeat containment. A lone maintainer performs a
second pass against the saved evidence before granting approval. If any required reviewer or
control is unavailable, wait.

- **Build and sign one candidate.** Scope and cause are understood, suspect authority is removed,
  policy and alerts are verified, trusted inputs are accounted for and the isolated checks pass. Restore the
  reviewed workflows for one controlled candidate. If a release or tag is required, the owner
  approves that specific publication separately. Keep both promotions held.
- **Resume publication.** Verify required checks, protected tag authority, immutable evidence, scan
  verdicts, trusted workflow identity and provenance for each digest including any build reuse.
  Compare results against the expected source and complete the evidence archive. Record the
  chosen rollback target. Resume remaining writers individually and check each setting.
- **Resume deployment.** Require the normal approval and the separate authorisations above.
  Compare the six resolved digests again, then monitor deployed digests, host script drift,
  health, backups and alert recovery. Reconcile held runs and timer state explicitly. Close with
  unresolved work assigned and a review date.

## Rehearsal

Repeat quarterly and after any material change to signing, deployment or retention. In a clean
Linux checkout with Bash, Python 3, jq and GNU utilities, set `TMPDIR` to an empty writable scratch
directory on a Linux filesystem. Run the existing [deployment self-tests](../scripts/deploy.test.sh)
as an unprivileged user without network access, production configuration or credentials.

```bash
env -i HOME="$TMPDIR" TMPDIR="$TMPDIR" PATH=/usr/bin:/bin LANG=C.UTF-8 bash scripts/deploy.test.sh
```

Look for `supply-chain recovery drill`, no failed assertions and the final passing suite summary.
For each event in the [exercise record](supply-chain-rehearsal.md), write down the first action,
evidence, scope, decision and next check before lifting the simulated hold. Add a dated result with
gaps, owners and the next due date. A passing test alone never authorises release.

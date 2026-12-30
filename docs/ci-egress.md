# Runner egress for signing and publication

[REQ-OPS-084](specs/deployment-delivery.md#req-ops-084--limit-egress-during-signing-and-publication)
and [ADR-0516](adr/0516-runner-egress.md) define the rollout boundary. With no
`CI_EGRESS_APPROVALS` repository variable, the jobs **observe only**. A merge neither
enables enforcement nor records any live trial. The local regression suite uses synthetic
counters and addresses. A real successful workflow is required for activation.

## Protected operations

The key is the workflow file stem and job id. The
[policy](../.github/scripts/ci_egress.py) owns the exact host inventory.

| Job key | Extra destinations, beyond GitHub and Actions |
| --- | --- |
| `release-images/sign` (six legs), `ansible-controller/sign` | Registry and Sigstore |
| `release-images/publish`, `promote/sync-testing` | Registry |
| `promote/promote`, `promote-testing/promote` (six legs) | Registry and Sigstore TUF only |
| `release-publish/publish` | Release assets and Sigstore |
| `release-publish/tag` | None |
| `base-images/sign` | Registry and Sigstore |
| `base-images/propose` | Registry and Sigstore TUF only |

- **GitHub and Actions.** The API and GitHub serve refs, attestations, App tokens and PRs.
  Runner service and OIDC URLs contribute only the HTTPS hostname under
  `actions.githubusercontent.com`. Existing connections and loopback remain available.
  Direct DNS goes only to configured resolvers over TCP or UDP port 53.
- **Registry.** GHCR and its package content host serve image indexes, manifests and
  signatures. **Release assets** use GitHub uploads and the release asset CDN.
- **Sigstore.** The public TUF CDN serves trust metadata. The separate `tuf` counter
  can stay at zero when Cosign uses the installer's cache. Promotion and base proposals
  may refresh that metadata. Both policies exclude the other Sigstore services.
  Fulcio issues certificates.
  Rekor receives transparency entries and the timestamp authority returns timestamps.
  Review [current log shards](https://github.com/sigstore/rekor-tiles#readme) when a
  destination changes. There is no automatic trust expansion.
- **Acquisition.** The runner fetches pinned actions. Checkout, tool installation and
  artifact downloads precede the protected operation. Both promotion workflows install
  Cosign once in each verify and promote job. The re-tag action only uses that binary.
  The policy comes from
  `raw.githubusercontent.com` at the workflow SHA, checked against a literal SHA-256
  before each use. The image and controller signers need no checkout. Artifact transfer
  can use the results receiver and signed Azure Blob redirects outside the guard. Keep
  those redirects out of the allow list. Keep offline checks such as the controller test
  disconnected. Networked signing and publication cannot run offline.

See [GitHub runner communication requirements](https://docs.github.com/en/actions/reference/runners/github-hosted-runners#communication-requirements-for-github-hosted-runners)
and the [Sigstore security model](https://docs.sigstore.dev/about/security/).

## Read an observation

Number the guarded operations in workflow order, starting at one. Exclude the guard and
measurement steps. Count a local runtime base deadline check and its immediately following
registry write as a single operation. Each measurement prints the packet increments since the preceding
boundary in that runner's step log. Cleanup reads the final interval. A conditional operation
still has a measurement window when skipped. A window includes runner activity, so timing
alone cannot attribute a connection to a particular process.

The runner passes a bounded numeric snapshot to the next step. It contains the ordinal
and counts by IPv4 or IPv6, fixed destination group and port class. HTTPS denotes TCP 443,
DNS denotes TCP or UDP 53. Unmatched packets on those ports are `unclassifiedhttps` and
`unclassifieddns`. The remaining unmatched packets use `other`. These classes describe
ports, not the underlying protocol. In the final job summary `other` includes all three.
No counter is reset. Missing packet evidence invalidates later intervals. A failed
DNS comparison clears a separate completeness flag for the rest of the job. Valid
packet deltas, the summary and unexpected-traffic warnings remain available.
Incomplete readings cannot earn a trial marker. Review anomalous
windows before considering a new destination. A policy digest change invalidates old receipts.

During report setup only, the first temporary resolver error (`EAI_AGAIN`) permits one
repeat of that same lookup per job. The runner waits at most three additional seconds.
`Egress setup retry resolver` indicates an attempt. A timeout, another lookup failure,
a permanent error or an invalid answer leaves observation unavailable. The runner
validates all results before installing either chain. Enforcement and boundary
comparisons never retry. No service is added.

In report mode each boundary also uses the runner resolver for the job's enrolled
services. Compare the effective assignments with both installed chains in memory.
`Egress DNS` reports distinct additions and removals by service relative to setup.
Shared addresses follow the same last-service precedence as the installed rules.
Each count names a service class and IP family. `added` counts addresses absent from
the initial grants. `removed` counts addresses absent from the current answers.
A `to-<service>` count records an address present in both sets whose effective class
changed. This address is already covered by the installed HTTPS rules. Only additions
represent addresses outside the initial set. Compare the family with the packet
counters. Each comparison is relative to setup, so do not sum across intervals.
Diagnostic DNS packets can contribute to the interval's DNS counters.

The comparison never updates the rules. Even a change during an anomalous window
cannot identify a packet's destination. An unchanged set cannot exclude a transient
answer. The `Egress setup unavailable` line reports one fixed reason from the failed
operation without extra queries or raw error text.

| Reason | Meaning |
| --- | --- |
| `resolver-config` | Reading or parsing the runner nameservers failed. |
| `endpoint` | An assigned control URL failed validation. |
| `dns-temporary` | The resolver returned `EAI_AGAIN` after the job's retry was spent. |
| `dns-name` | The resolver returned `EAI_NONAME`. |
| `dns-other` | The resolver returned another address lookup error. |
| `dns-timeout` | A lookup timed out or its retry missed the deadline. |
| `dns-system` | A different lookup or worker error occurred. |
| `dns-empty` | A lookup returned no addresses. |
| `dns-address` | A rejected answer, followed by service class, address family and reason. |
| `rules` | Installing the rules failed. |

For a rejected setup answer, the first failure identifies the enrolled service class
and either `ipv4`, `ipv6` or `unknown` for malformed input. Reasons are `malformed`,
`multicast`, `unspecified`, `loopback`, `link-local` and the remaining `non-global` answers.
The service class describes the lookup. It cannot attribute an unclassified packet.
No extra lookup is made. Reject the entire answer set even if some entries are valid.

### Investigating loopback answers

In observation mode a first rejected loopback address at setup or a measurement
boundary includes two fixed fields. In both cases the job cannot qualify.

- `hosts=match` means the same name or alias and loopback address occur together
  in the runner's local `/etc/hosts`. `absent` means no such match was found.
  `unknown` covers an unreadable file, a file larger than 1 MiB or an unparseable
  matching record with no exact match elsewhere. No file contents are logged.
- `answer=only` means all entries in the same resolver response were loopback.
  `mixed` indicates at least one other kind of address. `unknown` means the
  remaining answer could not be classified. No additional lookup is performed.

A match is a local explanation to investigate. It does not show which source the
system resolver selected. An absent mapping does not prove a remote DNS response.
Keep the rejection in place and compare subsequent normal runs. Enforcement never
reads the hosts file for this diagnostic.

### Interpret runner DNS evidence

At report setup, compare the resolver profile of rejected runs with successful controls.
`nss` describes the configured hosts lookup order. `servers` describes the resolver list
in `/etc/resolv.conf`. A `stub` means a standard systemd-resolved stub address. A local
resolver address is normal and distinct from a loopback **answer** for a remote service.
`uplink` classifies the [systemd-resolved server list](https://man7.org/linux/man-pages/man8/systemd-resolved.service.8.html).
Neither list identifies the server that answered. Both optional files (the server list
and `/etc/nsswitch.conf`) have a 64 KiB limit each. `search` indicates an explicit search
or domain directive, `ndots=raised` a threshold above one, and `overrides` the presence of
resolver environment settings. No values or names are logged.

Each `github cache` line covers only the first attempt for one enrolled GitHub lookup,
before that lookup’s retry marker, if any. The probe reads [shared cache statistics](https://man7.org/linux/man-pages/man5/org.freedesktop.resolve1.5.html)
over the local system bus without service activation, cache changes or additional DNS
queries. Each read has a one-second timeout, at most four reads per setup.
`hit-only`, `miss-only`, `both` and `none` describe increases in the two counters.
Unavailable, malformed or decreasing counters give `unknown`. Other processes and
multiple address families can contribute. A miss does not prove a request left the runner.
A hit cannot establish where a cached answer originated.

[GitHub documents local hosts-file filtering](https://docs.github.com/en/actions/concepts/runners/github-hosted-runners).
`hosts=absent` excludes only an exact local mapping at inspection time. Even with
`files-dns`, a stub, a non-loopback uplink and a cache miss, an upstream filter remains
a hypothesis. Request provider confirmation for affected runs before attributing the
answer. Do not retry via an alternate resolver or accept loopback destinations.

An unavailable boundary comparison identifies the resolver, rule reader, timeout or child process. An
unavailable interval identifies incomplete packet evidence. Check these categories
before repeating the trial. Keep the existing approval unset while evidence is missing.

## Review and activate one job

1. Inspect a successful run on `main` from the intended workflow. Use a normal authorized
   operation. Do not cut a release or move a tag solely to test this policy. Check each
   required job and matrix leg. Confirm that all expected steps actually ran, that no
   `other` packets appeared and that the final **Clean egress trial** step succeeded.
   All six release signers must fetch the raw index with Buildx and verify the attested
   digest inside the guard on `main` and on release tags. Only a tag push stages and uploads
   the proof after cleanup. A skipped publication or a read-only retry cannot establish
   write-path coverage.
   Tagging requires creation of the tag. Publication requires a completed write of the
   verified draft. Existing tags and already complete releases do not qualify.
   The testing synchronization marker requires a successful tag move. If testing stays
   ahead of stable, wait for a normal promotion that updates testing.
2. Compare the digest displayed by that step with the checked-in policy and all
   workflow pins. Review the endpoint inventory and any changes to the job since the
   trial. Address a missing service through a new reviewed code change and repeat the
   trial. Never allow a whole provider range on the strength of a single observation.
3. Obtain explicit owner approval for the specific job. Independently record the
   workflow/run URL, job, digest, review outcome, setting change and rollback owner.
   Keep the evidence free of destinations, secrets and request data.
4. In repository Actions variables, preserve the other entries of `CI_EGRESS_APPROVALS`
   and add the reviewed pair. The JSON format is
   `{"release-images/sign":"<64 lowercase hex characters>/<decimal run id>"}`.
   Use the run id from the workflow URL. The new job checks the successful main run
   and its latest attempt's job records against the policy. For image signing and
   testing promotion it checks the exact job name and one successful marker each for
   backend, frontend, ingest, keycloak, config and keycloak-spi. Duplicate or missing
   modules fail the check. The API reads public records without tokens. Unavailable, expired,
   incomplete or mismatched evidence stops an approved job before the protected step.
5. Check the next authorized operation for `Egress enforce` and zero `other` packets.
   Treat a changed workflow or runner image as a reason to repeat the review. Before
   changing policy bytes, remove affected approvals and run a fresh observation. Update
   all workflow pins and the trial marker for every job with the new LF file digest.

## Detection and recovery

The summary reports aggregate packet counts by fixed category. These are counts of new
outbound packets, including retries. They cannot identify unique requests or prove a
specific hostname on a shared address. A missing or malformed resolver, unavailable
packet filtering or unreadable counters disqualify an observation. In report mode these
conditions warn and allow the remaining steps to run after successful cleanup. Enforcement
fails on any of them. A cleanup error fails the job in either mode.
The reporter records neither request data nor raw destination addresses. There is no
external monitoring service.
Use the workflow status, warnings and job summary to investigate changes.

In enforcement mode, the final rule rejects unknown new traffic. Any such packet also
fails the guard even if the client retries successfully. Both private chains are removed
by the cleanup step after success or failure. A partial installation removes the first
chain if the second family fails. Runner disposal bounds the lifetime of a guard after
an interruption. Never flush the runner's shared tables.

For authorized rollback, remove only the affected entry from the repository variable,
or remove the empty variable. Inspect the published state first. A failed operation may
already have written a signature, tag or release. Follow the relevant recovery procedure
and start a new approved run on a fresh VM. A settings change does not change an active
job. Confirm `Egress report` before recording rollback complete. Retain the prior decision
record and require fresh evidence before re-enabling.

## Limits and costs

Each guarded job uses one small source fetch, a DNS snapshot and two private filter chains.
Each operation adds a checksum check and a local read of both counter sets. Report mode
allows up to 15 seconds per boundary for the isolated resolver and rule comparison. Approved jobs
add two public GitHub API requests per leg. Check rate limits and retention before depending
on an old trial. There is no additional runner job, daemon or recurring agent. Measure the
guard and sampling steps in the first hosted trial. Matrix jobs incur the cost on every leg.

Only new sockets of the runner UID on a disposable GitHub-hosted Linux runner are in
scope. Docker daemon or forwarded container traffic, other users, pre-existing sessions,
setup and post-job hooks remain outside that boundary. Root can change the rules. DNS,
loopback and shared CDN IPs also limit isolation. The policy neither inspects TLS nor
authenticates peers. Preserve ordinary TLS validation, digest checks and signed provenance.
Only public A and AAAA answers from the initial snapshot determine the job's grants.
A rotated address is reported or rejected until a new snapshot on a fresh runner. Do not
add an automatic fallback to unrestricted access.

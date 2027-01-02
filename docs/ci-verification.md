# CI verification signals

The repository owner follows [Verify the supply chain](https://github.com/krt-profit/basetool/actions/workflows/verification-monitor.yml).
It requests a run on protected main every two hours at minute 43 UTC and accepts an owner
dispatch. The [shared schedule](ci-policy-monitor.md#monitor-schedules) leaves room for
delayed or missed runs. The token can read
the checked-out repository, checks, pull requests, Actions, packages and attestations. It cannot
submit code or publish images. The host consumes the job and step conclusions from the public
API with the [same timer as policy drift](ci-policy-monitor.md). Never add a GitHub token to a
host. Keep URLs, identities, paths to private data, digests and response bodies out of telemetry.

## Signals

- **origins** indicates a newly referenced host or GitHub publisher in monitored input files.
  Compare each first-parent change in the preceding 24 hours, including reverts. The check covers
  literal HTTP(S) references in workflow, build, tool, Docker, script and selected lock files.
  Synthetic test files are excluded. It is conservative about references in comments. Dynamic destinations need the separate
  runner network controls.
- **checksums** compares Gradle verification components, distribution checksums, npm package
  integrity, pinned Python requirements, workflow and composite action checksums including
  platform-specific JDK digests, ReDoc integrity and Ansible collection and
  wheel pins by artifact and version. Preserve both inputs. Verify a publisher statement from
  an independent trust path before accepting any change.
- **required** checks non-draft open PRs against main. A failed verdict is immediate. Missing
  and pending checks get 90 minutes from the first required run on that head or PR creation
  if no run exists. An unrelated rerun cannot reset this window.
  Deferred results keep a previous alarm active until a successful check is observed. The nine required names must have successful GitHub Actions results for the current
  head. Investigate absent runs, unexpected skips and failed conclusions separately. Match
  the list to the protected branch rules when those rules change.
- **bases** checks the latest completed main schedule or dispatch of
  [Runtime Bases](https://github.com/krt-profit/basetool/actions/workflows/base-images.yml).
  A failure and a gap over 30 hours are different signals. Restore the daily check before
  adopting a new pair.
- **archive** checks immutability and the complete nine-asset set for the latest release built
  with the archive verifier. Older release tags predate the archive requirement. Asset metadata
  does not replace an offline restoration drill.
- **publication** reports a failed publisher or an incomplete set of signing jobs. Uninspected
  images remain unknown and contribute zero verified subjects. A registry login failure leaves
  the independent API and input checks available.
- **backend**, **frontend**, **ingest**, **keycloak**, **config** and **keycloak-spi** each
  require the most recent completed main image publication to have signed and attested all six
  indexes. Skip superseded runs only when both assembly and publication were skipped. Resolve
  each source tag once and independently verify the immutable digest against the expected
  repository, workflow and commit. A promotion also checks the underlying build for a reused
  digest. Missing publication, a failed lookup or incomplete provenance cannot yield six verified
  subjects. Registry and API lookup errors or an inconclusive verifier exit mark evidence
  unavailable. Empty attestations and verified statements with mismatched subjects fail.

## Response

| Alert | Threshold | Repository owner action |
| --- | --- | --- |
| CiVerificationFailed | Critical after 5 minutes | Pause affected publication, compare the protected run and inputs against the last trusted state and follow the incident procedure. |
| CiVerificationMissing | Warning after 45 minutes | Check the timer, API quota, permissions, workflow attempts and required fields. Restore complete observations. |
| CiVerificationStale | Warning after 5 minutes over 9 hours | Investigate schedules, restore collection and dispatch a new protected run. |

Alertmanager groups by name and sends alerts and resolutions through the operations email
receiver. The Ops automation dashboard shows completeness, age, failures and verified subjects.
Review the original run privately. No alert indicates permission to change rules or deploy.
Do not clear an incident solely because the 24-hour change window elapsed. Document the
decision, reproduce the verification from trusted inputs and confirm a fresh complete result
with all six subjects verified. For a live alert, confirm that operations received the
resolution. Rehearse delivery with the isolated fixture before enabling a host timer.

### Licence references in 1.31.1

For 1.31.1 only, follow [ADR-0530](adr/0530-release-1-31-1-checks.md) for the owner's
acceptance of the reviewed `origins` result. Replay each first-parent change over the
protected run's full window and check the candidate again. Only the following references
introduced in [#4671](https://github.com/krt-profit/basetool/pull/4671) in
`scripts/healthcheck-notices.py` qualify, all over HTTPS.

- `crates.io` and `spdx.org` supply links for the licence inventory.
- `github.com/rust-lang/crates.io-index` is the required Cargo source identifier.

Check that the generator runs offline. The monitor does not cover `healthcheck/Cargo.lock`.
Compare the lock and package checksums separately against the reviewed candidate including
[#4673](https://github.com/krt-profit/basetool/pull/4673). Require every other signal to pass,
including the required checks and six images.
Record the run, matching delta and decision privately. A failed result after the change
leaves the 24-hour window at 2027-01-02 19:49:24 UTC cannot qualify. Keep monitoring
and alert delivery enabled. Require a fully successful protected observation and the
operations resolution email to close the finding.

### First installation in 1.31.0

The December 2026 `origins` finding in [#4265](https://github.com/krt-profit/basetool/issues/4265)
predates production collection. Only for this finding, while the collector has never been
installed and the host never observed the failure, use the following evidence before release.

1. Establish that production never raised this alert. A stopped timer or missing email alone
   does not establish that. If the history is uncertain, keep the incident open.
2. Review the original changes and reproduce the full 24-hour input comparison, including
   reverts, from trusted main. Require a fresh successful protected run on the candidate
   with complete evidence, an explicit `origins` pass and all six subjects verified.
3. Replay the actual failed and subsequent successful GitHub observations in order through
   `collect_verification` in [the collector](../scripts/ci_metrics.py). Pass the previous
   output into the next observation. Require availability, six verified subjects and a
   transition from 1 to 0 for `basetool_ci_verification_failed{category="origins"}`.
   Record the run IDs, revisions, observation times, input review and recovery decision.

This closes the technical finding without a retrospective email. It grants no release or
deployment approval. Keep the delivery check open. Once the collector is installed, follow
the [commissioning steps](RELEASE_1.31.0_PRODUCTION_RUNBOOK.md#verification-monitoring).
The ordinary delivery requirement applies to every live alert.

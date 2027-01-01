# CI policy monitor

The repository owner runs [Repository policy monitor](https://github.com/krt-profit/basetool/actions/workflows/policy-monitor.yml)
on protected main. Manual runs use the same
ref, environment and workflow identity. A failed monitor is evidence to investigate, never an
instruction to approve new settings.

## Monitor schedules

Every even UTC hour, request policy comparison at minute 23 and
[supply chain verification](ci-verification.md) at minute 43. Each workflow uses six cron
entries. Each entry repeats after twelve hours so consecutive slots use different entries.
One missed slot leaves four hours between nominal runs, two missed slots leave six.

[GitHub can delay or drop scheduled runs](https://docs.github.com/en/actions/reference/workflows-and-actions/events-that-trigger-workflows#schedule).
Check actual creation times on main and allow for job duration and the half-hourly collector.
Both alerts keep their nine-hour threshold. If a run is overdue, dispatch a new run on
protected main. Retrying an old attempt preserves its original timestamp.

## Access and boundaries

The private monitor App is installed only for this repository. It reads repository administration,
Actions, metadata and organization administration. The last permission exposes organization
installations to the App. It has no write permission, webhook or stored private key. The only
federation policy accepts this repository's protected main, `policy-monitor.yml`, the identity
of the main-only `policy-monitor` environment and a schedule or manual dispatch. Set
`POLICY_MONITOR_APP_CLIENT_ID` in that environment. Keep it separate from maintenance and
release identities. Confirm these settings in GitHub when commissioning or rotating the App.

The job compares a reviewed [.github/policy-baseline.json](../.github/policy-baseline.json)
with fresh GitHub responses. It emits only status per category. No raw metadata, credentials,
names, approval lists, incident details or response bodies belong in artifacts, logs or metrics.

| Category | Owner verification |
| --- | --- |
| rulesets | Check inherited and repository protections, required checks and selected refs. |
| bypasses | Check the revision of each ruleset. An administrator also verifies the actual bypass list before accepting a new revision. |
| tags | Review every tag rule, including enforcement and target patterns. |
| actions | Check SHA pinning, action selection, approval policy and workflow defaults against the reviewed inventory. |
| installations | Compare App identity, repository selection mode, suspension and permissions. Verify the actual repository list and federation restrictions separately in GitHub. |
| environments | Check identity, reviewers, administrator bypass, wait timers and branch or tag patterns for each environment. |
| releases | Check repository release immutability. |

Read-only ruleset responses can omit exception actors. A matching revision means the last
administrator-reviewed list still belongs to that revision. It does not independently enumerate
hidden actors. An unexpected revision requires administrator review even if the visible rule
content looks unchanged. An incomplete API page, missing field or failed request leaves evidence
incomplete. Recheck the App installation, endpoints and API availability before changing access.

## Review and expiry

1. The repository owner checks the intended change against signed decisions, the live settings
   and the last trusted baseline. Preserve the old policy and a rollback plan privately. Reject
   unapproved drift. For access exceptions record owner, narrow scope, reason, UTC expiry and removal
   procedure in the private change record. Arrange the expiry reminder before granting access.
   Never extend an exception by copying it into the permanent baseline.
2. On a trusted workstation run `python3 .github/scripts/policy_monitor.py --owner` with an
   authorized GitHub CLI identity. Use `--owner --candidate` to print only candidate fingerprints.
   Missing privileges, including organization administration, prevent a complete candidate.
   An authorized organization owner can independently supply the installation fingerprint.
   Inspect intended differences privately. Never run this procedure on a candidate branch.
3. Propose only the approved hashes by reviewed PR with a separate setting-change record.
   A green PR alone cannot approve a setting or alter the remote baseline. After applying the
   authorized setting, dispatch the protected workflow. Require all seven checks, complete
   evidence and a new observation. At expiry remove temporary access, repeat the comparison
   and confirm recovery. Pause affected publication while a discrepancy remains unexplained.

For a release App permission change, check the selected repository and the active tag job
against the [identity runbook](ci-trust.md). Require Contents write and Metadata read only.
Compare the existing installation fingerprint before modelling the new permission set.
A missing or null row prevents candidate generation, even when the count matches.
An owner can model the intended grant offline from the independently approved inventory.
Reproduce the prior fingerprint first, verify the API permission names and check each
visible grant separately. A change to the reviewed set invalidates the known null rule.
Preserve unrelated grants and fingerprints. If access returns, investigate the grant and
restore the approved permissions before confirming recovery.

### Verify the release App cutover

Confirm in organization administration that only this repository is selected. The API
reports the selection mode without listing the selected repositories. Compare the client
ID in the protected release tag job with the registered App. Bind that client and the
numeric installation ID from the reviewed Configure link using the monitor's
`fingerprint({"client": client_id, "installation": installation_id})` as `release_app`.
Review identity changes separately. Never derive an approved identity from a partial response.

After independent review and merge, require a fresh **Verify release App** success on
protected main and successful ruleset, bypass, tag, Actions, environment and release checks.
The App must be active, unique by slug and client, installed for this organization in
selected mode and granted exactly Contents write and Metadata read. All visible grants
must match the approved installation fingerprint. A changed grant set requires investigation.
Record only the status and the protected run reference.

This proves only the release identity cutover together with the administration check.
Require all seven category checks and complete policy evidence for recovery. The
[known null](#known-null-in-the-installation-list) is the only permitted unreadable row.

For every other gap, compare the nonempty visible set separately. A difference flags
installation drift and missing evidence together. Investigate before attributing it to a
specific permission. A partial match or wholly unreadable response leaves the category
unknown. Neither clears an active alarm.

## Reconcile a missing installation locally

On a trusted checkout of main, open the organization's **Installed GitHub Apps** page
as an owner. Take each numeric installation ID from its **Configure** link. Supply the
IDs as whitespace-separated standard input to
`python3 .github/scripts/policy_monitor.py --owner --check-installations`. Keep the
input private and out of shell history, CI, issues and artifacts. Use all installed
Apps and omit pending requests. Do not copy IDs from the API into this independent list.

- `admin_inventory` compares the supplied IDs with the API's visible IDs.
- `visible_grants` compares the readable set with the reviewed installation fingerprint.
  A difference can also reflect an omitted grant. Inspect differences privately.
- `api_complete` requires every reported row. A null record has no verifiable identity.

Require both matches and the approved release identity. A complete matching list succeeds.
With the known null, expect exit zero, `api_complete=false` and `known_null=true`.
An additional or missing owner ID, a changed grant or any other gap fails. Invalid or repeated
IDs stop the check. Keep this independent check separate from the protected workflow.

## Known null in the installation list

The owner accepts one additional null without expiry. Its identity remains unknown.
The administration list independently accounted for the five visible installations.
The API must report exactly six rows and return all six, with one null in any position.
The other five must belong to this organization, with distinct installation IDs, clients
and slugs. The grant fingerprint must match both the separately pinned inventory and
the reviewed baseline. Check the release binding against both the separate identity pin
and the reviewed baseline. Never generate a candidate
from a list containing a null. Changing the baseline alone cannot extend this rule.

On protected main require **Verify release App**, all seven **Check** steps and
**Require complete policy evidence** to succeed. The **Report known null** warning
records the tolerated row only if all six other categories match. A fully readable match
takes the regular path without a warning. A fresh successful observation provides
`basetool_ci_policy_available 1` and can resolve the missing evidence alert.
A run with skipped installation or coverage checks cannot confirm recovery.

Reconcile actual repository selections and federation constraints independently when
reviewing changes. If another row becomes unreadable, a visible grant changes or the API
starts returning a new identity, investigate against the administration list. Pause affected
publication on unexplained differences. To withdraw this allowance or change its scope,
review the policy by PR and dispatch a fresh protected run.

## Alerts and recovery

The deployment role installs `basetool-ci-metrics.timer`. It reads only public GitHub workflow
and job conclusions every 30 minutes. No GitHub credential is added to a host. The collector
uses the original run creation time and the exact attempt. Check the CI panels of **Ops
automation**, the timer, the node exporter textfile collector and the latest main run together.

| Alert | Threshold | Repository owner response |
| --- | --- | --- |
| CiPolicyDrift | critical after 5 minutes | Pause affected publication, preserve the prior baseline, confirm the category and restore authorized settings. |
| CiPolicyEvidenceMissing | warning after 45 minutes | Check the timer, public API quota, App authorization and all seven workflow steps. Restore the missing source. |
| CiPolicyEvidenceStale | warning after 5 minutes over 9 hours | Check scheduled runs and GitHub availability. Dispatch a fresh run from protected main. |

Alertmanager groups by alert name, emails the operations receiver immediately for critical alerts
and after 30 seconds for warnings, suppresses duplicates within the configured repeat interval
and sends resolutions. An unknown check leaves a confirmed alarm active until a newer observation
clears that category. Other confirmed changes remain visible even during partial API outages. For recovery require a complete new protected observation, zero drift in
every category and a resolved notification. Record real delivery separately when commissioning
the timer on an authorized host.

## Rehearsal

Use the repository self-tests for the workflow contract, the Prometheus rule tests for each
signal and `python3 .github/scripts/test_ci_delivery.py` for notification delivery. The last
check uses the pinned Alertmanager, a loopback-only receiver, shortened group intervals and
synthetic alerts. It cannot deliver external mail. Verify real SMTP and operator receipt only in
an authorized operational exercise.

# CI policy monitor

The repository owner runs [Repository policy monitor](https://github.com/krt-profit/basetool/actions/workflows/policy-monitor.yml)
on protected main. Scheduled runs start at minute 23 every six hours. Manual runs use the same
ref, environment and workflow identity. A failed monitor is evidence to investigate, never an
instruction to approve new settings.

## Access and boundaries

The private monitor App is installed only for this repository. It reads repository administration,
Actions, metadata and organization administration. The last permission exposes organization
installations to the App. It has no write permission, webhook or stored private key. The only
federation policy accepts this repository's protected main, `policy-monitor.yml`, the identity
of the main-only `policy-monitor` environment and a schedule or manual dispatch. Set
`POLICY_MONITOR_APP_CLIENT_ID` in that environment. Keep it separate from maintenance and
release identities. Confirm these settings in GitHub when commissioning or rotating the App.

The job compares a reviewed [.github/policy-baseline.json](../.github/policy-baseline.json)
with fresh GitHub responses. It emits status per category and the approved deadline
when the exception applies. No raw metadata, credentials,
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
   unapproved drift. For exceptions record owner, narrow scope, reason, UTC expiry and removal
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
   and confirm recovery. Pause affected publication while a discrepancy remains unexplained,
   except under the narrow publication rule below.

For a release App permission change, check the selected repository and the active tag job
against the [identity runbook](ci-trust.md). Require Contents write and Metadata read only.
Compare the existing installation fingerprint before modelling the new permission set.
A missing or null row prevents candidate generation, even when the count matches.
An owner can model the intended grant offline from the independently approved inventory.
Reproduce the prior fingerprint first, verify the API permission names and check each
visible grant separately. Keep the observation incomplete until every row is available.
Preserve unrelated grants and fingerprints. After the setting and
reviewed baseline agree, verify all seven categories on protected main. If access returns,
investigate the grant and restore the approved permissions before confirming recovery.

When a complete page contains null entries, compare the nonempty visible set separately.
A difference flags installation drift and missing evidence together. An omitted installation
can itself explain a difference. Investigate before attributing it to a specific permission.
A partial match or a wholly unreadable response leaves the category unknown. Neither can
clear an active alarm. Check the owner inventory and resolve the missing data with GitHub.
Require a fresh, complete match before closing the incident.

## Temporary installation exception

@greluc accepted the risk of one unidentified entry from 2026-12-30 18:00 UTC until
2027-01-29 18:00 UTC (exclusive). Await GitHub's private response. Keep correspondence,
installation IDs, request details and the owner record private. No permission changes
or automatic extension are authorized.

For a publication in that window, verify **all** of the following again at decision time.

1. Check the latest fresh protected main run for the publication commit. It must succeed
   with six successful category checks and **Apply installation exception**. The warning
   identifies the deadline. The monitor requires a matching total, exactly one null and
   the same five grants as both the original approval and the current baseline.
2. Repeat the [owner comparison](#reconcile-a-missing-installation-locally) privately.
   Require both matches and the same unexpired `exception_until` as the protected run.
   The command still exits unsuccessfully for incomplete coverage.
   Verify the repository selections and federation rules. Record the decision, run and
   expiry privately. Recheck the deadline before publication even for an earlier passing run.
3. Only this specific evidence gap may remain. Block on stale or failed observations,
   another discrepancy, outstanding confirmed drift or any indication of unauthorized
   access. All other release checks remain mandatory.

The installation and completeness steps are skipped under the exception. The monitor
still reports `installations=unknown` and `complete=false`. The collector keeps coverage
unavailable and preserves confirmed installation alarms. Keep the missing evidence warning
visible. A successful exception step cannot establish recovery.

At expiry, apply the full evidence requirement immediately. Do not rely on an earlier run.
If GitHub resolves the gap sooner, repeat the private comparison, require a fresh complete
protected match and verify alert resolution. Withdraw the exception early by reviewed PR
on resolution or new risk, removing the eligibility rule and workflow branch. Preserve
the baseline and recognition of past runs in the collector.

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
- `exception_until` appears only for both matches and the single approved gap in the
  fixed window. Its absence disallows the exception. A complete inventory needs no exception.

Only two matches with complete coverage succeed. Invalid entries or repeated IDs stop
the check. If both comparisons match but coverage is incomplete, report the discrepancy
to GitHub privately. Do not infer the missing identity, approve a candidate or clear
the alarm. This check cannot substitute for the protected observation.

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

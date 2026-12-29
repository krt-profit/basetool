# GitHub Actions repository policy

The [repository inventory](../.github/action-repositories.json) lists approved publishers at
repository granularity. [Repository gates](../.github/workflows/repo-lint.yml) scan local
workflows and composite definitions, then load only bounded public YAML from the selected
commits. A nested action receives the same checks as a direct reference. Script strings and
action arguments do not add dependencies. An incomplete lookup fails the gate.

## Throttled manifest reads

The audit fetches one pinned manifest at a time. HTTP 429 pauses the whole traversal, including
nested references. The first retry allows up to 60 seconds and the second up to 120 seconds.
A Retry-After delay in seconds or an HTTP date determines the wait within each limit. Without
that header the audit waits the full interval. An invalid or excessive delay or a third 429
fails the gate. Wait for the upstream limit to clear before rerunning the failed check. Keep
the pins, inventory and repository settings unchanged.

## Review and activation

1. In the locked CI Python environment run `python3 .github/scripts/action_policy.py` and review
   every direct and nested reference. Compare the selected upstream source and publisher with
   the intended operation. A new SHA inside an approved repository needs a normal PR. Review
   its nested changes too. Remove unused approvals after checking main and recovery workflows.
2. A new repository requires an explicit addition to the sorted list, a reviewed justification
   and an inventory check before any workflow starts using it. Land that change separately.
3. Save the current selected-actions response outside the checkout. The repository owner checks
   that `allowed_actions` is `selected` and `sha_pinning_required` is true in
   `gh api repos/krt-profit/basetool/actions/permissions`. Inspect the proposal from
   `python3 .github/scripts/action_policy.py --selected-actions`. Only the owner or an authorized
   operator applies it at the repository selected-actions endpoint. Leave organization policy,
   SHA enforcement and token defaults untouched.
4. Merge the two GitHub GET responses as JSON and pipe to the checker under an authorized
   read-only session. Never grant repository administration to a pull request.

```sh
{
  gh api repos/krt-profit/basetool/actions/permissions
  gh api repos/krt-profit/basetool/actions/permissions/selected-actions
} | jq -s '.[0] * .[1]' | python3 .github/scripts/action_policy.py --check-settings
```

GitHub-owned actions remain enabled for platform features. The repository gate checks individual
GitHub-owned dependencies too. Third-party patterns use `owner/repository@*` to allow a reviewed
commit update within a repository while GitHub separately enforces a full SHA. Verified
Marketplace publishers have no blanket exception.

## Recovery

Check Dependabot, Pages, maintenance and release paths in the inventory before enforcement.
Verify normal PR gates after the change. If a previously permitted flow stops, the owner can
restore the saved selected-actions response and rerun the blocked check. Keep SHA enforcement
active. Review the exact dependency and fix the list before applying it again. A new dependency
without review stays blocked. Use a signed local PR with the existing checks for recovery.

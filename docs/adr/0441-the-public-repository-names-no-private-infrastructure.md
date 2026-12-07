# ADR-0441 — The public repository names no private infrastructure, and gitleaks rules hold the line

- **Status:** Accepted
- **Date:** 2026-12-07
- **Deciders:** Repository owner (@greluc) — option "generic rules in the repository, the personal
  denylist only local", chosen 2026-12-07; amendment 1: option "the hook runs both, gitleaks
  required", chosen 2026-12-07
- **Related:** spec REQ-SEC-094 ([`security-and-access.md`](../specs/security-and-access.md)) ·
  [ADR-0315](0315-the-small-required-gates-run-as-one-job-and-for-real-in-the-merge-group.md) (the
  commit gates) · [ADR-0390](0390-every-formatter-runs-from-spotless-and-a-pre-push-hook-holds-every-agent-to-it.md) (the pre-push hook) ·
  `.gitleaks.toml` · `.githooks/pre-push`

## Context

The repository is public, and so is every commit it ever held. Its secret scan, gitleaks with the
default rules, looks for credentials. A review of the whole tree and history found none, but it
found what the default rules do not look for: addresses and names of private networks and hosts, a
cloud-init file with real SSH public keys and a workstation name, links into a private file share,
a plan describing a private network, and which open hardening step production still carried. None
of it is a credential; all of it helps someone who targets the deployment or its owner, and none of
it is needed to understand a decision or run a procedure.

Removing the details once does not keep the next runbook from writing a host's address down. Some
details have a recognisable shape (an address, a profile path, a key, a share link) that a rule can
find in any repository. Others, such as the owner's own domain or a host's provider name, are only
recognisable as a list of the real values, and a committed list would publish what it protects.

## Decision

1. **The repository writes no private infrastructure or personal detail** (REQ-SEC-094): addresses
   are documentation ranges or the docs' private range `10.0.0.0/16`, hosts are named by role,
   workstations, people and private shares not at all, and the live state of open hardening steps
   stays the operator's record. Risks and decisions stay public.
2. **`.gitleaks.toml` carries five rules beside the defaults:** `private-share-link`,
   `workstation-user-path`, `ssh-public-key-identity`, `ipv4-address` and `ipv6-address`. The two
   address rules cover prose, configuration and script files (`md`, `txt`, `adoc`, `yaml`, `j2`,
   `toml`, `ini`, `cfg`, `conf`, `sh`, `ps1`, `py`), where these details are written down; Java,
   JSON and other code and fixtures use addresses as test data and stay out. Each rule's allowlist
   admits what the repository legitimately uses: the documentation ranges, loopback, link-local,
   the compose and Podman networks, the private blocks' base addresses, public resolvers, Java
   versions, the library versions of the version catalog and the dependency-pin table, and RFC,
   ISO and OIDC section numbers. `scripts/check-gitleaks-rules.test.sh` plants a
   line for each catch and each pass, and the commit gates run it before the scan.
3. **Values only a list can find stay in the clone.** A clone may hold
   `.git/info/gitleaks-denylist.toml` in its common git directory, a gitleaks configuration that
   extends `.gitleaks.toml` with its owner's own values. Every worktree of the clone shares it, and
   no commit can carry it. The pre-push hook scans the pushed commits with it, refuses the push on a
   match, and refuses it when the file exists but gitleaks is not on `PATH`, so a denylist never
   silently stops working.
4. **A deliberate exception is marked where it stands**: `gitleaks:allow` on the line, or a
   fingerprint in `.gitleaksignore`, both visible in review.

## Consequences

- The commit gates scan with the base commit's configuration (ADR-0315), so the rules gate the pull
  requests opened after this one merges.
- A `workflow_dispatch` run of the commit gates scans the whole history with the rules and reports
  every detail an earlier commit still holds.
- A four-part number that is neither a Java version nor a marked section number, or a test that
  needs an address outside the admitted ranges, is reported; its author marks it as an exception.
- An address in Java code or a JSON fixture is not reported; review and the local denylist cover
  those files.
- A clone that keeps a denylist needs gitleaks on `PATH`.

## Alternatives considered

- **Commit the denylist of real values.** Rejected by the owner: the list would publish exactly
  what it is meant to keep out.
- **Run the address rules over every file.** Rejected: the Java tests and JSON fixtures use
  addresses as data and would bury a real finding under exceptions.
- **Rely on review alone.** Rejected: the details found were written by reviewed changes and stayed
  for months.

## Amendment 1 (2026-12-07) — the hook runs the repository's rules, and every push needs gitleaks

A denylist that extends `.gitleaks.toml` (decision 3) refuses pushes the commit gates accept:
gitleaks' `[extend]` carries the extended configuration's rules and their own allowlists, but not
its global `[[allowlists]]`, so the self-test of the rules, the log-masking tests and the sample
fixtures are reported. And the commit gates report a detail only after the push, when the commit is
already public on its branch.

Amended decision:

- The pre-push hook scans every pushed range with the working tree's `.gitleaks.toml`, then, when
  the clone holds one, with its denylist, and refuses the push on a finding of either before
  `spotlessCheck`.
- The denylist holds only its own rules, without `[extend]`. This replaces the `[extend]` sentence
  of decision 3.
- A push that carries commits needs gitleaks on `PATH`, with or without a denylist. A branch
  deletion needs none. This replaces the last consequence.

Consequences:

- Every clone and every agent environment, a cloud session included, installs gitleaks before its
  first push.
- The hook judges a branch by the branch's own `.gitleaks.toml`, the commit gates by the base
  commit's. The two differ only for a branch that changes the rules, which the gates still catch.

Alternative considered: **fix only the template** and leave the repository's rules to the commit
gates. Rejected by the owner: a finding would still become public before anything reports it.

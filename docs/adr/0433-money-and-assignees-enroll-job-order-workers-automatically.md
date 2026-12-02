# ADR-0433 — Money and assignees enroll job-order workers automatically

- **Status:** Accepted
- **Date:** 2026-12-02
- **Deciders:** @greluc
- **Related:** REQ-ORDERS-080 (`docs/specs/orders-assignee-notes.md`) · REQ-ORDERS-047,
  REQ-ORDERS-051, REQ-ORDERS-059, REQ-ORDERS-074 · [ADR-0301](0301-being-a-job-order-assignee-grants-read-visibility-of-the-order.md),
  [ADR-0357](0357-optional-auec-bank-effects-use-a-thin-composition-adapter.md)

## Context

An order's Bearbeiter list and its Staffel support were maintained by hand only. In practice the
account that pays a Kartellbank deposit into an aUEC order, or records a Staffel's money commitment,
works on that order, and the Staffel of a new Bearbeiter supports it. Members kept forgetting both
steps, so the support panel and „Ich bearbeite" lagged behind the real work.

Three triggers have to reach one rule: the manual assignment, a Bank decision that posts a linked
deposit, and a money-commitment write. The Bank decision runs in the Bank's transaction and reaches
the order module only through `JobOrderBankEffects`, composed at the application root (ADR-0357).

## Decision

1. **One entry primitive.** Every new assignee entry — manual or automatic — goes through
   `JobOrderAssigneeEntries.add`, which writes the entry, its notice and its audit event and then
   lets the assignee's Staffel follow (`JobOrderAssigneeSupport`). The caller holds the shared Profit
   hierarchy lock and the order row (`FOR NO KEY UPDATE`); the manual add now takes both too, with
   the order's material scopes between them as a support edit does, so adds of one account
   serialize on the row instead of racing the entry's unique key, and a material claim enrolling
   the same Staffel waits on the scope instead of deadlocking on the participation lock.
2. **The Staffel follows only when the choice is unique.** The candidates are the assignee's direct
   active units that may support the order (eligible Profit Staffel, not the responsible unit),
   including one already supporting it. Exactly one candidate that is not yet active is enrolled
   through the existing participation command, under its participation lock; none or several leave
   the support alone, so the rule never guesses between Staffeln.
3. **Money makes an assignee only once it is effective.** The depositor of a provision deposit
   becomes an assignee when `JobOrderLinkedMoneyEffects` applies a `POSTED` or `AUTHORISED`
   decision, inside the Bank's transaction, so a rejected, cancelled or rolled-back decision assigns
   nobody. A commitment's recorder becomes an assignee when the commitment is opened or revised.
   Only an active account counts; a written name or a plain holder never does. No new module edge
   is needed: the trigger stays behind the existing `JobOrderBankEffects` seam.
4. **Each automatic step is its own audit event** (`JOB_ORDER_ASSIGNEE_AUTO_ADDED`,
   `JOB_ORDER_PARTICIPATION_AUTO_ENROLLED`), so the audit viewer tells a member's decision from the
   rule's, and `basetool_job_order_auto_enrollments_total{kind}` counts committed steps.

## Consequences

- The Bearbeiter list and the support panel reflect who pays and who works without a manual step;
  peers see both through the existing `assignees` and `participations` live-sync sections.
- A Bank confirmation that posts a deposit now also writes an order assignee entry and possibly a
  participation in its transaction; an infrastructure error there rolls the confirmation back, as
  every other coupled order effect does (REQ-ORDERS-074).
- The manual assignment holds the order's material scopes and its row for the length of its
  transaction and reconciles those scopes at commit, as the explicit support enrollment does; it
  competes with other order writes for those locks, which the order's other edits already do.
- A member of several eligible Staffeln brings none; their Staffel enrolls by hand as before.

## Alternatives considered

- **Enroll every eligible Staffel of the assignee** — would enroll Staffeln that do not work on the
  order and is hard to undo in bulk.
- **Prefer the Staffel that already supports the order** — hides the ambiguity instead of leaving
  the choice to the members.
- **Assign the depositor at submission** — a rejected or cancelled request would leave an entry for
  money that never arrived.
- **A domain event handled after commit** — the automatic step would run outside the trigger's
  transaction and could be lost or duplicated; the rule needs the trigger's locks to stay race-free.

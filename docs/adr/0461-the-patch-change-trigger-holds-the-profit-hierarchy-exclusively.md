# ADR-0461 — The patch-change trigger holds the Profit hierarchy exclusively

- **Status:** Accepted
- **Date:** 2026-12-19
- **Deciders:** @greluc
- **Related:** [patch-change spec](../specs/patch-change.md) (REQ-PATCH-014, REQ-PATCH-065) ·
  [orders spec](../specs/orders-core.md) (REQ-ORDERS-055) ·
  [ADR-0380](0380-the-patchchange-module-records-patch-changes-and-runs-their-effects.md) ·
  [ADR-0382](0382-patch-effects-are-excepted-from-the-invalid-responsibility-gate.md) ·
  [ADR-0229](0229-exchange-stock-writes-take-an-advisory-lock-per-lot.md) ·
  [backend concurrency](../agents/backend-concurrency.md)

## Context

A patch change runs every effect in one transaction. The stock wipe plans its rows like any stock
write: the shared hierarchy lock, the material scopes, one advisory lock per lot, then the rows.
Every advisory lock occupies a slot of PostgreSQL's shared lock table, which holds
`max_locks_per_transaction × (max_connections + max_prepared_transactions)` entries. A Lager-wide
wipe takes one lock per lot of the whole Lager, so the table bounds how much stock a patch change
can wipe at all, and a wipe that grows past it fails with `out of shared memory` and rolls the whole
patch change back.

The trigger also locks rows other paths lock: refinery orders, supply pledges, purchasing deals,
job orders, Bank resources, ships. Those paths and the trigger only stay free of deadlocks while
both take their locks in one order. Some paths locked their own row first and took the hierarchy
lock only later, when their stock booking began; the effects ran in bean order, which the classpath
scan decides.

## Decision

1. **The trigger takes the Profit hierarchy's lock exclusively** right after the history's lock
   and holds it until it ends. Every order write, every order-linked stock write and every
   organisational change takes that lock in shared or exclusive mode before its own rows, so none
   runs beside the trigger.
2. **Under the exclusive hold a stock write takes no lot lock.** No other transaction can hold one,
   because every lot lock is taken after the shared hierarchy lock. `InventoryOrderWrites` asks the
   order-write observer whether its transaction holds every stock write off and then plans the lots
   without locking them. A wipe's lock count grows with its material scopes and rows, not with the
   Lager's lots.
3. **Every path that locks a row the trigger also locks takes the hierarchy lock before that row**:
   the web and exchange refinery-order writes, the decisions on a supply pledge, a purchasing deal's
   lock, the job-order money notice guard, the account erasure and the account merge. Their order
   then matches the trigger's: hierarchy before rows.
4. **The effects run in one fixed order**, set by `@Order` from `PatchEffectOrder`: stock, the loaner
   locks of every member whose ships or active loadouts a later effect touches, ships, refinery orders, money, reputation, active loadouts, home-location phase. It follows the backend's lock order of
   lots and rows before loaner grants, member loaners and ships.

## Consequences

- A patch change waits for running order writes to end and holds every new one off until it
  commits; such a write waits on the hierarchy lock and then runs on the changed state. The trigger
  is a rare admin action with an 80-second response budget, so the pause is short and visible.
- A wipe of the whole Lager no longer depends on the lot count of the Lager fitting the lock table.
- The stock wipe's planned rows cannot change between its plan and its row locks.
- A new path that locks a row the trigger locks must take the hierarchy lock first; the lock-order
  tests of each path and the concurrency notes say so.
- The account erasure and merge stop forming a lock cycle with order writes that hold the
  hierarchy lock and then wait for a row the erasure or merge prepared.

## Alternatives considered

- **Only a larger lock table.** Raising `max_locks_per_transaction` moves the bound but keeps it,
  and it costs shared memory on every connection slot; it is kept as a margin, not as the fix.
- **Wiping in several transactions.** Breaks the all-or-nothing contract of REQ-PATCH-005.
- **One lock for the whole Lager in place of the lot locks.** Serialises every stock write of every
  member against each other, not only against the trigger.
- **Exclusive hold without repairing the paths.** A path that locks its row before the hierarchy
  lock deadlocks with an exclusive trigger that locks the same row.

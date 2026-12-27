# ADR-0503 — The backend keeps the idempotency key of a write that only adds

- **Status:** Accepted
- **Date:** 2026-12-26
- **Deciders:** Repository owner (@greluc)
- **Related:** spec REQ-XCH-045, REQ-XCH-020, REQ-XCH-021 ([`external-exchange.md`](../specs/external-exchange.md)) · [ADR-0221](0221-redis-grows-to-768-mb-and-holds-a-bounded-exchange-partition.md)

## Context

The gateway caches the answer to a write for one hour under the client's `Idempotency-Key`. It can
only cache an answer it received. When the relay times out after 30 seconds, the connection breaks or
the gateway fails, the backend may have committed already, and the client's retry under the same key
runs the write again.

Most writes bear that. A lot is set to a quantity, a blueprint is added once, an op on an entry carries
its version. A `book-in` into an organisational unit's stock has none of this: it only adds, so 50 SCU
sent twice are 100 SCU. Bank raises and job-order creates had the same problem and keep the key in a
column of the row they create. A change set creates up to 500 rows, or none, and has no such row.

## Decision

1. **The backend keeps the key of an org-stock change set in a table of its own,
   `exchange_keyed_write`,** unique per member, client and key, with a SHA-256 of the ops and the
   result. The row is written in the transaction of the ops, so either both exist or neither. The hash
   covers the ops without their absent fields and with the rest sorted by name, so an optional field a
   release adds does not make an honest repeat look like another request.
2. **The gateway relays the key in the header the two existing routes use**
   (`X-Exchange-Idempotency-Key`). A backend that gets none books as before, so either side can be
   deployed first.
3. **An advisory lock per member, client and key orders two requests.** The second waits until the first
   ends and then reads its row. The wait is bounded by the pool's lock timeout and ends in the
   retryable `409 PESSIMISTIC_LOCK`.
4. **Another content under the key is refused with `422 IDEMPOTENCY_KEY_REUSED`,** the code the gateway
   uses. The gateway does not cache this refusal. Its text and the client documentation tell a client
   that meant a repeat to read the entries first, because a fresh key books again. Bank raises and
   job-order creates keep answering with what they created first.
5. **Only a set that applied something is kept.** Repeating one that applied nothing cannot double
   anything. The gateway still answers its repeat from its cache for an hour, as it does every `2xx`; a
   client that wants it evaluated again uses a new key.
6. **The result is kept without the client's op ids.** They are free text, and the repeat brings them
   along. What remains is counts, positions, outcomes, reason codes and the patch change of a refusal.
7. **Rows live 7 days.** A client retries within minutes, or after a weekend at the latest when the
   device was off. The 90 days of the journal would keep member data longer than any retry needs. The
   nightly `exchange_change_retention` run purges them.
8. **A repeat gets the first result whatever happened since:** after an undo, after a change to the
   entries, and after the member lost the unit or the right. It says what the request did, not what the
   pool holds, and it shows nothing beyond counts, positions, outcomes and reason codes.
9. **`ExchangeKeyedWrites` knows nothing of org stock.** It takes the key, the operation, the content and
   how to keep and restore the result, so another write that only adds can use it. Only org stock does.

## Consequences

- A lost answer costs a retry and no correction by hand.
- Each org-stock change set with a key costs one lock, one read and one insert more.
- A release that renames or removes a field of an op, or fills an absent one with a default, changes
  the hash, and a retry across that deployment is refused with `422`. A client that then took a fresh
  key would book twice. `ExchangeKeyedWritesTest` pins the hash of a sparse set and of one with every
  field, and fails when that one leaves a field out, so such a change fails the build.
- Repeats are visible as the outcome `replayed` of `basetool_exchange_writes_total`.
- A mass change held for confirmation carries the key through the staging, the member's session and the
  confirmation.
- Member data gets a new place: privacy text, retention table, Art. 15 export and account merge name
  it.

## Alternatives

- **A longer cache in the gateway.** Rejected: it never saw the answer that was lost.
- **Marking the key in the gateway before the relay.** Rejected: after a crash nobody knows whether the
  write committed. The client would have to be refused, or the double booking risked.
- **A column on `inventory_item` or `exchange_journal`.** Rejected: a set writes many rows, some of them
  merge into existing ones, and the journal keeps its rows for 90 days and no result.
- **A natural key of a book-in** (holder, material, place, quality, amount). Rejected: two equal
  deliveries in one day are ordinary.

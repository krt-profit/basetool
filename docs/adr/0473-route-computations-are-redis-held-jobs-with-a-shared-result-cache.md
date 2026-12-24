# ADR-0473 — Route computations are Redis-held jobs with a shared result cache

- **Status:** Accepted
- **Date:** 2026-12-21
- **Deciders:** Repository owner (@greluc)
- **Related:** spec [`trade-routes.md`](../specs/trade-routes.md) (REQ-TRADE-039…044) · #3459 ·
  #3461 · #3466 · #3472 · #3475 · #3489

## Context

A route search over up to 10 stops is CPU-bound and runs for seconds up to a minute. Members
refine routes in many small edit steps, often with the same inputs as other members. The backend
runs several replicas of 3 CPUs each behind the frontend; the exchange clients have no live-sync
socket and have to poll. A blocking request would hold a servlet thread and a proxy timeout for a
search's whole run, and would show no intermediate result.

## Decision

1. **Every computation is a route job:** `202` with a job id; owner, channel, status, input
   fingerprint, data version, result and intermediate results live in **Redis** and expire 30
   minutes after the job ends. The keys carry the backend's version and build time, so an update
   starts with an empty store. A lease ends a job as aborted when its backend dies. Only the member,
   through the channel that started it, reads, stops or saves from a job.
2. **The job store is the result cache, shared across members:** a matching finished job of the
   last 10 minutes answers at once, a matching running job is joined. The fingerprint covers every
   effective input and a route holds no member data.
3. **Delivery:** a live-sync topic per member signals status changes; the page fetches with
   `krtFetch`, polls while the socket is down, and replaces intermediate results in place. The
   exchange polls the same job resource.
4. **Bounds:** a 60-second deadline with the best route so far, a stop control, a per-member
   budget counted in Redis per clock minute, and **lanes**: a search lane with two short slots and one long slot (web jobs
   first in its queue, exchange searches on at most one short slot), and a fast lane for the edit
   blocks that neither counts as a search nor cancels one. One search per member and channel, two
   edit steps per member and replica, and the 40 newest jobs of a member stay readable, since the
   shared Redis evicts nothing.
5. **Edit steps name a base**: a readable job of the same member and channel, or a flight. The job
   layer resolves it and feeds the stateless engine; the client sends only what changes.
6. **A snapshot per data version** on each replica gives every job one consistent data state.

## Consequences

- No request thread waits on a search; replicas share the cache and the job state through Redis.
- A second identical request costs nothing; members see intermediate results within a second or
  two.
- The lanes and their queues belong to a replica; the budget, the one search per member and channel
  and the cache hold across replicas. Without Redis, or when it does not answer within 2 s, route
  jobs answer `503`.
- Job state is transient: an expired job is gone, and an edit on it falls back to re-planning
  without a base.
- Lanes and budgets need their own metrics and alerts; the jobs are not audited (they change no
  stored state).

## Alternatives considered

- **Synchronous requests:** a held thread and proxy timeout per search, no intermediate results,
  nothing for the exchange to poll.
- **A per-member cache:** the same computation repeated for every member.
- **Jobs in PostgreSQL:** durable state the jobs do not need, and write load on every progress step.
- **First-come search slots shared with clients:** a client could starve the web; clients hold at
  most one slot and wait behind web jobs in the long slot.

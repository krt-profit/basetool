# ADR-0467 — The catalogue has an anonymous public route

- **Status:** Accepted
- **Date:** 2026-12-20
- **Deciders:** Repository owner (@greluc)
- **Related:** spec [`catalogue-exchange.md`](../specs/catalogue-exchange.md) (REQ-CATX-002,
  REQ-CATX-014, REQ-CATX-015, REQ-CATX-016, REQ-CATX-017) · REQ-OBS-027 ·
  [ADR-0344](0344-game-texts-and-game-media-never-leave-the-basetool-to-third-parties.md) ·
  [ADR-0465](0465-the-catalogue-reaches-clients-in-a-member-and-a-public-variant.md) ·
  [ADR-0466](0466-catalogue-domains-are-delivered-as-versioned-snapshots.md) · #3073 · #3087 ·
  #3100 · #3106 · #3109

## Context

ADR-0465 builds a `public` variant of every catalogue domain beside the `member` one, and leaves
its delivery to an anonymous route of its own. Users of an exchange client who have no Basetool
account should get the public P4K facts without parsing game files. The wayfinder first chose
members only (#3073), then no public query (#3087); the owner reversed both (#3106). An anonymous
route on the internet-facing gateway is a new attack surface: no token, no scope, no member to
hold responsible.

## Decision

1. **The public variant is served anonymously** on the ingest gateway at
   `/catalog/v1/public/{domain}` (entry point) and `/catalog/v1/public/{domain}/v/{version}/{page}`
   (pages), `GET` and `HEAD` only, for the built domains (`manufacturers`, `items`).
2. **Its own filter chain.** `/catalog/**` has a security chain of its own, without the resource
   server: no session, no CORS, the gateway's security headers; CSRF protection stays on, which
   only GET and HEAD pass. An `Authorization` or
   `DPoP` header is ignored, never answered with `401`. Every other path or method below
   `/catalog` is `404`.
3. **A switch, off by default and off in production.** `app.exchange.public-catalog.enabled`
   (`BASETOOL_EXCHANGE_PUBLIC_CATALOG_ENABLED`). Switched off, every `/catalog/**` request is
   `404` with `Cache-Control: no-store` before anything is relayed. Only the owner switches it on;
   it may be turned on once the limits of decision 9 (REQ-CATX-017) and the correction markers of
   #3100 have shipped.
4. **The registry's global exchange switch applies.** Switched off there, the backend answers
   `503 EXCHANGE_DISABLED`, passed on with `no-store`.
5. **The gateway relays as itself.** The backend serves the public variant only to the gateway's
   own service identity (`ROLE_INGEST_GATEWAY`), never to a member token and never on behalf of a
   member. The relay sends the gateway bearer, `Accept` and the correlation id, nothing of the
   caller, through a circuit breaker and a bulkhead of its own.
6. **Fail closed on the contract.** Each answer is checked against the public schema, which pins
   `variant` to `PUBLIC`, the public page paths and the P4K-only attribution; a member answer is a
   broken contract and becomes `502`, never a leak.
7. **Edge caching follows the snapshot model** (ADR-0466): the entry point is
   `public, max-age=300` with the version as a strong ETag and `304`; a page is
   `public, max-age=604800, immutable`; an expired version `410` is `public, max-age=3600`; `404`,
   `502` and `503` are `no-store`. Edge caches keep only pages. Query strings are never read.
8. **#3100 merges before any #3109 change.** The public rows carry the correction markers of
   #3100; without them a corrected value would reach anonymous clients unmarked.
9. **The gateway limits the route per network and in total** (REQ-CATX-017): 120 requests per
   minute per network (IPv4 `/32`, IPv6 `/64`) in memory, 1200 per minute for the whole route,
   and 50 entry-point transfers per network, domain and UTC day, counted in Redis under a
   day-salted HMAC pseudonym of the network with a key only the gateway holds. A `304` is free;
   the cap fails closed when Redis cannot count. The address never reaches Redis, a log or a metric.
   The route's metrics, alerts and the probe of the switched-off route are REQ-OBS-027.

## Consequences

- The public variant's page paths start with `/catalog/v1/public/`; versions built with the member
  prefix are deleted and rebuilt.
- The edge cache is a slice of its own; the switch stays off until the limits (decision 9), their
  monitoring and #3100 have shipped.
- The network pseudonym is personal data under the GDPR: it is listed in the record of processing
  activities and the privacy notice, kept at most 25 hours in Redis and 31 days in the logs.
- Accepted residual risks:
  - anyone can copy the public P4K facts, which the CIG fan-content terms address and the owner
    accepted (#3106);
  - an anonymous route invites load; the bulkhead, the switch and the limits of decision 9 bound
    it;
  - a carrier-grade NAT shares one IPv4 address among many users, who then share one limit and one
    cap; the conditional `304` stays free for them.

## Alternatives considered

- **The member route with an anonymous scope:** would weaken the token gate every member route
  relies on.
- **Serving the public variant from the frontend or a static bucket:** a second public surface
  with its own hardening, beside the gateway that already faces the internet.
- **A public query with filters** (#3085): an enumeration vector the snapshots avoid (ADR-0466).

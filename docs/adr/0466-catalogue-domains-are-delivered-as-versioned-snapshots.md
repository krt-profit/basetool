# ADR-0466 — Catalogue domains are delivered as versioned snapshots

- **Status:** Accepted
- **Date:** 2026-12-20
- **Deciders:** Repository owner (@greluc)
- **Related:** spec [`catalogue-exchange.md`](../specs/catalogue-exchange.md) (`REQ-CATX-*`) ·
  [`external-exchange.md`](../specs/external-exchange.md) (REQ-XCH-013) ·
  [ADR-0465](0465-the-catalogue-reaches-clients-in-a-member-and-a-public-variant.md) · #3078 ·
  #3081 · #3098

## Context

The member feeds of the exchange (REQ-XCH-013) page with a cursor and report changes since it. A
catalogue domain is large (about 12,000 items) and changes in bursts: after an import or sync, or
when a curator corrects a value. The gateway relays whole bodies, drops backend headers and caps a
body at 2 MiB. A cursor over the catalogue would let a client walk it in arbitrary steps.

## Decision

1. **Snapshots, no feed.** Each domain and variant has a version counter. The entry point
   `GET /exchange/v1/catalog/<domain>` names the current version, its pages and its freshness:
   - the build and change number;
   - the patch version and its origin;
   - the import run and its times;
   - the completeness per catalogue kind;
   - the last correction change.

   The pages `…/v/<version>/<n>` are immutable. No query, no cursor, no `hasMore`.
2. **The version rises only when the delivered content changes.**
   - A builder runs every 15 minutes, and only while no import or sync holds the catalogue's sync
     lock, so it never sees half a sync. A correction or a review decision reaches clients within
     15 minutes.
   - Each domain is built in one read-only transaction for both variants.
   - A variant gets a new version only when the SHA-256 over its pages and redirects differs from
     the current version's.
3. **Pages are built once and stored.**
   - One Postgres table holds the pages per domain, variant, version and page, as UTF-8 JSON
     bytes. Rows are ordered by `bt` and packed to at most 1 MiB or 1000 rows.
   - The pages survive restarts and need no rebuild on a read.
4. **Caching is the client's.**
   - The entry point is `private, max-age=300` with the version as a strong ETag, and `304` on
     `If-None-Match`.
   - Pages are `private, max-age=604800, immutable`.
   - The gateway sets these headers, because the relay drops the backend's.
5. **Old versions expire.** A version stays readable for 7 days after the next one appears, then
   answers `410 CATALOG_VERSION_EXPIRED`. A nightly job deletes it.
6. **Merges are published as redirects** `{fromBt, toBt}` on the entry point, chains resolved, so a
   client's stored references keep working.

## Consequences

- The catalogue departs from the REQ-XCH-013 cursor feed on purpose; the member feeds keep it.
- A client needs at most one entry-point request per five minutes and fetches pages only after a
  version change.
- The builder reads every domain every 15 minutes. That is cheap next to an import, and an
  unchanged domain writes nothing.

## Alternatives considered

- **A change feed with a cursor:** it is an enumeration vector, and it needs tombstones and
  retention per client.
- **Building pages on each request:** it repeats the same work per client and cannot promise
  immutable pages.
- **An event on every import, sync and correction:** precise, but every writer would have to
  publish it. The 15-minute tick under the sync lock gives the same guarantee with one mechanism.

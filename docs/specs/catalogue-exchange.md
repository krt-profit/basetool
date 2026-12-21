> **Doc type:** Living spec — kept in sync with `main`. Last reviewed: 2026-12-20.
> **Owner area:** CATX · **Related ADRs:** ADR-0344, ADR-0448, ADR-0454, ADR-0465, ADR-0466, ADR-0467

# Catalogue exchange

## Context & goal

Approved exchange clients read the Basetool's game catalogue: the P4K values the Basetool holds,
corrected by its curators and by scmdb, with the SC Wiki values and display names for members. The
catalogue is cut into **catalogue domains**, each fetched and granted as a unit, delivered as
versioned snapshots. Access and variants are decided in ADR-0465, delivery in ADR-0466; the
exchange gateway's general rules are in [`external-exchange.md`](external-exchange.md) (REQ-XCH-*).
The developer reference is
[`docs/exchange/resources/catalog-domains.md`](../exchange/resources/catalog-domains.md).

The decisions come from epic #2900, the wayfinder map #3072 and its tickets (#3073, #3074, #3078,
#3080, #3081, #3084–#3089, #3106).

## Requirements

### REQ-CATX-001 — each catalogue domain is granted by its own read scope

The member route `GET /exchange/v1/catalog/<domain>` and its pages need the scope
`exchange.catalog.<domain>.read`, granted per client in the registry (default deny). The gateway's
route table and the backend's `@exchangeGate` both check it; a client without it gets
`403 SCOPE_MISSING`, with no hint which other domains it holds. Every catalogue scope shows one
consent line, `xchConsentCatalogRead` (REQ-XCH-005). The domains served:

| Domain | Scope | Rows |
| --- | --- | --- |
| `manufacturers` | `exchange.catalog.manufacturers.read` | one per manufacturer |
| `items` | `exchange.catalog.items.read` | one per game item |

A client gets a catalogue scope only with the limits, the access log and the alert of REQ-CATX-014 in force.

### REQ-CATX-002 — each domain has a member and a public variant

Each domain is built in two variants (ADR-0465). The member route serves `member`; the anonymous
public route serves `public` (REQ-CATX-016).

- **`public`** takes a value only when the P4K import attested its origin `UNENCRYPTED` for the
  value the column holds now (REQ-P4K-085). A value without an attestation — a UEX or SC Wiki value,
  or one another writer replaced — is never public. A row is public only if it holds at least one
  public value and neither an administrator nor the P4K review hid it. Public rows carry no
  `visibleInBasetool` and no `sources`.
- **`member`** adds the values of origin `ENCRYPTED`, the SC Wiki values and the display names (the
  English `name`, never `name_de`).
- **Never**, in either variant: UEX-only columns, bookkeeping (sync stamps, run ids, `version`,
  timestamps of the row itself), raw admin columns, evidence JSONs (a correction's evidence link is
  REQ-CATX-015's), game texts other than display names, media, the author of a correction.

Both variants carry the corrected values; there is no raw-only variant. Each row marks its corrected
values (REQ-CATX-015).

### REQ-CATX-003 — every row carries the shared row parts

- `bt` — the Basetool id, always present; `guid` — the P4K GUID, or `null` for a row the P4K does
  not know.
- `retired` — `{reason, at}` or `null`. The leading source decides: the P4K for a row it knows
  (`P4K_HIDDEN` from the review, `P4K_DELETED` from the orphan sweep), else the SC Wiki
  (`SC_WIKI_DELETED`), else UEX (`UEX_DELETED`). A retired row is delivered in full. In `public`
  only `P4K_DELETED` appears, since hidden rows are left out.
- `visibleInBasetool` (member) — whether the Basetool shows the row: not hidden by an
  administrator and not retired.
- `sources` (member) — `P4K` and `SC_WIKI` where the row carries that source's identity, else
  `UNKNOWN`; UEX is never named.
- A reference to another domain's row is `<target>Bt` beside `<target>Guid`.
- `corrections` — the markers of the row's corrected values (REQ-CATX-015), always present, empty
  when the row delivers none.

### REQ-CATX-004 — the entry point names the current version

`GET /exchange/v1/catalog/<domain>` answers the current version of the domain's `member` variant
(`catalog-entry.schema.json`):

- `version` — also the strong `ETag`;
- `generatedAt`, `rowCount`, `pageCount` and `pages` — the page URLs in order;
- `build` — version and change number;
- `patch` — version and origin;
- `importRun` — id, export and apply time of the latest applied P4K import;
- `completeness` — per catalogue kind;
- `lastCorrectionChangeAt`;
- `attribution` (REQ-CATX-009) and `redirects` (REQ-CATX-008).

The answer is `Cache-Control: private, max-age=300`; `If-None-Match` with the current ETag answers
`304` without a body. Before the first snapshot of a domain exists the route answers
`503 CATALOG_NOT_READY` with `Retry-After: 900`.

### REQ-CATX-005 — pages are immutable and bounded

`GET /exchange/v1/catalog/<domain>/v/<version>/<n>` answers page `n` (from 1) of a version
(`catalog-page.schema.json`): rows ordered by `bt`, packed until the next row would push the page
body past 1 MiB, at most 1000 rows. A page takes no query parameter and holds no cursor and no
`hasMore`. It is `Cache-Control: private, max-age=604800, immutable`. A version above the current
one, or a page number beyond `pageCount`, answers `404`. A single row over 1 MiB fails the build.

### REQ-CATX-006 — a version rises only when the delivered content changes

A builder runs every 15 minutes, only while no import or sync holds the catalogue's sync lock, and
builds each domain in one read-only transaction for both variants. A variant gets the next version
only when the SHA-256 over its page bodies and redirects differs from its current version's; the
previous version is then marked superseded. Freshness metadata alone never raises a version. A
finished import or sync, a correction and a review decision therefore reach clients within 15
minutes.

### REQ-CATX-007 — a superseded version expires after seven days

A superseded version stays readable for 7 days, then its pages answer
`410 CATALOG_VERSION_EXPIRED`, telling the client to fetch the entry point again. A nightly job
deletes the expired versions with their pages.

### REQ-CATX-008 — merges are published as redirects

When two rows of a domain are merged, the retired id stays as an alias of the surviving row in the
kind's redirect table (`game_item_redirect`, `manufacturer_redirect`, `ship_type_redirect`,
`material_redirect`); a later merge of the survivor repoints its aliases. The entry point lists the
domain's redirects as `{fromBt, toBt}`, each naming the final survivor, so a client's stored
references keep working.

### REQ-CATX-009 — every entry point carries its attribution

`attribution` lists one entry per source: `{source, credit, url, license}`.

- **P4K** — credit "Star Citizen®, Cloud Imperium Games"; the CIG fan-content terms as URL and
  licence.
- **SC Wiki** (member only) — credit to the Star Citizen Wiki contributors, `api.star-citizen.wiki`,
  licence `CC-BY-NC-SA-4.0`.

### REQ-CATX-010 — the catalogue schemas join the guards of ADR-0344

- The builder and its DTOs live in the backend `exchange` module (`exchange.internal.catalog`) and
  read the catalogue only through its `api`, so the getter rule of REQ-XCH-050 applies unchanged.
- Every leaf of a `catalog-*` schema and of `attribution.schema.json` is listed in the field
  ratchet with its class and its `ORIGIN`: `UNENCRYPTED`, `ENCRYPTED`, `PER_VALUE` (decided per
  value by REQ-CATX-002) or `BASETOOL` (made by the Basetool itself).
- The classes `DISPLAY_NAME` and `CURATOR_TEXT` are member-only; a correction's reasons and evidence
  are `CURATOR_TEXT`.
- A contract test proves each `$defs/public` row schema a strict subset of its `$defs/member` row
  schema, without a member-only class and without origin `ENCRYPTED`.
- Enums are `UPPER_SNAKE_CASE` and know `UNKNOWN`; timestamps are RFC 3339 UTC; GUIDs are lower
  case.

### REQ-CATX-011 — the manufacturers domain

A manufacturer row carries, besides REQ-CATX-003:

| Field | Value | Variant |
| --- | --- | --- |
| `code` | the code, e.g. `AEGS` | public when attested `UNENCRYPTED`, else member |
| `name` | the English display name | member |
| `itemManufacturer`, `vehicleManufacturer` | the SC Wiki's flags | member |

### REQ-CATX-012 — the snapshot builder is measured

- `basetool_exchange_catalog_snapshot_builds_total{domain,outcome}` counts the builds per domain
  (`manufacturers`, `items`) by outcome (`new_version`, `unchanged`, `failed`), registered at zero
  for every domain and outcome.
- `basetool_exchange_catalog_snapshot_version{domain,variant}` holds the current version.
- `basetool_exchange_catalog_page_bytes_max{domain}` holds the largest page of the current member
  version.
- `basetool_exchange_catalog_snapshot_checked_timestamp_seconds{domain}` holds the start of the
  domain's last build tick that did not fail.
- `basetool_exchange_catalog_source_changed_timestamp_seconds` holds the later of the latest applied
  P4K import and the last P4K correction change, read on every build tick.
- `ExchangeCatalogSnapshotBuildFailing`, `ExchangeCatalogSnapshotStale` and
  `ExchangeCatalogPageNearRelayCap` alert on them, and the row „Catalogue" of the Exchange
  dashboard shows them.
- The build and the retention job are scheduled jobs (`ScheduledJob`, `TaskMetrics`) and join the
  `ScheduledJobStale` alert. The reads of the catalogue are measured by REQ-CATX-014.

### REQ-CATX-013 — the items domain

An item row carries, besides REQ-CATX-003 (the SC Wiki counts as a source once it synced the item):

| Field | Value | Variant |
| --- | --- | --- |
| `className` | the P4K class name | public when attested `UNENCRYPTED`, else member |
| `name` | the English display name | member |
| `manufacturerBt`, `manufacturerGuid` | the manufacturer | public when `manufacturer_id` is attested `UNENCRYPTED`, else member |
| `type`, `subType`, `size`, `grade`, `itemClass`, `mass` | the item's values | each public when attested `UNENCRYPTED`, else member |
| `kind` | the Basetool's item kind | member |
| `unobtainableSince` | since when an administrator marks the item unobtainable (REQ-P4K-048) | member |
| `stats[]` | `{property, value}`, the stored stat base values (REQ-P4K-030) and item facts (REQ-P4K-111), ordered by `property` | each P4K value public when its own origin is `UNENCRYPTED`; SC Wiki values member |
| `defaultLoadout[]` | `{path, minSize, maxSize, types, flags, itemBt, itemGuid}`, the ports of the item's own default loadout (REQ-P4K-101), `path` the port names from the root joined with `/`, ordered by `path`; no display names | each port public when attested `UNENCRYPTED`, without `flags` |
| `defaultMounts[]` | `{vehicleGuid, editable, fixed}`, how often a vehicle's default loadout mounts the item (REQ-P4K-084) | each public when attested `UNENCRYPTED` |
| `ports[]` | `{container, ordinal, name, minSize, maxSize, types, flags, portTags, requiredTags}`, the ports the item's definition declares (REQ-P4K-112), ordered by `container`, then `ordinal`; a `name` can repeat; no display names | each port public when attested `UNENCRYPTED`, without `flags` |
| `tags[]`, `requiredTags[]` | the tags the item's attachment carries and requires (REQ-P4K-102), as the catalogue spells them; empty when none are stored | public when the item's tag row is attested `UNENCRYPTED`, else empty |

A public item row is left out when the P4K review hid it, when it is retired other than by the P4K
deletion, or when none of its public fields, stats, loadout ports, mounts, declared ports and tags is
attested `UNENCRYPTED`.
`visibleInBasetool` is `false` for a retired item; an item an administrator marks unobtainable stays
visible.

### REQ-CATX-014 — the catalogue has its own limits

A catalogue domain's entry point and pages are held to the catalogue limits alone, not to the
general per-minute buckets of REQ-XCH-023 (`app.exchange.limits.*`, overridable per registry
client):

| Limit | Default | Override, at most |
| --- | --- | --- |
| catalogue requests per client and member | 60 per minute | `catalogMemberRequestsPerMinute`, 600 |
| catalogue requests per client, over all its members | 600 per minute | `catalogClientRequestsPerMinute`, 6000 |
| transfers per client, member and domain | 10 per UTC day | `catalogTransfersPerDay`, 100 |

- **A transfer** is the first page read of a snapshot version by a client, member, domain and
  variant on a UTC day. Every further page read of that version on that day, the entry point and
  every `304` are free, so a full download, a retry or a resumed one costs one transfer.
- **A read that does not end in `200`** gives its transfer back, so the version counts again on
  its next read.
- **`resolve`** of kind `ITEM` counts against the `items` domain, one transfer per started block of
  500 references; other kinds and the locations are not counted. Both stay on the general
  per-minute buckets.
- Over a per-minute limit the answer is `429 RATE_LIMITED`; over the daily cap `429
  QUOTA_EXCEEDED` with `Retry-After` until the next UTC midnight; a cap that cannot be counted is
  `503 SERVICE_UNAVAILABLE` with `Retry-After: 30`. `RateLimit` and `RateLimit-Policy` on a
  catalogue answer describe the member's catalogue bucket.
- The daily counters live in Redis as `ingest:xch:catq:<client>:<member>:<domain>:<variant>:<day>`
  with one mark per counted version, `ingest:xch:catv:…:<version>:<day>`, both until the end of the
  following UTC day and inside the byte budget of REQ-XCH-023.
- The service document names a client's overrides as `catalogMemberRequestsPerMinute`,
  `catalogClientRequestsPerMinute` and `catalogTransfersPerDay` under `limits`.

**Every catalogue read is logged under a member pseudonym and measured per client.**

- The gateway writes one `INFO` line per read of an entry point or a page:
  `catalog read domain=… variant=… version=… page=… status=… bytes=…`, with `-` for a version or
  page the route does not carry. Its `userId` is `p:` and the member pseudonym, the first 16 hex
  characters of HMAC-SHA256 over the member's `sub` (UTF-8), keyed by
  `app.exchange.catalog-access.pseudonym-key` (`BASETOOL_EXCHANGE_CATALOG_PSEUDONYM_KEY`). No line
  of a catalogue read carries the `sub` or a token; `resolve` and every other exchange route keep the
  `sub` (REQ-OBS-001). The lines are kept 31 days, like every gateway log line.
- Under `prod` the gateway refuses to start while the key is blank or shorter than 32 characters;
  elsewhere a blank key draws a random key per process and logs a `WARN`, so pseudonyms do not
  survive a restart there.
- `basetool_ingest_exchange_catalog_requests_total{client_id,domain,variant,outcome}` counts the
  reads by outcome (`ok`, `not_modified`, `rate_limited`, `quota_exceeded`, `expired`,
  `not_found`, `not_ready`, `failed`), `basetool_ingest_exchange_catalog_transfers_total{client_id,domain}`
  the charged transfers, `resolve` included, and `basetool_ingest_exchange_catalog_bytes_total{client_id,domain}`
  the body bytes of reads answered `200`. Neither the member nor its pseudonym is a label
  (REQ-OBS-006).
- `ExchangeCatalogLimitSustained` (warning) fires per `client_id` when more than 10 catalogue reads
  an hour are refused `rate_limited` or `quota_exceeded` for two hours; a single burst stays
  silent. Its runbook lists the cut-offs from a lower limit to the global switch
  ([`monitoring/incident-response.md`](../../monitoring/incident-response.md#exchangecataloglimitsustained)).
- The Exchange dashboard's *Catalogue requests* row shows requests by domain and outcome,
  transfers per client and domain, the `304` share, refusals by reason and bytes per client.
- Privacy: processing activity A13 *Catalogue interface* ([`docs/privacy/processing-activities.md`](../privacy/processing-activities.md))
  and §3.10 of the privacy notice.

*`ExchangeCatalogAccessFilterTest`, `ExchangeCatalogOutcomeTest`, `CatalogMemberPseudonymsTest`,
`CatalogPseudonymKeyGuardTest`, `UserIdMdcFilterTest`, `ExchangeLimitFilterTest`,
`exchange_catalog_alerts_test.yml`.*

### REQ-CATX-015 — every row marks its corrected values

A row's `corrections` (`catalog-correction.schema.json`) list every live correction (REQ-P4K-093,
ADR-0454) whose corrected value the row delivers in its variant, ordered by export path and index:

- `pointer` — the JSON Pointer of the corrected field in the row, e.g. `/type`, `/stats/0/value`,
  `/defaultMounts/1/fixed`, `/ports/2/maxSize`; a correction of one list entry points at the list
  (`/tags`, `/requiredTags`, `/ports/2/portTags`) and names the entry in `index`. A declared
  port is found by its position in the export's `ports.ports` or by a unique `container`,
  `ordinal` or `name`; its `name`, `container`, `ordinal`, sizes and tag lists are marked, its
  `flags` only in `member`, its `types` not at all.
- `exportPath`, `index` — the correction's address in the p4kx export.
- `raw` — the value the latest applying import saw in the export, a plain JSON value; always the
  export's raw value, so for `grade` the export's integer while the row shows the letter.
- `since` — when the correction was made.
- `state` — `ACTIVE`, or `RAW_CHANGED` when the export's value moved away from the one the curator
  corrected.

The member variant adds `reason {de, en}` (an scmdb correction carries only scmdb's note in `en`, if
any), `evidence`, `source` (`CURATOR` or `SCMDB`) and `confirmedBuild` — the build of the latest
import that applied the correction. The author is never delivered. Where a curator and scmdb
correct the same value, only the curator's correction is marked.

A correction is marked only while the corrected value is in force: the latest applying import
reached the path and saw a raw value other than the corrected one. A correction of a field the
variant does not deliver — a loadout, a port or value the public variant withholds — is not
marked, nor is a correction of a game text: corrected names, descriptions and port display names
never leave the Basetool, and the display name `name` stays unmarked although `member` delivers
it. A correction of a record the P4K deletion retired is not marked either, since it rests.
Marking needs no scope or consent beyond the domain's own (REQ-CATX-001).

### REQ-CATX-016 — the public variant has an anonymous route

The ingest gateway serves the `public` variant without a token (ADR-0467):

- `GET` and `HEAD` `/catalog/v1/public/<domain>` answer the entry point
  (`catalog-entry.schema.json#/$defs/public`), `…/v/<version>/<n>` its pages (the domain's
  `*PublicPage` schema), for the domains of REQ-CATX-001. Every other path or method below
  `/catalog` answers `404`. Query strings are never read.
- The route has its own security chain without the resource server, session or CORS, with CSRF
  protection on; an `Authorization` or `DPoP` header is ignored, never answered with `401`.
- The switch `app.exchange.public-catalog.enabled` (`BASETOOL_EXCHANGE_PUBLIC_CATALOG_ENABLED`) is
  off by default and in production; switched off, every `/catalog/**` request answers `404` with
  `Cache-Control: no-store` before anything is relayed. With the registry's global exchange switch
  off, the route answers `503 EXCHANGE_DISABLED`.
- The gateway relays as its own service identity to
  `/api/v1/exchange/public/catalog/domains/<domain>`, which the backend serves only to that
  identity, never to a member token or on behalf of a member. The relay sends the gateway bearer,
  `Accept` and the correlation id, through its own circuit breaker and a bulkhead of 4 calls.
- Every answer is checked against its public schema, which pins `variant` to `PUBLIC`, the page
  paths to `/catalog/v1/public/` and the attribution to the P4K entry; any other body answers
  `502 BACKEND_RELAY_FAILED`.
- Caching: the entry point `public, max-age=300` with the version as strong `ETag` and `304` for a
  matching `If-None-Match`; pages `public, max-age=604800, immutable`; `410` `public, max-age=3600`;
  `404`, `429`, `502` and `503` `no-store`.

The route is limited by REQ-CATX-017 and watched by REQ-OBS-027. The switch may be turned on once
those and the correction markers of REQ-CATX-015 (#3100) have shipped.

### REQ-CATX-017 — the public route is limited per network and in total

The gateway limits the public route (REQ-CATX-016, ADR-0467) by the client's network: the remote
address Tomcat resolved from the edge's forwarded header, an IPv4 address as itself (`/32`), an
IPv6 address reduced to its `/64` in the gateway.

- **Per network:** 120 requests per minute (`app.exchange.public-catalog.per-ip-per-minute`), held
  in memory in a bounded LRU of 50 000 networks; over it `429 RATE_LIMITED` with `Retry-After`
  until the bucket refills.
- **In total:** 1200 requests per minute for the whole route (`global-per-minute`); over it
  `503 PUBLIC_CATALOG_BUSY` with `Retry-After: 60`. A request refused per network takes nothing
  from this budget.
- **Daily transfer cap:** 50 transfers per network, domain and UTC day (`transfers-per-day`). A
  transfer is an entry point answered `200`; a page and a `304` are free. Over the cap a
  conditional request still gets its `304`, and only a would-be `200` becomes `429 QUOTA_EXCEEDED`
  with `Retry-After` until the next UTC midnight.
- The cap counts in Redis with `INCR` and `EXPIRE` under
  `ingest:pubcat:<yyyymmdd>:<domain>:<pseudonym>`, kept until one hour past the end of its UTC
  day. The pseudonym is the first 16 hex digits of `HMAC-SHA256(key, "pubcat|" + day + "|" +
  network)` with the gateway's own key `app.exchange.public-catalog.pseudonym-key`
  (`BASETOOL_INGEST_PUBLIC_CATALOG_PSEUDONYM_KEY`). The gateway refuses to start with the route on
  and the key blank or shorter than 32 characters.
- When Redis cannot count, the would-be transfer fails closed: `503 SERVICE_UNAVAILABLE` with
  `Retry-After: 30`.
- Every limit is configurable within validated bounds (each at least 1). Every refusal carries
  `Cache-Control: no-store`.
- The address never reaches Redis, a log line or a metric. The route writes one access-log line per
  request with the route kind, the domain, the status, the outcome and the pseudonym, never the
  version, the query or the address.

The switch may be turned on once this requirement and the correction markers of REQ-CATX-015
(#3100) have shipped.

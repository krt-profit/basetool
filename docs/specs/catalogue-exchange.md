> **Doc type:** Living spec — kept in sync with `main`. Last reviewed: 2026-12-22.
> **Owner area:** CATX · **Related ADRs:** ADR-0344, ADR-0448, ADR-0454, ADR-0465, ADR-0466, ADR-0467, ADR-0468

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
#3080, #3081, #3084–#3089, #3101, #3103, #3106).

## Requirements

### REQ-CATX-001 — each catalogue domain is granted by a read scope

The member route `GET /exchange/v1/catalog/<domain>` and its pages need the domain's scope, in
general `exchange.catalog.<domain>.read` (the table below), granted per client in the registry (default deny). The gateway's
route table and the backend's `@exchangeGate` both check it; a client without it gets
`403 SCOPE_MISSING`, with no hint which other domains it holds. Every catalogue scope shows one
consent line, `xchConsentCatalogRead` (REQ-XCH-005). The domains served:

| Domain | Scope | Rows |
| --- | --- | --- |
| `manufacturers` | `exchange.catalog.manufacturers.read` | one per manufacturer |
| `items` | `exchange.catalog.items.read` | one per game item |
| `blueprints` | `exchange.catalog.blueprints.read` | one per blueprint |
| `commodities` | `exchange.catalog.commodities.read` | one per commodity |
| `blueprint-pools` | `exchange.catalog.blueprints.read` | one per blueprint pool |
| `contracts` | `exchange.catalog.contracts.read` | one per contract record |
| `contract-scenarios` | `exchange.catalog.contracts.read` | one per contract scenario |
| `factions` | `exchange.catalog.factions.read` | one per faction reputation |
| `ships` | `exchange.catalog.ships.read` | one per ship or vehicle type |
| `loadouts` | `exchange.catalog.loadouts.read` | one per ship or vehicle type with a stored default loadout |
| `starmap` | `exchange.catalog.starmap.read` | one per starmap object |
| `shops` | `exchange.catalog.shops.read` | one per shop, member variant only |

A client gets a catalogue scope only with the limits, the access log and the alert of REQ-CATX-014 in force.

### REQ-CATX-002 — each domain has a member and a public variant

Each domain is built in two variants (ADR-0465), except `shops`, which is built, stored and
measured in `member` alone: it has no public variant, no public page schema and no public route
(REQ-CATX-027). The member route serves `member`; the anonymous public route serves `public`
(REQ-CATX-016).

- **`public`** takes a value only when the P4K import attested its origin `UNENCRYPTED` for the
  value the column holds now (REQ-P4K-085). A value without an attestation — a UEX or SC Wiki value,
  or one another writer replaced — is never public. A row is public only if it holds at least one
  public value and neither an administrator nor the P4K review hid it. Public rows carry no
  `visibleInBasetool` and no `sources`.
- **`member`** adds the values of origin `ENCRYPTED`, the SC Wiki values and the display names (the
  English `name`, never `name_de`). In the domains `contracts`, `contract-scenarios`, `factions`
  and `starmap` the display names, and in `ships` the role and career, are game texts,
  delivered to members by exception ([ADR-0468](../adr/0468-members-get-the-english-display-names-of-contracts-and-factions.md)):
  only the English names REQ-CATX-021, REQ-CATX-023 and REQ-CATX-026 list and the English role
  and career of REQ-CATX-024, never a description.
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
references keep working. The `commodities` domain lists the `material_redirect` aliases, the
`ships` and `loadouts` domains the `ship_type_redirect` aliases; blueprints are never merged,
so the `blueprints` entry point lists none. The `starmap` domain lists the ids of
`starmap_object_redirect`: those the shared id moved (REQ-P4K-115) and those of objects a storage
place absorbed when it moved to a new GUID (REQ-P4K-116).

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
- The English display names that are game texts (contract titles, contractors, mission types,
  place names, the names of faction reputations, scopes, standings, perks and game factions, a
  ship type's role and career, a starmap object's name) reach the builder only through
  `catalogue.api.CatalogueDisplayNameReader`. Its implementation is the one class the getter
  rule of REQ-XCH-050 exempts, and only for the fields `name`, `title`, `contractor`,
  `missionType`, `role` and `career` ([ADR-0468](../adr/0468-members-get-the-english-display-names-of-contracts-and-factions.md)).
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
  (`manufacturers`, `items`, `blueprints`, `commodities`, `blueprint-pools`, `contracts`,
  `contract-scenarios`, `factions`, `ships`, `loadouts`, `starmap`, `shops`) by outcome
  (`new_version`, `unchanged`, `failed`), registered at zero for every domain and outcome.
- `basetool_exchange_catalog_snapshot_version{domain,variant}` holds the current version, for
  `shops` only with `variant="member"`.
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

The ports of `defaultLoadout[]` and `ports[]` carry `slotKind` in the member variant: the kind of
loadout slot the port is, absent when a loadout does not offer it (REQ-LOADOUT-004,
REQ-LOADOUT-029, REQ-LXCH-005). A loadout reads an item's ports from the item's own default loadout,
so a port of `ports[]` carries the `slotKind` of the top-level `defaultLoadout[]` port of its name,
compared ignoring case, and none without such a port.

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
- **`resolve`** counts against the domain its `kind` resolves (`ITEM` → `items`, `BLUEPRINT` →
  `blueprints`, `MATERIAL` → `commodities`, `SHIP_TYPE` → `ships`; one table,
  `ExchangeRoutes.RESOLVE_KIND_DOMAINS`), one transfer per started block of 500 references; the
  locations are not counted. Both stay on the general per-minute buckets.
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
- `exportPath`, `index` — the correction's address in the p4kx export. To place the
  pointer, use the internal position after list removals, ordering ports by container
  and ordinal and excluding containers without a slot. The variant's filter applies
  after that. A stored port uses the pair of container and ordinal so that retaining an
  earlier port cannot move its marker. V804 stores the resolved path separately.
  If V805 cannot establish
  a selected field's position from the retained report, defer its Exchange marker until
  the next APPLY. This includes reordered or unattested ports, positional cargo
  container selectors (the report cannot prove which raw slots were present)
  and mounts without a stable vehicle GUID. A promoted tier uses its stored position
  for the recipe marker and retains its original export path.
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
reached the path and saw a raw value other than the corrected one. An edited target has no marker
until the next import applies it (REQ-P4K-091). A later replacement or removal of the same
entry during that import suppresses the overwritten marker, even when the addresses use
different selectors. The same deferral applies to ambiguous overlaps in retained import
reports on upgrade (REQ-P4K-108). For items and blueprints the marker must belong
to the run that last saw the record. Lifting a curator override cannot revive a displaced scmdb
marker before another APPLY. A correction of a field the
variant does not deliver — a loadout, a port or value the public variant withholds — is not
marked, nor is a correction of a game text: corrected names, descriptions and port display names
never leave the Basetool, and the display name `name` stays unmarked although `member` delivers
it. A correction of a record the P4K deletion retired is not marked either, since it rests.
Marking needs no scope or consent beyond the domain's own (REQ-CATX-001).

The corrections of the P4K starmap object and shop records are marked by REQ-CATX-026 and
REQ-CATX-027; a shop's records are keyed by the GUID derived from its key.

A row whose values come from several P4K records — a commodity with its resource groups and its
resource type, a faction with its scopes and standings — lists the markers of its own record first,
then those of each other record in the order the row delivers it.

### REQ-CATX-016 — the public variant has an anonymous route

The ingest gateway serves the `public` variant without a token (ADR-0467):

- `GET` and `HEAD` `/catalog/v1/public/<domain>` answer the entry point
  (`catalog-entry.schema.json#/$defs/public`), `…/v/<version>/<n>` its pages (the domain's
  `*PublicPage` schema), for the domains of REQ-CATX-001 that have a public variant, so every one
  but the member-only `shops` (REQ-CATX-027). Every other path or method below `/catalog`, the
  shops' included, answers `404`. Query strings are never read.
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

### REQ-CATX-018 — the blueprints domain

A blueprint row carries, besides REQ-CATX-003 (the SC Wiki counts as a source once it synced the
blueprint; UEX knows no blueprint):

| Field | Value | Variant |
| --- | --- | --- |
| `key` | the record's class name, or the SC Wiki's key | public when attested `UNENCRYPTED`, else member |
| `name` | the English display name of the produced item | member |
| `itemBt`, `itemGuid` | the produced item, each from its own column | each public when attested `UNENCRYPTED`, else member |
| `categoryBt`, `categoryGuid` | the blueprint category, identity only | public when `category_id` is attested `UNENCRYPTED`, else member |
| `craftTimeSeconds`, `availableByDefault`, `dismantleTimeSeconds`, `dismantleEfficiency` | the blueprint's values | each public when attested `UNENCRYPTED`, else member |
| `recipe` | the stored recipe, `null` when the blueprint stores none: `requiredGroupCount`, the recipe-wide `modifiers[]` and the requirement `groups[]` in recipe order, each `{key, optional, requiredCount, modifiers[], ingredients[]}` | public as one unit when the P4K import attested the whole recipe `UNENCRYPTED`, else `null` |
| `dismantleReturns[]` | `{resourceGuid, commodityBt, quantityScu}`, the stored dismantle returns in order | public as one unit when attested `UNENCRYPTED`, else empty |

A modifier is `{propertyGuid, propertyKey, valueKind, qualityMin, qualityMax, atMinQuality,
atMaxQuality, segments[]}`, a segment `{qualityMin, qualityMax, atStart, atEnd}`, an ingredient
`{kind, resourceGuid, itemGuid, commodityBt, itemBt, quantityScu, quantityUnits, minQuality}` —
`kind` `RESOURCE` (a commodity in SCU) or `ITEM` (an item in units). The public variant leaves out
what no attestation covers: the stat key `propertyKey` and the Basetool links `commodityBt` and
`itemBt` are `null`. Group names, modifier labels and ingredient or return names are game texts and
never delivered, nor is any media (ADR-0344). A recipe or return list the SC Wiki wrote has no
attestation and is member only.

A public blueprint row is left out when the P4K review hid it, when it is retired other than by the
P4K deletion, or when none of its public fields, its recipe and its dismantle returns is attested
`UNENCRYPTED`. `visibleInBasetool` is `false` for a retired blueprint. The blueprint pools are their
own domain (REQ-CATX-020).

Corrections of the blueprint record mark `/craftTimeSeconds`, `/availableByDefault`,
`/categoryGuid` and `/itemGuid`; a correction of a value of the first tier's costs
(`tiers[0].mandatory…`, `tiers[0].optional…`) marks `/recipe` as a whole while the row delivers the
recipe. The dismantle returns come from the blueprint's dismantle process record and carry no
marker.

### REQ-CATX-019 — the commodities domain

A commodity row carries, besides REQ-CATX-003 (the SC Wiki counts as a source once it synced the
commodity):

| Field | Value | Variant |
| --- | --- | --- |
| `name` | the English display name | member |
| `type` | `RAW`, `REFINED` or `NO_REFINE` | public when attested `UNENCRYPTED`, else member |
| `density` | grams per cubic centimetre | public when attested `UNENCRYPTED`, else member |
| `resourceTypeGuid` | the GUID of the commodity's `ResourceType` record | public when attested `UNENCRYPTED`, else member |
| `refinedCommodityBt`, `refinedCommodityGuid` | the commodity it refines into | public when `refined_material_id` is attested `UNENCRYPTED`, else member |
| `resourceGroups[]` | `{bt, guid, className}`, the commodity's resource group, then each parent group up to the root | public while every link up to a group is attested `UNENCRYPTED`: no group without an attested group link of the commodity, and a group only when its own parent link (an absent parent included) is attested; `className` public when attested `UNENCRYPTED`, else `null` |
| `resourceType` | `{bt, guid, className, validateDefaultCargoBox, cargoContainers[]}`, the imported `ResourceType` record of `resourceTypeGuid` (REQ-P4K-113), `null` when the Basetool holds none; a container is `{slot, entityClassGuid}` in the catalogue's order | public when `resourceTypeGuid` is attested `UNENCRYPTED` and the review did not hide the type; `className` and `validateDefaultCargoBox` each public when attested `UNENCRYPTED`, else `null`; each container public when its own origin is `UNENCRYPTED` |

Volatility is not delivered: the game files carry none, and the Basetool holds only UEX volatility
flags. UEX-only columns (codes, prices, UEX flags) and mining evidence never leave the Basetool, nor
do thumbnails (ADR-0344).

A public commodity row is left out when an administrator hid it, when the P4K review hid it, when
it is retired other than by the P4K deletion, or when none of its public fields is attested
`UNENCRYPTED`. `visibleInBasetool` is `false` for a commodity an administrator hid and for a retired
one.

Corrections of the commodity record mark `/density`, `/resourceTypeGuid`, `/refinedCommodityGuid`
and its group at `/resourceGroups/0`; corrections of a resource group record mark its `className`
at its entry and its parent at the next entry; corrections of the resource type record mark
`/resourceType/validateDefaultCargoBox` and a container's `slot` or `entityClassGuid` at the row's
entry for that container — each only while the row delivers it.

### REQ-CATX-020 — the blueprint pools domain

The domain `blueprint-pools` lists the blueprint pools (reward tables), read under the blueprints'
scope `exchange.catalog.blueprints.read`; it has no scope of its own. A pool row carries, besides
REQ-CATX-003 (only the P4K knows a pool):

| Field | Value | Variant |
| --- | --- | --- |
| `className` | the pool record's class name | public when attested `UNENCRYPTED`, else `null` |
| `totalWeight` | the sum of the slot weights | public when attested `UNENCRYPTED`, else `null` |
| `slots[]` | `{slot, blueprintBt, blueprintGuid, weight}`, every slot in the pool's list order, `slot` its index there; a blueprint named twice appears twice; `blueprintBt` is `null` for a blueprint the Basetool does not hold | each slot public when its own origin is `UNENCRYPTED`, keeping its index |

`weight / totalWeight` is a slot's share of the pool. A pool the P4K deletion or the review retired
stays in the member variant with its `retired`; the public variant leaves out a pool the review hid
and a pool with no public value and no public slot.

Corrections of a pool record mark `/totalWeight` and a slot's `weight` or `blueprintGuid` at the
row's entry for that slot (`/slots/<n>/weight`, `/slots/<n>/blueprintGuid`), each only while the row
delivers it.

### REQ-CATX-021 — the contracts domain

The domain `contracts` lists the contract records (REQ-P4K-109), one row per contract
and per sub contract, read under `exchange.catalog.contracts.read`. A row carries, besides
REQ-CATX-003 (only the P4K knows a contract):

| Field | Value | Variant |
| --- | --- | --- |
| `contractGuid`, `subContractGuid`, `debugName`, `handler` | the record's identity | each public when attested `UNENCRYPTED`, else `null` |
| `title`, `contractor`, `missionType` | the English display texts of the contract | member |
| `generatorGuid`, `generatorRecordPath`, `templateGuid`, `brokerEntryGuid`, `missionTypeGuid` | the records the contract comes from | each public when attested `UNENCRYPTED`, else `null` |
| `factionBt`, `factionGuid`, `giverFactionBt`, `giverFactionGuid`, `giverFactionSource` | the faction reputation the contract counts for and the one that gives it; `…Bt` is `null` for a faction the Basetool does not hold | each public when attested `UNENCRYPTED`, else `null` |
| `minStandingGuid`, `maxStandingGuid` | the standing band the contract needs | each public when attested `UNENCRYPTED`, else `null` |
| `release` | `{notForRelease, workInProgress, handlerNotForRelease, handlerWorkInProgress}` | each public when attested `UNENCRYPTED`, else `null` |
| `cooldowns` | `{hasPersonalCooldown, personalCooldownTime, personalCooldownTimeVariation, abandonedCooldownTime, abandonedCooldownTimeVariation, layer}` | each public when attested `UNENCRYPTED`, else `null` |
| `timeToComplete`, `buyInAmount` | the contract's values | each public when attested `UNENCRYPTED`, else `null` |
| `rules` | `canBeShared`, `illegal`, `onceOnly`, `maxPlayersPerInstance`, `availableInPrison`, `canReacceptAfterAbandoning`, `canReacceptAfterFailing`, `hideInMobiGlas`, each `{value, layer}` with the layer that set it | value and layer each public when attested `UNENCRYPTED`, else `null` |
| `offer` | `{localityGuids, brokerFallback, places[]}`, a place `{starmapObjectGuid, objectType, name}`, `name` the place's English name | `localityGuids` and `name` member only; `brokerFallback` public when attested `UNENCRYPTED`; each place public when its own origin is `UNENCRYPTED` |
| `pickupPlaces[]` | places as above | each public when its own origin is `UNENCRYPTED`, without `name` |
| `blueprintRewards[]` | `{poolBt, poolGuid, source, chance}`, `poolBt` the blueprint pool (REQ-CATX-020) | each public when its own origin is `UNENCRYPTED` |
| `reputationGains[]` | `{factionBt, factionGuid, scopeGuid, amount}` | each public when its own origin is `UNENCRYPTED` |
| `standingRequirements[]` | `{level, exclude, includePrerequisiteWhenSharing, factionBt, factionGuid, scopeGuid, minStandingGuid, maxStandingGuid}` | each public when its own origin is `UNENCRYPTED` |
| `fixedRewards[]` | `{currency, amount, maxAmount, plusBonuses}` | each public when its own origin is `UNENCRYPTED` |
| `locationQueries[]` | `{variable, placeholder, level, queryGuid}`, the location queries in the record's order (REQ-P4K-109) | each public when its own origin is `UNENCRYPTED` |
| `locationPrerequisites[]` | `{variable, placeholder, level, locationLevelType}`, the location prerequisites in the record's order | each public when its own origin is `UNENCRYPTED` |

The display texts are delivered to members by exception ([ADR-0468](../adr/0468-members-get-the-english-display-names-of-contracts-and-factions.md)); descriptions and German texts
are never delivered. A contract the P4K deletion or the review retired stays in the member
variant with its `retired`; the public variant leaves out a contract the review hid and a
contract with no public value and no public list entry.

Corrections of a contract record mark the field the row delivers for the corrected column — a rule
at `/rules/<rule>/value` or `/rules/<rule>/layer`, a cooldown at `/cooldowns/<field>` — and a list
entry's value at the row's entry for it (`/blueprintRewards/<n>/chance`,
`/locationQueries/<n>/queryGuid`); a correction of one
locality points at `/offer/localityGuids` and names it in `index`, in `member` only.

### REQ-CATX-022 — the contract scenarios domain

The domain `contract-scenarios` lists the contract scenarios (REQ-P4K-109), the progression
ladders of the contract generators, read under the contracts' scope
`exchange.catalog.contracts.read`. A row carries, besides REQ-CATX-003 (only the P4K knows a
scenario):

| Field | Value | Variant |
| --- | --- | --- |
| `className`, `recordPath` | the scenario record | each public when attested `UNENCRYPTED`, else `null` |
| `tiers[]` | `{faction, gameFactionGuid, factionBt, factionGuid, pointsAsPercent, progression, completionType, minMultiplierThreshold, tier, minPoints, globalPointsMultiplier, badgeToAward, blueprintPools[]}` in the scenario's order, a pool `{poolBt, poolGuid}` | each tier public when its own origin is `UNENCRYPTED` |

The public variant leaves out a scenario the review hid and a scenario with no public value and no
public tier. Corrections of a scenario record mark `/className` and a tier's value at the row's
entry for that tier (`/tiers/<n>/minPoints`, `/tiers/<n>/blueprintPools`), each only while the row
delivers it.

### REQ-CATX-023 — the factions domain

The domain `factions` lists the faction reputations (REQ-P4K-089), each with the scopes and
standing ladders of its reputation context, its perk lists and the game factions that name it
as their reputation, read under `exchange.catalog.factions.read`. A row carries, besides
REQ-CATX-003 (only the P4K knows a faction reputation):

| Field | Value | Variant |
| --- | --- | --- |
| `className`, `recordName` | the faction reputation record | each public when attested `UNENCRYPTED`, else `null` |
| `name` | the faction's English display name | member |
| `lawful`, `npc` | the faction's flags | each public when attested `UNENCRYPTED`, else `null` |
| `contextGuid` | the reputation context | public when attested `UNENCRYPTED`, else `null` |
| `hostility`, `allied` | `{sourceType, scopeGuid, standingGuid}`, the standing from which the faction is hostile or allied, `null` when none | each public when attested `UNENCRYPTED`, else `null` |
| `allies[]`, `enemies[]` | `{bt, guid}`, the allied and hostile faction reputations the Basetool holds, in the record's order | each list public when attested `UNENCRYPTED`, else empty |
| `earnedScopeGuids[]` | the scopes a player earns reputation in | public when attested `UNENCRYPTED`, else empty |
| `scopes[]` | `{guid, className, name, scopeName, initialReputation, reputationCeiling, primary, standings[]}` in the context's order, a standing `{guid, className, recordName, name, minReputation, gated, driftReputation, driftTimeHours}` lowest first (REQ-REP-001) | the list public when the context's scope list is attested `UNENCRYPTED`, else empty; each value and ladder as above; `name` member only |
| `perkLists[]` | `{guid, className, perks[]}` in the faction's order, a perk `{scopeGuid, standingGuid, perkType, perkName, name, rewardItemBt, rewardItemGuid}` in the list's order, `rewardItemBt` `null` for an item the Basetool does not hold | the list public when attested `UNENCRYPTED`, else empty; each perk public when its own origin is `UNENCRYPTED`; `name` member only |
| `gameFactions[]` | `{guid, className, name, factionType, defaultReaction, ableToArrest, policesLawfulTrespass, policesCriminality, noLegalRights, allyGuids, enemyGuids, friendlyFire[]}` ordered by `guid`, an override `{reaction, allowFriendlyFire}` | each game faction public when its link to the faction is attested `UNENCRYPTED`; each value as above; each override public when its own origin is `UNENCRYPTED`; `name` member only |

Origins come from the reputation import (REQ-P4K-114). The display names are delivered to
members by exception ([ADR-0468](../adr/0468-members-get-the-english-display-names-of-contracts-and-factions.md)); descriptions, German names and perk descriptions are never
delivered. A scope, standing, perk list or game faction the review hid is left out of the row,
and a game faction without a faction reputation is in no row. A faction the P4K deletion or the
review retired stays with its `retired`; the public variant leaves out a faction the review hid
and a faction with no public value, scope, perk list or game faction.

Corrections of the faction record mark its field (`/lawful`, `/hostility/standingGuid`) and a list
entry at its list (`/allies`) with `index`; corrections of a scope mark
`/scopes/<n>/<field>`, of a standing `/scopes/<n>/standings/<m>/<field>`, of a game faction
`/gameFactions/<n>/<field>` — the faction's first, then each scope's, each standing's and each
game faction's. A perk list's corrections are not marked.

### REQ-CATX-024 — the ships domain

The domain `ships` lists the ship and vehicle types (`ship_type`), read under
`exchange.catalog.ships.read`. A row carries, besides REQ-CATX-003 (the SC Wiki counts as a source
once it synced the type; a UEX-only type is `UNKNOWN`):

| Field | Value | Variant |
| --- | --- | --- |
| `className` | the P4K class name | public when attested `UNENCRYPTED`, else member |
| `name` | the English display name | member |
| `role`, `career` | the English role and career, e.g. `Light Freight` and `Transporter`, game texts read through the display-name seam ([ADR-0468](../adr/0468-members-get-the-english-display-names-of-contracts-and-factions.md)) | member |
| `manufacturerBt`, `manufacturerGuid` | the manufacturer | public when `manufacturer_id` is attested `UNENCRYPTED`, else member |
| `vehicleKind` | `SPACESHIP`, `GROUND_VEHICLE` or `EXOSUIT`, `UNKNOWN` for a kind the catalogue holds that the schema does not name | public when attested `UNENCRYPTED`, else member |
| `variantOfBt`, `variantOfGuid` | the base of the type's variant group (REQ-P4K-032), `variantOfBt` `null` when the Basetool holds no type of that GUID; both `null` for a type that is no variant | public when the variant row is attested `UNENCRYPTED`, else member |
| `size`, `crewSize`, `mass`, `hullHealth` | the type's values (`size_class`, `crew_max`, `mass`, `health`) | each public when attested `UNENCRYPTED`, else member |
| `cargoScu`, `installedScu`, `craftingScu`, `miningScu` | the normal cargo capacity, `null` while only the installed total is known, and beside it the installed total, the workbench and the mining storage (`scu`, `installed_scu`, `crafting_scu`, `mining_scu`, REQ-P4K-031) | each public when attested `UNENCRYPTED`, else member |
| `cargoContainerScu[]`, `itemPortTags[]`, `requiredItemTags[]` | the container sizes of the freight grids and the type's tags, `null` when unknown | each list public when attested `UNENCRYPTED`, else `null` |
| `paints[]` | `{itemBt, itemGuid}`, the paint items that fit the type (REQ-P4K-041), ordered by `itemGuid`, an item without GUID last | each paint public when its link is attested `UNENCRYPTED` |

The description, the German texts, insurance, fuel and every UEX-only column are not
delivered. A type
an administrator hid has `visibleInBasetool` `false` and is left out of the public variant, as is a
type the P4K review hid, a type retired other than by the P4K deletion, and a type with no public
value and no public paint.

Corrections of the P4K ship record mark `/className`, `/manufacturerGuid`, `/vehicleKind`,
`/variantOfGuid` (for `variantOf`), `/size`, `/crewSize`, `/mass`, `/hullHealth`, `/cargoScu`,
`/installedScu`, `/craftingScu` and `/miningScu` (for the fields of `cargo`), and a list entry at its list (`/itemPortTags`, `/requiredItemTags`, `/cargoContainerScu`) with
`index`. Corrections of the localised `name`, `role` and `career` are game-text corrections
the correction reader never exposes, so they stay unmarked (REQ-CATX-015).

### REQ-CATX-025 — the loadouts domain

The domain `loadouts` lists the stored default loadout of each ship and vehicle type
(REQ-P4K-040), read under `exchange.catalog.loadouts.read`. Its rows share `bt`, `guid`, `retired`,
`visibleInBasetool` and `sources` with the type's row in `ships`, and its redirects are the
`ship_type_redirect` aliases. A type without a stored loadout has no row. A row carries:

| Field | Value | Variant |
| --- | --- | --- |
| `ports[]` | `{path, minSize, maxSize, types, flags, itemBt, itemGuid}`, the shape of REQ-CATX-013's `defaultLoadout[]`: `path` the port names from the type's root joined with `/`, ordered by `path`; no display names | each port public when attested `UNENCRYPTED`, without `flags` |

`ports[]` carries `slotKind` in the member variant as in REQ-CATX-013.

The public variant leaves out a loadout whose type an administrator or the review hid, whose type
is retired other than by the P4K deletion, or that has no public port. A loadout carries no
correction markers, since no P4K correction addresses a loadout port.

### REQ-CATX-026 — the starmap domain

The domain `starmap` lists the starmap objects (`starmap_object`, REQ-P4K-038), read under
`exchange.catalog.starmap.read`. Only the P4K knows a starmap object, so `sources` is `P4K` and
`guid` is never `null`. The `guid` identifies the object: the `bt` of a storage place's object comes
to carry another `guid` when the place moves (REQ-P4K-116, REQ-P4K-117), and an absorbed object's
`bt` is published as a redirect (REQ-CATX-008). The
developer reference tells clients both. A row carries, besides REQ-CATX-003:

| Field | Value | Variant |
| --- | --- | --- |
| `className`, `recordPath` | the record's class name and archive path | each public when attested `UNENCRYPTED`, else member |
| `name` | the English display name, a game text read through the display-name seam ([ADR-0468](../adr/0468-members-get-the-english-display-names-of-contracts-and-factions.md)) | member |
| `type` | the object type as the archive names it, e.g. `Planet`, `Station` | public when attested `UNENCRYPTED`, else member |
| `parentBt`, `parentGuid` | the parent object, `parentGuid` `null` when the Basetool holds no object of that id | public when `parent_id` is attested `UNENCRYPTED`, else member |
| `starSystem` | the star system folder that places the object, e.g. `stanton` | public when attested `UNENCRYPTED`, else member |
| `positionX`, `positionY`, `positionZ` | the position in metres | each public when attested `UNENCRYPTED`, else member |
| `storageSlots`, `storageVisibleToPlayer`, `storageLawful`, `storageImpoundLocation` | the object's storage registration | each public when attested `UNENCRYPTED`, else member |
| `storageInventoryBt`, `storageInventoryGuid` | the object whose storage this one uses | public when `storage_inventory_id` is attested `UNENCRYPTED`, else member |

`visibleInBasetool` is the Basetool's starmap rule (REQ-P4K-038): `false` for a retired object and
for one an administrator's override hides, `true` for one it shows, else whether the archive's
`hideInStarmap` is `false` and the object has a position in a live star system. The raw admin
columns `hide_in_starmap`, `visibility_override` and `surface_type` are not delivered (#3074), nor are
the German name and the bookkeeping. The public variant leaves out an object an administrator's override hides,
an object the P4K review hid, an object retired other than by the P4K deletion, and an object with
no public value.

Corrections of the P4K starmap object record mark `/className`, `/recordPath`, `/type`,
`/starSystem` (for `system`), `/parentGuid`, `/storageInventoryGuid`, the storage registration's
`slots`, `visibleToPlayer`, `lawful` and `impoundLocation` at `/storageSlots`,
`/storageVisibleToPlayer`, `/storageLawful` and `/storageImpoundLocation`, and a coordinate of
`position` (index 0, 1, 2) at `/positionX`, `/positionY` or `/positionZ`. The name is a game text
and stays unmarked; `hideInStarmap` and `entityName` are not delivered and stay unmarked.

### REQ-CATX-027 — the shops domain

The domain `shops` lists the shops (`shop`, REQ-P4K-044), read under `exchange.catalog.shops.read`.
It is member-only: the builder stores no public version, `catalog-shops.schema.json` has no
`$defs/public`, `catalog-page.schema.json` no `shopsPublicPage`, and the public route
(REQ-CATX-016) does not serve it. Only the P4K knows a shop, so `sources` is `P4K`; `guid` is the
GUID the P4K import keys the shop by, a name-based UUID of its `key`, and the domain has no
redirects. A row carries, besides REQ-CATX-003:

| Field | Value |
| --- | --- |
| `key` | the shop's identity, the comma-separated CryGUID chain down to the shop entity |
| `entityGuid`, `entityName`, `registryName` | the shop entity's CryGUID and name and the registry's shop name |
| `starSystem`, `locationName` | the star system folder and the location container the starmap link goes by |
| `kind` | the shop kind (`COMMEX`, `BAR`, `DEALERSHIP`, …), `UNKNOWN` for a kind the schema does not name |
| `brand`, `commodityExchange`, `inventory` | the brand folder, whether the shop is a commodity exchange or terminal, the inventory file's stem (`null` while the item list is unknown) |
| `starmapObjectBt`, `starmapObjectGuid` | the starmap object at the location, a row of `starmap` |
| `items[]` | `{itemBt, itemGuid}`, the items the shop's list names, rows of `items`, ordered by `itemGuid`, an item without GUID last; `null` while the list is unknown |

`visibleInBasetool` is `false` for a retired shop. Prices are not delivered: UEX prices stay out,
and the archive's designer prices (`definitions.shopInventories`, encrypted in the archive) are not
imported. The UEX terminal link and every bookkeeping column stay out too.

Corrections of the P4K shop record mark `/entityGuid`, `/entityName`, `/registryName`,
`/starSystem` (for `system`), `/locationName` (for `location`), `/starmapObjectGuid`, `/kind`,
`/brand`, `/commodityExchange` and `/inventory`, and an entry of `itemGuids` at `/items` with
`index`.

### REQ-CATX-028 — resolve and locations need their catalogue domain's scope

`GET /exchange/v1/catalog/locations` requires `exchange.catalog.starmap.read`.
`POST /exchange/v1/catalog/resolve` requires the read scope of the domain its `kind` resolves:

| `kind` | Scope |
| --- | --- |
| `BLUEPRINT` | `exchange.catalog.blueprints.read` |
| `ITEM` | `exchange.catalog.items.read` |
| `MATERIAL` | `exchange.catalog.commodities.read` |
| `SHIP_TYPE` | `exchange.catalog.ships.read` |

One table on each side maps a kind to its scope (`ExchangeRoutes.RESOLVE_KIND_SCOPES` in the
gateway, `ExchangeGate.resolveCapability` in the backend, both pinned to `ExchangeSeam`), so a new
kind needs one entry there. A body without a known `kind` keeps its `400 SCHEMA_INVALID`. The
gateway's filter, which does not read the body, passes a resolve holding any kind's scope; the
controller then checks the scope of the body's `kind` before the request counts against the resolve
budget (REQ-CATX-014).

**Transition** ([ADR-0469](../adr/0469-catalogue-routes-narrow-to-their-domain-scopes-after-a-transition.md)).
Until `app.exchange.scope-transition.end` (`BASETOOL_EXCHANGE_SCOPE_TRANSITION_END`, an ISO-8601
instant, default `2027-03-21T00:00:00Z`, 90 days after the decision) a client that holds any other
exchange capability, usable in the token and granted in the registry, but not the route's scope
keeps the old admission. The gateway counts each such request on
`basetool_ingest_exchange_scope_transition_uses_total{client_id,route}`, and the service document
lists `{feature, sunset, link}` under `deprecations` while the transition runs, `sunset` the end and
`link` the catalogue page's scope section. From the end both routes answer `403 SCOPE_MISSING`, at
the gateway and at the backend alike, and `deprecations` no longer lists the feature. The backend
and the gateway read the same property; the date decision runs on an injected `Clock`.

**Acceptance**

- [x] The route table and the seam give `catalog/locations` `exchange.catalog.starmap.read` and
  `catalog/resolve` the kind table above, and only those two routes take part in the transition.
  *`ExchangeRoutesContractTest`, both `ExchangeRelaySeamParityTest`s.*
- [x] Before the end a client without the domain scope is admitted and counted per client and
  route; with the scope it is admitted and not counted; at and after the end it is refused with
  `403 SCOPE_MISSING` at the gateway and at the backend. *`CatalogScopeTransitionTest`,
  `ExchangeControllerTest`, `ExchangeGateTest`, `ExchangeCatalogControllerTest`,
  `ExchangeResolveControllerTest`.*
- [x] After the end a resolve whose `kind` needs a scope the client lacks is refused before the
  transfer counting, an unknown `kind` still answers `400 SCHEMA_INVALID`, and the service document
  lists the deprecation only while the transition runs. *`ExchangeControllerTest`.*

**Status:** built (#3105)

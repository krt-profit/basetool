# ADR-0532 — Bind independently validated surface revisions per star system

- **Status:** Accepted
- **Delivery:** Design only. Implementation and acceptance are pending.
- **Date:** 2027-01-02
- **Deciders:** Basetool maintainers
- **Related:** [REQ-MAP-037…039](../specs/starmap.md), [ADR-0531](0531-private-starmap-media.md),
  [surface pack v1](../starmap-surface-pack.md), [REQ-P4K-001…006, 033…038](../specs/p4k-catalogue.md),
  [REQ-SEC-031, 033, 092](../specs/security-and-access.md), #4681, #4684

## Context

A single native colour field can exceed 32 MiB of JSON. A member looking at a moon needs at
most one detailed image. Operators need to change one system, inspect losses and undo a change
without changing places, travel, stock, catalogue history or a manually chosen surface type.
ADR-0531 permits a shared installation and restricts every copy, including derived material.

## Decision

### Boundaries and transitions

The backend `starmap` module owns surface jobs, the reader and validators, matching, publication,
lookup and cleanup. Only `catalogue.api` supplies the applied LIVE Build, object identity,
visibility and the transaction guard for those facts. The catalogue never reads media. Preserve
the module direction of ADR-0481, the single scene and data-only layers of ADR-0482/0483 and
the one lazy 3D entry point of ADR-0484.

```text
ADMIN browser -> buffered edge -> frontend -> starmap job -> private scratch
                                               | validate all + match via catalogue.api
                                               v
ADMIN preview <- frontend <---------------- immutable candidate in PostgreSQL
ADMIN confirm -> frontend -> compare and commit selected system bindings + audit
                                 | after commit
                                 v
member reload or hint -> frontend -> resolve authorised revision per system
                                      | matching -> manifest -> one channel -> 3D
                                      | missing or incompatible -> generated globe
catalogue APPLY -> Build or identity change -> invalidate affected revisions -> generated
ADMIN removal   -> clear current and previous -> evict -> generated -> reclaim
ADMIN rollback  -> check retained set -> commit new generation -> resolve again
```

Only `ADMIN` can submit, inspect or change a candidate. Bind its handle to the initiating
administrator and session. A curator grant alone confers no access. One installation shares
the catalogue across its members. An org-unit selection grants no media or stock rights.
Require current membership, the application's session gates and current visibility on every
member lookup on both hops. No Exchange, ingest, static asset or general file route participates.
Use same-origin `krtFetch` with CSRF protection for writes, the typed starmap client over
`BackendApiClient`, the existing caller context, resilience and internal mTLS. Keep IDs in
query parameters and never interpret a source, filename or URL as a locator.

### Intake and work limits (#4685, #4686, #4688)

The administrator chooses a single file once. The browser slices the file, displays
aggregate progress and automatically resumes from the confirmed offset after a short
interruption while the job and file remain available. Never ask for individual parts.
Show a separate confirmation after preview. Reserve capacity before opening a job. Declare exact total length. Send sequential raw
`application/octet-stream` parts to one dedicated, buffered edge location with
`client_max_body_size 8m` and the normal upstream and rate protections. Each part is exactly
8 MiB except a possibly shorter final part. No compression, multipart envelope or in-body
metadata. Part number and job handle travel separately. Multipart overhead is **zero**.
Keep existing header limits and count actual body bytes independently at each hop, even
without a length header. Reject gaps, overlaps, surplus bytes, early EOF and inconsistent
lengths. A repeat of the same numbered bytes returns the committed offset. A different repeat
conflicts. Seal only after the final offset agrees. Keep the existing P4K, form, multipart and
other edge limits unchanged. Reserve the raw body for this file transfer. Structured commands
stay JSON and replies follow REQ-API-011. Keep all existing per-subject write charges.

| Resource | Inclusive ceiling and reason |
| --- | --- |
| One job | 512 MiB of plain UTF-8 JSON, 64 parts, one in flight per job. A 448 MiB reference leaves about 64 MiB for structure, PNG overhead and growth. |
| Concurrent work | Two pending jobs per installation, one per administrator. Admit at most two part requests at the edge before buffering, preserving the existing per-IP limits. This spends at most 16 MiB of the 64 MiB body volume on intake. One validation worker per installation, one job waiting. |
| Time | 60 s per part at the client, at most 90 part writes/min per operator under the existing subject budget. Honour `429` and `Retry-After`. Allow 10 min in queue and 10 min for validation including persistence. Check cancellation after at most 64 KiB of input or output and between bounded database operations. |
| Structure | Depth 16, 64 systems, 512 bodies, 128 keys/object, 4,096 elements/array and 250,000 tokens including skipped subtrees. These allow nested optical profiles and growth while bounding key sets and the identity index. |
| Scalars | 128 UTF-8 bytes/key, 4 KiB per ordinary string, 64 characters/number and 8 MiB total non-image JSON including whitespace. Enforce finite, representable values and field-specific ranges before conversion. Apply limits and duplicate checks to additive fields too. |
| Image text | Up to 36 MiB per recognised base64 value, also bounded by `4 × ceil(channel byte limit / 3)`. A 26 MiB file needs 36,350,636 ASCII bytes. Count across part and token boundaries. |
| Decoded files | At most 376 MiB of PNG bytes in aggregate, including duplicate content before deduplication. Per body allow 2 MiB compact RGB, 26 MiB native RGB, 2 MiB grey16 height and 1 MiB grey8 coverage. Each leaves room for PNG framing and incompressible data. |
| Inflated work | At most 1 GiB cumulative, charging every scanline and filter byte. Require non-interlaced PNG with exactly `height × (1 + width × bytesPerPixel)` inflated bytes per image. The largest uses 25,167,872 bytes. This independent limit also catches packs of highly compressible images. |
| Working memory | 16 MiB per part relay per service, 64 MiB for the validation worker, including parser, indexes, chunk buffers and inflater. Use bounded buffers and scanlines. Never materialise the complete file, JSON tree, base64 string or set of decoded images. |

The 376 MiB ceiling leaves space for base64 expansion to 501⅓ MiB, per-field padding and
8 MiB of non-image JSON. Test the independent 512 MiB transfer ceiling before parsing. A file
admitted at that ceiling can still fail a stricter structural or image budget.

Use backend-only, job-private files on a quota-limited scratch mount outside all backup sets.
Use server-generated names and owner-only access. Require the mount before admission. Index
bounded field offsets while checking the entire envelope, including late keys, then read the
registered ranges in order to validate channels. No unverified data enters a database dump.
Erase input on completion, rejection, cancellation or expiry. On worker loss fail the job,
clear abandoned files and reservations before readmission and require a fresh upload.
Expiry is 60 minutes idle for both intake and validated previews. Passive polling cannot renew it.

### Matching and publication (#4687…4690)

Compare `build.build_id` with `P4kImportRun.buildId` for equality, `build.change_number` with
`changeNumber` numerically for ordering and consistency, and `branch` for consistency. Version
is display text. A partial catalogue requires
evidence from each object's seen run for this same Build. Match `p4kUuid`, system,
kind, placement and radius where available. Require a tested radius tolerance in the matcher
before enabling it. A storage-place link, shared local ID or name never establishes a match.
The map's exception for displaying hidden storage places grants no texture access.

- Reject the **whole candidate** for any limit breach, invalid contract, duplicate, malformed
  supplied channel or optics, missing or conflicting Build evidence, ambiguous identity or a
  contradictory GUID, system, kind or radius. Validate even channels a device could never use.
- Count hidden, unplaced, absent and unsupported objects separately in the private comparison.
  Exclude ineligible objects from publication. Reject an empty effective selection. Derive
  complete coverage from exact equality with the visible, placed, supported catalogue set in
  every live system and proof of a complete starmap import. Otherwise require explicit selected
  systems and acknowledgement of every coverage gap. A filtered import cannot prove completeness.
- Preserve omitted systems and eligible omitted bodies. Carry forward only compatible bindings
  in the selected system. Removal is explicit. Replace a supplied body's entire material, showing
  losses before confirmation. Absent native colour means compact, absent relief means a smooth
  sphere, absent coverage means no mask and absent optics means simple lighting. Layer metadata
  alone supplies no mask. Keep stars emissive, gas decks free of invented terrain and legacy
  approximations labelled. A body with no usable base uses the generated material.

An immutable system manifest binds one material per eligible GUID. Fingerprint canonical typed
values including Build, system, GUID, method, orientation, dimensions, presence, units, zeros,
gas flag, mapping, optics and channel bytes. Ignore JSON ordering and diagnostic strings.
Store validated PNGs in immutable PostgreSQL `bytea` chunks of at most 1 MiB with unique
resource and ordinal keys. Deduplicate identical bytes inside the installation while keeping
independent authorisations. Mark protected fields `@GameMedia`. Add forward Flyway migrations
with constrained foreign keys, unique system bindings, indexed reverse references and expiry
indexes. No cascading delete into catalogue data.

Show receiving, queued, validating, rejected, ready, stale, expired, cancelled and committed outcomes
to the operator. Report coverage, per-channel losses, total storage and rollback availability.
Echo the preview, exact scope and observed system versions on confirmation. In one short
transaction take the catalogue consistency guard, then lock affected bindings in database key
order. Recheck authority, candidate integrity, Build, identity, visibility, eligibility, capacity
and versions under that guard. Concurrent catalogue changes must participate in the guard.
Commit all selected pointers, their new generations, the idempotent command result and typed
catalogue audit events together. A lost response can replay only that same command. A stale
preview returns `409`. Equivalent reimports change no generation and consume no rollback slot.
No parsing, external call or browser transfer holds the transaction open.

### Capacity, withdrawal and recovery

Reserve **1 GiB per pending job** for the 512 MiB original, up to 376 MiB of validated files
and bounded metadata and scratch overhead. Allocate **1 GiB each** for current and previous
sets across all systems. Count the resulting manifests, including carried entries, before
publish or rollback. The **4 GiB** installation limit counts reservations, retained data,
reader pins and garbage awaiting deletion. Charge each physical resource once and check each
set's logical size independently. Transfer charges atomically between states. Never budget
against expected deduplication or scheduled reclamation. Provision database, indexes, WAL,
vacuum headroom and protected backups separately. Measure these in a full replacement drill.

At capacity refuse new intake or publication before mutation, show the shortfall and leave the
active and rollback sets intact. Cancellation, withdrawal and removal must remain available.
Run reference-checked cleanup on release, at startup and every 15 minutes. Retry failures and
alert on a stalled queue. Return capacity only after deletion commits. Respect ADR-0531's
24-hour purge limit. Keep the active binding until replacement or removal and one previous
binding per system until the next replacement or 30 days, whichever comes first. Rollback
uses the same publication checks and restores a whole compatible set as a fresh generation.
Removal clears both slots. Withdrawal also invalidates all affected previews and pins.
Independent authorised references survive. Restores start isolated and disabled, discard jobs
and require current authorisation and full revalidation before any serving (ADR-0531).

### Member reads and invalidation (#4691, #4692)

Resolve `effectiveRevision(caller, system)` to generated or an opaque generation bound to the
visible catalogue snapshot, Build and immutable system manifest. A read of several systems
resolves them in one snapshot. A visible body's manifest names its method, dimensions, channel
availability and applicable parameters. Fetch one variant by object, generation and channel.
Allow at most eight channel transfers per serving instance, each with a 12 s deadline and at
most two 1 MiB chunks buffered per service. Use backpressure through the frontend and prevent
proxy response spooling. Pin references only for the transfer. Recheck access and currency before
each chunk, abort stale transfers and discard partial output. A pin delays collection only.
Keep this interface independent of the search catalogue and its checksum.

Classify both media families explicitly in `NoStoreApiScopes`. On both hops emit
`Cache-Control: private, no-store`, keep `Vary: Accept, Accept-Encoding` and exclude validators
and `304` even for conditional reads. Return only the declared variant with `image/png`,
`nosniff` and the fixed attachment filename `surface.png` under REQ-API-025. No shared
response cache or persistent browser copy. Denials and hidden objects disclose no inventory.
Distinguish permitted absence, stale generation and retryable failure after authorisation.

After a committed appearance change send a data-free invalidation in the catalogue room.
Only authorised 3D views compare the material revision independently of the object checksum.
Offer a refresh for a changed effective revision and swap the changed set together on refresh.
Preserve camera, controls, selection, layers and measurements. An optics-only change counts.
Preview, failed writes, price updates and no-ops give no appearance hint. Access loss,
withdrawal, disablement, incompatible Build or identity change immediately cancels work and
evicts protected material without waiting for acknowledgement. Recheck on reconnect and
before restoring a suspended view. Never reuse a previous generation after GUID reassignment.

### One visible globe (#4693…4700)

The 3D provider owns fetch, coalescing and decode. The globe renderer owns upload, swap,
disposal and restoration. Key live work by session, scope, Build, system generation, GUID and
channel including tier. Reject late completions after any key or selection change. Allow two
channel requests per viewer, one decode and one native upload at a time. Only the focused
visible body may hold native colour. Release stale workers, buffers, textures, materials and
listeners on disposal. Keep drawing on change only.

| Mode | Colour eligibility and fallback | Atmosphere, decided independently |
| --- | --- | --- |
| Generated | First interactive frame, feature off, member opt-out, failed base or no permission. Without WebGL 2 use Aufsicht. | No protected effects. |
| Compact | Visible globe at least 128 device pixels across, 1024 × 512 supported, compact budget available. Return to generated below 96 px. | Permit reduced scattering or a mask if supplied and affordable. Simple lighting always works. |
| Native | Only after a compact frame. Require 2048 × 1024 or 4096 × 2048 within `MAX_TEXTURE_SIZE`, available peak budget and a projected diameter of at least 768 px for 250 ms. Demote below 512 px for 500 ms. | Full optics can run with either colour tier. A native image never requires full optics. |

Start constrained. Never request native colour in constrained mode, even at 2K. Require
WebGL 2, support for 4096-wide textures and room for the capable peak budgets before promotion.
Stay constrained when unsure or when data saving is requested. Choose optical effects by their
own frame cost and resource needs. Downgrade if the device misses its frame budget.

Use the projected diameter in drawing-buffer pixels. The compact map has only 512 rows from
pole to pole. Separate thresholds and dwell times suppress churn around that boundary. Cancel
immediately on invisibility or access loss. Cap manifest, compact and native waits at 3, 5 and
12 s respectively. Coalesce identical requests, allow one retry of a transient failure within
the deadline and honour `Retry-After`. Keep compact on failed promotion. A fresh user action
can retry. Reduce optical samples, drop optional shells and normals, demote colour and finally
use generated material as budgets tighten. Re-evaluate capabilities after context loss and
restore compact first. Never move a marker, change picking or introduce continuous animation.

| Memory for one globe | Constrained | Capable |
| --- | --- | --- |
| GPU peak, including swap | 32 MiB | 128 MiB |
| CPU peak, including decode and transfer | 16 MiB | 96 MiB |
| GPU after settling | 24 MiB | 96 MiB |

Charge actual allocations before requesting a tier. RGBA8 with full mips uses about 2.67 MiB
compact, 10.67 MiB at 2K and 42.67 MiB at 4K (32 MiB base). Allow 0.67 MiB generated,
1.34 MiB R16 height, 0.67 MiB R8 mask and 2.67 MiB RGBA8 normals with mips. Reserve 4/8 MiB
for optical resources and 8/32 MiB for colour and depth targets on constrained/capable devices.
Count actual samples and backing size. Reduce resolution if needed. A 4K swap also reserves
32 MiB for a transient upload while compact remains resident. Release old native detail before
another promotion. CPU peak includes up to 26 MiB encoded, 32 MiB decoded and 32 MiB staging
on capable devices. Transfer ownership of buffers to avoid another copy. Charge other resident
globes against the same pool and evict least recently used optional resources first.

### Evidence before enablement (#4701…4706)

These are acceptance targets for synthetic tests. Keep real measurements private.

1. Stream a Java fixture using `java.util.Random(4684)`, filter-zero PNG rows and stored
   DEFLATE blocks. Use two systems with twelve bodies each, including stars, gas giants,
   solid planets and moons. Supply 24 compact maps, twelve 4K maps total and eight legal
   height/mask pairs. Fill samples with seeded noise. This yields 336 MiB of samples and
   roughly 448 MiB of base64. Assert at least 400,000,000 input bytes through the edge and
   frontend to the worker. At persistence require exactly 352,595,148 validated PNG bytes
   before deduplication plus bounded metadata. No raw JSON enters the database.
   On a four-core, 8 GiB SSD test host finish validation within 10 min.
   Exercise split quartets, reordered fields, cancellation mid-image, restart, exact limits,
   one byte over, final-field corruption, quota pressure, concurrent APPLY, lost replies and
   rollback. Verify backup exclusions, bounded memory and cleanup after each failure.
2. Measure p95 over 20 cold and 20 warm visits per class from choosing 3D with scene data ready.
   On desktop Chromium (four cores, 8 GiB, 1920 × 1080, 50 Mbit/s, 40 ms RTT) require usable
   generated, compact and eligible 4K frames within 1.5, 3 and 10 s respectively. On constrained
   Android Chromium (four cores, 4 GiB, 360 × 800 CSS px, DPR 2, 10 Mbit/s, 100 ms RTT) require
   generated within 2.5 s, compact within 5 s and zero native transfers. During drag and zoom
   target p95 frame intervals of 20/34 ms respectively. Allow no surface task over 50 ms.
   After 50 zoom and system switches, verify settled ceilings, no retained obsolete handles,
   no idle render loop and zero additional requests in flat views.
3. Keep the provider off by default. Version manifests independently of the pack. Old clients
   can ignore the provider. Unknown material versions fall back to generated graphics. Use
   additive migrations so the preceding application can run with delivery disabled. Exercise
   session isolation, negative `@GameMedia` contracts, disabled deployment, rollback, restore
   and private visual acceptance separately. Keep monitoring and cleanup working when disabled.
   Record bounded stage and pressure categories only. No raw fields, IDs, paths, hashes or
   optical values in logs, metrics, traces or support output. Production needs separate approval.

### Measured synthetic reference

The [stream generator](../../test-support/src/main/java/de/greluc/krt/profit/basetool/testsupport/starmap/SurfaceWorkload.java)
produces **470,134,853 bytes** across two systems. The following counts are measured by
`SurfaceWorkloadTest` and `WorkloadPngTest`. They measure the fixture and its framing.
End-to-end intake, validation memory and device timings require the actual implementation.

| Representation | Bytes |
| --- | ---: |
| 52 PNGs with stored DEFLATE blocks | 352,595,148 |
| Inflated rows including filters | 352,366,592 |
| Pixel samples | 352,321,536 |
| Base64 including padding | 470,126,896 |
| Largest single base64 value | 33,570,900 |
| Remaining JSON including delimiters | 7,957 |
| Space to the 512 MiB input ceiling | 66,736,059 |

The high-entropy fixture requires 56 full 8 MiB requests and a final 372,805-byte request.
The smaller 4 MiB option would require 113 requests and would exceed the 90/minute pacing
budget for a fast upload. The 8 MiB choice keeps the maximum package to 64 parts and leaves
48 MiB of the edge body volume for other traffic at the two-job ceiling. HTTP headers are
outside the body limit. No second base64 encoding is used.

## Consequences

Small requests and immutable channels bound work and make a system switch atomic. The price is
a scratch mount, database and backup growth, an expiry worker and repeated network transfers
after disposal. A disabled or unsupported installation keeps the existing map.

## Alternatives considered

- A single multipart upload exceeds the catalogue gate and the edge's buffering allowance.
- A pack embedded in the catalogue burdens search, prefetch and every device with unused media.
- A shared object store adds a second authorisation, backup and recovery boundary. PostgreSQL
  already commits selected pointers and their audit records together.

# ADR-0531 — Restrict shared surface media to the private starmap

- **Status:** Accepted
- **Date:** 2027-01-02
- **Deciders:** @greluc
- **Related:** [REQ-MAP-029 and REQ-MAP-037](../specs/starmap.md),
  [REQ-P4K-033](../specs/p4k-catalogue.md), [REQ-UI-018](../specs/ui-design-system.md),
  [ADR-0344](0344-game-texts-and-game-media-never-leave-the-basetool-to-third-parties.md),
  [ADR-0482](0482-the-starmap-draws-three-views-from-one-scene.md), #4681, #4682

## Context

The base map draws its own surfaces. Members want to recognise individual bodies while keeping
the same accessible map. An exported texture, an atmospheric profile and even a small preview
can all contain game media. The ordinary catalogue has no place for that content.

## Decision

The owner approved shared use by authorised members, including **both** compact and native 4K
colour. Only the shared acceptance cases apply. This decision permits implementation and a
private local acceptance exercise. It grants no production activation or redistribution rights.

An administrator may send an authorised standalone v1 surface pack over the protected application
connection to this installation. Only administrators may stage, inspect, activate, replace,
restore a previous binding, remove or withdraw a revision. A member can receive the material
of a visible body for display in 3D while signed in to that installation. Check the current
account, object, Build, revision and requested channel on every read. A compact request
never includes native bytes. No anonymous, public, general file, Exchange or connected-app access
is permitted, including for administrators acting through another client.

The source must be permitted for this use independently of any pack marker. An unknown origin
stays private. No value of `containsEncryptedSource`, including false or null, supplies permission.
Reject activation without verified catalogue identity or permission to use the source. Never
fetch a source string or accept arbitrary external images. REQ-XCH-050 and all ADR-0344 guards
continue to apply. The exception changes only the scope of archive media we may hold internally.

### Handling and disposal

| Class | Private preview and use | Shared storage and backup | Removal |
| --- | --- | --- | --- |
| Input JSON, source strings and upload parts | The operator selects a local file. Only a protected admin upload may leave the device. | Bounded temporary intake only. Exclude raw uploads from backups. | Discard on validation, cancellation or failure. Expire after 60 minutes idle. The operator controls the original file. |
| Validated compact colour and native colour | Admin candidate preview, then eligible members per tier | Separate protected channels in the application database, covered by database backups | Drop each binding on withdrawal. Apply the revision rules below to both tiers. |
| Linear relief, height mapping, cloud mask, atmosphere and orientation | Same checks as colour, including profiles with no image | Same database protection and backup as colour | Remove as part of the same revision, including optics-only changes. |
| Thumbnails and preview renders | Admin session memory only | No durable copy or backup | Release on preview exit or access loss. |
| Decoded pixels, normals, mip levels and derived textures | In-memory browser and GPU resources scoped to a session and revision | No shared cache, persistent browser store or backup | Cancel transfers and free handles on replacement, withdrawal, logout, account change or disposal. |
| Private comparison captures and real observations | Owner-approved reviewers on the protected local preview setup only | Restricted local report, outside source control, synchronisation, CI and application backups | Delete working copies after review and the report on withdrawal or completion of acceptance, retaining only an anonymous outcome. |

Use invented fixtures in development, automated tests and published examples. The approved
private exercise may use the matching local LIVE catalogue and exports in an isolated preview
with throwaway credentials. Remove its imported data on teardown. No other environment may use
real media without approval. Exclude bytes, paths, source names, real Build identifiers, captures
and archive-derived measurements from diagnostics, telemetry, support bundles and public evidence.

Validated candidates expire after 60 minutes idle. Keep an active revision until replacement or
removal. Retain at most one previous revision per system for rollback, until the next replacement
or 30 days, whichever comes first. Removal clears both bindings. Withdrawal also invalidates
affected candidates and rollback targets. Deny new reads immediately. Purge unreferenced media
within 24 hours, preserving only references still independently authorised. A shared storage
reference never restores access. Report failed cleanup to operations and retry until complete.

Protected database backups age out under [REQ-OPS-074](../specs/backup-recovery.md), 120 days
from the newest snapshot in the month plus at most four weekly store copies. Missed backups can
delay expiry and require follow-up. Do not edit immutable snapshots. Keep restored systems
isolated with surface handling off. Discard staged data, reconcile withdrawals against the
operator's current authorisations, purge unapproved material and revalidate each surviving
binding before any read. If permission cannot be established, discard the binding.

## Consequences

Keep the provider off until separately enabled. Disable it installation-wide on any unresolved
permission issue, stop uploads, previews and reads, and invalidate resident materials. For a
narrower withdrawal revoke all affected revisions, including those containing an affected native
tier. Disabling delivery alone does not erase stored copies. No server can recall an image a
viewer already captured. Both preview and detail identify the restriction and link to the
unchanged home notices.

Only the 3D renderer substitutes a material in the shared scene. Generated graphics remain
available without any media request. Aufsicht, Schema and the accessible list preserve all
information and actions. Catalogue upload limits, identity, visibility, history, surface type,
travel geometry and stock remain independent of the pack.

## Alternatives considered

- **Device-only loading** would avoid server custody and backup costs. Each member would need
  their own permitted copy, with no central coverage review, replacement or withdrawal.
- **Generated surfaces alone** minimise custody and remain the fallback for every unsupported
  case. They cannot reproduce the individual landmarks the owner wants members to recognise.

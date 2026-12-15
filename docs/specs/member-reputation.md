> **Doc type:** Living spec — kept in sync with `main`. Last reviewed: 2026-12-14.
> **Owner area:** REP · **Related ADRs:** [ADR-0455](../adr/0455-member-reputation-is-its-own-module-keyed-by-faction-and-scope.md), [ADR-0452](../adr/0452-the-p4k-import-keeps-the-reputation-records-and-reads-the-contracts-in-part.md)
> **Status:** The ladders, the member's and the admin's standings, the audit area, the privacy
> and monitoring companions and the page „Mein Ruf“ with the admin's member tab are implemented
> (REQ-REP-001…006).

# Member reputation

## Context & goal

Members record their standing with the game's factions, so an org unit can see who may take which
faction's contracts (#3601). A standing is picked from the game's own ladders, which the P4K import
keeps read-only (REQ-P4K-089, REQ-P4K-090); nothing is typed. The `reputation` module owns the
stored standings (ADR-0455); the catalogue answers with the ladders.

## Requirements

### REQ-REP-001 — The ladders come from the P4K catalogue

`catalogue.api.ReputationLadders` lists the factions a member may rank, sorted by name, each with
its scopes and every scope's ladder of standings, lowest first:

- A faction's scopes are the scopes of its reputation context while the context is listed, followed by the scopes its released
  contracts grant (REQ-P4K-089), each once.
- A scope is listed when it is named, not stamped deleted or hidden, has a ladder, and every
  standing of that ladder is named and neither stamped deleted nor hidden. A scope with one unnamed
  standing is left out whole.
- A faction is listed when it is named, not stamped deleted or hidden, and keeps at least one scope.

Names come in English and, where the game has one, German. The standings carry the game's `gated`
flag.

**Acceptance**

- [x] A faction lists its context's scopes, then its earned ones, without a duplicate; a ladder with
  an unnamed standing, a stamped faction and an unnamed faction are left out
  (`MemberReputationServiceTest`).

### REQ-REP-002 — A member records one standing per faction and scope

A signed-in member reads and writes their own standings; the member is always the caller, never a
path parameter:

| Request | Effect |
| --- | --- |
| `GET /api/v1/reputation/me` | the listed factions with their scopes, ladders and the member's stored standing per scope (`entry`: standing id, version, last update), or none |
| `PUT /api/v1/reputation/me/factions/{factionId}/scopes/{scopeId}` | stores `standingId`; `version` is absent for the first standing of the scope and the last seen version afterwards |
| `DELETE /api/v1/reputation/me/factions/{factionId}/scopes/{scopeId}?version=` | removes the stored standing, `204` |

- A faction or scope that REQ-REP-001 does not list answers `404`; a standing that is not on the
  scope's ladder answers `400`.
- Each scope has its own row and version (ADR-0455): a stale version, a missing version over a
  stored standing, or a version where nothing is stored answers `409`. Writing two scopes never
  conflicts.
- Storing the standing already stored changes nothing and records nothing.
- A stored standing of a scope or faction the catalogue stops listing is kept and left out of the
  view; it returns when the catalogue lists it again, and it can be cleared meanwhile.

**Acceptance**

- [x] A set is shown with its version and time to the member alone; a change needs the last
  version; a stale, missing or surplus version conflicts; two scopes are written independently;
  an unchanged standing records nothing (`MemberReputationServiceTest`).
- [x] A standing off the ladder is `400`, an unlisted scope or faction `404`; a hidden standing
  stays stored and can be cleared (`MemberReputationServiceTest`).
- [x] The member's endpoints act on the caller from the token (`MemberReputationControllerTest`).

### REQ-REP-003 — An admin reads and edits a member's standings

`GET`, `PUT` and `DELETE` under `/api/v1/reputation/admin/users/{userId}` do what REQ-REP-002
describes for the member the path names. They need the `ADMIN` role, at the method and at the
`/api/v1/*/admin/**` URL rule (REQ-API-023); the audit row names the admin as actor.

**Acceptance**

- [x] The admin's endpoints act on the member in the path (`MemberReputationControllerTest`) and
  stand in the authorization matrix with `hasRole('ADMIN')` (`AuthorizationMatrixTest`).

### REQ-REP-004 — The audit area „Ruf“

The audit domain `REPUTATION` keeps the standings' trail (REQ-AUDIT-001):

| Event | When |
| --- | --- |
| `REPUTATION_STANDING_SET` | a standing is stored or changed; the details name the faction, scope, standing and previous standing by catalogue row id |
| `REPUTATION_STANDING_CLEARED` | a standing is removed; the details name the faction, scope and standing |
| `REPUTATION_AUDIT_EXPORTED`, `REPUTATION_AUDIT_PURGED` | the export and the retention purge of the trail (REQ-AUDIT-003, -004) |

The subject is the stored row, labelled „faction · scope“ by the English names; the target is the
member. The admin viewer offers the tab „Ruf“ with these event types; the area is exempt from
`AuditDomainSilenceAnomaly`.

**Acceptance**

- [x] A change records one `REPUTATION_STANDING_SET` with the member as target, a clear one
  `REPUTATION_STANDING_CLEARED` (`MemberReputationServiceTest`).
- [x] The viewer's tab offers the four event types (`AdminAuditLogPageControllerTest`).

### REQ-REP-005 — Privacy, erasure and monitoring

- **Export:** the section `reputationStandings` lists the member's standings by faction, scope and
  standing name with their creation and update times (Art. 15 and 20, REQ-SEC-058).
- **Erasure:** a member's standings are deleted with the account (`ON DELETE CASCADE`).
- **Account merge:** the standings move to the surviving account; where both accounts hold a
  standing of the same faction and scope, the surviving account's stays.
- **Monitoring:** the gauge `basetool_reputation_standings` counts the stored standings
  (REQ-OBS-011) on the operations dashboard; there is no alert.

**Acceptance**

- [x] The export carries the member's standing and not another member's (`DataExportEndStateTest`,
  `PersonalDataExportCatalogueTest`).
- [x] The gauge is registered (`BusinessMetricsCollectorTest`); the merge and erasure coverage
  holds (`UserAccountMergeCoverageTest`, `GdprParticipantCoverageTest`).

### REQ-REP-006 — The page „Mein Ruf“ and the admin's member tab „Ruf“

The page „Mein Ruf“ (`/reputation`, in the personal menu „Persönlich“) lists one row per scope of
every faction REQ-REP-001 lists, in that order: the faction and the scope by their shown names
(REQ-P4K-023), a standing picker with the scope's ladder and „Nicht erfasst“, and the time of the
last update. The admin's member tab „Ruf“ (`/admin/members/{id}/reputation`) shows the same list
for the member in the path.

- Picking a standing stores it at once and „Nicht erfasst“ clears it (REQ-REP-002, REQ-REP-003).
  The write echoes the row's version; a `409` shows a notice and the list is read again.
- A search over the faction and scope names and the segment „Alle · Erfasst · Offen“ narrow the
  list in place (REQ-FE-001). The segment counts follow the search, not the segment.
- **Live update:** after every write the list re-renders in place and the page broadcasts
  `standings` into the member's room `reputation:{userId}` (`LiveSyncTopicClass.REPUTATION_OWN`,
  which the member or an admin may join). The member's other pages and an admin's member tab follow
  without a reload; a peer's change waits while a picker has the focus.
- A catalogue without factions shows an empty state, a failed read an error in place of the list.

**Acceptance**

- [x] One row per scope, with the stored standing selected and its update time; the search and the
  segment narrow the list and its fragment; the empty and error states render
  (`ReputationPageControllerMvcTest`, `ReputationListTest`).
- [x] The relays pass a set and a clear with the version to the caller's or the member's endpoints
  and relay a `409` (`ReputationPageControllerMvcTest`, `AdminMemberReputationControllerMvcTest`).
- [x] The tab renders under the member's name and tabs and refuses a member
  (`AdminMemberReputationControllerMvcTest`, `RouteGateSnapshotTest`).
- [x] The page's section keys match `REPUTATION_OWN` (`LiveSyncSectionMapParityTest`); the list
  filter swaps in place (`testListFilterJs`).

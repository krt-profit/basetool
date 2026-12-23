> **Doc type:** Living spec — kept in sync with `main`. Last reviewed: 2026-12-19.
> **Owner area:** REP · **Related ADRs:** [ADR-0455](../adr/0455-member-reputation-is-its-own-module-keyed-by-faction-and-scope.md), [ADR-0452](../adr/0452-the-p4k-import-keeps-the-reputation-records-and-reads-the-contracts-in-part.md), [ADR-0024](../adr/0024-opt-in-global-blueprint-sharing.md) (Amendment 1), [ADR-0463](../adr/0463-a-list-of-named-groups-with-their-own-fields-renders-as-group-bands.md)
> **Status:** The ladders, the member's and the admin's standings, the audit area, the privacy
> and monitoring companions, the page „Mein Ruf“ with the admin's member tab and the tab
> „Org-Einheit“ with the Kartell-wide sharing are implemented (REQ-REP-001…008); a patch
> change's reputation reset clears the standings stored before its live time (REQ-PATCH-019).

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
- A ladder is sorted by the standings' minimum reputation, because the game files list some ladders
  highest first (Wikelo Emporium). Standings with the same minimum keep the game's order; one
  without a minimum comes last.
- A faction is listed when it is named, not stamped deleted or hidden, and keeps at least one scope.

Names come in English and, where the game has one, German. The standings carry the game's `gated`
flag.

**Acceptance**

- [x] A faction lists its context's scopes, then its earned ones, without a duplicate; a ladder with
  an unnamed standing, a stamped faction and an unnamed faction are left out
  (`MemberReputationServiceTest`).
- [x] A ladder the game lists highest first is listed lowest first (`MemberReputationServiceTest`).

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
| `REPUTATION_SHARING_CHANGED` | a member switches the Kartell-wide sharing on or off (REQ-REP-008); the details carry the new value |
| `REPUTATION_STANDINGS_RESET_BY_PATCH` | a patch change's reputation reset clears the standings stored before its live time (REQ-PATCH-019); the subject is the patch change with its label, the details carry the standings and members cleared and the patch change id |
| `REPUTATION_AUDIT_EXPORTED`, `REPUTATION_AUDIT_PURGED` | the export and the retention purge of the trail (REQ-AUDIT-003, -004) |

The subject of a standing's event is the stored row, labelled „faction · scope“ by the English
names; the target is the member. The admin viewer offers the tab „Ruf“ with these event types; the area is exempt from
`AuditDomainSilenceAnomaly`.

**Acceptance**

- [x] A change records one `REPUTATION_STANDING_SET` with the member as target, a clear one
  `REPUTATION_STANDING_CLEARED` (`MemberReputationServiceTest`).
- [x] A patch change's reset records one `REPUTATION_STANDINGS_RESET_BY_PATCH`
  (`ReputationPatchResetServiceTest`).
- [x] The viewer's tab offers the six event types (`AdminAuditLogPageControllerTest`).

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

The page „Mein Ruf“ (`/reputation`, in the personal menu „Persönlich“) is the first tab of the
page „Ruf“, beside „Org-Einheit“ (REQ-REP-007). It lists every faction REQ-REP-001 lists, in that
order, as one group band (ADR-0463): the faction's shown name (REQ-P4K-023) and its progress
„x / y erfasst“ in the head, and one field per scope beside it. A field carries the scope's shown
name, the date of the last update (the time stamp in its title), a standing picker with the
scope's ladder and „Nicht erfasst“, and, for a recorded standing, a step meter „Stufe x von y“ on
that ladder. The admin's member tab „Ruf“ (`/admin/members/{id}/reputation`) shows the same list
for the member in the path.

- Picking a standing stores it at once and „Nicht erfasst“ clears it (REQ-REP-002, REQ-REP-003).
  The write echoes the field's version; a `409` shows a notice and the list is read again.
- A search over the faction and scope names and the segment „Alle · Erfasst · Offen“ narrow the
  list in place (REQ-FE-001). The segment counts follow the search, not the segment; a faction's
  progress counts all its scopes, whatever the search and the segment show. The page head counts
  the factions shown.
- **Live update:** after every write the list re-renders in place and the page broadcasts
  `standings` into the member's room `reputation:{userId}` (`LiveSyncTopicClass.REPUTATION_OWN`,
  which the member or an admin may join). The member's other pages and an admin's member tab follow
  without a reload; a peer's change waits while a picker has the focus. The backend publishes
  into the same room when a patch change clears the member's standings (REQ-PATCH-019).
- A catalogue without factions shows an empty state, a failed read an error in place of the list.

**Acceptance**

- [x] One band per faction with its progress over all its scopes, one field per scope with the
  stored standing selected, its update time and its step meter; the search and the segment narrow
  the list and its fragment; the empty and error states render (`ReputationPageControllerMvcTest`,
  `ReputationListTest`).
- [x] The relays pass a set and a clear with the version to the caller's or the member's endpoints
  and relay a `409` (`ReputationPageControllerMvcTest`, `AdminMemberReputationControllerMvcTest`).
- [x] The tab renders under the member's name and tabs and refuses a member
  (`AdminMemberReputationControllerMvcTest`, `RouteGateSnapshotTest`).
- [x] The page's section keys match `REPUTATION_OWN` (`LiveSyncSectionMapParityTest`); the list
  filter swaps in place (`testListFilterJs`).

### REQ-REP-007 — The tab „Org-Einheit“

`GET /api/v1/reputation/units/overview` answers a signed-in caller with every faction REQ-REP-001
lists, each scope with its whole ladder, and per standing the members in reach who hold it, by
their shown names sorted by name. The reach is the hangar unit tab's (REQ-HANGAR-003, ADR-0048):
the members of the org unit chosen in the switcher; without one, the members of every org unit
the caller belongs to or leads, and every member for an OL member or an admin in „Alle
Org-Einheiten“. A member who shares their standings is listed beyond that reach
(REQ-REP-008), so a caller without an org unit sees the ladders with the sharers only. A stored
standing the ladder no longer lists and a holder without an account are left out.

The tab „Org-Einheit“ (`/reputation/unit`, labelled with the chosen unit's shorthand) lists one
group band per faction with a held standing (ADR-0463), in it one block per scope with a held
standing, and in that one line per standing somebody in reach holds: the standing, the count, a
step meter „Stufe x von y“ on the scope's ladder and the first four holders as chips. „+ n weitere“
opens a line with the others and „Weniger anzeigen“ folds it again, as the blueprint overview does
(REQ-INV-012). Within a scope the highest standing comes first. The page head counts the factions
shown.

- The search over the faction, scope, standing and holder names, and the filters „Fraktion“,
  „Bereich“ and „Mindeststufe“ narrow the list in place (REQ-FE-001), shown as filter chips. The
  minimum offers the chosen scope's ladder and stays disabled until a scope is chosen.
- **Live update:** these changes broadcast `standings` into the global room `reputation-units`
  (`LiveSyncTopicClass.REPUTATION_UNITS`) after the commit:
  - a stored, changed or cleared standing;
  - an account merge that moves standings;
  - an erased account;
  - a member who joins or leaves an org unit (REQ-ORG-033).

  Every open tab reads its own reach again; a line opened with „+ n weitere“ stays open. An edit of
  a membership's flags or rank changes nobody's reach and broadcasts nothing.
- An empty reach shows an empty state, a filter without matches offers its reset, and a failed read
  shows an error in place of the list.

**Acceptance**

- [x] The overview lists every scope with its ladder and the holders sorted by name for the chosen
  unit, the units of a caller without a choice and every member for the admin's „Alle
  Org-Einheiten“; a caller without a unit reads no standing; a standing off the ladder and a
  holder without an account are left out (`ReputationUnitOverviewServiceTest`).
- [x] The endpoint reads the overview for the caller (`MemberReputationControllerTest`) and stands
  in the authorization matrix (`AuthorizationMatrixTest`).
- [x] A set, a clear, a merge that moves standings and an erased account broadcast the room after
  the commit; an unchanged standing and a merge without standings do not
  (`ReputationUnitLiveSyncIntegrationTest`).
- [x] A committed join or leave of an org unit sends the room one frame. A rolled-back join and an
  edit of a membership's flags send none (`ReputationUnitMembershipLiveSyncIntegrationTest`).
- [x] The bands by faction and scope, the lines with counts, step meters and folded holders, the
  filters with the scope's ladder, the fragment and the empty and error states render
  (`ReputationUnitPageControllerMvcTest`, `ReputationUnitListTest`).
- [x] The tab's section keys match `REPUTATION_UNITS` (`LiveSyncSectionMapParityTest`); the empty
  state's reset puts the filters back on „Alle“ (`testListFilterJs`).

### REQ-REP-008 — Kartell-wide sharing

A member chooses on the profile page whether every org unit sees their standings (section „Ruf
freigeben“). The choice is off by default, belongs to the member alone and carries its own
version (`member_reputation_sharing`, one row per member who switched it on once; no row reads as
off). `GET` and `PUT /api/v1/reputation/me/sharing` read and set the caller's own choice; a stale
version answers 409 (REQ-SEC-047), and a write that keeps the value changes nothing.

- While the choice is on, the member's standings appear in the tab „Org-Einheit“ (REQ-REP-007) of
  every caller, also outside the caller's reach. Such a holder carries `unitMember = false` and
  shows as a dashed chip (`chip--external`) with the hint and the hidden text „kein
  Einheitsmitglied“, as the blueprint overview marks a global sharer (REQ-INV-018). For the
  admin's „Alle Org-Einheiten“ everyone is in reach and nobody is marked.
- The choice widens who is shown, never who may open the tab or what the tab offers; the
  endpoints of REQ-REP-007 and their checks stay as they are (ADR-0024).
- **Audit:** a change is recorded as `REPUTATION_SHARING_CHANGED` with the member as target and the
  new value as `enabled`; an unchanged write records nothing (REQ-AUDIT-001).
- **Live update:** a change broadcasts `standings` into `reputation-units` after the commit, so the
  open unit tabs add or drop the member. The profile section saves in place (REQ-FE-001).
- **Monitoring:** the gauge `basetool_reputation_sharing_members` counts the members sharing
  (REQ-OBS-011) beside the standings on the operations dashboard; there is no alert.
- **Account lifecycle:** the row goes with the account (`ON DELETE CASCADE`); an account merge keeps
  the kept account's choice (REQ-SEC-045); the data export carries the choice as
  `reputationSharing` (REQ-SEC-058).

**Acceptance**

- [x] The choice reads as off without a row, is stored, audited and announced to the unit room
  after the commit on a change, is neither stored, audited nor announced when unchanged, and
  refuses a stale version (`MemberReputationSharingsTest`).
- [x] A sharer outside the caller's reach is listed and marked, a sharing unit member is not
  marked, a caller without a unit sees the sharers, and nobody is marked for „Alle
  Org-Einheiten“ (`ReputationUnitOverviewServiceTest`).
- [x] The endpoints read and set the caller's own choice (`MemberReputationControllerTest`) and
  stand in the authorization matrix (`AuthorizationMatrixTest`); the merge leaves the source's row
  (`UserReassignmentOrderTest`); the export carries the section (`DataExportEndStateTest`,
  `PersonalDataExportCatalogueTest`).
- [x] The profile section renders the stored choice, falls back to off, and saves with and without
  a script (`ProfileReputationSharingMvcTest`, `ProfileSettingsPatternRenderTest`); the tab marks
  a holder from outside (`ReputationUnitPageControllerMvcTest`).

> **Doc type:** Living spec — kept in sync with `main`. Last reviewed: 2026-11-30.
> **Owner area:** HANGAR · **Related ADRs:** [ADR-0245](../adr/0245-group-recipients-time-based-notices-and-muting-extend-the-notification-engine.md)

# Hangar and blueprint notifications

## Context & goal

Issue #2414 tells a member when somebody else touched their ships or blueprints, and tells a mission's
leadership when an assigned ship drops out of a plan. Each notice is published after the commit, never
for the actor, carries only ship type names, mission and unit names, counts and the acting member's
display name (never a ship's own free-text name), and has a seeded, admin-editable rule. Each can be
muted (REQ-NOTIF-027).

## Requirements

### REQ-HANGAR-005 — A ship assigned to a unit tells its owner

`MissionStructureService#addUnitToMission` and `#updateMissionUnit` call
`MissionNotificationPublisher#shipAssigned` when a unit gets a ship (new, or a different one) whose
owner is not the acting member; the default rule (`EVENT_RECIPIENT`, actor excluded) names the ship type,
the mission, the unit and the planned start. Taking the ship off the unit, or swapping it, publishes
`HANGAR_SHIP_UNASSIGNED_FROM_UNIT`, which clears the former owner's notice for that unit (per-recipient
supersede, REQ-NOTIF-025); keeping the same ship announces nothing. The notice belongs to the unit
(`MISSION_UNIT`), so it links to the owner's hangar. It names the ship's type as the database holds
it when the unit write publishes the notice (`ShipRepository#findShipTypeName`), never through a
ship type the write's persistence context loaded before, so a rename committed in between counts.

A loaner (REQ-HANGAR-035) is assigned like a ship and tells its owner the same way, naming the
loaner type. The notice carries the coded `kindCode` (`ShipKind`: `SHIP` or `LOANER`, never the
origin, which is purchase data); `LOANER` picks the variant
`notifications.type.HANGAR_SHIP_ASSIGNED.kind.LOANER`, „Dein Loaner {shipType} wurde im Einsatz
{mission} der Einheit {unit} zugeteilt (Start {start})", and `SHIP`, like a notice stored without a
kind, keeps the type's own text (REQ-NOTIF-028). Taking the loaner off the unit or swapping it
clears the notice as for a ship.

### REQ-HANGAR-006 — A ship leaving a mission tells the mission about its gap, with its cause

When ships leave the mission units that carry them, the hangar calls
`ShipLeavesMissionsObserver#shipsLeave` with a coded cause (`ShipLeaveCause`) inside the transaction
that causes it, while the ships' rows still exist. The mission module's `MissionUnitShipRelease`
locks the units of all these ships in ascending id order, releases the units the cause names and
publishes one `HANGAR_SHIP_LEFT_MISSION` per released unit,
unless the unit's mission is `COMPLETED` or `CANCELLED`. A deleted ship leaves every unit, and in a
finished mission the reference goes without a notice; a ship that stays held
(`ShipLeaveCause#leavesFinishedMissions` is `false`) stays in the units of finished missions, which
are history. A released unit keeps its ship type and name. The default rule notifies the mission
leadership (`MISSION_LEADERSHIP`) and the unit's responsible member (`EVENT_RECIPIENT`), names the
ship **type** (never the ship's own name), the mission and the unit, and excludes the actor. After
the commit the crew board of every mission that lost a ship refreshes in place: the backend
announces the mission's room `mission:{id}` with the section `crew` (REQ-FE-010).

**Actor.** The actor is whoever started the change: the member or administrator who deleted or
retyped the ship, and for a catalogue trigger the administrator who set the concept-ship override or enqueued
the P4K import, or the system actor for a change no member started (an automatically applied
matrix revision, a scheduled run). That actor is the one the rule excludes.

The notice carries the cause as `causeCode`. Every cause renders as the one notification type
`HANGAR_SHIP_REMOVED_FROM_UNIT`, so a member who muted it stays muted, and the cause picks the text:
the variant `notifications.type.HANGAR_SHIP_REMOVED_FROM_UNIT.cause.<code>` where the bundles hold
one, the type's own text otherwise (REQ-NOTIF-028). A notice stored without a cause reads as
`DELETED`.

| Cause | When the ship leaves | Text |
|-------|----------------------|------|
| `DELETED` | The ship is deleted: `HangarService#deleteShip`, `#deleteAllShipsForUser` and the patch wipe (REQ-PATCH-015), every path through `HangarShipRemoval`, and the account deletion below | The type's own text: the ship „wurde gelöscht und fällt aus der Planung" |
| `NOT_FLIGHT_READY` | The ship's type becomes a concept ship by any catalogue trigger (REQ-P4K-081): `HangarConceptMarks` releases every ship of the type from the units of `PLANNED` and `ACTIVE` missions. Or a hangar write retypes the ship to a concept type (REQ-P4K-080): `HangarService#updateShip`, which „Meine Schiffe", the admin member hangar and the Exchange's ship change sets share, releases it the same way, after flushing the retype, so an assignment that locked the ship meanwhile is released too. Finished missions keep it | `.cause.NOT_FLIGHT_READY`: the ship „ist als Konzeptschiff nicht flugbereit und fällt aus der Planung" |
| `LOANER_ENDED` | The member no longer holds the loaner: its last granting ship went or was retyped, or a catalogue trigger stopped granting it (REQ-HANGAR-036), or a merge left the member a second loaner of its type and dropped it (REQ-HANGAR-041). The reconciler deletes the row through `HangarShipRemoval`, which releases every unit carrying it | `.cause.LOANER_ENDED`: the loaner „wird nicht mehr gewährt und fällt aus der Planung" |
| `LOANER_HIDDEN` | The member or an administrator hides the loaner (REQ-HANGAR-044), which counts as the loaner leaving: `HangarLoanerVisibility` releases every unit carrying it, those of finished missions without a notice, while its row stays. A loaner shown again is not assigned again | `.cause.LOANER_HIDDEN`: the loaner „wurde ausgeblendet und fällt aus der Planung" |

The account deletion (REQ-DATA-008) does the same for every ship of the departing member, with the
cause `DELETED`: `HangarUserErasure` calls `ShipLeavesMissionsObserver#beforeOwnerShipsDelete`
before its bulk delete, and `MissionUnitShipRelease` reads the affected units as a projection and
releases them with one set-based update, so no ship or unit enters the deletion's persistence
context. The notice is the same, because its text names no actor; the actor is the deleting admin,
or the system actor when no member is signed in (the scheduled execution of a deletion request), and
the departing member is never its `EVENT_RECIPIENT`.

The account merge drops a source's loaner of a type the target holds before it moves the source's
unit responsibilities (REQ-HANGAR-041). The hangar releases it through the overload of
`ShipLeavesMissionsObserver#shipsLeave` that carries the merge's `AccountMerge`, and a unit the
source is responsible for names the target as its `EVENT_RECIPIENT`, the account the member keeps.

### REQ-HANGAR-007 — A bulk reset of the fitted marks tells each owner

`HangarFittedResetService#resetAllFittedStatus` counts the fitted ships per owner in the caller's scope before it
clears them and publishes one `HANGAR_FITTED_RESET_FOR_OWNER` per owner with their count; ships the
relocation lock keeps from the caller (REQ-PATCH-023) are neither cleared nor counted. A ship of a
concept type carries no fitted mark and is skipped too (REQ-HANGAR-016, REQ-P4K-081): the reset's
statements leave it out (`ShipRepository#FITTED_FOR_RESET`). A loaner (REQ-HANGAR-042) is cleared
and counted like a ship, in the audit's `ships` and in the owner's `count`. The default rule
notifies the owner and excludes the actor, so an officer resetting their own ships hears nothing.

**Enforced by:** `ShipRepositoryPersonalHangarTest#resetAllFittedScoped_skipsAConceptShip`,
`HangarFittedResetServiceTest`, `HangarLoanerEntriesIntegrationTest`.

### REQ-HANGAR-008 — An admin changing a member's hangar or blueprints tells the member

`HangarService#addShipByAdmin`, `#updateShipByAdmin`, `#deleteShipByAdmin` and
`HangarShipOrgUnitService#changeShipOrgUnitByAdmin` (the admin endpoints under `/hangar/admin/users/{userId}/ships`, used by
the admin member hangar of REQ-HANGAR-011 / -012) publish `HANGAR_CHANGED_BY_ADMIN`;
`#bulkChangeShipOrgUnitByAdmin` publishes one notice per action — `HANGAR_CHANGED_BY_ADMIN` when one
ship moved, `HANGAR_SHIPS_ORG_UNIT_CHANGED_BY_ADMIN` with the `count` when several did, nothing when
none did; `HangarShipOriginService#bulkChangeOriginByAdmin` (REQ-HANGAR-018) likewise publishes
`HANGAR_CHANGED_BY_ADMIN` (`UPDATED`) for one changed ship and `HANGAR_SHIPS_ORIGIN_CHANGED_BY_ADMIN`
with the `count` for several, never naming the origin; `PersonalBlueprintService#addForUser`,
`#addBatchForUser`, `#updateForUser`, `#deleteForUser` and the admin import apply
(`#announceImportByAdmin`) publish `BLUEPRINT_CHANGED_BY_ADMIN`; the global purge
`#deleteAllForAllUsers` counts the removable blueprints per owner first and publishes
`BLUEPRINT_PURGED_BY_ADMIN` to each member who lost some, with a hint to re-import or re-sync. The coded
`changeCode` is `ADDED`, `UPDATED`, `DELETED`, `ORG_UNIT_CHANGED` or `IMPORTED`. An admin changing their
own data hears nothing.

**Loaners (REQ-HANGAR-042).** `HangarLoanerService#updateLoanerByAdmin` (the loaner's location and
fitted mark, `PUT /hangar/admin/users/{userId}/loaners/{loanerId}`) and the unit change of a
member's loaner publish `HANGAR_CHANGED_BY_ADMIN` in the loaner wording „{actor} hat in deinem
Hangar einen Loaner {change}: {shipType}", named by the loaner's type: the leading coded
`kindCode`, the name of the row's `ShipKind` (`SHIP` or `LOANER`, on every such notice), picks the variant `notifications.type.HANGAR_CHANGED_BY_ADMIN.kind.LOANER`
(REQ-NOTIF-028), and `changeCode` is `UPDATED` or `ORG_UNIT_CHANGED`. A bulk unit change counts a
loaner as a ship in `HANGAR_SHIPS_ORG_UNIT_CHANGED_BY_ADMIN`.

**Hiding and showing loaners (REQ-HANGAR-044).** `HangarLoanerVisibility#setHiddenByAdmin`
(`PUT /hangar/admin/users/{userId}/loaners/{loanerId}/visibility`) publishes
`HANGAR_CHANGED_BY_ADMIN` in the loaner wording with the `changeCode` `HIDDEN` („ausgeblendet",
"hid") or `SHOWN` („eingeblendet", "showed") when the mark changed;
`#bulkSetHiddenByAdmin` (`POST /hangar/admin/users/{userId}/loaners/bulk-visibility`) publishes
one notice per action: `HANGAR_CHANGED_BY_ADMIN` when one loaner changed,
`HANGAR_LOANERS_VISIBILITY_CHANGED_BY_ADMIN` with the coded `changeCode` and the `count` when
several did („{actor} hat {count} Loaner in deinem Hangar {change}"), nothing when none did. The
default rule (`V472`) notifies the member (`EVENT_RECIPIENT`), excludes the actor and can be
muted.

**Enforced by:** `HangarNoticeIntegrationTest`, `HangarLoanerEntriesIntegrationTest`,
`HangarLoanerVisibilityIntegrationTest`, `LoanerChangedByAdminNoticeWordingTest`.

### REQ-HANGAR-030 — A catalogue change of a held ship type tells its holders once

When a catalogue trigger makes ship types concept ships or flight ready again or changes a
member's loaners (REQ-P4K-081, REQ-HANGAR-036: the administrator's override, an applied loaner
matrix revision and a mapping edit of the applied one (REQ-HANGAR-031), a pair override
(REQ-HANGAR-038), a P4K GUID arriving on or leaving a type the matrix marks, and a ship-type merge
(REQ-HANGAR-041)),
`HangarCatalogueLoaners`, the hangar's `LoanerGrantsObserver`, publishes one
`HANGAR_CHANGED_BY_CATALOGUE` per trigger to each member who holds a ship of a moved type or whose
loaners the trigger changed, however many such ships, types and loaners they hold: the observer
hears the trigger once, with all of its moved types, after `HangarConceptMarks` changed the ships.
The notice carries the member's types now a concept ship (their ships set to origin Pledge, the
fitted mark removed) in `conceptShips`, their types now flight ready in `flightReady`, the loaner
types they newly hold in `loanersAdded` and those they no longer hold in `loanersRemoved`, type
names only, each list in name order. The coded `markCode` names the lists the notice carries: the
types' part `CONCEPT_SHIP`, `FLIGHT_READY` or `BOTH` and the loaners' part `LOANERS_ADDED`,
`LOANERS_REMOVED` or `LOANERS`, joined by `_` when it carries both parts (`CONCEPT_SHIP_LOANERS_ADDED`
for the first revision); it picks the variant
`notifications.type.HANGAR_CHANGED_BY_CATALOGUE.mark.<code>` that names only those lists
(REQ-NOTIF-028). A type that loses the mark without a GUID becomes „Nicht im Spiel" and tells nobody
for its own sake. The default rule (`V461`) notifies that member (`EVENT_RECIPIENT`)
and excludes the actor of the trigger (REQ-HANGAR-006); the notice links to `/hangar` and can be
muted. A member's own write, an Exchange write and an administrator's write of a member's hangar
send no such notice: the member's own page, the change set's result and REQ-HANGAR-008 tell them.

### REQ-HANGAR-043 — A new loaner of a type the member owns import-locked ships of tells the member

An earlier hangar import may have created a member's loaner as an own ship, from a CCU Game
Fleetview entry. When a reconcile (REQ-HANGAR-036) gives a member loaner types of which they own a
*possible former loaner* — an own ship an import locked to `PLEDGE` that carries no pledge id
(REQ-HANGAR-015) — `LoanerHoldings` publishes one `HANGAR_POSSIBLE_FORMER_LOANERS` per member and
reconcile, naming every such newly held loaner type in `loanerTypes` (type names only, in name
order). Every reconcile trigger sends it except the member's own hangar import, whose result dialog
lists the candidates instead („Im Hangar, vermutlich frühere Loaner", REQ-HANGAR-015), and the
account erasure, which adds no loaner, and the daily repair run, which changes nothing a member
sees beyond the repaired loaners: the first revision applied and every later one or a rollback, a
mapping edit, a pair override (REQ-HANGAR-038), a concept mark or override, a ship-type or account
merge (REQ-HANGAR-041), a concept ship added or retyped by the member or an administrator, and an
Exchange write (`LoanerTrigger#hintsFormerLoaners`).
Nothing marks a member as told, so a loaner type held anew later tells them again; nothing is
deleted automatically. On a catalogue trigger it arrives beside `HANGAR_CHANGED_BY_CATALOGUE`
(REQ-HANGAR-030). The default rule (`V467`) notifies that member (`EVENT_RECIPIENT`) and does not
exclude the actor, since it also follows the member's own add of a concept ship; the notice links
to `/hangar` and can be muted. Ships an Exchange client created are never candidates, since no
import locked them; such a client offers their removal itself, based on `GET
/exchange/v1/me/loaners`.

**Acceptance**

- [x] Each event reaches the member its seeded rule names and never the actor.
- [x] Unassigning or swapping a ship clears the former owner's notice; keeping it announces nothing.
- [x] The assignment notice names the type as renamed after the write's transaction loaded it.
  *`MissionUnitShipTypeReadIntegrationTest`.*
- [x] An assigned loaner tells its owner in the loaner wording; an own ship, and a notice stored
  without a kind, keep the ship wording; swapping the loaner for a ship clears its notice.
- [x] A ship of a finished mission, a ship in no unit and an admin's own data announce nothing.
- [x] Deleting a member's account announces the gaps its ships leave in unfinished missions, never to
  that member.
- [x] A ship leaving its units sends one notice per released unit carrying its cause; the cause
  `DELETED` and a notice stored without a cause read as a deleted ship.
- [x] A type becoming a concept ship releases its ships from the units of planned and active
  missions with the cause `NOT_FLIGHT_READY`, the units keeping their type; completed and cancelled
  missions keep the ship.
- [x] A hangar write retyping a ship to a concept type, by the member or an admin, releases it from
  the units of planned and active missions with the cause `NOT_FLIGHT_READY`, the writer as the
  actor; the units keep type and name, finished missions keep the ship, and a retype to a
  flight-ready type keeps every unit.
- [x] An Exchange ship change set retyping a ship to a concept type releases it the same way and
  counts the released units in `detachedFromMissions`; a dry run releases none and reports 0
  (REQ-XCH-017). *`ExchangeShipWriteControllerTest`.*
- [x] A released unit refreshes its mission's crew board after the commit.
- [x] A type becoming a concept ship or flight ready tells each member holding it once, naming
  only the lists the notice carries, and never the trigger's actor.
- [x] One trigger moving several types, an applied loaner matrix revision that marks two types of a
  member for example, tells that member once, naming both.
- [x] A trigger that changes a member's loaners names the loaners added and removed in the same
  notice; a loaner that ends releases its units with the cause `LOANER_ENDED`.
- [x] A unit that lost its loaner keeps its type and name, and the loaner returning is not assigned
  to it again.
- [x] Hiding an assigned loaner releases its unit with the cause `LOANER_HIDDEN`, a finished
  mission's without a notice; showing it again assigns it to no unit.
  *`MissionLoanerIntegrationTest`.*
- [x] An admin hiding or showing one loaner tells the member with `HIDDEN` or `SHOWN`, several
  in one action with one `HANGAR_LOANERS_VISIBILITY_CHANGED_BY_ADMIN` and the count.
  *`HangarLoanerVisibilityIntegrationTest`.*
- [x] A member's own add of a concept ship, and the first revision applied beside the catalogue
  notice, tell the member once of the possible former loaners of the loaner types they newly
  hold; a type without one is not named, a reconcile adding no such type tells nothing, and the
  import tells nothing. *`HangarImportLoanersIntegrationTest`.*
- [x] A member who muted `HANGAR_SHIP_REMOVED_FROM_UNIT` hears nothing of any cause.
- [x] Every rule of the gap notice's event, the seeded one and an admin's own, matches
  `HANGAR_SHIP_LEFT_MISSION`.
- [x] One notice per member per reset or purge, with that member's count.
- [x] An admin's unit change of one or several ships tells the member once per action
  ([REQ-HANGAR-012](personal-hangar-overview.md)).
- [x] The default rules exist, are enabled, and use the intended selector kinds.

**Enforced by:** `HangarNoticeIntegrationTest`, `MissionStructureShipNoticeTest`, `MissionUnitShipReleaseTest`,
`HangarServiceTest`, `HangarFittedResetServiceTest`, `HangarUserErasureTest`,
`UserDeletionShipReleaseIntegrationTest`,
`HangarShipAdminOrgUnitChangeIntegrationTest`,
`PersonalBlueprintServiceTest`, `SeededNotificationRulesIntegrationTest`,
`V456ShipLeftMissionRuleMigrationTest`, `ShipLeftMissionNoticeWordingTest`,
`ConceptMarkConsequencesIntegrationTest`, `LoanerMatrixApplyIntegrationTest`,
`HangarRetypeToConceptShipIntegrationTest`, `HangarTypeStatusLiveSyncTest`,
`ExchangeShipWriteControllerTest`, `HangarChangedByCatalogueNoticeWordingTest`,
`LoanerReconcileIntegrationTest`, `P4kConceptMarksIntegrationTest`,
`MissionLoanerIntegrationTest`, `ShipAssignedNoticeWordingTest`,
`HangarImportLoanersIntegrationTest`, `PossibleFormerLoanersNoticeWordingTest`,
`MissionUnitShipTypeReadIntegrationTest`,
`NotificationPageControllerTest` (`targetOf_…`) · **Code:** `mission/api/events/MissionNotices`,
`hangar/api/ShipKind`, `hangar/api/ShipRepository`,
`admin/api/events/HangarNotices`, `mission/internal/MissionNotificationPublisher`,
`mission/internal/MissionStructureService`, `mission/internal/MissionUnitShipRelease`,
`hangar/api/ShipLeavesMissionsObserver`, `hangar/api/ShipLeaveCause`,
`hangar/internal/HangarShipRemoval`, `hangar/internal/HangarConceptMarks`,
`hangar/internal/HangarCatalogueLoaners`, `hangar/internal/FormerLoaners`,
`hangar/internal/LoanerHoldings`, `hangar/internal/HangarService`,
`hangar/internal/HangarShipOrgUnitService`, `hangar/internal/HangarFittedResetService`,
`hangar/internal/HangarUserErasure`, `blueprint/internal/PersonalBlueprintService`,
`hangar/api/ShipRepository#countFittedByOwnerScoped`,
`blueprint/api/PersonalBlueprintRepository#countRemovableByOwner`,
`V280__seed_hangar_and_blueprint_notification_rules.sql`,
`V291__seed_admin_ship_org_unit_notification_rule.sql`,
`V456__rename_ship_left_mission_rule.sql`,
`V461__seed_catalogue_hangar_change_notification_rule.sql`,
`V467__seed_possible_former_loaners_notification_rule.sql`,
`V468__loaner_hide_marks.sql`, `hangar/internal/HangarLoanerVisibility` · **Issues:** #2414, #2601, #3260, #3703,
#3707, #3710, #3722, #3723

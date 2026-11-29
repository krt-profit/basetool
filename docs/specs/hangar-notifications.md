> **Doc type:** Living spec — kept in sync with `main`. Last reviewed: 2026-11-25.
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
(`MISSION_UNIT`), so it links to the owner's hangar.

### REQ-HANGAR-006 — A ship leaving a mission tells the mission about its gap, with its cause

When a ship leaves the mission units that carry it, the hangar calls
`ShipLeavesMissionsObserver#shipLeaves` with a coded cause (`ShipLeaveCause`) inside the transaction
that causes it, while the ship's row still exists. The mission module's `MissionUnitShipRelease`
releases every unit that carries the ship and publishes one `HANGAR_SHIP_LEFT_MISSION` per released
unit, unless the unit's mission is `COMPLETED` or `CANCELLED`, where the reference goes without a
notice. The default rule notifies the mission leadership (`MISSION_LEADERSHIP`) and the unit's
responsible member (`EVENT_RECIPIENT`), names the ship **type** (never the ship's own name), the
mission and the unit, and excludes the actor.

The notice carries the cause as `causeCode`. Every cause renders as the one notification type
`HANGAR_SHIP_REMOVED_FROM_UNIT`, so a member who muted it stays muted, and the cause picks the text:
the variant `notifications.type.HANGAR_SHIP_REMOVED_FROM_UNIT.cause.<code>` where the bundles hold
one, the type's own text otherwise (REQ-NOTIF-028). A notice stored without a cause reads as
`DELETED`.

| Cause | When the ship leaves | Text |
|-------|----------------------|------|
| `DELETED` | The ship is deleted: `HangarService#deleteShip`, `#deleteAllShipsForUser` and the patch wipe (REQ-PATCH-015), every path through `HangarShipRemoval`, and the account deletion below | The type's own text: the ship „wurde gelöscht und fällt aus der Planung" |

The account deletion (REQ-DATA-008) does the same for every ship of the departing member, with the
cause `DELETED`: `HangarUserErasure` calls `ShipLeavesMissionsObserver#beforeOwnerShipsDelete`
before its bulk delete, and `MissionUnitShipRelease` reads the affected units as a projection and
releases them with one set-based update, so no ship or unit enters the deletion's persistence
context. The notice is the same, because its text names no actor; the actor is the deleting admin,
or the system actor when no member is signed in (the scheduled execution of a deletion request), and
the departing member is never its `EVENT_RECIPIENT`.

### REQ-HANGAR-007 — A bulk reset of the fitted marks tells each owner

`HangarService#resetAllFittedStatus` counts the fitted ships per owner in the caller's scope before it
clears them and publishes one `HANGAR_FITTED_RESET_FOR_OWNER` per owner with their count; ships the
relocation lock keeps from the caller (REQ-PATCH-023) are neither cleared nor counted. A ship of a
concept type carries no fitted mark and is skipped too (REQ-HANGAR-016, REQ-P4K-081): the reset's
statements leave it out (`ShipRepository#FITTED_FOR_RESET`). The default rule notifies the owner and
excludes the actor, so an officer resetting their own ships hears nothing.

**Enforced by:** `ShipRepositoryPersonalHangarTest#resetAllFittedScoped_skipsAConceptShip`,
`HangarServiceTest`.

### REQ-HANGAR-008 — An admin changing a member's hangar or blueprints tells the member

`HangarService#addShipByAdmin`, `#updateShipByAdmin`, `#deleteShipByAdmin` and
`#changeShipOrgUnitByAdmin` (the admin endpoints under `/hangar/admin/users/{userId}/ships`, used by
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

**Acceptance**

- [x] Each event reaches the member its seeded rule names and never the actor.
- [x] Unassigning or swapping a ship clears the former owner's notice; keeping it announces nothing.
- [x] A ship of a finished mission, a ship in no unit and an admin's own data announce nothing.
- [x] Deleting a member's account announces the gaps its ships leave in unfinished missions, never to
  that member.
- [x] A ship leaving its units sends one notice per released unit carrying its cause; the cause
  `DELETED` and a notice stored without a cause read as a deleted ship.
- [x] A member who muted `HANGAR_SHIP_REMOVED_FROM_UNIT` hears nothing of any cause.
- [x] Every rule of the gap notice's event, the seeded one and an admin's own, matches
  `HANGAR_SHIP_LEFT_MISSION`.
- [x] One notice per member per reset or purge, with that member's count.
- [x] An admin's unit change of one or several ships tells the member once per action.
- [x] The default rules exist, are enabled, and use the intended selector kinds.

**Enforced by:** `HangarNoticeIntegrationTest`, `MissionStructureShipNoticeTest`, `MissionUnitShipReleaseTest`,
`HangarServiceTest`, `HangarUserErasureTest`, `UserDeletionShipReleaseIntegrationTest`,
`HangarShipAdminOrgUnitChangeIntegrationTest`,
`PersonalBlueprintServiceTest`, `SeededNotificationRulesIntegrationTest`,
`V455ShipLeftMissionRuleMigrationTest`, `ShipLeftMissionNoticeWordingTest`,
`NotificationPageControllerTest` (`targetOf_…`) · **Code:** `mission/api/events/MissionNotices`,
`admin/api/events/HangarNotices`, `mission/internal/MissionNotificationPublisher`,
`mission/internal/MissionStructureService`, `mission/internal/MissionUnitShipRelease`,
`hangar/api/ShipLeavesMissionsObserver`, `hangar/api/ShipLeaveCause`,
`hangar/internal/HangarShipRemoval`,
`hangar/internal/HangarService`, `hangar/internal/HangarUserErasure`, `blueprint/internal/PersonalBlueprintService`,
`hangar/api/ShipRepository#countFittedByOwnerScoped`,
`blueprint/api/PersonalBlueprintRepository#countRemovableByOwner`,
`V280__seed_hangar_and_blueprint_notification_rules.sql`,
`V291__seed_admin_ship_org_unit_notification_rule.sql`,
`V455__rename_ship_left_mission_rule.sql` · **Issues:** #2414, #2601, #3260, #3703

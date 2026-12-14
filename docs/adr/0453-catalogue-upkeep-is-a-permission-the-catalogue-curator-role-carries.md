# ADR-0453 — Catalogue upkeep is a permission the Catalogue Curator role carries

- **Status:** Accepted
- **Date:** 2026-12-14
- **Deciders:** Repository owner (@greluc), by merging the change that brings it
- **Related:** [ADR-0355](0355-roles-are-held-in-the-basetool-database.md) (roles held in the
  Basetool) · [ADR-0427](0427-admin-rights-require-a-second-factor-the-identity-provider-attests-in-the-token.md)
  (Admin needs a second factor) · spec [`security-and-access.md`](../specs/security-and-access.md)
  (`REQ-SEC-095`, `REQ-SEC-088`, `REQ-SEC-004`) · [`ROLES_AND_PERMISSIONS.md`](../../ROLES_AND_PERMISSIONS.md)
  · issue #3091

## Context

Keeping the catalogue in step with the game is daily work: P4K review cases, the links of shops
and starmap objects to UEX rows, which items, ships, manufacturers, materials and locations are
shown, the hand-set material fields the import must not overwrite. All of it sat behind
`hasRole('ADMIN')`, so only an administrator could do it, and an administrator holds every other
right of the Basetool as well: members, roles, the Bank, the settings. The organisation wants
members who keep the catalogue without becoming administrators.

## Decision

1. **A permission, `CATALOGUE_CORRECT`, opens catalogue upkeep**, and a new application role,
   **Catalogue Curator** (code `CATALOGUE_CURATOR`), carries it. Admin carries it too. An admin
   assigns the role on the member page like the other four roles; it is global, not per org unit,
   and has no place in the role hierarchy.
2. **The gate is `hasAnyAuthority('CATALOGUE_CORRECT', 'ROLE_ADMIN')`** (`Roles.CAN_CORRECT_CATALOGUE`
   in backend and frontend). Admin passes it by its role as well as by its permission, so an
   administrator keeps catalogue upkeep whatever the stored permissions of the Admin role say, the
   way the hangar gate names `ROLE_ADMIN` beside its permissions. The URL rule of the four admin
   path families the curator needs (`/api/v1/catalog/admin/import/p4k/**`, `…/shops/**`,
   `…/starmap/**`, `…/game-items/**`) admits the same two authorities ahead of the generic
   `/api/v1/*/admin/**` rule; the handler gates decide.
3. **The reach is the issue's list and nothing beside it.** The curator gets the P4K review (run
   list, run reports, review cases and the review workspace), the shop terminal links, the starmap
   links, visibility and storage proposals, the obtainability of items, the release of a
   `MaterialP4kOverride`, and the master-data writes of materials, locations, ship-type and
   manufacturer visibility and the concept-ship override, with the pages that host these. Deleting
   a material stays with Admin: it removes every unit's minimum stock levels of it, a write into
   tenant data that REQ-ORG-028 keeps behind a scope gate or Admin. The P4K
   import itself stays with Admin (upload, preview, apply, mass guard, job list, the import-due
   banner, a preview's change report), and so do the UEX data and sync, the sync reports, the loaner
   matrix, quality tiers, material aliases, manufacturer wiki duplicates, mission data, blueprints,
   cities, stations, outposts, POIs and terminals, star systems and refining methods.
4. **`CATALOGUE_CORRECT` needs no second factor.** Only the stored Admin role confers nothing
   without the second factor in the token (ADR-0427); a curator's permission confers with a plain
   sign-in. An admin who signed in without the factor loses `CATALOGUE_CORRECT` with the Admin role
   unless another stored role grants it.
5. **Existing databases get the Admin row by migration** (`V500`): the role seeding creates a
   missing role but does not touch one that exists, so the migration adds `CATALOGUE_CORRECT` to
   the stored Admin role, and the seeding creates the Catalogue Curator role on the next start.

## Consequences

- An administrator can hand catalogue upkeep to a member without handing over members, roles,
  the Bank or the settings.
- A curator signs in without a second factor; whoever holds the role can change what the catalogue
  shows to every member, and every such change stays in the catalogue's audit trail.
- The navigation shows the curator's pages under *Administration*, gated by the role; the handler
  gate stays authoritative. A curator never sees the import panels of the P4K page.
- The live-sync room `catalogue-admin` admits the curator, so their open pages follow an admin's
  changes and the other way round.
- A new catalogue surface picks `CAN_CORRECT_CATALOGUE` or `HAS_ROLE_ADMIN` on purpose; the
  authorization matrix (`authorization-matrix.txt`) shows which one each operation carries.

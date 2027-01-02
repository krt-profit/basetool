# Role and Permission Matrix (Profit Basetool)

> **JobOrder authority:** Section 3.3 describes shared order rights and aUEC order actions. Section 3.11 covers Bank authority for linked payments. Each applicable money action starts with Bank selected and offers an explicit Bank-free choice. Account suggestions follow current Order and Bank authority. Bank staff confirm a linked deposit's custodian in the Bank queue. See the [shared order](docs/specs/orders-core.md), [aUEC procurement](docs/specs/orders-auec.md) and [optional Bank integration](docs/specs/orders-auec-bank.md) contracts.

The binding access requirements are in [Security and access](docs/specs/security-and-access.md) and [Org-unit tenancy](docs/specs/org-unit-tenancy.md). Check an individual decision against the [backend URL rules](backend/src/main/java/de/greluc/krt/profit/basetool/backend/app/api/SecurityConfig.java), the controller and service guards, and the [frontend URL rules](frontend/src/main/java/de/greluc/krt/profit/basetool/frontend/kernel/security/SecurityConfig.java). Role assembly is defined in [CustomJwtGrantedAuthoritiesConverter](backend/src/main/java/de/greluc/krt/profit/basetool/backend/scope/api/CustomJwtGrantedAuthoritiesConverter.java).

Section 4 of the [terms of use](docs/specs/security-and-access.md#req-sec-027--approved-client-software-is-a-contractual-obligation-not-only-a-gate)
describes how these permissions apply to connected applications. Client approval and member consent
are required in addition to the member's access to the relevant unit, bank account or job order.

## 0. Two enforcement layers (important for reading the matrix)

Every request passes through **two** mutually independent gates. An access is
only permitted if it passes **both**:

1. **URL matrix (`SecurityConfig.authorizeHttpRequests`)** — the outer gate.
   Defines per path: `permitAll()` (even anonymous), `authenticated()` or
   a concrete role. Evaluated *first*.
2. **Method-level `@PreAuthorize`** on controller/service — the inner gate.
   Refined via Spring Security SpEL, often with the beans
   `@requestScopeResolver`, `@accessGateService`, `@missionAccessPolicy`, `@specialCommandSecurityService`,
   `@orgRoleManagementSecurityService`, `@bankSecurityService` and `@authHelperService`.

The frontend adds a third, coarser gate of its own — the `@PreAuthorize` on its page and proxy
controllers and the `sec:authorize` on the navigation (§6). It can hide or refuse a surface the
backend would allow, never the reverse.

The two layers can only **tighten, never loosen**:

- URL `authenticated()` beats method `permitAll()` → the endpoint is
  *not* reachable anonymously, even if the method carries `permitAll()`
  (e.g. `HEAD /api/v1/terms/document` answers `401`: the URL rule is `GET`-scoped, the method is
  `permitAll()`).
- URL `permitAll()` + method `isAuthenticated()` → effectively **login
  required**. This combination used to carry most of the tool; since REQ-SEC-052 the URL layer
  names four paths and the catch-all is `authenticated()`, so the method gate is what distinguishes
  members from each other rather than members from the internet.

Whoever judges a permission must therefore read **both** layers.

---

## 1. The public surface

**There is no anonymous access to the tool** (ADR-0159, REQ-SEC-052). What answers without a login
is a list, and the list is the requirement:

| Where | What |
|---|---|
| **Frontend** | `/` (the landing page — name, one paragraph, the two login entries, the legal links, the Fan Kit band; **no data, no session**), `/impressum`, `/privacy`, `/terms`, `/licenses`, `/error(/**)`, the asset trees, `/favicon.ico`, `/robots.txt`, `/sm/**`, `/**/*.map`, `/manifest.webmanifest`, `/actuator/health(/**)`, and Spring Security's own login/logout endpoints |
| **Backend** | `GET /api/v1/terms/document`, `/internal/**` (machine-to-machine behind a shared-secret header), `/actuator/health(/**)`, `/error` |

Everything else requires authentication **and** a method gate. The backend's terms read is
`GET`-scoped, so a `HEAD` on it answers `401`.

A person without an account can participate in a mission when its leadership records them as an external participant. Self-registration for a mission requires a signed-in member.

### 1.1 What a visitor without a login may do

| Capability | Endpoint(s) | Gate |
|:---|:---|:---|
| **Read the landing page** — the product name, one paragraph, the two login entries, the legal links and the Fan Kit band. No data, and no session is created. | `GET /` | frontend `permitAll` |
| **Read the legal pages** | `GET /impressum`, `/privacy`, `/terms`, `/licenses` | frontend `permitAll` |
| **Read the Terms of Use document** — a document everyone must be able to read before agreeing to anything cannot require the consent it gates | `GET /api/v1/terms/document` | backend `permitAll`, `GET`-scoped |
| **Reach the login** | Spring Security's own `/oauth2/**`, `/login/**`, `/logout` | framework endpoints |
| **Fetch assets and the web app manifest** | the asset trees, `/favicon.ico`, `/robots.txt`, `/sm/**`, `/**/*.map`, `/manifest.webmanifest` | frontend `permitAll` |
| **Ask the backend about a colliding Discord first-login** — machine-to-machine from the Keycloak SPI, the shared secret is its only credential (REQ-SEC-022) | `POST /internal/discord/account-existence` | backend `permitAll` + `X-KRT-SPI-Secret` header |
| **Liveness** | `/actuator/health(/**)`, `/error` | `permitAll`; in production the actuator moved to the internal management port (ADR-0134) and the edge answers `404` |

That is the whole list, and it is enumerated rather than described: `AnonymousSurfaceSweepTest` and
`AnonymousSurfaceSweepMvcTest` issue **every** mapping the dispatcher knows without a principal, so
a path added next month is covered on the day it is added.

The signed-in footer includes the handbook, changelog and forum discussion. Signed-in users can also open these links from the phone menu.

### 1.2 What a visitor without a login may **not** do

Mission boards and sign-ups, operations, order queues, game catalogues, bank, inventory, refinery, hangar, blueprints, the member directory and administration require authentication. An approved account with no application role receives `403 NO_ROLE` (REQ-SEC-053). Membership flags and leadership seats grant rights only to a holder of `KRT Member` (REQ-SEC-015). The admin second-factor case is described in §2.

### 1.3 Data redaction among members (one level)

Mission responses are cleaned up server-side in [`MissionController`](backend/src/main/java/de/greluc/krt/profit/basetool/backend/mission/web/MissionController.java),
through [`MissionPeerRedactor`](backend/src/main/java/de/greluc/krt/profit/basetool/backend/mission/internal/MissionPeerRedactor.java):

- **Peer** (`cleanupMissionForPeer` / `cleanupParticipantForPeer` / `cleanupUnitForPeer` /
  `cleanupShipForPeer`) — for **every non-admin**: the owner, the managers and every nested user — participant, assigned ship's owner (as a reference: names and rank only) — are
  reduced to the peer shape (display/effective name, rank, description, squadrons; the username only
  without a display name): e-mail, roles, permissions, flags, join date and the Discord-link flag are dropped. The
  roster itself stays, as do the description, the organisation, the units, the frequencies, the
  Ablauf steps, the Ziele and each participant's payout preference and comment — a peer is a member
  of the organisation and reads the Einsatz's own planning data.
- **Ships** — a mission shows of an assigned ship, and the managers' ship picker of each offered
  ship, only its type, its owner and the loaner mark, to every reader including admins: no name,
  insurance, location, fitted mark, owning unit or version (`MissionShipDto`, REQ-SEC-040).
- The caller’s own `canEdit` and `canManageManagers` flags survive redaction. Anyone who may see the mission can see its owner and managers in the peer shape.

Mission read access is decided upstream by `MissionAccessPolicy.canSeeMission`. The mission and every parent must pass the read check. An internal mission with an owning unit requires read scope in that unit, while members may read an ownerless internal mission.

**Names and e-mails never end up in a peer response.** The rule
`peerReadableMissionEndpointsMustRedactPii` (ArchUnit) selects every endpoint whose gate admits a
peer — `canSeeMission` / `canAccessParticipant` — and fails the build if it returns a PII-carrying
mission DTO without the redaction pass. It used to select gates *without* `isAuthenticated()`, which
is why it never saw `joinMission` returning the full Einsatz, roster included, to the member who had
just joined.

**A Lager earmark names only a mission the reader may see.** An earmark on a mission the reader may
not see (`canSeeMission`) carries only the mission id and the amount and reads „Unbekannter
Einsatz", for every caller, an admin pinned to another unit included. The earmark writes and undos
look the earmark up without the reader's rights, so none of them fails on it (REQ-INV-027,
REQ-ORG-032).

> **`ROLE_NO_ROLE` is the successor of the `GUEST` role.** `GUEST` was an *authenticated* Keycloak
> user with no authorities at all, and the URL matrix's anonymous families then let it through — so
> "no role" quietly meant "the anonymous read surface". `V239` deleted the role; the marker that
> replaced it grants nothing and is refused by `PendingApprovalAccessFilter` with `403 NO_ROLE`
> (REQ-SEC-053) before any handler runs. In the frontend, `BackendRoleSyncFilter` parks such a
> caller on the no-role page, which says an administrator assigns the role — not that an approval
> is pending, which it is not.
>
> **Discord registration `PENDING`/`REJECTED` ≈ even less.** A new
> Discord sign-up lands without approval in `PENDING` (REQ-SEC-017): the entire
> authority assembly is short-circuited to the single authority `ROLE_PENDING_APPROVAL`
> — no realm roles, no permissions, no OrgUnit roles, and neither `ROLE_GUEST` nor `ROLE_NO_ROLE`.
> The order matters: a pending registration is told it is pending, rather than that it holds no
> role. Such users are routed in the frontend to the account-status page until,
> under `/admin/discord-registrations`, an admin approves them (then `ACTIVE`), **links** the
> registration onto an existing account (REQ-SEC-026 — for a member who already had an account but
> registered anew via Discord), or rejects them (`REJECTED`, stays without access). A rejection is
> **reversible**: the same page lists the rejected registrations and an admin can **reopen** one back
> to `PENDING` (REQ-SEC-034, ADR-0140), after which it is decided again through the ordinary approve
> path. Reopening is admin-only and audited, and is refused for any account that is not `REJECTED` —
> an `ACTIVE` member can never be pushed back into the queue and stripped of access. Roles/units are
> assigned **manually** after approval (Track 1).
>
> **The two non-approved states share that route but not its copy.** `PENDING` is told an
> administrator still has to approve the account; `REJECTED` gets a rejection notice with no
> automatic continuation and a pointer to contact an admin on Discord. Rejection is terminal — the
> backend refuses a second decision on a non-`PENDING` row — so showing it the waiting copy leaves
> a declined user waiting for a verdict that has already been reached (REQ-SEC-017).
>
> **`ROLE_INGEST_GATEWAY` ≈ a machine, not a member.** A Keycloak service account is a full user
> with a UUID `sub`, so the ingest gateway's own token was indistinguishable from a person's and
> ran the whole registration flow on itself (ADR-0129). A caller whose `azp` is on
> `app.security.ingest-gateway.client-ids` is now short-circuited to the single authority
> `ROLE_INGEST_GATEWAY` — no realm roles, no permissions, no OrgUnit roles, no `ROLE_GUEST`, and
> **no registration**. The authority is a marker, not a grant: nothing in this matrix keys on it,
> so the gateway's own bearer reaches no member surface. What fences it there is the consent gate,
> which it can never clear — recording consent is refused for this authority outright, so the
> invariant holds even in an environment that still carries the stray `app_user` row the gateway
> created for itself before the carve-out existed. That row can be removed in the member list: the
> delete guard that normally refuses a row Keycloak still knows exempts the service account of a
> configured gateway, because for such a row the two Keycloak views disagree by construction — an
> unfiltered user listing omits service accounts, so the roster sync marks it gone, while a
> by-id lookup finds it. The exemption is keyed on the name Keycloak reports for that id matching
> `service-account-<configured clientId>` exactly: usernames are unique per realm, so that name is
> occupied by the real service account and cannot be held by a hand-made row. It grants the gateway exactly one thing —
> permission to name a member in `X-Ingest-On-Behalf-Of` on an exchange route (below). A named
> authority rather than an empty set on purpose, so a misconfiguration reads as "authenticated as a
> machine" rather than as "not authenticated".
>
> The named member does **not** get their own authorities: on the exchange routes
> (`/api/v1/exchange/**`, REQ-XCH-009), the only ones that accept the header, they hold only
> `ROLE_EXCHANGE_MEMBER` and the capabilities the gateway relayed, and every route is gated by
> `@exchangeGate` against the client registry. *(Until 2026-09-28 the gateway could also name a
> member on the two import endpoints the SC Extractor's `/v1` routes relayed to, where the member's
> own authorities applied; those routes are removed and the import endpoints refuse the header,
> REQ-SEC-029.)* An `ADMIN`
> therefore has no admin authority there. A browser or app session reaches none of these routes,
> and one that sends `X-Exchange-Client` / `X-Exchange-Capabilities` is refused.

---

## 2. Roles & base permissions

The five application roles are `Admin`, `KRT Member`, `Bank Employee`, `Bank Management` and
`Catalogue Curator`.
They are held in the Basetool's `user_roles` alone; Keycloak holds none of them and no token carries
them (REQ-SEC-088, ADR-0355). The authority is the role name upper-cased with spaces turned into
underscores (`KRT Member` → `ROLE_KRT_MEMBER`), plus the role's seeded permissions from
[`DataInitializer`](backend/src/main/java/de/greluc/krt/profit/basetool/backend/app/internal/DataInitializer.java).
The constants live in `kernel.Roles` (backend) and `kernel.security.Roles` (frontend). In addition, a **role hierarchy**
applies.

**The roles are assigned in the Basetool** (REQ-SEC-088, ADR-0355): an admin assigns and withdraws
every role on the member page (tab *Rollen*), the bank management assigns and withdraws
`Bank Employee` in the bank grant management (*Bank-Mitarbeiter*). A user's role set has its own
counter (`roles_version`), separate from the user record's version. The last active admin keeps
`Admin` (`409 LAST_ADMIN`), withdrawing `KRT Member` is a departure, and the subjects in
`APP_BOOTSTRAP_ADMIN_SUBS` receive `Admin` at login while no active admin exists. Every change is
audited (`USER_ROLE_ASSIGNED` / `USER_ROLE_WITHDRAWN`) and announced to the member. Approving a
registration grants `KRT Member`. A change applies in the backend on the member's next request and
in the web UI within a minute; neither the login nor the roster sync writes a role. Keycloak keeps
only the realm role `Admin`, as the condition of the admin OTP (REQ-SEC-082): the backend maps it
to every holder of the Basetool's `Admin` and removes it from everyone else, after each role change
and each roster sync; the Basetool never reads it.

**`Admin` requires the second factor** (REQ-SEC-082, ADR-0427): the stored `Admin` grants
`ROLE_ADMIN` and the permissions only it carries only when the access token's `amr` claim lists
`otp`, i.e. the admin signed in with the OTP. Without it the request holds the member's other roles,
the memberships they unlock and the marker `ADMIN_SECOND_FACTOR_REQUIRED`, which no gate matches;
the bank's actor drops `Admin` too, the web shows no admin surface and offers *Mit zweitem Faktor
anmelden*. An admin who holds no other role is not a role-less account: they see the notice, not
the no-role page. Every "Admin" column below assumes the second factor.

**`Catalogue Curator` keeps the catalogue up to date without the rest of the admin area**
(REQ-SEC-095, ADR-0453). Its one permission `CATALOGUE_CORRECT`, which Admin also holds, opens
the P4K review, the corrections of single P4K values (REQ-P4K-093), the scmdb list and its
disables (REQ-P4K-099), the shop terminal links, the
starmap links and storage proposals, item obtainability and the master-data writes of materials
(without the delete), locations, ship types and manufacturers;
the gate is `hasAnyAuthority('CATALOGUE_CORRECT','ROLE_ADMIN')` (`Roles.CAN_CORRECT_CATALOGUE`).
The P4K import itself, UEX data, sync reports, the loaner matrix and the other admin surfaces stay
`hasRole('ADMIN')`. The role needs no second factor; an admin without it loses the permission
with the `Admin` role.

An account disabled in Keycloak loses every right in the Basetool once the roster sync has seen it
disabled, and no token of it lifts that lock (REQ-SEC-088). After re-enabling an account in
Keycloak, an admin runs *Sync now* (`POST /api/v1/users/sync`) so the Basetool lifts the lock at once
instead of at the next daily sync.

### Role hierarchy (backend + frontend identical)

```
ROLE_ADMIN   > ROLE_LOGISTICIAN
ROLE_ADMIN   > ROLE_MISSION_MANAGER
ROLE_ADMIN           > ROLE_BANK_MANAGEMENT
ROLE_BANK_MANAGEMENT > ROLE_BANK_EMPLOYEE
```

Admins therefore automatically satisfy every `LOGISTICIAN` and
`MISSION_MANAGER` check. There is no `OFFICER` role: the „Officer“ columns below mean **officer
reach** in the owning unit of the target (§7.1). Admins additionally satisfy every bank check
(`BANK_MANAGEMENT` and transitively `BANK_EMPLOYEE`); Bank Management satisfies
every `BANK_EMPLOYEE` check (REQ-BANK-007).

### Seeded authorities

| Role | Authorities (DataInitializer) |
|:---|:---|
| **Admin** | `HANGAR_READ`, `HANGAR_WRITE`, `MISSION_READ`, `MISSION_WRITE`, `MISSION_MANAGE`, `USER_MANAGE`, `ROLE_MANAGE`, `CATALOGUE_CORRECT` (+ `LOGISTICIAN`/`MISSION_MANAGER` via hierarchy) |
| **KRT Member** | `HANGAR_READ`, `HANGAR_WRITE`, `MISSION_READ` |
| **Bank Employee** | *(none — the fine-grained rights are app-managed grant rows, REQ-BANK-009)* |
| **Bank Management** | *(none — "see everything" visibility comes from the role itself, ADR-0011)* |
| **Catalogue Curator** | `CATALOGUE_CORRECT` (REQ-SEC-095) |

Of the seeded permissions only four are read anywhere: `HANGAR_READ` / `HANGAR_WRITE` (hangar URL
rule, the unit-overview and own-ship bulk-edit gates, and the `HANGAR_WRITE` delete-all gate),
`MISSION_MANAGE` (`MissionAccessPolicy` treats it like `ROLE_MISSION_MANAGER`, still scope-checked)
and `CATALOGUE_CORRECT` (the catalogue upkeep gate, REQ-SEC-095).
`MISSION_READ`, `MISSION_WRITE`, `USER_MANAGE` and `ROLE_MANAGE` are seeded but checked by no
endpoint — every member- and role-management endpoint has been `hasRole('ADMIN')` since the
Phase-4 lockdown.

### Monitoring UI (Grafana) — client role `grafana-admin` only

The operations-monitoring UI (epic [#936](https://github.com/krt-profit/basetool/issues/936),
ADR-0072) is a **separate, admin-only surface** — the only monitoring component with a public route.
It is published through the native nginx edge (`docker/edge/conf.d/40-grafana.conf.template`) and
authenticated through **Keycloak OIDC**, and login is granted **only** to
holders of the Keycloak client role `grafana-admin` on the `grafana` client: Grafana's
`role_attribute_path` maps it to Grafana's server-admin and `role_attribute_strict` denies everyone
else. The owner assigns the role in Keycloak to the few Grafana admins; the Basetool's own `Admin`
role does not grant it. The app-authority table above does **not** apply to Grafana — access is
purely the client-role gate. All other monitoring components (Prometheus, Alertmanager, Loki, Tempo, exporters) have no
public route at all. See [`docs/specs/observability.md`](docs/specs/observability.md) REQ-OBS-008.

### Contextual roles from OrgUnit memberships

`LOGISTICIAN` and `MISSION_MANAGER` are **not** Keycloak roles, but **flags per
OrgUnit membership** (`org_unit_membership.is_logistician` /
`is_mission_manager`) — and every leadership rank below (`SK_LEAD`, the four Staffel ranks, the
Bereich ranks, `OL_MEMBER`) mints both on its own reach. The
[`CustomJwtGrantedAuthoritiesConverter`](backend/src/main/java/de/greluc/krt/profit/basetool/backend/scope/api/CustomJwtGrantedAuthoritiesConverter.java)
promotes these into two authority surfaces:

- **Flat** `ROLE_LOGISTICIAN` / `ROLE_MISSION_MANAGER`, as soon as **any**
  membership (Staffel or SK) carries the flag — so all existing
  `hasRole('LOGISTICIAN')` gates keep working.
- **Contextual** `ROLE_LOGISTICIAN@<orgUnitId>` per (membership, flag) pair — so
  that the per-OrgUnit scoping at the `@PreAuthorize` call site
  (`@accessGateService.canEdit…`) can be resolved without a service roundtrip.

**The grants cascade** like officer reach (REQ-SEC-005): a Logistician or Mission-Manager grant —
flag or rank — in a **Bereich** covers the Bereich and the Staffeln and Spezialkommandos below it, a
grant in the **Organisationsleitung** covers every unit, a grant in a Staffel or Spezialkommando
covers that unit alone. Every per-unit Logistician and Mission-Manager gate and list reads this
cascaded set; with a unit pinned, only the pinned unit counts, and only when it lies in the set. An
admin passes within their own scope: every unit unpinned, the pinned unit pinned, and a target
without an owning unit only unpinned (REQ-ORG-032).

> The **old** `app_user.is_logistician` / `app_user.is_mission_manager` columns
> were removed with **V104** — the single source of truth is exclusively
> `org_unit_membership`. Membership-less accounts (admins, for instance) carry no
> Logistician/Mission-Manager flag.

### SK-Lead (special case)

A membership with rank `SK_LEAD` (which, per the DB CHECK `chk_org_unit_membership_role_kind`,
exists only on **Spezialkommando** rows; it replaced the `is_lead` flag dropped by V187)
automatically makes the user **both `LOGISTICIAN` and
`MISSION_MANAGER`** within *that one SK* (flat + contextual) — the lead stands
above both roles of their SK, analogous to an Officer being Logistician +
Mission-Manager of their own Staffel. Additionally, a lead who holds `KRT Member` may **manage the
members of their SK** (add/remove/toggle the `is_logistician`/`is_mission_manager`
flags) via `@specialCommandSecurityService.canManageMembers` — but never their own row nor another
lead's row (`canManageMember`), and only while the SK lies in the active context (REQ-ORG-032).
**Appointing or clearing the lead**
is for an Admin or the **Bereichsleiter of the SK's parent Bereich**
(`@orgRoleManagementSecurityService.canAppointSkLead`, REQ-ROLE-004) — never the lead themselves.
No carry-over to other SKs.

### Functional rank & delegated appointment (`MembershipRole`, ADR-0042)

Since V187, leadership is **one** rank enum `MembershipRole` on
`org_unit_membership` instead of the five old boolean flags
(`is_lead`/`is_bereichsleiter`/`is_bereichskoordinator`/`is_bereichsoperator`/`is_ol_member`,
removed with V187). Values: `MEMBER`, the Staffel ranks `STAFFELLEITER` /
`KOMMANDOLEITER` / `STELLV_KOMMANDOLEITER` / `ENSIGN`, the Bereich ranks
`BEREICHSLEITER` / `BEREICHSKOORDINATOR` / `BEREICHSOPERATOR`, `OL_MEMBER` and
`SK_LEAD` (scoped per `OrgUnitKind` via DB CHECK). `is_logistician` /
`is_mission_manager` remain **orthogonal** flags and are **not** folded into the
rank. Every Staffel leadership rank grants officer-equivalent reach **only over
its own Staffel** (contextual `LOGISTICIAN`/`MISSION_MANAGER` like `SK_LEAD`), no
admin rights, no cascade (REQ-ROLE-002).

Appointment runs through a **delegated ladder without self-promotion**
(REQ-ROLE-004), operable on **Staffel → Meine Einheit → Leitung**: Admin →
OL members; OL → Bereichsleiter; Bereichsleiter → Staffelleiter / SK-Leiter /
Bereichskoordinatoren / -operatoren (own Bereich); Staffelleiter →
Kommandoleiter / Stellvertreter / Ensigns + Kommandogruppen (own Staffel, at most
four Kommandogruppen and four of each of the three ranks; a Kommandogruppe is
optional for all three, ADR-0322). To appoint a rank, you must hold a **strictly higher**
rank — nobody promotes themselves. Every appointment is logged in the audit log
„Rollen & Mitglieder"; the rank is the only record of the seat (REQ-ROLE-006).

### Officer reach (leadership & bank)

There is no `OFFICER` role: nothing in Keycloak or the database grants it, and no code reads it
(ADR-0300, REQ-SEC-004). What the „Officer“ columns below mean is **officer reach**, derived from the
org-unit seat and checked against the owning unit of the target (§7.1, REQ-SEC-015):

- **Every Organisationsleitung member, Bereich rank, SK lead and Staffel leadership rank
  (Staffelleiter, Kommandoleiter, stellvertretender Kommandoleiter, Ensign) has officer reach** in the
  units the seat reaches — and only there. A seat confers rights only while its holder has `KRT Member`.
- **The frontend gates the officer surfaces on the capability flags** the backend reports for the
  active context (e.g. the „Leitung“ page); the backend decides every action per unit.
- **Bank Management (`BANK_MANAGEMENT`) gets no officer reach.** Bank Employees and Bank Management
  rely exclusively on `BANK_*` (REQ-BANK-007).
- **Consequence for the bank:** the Sonderkonto auto-visibility (`SPECIAL`, REQ-BANK-037) decides
  **by membership** (OL member or Bereichsleiter), never by officer reach — Staffel officers and
  SK leads therefore do **not** see Sonderkonten automatically, only via an explicit approval.

---

## 3. Access matrix by functional area

Columns: **Member** = KRT Member ·
**Log.** = Member + Logistician flag · **MM** = Member + Mission-Manager flag ·
**Officer** = officer reach in the target's owning unit · **Admin**.

Every table here starts at **Member**, because that is where the tool starts: an account below one
is refused with `403 NO_ROLE` before a handler runs (REQ-SEC-053), and nobody without an account
gets past the public surface of §1. The tables carried an `Anonymous` column until 2026-09-06.

> Logistician/Mission-Manager are **add-on flags** on a Member: they inherit
> all Member rights and add their flag-specific capability, **scoped to
> their OrgUnit(s)** (`@accessGateService.canEdit…`). Officer ⊇ Log.+MM of the
> **own Staffel**; Admin ⊇ everything, cross-Staffel.

### 3.1 Auth / Context

| Function (gate) | Member | Log. | MM | Officer | Admin |
|:---|:---:|:---:|:--:|:---:|:---:|
| Be logged in (`isAuthenticated()`) | ✅ | ✅ | ✅ | ✅ | ✅ |
| Own profile / `GET /me`, active OrgUnit context (`/me/active-org-unit`) and its stored choice (`/org-units/me/active-choice`, own row only, REQ-ORG-031) | ✅ | ✅ | ✅ | ✅ | ✅ |
| Own settings: description, payout preference, blueprint sharing, RSI handle (REQ-SEC-072), home location (curated home locations only, REQ-PATCH-030), announcement read-marker, pickable org units, capabilities, the one-call layout read (`/users/me/**`, `/me/**` incl. `/me/layout`, `isAuthenticated()`) | ✅ | ✅ | ✅ | ✅ | ✅ |
| Own notifications + SSE stream + mute preferences (`/notifications/**`, `/api/v1/notifications/preferences`, `/profile/notification-preferences`), live-sync stream (`/live-sync/**`), registration status (`/users/me/registration-status`) (`isAuthenticated()`) | ✅ | ✅ | ✅ | ✅ | ✅ |
| Terms of Use status + consent (`/terms/status`, `POST /terms/acceptance`; consent refused for `ROLE_INGEST_GATEWAY`) | ✅ | ✅ | ✅ | ✅ | ✅ |
| Read user directory (`/users`, `/search`, `/search/references`, `/lookup`, `/{id}`, `/{id}/memberships`) — `hasAnyRole(ADMIN, KRT_MEMBER)`; organisation-wide, whatever the caller's units or pin (REQ-ORG-017); peer-redacted for every non-admin (roles, permissions, flags, join date, Discord link and read watermark are admin-only; `description` is visible to all); the `/references` picker searches return the peer field set only (REQ-API-012); `/lookup`, `/search-bank`, `/search-bank/references` and `/{id}/memberships` additionally admit bank staff | ✅ | ✅ | ✅ | ✅ | ✅ |

### 3.2 Hangar & Personal Data

| Function (gate) | Member | Log. | MM | Officer | Admin |
|:---|:---:|:---:|:--:|:---:|:---:|
| Read own hangar and its readiness (`GET /hangar/my-ships`, `/my-ships/locations`, `/my-ships/readiness`, `isAuthenticated()` + Owner) | ✅ | ✅ | ✅ | ✅ | ✅ |
| Maintain own ships, including restoring the type in a local draft (REQ-HANGAR-020) / import (CCU, HangarXPLOR, Fleetyards, StarJump, Hangar Extension JSON / CSV); see own pledge data (`isAuthenticated()` + Owner; pledge data otherwise ADMIN only, REQ-HANGAR-015) | ✅ | ✅ | ✅ | ✅ | ✅ |
| Delete all own ships (`DELETE /hangar/ships`, `HANGAR_WRITE`) | ✅ | ✅ | ✅ | ✅ | ✅ |
| Change an own ship's org unit to an own direct unit or none (`PUT /hangar/ships/{id}/org-unit`, Owner, REQ-HANGAR-009) | ✅ | ✅ | ✅ | ✅ | ✅ |
| Change the org unit of a selection of own ships (`POST /hangar/ships/bulk-org-unit`, `HANGAR_READ`/`HANGAR_WRITE` + Owner of every ship, REQ-HANGAR-010) | ✅ | ✅ | ✅ | ✅ | ✅ |
| Set an own ship's origin in the edit dialog and see it; mark a selection of own ships as pledged or bought in-game (`POST /hangar/ships/bulk-origin`, `HANGAR_READ`/`HANGAR_WRITE` + Owner of every ship; the origin otherwise ADMIN only, REQ-HANGAR-017, REQ-HANGAR-018) | ✅ | ✅ | ✅ | ✅ | ✅ |
| Manage other members' ships (`hasRole('ADMIN')`; page `/admin/members/{id}/hangar`, linked from the member edit page, REQ-HANGAR-011) | ❌ | ❌ | ❌ | ❌ | ✅ |
| Change the org unit of one or several of a member's ships to one of the member's direct units or none (`PUT /hangar/admin/users/{userId}/ships/{shipId}/org-unit`, `POST /hangar/admin/users/{userId}/ships/bulk-org-unit`, `hasRole('ADMIN')`; the member is notified, REQ-HANGAR-012) | ❌ | ❌ | ❌ | ❌ | ✅ |
| Mark a selection of a member's ships as pledged or bought in-game (`POST /hangar/admin/users/{userId}/ships/bulk-origin`, `hasRole('ADMIN')`; the member is notified, REQ-HANGAR-018) | ❌ | ❌ | ❌ | ❌ | ✅ |
| Change the location and fitted mark of an own loaner (`PUT /hangar/loaners/{id}`, Owner, URL rule `HANGAR_READ`/`HANGAR_WRITE`; its unit through the ship's unit change, REQ-HANGAR-042) | ✅ | ✅ | ✅ | ✅ | ✅ |
| Change the location and fitted mark of a member's loaner (`PUT /hangar/admin/users/{userId}/loaners/{loanerId}`, `hasRole('ADMIN')`; the member is notified, REQ-HANGAR-042) | ❌ | ❌ | ❌ | ❌ | ✅ |
| Hide or show own loaners, one or a selection (`PUT /hangar/loaners/{id}/visibility`, Owner; `POST /hangar/loaners/bulk-visibility`, `HANGAR_READ`/`HANGAR_WRITE`; REQ-HANGAR-044) | ✅ | ✅ | ✅ | ✅ | ✅ |
| Hide or show a member's loaners, one or a selection (`PUT /hangar/admin/users/{userId}/loaners/{loanerId}/visibility`, `POST /hangar/admin/users/{userId}/loaners/bulk-visibility`, `hasRole('ADMIN')`; the member is notified, REQ-HANGAR-044) | ❌ | ❌ | ❌ | ❌ | ✅ |
| Read the loaners each concept ship type grants, the ship dialog's hint (`GET /hangar/loaner-grants`, `HANGAR_READ`/`HANGAR_WRITE`, REQ-HANGAR-042) | ✅ | ✅ | ✅ | ✅ | ✅ |
| `resetAllFittedStatus` (`canResetFitted`: officer reach in the active context, limited to the units reached) | ❌ | ❌ | ❌ | ✅³ | ✅ |
| Read the unit tab „Org-Einheit" of the hangar (`/hangar/squadron`, `HANGAR_READ`) | ✅² | ✅² | ✅² | ✅² | ✅ |
| Live updates of the unit tab: a unit's room `hangar-unit:{orgUnitId}` (the unit-overview scope, `GET /hangar/units/{orgUnitId}/overview-access`) and the data-free `hangar-units` room (signed in), REQ-HANGAR-013 | ✅² | ✅² | ✅² | ✅² | ✅ |
| Live updates of another member's hangar on the web (`hangar:{userId}` room, `ROLE_ADMIN`; the app bridge keeps it self-only, ADR-0260) | ❌ | ❌ | ❌ | ❌ | ✅ |
| Personal inventory / personal blueprints (own) (`isAuthenticated()`) | ✅ | ✅ | ✅ | ✅ | ✅ |
| Manage personal inventory/blueprints of **others** (`/admin/...`, `hasRole('ADMIN')`) | ❌ | ❌ | ❌ | ❌ | ✅ |
| Read and record own faction standings and choose their Kartell-wide sharing (page „Mein Ruf“ `/reputation`, profile section „Ruf freigeben“, `/api/v1/reputation/me` incl. `/me/sharing`, `isAuthenticated()`, the caller from the token, REQ-REP-002, REQ-REP-006, REQ-REP-008) | ✅ | ✅ | ✅ | ✅ | ✅ |
| Read and edit a member's faction standings (member tab „Ruf“ `/admin/members/{id}/reputation`, `/api/v1/reputation/admin/users/{userId}`, `hasRole('ADMIN')`, REQ-REP-003, REQ-REP-006) | ❌ | ❌ | ❌ | ❌ | ✅ |
| Read the standings of the members in reach (tab „Org-Einheit“ `/reputation/unit`, `/api/v1/reputation/units/overview`, `isAuthenticated()`, the reach of the hangar's unit tab plus every member who shares their standings, marked „kein Einheitsmitglied“ outside the reach, and its live updates through the data-free `reputation-units` room, REQ-REP-007, REQ-REP-008) | ✅² | ✅² | ✅² | ✅² | ✅ |
| Read blueprint availability of the org unit (`/blueprint-overview`, `canAccessBlueprintOverview`) | ❌ | ❌¹ | ❌ | ✅ | ✅ |

¹ `canAccessBlueprintOverview` admits Admin and any membership holding a leadership rank (anything but `MEMBER`; the `OFFICER` realm role alone no longer counts) — never the plain Logistician / Mission-Manager flag. The rows it aggregates follow `currentOversightScope()`, the units of the caller's leadership seats (a plain membership of another Staffel adds none): an SK lead their SK, a Staffel rank its own Staffel, a Bereichsleitung its Bereich and every Staffel/SK in it, an OL member every org unit (the Phase-6 cascade, REQ-ORG-015); Admins without a pin all org units, with a pin only the pinned one. The overview also counts owners who opted into global blueprint sharing. Search matches product names and the display names of the owners included in those results (REQ-INV-013, REQ-INV-018).

Every hangar mutation in this table — by the owner, by an admin on another member's hangar, the import and the fitted reset — is audited under `AuditDomain.HANGAR`; detaching a deleted ship from a mission unit also writes `MISSION_UNIT_UPDATED`. Every change to a member's own or another member's blueprints, the sharing opt-in, the default set and its provisioning is audited under `AuditDomain.BLUEPRINT`; every set or cleared faction standing, by the member or an admin, and every change of the reputation sharing under `AuditDomain.REPUTATION` (see [`docs/specs/audit.md`](docs/specs/audit.md)).

³ Backend only: the one UI control that calls it (`/ship-data`, „Alle unfitted") is `hasRole('ADMIN')` in the frontend, so an Officer has no button for it.

² The unit tab „Org-Einheit <Kürzel>" of the hangar (a page of its own called „Org-Einheitsübersicht" until 2026-10-03, „Staffelübersicht" before that) spans **all** visible org units: without an actively pinned unit a Member sees the ships of all their own Staffeln and SKs, a Bereichsleitung additionally those of the subordinate units of their Bereich (REQ-ORG-015), and an OL member **every** ship in the system — including the ownerless ships of members entirely without an org unit (`owningOrgUnit == null`); this OL extension is read-only and holds for two reads only, this overview and the reputation tab „Org-Einheit“ (REQ-REP-007, ADR-0048). With a pinned unit the overview shows only that unit for every caller. The per-ship breakdown (owner/location/fitted, the chevron that opens a ship type's owner rows) needs officer reach in the ship's owning unit (REQ-SEC-015; Admin sees all) — a caller without it sees only the counters and the readiness bar. Held concept ships count in no type row; everyone who sees the tab sees them in the box „Nicht flugbereit" below the type table, whose owner rows take the same officer reach (REQ-HANGAR-001, -003). A loaner counts as a ship of its type in its own org unit; its owner row, under the same officer reach, carries the chip „Loaner" and never names the type that grants it.

### 3.2a Data protection: export, erasure, name search (REQ-SEC-058/060/061/062)

Bank and audit download relays validate the backend permission/status response before exposing
attachment headers or bytes. The streaming relay uses the same authenticated caller and active
org-unit context as the corresponding typed backend read (REQ-FE-029, ADR-0369).

| Function (gate) | Member | Log. | MM | Officer | Admin |
|:---|:---:|:---:|:--:|:---:|:---:|
| Export **own** data, JSON + PDF (`/api/v1/users/me/export`, `isAuthenticated()`) | ✅ | ✅ | ✅ | ✅ | ✅ |
| Export **another member's** data (`/api/v1/users/admin/{id}/export`, `hasRole('ADMIN')`) | ❌ | ❌ | ❌ | ❌ | ✅ |
| Raise / withdraw **own** erasure request (`/api/v1/users/me/deletion-request`, `isAuthenticated()`) | ✅ | ✅ | ✅ | ✅ | ✅ |
| Read the erasure-request queue (`/api/v1/users/admin/deletion-requests`, `hasRole('ADMIN')`) | ❌ | ❌ | ❌ | ❌ | ✅ |
| Refuse an erasure request, with a mandatory reason (`…/decline`, `hasRole('ADMIN')`) | ❌ | ❌ | ❌ | ❌ | ✅ |
| Carry out an erasure request — deletes the account **and** the Keycloak login (`…/execute`) | ❌ | ❌ | ❌ | ❌ | ✅ |
| Grant the Art. 17 wish: anonymise the surviving handle snapshots (`grantHistoryErasure`) | ❌ | ❌ | ❌ | ❌ | ✅ |
| Personensuche across every free-text surface (`/api/v1/users/admin/person-search`, `hasRole('ADMIN')`) | ❌ | ❌ | ❌ | ❌ | ✅ |

**Why the self-service rows are open to every member and still safe:** those endpoints take **no
user id**. The subject is derived from the token, so there is no parameter with which one member
could export, raise or withdraw for another — the gate has nothing to get wrong.

**Why the admin rows are ADMIN and not OFFICER**, including the read-only ones:

- The **queue** names every member who has asked to be erased, which is itself information about
  them.
- The **Personensuche** returns every place a given name appears, which is a profile of that person
  assembled across the whole system — exactly what an Art. 16/17 request needs, and exactly why
  nobody else may run it.
- **Execute** deletes an account and its Keycloak login in one act and cannot be undone.

**An admin export is not a fuller export.** It uses the same projections and the same third-party
anonymisation as the member's own: a third party's data is no more disclosable to an admin serving
somebody's Art. 15 request than to the member themselves.

> [!note] The one write path onto the audit trails
> Granting the history wish rewrites `actor_handle` / `recipient_handle` / the bank handle columns in
> place — the only mutation of those tables besides REQ-AUDIT-004's purge and REQ-AUDIT-006's sweep.
> It is ADMIN-only, deliberate per request, and leaves a `HANDLE_SNAPSHOTS_ANONYMISED` marker in both
> trails.

### 3.3 Inventory (Lager) & Job Orders

#### Shared JobOrder rights

A unit writer means its existing contextual Logistician/leadership authority; a grant in an
unrelated unit is insufficient. Rights combine only through legitimate current relationships.
Lager, blueprint, mission and Bank rights use their own gates.

| Actor or relationship | Permitted scope |
| --- | --- |
| Actual active Profit audience; requesting/responsible/supporting-unit members and relevant leadership | Read the complete relevant order across all kinds; no private Bank data, unreadable mission data or separate blueprint-owner-panel bypass. |
| Writer of requesting or proposed responsible unit | Create any of the three exclusive order kinds. Responsibility must be the unique Profit Bereich or an eligible subordinate Staffel/SK. |
| Current responsible-unit writer | General processing, eligible responsibility transfer and permitted coordination/correction of holdings, participation and contributions; underlying stock and Bank rights still apply. |
| Requesting-unit writer | Need/comment changes with safe MATERIAL/ITEM bounds; aUEC target and payee designation, own requester handovers/returns, and the agreed cancellation/reopening. No arbitrary foreign holding or manual contribution changes. |
| Supporting-Staffel writer | Own participation and promises; explicit material provision attribution only with the required stock rights. Support alone gives no general editing or private blueprint grant. |
| Personal Bearbeiter without another grant | Full relevant read, own note and self-removal; no general processing or monetary authority. |
| Correctly linked aUEC holder/payee | The agreed own holding/movement/handover/return and correction scope. Extra provision for somebody else needs unit authority. A genuine own outgoing transfer may create its receiving counterparty with exactly that credit; it cannot designate an unauthorised requester recipient. |
| Any app-authorised full order reader | Explicit self-provision creates the own linked holder, without prior Bearbeiter enrolment or another approval. This does not authorise standalone balances for other people. |
| Admin | Existing order/recovery authority under the same monetary, eligibility and history constraints. For aUEC, hard-delete only before the first accepted monetary submission (REQ-ORDERS-063); later rejection or zero balances do not restore it. An order relationship creates no additional Bank right. |
| Named person without a Basetool account | May be recorded as holder/recipient through an authorised action; a raw name creates no login, personal permission or Inbox. |

Read-only linked holder/payee history survives a zero holding or order completion while the
account remains authorised and correctly linked; correcting a false link removes the false access.
One Staffel participation holds its kind-specific contributions, and a responsible Staffel is not
its own supporter. No personal money commitment or second material-support registration exists.

Both unit sides may cancel and deliberately reopen cancelled orders. Other MATERIAL/ITEM status actions, including
early manual completion without fictional delivery, remain responsible-side; aUEC completion
follows effective net handover. If responsibility is ineligible, only read and transfer remain,
even on completed/cancelled orders: all other user changes and coupled financial results wait for
valid responsibility. Mandatory automatic support ending remains required.

The Bank-free workflow supports creation, provision, collection, handover, settlement and
financial correction. The current responsible writer can maintain holder names and links, merge
same-person records, and coordinate permitted movements and corrections. Either current unit writer
can correct a mistaken direct requester designation. Its original operation references remain in the
history and the corrected recipient determines the personal read grant. A genuine retired payee
retains the personal read grant for a recorded handover while correctly linked.

On both orders in a purpose reassignment or its correction, the actor needs current responsible-unit
writer rights or personal authority over the affected holding. A connected correction involving
another person's holding needs a responsible writer. A requester-side writer or the linked payee
can record a genuine requester return. Ordinary procurement and target/contact edits on a cancelled
order require reopening. Permitted settlement and corrections preserve the cancellation. A correctly
linked participant can recover accepted outcomes under the current order read scope. An accepted
monetary submission closes the administrator's hard-delete path. Either current unit writer can
designate an active Bank account they are authorised to view. A current responsible writer
may attribute approved existing Bank funds to the order's collection account. Only Bank staff
name a Bank custodian for an order's Bank effect: they confirm an actual deposit or payout with
its registered custodian, and a new provision payout another member submits waits for their
choice (ADR-0438). Account-only handover retains existing
order and Bank rights and changes the two account balances. A Bank decision uses current Bank
authority and can affect only its linked order attempt under valid responsibility. Order staff
may recover or replace a failed request under the applicable money-action grants.
Current responsible-unit writers coordinate aUEC commitments. Supporting Staffel writers
manage their own commitment and may explicitly credit a provision they are authorised to record.
The first commitment of an eligible Staffel starts its shared participation. An individual
Bearbeiter or holder grant carries only the existing personal actions.

The canonical detailed grants, historical relationships and acceptance criteria live in the three
linked specifications.

| Function (gate) | Member | Log. | MM | Officer | Admin |
|:---|:---:|:---:|:---:|:---:|:---:|
| View inventory view (`/inventory`, Member+) | ✅ | ✅ | ✅ | ✅ | ✅ |
| Edit inventory / check items in/out / assign entries to job orders & missions (quantity-split allocations, REQ-INV-027) / rebook personal marker (Umbuchung, REQ-INV-007) (`isAuthenticated()` + `canEditInventoryItem`, owner scope; the service then refuses a **non-owner** below Logistician — another member's row is a Logistician's job) — covers **material and game-item stock rows** alike (REQ-INV-029; item rows allocate only to qualifying ITEM orders, REQ-INV-031) | ✅¹ | ✅ | ✅¹ | ✅ | ✅ |
| Mark Lager stock as „gestohlen“ or remove the marker, a whole row or a part (REQ-INV-053) — follows the row's **edit right**, no permission of its own: `canEditInventoryItem`, then owner or Logistician and above, like every per-row write; a selection only of your own rows. Refused while the server switch is off | ✅¹ | ✅ | ✅¹ | ✅ | ✅ |
| Change the org unit of your **own personal** Lager rows — to one of your direct memberships or to „Keine Einheit", singly or for a selection (REQ-INV-052) (`isAuthenticated()` + `canEditInventoryItem`; the service refuses a shared or a foreign row) | ✅ | ✅ | ✅ | ✅ | ✅ |
| Move a **shared** Lager row, whole or a part of its free stock, into the pool of another org unit its holder directly belongs to — „Pool wechseln" in the Einheitslager (REQ-INV-059) (`isAuthenticated()` + `canEditInventoryItem`; the service requires the contextual Logistician authority of **both** units, `hasRoleInOrgUnit`, so the flat role alone is not enough; the holder is notified) | ✅ | ✅ | ✅ | ✅ | ✅ |
| **Create** MATERIAL/ITEM/aUEC through a current contextual writer of either proposed unit | ❌ | ✅ | ❌ | ✅ | ✅ |
| Read permitted job-order list / count / lookup / detail (`isAuthenticated()` + common `canSeeJobOrder`; REQ-ORDERS-052) | ✅³ | ✅³ | ✅³ | ✅³ | ✅ |
| Read the **cross-order material demand** (`/orders/material-demand`, REQ-ORDERS-034) (`isAuthenticated()` + the common order read predicate) | ✅³ | ✅³ | ✅³ | ✅³ | ✅ |
| Maintain your **existing own** editor note or remove yourself (`canSeeJobOrder` + own entry); enrolling any account requires `canManageAssignees` | ✅³⁵ | ✅³ | ✅³⁵ | ✅³ | ✅ |
| Enter **any active account** as an editor through the picker (members of the processing unit first, every other account marked with its unit), remove other editors, change their notes (`canManageAssignees`: the Logistician grant of the order's unit + `canEditJobOrder`; a Logistician of another unit who is a member of the order's unit does not qualify, REQ-ORDERS-014/047) | ❌ | ✅³ | ❌ | ✅³ | ✅ |
| Read a job order you are an **editor** of — in full, also outside your unit and without profit access; on it only your own note and removing yourself (the assignee grant of `canSeeJobOrder`, REQ-ORDERS-047) | ✅⁶ | ✅⁶ | ✅⁶ | ✅⁶ | ✅ |
| List the orders you are an **editor** of — the „Ich bearbeite“ segment (`GET /orders?assignedToMe=true`, REQ-ORDERS-040), also without profit access, alongside Alle in the shared workspace (`canViewAssignedJobOrders`: at least one editor entry) | ✅⁶ | ✅⁶ | ✅⁶ | ✅⁶ | ✅ |
| Read the **blueprint coverage** of an item order (`canSeeJobOrderBlueprintOwners`) | ✅⁴ | ✅⁴ | ✅⁴ | ✅⁴ | ✅ |
| Material overview / material collection / item stock / claim buckets of a job order (`isAuthenticated()` + `canSeeJobOrder`) | ✅³ | ✅³ | ✅³ | ✅³ | ✅ |
| Read orders requested by the caller's unit and edit remaining need with its current writer grant (`GET /orders/requested`, `PUT /{id}/requested`, `PUT /{id}/items/requested`; REQ-ORDERS-023) | ✅³ | ✅³ | ✅³ | ✅³ | ✅ |
| Edit a job order, change priority or record fulfillment with the current responsible-unit writer grant (`canEditJobOrder` / `canFulfillJobOrder`) | ✅³ | ✅³ | ✅³ | ✅³ | ✅ |
| Cancel active work or reopen a cancellation with a current requesting- or responsible-unit writer grant (`PUT /{id}/status`, observed lifecycle version) | ✅³ | ✅³ | ✅³ | ✅³ | ✅ |
| Record ITEM production with current fulfillment authority (`canFulfillJobOrder`). Booking stock for a different owner also requires `canManageUserInventory(<owner>)` and a non-personal pool (REQ-INV-032). | ✅³ | ✅³ | ✅³ | ✅³ | ✅ |
| Record a MATERIAL or ITEM handover or preview its report with current fulfillment authority. Download a persisted report with `canSeeJobOrder`. | ✅³ | ✅³ | ✅³ | ✅³ | ✅ |
| Remove a material or inventory link using current responsible-unit write authority (`canReleaseJobOrderEarmarks`). | ✅³ | ✅³ | ✅³ | ✅³ | ✅ |
| Transfer current responsibility (`PATCH /{id}/responsible-org-unit`, observed responsibility version) | ✅² | ✅² | ✅² | ✅² | ✅ |
| Enroll or withdraw a supporting Staffel on a permitted order using its own or the current responsible-unit writer grant | ✅³ | ✅³ | ✅³ | ✅³ | ✅ |
| Maintain an eligible Staffel’s material promises with the applicable current writer grant and observed promise version | ✅³ | ✅³ | ✅³ | ✅³ | ✅ |
| Read material contribution and provision history (`GET /api/v1/orders/{id}/claims/history`; common concrete-order read gate) | ✅³ | ✅³ | ✅³ | ✅³ | ✅ |
| Correct recorded material provision quantity, attribution or original quality (current contribution authority; current Inventory rights and row versions for physical changes) | ❌ | ✅³ | ❌ | ✅³ | ✅ |
| **Delete** job order (`hasRole('ADMIN')`) | ❌ | ❌ | ❌ | ❌ | ✅ |
| Wipe the whole Lager (`DELETE /api/v1/inventory/all`, `hasRole('ADMIN')`) | ❌ | ❌ | ❌ | ❌ | ✅ |
| Record a **patch change** for every org unit, preview it, read its history and correct its label (`/api/v1/patch-changes/admin/**`, `hasRole('ADMIN')`, also when pinned to one unit; REQ-PATCH-001); its effects reach every member's data, the running refinery orders started before the live time and the faction standings stored and the active loadouts marked before it included (REQ-PATCH-019, REQ-LOADOUT-023) | ❌ | ❌ | ❌ | ❌ | ✅ |
| End a patch change's open **home-location phase** early, and choose a member's new home location **on the member's behalf**, which relocates the member (`/api/v1/patch-changes/admin/{id}/phase-end`, `/api/v1/patch-changes/admin/members/{userId}/home-location`, the member tab `/admin/members/{id}/home-location`; `hasRole('ADMIN')`; REQ-PATCH-022, REQ-PATCH-024). While the home-location gate holds the admin, the patch-change page with the phase end and the location curation stay open to them, and only to an admin (REQ-PATCH-063) | ❌ | ❌ | ❌ | ❌ | ✅ |
| Choose the **own** new home location after a patch change, once per phase, and read the own prompt (`/home-location`, `/api/v1/patch-changes/me/home-location`; any member whose account is older than the live time; until then the home-location gate holds the member's web session, REQ-PATCH-020…022) | ✅ | ✅ | ✅ | ✅ | ✅ |
| Change another member's stock rows or ships from before the live time while that member's relocation is pending (`409 RELOCATION_PENDING` for everyone but the holder and admins on the web, and for every exchange client; REQ-PATCH-023) | ❌ | ❌ | ❌ | ❌ | ✅ |
¹ Only via the own object / the owner-scope check — not in general. The **owner** of a
personal aggregate (inventory entry `inventory_item.user`, ship `ship.owner`, refinery order
`refinery_order.owner`) may **always** view and edit their object, independent of the
`owning_org_unit_id` stamp — even after an OrgUnit change or without any membership, as long as
the object is still booked to an OrgUnit (REQ-ORG-011). A **non-**owner stays bound to the
strict OrgUnit scope.
² Current responsible-unit writers transfer immediately to any eligible Profit target, including
recovery when the current unit is no longer eligible.
³ General Profit access follows actual membership in the unique active `Department.PROFIT`
area or its active Staffel/SK children, independent of retired flags. Creating MATERIAL, ITEM or aUEC
requires a current contextual writer of the requesting **or** responsible unit. The aUEC form
preselects the eligible Profit area as the responsible unit. Responsible writers
process and immediately transfer responsibility to any eligible target in the verified original
boundary, without target acceptance or movement of stock. Concrete current-unit recovery authority
survives loss of the general Profit capability. Invalid responsibility blocks every other order
mutation and coupled linked-stock write in every status, including own assignee notes/removal;
automatic eligibility maintenance ends ineligible promises with history retained. `canEditAsRequester` separately
exposes current requester-writer permission to edit remaining need, including after partial delivery.
`canEdit` reports responsible processing authority. No requester-specific order redaction is applied. Unknown original
legacy provenance alone does not invalidate a currently eligible responsible unit. Current Profit members, concrete current units, personal assignees and current legitimate
unit members or leadership reading verifiable historical relations share the complete permitted
order facts. Former individual membership confers no access. Requester edits require current requester authority, the observed need version and preservation
of booked work. Shared read grants no Blueprint, Mission, unrelated Inventory, Bank or gateway right.
⁴ Stricter than `canSeeJobOrder`: the coverage view names members together with their
blueprints and is therefore limited to members of the **responsible** org unit. Every other
reader of the order — a Profit member of another unit, the requesting or a supporting unit, a
personal editor — gets `403`; the order detail carries the answer as `canSeeBlueprintOwners`, so
the frontend hides the section without asking. Admins without a pin always,
with a pin only for the matching unit.
⁵ Self-or-Logistician rule (`verifyAssigneeAccess`): anyone who sees the job order
may add/remove **themselves** and maintain **their own** note (max. 500
characters); other people's entries/notes may only be changed by a Logistician of the order
(`canManageAssignees`: the Logistician grant of the order's unit, within its edit scope).
Notes are visible to everyone who sees the job order.
⁶ The **assignee grant** (ADR-0301): an editor entry opens that one order to its holder, whatever
the responsible unit, the profit gate, their memberships or the pin, for as long as the entry
exists — a status change or leaving the unit does not end it. It shows the order in its detail and
in „Alle" and „Ich bearbeite", never in „Zu bearbeiten", and widens no other list. Every other write — status, lines,
claims, handovers, production, someone else's entry — answers `403`; the producer-owner panel retains its independent gate. Adding or removing an editor who is not a direct member of the processing unit is
audited as `JOB_ORDER_EXTERNAL_ASSIGNEE_ADDED` / `_REMOVED`. The entry, and with it the grant, also
arises without a manual step: for the depositor of a Kartellbank deposit to an aUEC order once the
Bank posts it, and for the member who records a unit's money commitment (REQ-ORDERS-080, audited as
`JOB_ORDER_ASSIGNEE_AUTO_ADDED`). A new editor of exactly one eligible Staffel enrolls that Staffel
as a supporter (`JOB_ORDER_PARTICIPATION_AUTO_ENROLLED`); this needs no grant of the editor.

**Material contribution rights.** Staffel participation and material promises work on every
MATERIAL and ITEM order, whichever Profit unit is responsible. The current writer grant of the
Staffel or of the responsible unit permits that Staffel's promises, with its observed version; it
does not confer general order processing. Explicit provision attribution additionally needs the actual stock action's
Inventory rights. Read access alone does not permit attribution or correction.

The optional provision picker uses the declared material and quality to read only currently
permitted matching open promises from the backend. Its concrete-order read and existing
claim-workflow grants grant no additional stock authority; final booking revalidates the
current contribution and Inventory permissions and independent versions.

A false attribution may be corrected through the current original and target Staffel grants or
responsible-unit coordination, even after the original stock row was consumed. A quantity
correction also requires current rights over every actually affected stock row and the connected
orders/contributions; it cannot use a former stock permission as authority. Historical records
that prove only a credited subset do not establish an original full quantity for a physical
quantity correction. The invalid-responsibility gate applies throughout.

Historical original-quality correction uses the current contribution authority and remains
available after stock consumption without Inventory writes. Changing a selected retained current
portion in the same action additionally requires its ordinary current Inventory write rights and
observed row version. Only its known receipt intersection changes; unrelated stock stays intact.

MATERIAL and ITEM support, cancellation and reopening follow
[REQ-ORDERS-050/-051/-053/-054](docs/specs/orders-core.md). An order action preserves the separate
Inventory, blueprint, mission and Bank permissions.

### 3.4 Refinery

| Function (gate) | Member | Log. | MM | Officer | Admin |
|:---|:---:|:---:|:--:|:---:|:---:|
| Read/create own refinery orders, incl. the list's counters and places (`GET /counts`, `/locations`) and screenshot import (`POST /import-extract`) (`isAuthenticated()` [+ `canSeeRefineryOrder`]) | ✅ | ✅ | ✅ | ✅ | ✅ |
| Edit/delete/store refinery order (`isAuthenticated()` + `canEditRefineryOrder`: Owner **or** Logistician) | ✅¹ | ✅ | ✅¹ | ✅ | ✅ |
| Store refinery output onto **another member** (per-item `userId`, Logistician only) | ❌² | ✅ | ❌² | ✅ | ✅ |
| Create/manage refinery orders **for others** (`/users/{id}`, `hasRole('LOGISTICIAN')` + `canViewUserRefineryOrders` / `canManageUserRefineryOrders` / `canEditRefineryOrder`, REQ-ROLE-002) | ❌ | ✅³ | ❌ | ✅³ | ✅ |

¹ Only as owner of the respective order.
² The per-item `userId` names the receiving stock owner, so it is gated separately from the
order-ownership check: naming anybody but yourself requires
`canManageUserInventory(<receiver>)` of the inventory access policy — admin, self, or a **shared editable org
unit** with that receiver — and any other value is refused with `403` (REQ-SEC-039). The Einbuchen
path (`POST /api/v1/inventory`, and `POST /api/v1/inventory/batch` for each of its entries,
REQ-INV-073) and the owner-on-behalf create `POST /api/v1/refinery-orders/users/{userId}` (which replaced the `owner` override of `POST /api/v1/refinery-orders` in wave 6 of the API cut) carry the
same gate. None of the three accepts the flat `ROLE_LOGISTICIAN` for this: it is the OR-union over
every membership and carries no org unit, so it would let a logistician of any Staffel write into
any other Staffel's member ledger (REQ-SEC-005). The store dialog therefore shows the
receiver picker only to a Logistician, and the receiver must additionally be in scope. The
production book-in (`bookIn.ownerUserId`, REQ-INV-032) carries the same gate (APPSEC-01), so
`canEditJobOrder` alone does not let a logistician book produced stock into another member's
ledger. Einbuchen and the production book-in
additionally refuse `personal = true` for a foreign target; the specified personal-for-someone-else
capability stays in the refinery store dialog (REQ-INV-035).
³ Only for a target member who shares one of the caller's org units, and the list is filtered per
row to the caller's own scope (`findByOwnerIdScoped`), so a two-Staffel target's orders in the other
Staffel stay invisible (REQ-ROLE-002, finding SEC-01).

### 3.5 Missions

| Function (gate) | Member | Log. | MM | Officer | Admin |
|:---|:---:|:---:|:--:|:---:|:---:|
| Read a mission in scope — list, search, `/next`, detail (`isMemberOrAbove()` + `canSeeMission`; peer-redacted for every non-admin, §1.3) | ✅⁴ | ✅ | ✅ | ✅ | ✅ |
| **Create** mission (`isMemberOrAbove()`) | ✅ | ✅ | ✅ | ✅ | ✅ |
| **Join** (sign yourself up, with the sign-up sheet's answers, ADR-0170) (`POST /{id}/join`, read gate⁸) | ✅ | ✅ | ✅ | ✅ | ✅ |
| Check in/out / change payout preference / edit / leave a participant row (participant gate⁸) | ✅¹ | ✅ | ✅ | ✅ | ✅ |
| Record and maintain an **external** participant (`canSeeMission` to record, `canManageMission` to change someone else's row) | ✅ | ✅ | ✅ | ✅ | ✅ |
| **Manage** mission (edit, sub-missions, participants/units/crew/steps/objectives/frequencies, party lead, check everyone in/out — REQ-MISSION-032) (`canManageMission`) | ✅²⁶ | ✅²⁶ | ✅³ | ✅³ | ✅⁹ |
| Add/remove **co-managers** (manage gate⁸) | ✅² | ✅² | ✅³ | ✅³ | ✅⁹ |
| Change the **owner** (`canChangeOwner`) | ✅⁷ | ✅⁷ | ✅⁷ | ✅³ | ✅⁹ |
| Reassign **owning org unit** ("Zugeordnete Einheit"; `canChangeOwner` + assignable-target scope⁵, REQ-ORG-018) | ✅⁷ | ✅⁷ | ✅⁷ | ✅³ | ✅⁹ |
| **Delete** mission (`hasRole('ADMIN')`) | ❌ | ❌ | ❌ | ❌ | ✅ |

**The `Anonymous` column is gone, not empty.** Every row of it was a `❌` except two, and those two
— reading a non-internal mission and signing up to it — are what ADR-0159 closed. There is no
caller below `Member` on this surface: an account holding no role is refused with
`403 NO_ROLE` before a handler runs (REQ-SEC-053).

¹ On their **own** linked participant row. ² Only as **owner/co-manager** of the mission.
³ A Mission-Manager grant counts only for the unit that owns the mission, inside the active context
(`holdsMissionManagerGrantFor`, REQ-ORG-032); an
ownerless mission needs a grant in an Organisationsleitung or Bereich unit. An
Officer's owner change needs officer reach in the mission's owning unit (`canChangeOwner`,
REQ-SEC-065); the owner change of a mission without a unit is left to its owner and to an admin
without a selected unit.
⁴ Non-admin callers receive the peer view described in §1.3. The finance ledger has its own member-or-above gate.
⁵ The owning-org-unit reassignment shares the
`canChangeOwner` gate but additionally validates the **target**: an admin may assign to any org unit
or to ownerless; a non-admin may only pick a direct membership or a unit within their editable scope
(`canEditOrgUnit`), and may pick ownerless only when membershipless (REQ-ORG-018, ADR-0050).
⁶ Frequencies are the exception in the UI: the frontend's frequency write proxies are
`@missionManagerGate.isGranted()`, which checks Mission Manager reach in the active context. An owner or co-manager with no such grant can change frequencies through the backend API.
⁷ Only as the mission's **owner** — a co-manager or a Mission-Manager does not pass
`canChangeOwner`, so nobody can displace the owner they manage for.
⁸ Decided by `MissionEditor` on the loaded mission (`MissionAccessPolicy.canEdit`, REQ-SEC-085):
the read gate is `canSeeMission`, the participant gate the own linked row or the manage rule, the
manage gate `canManageMission`. The endpoint itself only requires authentication, and member-or-above
for the read and participant gates. The same edit module decides the timeline, unit and crew edits
of the manage row above.
⁹ An admin passes within the active context (REQ-ORG-032): without a selected unit for every
mission, with one only for the missions of that unit and for no mission without a unit. As the
mission's owner or co-manager an admin keeps those rights under any selection, like everyone else.

> **The external participant replaced the guest sign-up (ADR-0159, decision D4).** A named person
> without an account is still recorded on an Einsatz — the row shape is unchanged, `user_id IS NULL`
> with a free-text name — but a member who can see the Einsatz records them, and its leadership
> maintains the row. What went is the self-service half: the anonymous sign-up form, and the per-row
> capability token (REQ-SEC-018) that let its author edit the row afterwards. `V239` drops
> `guest_edit_token_hash`; there is no minting path left for one.
>
> A free-text name that resolves to a **registered** member is linked to that member rather than
> recorded as external — which makes it a request to sign somebody else up, and needs
> `canManageMission`. That single rule replaced two: the anonymous "name is already taken" refusal
> and the authenticated silent link.
>
> **Mission without org unit (Bereichsleitung).** „Mission anlegen" (create mission) is
> `isMemberOrAbove()` — that includes a logged-in member **without** any org-unit membership.
> Without a pick, a mission lands on the selected unit, else on the creator's only stampable unit
> (a direct membership on an active unit, held with `KRT Member` — a Bereich or the OL counts, so
> a Bereichsleiter's mission belongs to the Bereich); a creator with neither creates it
> **ownerless** (`owning_org_unit_id = NULL`, V144) instead of being rejected with `400`, and it
> stays attributable via `mission.owner_id` (REQ-ORG-004, REQ-ORG-032). Visibility:
> **non-internal → visible to every member**, whichever unit they belong to; an ownerless mission
> cannot be internal (REQ-MISSION-008). Editing: the owner, co-managers, a Mission-Manager grant in
> an Organisationsleitung or Bereich unit, and an admin without a selected unit — neither a
> squadron Mission-Manager nor officer reach in a unit manages it (REQ-SEC-005, REQ-SEC-065).
> Details: REQ-ORG-009 in [`docs/specs/org-unit-tenancy.md`](docs/specs/org-unit-tenancy.md).

#### Mission templates

| Function (gate) | Member | Log. | MM | Officer | Admin |
| --- | :---: | :---: | :---: | :---: | :---: |
| List, view, create, edit or delete templates in the owning unit (`canActAsOfficerIn` or `canManageMissionsOf`) | ❌ | ❌ | ✅ | ✅ | ✅ |

The owning unit must be active and within the caller's selected context. Each row in the owner
picker passes the same gate as a direct template request. An admin without a pin may manage
active units throughout the organisation (REQ-MISSION-035, REQ-ORG-032).
**Save as template** additionally requires read access to the source mission. The planner can
choose any destination the owner picker offers, including a unit other than the source's owner
(REQ-MISSION-036).

Anyone with mission-create
permission may preview and apply templates from the effective mission owner while creating a
standalone or operation-linked mission (REQ-MISSION-037).

### 3.6 Operations (mission bracket, finances & payouts)

| Function (gate) | Member | Log. | MM | Officer | Admin |
|:---|:---:|:---:|:--:|:---:|:---:|
| Read operation (list/detail) (`isAuthenticated()` [+ `canSeeOperation`]) | ✅ | ✅ | ✅ | ✅ | ✅ |
| Read payout breakdown (`canSeeOperation`; escape-only caller sees **only their own row**) | ✅ | ✅ | ✅ | ✅ | ✅ |
| Read finances / finance-summary (`canSeeOperationLedger` — **scope only**, ADR-0150) | ✅³ | ✅³ | ✅³ | ✅³ | ✅ |
| Create/edit operation (Mission Manager grant in the owning unit: `canEditOperation`) | ❌ | ❌ | ✅ | ✅ | ✅ |
| **Link a mission** to the operation — create, sub-mission, changed core link (`canEditOperation` of the operation, REQ-MISSION-034) | ❌ | ❌ | ✅ | ✅ | ✅ |
| **Mark payout as paid-out** (`canEditOperation`) | ❌ | ❌ | ✅ | ✅ | ✅ |
| **Revoke** paid-out (additionally `canClearPayout`: officer reach in the operation's unit) | ❌ | ❌ | ❌ | ✅ | ✅ |
| **Delete** operation (`hasRole('ADMIN')` + `canEditOperation`) | ❌ | ❌ | ❌ | ❌ | ✅ |

> Payout asymmetry: every Mission-Manager may set `paidOut=true`,
> but only a caller with officer reach in the operation's owning unit, or an Admin, may reset a
> confirmed paid-out back to `false`. Any current paid-out mark freezes the operation's mission
> links and payout inputs. Only the existing clear gate can release the freeze, by reversing every
> current mark (REQ-MISSION-034).
>
> **Visibility (`canSeeOperation`) has three paths since #500/#501** (one suffices):
> **(1)** the normal Staffel scope (operation of one's own org unit);
> **(2)** an **ownerless Bereichsleitung operation** (`owning_org_unit_id = NULL`,
> V145, ADR-0005) is visible to **all member-or-above** — operations have
> no organisation-wide escape (they carry no `is_internal` flag), it stays invisible below member;
> **(3)** **participant visibility** (ADR-0006): whoever took part in one of the linked
> missions sees the operation and **their own** payout row even across Staffeln.
> None of the three paths lets a caller link a mission to the operation: that needs
> `canEditOperation`. The mission's operation picker lists editable operations without a current
> paid-out mark (REQ-MISSION-034). A mission names its operation to everyone who may see the mission, even when
> they cannot open the operation (REQ-ORG-032) — its name only, nothing else of the operation.
>
> ³ **The third path does not carry the ledger (ADR-0150, REQ-ORG-027).** It is self-issuable —
> `POST /api/v1/missions/{id}/join` is open for every non-internal mission of every org unit — so
> `/finances`, `/finances/{missionId}` and `/finance-summary` require org-unit scope
> (`canSeeOperationLedger`), and `/payouts` reduces an escape-only caller to their own row. Before
> 2026-08-30 that caller received every participant's callsign, percentage, expenses, share,
> donation, transfer fee, net payout and confirming officer.
> Logistician powers apply **per unit** as well: the Logistician controls of the Lager, the
> job-order and the refinery pages show only where the caller holds a Logistician grant in the pinned
> unit (or in any unit when none is pinned); the backend re-checks the owning unit of every action.
>
> Mission Manager powers apply **per unit**: a grant in unit A (own flag, officer rank or the cascaded
> reach of a Bereich or Organisationsleitung seat) creates, edits and marks payouts for A's operations
> only; creating stamps the pinned or picked unit and needs the grant there. An ownerless
> (Bereichsleitung) operation or mission is managed only with a Mission Manager grant in an
> Organisationsleitung or Bereich unit — a squadron Mission Manager does not — or by an admin
> without a selected unit, and deleted by such an admin. With a unit selected, an admin edits only
> that unit's operations (REQ-ORG-032).

### 3.7 Mission finances & profit

| Function (gate) | Member | Log. | MM | Officer | Admin |
|:---|:---:|:---:|:--:|:---:|:---:|
| Read a mission's finance entries, sum and summary (`isMemberOrAbove` + `canSeeMission`) | ✅ | ✅ | ✅ | ✅ | ✅ |
| **Create** finance entry (`isMemberOrAbove` + `canCreateFinanceEntry`) | ✅¹ | ✅¹ | ✅³ | ✅³ | ✅⁴ |
| Edit/delete finance entry (service-level `canEditFinanceEntry`: the entry's own participant **or** officer reach in the mission's owning unit **or** Admin) | ✅¹ | ✅¹ | ✅¹ | ✅² | ✅⁴ |
| Read profit calculation (`hasAnyRole('KRT_MEMBER','ADMIN')`) | ✅ | ✅ | ✅ | ✅ | ✅ |

¹ Only one's own entry and only while still a participant of the mission.
² Only for a mission whose owning unit the caller reaches as officer (leadership seat, REQ-SEC-015,
security audit H1); outside it the caller is back to ¹. A mission without an owning unit is left to
an admin without a selected unit.
³ For any participant of the mission, but only within their own owning-OrgUnit scope
(`canManageMission`); the mission owner and its co-managers pass the same way. **Creating** is a
write and therefore no longer rides the read-level `canSeeMission`, whose cross-squadron public
escape let any member book into a foreign squadron's ledger and attribute the row to one of its
participants (REQ-SEC-042).
⁴ Within the active context (REQ-ORG-032): without a selected unit for every mission, with one only
for the missions of that unit and for no mission without a unit; on their own entry an admin is
back to ¹.

### 3.9 Organisation (Staffeln & Spezialkommandos)

| Function (gate) | Member | Log. | MM | Officer | Admin |
|:---|:---:|:---:|:--:|:---:|:---:|
| Read Staffel list / active OrgUnit list (`/org-units/active`) | ✅ | ✅ | ✅ | ✅ | ✅ |
| Read SK list (`isAuthenticated()`; inactive ones admin only; the detail view `GET /special-commands/{id}` admin **or SK-Lead of this SK**, `canManageMembers`, only in the active context) | ✅ | ✅ | ✅ | ✅ | ✅ |
| Switch the active OrgUnit context (sidebar switcher) | ✅² | ✅² | ✅² | ✅² | ✅ |
| Staffel lifecycle (create/rename/delete/activate) (`hasRole('ADMIN')`) | ❌ | ❌ | ❌ | ❌ | ✅ |
| Set Staffel membership flags (`PATCH /squadrons/{id}/members/{uid}`, `hasRole('ADMIN')`) | ❌ | ❌ | ❌ | ❌ | ✅ |
| SK lifecycle (create/rename/delete/activate) (`hasRole('ADMIN')`) | ❌ | ❌ | ❌ | ❌ | ✅ |
| **Read SK member list** & **manage members** (add/remove/flags) (`@specialCommandSecurityService.canManageMembers` — applies also to the plain `GET /{id}/members`; flags and removal `canManageMember`, never a non-admin's own row nor a lead's row; every endpoint only in the active context) | ❌ | ❌ | ❌ | ❌³ | ✅ |
| Appoint / clear the SK **lead** (`PATCH /special-commands/{id}/members/{uid}/lead`, `(hasRole('ADMIN') or canAppointSkLead) and isInActiveContext`) | ❌ | ❌ | ❌ | ❌⁴ | ✅ |
| Org structure: create Bereiche + the OL, set parent edges, list all org units (`/api/v1/org-units/**` reads + structure writes, `/admin/org-structure`, `hasRole('ADMIN')`) | ❌ | ❌ | ❌ | ❌ | ✅ |

² Non-admins switch between the units they reach (their memberships plus a Bereich or OL seat's
cascade) and „Alle meine Org-Einheiten"; admins between every active unit and „Alle Org-Einheiten"
(every unit of every kind; the title shows it as „Alle Staffeln"). The choice is stored per member
and restored at the next login (REQ-ORG-031); a pin on any other unit counts as no pin
(REQ-ORG-032). ³ SK member management
is **admin or SK-Lead of this SK** — not tied
to officer reach elsewhere. The web surface for it is the SK's **„Mitglieder"** tab on the
**„Leitung"** page (`/organisation/leitung?unit={id}`, since 2026-10-03), and the SK member page
`/organisation/special-commands/{id}` that the admin list opens (frontend gate
`OfficerSurfaceGate.canOpenLeitung()` on „Leitung", `hasOfficerReach()` on the member page; the
backend's per-SK verdict decides), not the admin area; `/admin/special-commands/{id}`
only redirects there. An SK lead cannot change the lead seat on either — the lead toggle is offered
only to whoever may appoint the lead (on the member page: admins only) — and neither changes nor
removes their own row or another lead's row, which render read-only.
⁴ Besides the admin, the **Bereichsleiter of the SK's parent Bereich** sets the lead, on the
„Leitung" page (`OrgRoleManagementSecurityService.canAppointSkLead`, REQ-ROLE-004) — never the SK
lead itself.

#### 3.9.1 Leitung — the delegated appointment ladder (REQ-ROLE-004, ADR-0042)

Ranks are appointed by rank, not by role: to grant rank R you must hold a strictly higher one, so
nobody promotes themselves. The verdict is `@orgRoleManagementSecurityService` and reads only the
caller's own membership ranks, and only while the caller holds `KRT Member` (REQ-SEC-015) — never
the pin, contextual authorities or the org-unit scope services
(ArchUnit `delegatedRoleAuthoriserMustNotConsultOwnerScope`); Admin short-circuits at each
`@PreAuthorize` (`hasRole('ADMIN') or …`), and every endpoint ANDs
`@requestScopeResolver.isInActiveContext(<target unit>)` around both branches, so a pin on another
unit refuses the write, an admin's included (REQ-ORG-032). The parent Bereich is always read from the target unit's
persisted `parent` edge. Every appointment is audited in „Rollen & Mitglieder" (REQ-AUDIT-001); the
rank is the only record of the seat (REQ-ROLE-006).

| Function (endpoint) | Staffelleiter (own Staffel) | Bereichsleiter (own Bereich) | OL member | Admin |
|:---|:---:|:---:|:---:|:---:|
| Open the Leitung page (`/organisation/leitung`, frontend `OfficerSurfaceGate.canOpenLeitung()`; view `GET /api/v1/leadership`) | ✅¹ | ✅¹ | ✅¹ | ✅ |
| Assign / clear Kommandoleiter, Stv., Ensign (`PUT`/`DELETE /api/v1/squadrons/{id}/ranks/{userId}`) | ✅ | ❌ | ❌ | ✅ |
| Create / rename / delete a Kommandogruppe (≤ 4 per Staffel) (`POST /api/v1/squadrons/{squadronId}/kommando-groups`, `PUT`/`DELETE /api/v1/squadrons/{squadronId}/kommando-groups/{groupId}`) | ✅ | ❌ | ❌ | ✅ |
| Assign / clear the **Staffelleiter** of a child Staffel (same endpoints) | ❌ | ✅ | ❌ | ✅ |
| Appoint / clear the **SK lead** of a child SK (`PATCH /api/v1/special-commands/{id}/members/{uid}/lead`) | ❌ | ✅ | ❌ | ✅ |
| Add / remove Bereichskoordinator, Bereichsoperator (`POST`/`DELETE /api/v1/org-units/bereiche/{id}/members`) | ❌ | ✅ | ❌ | ✅ |
| Add / remove a **Bereichsleiter** (same endpoints) | ❌ | ❌ | ✅² | ✅ |
| Add / remove **OL members**; designate / vacate the **Grand Admiral** (`/api/v1/org-units/organisationsleitung/{id}/members`, `…/grand-admiral`) | ❌ | ❌ | ❌ | ✅ |
| Set, change or clear **one's own** rank on any of the endpoints above (`targetsAnotherUser`) | ❌ | ❌ | ❌ | ✅ |
| See in the Leitung view | own Staffel only | own Bereich + its Staffeln and SKs | every unit | every unit |

Kommandogruppen appear in the caller's scoped Leitung view.
¹ Needs officer reach from a leadership seat in the active context, with `KRT Member`
(`OfficerSurfaceGate.canOpenLeitung()`, REQ-SEC-047); the page shows the units the caller leads and those below them, and renders
only what the capability flags allow as editable — the caller's own row never, for a non-admin.
An SK lead sees only their own SK. ² A *pure* `OL_MEMBER` row — a Bereichsleiter's organisational
OL seat (REQ-ROLE-005) does not count.

### 3.10 Master data, announcements, system

| Function (gate) | Member | Log. | MM | Officer | Admin |
|:---|:---:|:---:|:--:|:---:|:---:|
| **Member**-readable master data (materials, locations, ship types, manufacturers, star systems, refining methods, frequency/job types, Staffeln) — anonymous until REQ-SEC-052 | ✅ | ✅ | ✅ | ✅ | ✅ |
| Member-readable master data that always was (terminals, material categories) | ✅ | ✅ | ✅ | ✅ | ✅ |
| Review proposed blueprint import names and publish, retarget or reject a global alias (`/api/v1/blueprint-alias-reviews`, REQ-INV-014) | ❌ | ❌ | ❌ | ❌ | ✅ |
| **Admin-only** master data – also to read (cities, space stations, outposts, POIs, material aliases, blueprints) (`hasRole('ADMIN')`) | ❌ | ❌ | ❌ | ❌ | ✅ |
| **Write** materials (create, change) and locations, ship-type and manufacturer visibility, the concept-ship override (`CAN_CORRECT_CATALOGUE`: also the `Catalogue Curator`, REQ-SEC-095) | ❌ | ❌ | ❌ | ❌ | ✅ |
| **Write** the other master data (delete a material — it removes every unit's minimum stock levels of it —, star systems, refining methods, frequency/job types, cities, stations, outposts, POIs, terminals) (`hasRole('ADMIN')`) | ❌ | ❌ | ❌ | ❌ | ✅ |
| P4K run reports, review cases and review workspace (`/api/v1/catalog/admin/import/p4k/runs/**`, `…/review-cases/**`, `…/review-workspace/**`, `…/resource-groups`, `…/materials`), P4K corrections (`…/corrections/**`, REQ-P4K-093) and the scmdb list with its disables (`…/scmdb/**`, REQ-P4K-099), shop terminal links (`/api/v1/catalog/admin/shops/**`), faction UEX links (`/api/v1/catalog/admin/factions/**`, REQ-P4K-110), starmap links, visibility and storage proposals (`/api/v1/catalog/admin/starmap/**`), item obtainability (`/api/v1/catalog/admin/game-items/**`) and the pages `/admin/p4k-import` (without the import panels), `/admin/p4k-corrections` (REQ-P4K-108), `/admin/starmap`, `/admin/shops`, `/admin/factions`, `/admin/items` (`CAN_CORRECT_CATALOGUE`: also the `Catalogue Curator`, REQ-SEC-095) | ❌ | ❌ | ❌ | ❌ | ✅ |
| UEX location typeahead / blueprint product search (`isAuthenticated()`) | ✅ | ✅ | ✅ | ✅ | ✅ |
| **Read** announcement (`GET /announcements/current`, `isAuthenticated()`) | ✅ | ✅ | ✅ | ✅ | ✅ |
| **Write/delete** announcement (incl. raw read view `GET /announcements/current/admin`) (`hasRole('ADMIN')`) | ❌ | ❌ | ❌ | ❌ | ✅ |
| Read/clean up sync reports (`hasRole('ADMIN')`) | ❌ | ❌ | ❌ | ❌ | ✅ |
| Read **audit logs** (Bank and all [audit domains](docs/specs/audit.md)) + time-range PDF/JSON + retention cleanup (`/admin/audit-log`, `/api/v1/audit/**`, URL **and** method gate `hasRole('ADMIN')`) | ❌ | ❌ | ❌ | ❌ | ✅ |
| Read system settings (`GET /settings`, `GET /settings/{key}`, `hasRole('ADMIN')`; members read the typed `GET /orders/settings` and `GET /refinery-orders/settings`) | ❌ | ❌ | ❌ | ❌ | ✅ |
| Write system setting (`PUT /settings/{key}`, `hasRole('ADMIN')`) | ❌ | ❌ | ❌ | ❌ | ✅ |
| Role/permission management, member attributes/rank, Staffel memberships + flags, Keycloak roster sync now (`/api/v1/admin/**`, `/api/v1/users/*/...`, `POST /api/v1/users/sync`, `/members`, `hasRole('ADMIN')`) | ❌ | ❌ | ❌ | ❌ | ✅ |
| Assign or withdraw one of the five roles of a member (`PUT /api/v1/users/{id}/roles/{role}`, `GET /api/v1/users/{id}/roles`, member page tab *Rollen*, REQ-SEC-088); the last active admin keeps `Admin` | ❌ | ❌ | ❌ | ❌ | ✅ |
| Discord registration queue — approve / reject / reopen / link / merge (`/api/v1/users/admin/registrations/**`, `/admin/discord-registrations`, `hasRole('ADMIN')`) | ❌ | ❌ | ❌ | ❌ | ✅ |
| Own exchange connections — list them with their installations and recent activity, mark new installations seen, disconnect a client or one installation, undo a client's writes — the org-stock writes one made as a Logistician included, only in pools of units whose own membership still makes one a Logistician of them (no cascade from a Bereich or OL flag or seat, not even over a unit one stays a plain member of) —, confirm or discard a change set the mass-change guard held back, withhold one's name from connected applications (`/api/v1/connected-apps/**`, REQ-XCH-008/-021/-022/-032/-044/-046); only from the member's own web session, never the app or the gateway; the web pages are *Persönlich → Verbundene Anwendungen* (`/connected-apps`), its confirmation page (`/connected-apps/confirm`) and, for the name withholding, the profile (`/profile`) | ✅ | ✅ | ✅ | ✅ | ✅ |
| Read the anonymous open demand of one's **own** units through an approved connected application (`GET /exchange/v1/me/org-demand` → `/api/v1/exchange/me/org-demand`, capability `exchange.demand.read`, REQ-XCH-018) — every member who gave that consent and passes `canViewJobOrders` (else empty lists with `reason: NOT_PERMITTED`; an `ADMIN` role does not open it on the exchange); only units the member belongs to, never ones they merely oversee or administer; no requester, assignee, order or free text | ✅ | ✅ | ✅ | ✅ | ✅ |
| Read the single open orders of the demand through an approved connected application (capability `exchange.demand.details` with `.read`, REQ-XCH-047) — after the job-order gate above, only the orders whose responsible unit is one whose membership makes one a **Logistician of that unit** (as for the org-stock entries below, no cascade, `OFFICER` and `ADMIN` add nothing); each order with number, type, status, priority, responsible and requesting unit, Auftraggeber, comment and open lines, never an assignee; orders of one's other units stay summed only | ✅ | ✅ | ✅ | ✅ | ✅ |
| Read the org units one is a **direct** member of through an approved connected application (`GET /exchange/v1/me/org-units` → `/api/v1/exchange/me/org-units`, capability `exchange.orgunits.read`, REQ-XCH-048) — every member who gave that consent; id, name, shorthand and kind of each unit of all four kinds, never the units below a leadership seat; an `ADMIN` role does not widen it | ✅ | ✅ | ✅ | ✅ | ✅ |
| Read one's **own** loaners through an approved connected application (`GET /exchange/v1/me/loaners` → `/api/v1/exchange/me/loaners`, capability `exchange.hangar.read`, REQ-XCH-058) — every member who gave that consent; each loaner with its type, the distinct types of one's own ships that grant it, location, fitted mark, unit and hide mark, hidden ones included, never a granting ship's id or name and never another member's loaner; an `ADMIN` role does not widen it | ✅ | ✅ | ✅ | ✅ | ✅ |
| Read the loaner matrix through an approved connected application (`GET /exchange/v1/loaner-matrix` → `/api/v1/exchange/loaner-matrix`, capability `exchange.hangar.read`, REQ-XCH-059) — every member who gave that consent; the same for everyone and free of member data: the pairs the Basetool grants as `/ship-data` shows them and the possible loaners of the applied revision, never a pair's source, an override, a date or the article's text; an `ADMIN` role does not widen it | ✅ | ✅ | ✅ | ✅ | ✅ |
| Change one's **own** loaners through an approved connected application (`POST /exchange/v1/me/loaners/changes` → `/api/v1/exchange/me/loaners/changes`, capability `exchange.hangar.write`, labelled „Schiffe und Loaner im Hangar ändern", REQ-XCH-060) — every member who gave that consent; location, fitted mark and unit (one's own direct units only) and the hide mark, never a create, retype or removal, never another member's loaner; journaled and undoable, a bulk hide held for one's confirmation; an `ADMIN` role does not widen it | ✅ | ✅ | ✅ | ✅ | ✅ |
| Read and change one's **own** loadouts through an approved connected application (`GET /exchange/v1/me/loadouts`, `…/{id}/resolved`, capability `exchange.loadouts.read`; `POST /exchange/v1/me/loadouts/changes`, capability `exchange.loadouts.write`; `GET …/{id}/notes`, `POST …/{id}/notes/changes`, capability `exchange.loadouts.notes`; `POST …/{id}/share` and `…/{id}/share/end`, capability `exchange.loadouts.share`; `POST /exchange/v1/me/loadouts/take-over`, capability `exchange.loadouts.write` → `/api/v1/exchange/me/loadouts…`; `POST /exchange/v1/share-codes/open` → `/api/v1/exchange/share-codes/open`, capability `exchange.loadouts.read`, or `exchange.traderoutes.plan` for the kind of the code only, REQ-LXCH-001…009) — every member who gave that consent; on one's own ships and loaners only, never another member's; journaled and undoable, notes excepted, bulk deletes held for one's confirmation; a code opens and copies onto one's own ship what another member shared, without naming them; an `ADMIN` role does not widen it | ✅ | ✅ | ✅ | ✅ | ✅ |
| Read one's **own** refinery orders through an approved connected application (`GET /exchange/v1/me/refinery-orders` → `/api/v1/exchange/me/refinery-orders`, capability `exchange.refinery.read`, REQ-XCH-051) — every member who gave that consent; only the orders one owns, whatever created them, never another member's, the mission by id only; an `ADMIN` role or a Logistician grant does not widen it | ✅ | ✅ | ✅ | ✅ | ✅ |
| Create and change one's **own** refinery orders and their goods through an approved connected application (`POST /exchange/v1/me/refinery-orders/changes` → `/api/v1/exchange/me/refinery-orders/changes`, capability `exchange.refinery.write`, REQ-XCH-052) — every member who gave that consent; only orders one owns, a create only in one's own direct org units; the mission link and the owning unit after create stay web-only; an `ADMIN` role or a Logistician grant does not widen it | ✅ | ✅ | ✅ | ✅ | ✅ |
| Book a picked-up **own** refinery order's yield into stock and read the store choices through an approved connected application (store lines of a `pickup`, `GET /exchange/v1/me/store-choices/receivers` and `…/job-orders?material=` → `/api/v1/exchange/me/store-choices/**`, capability `exchange.refinery.store`, REQ-XCH-053, REQ-XCH-054) — every member who gave that consent; onto oneself, and onto the direct members of a unit one is a Logistician of (membership flag or leadership seat, decided from the database), never onto a member who withholds their name; job orders only those one sees; an `ADMIN` role does not widen it | ✅ | ✅ | ✅ | ✅ | ✅ |
| Share part of one's own personal stock of a lot into the pool of a unit one is a **direct** member of through an approved connected application (`share` op of `POST /exchange/v1/me/stock/changes` → `/api/v1/exchange/me/stock/changes`, capability `exchange.stock.write`, REQ-XCH-016, ADR-0278) — every member who gave that consent; the unit is always named and must be one of the units `GET /me/org-units` returns, never one below a leadership seat, and an `ADMIN` role does not widen it; one stays the holder; reserved stock and stock backing a Materialbörse offer stay put; audited in the Lager naming the client, journaled and undoable from *Verbundene Anwendungen* | ✅ | ✅ | ✅ | ✅ | ✅ |
| Take part of one's own shared stock of a lot in a unit's pool back to personal through an approved connected application (`unshare` op of `POST /exchange/v1/me/stock/changes` → `/api/v1/exchange/me/stock/changes`, capability `exchange.stock.write`, REQ-XCH-016, ADR-0278) — every member who gave that consent; only one's own rows in the named pool, never another member's, also in the pool of a unit one has left; stock earmarked to a job order or mission stays in the pool; audited in the Lager naming the client, journaled and undoable from *Verbundene Anwendungen* | ✅ | ✅ | ✅ | ✅ | ✅ |
| Read the shared Lager stock of the units one is a **direct** member of through an approved connected application (`GET /exchange/v1/org-stock` → `/api/v1/exchange/org-stock`, capability `exchange.orgstock.read`, REQ-XCH-042) — every member who gave that consent; one pool per unit, each lot summed over every holder's shared rows with the amounts earmarked to job orders and missions, no holder named; never a unit one only oversees, never personal or ownerless rows; an `ADMIN` role or pin does not widen it | ✅ | ✅ | ✅ | ✅ | ✅ |
| Read the single named entries of the org stock through an approved connected application (capability `exchange.orgstock.details` with `.read`, REQ-XCH-043) — only in the pool of a unit whose membership makes one a **Logistician of that unit** (`is_logistician` or any leadership rank in exactly that unit; no cascade from a Bereich or OL flag or seat, also not into a unit below it one belongs to as a plain member; the `OFFICER` and `ADMIN` roles add nothing); each entry with holder name, a per-client pseudonym, amount, note and earmarks; a holder who withholds their name appears without name, pseudonym or note (REQ-XCH-044) | ✅ | ✅ | ✅ | ✅ | ✅ |
| Book stock into and out of the org stock through an approved connected application (`POST /exchange/v1/org-stock/changes` → `/api/v1/exchange/org-stock/changes`, roster `GET /exchange/v1/org-stock/members` → `/api/v1/exchange/org-stock/members`, earmark targets `GET /exchange/v1/org-stock/targets` → `/api/v1/exchange/org-stock/targets`, capability `exchange.orgstock.write`, REQ-XCH-045) — only in the pool of a unit one is a **Logistician of** (as for the entries above, no cascade, `OFFICER` and `ADMIN` add nothing): `book-in` a shared entry for any direct member of the unit who does not withhold their name, `book-out`, `sell`, `move-location` and `note`/`stolen` any shared entry of that pool and `move-holder` it to a member of another unit one is a Logistician of who does not withhold their name, and `move-pool` it into the pool of another unit its holder belongs to and one is a Logistician of (REQ-INV-059), and add, change and remove its job-order and mission earmarks (REQ-INV-027), with the web's rules (reservations protected, Materialbörse offers lowered, mission proceeds split, the holders notified); personal entries and other pools are refused; audited in the Lager naming the writer and the client, journaled under the writer and undoable by the writer from *Verbundene Anwendungen*, never by the holders (REQ-XCH-046); a change set that takes too much out of one pool waits for the writer's confirmation in the browser; each op counts toward the client's writes per day | ✅ | ✅ | ✅ | ✅ | ✅ |
| Read the Kartellbank accounts one may view, their bookings and a daily balance series through an approved connected application (`GET /exchange/v1/bank/accounts`, `…/accounts/{id}/bookings`, `…/accounts/{id}/balance-series` → `/api/v1/exchange/bank/…`, capability `exchange.bank.read`, REQ-BXCH-001/-002) — every member who gave that consent, while the bank switch is on; exactly the active accounts the org-unit bank page shows without a pin, decided by the bank access policy with the `ADMIN` role dropped (an administrator sees only what their bank roles, grants and memberships give them; the whole bank needs Bank Management); each account with balance, target, trend, whether one may raise a request and one's own limit; the bookings without holders or staff note, a counterparty who withholds their name without handle; a hidden, closed or unknown account answers `404 NOT_FOUND`. `exchange.bank.request` exists and serves no route yet; no client is granted a bank scope | ✅ | ✅ | ✅ | ✅ | ✅ |
| Read the bank-staff queue through an approved connected application (`GET /exchange/v1/bank/queue` → `/api/v1/exchange/bank/queue`, capability `exchange.bank.queue`, REQ-BXCH-005) — every member who gave that consent, while the bank switch is on, decided by the bank access policy with the `ADMIN` role dropped: `open` holds the pending requests of the web staff queue (granted accounts for a bank employee, the whole bank for Bank Management) with `mayConfirm`, `toApprove` the requests waiting for the member's approval (responsible holder, Bankleitung on the middle KRT band, OL above `T2`); read-only, each item links to its Basetool page; a member without a bank role, a grant and a request to approve gets `403 NOT_BANK_STAFF` | ✅ | ✅ | ✅ | ✅ | ✅ |
| Read the latest patch change and one's **own** home-location prompt through an approved connected application (`GET /exchange/v1/me/patch-change` → `/api/v1/exchange/me/patch-change`, capability `exchange.patch.read`, REQ-PATCH-050, REQ-PATCH-051) — every member who gave that consent; the patch change's options with the wipe list, one's own state, choice and preview, never another member's; an `ADMIN` role does not widen it | ✅ | ✅ | ✅ | ✅ | ✅ |
| Choose one's **own** new home location after a patch change through an approved connected application (`POST /exchange/v1/me/patch-change/home-location` → `/api/v1/exchange/me/patch-change/home-location`, capability `exchange.patch.write`, granted only with `exchange.patch.read`, REQ-PATCH-052) — every member the open phase asks, once and final, only a curated home location on offer; the choice is recorded as the client's (`CLIENT`); never on another member's behalf, which only an admin does on the web | ✅ | ✅ | ✅ | ✅ | ✅ |
| Read the job orders of one's **direct** units and those one works on through an approved connected application (`GET /exchange/v1/job-orders` → `/api/v1/exchange/job-orders`, capability `exchange.joborders.read`, REQ-OXCH-001/-002) — every member who gave that consent, while the job-order switch is on; the orders of all three kinds whose requesting, responsible or actively supporting unit is an active unit one directly belongs to (with `KRT Member`), and those one holds an assignee entry on, active, closed within 7 days or aUEC with an open settlement; never the Profit-wide read, the leadership cascade, a contextual grant, the aUEC holder link or the `ADMIN` role (an administrator reads like every member); each order with its progress, contact on material and item orders only, assignee names without those who withhold them and one's own note, never holders, amounts per person or Bank state. No client is granted a job-order scope | ✅ | ✅ | ✅ | ✅ | ✅ |
| Create aUEC orders on behalf of one's **direct** units through an approved connected application (`GET /exchange/v1/job-orders/create-options` and `POST /exchange/v1/job-orders` → `/api/v1/exchange/job-orders…`, capability `exchange.joborders.write`, REQ-OXCH-001/-004) — every member who gave that consent, while both job-order switches are on, with a unit one directly belongs to and is a Logistician of (the flag, a leadership rank or Bereich/OL reach, with `KRT Member`, active units) as the requesting unit and any eligible Profit unit as the responsible unit; never on behalf of another unit as a writer of the responsible unit, never through the leadership cascade alone and never through the `ADMIN` role (an administrator creates like every member); a retry under the same `Idempotency-Key` answers the order created first. No client is granted a job-order scope | ✅ | ✅ | ✅ | ✅ | ✅ |
| Read a game catalogue domain through an approved connected application (`GET /exchange/v1/catalog/manufacturers`, `…/items`, `…/blueprints`, `…/blueprint-pools`, `…/commodities`, `…/contracts`, `…/contract-scenarios`, `…/factions`, `…/ships`, `…/loadouts`, `…/starmap` and `…/shops` with their pages `…/v/{version}/{page}` → `/api/v1/exchange/catalog/domains/<domain>…`, capability `exchange.catalog.<domain>.read` of that domain, for `blueprint-pools` the blueprints' `exchange.catalog.blueprints.read`, for `contract-scenarios` the contracts' `exchange.catalog.contracts.read`, REQ-CATX-001…027) — every member who gave that consent; the member variant of the snapshot, the same for every member and free of personal data; an `ADMIN` role does not widen it | ✅ | ✅ | ✅ | ✅ | ✅ |
| Resolve item, blueprint, material and ship-type references and read the warehouse locations through an approved connected application (`POST /exchange/v1/catalog/resolve` → `/api/v1/exchange/catalog/resolve` under the read scope of the domain its `kind` resolves, `GET /exchange/v1/catalog/locations` → `/api/v1/exchange/catalog/locations` under `exchange.catalog.starmap.read`, REQ-XCH-012, REQ-XCH-018, REQ-CATX-028) — every member who gave that consent; until `app.exchange.scope-transition.end` a client holding any other exchange capability is still admitted (counted), from then on it gets `403 SCOPE_MISSING` | ✅ | ✅ | ✅ | ✅ | ✅ |
| Cancel an aUEC order of one's **direct** units through an approved connected application (`POST /exchange/v1/job-orders/{id}/cancel` → `/api/v1/exchange/job-orders/{id}/cancel`, capability `exchange.joborders.write`, REQ-OXCH-005/-006) — every member who gave that consent, while both job-order switches are on, on an open or in-progress aUEC order in one's job-order set whose requesting unit one directly belongs to and is a Logistician of (the rule of the create), and only before the order's first accepted money operation; never as a writer of the responsible unit, never on a MATERIAL or ITEM order, never through the leadership cascade alone or the `ADMIN` role; no reopen through a client. No client is granted a job-order scope | ✅ | ✅ | ✅ | ✅ | ✅ |
| Change the target of an aUEC order of one's **direct** units through an approved connected application (`POST /exchange/v1/job-orders/{id}/target` → `/api/v1/exchange/job-orders/{id}/target`, capability `exchange.joborders.write`, REQ-OXCH-005/-007) — every member who gave that consent, while both job-order switches are on, on an open or in-progress aUEC order in one's job-order set whose requesting unit one directly belongs to and is a Logistician of (the rule of the create), raising or lowering it, but only to an amount above the order's net handover, so it never completes or reopens the order; never as a writer of the responsible unit, never on a MATERIAL or ITEM order, never through the leadership cascade alone or the `ADMIN` role; a completed order's target changes only in the Basetool. No client is granted a job-order scope | ✅ | ✅ | ✅ | ✅ | ✅ |
| Change the comment of an aUEC order of one's **direct** units through an approved connected application (`POST /exchange/v1/job-orders/{id}/comment` → `/api/v1/exchange/job-orders/{id}/comment`, capability `exchange.joborders.write`, REQ-OXCH-005/-008) — every member who gave that consent, while both job-order switches are on, on an aUEC order in one's job-order set that is not cancelled and whose requesting unit one directly belongs to and is a Logistician of (the rule of the create); the comment alone, never the contact; never as a writer of the responsible unit, never on a MATERIAL or ITEM order, never through the leadership cascade alone or the `ADMIN` role. No client is granted a job-order scope | ✅ | ✅ | ✅ | ✅ | ✅ |
| Compute trade routes through an approved connected application (`GET /exchange/v1/trade-routes/catalog`, `…/settings`, `POST …/jobs/search`, `GET …/jobs/{id}`, `POST …/jobs/open-saved`, `POST …/jobs/open-shared`, `POST …/jobs/replan`, `POST …/jobs/optimise`, `POST …/jobs/candidates`, `POST …/jobs/alternatives`, `POST …/jobs/{id}/stop` → `/api/v1/exchange/trade-routes/…`, capability `exchange.traderoutes.plan`, for a saved route `exchange.traderoutes.read` as well, REQ-TXCH-007…016) — every member who gave that consent and holds `KRT_MEMBER` or `ADMIN`, while the route tool is on; the web's own services with the web's validation and budget; a job is visible only to its member through the client that started it, anyone else gets `404 TRADE_ROUTE_JOB_EXPIRED`; a hangar ship in the ship list also needs `exchange.hangar.read`, and counts with the member's active, default or stored loadout with `exchange.loadouts.read` (REQ-LXCH-010), otherwise with its default one; at most 300 job starts per client, member and UTC day | ✅ | ✅ | ✅ | ✅ | ✅ |
| Read and keep one's **own** saved trade routes through an approved connected application (`GET /exchange/v1/trade-routes/saved-routes`, `GET …/{id}` with `exchange.traderoutes.read`; `POST …/saved-routes`, `POST …/{id}/label`, `…/content`, `…/delete` with `exchange.traderoutes.write` → `/api/v1/exchange/trade-routes/saved-routes…`, REQ-TXCH-017) — every member who gave that consent and holds `KRT_MEMBER` or `ADMIN`, while the route tool is on; own routes only, at most 50, saved only from a job of the same client; without `exchange.loadouts.read` a route in which one of the member's stored loadouts counts is listed without figures and is neither readable nor changeable (`403 SCOPE_MISSING`); saves, changes and deletions are audited with the client | ✅ | ✅ | ✅ | ✅ | ✅ |
| Fly one's **own** trade route through an approved connected application (`GET /exchange/v1/trade-routes/flight`, `…/flight/history` and the `POST` writes below them with `exchange.traderoutes.fly` → `/api/v1/exchange/trade-routes/flight…`, REQ-TXCH-018) — every member who gave that consent and holds `KRT_MEMBER` or `ADMIN`, while the route tool is on; the one personal flight the web shows too, started only from a job of the same client and never replacing a running one; without `exchange.loadouts.read` a flight in which one of the member's stored loadouts counts is closed (`403 SCOPE_MISSING`) and its history entry has no figures; an edit in flight also needs `exchange.traderoutes.plan` | ✅ | ✅ | ✅ | ✅ | ✅ |
| Read the stop ratings and report stops through an approved connected application (`GET /exchange/v1/trade-routes/stop-ratings`, `GET …/mine` with `exchange.stopratings.read`; `POST …/stop-ratings/reports`, `POST …/reports/{id}/delete` with `exchange.stopratings.write` → `/api/v1/exchange/trade-routes/stop-ratings…`, REQ-TXCH-017) — every member who gave that consent and holds `KRT_MEMBER` or `ADMIN`, while the route tool is on; the aggregates name nobody, only one's **own** reports are listed and deletable; the client id is stored as a report's origin and shown nowhere, and no audit row is written | ✅ | ✅ | ✅ | ✅ | ✅ |
| Open one booking request's page (`/bank/requests/{id}`, `GET /api/v1/bank/org-units/requests/{id}`, REQ-BANK-068) — its requester, the bank staff who see its account and its approvers; anyone else gets `404` | ✅ | ✅ | ✅ | ✅ | ✅ |
| Exchange client registry, the global exchange switch and the bank switch (`/api/v1/connected-apps/admin/clients/**`, `/api/v1/connected-apps/admin/settings`, `…/settings/bank`, REQ-XCH-003, REQ-BXCH-006) — register, edit, suspend and activate approved clients (third-party programs and the SC Extractor), see each client's connected members and last activity (`…/exchange-clients/usage`); audited as „Verbundene Anwendungen“; the web page is *Administration → Verbundene Anwendungen* (`/admin/exchange-clients`) | ❌ | ❌ | ❌ | ❌ | ✅ |
| The two job-order switches of the exchange (`/api/v1/connected-apps/admin/settings/job-orders`, `…/settings/job-order-writes`, REQ-OXCH-009) — switch job orders as a whole, or only their writes, on or off for connected applications; both start off, each has its own version; audited as „Verbundene Anwendungen“ and announced to the admins; on the same web page (*Administration → Verbundene Anwendungen*) | ❌ | ❌ | ❌ | ❌ | ✅ |
| Undo one exchange client's writes for **every** member since a chosen time — after a malicious or faulty release (`/api/v1/connected-apps/admin/clients/{id}/undo`, `…/undo/preview`, `…/undo/installations`, `/api/v1/connected-apps/admin/undo-runs/**`, REQ-XCH-034): suspends the client through the registry first, then undoes member by member in the background with the member's undo semantics, the org-stock writes of every writer included (REQ-XCH-046), optionally limited to one installation or resource; lists the runs and what they left alone, notifies each affected member; audited as „Verbundene Anwendungen“; on the same web page (*Administration → Verbundene Anwendungen*) | ❌ | ❌ | ❌ | ❌ | ✅ |
| Terms-of-Use acceptance overview (`/api/v1/terms/admin/**`, `/admin/terms`), notification rules (`/api/v1/notifications/admin/rules/**`), default blueprints (`/api/v1/blueprints/admin/defaults/**`), quality tiers (`/api/v1/catalog/admin/quality-tiers/**`, `/admin/quality-tiers`, REQ-ORDERS-036), the P4K game-data import — upload, preview, apply, the job list, the import-due signal and a preview's change report (`/api/v1/catalog/admin/import/p4k/jobs/**`, `…/due`, REQ-P4K-049), UEX data (`/admin/uex-data`), the primary SC Wiki entry of a manufacturer listed twice in the Wiki (`/api/v1/catalog/admin/manufacturer-wiki-duplicates/**`, `/admin/sync-reports/scwiki`, ADR-0361), the loaner matrix with its reads, revisions and "read now", its texts and every mapping write: confirming, confirming by selection, changing, ignoring, the waiting revision with its banner „Loaner-Matrix wartet" (also on `/ship-data`) and „Diese Revision anwenden" past the half-rows threshold, the rollback to an earlier kept revision with its dry run, the tab „Paare" with every pair override (`/api/v1/catalog/admin/loaner-matrix/**`, `/admin/loaner-matrix`, `/admin/loaner-matrix/texts`, `/admin/loaner-matrix/pairs`, `/admin/loaner-matrix/revisions/{id}/apply`, `/admin/loaner-matrix/revisions/{id}/rollback`, the tab „RSI" of `/admin/sync-reports`, REQ-HANGAR-025…033, REQ-HANGAR-038…040) — all `hasRole('ADMIN')` | ❌ | ❌ | ❌ | ❌ | ✅ |
| **Hard-delete a user account** (`DELETE /api/v1/users/{id}`, `hasRole('ADMIN')`) — irreversible, and only for an account already gone from Keycloak | ❌ | ❌ | ❌ | ❌ | ✅ |
| **Consolidate a duplicate account** (`POST /api/v1/users/{id}/consolidate`, `hasRole('ADMIN')`) — the path names the account dissolved, the body the one kept | ❌ | ❌ | ❌ | ❌ | ✅ |
| Read a member's RSI handle, read-only on the member page (`GET /api/v1/users/{id}/rsi-handle`, `hasRole('ADMIN')`, REQ-SEC-072) — no other role and no shared DTO carries it | ❌ | ❌ | ❌ | ❌ | ✅ |

> **Hard-deleting a user is admin-only and irreversible** (REQ-DATA-008). It is refused for an
> account still present in Keycloak — the guard re-verifies that against Keycloak itself rather than
> trusting the stored `in_keycloak` flag, and refuses when Keycloak cannot be reached, so a
> swallowed sync error can never make an *active* member deletable. What the deletion does with the
> member's data (purged vs. reassigned vs. rendered as the deleted-user placeholder) is specified in
> [`docs/specs/data-persistence.md`](docs/specs/data-persistence.md) under REQ-DATA-008; it records
> `USER_DELETED` plus the per-area purge events (REQ-AUDIT-001).
>
> **Consolidating a duplicate is admin-only and also removes an account** (REQ-SEC-055). One member,
> two accounts: everything the duplicate *owns* moves onto the account they keep, everything that
> records who *did* something stays where it happened (REQ-SEC-046), the Discord identity is
> re-linked in Keycloak, and the duplicate's row **and** its Keycloak user are removed. It refuses
> rather than guesses: self-consolidation, the acting admin's own account, a target that is not
> active, a target carrying a *different* Discord identity, two bank ledgers, a settled operation both
> accounts have a part in, or a stale version are
> each a `409`. While the duplicate is still `PENDING` the approval queue's cheaper „Verknüpfen“
> (REQ-SEC-026) does the same job in one click and without a belongings move — this action exists
> because approving the row takes that one away.

**No master data is anonymously readable** (REQ-SEC-052): the `permitAll` list in `SecurityConfig`
names four backend paths and no catalogue is on it (§1.1). Every table is at least member-readable,
and some (cities, stations, outposts, POIs, aliases, blueprints) are admin-only already to **read**. **Writing is admin-only for all master
data.**

### 3.11 Kartellbank (epic #556)

The bank hinges on two dedicated roles (`Bank Employee` →
`ROLE_BANK_EMPLOYEE`, `Bank Management` → `ROLE_BANK_MANAGEMENT`) plus
app-managed **grant rows** per (employee, account)
(`bank_account_grant`: row = read right; flags = deposit / withdraw /
transfer). **Bank staffing is entirely independent of
OrgUnit memberships** (REQ-BANK-008): `BankSecurityService` evaluates
exclusively bank roles + grants — the org-unit scope services, contextual
roles and the admin pin have no influence whatsoever, in either direction.
The bank management assigns and withdraws `Bank Employee` itself on the grants page
(`PUT /api/v1/users/{id}/roles/BANK_EMPLOYEE`, `GET /api/v1/users/role-holders?role=BANK_EMPLOYEE`;
REQ-SEC-088); every other role stays with the admins.
Columns here: **Member** = any org role without a bank role · **Bank Empl.** =
`Bank Employee` (with grants) · **Bank Mgmt.** = `Bank Management`.

| Function (gate) | Member | Bank Empl. | Bank Mgmt. | Admin |
|:---|:---:|:---:|:---:|:---:|
| Enter the bank area, dashboard, view accounts **with a grant row** (`hasRole('BANK_EMPLOYEE')` + grant) | ❌ | ✅ | ✅ | ✅ |
| View **all** accounts/holders/grants (`hasRole('BANK_MANAGEMENT')`) | ❌ | ❌ | ✅ | ✅ |
| Deposit / withdraw / transfer (`@bankSecurityService.canDeposit/Withdraw/Transfer`, per account flag) | ❌ | ✅ per flag | ✅ | ✅ |
| Enter Bankverwaltung, create a **Sonderkonto** (`SPECIAL`) (+ auto-grant), holder menu + **holder-to-holder Umbuchung** (`HOLDER_TRANSFER`, `BANK_EMPLOYEE`, no account grant) | ❌ | ✅ | ✅ | ✅ |
| Create / rename / close / reopen accounts **(except Sonderkonto)**, **manual** holder registry, manage grants | ❌ | ❌ | ✅ | ✅ |
| Reversal (`POST /bank/transactions/{id}/reversal`, `hasRole('BANK_MANAGEMENT')`) | ❌ | ❌ | ✅ | ✅ |
| Account statement PDF (viewed accounts) / 3-month report (`BANK_MANAGEMENT`) | ❌ | ✅ / ❌ | ✅ | ✅ |
| Read **audit log** + retention cleanup (`/api/v1/bank/admin/audit`, URL **and** method gate `hasRole('ADMIN')`) | ❌ | ❌ | ❌ | ✅ |
| **Wipe reset** (`/api/v1/bank/admin/wipe-reset`, `hasRole('ADMIN')`) | ❌ | ❌ | ❌ | ✅ |

Bank Management does **not** see the audit log — it is deliberately admin-only
(REQ-BANK-012). Grants can only be assigned to users holding the `Bank Employee`
role (409 `BANK_GRANTEE_MISSING_ROLE`); whether the person is additionally in a
Staffel/an SK plays no role.

**Holders are decoupled from accounts** (ADR-0039, REQ-BANK-003/-006): the
holder balance is a **global** quantity in its own ledger
(`bank_holder_posting`), not account-bound, and **may go negative** — a
holder fronts their own money if needed and is later settled via a **holder-to-holder Umbuchung**
(`HOLDER_TRANSFER`, REQ-BANK-031). Only **accounts** are hard-protected against
overdraft. When the bank sends money in-game on a member's behalf, the **in-game transfer fee**
(default 0.5 %, the same setting `operation.transfer_fee_rate` as for the operations payout) is added
**on top** and borne by the debited account: it applies to `WITHDRAWAL` and a holder-changing
`TRANSFER` — the source is debited the gross (amount + fee), the destination/recipient gets the
**full** entered amount, and the account-overdraft guard runs against the gross (a booking that
cannot cover amount + fee is refused, so a fee never drives an account negative). `DEPOSIT` and
same-holder transfers are **fee-free**. The internal holder-to-holder Umbuchung (`HOLDER_TRANSFER`)
**bears the fee on the KRT (`CARTEL`) account** (REQ-BANK-031, #998): the source holder's custody is
reduced by the fee and the fee is debited from the KRT account (a missing/closed KRT or a fee it
cannot cover rejects the Umbuchung); a tiny amount whose fee rounds to 0 stays fee-free
(REQ-BANK-033, ADR-0052). Bank staff select the supported fee mode; the centrally configured rate
and calculated fee have no per-booking override (ADR-0358). **All bank
employees and Bank Management members are
automatically registered as holders** (REQ-BANK-029, ADR-0040); if someone loses all
bank roles, their role-driven holder is automatically deactivated (the remaining balance
stays and must be settled). Manually registered (non-staff) holders are
left untouched by this.

**Linked aUEC Bank decisions.** An authorised purpose owner submits on behalf of the current
authenticated member. Account-linked direct execution uses the corresponding staff grant and the
KRT direct ceiling. For member requests, ordinary account visibility and linked debits follow the
active org unit. Deposit and transfer destinations follow the Bank's cross-unit rules. The request
and final approval use ordinary account admission, four-eyes and
staff attestation. Final authorisation of existing funds uses withdrawal authority and checks the
full principal on one account. Bank staff can decide a linked custody transfer under the existing
holder-transfer right. Both custodians must be registered Bank holders. Bank Management and Admin
retain their existing reach, and only Admin has the ordinary four-eyes exception. Order access
grants no access to the Bank queue, private notes, custody balances or reversals.

#### 3.11.1 Org-unit access for officers/leads (epic #666)

Epic #666 adds **a single, narrowly scoped** org-unit capability, **without**
softening the independence from REQ-BANK-008: `BankSecurityService` and the
ledger stay 100 % OrgUnit-blind. The entire OrgUnit logic lives in exactly
one seam deliberately **not** named with `Bank`, `OrgUnitBankAccessService`
(ADR-0020), which is the only one allowed to connect the org-unit scope services and the bank
(ArchUnit-pinned). This surface lies at `/api/v1/bank/org-units/**`, beside the
bank-employee one, and needs **no** bank role. „Off./Lead" =
officer of one's own Staffel or lead of one's own Spezialkommando (oversight scope
`currentOversightScope()`); a plain member still sees nothing.

> **Note:** This table shows the **baseline from Epic #666** (officer/lead only).
> Later stages widen the **Member** column: through configurable visibility
> (REQ-BANK-035, §3.11.2) and the rule *request eligibility = view eligibility*
> (REQ-BANK-039, §3.11.3) it is **no longer generally ❌** — a KRT Member made
> visible via approval may view the balance **and** submit requests.

| Function (gate) | Member | Off./Lead | Bank Empl. | Bank Mgmt. | Admin |
|:---|:---:|:---:|:---:|:---:|:---:|
| View **only the balance** of one's own OrgUnit account (`GET /api/v1/bank/org-units/balances`, oversight scope) | ❌ | ✅ | (✅)* | (✅)* | ✅ |
| View the org-unit accounts one may view, with balance and trend (`GET /api/v1/bank/org-units/accounts/visible`, REQ-BANK-064) | ✅ | ✅ | ✅ | ✅ | ✅ |
| Create a deposit/withdrawal **request** / view one's own requests / withdraw one's own request (`/bank/org-units/requests/**`) | ❌ | ✅ | (✅)* | (✅)* | ✅ |
| **Confirm** a request (books it, records holders) / **reject** it (`/api/v1/bank/requests/**`, `BANK_EMPLOYEE` + account flag) | ❌ | ❌ | ✅ per flag | ✅ | ✅ |

\* Bank Empl./Bank Management reach the officer endpoints only as far as the oversight
scope covers them itself (as bank staff they are not automatically officer/lead) —
their actual bank work runs through the bank area above. A request moves money only
at confirmation; overdraft/holder checks then apply as for a direct booking
(REQ-BANK-023). On creation, Bank Management + the Bank Empl. authorized for the account
are notified via in-app notification (REQ-BANK-026, `ACCOUNT_GRANT` selector); **the account's
responsible holder is also notified — on creation AND on confirmation/rejection** — via the
`ACCOUNT_RESPONSIBLE` selector (REQ-BANK-026/-034), with the deciding/creating actor excluded so a
holder who raised or decided the request is not notified about their own action. A responsible holder without KRT Member and a grantee without the Bank Employee role are not notified (REQ-NOTIF-024, REQ-NOTIF-007). An account with an
open request cannot be closed
(409 `BANK_ACCOUNT_HAS_PENDING_REQUESTS`). The audit log stays admin-only. The page shows
exclusively **active** accounts (REQ-BANK-028).

The staff queue (`/bank/requests`) shows the **confirm** action only on rows the caller may confirm
by that rule — the queue API marks each row `callerMayConfirm` with the confirm endpoint's own
capability check (`can_deposit` / `can_withdraw` / `can_transfer` on the account, management
unrestricted). A Bank Empl. without the matching flag sees „wartet auf berechtigte Bankmitarbeiter"
and can still **reject**, which needs only visibility of the account (REQ-BANK-023, 2026-10-04).

#### 3.11.2 Account responsibility, visibility, target & read-only detail (REQ-BANK-034..038)

Building on 3.11.1 and still solely via the seam `OrgUnitBankAccessService`
(the bank stays OrgUnit-blind, ADR-0011/0043, both ArchUnit pins green). The
org-unit bank page is now reachable for **every KRT Member**; the seam
decides per account what is visible.

- **Responsible holder (derived, REQ-BANK-034):** Staffel account → Staffelleiter,
  SK account → SK-Leiter, Bereich account → Bereichsleiter, OL/KRT account (`CARTEL`) → all
  OL members, Kartellbank account (`CARTEL_BANK`) → Bereichsleiter of the Profit Bereich;
  Sonderkonto: none. Derived from the role, not assigned.
- **Configure visibility (REQ-BANK-035):** the responsible holder additionally grants
  sub-roles (each individually), all members or individual users. Sonderkonten:
  all members / individual users (no role buckets) — configured by **OL members
  or Bank Management**.
- **Fixed visibility (REQ-BANK-037):** `CARTEL`/KRT account always for **all KRT Members**;
  `CARTEL_BANK` only the responsible holder + bank staff; Sonderkonten automatically for
  bank staff **+ all OL members + all Bereichsleiter** (Bereichskoordinatoren/-operatoren
  and officers **no longer** — tightening of REQ-BANK-028).
- **Balance target (REQ-BANK-036):** set by the responsible holder **and** access-authorized
  Bank Empl. (for Sonderkonten only bank staff).
- **Read-only detail + account statement (REQ-BANK-038):** whoever may view an account opens the
  read-only detail view **with history** and can retrieve an **account statement** — no
  deposit/withdrawal/Umbuchung; only the **holder column** (aUEC-custody Halter) **is redacted** (in
  the table and the PDF). The deposit/withdrawal counterparty (Einzahler/Empfänger) and a transfer's
  counter-account are **shown** in the **Quell-/Zielkonto** column (REQ-BANK-044, owner decision
  2026-07); the Begründung + Notiz appear in an expandable per-booking sub-row. Bank staff
  additionally keep the holder column.

| Function (gate) | Member (if granted) | Responsible | Bank Empl. (access) | Admin |
|:---|:---:|:---:|:---:|:---:|
| View balance + read-only detail + account statement (`/api/v1/bank/org-units/accounts/{id}`, holders redacted) | ✅ (as far as visible) | ✅ | ✅ (bank page) | ✅‡ |
| Configure visibility (`/api/v1/bank/org-units/accounts/{id}/visibility/**`) | ❌ | ✅ | ❌ † | ✅‡ |
| Set/remove balance target (`PUT …/balance-target`, org-unit or `/api/v1/bank/accounts/{id}/balance-target`) | ❌ | ✅ | ✅ (access) | ✅‡ |

† Configuring **Sonderkonto** visibility is restricted to **OL members or Bank Management**
(REQ-BANK-035/-037, `canConfigureVisibility`) — **not** a plain Bank Empl. (the column
has no dedicated Bank Mgmt. column); `ORG_UNIT`/`AREA` is configured by the responsible holder,
`CARTEL`/`CARTEL_BANK` are fixed (REQ-BANK-037).
‡ On the org-unit bank an admin views a Staffel, SK or Bereich account and reads and changes its
settings (balance target, view grants, approval limits) within the active context (REQ-ORG-032):
without a selected unit every such account, with one only that unit's own account.

#### 3.11.3 Requesting for all view-eligible users, transfer requests, approval limits & unrestricted deposits (REQ-BANK-039..042)

Building on 3.11.1/3.11.2, still solely via the seam `OrgUnitBankAccessService` (the bank stays OrgUnit-blind, ADR-0045, both ArchUnit pins green):

- **Request eligibility = view eligibility (REQ-BANK-039), for withdrawals/transfers:** whoever may **view** a requestable account (`ORG_UNIT` / `AREA` / `CARTEL`, active only) may submit a withdrawal/transfer request on it — no longer only the leadership ranks from 3.11.1. A member made visible via approval (REQ-BANK-035) (sub-rank, all members, individual user) can therefore likewise request. `SPECIAL` / `CARTEL_BANK` never receive withdrawals/transfers. (Deposits are unrestricted — see REQ-BANK-042 below.)
- **Transfer requests (REQ-BANK-040):** in addition to deposit/withdrawal, a `TRANSFER` from the (visible) source account to **any active account** as target can be requested. The bank employee books it on confirmation as a real `TRANSFER` (recording source/target holders, in-game fee REQ-BANK-033); requires `can_transfer` on the **source** — a grant on the target is not required.
- **Approval limits per account/level + two-stage approval (REQ-BANK-041), for withdrawals/transfers:** per level (Squadron/Bereich sub-ranks, all members, individual user) a limit (>= 0 aUEC) may apply, up to which one may request without approval; a **missing limit = approval required** (approval is the safe default — the former "missing = unlimited" is retired). **The account's responsible holder is exempt outright** (REQ-BANK-034, ADR-0123): Staffelleiter / SK-Leiter (`ORG_UNIT`), Bereichsleiter (`AREA`) and any OL member (`CARTEL`) dispose freely over the account they are responsible for — no limit binds them and the KRT amount ladder (REQ-BANK-047) is bypassed, so they never counter-sign their own request. Their request is still confirmed and booked by a bank employee as usual; only the extra approval falls away. Above the limit the request is marked `requires_owner_approval`: (1) the **responsible holder** grants the approval in the „Anträge an unsere Konten" tab („Fremde Anträge" until 2026-10-03; audited `BOOKING_REQUEST_OWNER_APPROVAL_GRANTED/REVOKED`), (2) the **bank employee** confirms only after the mandatory checkbox „Freigabe durch Kontoverantwortlichen erfolgt" (`BOOKING_REQUEST_OWNER_APPROVAL_CONFIRMED`; without the checkbox 409 `BANK_OWNER_APPROVAL_REQUIRED`). Configuring limits is allowed for the **responsible holder, Bank Management and Admin** — never a plain Bank Empl. — and only on the **org-unit bank** settings surface (the „Ziel & Sichtbarkeit" tab of the account detail, „Verantwortung & Sichtbarkeit" until 2026-10-03); the Bank account-detail page (`/bank/accounts/{id}`) shows limits **read-only for everyone** — a plain **Bank Empl.** included (they book against these ceilings), and Bank Management and Admin alike; there is no management-only gate on that box and it renders as its own always-visible tile between the KPI tiles and the tab bar (Konto-Info is a tab since 2026-10-03). They are read-visible in the account details for all view-eligible users (audited `APPROVAL_LIMIT_SET/CLEARED`). Deposits are never approval-limited (REQ-BANK-042).
- **Unrestricted deposits (REQ-BANK-042):** a **deposit** request is exempt from both the view-eligibility gate and the approval limits above — **any authenticated user** may request a deposit against **any active account** (every type incl. `SPECIAL` / `CARTEL_BANK`, even one they cannot view), and it is never marked `requires_owner_approval`. The bank employee confirms it on in-game receipt as usual; only the account-active guard remains (`BANK_ACCOUNT_CLOSED`).
- **Split deposit across squadron accounts (REQ-BANK-043):** a **deposit** — direct booking (Bank Empl.) or request (any user) — may optionally distribute a whole-percent (1–100) of the gross evenly across all active squadron accounts, crediting the named account the remainder. No extra capability is required: a direct split deposit still needs only `BANK_EMPLOYEE` + `can_deposit` on the **named** account (crediting the squadron accounts adds money only, like the unrestricted request), and the request variant follows REQ-BANK-042. DEPOSIT-only; the split never makes a deposit approval-limited. Audited once as `DEPOSIT_SPLIT_BOOKED`.

| Function (gate) | Member (if visible) | Responsible | Bank Empl. | Bank Mgmt. | Admin |
|:---|:---:|:---:|:---:|:---:|:---:|
| Submit a **deposit** request on **any active account** (`createBookingRequest`, REQ-BANK-042 — any authenticated user, no limit) | ✅ (any) | ✅ | ✅ | ✅ | ✅ |
| Submit a **withdrawal / transfer** request on a **visible** requestable account (`OrgUnitBankRequestService#createBookingRequest`, `OrgUnitBankAccessService#canView`) | ✅ | ✅ | (✅)* | (✅)* | ✅ |
| Set/remove approval limits per level (`canConfigureApprovalLimits`) | ❌ | ✅ | ❌ | ✅ | ✅‡ |
| **Approve/revoke** an over-limit request („Anträge an unsere Konten" tab, account in one's own responsibility) | ❌ | ✅ | ❌ | ❌ | ✅ |
| **Reject** an over-limit request with a reason instead of approving it (same tab and right as the approval; the request becomes `REJECTED`) | ❌ | ✅ | ❌ | ❌ | ✅ |
| **Confirm** an over-limit request (mandatory checkbox, otherwise 409 `BANK_OWNER_APPROVAL_REQUIRED`; without an in-app approval the staff note must name the approver, otherwise 400 `BANK_APPROVER_NOTE_REQUIRED`) | ❌ | ❌ | ✅ per flag | ✅ | ✅ |

‡ As in §3.11.2: with a unit selected, an admin sets limits only on that unit's own account; Bank Management's right to the limits does not depend on the selection (REQ-ORG-032).

\* Bank Empl./Bank Management reach the request endpoint only as far as they may view the account themselves (view/oversight scope). The two approval acts lie on **different surfaces of different users**; an out-of-band approval bumps the `@Version` of the request — an open bank queue with an old version runs into 409 `OPTIMISTIC_LOCK` on the next confirmation and recovers via reload (intended behavior, REQ-BANK-041).

**Four-eyes (REQ-BANK-062, ADR-0251):** for every booking request the member who raised it can neither grant its owner approval nor confirm it (409 `BANK_FOUR_EYES_REQUIRED` when the requester otherwise has that right) — a second person decides. This binds bank employees, bank management and every other role; an **Admin** may approve and confirm their own request. The requester may still reject or cancel it, and direct bookings (no request) are unchanged.

#### 3.11.4 KRT-account 3-stage approval ladder & the "Mitglieder des Bereichs" audience (REQ-BANK-047/-048)

- **KRT-account (`CARTEL`) amount ladder (REQ-BANK-047):** the KRT account replaces the per-audience limits of 3.11.3 with an **amount-tiered** approval on withdrawals/transfers leaving it. Two thresholds `T1 ≤ T2` define who approves: **≤ T1** the **bank employee** (self-approve), **T1..T2** the **Bankleitung** (`ROLE_BANK_MANAGEMENT`), **> T2** the **Organisationsleitung** (corrected from the Bereichsleiter Profit by ADR-0109). The thresholds are set **only by the Bankleitung** (`ROLE_BANK_MANAGEMENT`; Admin via hierarchy) in the **new „KRT-Freigaben" tab** of the bank Verwaltung (`PATCH …/approval-tiers`, audited `CARTEL_APPROVAL_TIERS_SET/CLEARED`); the account-detail pages show the ladder read-only to every viewer. The **Bankleitung** and **OL** approve their band's requests in Meine Einheit → Bank → „Anträge an unsere Konten" (each sees only its own band. Unrouted requests stay out of both approval queues. An **Admin** sees all requests and can approve any that require approval), then a bank employee confirms with the same mandatory checkbox as 3.11.3 — the Bankleitung, reaching `BANK_EMPLOYEE` through the role hierarchy, can also confirm/book directly from the bank-staff queue. A plain bank employee's **direct** KRT withdrawal/transfer above `T1` is **not booked**: it is auto-filed as the band-routed approval request and the endpoint answers `202` (the employee is told to notify the Bankleitung), rather than being refused `409 BANK_CARTEL_APPROVAL_REQUIRED` (management/admin uncapped; ADR-0109).

| Function (gate) | Member | Bereichsl. Profit | OL | Bank Empl. | Bank Mgmt. | Admin |
|:---|:---:|:---:|:--:|:---:|:---:|:---:|
| Set/remove the KRT thresholds `T1`/`T2` (`setCartelApprovalTiers`, „KRT-Freigaben" tab) | ❌ | ❌ | ❌ | ❌ | ✅ | ✅ |
| **Approve or reject** a KRT `T1..T2`-band request („Anträge an unsere Konten", `BANK_MANAGEMENT`) | ❌ | ❌ | ❌ | ❌ | ✅ | ✅ |
| **Approve or reject** a KRT `> T2`-band request („Anträge an unsere Konten", `ORGANISATIONSLEITUNG`) | ❌ | ❌ | ✅ | ❌ | ❌ | ✅ |
| **Direct** KRT withdrawal/transfer above `T1` (auto-filed as a request, `202`) | — | — | — | 📝 202 | ✅ | ✅ |

- **"Mitglieder des Bereichs" audience (REQ-BANK-048):** a Bereichskonto (`AREA`) may additionally open its balance/limit to the **whole area cascade** (Bereichsleitung + all child Staffel/SK members) via the new `AREA_MEMBERS` bucket — alongside the existing Bereich sub-ranks, all-Bereichsleitung (`ALL_MEMBERS`) and individual users. Only the responsible holder / Bank Management / Admin configure it.
- **"Alle Mitglieder" = the owning org unit, for limits (REQ-BANK-047):** the `ALL_MEMBERS` limit tier now applies **only to actual members of the account's owning org unit** (Staffel→Staffelmitglieder, SK→SK, Bereichskonto→Bereichsleitung, KRT→OL); an outsider who only holds an individual view grant is not covered and needs their own `USER` limit, else approval is required. The KRT account's all-member **visibility** (every Kartellmitglied, REQ-BANK-037) is unchanged. Since the REQ-BANK-035 amendment the **visibility** bucket's label follows the same rule as the limit tier: „Alle Mitglieder der Org-Einheit" on `ORG_UNIT`/`AREA` accounts, and the org-wide „Alle Mitglieder" only on a `SPECIAL` Sonderkonto, where the bucket really does admit every KRT member. Labels only — no audience or gate changes.

### 3.12 Materialbörse (material-exchange trade board, REQ-MARKET-\*)

The Materialbörse (`/materialboerse`, Flotte & Logistik) is an **org-wide, member-only** trade board.
It carries two offer kinds: a **material offer** over a Lager row and a **item offer** for a
craftable item (one an active blueprint produces), where the member states the quantity (#1185,
REQ-MARKET-012). The whole board — reads and writes — is class-gated on `hasRole('KRT_MEMBER')`
(`MaterialExchangeController`, `MaterialRequestController`, `MaterialboersePageController`). The role
hierarchy does **not** imply `KRT_MEMBER` from `ADMIN`, and officer reach requires it, so the Officer and Admin columns
below hold for an account that holds the `KRT Member` role as well, which is the operational
norm; an account without it gets `403`. Within that gate every write is **owner-scoped** in
`MaterialExchangeService` (not by role). Interessenten
names are disclosed only to the offer's owner; every other viewer sees only the count. The item's
location is never exposed to the board (REQ-MARKET-004/006). The board also carries **requests
(Gesuche)** — the inverse listing, where a member posts what they *want* (material or craftable item,
optional min quality, desired quantity) and others signal "Ich kann liefern"; the supplier names stay
owner-only exactly like the interessenten of an offer (REQ-MARKET-015…020).

| Action | Member | Log. | MM | Officer | Admin |
|:---|:---|:---|:---|:---|:---|
| View board / offer & request detail (`hasRole('KRT_MEMBER')`) | ✅ | ✅ | ✅ | ✅ | ✅ |
| Release own Lager row / edit own remark / deactivate own offer (owner-only) | ✅¹ | ✅¹ | ✅¹ | ✅¹ | ✅¹ |
| List a craftable item with a stated quantity (own offer) | ✅ | ✅ | ✅ | ✅ | ✅ |
| Register / withdraw interest in a foreign offer | ✅ | ✅ | ✅ | ✅ | ✅ |
| Post own request / edit / deactivate own request (owner-only) | ✅¹ | ✅¹ | ✅¹ | ✅¹ | ✅¹ |
| Signal / withdraw "Ich kann liefern" on a foreign request | ✅ | ✅ | ✅ | ✅ | ✅ |
| See interessenten (offer) / supplier (request) names | owner only | owner only | owner only | owner only | owner only |

¹ Only for the caller's **own** offers / requests / own Lager items (enforced in the service, not by
role). Every Materialbörse mutation — offers and requests — is audited under `AuditDomain.MARKET` (see
[`docs/specs/audit.md`](docs/specs/audit.md)).

### 3.13 Bedarf & Spenden (supply, REQ-SUP-\*)

The supply surface (`/supply/...`, group „Beschaffung") is off until an admin sets `supply.enabled`
on `/admin/supply`; while it is off every endpoint except the state read and the admin endpoints
answers `404`. Every controller is class-gated on `hasRole('KRT_MEMBER')`; the admin controller on
`hasRole('ADMIN')`. Within that gate the unit-scoped writes are role-scoped in `SupplyAccessPolicy`
(`canManageUnit`: the lead or a Logistician of the unit, or an admin, inside the active context,
REQ-ORG-032), not tenant-scoped — a need is visible to every member. The purchase fields of a need
(maximum unit price, purchased amount, UEX
reference price) are returned only to the raising unit's managers, the governing leadership and a
trade delegate; the linked job order and its id (REQ-SUP-023) only to the raising unit's managers.

| Action | Member | Log. / Lead of the unit | Governing leadership | Admin |
|:---|:---|:---|:---|:---|
| See the `OPEN` needs | ✅ | ✅ | ✅ | ✅ |
| See every state of a unit's needs | — | ✅ (own unit) | ✅ | ✅ |
| See a need's purchase fields | — | ✅ (own unit) | ✅ | ✅ |
| Raise / edit / pause / resume / withdraw a need | — | ✅ (unit may raise) | — | ✅ (unit may raise) |
| Pledge a donation (optionally from an own Lager row), withdraw an own pledge | ✅ | ✅ | ✅ | ✅ ² |
| Receive / decline a pledge, record a received donation | — | ✅ (receiving unit) | — | ✅ |
| See a unit's donations | — | ✅ (own unit) | ✅ | ✅ |
| See a donation's donor | donor | ✅ (receiving unit) | ✅ | ✅ |
| Monthly statistics | own totals | ✅ (own unit) | ✅ (all, per donor) | ✅ |
| Switch the surface on, mark units as raising / receiving | — | — | — | ✅ |

² An admin may withdraw any unreceived pledge. „Governing leadership" is the Bereichsleiter of the
governing Bereich (`supply.governing_area_id`), the Organisationsleitung and an admin. Every supply
mutation is audited under `AuditDomain.SUPPLY`.
The unit columns follow the selected unit (REQ-ORG-032): with a unit selected, a lead or
Logistician and an admin manage only that unit — its needs, incoming donations, the need form's
job-order options and every manage flag —, without one a lead or Logistician all of their units and
an admin every unit. The admin page `/admin/supply` stays an administration tool that lists and
changes the setting of every unit; only the manage flag of its unit list and of its update answer
follows the selection (REQ-SUP-002). The tabs „Eingehende Spenden" and „Statistik" do not follow
it: they count the units a lead or Logistician manages in any context, every unit for an admin
(ADR-0329), so a manager who selects a unit they do not manage keeps both tabs, whose pages then
list only what the selection covers (REQ-SUP-003).

### 3.14 Ankauf (purchasing, REQ-PUR-\*)

The purchasing surface (`/purchasing/...`, group „Beschaffung") is off until an admin sets
`purchasing.enabled` on `/admin/purchasing`; while it is off every endpoint except the state read and the
admin endpoints answers `404`. Every controller is class-gated on `hasRole('KRT_MEMBER')`; the admin
controller on `hasRole('ADMIN')`. Within that gate `PurchasingAccessPolicy` decides (ADR-0255): the
**Handelsbeauftragter (HB)** is not a Keycloak role but an in-app appointment — active while not revoked
and not past its end date — made by the governing leadership. Deals are not tenant scoped; a deal is read
by its own HB (also after the appointment ended), the governing leadership, bank staff, and the lead and
Logisticians of the raising unit. Partner notes are returned to HBs and the governing leadership only.

| Action | Member | HB (active) | Former HB | Log. / Lead of raising unit | Governing leadership | Bank staff | Admin |
|:---|:---|:---|:---|:---|:---|:---|:---|
| Create / edit a deal, request money, record a delivery | — | ✅ (own) | — | — | — | — | — |
| Close the delivery, record the settlement | — | ✅ (own) | ✅ (own) | — | — | — | — |
| Cancel a deal before any money was confirmed | — | ✅ (own) | ✅ (own) | — | ✅ | — | ✅ |
| Accept / reject a delivery (never one's own) | — | — | — | ✅ (own unit) | ✅ | — | ✅ |
| Read a deal | — | ✅ (own) | ✅ (own) | ✅ (own unit) | ✅ | ✅ | ✅ |
| Read the partner notes of a deal | — | ✅ | ✅ (own) | — | ✅ | — | ✅ |
| Create / edit / block / unblock a partner | — | ✅ | — | — | ✅ | — | ✅ |
| Erase an individual partner | — | — | — | — | ✅ | — | ✅ |
| Appoint / revoke an HB, set a personal limit | — | — | — | — | ✅ | — | ✅ |
| Pause / resume purchasing | — | — | — | ✅ (lead, own unit) | ✅ (also global) | — | ✅ |
| Read the report, CSV and forum text | — | ✅ | — | ✅ (own unit) | ✅ | ✅ | ✅ |
| Switch the surface on, set the funding account, limits, risk classes | — | — | — | — | — | — | ✅ |

„Governing leadership" is a Bereichsleiter or Bereichskoordinator of a governing Bereich (the set in
`purchasing_setting_governing_area`, the Bereich Profit by default; a Bereichsoperator does not govern), the
Organisationsleitung and an admin. Every purchasing mutation is audited under `AuditDomain.PURCHASING`;
the money itself moves only through bank requests, which obey the four-eyes rule (REQ-BANK-062): the HB is the
requester and can neither grant nor confirm a tranche.
The raising unit's column follows the selected unit (REQ-ORG-032, REQ-PUR-021): with a unit
selected, its lead and Logisticians read its deals and decide its deliveries, and its lead pauses
it, only there. Whether they read the report does not: `canReadReport` counts the managers of
every unit, so the „Bericht" tab stays offered under any selection, and the report lists the deals
of the selection (ADR-0329, REQ-PUR-023).

### 3.15 Handelsrouten (trade routes, REQ-TRADE-\*)

Everyone with access to the planner can set a per-ship limit on distinct commodities aboard
at the same time (REQ-TRADE-201). This request setting requires no additional role.

The catalogue's 30-day history of public market observations (REQ-DATA-030) has no application
read or write permission. Only the scheduled price and range jobs maintain it. No member's
flight, price submission or identity enters it.

> **Implemented** ([`trade-routes.md`](docs/specs/trade-routes.md), REQ-TRADE-165…168): the switch with
> its state read, the data jobs, the pages `/trade-routes`, `/trade-routes/routes`,
> `/trade-routes/unit/{id}` and `/trade-routes/code/{code}` with route jobs, the own stop overheads,
> saved routes, shares, unit routes, the routes of missions with their tab and the operation's list, the
> stop ratings, and personal and mission flights with their full-screen view, the bar on every page and
> the tab „Meine Flüge". The authorization golden (`authorization-matrix.txt`, REQ-SEC-074) pins the
> expression of every endpoint.

The route tool (`/trade-routes/...`, group „Handel", and the exchange family
`/exchange/v1/trade-routes/**`) is off until an admin sets `traderoutes.enabled` on
`/admin/trade-routes`; while it is off every endpoint except the state read and the admin endpoints
answers `404 TRADE_ROUTES_DISABLED`. Every surface is gated `hasAnyRole('KRT_MEMBER','ADMIN')`, the gate
of the profit calculation, so an account with bank roles only has no access; there is no role of its
own. Unit routes, mission routes and mission flights narrow that gate as below. A route holds no member
data and stop ratings are anonymous to everyone, admins included.
The in-app loading advice is part of the stop details for anyone who may read that route.
It identifies ships by their position in the convoy and grants no access to the hangar.

| Action | Member | Unit member | Officer / MM of the unit | Mission reader | Mission manager | Fleet crew | Admin |
|:---|:---|:---|:---|:---|:---|:---|:---|
| Read whether the tool is switched on | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ |
| Read visible hangar ships and their stored loadouts in the planner (REQ-TRADE-017) | ✅ (own) | ✅ (own) | ✅ (own) | ✅ (own) | ✅ (own) | ✅ (own) | ✅ (own) |
| Compute and edit routes, compare forecast demand and build stop by stop (route jobs) | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ |
| Read and set own stop overheads and convoy surcharges | ✅ (own) | ✅ (own) | ✅ (own) | ✅ (own) | ✅ (own) | ✅ (own) | ✅ (own) |
| Save, rename, update and delete own saved routes | ✅ (own) | ✅ (own) | ✅ (own) | ✅ (own) | ✅ (own) | ✅ (own) | ✅ (own) |
| Share a route, list and revoke own shares | ✅ (own) | ✅ (own) | ✅ (own) | ✅ (own) | ✅ (own) | ✅ (own) | ✅ (own) |
| Open a share code (lookup budget) | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ |
| Read a unit's route list | — | ✅ (own unit) | ✅ | — | — | — | ✅ ¹ |
| Save into a unit's list, edit and delete own entries | — | ✅ | ✅ | — | — | — | ✅ ¹ |
| Edit and delete every entry of a unit's list | — | — | ✅ | — | — | — | ✅ ¹ |
| Read a mission's routes, watch a mission flight (`canSeeMission`) | — | — | — | ✅ | ✅ | ✅ | ✅ ¹ |
| Read the routes of an operation's missions (`canSeeOperation`, and `canSeeMission` per mission) | — | — | — | ✅ | ✅ | ✅ | ✅ ¹ |
| Add, edit, reorder, remove mission routes, set the fleet, adopt a plan (`canSeeMission` and `canManageMission`) | — | — | — | — | ✅ | — | ✅ ¹ |
| Fly and edit a mission flight | — | — | — | — | ✅ | ✅ | ✅ ¹ |
| Abandon a mission flight, write it back into the mission route | — | — | — | — | ✅ | — | ✅ ¹ |
| Fly a personal flight, read and delete own flight history | ✅ (own) | ✅ (own) | ✅ (own) | ✅ (own) | ✅ (own) | ✅ (own) | ✅ (own) |
| Report a stop rating, list and delete own reports | ✅ (own) | ✅ (own) | ✅ (own) | ✅ (own) | ✅ (own) | ✅ (own) | ✅ (own) |
| Reset every report of one object on one scale | — | — | — | — | — | — | ✅ |
| Switch the tool on, see the data jobs | — | — | — | — | — | — | ✅ |

¹ As every admin right, within the active context (REQ-ORG-032). The leadership above a unit reads its
route list by the downward cascade (REQ-TRADE-094). „Fleet crew" is a responsible user or
crew member of a mission unit in the route fleet (REQ-TRADE-137). While a mission is completed or
cancelled, nobody adds a route, sets the fleet or adopts a plan, admins included (REQ-TRADE-197).
Saved, shared and unit routes, the switch, the rating reset and the cleanup are audited under
`AuditDomain.TRADE_ROUTE`, mission routes and mission flights under `AuditDomain.MISSION`; route jobs,
single rating reports, personal flights and anonymous contributions to the shared price range
are documented exceptions (REQ-TRADE-170…175). The exception for price contributions covers only
the shared range. Mission flight ticks, including prices, and flight completion remain audited.

### 3.16 Sternenkarte (starmap, REQ-MAP-\*)

> **Approved scope, disabled pending acceptance** ([ADR-0531](docs/adr/0531-private-starmap-media.md),
> REQ-MAP-037). Only admins may import, preview, activate, replace, roll back, remove or revoke
> a surface pack. A signed-in member may view active 3D detail for visible bodies only. Unit
> membership adds no rights. Connected applications and anonymous visitors have no access.

> **Implemented** ([`starmap.md`](docs/specs/starmap.md), REQ-MAP-007, REQ-MAP-020, REQ-MAP-035):
> opening `/starmap`, reading the map objects, details, trade, shops and stock
> (`/starmap/overview`, `/starmap/shown`, `/starmap/systems/{id}`, `/starmap/objects`,
> `/starmap/places/**`, `/starmap/matches/{stock,commodity,item}`, `GET /api/v1/starmap/**`,
> `isAuthenticated()`, the stock scoped by each source's page), searching, filtering, measuring
> (`/starmap/measurements/**`, `/api/v1/starmap/measurements/**`, `isAuthenticated()`, with the
> caller's own ships and the offered ship types), and `/admin/starmap`.

| Action | Any signed-in member | Unit member | Admin |
|:---|:---|:---|:---|
| Open `/starmap`, read map objects, details, trade and shops, search, filter by kind, equipment, commodity or item | ✅ | ✅ | ✅ |
| Measure distance and flight time | ✅ | ✅ | ✅ |
| See own stock, own ships and own refinery orders at a place | ✅ (own) | ✅ (own) | ✅ (own) |
| See the unit's stock and refinery orders at a place, without owner names | — | ✅ ¹ | ✅ ¹ |
| See ships of other members on the map | — | — | — |
| Set the visibility, links, storage places and surface types (`/admin/starmap`) | — | — | ✅ ² |

For private surface delivery, the [planned boundary](docs/adr/0532-bind-surface-revisions-per-system.md)
binds a candidate to its initiating administrator and session. A second administrator cannot
take over the upload or preview. Current object visibility is checked per channel read.

¹ In the active unit, or without one in the caller's whole reach (REQ-ORG-032), as the unit's own pages
show it. ² Also the `Catalogue Curator`, as today (REQ-SEC-095).

### 3.17 Loadouts of hangar ships (REQ-LOADOUT-\*, REQ-LCALC-\*)

> **In progress** ([`hangar-loadouts.md`](docs/specs/hangar-loadouts.md),
> [`loadout-calculator.md`](docs/specs/loadout-calculator.md)). Built: the owner creates, reads, equips,
> copies, renames, links, activates, calculates and deletes the loadouts of an own ship, moves its parts between slots and writes private notes on them
> (`/api/v1/loadouts/**`, the page `/hangar/ships/{shipId}/loadouts`, `isAuthenticated()`,
> the caller from the token); another member's ship or loadout answers `404`. The owner shares an own
> loadout by code and ends the share (`/api/v1/loadouts/{loadoutId}/share`, `isAuthenticated()`), and an
> admin lists, sets and lifts sharing bans (`/api/v1/loadouts/sharing-bans`, `ADMIN`). Every signed-in member with the code reads a shared loadout
> and takes it over onto an own ship of the same type (`/api/v1/loadouts/shared`, the page `/loadouts/code/{code}`, `isAuthenticated()`);
> only an admin reads the owner there. The same member may report it
> (`/api/v1/loadouts/shared/reports`, `isAuthenticated()`); an admin lists and closes the reports and ends
> any share (`/api/v1/loadouts/reported-shares`, `ADMIN`). An admin reads the loadouts of a member without
> anything about notes and deletes one (`/api/v1/loadouts/members/{memberId}/**`, in the member hangar, `ADMIN`). Officer reach in a ship's unit reads its active loadout
> without name, link, acquisition and notes (`/api/v1/loadouts/unit-ships/**`, `HANGAR_READ`, `HANGAR_WRITE` or `ADMIN`).
> Managers and registered participants of an open mission read the loadouts of its assigned ships in the same way
> (`/api/v1/loadouts/missions/{missionId}/**`, `isAuthenticated()`, `404` for everyone else). The owner reports a wrong value of an own loadout
> (`/api/v1/loadouts/{loadoutId}/value-reports`, `isAuthenticated()`), and an admin lists and closes these
> reports (`/api/v1/loadouts/reported-values`, `ADMIN`), both on the page `/admin/loadout-reports`. The owner of a ship on a mission's roster chooses its loadout for the
> mission (`/api/v1/missions/{missionId}/units/{unitId}/loadout`, `isAuthenticated()`); a unit without a ship
> of the caller answers `404`, for managers and admins as well. Every signed-in member looks
> up a share code (`/api/v1/share-codes/lookup`, `isAuthenticated()`, 30 a minute per member,
> REQ-TRADE-090). The other rows are the
> target the implementing slices pin in the authorization golden (`authorization-matrix.txt`,
> REQ-SEC-074).

There is no role of its own. „Mission circle" is a manager or registered participant of a mission the ship
is assigned to, until the mission ends; „Officer reach" is REQ-SEC-015 in the ship's owning unit.

| Action | Owner | Other member | Mission circle | Officer reach | Admin |
|:---|:---:|:---:|:---:|:---:|:---:|
| Create, edit, copy and activate a loadout | ✅ | — | — | — | — |
| Delete a loadout | ✅ | — | — | — | ✅ (the member is told) |
| Read and write private notes | ✅ | — | — | — | — |
| Read a ship's loadouts | ✅ (all, every field) | — | ✅ (the chosen or active one, REQ-LOADOUT-034) | ✅ (the active one, REQ-LOADOUT-034) | ✅ (all, without notes) |
| Choose the loadout of an own ship for a mission | ✅ | — | — | — | — |
| Share a loadout | ✅ (unless banned) | — | — | — | — |
| End a share | ✅ | — | — | — | ✅ (the member is told) |
| Open a share code (lookup budget), take a loadout over, report it | ✅ | ✅ | ✅ | ✅ | ✅ |
| Report a wrong value, in the editor of an own loadout | ✅ | — | — | — | — |
| Read and close reports (page „Loadout-Meldungen") | — | — | — | — | ✅ |
| Set and lift a sharing ban, for routes as well | — | — | — | — | ✅ (the member is told) |

An admin's rights over their own loadouts are the owner's. A connected application acts for the owner with
the scopes `exchange.loadouts.read`, `.write`, `.notes` and `.share`
([`loadouts-exchange.md`](docs/specs/loadouts-exchange.md), REQ-LXCH-002). One with
`exchange.traderoutes.plan` alone opens a share code too and learns its kind only (REQ-LXCH-009). Writes are
audited under
`AuditDomain.LOADOUT`, the choice for a mission under `AuditDomain.MISSION`; notes, making a report and
reads are documented exceptions (REQ-LOADOUT-045, REQ-LOADOUT-046).

---

## 4. Multi-OrgUnit visibility (scoping)

Read and write paths are filtered through
[`RequestScopeResolver`](backend/src/main/java/de/greluc/krt/profit/basetool/backend/scope/api/RequestScopeResolver.java)
and [`AccessGateService`](backend/src/main/java/de/greluc/krt/profit/basetool/backend/scope/api/AccessGateService.java), with create-time stamping in
`OrgUnitStampingService`, covering every org-unit kind. Baseline rule: non-admins view the union
of their memberships (widened by the leadership cascade of §4.1); admins without an active pin view
everything, with a pin the same restrictive view as a Member. Only a pin the caller may select
counts; any other is no pin (REQ-ORG-032). Creation without a pick stamps a mission or operation on
the pin, else on the creator's only stampable unit, and a personal row on the pin only when it is
one of its owner's stampable units, else on the owner's only one — the stampable units being the
direct memberships on active units of a `KRT Member` (REQ-ORG-004). These units also govern
personal hangar and Lager reassignments and named unit targets for connected applications.
Lager rebooking and refinery storage offer the receiver's stampable units, with the eligible
active unit or sole option preselected.

- **Strictly staffel-scoped** (no cross-Staffel): `Ship`, `InventoryItem`
  (inventory view), `RefineryOrder` — lists filter on
  `owning_org_unit_id`, detail/write endpoints gate on
  `canSee*`/`canEdit*`. Personal rows with no org unit at all
  (`owning_org_unit_id = NULL`, V132 — e.g. the ship of a user without
  Staffel/SK) are **owner-only**: visible/editable only to the owner
  themselves and to admins without an active pin (`canAccessOwnerlessPersonalRow`). **Owner escape
  (REQ-ORG-011):** the per-user owner (`ship.owner` / `inventory_item.user` /
  `refinery_order.owner`) may **always** view/edit their row, regardless of
  the `owning_org_unit_id` stamp — `isCurrentUserOwner` takes effect before the
  scope check in all six `canSee*/canEdit*` gates. A non-owner stays strictly
  scoped; the shared list views remain unchanged.
- **Cross-Staffel with public escape**: `Mission` — visible to other OrgUnits
  exactly when `is_internal = false`; editable only by the owning
  OrgUnit + admins within the active context (§3.5 ⁹). Ownerless Bereichsleitung missions (V144)
  follow REQ-ORG-009 (see the box in §3.5).
- **Staffel-scoped with two escapes**: `Operation` — no public escape, but
  (a) **ownerless Bereichsleitung operations** (V145) are visible to all
  members-or-above and (b) **participants** of the linked
  missions view the operation across Staffeln (#500; details in the box in §3.6).
- **Profit-wide read, unit-scoped writes**: `JobOrder` (+ `JobOrderMaterial` /
  `JobOrderHandover` / `MaterialClaim` and the Staffel participations). A job order carries
  `responsible_org_unit_id` (the **processing** unit — the active Profit Bereich or one of its
  active Staffeln/SKs, changeable only via `PATCH /{id}/responsible-org-unit`; an order whose unit
  drops out of that hierarchy is read-only until transferred, REQ-ORDERS-055) and
  `requesting_org_unit_id` (the **customer**, which need not belong to Profit). Every member of the
  active Profit Bereich and its active Staffeln/SKs reads every order, as do the requesting,
  responsible and supporting units, their leadership, personal editors and admins
  (REQ-ORDERS-052). Writes need the current writer grant (Logistician or leadership) of the
  responsible or the requesting unit, depending on the action (REQ-ORDERS-053). Any eligible Staffel
  other than the responsible one may support any active order and keep its own promises there —
  material promises on every MATERIAL and ITEM order, whichever unit is responsible
  (REQ-ORDERS-051).
- **Oversight overview** (no aggregate of its own): the blueprint availability
  (`/blueprint-overview`) aggregates the per-user `personal_blueprint` rows across
  the members of the org units the caller **oversees** — the units of their leadership seats,
  not every Staffel they belong to: SK-Leads their SK(s), a Staffel rank its Staffel, a
  Bereichsleitung its Bereich and
  everything below it, an OL member every unit, admins all of them or the pinned one
  (`RequestScopeResolver.currentOversightScope()`, narrower than the
  membership union of the normal lists). Members who opted into global blueprint sharing are also included (REQ-INV-018). Owners are delivered only as a
  display name, never as sub/email. The category filter selects families within this scope.
  The same filter in personal inventory covers only the caller's own blueprints.

### 4.1 Bereichsleitung & Organisationsleitung — cascading responsibility (epic #692)

> **Status:** implemented — epic #692, phases 3–6 shipped (cascade #708, Bereich/OL ownership #709,
> picker + organigram #710, bank access #711); phase 7 (#700) is the security/regression gate
> (cumulative security review with no finding, ArchUnit hardening, spec reconciliation, visibility-matrix e2e).
> Binding specification: [REQ-ORG-014..019](docs/specs/org-unit-tenancy.md),
> [REQ-SEC-015](docs/specs/security-and-access.md), [REQ-BANK-027](docs/specs/bank.md), ADR-0025..0028.

Above Staffeln and Spezialkommandos come two new levels: the **Bereich** (e.g. Profit, Sub-Radar,
Raumüberlegenheit) and the **Organisationsleitung (OL)** at the very top. Responsibility **cascades**
analogously to Admin > officer reach > `LOGISTICIAN`/`MISSION_MANAGER`:

- **Bereichsleitung** (`MembershipRole` `BEREICHSLEITER` / `BEREICHSKOORDINATOR` / `BEREICHSOPERATOR`;
  the old boolean flags were removed with V187, ADR-0042) has **officer-equivalent** responsibility
  over **all Staffeln + SKs of their Bereich** and over their own Bereich data.
- **OL** (`MembershipRole` `OL_MEMBER`) has the same responsibility over **everything**.
- **No admin rights:** the reach is a concrete `memberOrgUnitIds` union, **never** the
  `adminAllScope` branch. An OL/Bereich principal **never** satisfies `isAdmin()`; all
  `hasRole('ADMIN')` gates (admin area, SK lifecycle, system settings, master data,
  bank admin/audit) stay closed.
- **Bereichsleiter seat:** Each Bereich has at most one Bereichsleiter. Only an admin or a pure OL
  member may appoint a Bereichsleiter, change that person's rank or revoke the seat.
- **Strict separation:** a Bereichsleitung views/edits **only** their own Bereich; **only** the
  OL is cross-Bereich.
- **SK-Leiter stays SK-only:** their Bereichsleitung membership is purely organizational (a seat in the
  organigram), it does **not** extend the rights to the Bereich.
- **Own data + creating on behalf:** Bereich/OL own their own aggregates (inventory, missions,
  operations, job orders, refinery orders) and can create for subordinate units
  (e.g. a job order or refinery order for a Staffel of their Bereich); gated via
  `canEditOrgUnit(target)`, not via adminship (REQ-ORG-016).
- **Selection picker:** Bereichsleitung/OL get an admin-like drill-down picker, but only into
  units **subordinate to them** (Bereichsleitung: Staffeln/SKs of their Bereich; OL: everything).
- **Bank (REQ-BANK-027/-028):** the view cascades (own level account **and** subordinate
  accounts), but deposit/withdrawal **requests** only **on the own level account** (Bereich →
  `AREA` account, OL → `CARTEL`/Kartell account); subordinate accounts are only viewable via the picker.
  On the `/org-unit-bank` page, Bereich/OL (and admins) additionally view the organization-wide
  **Sonderkonten** (`SPECIAL`) — read-only, no request —; officers/SK-Leads do not. The page also shows
  **only active accounts**. The bank stays OrgUnit-blind (logic only in the
  `OrgUnitBankAccessService` seam).
- **Membership rules (REQ-ORG-017):** up to **two** Staffeln (also from different Bereiche)
  and any number of SKs; SK-Leiter, Bereichsleitung and OL belong to **no** Staffel; SK-Leiter
  **always** belong to the Bereichsleitung of the Bereich of their SK; OL members may belong to a Bereich.

---

## 5. Implementation specifics

1. **Database roles, no fallback:** every login runs `UserReconciliationService.syncUser(Jwt)`,
   which keeps the account's names, e-mail and Discord link and writes no role;
   `CustomJwtGrantedAuthoritiesConverter.assembleFor` then builds the authorities from the roles in
   `user_roles`, their permissions and the membership flags/ranks, cached per session for the
   configured TTL (REQ-SEC-056) and evicted for a member whose roles change (REQ-SEC-088). The
   token's `realm_access` claim is ignored. If the sync keeps failing on optimistic locking, the
   authentication is **denied**.
2. **No role:** If the account holds no stored role and no membership mints one, the account is refused with `403 NO_ROLE` (REQ-SEC-053). It used to be
   given the authority-less **Guest** role, which `V239` deleted.
3. **Ranks:** An admin sets the numeric member rank (1–20) freely: any account may hold any rank,
   independent of its roles and leadership seats (REQ-ROLE-007, ADR-0348). The rank grants no
   rights. (This numeric member rank is unrelated to the functional `MembershipRole` of §2.)
4. **Logistician/Mission-Manager flags** are maintained by admins **per Staffel** on the
   member-edit page: the (up to two) Staffel slots, each with their own
   flags, feed into the membership delta `PATCH /api/v1/org-units/members/{id}/memberships`
   and are reconciled in a single transaction (REQ-ORG-017). The old toggle endpoints
   `UserController#patchLogistician` / `#patchMissionManager` and the member-list switches
   were removed. For an SK, the SK-Lead still sets the flags of the other members' rows that hold no lead seat via `canManageMember`.
   The old `app_user` flag columns have not existed since V104.
5. **Phase-4 lockdown:** The entire admin area (master data,
   member management, announcements, UEX, system settings,
   SK/Staffel lifecycle) is `hasRole('ADMIN')`. Officers retain their
   Staffel-internal functions (mission management, hangar write incl.
   `resetAllFittedStatus`, refinery, Logistician via hierarchy, the
   job-order workflow and — as the only carve-out — SK member management **only** as
   SK-Lead).
6. **Architecture guards (ArchUnit, `ArchitectureTest`):** every `@RestController` carries an
   authorisation annotation and every read and write endpoint declares one
   (`everyRestControllerShouldDeclareAtLeastOneAuthorisationAnnotation`,
   `readEndpointsMustDeclareAnAuthorisationAnnotation`,
   `writeEndpointsMustDeclareAnAuthorisationAnnotation`); `permitAll()` appears only on the three
   public endpoints (`permitAllIsDeclaredOnlyOnThePublicEndpoints`); Staffel-scoped services
   must inject a scope-kernel service / `AuthHelperService` and their writes gate on it; peer-readable
   mission endpoints must redact PII; the bank never consults org-unit scope outside the one seam;
   controllers never return JPA entities. A new violation breaks the build (`./gradlew test`).

---

## 6. Screens (frontend)

Every page below the public surface of §1 is behind the frontend's `anyRequest().authenticated()`
and a `@PreAuthorize` on its handler or its class — every handler carries one except the nine of
the public surface (REQ-FE-025, `RouteGateSnapshotTest`, whose committed snapshot lists each route's
gate). The table names the **frontend** gate of each screen and how the
navigation (`kernel/fragments/sidebar.html`) shows it; what the screen then *contains* is decided by the
backend gates of §3. The quick access (`Ctrl`/`⌘` + `K`, REQ-UI-026) reads its pages from that
rendered menu, so it offers exactly the screens the „Navigation“ column grants and nothing more. The member drawer holds nine links in four task groups; the former sibling screens are tabs of them
(REQ-UI-026), shown under the same condition as before. It also adds „Mein Lager“, „Einheitslager“ and the
hangar's „Org-Einheit“ tab for every member, the sync-report tabs for `ADMIN`, and the supply and
purchasing tabs for the members those pages show them to (ADR-0329). Those five tabs („Eingehende Spenden", „Statistik",
„Partner", „Handelsbeauftragte", „Bericht") are offered — in the tab bar, the quick access, the
favourites, the phone slots and the start-page select — only when the capability flag of the
layout read grants them: the incoming donations to the lead or a Logistician of an active unit that
accepts donations (and to `ADMIN`), the statistics to the governing leadership and any unit
manager, the partners to a trade delegate and the governing leadership, the delegates to the
governing leadership, the report to a delegate, the governing leadership, bank staff and any unit
manager (REQ-UI-026), whatever unit is selected (REQ-ORG-032). Its entity search, `GET /quick-access/search` (`isAuthenticated()`, REQ-UI-033), reads the backend read behind each page it opens — missions and operations as their lists show them, materials from the visible catalogue, blueprints from the availability overview, ship types from the unit hangar overview and job orders by number through the order list's scope and the assignee grant (`GET /api/v1/orders/by-number`, `isAuthenticated()`, REQ-ORDERS-048) — so a hit never reveals more than that page. Blueprints are searched, and their prefix offered, only with `canSeeBlueprintOverview`. Its actions follow the same buttons: „Ins Einheitslager
einbuchen“ only for `LOGISTICIAN`, „Administration öffnen“ only for `ADMIN`. Page controllers live under `frontend/.../<domain>/web/`.

| Screen (route) | Frontend gate | Navigation |
|:---|:---|:---|
| Home, Notifications, Profile (`/`, `/notifications`, `/profile`, `/profile/deletion-request`, `/profile/notification-preferences`, `/me/**`) | `isAuthenticated()` (`/` is public, §1) | always |
| Missions, Operations (`/missions/**`, `/operations/**`), mission finance (`/missions/{id}/finance-entries`) | `isAuthenticated()`; mission delete `ADMIN`; operation create/edit/payout `MISSION_MANAGER` grant in the owning unit, delete `ADMIN`; frequency writes `MISSION_MANAGER` (pin-aware flag) | always |
| Hangar, both tabs „Meine Schiffe" · „Org-Einheit" (`/hangar`, `/hangar/squadron`), Lager (`/inventory/**`), Raffinerie (`/refinery-orders/**`) | `isAuthenticated()`; Lager wipe `ADMIN` | always |
| Materialbörse (`/materialboerse`) | `hasRole('KRT_MEMBER')` | `KRT_MEMBER` |
| Aufträge (`/orders/**`, `/orders/material-demand`, item / material collection) | `isAuthenticated()`; current contextual authority for the concrete order, participation, promise, fulfillment or unlink | „Aufträge" with its „Materialbedarf" tab if `canViewOrderWorkspace` (a member of any active org unit, a personal editor or a linked aUEC holder; the scopes Meine · Ich bearbeite · Zu bearbeiten · Alle show only permitted orders, REQ-ORDERS-056); „Meine Aufträge" and „Zugewiesene Aufträge" as quick access with `canViewOwnJobOrders` / `canViewAssignedJobOrders`; „Auftrag anlegen" (quick-access action and page button) only with `canCreateJobOrders` |
| Blueprint-Verfügbarkeit (`/blueprint-overview`) | `isAuthenticated()` (backend `canAccessBlueprintOverview`) | if `canAccessBlueprintOverview` |
| Materialien, Material-Übersicht, Profitberechnung (`/materials/**`, `/materials/profit-calculation`) | `isAuthenticated()`; profit calculation `KRT_MEMBER`/`ADMIN` | always |
| Mein Inventar, Meine Blueprints (`/personal-inventory/**`), Ruf with both tabs „Mein Ruf“ · „Org-Einheit“ (`/reputation/**`) | `isAuthenticated()` | always, „Mein Ruf“ in the personal menu („Persönlich“) of the drawer’s user row; the tab „Org-Einheit“ through quick search |
| Routenplaner, Routen (`/trade-routes`, `/trade-routes/routes`, `/trade-routes/code/{code}`, REQ-TRADE-165) | `KRT_MEMBER`/`ADMIN` while `traderoutes.enabled` is on; off = 404 | with the same gate: „Routenplaner" in the group „Handel", „Routen" through quick search |
| Sternenkarte (`/starmap`, `/starmap/overview`, `/starmap/shown`, `/starmap/systems/{id}`, `/starmap/objects`, `/starmap/places/**`, `/starmap/matches/{stock,commodity,item}`, REQ-MAP-035) | `isAuthenticated()`; read-only, the stock scoped by each source's page (REQ-MAP-020) | always |
| Star-Citizen-Links (`/sc-links`, REQ-UI-025) | `isAuthenticated()`; read-only | always, as a link in the footer |
| Leitung (`/organisation/leitung`) | `@officerSurfaceGate.canOpenLeitung()` (page and every write proxy) | tab „Leitung" of Meine Einheit, if `canOpenLeitung` |
| Meine Einheit → Bank (`/org-unit-bank/**`) | member-or-above | link „Meine Einheit" in the Staffel group for `ADMIN`/`LOGISTICIAN`/`MISSION_MANAGER`/`KRT_MEMBER` |
| Bank-Dashboard, Bankverwaltung, Anträge (`/bank`, `/bank/manage`, `/bank/requests`, `/bank/accounts/{id}`, `/bank/holders/{id}`) | `BANK_EMPLOYEE` | `BANK_EMPLOYEE` |
| Berechtigungen (`/bank/grants`) | `BANK_MANAGEMENT` | `BANK_MANAGEMENT` |
| Mitgliederverwaltung (`/members/**`) and every other `/admin/**` page — Spezialkommandos, Organisationsstruktur, Informationen, Nutzungsbedingungen, Missionsdaten, Material-Aliase, Blueprints, Standard-Blueprints, UEX-Daten, Loaner-Matrix, Bank-Administration, Audit-Logs, Systemeinstellungen, Handelsrouten, Notification rules, Sync-Berichte, Discord-Registrierungen, Löschanträge, Personensuche, Pers. Inventar/Blueprints (Admin), the member tabs (`/admin/members/{id}/…`: Hangar, Home Location, Ruf) | `hasRole('ADMIN')` | `ADMIN`, in the drawer’s administration mode |
| Orte, Materialien, P4K-Import (report and review; the import panels `ADMIN`), P4K-Korrekturen (palette and the P4K import tabs), Sternenkarte verwalten, Shops, Fraktionen, Items (`/admin/locations`, `/admin/materials`, `/admin/p4k-import`, `/admin/p4k-corrections`, `/admin/starmap`, `/admin/shops`, `/admin/factions`, `/admin/items`) | `CAN_CORRECT_CATALOGUE` (`ADMIN` or `CATALOGUE_CORRECT`, REQ-SEC-095) | `ADMIN` or `CATALOGUE_CURATOR`, in the drawer’s administration mode |
| Schiffsdaten (`/ship-data`) | page `isAuthenticated()`; the visibility and concept-ship writes `CAN_CORRECT_CATALOGUE`; the reset and the loaner sources `ADMIN` | tab „Schiffskatalog" of Hangar for every member; `ADMIN` in the drawer’s administration mode |
| Terms acceptance (`/terms/accept`), waiting page (`/pending-approval`) | `isAuthenticated()`; reached by redirect, not navigation | — |

`/ship-data` is the one listed admin screen whose **read** is not admin-gated in the frontend: a
member who types the URL sees the manufacturer / ship-type visibility table (the same catalogue the
backend serves every member) with each ship type's status chip („Konzeptschiff", „Nicht im
Spiel"), but no control that writes. The concept-ship override (REQ-P4K-081: „Automatisch ·
Konzeptschiff · Flugbereit", with the sources line and „Widerspricht den Quellen") takes the
permission of the hide toggle: the chevron that opens it renders for `ADMIN` and the
`Catalogue Curator`, and both the frontend proxy `POST /ship-data/ship-types/{id}/concept-override`
and the backend `PUT /api/v1/ship-types/{id}/concept-override` are `CAN_CORRECT_CATALOGUE`
(REQ-SEC-095).
Every member also sees the
column „Loaner" (REQ-ADMIN-001): what a type grants and what it is a loaner for, from the pairs
that grant now. The source of each pair („Artikel", „eigener Eintrag", „abgeschaltet", „ruht") and
the head action „Loaner-Matrix" are `ADMIN` only; the backend read
`GET /api/v1/ship-types/loaner-pairs` is `isAuthenticated()` and returns the marks and the pairs
that grant nothing to an `ADMIN` caller only.

---

## 7. ADR-0300, ADR-0301, ADR-0302

> **Status:** shipped (map #2800): §7.1 officer reach, §7.2 minimum stock levels, §7.3 navigation
> preferences.

### 7.1 Officer reach per org unit (ADR-0300, REQ-ROLE-002, REQ-ROLE-007)

- **Officer reach is derived per org unit from leadership seats only:** a Staffel leadership rank
  (Staffelleiter, Kommandoleiter, stellvertretender Kommandoleiter, Ensign) and an SK lead reach
  their own unit; the three Bereich ranks reach the Bereich and its direct children; an OL member
  reaches every unit. Admin passes every officer check. There is no manual grant.
- **The Keycloak role `OFFICER` is retired:** no gate reads it, the role mirror ignores it, and the
  seeded role and its permissions are removed. Every column „Officer“ above means officer reach in
  the target's owning unit; lists are filtered to the caller's officer units.
- **Bank Management keeps its `BANK_*` rights only** (REQ-BANK-007) and gets no officer reach of its
  own; a bank manager who also holds a leadership seat has reach there like anyone else.
- **Every leadership seat requires `KRT Member`:** an appointment without it is refused; a seat
  whose holder loses it stays in place and confers no reach. Membership rights rest on
  `KRT Member`: without it no membership confers anything — no reach, no switcher entry, no
  explicit Logistiker or Einsatzleiter flag, no bank membership audience (REQ-SEC-015,
  REQ-ORG-032).
- **A deactivated unit confers nothing** (REQ-ORG-032, ADR-0374 D10): its memberships stay stored
  for a reactivation, but give no reach, no officer, Logistician, Mission Manager or seat right, no
  leadership cascade, no SK roster management and no notices until the unit is active again.
  It is unavailable as the owning-unit target of a new row or reassignment, including for admins.
  Existing rows remain subject to the usual read and edit permissions.
- **Role powers follow the active org unit** (REQ-ORG-032): with a unit selected, every column
  above acts in that unit only — officer, Logistician and Mission Manager rights, the Leitung writes,
  the org-unit bank's holder rights and approvals, material claims — admins included; „Alle meine
  Org-Einheiten" covers all of the caller's units. Personal views, the member directory, the
  bank-staff side, connected applications and the supply and purchasing tabs (§3.13, §3.14) do not
  follow it. An officer, Logistician or Mission Manager gate on a target without an owning unit
  passes only an admin without a selected unit.
- **One check of `KRT Member`:** `AuthHelperService#holdsKrtMember()` decides whether a caller's
  memberships confer anything — the role, or the exchange marker of an acting member who holds it
  (REQ-SEC-015, REQ-XCH-009).
- Officer reach sets no member-rank range: any account may hold any rank 1–20 (REQ-ROLE-007,
  ADR-0348). The bank's global
  `OFFICER` view-grant and approval-limit buckets for special accounts are removed (REQ-BANK-037).

### 7.2 Minimum stock levels (ADR-0302, REQ-INV-067, REQ-INV-068, REQ-SUP-003)

Setting, changing and removing a unit's levels for materials and game items, the
„Mindestbestände“ tab, the shortcuts, the „niedrig“ badge, the notification and the dashboard widget
„Bestand niedrig“ follow the rows below (`StockLevelAccessPolicy`, the Lager `ScopePredicate`).

| Function | Who |
| --- | --- |
| Set, change and remove a unit's minimum stock levels; „Bedarf anlegen“ / „Auftrag anlegen“ from a low row | the unit's Logisticians, its leadership included (`hasRoleInOrgUnit(unit, LOGISTICIAN)`) |
| See the „Mindestbestände“ tab, the „niedrig“ badge and the „Bestand niedrig“ widget | everyone who can see the unit's pool |
| Receive the low-stock notification (REQ-NOTIF-030) | the unit's direct Logisticians and direct leadership seats who hold KRT Member |

### 7.3 Navigation preferences (ADR-0298, REQ-UI-032, REQ-UI-034)

Favourites, hidden entries, order, tab bar, „Darstellung“, the dashboard and the start page are
**owner-only**: only the user reads, edits and resets their own. There is no admin view and no
admin reset, and the preferences are not audited. They are part of the data export — the admin
export for somebody who cannot sign in included (REQ-SEC-058) — and of the admin account merge,
where the surviving account's choices win (REQ-SEC-046). A dashboard widget renders only for a
user who may read its data: „Nächste Tage“, „Nächster Einsatz“, „Bestand niedrig“, „Bank“,
„Materialbörse“, „Bedarf & Spenden“ (also only while the supply surface is on) and „Meine
Bankanträge“ need the member role (the mission list, the Lager, the org-unit bank, the
Materialbörse and the supply needs are for members and above),
„Aufträge zu bearbeiten“ and „Materialbedarf“ the access to the order area, the others every
signed-in user („Ich bearbeite“ lists only the orders the caller is an assignee of, REQ-ORDERS-047;
„Raffinerie: fertig“ lists the ready refinery orders in the caller's unit scope). The order widgets read per unit:
„Aufträge zu bearbeiten“ shows the orders of the units the caller belongs to, narrowed to one of
them by the unit option, and never another unit's; losing the role deletes the widget's instances on the next load, and the admin mode's dashboard is
for `ADMIN` only (REQ-UI-034). „Bank“ lists the accounts the caller may see by the bank's own
rules, and „Nächster Einsatz“ shows an internal mission only to members of its unit (REQ-MISSION-031,
REQ-MISSION-008). „Meine Bankanträge“ lists only the caller's own requests (REQ-BANK-022); the
widgets read, they raise no audit event.

The endpoints `GET /api/v1/navigation/preferences`, `PUT /api/v1/navigation/preferences/favourites`,
`PUT .../hidden`, `PUT .../favourites-and-hidden`, `PUT .../order/{mode}/{scope}`,
`POST .../order/{mode}/reset`, `PUT .../tab-bar/{mode}`, `PUT .../appearance/start-page/{mode}`,
`POST .../reset` (the full reset) and `POST /api/v1/navigation/preferences/prune` need only a
signed-in user, and so does the frontend's `GET /start` entry point of the start page, which
redirects only to a page the entry registry opens to the caller; the owner is always the
token's subject, no endpoint takes a member id, and a favourite, hidden page, ordered key or
tab-bar slot is a key of a page the user already sees — the entry's own gate stays
authoritative.


### Catalogue evidence reads

`GET /api/v1/game-items/{id}/catalogue` serves the source-attributed catalogue detail to
`ADMIN`, `LOGISTICIAN` and `KRT_MEMBER`, matching the full game-item catalogue audience.
Material details and ship summaries retain their existing access gates and add read-only
source facts. These reads grant no editing permission and expose no third-party exchange surface.

`GET /api/v1/catalogue/correction-markers/{kind}` requires the same item roles for `ITEM`
and an authenticated caller for `MATERIAL` and `SHIP`.
`POST /api/v1/blueprints/products/correction-markers` is an authenticated read by product
or family key (REQ-INV-012). Both return corrections without authors, evidence or ownership data.
`GET /api/v1/personal-blueprints/{id}/correction-markers` reads only the caller's own entry
and returns 404 for a missing or foreign id (REQ-P4K-108).

`GET /api/v1/ship-types/{id}/loadout` and its `/fitting-items` read serve a ship type's default
loadout ports and the items each port takes by the fit rule (REQ-P4K-103) to the same audience:
`ADMIN`, `LOGISTICIAN` and `KRT_MEMBER`. They are read-only.

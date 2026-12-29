> **Doc type:** Living spec — kept in sync with `main`. Last reviewed: 2026-11-29.
> **Owner area:** MOD · **Related ADRs:** ADR-0231, ADR-0233, ADR-0298

# Backend module boundaries

## Context & goal

The [domain modularisation plan](../archive/DOMAIN_MODULARISATION_PLAN.md) (decisions D-01 and D-02,
§5.1 and §5.7) turns the backend into a modular monolith: one package per domain inside the
`backend` Gradle project, boundaries enforced by tests. Before any class moves, the target module of
every class is written down, the coupling that exists today is frozen in a baseline that may only
shrink, and Spring Modulith is wired in test scope. This is guard G-09 of plan §6.1 and step 0.3 of
§7.2. It stops new cross-domain coupling from the day it lands and measures the progress of every
later move.

The baseline freezes **module coupling only**. A security or structural rule is never frozen
(plan §6, red lines); those stay hard ArchUnit rules that fail on the first violation.

## Requirements

### REQ-MOD-001 — The domain map is the source of truth for every class's target module

[`backend/src/test/resources/architecture/domain-map.txt`](../../backend/src/test/resources/architecture/domain-map.txt)
assigns every top-level backend production type to exactly one module. It is line-oriented:

- `base <package>` names the root package;
- `module <name> <rank>` declares a module and its rank — 35 modules, among them the
  transitional `privacy` (rank 13), which exists only until the GDPR classes are dissolved into
  identity-owned SPIs (plan §7.6);
- `allow <from> <to>` permits one dependency between two modules of the same rank;
- the ordered rules `class <SimpleName>`, `package <sub.package>` (the package and everything below
  it), `name <regex>` (matched at the start of the simple name, a trailing `Impl` ignored) and
  `layer <first-segment>` assign a class to a module; **the first matching rule wins**. Each rule
  may carry a free-text reason after the module.

A nested, local or anonymous class belongs to its top-level class, and a generated MapStruct
`XMapperImpl` to the `@Mapper` type `XMapper` it implements. The rules are a faithful port of the
audit's classification (`docs/archive/domain-modularisation-audit-2026-09/scripts/10-backend-domains-classify.py`)
with the behaviour-free re-homings of plan §7.3 applied (the leadership writes into `orgunit` and
the Leitung view into `leadership`,
the access core into `platform`, the scope kernel into `scope`, the 31 GDPR classes into `privacy`,
`HandleAnonymisation` into `kernel`, `PayoutPreference` into `identity`, the composition root into
`app`). Changing a class's target module is a reviewed edit of this file. Once a module's package
exists, a `package` rule assigns its tree (for example `audit`, `kernel`, `orgunit`) and the
`class` rules of the classes that moved into it are removed.

**Acceptance**

- [x] The map parses: one `base`, every module declared once with a non-negative rank, every rule
      names a declared module, at most one `class` rule per class, every `name` pattern compiles.
- [x] Every backend source type belongs to exactly one module, and each of the 35 modules owns at
      least one type. The [evidence appendix](../archive/modularisation/evidence.md#target-modules-and-ranks)
      records the initial classification.

**Enforced by:** `DomainMapTest`, `DomainMapChecksTest` · **Code:** `DomainMap`, `ModuleSubjects`
(test source set, package `…backend.architecture`)


**Cross-application technical algorithms have a separate owner.** `technical-support` exposes
Micrometer observation as its sole runtime API dependency. It owns inbound-string normalization,
decimal scale limits and exact whole-number binding (REQ-API-030), and observation URL privacy.
Applications using the field-specific integer reader supply Jackson at runtime (ADR-0366).
The backend, frontend and ingest depend on it; it depends on none of their packages. Application
components and binding facades retain local registration and delegate to that library (ADR-0366).
No domain logic or security policy enters it, and logging-support remains limited to log hygiene.
`tls-support` owns the internal mutual-TLS contract (REQ-SEC-093): the TLS 1.3 / HTTP/2 client,
the handshake allow-list mechanism and the container health probe. It depends on the JDK and,
compile-only, on Tomcat and Spring Boot's management context; the applications depend on it and
decide which services each of their ports admits, so the policy stays in each application.

The internal ownership seams retain the domain map: inventory checkout delegates merges, bulk
rebooking and transfer notices to focused services; org-stock planning and execution share one
sealed plan model beneath the change-set adapter. Mission HTTP handlers are grouped by core,
schedule, roster, units/crew and steps/objectives while retaining every route, gate, transaction
and section-version contract. The route/gate inventory is pinned by `MissionHttpRoutesParityTest`.
`ModuleSubjects` imports the production bytecode as one graph the test classes of a JVM share until
memory pressure clears it; the next caller then imports it again. Beside it, Spring Modulith imports
a graph of its own, and `CacheGuardRulesTest` names one production class next to its fixtures.
Planted fixtures retain independent imports and every architecture selection floor remains binding.
No static field keeps the shared graph, and a class that imports through Spring Modulith empties
Modulith's caches in an `@AfterAll`. `ProductionGraphReleaseTest` checks this on the compiled test
classes. The guard sees a static field written in the method that takes the graph, and a static
method that takes it and returns an ArchUnit type; any other way to a static field is not seen.
Test graphs construct real collaborators through explicit constructors (ADR-0365).

### REQ-MOD-002 — Every class belongs to exactly one module; no dead rule; unique simple names

Guard G-09: a backend production class that no rule assigns fails the build, with a message naming
the class and the file to add a `class` or `name` rule to. A rule that assigns no class — because
nothing matches it or an earlier rule takes every class it matches — fails the build, and so does a
declared module that owns no class. The simple names of all top-level backend production classes,
generated MapStruct implementations included, are unique: Spring derives bean names and springdoc
derives schema names from them, and the module baseline names classes by simple name.

**Acceptance**

- [x] At least 1,389 source types, 44 MapStruct implementations and 1,433 top-level classes
      are checked — a selection floor, so an emptied import fails.
- [x] A planted unassigned class, a planted dead rule, a planted empty module and two planted
      classes sharing a simple name are each reported (`architecturefixture.domainmap`).

**Enforced by:** `DomainMapTest`, `DomainMapChecksTest`

### REQ-MOD-003 — A module depends only on lower ranks and on its allow rows

> **JobOrder and Bank composition:** The application adapter uses `joborder.api` and `bank.api` at
> their existing ranks. Each domain owns its aggregates and repositories. The commands, required
> Bank observer and audit share a transaction. Notices and live invalidations follow commit. The
> configuration-owning admin API provides the fee snapshot and calculation. See the
> [aUEC contract](orders-auec.md) and the [optional Bank contract](orders-auec-bank.md).
>
> The existing paragraphs and verification references below describe the current implementation baseline.

An ArchUnit `modules()` rule over the domain map checks every class dependency between two modules:
module A may depend on itself, on every module of lower rank, and on a same-rank module named by an
`allow` row. Allow rows exist only between two different modules of the same rank, never in both
directions; today they are `platform → kernel`, `joborder → materialexchange`, `refinery → joborder` and
`exchange → patchchange`. A dependency upward is inverted through an SPI or an observer (plan §5.3)
rather than allowed. For example, a catalogue trigger that changes the status of ship types
(REQ-P4K-081) calls `catalogue.api.ShipTypeStatusObserver` (`@ObserverSpi`) once with all of its
changes in its transaction, and the hangar implements it (`HangarTypeStatusLiveSync`,
`HangarConceptMarks`), so the edge points from `hangar` (rank 7) to `catalogue` (rank 2), as does
the exchange's `ExchangeShipTypeStatusFeed` (rank 12); the mission units follow through the
hangar's own `ShipLeavesMissionsObserver`, which the mission module (rank 9) implements, and
`ShipLoadoutObserver`, which the loadout module (rank 8) implements. The
hangar reads the loaner matrix the same way down the ranks: through the narrow
`catalogue.api.LoanerGrants` (the pairs the given ship types grant under the applied revision)
and `catalogue.api.PossibleLoanerTypes` (every resolved pair, CCU Game's reading), which
`catalogue` implements and no other module writes (REQ-HANGAR-032). The loaner reconciler answers
the catalogue the same way up the ranks: a catalogue trigger that moves the loaner grants calls
`catalogue.api.LoanerGrantsObserver` (`@ObserverSpi`) after its status observers, with the concept
types it regranted, and records the totals it returns, and the waiting revision's dry run asks `catalogue.api.LoanerImpactPreview`;
the hangar implements both (`HangarCatalogueLoaners` and the unit overview's
`HangarLoanerGrantsLiveSync`, `HangarLoanerPreview`, REQ-HANGAR-013, REQ-HANGAR-036,
REQ-HANGAR-037).

The module `loadout` (rank 8, ADR-0490) depends on `hangar`, `blueprint` and `catalogue` and on lower
ranks. An applied P4K import calls `catalogue.api.CatalogueApplyObserver` (`@ObserverSpi`) before it
writes and after its last write; `LoadoutImportObserver` compares the loadouts with it
(REQ-LOADOUT-022). Every other catalogue write that starts or stops offering an item calls
`catalogue.api.ItemSelectabilityObserver` (`@ObserverSpi`) once with those items in its transaction, and
`LoadoutItemSelectability` finds the loadouts that hold them; `LoadoutStatusRechecks` follows up after the
commit. All three publish
`loadout.api.events.LoadoutStatusesChanged`, which the exchange's `ExchangeLoadoutStatusFeed` turns into
feed entries (REQ-LXCH-003). The exchange (rank 12) reads loadouts through `loadout.api` alone:
`MemberLoadoutReader` for the pages, `ResolvedLoadoutReader` for one resolved loadout,
`LoadoutStateReader` for the counters a write compares, `LoadoutNoteReader` for the notes, and
`sharing.api.ShareCodes.codesOf` for the running shares; it writes through `LoadoutBatch`,
shares, ends, opens and takes over through `LoadoutSharing`, and puts an undone write back through
`LoadoutRestorer`. For the calculator it reads the values of the parts through
`catalogue.api.LoadoutItemValuesReader` and the effect of a crafted part's qualities through
`blueprint.api.CraftedItemValues` (REQ-LCALC-003). It asks `catalogue.api.LoadoutShipTypes` which ship types carry loadouts and reads and locks a
member's ship through `hangar.api.ShipRepository`; the hangar names none of its types and reports ship
changes through `hangar.api.ShipLoadoutObserver`, which `ShipLoadoutEffects` implements
(REQ-LOADOUT-026). It lists the ships of a unit's overview through `hangar.api.UnitOverviewShips` and
announces a changed loadout to the open overviews through `hangar.api.UnitOverviewLiveSync`, which the
hangar implements (REQ-HANGAR-003, REQ-HANGAR-013).

The module `mission` (rank 9) stores which loadout a ship's owner chose for a mission. `loadout` names no
mission type: `mission` implements `loadout.api.ChosenLoadoutObserver`, `MissionCircleShips` and
`MissionCircleLiveSync` and asks `loadout.api.LoadoutChoiceGuard` before it stores a choice. Higher
modules read a mission's ships with their loadouts through `mission.api.MissionLoadoutReader`
(REQ-LOADOUT-025, REQ-LOADOUT-033, REQ-MISSION-040).

`loadout.api.ShipOutfitReader` returns the drive and cargo of up to ten ships per call. In
`traderoute`, `HangarOutfits` reads the available choices, `RouteShipOutfits` resolves the request
and `FleetBoards` uses the choices from `mission.api.MissionLoadoutReader`. `LoadoutShipDrives`
implements `travel.api.StoredShipDrives`, so `travel` uses the active loadout of a stored ship
without naming a loadout type (REQ-LOADOUT-044).

The module `traderoute` (rank 10, REQ-TRADE-032) reads from `hangar`, `loadout` and `mission`.
The exchange reads routes through `traderoute.api`. The route module gets the live time of the
latest patch through its own `traderoute.api.LatestPatchChange`, which
`patchchange` (rank 12) implements. Its `StopRatingPlaceReassignment` implements
`catalogue.api.StarmapObjectReassignmentParticipant` (`@ObserverSpi`), through which the catalogue
moves the references of other modules when a storage place moves (REQ-P4K-116).

The module `sharing` (rank 4, ADR-0494) owns the share codes, their lookup, its budget and the
sharing ban. It depends on `identity` and lower ranks and knows a target by kind and id
only: a module whose targets members share implements `sharing.api.ShareKindOwner`, which says whether a
target opens for a member and ends a member's shares (REQ-TRADE-088 to REQ-TRADE-090,
REQ-LOADOUT-042). The implementations are `SharedLoadoutOwner` in `loadout` and `SharedRouteOwner`
in `traderoute`. A route code opens only while the route is shared and the route tool is on.

A violation is reported once per class edge, folded onto source types, as
`<from-module> -> <to-module>: <FromClass> -> <ToClass>`. Simple names keep a reported edge stable
across a package move; there are no line numbers.

**Acceptance**

- [x] A planted low-ranked fixture class that depends on a high-ranked one is reported as exactly one
      violation.
- [x] Ranks and allow rows decide the verdict in both directions.

**Enforced by:** `ModuleBaselineTest`, `DomainMapChecksTest` · **Code:** `ModuleDependencyRule`

### REQ-MOD-004 — Today's violations are frozen and may only shrink

The rule of REQ-MOD-003 runs wrapped in ArchUnit's `FreezingArchRule`. Its violations are stored in
`backend/src/test/resources/architecture/module-baseline/` (the backend's rule:
[`backend-modules-respect-the-ranks-of-the-domain-map.txt`](../../backend/src/test/resources/architecture/module-baseline/backend-modules-respect-the-ranks-of-the-domain-map.txt)),
one file per rule, one violation per line, sorted, UTF-8, LF, with no header and no index file
(`ModuleBaselineStore`, configured in `backend/src/test/resources/archunit.properties`:
`freeze.store.default.allowStoreCreation=false`, `freeze.refreeze=false`). Lines are matched exactly.

- A violation that is not in the baseline fails the build.
- A violation that no longer occurs shrinks the baseline file on a local run; the change commits the
  shrunk file. In CI (environment variable `CI=true`) the store refuses the rewrite and the build
  fails until the shrunk file is committed, so the committed baseline always equals today's
  violations.
- A missing baseline is never created silently.
- Only module coupling is frozen. A security rule never enters a baseline.

Measured on 2026-10-02: **138 class edges in 42 module pairs**. The plan's 150 edges in 48 pairs
were measured with `jdeps` at `95e945326`; the difference is the tool, not the code (the only
source type added since, `InventoryMergeCandidatesDto`, adds no violation): `jdeps` also counts the six permitted subclasses of the
sealed `AppException` (ArchUnit does not import a `PermittedSubclasses` attribute as a dependency)
and nine types that appear only in the descriptor of a called member or in an inlined constant,
while ArchUnit additionally sees one annotation class value (`@Mapper(uses = SquadronMapper.class)`
in `UserMapper`) and the two `kernel → platform` edges of `AppException` and `AppExceptionKind` to
`ErrorDisclosurePolicy`, which the plan's count left out as same-rank edges. Those two left on
2026-10-04, when the domain map assigned `ErrorDisclosurePolicy` to the kernel with the rest of the
exception contract (ADR-0235): **136 edges**.

Shrunk the same day to **127 class edges in 37 module pairs** by the Phase 1 re-homings of plan
§7.3: the exchange row records nested in the repositories that produce them (−5), the catalogue
`ShipTypeMapper` (−1), the leadership mirror behind an org-unit observer (−2, removed by ADR-0331)
and `AuthHelperService` without its delegations to `OwnerScopeService` (−1).

After the platform SPIs (plan §7.3, P1-8, 2026-10-04): **112 class edges in 30 module pairs**.

After the `support` split (plan §7.3, P1-9, 2026-10-04): **110 class edges in 29 module pairs**.
`ClientAttribution` asks the platform's `ClientDirectory` SPI, which the exchange implements,
instead of reading `IngestGatewayProperties` and `KnownExchangeClients` itself (−2, the
`platform -> exchange` pair). The split moved `RequestMemo`, `Roles`, `Permissions`,
`ProblemResponseFactory` and `AppProblemProperties` from `platform` to `kernel`; that added no
edge, since every module may depend on either.

Since then the later phases of the plan shrank it step by step; on 2026-10-11, after plan §7.6
P4-3 (the catalogue's `LocationService` asks the `catalogue.api.LocationUsage` SPI instead of the
ship and refinery repositories), the file held 36 class edges in 8 module pairs. After P4-4 (the
mission names its operation through its own `MissionOperationReferenceDto`, so the operation's
types move into `operation.internal`) it held 33 in 7, and after plan §7.6 P4-1 part 1 (the
org-unit module's membership service asks its
`orgunit.api.FirstMembershipObserver` SPI, which the Lager implements, instead of naming
`InventoryOrgUnitReconciler`) it holds **32 class edges in 6 module pairs**. Plan §7.6 P4-2 (the
blueprint's controllers, services, mappers, default-blueprint data layer and participants move into
`blueprint.web` / `blueprint.internal`) removed no edge and added none: no layer class names a moved type.

After the identity slices the file held 26 edges; after plan §7.6 umbrella steps 6 and 7 it held 14, which were then resolved, so it is **empty**. Twelve edges were resolved by the moves (`UserMapper`, `UserDto`, `MembershipDeltaRequest`, `OrgUnitKind` and `SquadronReferenceDto` changed module, and
`UserDtoRedaction` no longer names a job-order type). The other fourteen belonged to five classes that the domain map had assigned to the transitional `privacy` module to hide them; they are resolved: the retention returned to `identity.internal` and deletes through `AccountErasure`, the registration queue lies in `identity.web` with only the merge endpoint in `privacy.web`, `MeController` lies in the composition root `app.web`, which may depend on all of its modules, and `UserController` is split by the module that owns the data (`orgunit.web`, `dashboard.web`, `bank.web`, `mission.web`, `blueprint.web`, `privacy.web`, and the identity-only rest in `identity.web`; the correction entry of plan §7.6). An empty baseline is valid because it is not vacuous: `ModuleBaselineTest` asserts that the rule sees at least 167 module pairs with a class dependency, all permitted by the map, and the planted-fixture tests keep proving that the rule fires.

**Acceptance**

- [x] The backend's frozen baseline equals the rule's current violations.
- [x] A violation missing from the baseline fails; a frozen one passes.
- [x] A fixed violation shrinks the file when updates are allowed and fails when they are refused.
- [x] A missing baseline fails when creation is disabled; a created one is sorted and LF-terminated.

**Enforced by:** `ModuleBaselineTest` · **Code:** `ModuleBaselineStore`

### REQ-MOD-005 — Spring Modulith verifies the declared modules, in test scope only

The backend declares `spring-modulith-core` and `spring-modulith-docs` (Apache-2.0) as
`testImplementation` dependencies. The [version catalog](../../gradle/libs.versions.toml) pins
Spring Modulith and ArchUnit. Module detection is `explicitly-annotated`
(`spring.modulith.detection-strategy` in the backend's `application-test.yml`): only a package whose
`package-info` carries `@ApplicationModule` is a Modulith module. `ModularityTest` asserts that the
detected module set equals its declared list (REQ-MOD-006) and that `ApplicationModules.verify()`
passes. `:backend:moduleDocumentation` writes the `Documenter` output to
`backend/build/spring-modulith-docs`; it is not committed. `module-documentation.yml` runs it weekly
and uploads the result, so no build of a pull request renders it (ADR-0499).

The annotation types come from `spring-modulith-api`, a `compileOnly` dependency of the backend's
main source set (ADR-0233 amendment 1); the engine (`core`, `docs`) stays `testImplementation`.
Nothing of Spring Modulith reaches the backend's `runtimeClasspath`, its boot jar, its image or its
SBOM. Its event publication registry is not used (plan §10).

**Acceptance**

- [x] The backend's detected module set equals the declared list and `verify()` passes.
- [x] A planted fixture with two `@ApplicationModule` packages, one reaching into the other's
      `internal` package, is reported by `detectViolations()` and fails `verify()`; an unannotated
      sibling package is not detected as a module.
- [x] `:backend:dependencies --configuration runtimeClasspath` lists no Spring Modulith, Structurizr
      or ArchUnit artefact, and the boot jar holds no `spring-modulith-*` jar.

**Enforced by:** `ModularityTest`

### REQ-MOD-006 — Every module package declares itself, its `api` and its allowed dependencies

A first-level backend package named after a module of the domain map is a module package, and it is
declared in the same pull request that creates it (plan §5.2, §5.7, step P1-13):

- its `package-info` carries `@ApplicationModule` — closed, never `OPEN`;
- its `api` package and **every package below `api`** carry `@NamedInterface("api")`; Spring
  Modulith merges them into the module's one named interface, because a package-level
  `@NamedInterface` covers its own package only. Everything outside `api` is internal to the
  module;
- its `allowedDependencies` lists exactly the `<module>::api` of every **declared** module the domain
  map lets it depend on (lower rank, or an `allow` row): `audit` and `notification` (rank 1) allow
  nothing. The list is derived, not chosen: a module that becomes declared enters the lists of the
  modules above it in the same pull request, since Spring Modulith rejects an allowed dependency on
  an undeclared module.

A module without an `api` package keeps all its types in its base package, which is its unnamed
interface: `kernel` today. A module that publishes nothing keeps every type below its base
package and outside an `api` package, so it exposes no type at all; no declaration allows it,
and Spring Modulith reports any module that reaches into it: `dashboard`, `leadership`,
`navigation` and `personalinventory` today, which no other module uses. Such a leaf
module is laid out in `internal` and `web` only and consumes the `api` of other modules alone;
`navigation` is leaf by design, since the frontend reaches it over REST. For a module that
keeps its types in the base package, its dependents allow it by bare name (`"kernel"`, not
`"kernel::api"`), it publishes no named interface, and no type lies below its base package. A
module that may depend on no declared module says so with `allowedDependencies = {}`: the
annotation's default is Spring Modulith's "everything allowed" sentinel, not an empty list.

Declared on `main`: `admin`, `app`, `audit`, `bank`, `blueprint`, `catalogue`, `dashboard`,
`exchange`, `hangar`, `identity`, `inventory`, `joborder`, `kernel`, `leadership`, `livesync`, `loadout`, `materialexchange`,
`mission`, `navigation`, `notification`, `operation`, `orgunit`, `patchchange`, `personalinventory`,
`platform`, `privacy`, `purchasing`, `refinery`, `reputation`, `scope`, `sharing`, `starmap`, `supply`, `traderoute`, `travel` (floor 35). `mission` publishes `mission.api.MissionCommands`, its first
command (`detachFromOperation`, plan §5.3). `bank.api` carries `BankAmounts` and `BankBookingRequestType`, which its
events and its conflict exception expose, and the bank access policy (ADR-0352): `BankAccessPolicy`,
`BankActor`, `BankActors` and the decision types `BankAccountAccess`, `BankAccountRight`,
`BankAdmission`, `BankStaffRights` and `BankRequestApprover`; its implementation stays in
`bank.internal`.
Every `<module>.web` and `<module>.internal` package is internal to its module.

The application reads order workspace capabilities through `joborder.api.JobOrderWorkspaceAccess`;
its repository-backed implementation stays in `joborder.internal`, keeping the API independent
of internal persistence and the module's layers acyclic. The order creation choices
(`JobOrderCreationOptions`) and the aUEC create command (`JobOrderCreateCommand`) are ports of
the same kind: a caller passes a `JobOrderWriterRule` and a `JobOrderActor`, and the
implementations stay in `joborder.internal` (ADR-0408). So are the cancel
(`JobOrderStatusCommand`), the aUEC target change (`JobOrderTargetCommand`) and the aUEC comment
change (`JobOrderInformationCommand`), which also take a `JobOrderReadCheck`. So is the
member-independent exchange read (`JobOrderExchangeReads`): the exchange's fingerprint worker
hashes it and the client read serves it, while the projection stays in `joborder.internal` and the
fingerprint and its dirty marks are the exchange's tables (ADR-0406). So is the creator retention
(`JobOrderCreatorRetention`): the exchange's window run hands it the orders outside the client set,
and the job-order module clears their creating member and key on its own table (REQ-OXCH-010). So
are the caps on client creates (`JobOrderClientCreateCaps`): the exchange reads the member's
figures for its create options and maps the create command's `JobOrderClientCreateCapException` to
its own codes, while the counts and their properties stay in `joborder.internal` (REQ-OXCH-009).

A domain whose services return its REST DTOs keeps those DTOs in `<module>.internal`, beside the
services, so `web` depends on `internal` and never the other way: the layers inside a module stay
acyclic (ADR-0047) until the module API returns its own records (plan §5.2). `leadership`, `admin`,
`personalinventory`, `exchange`, `materialexchange`, `refinery`, `joborder`, `mission` and `inventory` are laid out this way (the inventory publishes the DTOs the job order returns, `InventoryItemDto` and its allocation DTOs, in `inventory.api`); the exchange's frozen relay
wire records sit in `exchange.internal.dto`.

**Acceptance**

- [x] The module packages found in the compiled backend equal `ModularityTest.DECLARED_MODULES`,
      which equals the detected Modulith modules, with a floor of 33.
- [x] Each declared module's only named interface is `api`, and it contains every top-level type
      of the module's `api` package tree and nothing outside it — except `kernel`, whose types all
      lie in its base package, and a module that publishes nothing, which has no named interface
      and no type in its base package or an `api` package (a check run against the kernel proves
      it fails).
- [x] Each declaration's `allowedDependencies` equals the set the domain map derives.
- [x] A planted fixture shaped like a backend module proves that a module reaching past another's
      `api` into its `internal` package, and a module depending on an `api` its declaration does not
      allow, are both reported and fail `verify()`, while a module using the `api` and a
      sub-package of it annotated into the same interface is not reported.

**Enforced by:** `ModularityTest` · **Fixture:** `architecturefixture.modulithapi`

#### The navigation module (ADR-0298)

The navigation preference store is the module `navigation`:

- the domain map has `module navigation 1` and a `package navigation` rule; rank 1 lets it depend
  on `kernel` and `platform` only, and no `allow` row exists;
- its `package-info` declares `@ApplicationModule` with `allowedDependencies = {"kernel",
  "platform::api"}`; it is a leaf module without an `api` package, laid out in `navigation.internal`
  and `navigation.web`, and it is listed with the modules that publish nothing (`ModularityTest`);
- no domain module depends on it; the composition root `app` may, like on every module;
- account deletion reaches its tables through the foreign key of its root table to `app_user` with
  `ON DELETE CASCADE`, whose child tables cascade from the root, so the module names neither
  `identity` nor `platform.api.UserErasureParticipant`;
- it takes part in the Art. 15 / Art. 20 export (REQ-SEC-058) and the account merge (REQ-SEC-046)
  by implementing `platform.api.PersonalDataExportSection` and
  `platform.api.UserReassignmentParticipant`. Both SPIs are owned by `platform` and lie in its
  `api`, which `platform::api` already allows, so the allowed dependencies stay as listed; the
  orchestrators that run them collect the participants as beans and are not a dependency.

**Enforced by:** `ModularityTest`, `DomainMapTest`, `TableOwnershipTest`

#### The modules `travel` and `starmap` (ADR-0481)

- The domain map holds `module travel 3` and `module starmap 4`, each with a `package` rule;
  the module floors count both.
- `travel` depends on `catalogue` and lower ranks only. It publishes `travel.api`: the path and the
  travel time between map objects, and an SPI that gives a stored ship's drive. The hangar
  implements it until the module `loadout` exists, which then implements it in the hangar's place
  (REQ-LOADOUT-044).
- `starmap` depends on `travel`, `catalogue` and lower ranks only. It publishes `starmap.api`: the
  stock-source SPI (`MapStockSource`) that `inventory`, `personalinventory`, `hangar` and `refinery`
  implement ([`starmap.md`](starmap.md)). A source applies the rights of its own page; `starmap` puts
  the sections together and decides no right.
  `personalinventory` keeps publishing nothing.
- `traderoute` consumes `travel.api` ([`trade-routes.md`](trade-routes.md), REQ-TRADE-032).

**Acceptance**

- [x] The domain map and `ModularityTest` hold both modules, and neither depends on a module that
      holds stock, prices for routes or ratings.

## Out of scope

- Moving classes into module packages — the later phases of the plan; each move adds its module's
  declarations under REQ-MOD-006.
- The re-keyed security and structural ArchUnit rules (G-01) and the other guards of plan §6.1.
- Table ownership and native SQL across modules (G-10). The database guards for settled operation
  payouts are listed cross-module reads under REQ-DATA-020 and ADR-0375.

## Open questions

- Plan §5.1 leaves open whether `inventory` and `mission` swap ranks or the inventory → mission edges
  (12 today) are inverted through the earmark SPI; either is an edit of the domain map and shrinks the
  baseline.

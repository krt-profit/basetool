> **Doc type:** Living spec — kept in sync with `main`. Last reviewed: 2026-11-12.
> **Owner area:** AUTH/SEC · **Related ADRs:** [ADR-0001](../adr/0001-frontend-confidential-oauth2-client.md) · **Role matrix:** [`ROLES_AND_PERMISSIONS.md`](../../ROLES_AND_PERMISSIONS.md)

# Security & access control

## Context & goal

Both modules run Spring Security on Keycloak OIDC. Authorization is centralised and
enforced architecturally so business logic never carries ad-hoc checks, and every
read/write is isolated to the calling user unless the caller is privileged.

## Requirements

> [!note] Where the rest of the `REQ-SEC` namespace lives — checked 2026-09-25
> Six `REQ-SEC` ids are specified in [`discord-integration.md`](discord-integration.md), not here:
> **REQ-SEC-016** (fail-closed guild + membership gate), **REQ-SEC-017** (a `PENDING` registration
> holds no authority), **REQ-SEC-019** (Discord-link indicator in member management),
> **REQ-SEC-022** (colliding Discord first-login precheck), **REQ-SEC-026** (admin-mediated
> linking of a registration) and **REQ-SEC-071** (a Discord login that returns to the wrong browser
> ends on a page with a way back). The mission finance-entry scope below shared `REQ-SEC-019` with the
> Discord-link indicator until 2026-09-22, when it was renumbered to **REQ-SEC-065** on the owner's
> decision (see the renumbering table in [`INDEX.md`](INDEX.md)). **REQ-SEC-054** was never
> allocated. **REQ-SEC-085** is specified in
> [`aggregate-edit-modules.md`](aggregate-edit-modules.md) (the edit module authorises an edit on
> the loaded aggregate). Allocate new IDs using the [registry convention](INDEX.md#2-requirement-ids-traceability-anchors).
> Requirements are grouped by subject, not strictly by number.

### REQ-SEC-001 — OIDC topology

The backend is a **resource server** (validates the JWT); the frontend is an **OAuth2
client** (browser SSO + bearer-token relay to the backend). The relay sends the bearer to the
backend's own origin only: every backend client refuses any other host before the OAuth2 filter
runs (REQ-FE-029).

### REQ-SEC-002 — Centralised authorization

Authorization lives in `@PreAuthorize` annotations on services/controllers — never in
business logic. Roles mapped from the JWT are prefixed `ROLE_` and uppercased.

Filter-level rejections (a missing/invalid bearer token, an access-denied verdict at the
authorization filter) render the same RFC 7807 `application/problem+json` as method-security
denials: `SecurityConfig` wires `SecurityProblemResponseHandler` as both the
`AuthenticationEntryPoint` and the `AccessDeniedHandler` (globally and on the resource server),
which delegates to the MVC `handlerExceptionResolver` so `GlobalExceptionHandler` emits the 401
(`UNAUTHENTICATED`) / 403 (`ACCESS_DENIED`) with a `code` and a `correlationId` — never Spring's
default bare `WWW-Authenticate`-only 401 or empty-body 403 (see
[`api-conventions.md`](api-conventions.md) REQ-API-004).

The URL matrix in `SecurityConfig` is the outer gate in front of every `@PreAuthorize`. The admin
sub-trees are decided by the generic `/api/v1/*/admin/**` ADMIN rule (REQ-API-023); the bank's
admin tree carries its own `/api/v1/bank/admin/**` ADMIN matcher ahead of it (REQ-BANK-010), so the
bank's admin surface stays URL-gated if the generic rule changes (`BankControllerSecurityTest`).

### REQ-SEC-002a — Central role/permission constants (backend)

Role codes (`Role.code`, the Spring authority names minus their `ROLE_` prefix, REQ-SEC-088) and
the fine-grained permission strings a role's `permissions` collection carries are centralised in
`kernel.Roles` / `kernel.Permissions` (S3, #909) rather than repeated as raw string literals.
`SecurityConfig` (the `roleHierarchy()` chain and every `hasRole`/`hasAnyRole`/`hasAuthority`/
`hasAnyAuthority` call in the `authorizeHttpRequests` matrix — these are plain Java method calls,
not SpEL, so passing a `String` constant is a zero-risk substitution) and `DataInitializer` (the
seeded role/permission values) are migrated. `Roles.authority(String)` derives the `ROLE_`-prefixed
Spring-authority form for the few call sites that need it (the hierarchy chain,
`hasAnyAuthority(...)` mixing a role into a permission list) instead of a duplicated `ROLE_*`
constant per role. `LOGISTICIAN` / `MISSION_MANAGER` are hierarchy-derived only — never seeded in
`Role` — and stay documented as such on `Roles`. Both constant holders live in the dependency-leaf
`support` package (ADR-0047): plain `String` constants with no dependency on the security API.

Every literal-role `@PreAuthorize` expression is migrated too — **266 sites across 96 backend +
frontend controller/service files** (153 backend, 113 frontend; a ground-truth grep sweep, not the
issue's original ~158/~322 estimates). Each `hasRole('X')` / `hasAnyRole('X','Y',…)` /
`hasAuthority('X')` / `hasAnyAuthority('X','Y',…)` single-quoted literal is spliced into a
compile-time-constant string-concatenation expression, e.g. `hasRole('ADMIN')` becomes `hasRole('" +
Roles.ADMIN + "')`. This is safe by construction: `"literal" + Roles.X + "literal"` is itself a Java
compile-time constant (JLS 4.12.4 / 15.28 — a `public static final String` field initialized from a
literal, referenced from another compilation unit, is a constant expression), so javac folds it to
the byte-identical original string before the annotation is even written to the class file — the
wire behavior, and everything the write-gate rule of `TenancyGuardTest` /
`writeEndpointsMustDeclareAnAuthorisationAnnotation` inspect via the resolved annotation value, is
unchanged. Bean-method-only expressions (`@accessGateService.canEdit*`, `isAuthenticated()`,
`permitAll()`) are untouched — only the literal-role/permission subset was in scope, matching the
`@PreAuthorize` value's constant-concatenation seam so a role literal can sit alongside an untouched
bean-method call in the same string (e.g. `hasRole('" + Roles.LOGISTICIAN + "') and
@ownerScopeService.canEditJobOrder(#id)`).

On the frontend, `frontend.kernel.security.Roles` mirrors the backend's bare role codes (the frontend cannot
depend on the backend's Java classes — separate Gradle module, bearer-token relay only — so the
values are intentionally duplicated and must stay byte-identical). `FrontendAuthHelperService` and
every frontend `@PreAuthorize` with a literal role are migrated the same way.

**Follow-up completed (originally deliberately out of scope in PR #931):**

- **Programmatic authority-string comparisons** outside `@PreAuthorize` — backend
  `AuthHelperService.hasReachableRole(...)` call sites (`BankSecurityService`,
  `MissionAccessPolicy`, `RequestScopeResolver`, `AccessGateService`, `OrgUnitBankAccessService`) and frontend raw
  `getAuthority().equals("ROLE_X")` / `"ROLE_X".equals(...)` checks (`BackendRoleSyncFilter`,
  `InventoryPageController`, `JobOrderPageController`, `OperationPageController`,
  `RefineryOrderPageController`) now reference `Roles`/`Permissions` constants and the
  `Roles.authority(String)` helper (including the two dynamic `"ROLE_" + grant.getRoleCode()` sites
  in `OrgUnitBankAccessService`, which became `Roles.authority(grant.getRoleCode())`). Same shape
  as the `@PreAuthorize` sweep, without the annotation compile-time-constant constraint.
- **Thymeleaf `sec:authorize="hasRole('X')"` template attributes** (134 occurrences across 27
  templates at time of migration) are migrated to reference `frontend.kernel.security.Roles` via the SpEL
  `T()` type-reference operator, e.g. `hasRole('ADMIN')` →
  `hasRole(T(de.greluc.krt.profit.basetool.frontend.kernel.security.Roles).ADMIN)`. `sec:authorize`
  evaluates through the same unrestricted `StandardEvaluationContext` as `@PreAuthorize` (verified
  against the resolved `thymeleaf-extras-springsecurity6` / `spring-security-web` sources), so no
  new Thymeleaf expression-utility object or model binding was needed — see
  [ADR-0059](../adr/0059-thymeleaf-sec-authorize-role-constants-via-spel-type-operator.md) for the
  full rationale and the rejected bound-expression-object alternative.
- **Missed mixed-clause `@PreAuthorize` expressions closed (code-review follow-up).** The initial
  266-site sweep's mechanical splice reliably handled a `@PreAuthorize` body that was *only* a role
  check, but was inconsistent on a mixed expression combining a role with a bean-method call —
  exactly the `hasRole('" + Roles.LOGISTICIAN + "') and @ownerScopeService.canEditJobOrder(#id)`
  shape this same section cites as in scope. A review pass found the raw-literal form still present
  in `BankBookingController` (deposit/withdraw/transfer), `JobOrderController` (7 handover/report/
  unlink endpoints), the org-role delegation cluster (`KommandoGroupController`,
  `OrgHierarchyController`, `SquadronRoleController`, `SpecialCommandMembershipController`),
  `RefineryOrderController`, `OperationController` and its frontend mirror
  `OperationPageController`, and the frontend `OrgUnitBankPageController`'s
  `MEMBER_OR_ABOVE` constant — all now migrated. The same pass also closed four service-layer raw
  role-code comparisons that sit outside `@PreAuthorize` entirely and were never covered by the
  original sweep or the programmatic-comparison follow-up above: `UserService` (including the
  Keycloak first-admin bootstrap auto-activation check), `BankGrantService`,
  `BankHolderReconciliationService` and `RecipientResolutionService`.

### REQ-SEC-074 — Who may call an operation is pinned in one reviewed file

> **JobOrder command scope:** The authorization matrix covers the Bank-free settlement, correction,
> identity maintenance and recovery endpoints. Their service gates use the current order scope.
> Both orders must have valid responsibility and the actor must hold current authority on each
> side of a paired movement or correction. Outcome recovery checks current readership. See
> [shared order rules](orders-core.md), [aUEC orders](orders-auec.md) and the planned
> [Bank integration contract](orders-auec-bank.md).
>
> The existing paragraphs and verification references below describe the current implementation baseline.

The gate of a backend operation can live in a `SecurityConfig` URL rule, a controller
`@PreAuthorize` and a service `@PreAuthorize`; a move or re-cut can drop any of them while every
other test stays green. The **authorization matrix**
[`backend/src/test/resources/api/authorization-matrix.txt`](../../backend/src/test/resources/api/authorization-matrix.txt)
pins all three, and a change to it is a reviewed change.

- **`[operations]`** — one line per handler mapping, verb and path pattern:
  `VERB PATH | Handler#method | pre=<expr> | url=<matcher> -> <rule>`. `pre` is the effective
  `@PreAuthorize` (the method's, else the class's, else `none`; a `@PostAuthorize` is appended as
  `post=`). `url` is the `authorizeHttpRequests` entry that decides the request, **read from the
  running filter chain**: the `AuthorizationFilter`'s `RequestMatcherDelegatingAuthorizationManager`
  is evaluated against a mock request for the verb and the path (variables filled with `x`), first
  match winning exactly as Spring Security decides; `unmatched -> denyAll` when nothing matches. A
  mapping that declares no verb is listed once per `GET POST PUT PATCH DELETE`.
- **`[service-gates]`** — one line per `@PreAuthorize` / `@PostAuthorize` method of a
  non-controller application bean, `Class#method(arity) | pre=<expr>`, or `Class#*` for a
  class-level gate.
- **Stable across a move.** Handlers and beans are named by their simple class name, lines sort by
  path, verb and handler, the file is UTF-8 with LF line endings (pinned in `.gitattributes`). A
  package move therefore leaves the file byte-identical; any diff is a gate that changed.
- **Regenerating.** After reviewing a diff, `./gradlew :backend:test --tests '*AuthorizationMatrixTest'
  -Dauthz.matrix.update=true` rewrites the file (the build forwards the property to the test JVM);
  the new file is committed with the change that caused it.

**Acceptance**

- [x] Every handler mapping (581 lines on 2026-10-02) and every service-level gate (18) appears;
  fewer fails the test as an emptied selection.
- [x] A changed annotation, a reordered or removed URL rule or a dropped service gate changes a line,
  and the test names the removed and the added line.
- [x] A URL-rule form the renderer does not know fails instead of printing an object identity.

**Enforced by:** `AuthorizationMatrixTest` (against the golden file) ·
`AuthorizationMatrixRenderingTest` (proves the matrix can fail: fixture annotations, reordered
fixture rules, an unknown manager) · **Code:** test-only, `AuthorizationMatrix` ·
**Related:** REQ-SEC-002, REQ-SEC-003, REQ-SEC-052, plan guard G-02
([`DOMAIN_MODULARISATION_PLAN.md`](../archive/DOMAIN_MODULARISATION_PLAN.md) §6.1)

### REQ-SEC-003 — Architectural invariants (ArchUnit-enforced)

> [!note] Amended 2026-11-12 (ADR-0269) — three `permitAll()` handlers
> The `permitAll()` bullet counted `GET /api/v1/app/version-policy`, removed with the app floor
> (REQ-API-020, superseded); it names the three handlers that remain and the rule by its current
> name, `permitAllIsDeclaredOnlyOnThePublicEndpoints`.

The following must always hold and are enforced as ArchUnit rules in
[`ArchitectureTest`](../../backend/src/test/java/de/greluc/krt/profit/basetool/backend/ArchitectureTest.java)
(backend) and its [frontend](../../frontend/src/test/java/de/greluc/krt/profit/basetool/frontend/ArchitectureTest.java)
and [ingest](../../ingest/src/test/java/de/greluc/krt/profit/basetool/ingest/ArchitectureTest.java)
equivalents — a new violation fails `./gradlew test`:

- No `SecurityContextHolder` use outside `AuthHelperService` — in the service, controller and mapper
  layers alike (`serviceLayerShouldNotReachIntoSecurityContext`,
  `controllerLayerShouldNotReachIntoSecurityContext`, `mapperLayerShouldNotReachIntoSecurityContext`),
  and the caller's identity is read through that seam rather than by testing for a
  `JwtAuthenticationToken` (`identityMustBeReadThroughTheSeamNotTheAuthenticationType`, ADR-0129).
- Every `@RestController` carries at least one `@PreAuthorize`
  (`everyRestControllerShouldDeclareAtLeastOneAuthorisationAnnotation`), and every read **and** every
  write endpoint carries a gate of its own, class- or method-level
  (`readEndpointsMustDeclareAnAuthorisationAnnotation`,
  `writeEndpointsMustDeclareAnAuthorisationAnnotation`). The frontend holds every controller but its
  public-by-design pages to the same floor (`everyControllerCarriesAGateOfItsOwn`, allow-list pinned
  by `thePublicByDesignAllowListNamesOnlyControllersThatExist`); the ingest module holds every
  controller and every `@PostMapping` to it (`everyRestControllerShouldBeAuthorisationAnnotated`,
  `everyPostMappingShouldBeAuthorisationAnnotated`).
- `permitAll()` appears on exactly three backend handlers — the anonymous terms read, the Keycloak
  SPI precheck and `/error` (`permitAllIsDeclaredOnlyOnThePublicEndpoints`, REQ-SEC-052).
- Staffel-scoped services wire a scope-kernel service or `AuthHelperService`
  (`staffelScopedServicesMustWireOwnerScopeOrAuthHelper`), and peer-readable mission endpoints run
  the peer redaction (`peerReadableMissionEndpointsMustRedactPii`, REQ-SEC-007). Write endpoints of
  every controller that writes tenant data gate on a scope service, selected by the `@TenantScoped`
  marker (`TenancyGuardTest`, REQ-ORG-028); it replaced the list-keyed
  `staffelScopedWriteEndpointsMustGateOnOwnerScopeService` and still selects all seven controllers
  that rule named.
- No type is both returned and bound as a request body beyond a reviewed list, no request type
  carries a server-managed component, and every body is `@Valid` (`MassAssignmentGuardTest`,
  REQ-SEC-077, REQ-API-015); the first rule replaced the single-DTO
  `responseOnlyDtosMustNotBeAcceptedAsRequestBodyOnWriteEndpoints`. The Mission write requests keep
  their own name list (`missionWriteRequestDtosMustNotCarryServerManagedFields`), which forbids
  components such as `version`, `parent` and `participants` that the generic rule does not treat as
  server-managed.
- Controllers never return JPA entities (DTOs only — see [`api-conventions.md`](api-conventions.md)).
- No controller depends on `OrgUnitMembershipMapper` — the membership entity→DTO projection runs
  inside `OrgUnitMembershipService`'s own transactions, never controller-side after commit
  (`controllersMustNotInjectTheLazyMembershipMapper`, ADR-0067).
- Every org-unit bank **settings mutation** (`OrgUnitBankAccessService` public `set*`/`add*`/`remove*`/
  `clear*` method returning `OrgUnitBankAccountSettingsDto` — balance target, view-visibility grants,
  per-tier approval limits) invokes a `requireCan*` authorization helper
  (`orgUnitBankSettingsMutationsMustCallAnAuthorizationHelper`). Those mutations are gated only in-body
  (the controller and frontend proxy require merely `isAuthenticated()`), so this rule fails a future
  mutation that drops the check — which would otherwise ship reachable by any authenticated member —
  at build time rather than in production (security review, INFO regression guard).
- No backend field is `@Autowired` (`noFieldIsAutowired`): dependencies arrive through the
  constructor, and a MapStruct abstract mapper takes them through package-private `@Autowired`
  setters.
- The frontend does not depend on Spring Data JPA or JDBC (`frontendShouldNotDependOnSpringDataJpa`,
  `frontendShouldNotUseJdbcDirectly`); ingest depends on no persistence at all.

How the backend rules select what they check, so that a refactor cannot disarm them silently, is
REQ-SEC-073.

### REQ-SEC-073 — The architecture gates select by role and class literal, carry selection floors, and every FQCN they hold resolves

A rule that selects by a package or a class-name string checks less, without failing, as soon as a
class moves or is renamed: ArchUnit fails a rule whose selection is empty, but not one whose
selection shrank or whose target string no longer names a class. Every rule of the backend
[`ArchitectureTest`](../../backend/src/test/java/de/greluc/krt/profit/basetool/backend/ArchitectureTest.java)
therefore:

- **Selects by role.** A layer is the classes of its role — web controllers (`@RestController`, or
  meta-annotated `@Controller`), `@Service` beans, Spring Data `Repository` subtypes, MapStruct
  `@Mapper` types and their generated implementations, JPA `@Entity`/`@Embeddable`/`@MappedSuperclass`
  types, Bean Validation constraints and validators — plus the classes nested in them, plus the
  package tree of one class of the layer named by class literal (so today's selection is kept
  whole, and a role class stays selected wherever it moves). Layers without a role (`support`,
  `integration`, `event`) are the package tree of a class literal. The exchange is selected by its
  domain package segment (`exchange`), which survives both today's layer layout and a module
  package.
- **Names its keys by class literal**, never by a fully qualified name string: targets, allow-lists
  (`permitAll()` handlers resolved as `java.lang.reflect.Method`), the staffel-scoped services,
  the PII-carrying DTOs, the bank ledger repositories. A method name a rule keys on is
  checked against its class when the rule is built, and a SpEL bean name is derived from the bean
  class. A meta-test (`ArchitectureFqcnLiteralsTest`) fails on any string literal in the
  architecture tests that looks like a fully qualified class name and does not resolve.
- **Asserts a selection floor before it runs**: the number of classes (top-level) or members it
  selects is at least the count measured when the floor was set; `allowEmptyShould(true)` is not
  used. A rule that had nothing to select today is reshaped so that it selects the population it
  guards (every repository method for the no-arg `findAll()` rule; every top-level class beside
  `ScWikiClient`, the client included). A deliberate shrink lowers the floor in the same change.
- **Is proven able to fail.** `ArchitectureRuleFailureTest` evaluates every rule family against
  planted violations in `de.greluc.krt.profit.basetool.architecture.fixtures` — test sources, so
  outside the production import (`ImportOption.DO_NOT_INCLUDE_TESTS`), and outside the backend
  package, so outside the component scan — and asserts each one is reported. The fixtures place
  role-annotated classes outside every layer package, which is what proves role selection.

Two structural rules go with it (ADR-0047, amended):

- **`support` is an allow-list leaf**: it may depend only on itself, the model and the
  repositories, and on classes outside the backend. Logic that a mapper and a service share
  belongs to the domain that owns it, inverted through an SPI there — not into `support`.
- **Layers inside each module are acyclic** (`layersInsideEachModuleShouldBeFreeOfDependencyCycles`):
  a top-level package named like one of today's layers is a layer of the root module; any other
  top-level package is a domain module whose sub-packages are its layers, and each module's layers
  must form no cycle. With no domain package yet, it selects exactly the slices of
  `backendPackagesShouldBeFreeOfDependencyCycles`.

The bank's two seam rules (ADR-0020, ADR-0028, re-keyed with the owner's approval on 2026-10-02)
select the **bank domain**: the classes listed by class literal in `BANK_CLASSES`, the classes
nested in them, MapStruct's implementations of the bank mappers, and every class of a `bank` module
package. `everyBankNamedClassIsClassified` puts every class named after the bank into either that
list or the reviewed org-unit side (`ORG_UNIT_BANK_SIDE`). The containment rule treats any class
depending on an org-unit scope service and on any bank-domain class as a bridge, and the bridge set is
exactly `OrgUnitBankAccessService`.

**Acceptance criteria**

- [x] No rule selects by a layer package string or names a class by a fully qualified string; no
  rule uses `allowEmptyShould(true)`.
- [x] Every rule asserts a selection floor equal to its count when the floor was set.
- [x] Every rule family reports a planted violation; a shrunk selection fails its floor; a renamed
  method key fails when the rule is built.
- [x] An unresolvable fully qualified name in a string literal of the architecture tests fails the
  meta-test.
- [x] On today's code every rule finds no violation and selects at least the classes it selected
  before.

**Enforced by:** `ArchitectureTest`, `ArchitectureRuleFailureTest`, `ArchitectureFqcnLiteralsTest`
· **Code:** the fixtures under `backend/src/test/java/de/greluc/krt/profit/basetool/architecture/fixtures/`
· **Related:** REQ-SEC-003, REQ-SEC-052, REQ-SEC-007, REQ-BANK-008, REQ-BANK-019, ADR-0020,
ADR-0028, ADR-0047

### REQ-SEC-075 — Every security expression names a bean that exists, by an explicit name, in constant SpEL

A `@PreAuthorize` that names a bean or method the context does not have fails only when it is
evaluated — as `400 ILLEGAL_ARGUMENT` on every call of the operation (REQ-OBS-020 counts it). A
class rename, a moved bean or a changed signature therefore has to fail the build instead.

- **Resolved against the real context.** Every `@PreAuthorize` and `@PostAuthorize` of the
  backend's main classes, class- and method-level, is parsed with Spring's SpEL parser; each
  `@bean.method(args)` is resolved in the running application context by bean name, then by a
  public method of that name whose parameter count equals the argument count (a varargs method
  accepts one less or more). 166 references to 8 beans on 2026-10-02.
- **Explicit bean names.** Every bean a security expression names declares that name in its
  stereotype (`@Service("accessGateService")`, `@Component("exchangeGate")`, …), so renaming the
  class cannot rename the bean: `requestScopeResolver`, `accessGateService`, `missionAccessPolicy`, `authHelperService`,
  `orgRoleManagementSecurityService`, `bankSecurityService`, `specialCommandSecurityService`,
  `exchangeGate`, `connectedAppsGate`.
- **A ratchet per bean.** The number of references to each bean may not fall below its recorded
  floor; a drop means a gate lost its bean check and is a reviewed change that lowers the floor in
  the same pull request. A rise raises it.
- **Constant SpEL only.** An expression may consist of literals; `and`, `or`, `not`, `==`, `!=`;
  root functions such as `hasRole('X')` and `isAuthenticated()` whose arguments are values;
  `#parameter`, `authentication` and `principal`, each followed only by property reads and
  zero-argument calls (`#dto.missionId()`); and `@bean.method(values)` in a boolean position.
  A bean reference never appears as an argument, never as a bare value and is never followed by a
  further call. Everything else is refused: `T(…)` (allow-list empty), `+` and the other
  arithmetic operators, `new`, assignment, `#function()`, indexers, projections, selections,
  inline lists and maps, `matches`, Elvis and safe navigation.

**Acceptance**

- [x] Every bean reference resolves in the context (`SecurityExpressionBeanResolutionTest`).
- [x] All 441 declared expressions follow the constant-SpEL rules, the per-bean floors hold and
  every referenced bean is named explicitly (`SecurityExpressionRulesTest`).
- [x] A missing bean, a wrong arity, a missing method and each refused construct are reported
  (`SecurityExpressionAnalyzerTest`).

**Enforced by:** `SecurityExpressionBeanResolutionTest`, `SecurityExpressionRulesTest`,
`SecurityExpressionAnalyzerTest` · **Code:** the explicit names on `RequestScopeResolver`, `AccessGateService`,
`OperationAccessPolicy`,
`MissionAccessPolicy`, `AuthHelperService`, `OrgRoleManagementSecurityService`,
`BankSecurityService`, `SpecialCommandSecurityService`, `ExchangeGate`, `ConnectedAppsGate` ·
**Related:** REQ-SEC-002, REQ-OBS-020, plan guard G-04
([`DOMAIN_MODULARISATION_PLAN.md`](../archive/DOMAIN_MODULARISATION_PLAN.md) §6.1)

### REQ-SEC-076 — No class calls its own gated method

A call through `this` never reaches the Spring proxy, so the callee's `@PreAuthorize` /
`@PostAuthorize` does not run. No backend class may call a method of its own class (or a superclass
it inherits) that carries such an annotation, or that is a public instance method of a class
carrying one; a call from a lambda inside the class counts.

- The two service-level gates, `MissionFinanceEntryService#updateEntry` and `#deleteEntry`, are
  each called only from their controller.
- The finance-entry edit and delete have no role gate beyond `isAuthenticated()` on their
  controllers, so their service annotations are the real gate; the rule's test also pins those two
  annotations to their expression.
- `MeController#getLayout` composed its answer by calling the class-gated `getActiveOrgUnit`,
  `getCapabilities` and `getPinnableOrgUnits` through `this`; it now calls the private helpers those
  endpoints share. Behaviour is unchanged — the layout read carries the same class-level gate.

**Acceptance**

- [x] No main class calls its own gated method; at least 593 gated methods and two service gates are
  in the rule's selection (`GatedSelfInvocationTest`).
- [x] A planted direct, lambda and class-gated self-invocation each fail the rule; a gated method
  calling an ungated helper does not.

**Enforced by:** `GatedSelfInvocationTest` · **Related:** REQ-SEC-002, REQ-SEC-065, REQ-SEC-074,
plan guard G-25

### REQ-SEC-004 — Roles & hierarchy

Roles: `ADMIN`, `LOGISTICIAN`, `MISSION_MANAGER`, `KRT_MEMBER` — plus the bank roles and the
catalogue curator (REQ-SEC-095), which the matrix carries. **`GUEST` is not one of them since `V239`** (ADR-0159) and **`OFFICER` is not one of
them since `V318`** (ADR-0300): there is no role below member. The roles are the ones stored for
the account in `user_roles`; a realm-role claim in the token is ignored (REQ-SEC-088). A caller whose
account holds none of them is refused with `403 NO_ROLE` (REQ-SEC-053).
Hierarchy (`SecurityConfig#roleHierarchy`): `ADMIN > LOGISTICIAN`, `ADMIN > MISSION_MANAGER`, and on
the bank side `ADMIN > BANK_MANAGEMENT > BANK_EMPLOYEE` — and deliberately **never**
`MISSION_MANAGER > LOGISTICIAN`, which is why a mission manager is inside the peer-redaction tier
(REQ-SEC-007). The full matrix is authoritative in
[`ROLES_AND_PERMISSIONS.md`](../../ROLES_AND_PERMISSIONS.md).

#### Officer reach replaces the OFFICER role (ADR-0300)

`OFFICER` was retired by a hard cut in one release:

- **Roles:** migration `V318` removed the seeded `OFFICER` role, its `user_roles` rows and its
  permissions; `Roles.OFFICER`, `Roles.ADMIN_OR_OFFICER` and their frontend mirrors are gone.
- **Hierarchy:** the `OFFICER > LOGISTICIAN` and `OFFICER > MISSION_MANAGER` edges are gone, in both
  `SecurityConfig`s. `MISSION_MANAGER > LOGISTICIAN` stays absent.
- **Officer reach replaces the role.** It is derived per org unit from the caller's leadership
  seats (REQ-ROLE-002) and evaluated against the **owning unit of the target** (mission, job order,
  ship, …); lists are filtered to the caller's officer units. An admin passes every
  officer check within their own scope — every unit unpinned, the pinned unit pinned — and one on
  a target without an owning unit only without a pin (REQ-ORG-032). No token, realm role or
  per-membership flag grants it.
- **Membership rights rest on `KRT_MEMBER`.** The member-list URL rules and `MEMBER_OR_ABOVE` no
  longer list `OFFICER`; the oversight scope no longer adds every squadron membership of a role
  holder.
- **The realm role is ignored, then deleted.** The role catalogue holds no `Officer` role,
  `UserReconciliationService` maps no realm role onto a local one (REQ-SEC-088), and
  `CustomJwtGrantedAuthoritiesConverter` mints no `ROLE_OFFICER` from any source. The provisioning
  script deletes the realm role (ADR-0202 amendment 6); the test realms, the e2e realm export and
  the sandbox realm dropped it.
- **Notification rules** that addressed the `ROLE OFFICER` selector were moved to the `SEAT_HOLDERS`
  selector by `V320` and stay editable (REQ-NOTIF-008).
- **Precondition of the cut:** a report of every leadership seat holder who lacks `KRT Member`. The
  cut ships only when that list is empty (REQ-ORG-029). The report ships as
  `scripts/officer-cut-report.sql`: a read-only session, SELECTs only, ids and coded words but no
  names. Beside the blocking section `seat_without_krt_member` it lists what the cut removes or
  changes, so the release can be checked against it: `officer_without_seat` (hand-granted officers
  who lose officer power), `bank_view_grant_officer` and `bank_approval_limit_officer` (the
  `GLOBAL_ROLE OFFICER` buckets the cut deletes, each with a bank audit event) and
  `notification_rule_role_officer` (the `ROLE OFFICER` selectors the cut moves to the seat-holder
  target). Every section prints a `count=` line, so an empty one reads `count=0`. Enforced by
  `OfficerCutReportIntegrationTest`; how to run it on production: `docs/deployment.md`, *Pre-cut
  report for the OFFICER retirement*.

**Enforced by:** `CustomJwtGrantedAuthoritiesConverterTest` (no `ROLE_OFFICER` from a realm role or
a seat), `UserReconciliationServiceTest` (a realm-role claim leaves the stored roles unchanged),
`SecurityConfigTest` (no `OFFICER` edge), `OfficerCutMigrationTest` (the
removed role with its rows, the moved notification selectors) · **Related:** REQ-ROLE-002,
REQ-SEC-015, REQ-SEC-047, ADR-0300

### REQ-SEC-005 — Contextual LOGISTICIAN / MISSION_MANAGER grants

`LOGISTICIAN` and `MISSION_MANAGER` are granted contextually via `is_logistician` /
`is_mission_manager` flags on `org_unit_membership` rows; the flag on *any* membership
yields the flat authority via `CustomJwtGrantedAuthoritiesConverter`, with per-OrgUnit
scoping enforced by `@PreAuthorize` SpEL against `OrgUnitAccessPolicy.canEditOrgUnit(...)`.
An SK `is_lead` membership additionally grants both roles (flat + contextual
`LOGISTICIAN@skId` / `MISSION_MANAGER@skId`) on that SK. Legacy `app_user.is_logistician`
/ `is_mission_manager` are read only as a fallback for users with no membership row;
dropped in the destructive cleanup release.

The flat authority is the OR-union over *all* of a caller's memberships and therefore carries
**no** OrgUnit context on its own — it MUST never authorise a write against another OrgUnit's
aggregate by itself. Every elevated-mission-role write path (mission edit, manager/owner change,
**and participant management** — check-in/out, attribute edit, payout-preference, removal) reads the
contextual `MISSION_MANAGER@<owningOrgUnitId>` grant through `AccessGateService.canManageMissionsOf(...)`,
never the flat role; `MissionAccessPolicy.canAccessLoadedParticipant` does so by delegating its
management branch to `canManageMission` rather than short-circuiting on the bare `ROLE_MISSION_MANAGER`
authority. (Unlinked **guest** participants stay openly editable per REQ-SEC-009; this scope gate
applies only to *user-linked* participants.)

**Logistician and Mission Manager grants cascade down the org tree**, like officer reach: a grant
(own flag, rank or seat-derived) in a Bereich covers the Bereich and the Staffeln and
Spezialkommandos below it, a grant in the Organisationsleitung covers every unit, a grant in a Staffel
or Spezialkommando covers that unit alone. The cascade is resolved once, for direct flags and seats
alike, by `OrgUnitCascadeService#unitsBelow` behind
`RequestScopeResolver#currentGrantedOrgUnitIds(role)`; every per-unit gate and list scope reads that
set inside the active context (`currentGrantedOrgUnitIdsInActiveContext(role)`:
`hasRoleInOrgUnit`, `canActAsLogisticianIn`, `currentLogisticianScope`, `canManageMissionsOf`, the
supply and purchasing managed units), the exchange's `findLogisticianOrgUnitIds` (the refinery
store receivers, REQ-SEC-039) and the supply and purchasing tab decisions (ADR-0329) the whole set,
never the raw contextual authorities. The exchange's org stock and demand details take no cascade:
they count only the membership in the unit itself
(`findLogisticianOrgUnitIdsByOwnMembership`, REQ-XCH-043, REQ-XCH-045…047). A pin
covers exactly the pinned unit when it lies in the set — a Bereich or Organisationsleitung pin is
that unit alone, not the units below it — and nothing when it does not (REQ-ORG-032). An admin
passes within their own scope: every unit unpinned, the pinned unit pinned. The aggregate access
checks read the
same set: a Logistician grant covering a unit also opens the read and edit of that unit's Lager rows
and refinery orders and the read of its job orders, and a Mission Manager grant the read of its
internal missions and operations (`AccessGateService#canSeeSquadronAsGrantee`, `permitsOwnedRow` with
the role), so the cascade needs no leadership seat to reach a child unit. The lists read the same set
(`RequestScopeResolver#currentScopePredicateGranting(role)`: the membership scope plus the granted
units, a pin narrowing to the pinned unit when it lies in the union): the Lager lists and mission
inventory, the stock levels and their maintainable units, the refinery order lists and the job-order
list, number lookup and material demand take the Logistician grant; the mission picker and search
and the operation lists take the Mission Manager grant. The „nächster Einsatz" banner and the
upcoming-missions widget stay on the own units (REQ-MISSION-008). **Enforced by:**
`GrantCascadeTest`, `GrantCascadeAggregateAccessIntegrationTest`, `OrgUnitCascadeServiceTest`,
`LogisticianPerUnitSurfacesTest`.

Mission Manager powers apply **per unit**: a grant in unit A (own flag, an officer rank, or the
cascaded reach of a Bereich or Organisationsleitung grant) manages A's missions and operations and
those of the units below A, and nothing else; under a pin only the pinned unit's (REQ-ORG-032). A mission or operation **without an owning unit** is managed only by a caller with a
Mission Manager grant in an Organisationsleitung or Bereich unit of the active context (or an admin
without a pin); a squadron Mission Manager does not manage it. An admin manages within their own
scope as well: every mission and operation unpinned, under a pin only the pinned unit's
(`MissionAccessPolicy`, REQ-ORG-032); a mission's owner and co-managers keep managing it under any
pin. Creating an operation requires the grant in the unit the operation is stamped to. Finance
edits and the owner change of an ownerless mission stay with an admin without a pin, beside the
entry's own participant and the mission's owner (REQ-SEC-065).
Mission template management checks the target unit for every list, detail and write request.
Officer reach or a contextual Mission Manager grant in that active owning unit qualifies, subject
to the active pin (REQ-MISSION-035, REQ-ORG-032). A flat role alone grants no unit access.
`isMissionManagerOrAbove` is pin-aware: the grant in the pinned unit, or in any unit when none is
pinned (`RequestScopeResolver#canActAsMissionManagerInActiveContext()`); the frontend gates read it
through `MissionManagerGate`. **Enforced by:** `ScopeKernelTest.MissionManagerGrantTests`,
`MissionAccessPolicyGateTest`, `MissionAccessPolicyPinnedAdminTest`, `OperationServiceTest`,
`MeControllerTest`, `MissionManagerGateTest`.

**A Logistician grant is per unit.** A contextual `LOGISTICIAN@unit` authority (own membership flag,
lead or seat-derived reach) gives reads, lists and actions of **that unit** only; a plain membership
of another unit never adds Logistician powers there, and grants in A and C give exactly A and C
(unpinned: their union, cascade included; pinned: the pinned unit alone, only if it lies in them). The flat
`ROLE_LOGISTICIAN` stays a coarse gate and decides nothing on a target by itself. The per-target
decision is `AccessGateService.canActAsLogisticianIn(unit)` (the Logistician grant set of the active
context contains the unit; a target without a unit is reserved to an admin without a pin), the list
decision is
`currentLogisticianScope()`. It governs the Lager rows of other members (allocation, note,
delivered, stolen, book-out, personal rebook, the stock viewer's `canEdit`), the job-order writes
and handover reports (the responsible unit, SK-queue orders included), the earmarks, the squadron a
material claim is made for, and the refinery order read, edit, delete, store, creation for another member (the stamped unit),
the user order list and the mission order list (own orders plus those of the Logistician units).
`isLogisticianOrAbove` is pin-aware: the grant in the pinned unit, or in any unit when none is
pinned (`AccessGateService#canActAsLogisticianInActiveContext()`, true when `currentLogisticianScope()`
reaches a unit, so the cascade of a Bereich or Organisationsleitung grant applies); the frontend
gates for the inventory, job-order and refinery pages and their write proxies read it through
`LogisticianGate`, and per-object controls follow the backend's per-unit answer. **Enforced by:**
`LogisticianPerUnitSurfacesTest`, `MeControllerTest`, `LogisticianGateTest`,
`LogisticianPinAwareSurfacesMvcTest`.

A contextual grant never lifts a redaction: the personal data of other members is admin-only (REQ-SEC-007).

The same rule binds every **create-stock-for-another-member** path. `POST /api/v1/inventory` and the
per-item receiver of `POST /api/v1/refinery-orders/{id}/store` MUST each authorise the **target**, and so
MUST `POST /api/v1/refinery-orders/users/{userId}`, which reads the target from the path. `POST
/api/v1/refinery-orders` itself has no `owner` override any more (wave 6 of the API cut): its request
record `RefineryOrderCreateRequest` carries no owner, so the order always belongs to the caller. The
target is authorised through
`InventoryAccessPolicy.canManageUserInventory(...)` (published as `BookInPolicy.mayBookInFor`) /
`RefineryAccessPolicy.canManageUserRefineryOrders(...)`, and MUST NOT
substitute a bare `AuthHelperService.isLogisticianOrAbove()` for it. The three paths that took a target
from a body did so until the 2026-08-30 audit, which made them cross-tenant writes by construction; the
per-target refinery entry point had been closed in PR #808 and is the shape the others follow. `POST /api/v1/inventory` additionally refuses `personal = true` for a foreign
target: the write-time stock merge (REQ-INV-026) keys on `personal` and returns the surviving row,
so a personal on-behalf create folded the target's own private rows — amounts, notes, earmarks —
into the response. The specified personal-for-someone-else capability lives in the refinery store
dialog (REQ-INV-035) and is unaffected.

> [!note] One book-in rule, one deliberate difference (2026-10-10, P3-5c)
> The Lager's Einbuchen, the production book-in and the refinery store decide whose Lager they may
> book into through one rule, `StockCommands#requireBookIn` with the shared owner check of
> `BookInPolicy`. The refinery store differs on two points, by design until the owner decides,
> named as `BookInRule.refineryStore()` and pinned by `InventoryStockCommandsTest`: a personal
> book-in for another member passes the owner check alone (REQ-INV-035), and a book-in without a
> named owner (an ownerless refinery order) needs Logistician+. The two other paths refuse the
> first and do not ask for the second.

**Authority resolution is memoised per token, not per request (#1141).** `CustomJwtGrantedAuthoritiesConverter`
runs on *every* authenticated API call, and each miss pays `UserService.syncUser` (a write-capable
transaction) plus ~5–8 SELECTs (user load, `user_roles`, the role permissions, and the
membership read). The memoisation key MUST include the token's `azp` alongside `(sub, iat)`: the
assembly branches on the authorized party for the ingest-gateway short-circuit, so the set is not a
pure function of `(sub, iat)`, and `iat` is a NumericDate in **seconds**, so two tokens for the
same person minted by different clients inside one wall-clock second would otherwise collide. A
memoisation key must be a superset of the inputs the memoised computation reads. A committed role
change evicts every entry of the member (REQ-SEC-088).

The assembled authority collection is memoised in-process keyed on `(sub, token
issuedAt)` for a short window (~30&nbsp;s), so that work is paid once per token issuance instead of on
every fragment refetch / live-sync burst / check-in. Keying on `issuedAt` makes a freshly issued token
(re-login, refresh) a distinct key and therefore a miss, so an authority change takes effect on
re-authentication; within one token's life a mid-token role / permission / approval / membership
change reflects after at most the cache TTL, and never longer than the token lifetime — the
login-path reconciliation is independent of, and far fresher than, the periodic drift-correction
`app.keycloak.sync` (daily 05:00), which only covers users who are not currently logging in. Only
successful results are cached; a token missing `sub`/`issuedAt` bypasses the cache and is always
recomputed.

> **Amended by epic #692 (REQ-SEC-015 / REQ-ORG-015):** Bereich/OL leadership memberships
> (`is_bereichsleiter`/`koordinator`/`operator`, `is_ol_member`) also mint the flat
> `LOGISTICIAN`/`MISSION_MANAGER` authorities **and** contextual `…@orgUnitId` authorities — but one per
> **descendant** Staffel/SK of the leader's scope (Bereich → its children; OL → all), so existing
> per-OrgUnit `@PreAuthorize` SpEL resolves for area leaders without change. This reach is concrete and
> scoped; it grants **no** admin rights.

### REQ-SEC-006 — Multi-user data isolation

Every read/write filters by JWT `sub` unless the caller has an elevated role (`ADMIN`,
`OFFICER`, …). **Enforce this in the service layer, not the controller.**

### REQ-SEC-007 — Peer minimisation & field redaction

> [!important] The mission surface asks for membership, not merely for a login — 2026-09-07
> `getAllMissions` / `searchMissions` gained `isMemberOrAbove()` with this change, and
> `LiveSyncSubscriptionAuthorizer` has always asked for it, but the **detail** read and the
> participant paths were left on bare `isAuthenticated()` — so they were the outlier, not the rule.
> A caller who is authenticated without being a member (the bank roles reach no `KRT_MEMBER` edge in
> the hierarchy) would have read the full peer view of any non-internal mission: the roster, the
> assigned units, the organisation and every participant's payout preference and free-text comment.
> Before ADR-0159 that caller fell into the stricter *outsider* tier, which withheld all of them;
> removing the tier widened what was left.
>
> All four `canSeeMission` gates and all ten `canAccessParticipant` gates now carry
> `@authHelperService.isMemberOrAbove()`. It locks nobody out — `default-roles-basetool` grants
> `KRT Member` to every account Keycloak creates — and it means the mission surface asks one
> question consistently instead of two different ones on adjacent endpoints.
>
> **`createMission` joined them on 2026-09-07**, which makes fifteen. It was the one mission
> endpoint with no scope predicate to carry, so it asked only for a login and was the single
> exception to the invariant this callout states — reachable by `ROLE_INGEST_GATEWAY`, the
> authenticated non-member ADR-0129 introduced. That gateway calls only the two import endpoints, so
> the gate closes a hole rather than a path.

For **every non-admin** — a plain member, a Logistician, a Mission Manager or a seat holder alike, in any unit, pinned or not — another member's record is the peer shape on every surface that returns or embeds a user (user list, search and `get`, mission participants, unit ship owners, hangar, inventory, job-order and refinery owners): `roles`, `permissions`, the Logistician / Mission Manager flags, `joinDate`, `discordLinked` and `lastReadAnnouncementId` are visible to admins only, and no grant lifts that. `description`, display name, rank and squadrons are visible to every member; `username` only when the member has no display name. The projection is done once, in `UserMapper.toDto` (admin and the caller's own record stay full), so a new embedding surface is redacted by default. Sensitive fields
(e-mail, real name, internal orders/items) MUST be explicitly cleared in the controller via a
`cleanup…ForPeer`-style helper to prevent information disclosure. (E-mail is shown only in a user's
own profile — never elsewhere.) The naming convention is enforced structurally by the ArchUnit rule
`peerReadableMissionEndpointsMustRedactPii`.

The member-peer shape is the only tier (ADR-0159): there are no anonymous or role-less `GUEST`
callers to redact for (REQ-SEC-052, REQ-SEC-053), and `MissionPeerRedactor` applies it.

**The mission's owner and managers are visible to everyone who may see the mission**, in the peer shape of
this requirement (names and rank, no admin fields; the username only when no display name is set). They are
no longer limited to a caller who may manage the mission.

> The rule that selects the endpoints was rewritten rather than renamed, and that is the part worth
> reading. It used to select gates carrying **no** `isAuthenticated()` clause — the shape that made
> an endpoint anonymously reachable. Every such gate now has one, so the old predicate would select
> *nothing* and the rule would pass by checking an empty set. It now keys on *which* gate. The
> rewrite immediately found a real leak the old rule could not see —
> `MissionController.joinMission` returned the whole Einsatz, roster included, to the member who had
> just joined.
>
> [!bug] Corrected 2026-09-06 — `canManageMission` **does** admit an ordinary member
> The rewrite above first exempted `canManageMission`, `canManageManagers` and `canChangeOwner`,
> on the premise that a gate requiring leadership returns the unredacted aggregate on purpose. That
> premise is false. All three fall through to `isOwnerOrManager`, which grants on
> `mission.getOwner()` or membership of `getManagers()` **without consulting a role**, and the
> hierarchy declares no `MISSION_MANAGER > LOGISTICIAN` edge either — so creating a mission (which
> only needs `isAuthenticated()`, and makes you its owner) is enough to pass them. The exemption
> covered exactly the audience the peer tier exists for, which is why the guard stayed green over
> twenty-three write handlers that returned the unredacted aggregate to a member below Logistician
> and over the slim unit endpoints and ship picker, where `ShipDto.owner` re-opened REQ-SEC-040 one
> tier up. Only a gate naming a **role or authority** is genuinely out of a peer's reach; those are
> the exemptions the rule keeps.

### REQ-SEC-009 — The member surface

Every caller of the tool is a **member**. There is no cohort below that: an anonymous caller reaches
only the paths REQ-SEC-052 enumerates, and an authenticated token that maps to no application role is
refused with `403 NO_ROLE` (REQ-SEC-053).

`AuthHelperService.isMemberOrAbove()` remains the membership predicate (true for
`ADMIN`/`MISSION_MANAGER`/`LOGISTICIAN`/`KRT_MEMBER`, `Roles.MEMBER_OR_ABOVE`). It is deliberately still a
different question from `isAuthenticated()`: the gap between the two has shrunk to the
PENDING/REJECTED registration and to whatever authority set a future integration introduces, and the
questions that ask about membership — the mission description (REQ-SEC-041), the live-sync rooms —
should keep asking it rather than depending on a refusal happening earlier in the chain.

> **Rewritten 2026-09-06 (ADR-0159).** This requirement used to describe a "deliberately public
> surface" shared by two cohorts — anonymous callers and the `GUEST` role — under the name *mission
> outsider*, and enumerated what they could do: create a job order, browse non-internal missions,
> sign up as a named guest, check in and out, set a payout preference. None of it is true any more.
> The term *outsider* is retired; what replaced it is REQ-SEC-052 (the public surface as a list) and
> REQ-SEC-053 (nothing below member).

### REQ-SEC-008 — Frontend bot protection & silent re-auth

The frontend's `BotProtectionFilter` returns 404 directly for known scanner paths and a bare 400
for a syntactically invalid query string (an empty-named chunk such as `/?=phpinfo()`, which Tomcat's
parameter parser refuses — see REQ-OBS-001 for why that reject must not use `sendError`);
`SsoReAuthenticationEntryPoint` gives legitimate paths with expired sessions a silent
`prompt=none` Keycloak redirect.

Every refusal of the filter (400, 404, 405) is an empty body set without `sendError`, so no error
dispatch renders Spring Boot's default error document and the answer names no framework
(ADR-0424). `/error` is one of the scanner paths: the container's error dispatch reaches it past the
filter, which skips error dispatches, so only a direct request for it is refused.

### REQ-SEC-010 — AJAX CSRF token refresh endpoint

The frontend's session/meta CSRF setup is unchanged (`HttpSessionCsrfTokenRepository` +
`XorCsrfTokenRequestAttributeHandler`). An additive authenticated endpoint `GET /csrf` returns
`{headerName, token}` so the shared `krtCsrf` client (REQ-FE-004,
[`frontend-ajax-mutations.md`](frontend-ajax-mutations.md)) can self-heal a bare-403 write with a
single transparent token refresh + retry. The endpoint sits under the `authenticated()` catch-all —
an anonymous caller is redirected to the OIDC entry point, never handed a token — so it widens no
trust boundary and is not a change to the CSRF repository/handler (ADR-0012). Since 2026-09-06 it
also carries a class-level `@PreAuthorize("isAuthenticated()")`: the catch-all is still what
refuses, but REQ-SEC-052's rule is that no controller's only protection is a matcher two folders
away, and `ArchitectureTest.everyControllerCarriesAGateOfItsOwn` now holds every controller to it.

**Acceptance**

- [ ] `GET /csrf` returns the active header name + token for an authenticated session.
- [ ] `GET /csrf` does not serve a token to an anonymous caller.

**Enforced by:** `CsrfTokenControllerMvcTest` · **Code:** `CsrfTokenController` · **Issues:** #572

### REQ-SEC-011 — Rate-limit client-IP attribution

> [!important] Amended 2026-10-17 (ADR-0272, #2673) — the trust list is two networks, and Spring's
> `ForwardedHeaderFilter` is no longer registered
> `app.rate-limit.trusted-proxies` names the **frontend network** (`172.28.2.0/24`) and the **ingest
> network** (`172.28.8.0/24`) instead of `172.28.0.0/16`. The /16 was the whole container address
> space — the monitoring network, the database networks and every network a future service joins,
> each trusted to speak for any member. After ADR-0268 the backend's possible HTTP peers are exactly
> those two, so the list is now something a reviewer can read against arc42 §7, and a third internal
> caller is a deliberate addition in the change that introduces it.
>
> **`ForwardedHeaderFilter` is removed from `ForwardedHeaderConfig`.** Its only effect here was a
> host/scheme/port rewrite nothing reads, against its documented side effect: a client-chosen
> `getRemoteAddr()` for every component downstream of it. The backend builds **no absolute URL from
> a request** — no `ServletUriComponentsBuilder`, no `fromCurrentRequest*`, no
> `ResponseEntity.created(...)`, no `Location` header, and no read of `getRequestURL()`,
> `getScheme()` or `getServerName()` in `backend/src/main` — and the connector is HTTPS, so
> `isSecure()` is true without a rewrite and HSTS keeps being written. `ClientIpContextFilter` stays
> at the front of the chain with the narrowed list.
>
> **The constraint this creates is written here, because a build failure will not state it.** If the
> backend ever has to produce an absolute URL from a request — a redirect, a `Location` on a 201, a
> link in a payload — it must build it from configuration, or re-register the filter and re-open the
> attribution ordering this decision simplified. `ForwardedHeaderRewriteTest` pins what holds now:
> the peer reaches the application unrewritten, the chain is still readable, and a forwarded header
> from an untrusted peer does not move attribution.

The backend's per-IP / per-endpoint rate limiter (`RateLimitingFilter`) is only meaningful if it can
tell clients apart. Because the backend is a pure resource server reached **only** server-side by the
frontend (no browser hits it directly), the frontend MUST relay the originating client IP on every
outbound backend call as `X-Forwarded-For` (`ClientIpRelayFilter`, snapshotted per request by
`ClientIpContextFilter` and carried across the Reactor hop via the registered `ThreadLocalAccessor`).
The backend honours `X-Forwarded-For` only from its configured `app.rate-limit.trusted-proxies` (the
frontend container). Without the relay every per-IP bucket collapses onto the single frontend
container IP, so one caller can trip a public endpoint's budget for the whole organisation. The relay
never overwrites an existing header and degrades silently to "frontend IP" for background tasks with
no bound request.

**Attribution MUST resolve the chain right-to-left, ahead of `ForwardedHeaderFilter`.** Reading the
*first* hop is only safe while exactly one trusted hop writes the header, which is true of the
frontend relay and of the edge, which overwrites the header with `$remote_addr` for every upstream
(`docker/edge/include/proxy-common.conf`, REQ-SEC-091), and false of any appending proxy, where the
real peer lands on the **right** and everything left of it is client-supplied. The resolver MUST
therefore honour the header only when the immediate peer is a trusted proxy, then walk the chain
from the right, skip trusted hops, and take the first untrusted address, so a proxy added in front
later cannot reopen the hole.

It MUST run **before** Spring's `ForwardedHeaderFilter`. That filter rewrites `getRemoteAddr()` to the
leftmost — client-chosen — entry and hides the header from everything downstream, so a later filter
can neither see the real peer nor re-derive it. Because `server.forward-headers-strategy: framework`
pins it to `Integer.MIN_VALUE`, which nothing can precede, the backend sets the strategy to `none` and
`ForwardedHeaderConfig` re-registers it at `HIGHEST_PRECEDENCE + 1`, one slot behind
`ClientIpContextFilter`. Scheme/host rewriting for problem-detail `instance` URIs, `Location` headers
and HSTS is unchanged. The resolved address and its provenance are published as request attributes;
`RateLimitingFilter` consumes them and MUST NOT re-derive the address itself, so there is one
implementation of the walk rather than one per consumer.

**Acceptance**

- [x] With peer = a trusted proxy and chain `9.9.9.9, 203.0.113.7`, the resolved client is
  `203.0.113.7`; rotating the leading entry does not yield a second rate-limit bucket.
- [x] An untrusted peer's `X-Forwarded-For` is ignored entirely.
- [x] A chain consisting only of trusted hops falls back to the peer and is reported as `peer`.
- [x] Empty elements are skipped. A non-IP token (`unknown`) does **not** throw and is **not**
  trusted: it terminates the walk like any untrusted hop and becomes the resolved client, which
  is the safe direction — treating an unparseable hop as one of our own proxies would let it be
  skipped over.
- [x] The `key_source` label distinguishes a resolved client from a peer fallback, so a collapse
  stays visible without logging an address.
- [x] The framework behaviour the ordering depends on is pinned by a test, so a Spring upgrade that
  changed it would fail rather than silently regress attribution.

**Enforced by:** `ClientIpContextFilterTest`, `ForwardedHeaderRewriteTest`, `RateLimitingFilterTest`
· **Code:** `ClientIpContextFilter`, `ForwardedHeaderConfig`, `RateLimitingFilter` (backend),
`ClientIpContextFilter`, `ClientIpRelayFilter`, `ForwardedHeaderConfig` (frontend)

**Spoofing-resistant attribution at the frontend edge (finding SEC-02).** The relay is only as
trustworthy as the IP the frontend *resolves*. The frontend keeps `server.forward-headers-strategy:
none` and registers `ForwardedHeaderFilter` explicitly (`ForwardedHeaderConfig`, ordered one slot
after `ClientIpContextFilter`) so scheme/host are still rebuilt for the OAuth2 redirect URI and HSTS,
**but** the client IP is resolved on the *raw* headers before that filter runs. The filter reads only
the `X-Forwarded-*` family the edge sends: a standard `Forwarded` header and `X-Forwarded-Prefix`
are hidden from the application and never applied, so neither can move host, scheme, address or
context path (`ForwardedHeaderConfigTest`). A redirect without forwarded headers keeps a relative
`Location` (`server.tomcat.servlet.use-relative-redirects: true`); behind the edge the filter resolves
it against the public origin (`TomcatRedirectLocationTest`). `ClientIpContextFilter`
(at `HIGHEST_PRECEDENCE`) honours `X-Forwarded-For` only when the immediate TCP peer matches
`app.client-ip.trusted-proxies` (prod: `172.28.0.0/16`, the range every pinned container network is
carved from — the edge reaches the frontend through its loopback publish, which arrives from the
gateway of one of the frontend's networks, and the frontend's port admits only the edge's and the
blackbox exporter's client certificates, REQ-SEC-093) and then walks the chain right-to-left, skipping
trusted hops and taking the first untrusted address — the RemoteIpValve algorithm. Because the edge
replaces any client-supplied `X-Forwarded-For` with the true peer alone (REQ-SEC-091), a forged
entry never reaches the frontend — neither this walk nor `ForwardedHeaderFilter`, which takes the
first entry as the remote address — so rotating a forged `X-Forwarded-For` cannot mint a fresh
per-IP bucket per request; a direct (untrusted-peer) connection never has its `X-Forwarded-For`
honoured. The trusted range MUST match the
real network range (override via `APP_CLIENT_IP_TRUSTED_PROXIES`); a mismatch collapses every bucket
onto the edge's address — no leak, but the limiter is ineffective. The edge's own `$remote_addr` is
the real client because the edge runs in the host's network namespace and accepts the connection
itself (ADR-0439); it is never taken from a client-supplied HTTP header.

**Off-servlet-thread coverage (#1130 / #1110).** The relay reads `ClientIpContext` at WebClient
filter-assembly time, so it only fires when that thread-local is present on the thread the exchange
subscribes on. Two paths subscribe off the servlet thread and MUST therefore re-establish the holder:
`ParallelPageLoader` runs a page's independent backend reads on virtual-thread workers and captures /
restores `ClientIpContext` alongside the other relay thread-locals — without it every parallelized
read (missions, hangar, inventory, refinery, bank, job orders) silently re-collapsed onto the single
frontend-container bucket on the async path; and the notification SSE relay's `sseWebClient` carries
`ClientIpRelayFilter` like the request / public clients, so a browser reconnect burst after a redeploy
is attributed per user instead of tripping the shared bucket. A missing capture on either path is the
DOS-1 collapse re-introduced on a code path the request-scoped filters do not reach.

**Acceptance**

- [x] A backend call issued for a browser request carries `X-Forwarded-For` with the real client IP.
- [x] Two distinct clients hitting the same anonymous endpoint consume separate per-IP buckets.
- [x] A client-supplied `X-Forwarded-For` cannot change the resolved/relayed client IP (SEC-02): the
  frontend ignores it unless it arrives from a trusted proxy and always takes the proxy-appended peer.
- [x] A backend read fired through `ParallelPageLoader`'s virtual-thread worker, and the notification
  SSE relay, both carry the real client IP rather than the frontend-container IP (#1130 / #1110).
- [x] Both order-create variants — `POST /api/v1/orders` and the heavier item-order
  `POST /api/v1/orders/items` (which derives materials from blueprints and takes a table-wide
  pessimistic lock) — share the tight per-endpoint `order-create` budget. The rule lists both paths
  explicitly because `RateLimitingFilter`'s `PathPattern` uses exact-segment matching, so the parent
  `/api/v1/orders` alone does not cover the `/items` child. Both required a login since ADR-0149;
  the per-IP budget is kept rather than deferred to the subject bucket, because an authenticated
  caller still arrives from an IP and the endpoint's cost is what the tight budget is about.
- [x] The frontend's `ForwardedHeaderFilter` applies only `X-Forwarded-*`; a standard `Forwarded`
  header and `X-Forwarded-Prefix` change nothing the application sees.

**Enforced by:** `ClientIpRelayFilterTest`, `ClientIpContextFilterTest`, `ParallelPageLoaderTest`,
`RateLimitingFilterTest` (`order-create` rule covers the `/orders/items` child path),
`ForwardedHeaderConfigTest`, `TomcatRedirectLocationTest`
· **Code:** `ClientIpRelayFilter` / `ClientIpContextFilter` / `ClientIpProperties` /
`ForwardedHeaderConfig` / `RateLimitingFilter.resolveClientIp` / `ParallelPageLoader` /
`WebClientConfig.sseWebClient` · **Issues:** security audit DOS-1, SEC-02, #1130, #1110

### REQ-SEC-012 — Re-authentication on lost frontend OAuth2 token

The approval/role refresh and consent filters preserve direct and wrapped session-loss signals
before MVC. They share the login handoff: HTML navigation receives the context-relative login
redirect, AJAX/JSON/fetch receives `401` with `X-Reauthenticate` and the mirrored JSON contract, and
SSE receives one `reauth` event. A failed refresh writes no successful-sync timestamp. Authentication,
logout, legal/error and other gate-exempt paths remain reachable; WebSocket upgrades retain their
separate subscription authorization and reconnect policy. An upgrade that went through without a
usable token captures no authorities, member id or token, so its socket joins authentication-only
live-sync rooms alone (REQ-FE-015).

The frontend's login and consent navigation both use the strict shared same-origin path validator.
Scheme-relative, slash/backslash and whitespace targets are rejected; invalid login targets use the
fixed Keycloak login path, and invalid consent targets do not navigate. OAuth client freshness entries
expire automatically at token freshness expiry or five minutes, whichever is earlier, and a destroyed
Spring Session invalidates its entries. Capacity eviction removes individual entries; per-session
single-flight refresh remains mandatory (`SingleFlightAuthorizedClientManagerTest`, ADR-0369).

When a frontend &rarr; backend call fails with Spring Security's `ClientAuthorizationException`
(`client_authorization_required`, or a refresh-grant `invalid_grant` after a revoked/rotated refresh
token) the user MUST be bounced through a fresh Keycloak login rather than shown an empty page / 500
or a stack-trace log flood. Because the exception is a `RuntimeException` (not an
`AuthenticationException`) it bypasses `SsoReAuthenticationEntryPoint` (REQ-SEC-008), so it is handled
explicitly at the MVC boundary: `BackendApiClient` rethrows it as `ReauthenticationRequiredException`
(logged at DEBUG, no stack trace) and `GlobalExceptionHandler` answers an HTML navigation with a
`302` to `/oauth2/authorization/keycloak` and an AJAX caller with a `401` carrying the
`X-Reauthenticate` header (mirrored in the JSON body) so the shared `krtFetch`/`krtReauth` client
redirects the window; the notification SSE relay pushes a `reauth` event for the same effect. The
exception is added to the Resilience4j `ignoreExceptions` so it is neither retried nor counted toward
the circuit breaker. This — and all other backend-call resilience (bulkhead, time limiter, retry,
circuit breaker) — is applied in a **single pass at the WebClient exchange filter** on the
`backendApi` instance; the formerly redundant method-level `@Retry`/`@CircuitBreaker` AOP layer on
`BackendApiClient` (a separate `backend` instance) was removed (ADR-0032).

**2026-07-07 — the entry point must not clobber the saved authorization request on background
requests (#1137).** `SsoReAuthenticationEntryPoint` (REQ-SEC-008) is the entry point for *genuinely
unauthenticated* requests (an `AuthenticationException`, distinct from the
`ClientAuthorizationException` token-loss path above). It MUST discriminate request type: only a
**top-level navigation** (`Sec-Fetch-Mode: navigate`, or — for pre-fetch-metadata clients — a request
with no XHR/JSON/SSE marker) commences the `prompt=none` silent-SSO `302`. Every **background** request
— a `fetch`/XHR write, the `EventSource` stream, a WebSocket handshake (`Sec-Fetch-Mode` ≠ `navigate`,
or the `X-Requested-With: XMLHttpRequest` / `Accept: application/json` / `Accept: text/event-stream`
fallback) — MUST instead receive a `401` carrying the `X-Reauthenticate` header (mirroring the
token-loss AJAX contract) and MUST NOT be redirected. Rationale:
`HttpSessionOAuth2AuthorizationRequestRepository` stores exactly one saved authorization request per
session, so redirecting a background call overwrites the slot the user's genuine navigation needs, and
the interactive re-login then fails with `authorization_request_not_found` — a nondeterministic
mid-session lockout whenever any app tab (its SSE auto-reconnect in particular) stays open after
session loss. The JS side needs no change: `krtFetch.maybeReauthenticate` and `notifications.js`
already turn a `401 + X-Reauthenticate` into one controlled window redirect.

To stop the in-session refresh race that produces this (parallel page + SSE + poll requests each
replaying the same refresh token, which Keycloak's rotation + reuse detection then revokes — see
`INGEST_KEYCLOAK_SETUP.md` step 4), the `OAuth2AuthorizedClientManager` is wrapped in a
`SingleFlightAuthorizedClientManager` that serialises refreshes per session and serves a
short-lived freshness cache, issuing at most one refresh-token grant per expiry window. The
single-flight key MUST resolve consistently per session — the session id is recovered from
`RequestContextHolder` when the OAuth2 filter did not attach the servlet request, so the same
session never splits across stripes and the principal fallback is reserved for request-less calls.
The long-lived notification SSE relay (`/notifications/stream`, a 30-minute `SseEmitter`) obtains its
bearer **once, at stream open, on the servlet thread, through the single-flight
`OAuth2AuthorizedClientManager`** — an `OAuth2AuthorizeRequest` for `keycloak` carrying the
principal and the servlet request and response as attributes — so an access token that lapsed while
the member was idle is refreshed before the stream is opened, exactly as a page request would refresh
it, and the rotated client is written to the session at that moment (`FlushMode.IMMEDIATE`). It MUST
NOT refresh at any later point of the stream's life: the relay uses a dedicated `sseWebClient` built
**without** the `oauth2Configuration()` filter and sets the obtained bearer as a plain `Authorization`
header, so the upstream call can never reach
`ServletOAuth2AuthorizedClientExchangeFilterFunction.reauthorizeClient` — which would call
`authorize(...)` *unconditionally*, deferred onto `boundedElastic`, against a snapshot captured at
stream open. A relay that reads the authorized client **directly** from the
`OAuth2AuthorizedClientRepository` never refreshes, and so hands the backend an expired bearer after
five idle minutes (a `401`, until the next page request or poll refreshed the session); a hand-rolled
refresh beside the manager would be the concurrent double refresh this requirement exists to prevent.
When the manager returns no client or no access token, or throws (a refresh the provider rejects,
`client_authorization_required`), the relay fails soft: it completes the stream without calling the
backend, and the unread-count poll drives re-authentication. The single-flight freshness
margin (`EXPIRY_SKEW`) MUST be ≥ the `RefreshTokenOAuth2AuthorizedClientProvider` clock skew (Spring's
default is 60s), so a freshness-cache hit never serves a token the provider would itself refresh.
Single-flight is JVM-local; horizontally-scaled deployments previously relied on `Refresh Token Max
Reuse > 0` on Keycloak for the residual cross-instance race. `offline_access` MUST NOT be re-added to
paper over this (audit finding L-4). See ADR-0019 (and its 2026-06-18 amendments).

**2026-06-18 — the root mitigation is on Keycloak, not in code.** Three iterations of the code-side
single-flight / relay hardening above did not stop the cascade in production. The failing
refresh-token grant surfaces on the **ordinary** page-render and unread-count-poll path (frontend
stack: `HomeController` → `BackendApiClient` → `ReauthenticationRequiredException` →
`ClientAuthorizationException` → `SingleFlightAuthorizedClientManager.authorize`), not only on the SSE
relay, while the backend stays healthy (every `GET /api/v1/missions/next` that reaches it returns
`200`). Keycloak logged the full reuse-detection chain on one SSO session —
`REFRESH_TOKEN_ERROR reason="Stale token"` → `"Session doesn't have required client"` →
`"refresh token issued before the client session started"`. (The event field
`client_auth_method="client-secret"` reflects the client's default `clientAuthenticatorType`
attribute, not secret-based authentication — `basetool-frontend` is a **public** client,
`publicClient: true`; the public→confidential migration is ADR-0001, implementation pending.
*Note 2026-09-28: that was the state at the time; ADR-0001 was implemented on 2026-09-23 and the
client is confidential on production since 2026-09-25, REQ-SEC-069.*) Because
the frontend is a **server-rendered Spring BFF** whose refresh token is held only in the Redis-backed
Spring Session and never reaches the browser, refresh-token rotation + reuse detection — whose purpose
is to bound the damage of a refresh token leaking from an *untrusted* client environment (browser /
SPA / native) — adds little here while being the **direct cause of the session revocations** under the
BFF's unavoidable concurrent-refresh race. The realm-wide control is therefore turned **off**
(`Revoke Refresh Token = Off`; realm-export `"revokeRefreshToken": false`): a replayed or duplicate
online refresh token is no longer treated as stale-token reuse, so the SSO session is not revoked and
the homepage no longer shows "Fehler beim Laden der Einsätze". The `SingleFlightAuthorizedClientManager`,
the SSE relay's filter-free upstream call and the `EXPIRY_SKEW ≥ 60s` invariant above are **retained as
defense-in-depth** but are no longer load-bearing. Consequence to weigh: rotation/reuse-detection no
longer protects the persisted desktop-extractor refresh token — the runbook already records this as a
reversible, ingest-independent operator lever (`INGEST_KEYCLOAK_SETUP.md`). See ADR-0019
(2026-06-18 amendment #4).

**2026-06-20 — a second, rotation-independent root cause: the `scope` request param leaking into
the grant.** Production still showed "Fehler beim Laden" after rotation was turned off, but the
Keycloak event was a different one: `REFRESH_TOKEN_ERROR error="invalid_request" reason="Invalid
scopes: all"` (and `"Invalid scopes: mine"`), surfacing in the frontend as
`ClientAuthorizationException [invalid_scope]` out of `RefreshTokenOAuth2AuthorizedClientProvider`.
The values `all` / `mine` are the job-orders **"Staffel" filter** (`joborder/orders-index.html`, radio
buttons `name="scope"` `value="mine|all"` — "Eigene Staffel" / "Alle Staffeln"), not OAuth scopes.
The cause is a Spring footgun: `DefaultOAuth2AuthorizedClientManager`'s default
`contextAttributesMapper` copies a request parameter literally named `scope` into
`OAuth2AuthorizationContext.REQUEST_SCOPE_ATTRIBUTE_NAME`, which the refresh provider then sends to
Keycloak as the requested scope of the **refresh-token grant**. So any token refresh that coincides
with a request carrying `?scope=all|mine` is rejected with `invalid_scope`, and the SSO session is
bounced into re-authentication — intermittently, because only a refresh that lands on such a request
is poisoned (a no-`scope` background poll refreshes cleanly, which is why a reload "after a bit"
recovers). The frontend never requests scopes dynamically (they are fixed on the `keycloak` client
registration), so the manager's `contextAttributesMapper` is overridden to return an empty map
(`WebClientConfig.NO_REQUEST_DERIVED_ATTRIBUTES`), severing the request-parameter → OAuth-scope path
entirely. This is orthogonal to the rotation/reuse-detection mitigation above and to single-flight;
it MUST hold regardless of either.

**2026-07-20 — a third, rotation-independent cause: the token backchannel reused an edge-reaped
keep-alive socket.** With rotation off and the `scope` leak severed, an intermittent forced re-login
remained; its cause is transport, not protocol. The frontend's `authorization_code` and
`refresh_token` grants call Keycloak's token endpoint, whose URL derives from the public `issuer-uri`,
so they hairpin **out through the public edge** (then NPM, now the native nginx edge; on the rootless
host ADR-0196 aliases the public name to the container gateway) — unless REQ-SEC-087 moves them
onto the internal connector. Spring Security 7's default `RestClient`
token-response clients run on reactor-netty's **global** connection pool which — unlike the app's own
`frontend-pool` / `frontend-sse-pool` (ADR-0078) — has **no idle eviction** (verified from the shipped
bytecode). The edge reaps idle keep-alive sockets after ~60–75 s, so a refresh grant reusing one fails
with reactor-netty's `PrematureCloseException`, surfacing as an intermittent auth-path 5xx / forced
re-login (the `refresh_token` grant is the hot, exposed path — every active session refreshes on
access-token expiry). Both token-response clients are given a dedicated, idle-evicting pool
(`frontend-oauth-pool`, `maxIdleTime` 20 s below the edge keep-alive, `evictInBackground` 10 s,
`metrics(true)`) by replacing **only** the token client's `RestClient` transport — its
`FormHttpMessageConverter` + `OAuth2AccessTokenResponseHttpMessageConverter` and the
`OAuth2ErrorResponseErrorHandler` are preserved, and **no** retry is added (a retry would replay the
refresh token and trip reuse detection). It is a transport-only change, orthogonal and neutral to
rotation, single-flight and the scope-leak fix (ADR-0115).

**Acceptance**

- [ ] A `client_authorization_required` on an HTML navigation redirects (302) to the Keycloak login
  flow instead of rendering an empty page / 500.
- [ ] The same failure on an AJAX call returns `401` with an `X-Reauthenticate` header and the
  client redirects the window.
- [ ] A burst of concurrent same-session authorize calls issues exactly one refresh-token grant,
  including when some callers lack the attached servlet request (session id recovered from context).
- [ ] The notification SSE relay obtains its bearer at stream open through the single-flight
  `OAuth2AuthorizedClientManager` (handing it the servlet request and response), so an expired token
  is refreshed first; it relays that bearer as a plain `Authorization` header over a WebClient with
  no OAuth2 exchange filter, never refreshes afterwards, and fails soft when no token can be
  obtained.
- [ ] `EXPIRY_SKEW` ≥ the refresh provider's clock skew (60s) so a freshness-cache hit never serves a
  token the provider would refresh.
- [ ] `ClientAuthorizationException` is not retried and does not open the backend circuit breaker.
- [ ] The `basetool` realm has `Revoke Refresh Token = Off` (`"revokeRefreshToken": false`), so a replayed
  or duplicate online refresh token does not trip reuse detection and does not revoke the SSO session.
- [ ] An application request parameter named `scope` (e.g. the job-orders Staffel filter's
  `scope=all|mine`) never reaches Keycloak as the refresh-token grant scope: the
  `DefaultOAuth2AuthorizedClientManager` `contextAttributesMapper` returns an empty map, so a token
  refresh coinciding with such a request is not rejected with `invalid_scope`.
- [ ] An unauthenticated **background** request (`Sec-Fetch-Mode` ≠ `navigate`, or an
  `X-Requested-With: XMLHttpRequest` / `Accept: application/json` / `Accept: text/event-stream`
  fallback) to `SsoReAuthenticationEntryPoint` returns `401 + X-Reauthenticate` and is NOT redirected,
  leaving the session's single saved OAuth2 authorization request untouched; a top-level navigation
  still commences the `prompt=none` silent SSO and sets the `SSO_ATTEMPTED` loop-guard cookie.
- [ ] The frontend OAuth2 token backchannel (login `authorization_code` and recurring `refresh_token`
  grants) runs on a dedicated reactor-netty pool (`frontend-oauth-pool`) whose idle eviction is below
  the edge keep-alive, so a refresh does not reuse an edge-reaped socket and fail with
  `PrematureCloseException`; the `RestClient` transport swap preserves the form-request +
  token-response converters and the OAuth2 error handler (a real `refresh_token` grant still
  round-trips) and adds no retry that would replay the refresh token (ADR-0115).

**Enforced by:** `SingleFlightAuthorizedClientManagerTest`, `OAuth2ScopeRequestParamLeakTest`,
`WebClientConfigOauthTokenPoolTest`, `NotificationPageControllerStreamTest`,
`GlobalExceptionHandlerTest`, `BackendApiClientResilienceTest`, `SsoReAuthenticationEntryPointTest`
· **Code:** `SingleFlightAuthorizedClientManager`, `WebClientConfig`,
`ReauthenticationRequiredException`, `BackendApiClient`, `GlobalExceptionHandler`,
`NotificationPageController`, `SsoReAuthenticationEntryPoint`, `krt-fetch.js` · **Issues:**
ingest-rollout regression, #1137 · **ADR:** ADR-0019, ADR-0115

### REQ-SEC-013 — Frontend role checks read the Authentication token, not the OidcUser principal

Frontend membership/role predicates (e.g. the member-only mission finance/refinery gate) MUST read
the request `Authentication`'s authorities — the same source `sec:authorize` and `@PreAuthorize`
consult — via `FrontendAuthHelperService`, never the `@AuthenticationPrincipal OidcUser`'s own
`getAuthorities()`. The login maps no role from the OIDC token (REQ-SEC-088);
`BackendRoleSyncFilter` puts the backend's `ROLE_*` onto the `OAuth2AuthenticationToken`, and only
rebuilds the `OidcUser` principal when the set changed, so a check that reads the principal can
miss them. The mission-detail finance gate (`MissionPageController.isMemberOrAbove`)
regressed exactly this way: it read the principal, so the "Finanzen" panel silently collapsed
(database rows intact, backend returning `200`) for any session whose one-shot role sync had been
skipped, while the panel chrome still rendered because the template's `sec:authorize` correctly read
the token.

`BackendRoleSyncFilter` (which enriches the principal with backend-DB roles/permissions) MUST stamp a
session as synced (`BACKEND_ROLES_SYNCED_AT`) only when the `/api/v1/users/me` read genuinely
succeeded. A Resilience4j fallback (`null`, no exception) or a thrown error MUST leave the stamp
unset so the next request retries, rather than poisoning the session with an under-privileged
principal.

**Session-cached authorization state MUST be TTL-refreshed, never pinned for the session's
lifetime** (ADR-0122). Both values the filter caches are decided by an admin *mid-session*, and an
authenticated session lives 720 h (REQ-SEC-025), so a one-shot resolve can never observe the
decision:

- The **approval verdict** (`BACKEND_APPROVAL_STATE`) is cached with its read time
  (`BACKEND_APPROVAL_CHECKED_AT`). `ACTIVE` is terminal — the backend only ever decides a still-
  `PENDING` registration — and stays cached; a non-terminal `PENDING`/`REJECTED` verdict expires
  after 15 s, so an approval reaches a live session without a re-login (REQ-SEC-017).
- The **role sync** repeats every 60 s, and immediately when the filter observes the
  `PENDING → ACTIVE` transition, so a role, permission or org-unit membership granted after login
  reaches the principal without a new session. It reads `/api/v1/users/me`, where roles,
  permissions and org-unit memberships are all written locally, so each lands within the interval.
- **Static assets skip the filter body**, so the two refreshes cost roughly one backend read per
  interval per session rather than one per page asset.
- A backend read that fails MUST leave the cached verdict and its stamp untouched (retry on the next
  request), never downgrade a known verdict.

The sync **reconciles in both directions** — it grants what the backend reports and revokes what it
no longer reports — so the frontend principal converges on the backend's authority set instead of
drifting from it. The removal rule is asymmetric by ownership (ADR-0122):

- **`ROLE_*`** — the backend response is authoritative for the whole vocabulary; a role it no longer
  reports is dropped. Its `user_roles` are what its own `@PreAuthorize` gates read, so keeping such
  a role only renders UI that 403s.
- **Every other authority** — revocable only when a *previous* sync asserted it, tracked in
  `BACKEND_SYNCED_AUTHORITIES`. Permission strings carry no prefix and are indistinguishable from the
  login-owned `OIDC_USER` / `SCOPE_*` authorities, so this rule makes stripping one of those
  structurally impossible.
- A response carrying no role (or no permission) list asserts nothing and MUST revoke nothing —
  silence is never "everything withdrawn". Likewise a failed read changes no authority at all.

Revocation is **not** immediate in the frontend and the frontend is not the access boundary: a
role or an org-unit membership leaves the principal within the re-sync interval. The boundary
remains the backend, which evicts a member's cached authorities on a role change (REQ-SEC-088);
anything else that must revoke instantly needs the session terminated.

**Acceptance**

- [ ] `FrontendAuthHelperService.isMemberOrAbove()` is true for any member/elevated `ROLE_*` on the
  Authentication token and false for a missing context. The anonymous and role-less-`GUEST` cohorts
  it also excluded no longer reach it: neither can hold a session (REQ-SEC-052, REQ-SEC-053).
- [ ] A member's `GET /missions/{id}` triggers the member-only finance-entries fetch.
- [x] `BackendRoleSyncFilter` does not stamp `BACKEND_ROLES_SYNCED_AT` when `/api/v1/users/me`
  returns `null` or throws; it does stamp it when the read succeeds.
- [x] A cached `ACTIVE` verdict is never re-read; a cached `PENDING` verdict is re-read once its
  15 s interval has elapsed and not before, and observing `→ ACTIVE` drops the role-sync stamp so
  the unlocked authorities are pulled on that same request.
- [x] The role sync re-runs once its 60 s interval has elapsed and is skipped inside it.
- [x] A static-asset request performs no backend read at all.
- [x] A `ROLE_*` the backend no longer reports is removed from the principal; a permission is
  removed only when a previous sync asserted it; `OIDC_USER` / `SCOPE_*` survive every sync; and a
  response with a `null` role/permission list revokes nothing.

**Enforced by:** `FrontendAuthHelperServiceTest`, `BackendRoleSyncFilterTest`,
`MissionPageControllerMvcTest` · **Code:** `FrontendAuthHelperService`, `MissionPageController`,
`BackendRoleSyncFilter` · **Issues:** mission-finance-panel regression, post-approval double
re-login · **ADR:** ADR-0122

### REQ-SEC-014 — Encrypted transport to Keycloak (no cleartext edge)

Production Keycloak MUST serve **HTTPS only** — `--http-enabled=false --https-port=18443`, with the
shared bind-mounted `keystore.p12` (its own leaf from the internal CA once REQ-SEC-070 is rolled
out) — so neither edge that reaches it is cleartext:

- **edge &rarr; Keycloak:** the native nginx edge (ADR-0162) terminates the public Let's Encrypt
  cert and re-encrypts to `https://keycloak:18443`, serving Keycloak under `/auth` on the app origin
  (ADR-0166). The hop is mutual TLS 1.3: the edge **verifies** the upstream certificate against the
  internal CA and presents its own leaf `edge`, which Keycloak's `--https-client-auth=required`
  demands (`docker/edge/include/upstream-tls.conf`: `proxy_ssl_verify on`, `proxy_ssl_certificate`;
  `proxy_ssl_name keycloak` in `include/upstream-keycloak.conf`; REQ-SEC-093).
- **backend &rarr; Keycloak (admin/user-sync):** `KeycloakService` calls `https://keycloak:18443`
  directly over the isolated `net-backend-keycloak` network, pinning the self-signed cert via the
  `keycloak-trust` Spring SSL bundle (mirrors the frontend/ingest `backend-trust` approach, audit
  finding M-13). Unlike the relay clients that pin `backend-trust` without a hostname check, the
  admin client keeps **hostname verification ON**, so the cert's SAN MUST include `dns:keycloak`.
  The pinned request factory (`KeycloakTrustSupport`, shared by the admin client and the internal
  JWKS decoder) speaks HTTP/2 over TLS 1.3, presents the backend's own leaf (REQ-SEC-093) and is
  bounded by the connect and read timeouts of `RestClientConfig` (5 s / 30 s), so a hung Keycloak
  cannot hold a request thread unbounded; the ingest copy uses 5 s / 10 s.
  The JDK `HttpClient` API cannot disable hostname verification per client, but a trust manager
  can — JSSE does endpoint identification inside an `X509ExtendedTrustManager` — and that is how
  the ingest relay, on the same JDK client, keeps its no-hostname-check `backend-trust` posture
  (ADR-0204). The Keycloak admin client does not use it: verifying the name here is the intent.

The management/health interface (port 9000) inherits the HTTPS listener's TLS 1.3, keystore and
required client certificate (REQ-SEC-093). The image ships no TLS client, so the container
healthcheck runs `ManagementHealthProbe` from the provider jar on the image's JVM, presenting
Keycloak's own leaf. The port is never published on the host and never on an edge proxy network,
and the edge answers `/auth/health` and `/auth/metrics` with `404` (`conf.d/10-frontend.conf.template`);
the **prod** Keycloak joins the isolated `net-monitoring-scrape` network, where Prometheus scrapes
`https://keycloak:9000/metrics` with its own leaf. Dev/test are exempt (Keycloak stays HTTP; the
admin URL is plain HTTP and no `keycloak-trust` bundle is defined, so `KeycloakService` falls back
to the default client).

Since **ADR-0090** the two internet-facing Spring Boot modules (`frontend`, `ingest`) — and since
**ADR-0134** the backend too — adopt the same "management interface on an internal-only port, never
host-published nor edge-proxied" pattern in prod: `/actuator/**` moves to a dedicated
`management.server.port` (backend `11271`, frontend `18091`, ingest `11272`, HTTPS via the shared
keystore) reachable only from the internal networks that need it (`net-monitoring-scrape`, and
`net-backend-frontend` for the frontend's backend-health probe) and the container-local health
check (the Quadlet `HealthCmd`), so their public connectors expose no Actuator at all; the edge
additionally answers `/actuator` with `404`. See `REQ-OBS-005` (amended) for the authoritative rule.

**The monitoring plane has no cleartext hop.** Prometheus→exporters, Grafana→datasources,
Alloy→Loki/Tempo, the app/Keycloak OTLP span push to Alloy and the `keycloak:9000` metrics scrape
are mutual TLS 1.3 against the internal CA like every other internal connection (REQ-SEC-093,
REQ-OBS-008, ADR-0439).

**Acceptance**

- [ ] In prod, Keycloak exposes no plain-HTTP listener; the public `/auth` path works through the
  edge over verified TLS.
- [ ] The backend user sync succeeds against `https://keycloak:18443` with hostname verification on
  (cert SAN carries `dns:keycloak`).
- [ ] Keycloak reports `healthy` (the HTTP management healthcheck still passes after the HTTPS flip).
- [ ] With no `keycloak-trust` bundle (dev/test), `KeycloakService` builds and talks plain HTTP.

**Enforced by:** `KeycloakServiceTest` · **Code:** `KeycloakService`, `application-prod.yml`
(`spring.ssl.bundle.jks.keycloak-trust`), `docker-compose.yml` (`keycloak` command, backend
`KEYCLOAK_ADMIN_URL` — rendered into `quadlet/systemd/keycloak.container` and
`quadlet/env.d/*.env.tmpl` by `scripts/generate-quadlet.py`), `docker/edge/include/upstream-keycloak.conf`
· **Runbook:** [`deployment.md` &rarr; Internal keystore and certificate rotation](../deployment.md#internal-keystore-and-certificate-rotation)

### REQ-SEC-043 — The Keycloak user sync MUST page the full user list before reconciling deletions

`UserSyncTask` reconciles local users against Keycloak through `UserSyncService.syncFromKeycloak`:
after syncing every fetched user it calls `UserReconciliationService.markMissingUsers(presentInKeycloak)`,
which flags every local user whose Keycloak id did **not**
appear in the run as no-longer-in-Keycloak. That reconciliation is only safe if the fetched set is the
**complete** Keycloak user list. The Admin API `GET /users` endpoint caps each response at a server-side
maximum (~100 by default), so `KeycloakService.fetchUsers(knownDiscordLinkedIds)` MUST
page through `first`/`max` (`app.keycloak.sync.page-size`, default 100, bounded 1–1000) until a
short/empty page signals the end.

A single unpaged call returns only the first page, so every user beyond the cap would be wrongly marked
missing — a silent soft-delete of real members. Fetching the page is a prerequisite of the
reconciliation, not an optimisation; the two must never diverge.

**The sync reads no role (REQ-SEC-088).** Roles are held in `user_roles` and written by the
Basetool, so the roster annotates each account with its enabled state, names, e-mail and Discord
link only. The roster page and the per-user reads need `view-users`; a `401`/`403` is logged with
that hint (naming the service account) rather than the generic fetch-failure message, so the daily
failure is diagnosable from one log line. See [`docs/keycloak/README.md`](../keycloak/README.md) for
the grant command.

**Admin API audience and scope are required alongside the realm-management roles.** The `backend-service` client has
`kc-admin-api` as a default client scope, so its client-credentials access tokens carry the realm's
Admin REST API audience and the `kc-admin-api` scope claim. Keycloak 26.8.2 requires both for custom
Admin API clients. REQ-OPS-033's provisioner assigns the existing built-in scope; it does not disable
Keycloak's audience check or grant that scope to browser, gateway or exchange clients. The generated
sandbox/E2E realms enforce the same assignment and mapper, and the disconnect E2Es exercise the
real protected Admin API.

**The reconciled set is what the fetch reported, never what reconciled successfully.** The run
swallows a per-user `syncUser` failure so one bad row cannot abort the roster -- correct, and it must
not also cost that row its presence. `UserSyncService` therefore collects each fetched id **before**
attempting to reconcile it, and hands that set to `markMissingUsers`. Collecting the ids only on
success made a transient failure indistinguishable from an upstream deletion, and soft-deleted a
member who was present and enabled in the realm; because `in_keycloak` is read as presence by the
member administration, an admin was then offered the hard-delete action on an active member's row
(#1825, found in production 2026-09-09 -- the delete itself was still refused by REQ-DATA-008's
fail-closed probe, so the cost was misdirection rather than data loss). Every such failure is counted
(`basetool_user_sync_failures_total`, untagged per REQ-OBS-011) and alerted
(`UserSyncPerUserFailure`), because a row that throws once throws every run and never self-heals.

**Acceptance** (`KeycloakServiceTest`): with a page size of 2 and three users across two pages,
`fetchUsers` returns all three, the first request binds `first=0&max=2`, and the second advances to
`first=2`; the Discord link is read only for users not yet linked locally; and a failed token or
roster read yields an empty result and increments the `basetool_keycloak_sync_fetch_failures_total`
counter.

**Acceptance** (`UserSyncServiceTest`): a user whose `syncUser` throws is still carried in the set
handed to `markMissingUsers`; a user the fetch never reported is not; the returned count stays the
number of users that reconciled successfully; and each failure increments
`basetool_user_sync_failures_total`.

**Enforced by:** `KeycloakServiceTest` · `UserSyncServiceTest` · **Code:**
`KeycloakService.fetchAllUsers`, `KeycloakService.fetchRealmRoleNames`,
`KeycloakService.fetchRoleMemberships`, `KeycloakService.fetchDefaultRoleGrants`,
`KeycloakService.logFetchFailure`,
`KeycloakSyncProperties.pageSize`, `UserSyncService.syncFromKeycloak`,
`UserReconciliationService.markMissingUsers`, `UserSyncTask` · **Issues:** #1825

### REQ-SEC-015 — Bereich/OL leadership grants officer-equivalent reach, never admin rights

The org hierarchy (REQ-ORG-014) introduces Bereich and OL leadership whose access **cascades** down to
subordinate units (REQ-ORG-015). This is a security-load-bearing carve-out, so the invariant is pinned
here:

- A Bereich/OL leadership principal gets **officer-equivalent reach** over its scope as a **concrete
  `memberOrgUnitIds` union** (and matching contextual authorities) — it MUST **never** route through the
  `adminAllScope=true` branch and MUST **never satisfy `isAdmin()`**. Every `hasRole('ADMIN')` gate
  (admin area, SK lifecycle, system settings, stammdaten, bank admin/audit) stays
  closed to it.
- **Strict silo:** a Bereichsleitung sees/edits only its own Bereich's descendants; only the OL crosses
  Bereiche. No peer-Bereich access, even read-only.
- **ArchUnit-whitelist obligation:** the list-keyed rule `staffelScopedServicesMustWireOwnerScopeOrAuthHelper`
  (class literals since REQ-SEC-073) checks only the classes in its list; **every** new scoped
  service added by the restructure MUST be added to it in the same PR. Write endpoints are covered
  by the `@TenantScoped` marker rule (`TenancyGuardTest`, REQ-ORG-028), so no new write endpoint of
  a controller writing tenant data ships ungated.

**Acceptance**

- [x] An OL/Bereich principal fails `isAdmin()` and is rejected by every `hasRole('ADMIN')` gate.
- [x] A Bereichsleitung is denied another Bereich's data (lists and detail gates).
- [x] A new scoped controller/service is caught by the ArchUnit scope/whitelist rules (a deliberately
  ungated one fails the build).

**Enforced by:** `ScopeKernelTest` (`CascadingScopeTests`: `cascade_neverSetsAdminAllScope`,
strict-silo foreign-unit denial, OL concrete-union) and `OrgUnitCascadeServiceTest`;
`ArchitectureTest` — `cascadeServiceMustNotConsultTheSecurityContext` (the cascade can never branch on
admin status, so it can never grant admin), the `staffelScopedServicesMustWireOwnerScopeOrAuthHelper`
whitelist (incl. the new `OrgUnitBankAccessService`); `TenancyGuardTest`'s write-gate rule
(a new ungated scoped endpoint fails the build); and the `OrgHierarchyVisibilityMatrixE2eTest` cross-Bereich
matrix on the ephemeral stack (Phase 7, `e2e`-label-gated) · **ADR:**
[ADR-0026](../adr/0026-cascading-scope-without-admin.md) · **Issues:** #692, #696, #700.

#### Officer reach per leadership seat (ADR-0300)

Officer-equivalent reach is **the** officer reach: there is no separate officer role to be
equivalent to (REQ-SEC-004). Every leadership seat yields it, through the one reach computation
(`confersOwnUnitOfficerReach` and `OrgUnitCascadeService.cascadedOfficerReach`):

| Seat | Officer reach |
| --- | --- |
| Staffelleiter, Kommandoleiter, stellv. Kommandoleiter, Ensign | their own Staffel |
| SK lead | their own SK |
| Bereichsleiter, Bereichskoordinator, Bereichsoperator | the Bereich and its direct children |
| OL member | every org unit |

- **The invariants above hold for every seat**, squadron ranks included: the reach is a concrete
  union, never `adminAllScope=true` (ADR-0048's read-only unit-overview exception aside), never
  `isAdmin()`, and strict silo between Bereiche.
- **No reach from membership alone.** `RequestScopeResolver.currentOversightScope()` no longer adds
  every Staffel membership of a role holder: a member gets officer power only in the units their
  seats reach.
- **A seat confers reach only while its holder holds `KRT Member`.** An appointment of a member
  without it is refused with `409 LEADERSHIP_SEAT_REQUIRES_KRT_MEMBER` — every seat-writing path of
  `OrgUnitMembershipService`: Bereich rank, OL seat, Grand Admiral, SK lead, squadron rank. A seat
  whose holder loses it later stays in place and confers nothing (REQ-ORG-029): the
  authority converter then mints no membership-derived `LOGISTICIAN` / `MISSION_MANAGER` authority,
  flat or contextual, and no cascaded one — neither from the rank nor from the explicit
  `is_logistician` / `is_mission_manager` flags, which confer nothing without `KRT Member` either
  (owner decision, REQ-ORG-032). The same holds wherever else a membership is read: the reach and
  the switcher, the effective Logistiker and Einsatzleiter flags of the user DTO the frontend
  mirrors into its session (`UserMapper`, `UserMapperTest`), the exchange's Logistician
  units (`OrgUnitMembershipQueryService#findLogisticianOrgUnitIds`,
  `#findLogisticianOrgUnitIdsByOwnMembership`), the oversight scope of the
  blueprint overview and the org-unit bank balances, the Leitung page and the delegated
  appointment, Kommandogruppe and SK-roster verdicts behind it (`OrgRoleManagementSecurityService`,
  `SpecialCommandSecurityService`, REQ-ROLE-004), and every seat-derived bank
  right on the web and the exchange (REQ-BANK-034): the responsible holder with its approval
  exemption and configuration rights, the OL's KRT-account and Sonderkonto rights and top-band
  approval, the seat-bucket and member view grants, and the approval tiers — and every notification
  recipient a membership yields: unit leadership, seat holders, SK leads, the Logistiker and
  Einsatzleiter flags, the responsible holders and the OL approvers (REQ-NOTIF-024).
  **Enforced by:** `RetainedSeatWithoutKrtMemberIntegrationTest`,
  `CustomJwtGrantedAuthoritiesConverterTest`, `RequestScopeResolverPinRuleTest`,
  `BankAccessRulesTest`, `OrgRoleManagementSecurityServiceTest` and
  `SpecialCommandSecurityServiceTest` (`*WithoutKrtMember*`), `SpecialCommandRosterGateIntegrationTest`,
  `RecipientDirectoriesTest`, `NotificationRecipientQueriesIntegrationTest`.
- **Bank management confers no officer reach.** It keeps only its `BANK_*` rights (REQ-BANK-007).

**Where it is read.** The scope kernel answers `AccessGateService#canActAsOfficerIn(orgUnitId)`, `#currentOfficerOrgUnitIds()` and `#canActAsOfficerInActiveContext()`. `canActAsOfficerIn` decides inside the active context (REQ-ORG-032): under a pin only the pinned unit, a Bereich or OL pin that unit alone; an admin passes within their own scope (every unit unpinned, the pinned unit pinned). A target without an owning unit (`canActAsOfficerInOwner`, and likewise the Logistician and Mission Manager gates) passes only an admin without a pin. Every officer gate reads them; no gate reads `OFFICER` and no `OFFICER@<unit>` authority exists. A seat holder reaches `LOGISTICIAN` and `MISSION_MANAGER` through the seat, scoped to the units the seat reaches. The reach the scope and the switcher use — direct memberships and the leadership cascade — exists only while the holder keeps `KRT Member` as well.

**One check of `KRT Member`.** Whether a caller's memberships confer anything is answered in one
place, `AuthHelperService#holdsKrtMember()`: the role `KRT Member`, directly or through the role
hierarchy, or the exchange marker of an acting member who holds it (REQ-XCH-009). The scope
resolver, the switcher list, the owner picker, the Leitung page and the SK and org-role security
services read it; the owner or creator of a new row is judged by their stored role (REQ-ORG-004).
**Enforced by:** `AuthHelperServiceTest`, `RequestScopeResolverPinRuleTest`,
`SpecialCommandSecurityServiceTest`, `OrgRoleManagementSecurityServiceTest`,
`MemberMembershipControllerTest`.

**Enforced by:** `ScopeKernelTest` (`OfficerReachTests`: reach per seat kind, none from a
membership without a seat, none without `KRT Member`, admin pass, pinned / unpinned context),
`OrgUnitMembershipServiceTest` (`*_withoutKrtMember_isRefused`), `DomainProblemContractTest`,
`PurchasingAccessPolicyTest` (a seat in one unit leads no other unit), `GameItemControllerTest` ·
**Code:** `MembershipRole#confersOwnUnitOfficerReach`, `RequestScopeResolver#currentOfficerOrgUnitIds`,
`AccessGateService#canActAsOfficerIn`, `OrgUnitMembershipService`,
`LeadershipSeatRequiresKrtMemberException` · **Enforced by:**
`OrgHierarchyVisibilityMatrixE2eTest` (a Staffel officer denied a foreign Staffel they are a plain
member of) · **Related:** REQ-ROLE-002, REQ-ORG-015, ADR-0300

### REQ-SEC-018 — Anonymous guest sign-up edits require a per-row capability token *(superseded)*

> [!warning] Superseded 2026-09-06 by ADR-0159 / REQ-SEC-052 — kept for the reasoning
> There is no anonymous sign-up left to mint a token for, and `V239` dropped the column that stored
> its hash. An **external** participant row — a named person without an account — is the mission
> leadership's to edit, because it carries no creator to bind a self-edit to (decision D4).
>
> The text below is kept because its second half is the part that generalises: the token proved
> *which row*, never *whether the mission was still open*, and without a `canSeeMission` re-check
> beside it the capability outlived the surface that granted it — a guest who signed up while a
> mission was public kept `PUT`/`DELETE`/check-in after it was flipped to internal or reached
> `COMPLETED`, and back-dating a settled operation moved real money away from every other
> participant. A credential that needs a second gate to be safe is one nobody is holding correctly.
> `canManageMission` carries that scope check inherently, so nothing was lost by the removal.

*(Everything from here to the end of this requirement is in the past tense on purpose: it describes
the state until 2026-09-06.)*

Mission participant write endpoints (`PUT`/`DELETE`/check-in/out/payout on
`/api/v1/missions/*/participants/*` and the `…/slim` twins) **were** `permitAll` so the public
mission sign-up flow worked without an account. A **guest** (unlinked) participant row MUST NOT be
mutable by a caller who merely knows its id — the anonymous-readable roster exposed participant ids,
so a bare id was not an authorization secret.

- On creation of a guest sign-up the backend **minted** an unguessable 256-bit **capability
  token**, persisted only its SHA-256 hash on `mission_participant.guest_edit_token_hash`, and
  returned the plaintext **once** in the create response (`MissionParticipantDto.guestEditToken`).
  `V239` dropped the column; the DTO field is gone from both modules.
- Every subsequent guest-row mutate/delete **was** authorised by
  `MissionAccessPolicy.canAccessLoadedParticipant` iff the caller (a) presented a token (header
  `X-Guest-Edit-Token`) that hashed to the stored hash, OR (b) held a mission-management role in
  scope (`canManageMission`). Only branch (b) survives, and it is now unconditional.
- **The token proves *which row*, never *whether the mission is still open*.** Branch (a) MUST
  additionally require `MissionAccessPolicy.canSeeMission(missionId)`. Without it the capability
  outlived the surface that granted it: a guest who signed up while the mission was public kept
  `PUT` / `DELETE` / check-in on their row after the mission was flipped to `isInternal = true` and
  after it reached `COMPLETED` / `CANCELLED`. Because `OperationPayoutService` recomputes the time
  split on **every read**, back-dating `startTime` / `endTime` on a settled operation moved aUEC away
  from every other participant. `canSeeMission` covers both halves — it denies an internal mission
  to a non-member, and (audit hardening M-2) a terminal mission to an unauthenticated caller, which
  is what a token-only guest is. It is the same gate the read path already applied for this reason.
- **A token-only caller owns their row, not the organisation's fields on it.** Such a caller MAY
  edit `desiredMissionJobTypeId`, `comment`, `payoutPreference` and `guestName`. They MUST NOT set
  *or clear* `plannedMissionJobTypeId` — that is the Einsatzleiter designation, and setting it made
  the single-lead rule (REQ-MISSION-013) work against the organisation: once a guest held the lead,
  naming the real leader failed with `409` until somebody cleared the guest row. Clearing it by
  omission was the symmetric half, silently undoing a manager's assignment on an ordinary edit. The
  UI gates the planned-job select on `mission.canEdit`, which is presentation, not the boundary.
- **A rename MUST pass the same checks as the create.** A `guestName` change by a token-only caller
  is refused when it resolves to a registered member (`findMatchesByExactName`) or collides with
  another guest on the same mission. Both anonymous *create* paths already refused exactly that; the
  update path did not, so signing up under a throwaway name and renaming to a member's byte-exact
  callsign was the loophole around both — and because the payout key is `"guest_" + guestName`, the
  rename also merged two guest rows into one payout bucket and orphaned an already-settled
  `OperationPayoutStatus`, flipping a "Bezahlt" back to unpaid.
- The frontend **stored** the token client-side (localStorage, keyed by participant id) and
  **replayed** it via the `X-Guest-Edit-Token` header, relayed browser→frontend→backend by the
  `GuestEditTokenContext`/`GuestEditTokenContextFilter`/`GuestEditTokenRelayFilter` trio (Reactor
  context propagation, mirroring the client-IP relay). The token is intentionally lost when the user
  clears site data — an anonymous caller has no durable server-verifiable identity, so a cleared token
  degrades to "a mission manager edits it", never to "anyone can edit it".

**Acceptance**

**Retired with the mechanism (ADR-0159, 2026-09-06).** The four criteria below all describe the
capability token, and none of them can be evaluated any more: there is no anonymous creator to mint
one for, `V239` dropped the column that stored its hash, and `MissionParticipantDto.guestEditToken`
is gone from both modules. They are struck rather than deleted so the requirement still reads as a
record of what was once true and why.

- [x] ~~An anonymous caller without the token is denied (403) on a guest-row mutate/delete/payout.~~
- [x] ~~The anonymous creator presenting the minted token may edit/withdraw their own guest row.~~
- [x] ~~Only the create response ever carries the plaintext token; reads/edits return `null`.~~
- [x] A mission manager / officer / admin in scope manages participant rows — the branch that
  survived, and the only one there is now. It is what an external participant's row hangs off
  (REQ-SEC-052, D4).

**Enforced by:** `MissionAccessPolicyGateTest` (the surviving `canAccessLoadedParticipant` cases) and
`MissionAccessControlTest`. `GuestParticipantTokenServiceTest` and `MissionGuestAccessTest` went
with the service and the flow they tested; the token cases inside the former `MissionSecurityServiceTest` went
with the token. **Migration:** V177, undone by `V239`. **Security audit:** finding M1.

### REQ-SEC-065 — Mission finance-entry writes are owning-OrgUnit-scoped for officers

> **Renumbered 2026-09-22:** this requirement was `REQ-SEC-019` until 2026-09-22; that id also named the Discord-link indicator in member management in [`discord-integration.md`](discord-integration.md), which keeps it.

`MissionFinanceEntry` edit/delete (`PUT`/`DELETE /api/v1/missions/{missionId}/finance-entries/{entryId}`) gates on
`MissionAccessPolicy.canEditFinanceEntry`. `canEditFinanceEntry` passes for a caller with
**officer reach in the mission's owning unit** inside the active context (REQ-SEC-015, ADR-0300,
REQ-ORG-032), which an admin holds within their own scope (every unit unpinned, the pinned unit
pinned), and on the self-edit path of the entry owner (a linked participant who is still a
registered participant), under any pin. A seat in another unit, or a plain membership of the
owning unit, does not pass. A mission without an owning unit has no unit to reach in, so its
officer-only writes are reserved to an admin without a pin.

The mission owner change (`canChangeOwner`: the current owner, or officer reach in the mission's
owning unit) and the reset of an operation's payout status to unpaid
(`OperationAccessPolicy#canClearPayout`: officer reach in the operation's owning unit) follow the
same rule on the target's owning unit, an admin's pass included; every other mission manager keeps
setting the mark.
The frontend offers the unpaid reset from the pin-aware `hasOfficerReach` flag and leaves the
per-operation decision to the backend.

**Acceptance**

- [x] A caller with a seat in unit A is denied (403) editing/deleting a finance entry, changing the
  owner of a mission, or clearing a payout mark of unit B.
- [x] A caller with a seat in the owning unit, an admin within their own scope, and the entry
  owner-participant are allowed; an admin pinned to another unit is denied.
- [x] A plain member of the owning unit is denied; an ownerless target is left to an admin without
  a pin.

**Enforced by:** `MissionAccessPolicyGateTest`
(`canEditFinanceEntry_SeatInOwningUnit_*`, `…_SeatInOtherUnit_*`, `…_PlainMemberOfOwningUnit_*`,
`…_AdminOutsideTheActiveContext_*`, `…_OwnerStillParticipant_*`, `canChangeOwner_Seat*`,
`canChangeOwner_AdminOutsideTheActiveContext_*`), `MissionAccessPolicyPinnedAdminTest`,
`OperationAccessPolicyClearPayoutTest`, `OperationPayoutPaidOutSecurityTest`,
`OperationPageControllerMvcTest` · **Related:** REQ-SEC-015, ADR-0300. **Security audit:** finding H1.

### REQ-SEC-020 — Member-evaluation writes are scoped to the evaluated member's squadron *(superseded)*

> [!warning] Superseded 2026-11-02 by ADR-0330
> The promotion system and its member evaluations are removed, so no evaluation write is left to
> scope.

### REQ-SEC-021 — Anonymous outsider mission view withholds payout intent and free-text comments *(superseded)*

> [!warning] Superseded 2026-09-06 by ADR-0159 / REQ-SEC-052 — kept for the reasoning
> The audience this requirement was written for does not exist. A member below Logistician still
> gets a redacted mission detail (REQ-SEC-007), but payout preference and the free-text comment stay
> visible to them: a member is part of the organisation, and the two fields were withheld from
> people who were not.

The anonymous / role-less-`GUEST` ("outsider") view of a public (non-internal) mission **was** an
**operational-coordination surface**: by deliberate product decision (ADR-0034) it exposed the
participant roster's public callsign tuple (`username`/`displayName`/`rank`), org-unit affiliation,
job type, assigned ship/unit, mission frequencies, owning organisation and schedule/status, so a
prospective sign-up could decide whether and how to join. It withheld PII (email / real name) and,
additionally, the two per-participant fields with low public-coordination value and higher
sensitivity:

- **`payoutPreference`** — a participant's financial intent.
- the free-text **`comment`** — uncontrolled text that may carry incidental PII.

Both fields stayed on the authenticated member-peer view; only the outsider paths stripped them, via
`MissionGuestRedactor.stripOutsiderParticipantFields`. **All of that is gone** — the tier, the
methods and the audience — and `MissionPeerRedactor` has one level left. The reasoning is kept
because it is the argument for what a peer *does* see: a member is part of the organisation, so the
two fields are not withheld from them.

**Acceptance** — retired with the tier (ADR-0159); listed so the record shows what was asserted.

- [x] ~~An anonymous / role-less-`GUEST` read of a public mission returns every participant with
  `payoutPreference` and `comment` `null`.~~ No such reader exists; both are visible to a peer.
- [x] An authenticated member (peer view and above) still sees both fields — the one that survives,
  pinned by `MissionPeerRedactorTest`.
- [x] PII (email / real name) remains redacted below Logistician (REQ-SEC-007).

**Enforced by (the surviving criteria):** `MissionControllerLifecycleTest`
(`getMissionById_peer_keepsRosterButStripsPii` — a peer below Logistician keeps the roster, payout
preference and comment while PII is stripped; `getMissionById_logisticianCaller_returnsFullDtoUnchanged`)
and `MissionControllerSlimEndpointsTest` for the `addParticipantSlim` roster returned to a peer. The
outsider-tier tests went with the tier.
**ADR:** [ADR-0034](../adr/0034-anonymous-outsider-mission-visibility.md). **Security audit:**
finding L3.

### REQ-SEC-023 — Edge per-IP rate limiting (version-controlled safety net)

(REQ-SEC-022 — the Discord account-existence precheck — lives in
[`discord-integration.md`](discord-integration.md); this requirement continues the series at the
next free number.)

> [!note] Amended 2026-11-12 (ADR-0268) — three vhosts include the limiter
> The API vhost is gone, so the frontend, ingest and Grafana vhosts are the ones that include
> `limits.conf`, and the zone table no longer lists an API vhost.

> [!important] Since ADR-0162 the whole edge is version-controlled, not just this snippet
> The word "version-controlled" in this requirement was written when it was the exception: the
> limiter lived in `docker/maintenance/nginx/`, while Force SSL, HSTS, Block-Common-Exploits and the
> API allow-list lived in Nginx Proxy Manager's SQLite database and in a runbook block pasted into a
> web form. The edge is now native nginx configured entirely from `docker/edge/` in this repository,
> validated by `nginx -t` in CI (`scripts/check-edge-nginx.sh`) and applied by the deploy reconcile.
> The values below are unchanged and were carried across verbatim. `docker/maintenance/nginx/`, the
> two NPM snippets that held them before, was deleted on 2026-09-22; nothing had read it since the
> native edge replaced NPM.

Every public vhost at the edge carries a **version-controlled** per-IP safety
net: `limit_req` (50 r/s sustained, burst 150, `nodelay`) and `limit_conn` (500
concurrent connections) keyed on the real client IP (`$krt_limit_key`: the full IPv4 address, or an
IPv6 client's `/64` network prefix). `docker/edge/conf.d/00-maps.conf` defines the zones and
`docker/edge/include/limits.conf` applies them; the frontend, ingest and Grafana vhosts each
include it. The values are
flood/brute-force **ceilings**, not fairness limits — a legitimate worst-case page load fits
inside the burst. Three zones share the key (ADR-0256):

| Zone | Applies to | Rate | Burst |
| --- | --- | --- | --- |
| `krt_req_perip` | every vhost (pages, fragments, ingest, Grafana, Keycloak pages) | 50 r/s | 150 |
| `krt_static_perip` | the frontend's static asset trees `/js/`, `/css/`, `/fonts/`, `/images/`, `/logos/` | 200 r/s | 600 |
| `krt_token_perip` | the Keycloak token endpoint | 20 r/s | 10 |
| `krt_catalog_perip` | the public catalogue route `/catalog/v1/public/` on the ingest vhost, **in addition to** `krt_req_perip` | 2 r/s | 60 |

The static asset trees are content-hashed and served `immutable` (REQ-FE-035), so a browser with a
working cache requests each file once per release; their own zone keeps a cold load or a browser with
its cache disabled from draining the bucket the pages and the API use. A `location` that declares its
own `limit_req` replaces the vhost's, so a request is counted in exactly one zone — except on the
public catalogue route, whose locations repeat the vhost's `limits.conf` and add their own zone.

**The public catalogue route at the edge.** The anonymous route `/catalog/v1/public/` on the ingest
vhost (`include/catalog-public.conf`, `include/catalog-public-proxy.conf`) is held to these rules:

- Only a domain's entry point `/catalog/v1/public/<domain>` and its version pages
  `/catalog/v1/public/<domain>/v/<version>/<page>` reach the gateway; every other path below
  `/catalog/` is the edge's own `404`. Only `GET` and `HEAD` pass (`403` otherwise).
- The query string is cut before the gateway and is never part of the cache key (`$host$uri`);
  `Authorization`, `DPoP`, `Cookie` and `Accept-Language` never reach the gateway.
- Version pages alone are cached, for one hour, in a tmpfs of their own
  (`/var/cache/nginx-catalog`, 128m, `max_size=96m`; the edge's memory limit is 352M). Only
  `200` and `410` are kept, never a `404`; the gateway's `Cache-Control`, `Expires`, `X-Accel-Expires` and
  `Set-Cookie` are ignored and its `Set-Cookie` is not passed on; a miss is locked so one request
  fills it; `X-Cache-Status` reports the outcome. The entry point is never cached.
- A stale page answers only for an unreachable gateway (`error`, `timeout`, `502`, `504`), never
  over its `503`, so a switched-off exchange or route is not masked.
- The route's 429 is an `application/problem+json` document with code `RATE_LIMITED`,
  `Retry-After: 1` and `Cache-Control: no-store`. `EdgeRateLimitSpike` leaves the route out.

Two invariants:

- **Rejections answer 429, never 503.** The nginx defaults would route rejected requests into the
  maintenance-page `error_page 502 503 504` intercept, serving a flooding client the maintenance
  page with `Retry-After` semantics that are wrong for rate limiting.
- **Engagement is observable.** Rejected requests land in the per-host access logs (plus
  `limit_req_log_level warn` in the error log) and a sustained 429 rate raises the
  `EdgeRateLimitSpike` Loki alert.

**Real client IP — how it reaches the edge today (ADR-0439).** Production runs rootless Podman, whose
port forwarder would hand the edge its own address for every client. The edge therefore runs in the
host's network namespace (`Network=host`): the kernel redirects `:80`/tcp and `:443`/tcp+udp to its
unprivileged ports 8080 and 8443, and nginx accepts each connection itself, so `$remote_addr` is the
client's own address on IPv4 and IPv6 alike, for TCP and QUIC. There is no front end, no PROXY
header and no `set_real_ip_from`; the edge never takes the address from a client-supplied HTTP
header. TLS terminates at the edge, which selects the vhost by SNI, so every vhost keys on the real
client IP. The ADR-0187 front end this replaces could not carry QUIC. The paragraph below is the
history of the Docker-era fix; the `/64` keying it introduced is unchanged.

**Real client IP restored on the Docker host (ADR-0112, historical).** The masking was IPv6-specific:
`:443` was published on
`[::]:443` while the container network was IPv4-only, so Docker installed no `ip6tables` DNAT and the
userland `docker-proxy` relayed every IPv6 client through the bridge gateway (`$binary_remote_addr` =
`172.28.3.1`); dual-stack browsers prefer IPv6, so almost all real traffic collapsed onto one bucket,
and a 60-connection cap on it caused the 2026-07-20 outage (long-lived `/notifications/stream` (SSE)
and `/ws/sync` (WebSocket) connections crossed 60, the edge 429'd legitimate users, the frontend
degraded into the maintenance page). ADR-0112 made `net-proxy-frontend` dual-stack (`fd00:28:3::/64`)
so the kernel DNAT preserved the client IPv6 on that host; real v4 and v6 client addresses reached
nginx, so the per-IP limit was meaningful again and `limit_conn` was tightened from the 10000 stopgap
to **500** concurrent connections per client. Two follow-ups landed on top and are still current.
**(1) IPv6 is keyed on its `/64`.** The limiter key is `$krt_limit_key` (now in `00-maps.conf`) — the
full IPv4 address, or an IPv6 client's `/64` network prefix — so a subscriber's rotating SLAAC privacy
addresses (which vary only in the low 64 bits) share one bucket instead of each minting a fresh one
and diluting the cap. **(2) No vhost needs its own ingress.** There is a single public ingress and the
vhost is selected by SNI only after the connection is accepted, so every vhost keys on the real
client IP. The bridge-gateway addresses that dominate the non-frontend logs are internal hairpin
traffic (blackbox probes + the apps' OIDC hairpins, which since ADR-0166 go to
`profit-base.online/auth` rather than to a Keycloak host of its own; on the rootless host ADR-0196
aliases those public names to the container gateway), not masked external clients.

The Keycloak token endpoint carries a stricter, versioned limit in its own zone
(`krt_token_perip`, 20 r/s, `burst=10`, status 429 —
`location ^~ /auth/realms/basetool/protocol/openid-connect/token` in
`conf.d/10-frontend.conf.template`), the one anonymous POST worth brute-forcing; raising the
general zone does not loosen it. The backend's
application-level Bucket4j limiter (REQ-SEC-011, REQ-SEC-032, REQ-SEC-033) is unchanged and remains
the precise, per-subject layer behind this coarse edge net.

**Acceptance**

- [ ] A burst above rate+burst from one client IP receives 429 responses (not the maintenance page,
  not 503) while other client IPs are unaffected (real per-client IPs on every vhost, over TCP and
  QUIC, from the edge in the host network, ADR-0439; IPv6 keyed on the `/64`).
- [ ] Legitimate concurrency (many members each holding the mission page's SSE + WebSocket) does not
  exhaust the 500 per-IP `limit_conn` and is never 429'd.
- [ ] A normal page load (asset fan-out within the burst) is never limited.
- [ ] Navigating quickly between pages with the browser cache disabled draws no 429 on a static
  asset, and the static requests do not count against the pages' and the API's zone.
- [ ] A burst against the token endpoint is refused after 10 requests, independent of the general
  zone.
- [ ] A sustained 429 rate at the edge raises `EdgeRateLimitSpike`; 429s of the public catalogue
  route do not.
- [ ] On the public catalogue route a second fetch of a version page is a cache `HIT`, also with a
  query string; the gateway sees neither the query nor `Authorization`, `DPoP`, `Cookie` or
  `Accept-Language`; the entry point is never cached; `POST` is refused; any other `/catalog/` path
  is the edge's `404` without reaching the gateway; a burst gets the problem-document 429; and a
  gateway `503` passes through uncached.

**Enforced by:** `docker/edge/conf.d/00-maps.conf` (zones, `$krt_limit_key`) ·
`docker/edge/conf.d/02-catalog-public.conf`, `docker/edge/include/catalog-public.conf`,
`docker/edge/include/catalog-public-proxy.conf` (the public catalogue route) ·
`docker/edge/include/limits.conf` (per-vhost application, 429 statuses) ·
`scripts/check-edge-nginx.sh` (CI renders and starts the edge) ·
`monitoring/loki/rules/fake/basetool-log-alerts.yml` (`EdgeRateLimitSpike`) ·
`scripts/check-conformance.py` (`rate-limit-active`, opt-in load) · **Decisions:**
ADR-0112, ADR-0162, ADR-0187, ADR-0256 · **Runbook:** [`deployment.md` → Edge rate limiting](../deployment.md#edge-rate-limiting)

### REQ-SEC-024 — Keycloak resilience: internal JWKS + retryable 503 on IdP outage

> [!important] Amended 2026-10-17 (ADR-0270, #2673) — the decoder also answers *which client*
> A token is accepted only when its **`azp` names a configured client**. The list is
> `app.security.jwt.accepted-client-ids` — `basetool-frontend` and `basetool-ingest-gateway` — and
> `JwtAuthorizedPartyStartupCheck` aborts the start under the `prod` profile while it is blank,
> exactly as `JwtAudienceStartupCheck` does for `aud`.
>
> **Both checks stay, because they answer different questions.** `aud` says the token was minted for
> this API; `azp` says which client asked for it. An audience arrives through a mapper on a client's
> dedicated scope, so *every* realm client carrying the `basetool-backend` audience mapper produced
> tokens this backend accepted — and the realm is converged by a provisioner that never deletes
> (ADR-0202), so an accidental mapper persists. Adding a client to the realm no longer grants API
> access; a new caller is a reviewed change to the release's configuration.
>
> **One environment adds a caller.** The testing host's `basetool.env` sets `BASETOOL_BACKEND_ACCEPTED_CLIENT_IDS`
> to the default plus `basetool-seed`, the testing-only seed client (ADR-0279, REQ-OPS-050).
> Production and the release default stay `basetool-frontend,basetool-ingest-gateway`.
>
> **Mechanics that are part of the decision.** The check is a token validator **on the decoder**,
> beside the audience validator, not a filter: it refuses before any authentication is built, so no
> filter ordering has to be maintained to keep that true. A token with **no** `azp` is refused —
> Keycloak sets the claim on every token it issues to a client, service accounts included. An empty
> list names no client and therefore refuses every token; it is not a disable. `/internal/**` is out
> of scope and stays out (it carries no token; REQ-SEC-022), and the Prometheus scrape chain is HTTP
> basic and untouched.
>
> **The gate rides on the decoder bean, which is conditional — and that is only safe because of the
> audience check.** `resourceServerJwtDecoder` exists only while `app.security.jwt.expected-audiences`
> or `app.security.jwt.jwk-set-uri` is set; without it Boot's auto-configured decoder serves and
> carries no `azp` validator. Under `prod` that cannot happen, because `JwtAudienceStartupCheck`
> aborts the start on a blank audience list, so a *running* production backend always has the
> custom decoder and therefore the gate. Outside `prod` the gate can be unarmed, exactly as the
> audience check can be, and the startup check logs it at `WARN`. Anyone who removes the audience
> requirement has to move this condition in the same change.


Both JWT resource servers — the backend and the ingest gateway (REQ-SEC-001) — fetch Keycloak's
JWKS to validate every token. Two hardening rules keep a transient Keycloak / edge / container-DNS blip
from masquerading as an application outage (the failure mode that drove the frontend
`Http5xxRateHigh` incident: a slow / unreachable Keycloak turned JWKS retrieval into an
`AuthenticationServiceException` → `500` on every authenticated endpoint):

- **Internal JWKS (opt-in).** Setting `app.security.jwt.jwk-set-uri` (env `KEYCLOAK_JWK_SET_URI`)
  points key retrieval at the **internal** Keycloak connector
  (`https://keycloak:18443/auth/realms/basetool/protocol/openid-connect/certs` — Keycloak is mounted under
  `/auth`, `KC_HTTP_RELATIVE_PATH`), reusing the `keycloak-trust`
  SSL bundle (REQ-SEC-014 — so the cert's SAN must carry `dns:keycloak`) instead of hairpinning
  through the public edge. The backend fetches the set through `RestClientJwkSetSource`, a
  `RestClient` on that bundle's request factory behind Nimbus's JWK cache, which refetches on an
  unknown key id (ADR-0444 Amendment 1). The `iss` claim is still validated against the **public** issuer
  Keycloak stamps into tokens, so the split-horizon (public `iss`, internal key fetch) is
  transparent. Because `NimbusJwtDecoder.withJwkSetUri` defaults to **RS256-only** (unlike
  issuer-location discovery, which derives the accepted algorithms from the live JWKS), the
  internal-JWKS path explicitly widens the accepted set to the full asymmetric `SignatureAlgorithm`
  set, so enabling it never 401s a PS\*/ES\*-signed token (no HMAC is added, so no algorithm
  confusion). Empty (the default) preserves the auto-configured, issuer-derived decoder
  byte-for-byte — the knob is off until an operator opts in, and the `test` profile's placeholder
  issuer is unaffected.
  In production the value reaches the backend as `KEYCLOAK_JWK_SET_URI` from the host's
  `BASETOOL_BACKEND_KEYCLOAK_JWK_SET_URI`, empty by default; the runbook is
  [`deployment.md` → *Internal JWKS for the backend*](../deployment.md#internal-jwks-for-the-backend).
  The ingest gateway reads the same property but sits on no network that reaches Keycloak, so it is
  not wired.
- **The knob lives on `app.security.jwt.*` and MUST NOT be declared under Spring's
  `spring.security.oauth2.resourceserver.jwt.jwk-set-uri`.** The two keys look interchangeable and
  behave oppositely when blank. The application's own key is read by
  `SecurityConfig#resourceServerJwtDecoder` behind an `@ConditionalOnExpression` that leaves the
  bean absent while the value is blank, which is what makes "empty = off" work. Boot's key has no
  such tolerance: a `${VAR:}` default binds as **present-but-empty**, the resource-server
  auto-configuration takes its jwk-set-uri branch and the context fails to refresh with `jwkSetUri
  cannot be empty`. Declaring it there took the whole E2E gate down repo-wide for a day
  (2026-08-19, #1597 → #1604): the backend container never became healthy, so every test class
  reported a stack bring-up error instead of its own result. `JwkSetUriNamespaceTest` now fails the
  build if any profile re-declares Boot's key.
- **IdP unavailable → retryable 503, not 500.** When the JWKS fetch fails on a transport / upstream
  problem (timeout, connection error, `UnresolvedAddressException` on a container-DNS strand, or a
  Keycloak 5xx), the re-thrown `AuthenticationServiceException` — which otherwise escapes as an
  opaque `500` on every authenticated endpoint (Micrometer `uri="UNKNOWN"`) — is re-mapped to a
  retryable `503 Service Unavailable` (RFC-7807 problem+json, `Retry-After`, code
  `SERVICE_UNAVAILABLE`), logged at WARN (not ERROR) and counted on
  `basetool_http_error_total{code="SERVICE_UNAVAILABLE"}`. Genuine token rejections are untouched —
  bad/expired tokens stay `401`, missing roles stay `403`.

**Acceptance**

- [ ] With `jwk-set-uri` set, tokens validate against keys fetched from the internal Keycloak over
  the pinned bundle while the public `iss` still validates; with it empty, decoder behaviour is
  unchanged.
- [ ] The internal-JWKS decoder accepts an `ES256` (and `PS*`) token, not just `RS256`.
- [ ] No profile declares `spring.security.oauth2.resourceserver.jwt.jwk-set-uri`; the override is
  only ever `app.security.jwt.jwk-set-uri`, so an unset `KEYCLOAK_JWK_SET_URI` leaves the
  auto-configured decoder in place instead of failing the context at boot.
- [x] The backend's production environment passes `KEYCLOAK_JWK_SET_URI`, empty unless the host
  sets `BASETOOL_BACKEND_KEYCLOAK_JWK_SET_URI` (`JwkSetUriNamespaceTest`).
- [x] Production fetches the JWKS internally. _(2026-09-25 ~15:38 UTC, owner-approved, per
  [`deployment.md` → *Internal JWKS for the backend*](../deployment.md#internal-jwks-for-the-backend):
  only `env.d/backend.env` changed, the backend was healthy in 11 s, no JWKS/PKIX/SAN line, an
  authenticated `/api/v1/users/me` answered `200` and no `401` followed.)_
- [ ] A JWKS timeout / 5xx / DNS failure yields `503` + `Retry-After` (not `500`), logged at WARN
  and counted on `basetool_http_error_total{code="SERVICE_UNAVAILABLE"}`.
- [ ] An expired/invalid bearer token still yields `401`; a caller lacking the required role still
  yields `403` (the 503 re-map never swallows an auth decision).
- [ ] Optional `aud` enforcement (audit L-1) is available on both resource servers via
  `app.security.jwt.expected-audiences` (wired to `BASETOOL_BACKEND_EXPECTED_AUDIENCES` /
  `BASETOOL_INGEST_EXPECTED_AUDIENCES`), sharing the same `resourceServerJwtDecoder` bean. It is **empty
  by default** (off) so a stack whose realm does not stamp the audience is unaffected; enabling it
  in prod requires the deployed realm to stamp the right audience, or every token is rejected — and
  the two values differ: the backend expects `aud=basetool-backend` (the `extractor-ingest` default
  client scope), the ingest gateway `aud=basetool-ingest` (the `extractor-ingest-only` scope,
  REQ-INGEST-011). Setting the gateway to `basetool-backend` would pass exactly the frontend session
  tokens that interface must refuse.
- [ ] **The backend's `prod` profile requires it** (APPSEC-08, 2026-09-22): with a blank
  `app.security.jwt.expected-audiences` the prod context refuses to start
  (`JwtAudienceStartupCheck`), because blank means "no `aud` check" and a lost `basetool.env` line used to
  switch enforcement off in silence. The effective audiences are logged at INFO on every start; any
  other profile keeps "blank = off" and logs it at WARN. The ingest gateway is unchanged (its value
  stays optional).
- [x] The **backend's** enforced path is exercised end to end, not only in prod: the E2E realm's
  `basetool-frontend` client carries an `aud-basetool-backend` audience mapper (access token only,
  mirroring the prod scope's mapper) and `E2eStackExtension` arms the stack with
  `BASETOOL_BACKEND_EXPECTED_AUDIENCES=basetool-backend`, so every e2e-labelled PR runs the whole suite
  through the audience validator against real Keycloak-minted tokens. `E2eAudienceEnforcementParityTest`
  pins the enforced constant to the realm's mapper so the two cannot drift into a suite-wide 401.
  The **ingest gateway** runs in the E2E stack too (ADR-0225), armed with
  `BASETOOL_INGEST_EXPECTED_AUDIENCES=basetool-ingest`; `ExchangeRoundTripE2eTest` carries a
  Keycloak-minted exchange token with `aud=basetool-ingest` through it.

**Enforced by (both resource servers):** backend `SecurityConfig#resourceServerJwtDecoder` +
`KeycloakTrustSupport` + `RestClientJwkSetSource` + `IdentityProviderUnavailableFilter` (tests:
`IdentityProviderUnavailableFilterTest`, `SecurityConfigInternalJwksDecoderTest`) ·
`SecurityConfigAudienceValidatorTest` + `E2eAudienceEnforcementParityTest` (the `aud` knob) ·
`JwtAudienceStartupCheck` + `JwtAudienceStartupCheckTest` (required under `prod`) ·
`BasetoolErrorController` (503 problem mapping) · the **ingest gateway's** own package-local
`KeycloakTrustSupport` / `IdentityProviderUnavailableFilter` + matching tests (it cannot depend on
backend classes across the module boundary, so the pattern is duplicated) · `application-prod.yml`
in both modules (`app.security.jwt.jwk-set-uri` + the `keycloak-trust` bundle).

### REQ-SEC-025 — Two-tier session idle timeout (anonymous vs authenticated)

The frontend's Redis-backed Spring Session store applies a **short** idle window to un-authenticated
sessions and the long "stay logged in" window **only after a successful login**. Rationale: with
`@EnableRedisIndexedHttpSession` a single 30-day default let every throwaway session Spring Security
mints for anonymous traffic — chiefly the CSRF-token session created when an anonymous client renders
a form-bearing permit-all page, plus pre-login OAuth2 `authorizationRequest` state — live for 30
days. Anonymous probe / crawler traffic thereby accreted **>16 000 orphan CSRF-only sessions against
~30 real principals** (the `basetool_active_sessions` runaway), on a collision course with the
Redis `maxmemory noeviction` ceiling, where login / token-refresh writes start failing.

`RedisSessionConfig`'s `SessionRepositoryCustomizer` applies `app.session.anonymous-timeout` (default
`30m`) as the repository's default `maxInactiveInterval`, so every new session starts short.
`SessionLifetimeUpgradeSuccessHandler` promotes the session to `app.session.authenticated-timeout`
(default `720h`) on OAuth2 login success — it runs after Spring Security's session-fixation
`changeSessionId` (which preserves the interval) and never mints a session when none exists. The
30-day cookie `max-age`, the `maximumSessions(10)` principal cap, and the CSRF repository/handler
(`HttpSessionCsrfTokenRepository`, REQ-SEC-010) are all **unchanged** — this is a TTL policy, not a
CSRF-transport change. Cookie-based CSRF (`CookieCsrfTokenRepository`) was considered as a way to
stop anonymous CSRF-token sessions at the source and **rejected**: an unsigned double-submit cookie
is a weaker CSRF model than the retained server-side synchronizer token + `SameSite=Lax` (see
ADR-0088). Runaway regression is caught by `ActiveSessionsRunaway`
([`observability.md`](observability.md)).

**The cookie is `SameSite=Lax`, deliberately.** Spring Session writes the session cookie with its
own `CookieSerializer`; with no such bean it builds one from the servlet `SessionCookieConfig`,
which carries no `SameSite`, and falls back to `Lax`. Boot's mapping of
`server.servlet.session.cookie.same-site` sits in `spring-boot-session`, which the frontend does
not depend on. The owner chose `Lax`: under `Strict` the
browser withholds the cookie on any top-level navigation started on another site, so the return
from the Discord consent screen would lose the saved OAuth2 authorization request
(`authorization_request_not_found`), and a link opened from Discord in a browser or from webmail
would arrive without the session, start a fresh one that overwrites the member's cookie, and land
on `/?error`. CSRF protection does not rest on the attribute: the synchronizer token
(REQ-SEC-010) carries it, and `Lax` already withholds the cookie from cross-site `POST`s,
subresources and frames. `SessionCookieSerializerConfig` builds the serializer from
`server.servlet.session.cookie.*`, so every configured attribute is the emitted one.

**The cookie is `__Host-SESSION` (FE-SEC-06, 2026-09-22).** The session cookie was called
`SESSION`; it now carries the `__Host-` prefix (`server.servlet.session.cookie.name`). A browser
accepts a `__Host-` cookie only when it is `Secure`, has `Path=/` and carries **no `Domain`** — so no
sibling subdomain and no plain-http response can plant or overwrite the session cookie (cookie tossing
into a session-fixation). All three conditions already held; the prefix makes the browser enforce
them. It also makes them load-bearing: a `domain:`, a non-root `path:` or `secure: false` in any
profile would not weaken the cookie quietly — the browser would drop it and every login would fail.
The rename drops every live session once, at the deploy that ships it — release **1.11.0**: the old `SESSION` cookie names nothing the app reads any more, so
each member signs in again exactly once (the Redis entries behind the old cookies simply age out;
no flush). The owner approved that trade.

**Acceptance**

- [ ] The session cookie is named `__Host-SESSION`, is `Secure`, has `Path=/` and no `Domain`, and
  no profile file overrides any of the four.
- [ ] A new session's default idle window is `app.session.anonymous-timeout` (the repository
  default), not the 30-day window.
- [ ] A successful OAuth2 login promotes its session's idle window to
  `app.session.authenticated-timeout`.
- [ ] No throwaway session is created merely to bump the timeout when none exists at login success.
- [ ] Members keep the 30-day "stay logged in" behaviour (cookie `max-age` + authenticated window).
- [ ] Spring Session emits the session cookie with exactly the configured attributes —
  `__Host-SESSION=…; Max-Age=2592000; Expires=…; Path=/; Secure; HttpOnly; SameSite=Lax` — and no
  profile overrides `http-only`, `same-site` or `max-age`.

**Enforced by:** `SessionCookiePrefixTest` (the `__Host-` name and its three conditions, in
`application.yml` and in no profile override), `SessionCookieAttributesTest` (the exact
`Set-Cookie` written by Spring Session's `SessionRepositoryFilter` with the shipped
`application.yml`; it rejects the cookie Spring Session writes without the configured serializer
and a `Strict` one), `LoginSmokeE2eTest` (a real browser holds a `Secure`, `HttpOnly`,
`SameSite=Lax` `__Host-SESSION` after the OIDC login), `RedisSessionConfigTest` (anonymous window
is the repository default),
`SessionLifetimeUpgradeSuccessHandlerTest` (login promotes to the authenticated window; no session
minted when absent) · **Code:** `SessionCookieSerializerConfig`,
`RedisSessionConfig#sessionRepositoryCustomizer`,
`SessionLifetimeUpgradeSuccessHandler`, `SecurityConfig#oauth2LoginSuccessHandler` · **Monitoring:**
`ActiveSessionsRunaway` · **ADR:** [ADR-0088](../adr/0088-two-tier-session-idle-timeout.md)

### REQ-SEC-027 — Approved client software is a contractual obligation, not only a gate

**Owner-approved amendment, 2026-12-01.** The terms describe the [Exchange contract](external-exchange.md)
and its existing access controls. The following applies in both languages.

- **Admission (§§ 1.2, 3.1 and 3.4).** Internal use is for adult members of DAS KARTELL. The operator
  decides admission. New regular accounts require approval. An external participant whom a member
  records for a mission has no guest access through that entry. See REQ-SEC-052/-053,
  [REQ-SEC-016/-017](discord-integration.md) and [ADR-0159](../adr/0159-the-basetool-has-no-anonymous-or-guest-surface.md).
- **Platform (§ 4.1.5).** The web interface belongs to the platform, including when installed as
  a PWA. ADR-0268 retired the Android application. External clients, including the operator's own,
  require separate public approval for their capabilities.
- **Access (§§ 4.2.1–2).** Each operation requires the operator's approval for the client and the
  member's consent to that capability. The acting member's role, unit relationship and the
  resource-specific access rules limit what it can read or change. Alongside the member's own
  data, the basic demand and shared-stock feeds return aggregates without names or free text.
  Additional capabilities can expose the names of the member's direct units, and, for the relevant
  unit's Logisticians, individual orders with the requester and comment or stock entries with
  holder, pseudonymous reference and note. Shared-stock changes require their own write authority
  (REQ-XCH-042…048).
- **Bank and job orders.** Within their separate capabilities, clients may read authorised account
  and booking data, manage the member's own booking requests and show the queue to eligible bank
  staff or approvers. A client cannot execute a bank booking. It may show job orders admitted by the
  Exchange's narrower unit or assignee rules, with authorised comments and assignees, and perform
  only the explicitly permitted order writes. Each field and action follows the [bank](bank-exchange.md)
  or [job-order](orders-exchange.md) projection. The terms may refer to section 13 of the privacy
  notice for the fields and protections.
- **Name withholding.** From the next request, the profile setting withholds the member's
  structured identifying fields where the resource supports it. Examples include stock-holder
  names, references and notes, roster and assignee entries, and names in bank bookings and requests.
  The underlying records can remain visible. A requester or comment typed as free text is a
  separate field (REQ-XCH-044/-047, REQ-BXCH-007, REQ-OXCH-002).
- **Disconnect and undo (§§ 4.2.3–4).** Disconnecting an installation or the client takes effect
  on its next request. The 90-day undo under *Connected applications* covers journalled blueprint,
  stock, ship, loaner, shared-stock and refinery-order changes. It skips and reports entries
  changed afterwards or otherwise ineligible. A reduced or removed Material Exchange offer and
  a deleted ship's mission-unit assignments are not restored. Bank booking requests and job-order
  writes follow their own correction or cancellation paths and have no Exchange undo. A patch
  home-location choice likewise has no undo; later corrections use ordinary rebookings.
  Extensive deletions subject to the bulk-change guard require browser confirmation
  (REQ-XCH-008/-021/-022/-046/-056, REQ-OXCH-005, REQ-PATCH-022).

(REQ-SEC-026 — linking a pending Discord registration onto an existing account — is carried by
[`discord-integration.md`](discord-integration.md); this requirement continues the series at the
next free number.)

The rule that **only client software expressly approved by the operator may access the platform's
interfaces** is binding on users through the Terms of Use, not merely enforced at the ingest
gateway. Until 2026-08-03 it existed solely as operator documentation (`README.md`,
[`INGEST_KEYCLOAK_SETUP.md`](../archive/INGEST_KEYCLOAK_SETUP.md),
[`desktop-ingest.md`](desktop-ingest.md)) — text a user never sees and that is no part of the
agreement. Blocking the author of an unapproved client was therefore only possible under the
no-reason clause of terms section 8, which reads as arbitrary rather than as a named breach.

Terms section 4 now carries the obligation as its own bullet (`terms.list_4_1_5`), and it is
deliberately **broader than the ingest path**: it names the platform's interfaces generally — "in
particular the ingest interface and the HTTP APIs" — so the next interface inherits it without a
terms amendment. The following properties apply to any rewording.

- **Develop, distribute *and* use are all covered.** Prohibiting only "use" leaves the author of an
  unapproved client untouched while their users carry the breach.
- **Own credentials are no defence.** Section 3(2) prohibits handing credentials to third parties
  and therefore does not reach the actual case: a member running a foreign tool under their *own*
  account. The bullet says so explicitly.
- **Approval is operator-granted, in text form — the entry in the public list — and revocable.**
  Approval by conduct (a tolerated client) or by a third party would hollow out the allowlist that
  the exchange registry enforces (REQ-XCH-002, REQ-XCH-003).
- **What needs approval is defined, not excepted.** Client software is every program that reaches
  the interfaces from outside the platform. The web interface, including its installed PWA,
  belongs to the platform. The rule also covers software published by the operator. The public
  list retains the discontinued SC Extractor's approval.

**Go-live wording (2026-09-28, epic #2078, #2092).** At launch the definition also named the
then-supported Android app, and § 4.2.2 described personal data and anonymised org data. The
amendment above replaces those descriptions. The [public list](../legal/approved-clients.md)
records the operator's text-form approval. Its plain-text address is in the terms.
`terms.p_4_2` and `terms.list_4_2_1`–`_5` describe connected applications separately from the
member's duties. The provider remains responsible for its software and processing on the member's
device; approval carries no warranty or support commitment for third-party software. The list sits
outside the `terms.*` keys, so approving, widening or revoking one client does not trigger a new
acceptance of the terms (REQ-SEC-028, REQ-XCH-002).

The technical gate and the contractual clause are **independent layers with different reach**: the
exchange registry gate refuses an unapproved client (REQ-XCH-002/-003); the
clause is what makes an individual's conduct a breach and thus supports a sanction under section 8.
Neither substitutes for the other — removing the gate does not become acceptable because a clause
exists.

**Acceptance**

- [x] The obligation is rendered on `/terms` in both locales, not only declared in the bundle.
  *`TermsDocumentStructureTest` (every clause reaches the served document, the English document has
  the German shape), `MessageBundleConsistencyTest`.*
- [x] The obligation names interfaces generally, not the ingest path alone. *`terms.list_4_1_5` in
  the three backend bundles: "in particular the ingest interface and the HTTP APIs".*
- [x] The clause defines client software as software outside the platform, links the public list of
  approved clients and no longer says the operator does not support third-party software; section 4
  states in a paragraph of its own what a connected application may do.
  *`TermsDocumentStructureTest#sectionFourCarriesTheExchangeTerms` (both languages), and the shape
  test above.*
- [x] `terms.last_updated` moved when the obligation took effect (2026-08-03) and at the exchange
  go-live (2026-09-28); it has moved with every wording change in between. *Checked against the
  bundles' git history on 2026-09-28; no test gates it.*

**Enforced by:** `TermsDocumentStructureTest` (every `terms.*` clause is reachable by the numbering
walk of `TermsDocumentService` and every translation has the German shape — a renumbered section
cannot silently drop a bullet; it replaced the frontend's `TermsTemplateBundleParityTest` when the
wording moved server-side, ADR-0138), `MessageBundleConsistencyTest` (DE/EN key parity, so the clause
cannot exist in one locale only) · **Text:** `terms.list_4_1_5`, `terms.p_4_2` and
`terms.list_4_2_1`–`_5` in the **backend's**
`messages_de.properties` / `messages.properties` / `messages_en.properties`, served by `GET
/api/v1/terms/document` (REQ-SEC-028) and rendered by the frontend's `templates/identity/terms.html` via
`identity/fragments/terms-body.html` · **Technical counterpart:** REQ-XCH-002/-003
([`external-exchange.md`](external-exchange.md)), ADR-0217

### REQ-SEC-028 — Terms-of-Use consent is recorded, versioned and enforced

> [!note] Amended 2026-11-14 (REQ-PATCH-020, ADR-0385) — the consent gate is one of the session gates
> The consent gate is the first of the **session gates**: the backend platform owns the
> `SessionGate` SPI and one `SessionGateAccessFilter` that runs every gate in its order, the
> frontend kernel a `SessionGate` SPI, the ordered `SessionGates` list and one `SessionGateFilter`.
> Identity implements the consent gate on both sides (`TermsAcceptanceGate`, `TermsGate`); the
> home-location gate of a patch change follows it and holds a pending member the same way: a
> redirect to `/home-location`, the AJAX header `X-Home-Location-Required`, the one-shot SSE event
> `home-location-gate` and the marked WebSocket handshake through the shared `SessionGateHandoff`,
> with the backend's `403 HOME_LOCATION_REQUIRED` as the boundary
> ([REQ-PATCH-020](patch-change.md#req-patch-020--the-home-location-gate-holds-a-pending-member-at-the-next-request)).
> A gate never refuses its own endpoints or pages nor those of an earlier gate. Every gate's `403`
> carries the problem property `sessionGate: true`, by which the frontend kernel tells a gate's
> refusal without naming a gate's code: logged at `DEBUG`, not counted as a failed backend call, and
> let through a page section's `SectionFallback`. When a gate's backend `403` reaches the frontend,
> directly, inside a page section, a parallel read's or a form post's fallback, a domain handler's
> own catch arm, or through the shared AJAX relay `BackendErrorResponses`, the frontend discards
> that gate's cached verdict and hands the browser to the gate's page; only the layout chrome
> degrades instead: the layout context with the capabilities, the org units and the notification
> badge, the squadron list, the navigation preferences and the supply, purchasing and
> trade-route switches.
> Every catch arm of a domain package whose caught type can hold the refusal hands it off first or
> catches more narrowly (`SessionGateHandOffArmTest`). The legal pages and the open-source licences
> stay readable for a held member: `SessionGateFilter` marks them like a gate's page, so a page
> section falls back and the layout marks the page for the scripts, which then take a gate's
> hand-off of a background call, stream or socket as handled without navigating. A WebSocket
> handshake asks every gate afresh instead of reusing a cached verdict. Paths, headers, events, the
> close code and the metrics are unchanged.
> [!note] The go-live consent round — 2026-09-28 (epic #2078, #2092)
> The wording change of REQ-SEC-027 (section 4), of the intro and of section 12 moves the version
> from `df1f9b31581b0d0d` to `355bfed7e78bd936` (`generateTermsVersion` over the German bundle's
> `terms.*` keys) once: every member re-consents, and every SC Extractor and connected application is
> refused `TERMS_NOT_ACCEPTED` until its member has. The approved-client list sits outside those
> keys, so later list changes need no consent (REQ-XCH-002).

Using the platform requires **recorded consent** to the Terms-of-Use wording currently in force.
Before this, the terms took effect merely on access (section intro) and section 12 treated
continued use as acceptance — which leaves no evidence of who agreed to which wording, the thing
actually needed when a clause is enforced against someone (REQ-SEC-027). Since 2026-09-28 the terms
state the model the platform enforces: the intro says they apply to every user who has agreed to
them and that the platform cannot be used without that agreement (`terms.intro`), and section 12
says amended terms apply to a member only once they have agreed (`terms.p_12_2`); both are owner
decisions of 2026-09-28.

**Consent for the 2026-12-01 amendment.** The REQ-SEC-027 changes to admission, client access
and undo are substantive. Publish the revised wording in the German default, German and English
backend bundles, update `terms.last_updated`, regenerate the committed version from German, and
require fresh acceptance. Retain the previous acceptances under their original versions. The web
and connected-application gates described below use the new version.

**The version is derived from the wording, never declared.** The root Gradle task
`generateTermsVersion` hashes every `terms.*` entry of the **backend's** German bundle into the
**committed** `backend/src/main/resources/terms-version.properties`, which the backend reads at
startup. It hashed the *frontend* bundle until the wording moved server-side (ADR-0138); the digest
must hash the text that is actually served, or a wording change ships with an unchanged version and
the gate quietly stops re-prompting.
Committed rather than build-generated because generating it made the backend build read a frontend
source file, which the backend Docker image's context does not carry (ADR-0127); drift is caught by
`TermsVersionParityTest`, so forgetting to regenerate fails CI rather than shipping a stale
version. Any wording change therefore
produces a new version and re-prompts everyone, with no number a human has to remember to bump.
`-PtermsVersion=<value>` pins it for one build when an edit was purely cosmetic, which leaves every
existing acceptance valid. It is generated for the **backend only**: the backend is the single
authority on consent, and a second copy in the frontend could disagree with the first.
`TermsVersionProvider` refuses to start when the resource is missing or blank — an empty version
would either block every user out of the whole API or, made lenient, wave everyone through a gate
that only looks armed.

**Consent is append-only.** `terms_acceptance` (V229) holds one row per user and version, never
updated; re-consent after a change adds history instead of overwriting it. The unique constraint
`uq_terms_acceptance_user_version` does double duty as the index behind the per-request lookup and
as the idempotence guard for a double submit.

**Enforced in the backend, surfaced in the frontend.** The backend's `TermsAcceptanceGate`, run by
`SessionGateAccessFilter`, refuses `/api/**` with `403 TERMS_NOT_ACCEPTED`; the frontend's
`TermsGate`, run by `SessionGateFilter`, redirects the web UI to `/terms/accept`. The backend is
the boundary because it is the one place every caller passes
through — the web UI and every connected application. A connected application is covered because
`ActingMemberFilter` makes the member the security identity of a gateway call before this filter
runs (ADR-0129); it is **not** covered by bearer relaying, which that ADR removed. The distinction
is not academic: the first cut of the identity swap left this filter testing for a
`JwtAuthenticationToken`, the acting member carries none, and the gate returned "no user" — which
here means *let through*. The gateway needs no copy of the rule: its exchange relay passes the
code on with the registry's fixed detail (REQ-XCH-025).

**The frontend gate answers in the caller's own idiom — four shapes, not one.** A browser
navigation gets the `302`. An XHR gets `403` plus `X-Terms-Acceptance-Required`, because a redirect
fails silently there (`krtFetch` bails on `res.redirected` and the section just stops updating). An
`EventSource` gets a single `terms-gate` SSE event naming the consent page, then the stream closes,
because it can read neither a status nor a header — a redirect hands it the consent page as
`text/html`, the stream errors, and `notifications.js` reconnects on its jittered timer forever.
Exempting the stream path instead would only move the loop one hop: the relay would reach the
backend boundary and take the `403` there. And a WebSocket handshake gets no HTTP answer at all
— it is let through and the socket is then closed with `4003`, because a refused upgrade
reaches the client as a bare `1006` it can only read as "connection dropped" (see below).

**The `terms-gate` event has two emitters, because the gate has two holes it cannot cover itself.**
`SessionGateFilter` emits it for a stream it intercepts; `NotificationPageController`'s
`handleStreamError` emits the same event when the *backend* refuses a stream the frontend gate let
through. That happens in exactly two windows — the frontend verdict cache still holds a fresh
`true` from the 60 s before a wording change took effect, and the fail-open path when the status
read itself failed. Both are narrow, and both would otherwise reconnect forever. Both emitters read
the event name and the consent path from the gate in `SessionGates`, and
`SessionGateClientParityTest` pins the client listener's event list against the gates, so they
cannot drift apart.

**The verdict cache is read back on both sides.** Caching the negative but never honouring it made
every gated request a blocking backend round trip; during the 2026-08-03 rollout that turned 491
stream attempts plus 483 consent-page renders into 973 reads of `/api/v1/terms/status`. Honouring it
is safe because recording consent discards the verdict (`TermsGate#forget`), so nobody is held
behind a stale "no", and a backend failure never caches a negative in the first place (it fails
open without writing). A backend `403 TERMS_NOT_ACCEPTED` that reaches the frontend discards a
stale "yes" the same way and sends the browser to the consent page, also when a page section's
read, a fallback or the shared AJAX relay meets it (ADR-0385).

**A WebSocket handshake is answered with a terminal close code, never a redirect.** A refused
upgrade — `302` to the consent page included — reaches the browser's `WebSocket` as `close` with
code `1006` and no reason, which is byte-for-byte what a dropped connection looks like. The client
therefore does the only correct thing for *that* and reconnects; `krt-live-sync.js` does so on
full-jitter backoff capped at 30 s for as long as any topic is registered, and consent can never be
given from a background socket, so the loop has no exit. The gate consequently **lets the upgrade
complete and marks it** (`kernel.security.SessionGateHandoff`, a request attribute the handshake interceptor
copies onto the session), and `LiveSyncWebSocketHandler` closes the socket at connect with **`4003`
carrying the consent-page URL as the close reason** — the first point at which a close code exists
at all. `krt-live-sync.js` treats `4003` as terminal: it stops reconnecting permanently and
navigates. The code mirrors HTTP `403` exactly as the socket cap's `4029` mirrors `429`, and the two
are guarded against drift by `LiveSyncCloseCodeWireParityTest` because a wrong number falls through
to the generic reconnect path silently. Marking rather than exempting keeps one owner of the
verdict: the gate decides, and the relay only relays it — an exemption would force a second copy of
the `test`-profile and authentication carve-outs. The gate decides the handshake afresh:
`SessionGateFilter` discards its cached verdict before asking, because the socket outlives that
verdict and holds rooms the frontend authorizes without a backend call a gate could refuse, so a
cached "yes" from before a wording change cannot admit a new socket. Detection is keyed on the
`Upgrade` header rather than the path, so an encoded spelling of `/ws/sync` cannot slip back into
the redirect (REQ-SEC-029).

**The rollout signal counts subjects, never requests.** `basetool_terms_refused_subjects` is a gauge
of the distinct subjects the gate refused in the last 15 minutes, and `TermsConsentRolloutStalled`
reads it with `max()` — per process, so `sum()` would double-count a subject that hit two instances.
A refusal *rate* cannot express the thing the alert is for: at 0.01/s one automated caller sustains
it indefinitely, so a single looping browser tab fired it twice overnight on 2026-08-03 with nobody
awake. A retrying client, a member reading the terms slowly and one straggler are each **one**
subject; three distinct people locked out at once is the shape of a broken consent path. The window
is bounded by construction (entries expire, and a hard cap drops *new* subjects so the gauge can
only ever under-report) because the feed is an internet-reachable refusal path.

Six invariants that must survive any rewrite:

- **The consent endpoints are never refused.** Refusing `/api/v1/terms/**` makes the block
  permanent for everyone, because no request would be left that could record consent.
- **No gated answer may be one the caller can only retry.** Every refusal has to carry something
  the specific client acts on. This is not cosmetic: a background channel that cannot distinguish
  "you must consent" from "the connection dropped" retries indefinitely, and one open tab is enough
  to sustain it — measured on 2026-08-03 as 491 stream attempts against 483 consent-page loads in
  ten minutes.
- **The terms, the privacy policy and the imprint stay reachable.** A gate that redirects those
  asks a person to agree to what it prevents them from reading.
- **No cache may outlive a wording change.** An authenticated session lives 30 days (ADR-0088), so
  the frontend verdict is re-read every 60 s and at every WebSocket handshake; the backend caches
  only *positive* answers, which are
  monotonic within a process because the version in force is a build artifact.
- **The positive cache follows the commit, never precedes it.** `TermsAcceptance` carries an
  assigned `@Id` and no `@Version`, so `save()` issues no SQL of its own — the insert, and any
  constraint violation it trips, surfaces at *commit*, after the service method has returned. The
  in-memory "has accepted" verdict was written inline, i.e. on the failure path as well as the
  success path, so a caller whose insert never committed was remembered as consenting for the
  process lifetime with no row to show for it, and this gate then waved them through until the next
  deploy. The foreign key to `app_user` makes that reachable rather than theoretical. The verdict is
  therefore recorded in an `afterCommit` synchronization, the concurrent-race branch caches nothing
  at all (from an aborted transaction it cannot be established *which* constraint fired), and the
  cache carries a TTL so that even a wrong positive cannot outlive it.
- **A machine cannot consent.** `/api/v1/terms/**` is exempt from the gate — it has to be, or
  nobody could ever accept — so an authenticated non-person could otherwise clear the gate for
  itself and reach every `isAuthenticated()`-only read behind `anyRequest().authenticated()`. That
  is not hypothetical: the ingest gateway's own `app_user` row exists in production, created by the
  registration flow on its first call before the machine-identity carve-out (ADR-0129), and the
  `terms_acceptance` foreign key would have been satisfied by it. Recording consent is therefore
  refused for `ROLE_INGEST_GATEWAY` outright, which closes it in the mechanism rather than by
  deleting one row per environment — a cleanup migration would additionally risk aborting a deploy
  on one of the many non-cascading foreign keys into `app_user`.
- **The gate is armed by default.** It is stood down only under the `test` profile (MockMvc callers
  are synthetic subjects that cannot consent). A property that must be set to switch it on was
  rejected: it ships a gate that looks armed and is not. The stand-down had a cost that only
  surfaced later — no test could observe the gate at all, so a fail-open on the ingest path stayed
  green — so `app.security.terms.armed-in-test` (`TermsAcceptanceGate.ARMED_IN_TEST`) re-arms it
  for a single test class. It is read
  **only** when the `test` profile is active and can only arm, never disarm; outside that profile
  the gate is armed unconditionally and the property is never consulted. The E2E profile is `dev`,
  so the gate is live there and `E2eSupport#acceptTermsIfPrompted` clicks through it on every login
  rather than pre-seeding a row — which keeps the suite exercising the real path.
- **A background caller identifies itself, checks for the gate, and never reads `res.ok` as
  success.** Writes get this from `krtFetch`; the reads that bypass it must do it themselves, and
  both halves are load-bearing. Without the `X-Requested-With` marker the gate answers a `302` that
  `fetch` follows transparently, so the consent page arrives as a `200 text/html` for which `res.ok`
  is **true** and the refusal is read as the payload. With the marker but without a
  `krtSessionGate.check`, the `403` merely falls through the `res.ok` test and the surface freezes on
  its last value with nothing on screen saying why. On a *polling* caller the first failure is worse
  still: if the timer is re-evaluated only after a successful parse, the refusal leaves it armed and
  the page re-fetches and re-renders the consent page every tick for as long as the tab is open.
  Both shapes were found while triaging the 2026-08-03 rollout, neither of them part of the measured
  traffic — the P4K import poll (3 s cadence) and the notification badge / bell reads, whose three
  call sites now share one gate-aware reader so they cannot drift apart again one at a time. Every
  hand-rolled `fetch` outside `krtFetch`
  therefore sends the marker, offers its response to `krtSessionGate.check` before touching the body,
  rejects `res.redirected` explicitly, and disarms its own timer on any answer that is not the
  payload it asked for.

**The wording itself is a backend resource, and it is readable without a token** (ADR-0138). `GET
/api/v1/terms/document` returns the text as structured data — title, intro, ordered sections, each
with its paragraphs and bullets — together with the version an acceptance would be recorded against.
The web frontend's public `/terms` page and its consent gate render from it; the Android app's terms
screen did too until the app was discontinued (ADR-0268). Before it existed the wording lived in the
frontend's message bundle and the app could not reach it at all, leaving only a copy in the APK
(which drifts from the version being accepted) or a trip to a browser mid-consent.

Anonymous, deliberately: **a text everybody must read before agreeing to anything cannot require
having agreed.** The public `/terms` page is reachable with no session and must stay so, and the
identical wording is already served to the world there — this publishes the same bytes through a
different door. The *record* of consent is not opened with it: `/status` and `/acceptance` stay
authenticated, and the two live in separate controllers so the split is visible rather than hidden
as a method-level override. A `permitAll` written one segment short — `/api/v1/terms/**` — would
open the record too, so `SecurityTest` pins both halves.

**The key convention is the schema.** `terms.h1_4` *is* the declaration that a fourth section
exists; `TermsDocumentService` walks the numbering and stops at the first gap. A clause added to the
bundle therefore reaches both clients with no code change — and a gap truncates the document
silently, which is why `TermsDocumentStructureTest` fails the build when a `terms.*` key is not
reachable by the walk, and when a translation's shape differs from the German original.

The endpoint is part of the frozen external contract set (REQ-API-009, ADR-0136): a field dropped
from this response blanks a legal document on a build nobody can redeploy.

**Acceptance**

- [x] A user without consent cannot reach any `/api/**` endpoint but the consent ones.
  *`TermsAcceptanceGateTest`, `SessionGateAccessFilterTest`.*
- [x] A wording change re-prompts every user, without anyone editing a version number.
  *`TermsVersionParityTest` (the committed version is the hash of the wording),
  `TermsAcceptanceQueryDataTest#existsIsScopedToTheExactVersion`.*
- [x] The terms themselves say that they, and amended terms, need recorded consent — neither access
  (intro) nor continued use (section 12) counts as it.
  *`TermsDocumentStructureTest#termsNeedRecordedConsent` (both languages).*
- [x] Consent history survives re-consent; a double submit adds no second row.
  *`TermsAcceptanceQueryDataTest#historyKeepsEveryAcceptedVersionNewestFirst`,
  `TermsAcceptanceServiceTest#repeatedConsentIsANoOp`,
  `#absorbsAConcurrentAcceptanceFromAnotherInstanceAndRereadsTheVerdict`.*
- [x] An admin can see who has and has not accepted. *`AdminTermsPageControllerTest`,
  `TermsAcceptanceQueryDataTest` (the pending and accepted filters).*
- [x] No background channel is left with an answer it can only retry: the `/ws/sync` handshake is
  refused with a terminal close code the client stops reconnecting on.
- [x] A gated background read navigates to the consent page and disarms its timer, instead of
  re-fetching the refusal on every tick or freezing on its last value.
  *`BackgroundReadGateContractTest`, `TermsGateTest`.*
- [x] A backend refusal that reaches the frontend, a page section's read included, discards the
  cached verdict and hands the browser to the consent page; any other section failure still falls
  back. *`GlobalExceptionHandlerTest`, `SectionFallbackTest`, `SectionSessionGateHandoffMvcTest`.*
- [x] The same holds for a parallel read's and a form post's fallback and for the shared AJAX relay,
  with a cached pass still warm; the layout chrome degrades instead.
  *`SharedFallbackSessionGateHandoffMvcTest`, `BackendErrorResponsesTest`,
  `BackendFallbackReauthenticationTest`.*
- [x] A domain handler's own catch arm hands the refusal off as well, an AJAX arm with the gate's
  header and a form post's arm with the redirect, while any other failure is still answered by the
  arm; no arm of a domain package that can catch the refusal answers it itself.
  *`DomainArmSessionGateHandoffMvcTest`, `SessionGateHandOffArmTest`.*
- [x] A WebSocket handshake asks the gate despite a fresh cached "yes", so wording that came into
  force since marks the socket for its `4003` close. *`TermsGateTest`, `HomeLocationGateTest`.*
- [x] On a gate's own page a gate refusal is never handed off again, so the page cannot redirect to
  itself: a page section falls back, a direct refusal is shown. *`SessionGateFilterTest`,
  `SectionFallbackTest`, `GlobalExceptionHandlerTest`, `SectionSessionGateHandoffMvcTest`.*
- [x] A held member reads every legal page and the licences with each chrome read and the page's
  own read refused by the gate, the purchasing switch's cache cold: the page answers `200` with
  the chrome degraded and is marked for the scripts, never redirected to the gate; a direct
  refusal there is shown, not handed off. *`GateExemptPageChromeMvcTest`, `SessionGateFilterTest`,
  `BackendFallbackReauthenticationTest`, `GlobalExceptionHandlerTest`.*
- [x] Every gate's refusal carries `sessionGate: true`, and the frontend kernel tells a gate's
  refusal by it alone. *`SessionGateAccessFilterTest`, `BackendErrorMapperTest`,
  `KernelGateCodeReachTest`.*

**Enforced by:** `TermsAcceptanceGateTest` (backend: refusal, both exemptions, non-UUID subjects,
the test-profile arming), `SessionGateAccessFilterTest` (the gates' order and exemptions),
`TermsGateTest` (frontend: redirect, the AJAX header, the SSE `terms-gate` handoff and that it
fires only while the gate is closed, the WebSocket mark and that a plain request to the same
path is still redirected, the readable-documents exemption, fail-open, cache bound),
`SessionGateFilterTest`, `SessionGateClientParityTest` (the scripts' headers and events against the
gates), `KernelGateCodeReachTest` (no kernel class file carries a gate's code),
`SectionSessionGateHandoffMvcTest` (a section's gate refusal is handed off for both gates, and
falls back on the gate's own page), `SharedFallbackSessionGateHandoffMvcTest` +
`BackendErrorResponsesTest` + `BackendFallbackReauthenticationTest` (the relay's and the
fallbacks' hand-off with a warm cached pass), `DomainArmSessionGateHandoffMvcTest` (a handler's
own catch arm hands off), `SessionGateHandOffArmTest` (no catch arm of a domain package that can
catch a gate's refusal answers it itself), `SessionLossOnlyGuardConfinementTest` (the
reauthentication-only guard stays with the gate machinery and the layout chrome),
`GateExemptPageChromeMvcTest` (the legal pages and the licences render for a held member with
every chrome read refused),
`BackgroundReadGateContractTest` (the client half: every read goes through `krtFetch.get`,
which sends the XHR marker, offers the answer to `krtSessionGate` and refuses a redirect; no raw request in
any script or template; the polls disarm on a gated answer — pinned against the shipped JS and
templates; REQ-FE-031), `TermsAcceptanceQueryDataTest` + `TermsAcceptanceServiceTest` (append-only history,
version scoping, one-sided cache, sort translation), `TermsAcceptancePageControllerTest`, `TermsVersionParityTest`,
`AdminTermsPageControllerTest`, `TermsDocumentStructureTest`,
`LiveSyncSyncHandshakeInterceptorTest` + `LiveSyncWebSocketHandlerTest` +
`LiveSyncCloseCodeWireParityTest` (the WebSocket handoff: the mark is relayed, the socket is closed
with `4003` and the consent URL, the refusal costs no per-user socket slot, and the code cannot
drift from the client's) · **Code:** `TermsVersionProvider`, `TermsAcceptanceService`,
`identity.api.TermsAcceptanceGate`, `identity.api.TermsConsentCheck`, `platform.api.SessionGate`,
`SessionGateAccessFilter`, `identity.web.TermsGate`, `kernel.security.SessionGate`, `SessionGates`,
`SessionGateFilter`, `kernel.backend.SessionGateRefusalException`, `SectionFallback`,
`BackendErrorResponses`, `kernel.security.SessionGateHandoff` (the leaf that keeps the frontend's
`config` → `websocket` handoff acyclic), `TermsController`, `AdminTermsController` · **Monitoring:**
`basetool_terms_acceptances_total`, `basetool_terms_accepted_users`,
`basetool_terms_refused_subjects`, `TermsConsentRolloutStalled`,
`basetool_livesync_socket_rejected_total{reason="terms_gate"}` (every session gate's socket
refusal) · **Decision:** ADR-0128, ADR-0385

### REQ-SEC-029 — A path-scoped filter matches the DECODED path, never the raw request URI

Any servlet filter whose scope is a path — "apply to `/api/**`", "skip unless `/exchange/**`", "cap
these configured paths" — MUST decide that on the **decoded** path, by matching a parsed `PathPattern`
against `PathContainer.parsePath(...)`. It MUST NOT use `HttpServletRequest#getRequestURI()` in a
`startsWith` / `equals` / `List#contains` test. The exchange's route lists are held to it as well
(REQ-XCH-001): the backend's `ActingMemberFilter` list of `/api/v1/exchange/**` routes and the
gateway's `ExchangeRoutes` table are parsed `PathPattern`s matched against a parsed path.

`ActingMemberFilter` accepts an acting member on the exchange routes alone; the web import endpoints
`POST /api/v1/refinery-orders/import-extract` and `POST /api/v1/personal-blueprints/import/preview`
refuse the header as `endpoint_not_bound`.

`getRequestURI()` is the **raw, still percent-encoded** URI per the servlet spec, while Spring MVC
routes on the **decoded** path. The two therefore disagree, and the disagreement is exploitable in
one direction only: `GET /%61pi/v1/missions` fails a raw prefix test — the filter skips it — and
`RequestMappingHandlerMapping` then decodes `%61pi` back to `api` and dispatches it to the handler
anyway. The default `StrictHttpFirewall` does not close this: it blocklists `%2e`, `%2f`, `%5c`,
`%25`, `%00`, `;` and `//`, but not ordinary letter escapes, and no custom `HttpFirewall` is
installed. `ServletRequestPathUtils.getParsedRequestPath(request).pathWithinApplication().value()`
is **not** the fix either — `PathContainer.Element#value()` is contractually the unmodified
original; `PathSegment#valueToMatch()`, which `PathPattern` matches on, is the decoded one.

**Direction matters, and only one direction is a defect.** A raw test that decides *inclusion in a
protective scope* fails **open** — this is the defect. A raw test that decides an *exemption from* a
gate fails **closed**: encoding can only break such a match, so the caller gets more enforcement,
not less. The deny-list bot filters and the backend access log's skip list therefore keep their raw
string tests; the boundary in each of those cases is the backend gate, which does match on the
decoded path.

> [!important] Amended 2026-09-13 — the frontend's gate-exemption list is no longer carved out
> This requirement used to name two more deliberate exceptions: `BackendRoleSyncFilter`
> (waiting-page redirect exemptions, static-asset skip) and `TermsAcceptanceGateFilter`
> (consent-page redirect exemptions), on the ground that decoding an exemption list only *widens*
> it. Two things undid that. Both filters now read one list, `frontend/kernel/security/PublicPaths`
> (REQ-SEC-052), so the exception no longer described where the code was; and the widening argument
> proved too coarse to be right.
>
> `PublicPaths` answers the same question `SecurityConfig`'s `permitAll` list answers, and Spring
> Security matches that list with a `PathPatternRequestMatcher` — on the **decoded** segment.
> Matching raw therefore made the two layers disagree about the same path:
> `/.well-known/assetlink%73.json` (`%73` is `s`) was `permitAll` and gate-exempt in neither filter,
> so the URL layer admitted the request and the gate below it redirected. Fail-closed, and a
> redirect rather than an exposure — but `PublicPaths` exists to be the *one* answer to "may a
> session gate redirect this path", and it was not the one answer for encoded spellings. That is the
> same defect as the two drifted `isStaticAsset` copies the class was extracted to replace, one
> layer down.
>
> **The widening is bounded, and that is what makes it safe.** A `PathPattern` decodes per segment
> and never re-joins them, so a spelling can only reach an entry `SecurityConfig` already
> `permitAll`s under that same spelling: the set of exempt **resources** is unchanged, and only the
> set of spellings that map onto them grows. Decoding the whole string instead — the shape this
> paragraph was right to fear — would have been fail-**open**: `/css%2f../missions` decodes to
> `/css/../missions`, which passes a `startsWith("/css/")` that Spring Security's own `/css/**`
> refuses, because a decoded `%2F` stays inside its segment.
>
> Found in the review of PR #1870 and fixed as its own change. Owner-approved 2026-09-13.

The rule is enforced by tests, not by review: each converted site carries a **direct filter test**
driving an encoded spelling. It cannot be a MockMvc test — MockMvc normalises the path before the
filter runs, so such a test passes against the broken code.

**Acceptance**

- [x] The two `/api/**` access gates refuse `/%61pi/…`: the pending-approval gate (REQ-SEC-017) and
  the consent gate (REQ-SEC-028).
- [x] The ingest-scoped filters — payload cap, rate limit and the access log (the client-identity
  gate until 2026-09-28) — share one `IngestPathScope` decision made on the decoded path, so an
  encoded spelling can neither shed a gate nor go unlogged.
- [x] The backend body-size cap matches its configured paths as patterns against the decoded path;
  the scope stays exact, so a path merely prefixed with a configured one is still uncapped.
- [x] API GET responses keep their revalidation headers under an encoded spelling.
- [x] The acting-member bound is matched on the decoded path: the ingest gateway may name another
  member only on the exchange routes, in both directions — an encoded spelling of an unbound path
  stays refused, and an encoded spelling of a bound one still acts (ADR-0129); the former ingest
  import endpoints refuse the header since 2026-09-28.
- [x] Every converted site has a direct filter regression test that fails against the raw idiom.
- [x] The frontend's gate-exemption list decides on the decoded path, so `permitAll` and both
  session gates accept the same spellings of a public document (REQ-SEC-052). The exempt
  **resource** set is unchanged; an encoded slash cannot manufacture an asset prefix, and a
  double-encoded spelling is not decoded a second time.

**Enforced by:** `PendingApprovalAccessFilterTest`, `TermsAcceptanceGateTest`,
`ActingMemberFilterPathMatchingTest`, `IngestPathScopeTest`,
`FiltersTest`, `RequestLoggingFilterTest` (ingest), `RequestBodySizeLimitFilterTest`,
`ApiCacheControlFilterTest`, `PublicPathsTest` · **Code:** `IngestPathScope`,
`PendingApprovalAccessFilter`, `SessionGateAccessFilter`, `ActingMemberFilter`,
`RequestBodySizeLimitFilter`, `ApiCacheControlFilter`, `RateLimitingFilter` (backend + ingest),
`PayloadSizeLimitFilter`, `RequestLoggingFilter` (ingest), `PublicPaths` (frontend)

### REQ-SEC-030 — The native mobile client's refresh token MUST be sender-constrained, its access token MUST NOT be *(superseded)*

> **Superseded 2026-10-17 (ADR-0268, #2674).** The Android app is discontinued and its Keycloak
> client `basetool-android` is deleted, so no client in the realm holds a DPoP-bound refresh token.
> `scripts/provision-keycloak-realm.py` now deletes the `krt-mobile-dpop-policy` policy, the
> `krt-mobile-dpop` profile and the client wherever they remain (REQ-OPS-033, ADR-0202), and
> `scripts/provision-keycloak-mobile-client.py` and `scripts/verify-dpop-binding.py` are gone. The
> finding that the per-client switch re-binds the access token, and that the password grant
> mis-reports the binding, stays true of Keycloak and is kept below for the next public client.

The public Android client (`basetool-android`) MUST hold a **DPoP-bound refresh token** and MUST
receive **plain Bearer access tokens** carrying no `cnf` claim. RFC 9700 §2.2.2 requires a public
client's refresh token to be sender-constrained or rotated; rotation is unavailable because
`revokeRefreshToken` is a realm setting deliberately left off (REQ-SEC-012), so binding is the only
remaining path. The access token must stay unbound because the backend's resource server refuses a
`cnf.jkt`-bearing token on the plain Bearer path.

The binding MUST be produced by a **client policy**, not by the per-client "Require DPoP bound
tokens" switch: a client profile whose only executor is `dpop-bind-enforcer` with
`allow-only-refresh-token-binding` enabled, attached by a policy scoped through the `client-roles`
condition naming a marker client role that only this client carries. The per-client attribute
`dpop.bound.access.tokens` MUST remain `false` — setting it overrides the profile and re-binds the
access token.

The client MUST keep direct access grants disabled. Beyond the ordinary reason, the password grant
**mis-reports this very requirement**: it binds the access token on the initial grant and narrows it
only from the first refresh, so a verification run through it draws the opposite conclusion to the
authorization-code flow the app uses.

The app MUST send DPoP proofs on token-endpoint calls only, never on an API call, and MUST take
profile claims from the ID token rather than `/userinfo`, which answers HTTP 500 for a client under
this policy.

Realm changes implementing this MUST merge into the two client-policy lists rather than replacing
them — both endpoints replace the realm-global list wholesale — and MUST apply the client
configuration **before** attaching the policy, because Keycloak refuses every write to the client
**representation** (`PUT clients/{id}`) while the policy is attached. The lock stops there: the
client's sub-resources, role scope mappings among them, stay writable with the policy in place
(measured, Keycloak 26.7, 2026-08-21), so a REQ-SEC-035 scope change needs neither the detach dance
nor the provisioning service account.

**Acceptance**

- [x] In the authorization-code flow the token response is `token_type: Bearer`, the access token
  carries no `cnf`, and the refresh token carries `cnf.jkt` (verified against Keycloak 26.7,
  2026-08-17).
- [x] A refresh presented without a proof, or with a different key, is refused — re-measurable with
  `scripts/verify-dpop-binding.py`, which drives the authorization-code flow the app uses and fails
  the run unless the refusals carry `invalid_dpop_proof` and `invalid_grant` respectively
  (2026-08-19, Keycloak 26.7).
- [x] The binding survives refresh-token rotation.
- [x] A client in the same realm without the marker role is unaffected.
- [x] The provisioning script merges by name, preserving foreign client policies, and applies
  detach → configure → attach in that order.
- [x] Verification fails loudly when `dpop.bound.access.tokens` is flipped on, when the marker role
  is missing, or when the policy is present but unscoped.

**Enforced by:** `provision-keycloak-realm.test.sh` section 4, which pins the retirement — policy
detached before the profile is removed, profile removed before the client is deleted, foreign
policies and profiles kept · **Code:** `scripts/provision-keycloak-realm.py` (`plan_retired`,
`REQ-OPS-033`) · **Decision:**
[ADR-0131](../adr/0131-mobile-auth-refresh-only-dpop-binding.md) · **Measurements:**
[`ANDROID_API_EXPOSURE_PLAN.md`](../archive/ANDROID_API_EXPOSURE_PLAN.md) section 7

### REQ-SEC-031 — Sensitive GET families MUST be uncacheable, not merely revalidatable

> [!note] Amended 2026-11-12 (ADR-0268) — the public API vhost is gone
> The paragraph on the intermediary a public API vhost made plausible is past tense: the vhost is
> removed and the backend is internal-only. The classification and its gate are unchanged.

> [!note] Amended 2026-10-17 (#2673) — two families leave with their operations
> `/api/v1/live-sync/**` leaves the `no-store` list with the bridge (ADR-0274) and `/api/v1/app/**`
> leaves the revalidatable list with the app floor (REQ-API-020, superseded): 33 `no-store` families
> and 29 revalidatable ones. The classification rule is unchanged, and so is the property that
> matters most about it — an `/api` path no family classifies answers `no-store` at runtime, so an
> omission still fails safe.

> [!note] Amended 2026-10-03 (plan D-18, guard G-07) — every family is classified
> Every API family is now classified **explicitly**, in one place (`NoStoreApiScopes`), as
> `no-store` or revalidatable, and a test over the real handler mappings fails on a mapping no family
> classifies. Twelve families that had been storable by omission were reviewed and moved to
> `no-store` (listed below); the Materialbörse exclusion this requirement used to state is
> withdrawn. An `/api` path no family classifies answers `no-store` at runtime, so an omission now
> fails safe.

API GET responses of every sensitive family MUST carry `Cache-Control: private, no-store`; every
other family MUST be listed as revalidatable and keeps `no-cache, must-revalidate`. The rule for
deciding: a family that serves **personal data or data specific to the calling member** (their
holdings, their status, viewer-specific flags such as `mine` or `canEdit`, named position holders)
is `no-store`; **shared reference or catalogue data** is revalidatable. The most specific matching
family decides, so a sub-family can differ from its parent.

| `no-store` | What makes it sensitive |
| --- | --- |
| `/api/v1/bank/**` (the org-unit slice `/api/v1/bank/org-units/**` included) | bank ledgers, balances and holder handles |
| `/api/v1/mission-templates/**`, `/api/v1/missions/template-choices`, `/api/v1/missions/template-preview/{templateId}` | reusable planning content scoped to the caller's management reach or effective mission owner |
| `/api/v1/users/**`, `/api/v1/me/**` | member records, the caller's own context |
| `/api/v1/navigation/**` | **new** — one member's own navigation preferences (REQ-UI-032) |
| `/api/v1/notifications/**` | one member's feed, including the SSE stream, and the recipient rules, whose selector can name an individual member |
| `/api/v1/missions/*/finance-entries/**`, `/api/v1/operations/**` | ledgers and payouts |
| `/api/v1/personal-inventory/**`, `/api/v1/personal-blueprints/**`, `/api/v1/inventory/**`, `/api/v1/hangar/**`, `/api/v1/refinery-orders/**` | holdings and profit figures |
| `/api/v1/roles/**`, `/api/v1/settings/**`, `/api/v1/catalog/admin/**`, `/api/v1/blueprints/admin/**` | the administration of roles, of the raw key store (ADMIN-only reads, REQ-SEC-083), of the catalogue (imports, quality tiers, sync reports) and of the default blueprints; the other administration trees sit under `users`, `terms`, `personal-*`, `hangar`, `notifications` and `connected-apps`, which are `no-store` already |
| `/api/v1/blueprint-alias-reviews/**` | personal import proposals and the accounts that submitted them (REQ-INV-014) |
| `/api/v1/audit/**` | **new** — who did what, by actor |
| `/api/v1/supply/**`, `/api/v1/purchasing/**` | the needs' purchase fields, donors, deals, partners and the delegates' limits |
| `/api/v1/patch-changes/**` | the administration of patch changes (REQ-PATCH-008): the history with the triggering admins' names |
| `/api/v1/loadouts/**` | a member's own loadouts (REQ-LOADOUT-001) |
| `/api/v1/share-codes/**` | what a share code opens for the caller (REQ-TRADE-090) |
| `/api/v1/reputation/**` | a member's own faction standings and an admin's view of a member's (REQ-REP-002, REQ-REP-003) |
| `/api/v1/announcements/**` (the public banner `/api/v1/announcements/current` excepted, the admin read `/api/v1/announcements/current/admin` included) | the read marker is the caller's own state; the admin read is an administration tree |
| `/api/v1/connected-apps/**` | **new** — the member's installations and their activity |
| `/api/v1/exchange/**` | **new** — the acting member's stock, ships, blueprints and installation |
| `/api/v1/leitung/**` | **new** — the units the caller leads, their rosters and the caller's permissions |
| `/api/v1/live-sync/**` | **new** — the stream names the topics accepted for this caller |
| `/api/v1/material-exchange/**` (the request board `/api/v1/material-exchange/requests/**` included) | **new** — viewer-specific `mine` / `viewerInterested`, interested handles, and the member's own releasable stock |
| `/api/v1/orders/**` | **new** — assignee and requester handles, claims, handovers, blueprint owners, viewer `canEdit` |
| `/api/v1/leadership/**` | **new** — the Leitung rosters and viewer-specific capability flags |
| `/api/v1/special-commands/*/members/**`, `/api/v1/squadrons/*/members/**` | **new** — member rosters |
| `/api/v1/starmap/matches/**` | the places where the caller has stock, and what a member filters the map by |
| `/api/v1/starmap/places/**` | the caller's own and unit stock at a place, beside its details, trade and shops |
| `/api/v1/terms/**` | **new** — `/terms/status` is the caller's own acceptance |
| `/api/v1/starmap/measurements/**` | what a member measures, the ship they fly and their own ships |
| `/api/v1/trade-routes/**` | a member's own route jobs, ships, stop overheads, saved and shared routes (REQ-TRADE-014, REQ-TRADE-039, REQ-TRADE-080, REQ-TRADE-087); a share code opens the frozen copy behind it (REQ-TRADE-091). The aggregates of the stop ratings (REQ-TRADE-118); a member's own reports are theirs alone (REQ-TRADE-119), `POST …/ratings/reset` is `ADMIN` only (REQ-TRADE-120). The member's running flight and flight history are theirs alone; another member's id answers as an unknown one (REQ-TRADE-133, REQ-TRADE-150) |

The applied markers at `/api/v1/catalogue/correction-markers/*` (REQ-P4K-108) describe shared
catalogue records and revalidate. The markers of an owned blueprint stay under
`/api/v1/personal-blueprints/**` and use `private, no-store`.

Revalidatable: `announcements/current` (the public banner), `app`, `blueprints`, `cities`, `frequency-types`, `game-items`,
`job-types`, `kommando-groups`, `locations`, `manufacturers`, `material-categories`,
`material-external-aliases`, `materials`, `missions`, `org-hierarchy`, `org-units`, `outposts`,
`pois`, `quality-tiers`, `refining-methods`, the typed reads `orders/settings` and `refinery-orders/settings`, `ship-types`, `space-stations`, `special-commands`,
`squadrons`, `star-systems`, `starmap` (the map objects and `starmap/redirects`, not the other paths below),
`terminals`, `uex`, and two
catalogue sub-families inside a `no-store` parent: `/api/v1/exchange/catalog/**` and
`/api/v1/terms/document`. The game-item catalogue (`/api/v1/game-items/**`) and the refinery yield
matrix of a location (`/api/v1/locations/*/refinery-yields/**`) are catalogue data and revalidate;
before wave 5 of the API cut the Lager twin of the catalogue and the yield matrix sat in `no-store`
families (`/api/v1/inventory/**`, `/api/v1/refinery-orders/**`).

**One bank family, two audiences.** `/api/v1/bank/**` covers the bank-employee surface and the
member-facing account a shipped client actually reads at `/api/v1/bank/org-units/**` (it lay at
`/api/v1/org-units/bank/**`, a family of its own, until wave 4 of the API cut), and its transaction
rows carry a `holderHandle`. Listing only the employee half — as this requirement originally did —
left the member bank ledger, along with the mission finance reads, the personal holdings and the
refinery profit figures, on the storable directive: exactly the families the public API vhost
added, and exactly the data the rule exists for.

**A missing family is actively downgraded, not merely un-opted-in.** `ApiCacheControlFilter` runs at
`HIGHEST_PRECEDENCE + 20`, ahead of the Spring Security chain, and sets `Cache-Control` before
`CacheControlHeadersWriter` would — and that writer only acts when the header is unset. So a
sensitive family absent from the list loses the framework's own default `no-store`. Adding a
sensitive GET family means adding it to `NoStoreApiScopes` in the same change — which since
2026-09-10 also takes it out of the ETag buffer, because both filters read that one list.

The Materialbörse (`/api/v1/material-exchange/**`, which since wave 6 of the API cut also serves the request board formerly at `/api/v1/material-requests`) used to be
excluded as an org-wide shared board. That was wrong for what it serves: each board row carries the
viewer-specific `mine` and `viewerInterested` flags, and `/material-exchange/releasable-items` is
the member's own inventory — holdings, which are `no-store` everywhere else. It is `no-store` since
2026-10-03.

The distinction is not cosmetic. `no-cache, must-revalidate` permits an intermediary to **store** the
body and reuse it after a successful revalidation; only `no-store` forbids the copy existing at all.
For master data and mission lists the weaker directive is the right trade. For a bank ledger, a
member record — the only PII the API serves — or one person's notification feed it is not: a
corporate middlebox, a shared proxy or a browser disk cache would be holding data that must not
outlive the response.

While the backend was reachable only from the frontend across an internal network there was no
intermediary for the header to talk to. The public API vhost made one plausible (ADR-0135), which
is what turned this from theory into a control; it is removed (ADR-0268).

The scope MUST be matched against the **decoded** path (REQ-SEC-029), so an encoded spelling such as
`/api/v1/%62ank/accounts` cannot fall back into the weaker directive. The list is maintained in code
rather than configuration: which data is sensitive is a property of the domain, not of a deployment.

**The list has a second reader since 2026-09-10** (ADR-0161 §8.3), and therefore lives in its own
type, `NoStoreApiScopes`, rather than privately inside `ApiCacheControlFilter`.
`StreamAwareShallowEtagHeaderFilter` skips these families too, because Spring's `isEligibleForEtag`
already refuses to generate an ETag once `Cache-Control` carries `no-store` — so those responses
were being buffered in full, in memory, for a header the framework had already decided not to emit.
Skipping them changes no response header at all.

What this adds to REQ-SEC-031 is an obligation in the other direction: **a family added to the list
now also leaves the ETag buffer, and a family removed from it re-enters one.** A second copy of the
list would let the two drift — ADR-0135's argument about a second copy of an authorisation rule,
applied to a rule about caching — so there is exactly one, and a test asserts that both filters
answer from it identically for seventeen paths.

**Acceptance**

- [x] Every listed family answers with `private, no-store`, including the notification SSE stream.
- [x] The member bank, mission-finance, personal-inventory, personal-blueprint, inventory, hangar
  and refinery-order reads in the frozen external contract are covered — asserted at the
  bare collection path as well as a child, since the bare path is itself an endpoint a client calls.
- [x] An encoded spelling of a sensitive path still gets `no-store`.
- [x] Other `/api/**` GETs are unchanged (the shared listings keep `must-revalidate`), and non-API
  paths and writes are untouched.
- [x] `Vary: Accept, Accept-Encoding` is set on the sensitive families. `Accept` joined it when
  §8.5 gave every `/api` path a second encoding (REQ-API-011): two representations at one URL means
  a cache keyed on the URL alone could hand a CBOR body to a JSON client. It buys nothing on *these*
  families — `no-store` keeps them out of every store to begin with — and is asserted here anyway,
  because a filter that emitted the header on one bucket and not the other would be a difference
  nobody chose.
- [x] The ETag filter skips exactly the same families, and no response header changes when it does
  (`StreamAwareShallowEtagHeaderFilterTest`, which asserts the premise against Spring's own filter
  rather than against a reading of its source).
- [x] The committed `openapi.json` documents it the same way: a `GET` of a `no-store` family carries
  `Cache-Control` (`private, no-store`) and neither an `ETag` nor a `304` response, every other
  `GET` the `ETag`, `Cache-Control` (`no-cache, must-revalidate`) and `304`
  (`OpenApiCachingConfig`, classified by `NoStoreApiScopes`; `OpenApiCachingConfigTest`).
- [x] Every `/api` mapping of the real dispatcher belongs to a classified family, and every family
  names at least one mapping (`ApiCacheFamilyCoverageTest`, selection floor 572 mappings).
- [x] Every `GET` mapping, with its path variables filled, answers its family's directive through
  the real filter chain (floor 244), and one authenticated read per `no-store` family keeps
  `no-store` past its handler (floor 27).
- [x] A planted unclassified family is reported (`PathControlInventoryTest`) and an unclassified
  `/api` path answers `no-store` (`NoStoreApiScopesTest`).

**Enforced by:** `ApiCacheControlFilterTest`, `NoStoreApiScopesTest`,
`StreamAwareShallowEtagHeaderFilterTest`, `ApiCacheFamilyCoverageTest`, `PathControlInventoryTest` ·
**Code:** `ApiCacheControlFilter`, `NoStoreApiScopes`, `StreamAwareShallowEtagHeaderFilter`

### REQ-SEC-032 — The anonymous surface MUST NOT be an amplification lever

> [!note] Amended 2026-11-12 (ADR-0269) — one anonymous read is left
> `GET /api/v1/app/version-policy` is removed with the app floor (REQ-API-020, superseded), so the
> note of 2026-09-06 below counts one anonymous read where it counted two; the lesson it states is
> unchanged.

> [!note] Amended 2026-10-17 (ADR-0272, #2673) — the limiter stays, and its reason is now a smaller
> one
> Both rate limiters are **kept**. The per-IP budget was written when the API vhost put `/api/v1` on
> the internet; with the backend internal-only (ADR-0268) it no longer faces an anonymous internet
> caller, and what it still does is the part that was always load-bearing: it bounds *one member's
> browser* rather than one container, which is why the frontend relays the member's address at all
> (REQ-SEC-011). Narrowing `trusted-proxies` to the frontend and ingest networks is what keeps that
> key honest — a peer on an internal network that is not a relay can no longer claim to speak for an
> arbitrary member. The edge keeps the budgets that protect the surfaces still facing the internet
> (ADR-0256).
>
> **A relay that stops sending the header degrades attribution, not authorisation.** The per-`sub`
> budget of REQ-SEC-033 is unaffected; the per-IP budget would key on the calling container, which
> makes it coarse rather than wrong.

> [!note] Amended 2026-09-06 (ADR-0159) — the lesson outlived the surface
> There is no anonymous surface left to bound: `AnonymousPageSizeFilter` and its page-size ceiling
> are gone, and no paginated endpoint answers an unauthenticated caller. The one that does
> (REQ-SEC-052) is unpaginated, and the per-IP limiter bounds it.
>
> **The verb-agnostic lesson below is the part that stays load-bearing.** A tightening placed above
> an all-verb `permitAll` must itself be all-verb, or the rule underneath grants every verb the
> tightening does not claim — that is how a `HEAD` once ran the material price matrix query
> anonymously and returned its `Content-Length`. The remaining anonymous read is `GET`-scoped on
> purpose, and `AnonymousSurfaceSweepTest` issues a `HEAD` against every `GET` mapping for exactly
> this reason.
>
> The `basetool_http_error_total{code="PAGE_SIZE_TOO_LARGE"}` label value disappears with the
> filter (REQ-OBS-011's bounded-label review).

`PaginationUtil` clamps `size` at 100 000. That is correct for the authenticated consumers that
page-walk large catalogues and far too generous for endpoints anyone on the internet can reach once
the API vhost is live: one request would return an entire catalogue, and repeating it is the cheapest
amplification the surface offers.

Two rules follow.

**The material x terminal price matrix MUST require authentication — both of its shapes.** `GET
/api/v1/materials/matrix` is the largest single response the API can produce and used to fall into
the catalog `permitAll` through `/api/v1/materials/**`. It is operating data rather than guest
content, and its only consumer is a page controller annotated `@PreAuthorize("isAuthenticated()")`,
so the carve-out costs nothing. Because Spring Security takes the **first** matching rule, the
authenticated matcher MUST stay above the catalog block; moving it below re-opens the surface with
no other symptom.

The matcher MUST be **verb-agnostic**, not scoped to `GET`. Spring Security compares the method with
`String.equals`, so a `HttpMethod.GET`-scoped tightening does not claim `HEAD` — which then falls
through to the all-verb catalog `permitAll` underneath, and Spring MVC answers `HEAD` from the
`@GetMapping` handler. The query therefore ran anonymously and the response's `Content-Length` came
back. The general rule: **a method-scoped tightening placed above an all-verb `permitAll` grants
every verb it does not claim.**

The anonymous page-size ceiling used to be evaluated with **the same parser Spring's binder uses**
(`NumberUtils#parseNumber`), refusing what that parser rejects rather than letting it through:
`Integer.parseInt` is stricter and throws on `0x186A0`, `#186A0` and embedded whitespace, all of
which the binder accepts, so treating "unparseable" as "within the limit" made the ceiling
bypassable with three characters. **Retained as the lesson, not as a rule** — the ceiling and its
filter are gone with the anonymous surface (see the amendment above). The general form still holds
anywhere a guard and a binder read the same string: *parse it the way the thing you are guarding
will parse it.*

`GET /api/v1/materials/{id}/terminals` — the per-material slice of that same matrix, which the
inventory page uses to suggest where to sell — is covered by the identical reasoning and was
**missing from the rule until it was caught in production**. Its only consumer is authenticated, so
a token costs nothing there either, while leaving it out published UEX trade prices per material to
anyone who could reach the API vhost. The nightly `edge-deny-probe` asserted `401` for it from the
day the phase-3 paste landed and got `200` every night: the expectation was right and the matcher
was simply absent. Size is not the argument for this one — one material's terminal list is small —
which is why it has to be stated rather than inferred from the amplification rule above.

**The same data had three more doors, found on 2026-09-06.** `GET /api/v1/materials/prices-overview`
answered `200` anonymously, `GET /api/v1/materials/{id}/prices` answered `200`, and `GET
/api/v1/materials/profit-calculation` answered `500` — dispatched anonymously and crashing, which
is not a gate either. `MaterialPriceOverviewDto` carries `minPriceBuy` and `maxPriceSell`,
`MaterialPriceDto` carries `priceBuy`, `priceSell`, `scu*` and `terminalName`, and the profit
calculation is the route arithmetic over both. **All three MUST require authentication**, for the
identical reason as `matrix` and `{id}/terminals`: this is UEX trade data, not guest content, and
every consumer of it is an authenticated screen.

They were found while the Android app's Handel screens were being admitted at the API vhost
([`API_VHOST_ROLLOUT_RUNBOOK.md`](../archive/API_VHOST_ROLLOUT_RUNBOOK.md), phase W — archived). That ordering is the lesson worth keeping: **a path is
measured anonymously before it is admitted, and what the measurement says is acted on first.**
Admitting these as they stood would have published trade prices to the internet — the vhost would
have let them through and the backend would not have stopped them.

`GET /api/v1/materials/{id}` used to stay anonymous deliberately — `MaterialDto` is catalogue only
(name, quantity type, category, flags, **no price**), and `/api/v1/materials/search` had published
those same fields anonymously since the vhost's phase 2. **REQ-SEC-052 closed it with everything
else**: the public surface is now an enumerated list of four backend paths and this is not one of
them. The paragraph is kept because the reasoning is still the reason it was the *last* catalogue
read to go, not because the exemption survives.

*Retired 2026-09-06 with `AnonymousPageSizeFilter` (ADR-0159) — kept for the reasoning:* **an
unauthenticated caller MUST NOT request more than 1000 entries per page**, and the refusal MUST
be an explicit `400` naming the limit rather than a silent reduction. Silently clamping is the defect
ADR-0104 forbids: the caller gets fewer rows than it asked for, cannot tell, and any surface built on
a single large page then presents an incomplete list as complete. A page-walking consumer is
unaffected either way, since it asks for pages until they run out. The ceiling is 1000 because that is
exactly what the existing anonymous callers request — the guest order form's pickers and the catalogue
page-walks — so it costs the legitimate flows nothing.

Authenticated callers are clamped by the kernel page policy of REQ-API-005: 1 000 by default,
100 000 only on the reviewed opt-outs. The scope is matched on the **decoded** path (REQ-SEC-029).

**Acceptance**

- [x] `GET /api/v1/materials/matrix` answers 401 without a token — and since REQ-SEC-052 so does the
  rest of the material catalogue.
- [x] `GET /api/v1/materials/{id}/terminals` answers 401 without a token (`SecurityTest`).
- [x] `GET /api/v1/materials/prices-overview`, `GET /api/v1/materials/{id}/prices` and `GET
  /api/v1/materials/profit-calculation` answer 401 without a token
  (`AnonymousSurfaceSweepTest`; `ApiVhostAnonymousSurfaceTest` and the vhost rows of the nightly
  `edge-deny-probe` pinned them until the vhost was removed, ADR-0268).
- [x] `GET /api/v1/materials/{id}` answers `401` without a token like every other catalogue read
  (REQ-SEC-052); it was the last one to close and is swept rather than pinned as an exemption.
- [x] ~~An anonymous request with `size=50000` is refused with `400` and the stable code
  `PAGE_SIZE_TOO_LARGE`.~~ Retired with `AnonymousPageSizeFilter` (ADR-0159): no paginated endpoint
  answers an unauthenticated caller, so there is no anonymous page to bound.
- [x] ~~An anonymous request with `size=1000` still succeeds.~~ Same.
- [x] An authenticated caller with `size=50000` gets the page REQ-API-005 allows: 100 000 on a
  reviewed opt-out, 1 000 elsewhere (`PageCeilingTest`).

**Enforced by:** `SecurityTest`, `AnonymousSurfaceSweepTest` (the `HEAD`-per-`GET` pass that carries
the verb-agnostic lesson forward) · **Code:** `SecurityConfig`

### REQ-SEC-033 — An authenticated account MUST have a budget of its own

> [!note] Amended 2026-10-17 (ADR-0274, #2673) — one stream connect, not two
> The budget counted two SSE connects: the notification stream and the app's live-sync stream. The
> latter is removed with the bridge, so `SubjectRateLimitingFilter.LIVE_SYNC_CONNECT` is gone and
> `SSE_CONNECT` — `/api/v1/notifications/stream` — is the only read that spends from the write
> bucket. The reason is unchanged and is the reason the budget keys on `sub` at all: an SSE connect
> holds a server-side emitter open, so a reconnect loop is worth bounding by identity rather than by
> network position.

Every `/api/**` write (`POST`, `PUT`, `PATCH`, `DELETE`) and the notification SSE connect MUST be
bounded by a per-authenticated-subject token bucket, keyed on the JWT `sub`, in addition to the
per-IP buckets of REQ-SEC-011.

The per-IP limiter bounds a **network position**, which is the wrong unit in both directions. Behind
CGNAT many unrelated members share one IPv4, so a budget tight enough to matter throttles innocents;
and a caller with a pool of addresses is not bounded by it at all. The `sub` is bound to a Keycloak
identity and cannot be chosen by the client, so it is the only key that bounds an *account*. The
ingest gateway reached the same conclusion for the same reason (REQ-INGEST-005).

Reads other than the SSE connect — and the export carve-out below — are deliberately left to the
per-IP budget: they are cheap and are what a legitimate client hits most. Writes cost database work and produce audit rows, and an SSE
connect holds a server-side emitter open, so a reconnect loop is worth bounding by identity. Both
share one bucket on purpose — they come from the same client, and splitting them would let one
starve the server while the other stayed within its own budget.

Anonymous requests MUST pass through: they carry no subject to key on, and the per-IP limiter is
their bound (the anonymous page-size ceiling of REQ-SEC-032 went with the anonymous surface; the few
anonymous paths REQ-SEC-052 leaves are unpaginated). The budget MUST be enforced after
the pending-approval and terms gates, so a caller refused there does not spend a token first. The
scope MUST be decided on the **decoded** path (REQ-SEC-029). The rejection MUST reuse the per-IP
limiter's contract: `429`, the stable code `RATE_LIMIT_EXCEEDED`, the
`X-Rate-Limit-*` headers including a retry hint, a `Retry-After` header carrying the same whole
seconds until the bucket refills, and a `correlationId` that the body and the `X-Correlation-Id`
header share. The filter runs inside the security chain, before `CorrelationIdFilter`, so it reuses an
id already in the MDC and otherwise mints one, as the other filter-level producers do.

> [!note] Corrected 2026-10-03
> Until then this 429 sent no `Retry-After`, and its `correlationId` was `null`: the filter read the
> `X-Correlation-Id` response header, which `CorrelationIdFilter` only sets after the security chain.

The subject MUST NOT appear in a metric label or a log message — it is unbounded and it is PII. The
bucket map MUST be bounded so a flood of distinct subjects cannot grow it without limit.

> [!note] Amended 2026-09-22 — the export carve-out (APPSEC-10, owner decision of 2026-09-22)
> "Reads stay on the per-IP budget" did not hold up for the reads that render a whole document. Every
> `/api/**` path with an `export`, `export.json`, `statement`, `report`, `pdf` or `three-month-report`
> segment — the Art. 15 exports and their admin twin, the audit and bank-audit exports, both bank
> statements, the three-month bank report, the job-order handover reports and their preview — MUST
> spend from a **second, separate** per-subject bucket, `app.rate-limit.subject.export`: **10 per
> minute** by default, overridable per host through `APP_RATE_LIMIT_SUBJECT_EXPORT_CAPACITY` and
> `APP_RATE_LIMIT_SUBJECT_EXPORT_REFILL_PERIOD`, a capacity under 1 refusing to start. It is
> recognised by path segment, not by an endpoint list, so an export added later is covered without
> anyone remembering this filter. It is separate from the write bucket so downloads never cost an
> account its writes; an export that is also a write (the preview is a `POST`) spends from both, the
> export bucket first. The rejection is the same `429` / `RATE_LIMIT_EXCEEDED` contract, counted under
> the bounded label `bucket="subject_export"`, which the existing per-bucket alert
> `RateLimitRejectionRatioHigh` and the operations dashboard pick up without a change.

**The starmap's reads have two buckets of their own**: measuring, 60 per minute (REQ-MAP-007), and the
commodity and stock filters together, 120 per minute (REQ-MAP-035). Both are
separate from the write and export buckets, keep the rejection contract above, are configurable per
host and count under the bounded labels `bucket="subject_measure"` and `bucket="subject_map_filter"`.
A module gives an operation such a bucket by contributing a `SubjectBudget` bean; the operation then
spends from it and never from the write bucket.

**Acceptance**

- [x] A measurement spends from its own bucket and never from the write bucket
  (`SubjectRateLimitingFilterTest`, `RateLimitRuleCoverageTest`).
- [x] A filter read spends from its own bucket and never from the write bucket
  (`StarmapControllerTest`, `RateLimitRuleCoverageTest`).
- [x] A second write beyond the budget from the same subject is refused with `429` and a retry hint.
- [x] The `429` carries `Retry-After` equal to `X-Rate-Limit-Retry-After-Seconds` and a non-null
  `correlationId` equal to its `X-Correlation-Id` header, also through the real filter chain
  (`SubjectRateLimitingFilterTest`, `ProblemCodeRuntimeProbeTest`).
- [x] Two different subjects do not share a bucket.
- [x] Ordinary reads spend no tokens; the SSE connect does.
- [x] An encoded spelling of an API write cannot shed the budget.
- [x] Anonymous callers pass through untouched.
- [x] Rejections and attempts are counted under the bounded `bucket=subject` label.
- [x] An export beyond the export budget is refused with `429` while an ordinary read is not, and
  the export bucket is separate from the write bucket; counted under `bucket=subject_export`.
- [x] Every mapped endpoint with an export-like final segment falls under the export budget (the
  endpoint sweep in `SecurityFilterChainOrderTest`).

**Enforced by:** `SubjectRateLimitingFilterTest`, `SecurityFilterChainOrderTest` (the export sweep),
`BackendPropertiesValidationTest`, `ProblemCodeRuntimeProbeTest` · **Code:** `SubjectRateLimitingFilter`,
`SubjectBudget`, `RateLimitProperties.Subject`, `RateLimitProperties.Export`, `SecurityConfig`

### REQ-SEC-034 — A rejected registration MUST be recoverable through a supported admin action

Every approval state an account can be put into MUST have a way back out of it through the
application. A `REJECTED` registration MUST be visible to an admin and MUST be returnable to the
approval queue by an audited, admin-only action — without a manual database write and without
destroying the account.

Approval is fallible: an admin decides from a Discord handle and an optional server nickname, and a
member whose handle does not resemble their in-game name is exactly the case the automatic collision
check already fails to recognise (REQ-SEC-026). A wrong verdict is therefore expected, not
exceptional. Before this requirement it was also **terminal**: the queue read serves `PENDING` only,
so the row disappeared from the admin's view entirely, and the shared approve/reject body refuses
every non-`PENDING` row, so even an admin who knew the id was answered with a `409`. The account was
left permanently on the waiting page with no in-app remedy — the two supposed escapes both being
worse than the disease: a manual `UPDATE` against production bypasses the audit trail and violates
the read-only production policy, and deleting the account destroys its data and its history to
recover the person.

The reversal MUST move the account `REJECTED → PENDING` and MUST NOT be a `REJECTED → ACTIVE`
shortcut. The "only a still-`PENDING` registration may be decided" invariant exists to stop an
already-`ACTIVE` member from being silently stripped of their authorities by a re-decision, and
widening it to admit `REJECTED` would put the guard one editing mistake away from admitting `ACTIVE`
too. Routing the reversal through the queue keeps the invariant exactly as narrow as it is and makes
the re-approval travel the same audited path as any other approval.

The reversal MUST be refused for any account that is not `REJECTED`. A `PENDING` row needs no
reopening, and an `ACTIVE` member pushed back into the queue would lose their access — the very
failure the decision guard protects against.

The reversal MUST write its own audit row with its own decision value (`REOPENED`), not reuse
`APPROVED`. A reopen grants no access: the account lands `PENDING`, not `ACTIVE`. Recording it as an
approval would make the audit trail assert an access grant that never happened, and would make the
reversal indistinguishable from the re-approval that typically follows it moments later. The account
row's decision stamp (`approvedAt` / `approvedById`) MUST be cleared on reopen so a queued row never
displays a decision time; the history is not lost, because `user_approval_event` is the record.

The reversal MUST NOT notify. The approve/reject mail (REQ-NOTIF-014) announces a verdict and a
reopen is not one; the new-registration admin mail (REQ-NOTIF-012) would page the whole admin body
about an old registration the acting admin is already looking at.

The rejected-list read MUST serve `PENDING` and `REJECTED` only. `ACTIVE` is refused rather than
served — it would turn a small admin queue into an unbounded dump of every member, which is the user
administration surface's job and carries a different DTO.

**Monitoring interaction (deliberate).** `basetool_registration_pending_oldest_age_seconds` measures
from the registration's creation time, so reopening a months-old rejection makes the gauge jump to
that full age and can fire `RegistrationApprovalOverdue` (>48 h, `for: 10m`). This is accepted rather
than papered over: an admin who reopens and then decides within minutes never trips the `for` window,
and one who reopens and walks away has left a genuinely overdue item in the queue — which is what the
alert is for. Anyone triaging that alert immediately after a reopen should expect an age measured
from the original registration.

**Acceptance**

- [x] An admin can list the rejected registrations; a non-admin cannot.
- [x] An admin can reopen a rejected registration, which lands `PENDING` and re-enters the queue.
- [x] Reopening a `PENDING` or an `ACTIVE` account is refused with `409`, leaving its status and its
  access untouched.
- [x] A stale `version` on the reopen is refused with `409` and writes no audit row.
- [x] The reopen writes a `REOPENED` audit row carrying the acting admin and the optional note, and
  clears the account's stale decision stamp.
- [x] The reopen publishes no notification event.
- [x] `REJECTED → reopened → approved` reaches `ACTIVE` through supported actions only, leaving two
  audit rows.
- [x] `?status=ACTIVE` on the queue endpoint is refused with `400`.
- [x] The admin page renders the rejected table and moves a reopened row into the queue in place, with
  no full-page reload (REQ-FE-001).

**Enforced by:** `UserRegistrationServiceTest.ReopenRegistrationTests`,
`DiscordRegistrationAdminControllerSecurityTest`, `AdminDiscordRegistrationsNicknameRenderTest` ·
**Code:** `UserRegistrationService#reopenRegistration`,
`UserRegistrationService#findRejectedRegistrations`, `DiscordRegistrationAdminController`,
`ApprovalDecision#REOPENED`, `AdminDiscordRegistrationsPageController`, `discord-registrations.js`,
`V233__allow_reopened_user_approval_decision.sql` · **Decision:** ADR-0140

### REQ-SEC-035 — The mobile client's scope MUST carry the member realm roles, `Admin` included *(superseded)*

> **Superseded 2026-10-17 (ADR-0268, #2674).** The client this requirement scoped, `basetool-android`,
> is deleted with the app, and the realm provisioner removes it wherever it remains instead of
> converging its scope. The durable finding is REQ-SEC-036's: a narrowed client's role claim must
> never rewrite the stored role set, and the record below shows what withholding `Admin` from one
> client did to the member it applied to.

The Keycloak client `basetool-android` runs with `fullScopeAllowed: false`, so the realm roles its
tokens carry are exactly the ones mapped onto its client scope. That list MUST be
`KRT Member`, `Officer`, `Bank Employee`, `Bank Management`, `Admin` — and the provisioning script
MUST converge the scope to exactly that list, taking back anything else.

> [!warning] Reversed 2026-09-02 — this requirement used to forbid `Admin`, and the ban was wrong
> The original text read *"and it MUST NOT contain `Admin`"*. The repository owner reversed it after
> using the app as an administrator. The reversal is written here beside the original reasoning
> rather than replacing it: the ban was a deliberate decision, and a reader deserves to see both why
> it was made and why it did not survive contact with the person it applied to.
>
> **What the ban actually did.** An administrator holds no Staffel membership by design. With
> `Admin` stripped from the token the app offered them no org unit to pin, no way to widen a list,
> and — the part that matters — „Alle Org-Einheiten" resolved to *their own empty reach* rather than
> to everything, because `RequestScopeResolver#currentScopePredicate` grants `adminAllScope` only to
> a caller the token says is an admin. Measured on the test stack 2026-09-01: the same account read
> **784.8 SCU** of Lager through the app's scope and **1403.4 SCU** with `Admin` present.
>
> **What the ban bought, stated exactly.** Not containment of an administrator's rights on the
> device: the same unlocked phone holds a 720-hour web session (`app.session.authenticated-timeout`)
> carrying the full role set, against a UI genuinely built for admin work. What it bought is that a
> **stolen access token, replayed from another machine inside its 300-second lifetime**, was
> member-scoped rather than admin-scoped. That is the whole of what is given up, and it is real —
> the access token is a plain Bearer with no `cnf`, because ADR-0131 binds the *refresh* token only.
>
> **Where the original reasoning was wrong.** It said the app "has no screen designed around" admin
> scope. Two of the three surfaces it meant already existed: the switcher's „Alle Org-Einheiten" row
> *is* the unpinned all-scope state, and the bank staff surface is gated on `bankEmployee`, which
> the mobile scope already carried — so an admin holding a bank role already reached it, and the app
> reads `bankManagement` on no screen at all. What was genuinely missing was smaller, and is fixed
> in the same unit of work: the app auto-pinned the first unit of the catalogue on a cold start
> (`OrgUnitViewModel`), and the switcher sheet could not scroll, which put „Alle Org-Einheiten" out
> of reach once the list held every unit.

Both halves of the list are load-bearing, and neither is a matter of taste.

**Why the member roles must be there.** The backend does not read the token's roles for
authorization directly: `UserReconciliationService#syncUser` **replaces** the account's local role
set from `realm_access.roles` on every authentication (an account left with no role is refused
`403 NO_ROLE` since REQ-SEC-053; it used to fall back to `Guest`), and
`CustomJwtGrantedAuthoritiesConverter` then derives the request's authorities from
that stored set. A client with no scope mappings therefore does not merely narrow what the app may
do — it rewrites the member's row in the database, for the web app too. Measured on the test stack
before this requirement existed: an account holding `Admin` + `Officer` + `KRT Member` was left
holding the `Guest` role of the time alone after one app login — today the same misconfiguration
would lock the member out with `NO_ROLE`.

**Why `Admin` must be there.** For the same reason as the rest, one tier up. `ADMIN` is not a menu —
the admin area stays permanently web-only and no app screen renders it — it is a **scope rule**.
`RequestScopeResolver#currentScopePredicate` grants an admin without an active-org-unit header
`adminAllScope`, every org unit at once, and honours an admin's pin to a unit they do not belong to.
Withholding the role did not keep that rule out of a client that could not express it. It took the
rule away from the one member whose work needs it, on the one client they carry: an administrator
using the app was, in effect, a member with no memberships.

> [!note] The admin area staying web-only is unaffected
> That is a product decision about which screens exist (app owner, 2026-08-17), and nothing here
> builds one. The role changes what the *existing* screens are scoped to, not which screens there
> are.

**What this now depends on.** With `Admin` in the token, the 106 `@PreAuthorize(Roles.HAS_ROLE_ADMIN)`
sites and the nine `hasRole(Roles.ADMIN)` URL matchers in the backend `SecurityConfig` (counted
2026-09-22) are satisfied by an app-issued token. The app calls none of those paths, but a token is
not a client — the remaining boundary is the **default-deny vhost allow-list** of
[REQ-SEC-037](#req-sec-037--the-backends-anonymous-surface-is-enumerated-not-incidental).
When this was written that list lived in the edge proxy's database, out of reach of any test; since
2026-09-12 it is in this repository, and since 2026-10-03 it is a map generated from the frozen
set (`docker/edge/include/api-admission.conf`, REQ-API-021), checked by `EdgeAdmissionTest` and
`EdgeAdmissionNginxTest` and validated by `scripts/check-edge-nginx.sh` in `repo-lint.yml`. Two
consequences, both load-bearing:

- `POST /api/v1/refining-methods` was the one allow-listed path carrying a bare `hasRole('ADMIN')`
  write. `refining-methods` was therefore put in the read-only family of the include (first in
  the runbook block, now archived at
  [`API_VHOST_ROLLOUT_RUNBOOK.md`](../archive/API_VHOST_ROLLOUT_RUNBOOK.md)); since 2026-10-03 the
  map admits only its frozen `GET` and the `POST` answers `404` (REQ-API-021). Nothing loses a
  capability: the app only reads it (the refinery form's method picker) and the web admin does not
  traverse this vhost at all.
- The allow-list is now load-bearing for what this requirement itself used to guarantee. Anyone
  widening it is widening what a stolen mobile token can reach.

**The scope stays partial, and the client stays on the partial-role-scope list.** Adding `Admin`
covers every realm role that is actually assigned to people, but the realm also holds
`Logistician` and `Mission Manager` (and held `Guest` until ADR-0159) — so `basetool-android` remains a partial-scope client and
remains named in `app.security.partial-role-scope.client-ids`. That keeps
[REQ-SEC-036](#req-sec-036--a-clients-role-claim-is-authoritative-only-if-its-scope-is-complete-removed)'s
two properties in force, and the second of them is what makes this requirement work at all: the
app's claim never rewrites the stored role set, and the request is **authorised from the token**.
Were the client taken off that list, authorisation would move back to the database row and the
whole scope mapping would stop deciding anything.

**What the scope list does not decide.** Which realm roles ride on a client's scope decides what the
app *may* do; it does not decide whether the record of what was done can name the client. Those are
separate, and only the second one is a property of the trail: `Bank Employee` and `Bank Management`
are already on this scope, so mutations reachable from two clients are not hypothetical, and a
stolen access token replayed inside its 300-second lifetime acts with its member's authority
whatever the list says. `audit_event` therefore records the originating client on every row —
the same bounded `azp` mapping this file's `azp`-matched rules already rely on
([REQ-AUDIT-005](audit.md), ADR-0152). Changing the scope list is then a decision about authority,
not one that also silently changes what a post-incident review can reconstruct.

**Acceptance**

- [x] The provisioning script grants exactly `MEMBER_REALM_ROLES` and takes back anything else on
  the client scope, converging in both directions, so a role added by hand in the Admin Console does
  not survive the next run.
- [x] `--verify-only` fails when a listed role is missing **and** when a role the list does not name
  is present, and each message names the consequence rather than the symptom.
- [x] Keycloak's own scope evaluation for the client returns `['KRT Member']` for a plain member and
  `['Admin', 'Bank Employee', 'KRT Member', 'Officer']` for an administrator (measured against the
  test stack's `basetool` realm 2026-09-02, after applying the provisioning script). The pre-reversal
  measurement (`['KRT Member', 'Officer']` for the same admin account, Keycloak 26.7, 2026-08-21) is
  exactly the behaviour that changed and is kept as the before-picture. **The member's token did not
  widen** — that is the non-regression this pair is measured for.
- [x] The realm is checked for the role names before granting: a rename upstream fails the run
  loudly instead of silently leaving the scope empty.
- [x] Walked on a device with an administrator's account (2026-09-02, `Pixel_10a` against the test
  stack): the switcher offers all eight org units of all four kinds, ordered OL → Bereich → Staffel
  → SK with „Alle Org-Einheiten" as the first row; a cold start lands on it rather than on a pinned
  unit; and the Lager under it reads **1403.4 SCU** (102.93 + 700 + 180 + 420.5), the org-wide
  total, against the 784.8 the same screen shows a member of one Staffel.

**Enforced by:** `provision-keycloak-realm.test.sh` section 4, which pins that the client is deleted
rather than scoped · **Code:** `scripts/provision-keycloak-realm.py`
(`plan_retired`), `UserReconciliationService#syncUser`, `CustomJwtGrantedAuthoritiesConverter` ·
**Decision:**
[ADR-0131](../adr/0131-mobile-auth-refresh-only-dpop-binding.md), and the 2026-09-02 reversal above

### REQ-SEC-036 — A client's role claim is authoritative only if its scope is complete *(removed)*

> **Removed with [ADR-0355](../adr/0355-roles-are-held-in-the-basetool-database.md) (#3151).** No
> token's role claim is read or written any more: roles are held in `user_roles` and assembled from
> there for every client (REQ-SEC-088), so a narrowed client cannot demote an account. The guard
> (`PartialRoleScopeProperties`, `app.security.partial-role-scope.client-ids`) is deleted. What an
> exchange client's acting member holds is REQ-XCH-009's.

### REQ-SEC-038 — The Android App Link is verifiable, or the login is broken *(superseded)*

> **Superseded 2026-10-17 (ADR-0268, #2674).** The Android app is discontinued and its Keycloak
> client deleted, so no login ends at an App Link any more. `/.well-known/assetlinks.json`,
> `/app/callback` and `/app/link-help` have no handler and no anonymous matcher: a member past the
> session gates gets `404`, and an anonymous request is sent to the login like any member page
> (`RetiredAppLinkRoutesTest`). The `blackbox-app-link` probe and `EdgeAppLinkFallbackBroken` are
> removed with them (REQ-OBS-012). What stays true is the trap: a machine-fetched document behind the
> authenticated catch-all answers `302` into the login, which is why `/manifest.webmanifest` keeps
> its own `permitAll` entry (REQ-UI-020).

The Android app's production redirect URI is an **App Link** —
`https://profit-base.online/app/callback` — rather than a custom scheme, so that no other installed
app can claim the end of a login. Android honours that claim only after fetching
`https://profit-base.online/.well-known/assetlinks.json` and finding the app's package name and
signing-certificate digest in it.

**The frontend MUST serve that file** at exactly that path, and the response MUST satisfy all three
of Android's conditions:

|              |                                                                  |
|--------------|------------------------------------------------------------------|
| status       | `200` — **no redirect**, not even one that ends at `200`         |
| content type | `application/json`                                               |
| access       | anonymous; it is fetched by the platform, which holds no session |

`AssetLinksController` serves it and `SecurityConfig` lists the path in the anonymous matcher set.
A static file under `static/` would not do: behind this application's chain the path fell through
to `anyRequest().authenticated()` and answered `302` into the OAuth entry point — the same trap the
`/sm/**` and `/**/*.map` entries beside it were added for.

**Failure is silent and looks like a server fault.** Verification fails, Android declines to open
the link in the app, and the browser follows it instead. Nothing in either build can see it: the app
is correct, the server is correct, and only their agreement is missing. This shipped in the app's
v0.1.0 and was found by a member on a phone.

**Serving the file correctly does not end that failure, and the frontend MUST carry a fallback
route.** This paragraph used to say the member "lands on the 404 page", as though the 404 were
purely a symptom of the file answering `302`. It is not. Verified on 2026-09-15 — the file answers
`200` as `application/json` with zero redirects and the fingerprint matching both the app's README
and `application.yml`, the prod manifest carries `autoVerify` on the right host and path — and
requests still arrive at `/app/callback`. Two ways in survive a correct file, and **neither can be
closed from the server**:

- **A device whose domain verification already failed keeps that state.** On Android 12+ it is
  sticky: the member has to re-enable the link by hand under *Einstellungen → Apps → Standardmäßig
  öffnen*. Every phone that installed the app while the file still redirected is in that state.
- **A desktop browser has no app to hand the link to at all.**

Both appeared in one 24-hour window (5 requests, 3 distinct clients), so `/app/callback` is a route
the frontend answers by design rather than by accident:

|                  |                                                                               |
|------------------|-------------------------------------------------------------------------------|
| `/app/callback`  | `303` to `/app/link-help`, **anonymous**, and the query is dropped            |
| `/app/link-help` | a page, **anonymous**, explaining what happened and how to re-enable the link |

**The redirect is the security half, not a convenience.** The URL carries a live authorization
code. Rendering a page at `/app/callback` leaves that code in the address bar, in the history entry
and — the response being `Referrer-Policy: strict-origin-when-cross-origin` — in the `Referer` of
every same-origin subresource the page pulls. A redirect leaves none of it: the intermediate URL
does not become a history entry, and the page the member reaches has a clean address. The code is
single-use and PKCE-bound, so what this prevents is exposure rather than an exploit, which is
exactly the reasoning RFC 9700 applies to codes in URLs. It was not theoretical: on 2026-09-15 a
`Google-Read-Aloud` fetch from `66.249.0.0/16` requested the full callback URL, code included,
within one second of each attempt.

**Anonymous, for two separate reasons.** The member is mid-login and may hold no session, so behind
the authenticated catch-all the page would redirect into the OAuth2 entry point — the loop it
exists to break. And the catch-all would put the callback URL into `HttpSessionRequestCache`, to be
replayed by `SavedRequestAwareAuthenticationSuccessHandler` after the next login, landing the member
back on a dead code.

Both paths stay behind the pending-approval and consent gates (they are **not** in `PublicPaths`).
The precedent is `/`: `permitAll` but still gate-eligible, because it is a page rather than a
machine-fetched document. A member who owes consent is told that instead, and their login could not
have completed anyway.

**The digest list is a list, and that is load-bearing.** A signing-key rotation must publish the
new digest **before** the rotated APK ships, while the old key is still installed on every device;
both must therefore be servable at once. Configuration:
`app.android-app-link.sha256-cert-fingerprints`, overridable per environment. A rotation that
replaces rather than appends breaks every installed copy for the length of the rollout.

**Acceptance**

- [x] `/.well-known/assetlinks.json` answers `200`, `application/json`, with no redirect, to a
  caller with no session (`AssetLinksControllerTest`).
- [x] The digests are published as an array, so a rotation can name two at once (same test).
- [x] `/app/callback` answers `303` to `/app/link-help` anonymously, and the target carries no part
  of the query (`AppLinkControllerTest`).
- [x] `/app/link-help` renders anonymously and resolves every `appLink.*` key rather than printing
  them (same test).
- [x] Neither path can quietly lose its `permitAll`: the anonymous sweep asserts the redirect
  target rather than skipping the route (`AnonymousSurfaceSweepMvcTest`), and the fallback page is
  swept at every device class (`FrontendPageRoutes.PAGES`).
- [x] Both are asserted **from outside**, because every test above runs in-process against MockMvc
  and stays green through an edge rule, a cache, or a `permitAll` entry lost in a merge:
  `/app/link-help` is a target of the `blackbox-public-surface` job (`200`, no redirect) and
  `/app/callback` of the `blackbox-app-link` job (`303` with a `Location` naming the help page),
  alerting as `EdgePublicSurfaceNot200` and `EdgeAppLinkFallbackBroken` (REQ-OBS-012).

> [!note] Added 2026-09-16 after a log triage
> The two routes shipped on 2026-09-15 with in-process tests only. The triage that found the last
> two `No mapping for GET /app/callback` lines — both timestamped **before** the fallback deployed
> that same day, so the log signature was already closed — found the probes missing instead, which
> is the half of this requirement that can regress in production without any test noticing. The
> fallback is not vestigial: it was used from the wild on 2026-09-16, the day after it shipped.

**Code:** none since #2674 — the controllers, their properties and the help page are removed.
**Test:** `RetiredAppLinkRoutesTest` — the three paths carry no anonymous access and no handler.

---

### REQ-SEC-044 — Cookie CSRF MUST NOT gate the bearer-only API *(amended)*

> [!important] Amended 2026-10-17 (ADR-0271, #2673) — the exemption became a disable, and the
> precondition became a test
> CSRF and CORS are now **off on the main chain in every profile**: `http.csrf(disable)`,
> `http.cors(disable)`, with `SecurityConfig.CSRF_EXEMPT_PATHS`, the `app.security.csrf.armed-in-test`
> re-arm, the `CorsConfigurationSource` bean and `app.cors.allowed-origin-patterns` all removed. The
> exemption had grown to cover the whole writable surface, so it read as a narrow carve-out while
> being a total one a reader had to compute; and the one branch production ran was the one no
> integration test ever observed, because the `test` profile disabled CSRF outright.
>
> **What replaces the list is the precondition it stood for.** `SecurityChainBearerOnlyTest` asserts
> that the main chain accepts nothing but a bearer JWT — no form login, no HTTP basic, no
> remember-me, no OAuth2 login — and that an authenticated request creates no HTTP session. It fails
> on the *cause*, an ambient credential, rather than on a path somebody forgot to add. The
> Prometheus scrape chain is untouched: HTTP basic is precisely the credential a browser can be made
> to attach, so it keeps Spring's CSRF default (ADR-0265).
>
> **The cost is named.** CodeQL's `java/spring-disabled-csrf-protection` now flags the backend's
> call site. The alert is dismissed per alert with a reason pointing at ADR-0271; the query is
> **not** excluded repo-wide, because it must keep watching the frontend, whose cookie-CSRF model
> (ADR-0012) is real and load-bearing. Everything below is the record of how the exemption got
> there.


The backend's filter chain is `SessionCreationPolicy.STATELESS` and authenticates with exactly one
mechanism: a bearer JWT. No form login, no HTTP basic, no session cookie — **no ambient credential
of any kind**. CSRF exists to stop a cross-site request riding a credential the browser attaches by
itself, so on this surface the check cannot prevent an attack. It can only refuse a legitimate
client, and it did.

**The exemption MUST name the surface, not individual endpoints.** `SecurityConfig.CSRF_EXEMPT_PATHS`
is `/api/v1/**` plus `/internal/**` (machine-to-machine, its own shared-secret header, REQ-SEC-022).
It used to name five paths, and every write outside them answered `403 MissingCsrfToken` to any
caller without a CSRF cookie — which is every bearer client, i.e. the whole native app. Booking stock
out of the Lager, taking an Auftrag and moving its status, and a bank account's balance target were
refused in production, while `/api/v1/missions/**` and `/api/v1/operations/**` worked because they
happened to be on the list. A per-endpoint list fails this way once per endpoint nobody remembers to
add, in production, with a status that names CSRF and misdirects the reader (ADR-0144).

**The exemption MUST stay scoped.** Anything outside those two patterns keeps CSRF. Nothing
browser-facing lives on this backend today — it serves no HTML, ArchUnit-enforced — and the point of
scoping is that adding something browser-facing later does not arrive pre-exempted. **The precondition
travels with the rule:** if this chain ever gains a session cookie, a form login or a browser-facing
endpoint, the exemption has to be revisited rather than inherited.

**Nothing in the test suite observes the production branch.** The `test` profile disables CSRF
outright so MockMvc can post without first fetching a token, so every `@SpringBootTest` here runs the
branch that has no CSRF. That blind spot is why the gap shipped and it is **not** closed:
`SecurityConfigCsrfExemptionTest` pins the pattern list without a Spring context, and the nightly
`edge-deny-probe` remains the only end-to-end check — which is how this was found, by asserting `401`
for an anonymous write and getting `403`, because the CSRF filter runs ahead of authorization.

**Acceptance**

- [x] The main chain accepts nothing but a bearer JWT and creates no session
  (`SecurityChainBearerOnlyTest`).
- [x] CSRF and CORS are absent from the main chain in every profile (same test).
- [x] The Prometheus scrape chain keeps Spring's CSRF default (same test).
- [x] No mapping exists outside the served surface, so none escapes the path-scoped filters
  (`ServedSurfaceCoverageTest`).
- [x] The CodeQL alert is dismissed per alert with a reason naming ADR-0271, and the query stays
  armed for the frontend.

---

### REQ-SEC-037 — The backend's anonymous surface is enumerated, not incidental

> [!important] Amended 2026-10-17 (ADR-0268/ADR-0274, #2673) — the surface is four entries, and the
> list is now the whole requirement
> The anonymous surface of the backend is, exhaustively:
>
> | Path | Why it answers without a token |
> | --- | --- |
> | `GET /api/v1/terms/document` | the Terms of Use a member must read *before* they can consent, so the consent gate cannot gate it (REQ-SEC-028) |
> | `GET /actuator/health`, `/actuator/health/**` | the container health probe, which holds no credential |
> | `/internal/**` | machine-to-machine, gated by the constant-time shared-secret header instead (REQ-SEC-022) |
> | `/error` | reached only by the container's error dispatch, after the original request has already passed the chain |
>
> **What #2673 removed from it.** `GET /api/v1/app/version-policy` went with the app floor
> (REQ-API-020, superseded) and `/api/v1/live-sync/*` with the app's live-sync bridge (ADR-0274) —
> the latter was never anonymous, but it was the other `/api/v1` family the enumeration had to carry.
> The surface is therefore one `/api/v1` read, down from two, and `/v3/api-docs` stays ADMIN-only.
>
> **Where it is pinned, now that the edge no longer holds a second copy.** `ApiVhostAnonymousSurfaceTest`
> is gone with the vhost it was named for; `AnonymousSurfaceSweepTest` (REQ-SEC-052) and
> `OpenApiAnonymousOperationsTest` pin the surface against the real filter chain and the generated
> document, and `OpenApiDocumentAssertions.ANONYMOUS` refuses to write a document whose
> `security: []` set is anything but that one read. A new anonymous path therefore fails three tests
> before it fails a review — which is what has to carry the weight the edge allow-list used to share.

> [!note] Amended 2026-10-17 (ADR-0268, #2672) — the vhost this requirement was named for is gone
> The backend is internal-only and the ingest gateway is the single public API entry point, so there
> is no public API vhost and no admission map to enumerate an anonymous surface *on*. Removed in
> #2672: `docker/edge/conf.d/50-api.conf.template`, `include/api-admission.conf`,
> `include/api-allowlist.conf`, the `EdgeAdmission` generator and the
> `:backend:generateEdgeAdmission` task, `EdgeAdmissionTest`, `EdgeAdmissionNginxTest`,
> `EdgeProbeBackendStatusTest`, and the generated probe table in `edge-deny-probe.yml`
> (REQ-OPS-042, superseded).
>
> **The requirement itself is not discharged, it is relocated.** "Which `/api/v1` paths answer
> without a token" is still a question with a security answer — it is now answered at the filter
> chain alone, where `SecurityConfig` and `AnonymousSurfaceSweepTest` answer it, with no edge
> allow-list as a second opinion. Losing that second opinion is the cost of the change and was
> accepted with it: an anonymous path is now one review away from the internet-facing surfaces that
> remain, instead of two. Everything below about the vhost, the allow-list and the generated map is
> a record of how the surface was kept, not a statement of how it is kept now — read the table above
> for that.

> [!note] Amended 2026-09-12 (ADR-0162) — the allow-list lives in this repository
> Until 2026-09-12 the allow-list was a block in the rollout runbook that a human pasted into Nginx
> Proxy Manager, where no PR and no test could read it — several statements below were written in
> that world. It then became `docker/edge/include/api-allowlist.conf` (removed in #2672, see above),
> included by `conf.d/50-api.conf.template` and applied by the deploy reconcile. Three things read
> it in CI (since 2026-10-03 the generated map and the tests of REQ-API-021 replace the first two):
> `ExternalContractTest`, the `probe-vs-allowlist` check in `repo-lint.yml` (the nightly
> probe's rows against the list) and `scripts/check-edge-nginx.sh` (renders and starts the edge).
> The runbook is archived at [`API_VHOST_ROLLOUT_RUNBOOK.md`](../archive/API_VHOST_ROLLOUT_RUNBOOK.md)
> and still explains *why* each family was admitted in which phase; it no longer carries the list.

> [!note] Amended 2026-09-06 (ADR-0159) — the enumeration stands, the statuses changed
> The allow-list is unchanged: no rule was added, removed or reordered, and every path the app sends
> is still admitted. What changed is the **backend**, which now refuses the caller behind them. The
> expected-status table in `API_VHOST_ROLLOUT_RUNBOOK.md` § D.3a therefore reads `401` almost
> throughout, with two `200` rows — `/api/v1/terms/document` and `/api/v1/app/version-policy` — and
> the `404`/`405` rows untouched.
>
> The `403` rows are worth a second look rather than a search-and-replace. They said `403` because
> their path sat under a `permitAll` stem: the request was dispatched and refused at the method
> seam, and the MVC advice rendered that. With the stem gone they are turned away at the entry point,
> which writes `401`. Same closure, different number — and the number is what the rollout check
> reads, which is why this requirement is about numbers at all.
>
> The requirement's discipline is unchanged and was followed here: **no pin, no stated status.**
> Every refused row is pinned in `ApiVhostAnonymousSurfaceTest`; the two `200` rows are pinned by
> `AnonymousSurfaceSweepTest` and `OpenApiAnonymousOperationsTest`.

The vhost is a default-deny allow-list (ADR-0135), and every path on it **inherits whatever
authentication the backend requires of that path**. Since ADR-0159 that is almost uniform — every
path but the two below is refused without a token (REQ-SEC-052). Allow-listing therefore decides
*reachability*, never *authorisation* — and the two are easy to conflate, because the list looks like
a security control and is only half of one.

**Each path admitted to the allow-list MUST have its anonymous status stated when it is added.** A
path that turns out anonymous when nobody intended it is the failure this exists to prevent, and the
list alone cannot show it: CI can read which paths are admitted, but not what the backend answers
behind them, and an unauthenticated endpoint answers exactly as cheerfully as an authenticated one.

The anonymous surface, complete:

|                 Operation                  |                                                                                                                     Why it is anonymous                                                                                                                      |                                                                             What an anonymous caller gets                                                                              |
|--------------------------------------------|--------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `GET /api/v1/terms/document`               | ADR-0138 — wording everyone must read *before* agreeing cannot require having agreed                                                                                                                                                                         | the same text already world-readable at `/terms`                                                                                                                                       |
| `GET /api/v1/app/version-policy`           | REQ-API-010 — an app too old to authenticate must still be able to learn that it is too old; a token-gated gate is silent in the one case it exists for                                                                                                      | three integers and the public GitHub release URL. No caller identity goes in and none comes out — the rare `/api` path with nothing to redact                                          |

Until ADR-0159 (2026-09-06) the table also listed the mission search and detail (the anonymous home
page's Einsatz tiles) and four catalogue reads (`ship-types`, `materials/search`,
`locations/search`, `refining-methods`) that were `permitAll` in the backend chain. All six answer
`401` now; the landing page makes no backend call at all. (`materials/{id}/terminals` had left the
table earlier, carved out with `materials/matrix` under REQ-SEC-032.)

**`version-policy` was decided, not inherited.** The terms document is anonymous because something already
public depends on it; `version-policy` is anonymous because the owner chose it on
2026-08-24 against the standing stance that the vhost opens no anonymous paths (plan Q8). The
alternative was considered and rejected on the merits: a token-gated policy endpoint cannot answer
an app whose *login* is what the new contract broke, and that app would then show an authentication
error — telling a member their credentials are wrong when they are not. The exception is one path,
one verb, and a body with nothing in it worth protecting.

**Feature slices add paths, not anonymous ones.** Phase 4's Raffinerie and Materialbörse slices,
and every phase since, sit behind a member gate and answer `401` without a token; their statuses are
pinned in `ApiVhostAnonymousSurfaceTest` like every other allow-listed path. Families with a wide
controller behind them are admitted **by name rather than by stem** (the refinery family path by
path, for example), which is why the rest of those surfaces stays unreachable.

**A retired Android operation answers without a token, and serves nothing** (REQ-API-020). An
operation a hard-cut wave retired and listed in `api/retired-operations.txt` answers
`410 APP_UPDATE_REQUIRED` ahead of authentication, so an app too old to log in still meets its
update wall. It is not an anonymous *operation*: no handler is behind it, the answer is constant for
every value of a placeholder, and another verb or a longer path continues to authentication as
before. The list is empty today. When the generated edge include (plan guard G-08) admits such a
path, its row states `410`.

Everything else on the list is refused without a token — the Finanzen endpoints among them
(`isAuthenticated() and isMemberOrAbove() and canSeeMission`), and since ADR-0159 the mission itself
as well.

**A status is read off the layer that refuses the caller.** Before ADR-0159 an admitted path under
a `permitAll` stem was dispatched and refused at the method seam, which `GlobalExceptionHandler`
rendered as `403`, while a path the chain refused got `401` from the entry point — so neighbouring
paths answered different numbers for the same closure. `GET /api/v1/locations/refineries` was
recorded as `401` when it was admitted, answered `403`, and was corrected on 2026-08-31 after the
nightly probe had reported the difference for three nights; `refining-methods` was mis-recorded in
the same stroke. Neither had been pinned in `ApiVhostAnonymousSurfaceTest`, which is the step that
would have caught both at review time and is why the requirement names it: **a path admitted
without its pin is admitted without its status stated.** With every stem closed, an anonymous
caller now meets `401` on every refused admitted path; the role gates still decide what an
*authenticated* caller gets (`PUT /api/v1/orders/{id}/status` answers a member without
`LOGISTICIAN` with `403` at the method seam).

**One family on the list used to be reachable anonymously by design, without being *anonymous*.**
The four participant writes — `…/participants/{id}/slim` and its `check-in`, `check-out` and
`payout-preference` siblings — are guarded by `canAccessParticipant`, which **resolved the row
before it judged the caller**: a guest sign-up was editable by its anonymous creator presenting the
per-row capability token minted at sign-up (REQ-SEC-018, header `X-Guest-Edit-Token`). An anonymous
caller was therefore a legitimate one on these paths, and an unknown row answered `404` to
everybody.

Both halves are gone. `V239` dropped the column that stored the token's hash and REQ-SEC-052 the
anonymous caller, so the request no longer reaches the lookup: it is turned away at the entry point
with `401`, and the row's existence is not part of the answer. This was the one entry on the list
that was not authenticated-only; there is no longer one. Pinned in
`ApiVhostAnonymousSurfaceTest.shouldRefuseAnonymousParticipationWritesOnAnAbsentRow`.

**Why the number used to split, kept because the mechanism still holds for authenticated
callers.** A request dispatched to a controller and refused by `@PreAuthorize` is rendered by
`GlobalExceptionHandler` as `403`; nothing upgrades it to `401`, because
`ExceptionTranslationFilter` — the component that would substitute the entry point for an anonymous
caller — never sees an exception the MVC advice has already handled. Only a request the filter chain
refuses gets the entry point's `401`. Before ADR-0159 the Finanzen paths sat under the `permitAll`
stem `GET /api/v1/missions/**` and answered an anonymous caller `403`; with the stem gone they answer
`401` like the me-scoped paths, and `ApiVhostAnonymousSurfaceTest` pins that.

> [!note] Amended 2026-10-03 (REQ-API-021, guard G-08) — admission by operation, every refusal `404`
> Until 2026-10-03 the include admitted by **path**: 172 `if ($uri …)` rules, two of them prefix
> rules without an end anchor (`^/api/v1/terms/`, `^/api/v1/me/`), a read-only family of 16 prefixes
> that answered `405` to every non-`GET`/`HEAD` it did not explicitly clear, per-path resets of that
> family, and two method-scoping variables (`$krt_collection_post` for `POST /api/v1/operations`,
> `$krt_requester_edit` for `PUT /api/v1/orders/<uuid>/requested`) that answered `404` to every other
> verb. A refusal was therefore `404` or `405` depending on the order of the rules, and the two
> episodes this paragraph used to record — REQ-OBS-012's run asserting `405` on a path the vhost
> answered `404` for, and phase X leaving an old refusal row next to its new admission (2026-09-06)
> — both came from that. The prefix rules also admitted `GET /api/v1/me/layout`, which REQ-API-012
> said was not on the vhost, and would have admitted `/terms/admin` the day it moved there.
>
> The admission is now **one generated map keyed on verb and path**, one anchored expression per
> admitted operation, rendered from the frozen set (REQ-API-021). There is no family, no prefix and
> no method-scoping variable left, and every refusal — an unknown path or another verb on an
> admitted one, `HEAD` and `OPTIONS` included — is `404`. The probe table is generated from the
> same model, so an admission can no longer leave its old refusal row standing.

**Writes are admitted one operation at a time.** `/api/v1/missions/<uuid>` and
`/api/v1/operations/<uuid>` answer `PUT` and `DELETE` as well as `GET` in the backend; the vhost
admits exactly the verbs the frozen set lists for each path (`GET` on the mission, `GET` and `PUT` on
the Operation) and refuses the others with `404` before the request reaches the backend.
`@PreAuthorize` would refuse them too; the point is that it does not have to be the only thing that
does. `PUT /api/v1/operations/<uuid>/payouts/paid-out`, which marks a member as paid,
`POST /api/v1/operations` (the app raises an Operation with it) and
`PUT /api/v1/orders/<uuid>/requested` (the requester's order edit, refused until REQ-API-016 found it
on 2026-10-03) are each one entry of the map like every other operation. `EdgeAdmissionNginxTest`
drives the committed map through the edge's own image in CI: every admitted operation passes, and
every other verb on every admitted path, near-miss spellings and non-uuid ids answer `404`.

**The live-sync bridge adds a second stream and the vhost's first client-driven publish**
(ADR-0143, REQ-FE-019). Both are `isAuthenticated()` on the controller, so both answer `401`, and
neither is anonymous. They are worth stating rather than filing under "everything else" because
each is unusual for a different reason.

`GET /api/v1/live-sync/stream` is the second long-lived SSE endpoint on this vhost, and it carries
the notification stream's hazard in a wider shape: an untokened stream would not leak one response
but hold a connection open and feed it *other members' rooms* for as long as it lived. What crosses
it is only a room name and opaque section keys — never data — so the leak would be "resource X
changed", which is exactly why each room is gated on the read it provokes rather than on membership
alone. A stream naming several topics opens with the ones the caller may join and **drops the
rest**, so a partially-authorized request is a partially-populated stream and never an accidentally
complete one. When nothing is accepted it is `403`, not `401`: the caller authenticated fine, they
simply may not enter any of the rooms they asked for.

`POST /api/v1/live-sync/changed` is the vhost's first path where an ordinary member makes *other*
members re-fetch. That reads worse than it is, and the reason is the same one ADR-0094 accepted for
browser tabs: the frame carries nothing, and every receiver re-fetches through its own authorized
read, so the whole reachable effect is making people reload things they are already allowed to
load. The bound is not authorization but rate — per-subject and per-room token buckets, both
answering `429`, both to be dropped rather than retried by a client. The path is on the allow-list
by name, and the `live-sync` family is **not** given a read-only exception wholesale: `/stream` is a
`GET` and `/changed` is the one `POST` admitted.

**The notification stream is on the allow-list, and it is the entry that would cost the most if it
were wrong.** An SSE endpoint reachable without a token would not leak one response but hold a
connection open and feed it another member's events for as long as it lived. It is me-scoped
(`@PreAuthorize("isAuthenticated()")` on the controller, recipient resolved from the JWT `sub`), so
it answers `401` — asserted, like every other row, by `ApiVhostAnonymousSurfaceTest`. The mutating
half of the family (`POST /read-all`, `DELETE /read`, `DELETE /{id}`, `POST /{id}/read`) was opened
by name in phase 5, each authenticated and me-scoped, and answers `401` anonymously too.

**The mission search is no longer the exception it was.** It used to be accepted as anonymous and
larger than the home page it fed (arbitrary `start`/`end`, paged, JSON rather than HTML), bounded
only by the edge limiter. ADR-0159 closed it with the rest: the landing page makes no backend call,
and the search answers `401` without a token.

**Both layers have to be read together.** This project puts authorization at the method seam by
design, so a matcher list alone over-reports what is open (a path under a `permitAll` stem may still
carry a method gate) — which is why the table above lists operations rather than matchers, and why
REQ-SEC-052 requires a method gate on every controller as well.

**Acceptance**

- [x] Every admitted operation has a recorded expected status without a token — today in the
  nightly `edge-deny-probe.yml`, whose table is generated with the admission map since 2026-10-03
  (REQ-API-021) and pinned at the backend by `EdgeProbeBackendStatusTest` (the archived runbook's
  § D.3a was its first form, the `probe-vs-allowlist` check its second). The previous single-number check raised a false alarm the
  first time it was run against a `permitAll` path.
- [x] Both anonymous operations are named, each with the already-public surface it mirrors.
- [x] The two live-sync paths were checked specifically: `isAuthenticated()` at the controller, so
  neither is anonymous; the stream's partial-authorization answer (`403` only when *no* topic was
  accepted) and the publish path's `429` are pinned in `LiveSyncControllerTest`, and both paths get
  their row in `ApiVhostAnonymousSurfaceTest` and in the nightly probe.
- [x] `POST /api/v1/missions` was checked specifically: `isAuthenticated()` at the method (and,
  since ADR-0159, at the chain), so an anonymous create is refused — and it is not on the allow-list
  either.
- [x] The edge rate limiter covers this host without a per-host entry: `50-api.conf.template`
  includes `docker/edge/include/limits.conf` like every other vhost (REQ-SEC-023).
- [x] A check that fails when an allow-listed path becomes anonymous without the table moving.
  The nightly `edge-deny-probe` workflow asserts the whole table from outside — the only vantage
  point that sees what the deployed vhost and backend actually answer together. It catches both
  directions: a `2xx` where the table names a refusal is an unauthenticated read of member data,
  and a `404` where it names a status means the admission never reached the host — the failure
  that otherwise has no signal at all, and that shipped a blank mission-detail screen once already.
  The id-dependent rows use a fixed nil UUID: authorisation is decided before the row is looked up,
  and the old discovery of a real id from the anonymous search was itself the finding REQ-SEC-052
  closed.
- [x] The backend half is pinned in CI too: `ApiVhostAnonymousSurfaceTest` asserts the status each
  allow-listed path gives an anonymous caller, so the table cannot drift from the code even between
  nightly runs.

#### What the probe leaves in the backend log

> [!note] Rewritten 2026-09-22 — the four `403` lines are gone
> This subsection used to describe a signature of two to four anonymous `403 ACCESS_DENIED` WARN
> lines (refineries, home-locations and the two Finanzen paths, the last two on a live mission id
> discovered from the anonymous search). ADR-0159 turned all four into `401`s and the probe now uses
> a nil UUID, so a passing run leaves no anonymous `403` at all.

The probe's refusals are the *expected output of a passing assertion*. Every row it asserts `401`
is refused by the entry point, which logs at **DEBUG** (the REQ-OBS-001 `401` carve-out), and the
edge-level `404` rows never reach the backend — so a passing run leaves **no** backend WARN
line. The schedule is `17 5 * * *` UTC, but match on paths, not the clock: a burst at another hour
is equally a `workflow_dispatch`, a delayed schedule or an unrelated anonymous caller.

That makes an anonymous `403 ACCESS_DENIED` WARN on an allow-listed path a finding, not noise: it
means a path the chain should refuse was dispatched to a controller — a `permitAll` stem has come
back. Keep that line at WARN and out of the `401`→DEBUG carve-out; `AccessDeniedSpike` (`0.2/s for
10m`) is a spike detector, not a drift detector.

**Enforced by:** review at the moment a path is added · **Code:** `SecurityConfig` (filter chain)
— the edge files that carried the second half (`api-admission.conf`, `api-allowlist.conf`,
`50-api.conf.template`) were removed with the vhost · **Tests:** `AnonymousSurfaceSweepTest` and
`OpenApiAnonymousOperationsTest` (the anonymous surface); `ApiVhostAnonymousSurfaceTest`,
`EdgeProbeBackendStatusTest`, `EdgeAdmissionTest` and `EdgeAdmissionNginxTest` went with the vhost ·
**Decision:** [ADR-0135](../adr/0135-public-api-vhost-not-a-gateway.md),
[ADR-0138](../adr/0138-terms-wording-is-a-backend-resource.md)

### REQ-SEC-039 — A per-item receiver id is an authorization input, not a routing hint

`POST /api/v1/refinery-orders/{id}/store` takes a `userId` per stored item that names the
**receiving stock owner**. Because it decides whose ledger the output lands in, it MUST be
authorized against **the caller and that target together**: naming somebody else requires
`BookInPolicy.mayBookInFor(<receiver>)` (the inventory access policy's `canManageUserInventory`) —
admin, self, or at least one shared
**editable** org unit with the receiver — and any other value is refused with `403`. The check runs
on the **requested** id and **before** the user is loaded, so an unauthorised caller cannot
distinguish an existing member id from an unknown one.

> [!warning] Amended 2026-08-30 — the role was never an answer about the target
> This requirement originally read "a caller who is not a `LOGISTICIAN` may only name themselves",
> and that closed only the **caller-vs-owner** axis. `ROLE_LOGISTICIAN` is the OR-union over *all*
> of a caller's memberships and carries no org-unit context whatsoever, so the org-unit axis stayed
> wide open: a logistician of any Staffel could fabricate stock — shared, or with `personal`
> private — in the ledger of a member of any *other* Staffel, which REQ-SEC-005 forbids. The same
> hole existed in all three on-behalf entry points (`POST /api/v1/inventory`, `POST
> /api/v1/refinery-orders`, and this one) while the fourth, `POST
> /api/v1/refinery-orders/users/{userId}`, had already been closed with `canManageUserRefineryOrders`
> in PR #808. **A role that says "may act on behalf of somebody" is not an answer to "may act on
> behalf of *this* somebody."**

The order-ownership check that already guarded this endpoint does **not** cover it: it constrains
*which order* may be stored, not *who the stock is booked for*. Until this requirement, a member
storing their own refinery order could name any other member and fabricate arbitrary inventory rows
(any material, quality up to 1000, unbounded amount) as that member's shared squadron stock — or,
with `personal`, their private stock — leaving `INVENTORY_RECEIVED_FROM_REFINERY` audit rows
attributed to the victim. The identical operation on the Einbuchen path
(`InventoryItemService#createInventoryItem`) has always required this privilege; the two entry
points into "create an `InventoryItem` for another user" MUST NOT diverge.

The frontend follows the gate rather than relying on it: the store dialog's receiver picker is
rendered only for a logistician, and a plain member sees their own name in a disabled field
(REQ-FE — a control whose every foreign choice answers `403` must not be offered). The disabled
field submits nothing, so the server falls back to the order's owner, which for a non-logistician is
the caller.

**The exchange form of the rule** (ADR-0351, epic #3163). An exchange pickup's store lines
(REQ-XCH-053) and the receivers read (REQ-XCH-054) apply the same rule, but an exchange request
carries no stored roles and no contextual grants (REQ-XCH-009), so `BookInPolicy.mayBookInFor`
cannot answer on one. The rule is therefore decided from the database, as ADR-0257 decides the org
stock's Logistician:

- The member may always name themselves.
- Another member may be named only when the member holds the Logistician grant — a membership's
  `is_logistician` flag or a leadership rank, computed by the one method the web's authority
  converter and ADR-0257 share, with the cascade the web's grant has — on an org unit the receiver
  belongs to, and the receiver does not withhold their name (REQ-XCH-044). The admin role, the
  admin all-scope and a pin count for nothing.
- A line's org unit is a direct membership of the receiver, or a unit on which the member holds that
  grant.
- A receiver is named by the client-scoped `ref` of the receivers read, never by a user id; an
  unknown and a refused `ref` are both `RECEIVER_UNKNOWN`, so the line reveals no member's
  existence. The check runs before any row is written,
  and a refused line refuses the whole pickup.

**Acceptance**

- [x] A non-logistician storing their own order with a foreign `items[].userId` → `403`, and no
  inventory row and no order completion are written.
- [x] The refusal happens before the user lookup (no user-existence oracle).
- [x] A non-logistician naming their own id explicitly is accepted, exactly like omitting it.
- [x] A logistician may still book onto another member.
- [x] The receiver picker is absent for a non-logistician, including on a split row and on the
  flash-attribute re-render after a validation error.
- [x] Over the exchange, a plain member's store line naming another member is `RECEIVER_UNKNOWN` and
  books nothing; a Logistician of a unit the receiver belongs to may name them; an `ADMIN` without
  that grant may not; a member withholding their name is never accepted.
  *`ExchangeRefineryStoreControllerTest`.*

**Enforced by:** `RefineryOrderStoreServiceTest`, `ExchangeRefineryStoreControllerTest` · **Code:**
`RefineryOrderStoreService#storeRefineryOrder`, `ExchangeStoreChoices`, `ExchangeRefineryStoreLines`,
`RefineryOrderPageController#viewOrderDetail`, `refinery/refinery-orders-details.html` · **Mirrors:**
`InventoryItemService#createInventoryItem`

### REQ-SEC-040 — Guest redaction MUST reach every nested user, not only the participants

> [!note] Amended 2026-11-12 (ADR-0269) — one blind spot fewer to name
> The paragraph on what did not catch the leak also named `ExternalContractTest`, which froze
> `assignedUnits` only as a top-level field name; the test went with the app, and the clause with it.

> [!note] Amended 2026-09-22 — the rule outlived the guest audience (ADR-0159)
> The heading keeps its original wording so the id stays searchable. Since ADR-0159 the redactor is
> `MissionPeerRedactor`, its passes are `cleanup…ForPeer` (`cleanupUserForPeer`,
> `cleanupUnitForPeer`, `cleanupShipForPeer`), the reader it protects against is a **member below
> Logistician** rather than an unauthenticated outsider, and the ArchUnit rule is
> `peerReadableMissionEndpointsMustRedactPii`. The requirement — every nested user record gets its
> own pass — is unchanged. The text below keeps the guest-era names where it tells the history.

**A mission carries of a ship only what the mission page shows.** `MissionShipDto` holds the ship's
`id`, `shipType`, `owner` as a `UserReferenceDto` and the `loaner` mark — for every reader, admins
included, on every response that carries a unit (the mission reads and writes, `/missions/next`, the
unit writes) and in the managers' ship picker (`GET /api/v1/missions/{id}/unit-ship-options`). The
ship's name, insurance, location, `fitted` mark, pledge data, origin, owning org unit and versions
never leave through a mission; another member's location and `fitted` leave the hangar API only as
REQ-HANGAR-003 says. A ship's loadout is no field of a mission either: managers and participants read
it through a request of its own (REQ-LOADOUT-033, REQ-LOADOUT-034; specified, not implemented). The
owner of a peer's response goes through `cleanupShipForPeer`, which drops
the username next to a display name. A mission response MUST NOT embed the hangar's `ShipDto`: a
field added there would reach every reader of a public mission.

The mission guest redactor's compiler-enforced exhaustiveness (the explicit full-field record
reconstruction) only holds for records it actually **descends into**. A nested collection forwarded
by reference is a hole in it, and MUST NOT contain a record that reaches a user, a squadron or free
text without its own `cleanup…ForGuest` (now `cleanup…ForPeer`) pass.

The leak that led here: `assignedUnits` was forwarded to outsiders as mission planning data, and
each unit's `ship` carried a full `UserDto` owner. `UserMapper` nulls only `email`, so an un-redacted
pass-through handed an **unauthenticated** caller of the public mission detail the ship owner's
`roles` and `permissions` — i.e. who holds `ADMIN`/`OFFICER` — plus their free-text `description`,
org-unit memberships, `joinDate` and `discordLinked`. `Ship.owner` is `nullable = false`, so any
unit with an assigned ship always carried one. The owner is now reduced to the public callsign
tuple by the same `cleanupUserForGuest` (now `cleanupUserForPeer`) pass every other nested user
goes through.

Note what did **not** catch this, because the same blind spot applies to the next nested record:
`anonymousReadableMissionEndpointsMustRedactGuestPii` (now `peerReadableMissionEndpointsMustRedactPii`)
asserts that a redaction method is *called*, never that the redaction is *complete*.

**Acceptance**

- [x] `assignedUnits[].ship.owner` is a `UserReferenceDto`, which has no field for roles,
  permissions, description, e-mail, squadrons, join date or the Discord link; a peer gets no
  username next to a display name.
- [x] A ship in a mission read, in a unit write and in the ship picker has exactly the fields `id`,
  `shipType`, `owner` and `loaner`, for a member and for an admin.
- [ ] No mission response carries a loadout, a value computed from one or the owner's choice of one.
- [x] ~~The strict outsider level inherits the pass from the member-peer level.~~ Retired with the
  outsider tier (ADR-0159); there is one level left.
- [x] A unit with no assigned ship redacts without error.
- [x] A walk over the types, not a list of cases: every record reachable from `MissionDto` is filled with sentinel values, peer redaction runs, and every `UserDto` left anywhere in the result holds only the public tuple (`id`, `username`, `displayName`, `effectiveName`, `rank`, `inKeycloak`, `version`); the owner and managers are hidden from a reader; no other type reachable from a mission declares a private member component (PRV-10). Proven able to fail with a planted `email`.

**Enforced by:** `MissionPeerRedactorTest`, `MissionPeerRedactionSentinelTest`,
`MissionUnitShipOptionsTest` · **Code:** `MissionPeerRedactor#cleanupUnitForPeer`,
`#cleanupShipForPeer`, `MissionShipDto` · **Related:** REQ-SEC-007, REQ-SEC-009, ADR-0159 (supersedes ADR-0034)

### REQ-SEC-041 — The mission description is gated on membership, not on authentication

`MissionMapper#resolveDescription` MUST return the free-text mission description only to a caller
who is a member or above (`AuthHelperService#isMemberOrAbove`), never merely to an authenticated
one.

> [!note] Amended 2026-09-06 (ADR-0159) — the cohort is gone, the rule is kept
> The gap this closed was a role-less `GUEST`: authenticated, yet a mission outsider by
> REQ-SEC-009. There is no such caller left — a token that maps to no application role is refused
> `403 NO_ROLE` before any handler runs (REQ-SEC-053). The requirement stands anyway, and
> deliberately: `isMemberOrAbove()` and `isAuthenticated()` are still different questions
> (REQ-SEC-009), and a gate that asks the narrower one must not be relaxed to the wider one because
> the difference happens to be empty today.

The gate had been bare `isAuthenticated()`, which the *detail* endpoint compensated for by nulling
the description in `cleanupOutsiderMissionForGuest`. The list and search projections run through no
redactor, so a `GUEST` token read on `GET /api/v1/missions` — an operation in the frozen
external contract, reachable over the public API vhost — returned the planning notes the detail
endpoint deliberately withheld from the very same caller. Gating at the single source fixes both
projections instead of bolting a second redactor onto the list path. Anonymous callers were
protected only incidentally (`isAuthenticated()` was false for them), which is why the gap was
invisible from the anonymous surface.

**Acceptance**

- [x] ~~A role-less `GUEST` token gets `description == null` from `/api/v1/missions` and from
  the mission detail alike.~~ Such a token is refused before the mapper runs (REQ-SEC-053); the
  gate itself is unchanged and still pinned.
- [x] A member still receives the description on both.

**Enforced by:** `MissionViewerAccessServiceTest` · **Code:** `MissionMapper#resolveDescription`,
`MissionViewerAccess#isMemberOrAbove` · **Related:** REQ-SEC-009, ADR-0159

### REQ-SEC-042 — Booking into a mission ledger is a write, and is gated like one

`POST /api/v1/missions/{missionId}/finance-entries` MUST be authorized by `MissionAccessPolicy#canCreateFinanceEntry`:
a caller who may manage the mission (a MISSION_MANAGER grant in the mission's owning unit inside
the active context, REQ-SEC-005, which an admin holds within their own scope, REQ-ORG-032; the owner
or a co-manager) may book for any of its participants, and every other member may book **only
against their own participant row** on that mission.

It MUST NOT be gated on `MissionAccessPolicy#canSeeMission`, which deliberately grants the
cross-squadron **public escape** on a non-internal mission. That is the correct rule for a read and
the wrong one for a write: combined with a service that checked only that the participant belonged
to the mission, any member could post income/expense rows into another squadron's payout ledger and
attribute them to a member of that squadron — while editing or deleting that same row required being
its owner or an officer in scope (`canEditFinanceEntry`). A create strictly weaker than the edit of
what it creates is a broken-object-level-authorization asymmetry, and booking money is a management
act on the mission ([`MULTI_SQUADRON_PLAN.md`](../archive/MULTI_SQUADRON_PLAN.md) § 1, archived:
editing is the owning OrgUnit's prerogative).

The self-booking branch resolves the caller's participant row by `(missionId, userId)` and compares
it to the requested id, so it enforces three conditions at once — the row exists, it belongs to this
mission, and it is the caller's — mirroring `canEditFinanceEntry`'s "owner **and** still a
participant" rule.

**Acceptance**

- [x] A member who may only *see* the mission gets `403`, and the service is never invoked.
- [x] A member naming another participant's row gets `403`.
- [x] A member booking against their own row succeeds.
- [x] A mission manager in scope may book for any participant.
- [x] An anonymous caller still gets `401`, and a token that maps to no application role still
  `403` — the marker behind that refusal is `ROLE_NO_ROLE` since `V239`, not `GUEST`
  (REQ-SEC-053).

**Refinery orders linked to a mission (added 2026-09-22).** A refinery order's `mission` link is the
same kind of write: `OperationPayoutCalculator` adds every linked order's result to the operation's
payout pool and credits its expenses to the order's owner. `RefineryOrderService` used to check only
that the mission existed, so any member could attach an order to any mission whose id they knew —
another Staffel's included — and move that pool, while the order itself did not even appear in that
mission's Staffel-scoped refinery list.

The link therefore MUST only be set to a mission the order's **owner** takes part in, i.e. holds a
participant row resolved by `(missionId, ownerId)`. The rule binds the owner, not the caller, and
has **no exception for a caller who manages the mission** (owner decision, 2026-09-22): a
logistician booking on someone's behalf, or a mission manager, is held to it too. It is checked on
create, and on update **only when the mission changes** — an unchanged link is not re-checked, so an
order linked before the rule existed, or whose owner has since left the mission, can still be edited.
Clearing the link is always allowed. A refusal answers `400` with the stable problem code
`MISSION_PARTICIPANT_REQUIRED` (`MissionParticipantRequiredException`), which the refinery create
and detail pages map to a message naming the mission field.

**Acceptance (refinery link)**

- [x] Creating an order linked to a mission its owner takes part in succeeds.
- [x] Creating one linked to a mission its owner does not take part in answers `400`
  `MISSION_PARTICIPANT_REQUIRED` and persists nothing.
- [x] Changing an order's mission to one its owner is not on is refused — also for a logistician.
- [x] Saving an order with its mission unchanged does not re-check participation.
- [x] Clearing the mission is always allowed.

A mission's own link to an operation is the same kind of write and needs `canEditOperation` of the
target operation (REQ-MISSION-034).

**Enforced by:** `MissionAccessPolicyGateTest`, `MissionFinanceEntryControllerSecurityTest`,
`RefineryOrderServiceLifecycleTest`, `RefineryOrderTest`, `RefineryOrderFailureToastTest` ·
**Code:** `MissionAccessPolicy#canCreateFinanceEntry`,
`MissionFinanceEntryController#createFinanceEntry`, `RefineryOrderService#resolveMissionForOwner` ·
**Related:** REQ-SEC-006, REQ-SEC-009, REQ-MISSION-034

### REQ-SEC-045 — A login binds a session to the token's own subject, never to a callsign

`UserReconciliationService#syncUser(Jwt)` looks the caller up by `app_user.id` = the token's `sub`
and by **nothing else**. A subject that matches no row is a new registration — never an account
matched on `preferred_username`.

Until this rule was written the lookup fell back to `findByUsername` and associated the session with
whatever row that returned. Both consequences were silent:

1. **The invariant ended for that member.** Everything else in the system — 39 foreign keys, the
   frontend's own `userId` comparisons, `/users/me`, the audit trail — rests on `app_user.id` being
   the caller's subject. After a name-matched login it was not, for one row, with no way to notice
   until something compared the two.
2. **A callsign decided which account a token acted as.** Keycloak usernames are neither immutable
   nor unique, and are reusable after a deletion, so a recreated account with a previous member's
   callsign inherited their inventory, their bank grants and their notifications.

**The rule.** No implicit inheritance, ever. The caller is provisioned through the ordinary
first-login path, which stamps `PENDING` and notifies every admin (REQ-SEC-017, REQ-NOTIF-012), so a
collision surfaces as a **decision** rather than as an adoption. `app_user.username` carries no
unique constraint, so two accounts may legitimately hold one callsign until an admin resolves it.

**What a person actually sees.** The registration queue marks such a row (`callsignCollision` on
`PendingRegistrationDto`, resolved for the whole page in one query) so the admin knows that approving
it creates a *second* account for a callsign rather than admitting a new member. The log line names
both account ids and **never the callsign** (REQ-OBS-004), and
`basetool_user_callsign_collisions_total` counts the event — untagged, because a username is both
unbounded and PII (REQ-OBS-011). The `UserCallsignCollision` alert is the second pair of eyes.

**Acceptance**

- [x] A token whose `sub` matches no row never returns a row found by username, whatever that row
  contains.
- [x] The entity-loading by-name lookup is not consulted at all on the login path, so it cannot come
  back as an optimisation that restores the adoption.
- [x] The collision is counted; an ordinary first login counts nothing.
- [x] Exactly the colliding row carries the queue marker.
- [x] An admin can merge the two accounts explicitly, moving the member's data — REQ-SEC-046.

**Enforced by:** `UserReconciliationServiceTest`, `AdminDiscordRegistrationsNicknameRenderTest` ·
**Code:** `UserReconciliationService#syncUser`, `UserRegistrationService#findCollidingCallsigns` ·
**Related:** ADR-0142 point 5, REQ-SEC-017, REQ-DATA-006

### REQ-SEC-046 — Merging two accounts of one member is an admin decision, and it moves belongings only

> **JobOrder account merge:** The job-order participant carries the current holder and recipient links
> to the surviving account. When both accounts have a holder on the same order, the source becomes
> an alias of the survivor. Recorded actors, original financial references and both effective
> amounts remain in the history. A separate linked financial correction resolves double-reported
> money. See [aUEC orders](orders-auec.md).
>
> The existing paragraphs and verification references below describe the current implementation baseline.

A login whose subject matches no row must never adopt an account found by callsign (ADR-0142
point 5, #1639). Removing that silent inheritance is right — but the outcome it produced was not
always *wrong*, only unsafe because nobody chose it. Left without a remedy, a member who ends up
with two accounts has their data stranded on the one they can no longer reach, and the admin has
nothing to do about it.

`UserAccountMergeService`, reached at `POST /api/v1/users/admin/registrations/{id}/merge` (ADMIN only),
is that remedy. The registration in the path is the account that **survives**; the body names the
older account to empty.

**One rule decides every table: ownership follows the member, attribution stays with the act.** A
row saying "this belongs to X" moves. A row saying "X did this, then" does not — re-pointing it
would not repair an identity, it would falsify history.

|                                               Follows                                               |                                                         Stays                                                         |
|-----------------------------------------------------------------------------------------------------|-----------------------------------------------------------------------------------------------------------------------|
| Stock, hangar, refinery orders, personal inventory and blueprints                                   | The audit trail, in both its forms                                                                                    |
| Org-unit memberships and the Grand-Admiral office                                                   | Who granted, requested, decided, initiated, executed, paid out                                                        |
| Missions owned, party-lead and unit responsibility, manager and participant rows with their finance entries and crew places, the payout marks of operations, order assignments | The account's own approval history, and who decided it                                                                |
| Materialbörse offers, requests and interest                                                         | `terms_acceptance` — consent is recorded per account; the member is asked once more rather than having one back-dated |
| Bank grants, view grants, approval limits, the holder row                                           | The exchange's client revocations, change sequence and write journal (REQ-XCH-008, REQ-XCH-013, REQ-XCH-022)          |
| Notifications, rule selectors                                                                       | The admin bulk-undo runs (who requested them) and their per-member skips (REQ-XCH-034)                                |
| Connected-application installations and their ship links (REQ-XCH-007, REQ-XCH-017)                 |                                                                                                                       |
| Roles (`user_roles`), joined with the target's; both role-set counters move (REQ-SEC-088)           |                                                                                                                       |

**The merge is an orchestrator over participants** (plan §7.6, `platform.api`). Each module that
holds member columns declares them in its `UserReassignmentParticipant` — the columns that follow
the member, with the remainder of the unique constraint as the conflict key, and the columns that
stay with the act. `UserAccountMergeService` asks every participant to refuse the merge first (the
bank does, on two ledgers), runs them by position, moves the declared tables through the
`OwnedRowsMover` and writes the `USER_MERGED` row from the rows each reported, in participant order.
A participant whose module's writers take a lock before they reference an account row implements
`PreparedUserReassignmentParticipant`, and the merge takes that lock before it locks the two
account rows: the job-order money identity lock comes first, as in every money writer and money
notice, so a merge never deadlocks against a writer of either account
(`JobOrderAccountMergeLockOrderIntegrationTest`). The route tool locks both members' saved, shared
and unit routes there, ordered by id (REQ-TRADE-170, `RouteLockOrderIntegrationTest`).
`UserReassignmentOrderTest` pins the participants, their order, columns and conflict keys.

**The classification is exhaustive by construction.** `UserAccountMergeCoverageTest` reads every
foreign key into `app_user` out of the live schema, adds every `uuid` column without a foreign key
whose name is `user_id` or `member_id` or ends in `_by`, `_user_id` or `_member_id`, and the
references kept as text or in a `uuid[]` (three authors in the catalogue and the blueprints, the
payout key, the members an order was last announced to), and fails the build unless each appears in
exactly one of the two classifications — the union of the participants' declarations — and unless
every declared column still exists. A new
user-referencing column cannot be forgotten here; it can only be classified, by someone who had to
decide which side it belongs on. The sweep cannot tell a member id kept as text, or in a `uuid[]`,
from other values: such a column is added to the test's list by hand.

**Conflicts are deduplicated where they are duplicates and refused where they are not.** Some
moved tables carry a unique constraint over the user column, so one member may legitimately hold a
row on both accounts (two sign-ups for one Einsatz, the same blueprint owned twice). The source's
row is dropped where the target already has an equivalent — safe precisely because the two accounts
are one person — once what hangs on it is safe (below). A duplicate membership is dropped only if the survivor's row already preserves
its rank, Kommandogruppe and capability flags. The combined memberships must satisfy REQ-ORG-017.
An incompatible merge returns HTTP 409 before a Discord link is written to Keycloak, and the
database merge checks the same rules again. If the database transaction fails, consolidation
detaches the Discord link that this attempt created while the duplicate still exists. An already
linked identity is preserved. The audit event includes dropped-row counts.

`bank_holder` is unique on the
user **alone**, so a holder on both means two ledgers; that is an accounting decision with money in
it, and the merge aborts with `409` rather than guessing which postings belong to whom.

**Two participations in one mission become one without losing what hangs on them.** Before the
source's participation is dropped, `SharedMissionReassignment` moves

- **every finance entry** to the surviving participation, so the mission's sums stay the same;
- **the crew place** with its jobs, when the survivor has none in that mission; otherwise the
  survivor keeps its own and the source's is dropped;
- **check-in and check-out**, by the rule below;
- **the planned job**, with the mission lead when the source held it, and **the comment**, each when
  the survivor has none; otherwise the survivor keeps its own.

Two attendances become one. When only the source checked in, the survivor takes over check-in and
check-out. When both did and the two windows overlap or touch, the survivor gets the earliest check-in
and the latest check-out. With a gap between them the longer window stays, at equal length the
survivor's. For this comparison both windows are clipped to the mission's actual start and end, as in
the payout, and one without a check-out runs until now at most; it stays open when it stays or is
joined.

**The survivor's payout choice counts for the whole operation.** The payout has one row per member and
operation, and one participation with `DONATE` makes that row a donation. Where both accounts take
part in an operation without a paid mark, in one mission or in different ones, only the survivor's
stored choice counts and the source's is dropped: `SharedMissionReassignment` sets the source's
donations there to `PAYOUT` before the participations join, so the payout derives the choice from the
survivor's own participations alone, while the attendance of both still adds up. A mere sign-up counts
as taking part, and so does a mission that has not ended.

A stored `PAYOUT` cannot be told from the default, because every sign-up stores it unless the member
or their default says `DONATE`. So a donation of the source becomes a payout even when the survivor
never chose. The choice can be set again on the mission page while the operation has no paid mark.

In an operation the survivor takes no part in, the source's choice stays. In a mission without an
operation no payout depends on the choice: an attendance only the source has brings its choice, of two
attendances the survivor's choice stays. The audit row counts as
`mission_participant.payout_preference.dropped` the operations in which the source's choice would have
had another effect, and the missions without an operation in which it gave way.

The survivor keeps its own org units and job wishes. The audit row names what was moved and what was
dropped per kind, and the attendances joined as `mission_participant.start_time.joined`.
`UserAccountMergeCoverageTest` reads every table that hangs on a row the merge can drop out of the
live schema and fails until each has a decision, including the tables the merge deletes from by a rule
of its own (`mission_crew`, and `ship` for duplicate loaners).

**The payout mark follows the member, and a settled operation never joins two payouts.**
`operation_payout_status.participant_key` holds the member's id as text; it moves to the survivor, so
a member who was paid stays paid. In an operation without a paid mark the source's duplicate mark is
dropped. While an operation has a paid mark, its amounts are frozen (REQ-MISSION-034, ADR-0375). The
merge returns `409` with the operation's name, before anything moves, when it would join two payout
rows there: both accounts take part in the operation (in the same or in different missions) or hold a
mark in it, or one does and the other advanced refining costs in it. The refusal does not ask
whether an amount would change. The way out is the existing reversal: withdraw every paid mark of the
operation, merge, mark the payouts again. The text is localized
(`error.account_merge.settled_operation`) and names every operation concerned. The merge takes the
payout lock of every operation concerned before it locks the account rows, and collects them again
until no further one turns up.

**What it deliberately does not do.** It does not approve the registration — repairing the data must
not imply admitting the member — and it does not delete the emptied source row, which is the
user-deletion flow's job and carries its own fail-closed Keycloak probe (REQ-DATA-008).

**Acceptance**

- [x] What the source owns lands on the target; a row only the source has moves rather than being
  dropped.
- [ ] Loadouts, reports and a sharing ban follow REQ-LOADOUT-050: a ban on either account bans the
  survivor.
- [x] A row the target already has is dropped instead of violating the unique constraint.
- [x] A row recording an act stays on the source.
- [x] Two bank ledgers refuse the merge; an account cannot be merged into itself.
- [x] Two accounts in one mission: its income and expense sums are the same before and after, every
  entry is on the survivor's participation, and a crew place of either account blocks nothing.
- [x] Two attendances in one mission become one: joined when they overlap or touch, the longer one
  with a gap.
- [x] Two different payout choices in an open operation, in one mission or in several, leave the
  survivor's for the whole operation, a mere sign-up included; the attendance of both adds up, and the
  audit row counts the source's choice. A choice in an operation the survivor takes no part in stays.
- [x] A mission led by the source keeps its lead when the survivor has no planned job of its own.
- [x] A paid mark follows the member; a settled operation both accounts have a part in refuses the
  merge and names the operation in the caller's language, and nothing has moved. With the paid marks
  withdrawn the merge runs and the payout can be marked again.
- [x] Every column referencing a member is classified, and no classification names a column that no
  longer exists.
- [x] One `USER_MERGED` audit event names both ids and the per-table counts, never the callsign.

**Enforced by:** `UserAccountMergeSharedMissionTest` (real Postgres: shared missions and operations),
`OperationUserReassignmentTest`, `UserAccountMergeEndStateTest` (real Postgres: 29 followed columns, the
duplicates dropped, a bystander's rows, the rows that stay, the `USER_MERGED` details and their
order), `UserAccountMergeServiceTest`, `UserAccountMergeCoverageTest`, `UserReassignmentOrderTest` ·
**Code:** `UserAccountMergeService`, `platform/api/UserReassignmentParticipant`,
`platform/api/OwnedRowsMover`, the `*UserReassignment` participants,
`DiscordRegistrationAdminController#merge` ·
**Related:** REQ-SEC-045, ADR-0142 point 5, REQ-DATA-008, REQ-AUDIT-001

#### Amendment (REQ-ORG-031)

The member's stored choice of the active org unit (`member_active_org_unit.user_id`,
`ActiveOrgUnitChoiceUserReassignment`, position 70) stays with the source account: the surviving
account keeps its own choice, because a choice is not a belonging that can be held twice.

#### Amendment (REQ-TRADE-027)

The member's stop overheads for trade routes (`trade_route_stop_overheads.user_id`,
`TradeRouteUserReassignment`, position 232) stay with the source account for the same reason. Its
saved routes (`trade_route_saved.user_id`) follow the member, also beyond the limit of 50, which
only refuses a further save. Its shared routes (`trade_route_shared.user_id`) follow as well, with
their codes (`share_code.owner_id`). Its reports about stops (`trade_route_stop_rating.user_id`)
follow, except where the surviving account reported on the same object on the same day.

Its running flight (`trade_route_flight.user_id`) and its flight history
(`trade_route_flight_history.user_id`, both `FlightUserReassignment`, position 235) follow. A member
flies one route, so when both accounts fly one, the source account's flight first ends as abandoned
and follows as a history entry (REQ-TRADE-135). A start id both accounts used stays with the
surviving account's entry, or with the flight that runs. The merge and the account deletion take the start locks
of the accounts and then their flights before the account rows, since starting and ending a flight lock
the flight first and reference the account afterwards. They lock the accounts' routes before their
flights, in the order of a write that stores a flight's route in a saved or unit route: the stored
route first, the flight after it, and never the other way round (`FlightAccountLocksTest`).

**The order of locks is Profit hierarchy, sharing locks, loaner locks, ships, missions, mission units,
job orders, routes, flights, accounts**: first the shared and advisory locks a write takes at its start, then
the rows, each kind by its ids. The job orders' lock is an advisory one on the account; it stands
where their rows stand. The merge and the account deletion take their locks in this order, the
deletion through one
step per module at the head of its `DELETE` phase (`SharingAccountLocks`, `HangarUserErasureLock`,
`MissionUserErasureLock`, `JobOrderUserErasureLock`; `UserErasureOrderTest`), so a merge and a
deletion of the same account queue on its loaner lock and never wait for each other in a circle.
Both lock all ships of the accounts directly after the loaner locks
(`ShipRepository#lockIdsOwnedBy`), since a unit that is given a ship holds the ship while it writes
the unit and refers to its responsible member (`MissionEndLocksTest`). A route names a ship without
locking it.

A write to a mission holds the mission's row and ends or changes its routes and flights afterwards.
So the merge (`MissionUserReassignment`) and the account deletion lock the missions the member owns
or leads before the routes, and the deletion of a mission locks it with its sub-missions and its
units first. After the missions the merge and the account deletion lock the units that name the member
as responsible or carry a ship of theirs (`MissionUnitRepository#lockAllOfMembers`): the merge because
an edit of a unit holds the unit while it refers to its responsible member, the deletion because it
releases the ships after it locked the flights (`MissionEndLocksTest`). A transaction that writes several missions locks all of them at once before
the first write, whatever order it found them in: the deletion of an operation, the reminders before
a mission and the notice of a missing end (`MissionRepository#lockToWrite`, `MissionLockOrderTest`).

#### Amendment (ADR-0298)

> **Status: shipped** (ADR-0298, ADR-0299, map #2800). The root row, the favourites, the hidden
> entries, the order, the appearance with its start pages, the tab bars and the dashboards
> (`NavigationUserReassignment`, position 210, `navigation_preferences.user_id`; every section
> but the favourites and hidden entries follows the root's cascade, so the target's win).

The navigation preferences and the home dashboards (REQ-UI-032, REQ-UI-034) take part in the
merge. The `navigation` module declares their columns as following the member in a
`platform.api.UserReassignmentParticipant` (`NavigationUserReassignment`) and resolves the
overlap itself, because a preference is a choice, not a belonging that can be held twice. **The
surviving (target) account's sections win:**

| Section | Result on the target |
|---|---|
| Favoriten | the union: the target's favourites in their order, then the source's not yet among them, cut at 12 |
| Ausgeblendet | the union of both accounts' hidden entries, minus every entry that is a favourite after the merge |
| Reihenfolge, Tab-Leiste, Darstellung (start pages included) | the target's, per mode |
| Dashboards (layout and instance options) | the target's, per mode |

The source's rows that the result does not take over are removed with the merge; nothing of it
stays on the emptied account. The rows moved and removed count in the `USER_MERGED` details like
any participant's. The merge never refuses on account of the preferences.

**Enforced by:** `NavigationUserReassignmentTest` and `FavouritesMergeTest` (the favourite union
with its order and cut, the emptied account's rows removed), `UserReassignmentOrderTest`,
`UserAccountMergeCoverageTest`, the hidden entries minus favourites, the target's order and the
target's tab bar, start pages and dashboards in `NavigationUserReassignmentTest` · **Related:** REQ-UI-032, REQ-UI-034, REQ-DATA-021,
ADR-0298, ADR-0299

#### Amendment (REQ-HANGAR-041)

The member's loaners follow the ships (`HangarUserReassignment`, position 20, a
`PreparedUserReassignmentParticipant`). It takes the loaner-grants lock shared, both accounts'
loaner locks and then their ships before the merge locks a mission or an account row, as every
hangar write that can change a member's loaners does, so a merge that meets a catalogue update
holding the grants lock past 1.5 s is refused with `409 HANGAR_LOANERS_BUSY` and changes nothing (REQ-HANGAR-036). A loaner only the source held moves with its location, fitted mark, unit
and mission assignment. Where both held one of a type, the partial unique index would refuse the
move, so the target's stays and the source's goes first, releasing its mission units with the gap
notice (`LOANER_ENDED`) and recorded in `HANGAR_LOANERS_RECONCILED` with `trigger=ACCOUNT_MERGE`
against the source. Since the unit responsibilities move only at position 90
(`MissionUserReassignment`), a unit the source is responsible for addresses that notice to the
target. The target's loaners are reconciled once the ships moved. `USER_MERGED`
reports the own ships under `ship.owner_id` and the loaners moved and dropped under
`ship.owner_id.loaners` and `ship.owner_id.loaners.dropped`. After the commit both accounts' own
hangars and the overviews of the units holding a moved ship refresh in place (REQ-HANGAR-041 names
the rooms).

The loaner hide marks (REQ-HANGAR-044) follow the loaners by the same rule: before they move
under `hangar_loaner_hidden.owner_id`, the source's mark on a type the target holds a loaner
of goes, and the target's mark on a type only the source holds a loaner of goes when the
source's loaner is shown; the marks of types neither holds a loaner of are united, a mark the
target already carries kept. `USER_MERGED` counts them under
`hangar_loaner_hidden.owner_id`.

**Enforced by:** `LoanerAccountMergeIntegrationTest`, `AccountMergeHangarLiveSyncIntegrationTest`,
`UserAccountMergeEndStateTest`, `UserReassignmentOrderTest` · **Related:** REQ-HANGAR-035,
REQ-HANGAR-036, ADR-0421

### REQ-SEC-047 — A client is told its authorisation, never left to derive it

> **Status: shipped** (ADR-0300, ADR-0301, map #2800). The officer flags and the
> `canViewAssignedJobOrders` flag of the amendment below are live.

The API answers "may this caller do this" itself. Two shapes carry it:

- **`GET /api/v1/me/capabilities`** reports the caller's standing resolved **through the role
  hierarchy** — `isLogisticianOrAbove`, `isMissionManagerOrAbove`, `isAdmin` alongside the existing
  bank and blueprint flags.
  `GET /api/v1/me/layout` carries the identical `capabilities` object, from the same resolver, beside
  the other layout reads (REQ-API-012); a client that gets no answer from either treats every flag as
  `false`.
- **`canEdit` on the row** — `MissionDto`, `InventoryItemDto` and `JobOrderDto` each carry the
  server's own answer for that row, computed by the same `AccessGateService` the endpoint's
  `@PreAuthorize` reaches.

**Because `UserDto.isLogistician` answers a different question and reads like this one.** It is a
Staffel-membership projection — `UserMapper.resolveLogistician` reads the membership rows and
nothing else — and an **admin holds no Staffel membership by design**. The same is true of
`isMissionManager`. A client gating on them is not approximating the rule; it is applying a
different rule that happens to agree for one role and disagree for the two above it. The Android
client did exactly that and hid the Lager write actions, the Auftrag write actions and the
Operation's payout confirmation from admins and officers the server would have permitted — a
defect no server test could see, because the server was answering correctly the whole time.

**A row flag carries the endpoint's whole rule.** `JobOrderAuthority` computes each order's edit,
requester-edit and responsibility-transfer flags from the current contextual writer authority and
actual Profit hierarchy. An invalid responsibility disables ordinary edits while preserving a valid
transfer by the current responsible writer. `JobOrderMapper` reads that batch-capable leaf interface;
`InventoryItemMapper` reads `StockViewerAccess#mayEditInventoryItem` for inventory rows.

> [!note] Amended 2026-10-04 — the Lager row flag answers both gates too
> `InventoryItemDto.canEdit` was built on `canEditInventoryItem` alone, the scope half: a plain
> member read `true` on every other member's shared row of their unit, while the per-row Lager
> writes then refuse a non-owner below Logistician — book-out, Umbuchen, the note and the delivered
> flag, and the „gestohlen" marker and the allocations with #2417 (REQ-INV-053, REQ-INV-027). The
> Android app gated
> its row actions on the flag and offered writes that answered `403`.
> `StockViewerAccess#mayEditInventoryItem` now answers with both halves: the scope gate, then the
> row's owner or `isLogisticianOrAbove()`. The web read the flag only where both already held, so it
> renders unchanged.

**Mappers reach the gate through domain-owned leaf interfaces:** `JobOrderAuthority` in
`joborder.api`, `StockViewerAccess` in `inventory.api` and `MissionViewerAccess` for missions. Their
owning access policies compute the flags without a mapper reaching the service layer or
`SecurityContextHolder` (ArchUnit `mapperLayerShouldNotReachIntoSecurityContext`). Order list
projections resolve authority in a batch.

**Acceptance**

- [x] The three capability flags resolve through the hierarchy, so an admin reads `true` for all
  three and an officer for the first two (`MeControllerTest`).
- [x] The job-order row flag is false without the current contextual writer authority or with invalid
  responsibility; the separate transfer flag permits authorised recovery.
- [x] The Lager row flag is false for a caller who passes the scope check on another member's row
  but holds no Logistician-or-above role, and true for that row's owner and for a Logistician in
  scope.
- [x] ~~Walked on a device with an admin account~~ — moot: the Android client it was meant for is
  discontinued (ADR-0268), and the web reads the flags the tests above pin.

**Enforced by:** `MeControllerTest`, `StockViewerAccessServiceTest`, `InventoryItemMapperTest` ·
**Code:** `MeController`, `StockViewerAccess`, `StockViewerAccessService`,
`JobOrderAuthority` (implemented by `JobOrderAccessPolicy`),
`InventoryAccessPolicy#canEditInventoryItem`, `InventoryItemMapper`,
`JobOrderMapper` · **Related:** REQ-SEC-046, ADR-0047

#### The assignee capability (ADR-0301)

`GET /api/v1/me/capabilities` and the `capabilities` object of `GET /api/v1/me/layout` carry
`canViewAssignedJobOrders`: `true` iff the caller holds at least one job-order assignee entry
(REQ-ORDERS-047, REQ-ORDERS-040, the exception in [`org-unit-tenancy.md`](org-unit-tenancy.md)
REQ-ORG-003). It keys on the caller's person, never on the pinned unit or the profit gate, and it
steers the UI only: the backend decides per order. The frontend mirrors it as the model attribute of
the same name; an admin reads `true`, an anonymous or unresolved caller `false`.

**Enforced by:** `MeControllerTest` (`getCapabilities_assignedJobOrdersFlag*`),
`JobOrderAssigneeGrantIntegrationTest`, `CapabilityFlagsAdviceTest`

#### The supply and purchasing tab capabilities (ADR-0329)

`GET /api/v1/me/capabilities` and the `capabilities` object of `GET /api/v1/me/layout` carry
`canViewSupplyIncoming`, `canViewSupplyStats`, `canViewPurchasingPartners`,
`canViewPurchasingDelegates` and `canViewPurchasingReport`: whether the caller may open that tab of
„Bedarf & Spenden" or „Ankauf". Each is `false` while its surface is off; otherwise the owning
module decides it through its `api` seam (`SupplyTabAccess`, `PurchasingTabAccess`) with the access
policy the read behind the tab enforces — the rules are tabulated in REQ-UI-026. None depends on
the pinned unit, because a flag that reads false counts as a lost right and deletes the member's
stored favourite, phone slot and start page of that tab (REQ-UI-032): the supply flags read the
units the caller manages in any context (`SupplyAccessPolicy#managedUnitsInAnyContext`, every unit
for an admin), and `PurchasingAccessPolicy#canReadReport` counts the managers of every unit. What
the pages behind the tabs list follows the active context (REQ-ORG-032, REQ-SUP-003, REQ-PUR-021).
An admin reads the backend's answer, not `true`, because each also needs its surface on (and the
incoming tab an active unit that accepts donations). The flags steer the navigation, the tab bars
and the quick access only; every read behind a tab re-checks.

**Enforced by:** `MeControllerTest` (`getCapabilities_*TabFlags*`, `getLayout_carriesTheSameTabFlags`),
`SupplyTabAccessServiceTest`, `PurchasingTabAccessServiceTest`, `SupplyAccessPolicyTest`,
`PurchasingAccessPolicyTest` (no tab right depends on the pinned unit),
`MeLayoutSingleTransactionTest`

#### Officer reach in the capabilities (ADR-0300)

- **The capabilities are pin-aware.** `GET /api/v1/me/capabilities` and the `capabilities` object of
  `GET /api/v1/me/layout` carry the caller's officer flags (officer reach and the officer-gated
  surfaces: Leitung, hangar owner details, job-order writes, mission finance)
  for the **active context**: for the pinned unit when one is pinned (REQ-SEC-048), for the union of
  the caller's officer units when none is. An admin reads `true`.
- **The frontend keeps no reach logic.** Every frontend `ROLE_OFFICER` gate — `sec:authorize`,
  controller checks, `data-*` attributes, `Roles.ADMIN_OR_OFFICER` — is replaced by these flags.
  REQ-SEC-013 still governs the role checks that remain.
- **The flags are presentation.** The backend re-checks officer reach on the target's owning unit
  on every request (REQ-SEC-015); a flag that reads `true` for the union never authorises a write
  in a unit without reach.
- `isLogisticianOrAbove` and `isMissionManagerOrAbove` are pin-aware grant flags (REQ-SEC-005); a
  seat holder reads `true` through the authorities their seat mints (REQ-ROLE-002), not through an
  officer role.

**The officer flags:** `canActAsOfficerAnywhere` (reach in at least one unit whatever the pin, which
tells a lost seat from a pin outside it), `hasOfficerReach`, `canOpenLeitung`,
`canSeeHangarOwnerDetails`, `canManageJobOrders` and `canManageMissionFinance`, each the answer of
`RequestScopeResolver#canActAsOfficerInActiveContext()` (and `isMissionManagerOrAbove`, the answer of `canActAsMissionManagerInActiveContext()`, REQ-SEC-005);
the pin is the honoured pin of REQ-ORG-032 (`RequestScopeResolver#currentPin()`): any other
`X-Active-Org-Unit-Id` header — stale, foreign, unknown, inactive or malformed — counts as no pin,
and a non-admin's home Staffel is never one. The frontend's `CapabilityFlagsAdvice` exposes each
as a model attribute of the same name
(fail-closed `false`, admin `true`). The navigation registry gates the Leitung entry on
`canOpenLeitung`, and the sidebar's
role badge reads `hasOfficerReach`; the bank member search, the profit calculation and the
blueprint availability overview no longer admit the `OFFICER` role. The Leitung
pages and proxies and the Spezialkommando members page gate on `canOpenLeitung` and
`hasOfficerReach` through the frontend `OfficerSurfaceGate`.

**Enforced by:** `MeControllerTest` (flags follow the reach in the active context, the layout
carries them), `ScopeKernelTest` (`OfficerReachTests`: pinned unit with a seat, pinned unit
without one, the unpinned union, admin), `CapabilityFlagsAdviceTest`, `LayoutModelScopeMvcTest`, `NavigationMenuTest`,
`SidebarRoleBadgeMvcTest`, `OfficerRoleRetiredSourceScanTest` (no main source or template names
`ROLE_OFFICER` or `ADMIN_OR_OFFICER`) · **Related:** REQ-SEC-013, REQ-SEC-048, REQ-ROLE-002,
ADR-0300

### REQ-SEC-048 — One endpoint answers which org units a caller may pin

`GET /api/v1/org-units/me/switchable` returns every active org unit an **admin** may pin, and for **everyone
else** the units they belong to plus the ones a Bereich or OL seat reaches (`OrgUnitCascadeService`,
REQ-ORG-015 — a materialised id set, never an admin-all marker), and nothing while they lack
`KRT Member` (`AuthHelperService#holdsKrtMember()`, REQ-ORG-032). All four kinds in both branches,
ordered top-down: OL → Bereich → Staffel → SK, then by name.

**Because the branch was duplicated.** The web frontend's `OrgUnitContextAdvice` had it
(`isAdmin()` → the catalogue, else the memberships); the Android client read
`/users/me/memberships` for everybody. A rule that two clients must each know is a rule one of them
will get wrong, and the endpoint removes the duplication — for the web it also collapses up to four
round-trips into one.

> **Correction, 2026-09-01, itself superseded 2026-09-02.** An earlier revision claimed the missing
> branch was *why* an admin using the Android app saw nothing but „Alle Org-Einheiten". That was
> wrong, and the 2026-09-01 correction said so: REQ-SEC-035 withheld `Admin` from the mobile
> client's scope on purpose, so an app caller was never an admin to this endpoint and the admin
> branch could not fire there. Measured on a device: an account holding `Admin` reached the backend
> as `KRT Member` alone, exactly as REQ-SEC-036 prescribes for a partial-scope client.
>
> **That reading was accurate and the design behind it did not survive.** The owner reversed
> REQ-SEC-035 on 2026-09-02 and the mobile scope carried `Admin` from then until the client was
> deleted (ADR-0268), so the admin branch fired for an app caller too and this endpoint's two
> branches meant the same thing on both clients — which is what it was written for. The 2026-09-01 text is kept because it is the reason the
> reversal was needed: the symptom was never this endpoint's defect, and fixing it here would have
> been fixing the wrong thing.
>
> **Correction, 2026-09-01.** This requirement first said "Staffel and SK only, matching what the
> switcher offers". **That was wrong**, and it hid a second empty switcher behind the first. A
> member may hold a seat on a Bereich or on the Organisationsleitung *and on nothing else*
> (`V165` forbids an OL member a Staffel row at all), and those units own aggregates in their own
> right — `OrgUnitStampingService` applies no kind filter, REQ-ORG-016. Listing only Staffeln and
> SKs therefore left exactly those members with a switcher that had nothing in it but „Alle
> Org-Einheiten", while the scope predicate would have honoured a pin to any of them
> (`RequestScopeResolver#currentScopePredicate` accepts a pin inside the caller's expanded reach).
> The web's own `orgunit-select.html` had grouped all four kinds since epic #692 Phase 5; the
> restriction lived only in the backend.

The membership branch is the epic #692 Phase 5 drill-down reach
(`OrgUnitMembershipQueryService#listPickerOptionsWithDescendants`) rather than the direct-membership
list (`#listOptionsForUser`), which is what makes a leadership seat resolve to the units below it.
The admin branch is `#listAllPinnableOptions`, kept separate from `#listAllActiveOptions` because
that one is also the Job-Order request form's requesting/responsible-unit picker and must stay
Staffel/SK-only — only those process orders.

**An admin must reach at least as far as an OL member.** The OL cascade names every org unit, so an
admin branch restricted to two kinds would have been the narrower of the two — an inversion of the
hierarchy that no gate would have caught, because both answers are individually plausible.

**Acceptance**

- [x] An admin gets every active org unit of all four kinds and never the membership list
  (`MeControllerTest`, `OrgUnitMembershipQueryServiceTest#listAllPinnableOptions_…`).
- [x] A non-admin gets their reach and never the catalogue — and specifically the drill-down reach,
  not the direct-membership list (`MeControllerTest`).
- [x] A caller without `KRT Member` is offered no unit
  (`MeControllerTest#getPinnableOrgUnits_withoutKrtMemberNoUnitIsPinnable`).
- [x] A member whose only seat is a plain `MEMBER` row on a Bereich is offered that Bereich
  (`OrgUnitMembershipQueryServiceTest#listPickerOptionsWithDescendants_plainBereichMember_…`);
  verified against the test stack 2026-09-01.
- [x] An OL seat is offered every unit the cascade names, top-down
  (`…_olSeat_reachesEveryUnitTheCascadeNames`).
- [x] Every client reads this endpoint rather than branching itself. The web is the only client
  left — `OrgUnitContextAdvice` makes the one call (checked 2026-09-22); the Android client is
  discontinued (ADR-0268).

**Enforced by:** `MeControllerTest`, `OrgUnitMembershipQueryServiceTest` · **Code:**
`MeController#getPinnableOrgUnits`, `OrgUnitMembershipQueryService#listAllPinnableOptions` /
`#listPickerOptionsWithDescendants` · **Related:** REQ-SEC-047, REQ-ORG-015, REQ-ORG-016,
REQ-ORG-017

### REQ-SEC-049 — Every session value must survive a round trip through the session serializer

A value stored in the HTTP session must be readable again on the next request. The frontend's
session store is Redis + Jackson, and the default typing `SecurityJacksonModules` activates is
`NON_FINAL`: a **non-final** runtime type is written with an `@class` type id and reads back, a
**final** one is written without and the reader then demands the id it was never given. A `record`,
a `List.of(...)`, a `Map.of(...)` or any other final class therefore writes without complaint and is
unreadable on the very next request.

`FaultTolerantSessionSerializer` makes that survivable — the value reads as absent rather than
throwing, which is what stops it being the total outage of 2026-09-02 — but survivable is not
correct. A dropped value is never written back, so a poisoned session re-drops on **every** request
for up to its 720-hour window (REQ-SEC-025), and every drop bumps
`basetool_session_value_dropped_total`. The meter's whole purpose is to detect a genuine poisoning,
so a permanently non-zero rate does not merely annoy: it hides the next one.

Two rules, and which applies depends on who writes the value:

- **Code in this repository never stores a final type in a session.** Wrap it in a non-final
  container instead — `BackendRoleSyncFilter`'s `new ArrayList<>(backend.asserted())` is not a
  stylistic flourish, it is what makes that attribute readable. Two silent variants belong to the
  same rule: a `UUID` comes back a `String` and an `Instant` a `Double`, with no exception and no
  log line.
- **A final type written by a dependency is named in `RedisSessionConfig`'s
  `CONTAINER_WRITTEN_FINAL_SESSION_TYPES` allow-list**, which gives it a forced `@class` through
  `ForcedTypeIdMixin`. There is no seam to wrap a value the servlet container writes itself. The
  list is resolved by name and skipped when absent, so it cannot break the build on a container that
  does not carry the class. It must stay short, and it must never carry one of our own classes —
  putting one there converts a two-character fix into a permanent exception.
- **A `BindingResult` never enters a flash attribute** (added 2026-09-23). The session can *write*
  one — `BindingResultMixin` hides its self-referencing model — but cannot *read* it back:
  `BeanPropertyBindingResult` and `FieldError` have no constructor Jackson can use, so the
  redirect's GET dropped the **whole flash map** — form input, field errors and every toast flashed
  beside them. The admin personal-inventory form did that from the day it was written: an invalid
  submission came back as a closed modal with no errors. A form that fails validation re-renders its
  view inline, which every other form in the frontend already did.

Tomcat 11.0.25 added `org.apache.tomcat.websocket.server.WsHttpSessionBindingListener`, a `record`
that `WsServerContainer#registerAuthenticatedSession` writes whenever an authenticated WebSocket
handshake finds the attribute unset. It fired `SessionValueDropsSustained` at ~70 drops per 15 min on
2026-09-03 against an otherwise healthy application, and the rate could not decay: a dropped value
leaves the attribute unset, which is exactly the condition under which Tomcat writes it again. It is
the first and so far only entry on the allow-list.

> [!warning] Corrected 2026-09-03 — the handshake is **not** on every logged-in page
> This paragraph previously read "for this application, every logged-in page, because live sync opens
> `/ws/sync`", and ADR-0154 built its self-healing argument on that. It is false:
> `krt-live-sync.js` connects **lazily** — `ensureSocket()` is reached only from `subscribe()`,
> `sendChanged()` and `sendPresence()` — so a page that subscribes to no live-sync room never
> handshakes. Getting the type id right therefore stops new poisoning but repairs nothing that is
> already stored, which is what REQ-SEC-050 exists for
> ([ADR-0157](../adr/0157-a-dropped-session-value-is-repaired-on-the-request-that-found-it.md)).

Widening the default typing to cover final types is **not** the fix and must not be proposed as a
simplification: `creationTime`, `lastAccessedTime` and `maxInactiveInterval` are `Long`/`Integer`
read as bare scalars, and changing their wire format breaks every live session at once with
`IllegalStateException: creationTime key must not be null` (ADR-0154).

**Acceptance**

- [ ] Every value this repository's code puts in a session round-trips through the configured
  session serializer.
- [ ] A final type written by a dependency either round-trips or is on the allow-list; nothing else
  is on the allow-list.
- [ ] An allow-list entry that is not on the classpath is skipped rather than failing startup or the
  build.
- [ ] A bare `record` / `List.of(...)` / `Map.of(...)` still does **not** round-trip — the allow-list
  is an exception per named class, never a policy change.
- [ ] `basetool_session_value_dropped_total` is zero in steady state, so a non-zero rate is a real
  poisoning.
- [x] No controller flashes a `BindingResult`; an invalid admin personal-inventory create or update
  re-renders inline with the modal open and its field errors, and flashes nothing.

**Enforced by:** `SessionSerializerRoundTripTest` (the required keys and scalars still read back;
the Tomcat listener round-trips and carries `@class`; a plain record and `List.of`/`Map.of` still do
not; a `BindingResult` writes but does not read) · `FlashAttributeTypesTest` (no
`addFlashAttribute` in the main sources names a binding result) ·
`AdminPersonalInventoryPageControllerMvcTest` (the inline re-render) · `FaultTolerantSessionSerializerTest`, `SessionAttributeDiagnosticMapperTest` (the survivable
path and the attribute-naming WARN) · **Code:** `RedisSessionConfig#buildSessionJsonMapper`,
`CONTAINER_WRITTEN_FINAL_SESSION_TYPES`, `ForcedTypeIdMixin`, `FaultTolerantSessionSerializer`,
`SessionAttributeDiagnosticMapper` · **Monitoring:** `SessionValueDropsSustained`,
`basetool_session_value_dropped_total` ([`observability.md`](observability.md)) · **ADR:**
[ADR-0154](../adr/0154-a-container-written-final-session-value-gets-a-forced-type-id.md)

### REQ-SEC-050 — A dropped session value must be repaired, not re-read

REQ-SEC-049 keeps unreadable values from being *written*. This requirement is about the ones already
in Redis, and it exists because getting the first half right did not clear the alert.

An unreadable value is dropped by `FaultTolerantSessionSerializer` and named by
`SessionAttributeDiagnosticMapper`, and **neither writes anything back**. The bytes therefore stay in
the session hash and are re-read, re-dropped and re-counted on *every* subsequent request that
session makes — for up to the 720-hour authenticated window (REQ-SEC-025). One poisoning is
permanent for the life of the session, and `basetool_session_value_dropped_total` cannot reach zero
while any poisoned session is still being used, so the meter cannot see the next real poisoning
(REQ-OBS-011).

**Nothing else clears it.** For the Tomcat listener of REQ-SEC-049 the only writer is
`WsServerContainer#registerAuthenticatedSession`, which runs on a WebSocket handshake — and
`krt-live-sync.js` opens `/ws/sync` **lazily**, only from `subscribe()` / `sendChanged()` /
`sendPresence()`, so a page that subscribes to no live-sync room never handshakes. Meanwhile
`notifications.js` polls from every page (60 s, or 300 s while SSE is healthy) and each poll reads
the session again. That combination held production at 2-6 drops per minute for hours after the
REQ-SEC-049 fix was live, and fired `SessionValueDropsSustained` a second time on 2026-09-03 at
13:33Z.

**The rule:** a session value that cannot be read is removed from the session before the request that
discovered it ends.

- The mapper hands the attribute name to `SessionAttributeRepairQueue`, a **bounded** thread-local,
  and still writes nothing itself.
- `SessionAttributeRepairFilter` — ordered `SessionRepositoryFilter.DEFAULT_ORDER + 10`, i.e.
  immediately inside Spring Session's own filter — drains the queue in a `finally` and calls
  `HttpSession#removeAttribute`. That is the same public API `BackendRoleSyncFilter` and
  `TermsGate` already use, so **no Redis write is added to the session read path**;
  repairing from inside the serializer or the mapper is forbidden for that reason (ADR-0154,
  ADR-0157).
- The queue is cleared on the way **into** the chain as well as drained on the way out. Tomcat pools
  request threads, and a name left behind by an earlier request would remove an attribute from a
  different member's session.
- The filter runs on async dispatches too, so the notification SSE stream cannot strand a queued
  name on a pooled thread.

**Acceptance**

- [ ] A value that cannot be read is dropped **once** per session, not once per request.
- [ ] The repair uses `HttpSession#removeAttribute`; neither the serializer nor the session mapper
  writes to Redis.
- [ ] A repair name never crosses from one request to the next on the same thread.
- [ ] A session invalidated during the request (a logout) does not turn the repair into an error.
- [ ] The repaired hash field reads back as absent rather than becoming a second kind of unreadable
  value.
- [ ] `basetool_session_value_dropped_total` falls to zero after a poisoning stops, so a rate that
  stays up means a value is still being written unreadably.

**Enforced by:** `SessionAttributeRepairIntegrationTest` (against a real Redis and the real
`RedisIndexedSessionRepository`: the container record is written with its `@class`; a pre-fix value is
dropped once and queued; the repair ends the drop; the repaired field reads back absent) ·
`SessionAttributeRepairFilterTest` (drain, clear-on-entry, no session, invalidation race, repair on a
throwing chain, filter order) · `SessionAttributeDiagnosticMapperTest` · **Code:**
`SessionAttributeRepairFilter`, `SessionAttributeRepairQueue`, `SessionAttributeDiagnosticMapper`,
`FaultTolerantSessionSerializer` · **Monitoring:** `SessionValueDropsSustained`,
`basetool_session_value_dropped_total` ([`observability.md`](observability.md)) · **ADR:**
[ADR-0157](../adr/0157-a-dropped-session-value-is-repaired-on-the-request-that-found-it.md),
[ADR-0154](../adr/0154-a-container-written-final-session-value-gets-a-forced-type-id.md)

### REQ-SEC-063 — A session that cannot be read is no session, never a 500

REQ-SEC-049 and REQ-SEC-050 are about an unreadable **value** inside a session. This requirement is
about the session **hash itself**, and it exists because the two are not the same failure and only
one of them was survivable.

`RedisSessionMapper` requires three hash fields — `creationTime`, `lastAccessedTime`,
`maxInactiveInterval` — and throws `IllegalStateException` when the hash it is handed is non-empty
and carries none of one of them. Nothing on Spring Session's read path catches that. It leaves
`SessionRepositoryFilter` and reaches the container, so **every** request carrying that cookie
answers HTTP 500 — and the cookie is never cleared on that path
(`SessionRepositoryFilter#commitSession` expires it only after an explicit `invalidate()`), so the
member is locked out of the whole application, for up to the 720-hour authenticated window
(REQ-SEC-025), until they delete the cookie by hand.

**Spring Session produces that hash on its own.** `RedisSession#saveDelta` writes the session back
with a plain `HSET` of the changed fields only, and `creationTime` is put into that delta solely
`if (isNew)`. A request that reads a live session and commits after the hash has vanished — a Redis
restart, an AOF truncation (`appendfsync everysec`), the hash's own TTL, a purge run against live
traffic — therefore **re-creates** the key holding `lastAccessedTime` alone, and `saveDelta` then
sets `expire(maxInactiveInterval + 5 min)` on it. The half-written state is not a blip; it carries
the full session TTL.

This ran in production unseen for months: 286 such 500s on 2026-09-14 (the burst opens in the hour
Redis restarted), 18 on 2026-09-16, 8–10 a day on nine scattered days back to July — with **zero**
`basetool_session_value_dropped_total` increments beside them, which is what rules out REQ-SEC-049's
failure mode and proves the key was never written rather than dropped.

**The rule:** a session hash the mapper cannot map reads as *no session*, not as an exception.
`SessionAttributeDiagnosticMapper` catches the `IllegalStateException`, counts it, logs it once per
distinct missing key, and returns `null` — a contract both upstream call sites already honour:
`RedisIndexedSessionRepository#getSession` null-checks the mapper's result and returns `null` to the
filter, which mints a fresh session, and `#onMessage` skips the `SessionCreatedEvent`. The member is
signed out and a login fixes it, which is the same bargain REQ-SEC-049 struck for an unreadable
value.

**The hash is deliberately not repaired.** Deleting or rewriting it would be a Redis write on the
session *read* path, which ADR-0157 rules out for the subsystem that took the whole application down
twice inside two releases. The orphan is left to expire with its TTL; nothing reads it again, because
the browser is now carrying a different session id.

> [!warning] The degradation is only allowed to be quiet because it is measured
> If every session lost a required key at once — a genuine wire-format break — a silent `null` would
> sign the whole organisation out with no signal anywhere. `basetool_session_unmappable_total` and
> `SessionUnmappableSustained` are what make the quiet safe, and the alert sums **across** the
> `missing_key` tag so a break that loses all three fields cannot hide below a per-series threshold.
> Widening the catch beyond `IllegalStateException`, or dropping the counter as noise, re-opens
> exactly that hole.

**Acceptance**

- [ ] A session hash missing any one of the three required fields yields `null` from the mapper, not
  a thrown exception — for each of the three, not just the first one read.
- [ ] Such a request is served as if it carried no session; the member is signed out rather than
  answered 500, and a login restores them.
- [ ] Every give-up increments `basetool_session_unmappable_total`, tagged with the field that was
  absent; the tag is resolved from the hash and can only take four literals.
- [ ] The mapper writes nothing to Redis on that path — the half-written hash is left untouched.
- [ ] A poisoned *attribute* (REQ-SEC-049) still yields a usable session with that attribute unset;
  the two failure modes do not collapse into each other.
- [ ] The required-key literals are pinned against the real upstream mapper, so a rename upstream
  fails a test instead of silently reporting every failure as `other`.

**Enforced by:** `HalfWrittenSessionHashIntegrationTest` (against a real Redis and the real
`RedisIndexedSessionRepository`: a delta write after the hash vanishes re-creates it half-written and
re-TTLs it; the half-written hash reads as no session and is counted; it is not repaired; a healthy
session is unaffected) · `SessionAttributeDiagnosticMapperTest` (each required key parameterised, the
`other` bucket, the upstream-literal pin, and the two failure modes staying apart) · **Code:**
`SessionAttributeDiagnosticMapper#apply`, `RedisSessionConfig#sessionRepositoryCustomizer` ·
**Monitoring:** `SessionUnmappableSustained`, `basetool_session_unmappable_total`
([`observability.md`](observability.md)) · **ADR:**
[ADR-0186](../adr/0186-an-unmappable-session-hash-reads-as-no-session.md), and
[ADR-0157](../adr/0157-a-dropped-session-value-is-repaired-on-the-request-that-found-it.md) for why
the repair does not live here · **Related:** REQ-SEC-025, REQ-SEC-049, REQ-SEC-050, REQ-OBS-006

### REQ-SEC-067 — A session value may name only an allow-listed class

Every non-final session value is written with an `@class` type id (REQ-SEC-049), and the reader
instantiates whatever class that id names. Until 2026-09-23 the session serializer's type validator
was `allowIfBaseType(Object.class)` — every class on the frontend's classpath — so the session store
was a deserialization sink: whoever can write one field of one `basetool:session:*` hash can have
Jackson build any class and call its setters on the next request carrying that cookie. That store is
Redis, which three services reach (APPSEC-05, improvement audit 2026-09-22).

**The rule:** a session value's type id must name a class on `SessionTypeAllowList`, matched by
**name** before the class is loaded:

| Entry | Why it is in a session |
| --- | --- |
| `java.util.*`, `java.time.*` — direct members only | collections, dates and durations written by Spring Session, Spring Security and our filters; `java.util.logging` / `java.util.concurrent` are **not** covered |
| the boxed scalars of `java.lang` (`Boolean` … `String`), `java.math.BigDecimal` / `BigInteger`, `java.net.URL` / `URI` — exact names | a final type in an `Object` slot of a container is written with a type id after all: the ID token's `iss` claim (`URL`), numeric claims and the session-created event's timestamps (`Long`), a flashed count |
| `com.nimbusds.jose.shaded.gson.internal.LinkedTreeMap` — exact name | a nested ID-token claim (`realm_access`) as Nimbus decodes it |
| `com.nimbusds.oauth2.sdk.util.OrderedJSONObject` — exact name | a token-response JSON object as the Nimbus OAuth 2.0 SDK parses it, inside the stored authorized client (added 2026-09-23: under `enforce` its refusal dropped `AUTHORIZED_CLIENTS` and looped every E2E login) |
| `org.springframework.security.*` | security context, OAuth2 login and authorized-client state, CSRF token, saved request (the Security Jackson modules add their own exact types on top) |
| `org.springframework.web.servlet.FlashMap`, `java.util.concurrent.CopyOnWriteArrayList`, `org.springframework.util.LinkedMultiValueMap` — exact names; direct members of `org.springframework.validation` | a redirect's flash attributes, in the `CopyOnWriteArrayList` Spring's `SessionFlashMapManager` stores them in (added 2026-09-26); `validation.beanvalidation` and the rest of `java.util.concurrent` are **not** covered |
| `SessionTypeAllowList.SESSION_BOUND_TYPES` — exact names, 21 on 2026-10-04 | the application's own forms and DTOs flashed across a redirect, with their nested types and enums; derived from the code by `SessionBoundTypeClosureTest` (REQ-FE-027). Until 2026-10-04 the prefix `de.greluc.krt.profit.basetool.frontend.model.` admitted every class of that package (325); no application class is admitted by a prefix any more (D-10) |
| `CONTAINER_WRITTEN_FINAL_SESSION_TYPES` | Tomcat's WebSocket binding listener (REQ-SEC-049) |

A new session attribute of a type outside the list is a change to this table, in the same PR — and
for an application type, an entry in `SESSION_BOUND_TYPES` in the same PR.
`SessionBoundTypeClosureTest` derives every session-bound type from the compiled code and fails the
build when the derived application types and `SESSION_BOUND_TYPES` differ in either direction (a
missing entry or a stale one), and `SessionTypeAllowListBreadthTest` refuses any prefix other than
`org.springframework.security.` and any `SESSION_BOUND_TYPES` entry that is not one plain frontend
class name (REQ-FE-027).

**What a refused value costs a session written by an older release.** The narrowing ships in its
own release, before any frontend class moves (D-10). A session written by the release before it can
hold only types that release's code stores, and the list is derived from that same code, so no
stored value is newly refused by the switch. Were one refused anyway, it would take the same path as
every refusal under `enforce`: `FaultTolerantSessionSerializer` turns that one attribute into an
`UnreadableSessionValue`, `SessionAttributeDiagnosticMapper` logs and drops it, the session repair
removes it on the same request (REQ-SEC-050), and it is counted on
`basetool_session_type_refused_total{mode="enforce"}` and
`basetool_session_value_dropped_total{cause="InvalidTypeIdException"}`. The login is not touched:
the security context and the authorized clients are Spring Security and JDK types, which the list
still admits; the member loses at most the flash attributes of one redirect (a toast or a
re-shown form).

> [!warning] Corrected 2026-09-23 — the first list refused every signed-in member under `enforce`
> The list as merged (PR #2018) had no `java.lang`, `java.math` or `java.net` entry and not the
> Nimbus map, on the belief that final types never carry a type id. Inside a container's
> `Object` slot they do. A real login's ID token carries `iss` as `java.net.URL`, so `enforce` would
> have made the security context unreadable for every member, and the session-created event's
> `Long` timestamps unreadable for the active-sessions gauge. Production ran `report` and was never
> exposed; the E2E stack, which runs `enforce`, was. The parity sample now takes its ID token from
> the real Nimbus decoder and Spring's OIDC claim conversion rather than a hand-built map, which is
> how the gap was missed.

> [!warning] Corrected 2026-09-26 — flash attributes were dropped under `enforce`
> Spring's `SessionFlashMapManager` keeps the flash maps in a `java.util.concurrent.CopyOnWriteArrayList`,
> which the `java.util` entry does not cover. Production, on `enforce` since 2026-09-25, refused it
> and dropped every redirect's flash attributes (toasts, re-shown forms). The parity sample held
> them in an `ArrayList`; it now lets `SessionFlashMapManager` write them itself.

**Three modes**, `app.session.type-allow-list` / `APP_SESSION_TYPE_ALLOW_LIST`:

- `off` — the permissive validator of before, byte for byte; the escape hatch.
- `report` (opt-in) — every value is read exactly as before; a class
  outside the list is counted on `basetool_session_type_refused_total{mode="report"}` and named once
  in a `WARN`.
- `enforce` (**default**) — a class outside the list is refused; `FaultTolerantSessionSerializer` drops that one
  attribute (REQ-SEC-049/050 — it is repaired on the same request), the member keeps the rest of the
  session. Production is switched to it by the owner once the report counter has stayed at zero
  ([`deployment.md` → *Session type allow-list*](../deployment.md#session-type-allow-list-report-then-enforce));
  it runs `enforce` since 2026-09-25 (see the last acceptance item).

The mode governs **reading** only: what is written is identical in all three, so a mode switch
touches no stored session and needs no migration.

**Acceptance**

- [ ] Every value a production session holds — the OIDC security context with an ID token decoded by
  the real Nimbus decoder and Spring's claim conversion, the session-created event payload, the
  authorized client
  with both tokens, the pre-login authorization request, the CSRF token, the saved request, the flash
  maps, our filters' attributes, Tomcat's listener — reads back under `enforce` byte-identically to
  the permissive validator.
- [ ] A gadget-shaped class outside the list is refused under `enforce` **before** it is
  instantiated, dropped as an unreadable attribute and counted on both counters.
- [ ] Under `report` that same value is read and reported; under `off` it is read and not reported.
- [ ] A subpackage of an allowed JDK or Spring package is not allowed by the parent entry.
- [x] A class of a model package that is not on `SESSION_BOUND_TYPES` (`InventoryBookOutForm`, in
  `frontend.model.form` until 2026-10-10 and `frontend.inventory.model` since, REQ-FE-032) is
  refused under `enforce`, dropped and counted exactly like any other outsider, while a listed form
  reads back (`SessionTypeAllowListTest#aModelPackageClassOffTheExactList_isRefusedDroppedAndCountedLikeAnyOutsider`,
  2026-10-04).
- [x] A missing or mistyped mode falls back to `enforce`, never to a failed startup or a weaker
  check; `application.yml`, the `@Value` default, `docker-compose.yml` and the Quadlet env template
  all default to it (`SessionTypeAllowListTest#theShippedDefaultIsEnforce`).
- [ ] The E2E stack runs with `enforce`, so every login, refresh, flash redirect and live-sync
  handshake in the suite is a session read under the strictest mode.
- [x] Production runs `enforce`. _(2026-09-25, 17:58 UTC, owner-approved: `APP_SESSION_TYPE_ALLOW_LIST=enforce`
  appended to `basetool.env`, only `frontend.env` changed, the frontend logged `Session type allow-list mode:
  ENFORCE` and no refusal. The owner switched after about five hours of `report` with zero
  refusals since 1.11.0 went live at 12:40 UTC — not the week the runbook asks for; the watch for
  what those days would have shown is `SessionTypeOutsideAllowList` and `SessionValueDropsSustained`.
  [`deployment.md` → *Session type allow-list*](../deployment.md#session-type-allow-list-report-then-enforce).)_

**Enforced by:** `SessionTypeAllowListTest` (parity over a realistic session, gadget refusal before
construction, report/off reading, package boundaries, metrics, mode parsing) ·
`SessionBoundTypeClosureTest`, `SessionTypeAllowListBreadthTest` (REQ-FE-027) ·
`SessionSerializerRoundTripTest`, `RedisSessionImportFlashRoundTripTest`,
`FaultTolerantSessionSerializerTest`, `HalfWrittenSessionHashIntegrationTest`,
`SessionAttributeRepairIntegrationTest` (all built on the enforcing mapper) · the E2E suite
(`docker-compose.e2e.yml` sets `enforce`) · `monitoring/prometheus/tests/session_type_allow_list_alert_test.yml`
· **Code:** `SessionTypeAllowList`, `RedisSessionConfig#springSessionDefaultRedisSerializer` ·
**Monitoring:** `SessionTypeOutsideAllowList`, `basetool_session_type_refused_total{mode}`
([`observability.md`](observability.md)) · **ADR:** [ADR-0206](../adr/0206-a-session-value-may-name-only-an-allow-listed-class.md) · **Related:** REQ-SEC-049,
REQ-SEC-050, REQ-SEC-063

### REQ-SEC-051 — A relayed request parameter is bound to the backend's own type

The frontend is a proxy: a page or proxy controller binds a request parameter, drops it into a
`UriComponentsBuilder` or a URI template, and hands the result to `WebClient`. A relayed value that
carries URI syntax — `&`, `=`, `#`, `?`, `/` — can reshape the backend request even where it cannot
redirect it to another host, because the path prefix is always a literal `/api/v1/…`.

**The rule:** a request parameter the frontend relays into a backend URI is bound to the type the
backend's own controller declares for it. Where no type expresses the constraint, the value is
narrowed against the allowlist the page itself renders, before it is relayed.

|                      Relayed value                      |                    Bound as                    |                                                        Mirrors                                                         |
|---------------------------------------------------------|------------------------------------------------|------------------------------------------------------------------------------------------------------------------------|
| `from`, `to`, `before`                                  | `Instant` + `@DateTimeFormat(iso = DATE_TIME)` | `AuditAdminController`, `BankAccountController`, `OrgUnitBankController`                                               |
| `userSub`, `actorUserId`, `userId`                      | `UUID`                                         | `AdminPersonalInventoryController`, `AdminPersonalBlueprintController`, `UserProfileController`, `UserController` |
| `eventType`, `clientId`, `source`, the board `sort` key | narrowed to the rendered option list           | the page's own `<select>`                                                                                              |
| a Spring sort specification                             | `RelayParams.sortSpecOrNull`, relayed as a `{sort}` URI-template variable (the personal inventory listing did `URLEncoder.encode` first, so the comma went out as `%252C`) | REQ-API-005's backend field whitelist |
| free text (`q`, the list pages' `search`)               | a `WebClient` URI-template variable            | REQ-FE-016                                                                                                             |
| the mission / operation list period (`start`, `end`)    | `Instant` + `@DateTimeFormat(iso = DATE_TIME)` | `MissionController#searchMissions`, `OperationController`                                                              |
| an announcement id                                      | `UUID`                                         | `AnnouncementReadController#updateReadAnnouncement`                                                                    |
| a bank role bucket (`roleCode`), a default-blueprint id | `RelayParams.constantNameOrNull` (enum-literal shape, else `400`), `UUID` | `BankApprovalLimitService` role buckets, `AdminDefaultBlueprintController` |
| the mission list `status`                               | narrowed to `PLANNED`/`ACTIVE`/`COMPLETED`/`CANCELLED` | the backend's mission status vocabulary                                                                          |
| a star-system name (`starSystemNames`)                  | a `WebClient` URI-template variable            | REQ-UI-014's materials-matrix relay                                                                                    |

Free text is the one relayed value that may legitimately contain arbitrary characters, so it is
escaped exactly once across the hop rather than narrowed. Everything else has a shape, and the
backend signature is where that shape is already written down.

A value drawn from an *external* catalogue is treated the same way: a star-system name comes from
UEX, not from a vocabulary either controller declares, and it may legitimately carry spaces. The
frontend relays it as a URI-template variable exactly as `MaterialsPageController` already does on
the materials matrix (REQ-UI-014) rather than narrowing it against a catalogue snapshot the page
would have to re-fetch to validate against.

Where the value selects something on a page, an unparseable one degrades — no member selected, no
filter applied — the way an unknown tab already falls back to the default tab. Where it addresses a
proxy seam, it is a `400` from Spring's type conversion, handled by `GlobalExceptionHandler`.

> [!warning] Only `UriComponentsBuilder#toUriString()` encodes — `build()` and
> `buildAndExpand(...)` do not
> `UriComponentsBuilder#toUriString()` is `build().encode().toUriString()` and **does** encode its
> query values. Every other route to a string goes through raw `UriComponents`:
> `UriComponentsBuilder#build()` and `#buildAndExpand(...)` both return `UriComponents` in the RAW
> encode state, and `UriComponents#toUriString()` emits raw components verbatim. All three
> spellings differ by one call and by whether the value is encoded at all.
>
> A non-encoding spelling has shipped here under a comment asserting the encoding one:
> `MaterialProxyController#getProfitCalculation` used `build().toUriString()` (fixed 2026-09-04,
> CodeQL alert 877; ADR-0158). Do not read an encoding claim in a comment as evidence that
> encoding happens — read the call.

**Acceptance**

- [ ] Every request parameter the frontend relays into a backend URI is bound to the backend's
  declared type, or narrowed against a rendered allowlist, or is the free-text term.
- [ ] A period or member id carrying URI syntax is rejected at the frontend seam, with no backend
  call made.
- [ ] An unknown vocabulary filter is dropped rather than relayed, and the page reports it as no
  filter rather than echoing the crafted value.
- [ ] A source tab is canonicalized once, so the redirect and the relayed query cannot disagree
  about which catalogue was meant.
- [ ] No relayed identifier is `URLEncoder`-form-encoded into a path segment.
- [ ] No relayed value reaches `WebClient` through `UriComponents#toUriString()` in the raw encode
  state; a catalogue name carrying `&` or `=` opens no second query parameter on the backend call.
- [ ] The audit tab list has exactly one definition in the frontend, so the page and its
  export/purge proxy cannot disagree about which tabs exist.
- [x] Every `BackendApiClient` write verb (`post`, `put`, `patch`, `delete`, with or without a
  body) has a URI-template twin that encodes each variable, and every write call passes its runtime
  values through it; the only reviewed concatenation is the UEX override's entity kind, narrowed to
  its allow-list first (`WriteUriTemplateTest`, 2026-10-04).
- [x] `WriteUriTemplateTest` accepts a `postWithin(…)` call that passes an identifier as a URI
  template variable and reports one that concatenates the identifier into the path.
- [x] Every `BackendApiClient` read (`get`, with a `Class` or a `ParameterizedTypeReference`
  response) and every `execute(…)` request passes its runtime values as URI-template variables,
  with no reviewed exception; a value with reserved characters keeps its
  `UriComponentsBuilder.queryParam` encoding with only the path variable left in the template
  (`ReadUriTemplateTest`, plan F3, 2026-10-05).
- [ ] The mission and operation list pages relay `search`, `start` and `end` as `WebClient`
  URI-template variables, never concatenated into the URI: a search carrying `&`, `#`, `+`, `{…}` or
  `%` reaches the backend as one decoded `query`, and a period reaches it decoded exactly once so it
  parses as an `Instant`. (FE-SEC-01, 2026-09-22: the mission list concatenated all four filters —
  `&` opened a second backend parameter, `#` cut the query, `{x}` threw — and the operation list
  URL-encoded its dates into the template, so the WebClient encoded them twice and the operation
  date filter never worked.)

**Enforced by:** `RelayParamsTest` (the checks, hostile inputs included) · `RelayParamBindingMvcTest`
(the four proxy seams answer 400 on a period carrying URI syntax; the admin page degrades without
calling the backend) · `AdminSyncReportsPageControllerTest` (canonicalization, and a crafted tab
appending no second query parameter) · `AdminAuditLogPageControllerTest` (per-tab event-type and
client-id narrowing; the canonical period/actor relay) · `AuditReportProxyControllerTest` (the tab
allowlist, `MARKET` included) · `MaterialProxyControllerTest` (a star-system name carrying
`&`/`=` leaves the controller as a URI variable, opening no second query parameter) ·
**Code:** `RelayParams`, `AuditDomains`, `AuditReportProxyController`,
`BankReportProxyController`, `OrgUnitBankProxyController`,
`AdminAuditLogPageController`, `AdminPersonalInventoryPageController`,
`AdminPersonalBlueprintsPageController`, `AdminSyncReportsPageController`,
`MaterialboersePageController`, `MissionPageController#listMissions`,
`OperationPageController#listOperations` · **Enforced also by:** `ListSearchRelayParamsTest` (exact
template + variables, and the query a `MockWebServer` backend actually receives) ·
`WriteUriTemplateTest`, `ReadUriTemplateTest` (no verb concatenates a runtime value) · **ADR:**
[ADR-0158](../adr/0158-a-relayed-request-parameter-is-bound-to-the-backends-own-type.md)

**The active-OrgUnit switcher redirects only on-site (FE-SEC-02, 2026-09-22).** `POST
/me/active-org-unit` returns to the page it was posted from via the form's `_referer` field, which
went into a `RedirectView` unchecked: a crafted form could send a signed-in member from the app to any
site. `MeFrontendController.safeRedirectTarget` now honours `_referer` only as a path with exactly one
leading `/` — no scheme, no `//host`, no `/\host` (browsers read that backslash as a slash), no
control character — and falls back to `/` otherwise. `orgUnitId` is bound as a `UUID`, so a malformed
one is a `400` instead of the `500` an unguarded `UUID.fromString` produced. **Enforced by:**
`MeFrontendControllerTest`.

### REQ-SEC-052 — No anonymous surface beyond the landing page and the enumerated infrastructure paths

> [!note] Amended 2026-11-12 (ADR-0269) — the body counts one anonymous read
> The backend table loses its `GET /api/v1/app/version-policy` row, removed with the app floor
> (REQ-API-020, superseded). The `HEAD` paragraph and the acceptance lines count what remains: one
> anonymous read, three `permitAll()` methods and one operation with `security: []`; the ArchUnit
> rule appears under its current name.

> [!note] Amended 2026-10-17 (#2673) — the backend's half is one `/api/v1` read
> `GET /api/v1/app/version-policy` is gone with the app floor (REQ-API-020, superseded), so the
> backend's anonymous `/api/v1` surface is `GET /api/v1/terms/document` alone, beside
> `/actuator/health(/**)`, `/internal/**` and `/error`. The full table is in REQ-SEC-037;
> `AnonymousSurfaceSweepTest`, `OpenApiAnonymousOperationsTest` and
> `OpenApiDocumentAssertions.ANONYMOUS` pin it.


The public surface is a **list**, not a policy. Everything on it is here because somebody argued for
it and the argument is written down; everything else requires authentication at the URL layer **and**
a method gate.

**Frontend** — the only `permitAll()` matchers:

|                                      Path                                       |                                                                                                                                                       Why it stays public                                                                                                                                                       |
|---------------------------------------------------------------------------------|---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `/`                                                                             | The landing page. Product name, one paragraph, the two login entries, the legal links, the Fan Kit band. **No backend call, no data, no session.**                                                                                                                                                                              |
| `/impressum`, `/privacy`, `/terms`                                              | Legal obligation: Impressumspflicht, DSGVO information duties, terms readable before agreeing.                                                                                                                                                                                                                                  |
| `/licenses`                                                                     | The third-party licence notice (REQ-UI-021, ADR-0197): owed to whoever receives the software, and the landing page already serves the bundled font to a visitor with no session. No backend call, no data. |
| `/error`, `/error/**`                                                           | Error pages carry no data, and an error view that needs a session cannot render the outage that broke it. Only the container's error dispatch reaches them; `BotProtectionFilter` refuses a direct request with an empty `404` (REQ-SEC-008).                                                                                    |
| the asset trees, `/favicon.ico`, `/robots.txt`, `/sm/**`, `/**/*.map`           | Assets. The three mechanical entries keep the OAuth2 saved-request replay off a 404 (REQ-SEC-025, ADR-0088).                                                                                                                                                                                                                    |
| `/manifest.webmanifest`                                                         | The web app manifest, read by a browser on the landing page before any login (REQ-UI-020, ADR-0164). Three localised strings, two colours and the path of an already-public icon; behind the catch-all it would answer `302` into OAuth and installs would name the app after the login page.                                   |
| `/actuator/health`, `/actuator/health/**`                                       | The container health check (the image's `HEALTHCHECK`, rendered into the Quadlet `HealthCmd` in prod); in prod Actuator lives on the internal management port (ADR-0090).                                                                                                                                                     |
| `/oauth2/authorization/keycloak`, `/login/oauth2/code/keycloak`, `POST /logout` | Spring Security's own login and logout endpoints — filters, not matrix entries.                                                                                                                                                                                                                                                 |

`/licenses` is a `LEGAL_PAGES` entry of `PublicPaths`, like the other legal pages, so neither
session gate redirects a member away from it.

> [!note] `/auth/**` is on this origin and is **not** in the table above — it never reaches Spring
> Since [ADR-0166](../adr/0166-identity-moves-onto-the-app-origin.md) Keycloak answers at `/auth` on
> the web host, so that the installed web app's sign-in stays inside its manifest `scope`
> (`REQ-UI-020`). The edge routes the prefix to the Keycloak container before the frontend sees it,
> so there is no `permitAll` entry to add and no session gate to exempt — the requests are not this
> application's at all. Two properties travel with the move and are worth stating where the public
> surface is enumerated:
>
> - **The admin console did not become public.** It moved from `keycloak.profit-base.online/admin`
>   to `/auth/admin` and kept the same bridge-gateway allow-list with its closing `deny all`, which
>   the nightly external deny probe asserts from a GitHub runner — the only vantage point that can,
>   since an internal probe shares the network position the rule tests. The `master` realm, whose
>   only client is the console, sits behind the same list (`include/admin-allow.conf`, ADR-0424): its
>   admin login form and token endpoint are not an internet-facing password check.
> - **Keycloak now receives this application's session cookie** (`SESSION`, renamed
>   `__Host-SESSION` on 2026-09-22 — REQ-SEC-025), because a cookie scoped to `/` is
>   sent to every path on the origin. Recorded rather than mitigated: Keycloak already holds every
>   member's credentials and mints their tokens, so an identifier it ignores adds nothing to what a
>   compromised Keycloak could already do, and filtering a `Cookie` header in nginx would put a
>   fragile hand-written rule in front of the login path for no reduction in blast radius.
>
> [!important] `permitAll` is only half of "public" — the session gates are the other half
> `permitAll` decides **authorisation**. It does not stop a filter further down the chain from
> redirecting an *authenticated* caller away from the path, and two do: `SessionGateFilter`
> sends a member a session gate holds to the gate's page, and `BackendRoleSyncFilter` sends an unapproved
> one to the waiting page and reconciles roles against the backend on the way.
>
> For a **page** that is correct. For a **document** — one an external verifier or a browser fetches
> on its own schedule — it turns the document into a login page. The Android App Links descriptor
> (REQ-SEC-038, superseded) shipped exactly that way: `permitAll` here, exempt in neither gate, so a
> signed-in member was answered with the consent page and each hit paid a `/api/v1/users/me` round
> trip.
>
> The exemption therefore lives in **one** place, `frontend/kernel/security/PublicPaths`, which both gates
> read: `isStaticAsset` (the asset trees, the favicon, `/sm/`, `*.map`), `isPublicDocument`
> (`/robots.txt`, `/manifest.webmanifest`), `isAuthInfrastructure`
> (login, logout, OAuth, error, actuator), `isLegalPage` (`/impressum`, `/privacy`, `/terms` — the
> pages a gate may never hold a member away from, REQ-SEC-028) and `isClientErrorBeacon`
> (`/internal/client-error`, so a page a gate holds a member on still reports its script errors,
> REQ-OBS-001). **A new public document goes in both this table and `isPublicDocument`.** Pinned by
> `PublicPathsTest` plus a case in each gate's own test.
>
> The beacon is not `permitAll`: it stays authenticated and CSRF-protected, reads nothing and calls
> no backend, and writes one counter with bounded labels and one `DEBUG` line. Exempting it from both
> gates lets an unapproved account reach it too; that costs nothing a member could not already do,
> and the waiting page's own script errors become visible with it.
>
> **Both halves match the same way, so both accept the same spellings.** Spring Security matches
> `permitAll` with a `PathPatternRequestMatcher`, which decides on the percent-**decoded**
> segment. `PublicPaths` compared the raw `getRequestURI()`, so `/robot%73.txt`
> was `permitAll` here and exempt in neither gate — admitted by the URL layer, then redirected by
> the one below it. Fail-closed, so a consistency defect rather than a hole, but the same defect
> as the drifted copies above, one layer down. Every predicate in `PublicPaths` matches a parsed
> `PathPattern` now: **Spring Security is the reference and `PublicPaths` follows it.**
>
> Decoding widens the *spellings*, never the set of exempt *resources* — nothing becomes exempt
> that this table does not already list. Decoding the whole string instead would have been
> fail-**open**: `/css%2f../missions` decodes to `/css/../missions` and passes a
> `startsWith("/css/")` that Spring Security's own `/css/**` refuses, because a decoded `%2F`
> stays inside its segment. Matching per segment cannot make that mistake. `PublicPathsTest` pins
> `%73`, `%2E`, `%2e%2e`, `%252e` and `%2f`; the default `StrictHttpFirewall` refuses all but the
> first of those with a `400` before any of it is reached. Same defect, same fix and same
> reasoning as the backend's `SessionGateAccessFilter`, `PendingApprovalAccessFilter` and
> `RequestBodySizeLimitFilter`.

**Backend** — the only `permitAll()` matchers on the main chain:

|                   Path                    |                                                                                                                             Why it stays                                                                                                                              |
|-------------------------------------------|-----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `GET /api/v1/terms/document`              | The Terms-of-Use wording (ADR-0138 / REQ-SEC-028). A document everyone must read before agreeing to anything cannot require having agreed, and the same text is already on the public `/terms` page.                                                                  |
| `/internal/**`                            | The Keycloak SPI's account-existence precheck (REQ-SEC-022) — machine-to-machine behind a constant-time shared-secret header, `401` without it. Keycloak sits outside the resource server's trust boundary and carries no JWT to gate on. Not an anonymous data path. |
| `/actuator/health`, `/actuator/health/**` | The container health check on the local stacks; in prod Actuator lives on the internal management port (ADR-0134).                                                                                                                                                    |
| `/error`                                  | Spring's error dispatch.                                                                                                                                                                                                                                              |

**The anonymous read is `GET`-scoped**, so a `HEAD` on it falls to the authenticated
catch-all and answers `401`. That is deliberate and it is the REQ-SEC-032 lesson: Spring Security
compares the verb with `String.equals`, so a method-scoped tightening placed above an all-verb
`permitAll` grants every verb it does not claim — which is how a `HEAD` once ran the material price
query anonymously and returned its `Content-Length`.

The OpenAPI document is **not** on either list. It enumerates every path, parameter and DTO field
the API has — the most efficient description of the attack surface the project can produce — and
being a 404 in prod is a deployment property, not an access rule. It requires `ROLE_ADMIN` under
**both** spellings springdoc registers: `/v3/api-docs*` and `/v3/api-docs/**`. The second pattern
alone, which is what stood here, does not cover `/v3/api-docs.yaml` — `**` spans whole segments — so
that spelling fell through to the catch-all and was merely authenticated, on a path that carries the
whole surface. Corrected 2026-09-06; the sweep excluded it too, by prefix, and now excludes nothing
of the kind.

**Ingest** — the gateway's chain `permitAll`s only `/actuator/health(/**)` and the exchange's two
anonymous documents (`GET /exchange/v1/openapi.json`, `GET /exchange/v1/schemas/*`, REQ-XCH-011);
it has no springdoc document since 2026-09-28, and in prod Actuator lives on the internal management
port `11272` (ADR-0090). Its
exchange routes require a DPoP-bound token and the exchange gates (REQ-XCH-006…-008); the
extractor's `/v1/**` endpoints were removed on 2026-09-28 (#2092 step 9).

The prod-only **management-port chain** (`ManagementPortSecurityConfig`,
`@ConditionalOnProperty("management.server.port")`, port `11271`) owns `/actuator/health(/**)`,
`/actuator/prometheus` and `/actuator/info` **on the internal connector only** (ADR-0134): health is
`permitAll`, the other two require the scrape identity over basic auth and are denied while it is
not configured (ADR-0265, REQ-OBS-005). It is listed here so this requirement is exhaustive, not
because it is anonymous access in the brief's sense.

**Acceptance**

- [x] Every mapping the dispatcher knows refuses a caller with no token, except the four paths above
  — asserted by enumerating `RequestMappingHandlerMapping`, not by listing paths somebody thought of.
- [x] Every `GET` is additionally issued as `HEAD`, and the `GET`-scoped anonymous read answers `401`
  to it.
- [x] Exactly three methods declare `@PreAuthorize("permitAll()")` — the anonymous read, the SPI
  precheck and `BasetoolErrorController#handleError` (added 2026-09-07, when the rule learned to see
  `@RequestMapping`); a fourth fails the build.
- [x] Exactly one OpenAPI operation declares `security: []`, and no operation references a security
  scheme the document does not define.
- [x] The landing page mints no session and makes no backend call: `getSession(false) == null`, no
  `__Host-SESSION` (formerly `SESSION`) cookie, `verifyNoInteractions(backendApiClient)`.
- [x] A read endpoint without a method- or class-level `@PreAuthorize` fails the build, like a write.

`AnonymousSurfaceE2eTest` checks the first anonymous deep-link redirect with the browser context's
HTTP client. The browser uses the shared session cookie and must reach the saved deep link after
interactive login.

**Enforced by:** `AnonymousSurfaceSweepTest` (three passes over every mapping, plus `HEAD`) ·
`AnonymousSurfaceSweepMvcTest` (the frontend, navigation and background shapes) ·
`EndpointEnumerationTest` (the enumeration both sweeps ask the dispatcher with, shared since #1804 —
a defect there would turn both guards green at once, so it is tested on its own rather than only
through them) ·
`ArchitectureTest#permitAllIsDeclaredOnlyOnThePublicEndpoints`,
`#readEndpointsMustDeclareAnAuthorisationAnnotation` · `OpenApiAnonymousOperationsTest` ·
`RouteGateSnapshotTest` (the frontend: every handler carries a gate except the nine public ones,
REQ-FE-025) ·
`HomeControllerMvcTest#anonymousRootRendersTheLandingPageWithoutDataOrSession` ·
`SecurityConfigStaticAssetPermitAllTest` · `ManagementPortIsolationTest` ·
the nightly `edge-deny-probe.yml` (the same statuses from outside the host) · **Code:** `backend/…/app/api/SecurityConfig`, `frontend/…/kernel/security/SecurityConfig`,
`frontend/…/dashboard/web/HomeController`, `frontend/…/kernel/layout/SafeCsrfAdvice`,
`templates/dashboard/landing.html` · **ADR:**
[ADR-0159](../adr/0159-the-basetool-has-no-anonymous-or-guest-surface.md)

---

### REQ-SEC-053 — Every account is at least a member; a role-less token is refused

> [!note] Amended 2026-11-12 (ADR-0269) — two exempt paths
> The acceptance line counted `GET /api/v1/app/version-policy` among the paths a role-less token
> still reaches; it is removed with the app floor (REQ-API-020, superseded), and the line counts the
> two the rule names.

There is no role below member. The seeded `GUEST` role is gone (`V239`), and with it the state it
represented — an authenticated caller with an **empty authority set**.

**The rule:** an approved account that holds no application role in `user_roles` (REQ-SEC-088) is
refused with `403 NO_ROLE` on every `/api/**` path, before a handler runs. Two paths are exempt, for the same
reasons they are exempt from the pending gate: `/api/v1/users/me/registration-status` (or the
refusal has no way to explain itself), and the anonymous terms read of REQ-SEC-052,
`GET /api/v1/terms/document` (a caller that sends a bearer along must still reach the text it has to
consent to).

**Why a refusal and not an empty set.** An empty authority set passes every `isAuthenticated()`
gate and fails only the ones that name a role, so whether such a caller is admitted depends on which
endpoint they happen to hit — a per-endpoint accident rather than a decision. Until ADR-0159 the
empty set was worse than that: it was mapped onto `GUEST`, which the URL matrix's anonymous families
let through, so "we could not resolve this account's roles" silently meant "give them the guest
surface".

**The refusal lives in `assembleFor(User)`**, not on the JWT path, so both callers
inherit it: the resource-server conversion and `DatabaseActingMemberAuthorities` on the ingest
gateway's acting-member path (ADR-0129), which installs an authentication without inspecting it.
`Roles.NO_ROLE_MARKER` is a marker, never a permission — nothing grants on it, and
`PendingApprovalAccessFilter` is the only reader.

**Approving a registration grants `KRT Member`** (REQ-SEC-088), so every approved account starts as
a member. Two shapes hold a role without `KRT Member`, and `isMemberOrAbove()` stays a safe gate on
the member surface for both:

- **A bootstrap subject's account holds `Admin` alone** (REQ-SEC-088). `Admin` is one of
  `Roles.MEMBER_OR_ABOVE`, so it passes the member gates as every admin does.
- **A departed member who keeps a bank role**: an admin withdrew KRT Member, which is a departure
  (`MemberDepartedEvent`). Neither bank role is in `Roles.MEMBER_OR_ABOVE` nor reaches one through
  the role hierarchy, so the member gates refuse that account; it keeps only what the bank role
  grants. Its memberships stay in place but confer nothing, the explicit Logistiker and
  Einsatzleiter flags included, so no `LOGISTICIAN` or `MISSION_MANAGER` authority sneaks past
  those gates and the scope reaches no unit on the `isAuthenticated()` reads either (REQ-SEC-015,
  REQ-ORG-032). An account left with no role is refused `NO_ROLE`.

**The member-surface role gates sit on the handlers, not only in the URL rules.** The twelve
squadron-wide `InventoryItemController` handlers (the aggregated, material, game-item, `/all`,
mission, grouped and stack-entries reads, `POST /` and the four `bulk-*` writes) carry
`@PreAuthorize(INVENTORY_ACCESS)` — ADMIN, OFFICER, LOGISTICIAN or KRT_MEMBER — and
`HangarController`'s squadron overview and home-location bulk edit carry `@PreAuthorize(HANGAR_ACCESS)`
— `HANGAR_READ`, `HANGAR_WRITE` or `ROLE_ADMIN`. Both repeat the `SecurityConfig` URL rule, which
stays as defence in depth, so a later path move cannot drop the gate silently.
`LiftedRoleGatesTest` evaluates each annotation on its own with the real role hierarchy.
The game-item catalogue read, formerly the thirteenth (`GET /api/v1/inventory/item-catalog`), is `GET /api/v1/game-items`
(`GameItemController`, wave 5 of the API cut): its annotation keeps the four roles for the full bookable set and
lets any login through only for `orderable=true`, the subset the job-order create form read before. No `SecurityConfig` rule
covers the path, so the annotation is the only gate; `GameItemControllerTest` evaluates both branches.

> [!note] Offboarding
> Offboarding is withdrawing KRT Member in the Basetool, or disabling or deleting the account in
> Keycloak (owner decision, 2026-09-07). The local row mirrors Keycloak's presence and `enabled`
> flag — `in_keycloak`, `enabled_in_keycloak` (V230) — because the ingest gateway's acting-member path
> (ADR-0129) installs an authentication with no token to refuse. Its liveness guard reads both; the
> login path refuses an account whose `enabled_in_keycloak` is `false` (REQ-SEC-088), and the
> pickers, recipient lists and job-order scopes count only enabled accounts as active. The
> `basetool_norole_refused_subjects` gauge and `NoRoleBlockSpike` make the role-less population
> visible.

**Acceptance**

- [x] An approved account holding no stored role is refused `403 NO_ROLE` on `/api/v1/users/me`,
  on the JWT path and through `ActingMemberFilter`.
- [x] The two exempt paths still answer such a token.
- [x] A sync run writes no role, so a member keeps every stored role (REQ-SEC-088).
- [x] `V239` leaves no `GUEST` role, no `user_roles` row for it, and logs the affected user ids
  before deleting — identifiers, not identities.
- [x] A `ROLE` notification selector naming a code the catalogue does not know is rejected, so a
  rule cannot address a role that no longer exists.
- [x] The frontend routes the state to the account-status page with its own words, not the waiting
  copy: a role-less member has already been approved, so "wait for an administrator to approve you"
  describes a wait with no end.
  **The lockout signal counts subjects, never requests.** `basetool_norole_refused_subjects` is a
  gauge of the distinct subjects `PendingApprovalAccessFilter` refused with `NO_ROLE` in a rolling
  15-minute window, and `NoRoleBlockSpike` alerts on it with `max()` (per process). The refusal
  *rate* answers a different question and fails in both directions: one member's open tab polling in
  the background sustains it on its own, while the event the alert exists for — a realm-side role
  rename — locks the whole membership out at 03:00, when nobody is making requests, so the rate stays
  near zero until morning. This is the same lesson `basetool_terms_refused_subjects` was built on
  after `TermsConsentRolloutStalled` fired twice overnight on a single looping tab (2026-08-03), and
  the two windows are separate instances because one member can be in both populations.
- [x] That routing takes effect on the request that **discovers** the state, not the one after it.
  The role read is where the frontend first meets a role-less account, and it runs *after* the
  approval gate — so a filter that only caches the verdict serves the discovering request, which
  renders the dashboard with every fragment on it refused `403 NO_ROLE` and defers the copy
  explaining why to the next click.

**Enforced by:** `AnonymousSurfaceSweepTest` (the role-less pass over every mapping) ·
`CustomJwtGrantedAuthoritiesConverterTest` · `PendingApprovalAccessFilterTest` ·
`UserReconciliationServiceTest` · `KeycloakServiceTest` (the composite fold-in and the aborted run) ·
`V239MigrationTest` · `BackendRoleSyncFilterTest` · `NotificationRuleServiceTest` ·
`PendingApprovalPageControllerTest` (the account-status routing and its redirect loop) ·
`BackendApiClientProblemJsonTest` (the refusal is not a backend-call failure) ·
`norole_block_subjects_test.yml` (the alert counts subjects) ·
**Code:** `CustomJwtGrantedAuthoritiesConverter#assembleFor`, `Roles.NO_ROLE_MARKER`,
`PendingApprovalAccessFilter`, `AppMetricNames.NO_ROLE_REFUSED_SUBJECTS`, `UserReconciliationService`,
`KeycloakService#fetchDefaultRoleGrants`,
`NotificationRuleService#validateSelector`, `frontend/…/kernel/security/BackendRoleSyncFilter`,
`V239__drop_guest_role_and_guest_edit_token.sql` · **ADR:**
[ADR-0159](../adr/0159-the-basetool-has-no-anonymous-or-guest-surface.md)

### REQ-SEC-055 — A duplicate account stays consolidatable after it has been approved

A member who already has an account and signs in via Discord lands in the approval queue as a
seemingly-new registration whenever their Discord handle differs from their in-app name — the
collision precheck (`REQ-SEC-022`) is fail-open on purpose. The queue carries the remedy: „Verknüpfen“
(`REQ-SEC-026`) moves the Discord identity onto the existing account and disposes of a registration
that cannot yet own anything.

**Approving the duplicate used to take that remedy away.** The queue serves `PENDING` and `REJECTED`
only — `ACTIVE` is refused with `400` so a small admin queue cannot degrade into a member dump
(ADR-0140) — and `linkRegistrationToExistingAccount` guards on `PENDING` in the service as well, so
the action was gone rather than merely hidden. `decide(...)` refuses every non-`PENDING` row by
design, and `REOPENED` (`REQ-SEC-034`) covers only `REJECTED`. What was left for an admin who noticed
one click too late was an eight-step hand-over across the Keycloak admin console and the member
administration, every step of it a production write. This is the same shape ADR-0140 already closed
once for rejections.

`POST /api/v1/users/{id}/consolidate` (ADMIN) is the remedy, surfaced as an action on **every** row
of the member administration. It is the queue's link plus the belongings move, because an approved
duplicate — unlike a pending one — has been able to accumulate data.

**The path names the account that is dissolved and the body the one that survives**, the opposite way
round from `POST /admin/registrations/{id}/merge`. Deliberate: the admin acts on the duplicate's row
in the member list, so the URL names the row they clicked.

It composes rather than reimplements. `UserAccountMergeService#merge` (`REQ-SEC-046`) decides which
rows follow the member and which stay with the act, and refuses two bank ledgers and a settled
operation both accounts have a part in rather than guessing;
`KeycloakService` moves the federated identity and removes the duplicate's realm user;
`UserDeletionService` purges the emptied row. A read-only transaction reserves both account IDs
before preflight. A concurrent consolidation or registration link that shares either account
returns `409` before any Keycloak call. The identity is linked after preflight, and the database
half commits in a separate
transaction, and the duplicate's Keycloak user is deleted last. The reservations also cover
compensation of a link created by a failed attempt.

**The ordering inside the transaction is not free choice.** `app_user.discord_user_id` is UNIQUE
(V172), so the duplicate's row must be gone before the survivor can claim the snowflake: belongings
move, the duplicate is purged, and only then is the survivor stamped. Same reason the `PENDING` path
deletes the throwaway row first and stamps the survivor second.

**Guards refuse rather than guess.** Self-consolidation; the acting admin's own account (the purge
reassigns shared aggregates to „some other admin“, and that fallback must not be reasoning about the
row being removed); a target that is not `ACTIVE`; a target carrying a **different** Discord identity
— the *same* one is the ordinary half-finished case, where someone linked the survivor before
disposing of the duplicate, and is allowed; two bank ledgers or a settled
operation both accounts have a part in (`REQ-SEC-046`); and a stale
optimistic-lock version. Each is a `409`.

**Acceptance**

- [x] An ADMIN can consolidate a duplicate into an existing account from `/members`, choosing the
  survivor through the server-searched `remote-users` picker; the action is on every row, not only on
  rows the sync believes Keycloak no longer holds.
- [x] What the duplicate owns lands on the survivor; what records an act stays where it happened.
- [x] The Discord identity moves onto the survivor in Keycloak and onto its `discord_user_id`; a
  duplicate with no Discord identity consolidates the same way, minus the identity move.
- [x] Both the duplicate's Keycloak user and its `app_user` row are gone afterwards, the Keycloak
  user **last**, and a retry after a database failure completes instead of throwing on a row that is
  no longer there.
- [x] Self / own-account / non-active target / different-identity target / stale version are each
  refused with `409` before anything is written.
- [x] Overlapping consolidations and registration links sharing either account return `409` before
  calling Keycloak.
- [x] A `LINKED` `UserApprovalEvent` is recorded against the survivor, and `merge` records its own
  `USER_MERGED` audit event (`REQ-AUDIT-001`). No PII in either.
- [x] The roster updates in place via `krtFetch`, with no full-page reload (`REQ-FE-001`), and the
  three message bundles carry every new string.

**Enforced by:** `AccountConsolidationServiceTest` (ordering, the retry case, and every guard) ·
`UserDeletionServiceTest` (the waived presence check, and that the admin-facing form still enforces
it) · `UserRegistrationServiceTest` (the `PENDING` path passes the waiver) ·
`MembersPageDiscordColumnRenderTest` (the action on every row + the dialog) · `DtoOpenApiContractTest`
· `MessageBundleConsistencyTest` · **Code:** `AccountConsolidationService`,
`AccountRemovalController#consolidateAccount`, `ConsolidateAccountRequest` (backend + frontend),
`UserDeletionService.KeycloakPresenceCheck`, `MemberManagementController#consolidateMemberAjax`,
`identity/members.html`, `messages*.properties` · **Issues:** #1827, #1828 · **Decision:**
[ADR-0160](../adr/0160-a-duplicate-account-stays-consolidatable-after-approval.md)

### REQ-SEC-056 — The authorities cache TTL is configuration, bounded at both ends

`CustomJwtGrantedAuthoritiesConverter` memoises the assembled authority collection per `(sub,
Keycloak session, azp, claims fingerprint)` — the session is the token's `sid`, falling back to its
`issuedAt` for a token without one (BE-PERF-08), so a token refresh within the same Keycloak session
hits the cache and a TTL above the access-token lifespan pays off. That memoisation is the single control on how much load the authorization path puts
on [`PostgreSQL`](data-persistence.md): the converter runs on **every** authenticated call, and a
**miss** costs a write-capable `syncUser` transaction plus five to eight SELECTs — user load,
`user_roles`, the role permissions, and the membership read.

Measured on production 2026-09-13, at the original hard-coded 30-second window that miss traffic
came to **84.1 million sequential scans** across `role`, `org_unit`, `role_permissions`,
`org_unit_membership`, `app_user` and `user_roles` — tables holding five to sixty rows each — and
was the dominant driver of CFS throttling on `db-backend` (161 s in 29 h, a 229 ms average stall per
event, at 1.6 % of that container's own CPU quota). The ratios identify the source rather than
merely correlating with it: `role`/`user_roles` at **3.6** is the per-realm-role N+1 the Javadoc
described then, `app_user`/`user_roles` at **1.1** is one load per miss, and
`org_unit`/`org_unit_membership` at **2.0** is the cascade walk.

The TTL is therefore configuration — `app.security.authorities-cache.ttl`, reaching the container as
`APP_SECURITY_AUTHORITIES_CACHE_TTL` — defaulting to **`PT5M`**.

It is **bounded at both ends, and the context refuses to start outside them**. Zero or negative
would disable the cache and silently restore the storm. Above `PT15M` widens something else: the TTL
is also **the window in which a removed membership, a changed seat or membership flag, a deactivated
unit, a moved parent unit or a changed permission set of a role stays without effect within one
Keycloak session**. A fresh login always misses, because it opens a new session, so
re-authentication picks up new authorities at once. A role assigned or withdrawn in the Basetool, a
deletion and a departure do not wait for it: each evicts every entry of the member at its commit, so
it bites on the member's next request (REQ-SEC-088). An account removed from Keycloak keeps its stored
roles, so for it the limit is the lifetime of the last access token (300 s). A refreshed token whose
**claims** changed — a
renamed account, a new e-mail address — also misses: every claim except `iat`, `exp`, `nbf` and
`jti` is hashed into the key. An approval does not wait for the TTL either: the pending-approval
verdict (`ROLE_PENDING_APPROVAL`) is **never cached**, so the first request after an admin approves
a registration assembles the member's real authorities — a member who was signed in while pending
reaches the consent page and the dashboard at once, within the same Keycloak session. An approval
once given is not withdrawn: only a pending registration is decided and only a rejected one
reopened. At the default `PT5M` the TTL's window equals the five-minute access-token lifespan that
bounded it before; raising the TTL now really widens it, which is what the `PT15M` ceiling is for.

The cache publishes its hits, misses, evictions and size as `cache_gets_total{cache="jwt-authorities"}`
and siblings, so the Spring-apps dashboard's cache panels and the `CacheHitRatioLow` /
`CacheSizeEvictionsHigh` alerts cover it like every `CacheConfig` cache.

**Acceptance**

- [x] The TTL binds from `app.security.authorities-cache.ttl` and defaults to `PT5M` when unset, in
  every profile.
- [x] A zero, negative or greater-than-`PT15M` value fails the application context at startup rather
  than degrading at run time; `PT15M` exactly is accepted.
- [x] A fresh login misses the cache regardless of the configured TTL, so re-authentication applies
  new authorities immediately.
- [x] A refreshed token of the same session and with unchanged claims is a hit; one with changed
  claims is a miss; a role change of the member evicts their entries and another member's does not;
  two clients (`azp`) of one session never share an entry; a token without `sid` falls back to the
  `issuedAt` key.
- [x] A pending-approval verdict is not cached: after an approval, the next request of the same
  Keycloak session carries the member's real authorities.
- [x] A member's departure (disabled in Keycloak, removed, KRT Member withdrawn) evicts their
  entries like a role change, and a refused deleted or disabled account caches nothing (REQ-SEC-088).
- [x] Hits and misses are published under `cache="jwt-authorities"`.
- [x] The properties class sits in `support`, keeping `ArchitectureTest`'s package-cycle and
  `support`-is-a-leaf invariants green.
- [x] The operator's `BASETOOL_AUTHORITIES_CACHE_TTL` in the host `basetool.env` reaches the container as
  `APP_SECURITY_AUTHORITIES_CACHE_TTL`: `docker-compose.yml`'s backend `environment:` allow-list names
  it, and `scripts/generate-quadlet.py` carries it into `quadlet/env.d/backend.env.tmpl` for the
  production Quadlet unit.

**Enforced by:** `BackendPropertiesValidationTest` (default, both bounds, and the ceiling accepted
exactly) · `CustomJwtGrantedAuthoritiesConverterTest` (the converter builds against the real
properties; the session key, the claims fingerprint, the `azp` split, the `iat` fallback and the
cache meters) · `FirstLoginAuthoritiesIntegrationTest` · `ArchitectureTest` (`leafHelpersMustStayDependencyLeaves`,
`backendPackagesShouldBeFreeOfDependencyCycles`) · **Code:** `AuthoritiesCacheProperties`,
`CustomJwtGrantedAuthoritiesConverter`, `application.yml`, `docker-compose.yml`,
`quadlet/env.d/backend.env.tmpl` · **Decision:**
[ADR-0174](../adr/0174-the-authorities-cache-ttl-is-an-operational-knob.md)

### REQ-SEC-057 — A refused registration is purged once its retention window expires

A registration in `REJECTED` MUST be removed automatically — the `app_user` row, its
`user_approval_event` rows and its Keycloak user — once the rejection is older than a configured
retention window. The window is configuration (`app.registrations.rejected-retention.max-age`,
default `P90D`), the sweep runs daily, and the whole job is disableable
(`app.registrations.rejected-retention.enabled`).

Deciding on an application is the only purpose a rejected registration ever served, and the
rejection fulfils it. What the row holds afterwards is not incidental: an e-mail address, a handle,
a Discord snowflake, a guild nickname, and — in `user_approval_event.reason`, a free-text `TEXT`
column — an admin's written assessment of a natural person who never became a member and has no
account to see it with. Nothing removed any of that. The member list's delete action offers itself
only for a user already gone from Keycloak (`!user.inKeycloak`), and a rejection deliberately leaves
the Keycloak user in place, so a refused registration was unreachable by every deletion affordance
the application had; the only remedy was a manual Keycloak-console deletion followed by a second
click nobody was prompted to make. Retaining it indefinitely also has no basis to rest on once the
decision is made.

**The window is not zero on purpose.** REQ-SEC-034 makes a rejection reversible because approval is
fallible, and purging the row ends that possibility — so the retention period is simultaneously the
period in which an erroneous rejection can still be reopened. Shortening one shortens the other.
Since 2026-09-22 (BE-MOD-03) "not zero" is a startup check: the keys bind through the validated
`RejectedRegistrationRetentionProperties` record, and a `max-age` under **`P1D`** (a `P0D` or
negative value would have purged every rejection on the next run, one decided a minute ago
included) or an `interval` under **`PT1M`** refuses to start the context.

**The purge reuses the account-deletion path** (`UserDeletionService`, REQ-DATA-008) rather than
issuing its own deletes, so it cannot drift from the foreign-key ordering that path owns. `decide`
admits `REJECTED` only from `PENDING`, so such an account never held authorities and owns nothing —
but should one arrive holding data anyway, that service reassigns the shared aggregates instead of
destroying them.

**Ordering is load-bearing.** Per row the database half commits *first* and the Keycloak user is
deleted *last*, the ordering REQ-SEC-026 / [ADR-0111](../adr/0111-admin-mediated-discord-registration-linking.md)
established for the same reason: a rolled-back database half leaves the Keycloak user intact, so the
next run re-reads a whole registration. The reverse order would strand the exact thing this sweep
exists to delete — an `app_user` row whose Keycloak account is already gone. Each row commits in its
own transaction, so one unpurgeable registration cannot roll back the rows already swept.

**No new audit event type.** The purge records `USER_DELETED` through `AuditService` like any other
deletion (REQ-AUDIT-001); running without a security context, the actor resolves to `null` /
`"system"`, which is what distinguishes a retention purge from an admin's. One real-world act keeps
one event type.

**Acceptance**

- [x] A registration rejected longer ago than `max-age` is removed from `app_user`,
  `user_approval_event` and Keycloak by the daily sweep.
- [x] A registration reopened (REQ-SEC-034) between the candidate query and the purge transaction
  survives: the re-read inside the transaction re-asserts `REJECTED` and the cutoff.
- [x] A rejection inside the window is untouched.
- [x] The Keycloak user is deleted only after the database half has committed.
- [x] One failing registration does not abort the run; an unreachable Keycloak does not undo or mask
  the committed local purge.
- [x] The sweep publishes `basetool_scheduled_job_*{task="rejected_registration_retention"}` and is
  covered by `ScheduledJobStale`.
- [x] A `max-age` under `P1D` or an `interval` under `PT1M` refuses to start the context.

**Enforced by:** `RejectedRegistrationRetentionServiceTest`, `RejectedRegistrationRetentionTaskTest`,
`BackendPropertiesValidationTest` (the floor) · **Code:** `RejectedRegistrationRetentionService`,
`RejectedRegistrationRetentionTask`, `RejectedRegistrationRetentionProperties`,
`UserRepository.findRejectedDecidedBefore`, `ScheduledJob`, `application.yml` · **Decision:**
[ADR-0178](../adr/0178-a-refused-registration-is-purged-on-a-retention-window.md)

### REQ-SEC-058 — Art. 15 / Art. 20 data export

Preparing third-party name scrubbing reads only user identifiers and the four supported
`HandleSpellings` name columns through an identity projection. It does not load complete user
entities; the subject's protected spellings and all third-party redaction remain identical.

The aUEC export includes the subject's holder links and related identity history, directly related
money operations and corrections, requester designations and recorded target amendments. A
correction carries its reason (REQ-ORDERS-062) only in the export of the member who recorded it,
scrubbed like other free text; a member the correction concerns does not receive another member's
reason. A corrected payee is associated with their payment. The wrongly selected account can receive its own identity
record without receiving the payment through that link. The [aUEC contract](orders-auec.md) owns
participant-visible history.
The [planned Bank coupling](orders-auec-bank.md) owns later Bank access rules.

Every member MUST be able to export their own data from the application, and an admin MUST be able
to export another account's for a request from somebody who cannot sign in.

**Two formats, not two alternatives.** JSON is the full disclosure and the Art. 20 portable copy.
PDF is the readable answer: master data in full, plus an **inventory naming every section with its
row count and legal basis**, so the document is complete about *what* is held even where it does not
print it. A PDF of several thousand warehouse movements and audit rows serves the right of access
worse than a short document that says exactly what exists and points at the machine-readable file
(decision by @greluc, 2026-09-15).

**Presentation of the download.** Both files are named `Datenexport <account name> <yy-MM-dd>`
(`.pdf` / `.json`): the account name is the subject's effective name, characters a filesystem
refuses are replaced by `_` and the name is capped at 80 characters, and the date is the day of
generation in `Europe/Berlin`. The backend sets the `Content-Disposition`; the frontend proxy
relays it unchanged. The JSON is indented (two spaces, one member per line) so that a person can
read it as it stands; it is the same document as the compact serialisation.

> [!warning] Corrected 2026-09-17 — the PDF printed raw column names to the member
> The four sections the document prints in full render one row per column as a FELD/WERT pair,
> and the FELD cell was the projection's own alias. A member exercising their right of access
> read `discord_guild_nickname`, `user_rank`, `join_date` and `share_blueprints_globally`.
> Every other string in the document comes from the bundle; these twenty-six did not, and no
> `pdf.export.field.*` key existed at all.
>
> In a document answering a legal request a schema identifier is wrong twice over: it is
> untranslated user-visible text, which the i18n rule admits no exception for, and it is not
> intelligible to the person it is addressed to. The keys exist in all three backend bundles
> now, and `DataExportPdfFieldLabelCoverageTest` fails the build when a projection selects a
> column the bundle cannot name — necessary because a missing key resolves to the key
> itself by design, which is exactly how the aliases got through.
>
> **Corrected with it:** both PDF endpoints recorded `rows: -1` in their `PERSONAL_DATA_EXPORTED`
> payload, on a sentinel documented as "when the format does not report one". The count was never
> unavailable — the renderer assembled the very export the JSON path reports `totalRows()` from and
> then discarded it. The caller assembles the export and hands it to the renderer now, so the
> audited count is the count of what was actually served.

> [!note] The sections are declared by the modules (2026-10-11, plan §7.6, P4 slice c)
> Each module that holds member data contributes its sections as a
> `platform.api.PersonalDataExportSection`, a pure declaration without dependencies. A `Section`
> carries its position (the reading order, unique across modules), key, legal basis, rationale,
> the statement, the columns it scrubs (`scrubbing(...)`) and the person-name columns it keeps with
> a reason (`keeping(...)`). `privacy.internal.PersonalDataExportRegistry` collects the beans,
> orders them by position and refuses a duplicate key or position at startup; `DataExportService`
> runs the statements as before, so the JSON and the PDF are unchanged
> (`PersonalDataExportCatalogueTest`, `DataExportEndStateTest`).
> `PersonalDataExportOwnershipTest` holds each section to the module that owns the table its
> `:userId` condition filters, and the coverage tests read the union of the participants, found by
> scanning, so a section a new module declares counts and a column nobody declares fails.

> [!note] What the export costs, and which parts of that were changed (2026-09-17)
> The download now carries **its own response timeout** (`app.http.export-response-timeout`,
> default 120 s, per request). It is the one frontend→backend call expected to take a long time,
> and the shared 5 s bound turned a working export into a read timeout and a 500 for a member
> with years of history. It is deliberately **not** routed through the Resilience4j chain:
> retrying a minute-long export on a timeout multiplies the work that timed out. The admin
> erasure queue also looked each member's handle up per row; it is one query for the page now
> (REQ-DATA-003).
>
> Two further costs were weighed and **left as they are**, with the reasoning beside the code.
> The scrubber reads the whole roster per export rather than a projection of the three name
> columns, because a projection would route it around `HandleSpellings` — the single source
> the export and the erasure share, and the roster is in the hundreds. And the PDF is assembled
> from rows it reduces to counts, because a `COUNT(*)` variant per section would double the
> statement registry, put the PDF's counts on a different query and moment from the JSON's, and
> hand the two export coverage gates statements they do not check.

The `materialClaims` section selects only contributions directly linked by
`claimed_by_user_id`. It includes stored promise and credited amounts, ordered contribution changes
and directly linked receipt facts: receipt identity, credited amount, quantity evidence, creation
instant, verified quality floor and retained original/corrected declarations. The physical total
appears only when fully observed. Exact original supplied quality appears only when explicitly
known, independently of quantity evidence: a declared quality correction can make quality known
while a legacy total and composition remain unknown. A credited lower bound never claims an
observed physical total. Missing older declarations remain missing; corrections retain their
actual before/after quantity scope, quality knowledge and explicit unit attribution.
Receipts are matched by both order and contribution identity. The projection does not read current
private stock, disclose source rows or physical provenance, or infer a person from unit membership,
ownership or recorded names. Explicit order deletion removes its claim rows and their personal
association; independent once-only physical evidence contains no person identifier and is not
exported as a personal performance history. Existing deletion and retention rules remain unchanged.
`DataExportMaterialClaimSectionIntegrationTest` covers active and ended facts, corrections,
independent quality/quantity evidence, foreign-record exclusion and removal of the personal link.

**What the sections cover beyond the core tables.** The account section lists the optional RSI
handle, and as a name spelling it is scrubbed from other members' free text (REQ-SEC-072); the
Lager section lists each row's „gestohlen" marker (REQ-INV-053). The external client exchange
contributes eleven sections: the installations with their labels (`connectedApps`, the label scrubbed
like other free text; a revoked installation is the deny-list entry for its key), the client
revocations (`connectedAppRevocations`), the change sequence (`exchangeChanges`: resource, key,
channel and client of every change to the member's synced data, kept 90 days, ADR-0224), the write
journal (`exchangeJournal`: client, resource, key, action and the entry before and after each
client write, kept 90 days; the states scrubbed like other free text, since a note or a ship name
can name somebody), what an admin's bulk undo left alone for the member (`exchangeBulkUndoSkips`:
run, client, resource, reason and when the run started, kept 90 days), the ship links
(`exchangeShipLinks`: client, the installation's id for the ship, the ship and when it was linked),
the loadout links (`exchangeLoadoutLinks`: the same for a loadout, REQ-LXCH-003), the shares a client
started (`exchangeLoadoutShares`: client and when, without the code, REQ-LXCH-009), the loadouts a
client copied from a share (`exchangeLoadoutTakeOvers`: client, the client's key, the copy and when),
the refinery-order keys (`exchangeRefineryOrderKeys`: client, the client's key, the order and
when the client created it) and the kept org-stock requests (`exchangeKeyedWrites`: client, the
request's key, the hash of its content, its result and when it ran, kept 7 days)
— REQ-XCH-007, -008, -013, -017, -022, -034, -045.

The job-order module adds `jobOrdersCreatedThroughClients`: the aUEC orders the member created
through a connected application (order number, client, creation time), selected by the creating
member reference `job_order.created_by_member_id`. It covers the reference while it exists: the
nightly window run clears it once the order leaves the client set, and an account deletion sets it
to null, after which the order is no longer the member's to export (REQ-OXCH-010,
`DataExportEndStateTest`, `JobOrderWindowRunIntegrationTest`). The client marks on an order's
comment and target history name an application, not a person, and no exchange journal row holds a
job-order write, so the exchange's sections gain nothing for job orders.

**Rows that name the member in a role somebody else gave them** have a section each, so every
column that references a member is either exported or listed with a reason in
`GdprParticipantCoverageTest` (REQ-DATA-021). All are `ART_15`, being assigned by the organisation,
except the market interest, which the member registered:

|            Section            |                          Column                         |                                                           Selected                                                           |
|-------------------------------|---------------------------------------------------------|------------------------------------------------------------------------------------------------------------------------------|
| `realmRoles`                  | `user_roles.user_id`                                    | role code and name                                                                                                           |
| `orgUnitsAsGrandAdmiral`      | `org_unit.grand_admiral_user_id`                        | unit name, shorthand, kind                                                                                                   |
| `missionsAsPartyLead`         | `mission.party_lead_user_id`                            | mission name (scrubbed), status, planned start and end                                                                       |
| `missionUnitResponsibilities` | `mission_unit.responsible_user_id`                      | mission and unit name (both scrubbed), ship type, high-value flag; not the unit's note or ship                               |
| `missionLoadoutChoices` | the loadouts the member chose for own ships in missions (REQ-LOADOUT-050) | mission and loadout name (both scrubbed), ship type, times |
| `marketRequestInterests`      | `material_exchange_request_interest.interested_user_id` | request kind, item or material, when; not the requester (`ART_15_20`)                                                        |
| `bankAccountBookingGrants`    | `bank_account_grant.user_id`                            | account number and name (scrubbed), deposit / withdraw / transfer rights; not who granted them                               |
| `bankApprovalLimits`          | `bank_account_approval_limit.grantee_user_id`           | account number and name (scrubbed), the limit                                                                                |
| `bankRequestsAsCounterparty`  | `bank_booking_request.counterparty_user_id`             | type, amount, status, note and justification (scrubbed); not the requester, the decider, the staff note or the reject reason |

The counterparty requests mirror `bankRequestsRaised` and `bankBookingsAsCounterparty`: the
member's side of the request, with the third party's prose scrubbed and their identity unselected.
The staff note and the reject reason are the bank's internal text about another member's request,
and stay out as they do for `bankRequestsRaised`.

**The member's own acts on another member's or the organisation's records** have a section each
([ADR-0415](../adr/0415-the-export-carries-the-members-own-acts-without-the-other-person.md)).
A column that records the member as the one who decided, booked, approved, appointed, received,
handed over or triggered something relates to the member and is exported. The other member the act
concerns, their name snapshot and their free text are not selected (Art. 15(4)); the member's own
text on the act is selected and scrubbed. All are `ART_15`: the acts are done in a role for the
organisation and describe other people's affairs, so Art. 20 does not reach them.

| Section | Column | Selected | Retention |
|---|---|---|---|
| `registrationDecisionsMade` | `user_approval_event.decided_by_id` | decision and when; not the member registering or the reason | until deletion |
| `erasureRequestsDecided` | `deletion_request.decided_by_id` | status, history erasure asked, when decided; not the requester or the decision note | until deletion |
| `bankBookingsMade` | `bank_transaction.initiated_by` | type, fee, when, amount per account; not the counterparty, its snapshot or the notes | until deletion |
| `bankRequestsDecided` | `bank_booking_request.decided_by` | type, amount, accounts, status, when; not the requester, the notes or the reason | until deletion |
| `bankOwnerApprovalsGiven` | `bank_booking_request.owner_approval_granted_by` | type, amount, account, approval and when; not the requester | until deletion |
| `bankAccountGrantsGiven` | `bank_account_grant.granted_by` | account number, the rights, when; not the grantee | until deletion |
| `purchasingAppointmentsMade` | `purchasing_delegate.appointed_by`, `revoked_by` | when appointed and revoked, which the member did; not the delegate or the terms | until deletion |
| `purchasingPartnersEntered` | `purchasing_partner.created_by` | kind, channel, contact route, status, erased, when; not the partner's name or notes | until deletion |
| `purchasingPausesSet` | `purchasing_setting.paused_by`, `purchasing_unit_pause.paused_by` | scope, unit, reason (scrubbed), when | until deletion |
| `purchasingDeliveriesHandled` | `purchasing_deal_delivery.accepted_by`, `recorded_by` | deal number, amounts, status, coded reason, quality, which the member did | until deletion |
| `purchasingSettlementsRecorded` | `purchasing_deal_settlement.recorded_by` | deal number, money received and paid, remainder, loss and its coded reason | until deletion |
| `supplyDonationsReceived` | `supply_donation.received_by` | when, material or item, quality, amount, unit; not the donor | until deletion |
| `supplyNeedsRaised` | `supply_need.created_by` | unit, entry, quality, amounts, priority, purchase reason (scrubbed), cap, status | until deletion |
| `jobOrderHandoversHandled` | `executing_user_id`, `handing_over_user_id` of both handovers | order number, when, which the member did; not the recipient | until deletion |
| `operationPayoutsMarked` | `operation_payout_status.paid_out_by_user_id` | operation (scrubbed), paid out and when; not the recipient | until deletion |
| `exchangeBulkUndosStarted` | `exchange_bulk_undo_run.requested_by` | client, resource, since, status and the run's counts | 90 days |
| `catalogueImportsStarted` | `p4k_import_job.created_by` | kind, status, file size, options, when; not the file name or the result | 7 days |
| `catalogueImportsApplied` | `p4k_import_run.created_by` | channel, build, patch and tool version, when | permanent |
| `catalogueReviewsResolved` | `p4k_review_case.resolved_by`, `ship_repair_by` | kind, reason, resolution, status, when, which the member did | permanent |
| `catalogueCorrectionsMade` | `p4k_correction.created_by`, `lifted_by` | the corrected value's address and value, the reasons and evidence link with other people's names scrubbed, when, which the member did | permanent |
| `catalogueCorrectionReasonsReplaced` | `p4k_correction_reason_history.replaced_by` | the correction's address, the earlier reasons and link with other people's names scrubbed, when | permanent |
| `patchChangesTriggered` | `patch_change.triggered_by`, `phase_ended_by` | label, kind, dates, options, which the member did | permanent |
| `defaultBlueprintsAdded` | `default_blueprint.created_by` (the id as text) | blueprint name, when | permanent |

The deliveries and settlements count only on another delegate's deal; the member's own deals are in
`purchasingDealDeliveries` and `purchasingDealSettlements`. "Until deletion" (`UNLINKED_ON_DELETION`)
keeps the record and ends its link to the member with the account, as the deletion nulls every one
of these columns; "permanent" (`ADMIN_ACT_PERMANENT`) keeps the act as evidence, after the
deletion with the internal id only, which the name retention replaces three years after the act
(REQ-DATA-047).

**Every column of the member's tables and every table hanging off them has a decision**
([ADR-0412](../adr/0412-the-data-export-decides-every-column-of-the-members-tables.md),
`PersonalDataExportColumnCoverageTest`). A member table is a table a section filters by `:userId`
— a text column through `CAST(:userId AS VARCHAR)` — except the role-holder aggregates `org_unit`,
`mission` and `job_order` and the records on which an own-acts section names the member as the
actor, plus every table that holds a foreign key to a member table and that a section reads. Each column of a member table is read by a section, as PostgreSQL resolves the
statement, or listed in `COLUMNS_NOT_EXPORTED` with its reason; each child table of a member table
is read or listed in `CHILD_TABLES_NOT_EXPORTED`. Row ids and lock counters need no entry, and the
children of `app_user` are decided by REQ-DATA-021. An exclusion names another person who acted on
the row, a name typed for somebody without an account, free text another person wrote or an
internal link.

Beyond the sections above, the export therefore carries:

| Section | Rows | Selected |
|---|---|---|
| `hangarLoaners` | the member's loaners (REQ-HANGAR-034), which `hangar` leaves out | loaner type, location, fitted mark, unit, the member's own ship types that grant it under the applied loaner matrix, when added and last changed |
| `hangarLoanerHideMarks` | the loaner types the member hid (REQ-HANGAR-044), held or not | loaner type, when hidden |
| `loadouts` | the loadouts of the member's ships (REQ-LOADOUT-050) | ship type, the ship's and the loadout's name, Erkul link, paint, the Build it was last equipped with, since when it is active, when created and last changed |
| `loadoutSlots` | the slots the member set in their loadouts (REQ-LOADOUT-050) | loadout, slot, part |
| `shares` | the member's running shares of loadouts and routes (REQ-LOADOUT-050) | kind, code, since when |
| `loadoutNotes` | the member's private notes on slots of their loadouts (REQ-LOADOUT-050) | loadout, slot, note, when written and last changed |
| `loadoutWeaponAssignments` | who fires which weapon mount of the member's loadouts (REQ-LOADOUT-050) | loadout, slot, pilot or own group |
| further loadout sections (specified, not implemented) | REQ-LOADOUT-050 | choices for missions, own reports, reports about the member without reporter and text, a sharing ban |
| `refineryOrderGoods` | ores of the member's refinery orders | ore and yield material, quantities, quality |
| `warehouseReservations` | reservations of the member's warehouse rows | kind, material or item, order number or mission (scrubbed), amount, delivered |
| `missionCrewAssignments` | crew places of the member's participations | mission and unit (scrubbed), ship type, crew functions |
| `missionFinanceEntries` | finance entries of the member's participations | mission (scrubbed), income or expense, amount, note (scrubbed) |
| `operationPayouts` | payout records keyed by the member's id as text | operation (scrubbed), paid out and when, settlement fee rate; not the officer |
| `purchasingDealDeliveries`, `purchasingDealSettlements`, `purchasingDealTranches` | children of the member's deals as delegate | amounts, coded reasons, states, whether the member recorded the row; not the accepting member |
| `bankCustodianPostings` | postings onto the member's custodian registration | booking type, amount, when |
| `blueprintImportNames` | personal import choices owned or submitted by the member | the mapped product, review status, own roles and scrubbed external name and note |
| `materialImportNames` | material aliases whose `created_by` holds the member’s id | the foreign name, mapped material and scrubbed note |

and the existing sections select the hangar's pledge details and origin, the amount of a booking per
account (`postings`), the accounts and approval terms of the member's own booking requests, the
item and unit of a warehouse row, the Kommando group of a membership, the account's state in the
sign-in service, the functions and units of a mission participation and each row's last change.

**Every section is marked with the data subject's right it is exported under**, `right` in the JSON
and the column "DEIN RECHT" of the PDF, so the portable subset is identifiable without re-deriving
it:

|   Marker    |                                          Meaning                                           |
|-------------|--------------------------------------------------------------------------------------------|
| `ART_15`    | the right of access                                                                        |
| `ART_15_20` | access **and** portable under Art. 20 — data the member *provided*, on consent or contract |

**`ART_15_20` follows the two conditions of Art. 20(1)**
([ADR-0414](../adr/0414-the-portability-marker-follows-the-lawful-basis-and-who-provided-the-rows.md)):
- the section's activity rests on consent or a contract (`Activity.isPortable()`: not banking,
  audit or data-subject requests);
- the member provided the rows, either themselves or through their connected application.

`PersonalDataExportRegistry` refuses any other section marked `ART_15_20`. Two cases follow from
the rule:
- **Mixed sections are `ART_15`.** The aUEC money sections hold the member's own rows beside rows
  other members recorded about them, so as a whole they are not data the member provided. The same
  goes for the purchasing appointment and the member's own bank requests, which the bank keeps under
  Art. 6(1)(f).
- **The account is split.** `account` holds what the member provided and is `ART_15_20`.
  `accountStatus` holds what the organisation, Discord or the tool set — rank, join date, approval,
  Discord id and nickname, the sign-in service's state — and is `ART_15`.

All rows of every section are in the machine-readable JSON either way.

**Every section names its processing, and the export carries the Art. 15(1) and (2) information**
([ADR-0413](../adr/0413-every-export-section-names-its-processing-and-the-export-carries-the-art-15-information.md)).
A section declares `processedAs(activity, retention, sources…)`:

- **the activity**, one of the record of processing activities (A1 account, A2 operations, A3
  banking, A4 audit, A5 notifications, A6 terms, A9 data-subject requests, A11 connected
  applications, A12 purchasing), which fixes purpose and lawful basis;
- **the retention rule**, one row of the record's retention table and of section 18 of the privacy
  policy;
- **the sources**: the member, other members, the tool, Discord or a connected application.

`PersonalDataExportRegistry` refuses to start with a section that names none.

`DataExportInformationService` builds the information from the backend bundles, cut to the member:
- only the activities, rules and sources the sections use;
- the recipients of section 18 of the policy, with Discord only for an account linked to Discord.
  The connected-applications entry describes delivery to the connecting member's device. Approved
  capabilities, member consent and access in the tool determine which personal, unit, bank and
  job-order data an application receives. This includes the member's data disclosed to another
  authorised member's application as described in section 13 of the policy;
- the rights of Art. 16 to 18, 20 and 21;
- the competent supervisory authority;
- the statement on Art. 22;
- the third-country transfer, again only for an account linked to Discord;
- the surfaces the export does not cover.

The JSON carries each section's codes (`activity`, `retention`, `sources`) and the `information`
with its texts. The PDF states the information first and lists the sections grouped by activity:
each group shows its purpose and lawful basis, each section its row count, source, retention and
right. A bundle text restates the record and the policy and changes with them.

**Third-party data is excluded by the projections, not scrubbed afterwards.** Each section is a
written statement that lists the columns it returns, and no statement selects another member's id or
handle. A counterparty leak would therefore have to be written into a visible `SELECT` list. Four
places where that is the whole point:

- a **mission participation** returns the requester's own row and the mission it belongs to, and
  nothing about who else was there;
- a **booking** returns the member's side; `initiated_by` — the bank employee — is not selected;
- an **audit row where the member is the target** does not select `actor_handle`, because the acting
  person is somebody else. This is the section where the distinction matters most;
- **neither audit section selects `subject_label`**, in either direction. See the warning below.

> [!warning] `audit_event.subject_label` is not the non-personal label it looks like — 2026-09-16
> REQ-AUDIT-001 describes `subject_label` as a non-personal snapshot, and for most domains it is
> one: a material name, a rank step, an org-unit shorthand. For two domains it is a **person**. The
> job-order trails write `#<displayId> '<handle>'`, where the handle is the order's *contact*
> ("Handle des Ansprechpartners") and is frequently somebody outside the organisation with no
> account at all; and the account-deletion trail writes the member's own effective name. Both
> sections therefore shipped selecting a third party's name, against the acceptance criterion
> below.
>
> **Scrubbing could not have fixed it, and that is the generalisable lesson.** `HandleScrubber` is
> built from the roster, so it recognises registered members only: an external contact is invisible
> to it, and a deleted member has already left the roster it is built from. Adding the sections to
> `FREE_TEXT_SECTIONS` would therefore have produced an export that still carried the name *and*
> reported `thirdPartyHandlesRemoved = false` — telling the Art. 15(4) reviewer there was nothing
> to read through. **Where the scrubber cannot see the name, the column must not be selected.**

**Free text is the one place scrubbing is unavoidable**, and it is handled separately. A note the
member wrote is *their* data and belongs in the export, and it may name somebody else mid-sentence
where no `SELECT` list can reach. Other columns are scrubbed for the mirror-image reason — they
carry a **name somebody gave a thing**, which can be a person's, such as a ship (`ship.name`), a
mission (`mission.name`), a mission unit (`mission_unit.name`), an operation (`operation.name`), a
Kommando group, a notification rule (`notification_rule.description`) or a bank account
(`bank_account.name`), wherever a section selects one. The committed catalogue
(`privacy/personal-data-export-sections.txt`) lists every scrubbed column per section. Each name
column is a person-name surface in the person-mention sources (REQ-SEC-060), whose union is the
registry that settles the question rather than a per-section judgement call.

`HandleScrubber` replaces the names of other members, case-insensitively, longest match first (or
"Val" would leave "kyrie" behind from "Valkyrie"), in **one forward pass over the original text**,
and skips names under three characters because a two-character handle occurs inside ordinary words
and replacing it would shred every note. The replacement is the locale-free token
`#OTHER_MEMBER#`, for the same reason the erasure sentinel is a token: the export has no language
of its own, and the localised surfaces (`pdf.export.note.thirdParty`, the JSON's
`thirdPartyHandlesRemoved` flag) are what explain it.

> [!important] The scrub gate is the **column**, not the section — corrected 2026-09-16
> It used to be the section: every `String` value of a listed section went through the scrubber.
> That is fine for a section whose columns are all prose and wrong for every section that mixes
> prose with structured values. The `account` projection selects `username`, `email`,
> `approval_status` and six more identity fields, all `String` on the wire, and another member's
> three-character handle occurring inside the subject's **own e-mail address** was replaced — so the
> export handed the member a corrupted copy of their own identity while telling them third-party
> names had been removed.
>
> A section's `scrubbedColumns` (the former `DataExportSections.FREE_TEXT_COLUMNS`) names the
> prose columns, and its `unscrubbedPersonColumns` (the former `UNSCRUBBED_PERSON_COLUMNS`) records,
> with a reason, every selected column that *is* a person-name surface and is still deliberately not
> scrubbed. `DataExportScrubCoverageTest` walks each section's `SELECT` list and **fails the
> build** unless every such column appears in one set or the other — and unless every entry in
> either set names a column its own section yields. Without that gate
> `notificationRuleTargets` shipped selecting an administrator's free text unscrubbed, and a renamed
> key would have dropped out of the scrub set while the export kept reporting success.
>
> **Widened 2026-09-17.** The gate asked the person-mention targets (then
> `PersonSearchTargets.TARGETS`) — the columns the
> Personensuche *searches* — which is a different question from whether a column can hold
> somebody's name. A column may instead be `EXEMPT_COLUMNS`, and the exemptions for technical
> payloads rest on reachability rather than absence: `notification.params` holds the handle
> `AccountDeletionRequestedEvent` writes into one row per administrator, and it is skipped by the
> search because searching it returns one hit per admin inbox for the same event. So the export
> scrubbed it while nothing required the scrub, and `notifications.params` was the one entry in
> the whole registry whose deletion no test would have caught. A source's
> `exemptButMayHoldNames()` (then `PersonSearchTargets.EXEMPT_BUT_MAY_HOLD_A_NAME`) names that class
> beside the reasons it is drawn from, and the gate
> asks for it too. Asking all of `EXEMPT_COLUMNS` instead would flag some forty status codes and
> identifiers and bury the one that matters.
>
> `notification.params` is a search target now: the handle anonymisation rewrites its person
> parameters (REQ-SEC-062), and a column the erasure rewrites must be one an admin can check with
> the Personensuche. Its hits repeat once per recipient of the same notice.

> [!note] The spelling list is shared, and gate-enforced, since 2026-09-17
> Both data-protection surfaces need **every** name a member is stored under, not their
> effective name: the export scrubs other members' handles out of the subject's free text, and
> the erasure matches the text-only snapshots that carry no foreign key to the account. Each
> wrote the three columns out for itself, and a `DataExportService` Javadoc claimed a
> `HandleSpellingCoverageTest` held them together while no such class existed.
>
> `privacy.internal.HandleSpellings` is that list now, and the test exists: every searched `app_user`
> name column is a spelling or is declared `NOT_A_SPELLING` with a reason, and the projection
> yields exactly one value per declared column. Since `PersonSearchCoverageTest` sweeps
> `information_schema`, a new name column cannot reach the schema without being registered for
> the search, and cannot be registered without being classified here.

The scrubbing half had four defects of its own, and it is the half where a defect is a leak rather
than a gap.

> [!warning] Four scrubber defects, all member-reachable — corrected 2026-09-16/-17
> Each of these was reachable by any member from their own profile, and the first two reached an
> export the member requested for themselves.
>
> - **Offsets from a lower-cased copy.** `String.toLowerCase` is not length-preserving (U+0130
>   lowercases to two characters), and the splice used indices found in the lower-cased text. A
>   match after such a character **leaked a prefix of the third party's handle** while
>   `thirdPartyHandlesRemoved` still reported success; a match near the end threw
>   `IndexOutOfBoundsException` out of both export endpoints. Matching is `String.regionMatches`
>   now, which compares character for character and cannot drift.
> - **The placeholder was scrubbed by later passes.** Scrubbing once per handle meant each pass read
>   the previous pass's output, so a three-character name that is a substring of the replacement was
>   substituted *inside* a placeholder — eleven such names expanded a 30-character note to 1780
>   characters. `display_name` is self-service, so any member could pick one and corrupt the free
>   text in **every other member's** export. The single forward pass cannot re-read what it emitted.
> - **One spelling per member.** The dictionary was built from `getEffectiveName()`
>   (`displayName ?: username`), so a third party's `username` — whenever they had a display name —
>   and everybody's `discord_guild_nickname` were never scrubbed. All three columns are registered
>   as person-name surfaces for the search; the scrubber now loads all three, and the granted
>   erasure (REQ-SEC-062) matches on all three for the same reason.
> - **A first-character index narrower than the comparison** (added 2026-09-17). The matcher
>   buckets terms by their first character to avoid testing every handle at every position, and
>   `regionMatches(true, …)` accepts pairs a single case folding does not: `K` (U+212A) matches
>   `k`, `ı` matches `I`, `İ` matches `i`, `ς` matches `σ`, `ẞ` matches `ß`. The index
>   now folds **both** sides, because folding one is not symmetric: a handle `Kelvin` sits under
>   `K` and `k`, and a note written with the Kelvin sign looked up a character no bucket held.
>   Both directions are pinned, and the fix is verified by mutation rather than by observing a
>   green test.

None of that closes the gap between what a rule can do and what the article asks for.

> [!warning] The residue is real and is covered by a human, not by code
> The scrubber cannot recognise somebody who has no account, a nickname or a misspelling — nothing
> can, from text alone. That is why Art. 15(4) and
> [`docs/privacy/data-subject-requests.md`](../privacy/data-subject-requests.md) require an admin to
> **read** the free text before releasing an export, and why the export reports whether it removed
> anything: it tells the reviewer whether there is something to look for. The code makes that review
> short; it does not replace it.

**The subject's own handle is never scrubbed.** It is the one name the export is about, and removing
it from the entries they wrote themselves would be absurd.

**Out of scope, named in the document itself** in the words of the privacy policy:
- **Platform logs** (at most 31 days): the application logs carry a pseudonymous account id and the
  access logs an IP address, and the entries that can be attributed to the member are compiled on
  request; metrics and traces carry no account id.
- **The sign-in service's data**, including its 30-day event log: part of it is visible in the
  account console, and all of it is compiled on request.
- **The e-mails** the delivery service keeps for 28 days: compiled on request.
- **Backups**: not searched or altered, and gone when the backup expires.

**Bounded**: 5000 rows per section, and a truncated section is marked as truncated.

**Both paths are audited** (`PERSONAL_DATA_EXPORTED`) with `bySelf` distinguishing them — a member
reading their own record is unremarkable, an admin reading somebody else's is what an audit exists to
make answerable. The payload carries the format and the row count, never the content. The **subject's
id, not their handle**, appears in the log line and in the PDF filename: a filename reaches shells,
logs and mail clients, and a name there is a leak nobody chose.

**The admin export is not a fuller export.** Same projections, same anonymisation. A third party's
data is no more disclosable to an admin serving somebody's Art. 15 request than to the member.

**Acceptance**

- [x] A member exports their own data as JSON and as PDF; no endpoint on the self-service path
  accepts a user id.
- [x] **No other member's handle appears anywhere in an export** — asserted across the whole
  document, not per section.
- [x] **No audit `subject_label` appears in an export**, asserted both as data (a seeded row whose
  label names an *unregistered* contact, which no scrubber could catch) and structurally (no
  section's SQL contains the column, so a future section cannot select it back in).
- [x] The member's own free text survives with the other name replaced, rather than being dropped.
- [x] The subject's own handle is not scrubbed from their own entries.
- [x] Every section runs against the real schema, and every section carries its right marker; a
  section marked `ART_15_20` whose activity does not rest on consent or a contract, or whose rows
  the member did not provide, stops the registry (ADR-0414).
- [x] The export reports whether third-party names were removed.
- [x] The admin variant is ADMIN-only; a member, an officer and bank management are refused.
- [x] Both paths write `PERSONAL_DATA_EXPORTED`, with `bySelf` telling them apart.
- [x] Every column that references a member is exported by a section or listed as not exported
  with a reason, and a column holding data about the member is exported (REQ-DATA-021); each of
  the eight sections above returns the member's row only, with the third party's prose scrubbed
  and their identity unselected.
- [x] Every section has a `pdf.export.section.*` label in all three backend bundles, so the PDF
  inventory never prints a raw key.
- [x] Every column of a member table and every child table of a member table is read by a section
  or listed with its reason; an exclusion that no longer holds fails; a planted column on `ship`
  and a planted child table of `ship`, created in a rolled-back transaction, are reported
  (ADR-0412).
- [x] Every section names its activity, retention rule and sources; a section without them stops
  the registry; the export carries the information of Art. 15(1) and (2) with only the
  activities, rules and sources its sections use, and Discord as a recipient and transfer only for
  an account linked to Discord; every text it resolves exists in all three backend bundles
  (ADR-0413).
- [x] Every column that records the member as the actor on another member's or the organisation's
  record is exported by an own-acts section; a member who acted in every one of them, beside the
  other member the acts concern, exports a document that names neither that member nor their
  text (`DataExportEndStateTest`, ADR-0415).

> [!warning] Corrected 2026-10-03 — four inventory rows printed their key
> `exchangeChanges`, `exchangeJournal`, `exchangeBulkUndoSkips` and `exchangeShipLinks` shipped
> without a `pdf.export.section.*` label, so the PDF inventory named them by the raw key — the
> defect the field labels had for the verbatim sections. `DataExportPdfSectionLabelCoverageTest`
> fails the build on a section without a label in any of the three bundles, and on a label for a
> section that no longer exists.

**Enforced by:** `DataExportIntegrationTest`, `DataExportParticipantSectionsIntegrationTest`,
`DataExportScrubCoverageTest`, `DataExportPdfFieldLabelCoverageTest`,
`DataExportPdfSectionLabelCoverageTest`, `GdprParticipantCoverageTest`, `HandleScrubberTest`,
`DataExportControllerSecurityTest`, `PersonalDataExportCatalogueTest`,
`DataExportEndStateTest`, `PersonalDataExportOwnershipTest`, `PersonalDataExportRegistryTest`,
`PersonalDataExportColumnCoverageTest`, `DataExportInformationServiceTest`,
`DataExportInformationLabelCoverageTest` ·
**Code:** `platform/api/PersonalDataExportSection`, `privacy/internal/PersonalDataExportRegistry`,
the `*ExportSections` of the modules, `kernel/HandleScrubber`, `privacy/api/DataExportService`, `privacy/api/DataExportReportService`,
`privacy/api/DataExportInformationService`, `privacy/api/DataExportInformation`, `privacy/api/DataExportLabels`,
`privacy/api/DataExportPdfFormat`, `privacy/web/DataExportController`,
`privacy/web/AdminDataExportController`, frontend `identity/web/DataExportProxyController`,
`templates/identity/profile.html` (`#profile-export-card` — the member's export buttons are plain `GET`
links, beside the separate deletion card) · **Decision:**
[ADR-0185](../adr/0185-the-data-export-excludes-third-parties-by-projection.md),
[ADR-0412](../adr/0412-the-data-export-decides-every-column-of-the-members-tables.md),
[ADR-0415](../adr/0415-the-export-carries-the-members-own-acts-without-the-other-person.md) ·
**Record:** [`docs/privacy/data-subject-requests.md`](../privacy/data-subject-requests.md)

#### Amendment (ADR-0298)

> **Status: shipped** (ADR-0298, ADR-0299, map #2800). The section carries the favourites, the
> hidden entries, the order, the desktop mode, the shortcut switch, the start pages, the tab bars
> and the dashboard instances (`preference_section`, `position`, `entry_key`, `dashboard_mode`,
> `widget_type`, `column_side`, `org_unit_id`, `range_days`, `row_count`, `status_filter` per row;
> an order row's section reads `order.<mode>.<scope>`, the tab bar of a mode is `tabbar-member` /
> `tabbar-admin`).

- **The navigation preferences and the home dashboards are part of the export, in their own
  section** `navigationPreferences`, declared by the `navigation` module as a
  `platform.api.PersonalDataExportSection` (`NavigationExportSections`). It lists, per mode where
  the store keeps one per mode: the favourites in their order, the hidden entries, the moved
  groups and links, the tab-bar slots, „Darstellung" (desktop mode, `shortcutsEnabled`, start page
  per mode) and each dashboard instance with its widget, column, position and options
  (REQ-UI-032, REQ-UI-034).
- The member chose all of it, so the section is `ART_15_20`. It holds entry keys, enumerated
  values and org-unit ids, no free text and no other member's id, so it scrubs no column.
- The section has its `pdf.export.section.*` label in all three backend bundles, and its columns
  count for REQ-DATA-021 like every other section's.

**Enforced by:** `PersonalDataExportCatalogueTest` and `DataExportEndStateTest` (the
`navigationPreferences` section with a seeded favourite, hidden entry, order key and dashboard instance),
`PersonalDataExportOwnershipTest`,
`DataExportPdfSectionLabelCoverageTest`, `GdprParticipantCoverageTest` · **Related:** REQ-UI-032, REQ-UI-034, REQ-DATA-021, ADR-0298,
ADR-0299

### REQ-SEC-059 — A half-finished account deletion is observable

Deleting a member is two acts, and the application MUST notice when only the first has happened.
An admin removes the account in the Keycloak console; the nightly roster sync then flips
`app_user.in_keycloak` to `false`; and only then does the member list render its delete action
(`identity/members.html` gates on `!user.inKeycloak`, and `UserDeletionService` refuses an account the flag
still claims is present). The second act is therefore **not offered until the first is done, and not
performed unless somebody comes back for it.**

When nobody comes back, the row keeps the e-mail address, the display name / handle, the Discord
snowflake, the guild nickname and the free-text profile description of a person who has already
left, indefinitely — and until now nothing in the system said so. The data is not *exposed* by this
(the account cannot sign in), it is simply *retained with no basis*, which is a retention defect
rather than an access one, and the reason this is a hygiene signal rather than an incident.

**Two gauges, sampled by `BusinessMetricsCollector` (REQ-OBS-011):**

|                        Gauge                         |                                             Reads                                             |
|------------------------------------------------------|-----------------------------------------------------------------------------------------------|
| `basetool_users_pending_deletion_count`              | `COUNT(*) WHERE in_keycloak = false`, **excluding the configured gateways' service accounts** |
| `basetool_users_pending_deletion_oldest_age_seconds` | `now() - MIN(keycloak_absent_since)`, same exclusion                                          |

> [!important] The exclusion is not tidying — without it the alert fires on day one, forever
> Corrected 2026-09-16. An unfiltered `GET /users` **omits service accounts**, so the roster sync
> never reports one and `markMissingUsers` flags it; nothing can ever clear the flag, because
> `syncUser` only runs for a user the roster reports. Production holds exactly such a row — the
> ingest gateway's service account, created when the gateway's first call ran the registration flow
> on itself before the machine-identity carve-out existed (ADR-0129). Counted, the gauge was
> permanently non-zero, V241 backfilled its age with the deploy timestamp, and
> `UserDeletionUnfinished` fired at T+7d and never resolved — telling an admin to finish a deletion
> for a machine row that holds no e-mail address, no handle and no description at all.
>
> The exclusion matches the username convention `service-account-%`, lower-cased and
> **unconditionally**. That is a display convention rather than a reserved namespace and must never
> be the basis of a security decision — `UserDeletionService` still asks Keycloak which user backs
> a configured client before it waives its delete guard. For a gauge it is proportionate: excluding
> a hand-made lookalike from a monitoring count is a nuisance, not a hole, and the alternative is a
> Keycloak round trip on every metrics tick.
>
>> [!bug] Corrected 2026-09-17 — the exclusion was empty exactly when the row exists
>> It first excluded `service-account-<clientId>` for the **configured** gateway clients. That
>> list defaults empty, and the machine-identity carve-out in
>> `CustomJwtGrantedAuthoritiesConverter` is gated on the same property — so with the property
>> unset the carve-out does not fire, the gateway's first call runs the registration flow on
>> itself and provisions the row, and the exclusion is empty. It could only ever protect a
>> deployment that, by having the property set, would never have created the row: it fixed the
>> legacy production row and was structurally unable to fix a fresh occurrence.
>>
>> The comparison was also case-sensitive, against the convention this repository states twenty
>> lines away in the same file — "Keycloak treats usernames that way".

**The age needs a column, and V241 adds it.** No existing timestamp carries "when did this account
stop being present": `created_at` is when the account was created — for a member who joined in April
and left in September it overstates the wait by five months — and `updated_at` is `@UpdateTimestamp`,
which a **bulk JPQL update** does not even write (Hibernate skips the entity lifecycle), besides
moving on every unrelated profile edit. So `app_user.keycloak_absent_since` is assigned explicitly by
`UserRepository#markMissingUsers` and cleared by `UserReconciliationService` when the account
reappears — an account that comes back is not waiting for deletion, and a stamp left behind would
alert forever.

> [!note] `in_keycloak` is now derivable from the stamp, and stays anyway
> Observed in review, 2026-09-16. The two are written and cleared together, so
> `keycloak_absent_since IS NOT NULL` and `in_keycloak = false` mean the same thing, and the boolean
> carries no information the timestamp does not. It stays because it is the column a dozen queries
> and the member list's render gate already read, and because the pair fails **safe**: a row with
> the flag and no stamp still hides the delete action and still counts, it simply reports no age.
> Collapsing them would be a schema change for tidiness, on a column whose whole purpose is that
> existing code reads it the same way it always did.

**It is a first-observation stamp, not a last-seen one.** The update's existing `in_keycloak = true`
predicate restricts it to rows that actually flip, so a row already flagged is never rewritten.
Without that the value would be refreshed every nightly run and the age would report the sync's
cadence — never older than a day — instead of how long the account has been waiting.

**Rows flagged before V241 are backfilled with the migration's own timestamp.** Nothing recorded when
they disappeared, which is the defect being fixed, so there is no value to recover; the deploy time
is the only honest stand-in and is documented as a lower bound in the migration and here: for a row
flagged before V241 the alert's age understates the wait.

**The alert is on age, not on count** (`UserDeletionUnfinished`, > 7 days, `for: 30m`). A count above
zero held for seven days would also fire on a stream of accounts each cleared within a day, because
the count never reaches zero in between. Seven days rather than 48 hours because the wait is
legitimate while an admin is mid-task and the roster sync is nightly.

**Acceptance**

- [x] An account removed from Keycloak is counted by `basetool_users_pending_deletion_count` after
  the next roster sync, and stops being counted when its local row is deleted.
- [x] The absence stamp is written by the sweep that flips the flag, and a later sweep does not move
  it forward.
- [x] An account that reappears in Keycloak has both the flag and the stamp cleared, so it leaves
  both gauges.
- [x] The age gauge reports the oldest waiting account, not the newest.
- [x] `UserDeletionUnfinished` fires past seven days and not on a count that merely stays non-zero.

**Enforced by:** `OrphanedAccountRepositoryIntegrationTest`, `UserReconciliationServiceTest`,
`BusinessMetricsCollectorTest` · **Code:** `identity/api/User#keycloakAbsentSince`,
`identity/api/UserRepository#markMissingUsers` / `#countOrphanedMemberAccounts` /
`#findOldestOrphanedMemberAbsenceStamp`, `identity/api/UserReconciliationService#syncUser`,
`identity/internal/IdentityBusinessGauges`, `app/internal/BusinessMetricsCollector`, `platform/api/MetricNames#USERS_PENDING_DELETION`,
`db/migration/V241`, `monitoring/prometheus/alerts/business.yml`,
`monitoring/grafana/dashboards/07-basetool-operations.json` · **Decision:**
[ADR-0182](../adr/0182-an-unfinished-account-deletion-is-measured-from-a-recorded-absence.md) ·
**Record:** [`docs/privacy/processing-activities.md`](../privacy/processing-activities.md)

### REQ-SEC-060 — Admin Personensuche across every free-text surface

> **JobOrder money names:** The job-order search participant registers holder and recipient labels,
> submitted accountless names and holder identity history. Exact account selection uses a separately
> authorised picker. Personensuche remains an administrator action. See [aUEC orders](orders-auec.md).
>
> The existing paragraphs and verification references below describe the current implementation baseline.

An admin MUST be able to find **every** place a given name appears, case-insensitively, across every
free-text surface of the application. Mission template names, goal and step text, step hints,
and unit names and notes are searchable as mission planning text. The owning org unit retains
the template through account erasure, so its text is part of the manual erasure review.

**Why.** A name can sit where no foreign key points: an external mission participant
(`mission_participant.guest_name`), a party lead with no account, a job-order handover recipient, a
booking reason, an admin's note on a refused registration. Before this, an
Art. 16 rectification or Art. 17 erasure request from such a person **could not be served at all** —
nothing could find the entries. And for a member it was no better than partial: a rectification that
fixes one of four occurrences is not a rectification.
[`docs/privacy/data-subject-requests.md`](../privacy/data-subject-requests.md) therefore tells the
reader to run this for **every** Art. 16/17 request, members included.

**ADMIN only**, and the reason is not only cost: a query returning every place a name appears is a
profile of that person assembled across the whole system.

**Case-insensitive, always.** Whoever typed the name was not copying it from a roster, so a
case-sensitive match would miss the very entries the search exists to find. `ILIKE`, with the
term's `%`, `_` and `\` escaped — an unescaped pasted `%` would match every row of every searched
column, an accident indistinguishable from a deliberate dump. It holds in **both** directions —
the casing the admin types and the casing the row happens to hold are independent — and
`PersonSearchIntegrationTest` seeds the same name in three casings to prove it, because a
case-sensitive match would answer "no further mentions" and nothing downstream would reveal that
the answer was wrong.

**A written registry, checked against the schema.** Each module declares the columns of its tables
as a `platform.api.PersonMentionSource` (2026-10-11, plan §7.6, P4 slice d): `targets()` names each
searched `(area, table, column, idColumn, linkKind)`, and `exemptColumns()`,
`exemptButMayHoldNames()` and `exemptTables()` name what is left out.
`privacy.internal.PersonMentionRegistry` orders the union by area, table and column and refuses a
column declared twice; `PersonMentionOwnershipTest` holds each source to the module that owns the
tables it names. The catalogue excludes `p4k_correction.placement_path` alongside `field_path`.
The importer derives this address from structured catalogue selectors and list positions.
The reasons and evidence links of corrections remain searchable, including their history.
The notification module searches stored org-unit display names because a name
can remain in an inbox after the unit is renamed. The unit-kind and role-audience codes are
exempt. It is a list rather than a reflection sweep
because "every column of type text" would include ~200 columns of catalogue data synced from UEX and
the SC wiki — planet names, manufacturer nicknames, brochure URLs — which cannot name a member in
any sense that matters and would bury the real hits.

> [!important] The registry is gate-enforced, and that is what makes the claim true
> `PersonSearchCoverageTest` sweeps `information_schema` for every text column of every base table
> and **fails the build** unless each one is either searched or recorded in a source's
> `exemptColumns()` / `exemptTables()` — which the test reads as the union of all sources, found by
> scanning — and fails on an exemption for a column or table that no longer exists. So a new free-text column cannot be added silently — its author
> has to decide which it is. Without that gate, the instruction in the privacy record would go
> quietly false the first time somebody added a notes field, and the person whose data it is would
> have no way to know. The test also asserts that every registered column and id column still
> exists, so a rename fails here rather than during a real request.

The registry covers the newer member-linked data too. The optional RSI handle is searched as a name
spelling (`app_user.rsi_handle`, REQ-SEC-072), so a rectification or an erasure reaches it like any
other name. The exchange's free text is searched under „Verbundene Anwendungen": the installation
labels (`exchange_installation.label`) and the write journal's before and after states
(`exchange_journal.before_state` / `after_state`, where a note or a ship name can name somebody);
its other text columns — registry fields, change-sequence keys and channels, journal keys — are
exempted as holding no name. The job-order columns a client's write leaves are covered the same
way: the server-written client ids (`job_order.created_by_client_id`, `job_order.comment_client_id`,
`job_order_money_target_change.client_id`) and the create's random key
(`job_order.create_idempotency_key`) are exempt, and the creating member
(`job_order.created_by_member_id`) is an account reference rather than text: the export reaches it
through the account, an account deletion sets it to null (`ON DELETE SET NULL`) and an account
merge leaves it with the act (`GdprParticipantCoverageTest`, REQ-OXCH-010).

**Bounded by construction**, because a multi-table `ILIKE` sweep with no ceiling is a
denial-of-service waiting for a one-character term: at least 3 characters, 25 hits per column, 300
in total, and **the response says which of the two caps it reached**. A capped list that looked
complete would make an erasure look complete when it is not, so the page states it as a warning
rather than a footnote — and for the per-column cap it **names the columns**, because the two need
different remedies: the overall cap means the term is too broad, a per-column cap means one area has
more than the list can show.

> [!warning] Corrected 2026-09-17 — the per-column cap was silent
> Each `UNION ALL` branch carried `LIMIT 25` with no `ORDER BY` inside it, and `truncated` compared
> the union total against 300 while the registry holds 75 targets. So a name occurring 40 times in
> one column yielded 25 hits, a total far below 300, and `truncated == false`: the page reported a
> complete list with 15 occurrences dropped. The overall cap — the one that almost never fires —
> was the only one being reported, and three documents including the privacy record claimed
> otherwise in as many words.
>
> Each branch now orders by its id column and asks for `PER_TARGET_LIMIT + 1` rows. The extra row
> is the probe: it is counted, it names the column as capped, and it is never shown. The ordering
> matters independently — without it, which 25 of 40 matches came back was unspecified, so two runs
> of the same search could return different rows.

**One statement.** A `UNION ALL` over the registry with a per-branch `LIMIT`: one plan, one round
trip, and no single column able to crowd out the rest. Table and column names cannot be bound as
parameters, so they are interpolated — and validated against `^[a-z_][a-z0-9_]{0,62}$` first, even
though they come from a compile-time constant, as defence against a future edit pasting something
else into the registry.

**The search is audit-logged, and the term is not.** A read in an otherwise mutation-only trail,
recorded because its misuse would leave no other trace. The payload carries the **length** of the
term, the hit count and whether the overall 300-hit cap truncated the result (`truncated`; the
per-column cap is not recorded) — never the term, which is somebody's name
(REQ-AUDIT-001 keeps user free text out of the payload). A trail recording every name an admin
searched for would be a second store of exactly the data the search exists to help remove. The term
is likewise kept out of every log line.

**Hits are listed, not edited.** Each carries its area, the `table.column` it came from, the matched
text clipped to 200 characters, and a link where the row has a page of its own. A hit in a private
loadout note names and links the member instead of the text (REQ-LOADOUT-051): its source declares the
column with the text withheld, so the search never reads the text out of the database.
Rectification
happens on the record's own screen; an edit-in-place here would be a second write path to a dozen
aggregates.

**Acceptance**

- [x] A name typed into any registered free-text column is found, whatever the case.
- [x] A text column that is neither searched nor exempted fails the build.
- [x] A registered column or id column that no longer exists fails the build.
- [x] The assembled statement runs against the real schema (not only against mocks).
- [x] A term under 3 characters is refused; `%` and `_` in a term match literally.
- [x] A capped result is reported as capped.
- [x] The search is ADMIN-only; a member, an officer and bank management are refused.
- [x] The audit event records the term's length and never the term.

**Enforced by:** `PersonSearchCoverageTest`, `PersonMentionCatalogueTest`,
`PersonSearchEndStateTest`, `PersonMentionOwnershipTest`, `PersonMentionRegistryTest`,
`AdminPersonSearchControllerSecurityTest` · **Code:**
`platform/api/PersonMentionSource`, `privacy/internal/PersonMentionRegistry`, the
`*MentionSource` classes of the modules, `privacy/api/PersonSearchService`,
`privacy/web/AdminPersonSearchController`, `privacy/api/PersonSearchHitDto`,
`frontend/identity/web/AdminPersonSearchPageController`, `templates/identity/admin/person-search.html`,
`static/js/identity/admin-person-search.js` · **Decision:**
[ADR-0184](../adr/0184-the-person-search-is-a-checked-registry-not-a-schema-sweep.md) ·
**Record:** [`docs/privacy/data-subject-requests.md`](../privacy/data-subject-requests.md)

### REQ-SEC-061 — Self-service deletion is a request an admin decides

A member MUST be able to ask, in the application, for their account to be erased (Art. 17 GDPR).
The request lands in an admin queue; it is **never** carried out by the member's own click.

**Why a request and not a self-delete.** The deletion removes the Keycloak account, purges the
member's warehouse stock, hangar, personal inventory, blueprints, notifications and grades — and,
with the account row, the optional RSI handle (REQ-SEC-072) and the exchange's connections,
revocations, change sequence, write journal, ship and loadout links and bulk-undo skips, whose foreign keys
cascade — and
reassigns their missions and refinery orders to an admin (REQ-DATA-008). None of that is
reversible. A control on one's own profile page that did all of it on one click would be the most
destructive button in the application, placed where a mis-click is cheapest.

**The lifecycle** — `deletion_request` (V242), modelled on the registration-approval queue rather
than a second pattern:

|    State    |        Reached by        |                                             Notes                                             |
|-------------|--------------------------|-----------------------------------------------------------------------------------------------|
| `PENDING`   | the member raises it     | at most one per member, a **partial unique index** on `(user_id)` where the status is pending |
| `WITHDRAWN` | the member takes it back | kept, not deleted — "asked and changed their mind" is a different fact from "never asked"     |
| `DECLINED`  | an admin refuses it      | `decision_note` is **mandatory**, DB-enforced                                                 |

**There is deliberately no executed state.** Carrying the request out deletes the `app_user` row,
and `deletion_request.user_id` is `ON DELETE CASCADE`, so the request goes with the account — which
is the point of an erasure. The record of the deletion is the audit trail
(`ACCOUNT_DELETION_REQUEST_EXECUTED` written before the delete, plus REQ-DATA-008's `USER_DELETED`),
not a surviving row about a member who asked to be forgotten.

**A refusal must carry a reason, in three places.** Art. 12(4) obliges the controller to tell the
requester *why* a request is refused, together with their right to complain to a supervisory
authority and their right to a judicial remedy. So the note is required by the client, by the
service, and by a database `CHECK` — and the member is notified and reads it on their own profile
page, which is why the member-facing `GET` returns their **latest** request rather than only a
pending one.

**Carrying it out does both halves.** The admin's click deletes the local row *and* the Keycloak
account: database half first, Keycloak last, the ordering of REQ-SEC-026 /
[ADR-0111](../adr/0111-admin-mediated-discord-registration-linking.md), with the live presence probe
waived exactly as `AccountConsolidationService` waives it (the caller removes the Keycloak user
itself). Leaving the second act to a human is the state REQ-SEC-059 exists to detect; this path does
not create it.

> [!warning] Corrected 2026-09-17 — a failing Keycloak delete is not self-resolving
> This paragraph used to say the failure "is logged and swallowed — the member's data is gone,
> which is what they asked for, and the leftover Keycloak account resurfaces as a fresh pending
> registration an admin can refuse". The first half is true; the second is not, in two ways.
>
> The recreated row is only PENDING for an ordinary member. `UserRegistrationService`'s
> `stampNewPendingRegistration` carves ADMIN-realm-role holders out for bootstrap safety, so an
> admin's row lands on the `ACTIVE` entity default with full authority and no approval step. And
> nothing watched the failure: the account has no local row left, so it cannot appear in the
> REQ-SEC-059 orphan gauge, which counts the opposite direction.
>
> Since 2026-09-17 the path bumps `basetool_account_deletion_keycloak_failures_total` and writes
> an `ACCOUNT_DELETION_KEYCLOAK_DELETE_FAILED` audit row in its own transaction (the business
> transaction has already committed), carrying the account id the Keycloak console needs.
> `AccountErasureKeycloakDeleteFailed` alerts on any occurrence.
>
> The erasure register (REQ-DATA-048) closes the rest: the deleted account's id is registered in
> the database half, so a token of the surviving Keycloak user is refused and the roster sync no
> longer re-creates the row, and the daily `erasure_register` job deletes the Keycloak user on its
> next run. The console stays the remedy only when that retry keeps failing.
>
> The carve-out itself stays — the first admin must never be lockable out by the
> approval gate — but it does not fire silently: every bootstrap Admin grant at login, to a new
> or an existing account, bumps `basetool_admin_registration_auto_activated_total`, and
> `AdminAccountAutoActivated` alerts on any occurrence.

**Carrying it out ends the member's sessions.** The frontend reads the account's sign-in name before
it relays the execution and deletes the account's stored sessions once the backend confirmed it
(`DeletedMemberSessions`, REQ-DATA-048); deleting an orphaned account and dissolving a duplicate do
the same.

**The history checkbox is a wish, not an instruction** (REQ-SEC-062). The member may additionally
ask for the handle snapshots that survive a deletion to be anonymised. Nothing acts on that
automatically: the admin's own checkbox starts **unticked** even when the member asked, because
granting it is a deliberate act and a pre-ticked box would make the wish the default.

**Notifications** (V243): raising notifies every admin — Art. 12(3) allows one month to respond and
a queue nobody is told about is how that month passes; refusing notifies the member. There is no
rule for a carried-out request, because its recipient no longer exists.

**Observability** — `basetool_deletion_request_pending_count` and
`basetool_deletion_request_pending_oldest_age_seconds` (REQ-OBS-011), with
`DeletionRequestOverdue` at **14 days**: the one queue alert in this system whose threshold comes
from a statute rather than from operational taste.

**Acceptance**

- [x] A member raises a request from their profile; nothing is deleted, the request appears in the
  admin queue, and every admin is notified.
- [x] Raising twice yields one request, under a genuine race as well — the partial unique index
  decides, not a pre-read.
- [x] The member can withdraw a pending request; the row survives as `WITHDRAWN`.
- [x] A refusal without a reason is rejected by the client, the service and the database; a refused
  member is notified and can read the reason on their profile.
- [x] Carrying a request out deletes the local row and the Keycloak account, in that order, and
  anonymises the handle snapshots first **only** when the admin granted it.
- [x] Every state change is audit-logged, and no audit payload carries the member's free text.
- [x] The queue is ADMIN-only at the URL matcher and the method gate; a member, an officer and bank
  management are all refused.

**Enforced by:** `DeletionRequestServiceTest`, `DeletionRequestControllerSecurityTest`,
`BusinessMetricsCollectorTest` · **Code:** `privacy/api/DeletionRequest`,
`privacy/api/DeletionRequestStatus`, `privacy/api/DeletionRequestRepository`,
`privacy/api/DeletionRequestService`, `privacy/web/DeletionRequestController`,
`privacy/web/AdminDeletionRequestController`, `privacy/api/events/AccountDeletionRequestedEvent`,
`privacy/api/events/AccountDeletionRequestDeclinedEvent`, `db/migration/V242`, `db/migration/V243`,
`frontend/identity/web/DeletionRequestProxyController`,
`frontend/identity/web/AdminDeletionRequestsPageController`,
`templates/identity/fragments/profile-deletion-card.html`, `templates/identity/admin/deletion-requests.html`,
`static/js/identity/profile.js`, `static/js/identity/admin-deletion-requests.js` · **Decision:**
[ADR-0181](../adr/0181-self-service-deletion-is-a-request-an-admin-executes.md) ·
**Record:** [`docs/privacy/data-subject-requests.md`](../privacy/data-subject-requests.md)

### REQ-SEC-062 — A granted Art. 17 request anonymises the surviving handle snapshots

> **JobOrder money history:** The job-order participant anonymises surviving monetary name snapshots
> under this contract. Account deletion clears active links and retained account references. The
> order keeps operation IDs and amounts for the effective balance. Activity audit has its own
> retention policy. See [aUEC orders](orders-auec.md).
>
> The existing paragraphs and verification references below describe the current implementation baseline.

When an admin grants the member's wish, the member's handle MUST be replaced by a sentinel in
**every** place a handle snapshot survives an account deletion. Rows are **not** removed and no fact
about what happened is altered — only the name goes.

**Registered snapshot columns.** The union of
`HandleAnonymisationParticipant#columns()` over the registered participants is the authoritative
list; `HandleAnonymisationCoverageTest` holds it equal to the `ANONYMISED` dispositions of
`HandleErasureCoverage` and to the live schema.

**The anonymisation is an orchestrator over participants** (plan §7.6, `platform.api`).
`HandleAnonymisationService` normalises the spellings, runs every `HandleAnonymisationParticipant`
inside its one transaction by position — `AuditHandleAnonymisation` (audit), `BankHandleAnonymisation`
(bank), `JobOrderHandleAnonymisation` (job order), `NotificationHandleAnonymisation`
(notification) — writes the activity trail's
`HANDLE_SNAPSHOTS_ANONYMISED` marker from the summed counts, and then lets each participant record
its own marker: the bank writes the bank trail's. Each module rewrites the columns of its own
tables.

|                                   Where                                   |                         Matched by                          |
|---------------------------------------------------------------------------|-------------------------------------------------------------|
| `audit_event.actor_handle`                                                | `actor_user_id`                                             |
| `audit_event.subject_label`                                               | the whole text, case-insensitively                          |
| `bank_audit_event.actor_handle`                                           | `actor_user_id`                                             |
| `bank_transaction.counterparty_handle`                                    | `counterparty_user_id`                                      |
| `bank_booking_request` — requester, decider, counterparty, owner approver | the four id columns, in one statement                       |
| `bank_holder.handle`                                                      | `user_id`                                                   |
| `job_order.handle`                                                        | **the whole text, case-insensitively** — no id beside it    |
| `job_order_handover.recipient_handle`                                     | likewise                                                    |
| `job_order_item_handover.recipient_handle`                                | likewise                                                    |
| `job_order_handover.handing_over_handle` and `job_order_item_handover.handing_over_handle` (REQ-ORDERS-079) | `handing_over_user_id` |
| `job_order_money_holder.accountless_name` and `job_order_money_recipient.accountless_name` | attributed account or whole spelling, according to the record |
| `job_order_money_holder_change.previous_name` and `name` | attributed account or whole spelling, according to the record |
| `job_order_money_operation.selected_accountless_name` | attributed holder or whole spelling, according to the recorded purpose |
| `notification.params` (other members' notifications) | **the whole value of a person parameter**, case-insensitively (`NotificationHandleAnonymisation`, the keys in `NotificationPersonParams`) |

**Every statement is a whole-value comparison or an id match — never a substring rewrite.** Three
substring `REPLACE` statements over `audit_event.details`, `bank_audit_event.details` and
`notification.params` were removed on 2026-09-17: they rewrote every row whose text contained the
needle, with no owner predicate, and the needle is the member's own self-service `display_name` — a
member who called themselves `aUEC` could have had an admin, acting through the intended workflow,
irreversibly rewrite the amount annotation on the whole financial trail. A name inside the two
`details` payloads is an admin's manual step, found through the Personensuche (REQ-SEC-060) and
classified as such in `HandleErasureCoverage`. `notification.params` is parsed instead: the notice
module replaces a parameter only when its key is one of the person keys of
`NotificationPersonParams` and its whole value is one of the member's spellings, so an amount, a
mission name or a sentence that merely contains the spelling stays. `NotificationPersonParamsTest`
holds every key a notice writes to exactly one of the person and the other keys.

**Some snapshots have no account reference.** A handover recipient or a job-order contact is
typed in by hand and may name somebody with no account. So the match is on the text and must ignore
case, because whoever typed it was not copying from a roster. That also makes them the only targets
reachable for an *already deleted* account — and it can over-match, since a handle is not a unique
key, which is why the admin reviews the Personensuche hits (REQ-SEC-060) before granting.

**Every spelling, not the effective name alone.** `getEffectiveName()` is `displayName ?: username`,
so each text-matched update runs once per stored spelling — username, display name, Discord guild
nickname and, since 2026-09-26, the RSI handle (REQ-SEC-072). A handover typed with the member's
nickname is as likely as one typed with their display name, and the search registry already treats
all four as places a person is named.

**The exchange keeps no handle snapshot.** Its member-linked tables go with the account
(REQ-DATA-008), so nothing there survives to anonymise: `HandleErasureCoverage` classifies the
installation labels and the write journal's before and after states as removed with the account.

> [!important] The set was widened after review, and it is gate-enforced now
> Corrected 2026-09-16 (and again 2026-09-17, when the three payload columns named below were taken
> back out — see above). The set was documented as closed and was not: `bank_holder.handle` (the
> custodian registry, which becomes **more** visible after the account is gone, because its
> `user_id` is `ON DELETE SET NULL` and the display name falls back to the snapshot),
> `job_order.handle`, `notification.params` (one row per **administrator**, kept for up to the
> 180-day unread window) and both `details` payloads all survived a granted erasure. And
> `audit_event.subject_label` was worse than missed: the execution's own audit row put the member's
> effective name back into it six lines after `actor_handle` had been scrubbed, on the same row. All
> four deletion-request events did the same, so a granted erasure left rows literally
> half-anonymised for the full 24-month retention. They carry a `null` label now.
>
> `HandleErasureCoverage` classifies **every** column the person-mention sources register as a place a
> person is named, and `HandleErasureCoverageTest` fails the build unless each one is anonymised
> here, removed with the account, structurally about somebody else, or recorded as an admin's manual
> step with a reason. The person search had that gate from the day it was written and never drifted;
> this set had a comment, and drifted before the branch merged.
>
> **The registry also makes the manual half visible.** Rather more than half of those columns are
> prose somebody else typed, where the name sits inside a sentence and no mechanical rule can
> rewrite it safely. That residue is why the Personensuche exists and why
> [`data-subject-requests.md`](../privacy/data-subject-requests.md) requires an admin to walk its
> hits — but it was implicit before, and an erasure whose manual half is implicit is one somebody
> will believe is complete.

One more thing the same review found in the same place, about the token rather than the columns.

> [!note] The sentinel's uniqueness is enforced, not assumed
> `HandleAnonymisation`'s comment claimed a real handle could not equal the token while
> `display_name` was self-service free text with only a length limit — so any member could set
> theirs to `#ANONYMISED#` and have it written into the trail as their own actor handle. Forging it
> was never an escalation (nothing branches on the value, every erasure update is matched by id or
> by the member's own spelling, and `actor_user_id` still attributes the row), but a comment
> asserting an invariant the code does not have is worse than no comment.
> `HandleAnonymisation.isReserved` is the check and `UserService` applies it to both write paths.

**A sentinel, not `NULL`.** Six of the columns are `NOT NULL` (both `actor_handle`s,
`bank_holder.handle`, `bank_booking_request.requester_handle` and the two handover recipients), and
that constraint is the
guarantee that a row always says who acted (REQ-AUDIT-001). Relaxing it to make room for an erasure
would weaken the invariant for every row ever written afterwards. The stored value is
`#ANONYMISED#` — deliberately not a word in any language, because it is rendered in two and the
i18n rule admits no hardcoded user-visible text; every human-facing surface maps it to
`general.anonymisedHandle`, while machine-readable exports keep the raw token so two exports of the
same rows stay comparable.

**It leaves a receipt.** A `HANDLE_SNAPSHOTS_ANONYMISED` marker is written to **both** trails, after
the updates so it is not scrubbed by them, carrying the per-table row counts and the number of spellings matched, and **never** the
handle that was removed — writing the value back would undo the erasure in the very row that records
it.

**One transaction.** A partial anonymisation is the one outcome that must not be possible.

> [!note] Why this is not a contradiction of REQ-AUDIT-006
> The retention sweep deliberately **deletes** rather than anonymises, and
> [ADR-0179](../adr/0179-both-audit-trails-are-swept-on-a-retention-ceiling.md) rejected
> anonymisation for it. That was a decision about *every row on a schedule*: a blanket scrub turns
> each old row into the "action by nobody" the snapshot exists to prevent. This is a *targeted act
> on request*, where removing the name is exactly what was asked for and the alternative is
> deleting rows a counterparty still needs.

**Acceptance**

- [x] Every registered column is reached in one act, and the totals are reported.
- [x] A notification whose person parameter is wholly a spelling is rewritten; one that only contains it, or names a thing, stays (`HandleAnonymisationEndStateTest`, `NotificationPersonParamsTest`).
- [x] The marker events are written after the updates, and their payload does not contain the
  erased handle.
- [x] The four text-matched updates (`subject_label`, `job_order.handle`, both handover recipients)
  are skipped, not matched against an empty string, when no handle is known.
- [x] The match on the handover columns is case-insensitive.
- [x] Nothing is deleted: row counts, timestamps, event types, amounts and subjects are unchanged.

**Enforced by:** `HandleAnonymisationEndStateTest` (real Postgres: every covered column, the rows
that must stay, the counts and both marker rows), `HandleAnonymisationServiceTest`,
`HandleErasureCoverageTest`, `HandleAnonymisationCoverageTest` · **Code:**
`privacy/api/HandleAnonymisationService`, `platform/api/HandleAnonymisationParticipant`,
`audit/internal/AuditHandleAnonymisation`, `bank/internal/BankHandleAnonymisation`,
`joborder/internal/JobOrderHandleAnonymisation`,
`notification/internal/NotificationHandleAnonymisation`, `kernel/HandleAnonymisation`,
`privacy/internal/HandleErasureCoverage`,
`audit/api/AuditEventRepository#anonymiseActorHandle`,
`bank/internal/BankAuditEventRepository#anonymiseActorHandle`,
`bank/internal/BankTransactionRepository#anonymiseCounterpartyHandle`,
`bank/internal/BankBookingRequestRepository#anonymiseHandles`,
`joborder/internal/JobOrderHandoverRepository#anonymiseRecipientHandle`,
`joborder/internal/JobOrderItemHandoverRepository#anonymiseRecipientHandle`,
`frontend/kernel/web/HandleDisplay` · **Decision:**
[ADR-0183](../adr/0183-a-granted-erasure-anonymises-the-handle-snapshots-in-place.md)

### REQ-SEC-064 — Every response carries the security-header policy of its module

*Added 2026-09-22 by the documentation audit: the control existed in code and in ADR-0093, but no
requirement stated it.*

Each module emits a fixed set of security response headers from its Spring Security chain, and the
set is shaped by what the module serves.

- **Frontend (HTML)** — `SecurityHeaders.frontend(issuerUri, trustedTypes)`: a per-request
  `Content-Security-Policy` whose `script-src` is `'nonce-…' 'strict-dynamic'` and whose `style-src`
  is `'self' 'nonce-…'`, with `style-src-attr 'none'` (no inline `style=""` attributes, ADR-0093 /
  REQ-UI in [`ui-design-system.md`](ui-design-system.md)), `object-src 'none'`, `base-uri 'self'`,
  `frame-ancestors 'none'` and `form-action 'self'` plus the Keycloak issuer's origin (which since
  ADR-0166 is normally the app's own); the nonce is minted per request from `SecureRandom` by
  `CspNonceFilter`. Beside it: `X-Frame-Options: DENY`, `Referrer-Policy:
  strict-origin-when-cross-origin`, `Cross-Origin-Opener-Policy` and `Cross-Origin-Resource-Policy`
  `same-origin`, HSTS (one year, `includeSubDomains`, `preload`), a `Permissions-Policy` that denies
  every listed feature except `clipboard-write`, and `X-Content-Type-Options: nosniff`.
  `clipboard-write=(self)` lets the app's own pages write to the clipboard through
  `navigator.clipboard`, which the copy buttons (such as the purchasing report's forum text) need;
  `clipboard-read=()` stays denied, and no other origin gets either.
- **Frontend Trusted Types (ADR-0239)** — the directives `require-trusted-types-for 'script';
  trusted-types krt-html krt-fragment` make every DOM script sink take a value of one of the two
  named policies (REQ-FE-022) and forbid any other policy, a `default` one included.
  `app.security.trusted-types` (`APP_SECURITY_TRUSTED_TYPES`, parsed by `TrustedTypesMode`) places
  them: `report` (the default, and the fallback for a blank or unknown value) sends them as a
  separate `Content-Security-Policy-Report-Only` header, so a violation is reported — the
  client-error beacon's `securitypolicyviolation` listener counts it as
  `basetool_client_error_total{kind="csp_violation"}` with the directive as its message — and the
  page keeps working. The report names its cause (REQ-FE-022): a sink violation carries the sink, a
  `trusted-types` violation the attempted policy name, and every CSP violation is counted in
  `basetool_client_csp_violation_total{directive,code_origin}`, where `code_origin` (`self`,
  `extension`, `inline`, `other`) tells our code from a browser extension's; `enforce` appends them to the enforced `Content-Security-Policy` and sends no
  report-only header, so an unconverted sink throws. The effective mode is the gauge
  `basetool_trusted_types_mode{mode}`. Switching production to `enforce` is a production
  configuration change the owner approves after a quiet period in which the dialog page walk and
  production report no violation ([`deployment.md` → *Trusted Types: report, then
  enforce*](../deployment.md#trusted-types-report-then-enforce)).
- **Backend and ingest (JSON only)** — `Content-Security-Policy: default-src 'none';
  frame-ancestors 'none'; base-uri 'none'; form-action 'none'`, because neither serves a document,
  plus `X-Frame-Options: DENY` and HSTS; the backend additionally sends the frontend's
  referrer, cross-origin and `nosniff` headers and a `Permissions-Policy` that denies every listed
  feature, `clipboard-write` included.
- **Edge** — every public vhost adds `Strict-Transport-Security: max-age=63072000;
  includeSubDomains; preload` with `always` (`$hsts_header` in `docker/edge/conf.d/00-maps.conf`),
  so an error page the edge produces itself carries it too, the maintenance page included. It
  drops an upstream's own header (`proxy_hide_header` in `include/proxy-common.conf`, ADR-0424), so
  an answer through the edge carries exactly one: the modules' and Keycloak's values reach a
  browser only on a request that bypasses the edge, and a browser honours only the first of two.
  The edge answers its own `403`, `404`, `405`, `413` and `429` with one line of plain text instead
  of nginx's stock page (`include/error-pages.conf`); an upstream's own error passes through.

`img-src` stays `'self' data:`, so a page never makes a reader's browser contact a third-party
image host. User-supplied Markdown (`MarkdownRenderer`, the `@markdown` bean) therefore renders an
image as a link to it (`<a href="…" rel="noopener noreferrer nofollow">alt text</a>`,
`MarkdownImageLinkRenderer`) instead of an `<img>` the policy would block and show broken.

A new inline script or style in a template MUST carry the request nonce rather than widening the
policy; `'unsafe-inline'` and `'unsafe-eval'` are never added. Widening any directive is a change to
this requirement first. An inline script is only ever a data bootstrap (REQ-FE-023,
`InlineScriptDataOnlyTest`), and a new Trusted Types policy name is such a widening.

> [!note] Amended 2026-10-04 — Trusted Types (ADR-0239)
> The frontend sends the Trusted Types directives, report-only by default; the enforced mode is a
> configuration switch. Production runs `enforce` since 2026-11-10 (#2568).

> [!note] Amended 2026-11-16 — clipboard writes
> The frontend's `Permissions-Policy` allows `clipboard-write` for its own origin; the deny-all value
> made Chromium reject every `navigator.clipboard` write, so the purchasing report's copy button only
> showed an error.

**Acceptance**

- [x] A frontend page carries the nonce-gated CSP with `style-src-attr 'none'` and the Keycloak
  `form-action` origin, and every static header above.
- [x] A frontend page's `Permissions-Policy` is `clipboard-write=(self)` and `clipboard-read=()`,
  and the purchasing report's copy button writes the forum text in Chromium.
- [x] A frontend page carries the Trusted Types directives: report-only by default, in the enforced
  policy with `app.security.trusted-types=enforce`.
- [x] A Markdown image renders as a link, never as an `<img>`, with its URL sanitised like a link
  (`MarkdownRendererTest`).
- [x] Production runs `enforce` (since 2026-11-10, #2568; see `deployment.md`).
- [x] An API response carries the `default-src 'none'` policy and the static headers.
- [x] The public edge sends HSTS on its first response; its absence raises `EdgeHstsHeaderMissing`.
- [ ] Every answer through the edge carries exactly one HSTS header (`edge-deny-probe.yml`,
  `scripts/check-edge-nginx.sh`).

**Enforced by:** `SecurityHeadersTest` (frontend and backend),
`PurchasingReportForumCopyE2eTest`, `TrustedTypesModeTest`, the Trusted Types collector of
`DialogA11yE2eTest`,
`ClientErrorReportControllerTest`, `:frontend:testClientErrorCspJs`, ingest
`SecurityConfigTest`, the `blackbox-hsts*` probes behind `EdgeHstsHeaderMissing` · **Code:**
`frontend/…/kernel/security/SecurityHeaders`, `frontend/…/kernel/security/TrustedTypesMode`,
`frontend/…/kernel/security/TrustedTypesModeMetric`, `frontend/…/kernel/security/CspNonceFilter`, the `headers(...)` blocks of the backend and ingest
`SecurityConfig`, `docker/edge/conf.d/00-maps.conf` · **ADR:**
[ADR-0093](../adr/0093-eliminate-inline-style-attributes-csp-style-src-attr-none.md),
[ADR-0239](../adr/0239-the-browser-baseline-is-baseline-2025-and-trusted-types-follow.md)

### REQ-SEC-066 — The Keycloak login form works with password managers, and "remember me" is opt-in

The credential form of the `krt-theme` login theme (`keycloak-theme/krt-theme/login/login.ftl`) MUST
keep the contract of the Keycloak base template it overrides:

- **Autocomplete tokens.** The username field carries `autocomplete="username"` and the password
  field `autocomplete="current-password"`. Both used to carry `autocomplete="off"`, which stops a
  password manager from filling and saving the credential and so pushes members towards short,
  memorable, reused passwords — the opposite of what the form is for. (The update-password form
  already used `new-password`, and the OTP form `one-time-code`.)
- **A known username is shown read-only.** When Keycloak already knows who is signing in
  (`usernameHidden` — a re-authentication or an identity-first step), the name is rendered
  `readonly` and the password field takes the focus, as the base theme does. Keycloak 26.7 no
  longer sets the older `usernameEditDisabled` flag (verified against `FreeMarkerLoginFormsProvider`
  on 2026-09-22), so `usernameHidden` is the one to honour.
- **The selected credential travels.** The hidden `credentialId` input the base template carries
  (`auth.selectedCredential`) is present, so a flow that offers a choice of credentials does not lose
  the member's pick on this page.
- **"Angemeldet bleiben" is not pre-ticked** (owner decision 2026-09-22). It is checked only when the
  member ticked it on a previous attempt of the same login (`login.rememberMe`), exactly as the base
  theme does. A pre-ticked box made the long remember-me session (30 days idle, 180 days max in the
  realm) the default for every login, including one on a shared or borrowed machine.
- **The language switch** has a target of at least 44 × 44 CSS pixels on the sign-in and
  consent pages (REQ-UI-009). The sign-in page offers alternative sign-in methods only when
  at least one provider is visible. *`ExchangeE2eSupport` checks both controls on a phone.*
- **The buttons stay in view in a low window.** Below a height of 800 px the page takes less space around
  its headings, so that „Anmelden" and the button of the Discord login are in view without scrolling at
  1280 × 720 and 1366 × 650 px, as long as the page shows neither a message nor a known username. With
  one of them the Discord button can need scrolling. No text is left out, the page never starts above the
  window, and a message does not lie under the language switch. *Every device login of the E2E suite checks
  the title at 360 × 640 px, and the title and the sign-in button at 1280 × 540 px
  (`ExchangeE2eSupport.approveOnTheDevicePage`). Its realm has no Discord login, so nothing automated
  checks that button or a message.*
- **No inline event handler.** The three krt-theme forms carry no `onsubmit` attribute; the
  double-submit guard it held is not worth inline script on the page that handles a password.

**Acceptance**

- [x] `login.ftl`: `autocomplete="username"` / `"current-password"`, the hidden `credentialId`
  input, `readonly` username under `usernameHidden`, and `rememberMe` checked only via
  `login.rememberMe`.
- [x] No krt-theme login template carries an inline `onsubmit` handler.
- [ ] A real login in a browser with a password manager offers to save and later fills the
  credential. _(manual; no theme test harness exists.)_

**Enforced by:** review of the templates (the theme has no automated test harness; the Keycloak base
template is the reference); `ExchangeE2eSupport.approveOnTheDevicePage` for the low window · **Code:**
`keycloak-theme/krt-theme/login/login.ftl`, `login-otp.ftl`, `login-update-password.ftl`,
`resources/css/krt-login-v3.css` · **Related:** THEME-SEC-01 / THEME-SIMP-01 of the
2026-09 improvement audit

### REQ-SEC-068 — Each service reaches Redis as its own least-privilege ACL user

Redis holds the frontend's sessions — OAuth2 access **and refresh** tokens included — the live-sync
and notification fan-out, and the ingest handoff. Backend, frontend and ingest used to reach it as
one user, `default` (`~* &* +@all`), with one shared password, so a compromise of any one of them —
the internet-facing ingest gateway above all — was a compromise of every member's session. The
2026-07-10 incident (a `default` user left `nopass`) showed how quietly that user can go wrong
(APPSEC-04, improvement audit 2026-09-22).

**The rule:** every service authenticates as its own ACL user on each instance it reaches
(REQ-SEC-089), and each user can reach exactly what its service does there:

| Instance | User | Keys | Channels | Commands beyond `@connection` |
| --- | --- | --- | --- | --- |
| `redis-session` | `basetool-frontend` | `basetool:session:*` | `basetool:session:*`, the created-event pattern, `__keyevent@0__:del` / `:expired` | read, write, keyspace, hash, set, sorted set, string, pub/sub, transaction, `INFO`; no dangerous command, no `CONFIG` |
| `redis-shared` | `basetool-frontend` | `ingest:handoff:*` | `basetool:livesync:changed` / `:presence` | `GETDEL`, `PUBLISH`, `SUBSCRIBE`, `UNSUBSCRIBE`, `INFO` |
| `redis-shared` | `basetool-backend` | `exchange:*` | `basetool:livesync:changed`, `basetool:notify:published` | `PUBLISH`, `SUBSCRIBE`, `UNSUBSCRIBE`, `GET`, `SET`, `INFO` |
| | the same user, by an ACL selector | `traderoute:*` | none | `GET`, `SET`, `DEL`, `INCR`, `EXPIRE`, `PEXPIRE`, `SADD`, `SREM`, `SMEMBERS` |
| `redis-shared` | `basetool-ingest` | `ingest:*`, read-only `exchange:*` | none | `GET`, `SET`/`SETEX`/`PSETEX`, `INCR`/`INCRBY`/`DECRBY`, `ZADD`, `ZRANGE`/`ZRANGEBYSCORE`, `ZREM`, `ZSCORE`, `ZCARD`, `RPUSH`, `LPOP`, `EXPIRE`/`PEXPIRE`, `DEL`, `WATCH`/`UNWATCH`/`MULTI`/`EXEC`/`DISCARD`, `INFO`; no script |
| both | `monitoring` | none | none | only what `redis_exporter` sends: `PING`, `CLIENT SETNAME`/`SETINFO`, `COMMAND INFO`, `INFO`, `CONFIG GET`, `LATENCY LATEST`/`HISTOGRAM`; **not** `SCAN` or `RANDOMKEY`, which are not key-checked and would list every session id, nor `CLIENT TRACKING`/`LIST`/`KILL`/`PAUSE` or `SLOWLOG` |
| both | `admin` | all | all | all — the operator's, never in an application's environment |
| both | `default` | — | — | switched **off** at the end of the rollout |

- **The exchange's two key families** (ADR-0221, REQ-XCH-003/-008/-020/-023). The backend writes
  and reads the registry mirror and the revocation and deny-list keys under `exchange:*`
  (`exchange:registry`, `exchange:revoked:*`, `exchange:deny:*`) with `GET` and `SET`; ingest may
  only read them (`%R~exchange:*`), so the mirror never sits under `ingest:*`. ingest keeps its own
  exchange state under `ingest:*`: `INCR`, `INCRBY` and `DECRBY` for the daily write quotas,
  `ZADD`, `ZRANGE` / `ZRANGEBYSCORE`, `ZREM`, `ZSCORE` and `ZCARD` for the byte budget, `SET … NX`
  for the idempotency locks, and `WATCH`, `MULTI`, `EXEC`, `UNWATCH` and `DISCARD` for the
  optimistic transactions that check and record the budget, add to and refund a quota and release
  an idempotency claim atomically (`OptimisticTransactions`, ADR-0389). `WATCH` is key-checked like
  every other command.
- **The route jobs' key family** (ADR-0473, REQ-TRADE-039…042). The backend's replicas share the route
  jobs, their results, leases and budgets under `traderoute:*`; no other application user reaches it.
  The commands for it stand in a selector of the backend's user, so none of them that `exchange:*`
  does not need works on the registry's keys.
- **No user but `admin` may track keys.** `CLIENT TRACKING` in broadcast mode is not key-checked:
  a user holding it would be sent the name — for a session, the id — of every key written under a
  prefix. Every application user drops `client|tracking` and `client|caching` after its
  `@connection` grant, and `monitoring` is an allow-list of the exporter's own commands; the exporter
  runs with `REDIS_EXPORTER_EXCLUDE_SLOWLOG_METRICS`, because `SLOWLOG GET` returns command
  arguments.
- **The gateway's user runs no script** (ADR-0389). The Lua interpreter runs inside the server,
  where a fault in it reaches past the ACL, and the gateway is the internet-facing service.
  `redis-shared` only ever serves the gateway that sends transactions instead, so its template grants
  neither `EVAL` nor `EVALSHA` and `ACL DRYRUN` refuses both.
- **The rules are code.** `scripts/redis-session-users.acl.tmpl` and
  `scripts/redis-shared-users.acl.tmpl` are the single sources, one per instance;
  `render-redis-acl.py` renders each on the host with SHA-256 hashes (never a clear-text password)
  and refuses, naming variables only: a partial render, an unset `REDIS_DEFAULT_USER` (it has no
  default), one password under two variables — on one instance or across both —, an application
  user granted a key or channel outside its instance's prefixes (the session store:
  `basetool:session:` and the keyspace events; the shared Redis: `ingest:`, `exchange:`,
  `traderoute:`, the live-sync and notification channels), and a file without exactly one `default` line. The
  Testcontainers suites and the E2E stack load the same templates.
- **Merging changes nothing for the applications.** A service uses its own user only when its
  `REDIS_<SVC>_USERNAME` is set; empty, it sends a password-only `AUTH` with the shared
  `REDIS_PASSWORD`, which is `default`, exactly as before.
- **Except the gateway in production.** Under `prod` the ingest gateway refuses to start when
  `spring.data.redis.username` — `REDIS_USERNAME` in `application.yml`, which the compose file and
  `quadlet/env.d/ingest.env.tmpl` fill from `REDIS_INGEST_USERNAME` — is blank or `default`
  (`RedisUsernameGuard`): as `default` the internet-facing gateway could rewrite the exchange
  registry and delete the deny list and revocations, and the `%R~exchange:*` guarantee would come
  from the environment alone (security review G5, I3). Backend and frontend keep the fallback.
- **Nothing depends on the ACL state that must not.** The server carries `--notify-keyspace-events
  Egx`, and the health probe is an unauthenticated `PING` accepting `NOAUTH`.
- **A correctly configured service sends no command its user is refused — at startup included.**
  The frontend picks Spring Session's startup step from `spring.data.redis.username`: with none (or
  `default`) it runs the `CONFIG GET` / `CONFIG SET` of before (`TolerantKeyspaceNotificationsAction`,
  which still only logs a `NOPERM`); with its own user it sends a `PING` and **no `CONFIG`**
  (`ServerConfiguredKeyspaceNotificationsAction`). Either way an unreachable store or a refused
  credential fails the start (ADR-0084), and with
  `app.session.configure-keyspace-notifications=false` (the image build's AOT run) nothing is sent.
  So a refusal counted by `RedisAclDenials` is always a finding, never a restart. *(Added
  2026-09-25: until then the frontend's `CONFIG GET` was refused on every start under its own user,
  which production's `ACL LOG` showed as `config|get` for `basetool-frontend` after the rollout.)*
- A new key prefix or channel is a template change, re-rendered and `ACL LOAD`ed on the host.

**Acceptance**

- [x] Under the templates with `default` off, the frontend's real Spring Session repository
  stores, indexes, renames and deletes a session on `redis-session` and receives its created and
  deleted events; live sync publishes and receives on both channels of `redis-shared`; a handoff is
  consumed there; `SCAN` and `INFO` answer; neither instance grants the frontend the other's keys or
  channels. *`RedisAclFrontendIntegrationTest`.*
- [x] The backend's notification fan-out and live-sync channel work under its user; the gateway's
  real staging, cap eviction included, works under its user. *`RedisAclBackendIntegrationTest`,
  `RedisAclIngestIntegrationTest#stagingAndTheCapEvictionRunUnderTheIngestUser`.*
- [x] The gateway's user holds no command its code does not send: `ZREMRANGEBYSCORE` and `UNLINK`
  are refused on its own keys. *`RedisAclIngestIntegrationTest#commandsNoCodePathSendsAreRefusedOnItsOwnKeys`
  (security review G5, I4; the budget prunes with `ZRANGEBYSCORE` and `ZREM` in its transaction,
  keys are deleted with `DEL`).*
- [x] The gateway's budget, quota and claim steps run as optimistic transactions under its user on
  its own keys, and `WATCH` on a foreign key is refused; a key changed between read and `EXEC`
  discards the writes and the step runs again, and a failed step leaves the pooled connection
  without a watch or an open transaction.
  *`RedisAclIngestIntegrationTest#anOptimisticTransactionRunsUnderTheIngestUserOnItsOwnKeysOnly`,
  `OptimisticTransactionsRedisIntegrationTest`, `ExchangeStoreRedisIntegrationTest`.*
- [x] The gateway's user can run no script: `EVAL` and `EVALSHA` are refused.
  *`RedisAclIngestIntegrationTest#theIngestUserRunsNoScript`.*
- [x] The frontend's startup step under its own user leaves `acl_access_denied_cmd` unchanged and
  sends no `CONFIG`; under `default` it still sends `CONFIG GET`; switched off it sends nothing; a
  wrong password still fails it. *`RedisAclFrontendIntegrationTest`, `RedisSessionConfigTest`.*
- [x] `ACL DRYRUN` refuses, per user, every foreign key, foreign channel, `CONFIG`, `KEYS`,
  `FLUSHALL`/`FLUSHDB`, `SCAN` for backend, ingest and monitoring, and `ACL` for every non-admin user.
  *`RedisAclFrontendIntegrationTest#theSessionStoreAclMatrixHoldsForEveryUser` and
  `#theSharedAclMatrixHoldsForEveryUser`; `monitoring` keeps `CONFIG GET` by design and is refused
  `CONFIG SET`.*
- [x] On both instances `monitoring` is refused `CLIENT TRACKING`, `CLIENT LIST`, `CLIENT KILL`,
  `CLIENT PAUSE` and `SLOWLOG GET`, every application user `CLIENT TRACKING`, and the exporter
  scrapes every metric the alerts and dashboards read without one refusal.
  *`RedisAclFrontendIntegrationTest#theSessionStoreAclMatrixHoldsForEveryUser` and
  `#theSharedAclMatrixHoldsForEveryUser`; measured against `redis_exporter` v1.97.0 with `ACL LOG`
  empty.*
- [x] A password-only `AUTH` works while `default` is on and fails once it is off; on a host both
  instances prove it over TLS with their own admin password, which never leaves the container.
  *`RedisAclFrontendIntegrationTest`; `check-conformance.py` `redis-default-user-off`,
  `check-conformance.test.sh`.*
- [x] The renderer refuses an unset `REDIS_DEFAULT_USER`, one password under two variables of
  either instance and an application grant outside its instance's prefixes, and never prints a
  value. *`render-redis-acl.py --selftest`.*
- [x] Under `prod` the gateway refuses to start with a blank or `default` Redis username, read
  through the shipped `application.yml`; `dev` and `test` keep the fallback.
  *`RedisUsernameGuardTest`.*
- [x] The two committed E2E ACLs equal their templates rendered with the E2E passwords, and the E2E
  stack runs every application on its own user with `default` off.
  *`RedisAclFrontendIntegrationTest#theCommittedE2eAclsAreTheTemplates`, `E2eStackExtension`.*
- [x] Refusals are alerted on (`RedisAclDenials`). *`redis_acl_denials_test.yml`.*
- [x] Production runs every application on its own user with `default` off. _(2026-09-25, rollout
  steps 2–5 at ~15:47–15:51 UTC, owner-approved: six users; backend and frontend connected as their
  own users, ingest connects on demand; `REDIS_DEFAULT_USER=off` — an unauthenticated `PING` gets
  `NOAUTH`, a password-only `AUTH` gets `WRONGPASS … user is disabled`, the health check is
  healthy, `redis_up 1`.)_

**Known on 1.11.0, verified gone on production after the v1.12.0 deploy, 2026-09-25:** the 1.11.0 frontend's
`TolerantKeyspaceNotificationsAction` still issues `CONFIG GET` at every start, and the ACL refuses
it — two `ACL LOG` entries per start (`reason=command`, `config|get`, user `basetool-frontend`),
counted in `redis_acl_access_denied_cmd_total`; `RedisAclDenials` did not fire for it on
2026-09-25. The rule above (#2067) removes it. A release rollback to 1.10.0 or older now needs
`REDIS_DEFAULT_USER=on` first.

**Enforced by:** `RedisAclFrontendIntegrationTest` (real Spring Session, live sync, handoff, the
`ACL DRYRUN` matrix for all users, the committed E2E ACL, the startup step's refusal count),
`RedisSessionConfigTest`, `ServerConfiguredKeyspaceNotificationsActionTest`,
`RedisAclBackendIntegrationTest`,
`RedisAclIngestIntegrationTest`, `render-redis-acl.py --selftest` (`repo-lint.yml`), the E2E suite
(`docker-compose.e2e.yml`, `E2eStackExtension`, `IngestHandoffE2eTest`) ·
`monitoring/prometheus/tests/redis_acl_denials_test.yml` · **Code:**
`scripts/redis-session-users.acl.tmpl`, `scripts/redis-shared-users.acl.tmpl`,
`scripts/render-redis-acl.py`, `RedisSessionConfig.selectConfigureRedisAction`,
`ServerConfiguredKeyspaceNotificationsAction`, `TolerantKeyspaceNotificationsAction`, the three apps'
`spring.data.redis.username` · **Monitoring:** `RedisAclDenials` · **Runbook:**
[`deployment.md` → *The Redis ACL*](../deployment.md#the-redis-acl) · **ADR:** [ADR-0207](../adr/0207-each-service-reaches-redis-as-its-own-acl-user.md),
[ADR-0389](../adr/0389-the-ingest-gateway-runs-no-lua-in-redis.md),
[ADR-0388](../adr/0388-the-session-store-gets-a-redis-the-ingest-gateway-cannot-reach.md) ·
**Related:** REQ-SEC-025, REQ-SEC-089, REQ-OPS-018

### REQ-SEC-069 — The frontend is a confidential OAuth2 client whenever it holds a secret

The frontend is a server-side application and can keep a secret, so a captured authorization code
must not be redeemable without one (ADR-0001, audit findings M-6 and APPSEC-07). PKCE stays on: the
pattern is **PKCE + client secret**, never one instead of the other.

- **The secret decides the client type.** With `KEYCLOAK_FRONTEND_CLIENT_SECRET` set, the `keycloak`
  registration authenticates with `client_secret_basic`; without it (unset or blank) with `none`.
  Nothing else configures the method, so the two cannot disagree.
- **PKCE in both modes** (`ClientSettings.requireProofKey`), because Keycloak requires `S256` on
  `basetool-frontend`.
- **The switch signs nobody out.** A stored authorized client is refreshed with the registration the
  frontend runs with **now**, not the one it was stored under.
- **The secret never reaches the session store.** The stored authorized client carries an empty
  secret; the current one is put back on read.
- **The realm changes only on purpose.** The provisioner converges `basetool-frontend`'s client type
  only when `--frontend-client` names it, and when it switches the client to confidential it sets
  Keycloak's secret to the operator's value in the same update, never printing it.

**Acceptance**

- [ ] With a secret, the registration is `client_secret_basic` with that secret and PKCE required;
  without one, or with a blank one, it is `none` with PKCE required.
- [ ] A client stored under the public registration loads with the current confidential one, keeping
  its principal and tokens.
- [ ] The serialized session attribute holding the authorized client does not contain the secret.
- [ ] A provisioner run without `--frontend-client` changes neither type; `confidential` without the
  variable is refused and writes nothing; `confidential` with it switches once and never rewrites the
  secret; `public` switches back without sending one.
- [ ] Every E2E login goes through the confidential client.
- [x] Production rollout step 1: the frontend holds the secret. _(2026-09-25, owner-approved:
  `KEYCLOAK_FRONTEND_CLIENT_SECRET` generated on the host, frontend restarted, log `OAuth2 client
  'keycloak' is CONFIDENTIAL`.)_
- [x] Production rollout step 2: Keycloak's `basetool-frontend` is confidential with the same
  secret. _(2026-09-25 16:15 UTC, owner-approved: the provisioner's `--frontend-client confidential`
  dry run planned only `publicClient: true -> false` and the secret, `--apply` succeeded and a
  second run planned nothing; no `invalid_client` since and a fresh login works —
  [`OAUTH2_CONFIDENTIAL_CLIENT_MIGRATION.md`](../archive/OAUTH2_CONFIDENTIAL_CLIENT_MIGRATION.md).)_

**Enforced by:** `FrontendClientAuthenticationConfigTest` (Boot's real OAuth2 client
auto-configuration, both modes, blank secret) · `CurrentRegistrationAuthorizedClientRepositoryTest`
(the swap, the stripped secret, the serialized attribute) · `scripts/provision-keycloak-realm.test.sh`
cases 9–12 · the E2E suite (`realm-export.e2e.json`, `E2eStackExtension`, `BackendSeeder`) · **Code:**
`FrontendClientAuthenticationConfig`, `CurrentRegistrationAuthorizedClientRepository`,
`RedisSessionConfig#authorizedClientRepository`, `scripts/provision-keycloak-realm.py` ·
**Monitoring:** `FrontendLoginBroken` (`basetool_login_total{reason="provider_error"}` —
`invalid_client` at the token endpoint lands there) and `KeycloakLoginErrorSpike` catch a secret
mismatch · **Runbook:** [`OAUTH2_CONFIDENTIAL_CLIENT_MIGRATION.md`](../archive/OAUTH2_CONFIDENTIAL_CLIENT_MIGRATION.md)
· **ADR:** [ADR-0001](../adr/0001-frontend-confidential-oauth2-client.md),
[ADR-0202](../adr/0202-a-realm-is-brought-to-the-production-shape-by-a-provisioner-that-never-deletes.md)
amendment 2 · **Related:** REQ-SEC-001, REQ-SEC-012

### REQ-SEC-070 — Each internal service holds its own certificate, and clients trust only the CA

No internal service may hold another service's private key, and no internal client may trust a
certificate merely for being pinned (audit finding ING-SEC-04). The target shape, which the
production rollout reaches step by step:

- **One leaf per service** — backend, frontend, ingest, Keycloak — signed by a private CA and naming
  only that service's docker alias plus `localhost` / `127.0.0.1`. Minted by
  `scripts/workstation/mint-internal-tls.sh`, which **destroys the CA key** at the end of the run:
  nothing can be added to the set afterwards, and a rotation re-mints the whole set.
- **The CA never reaches a Basetool host.** Production and testing each get their own CA, minted on
  the owner's workstation only, through `scripts/workstation/mint-internal-tls-local.sh`: the JDK
  build image `docker/app/Dockerfile` pins, without a network, with a read-only root and no
  capabilities. The CA key lives only on that container's tmpfs, the mint refuses a work directory
  that is not a tmpfs mount point, and no file it writes holds the key. A host receives the CA
  certificate and the leaves alone; the Ansible role installs no mint tool and removes an old copy.
- **Clients pin the CA, not a certificate.** Every internal SSL bundle (`backend-trust`,
  `keycloak-trust`) reads `INTERNAL_TLS_TRUSTSTORE`, a CA-only truststore mounted at
  `/run/secrets/internal-truststore.p12`; Keycloak's SPI client for the Discord account-existence
  precheck (REQ-SEC-022) trusts the same store, mounted at the same path in the `prod` keycloak
  service and its Quadlet unit, with `KRT_BACKEND_TRUSTSTORE_PATH` and its password fixed in
  `docker-compose.yml`; the edge, every monitoring process, PostgreSQL, Redis and the PEM clients
  trust the CA through `ca.crt` beside their leaves (REQ-SEC-093).
- **Clients check the name.** With `INTERNAL_TLS_VERIFY_HOSTNAME=true` the frontend's backend client
  (`WebClientConfig`), its backend readiness probe (`BackendHealthIndicator`) and the ingest relay
  (`RestClientConfig`) verify the backend's hostname, which ADR-0204 §6 had switched off for the
  relay. The backend's Keycloak client, the edge, Prometheus and the blackbox exporter verified
  already. `dev` and `test` are unaffected. Both jars default the check to on
  (`app.ingest.verify-backend-hostname` and `app.http.verify-backend-hostname`, each
  `${INTERNAL_TLS_VERIFY_HOSTNAME:true}`), so a jar started outside compose or Quadlet under `prod`
  checks the name too (ING-SEC-04). The ingest `dev` profile sets `false` explicitly; the frontend's
  `dev` and `test` profiles trust any certificate and skip the check regardless of the switch.
- **Shipped in two releases.** The first was inert: every per-service mount fell back to the shared
  keystore and `INTERNAL_TLS_VERIFY_HOSTNAME` defaulted to `false`. The second — rollout step 3 —
  bakes the Quadlet units to `/etc/basetool/secrets/tls/<service>.p12` and the CA-only truststore and
  defaults the switch to `true`; it may only be promoted to a host where step 2 has run (runbook
  below). Compose stacks keep the fallbacks.
- **The committed test material has the same shape** (ADR-0139 amendment 1).

**Acceptance**

- [ ] The mint produces the CA certificate, a CA-only truststore and one keystore per service, and
  leaves no CA key anywhere; each leaf verifies for each of its own names and for no other service's.
- [ ] The mint refuses to run without a tmpfs work directory, and neither a keystore nor a PEM key it
  writes holds the CA key.
- [x] `check-conformance.py --sudo --only internal-ca-key-absent` passes on production and on
  testing: no private key under `/etc/basetool` belongs to a CA certificate there, and a key it
  cannot read fails the check. *Both hosts, 2026-12-07 (#3962).*
- [x] `check-conformance.py --sudo --only internal-tls-file-modes` passes on production and on
  testing: every PEM key belongs to the service user with mode 0640 or tighter, no keystore is
  readable by others or writable by its group, and no file of the material is writable beyond its
  owner. *Both hosts, 2026-12-07 (#3962).*
- [ ] With verification on, the relay and the frontend refuse a backend certificate that chains to
  the pinned anchor but does not name the host they dialled, and accept one that does; with it off
  both behave exactly as before; `dev` is unaffected either way.
- [ ] The frontend's backend readiness probe follows the same switch.
- [ ] With `INTERNAL_TLS_VERIFY_HOSTNAME` unset, the frontend and the ingest jar both verify the
  hostname; no `prod` profile file turns it off.
- [ ] With nothing configured, every Quadlet unit mounts the shared keystore at every new mount
  point; the deploy pre-flight refuses a release whose units mount any PKCS#12 the host lacks.
- [ ] The E2E stack serves each app on its own leaf, and the seeder reaches the backend through the
  CA-only truststore with the hostname checked.

**Production rollout (2026-09-25, owner-approved):** step 1 (`INTERNAL_TLS_VERIFY_HOSTNAME=true`,
all four services `Verification: OK` beforehand) ~15:40 UTC; step 2 (mint, the widened
truststore and `basetool-ca.crt` with two anchors) ~15:52 UTC, and with it the Keycloak SPI
truststore, which turned out never to have existed (REQ-SEC-022's production note); step 3 with
**v1.12.0** (#2036; promoted 17:39 UTC, deployed 17:38–17:44 UTC) — every service serves its own
leaf and all four verify against the CA alone with the name checked; step 4 17:58–18:03 UTC —
`basetool-ca.crt`, the internal truststore and the SPI truststore carry only the CA, and
`basetool-cert-expiry` reports the CA's expiry (2036). **Steps 0–4 are done: the target shape holds on
production.** The documented step-4 command failed on the root-owned truststore and was redone on
a working copy; the runbook now carries that form. A release rollback to 1.11.0 or older needs step
4 undone first. The
separate SPI truststore built in step 2 is replaced by Keycloak's mount of the internal truststore
(ADR-0051 amendment, 2026-11-13); its leftovers on the host are a one-time cleanup
([`deployment.md`](../deployment.md#one-time-cleanup-the-hand-built-precheck-truststore)).

**Enforced by:** `scripts/workstation/mint-internal-tls.test.sh` (`repo-lint.yml`) ·
`scripts/check-conformance.py` (`internal-ca-key-absent`, `internal-tls-file-modes`) · `scripts/host-scripts-manifest.test.sh`
(the role removes the retired mint script) · `RestClientConfigTest`
(ingest) · `IngestPropertiesTest` · `BackendHostnameVerificationTest` ·
`BackendHealthIndicatorHostnameTest` · `BackendHostnameDefaultTest` ·
`scripts/deploy.test.sh` (`scenario_podman_missing_per_service_keystore_refuses`) ·
`generate-quadlet.py --check` · `scripts/generate-quadlet.test.sh` (the keycloak unit mounts the
CA-only truststore and points the SPI at it) · the E2E suite (`docker-compose.e2e.yml`,
`BackendSeeder`) ·
**Code:** `scripts/workstation/mint-internal-tls.sh`, `scripts/workstation/mint-internal-tls-local.sh`,
`WebClientConfig`, `BackendHealthIndicator`,
`AppHttpProperties#verifyBackendHostname`, `RestClientConfig` (ingest),
`IngestProperties#verifyBackendHostname`, the `application-prod.yml` SSL bundles of all three apps,
`docker-compose.yml`, `scripts/generate-quadlet.py` (`PATH_VARS`), `scripts/deploy.sh`
(`keystore_mount_sources`), `scripts/backup.sh` · **Monitoring:** unchanged series — the blackbox
`https_internal` probes and the three app scrapes verify each service's name against `ca.crt`,
and `basetool-cert-expiry` reports the CA's and every PEM leaf's expiry from `/etc/basetool/secrets/tls`;
`KeycloakBackendTruststoreUnreadable` fires when Keycloak cannot load the store and
`KeycloakAccountExistenceProbeFailing` when the precheck cannot reach or trust the backend
(REQ-SEC-022) ·
**Runbook:** [`deployment.md` &rarr; Internal TLS](../deployment.md#internal-tls-per-service-certificates-from-a-private-ca)
· **ADR:** [ADR-0211](../adr/0211-each-internal-service-holds-its-own-leaf-from-a-private-ca.md) · **Related:** REQ-SEC-014, REQ-OPS-016, REQ-OBS-008, REQ-INGEST-001

### REQ-SEC-072 — A member may store their RSI handle, and only they and ADMIN see it

A member MAY store **one RSI handle** on their own profile. It exists so a connected application can
ask whether a game log belongs to the signed-in member (REQ-XCH-031) and warn before an alt account's
data lands on the main profile; the Basetool never discloses the stored handle to such a client.

- **Shape and uniqueness.** Optional; 3 to 60 letters, digits, underscores or hyphens (the RSI
  handle alphabet), trimmed, a blank value clears it. **Unique across members, case-insensitively**
  (`ux_app_user_rsi_handle_lower`), so one handle is never attached to two profiles — and, since it
  is a spelling the erasure matches on (below), it may not be another account's username or display
  name either, nor may a display name be another account's RSI handle. The member's **own** username
  is allowed, and is the common case.
- **Who edits, who sees.** Only the member, on their own profile (`/api/v1/users/me/rsi-handle`;
  the app gets the same field with WP 1.5). `ADMIN` reads it on the member page
  (`GET /api/v1/users/{id}/rsi-handle`), read-only, for support on a mismatch. It is in **no shared
  DTO**: no peer, officer or logistician view carries it.
- **Never disclosed by accident.** Not in a log line (`User.toString` excludes it), not in an audit
  payload, and the refusal of a taken handle (`409 DUPLICATE_ENTITY`) never names it — the member
  learns *that* it is taken, not by whom.
- **A name spelling** (owner decision 2026-09-26). `HandleSpellings` lists it beside username,
  display name and Discord guild nickname, so the Personensuche finds it (REQ-SEC-060), the export
  lists it in the member's account section and scrubs it from other members' free text
  (REQ-SEC-058), and a granted erasure anonymises its occurrences in the handle snapshots
  (REQ-SEC-062); the column itself goes with the account row (REQ-SEC-061).
- **Account merge** (REQ-SEC-046): the source's handle moves onto a survivor that has none;
  otherwise the survivor's wins and the source's is dropped.

**Acceptance criteria**

- [x] A member stores, reads and clears their own handle; the response carries the new user-row
  version.
- [x] A handle another account carries in any case, or another account's username or display name,
  is refused with `409 DUPLICATE_ENTITY`, and the response does not contain it; a concurrent claim
  that slips past the check hits the unique index and is refused the same way.
- [x] A handle outside the shape is refused (`400` from the backend, `422 VALIDATION` from the web
  relay before the backend); the schema refuses it too.
- [x] `ADMIN` reads a member's handle; an officer is refused `403`; the shared user record does not
  carry it.
- [x] The merge carries a lone handle onto the survivor and drops the source's when both carry one.
- [x] The profile card saves in place (REQ-FE-001), with a no-script form post beside it.

**Enforced by:** `UserServiceRsiHandleTest`, `UserRsiHandleIntegrationTest`,
`UserAccountMergeServiceTest`, `HandleSpellingCoverageTest`, `PersonSearchCoverageTest`,
`HandleErasureCoverageTest`, `DataExportScrubCoverageTest`, `ProfileRsiHandleMvcTest`, `MemberManagementControllerTest`,
`ProfileRsiHandleInPlaceE2eTest` · **Code:** `V246__add_rsi_handle_to_app_user.sql`, `User`,
`UserService#updateUserRsiHandle`, `UserRepository#existsOtherAccountWithName`, `UserController`,
`UserAccountMergeService`, `HandleSpellings`, the `PersonMentionSource` sources, the
`PersonalDataExportSection` participants, `HandleErasureCoverage`, frontend `ProfileRsiHandleProxyController`, `ProfileController`,
`MemberManagementController`, `identity/profile.html`, `profile.js`, `identity/member-edit.html` · **Record:**
[`docs/privacy/processing-activities.md`](../privacy/processing-activities.md) (A1) · **Related:**
REQ-XCH-031, REQ-SEC-046, REQ-SEC-058, REQ-SEC-060, REQ-SEC-061, REQ-SEC-062

### REQ-SEC-077 — A request body never carries what the server manages

> **JobOrder money commands:** The Bank-free command bodies carry the chosen action, selected
> references, economic terms and observed revisions. The server determines effective balances,
> authority, lifecycle and history. A connected correction names the original operations and their
> revised terms. The server derives the resulting balances and any reciprocal purpose leg.
> See [aUEC orders](orders-auec.md).
>
> The existing paragraphs and verification references below describe the current implementation baseline.

Mass assignment is closed by structure, not by the care of each mapper:

1. **No type is both returned and bound.** A type a handler returns — directly or inside
   `ResponseEntity`, `PageResponse`, `List` or another generic — is never a `@RequestBody` type. A
   dual-use type turns every read field added later into a writable one.
2. **A request type carries no server-managed component.** Neither a body type nor any project type
   nested in one declares the owner (`owner`, `ownerId`, …), an `owning…` component, a component
   naming an org unit, a creation or modification timestamp or a `…SyncedAt`, or a `status` unless
   every path binding the type ends in `/status` (a transition endpoint). The body type itself
   declares no `id`: the identity of the written row comes from the path or the server. A nested
   `id` names a referenced row and is allowed.
3. **Every body is validated** (REQ-API-015).

Two reviewed lists hold today's deliberate exceptions, and a stale entry fails the build:

- **Thirteen dual-use types**, kept because a split would have renamed an OpenAPI schema the Android
  app consumed, which the modularisation's Phase 0 forbade. With the app discontinued (ADR-0269) that
  reason has lapsed, and each entry is a split that is now allowed rather than a fixed exception:
  `BereichDto`, `FrequencyTypeDto`, `JobTypeDto`,
  `LocationDto`, `MaterialCategoryDto`, `MaterialDto`, `OrganisationsleitungDto`,
  `RefineryOrderDto`, `RefiningMethodDto`, `SpecialCommandDto`, `SquadronDto`, `StarSystemDto`,
  `TerminalDto`. Each entry names which of its server-managed components a MockMvc test proves
  unwritable — a forged `id` naming another existing row neither overwrites that row on create nor
  retargets an update; the refinery order's forged owner (outside the caller's units), owning
  Staffel and create status are not persisted; a terminal update writes only `hidden` — and which
  are deliberate client input, with the check that validates each. The guard refuses an entry whose
  components and proof do not match, so the exception is proven safe rather than frozen. The split
  follows each domain's API cut (ADR-0060).
- **Reviewed client inputs:** components that look server-managed but are a validated choice — the
  create-time owning unit resolved by `OrgUnitStampingService.resolveOrgUnitForPickerOutputNullable`,
  `resolveOrgUnitForUnitOwnedAggregate` or `resolveOrgUnitForAdminOnBehalf` (REQ-ORG-004), a move or rebook target, the job order's processing and customer unit, a bank
  counterparty, an ADMIN's hierarchy choice, and the lifecycle `status` of the mission
  and operation sections, each with its reason.

A new request type complies with no exception.

**Acceptance**

- [x] No type beyond the thirteen is returned and bound (573 handlers, 161 body types today,
  floors).
- [x] No request type declares a server-managed component beyond the reviewed inputs.
- [x] Every dual-use entry accounts for each server-managed component, and
  `DualUseRequestBodyProofTest` holds a proof per type.
- [x] Each rule fails on planted fixtures: a returned-and-bound DTO, `id` / `ownerId` /
  `createdAt` / `status` on a body, a `status` outside `/status`, a nested `owningOrgUnitId`, and a
  stale list entry; a `status` on a `/status`-only type and a nested `id` pass.

**Enforced by:** `MassAssignmentGuardTest`, `MassAssignmentGuardRules`,
`DualUseRequestBodyProofTest`, `RefineryOrderServiceLifecycleTest`
(`clientSuppliedServerManagedFields_areIgnoredOnCreate`) · **Related:** REQ-API-002, REQ-API-015,
REQ-ORG-028, REQ-SEC-005, ADR-0060

### REQ-SEC-078 — Every write lies inside the CSRF exemption, and nothing is mapped outside the served surface

Cookie CSRF is armed on the backend chain in every profile but `test`, and exempts only the
bearer-only surface (`SecurityConfig.CSRF_EXEMPT_PATHS`: `/api/v1/**`, `/internal/**`,
`/actuator/loggers/**`, ADR-0144). A write mapped anywhere else is refused with `403` in production
while every test passes, because the `test` profile disables CSRF. So:

- Every mapping that answers `POST`, `PUT`, `PATCH` or `DELETE` — in every request-mapping
  registry, the actuator's included — MUST pass the **real, armed** CSRF filter without a token. The
  check selects the security chain the way `FilterChainProxy` does: `/actuator/prometheus` has a
  chain of its own (`MonitoringScrapeSecurityConfig`), everything else the main chain.
- No mapping exists outside `/api/**`, `/internal/**` and `/actuator/**`, except `/error` and
  springdoc's `/v3/api-docs` and `/v3/api-docs.yaml` (`ADMIN`-only, disabled under `prod`).
- The one reviewed write outside the exemption is `/error`: it answers every verb but is reached
  only by the container's error dispatch, after the original request passed the chain.

> [!note] Amended 2026-10-17 (ADR-0271, #2673) — the CSRF half of this gate has no subject left
> With CSRF off unconditionally there is no exemption to measure every write mapping against, so
> `CsrfExemptionCoverageTest` and `SecurityConfigCsrfExemptionTest` are removed. The finding
> underneath survives and keeps its test: a mapping outside `/api`, `/internal` and the actuator is
> reached by none of the path-scoped filters and by no matcher anyone reviewed, which
> `ServedSurfaceCoverageTest` still asserts over the real handler mappings. What replaces the CSRF
> assertion is the precondition it stood for, in `SecurityChainBearerOnlyTest` (REQ-SEC-044).

**Acceptance**

- [x] The 583 mappings of every registry lie inside the surface; a planted `/legacy/write` is
  reported (`PathControlInventoryTest`).
- [x] The 331 write mappings are still selected, so the inventory is not silently empty
  (selection floor 331).
- [x] The main chain holds no ambient credential and creates no session
  (`SecurityChainBearerOnlyTest`).

**Enforced by:** `ServedSurfaceCoverageTest`, `PathControlInventoryTest`,
`SecurityChainBearerOnlyTest`, `ActuatorLoggersAccessTest` · **Code:** `SecurityConfig`,
`MonitoringScrapeSecurityConfig` · **Decision:** ADR-0144, ADR-0271

### REQ-SEC-079 — Every rate-limit rule names a real operation

The per-IP rules (`app.rate-limit.rules` in `application.yml`), the stream connect the
per-subject budget counts (`SubjectRateLimitingFilter.SSE_CONNECT`; the app's `LIVE_SYNC_CONNECT`
went with the bridge, ADR-0274) and the export segments (`SubjectRateLimitingFilter.EXPORT_SEGMENTS`) are keyed on paths. A path that moves
without its rule keeps the rule configured and applying to nothing. So every path of every rule
MUST match at least one operation of the real dispatcher that answers one of the rule's verbs, both
stream connects MUST be `GET` operations, and every export segment MUST occur in at least one
operation's path.

The rule `participant-mutations` listed `/api/v1/missions/*/participants` beside
`/api/v1/missions/*/participants/**`; no operation answers the bare path with a write, and the
second pattern already matches it, so the first was removed without a change in behaviour.

**Acceptance**

- [x] Every path of the four rules matches an operation with one of its verbs (floor: 4 rules).
- [x] Both stream connects and all six export segments name real operations.
- [x] A planted rule path, a rule whose verbs no matching operation answers, and a planted export
  segment are each reported (`PathControlInventoryTest`).

**Enforced by:** `RateLimitRuleCoverageTest`, `PathControlInventoryTest` · **Code:**
`application.yml` (`app.rate-limit`), `RateLimitingFilter`, `SubjectRateLimitingFilter` ·
**Related:** REQ-SEC-023, REQ-SEC-033

### REQ-SEC-080 — Gate exemptions are exact sets of real paths

> [!note] Corrected 2026-11-12 — the acting-member set is not counted
> The acting-member bullet counted seventeen paths; `ActingMemberFilter.ACTING_PATHS` holds 29 and
> grows with every exchange mapping, so the bullet names the set by its rule, and
> `FilterExemptionSetsTest` pins the list.

> [!note] Amended 2026-11-12 (ADR-0269) — the version policy leaves both exemption lists
> `GET /api/v1/app/version-policy` is removed with the app floor (REQ-API-020, superseded), so the
> pending-approval and the terms-acceptance lists below no longer name it; each is the set its
> filter holds.

Three filters decide by path which requests they leave alone, and each list MUST be an exact set of
literal paths, each naming a real mapping:

- **Pending approval and role-less** (`PendingApprovalAccessFilter`):
  `/api/v1/users/me/registration-status`, `/api/v1/terms/document`.
- **Terms acceptance** (`TermsAcceptanceGate.EXEMPT_PATHS`): `/api/v1/terms/document`,
  `/api/v1/terms/status`, `/api/v1/terms/acceptance`, `/api/v1/users/me/registration-status`.
  This replaced the patterns `/api/v1/terms` and `/api/v1/terms/**`, under which a future
  `/api/v1/terms/admin` would have escaped the gate; for the three mappings under `/api/v1/terms`
  the behaviour is identical.
- **Acting member** (`ActingMemberFilter.ACTING_PATHS`): the exchange paths the ingest gateway may
  act on; every mapping under `/api/v1/exchange` is one of them.

A new mapping under `/api/v1/terms` fails the test until it is listed as exempt or as gated by
consent.

**Acceptance**

- [x] Each of the three sets equals its pinned list exactly, every entry is a literal and names a
  mapping.
- [x] Every mapping under `/api/v1/terms` is decided; a planted `/api/v1/terms/admin` is reported
  (`PathControlInventoryTest`) and refused by the terms gate (`TermsAcceptanceGateTest`).

**Enforced by:** `FilterExemptionSetsTest`, `TermsAcceptanceGateTest`,
`PathControlInventoryTest`, `AnonymousSurfaceSweepTest` · **Code:** `PendingApprovalAccessFilter`,
`TermsAcceptanceGate`, `SessionGateAccessFilter`, `ActingMemberFilter` · **Related:** REQ-SEC-017, REQ-SEC-028,
REQ-SEC-053, REQ-XCH-009

### REQ-SEC-081 — The external-integration clients reach external addresses only

The backend's clients for third parties (UEX and SC Wiki) are built from the `externalRestClientBuilder`
of `RestClientConfig`. Its JDK client carries Spring Boot's `InetAddressFilter.externalAddresses()`,
which checks the address a name resolves to before a connection is opened and refuses loopback,
private, link-local and other special-purpose ranges with a `FilteredHostException`; the fail-soft
fetch counts it like any other transport error. The client follows no redirect. The unqualified,
primary builder, which the Keycloak admin client uses, has no filter: the internal clients must reach
internal hosts. A base URL pointing at an internal host therefore stops working for UEX and SC Wiki.

Each of the two clients also carries `@ConcurrencyLimit` at class level (UEX 4, SC Wiki 2, the maximum
pool size of its executor), enabled by `AsyncConfig`; further callers wait. The find-or-create retry
stays an explicit loop, not an annotation.

**Acceptance**

- [x] The external builder refuses a connection to a loopback address and the primary builder still
  reaches it (`RestClientConfigTest`).
- [x] The external request factory follows no redirect (`RestClientConfigTest`).
- [x] Calls in flight through the UEX client never exceed its limit, and both clients declare theirs
  (`ExternalClientConcurrencyLimitTest`).

**Enforced by:** `RestClientConfigTest`, `ExternalClientConcurrencyLimitTest` · **Code:**
`RestClientConfig`, `AsyncConfig`, `UexClient`, `ScWikiClient` · **Related:** REQ-OBS-009, ADR-0204

---

**The image artifact carries the same constructor selection.** The shared application Dockerfile
copies root `lombok.config`; that file is a shared image-reuse input. The backend image build runs
`VerifyExternalClientArtifact.java` against its actual boot jar and refuses either external client
without the `externalRestClientBuilder` constructor qualifier. Internal-client routing, origin,
TLS and timeouts retain their existing contracts.

### REQ-SEC-082 — Admin accounts need a second factor, and the realm's session windows are one reviewed file

Three realm-wide hardening steps of [`KEYCLOAK_HARDENING_RUNBOOK.md`](../archive/KEYCLOAK_HARDENING_RUNBOOK.md)
(D-26 of the modularisation plan) are code, not console clicks: `scripts/harden-keycloak-realm.py`,
dry run by default, with a rollback file, never deleting.

- **OTP for holders of `Admin` (step 11).** The realm binds a copy of the built-in browser flow,
  `browser-admin-otp`, whose `forms` flow ends in a conditional sub-flow: the user holds the realm
  role `Admin` **and** no OTP was presented in this login yet **and** an OTP Form is required. An
  admin with a device is asked once, by the built-in second-factor step; an admin without one is
  made to set one up at that login. The required action **Configure OTP** is registered and enabled
  (without it such an admin is refused with *credential setup required*). The Discord identity
  provider's *post login flow* is a small top-level flow of its own, never the browser copy: a
  brokered login must not run the username and password pages again. It holds a **required
  *Allow access*** step followed by the conditional block (`Admin` role, OTP Form). The *Allow
  access* step is load-bearing: Keycloak fails a flow whose only entry is a conditional sub-flow
  that does not apply, which would refuse every Discord login of a member with *invalid username
  or password*, and an *alternative* beside the block is ignored.
- **The access token names the second factor (`amr`).** Every OTP Form of `browser-admin-otp` (the
  Admin OTP block and the built-in second-factor sub-flow the copy brings, at any depth) and of
  `post-broker-admin-otp` carries an authenticator config with `default.reference.value` = `otp`
  and `default.reference.maxAge` = the `ssoSessionMaxLifespan` of the `active` profile of
  `keycloak/session-windows.json`; a new config is named `amr-otp-<execution id>`, because Keycloak
  refuses a second config of the same alias in a realm. `basetool-frontend` carries the protocol
  mapper `amr` (`oidc-amr-mapper`, access token only, not the ID token), written by the provisioner
  (REQ-OPS-033). Keycloak records a completed OTP Form in the SSO session, so the access token of a
  login that answered the code names `otp` in `amr`, and so does every token of a later login in the
  same session by cookie and every refresh, until the session's maximum lifespan: the owner chose no
  shorter freshness limit. The login at which an admin sets the device up names no `otp`: the
  required action *Configure OTP* completes no OTP Form, so only the next login does. The Admin
  Console shows no settings for the OTP Form; kcadm reads the configs
  (`authentication/flows/<flow>/executions`, `authentication/config/<id>`).
- **A client whose sign-in cannot present an OTP carries a hardcoded `amr: ["otp"]`**
  (`amr-hardcoded-otp`, `oidc-hardcoded-claim-mapper`, access token only). Two clients do: the
  testing host's seed client `basetool-seed`, because `seed-admin` signs in by password grant, which
  runs no OTP Form (REQ-OPS-050); and `basetool-frontend` of the generated E2E and sandbox realms,
  because their admins have no OTP device. No production client carries it: the provisioner gives it
  only to the client `--seed-client` manages, which it refuses for a production origin, and the test
  realms carry it in place of the `amr` mapper.
- **The realm role `Admin` is the OTP marker only** ([ADR-0355](../adr/0355-roles-are-held-in-the-basetool-database.md)
  *Amendment 3*). The Basetool authorises from `user_roles` and never reads it; the realm keeps the
  role, and the provisioner never deletes it and lists a realm without it as a manual step.
- **The Basetool keeps the marker in step with its own `Admin`** (ADR-0355 *Amendments 5 and 6*).
  `KeycloakAdminOtpMarker` maps the realm role to a member after every committed role change that
  leaves them holding `Admin` and removes it otherwise, and after every roster sync it maps it to
  every `Admin` holder who lacks it, the bootstrap grant included. It works through the member's own
  role mappings (`/users/{id}/role-mappings/realm`, its `available` list for the role's id): it
  reads them with `backend-service`'s `view-users`, writes them with its `manage-users`, writes only
  when the mapping changes, and calls no realm role endpoint, which would need `view-realm`. So it
  never lists the role's holders, and a holder without the Basetool's `Admin` keeps the marker until
  their next role change; that only adds an OTP prompt and confers nothing. It runs only while the
  Keycloak sync is enabled. A failed call is logged and counted in
  `basetool_admin_otp_marker_writes_total{outcome="failure"}`, an `Admin` holder the sync could not
  map the marker to is `basetool_admin_otp_marker_drift`, and `AdminOtpMarkerOutOfStep` alerts on
  either; the next sync, or *Jetzt synchronisieren*, retries.
- **The Basetool grants Admin only with an attested second factor
  ([ADR-0427](../adr/0427-admin-rights-require-a-second-factor-the-identity-provider-attests-in-the-token.md)).**
  The stored `Admin` confers `ROLE_ADMIN` and the permissions only it grants only when the access
  token's `amr` claim (RFC 8176, a JSON array) lists `otp`; Keycloak's AMR mapper on
  `basetool-frontend` writes it once the OTP step ran. Without it
  `CustomJwtGrantedAuthoritiesConverter` assembles the authorities from the other stored roles and
  the memberships they unlock, and adds the marker `ADMIN_SECOND_FACTOR_REQUIRED` (no `ROLE_`
  prefix, matched by no gate); an admin holding nothing else carries the marker alone, never
  `ROLE_NO_ROLE`; each such assembly counts
  `basetool_admin_second_factor_withheld_total` (REQ-OBS-011). The bank's actor of such a caller
  drops `Admin` as the exchange path does (`BankActors#ofCaller`). The bootstrap grant follows the
  same rule. No freshness limit applies: the session's login counts until the session ends. The
  ingest gateway's acting-member path reads no member token and never keeps `Admin` (REQ-XCH-009).
- **The step-up.** While the marker is present, `/api/v1/users/me` lists the roles and permissions
  without `Admin`, so the web's role sync shows no admin surface, and `/me/capabilities` and
  `/me/layout` carry `adminSecondFactorRequired`. The page head and the start page then show a
  warning alert, *Deine Administrationsrechte gelten nur nach einer Anmeldung mit dem zweiten
  Faktor*, with the action *Mit zweitem Faktor anmelden*, a link to
  `/oauth2/authorization/keycloak?step_up=second-factor`. For exactly that value the frontend adds
  `prompt=login`, Keycloak authenticates again and runs the admin OTP step, and the first request
  after the login reads the roles again instead of waiting for the next resync.
- **Forgot password (step 2).** The switch and the realm's own SMTP sender are one decision: a link
  that cannot be answered with a mail is not offered. The reset page (`login-reset-password.ftl`)
  asks for the e-mail address or the username and tells a Discord-registered user that the username
  is the Discord username, not the server nickname or display name, and that the values of the first
  sign-in count: the `discord` provider imports username and e-mail once (`syncMode` `IMPORT`,
  ADR-0262) and Keycloak's reset looks the user up by exactly those two.
- **Session windows (step 12).** The four SSO windows are `keycloak/session-windows.json`, profile
  `active`. The realm provisioner and the hardening script read the same file, so neither puts the
  other's numbers back.

**Acceptance**

- [x] On a real Keycloak 26.8 with the sandbox realm, after the script: an admin without a device is
  forced to set one up and the login then completes; the next login asks for the code, once; a wrong
  code is refused; a member signs in with the password alone; a second admin is forced too
  (`harden-keycloak-realm.integration.py`).
- [x] The same run: the realm carries the session windows of the chosen profile, and "Forgot
  password" hands a reset mail with an action token to the realm's SMTP sender (a test sink).
- [x] A dry run changes nothing and writes no rollback file; a second run finds nothing to do; a
  broken or misplaced block is repaired, not duplicated; `--rollback` binds the built-in flow again,
  restores the windows and unbinds the post login flow, and deletes no flow
  (`harden-keycloak-realm.py --selftest`, run in CI by `keycloak-provisioner.yml`).
- [x] The identity-provider update (bind and rollback of the post login flow) and the Configure OTP
  update are sent in merge mode (`kcadm -m`), because Keycloak rebuilds both objects from the body
  and refuses a body without `providerId` or `alias`; the realm updates stay plain partial bodies.
  The self-test models that refusal (`harden-keycloak-realm.py --selftest`).
- [x] The provisioner's session windows are the file's `active` profile
  (`harden-keycloak-realm.py --selftest`).
- [x] The post login flow carries a required *Allow access* in front of the Admin OTP block; a
  realm without it is reported by the dry run and repaired by `--apply`, and the self-test's model
  of Keycloak's flow evaluation lets a member's brokered login through and asks an admin for the
  code (`harden-keycloak-realm.py --selftest`; the flow's shape on a real Keycloak:
  `harden-keycloak-realm.integration.py`).
- [x] The provisioner keeps the realm role `Admin` and names a realm without it as a manual step
  (`provision-keycloak-realm.test.sh`, sections 4c and 4d).
- [x] A requirement change sends the execution's priority along: Keycloak 26.8 sets a priority the
  body does not name to 0, which tied the post-broker flow's *Allow access* with the block and left
  their order to the database. A block that is not last, or ties with another entry, gets a
  priority above every other entry of its flow, which also repairs a tie an earlier run left; a
  *lower priority* step would swap two equal priorities and move nothing. The self-test's model
  orders entries by priority as Keycloak does (`harden-keycloak-realm.py --selftest`); on a real
  Keycloak 26.8 a fresh build verifies clean, and a block tied with *Allow access* is reported and
  repaired (`harden-keycloak-realm.integration.py`).
- [x] Every OTP Form of both flows, the built-in second-factor one two levels down included, carries
  the `otp` reference for the `active` session maximum, whatever profile step 12 applies; the dry
  run names each OTP Form whose config is missing or wrong and writes nothing; a missing config is
  created, a wrong value or max age is corrected in the same config without losing its other keys,
  and a second run plans nothing; `--rollback` removes a config the run created and puts a changed
  one back, and a rollback file written before the references were managed leaves them alone
  (`harden-keycloak-realm.py --selftest`; the model refuses a second config of the same alias, as
  Keycloak does).
- [x] On a real Keycloak 26.8 with the sandbox realm and the provisioner's `amr` mapper on
  `basetool-frontend`: each OTP Form of both flows carries the reference; an admin's login that
  answered the code yields an access token whose `amr` contains `otp`, and a later login in the same
  SSO session by cookie and a refreshed token still contain it; the login that set the device up
  does not; a member without a device gets none; the sandbox realm's hardcoded claim gives a
  member's frontend token `amr: ["otp"]` (`harden-keycloak-realm.integration.py`).
- [x] `basetool-frontend` carries the `amr` mapper for the access token only; a frontend without
  it, or with one that also feeds the ID token, is planned and corrected; no client of the
  production shape carries a hardcoded claim; with `--seed-client` the seed client carries
  `amr-hardcoded-otp`, and one created before it gets exactly that mapper planned
  (`provision-keycloak-realm.test.sh`, sections 2, 21 and 27).
- [x] Both generated test realms' `basetool-frontend` carry the hardcoded claim, and a realm without
  it fails the builder (`build-sandbox-realm.py --selftest` and `--check`, `repo-lint.yml`).
- [ ] Production and the testing host carry the `amr` mapper and the references before the release
  whose backend grants Admin only to an access token naming `otp` in `amr`: an owner-gated
  provisioner run and step 11 run per host
  ([`deployment.md` → *Admin OTP in the access token*](../deployment.md#admin-otp-in-the-access-token-amr)).
- [x] A committed role change maps the realm role `Admin` to a member who holds the Basetool's
  `Admin` and removes it from one who does not; the roster sync maps it to every missing admin and
  removes it from every other holder; a failed Keycloak call is counted, never thrown, and a
  disabled sync writes nothing (`KeycloakAdminOtpMarkerTest`, `KeycloakServiceTest`,
  `UserSyncServiceTest`, `admin_otp_marker_test.yml`).
- [ ] A login that comes in through Discord is gated: **not testable in the repository** (the test
  realm has no real Discord provider, only a disabled stand-in the bind is exercised on); the owner checks it at the production run
  ([`OWNER_STEPS_2026-10.md`](../archive/OWNER_STEPS_2026-10.md) § 7).
- [x] A token of an admin whose `amr` lists `otp` carries `ROLE_ADMIN`; one without `amr` carries
  neither `ROLE_ADMIN` nor a permission only the Admin role grants, but the marker; an admin who is
  also a KRT Member keeps the membership-derived authorities; an admin holding nothing else gets
  the marker, not `ROLE_NO_ROLE`; the acting-member assembly keeps every stored role; the two tokens
  of one session are separate cache entries (`CustomJwtGrantedAuthoritiesConverterTest`).
- [x] With the marker, `/api/v1/users/me` drops the Admin role's name and its permissions, and the
  capabilities and the layout answer carry `adminSecondFactorRequired` (`UserProfileControllerTest`,
  `MeControllerTest`); the bank's caller actor drops `Admin`, another member's does not
  (`DatabaseBankActorsTest`, `BankCallerTest`).
- [x] The web shows the notice with the step-up link only while the flag is set
  (`AdminStepUpNoticeRenderTest`, `DashboardRenderMvcTest`, `CapabilityFlagsAdviceTest`); the
  authorization request carries `prompt=login` for exactly `step_up=second-factor`
  (`KeycloakAuthorizationRequestCustomizerTest`); a login drops the role-sync stamp
  (`RoleResyncOnLoginSuccessHandlerTest`).
- [ ] Production: an admin's access token after the hardening run carries `"amr":["otp"]`, and
  after the release the admin surfaces stay available to an admin who signed in with the OTP —
  checked by the owner at the release
  ([`deployment.md` → *Admin needs the second factor in the token*](../deployment.md#admin-needs-the-second-factor-in-the-token-adr-0427)).

**Enforced by:** `scripts/harden-keycloak-realm.py --selftest`,
`scripts/harden-keycloak-realm.integration.py` (needs Docker; run before changing the script),
`scripts/provision-keycloak-realm.test.sh`, `scripts/build-sandbox-realm.py --selftest` and
`--check`, `KeycloakAdminOtpMarkerTest`, `admin_otp_marker_test.yml`,
`CustomJwtGrantedAuthoritiesConverterTest`, `BootstrapAdminLoginIntegrationTest`,
`UserProfileControllerTest`, `MeControllerTest`, `DatabaseBankActorsTest`, `BankCallerTest`,
`AuthHelperServiceTest`, `AdminStepUpNoticeRenderTest`, `DashboardRenderMvcTest`,
`CapabilityFlagsAdviceTest`, `KeycloakAuthorizationRequestCustomizerTest`,
`RoleResyncOnLoginSuccessHandlerTest` · **Code:** `scripts/harden-keycloak-realm.py`,
`scripts/keycloak/session-windows.json`, `scripts/keycloak/hardening_probe.py`,
`scripts/provision-keycloak-realm.py` (`AMR_MAPPER`, `HARDCODED_OTP_AMR_MAPPER`),
`scripts/build-sandbox-realm.py`, `identity/internal/KeycloakAdminOtpMarker`,
`KeycloakService#grantRealmRole` / `#revokeRealmRole` / `#realmRoleHolders`,
`CustomJwtGrantedAuthoritiesConverter`, `Roles`, `UserDtoRedaction`, `UserProfileController`,
`MeController`, `BankActors`, `BankCaller`, `KeycloakAuthorizationRequestCustomizer`,
`RoleResyncOnLoginSuccessHandler`, `CapabilityFlagsAdvice`, `kernel/fragments/admin-step-up.html` ·
**Related:** REQ-SEC-052, REQ-SEC-053, REQ-SEC-088, REQ-OPS-033, REQ-OPS-050, ADR-0159, ADR-0202,
ADR-0427,
[`OWNER_STEPS_2026-10.md`](../archive/OWNER_STEPS_2026-10.md)

---

The OTP setup QR image gets its meaningful alternative text from the theme's DE/EN message bundles;
assistive technology receives the selected language without changing the setup flow.

### REQ-SEC-083 — The generic settings key store is read by ADMIN only

`GET /api/v1/settings` and `GET /api/v1/settings/{key}` expose the raw `system_setting` rows with
their optimistic-lock versions. They carry `hasRole('ADMIN')`, like the write `PUT
/api/v1/settings/{key}` (owner decision of 2026-10-11, wave 6 of the API cut). The reads were
member-readable only because the Android app took the two job-order age thresholds from them, until
app 19 moved to the typed `GET /api/v1/orders/settings`. The web reads the typed
`GET /api/v1/orders/settings` and `GET /api/v1/refinery-orders/settings`, which stay
`isAuthenticated()`, and the admin page is the one reader of the store (`SettingsBackendClient`).

**Acceptance**

- [x] A signed-in caller holding `KRT_MEMBER`, `LOGISTICIAN`, `MISSION_MANAGER`, `OFFICER` or
  `BANK_EMPLOYEE` and not `ADMIN` is refused `403` on both reads; an admin is served.
- [x] The authorization matrix records `pre=hasRole('ADMIN')` for both reads.
- [x] An admin's answer to both reads is `private, no-store` without an `ETag`: the key store is an
  administration tree (REQ-SEC-031, D-18), so `/api/v1/settings/**` is a `no-store` family; the typed
  reads `orders/settings` and `refinery-orders/settings` stay revalidatable.

**Enforced by:** `SystemSettingControllerSecurityTest`, `AuthorizationMatrixTest` ·
**Code:** `SystemSettingController` · **Related:** REQ-SEC-031, REQ-SEC-052, REQ-API-009, REQ-API-023

### REQ-SEC-087 — Server-to-server Keycloak calls stay on the internal connector

A call from one of our services to Keycloak that no browser follows does not leave the container
networks when the deployment says where the internal connector is (ADR-0318). The setting is
`app.security.keycloak-backchannel.uri` (env `KEYCLOAK_BACKCHANNEL_URI`, host
`BASETOOL_KEYCLOAK_BACKCHANNEL_URI`): the realm base on the internal connector,
`https://keycloak:18443/auth/realms/basetool`. Empty — the default — keeps the issuer-derived behaviour.

With it set:

- **The frontend's `keycloak` registration is built without discovery.** Issuer, authorization
  endpoint and `end_session_endpoint` are the public issuer's (`<issuer>/protocol/openid-connect/…`),
  because the browser follows them and the ID token's `iss` is the public issuer (REQ-SEC-024);
  token, JWKS and userinfo are the internal realm base's. The client id, secret, authentication
  method, grant type, redirect URI, scopes and user-name attribute come from the same
  `spring.security.oauth2.client` properties as before (REQ-SEC-069).
- **Every one of those calls trusts the `keycloak-trust` bundle**, the internal truststore of
  REQ-SEC-014, with hostname verification on: the token client on `frontend-oauth-pool` (ADR-0115),
  the ID-token decoder's JWKS fetch and the userinfo call. Without the bundle the JVM trust store
  applies.
- **The ID-token decoder validates as Spring Security's default does**: RS256, timestamps, the OIDC
  ID-token claims against the registration (including `iss` against the public issuer), the
  standard claim conversion.
- **The `keycloak` health indicator of frontend and backend probes the internal discovery
  document** over the same trust.

The ingest gateway and Grafana are out of scope and keep reaching Keycloak through the edge: the
ingest gateway is the internet-facing service and has no network to Keycloak, and neither has
Grafana; a network would give them Keycloak's whole internal connector instead of the public
surface.

**Acceptance**

- [x] With the setting blank no registration, decoder factory or user service of this requirement
  exists, and both health indicators probe the issuer.
- [x] With it set, the registration's issuer, authorization and end-session endpoints are public and
  its token, JWKS and userinfo endpoints internal; a trailing slash on either URL is dropped, and a
  missing issuer fails the start.
- [x] With it set, the token client trusts a certificate the `keycloak-trust` bundle pins and refuses
  one whose name does not match; without it, the bundle is not applied.
- [x] The ID-token decoder fetches the JWKS from the internal endpoint and is built once per
  registration.
- [x] With it set, both health indicators probe `<internal realm>/.well-known/openid-configuration`.
- [x] Production runs with the setting, and the edge log shows no frontend request (`ReactorNetty`
  user agent) to token, certs, userinfo or discovery from the host's own address; the blackbox
  probes and the ingest gateway's calls remain
  ([`deployment.md` → *Internal Keycloak back-channel*](../deployment.md#internal-keycloak-back-channel)).
  _(2026-10-24 ~17:17 UTC, v1.19.12, owner-approved: an owner sign-in completed with no token
  request at the edge.)_

**Enforced by:** `KeycloakBackchannelConfigTest`, `KeycloakBackchannelTokenTrustTest`, both
`KeycloakHealthIndicatorTest`s · **Code:** `KeycloakBackchannelConfig`,
`KeycloakBackchannelProperties`, `KeycloakBackchannelTls`, `WebClientConfig`, both
`KeycloakHealthIndicator`s · **Related:** REQ-SEC-014, REQ-SEC-024, REQ-SEC-069, REQ-OPS-022

---

### REQ-SEC-088 — The five application roles are assigned in the Basetool

Administrator edits of role permissions and descriptions submit versioned request records.
`permissionsVersion` and `descriptionVersion` are independent counters returned by the role DTO;
the corresponding write echoes its counter as `version`. Each write locks the role, checks the
expected section version through `OptimisticLock`, and increments only that section. A stale
same-section save is HTTP 409; a completed edit of the other section does not invalidate it.
The permission replacement accepts only exact values declared in `kernel.Permissions`. An unknown
value yields HTTP 400 with `UNKNOWN_ROLE_PERMISSION` before any write or audit event. JWT authority
assembly and the web session's `/api/v1/users/me` projection grant only the declared permissions,
including for roles with unrecognised values in storage.

The roles Admin, KRT Member, Bank Employee, Bank Management and Catalogue Curator (REQ-SEC-095)
live in `user_roles` alone and are written by the Basetool itself ([ADR-0355](../adr/0355-roles-are-held-in-the-basetool-database.md)).
No token the Basetool reads carries them. Keycloak keeps only the realm role `Admin`, as the
condition of the admin OTP (REQ-SEC-082); the Basetool never reads it.

- **Read from the database only.** `CustomJwtGrantedAuthoritiesConverter` assembles the
  authorities from the stored roles and ignores a `realm_access` claim; the stored `Admin` confers
  only with a second factor the token attests (REQ-SEC-082). A committed role change
  publishes `UserRolesChangedEvent`, which evicts every cached authority set of the member, so the
  backend applies it on the member's next request. A role change, a deletion and a departure evict
  as the first step of their commit (`kernel.FirstAtCommit`), before anything is announced and before
  any call to Keycloak that follows; a rolled-back change evicts nothing. An assembly that overlapped one of the three does
  not cache its result, so it can neither put the old roles back for the cache's TTL nor show them to
  another request for a moment (`MemberAuthoritiesCache`). Other changes of a member's rights follow
  within the TTL (REQ-SEC-056). The frontend maps no role from the OIDC token;
  `BackendRoleSyncFilter` takes the roles from `/api/v1/users/me` on the first request of a
  session and every 60 seconds after (ADR-0122).
- **Never written by login or sync.** The login (`UserReconciliationService#syncUser(Jwt)`) and the
  daily roster sync keep names, e-mail, the Discord link, the enabled state and existence, and
  write no role. An account disabled in Keycloak still departs at the sync.
- **A token never lifts a lock.** Only the roster sync writes `enabled_in_keycloak`. While it is
  `false` the login refuses every token of the account with `DisabledAccountException` (`401`)
  before it writes, activates or grants anything, the bootstrap grant included, and caches nothing.
  The departure the sync publishes evicts the member's cached authorities, so a token issued before
  the lock is refused on its next request, warm cache or cold. The lock lifts when the sync sees the
  account enabled again: the daily pass, or an admin's manual sync right after re-enabling the
  account in Keycloak.
- **Approval grants KRT Member.** Approving a registration gives the account KRT Member, recorded
  as an assignment by the approving admin. A new account holds no role until then.

`identity.internal.UserRoleAssignmentService` owns the assignments:

- **Who assigns.** An admin assigns and withdraws every role on the member page (tab *Rollen*). The
  bank management assigns and withdraws Bank Employee in the bank grant management (*Bank-Mitarbeiter*)
  and sees only that role of a role set; anyone else gets `403`
  (`PUT /api/v1/users/{id}/roles/{role}`, `GET /api/v1/users/{id}/roles`,
  `GET /api/v1/users/role-holders?role=…`). Both surfaces update in place. The role tab is the
  `roles` section of the member's live-sync room `member:{userId}` (REQ-FE-015), so another admin's
  open tab follows a change with the new counter. Either surface's change also refreshes the other
  one: the role tab pokes the bank staff's `grants` and `manage` sections, and the
  *Bank-Mitarbeiter* forms poke the member's room.
- **Its own counter.** `app_user.roles_version` guards a user's role set (V362) and is echoed on every
  change; a stale counter answers `409 OPTIMISTIC_LOCK`. The row `@Version` does not move with a
  role change, so a role change and an edit of the user record never collide. A change that leaves
  the role set as it is writes nothing.
- **The last admin.** Withdrawing Admin while no other active account (approved, present and enabled
  in Keycloak) holds it answers `409 LAST_ADMIN`; the Admin role row is locked first, so two
  withdrawals are checked one after the other.
- **The account merge.** Merging two accounts of one member (REQ-SEC-046) joins the source's roles
  to the target's, bumps both counters and evicts both accounts' cached authorities, so the
  emptied account holds no role and no longer counts for the last-admin rule.
- **The departure.** Withdrawing KRT Member publishes `MemberDepartedEvent` with the reason
  `member_role_withdrawn`, so the exchange revocations and the unit notices follow (REQ-XCH-008).
  On the role tab this withdrawal, and an admin's withdrawal of their own Admin role, goes through
  the danger confirm (`showKrtConfirm`, `ui-design-system.md` rule 3) that names the consequences; a declined confirm
  leaves the toggle and the role set as they were.
- **Bootstrap.** `app.bootstrap.admin-subs` (env `APP_BOOTSTRAP_ADMIN_SUBS`, comma-separated
  Keycloak subjects, empty by default; a value that is not a UUID fails the start) lists subjects
  that receive Admin at login while no other active admin exists; the account is approved with it
  and the same request is authorised as Admin when its token attests the second factor
  (REQ-SEC-082). A bootstrap subject's logins take the Admin role row
  lock before they read the account, so concurrent first requests grant it once.
- **Traces.** Every change, the bootstrap grant included, records `USER_ROLE_ASSIGNED` /
  `USER_ROLE_WITHDRAWN` (subject and target the member, details the `role` code and, for the
  bootstrap grant, `source=bootstrap`; REQ-AUDIT-001), counts
  `basetool_user_role_changes_total{role,action}`, tells the member through `USER_ROLE_CHANGED`
  (not mutable, V363) and calls the `RolesChangedObserver`s.

The provisioner deletes the realm roles KRT Member, Bank Employee and Bank Management (with KRT
Member's place in `default-roles-<realm>`), keeps `Admin` and withholds the `roles` client scope
from `basetool-frontend`; the e2e and sandbox realms carry none of the four roles and no `roles`
scope. The frontend therefore requests only `openid, profile, email`, since Keycloak refuses a
scope the client is not offered with `invalid_scope`. The runbook ([`deployment.md` → *Roles in the Basetool*](../deployment.md#roles-in-the-basetool-keeping-admin-in-step-with-keycloak))
says how the realm role `Admin` is kept in step with the Basetool's `Admin`.

**Enforced by:** `FirstLoginAuthoritiesIntegrationTest`, `BootstrapAdminLoginIntegrationTest`,
`CustomJwtGrantedAuthoritiesConverterTest`,
`UserRoleControllerIntegrationTest`, `UserReconciliationServiceTest`, `UserRegistrationServiceTest`,
`BootstrapAdminPropertiesTest`, `UserRoleProxyControllerTest`, `BankGrantsPageControllerTest`,
`MemberEditPageRenderTest`, `member-roles.test.mjs` (`testMemberRolesJs`),
`SecurityConfigTest` (frontend), `FrontendRequestedScopesParityTest`,
`provision-keycloak-realm.test.sh` (sections 4c and 4d), `UserAccountMergeEndStateTest`,
`build-sandbox-realm.py --selftest` ·
**Code:** `identity/internal/UserRoleAssignmentService`, `RoleAssignmentPolicy`,
`RoleChangeRecorder`, `BootstrapAdminGrant`, `ApprovalMemberGrant`, `identity/web/UserRoleController`,
`scope/api/CustomJwtGrantedAuthoritiesConverter`

**Acceptance**

- [x] An admin assigns and withdraws each role; the counter moves, the row `@Version` does not.
- [x] The bank management changes Bank Employee and is refused every other role.
- [x] The last active admin keeps Admin (`409 LAST_ADMIN`).
- [x] Withdrawing KRT Member publishes the departure.
- [x] The role tab confirms withdrawing KRT Member, and an admin's own Admin role, naming the
  consequences.
- [x] Each change is audited, counted and announced; an unchanged role set leaves no trace.
- [x] A bootstrap subject receives Admin at login only while no other active admin exists.
- [x] With `APP_BOOTSTRAP_ADMIN_SUBS` set, the granting request itself is authorised as Admin, and
  concurrent first requests all succeed with one stored grant.
- [x] A token's realm roles grant nothing; the stored roles authorise, and a login writes none.
- [x] A token of an account the roster sync recorded as disabled is refused on a warm and on a cold
  cache, lifts no lock, activates nothing and earns no bootstrap grant; the sync seeing the account
  enabled again restores access on the next request (`UserReconciliationServiceTest`,
  `CustomJwtGrantedAuthoritiesConverterTest`, `FirstLoginAuthoritiesIntegrationTest`).
- [x] A role assigned in the Basetool applies on the member's next request of the same session.
- [x] A withdrawn role, a deletion and a departure take effect at the commit, at an announcement and
  during a slow call to Keycloak alike (`RightsAtTheCommitTest`), and an assembly under way leaves
  nothing old to read (`MemberAuthoritiesCacheTest`). An account removed from Keycloak is bounded by
  its last access token instead (REQ-SEC-056).
- [x] Approving a registration grants KRT Member.
- [x] An account merge moves the source's roles onto the target and bumps both role-set counters
  (`UserAccountMergeEndStateTest`).
- [x] The roster sync writes no role.
- [x] The frontend maps no role from the OIDC token.
- [x] The provisioner deletes the three retired realm roles and the web login's role claim, and
  keeps the admin-OTP marker `Admin`.
- [x] The frontend requests no scope its client is not offered in the e2e and sandbox realms.

### REQ-SEC-089 — The session store is a Redis only the frontend reaches

Every member's OAuth2 access and refresh token lives in the session store. The ACL users of
REQ-SEC-068 bound what a compromised **client** reaches, not a fault in the Redis **server**: a
service that makes the server run its own code reads every key in the process. The internet-facing
ingest gateway must therefore not share a process with the sessions (ADR-0388).

**The rule:** Only the frontend reaches the application data in `redis-session`. The shared
exchange state, the ingest handoff and the three pub/sub channels live in `redis-shared`.

- **The frontend holds two connections.** `spring.data.redis.*` is the session store: Spring
  Session, its startup keyspace step (REQ-SEC-068), the active-session gauge, the `redis`
  readiness contributor, short-lived order money drafts (REQ-ORDERS-065) and opened change sets
  awaiting confirmation (REQ-XCH-021) use it. `app.shared-redis.*` is the shared Redis. Live sync's publications
  and subscriptions and the handoff pickup use it (`SharedRedis`). The second connection is not a
  `RedisConnectionFactory` bean, so the auto-configuration and every unqualified injection keep the
  session store.
- **Both share the Lettuce client resources and the timeouts** of `spring.data.redis.*`; the shared
  connection has no readiness contributor, because its loss degrades live sync to local delivery
  and fails a handoff pickup, never a login. The live-sync subscription starts unsubscribed and
  retries every 5 s while the shared Redis is unreachable (`ResilientRedisMessageListenerContainer`),
  so the frontend starts without it; `basetool_redis_fanout_subscribed{fanout="livesync"}` and
  `RedisFanoutUnsubscribed` report it.
- **The environment names them apart.** `REDIS_USERNAME` / `REDIS_PASSWORD` reach the session store,
  `REDIS_SHARED_USERNAME` / `REDIS_SHARED_PASSWORD` the shared Redis; compose and
  `quadlet/env.d/frontend.env.tmpl` fill the first from `REDIS_FRONTEND_USERNAME` and
  `REDIS_SESSION_FRONTEND_PASSWORD`, the second from `REDIS_FRONTEND_*`.
- **Two instances, two networks.** `redis-session` (`maxmemory 384mb` in 512 MB, AOF `everysec`,
  `noeviction`, `--notify-keyspace-events Egx`) sits on `net-redis-session` alone, which the frontend
  and `redis-session-exporter` join; `redis-shared` (`768mb` in 1024 MB, AOF, `noeviction`) keeps
  `net-redis-frontend`, `net-redis-ingest` and `net-redis-backend`. `frontend` requires
  `redis-session`, `ingest` requires `redis-shared`; the backend requires neither.
- **Each instance has its own ACL file and admin password** (`REDIS_SESSION_PASSWORD`,
  `REDIS_PASSWORD`), rendered from its own template into the root-owned `/etc/basetool/redis/`,
  outside the data directories the containers own; the session store's file names no user of the
  backend or the gateway. Both files are backup artifacts and restore-drill checks
  (`redis_session_acl`, `redis_shared_acl`); the data of neither is (REQ-OPS-010).
- **Monitoring tells them apart.** Each instance has its own exporter, every Redis series carries a
  `redis` label (`session` / `shared`), and every Redis alert fires and is named per instance
  (REQ-OBS-014).

**Code:** `frontend/kernel/redis/SharedRedis`, `SharedRedisConfig`, `SharedRedisProperties`,
`kernel/livesync/LiveSyncRedisConfig`, `kernel/backend/IngestHandoffService`,
`scripts/redis-session-users.acl.tmpl`, `scripts/redis-shared-users.acl.tmpl`, the `redis-session`
and `redis-shared` services of the compose files and their Quadlet units

**Acceptance**

- [x] With the shared Redis configured, the context holds exactly one `RedisConnectionFactory` and
  one `StringRedisTemplate`, both on the session store, and a write through each connection lands
  only in its own store; a blank `app.shared-redis.host` fails the start.
  *`SharedRedisIntegrationTest`, `SharedRedisConfigTest`.*
- [x] `redis-session` and `redis-shared` run as separate containers, and only `frontend` and the
  session exporter join `net-redis-session`, so the ingest gateway has no route to the session store.
  *`generate-quadlet.py --check`, `generate-quadlet.test.sh` (every Redis network `Internal=true`);
  on a host `check-conformance.py` `redis-session-isolated`, `check-conformance.test.sh`.*
- [x] Each instance loads its own ACL file with exactly one `default` line, off in the E2E stack; the
  session store knows no backend or gateway user, and the shared Redis grants the frontend no
  session key. *`RedisAclFrontendIntegrationTest`, `render-redis-acl.py --selftest`.*
- [x] Both instances refuse an unauthenticated `PING` sent over their TLS listener.
  *`check-conformance.py` `redis-requires-auth`, `check-conformance.test.sh`.*
- [x] With the shared Redis unreachable, the live-sync container starts unsubscribed instead of
  failing the context, and its gauge reads 0. *`LiveSyncRedisStartTest`,
  `ResilientRedisMessageListenerContainerTest`, `redis_fanout_unsubscribed_test.yml`.*
- [x] Production runs both instances (#3493).

### REQ-SEC-091 — Every upstream gets forwarding metadata the edge derived itself, and the web login returns to its exact callback

An upstream builds absolute URLs and remote addresses from forwarding headers: the frontend's
`ForwardedHeaderFilter` builds `{baseUrl}` — the OAuth2 `redirect-uri` and the post-logout target —
from `X-Forwarded-Host`, `-Proto` and `-Port`, and takes the first `X-Forwarded-For` entry as the
remote address; the ingest gateway's `RemoteIpValve` reads the same family. A header the client
sent and the edge passed on is the client's choice of origin and address. The edge therefore sets
every forwarding header itself in **one** include, `docker/edge/include/proxy-common.conf`, which
every proxied location includes (ADR-0426):

| Header | Value |
| --- | --- |
| `Host`, `X-Forwarded-Host` | `$host` — a name a vhost's `server_name` accepted; the default servers proxy nothing |
| `X-Forwarded-Proto`, `X-Forwarded-Scheme` | `$scheme` |
| `X-Forwarded-For`, `X-Real-IP` | `$remote_addr` — the peer of the connection the edge accepted itself in the host network (ADR-0439), never appended to a client's list |
| `X-Forwarded-Port`, `X-Forwarded-Prefix`, `X-Forwarded-Ssl`, `Forwarded` | not sent, whatever the client sent; the upstream derives port 443 from the scheme |

nginx inherits `proxy_set_header` into a block only while that block sets none of its own, so no
vhost or location sets one of its own: it would silently lose the whole set.

`basetool-frontend` admits exactly what the frontend sends: `<origin>/login/oauth2/code/keycloak`
as its only redirect URI and the bare `<origin>` (`{baseUrl}`, which carries no trailing slash) as
its only post-logout target. The provisioner withholds the former `<origin>/*` from both and removes
it wherever it finds it (ADR-0202 amendment 11, REQ-OPS-033).

**Acceptance**

- [x] A client's `X-Forwarded-Host`, `-Port`, `-For`, `-Prefix`, `-Ssl` and `Forwarded` reach no
  upstream — frontend pages, static assets, the upload locations, Keycloak, the token endpoint,
  ingest, Grafana; each gets the vhost's name, `https`, the client's own address and no port.
  *`scripts/check-edge-nginx.sh` (an echo upstream behind a running edge; the rendered directives).*
- [x] With the edge's headers the frontend resolves the canonical public origin on port 443 and
  the edge's client address. *`ForwardedHeaderConfigTest`.*
- [x] The provisioner plans `basetool-frontend` with the exact callback and the bare origin only,
  removes a found `<origin>/*` and narrows a found `<origin>/*##<origin>` post-logout list, and a
  second apply is empty. *`provision-keycloak-realm.test.sh` cases 2, 5 and 26.*
- [ ] Production's realm carries the narrowed callbacks (the owner's provisioner apply,
  `docs/deployment.md` → *Narrowing the web login's callbacks*).

**Code:** `docker/edge/include/proxy-common.conf`, `include/upstream-frontend.conf`,
`include/upstream-keycloak.conf`, `scripts/provision-keycloak-realm.py` (`client_specs`) ·
**Decisions:** ADR-0426, ADR-0202 amendment 11

### REQ-SEC-092 — Each edge location admits only the body its service accepts

A body the edge admits is a body it buffers and its upstream reads. The edge therefore admits, per
location, what the service behind it accepts plus the multipart framing, and nothing above
(ADR-0426):

| Location | Limit | Why |
| --- | --- | --- |
| `http` level (default servers) | 1m | fallback |
| frontend vhost | 2m | Tomcat's own form-post limit |
| frontend Keycloak locations (`/auth/…`, the token endpoint, the admin surface) | 1m | login forms and token requests |
| `= /hangar/import/ships`, `~ ^/personal-inventory/blueprints/import/(?:preview\|apply)$`, `~ ^/admin/personal-blueprints/[^/]+/import/(?:preview\|apply)$` | 9m | the 8 MiB relay caps (REQ-FE-009); a blueprint apply sends back the resolution list of a previewed export |
| `= /refinery-orders/import` | 3m | the 2 MiB refinery extract, form post and XHR |
| `= /admin/p4k-import/jobs` | 65m, `proxy_request_buffering off` | the 64,000,000-byte P4K import (REQ-P4K-002), streamed to the frontend |
| Grafana vhost | 4m | dashboard saves |
| ingest vhost | 2m | the gateway's 2 MiB payload cap (REQ-INGEST-005) |

Every carved-out location includes the same `include/upstream-frontend.conf` as `location /`, so it
differs from it in the limit alone. A buffered body goes to the `/var/cache/nginx` tmpfs, mounted
`mode=1777` because a tmpfs is root-owned and the edge runs as uid 101, never to `/tmp`, which holds
the pid file, the error-log FIFO and the rendered configuration. A body above its location's limit
gets the edge's plain `413` (`include/error-pages.conf`). A new upload endpoint needs its own
location.

**Acceptance**

- [x] On a running edge each location lets a body just under its limit through and answers a body
  just over it `413`; the P4K import is streamed, a buffered upload lands under
  `/var/cache/nginx/client_body/`. *`scripts/check-edge-nginx.sh`.*
- [x] No limit is unlimited, in gigabytes or above 65m, and only the P4K location streams.
  *`scripts/check-edge-nginx.sh` (the rendered directives).*

**Code:** `docker/edge/nginx.conf`, `docker/edge/conf.d/*.conf.template`,
`include/upstream-keycloak.conf`, the edge's `tmpfs` in `docker-compose.yml` and
`quadlet/systemd/edge.container` · **Decision:** ADR-0426

### REQ-SEC-093 — Every internal connection is mutual TLS 1.3 on P-384, and the edge serves HTTP/1.1, 2 and 3 over TLS 1.2 and 1.3

**Status:** Accepted

**Inside the deployment** — every connection between two of its processes, the host's collectors
and exporters included:

- **TLS 1.3 alone, on ECDSA P-384.** Every internal server and client negotiates TLS 1.3 and nothing
  below it. Every key is ECDSA on NIST P-384 and every signature ECDSA with SHA-384
  (`scripts/workstation/mint-internal-tls.sh`). No internal listener answers plain HTTP or plain
  TCP.
- **The hybrid post-quantum key exchange first.** Every internal handshake offers and prefers
  `X25519MLKEM768` and keeps X25519 as fallback (ADR-0442). The applications' connectors and
  clients, nginx, Redis and the monitoring plane use their libraries' defaults (Java 27, OpenSSL 3.5,
  Go), which lead with it; PostgreSQL names it first in `ssl_groups`. Keycloak runs the project's
  own image on Temurin 25 (REQ-OPS-070), which leads with it too.
- **HTTP/2 on every internal HTTP hop:** the applications' connectors and clients, the edge's
  upstreams (`proxy_http_version 2`), the scrape, push, query and alert hops of the monitoring plane.
- **Both ends authenticate.** Every leaf carries `serverAuth` and `clientAuth`; every server requires
  a client certificate of the internal CA, and every client presents its own process's leaf and
  verifies the server's name. Passwords, ACL users and tokens stay as the second factor.
- **Each server admits only the services that call it**, where it can check a name:
  - PostgreSQL: `ssl_min_protocol_version=TLSv1.3`, `hostssl … scram-sha-256 clientcert=verify-full`,
    so the certificate's CN must be the role that logs in, and `hostnossl … reject`;
  - the applications: a service allow-list in the TLS handshake per port (`tls-support`) — the
    backend's API port admits frontend, ingest, Keycloak and the blackbox exporter, the frontend's
    and the gateway's API ports the edge and the blackbox exporter, and each management port its own
    service and Prometheus, the backend's also the frontend's readiness check;
  - Prometheus, Alertmanager and the exporters that offer it: `client_allowed_sans`.

  Redis (`--port 0 --tls-port 6379 --tls-auth-clients yes --tls-protocols TLSv1.3`), Keycloak
  (`--https-client-auth=required`), Loki, Tempo, Alloy and redis_exporter can check the CA alone;
  there the CA check, the second factor and the network segmentation apply.
- **One leaf per process, valid for one year, from a CA that exists only during a mint.** The mint
  runs on the owner's workstation alone (REQ-SEC-070, ADR-0211 Amendment 1); production and testing
  get separate CAs. A host holds the CA certificate and the leaves, never a CA key
  (`internal-ca-key-absent`). A PEM key belongs to the service user with the reader's group and mode
  `0640` (`internal-tls-file-modes`). A renewal re-mints every leaf with a new CA.
- **Health probes present their container's own leaf.** The three application images use the
  same native Rust `/app/healthcheck` (ADR-0527). It accepts only the three exact HTTPS readiness
  URLs on loopback management ports, requires TLS 1.3, client signing, HTTP/2 and a complete
  bounded response with status 200. It verifies the chain against the separate internal CA,
  both localhost and the service name, and the exact local leaf before client signing.
  The two PKCS#12 files require verified MACs, bounded key derivation and unambiguous JDK
  entries. No redirects, ambient trust roots, credential export or weaker retry are allowed.
  Failure diagnostics are limited to a fixed phase token (REQ-OBS-005). They never echo
  inputs, peer data, credentials, response values, panic details or underlying errors.
  Only explicit development stacks use the separate Java probe. Alertmanager runs `amtool`
  with its leaf and Redis runs `redis-cli --tls` with the server's.

**At the edge** — between the internet and the Basetool:

- **Clients get HTTP/1.1, HTTP/2 and HTTP/3, over TLS 1.2 and 1.3.** TLS 1.2 is limited to ECDHE key
  exchange with AEAD ciphers; TLS 1.0 and 1.1 are refused. HTTP/3 runs over QUIC on 443/udp with
  address validation (`quic_retry on`) and is announced on every response with
  `Alt-Svc: h3=":443"; ma=86400`.
- **A client that offers `X25519MLKEM768` negotiates it**, over TLS 1.3 and QUIC; every other
  client, and every TLS 1.2 client, falls back to a classical exchange (OpenSSL's default groups).
- **The edge sees each client itself.** It runs in the host's network namespace; the host's nftables
  table `inet basetool_edge` redirects 80/tcp and 443/tcp+udp to its unprivileged ports and limits
  its own outbound packets to replies and to new connections to its upstreams' loopback ports and
  its health port. A refused packet is counted and logged at most six times a minute.
- **Behind the edge the internal rules apply:** every upstream hop is mutual TLS 1.3 with the edge's
  own leaf `edge`.

**Exceptions** (ADR-0439):

- WebSockets (`/ws/sync`, Grafana Live) stay on HTTP/1.1, over TLS 1.3 on both legs, until nginx and
  Tomcat carry Extended CONNECT (#3953).
- The edge→Grafana hop authenticates the server only; Grafana cannot require a client certificate,
  and its OAuth login stays the access control.
- Loki and redis_exporter answer in HTTP/1.1, over mutual TLS 1.3.
- Inside a database container the socket and loopback keep the image's `trust` lines; reaching them
  needs `podman exec`.

**Acceptance**

- [x] Each `tls-support` allow-list admits exactly its named services and refuses a leaf of another
  service, a leaf of a foreign CA and a connection without a certificate.
  *`ServiceAllowListTrustManagerTest`, `ServiceAllowListSslImplementationTest`,
  `InternalClientAllowListConfigTest` (backend, frontend, ingest).*
- [x] The internal client context offers TLS 1.3 alone and HTTP/2, and the health probe verifies the
  server and presents its own leaf. *`InternalTlsTest` (`tls-support`, `keycloak-spi`),
  `healthcheckCheck`, `HealthProbeTest`, `ManagementHealthProbeTest`.*
- [x] Keycloak in the project's own image (REQ-OPS-070) negotiates `X25519MLKEM768` on its HTTPS and
  its management port with a client that offers that group alone, and X25519 with one that offers
  only X25519. *`scripts/check-keycloak-image.sh`.*
- [x] Each application's OTLP span exporter starts with the `prod` profile and tracing on and exports
  over HTTP/2 and TLS 1.3 with its own leaf, through an SSL bundle without options; a collector
  offering TLS 1.2 alone receives nothing. *`ProdOtlpExportTest` (backend, frontend, ingest),
  `OtlpExportTlsConfigurationTest`.*
- [x] PostgreSQL refuses a connection without TLS, below TLS 1.3, without a client certificate and
  with a certificate whose CN is not the role; Redis refuses one without a client certificate.
  *`PostgresTlsTransportTest`, `RedisTlsIntegrationTest` (frontend, ingest).*
- [x] PostgreSQL, Redis and an application port with its allow-list serve a client that offers
  `X25519MLKEM768` alone, and the internal client context offers it first with X25519 as fallback.
  *`PostgresTlsTransportTest`, `RedisTlsIntegrationTest` (frontend),
  `ServiceAllowListSslImplementationTest`, `InternalTlsTest`.*
- [x] Every leaf the mint writes is ECDSA P-384 with SHA-384, carries both key usages and expires
  within a year. *`scripts/workstation/mint-internal-tls.test.sh`.*
- [x] The monitoring configuration starts against the committed test material with mutual TLS on
  every hop. *`scripts/check-monitoring-configs.sh`.*
- [x] The edge renders and starts with TLS 1.2 and 1.3, HTTP/2 and HTTP/3 listeners, the `Alt-Svc`
  header and mutual TLS 1.3 to every upstream. *`scripts/check-edge-nginx.sh`.*
- [x] The edge negotiates `X25519MLKEM768` over TLS 1.3 and QUIC with a client that offers it
  alone, falls back to X25519 for a client without it, and reaches every upstream that accepts
  `X25519MLKEM768` alone. *`scripts/check-edge-nginx.sh`.*
- [x] Loaded in a kernel, the rendered `inet basetool_edge` table carries HTTP/1.1, 2 and 3 from
  every public port to the edge image, from outside and from the host itself, refuses none of the
  edge's replies, and refuses and counts the edge's connections outside its allow-list.
  *`scripts/check-edge-firewall.sh`.*
- [x] Every host unit that writes the textfile directory can create files in it: it runs as
  `deploy`, the directory's owner, or as root with its file-permission override, and a non-root unit
  holds each capability of its bounding set as an ambient one. The edge firewall collector runs as
  `deploy` with `CAP_NET_ADMIN` alone. *`scripts/textfile-writers.test.sh`.*
- [x] The conformance suite's Redis probes connect over TLS with the client certificate of the units'
  own `HealthCmd`, so a TLS-only instance answers them. *`check-conformance.test.sh` (its host stub
  resets every `redis-cli` without those flags, read from both Redis units).*
- [x] On a host, `check-conformance.py --sudo` passes `edge-host-network`, `edge-firewall`,
  `internal-ca-key-absent`, `internal-tls-file-modes`, `prometheus-web-tls`, `redis-requires-auth`
  and `redis-default-user-off`. *Testing and production, 2026-12-07 (#3962).*
- [x] On a host, `basetool-edge-firewall-metrics.service` writes `edge-firewall.prom` every minute,
  and `EdgeFirewallMetricsStale` and `SystemdUnitFailed` stay silent. *Testing and production,
  2026-12-07 (#3962).*
- [x] From outside, every public host answers over HTTP/1.1, HTTP/2 and HTTP/3 and refuses TLS 1.1,
  and the edge's own ports answer nothing. *`.github/workflows/edge-deny-probe.yml` (daily);
  production, 2026-12-07 (#3962).*
- [ ] From outside, every public host negotiates `X25519MLKEM768` over HTTP/2 and HTTP/3 with a
  client that offers that group alone; each edge access line names its group, the *Edge* dashboard
  shows the clients' post-quantum share, and `EdgePostQuantumKeyExchangeAbsent` fires when the edge
  stops offering the group. *`.github/workflows/edge-deny-probe.yml` (daily); REQ-OBS-010,
  REQ-OBS-012.*

**Enforced by:** the tests above · `scripts/check-conformance.py` · `scripts/generate-quadlet.test.sh`
· `scripts/check-edge-firewall.sh` · `scripts/textfile-writers.test.sh` · `monitoring/prometheus/tests/edge_firewall_test.yml`, `edge_protocols_test.yml` ·
**Monitoring:** `EdgeClientProtocolRefused`, `EdgeLegacyTlsAccepted`,
`EdgePostQuantumKeyExchangeAbsent`, `EdgeFirewallNotLoaded`,
`EdgeEgressRefused`, `EdgeRedirectTargetForeign`, `EdgeFirewallMetricsStale`,
`CertificateFileExpiringSoon`, `SelfSignedCertificateExpiring` (REQ-OBS-008, REQ-OBS-012) ·
**Code:** `tls-support`, `docker/edge/`, `docker/postgres/`, `docker/redis/`,
`monitoring/`, `ansible/roles/basetool_host/tasks/70-edge.yml`,
`scripts/workstation/mint-internal-tls.sh` · **Runbook:**
[`deployment.md` → Internal TLS](../deployment.md#internal-tls-per-service-certificates-from-a-private-ca),
[→ The edge](../deployment.md#the-edge),
[→ Moving a host from haproxy](../deployment.md#moving-a-host-from-haproxy-to-the-host-network-edge)
· **Decision:** ADR-0439, ADR-0442 · **Related:** REQ-SEC-014,
REQ-SEC-023, REQ-SEC-070, REQ-SEC-091, REQ-OPS-053

### REQ-SEC-094 — The public repository names no private infrastructure or personal detail

**Status:** Accepted

The repository is public, and so is every commit it ever held. A document, script, test or commit
names the deployment's hosts, networks and people only in a form that does not help someone who
targets them:

- **Addresses** are the documentation ranges — `192.0.2.0/24`, `198.51.100.0/24`, `203.0.113.0/24`
  (RFC 5737) and `2001:db8::/32` (RFC 3849) — or, where the example needs a private address,
  `10.0.0.0/16`. Loopback, link-local, the private blocks' base addresses, the compose and Podman
  networks and well-known public resolvers stay as they are.
- **Hosts and domains** are named by role (*the production host*, `<testing-host>`) or with an
  `example.test` / `example.invalid` name; no provider machine name, machine ID or private domain.
- **Workstations and people:** no user-profile path, no workstation name and no real SSH public key.
  A file a host needs with real keys is git-ignored beside a committed `.example`.
- **Private shares:** no link into a private file share.
- **Live security state:** risks and decisions are public; which host carries which open hardening
  step is the operator's record, outside the repository.
- **Archived documents** follow the same rule; removing such a detail is one of the edits an
  archived document allows ([`docs/archive/README.md`](../archive/README.md)).

`.gitleaks.toml` holds the line for details with a recognisable shape: beside gitleaks' defaults,
the rules `private-share-link`, `workstation-user-path`, `ssh-public-key-identity`, `ipv4-address`
and `ipv6-address` (the address rules over prose, configuration and script files). The pre-push
hook scans the pushed commits with it before every push and refuses a push of commits without
gitleaks on `PATH`; the commit gates scan every pull request's and merge group's commits with the
base commit's configuration (ADR-0315). A deliberate exception carries `gitleaks:allow` on its line
or a fingerprint in `.gitleaksignore`. When a squash changes an approved fixture fingerprint,
compare the line with the reviewed source and bind the exception to the exact resulting commit,
path, rule and line number. Keep other files and future changes subject to the same checks.
Values only a list can find — the owner's own domain, host
names, network names — go into the clone's `.git/info/gitleaks-denylist.toml`, a configuration with
only its own rules that the pre-push hook runs as a second scan over the pushed commits of every
worktree; no commit can carry it.

**Acceptance**

- [x] Each rule reports a planted share link, profile path, SSH key and private or global IPv4 and
  IPv6 address, and passes documentation, loopback, container and resolver addresses, Java and
  catalog versions, section numbers, timestamps, placeholders and a line marked `gitleaks:allow`.
  *`scripts/check-gitleaks-rules.test.sh` (commit gates).*
- [x] The pre-push hook refuses a push of commits without gitleaks on `PATH`, scans every pushed
  range with `.gitleaks.toml` and, when the clone holds one, separately with its denylist, refuses
  the push on a finding of either before `spotlessCheck`, and lets a branch deletion through without
  gitleaks. *`scripts/pre-push-hook.test.sh`.*

**Enforced by:** `.gitleaks.toml` · `.github/workflows/commit-gates.yml` (`gitleaks /` steps) ·
`.githooks/pre-push` · the tests above · **Runbook:**
[`docs/agents/lint-and-push.md`](../agents/lint-and-push.md#a-local-denylist) · **Decision:**
ADR-0441 · **Related:** REQ-OPS-058

### REQ-SEC-095 — Catalogue upkeep is a permission, and the Catalogue Curator role carries it

**Status:** Accepted

The permission `CATALOGUE_CORRECT` opens catalogue upkeep without the rest of the admin area. The
application role **Catalogue Curator** (`CATALOGUE_CURATOR`) carries it, and so does Admin; an admin
assigns the role on the member page (REQ-SEC-088). It is global, not per org unit, and has no edge
in the role hierarchy.

- **The gate** is `Roles.CAN_CORRECT_CATALOGUE`, `hasAnyAuthority('CATALOGUE_CORRECT', 'ROLE_ADMIN')`,
  in the backend and the frontend. The backend's URL rule admits the same two authorities on
  `/api/v1/catalog/admin/import/p4k/**`, `…/shops/**`, `…/starmap/**` and `…/game-items/**`, ahead of
  the generic `/api/v1/*/admin/**` rule; the handler gate decides.
- **What it opens:** the P4K run list and run reports, the review cases and the review workspace
  (REQ-P4K-014…016), the corrections of single P4K values (REQ-P4K-093), the shop terminal links (REQ-P4K-042), the starmap links, visibility, storage
  places and storage proposals (REQ-P4K-034…038), item obtainability (REQ-P4K-048), the writes of
  materials (create and change) and locations, ship-type and
  manufacturer visibility and the concept-ship override; in the web, the pages *P4K-Import* (without the import
  panels), *Sternenkarte verwalten*, *Shops*, *Items*, *Materialien* and *Orte*, the controls of *Schiffsdaten*
  and the live-sync room `catalogue-admin`.
- **What stays Admin:** deleting a material, which removes every unit's minimum stock levels of it
  (REQ-ORG-028, REQ-INV-068); the P4K import (upload, preview, apply, mass guard, job list, the
  import-due banner, a preview's change report), UEX data and sync, the sync reports, the loaner matrix,
  quality tiers, material aliases, manufacturer wiki duplicates, mission data, blueprints, cities,
  stations, outposts, POIs and terminals, star systems and refining methods.
- **No second factor.** `CATALOGUE_CORRECT` confers with a plain sign-in. Only the stored Admin role
  needs the second factor (REQ-SEC-082); an admin without it loses the permission with the role
  unless another stored role grants it.
- **Seeding.** The role seeding creates the Catalogue Curator role and gives Admin the permission;
  migration `V500` adds the permission to an existing database's Admin role.
- **Navigation.** The curator's pages show under *Administration*, gated by the roles Admin and
  Catalogue Curator; the gate only steers the UI.

**Acceptance**

- [x] A curator reads the P4K runs and review cases, resolves a case, and passes the gates of the
  shop, starmap, item, material, location, ship-type and manufacturer upkeep; a member is refused
  each (`CatalogueCuratorAccessTest`, `P4kImportReportControllerMvcTest`).
- [x] A curator is refused the P4K import, the import-due signal, a preview's report, the delete
  of a material and the admin surfaces outside catalogue upkeep (`CatalogueCuratorAccessTest`,
  `P4kImportReportControllerMvcTest`).
- [x] A curator's token carries `CATALOGUE_CORRECT` without a second factor; an admin's token
  without it carries neither `ROLE_ADMIN` nor the permission the Admin role grants
  (`CustomJwtGrantedAuthoritiesConverterTest`).
- [x] The route gates and the operation gates are pinned (`RouteGateSnapshotTest`,
  `AuthorizationMatrixTest`).

**Enforced by:** `CatalogueCuratorAccessTest`, `P4kImportReportControllerMvcTest`,
`CustomJwtGrantedAuthoritiesConverterTest`, `UserDtoRedactionTest`, `AuthorizationMatrixTest`,
`RouteGateSnapshotTest`, `NavigationMenuTest` · **Code:** `kernel/Permissions`, `kernel/Roles`
(`CAN_CORRECT_CATALOGUE`), `app/api/SecurityConfig`, `app/internal/DataInitializer`,
`identity/internal/AssignableRole`, the `catalogue/web` controllers of both apps,
`navigation/web/NavigationRegistry`, `kernel/livesync/LiveSyncTopicClass` · **Decision:** ADR-0453 ·
**Related:** REQ-SEC-004, REQ-SEC-082, REQ-SEC-088

## Out of scope

OrgUnit scoping/visibility rules (see [`org-unit-tenancy.md`](org-unit-tenancy.md)); the
confidential-client migration decision (see ADR-0001); the Discord federation gates and the Keycloak
SPI (see [`discord-integration.md`](discord-integration.md)); the ingest gateway's client-identity
and acting-member rules (see [`desktop-ingest.md`](desktop-ingest.md), ADR-0129); the Actuator
management-port isolation (see [`observability.md`](observability.md) REQ-OBS-005, ADR-0090/0134).

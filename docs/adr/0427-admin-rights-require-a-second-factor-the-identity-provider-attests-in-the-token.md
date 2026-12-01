# ADR-0427 — Admin rights require a second factor the identity provider attests in the token

- **Status:** Accepted
- **Date:** 2026-11-30
- **Deciders:** @greluc
- **Related:** spec REQ-SEC-082, REQ-SEC-088, REQ-SEC-013, REQ-XCH-009 · ADR-0122 · ADR-0129 ·
  ADR-0174 · ADR-0352 · ADR-0355 · runbook `docs/deployment.md` → *Roles in the Basetool*

## Context

The Basetool authorises from `user_roles` alone (ADR-0355): a member who holds the stored `Admin`
role gets `ROLE_ADMIN` and every permission of the role on every request. The second factor of an
admin lives entirely in Keycloak: the hardened browser flow asks for an OTP of every holder of the
realm role `Admin` (REQ-SEC-082, step 11), and the realm role is only the marker of that condition
(ADR-0355 *Amendment 3*).

The security analysis of 2026-11-30 (finding 01) found that nothing on the Basetool's side checks
that the factor was actually presented. An account whose stored `Admin` the realm role does not
mirror, a login path the conditional sub-flow does not cover, a flow binding lost in a realm
change, or a bootstrap subject without the realm role, each yields full Admin rights from a
password alone, and neither the backend nor the web can tell.

Keycloak can state the methods of the login in the access token: its AMR mapper writes the standard
`amr` claim (RFC 8176), a JSON array that lists `otp` once the OTP step ran.

## Decision

We will let the stored `Admin` role confer its rights only when the access token attests a second
factor: its `amr` claim lists `otp`. There is no freshness limit: the attestation of the session's
login counts until the session ends.

- **The authority assembly checks it.** `CustomJwtGrantedAuthoritiesConverter` builds a token's
  authorities from the stored roles other than `Admin` when `amr` lacks `otp`, so `ROLE_ADMIN` and
  every permission only the Admin role grants are left out; the memberships that `KRT Member`
  unlocks confer as before. It adds the marker `ADMIN_SECOND_FACTOR_REQUIRED`, which has no `ROLE_`
  prefix and no place in the role hierarchy, so no gate matches it. An admin who holds nothing else
  carries the marker alone, not `ROLE_NO_ROLE`, so the account is not routed to the no-role page.
  Each assembly that withholds the role counts `basetool_admin_second_factor_withheld_total`.
- **The cache separates the two tokens.** The authorities cache key fingerprints every claim but
  `iat`, `exp`, `nbf` and `jti` (ADR-0174), so a step-up token never meets the entry of the same
  session's token without the factor.
- **The database-built actors follow the token.** The bank's actor of a web caller whose token
  withholds `Admin` drops the stored role before the hierarchy applies, as the exchange path does
  (`BankActors#withoutAdmin`, `BankActors#ofCaller`; ADR-0352 keeps the policy free of the security
  context, so the adapter passes the fact). The ingest gateway's acting-member path reads no member
  token and its reduction never keeps `Admin` (REQ-XCH-009), so it is unchanged.
- **The caller's own views tell the truth.** `/api/v1/users/me` lists the roles and permissions
  without `Admin` while the marker is present, so the web's role sync (ADR-0122) shows no admin
  surface; `/me/capabilities` and `/me/layout` carry `adminSecondFactorRequired`.
- **The web offers the step-up.** The page head and the start page show a warning alert with a
  link to `/oauth2/authorization/keycloak?step_up=second-factor`; for exactly that value the
  frontend adds `prompt=login`, Keycloak authenticates again and runs the admin OTP step, and the
  first request after the login re-reads the roles instead of waiting for the next resync.
- **Keycloak goes first.** The AMR mapper on `basetool-frontend` and the OTP references of the
  hardened flows are provisioned before this release reaches production; without them every admin
  loses `Admin` until they are.

## Consequences

- **Easier:** Admin rights now need what REQ-SEC-082 always meant them to need, checked where they
  are used. A gap in the Keycloak flows shows as a missing Admin role and a notice, not as a silent
  bypass. The marker tells the admin why and what to do.
- **Harder / costs accepted:** the release order is binding — the realm change first, then the
  Basetool. The bootstrap subject (`APP_BOOTSTRAP_ADMIN_SUBS`) also needs the factor: the grant
  stores `Admin`, the realm role follows, and the next login with the OTP unlocks it. Local and test
  realms need the AMR mapper too; the generated E2E and exchange sandbox realms give every
  `basetool-frontend` token a hardcoded `amr: ["otp"]`, since their throwaway admins have no OTP
  device, so the E2E suite and the sandbox walkthrough keep reaching the admin surfaces, and the
  step-up itself is not exercised end to end.
- **Not covered:** a token stays valid for its lifetime after the factor; a stolen session keeps
  Admin until it ends. A freshness limit (`auth_time`) was left out on purpose.

## Alternatives considered

- **Keep relying on the Keycloak flow alone** — rejected: it is the gap the finding describes; the
  Basetool cannot see whether the flow ran.
- **Check the realm role `Admin` in the token** — rejected: ADR-0355 moved authorisation off the
  token's roles, and the realm role says who should be asked, not who was.
- **Check `acr` / a level of assurance** — rejected: it needs step-up levels configured per
  authenticator and a mapping the realm does not have; `amr` names the method directly.
- **Require a fresh factor (`auth_time` within a window)** — rejected by the owner for now: the
  re-authentication cost on every admin session outweighs the gain at the squadron's scale.
- **Refuse the whole request, or give an admin-only account `ROLE_NO_ROLE`** — rejected: the admin
  could not see why or reach the step-up, and an admin's member rights do not depend on the factor.

> **Doc type:** Living spec — kept in sync with `main`. Last reviewed: 2026-09-25.
> **Owner area:** AUTH/SEC · **Related ADRs:** ADR-0030 (federation + first-login gate); ADR-0036 (Discord link recognised from the federated identity); ADR-0051 (account-existence precheck denies a colliding first-login); ADR-0111 (admin-mediated linking of a Discord registration to an existing account)

# Discord integration — login, membership gate & admin approval

## Context & goal

Members should be able to log in to Basetool with their Discord account, but **only** if they are
verified DAS KARTELL members — present in the `das-kartell` Discord guild **and** holding the
`KRT-Mitglied` role. Discord login is **additive** to the existing Keycloak credential login. A
brand-new Discord user lands in a **PENDING** state with no access until an admin approves; admins
are notified. Approval grants `KRT Member` (REQ-SEC-088); further Basetool roles and org-unit
memberships are assigned **manually** with the existing tooling — the automated Discord-role → app-role/unit **sync** (Track 2) was closed as not planned and is out of scope here.

This is epic **#720, Track 1** (issues #721–#725). The federation and the gate are implemented in an
owned Keycloak provider module (`keycloak-spi/`), per [ADR-0030](../adr/0030-discord-federation-first-login-membership-gate.md).
The backend half — login-time reconciliation, the approval queue and the account merge — lives in
`UserReconciliationService` (sync), `UserRegistrationService` (approve / reject / reopen / link) and
`UserDeletionService` (FK-safe delete).

> **Numbering note.** Requirement ids are stable. Two ids in this file were renumbered once, on
> 2026-09-22 and on the owner's decision, because each had also named a different requirement: this
> file keeps `REQ-DATA-006` (Discord account link), while the guild-nickname requirement below was
> `REQ-DATA-008` and is now `REQ-DATA-018` — `REQ-DATA-008` stays with the user-deletion FK handling
> in [`data-persistence.md`](data-persistence.md), whose covering-index rule moved to `REQ-DATA-017`.
> See the renumbering table in [`INDEX.md`](INDEX.md).

## Requirements

### REQ-DATA-006 — Discord account link on the user

Every Basetool user MAY carry a single Discord account id. The `app_user.discord_user_id` column
(nullable, **unique**, text) records the Discord user id (numeric snowflake). The source of truth is
the Keycloak **federated-identity link** (`discord` alias), not the import-time user attribute, so
the link is recognised for an account however and *whenever* it was linked — registered via Discord
**or** an existing credential account linked later, whether the member self-linked via the Keycloak
Account Console (ADR-0036) or an admin linked a pending registration onto it from the approval queue
(REQ-SEC-026, ADR-0111). It reaches the backend two ways, both
persisting onto this column: (1) the `discord_user_id` token claim, emitted by the SPI
`DiscordFederatedIdentityMapper` from the federated link on **every** login (so even a pure
credential login of a linked user carries it), persisted by `UserReconciliationService.syncUser(Jwt)`; and (2) the
scheduled Admin-API user sync, which reads `GET /users/{id}/federated-identity` and persists the
`discord` link via `UserReconciliationService.syncUser(KeycloakUserDto)` — back-filling accounts with no re-login.
Path (2) is **incremental** (5000-account scaling, ADR-0085): the sync reads the federated-identity
endpoint only for roster users who do **not** already carry a local link (`getKnownDiscordLinkedUserIds`
is the skip-set), so the already-linked majority is never re-read; a *relink* to a different Discord
account is still caught by path (1) at the linker's next login. `null` for users who never linked
Discord. Because the link is the recognition key
for a returning Discord user, it must be unique across users; Postgres treats `NULL` as distinct, so
all credential-only users coexist.

**Acceptance**

- [ ] `app_user.discord_user_id` exists: nullable, `VARCHAR(32)`, with a unique constraint (V172).
- [ ] The JPA `User` entity maps it (`@Column(name = "discord_user_id", unique = true)`), and
  `ddl-auto: validate` boots clean against the migration.
- [ ] Two distinct users cannot hold the same non-null Discord id (DB unique).
- [x] The backend persists the `discord_user_id` onto the user row whenever it sees it — from the
  token claim on any login (`syncUser(Jwt)`) and from the Admin-API federated-identity read on the
  scheduled sync (`syncUser(KeycloakUserDto)`). Both paths only **set** the link, never clear it on a
  missing value (a best-effort lookup returns `null` on failure, which must not wipe a real link).
- [x] **A snowflake another account already holds is never written.** `app_user.discord_user_id` is
  UNIQUE (V172), so a blind write against a claimed snowflake fails the flush and takes the whole
  per-user reconciliation with it -- which is how a member ended up soft-deleted while present in
  Keycloak (#1826, and REQ-SEC-043 for the second half of that). Both write paths consult
  `UserRepository.findIdByDiscordUserId` first and **skip** the write when a different row holds it,
  counting the collision (`basetool_user_discord_link_collisions_total`, untagged -- a snowflake is
  unbounded personal data per REQ-OBS-004) and logging both `app_user` ids and neither the snowflake
  nor a handle. Skipping is proportionate: the link is display-only (REQ-SEC-019 exposes a boolean),
  so a stale-empty column costs an icon while a thrown reconciliation costs the member their roster
  presence. The collision is a *state* -- it recurs every run until an admin consolidates the two
  accounts -- so `UserDiscordLinkCollision` alerts for as long as it stands, and the link lands
  normally on the first run after the duplicate row is gone, with no manual repair.
- [x] The `discord_user_id` claim is sourced from the federated link by `DiscordFederatedIdentityMapper`,
  so it is present for accounts linked **after** creation and on **every** login method — not only for
  accounts that registered via Discord (ADR-0036, fixes the missing member-list indicator).
- [x] A Discord login is recognised **only** by the Keycloak subject / `discord_user_id`, never by
  `preferred_username`. The legacy username fallback (kept for pre-UUID credential rows) is suppressed
  for a Discord login, so a fresh Discord identity is never silently matched onto a pre-existing row —
  no account-link or privilege inheritance, and the PENDING gate (REQ-SEC-017) can never be bypassed
  that way. Surfacing the link claim on an existing user's login does not re-trigger the PENDING gate:
  the "new registration" decision keys off `created` (no row by subject), which an existing user is not.
  This subject-only rule governs how a returning Discord login is **matched onto** a row (to link or
  inherit); it does **not** preclude a username / server-nickname / e-mail comparison made purely to
  **reject** a brand-new first-login that collides with an existing account and redirect it to manual
  linking (REQ-SEC-022). That comparison never links and never inherits, so the no-silent-inheritance
  guarantee is preserved — and strengthened.

**Enforced by:** `BackendApplicationTests` (schema validate) · `UserReconciliationServiceTest` — `DiscordSyncTests` (subject-only recognition: a Discord login never consults `findByUsername`; a snowflake held by another account is skipped and counted, an unclaimed one is written) and `SyncKeycloakUserTests` (scheduled sync back-fills the Discord link, and leaves it untouched on a `null`) · `KeycloakServiceTest` (the Admin-API sync attaches the `discord` federated id, ignores other IdPs) · `DiscordFederatedIdentityMapperTest` (claim derived from the federated link) · **Code:** `User`, `V172__add_discord_user_id_to_app_user.sql`, `UserReconciliationService.syncUser` / `.applyDiscordLink`, `UserRepository.findIdByDiscordUserId`, `KeycloakService.fetchUsers`, `DiscordFederatedIdentityMapper` · **Issues:** #721, #724, #1826 · **Decision:** ADR-0036

### REQ-SEC-019 — Discord-link indicator in member management (admin-only, no raw id)

The admin member-management page (`/members`) surfaces whether each account is Discord-linked, as a
read-only column **between** the "Rang" and "Status" columns. The signal is a derived
boolean `UserDto.discordLinked` — `true` iff the user has a non-blank `discord_user_id`
(REQ-DATA-006) — computed in `UserMapper.toDto`. The **raw Discord id (snowflake) is never carried
in any DTO**; only the boolean fact of the link leaves the backend, consistent with the
never-log/never-expose-Discord-id posture of REQ-SEC-016. The page is already `@PreAuthorize(ADMIN)`
(frontend) so the indicator is admin-only; every peer redaction shape that strips PII leaves
`discordLinked` `null`. Only surfaces that apply the peer projection strip it — `GET
/api/v1/users/{id}`, the user list/search, and the job-order assignees.
The mission surfaces (`GET /api/v1/missions/{id}` and the finance ledger) strip it for every caller
below Logistician (ADR-0159) — participants and assigned-ship owners go through
`MissionPeerRedactor.cleanupUserForPeer` — but a Logistician-or-above caller still receives the full
nested `UserDto`, `discordLinked` included, by the documented member tier of `UserMapper#toDto`. So
`discordLinked` is admin-only **on the surfaces that redact**, not on every nested one. The visual treatment follows the monochrome-icon
design-system convention: linked → the Discord brand mark in the inherited link/text colour
(`currentColor`, like the sibling GitHub mark), not linked → a muted em-dash.

**Acceptance**

- [x] `UserDto.discordLinked` is `true` exactly when `app_user.discord_user_id` is non-null and
  non-blank, derived in `UserMapper.toDto`; the raw id is never added to any DTO.
- [x] `/members` renders a Discord column between "Rang" and "Status": a linked account
  shows the `krt-icon-discord` brand mark (neutral `currentColor`, with a localized title/aria-label),
  a non-linked account shows a muted em-dash.
- [x] The peer redaction shapes (`UserDirectoryService` (through `UserDtoRedaction.toPeerShape`) and the shared
  `MissionPeerRedactor.cleanupUserForPeer`, used by both the mission and finance-ledger views) set
  `discordLinked = null`, so it is not exposed to non-admin viewers.
- [x] The three message bundles (default/de/en) carry `members.discord`, `members.discord.linked`,
  `members.discord.not_linked` (umlauts `\uXXXX`-escaped in the `.properties`).

**Enforced by:** `UserMapperTest` (linked / not-linked / blank-id → `discordLinked`) · `MembersPageDiscordColumnRenderTest` (icon rendered only for the linked member + column header) · `DtoOpenApiContractTest` (frontend mirror ⊆ committed `openapi.json`) · `MessageBundleConsistencyTest` (key parity) · **Code:** `UserDto`, `UserMapper`, `identity/members.html`, `messages*.properties`

### REQ-SEC-016 — Fail-closed guild + KRT-Mitglied membership gate

A Discord login MUST be denied (no Keycloak session issued) unless the federated Discord user is a
member of the configured guild **and** holds the configured `KRT-Mitglied` role, matched by
**numeric role id** (never display name). The check runs inside the Keycloak first-broker-login flow
(`DiscordGuildRoleGateAuthenticator`), calling `GET /users/@me/guilds/{guildId}/member` with the
brokered user access token (scope `guilds.members.read`). It **fails closed**: any ambiguity — 5xx,
timeout, network error, malformed body, or `429` after the retry budget — denies the login, distinct
from a clean `404` (not in guild). Tokens, payloads and Discord ids are **never logged**.

**One guild-member read per first login** (KC-PERF-01, 2026-09-22). The gate reads the member
object once (`DiscordMembershipChecker.lookup`) and takes both the role decision and the server
nickname the REQ-SEC-022 precheck needs from that one answer; it used to read the same endpoint a
second time for the nickname. All Discord calls of the provider JAR share one `HttpClient`
(`DiscordHttp.CLIENT`) instead of three.

**The user's token goes to Discord and nowhere else.** The gate's configurable `apiBaseUrl` is
accepted only as `https://discord.com` (default port, no user info, `DiscordHttp.isDiscordApi`);
any other value denies the login before the brokered token is sent. Every Discord answer — the
profile (`DiscordProfileReader`), the guild member and the nickname read, error answers included —
is read through the same byte budget (`DiscordHttp.MAX_RESPONSE_BYTES`, 64 KiB), so an oversized
answer fails the call instead of being buffered.

**Acceptance**

- [x] In-guild **and** holds `KRT-Mitglied` (HTTP 200, `roles[]` ∋ role id) ⇒ login allowed.
- [x] In-guild but missing the role ⇒ denied.
- [x] Not in guild (clean 404) ⇒ denied.
- [x] 5xx / timeout / malformed body / 429-after-retries ⇒ denied (**fail closed**).
- [x] Role is matched by numeric id; renaming the Discord role does not change the outcome.
- [ ] No token, payload or Discord id appears in any log line. _(by design — only the coarse decision is logged; proven by the T1.4 PII grep.)_
- [ ] Credential (non-Discord) login is unaffected by the gate. _(T1.4 e2e.)_
- [x] The landing page and the logged-out sidebar expose a **localized** Discord login entry point (`nav.login.discord`, all three message bundles) that brokers the login this gate guards. It carries the Discord brand mark, which inherits the link colour (`currentColor`) like the footer GitHub mark — no hard-coded blurple, per the monochrome-icon design-system convention.
- [x] The Keycloak login page itself renders configured (non-hidden) IdPs as social buttons via the
  krt-theme `login.ftl` social block, so the Discord entry point is reachable from the credential
  form, the extractor's device-grant verification page, and any direct login — not only the app
  sidebar. Requires the `discord` IdP's "Hide on login page" = OFF. With no visible provider
  the form also omits the divider that introduces these buttons.
- [x] A failed username/password login points to the Discord button: the krt-theme overrides
  `invalidUserMessage` (DE/EN) with the hint that an account registered through Discord has no
  password. The text is the same for every failed attempt, whether the username exists or not, so
  it reveals no account.

- [x] The gate makes exactly one Discord call per first login; the precheck's nickname comes from
  that call's member object (`DiscordGuildRoleGateAuthenticatorTest`).
- [x] An `apiBaseUrl` other than `https://discord.com` denies the login without a Discord call;
  a profile or member answer above 64 KiB, an error answer included, fails the call
  (`DiscordHttpTest`, `DiscordProfileReaderTest`, `DiscordGuildRoleGateAuthenticatorTest`).
- [x] A denial (this gate or REQ-SEC-022) drops the brokered Discord context
  (`AbstractIdpAuthenticator.BROKERED_CONTEXT_NOTE`) from the authentication session, so a retry
  in the same browser starts a fresh first-broker-login. Otherwise Keycloak detects a *nested first
  broker flow* on the retry and bounces the user back to the login page until the session expires
  — which also strands a member who has just been given the role (`DiscordGuildRoleGateAuthenticatorTest`).
- [x] A denial (this gate or REQ-SEC-022) redirects the browser with a `303` to the provider JAR's
  public notice page `/realms/{realm}/basetool-notice/{discord-membership-denied|discord-account-exists}`
  (ADR-0030 amendment 1), carrying the `client_id` of the client that started the login. The page
  renders the localized HTTP 403 from a request without any cookie or authentication session — the
  redirect belongs to a navigation that began on discord.com, so the browser withholds Keycloak's
  SameSite=Strict cookies — and renders it again on every reload, at any later time, without
  re-entering the broker flow, contacting Discord or issuing a user session. It links back to the
  client only when `client_id` names an enabled client of the realm; an unknown notice is `404`
  (`DiscordGuildRoleGateAuthenticatorTest`, `LoginNoticeResourceTest`, `LoginNoticeTest`).
- [x] The `blackbox-public-login-notice` probe requires the membership notice to answer `403` with
  its text; `KeycloakLoginNoticeBroken` fires when it does not while Keycloak serves its discovery
  document (REQ-OBS-012, `keycloak_login_notice_alert_test.yml`).
- [x] The denial page (`discordMembershipDenied`, krt-theme DE/EN) says the Basetool is open only to
  verified members, that this also holds for connecting another application (an exchange client's
  device login, REQ-XCH-005), and that a member who has just been given the role signs in again.

**Enforced by:** `DiscordMembershipCheckerTest` (keycloak-spi) proves the decision matrix · `DiscordGuildRoleGateAuthenticatorTest` (exactly one Discord call per first login; where a denial sends the browser) · `LoginNoticeResourceTest` / `LoginNoticeTest` (the notice page) · `MessageBundleConsistencyTest` (frontend) pins the `nav.login.discord` key across the default/de/en bundles · **Code:** `DiscordGuildRoleGateAuthenticator(+Factory)`, `DiscordMembershipChecker`, `notice/LoginNoticeResource(+Provider, +Factory)`, `kernel/fragments/sidebar.html`, `kernel/fragments/icons.html` (`krt-icon-discord`) · **Issues:** #723, #725

### REQ-SEC-071 — A Discord login that returns to the wrong browser ends on a page with a way back

A Discord login leaves the app origin for one hop (`discord.com/…/oauth2/authorize`, see the
2026-09-25 correction in [ADR-0166](../adr/0166-identity-moves-onto-the-app-origin.md)). When the
callback to `/auth/realms/basetool/broker/discord/endpoint` arrives in a browser context that holds none of
Keycloak's login cookies (`AUTH_SESSION_ID`, `KC_RESTART`, `KEYCLOAK_IDENTITY`), Keycloak cannot
resume the login and logs `IDENTITY_PROVIDER_LOGIN_ERROR` with `error="cookie_not_found"`
(`SessionCodeChecks.initialVerifyAuthSession`, Keycloak 26.7.4). Known triggers: Discord finishing
the authorization in the Discord app or another browser, an installed iOS web app whose Discord hop
opens outside the app, a callback URL reopened from history after logout, blocked cookies. None of
them can be repaired server-side — the broker `state` is bound to the browser that started — so the
requirement is that the member is never stranded:

- **The error page links back to the app.** `basetool-frontend` carries `baseUrl` = the public
  origin + `/`, so Keycloak's `error.ftl` renders its *"« Zurück zur Applikation"* link. Without it
  the link is not rendered at all, while the page's own text tells the member to click it. Converged
  by `scripts/provision-keycloak-realm.py` (`REQ-OPS-033`, ADR-0202 amendment 3).
- **The message names the real causes.** The `krt-theme` login messages override
  `cookieNotFoundMessage` (DE/EN): the login was finished in a different app or browser than it was
  started in, an old login page was reopened, or cookies are blocked — and the member starts again
  from the link, completing every step in the same browser. Keycloak's own text blames disabled
  cookies only.
- **The expired page's language links lead on.** A Discord button or callback that was already used
  ends on Keycloak's *"Diese Seite ist nicht mehr gültig"* page, rendered at
  `/broker/discord/{login|endpoint}`. Keycloak 26.8.4 builds that page's language links from the
  request path without its `session_code` or `state`, so each of them answered `400` and logged
  `ERROR … IdentityBrokerService … invalidRequestMessage`. On a broker path the login forms provider
  `krt-freemarker` points them at the login's last step instead, the target of the page's own
  continue link, in the chosen language (ADR-0228 amendment 2). On every other path the links stay
  Keycloak's.
- **Nothing new is logged or measured.** The event stays in Keycloak's event log and in
  `keycloak_user_events_total{event="identity_provider_login", error="cookie_not_found"}`, which the existing
  `KeycloakLoginErrorSpike` alert already reads.

**Acceptance**

- [x] A callback replayed without cookies from a login started elsewhere produces the
  `cookie_not_found` event, and with `baseUrl` set the page carries `#backToApplication` pointing at
  the public origin; without it, it carries none. _(reproduced 2026-09-25 against a local Keycloak
  26.7.4 distribution with the krt-theme and a throwaway realm; the theme has no automated harness.)_
- [x] The page shows the krt-theme text in German and English.
- [x] On the expired page of a reused Discord button and of a reloaded Discord callback, both
  language links open the login page in the chosen language, and Keycloak logs no
  `invalidRequestMessage`. _(`ExpiredPageLanguageLinksTest`; reproduced and checked 2026-12-23
  against a local Keycloak 26.8.4 with the krt-theme and a throwaway realm.)_
- [x] `provision-keycloak-realm.test.sh` cases 2 and 5: a new frontend client is created with the
  `baseUrl`, and an existing one without it is converged.
- [x] Production's `basetool-frontend` carries the `baseUrl`. _(2026-09-25: set by the owner by
  hand in the Admin Console — Home URL `https://profit-base.online/` — not through the provisioner
  `--apply` this item first named; confirmed by a read-only query of the Keycloak database. It is
  the value the provisioner converges to, so its next production run should plan no `baseUrl`
  change.)_

**Enforced by:** `scripts/provision-keycloak-realm.test.sh` · `ExpiredPageLanguageLinksTest`
(keycloak-spi) · review of the theme bundles ·
**Code:** `scripts/provision-keycloak-realm.py` (`client_specs`, `basetool-frontend`),
`keycloak-theme/krt-theme/login/messages/messages_{de,en}.properties`,
`DeviceConsentLoginFormsProvider.createCommonAttributes` · **Decisions:**
[ADR-0202](../adr/0202-a-realm-is-brought-to-the-production-shape-by-a-provisioner-that-never-deletes.md)
amendment 3,
[ADR-0228](../adr/0228-a-login-forms-provider-shows-the-device-code-on-the-consent-page.md)
amendment 2

### REQ-SEC-022 — Deny a colliding Discord first-login & redirect to account linking (fail-open)

A **brand-new** Discord first-broker-login MUST be denied — and the user pointed at linking their
existing account — when the incoming Discord identity collides with an account that already exists:
the Discord **username** or the **per-guild server nickname** matches (case-insensitively) an
existing account's login **username** or in-app **display name**, or the Discord **e-mail** matches
an existing account's e-mail. This stops a member who already has a Basetool/credential account from
silently creating a duplicate `PENDING` registration; instead they are told to link Discord to their
existing account (Account Console → Linked accounts → Discord, ADR-0036).

The check runs as the **second stage** of the first-broker-login gate
(`DiscordGuildRoleGateAuthenticator`), **after** the fail-closed membership gate (REQ-SEC-016) admits
the user and **before** the Keycloak user is created. Because the in-app display name lives only in
the backend, the gate asks the backend over an internal **HTTPS** endpoint (`POST
/internal/discord/account-existence`, guarded by a shared secret in the `X-KRT-SPI-Secret` header)
whether a match exists; only the boolean fact crosses the wire — no account data — and the candidate
names/e-mail are **never logged** (REQ-OBS). On a confident match the gate ends the flow with
`ACCESS_DENIED` (no session, no `app_user` row) and sends the browser to the localized
`discordAccountAlreadyExists` notice page (`basetool-notice/discord-account-exists`, REQ-SEC-016). It matches **only to reject** — never to link or inherit, which REQ-DATA-006 still
forbids — so it strengthens, not weakens, the anti-impersonation posture.

**Fail-open by design (the inverse of REQ-SEC-016).** This is a duplicate-account guard, not a
security boundary, so any ambiguity lets the registration proceed to the normal PENDING queue rather
than blocking a legitimate new member: the precheck is **skipped** when the feature is unconfigured
(no `KRT_BACKEND_PRECHECK_URL` / `KRT_DISCORD_SPI_SHARED_SECRET`), when the URL is not `https://`
(HTTPS only — never HTTP), or when the flow is an **account-linking** flow (an already-authenticated
session, ADR-0036, so the precheck never denies the very account being linked); and a backend error,
timeout, TLS failure, or unparseable answer is treated as "unknown" → allow. Certificate validation
is **never** disabled — the SPI trusts the backend's internal-CA leaf through a PKCS#12 truststore
(in production the CA-only internal truststore of REQ-SEC-070), and a TLS failure simply fails
open.

**Acceptance**

- [x] A new Discord first-login whose username / server nickname matches an existing account's
  username or display name, or whose e-mail matches an existing e-mail, is denied with the
  `discordAccountAlreadyExists` page; no session is issued and no `app_user` row is created.
- [x] The match is case-insensitive and the backend returns only `{ "exists": <bool> }` — never any
  account data; the candidate names/e-mail are never logged.
- [x] The precheck is skipped (fail-open allow) when unconfigured, when the URL is not HTTPS, when
  the backend answers non-200 / errors / times out, or when the answer is unparseable.
- [x] The precheck is skipped during an account-linking flow (already-authenticated session,
  ADR-0036), so linking Discord to an existing account is never denied against that account.
- [x] The SPI calls the backend over HTTPS only, trusting it via a configured PKCS#12 truststore;
  certificate validation is never disabled. A blank backend shared secret disables the endpoint (503).
- [x] A configured (non-blank) backend shared secret must be **at least 32 characters** — the endpoint
  is `permitAll` and deliberately exempt from the `/api/**` rate limiter, so the shared secret is its
  only credential and must not be a short, online-guessable value. A weaker value fails context
  startup (`DiscordSpiPrecheckProperties#isSharedSecretBlankOrStrong` `@AssertTrue`), while a blank
  value stays valid because it disables the endpoint.
- [x] The two krt-theme login bundles (de/en) carry `discordAccountAlreadyExists`.
- [x] The production keycloak unit mounts the CA-only internal truststore
  (`/etc/basetool/secrets/tls/truststore.p12` at `/run/secrets/internal-truststore.p12`) and points
  the SPI at it: `KRT_BACKEND_TRUSTSTORE_PATH` and `KRT_BACKEND_TRUSTSTORE_PASSWORD` are fixed in
  `docker-compose.yml` (the password the three apps use for that store), not chosen by the host
  `basetool.env`, and no hand-installed store or drop-in is involved. A Keycloak start that cannot
  load the store raises `KeycloakBackendTruststoreUnreadable`, and a first login whose precheck
  cannot reach or trust the backend raises `KeycloakAccountExistenceProbeFailing`.

> [!warning] Production status — 2026-11-13
> The items above are proven by tests and by the generated unit. **On production the precheck has
> failed open twice.** Until 2026-09-25 the truststore `basetool.env` named had never existed; it
> was then built by hand and mounted by a hand-installed keycloak drop-in. That drop-in was later
> lost, and Keycloak again logged `Failed to load the backend truststore; the Discord
> account-existence precheck will fail open until it is fixed.` (`NoSuchFileException:
> /run/secrets/backend-truststore.p12`) at every start; every colliding first login landed
> `PENDING` instead of being denied. The managed mount above (ADR-0051 amendment) fixes it with
> the deploy of the release that carries it, which restarts keycloak; the leftovers of the
> hand-built store are a one-time host cleanup
> ([`deployment.md` → *One-time cleanup*](../deployment.md#one-time-cleanup-the-hand-built-precheck-truststore)).
> Runbook: [`DISCORD_KEYCLOAK_SETUP.md` §7.3](../keycloak/DISCORD_KEYCLOAK_SETUP.md#73-truststore-for-the-backend-certificate).
> A release rollback to one from before the managed mount runs the precheck without a truststore,
> so it fails open again until that release is replaced.

**Enforced by:** `BackendAccountCheckerTest` (fail-open HTTP matrix) · `DiscordGuildRoleGateAuthenticatorTest` (deny-on-exists with the right message key, allow-on-not-exists, fail-open on unknown, skip on linking / unconfigured / non-HTTPS) · `DiscordAccountExistenceServiceTest` (candidate normalisation + name/e-mail split + empty-candidate short-circuit) · `DiscordAccountExistenceControllerTest` (shared-secret gate: 503 unconfigured / 401 bad / 200 exists) · `DiscordSpiPrecheckPropertiesTest` (blank secret valid, <32-char secret rejected, ≥32-char secret valid) · `scripts/generate-quadlet.test.sh` (the keycloak unit mounts the internal truststore; the env template points `KRT_BACKEND_TRUSTSTORE_PATH` at it with the apps' password) · the Loki alerts `KeycloakBackendTruststoreUnreadable` and `KeycloakAccountExistenceProbeFailing` (`monitoring/loki/rules/fake/basetool-log-alerts.yml`, their wording held by `scripts/check-loki-rule-signatures.py`) · **Code:** `DiscordGuildRoleGateAuthenticator`, `BackendAccountChecker`, `BackendTrustSupport`, `DiscordGuildRoleGateAuthenticatorFactory`, `DiscordAccountExistenceController`, `DiscordAccountExistenceService`, `DiscordSpiPrecheckProperties`, `UserRepository#existsByLowerUsernameOrDisplayNameIn` / `#existsByLowerEmail`, krt-theme `messages_*.properties`, `docker-compose.yml` (the prod `keycloak` service's truststore mount and variables) · **Decision:** ADR-0051 (amended 2026-11-13)

HTTP response retention is bounded independently of the request timeout. The account-existence
precheck accepts at most 4 KiB; Discord membership/nickname replies accept at most 64 KiB. The
shared subscriber counts each buffer group before decoding and cancels upstream on overflow,
including chunked responses. An overflow denies membership, yields UNKNOWN for the deliberate
account precheck, and leaves the optional nickname absent. No response body enters diagnostics.

### REQ-SEC-026 — Admin-mediated linking of a Discord registration to an existing account

A member who already has a Basetool account but signs in via Discord **can slip past the fail-open
collision precheck (REQ-SEC-022)** and land in the PENDING approval queue as a seemingly-new
registration — typically because their Discord **username** differs from their in-app/server name
(the reported `<discord-handle>`/`<in-app-name>` case; *example anonymised 2026-09-22*). For exactly this, an admin can **link** such a pending
registration onto the existing account from the approval queue (`/admin/discord-registrations`,
ADMIN-gated) instead of approving a duplicate: the third **"Verknüpfen"** action opens a
server-searched account picker (the `remote-users` combobox over `/users/search`, so the admin finds
the account by its real name even when the Discord handle differs) and links it.

Linking moves the Discord identity onto the **surviving existing account** and disposes of the
throwaway Discord-registered account. It is orchestrated by
`UserRegistrationService.linkRegistrationToExistingAccount`. A read-only transaction reserves both
account IDs before preflight and through the Keycloak calls. The same reservations apply to account
consolidation (REQ-SEC-055). An overlapping request returns `409` before any Keycloak call. The
database changes commit in a separate transaction.

1. The pending row is optimistic-locked (client `version` echoed from `PendingRegistrationDto`,
   checked via `OptimisticLock.checkOptionalClient`) and must still be `PENDING` — else a `409`
   (`BusinessConflictException`). The target must be a **distinct, active** account that is **not
   already Discord-linked** — else a `409`.
2. The incoming Discord **snowflake is resolved authoritatively from Keycloak**
   (`KeycloakService.readDiscordLink`, `GET /users/{pendingId}/federated-identity`) — so linking
   works even when the `discord_user_id` claim mapper never persisted the id locally — **with a
   fallback to the persisted local `discord_user_id`** when Keycloak no longer knows the pending
   user. The fallback recovers a registration whose throwaway Keycloak user was already deleted by an
   earlier partial failure (its `app_user` row, and thus the snowflake, survives the rolled-back DB
   half); only when both are empty is there nothing to link (`409`). For the fallback to be
   reachable, `readDiscordLink` maps a **`404` (the Keycloak user no longer exists) to empty** rather
   than letting it propagate as a `500` — a deleted user has no readable link, so the local
   `discord_user_id` takes over; every other Admin-API error still propagates truthfully.
3. Keycloak writes (idempotent on retry), **in this order**: `DELETE
   /users/{pendingId}/federated-identity/discord` takes the identity off the throwaway (a `404` —
   user gone, or no link — is success), **then** `POST /users/{targetId}/federated-identity/discord`
   attaches it to the survivor (a `409` for the **same** snowflake is success; a different one is a
   genuine conflict). They require the sync service account to hold the **`manage-users`**
   realm-management role — the only Keycloak **writes** the backend makes, alongside the user delete
   in step 5 (`KeycloakService` is otherwise read-only).

   > [!danger] The order is the requirement, not a detail — Keycloak does not enforce one identity
   > per user
   > `FEDERATED_IDENTITY` is keyed on **(user, provider)**, which stops one user holding two Discord
   > accounts and says nothing about two users holding one; its index on `FEDERATED_USER_ID` is
   > **not unique**; and `addFederatedIdentity` checks only whether the *target* user is already
   > linked. Nothing refuses the second link (read at Keycloak **26.7.0**, the pinned version).
   >
   > What Keycloak does instead is fail later and worse: with two holders,
   > `getUserByFederatedIdentity` throws `IllegalStateException("More results found ...")`, so
   > **every subsequent Discord login of that member dies with a 500** until an admin unpicks it.
   > Linking before unlinking created exactly that state for the duration of the remaining calls,
   > and permanently whenever the DB half rolled back.
   >
   > Unlinking first does not weaken the retry safety, because that never rested on the *link*
   > surviving — it rests on the throwaway **user** surviving (it does; the delete is still last)
   > and on the local `discord_user_id` fallback below, which a rolled-back DB half leaves intact. A
   > failure between the two calls leaves the identity on nobody, so the member's next Discord login
   > lands as a fresh pending registration — visible and resolvable, unlike a 500.

4. The DB merge (transactional, self-proxied) deletes the throwaway `app_user` — freeing the unique
   `discord_user_id` — via the FK-safe `UserDeletionService.deleteUser` (after clearing its
   `inKeycloak` flag), then stamps the surviving account's `discord_user_id` (+ captured guild
   nickname) and writes an `ApprovalDecision.LINKED` audit row (against the surviving account, no
   PII). The `LINKED` value is whitelisted by the `chk_user_approval_event_decision` check constraint
   as of **V223** — the missing value originally rolled every link back with a `23514` violation.
5. Only **after** the DB merge commits is the throwaway Keycloak user removed (`DELETE
   /users/{pendingId}`, a `404` is success). Deleting it **last** is what makes a retry safe: a
   rolled-back DB half leaves the throwaway Keycloak user intact for a clean re-read next attempt.

REQ-SEC-022's login-time deny is **unchanged**: a confidently-colliding first-login is still denied
and redirected to self-service linking; this action resolves the registrations that the fail-open
precheck let through. Because a `PENDING` account carries **zero** authorities (REQ-SEC-017) until an
admin acts, no privilege can be inherited before the link, so the merge never widens access.

Linking moves no member data — its DB step deletes the throwaway account (step 4). The account
merge that moves data is REQ-SEC-046 in [`security-and-access.md`](security-and-access.md), which
states the exchange tables, and the RSI handle rule is REQ-SEC-072's.

**Acceptance**

- [x] A third **link** action on the ADMIN-only approval queue links a pending Discord registration
  onto an admin-chosen existing account via a server-searched account picker (`remote-users`).
- [x] The Discord federated identity is moved onto the surviving account in Keycloak and the
  throwaway Keycloak user + `app_user` row are removed; the surviving account gains `discord_user_id`
  (+ guild nickname). The snowflake is read authoritatively from Keycloak.
- [x] The action is optimistic-locked (stale / non-`PENDING` → `409`), rejects a self / non-active /
  already-linked target (`409`), and the frontend proxy relays the backend `409` verbatim
  (`propagateBackendError`) so `krt-fetch.js` keeps its reload-vs-toast distinction.
- [x] The Keycloak writes are idempotent (409-same-snowflake / 404-on-delete and 404-on-unlink
  treated as success); the throwaway is **unlinked before** the target is linked, so one Discord
  snowflake is never attached to two Keycloak users — asserted as an `InOrder`, because an unlink
  *after* the link would restore the very state it prevents. The identity moves before the DB merge
  and the throwaway-user **delete follows it**, so a retry after a DB failure re-reads the surviving
  throwaway user and re-applies cleanly. The snowflake
  resolves from Keycloak with a local `discord_user_id` fallback for the already-deleted-user case,
  and `readDiscordLink` maps a `404` (user gone) to empty so that fallback is actually reached
  instead of surfacing a `500`.
- [x] A `LINKED` `UserApprovalEvent` is recorded against the surviving account (no PII / free text).
  Discord registration is **not** a unified-audit area, so no `AuditEventType`/viewer-filter change.
- [ ] Operator: the sync service account is granted `manage-users` (on top of `view-users`)
  before deploy, or the link action `403`s at the Keycloak write.

**Enforced by:** `UserRegistrationServiceTest` (link happy path + guards: stale version, non-PENDING,
self / non-active / already-linked target, no-Discord-identity) · `KeycloakServiceTest`
(`linkDiscordIdentity` / `deleteUser` writes + 409/404 idempotency, `readDiscordLink`) ·
`AdminDiscordRegistrationsNicknameRenderTest` (link button + account picker render, `linkAjax`
forward) · `DtoOpenApiContractTest` (frontend mirror ⊆ committed `openapi.json`) ·
`MessageBundleConsistencyTest` (key parity) · **Code:** `UserRegistrationService`,
`DiscordRegistrationAdminController`, `KeycloakService`, `UserDeletionService`, `ApprovalDecision`,
`LinkRegistrationRequest` (backend + frontend), `AdminDiscordRegistrationsPageController`,
`identity/admin/discord-registrations.html`, `discord-registrations.js`, `messages*.properties` · **Decision:** ADR-0111

### REQ-SEC-017 — PENDING approval withholds all authorities (fail-safe default)

**Every** brand-new **non-admin** registration lands `PENDING` and is granted **no** authorities
until an admin approves — independent of whether the login arrived via Discord or credentials. The
PENDING decision is deliberately **decoupled from Discord detection**: it must not depend on the
optional `discord_user_id` claim/mapper, otherwise a misconfigured Keycloak (attribute/protocol
mapper absent) would let a federated login inherit the `ACTIVE` default and silently skip approval.
For a PENDING (or `REJECTED`) account the entire authority assembly (stored roles + permissions +
org-unit membership + cascade) is short-circuited to a single `ROLE_PENDING_APPROVAL`. Neither the
deleted `ROLE_GUEST` nor the `ROLE_NO_ROLE` marker that replaced it (V239, REQ-SEC-053) is carried:
the order matters, because a pending registration must be told it is pending rather than that it
holds no role. Approval moves the user to `ACTIVE`; rejection keeps them denied.
An account holding Admin in `user_roles`, a bootstrap subject of `APP_BOOTSTRAP_ADMIN_SUBS` included,
is auto-`ACTIVE` (bootstrap safety — the first admin can never be locked out, REQ-SEC-088). Both creation paths apply the rule — the interactive login (`syncUser(Jwt)`) and the
scheduled Keycloak reconciliation (`syncUser(KeycloakUserDto)`) — so the scheduler can never
pre-create an `ACTIVE` row that a later login would inherit. Admins are **notified** for every such
new PENDING registration (REQ-NOTIF-012), keyed off the PENDING transition itself and — like the gate
— independent of the `discord_user_id` claim, from whichever path first materialises the row
(interactive or scheduled) and exactly once. Approval grants `KRT Member`; further roles and units
are assigned manually (Track 1) — no automated mapping.

> **Trade-off (owner-approved 2026-06-20).** Making the default fail-safe means a brand-new
> **credential** account (created directly in Keycloak) now also requires a one-time Basetool
> approval, and the scheduled sync materialises not-yet-seen Keycloak users as `PENDING` rather than
> `ACTIVE`. This is the accepted cost of closing the mapper-misconfiguration bypass; pre-existing rows
> stay `ACTIVE` (V173 backfill), so only accounts created after this change are affected.
>
> The behaviour is gated by `app.registration.require-approval` (default **`true`** = prod). It is set
> to `false` **only** in the Playwright e2e stack (`APP_REGISTRATION_REQUIRE_APPROVAL=false` in
> `docker-compose.e2e.yml`), where `BackendSeeder` provisions fixture users on the fly and an
> interactive approval step would deadlock seeding on an ephemeral DB (no V173 backfill). There an
> account is active but holds no role until `E2eUserRoles` stores its roles at stack start. The approval
> lifecycle itself stays covered by backend unit tests, not e2e.

**Acceptance**

- [x] PENDING/REJECTED ⇒ only `ROLE_PENDING_APPROVAL`, whatever roles are stored; membership
  is never consulted, and neither `ROLE_GUEST` nor the `ROLE_NO_ROLE` marker is carried.
- [x] Every brand-new non-admin registration ⇒ `PENDING`, whether via Discord **or** credentials, and
  regardless of whether the `discord_user_id` claim is present (mapper-independent fail-safe).
- [x] The scheduled sync (`syncUser(KeycloakUserDto)`) creates a brand-new non-admin user `PENDING`
  too; it never changes an existing user's approval state.
- [x] A bootstrap subject is `ACTIVE` on first login, with Admin (REQ-SEC-088).
- [x] Approving a registration grants `KRT Member` (REQ-SEC-088).
- [x] The backend API is gated independently of the frontend redirect (which is UX, not the
  boundary): `PendingApprovalAccessFilter` refuses a caller whose sole authority is
  `ROLE_PENDING_APPROVAL` with a `403` (`code = PENDING_APPROVAL`) on every `/api/**` endpoint,
  exempting only the registration-status poll. Scope and exemption are decided on the **decoded**
  path via parsed `PathPattern`s: `getRequestURI()` is the raw percent-encoded URI while Spring MVC
  routes on the decoded one, so a raw `startsWith("/api/")` test waved `/%61pi/v1/missions` past the
  gate and let `RequestMappingHandlerMapping` decode and dispatch it — reaching the many writes gated
  only on `@PreAuthorize("isAuthenticated()")`. The default `StrictHttpFirewall` blocks `%2e` /
  `%2f` / `%25`, but not `%61`.
- [x] Approve ⇒ `ACTIVE` + audit row; reject ⇒ `REJECTED` + reason in the audit.
- [x] Concurrent approve ⇒ 409 (optimistic `@Version`).
- [x] Hard-deleting a since-removed (no-longer-in-Keycloak) account first cleans up its V173 approval
  audit: the subject's own audit rows are deleted, and the deciding-admin (`decided_by_id`) and the
  denormalised `app_user.approved_by_id` back-references on other rows are nulled. The three audit
  FKs carry no `ON DELETE` clause, so without this the delete fails with a `409`
  (`user_approval_event_user_id_fkey`); the approval audit of **other** users is preserved.
- [ ] Legacy rows backfilled `ACTIVE` (V173). _(schema-validated on boot; T1.4 e2e.)_
- [x] The PENDING waiting page (`identity/pending-approval.html`) states in plain language that the tool
  cannot be used until an admin approves the account, and sets the expectation that approval is
  manual and may take 1–2 days (`pendingApproval.message` / `pendingApproval.patience` in the
  default/de/en bundles).
- [x] The waiting page also tells the member that it need not stay open, that the decision arrives
  by e-mail at the address on the account (REQ-NOTIF-014), and that a member registered through
  Discord signs in again with "Mit Discord anmelden", never with a username and password
  (`pendingApproval.returnLater`).
- [x] **`PENDING` and `REJECTED` share the route but never the copy.** `BackendRoleSyncFilter`
  sends both to `/pending-approval` because both are equally access-less — that equivalence is
  access control, and it must not reach the text. `PendingApprovalPageController` therefore re-reads
  the caller's own status for the render and picks the copy from it: `REJECTED` gets the rejection
  block (`pendingApproval.rejected.*` — declined, **no** automatic unlock, contact an admin on
  Discord), `PENDING` gets the waiting block, and `ACTIVE` — reachable only via a stale bookmark or
  a tab left open across the approval — is redirected to `/` rather than shown a waiting page for an
  approval it already holds. **That redirect MUST first clear the session's cached approval verdict**
  (`BackendRoleSyncFilter.forgetApprovalVerdict`): the page is reachable only because the filter
  believes the caller is not approved, and it serves that belief from the session for a full
  re-check interval without a backend read — so redirecting while it survives bounces the browser
  between `/` and `/pending-approval` at full speed into the browser's redirect cap, rather than
  merely slowly. Clearing it puts the filter back on its never-read path, where a successful read
  admits the caller and a failed one yields "not pending", so neither outcome can loop. A rejected
  render omits the waiting block from the document entirely
  rather than hiding it, so no cache or broken script can put the waiting promise back on screen.
  An **unreadable backend renders the waiting copy**: the fail-safe direction here is the opposite
  of the authority gate's, because telling a still-pending member they were declined is the worse
  error. Rejection is terminal (`UserRegistrationService` answers a decision on anything but a
  still-`PENDING` row with a `409`), so the waiting copy shown to a rejected user promised an
  approval that could no longer arrive — a rejection from 2026-06-29 was still being reported as a
  stuck approval weeks later. The REQ-NOTIF-014 rejection mail closes the loop only for a member with
  an e-mail address on file and only best-effort, so this page stays the one channel a rejected
  member is sure to see. The admin's free-text reason is deliberately **not** shown
  (owner decision, 2026-08-19): it stays an audit/e-mail payload, so no read path exposes it here.
- [x] **An approval reaches the waiting member without any re-login.** The waiting page polls
  `GET /pending-approval/status` (exempt from the waiting-page redirect) every 20 s and forwards to
  the tool as soon as the status turns `ACTIVE`; the poll pauses while the tab is hidden. On the
  terminal `REJECTED` it stops **and swaps the waiting block for the rejection block in place** —
  both are rendered for a pending caller precisely so this needs no reload — because stopping alone
  would freeze the waiting promise on screen, which is the same defect one interaction later.
  Independently of the page being open, `BackendRoleSyncFilter` expires a non-terminal verdict after
  15 s (REQ-SEC-013, ADR-0122), so a member who simply returns later is let straight in. The page
  therefore promises automatic forwarding (`pendingApproval.help`) instead of instructing a
  re-login, and confirms it (`pendingApproval.approved`) before redirecting. A caller already
  `REJECTED` at page load is served no poll script at all.

**Enforced by:** `CustomJwtGrantedAuthoritiesConverterTest` (gate) + `UserRegistrationServiceTest` (approve/reject + 409) + `UserReconciliationServiceTest` (`DiscordSyncTests`: new credential ⇒ PENDING, new admin ⇒ ACTIVE; `SyncKeycloakUserTests`: scheduled-sync fail-safe) + `UserDeletionServiceTest` (approval-audit cleanup precedes the user delete) + `BackendRoleSyncFilterTest` (verdict expiry + poll-path exemption + `forgetApprovalVerdict`) + `PendingApprovalPageControllerTest` (status poll + the per-state render branch, incl. the unreadable-backend fallback and the redirect-loop regression) + `PendingApprovalRenderMvcTest` (the rendered page for all three states: which block exists, which is visible, which copy it carries, and whether the poll is wired) + `PendingApprovalAccessFilterTest` (backend `/api/**` gate, incl. the percent-encoded-prefix bypass) · **Code:** `CustomJwtGrantedAuthoritiesConverter`, `PendingApprovalAccessFilter`, `UserRegistrationService`, `UserDeletionService.deleteUser`, `UserApprovalEventRepository` / `UserRepository.clearApprovedBy` (delete-time FK cleanup), `DiscordRegistrationAdminController`, `BackendRoleSyncFilter` (waiting-page route), `PendingApprovalPageController`, `identity/pending-approval.html`, `pending-approval.js`, `messages*.properties` (`pendingApproval.*`) · **Issues:** #724, post-approval double re-login · **ADR:** ADR-0122

### REQ-SEC-090 — The approval queue stays current while an admin edits a registration elsewhere

An admin prepares a registration before approving it — display name, rank, squadrons, roles, a
leadership post — on a second tab while `/admin/discord-registrations` stays open. Every decision on
the queue is optimistic-locked on the account row's `version` (REQ-SEC-017, REQ-SEC-026,
REQ-SEC-034), so an edit of that row on the other tab leaves the queue echoing a stale version.

The queue MUST follow every committed write to an account it lists. The backend announces each
update or removal of a `PENDING` or `REJECTED` account in the `discord-registrations` section of the
`admin-dashboard` room after the commit (REQ-FE-015, ADR-0328). A JPA listener on `User` publishes
`DiscordRegistrationChangedEvent` from the flush, so every writer is covered: an admin edit, a login
refreshing the guild nickname, the Keycloak reconciliation, a merge. `RegistrationDashboardLiveSync`
maps it to the section like the module's other registration events. An `ACTIVE` account is on no
queue and announces nothing. A filed
registration and a decision announce through their events as before. A write that leaves the
account row alone — the role set with its own counter (REQ-SEC-088), an org-unit membership, a
leadership post — does not change the version the queue echoes.

The page re-renders both lists, open and rejected, as one server-rendered fragment in place, keeps
the selected tab and brings the counts in line. It renders the rows from that fragment after its own
decisions too, so the template is the only source of the row markup. A decision refused with `409`
re-renders the lists in place and says that the registration changed, instead of offering a reload.
A dialog resolves its registration only when it is confirmed, so the lists also refresh while a
dialog is open; a dialog whose registration left the lists meanwhile closes with the same notice.

**Acceptance**

- [x] An update of a `PENDING` or `REJECTED` account queues a `discord-registrations` frame for the
  commit, also when only the commit flushes it; an update of an `ACTIVE` account queues none.
- [x] `?fragment=panels` renders only the two queue panels, each row with its current version, and a
  failed read of the pending queue shows its error inside them.
- [x] The page follows the `discord-registrations` section of the `admin-dashboard` room, a key the
  relay whitelists.
- [x] A decision refused with `409` re-renders the lists in place with a toast and offers no reload.

**Enforced by:** `RegistrationQueueListenerTest`, `RegistrationQueueListenerIntegrationTest`,
`RegistrationDashboardLiveSyncTest`, `AdminDiscordRegistrationsNicknameRenderTest` (panels
fragment), `LiveSyncSectionMapParityTest` (seam map vs whitelist) · **Code:**
`RegistrationQueueListener`, `User`, `DiscordRegistrationChangedEvent`,
`RegistrationDashboardLiveSync`, `AdminDashboardLiveSync`,
`AdminDiscordRegistrationsPageController`, `identity/admin/discord-registrations.html`,
`discord-registrations.js`, `admin-discord-registrations.css` · **Related:** REQ-FE-001, REQ-FE-010,
REQ-FE-015, REQ-UI-034 · **Decision:** ADR-0328

### REQ-NOTIF-012 — Admins notified on new PENDING registration

When any brand-new non-admin account enters `PENDING` (awaiting approval), every admin receives
**exactly one** in-app notification (no Discord id or PII in the payload), via the existing
data-driven notification rule engine (a `ROLE` selector with `roleCode = 'ADMIN'`, mirroring
V160/V161). The trigger is the **PENDING transition itself** — deliberately **independent of the
optional `discord_user_id` claim/mapper**, exactly as the PENDING decision is (REQ-SEC-017). A missing
or misconfigured claim mapper must never silence an approval notification any more than it may let a
login skip the gate; and because there is no reliable Discord signal at first login without that
claim, the notification fires for **every** new PENDING registration regardless of source (Discord
**or** credential). Both creation paths announce it — the interactive login (`syncUser(Jwt)`) and the
scheduled Keycloak reconciliation (`syncUser(KeycloakUserDto)`) — each gated on `created`, so whichever
path first materialises the row emits the event and the other stays silent: exactly one notification,
no persisted "announced" flag, no double-fire on a scheduler-first row or a login-then-sync race. The
same after-commit trigger additionally e-mails every admin the same notice on a second channel
(REQ-NOTIF-015).

The notice disappears from **every** admin's inbox once the registration leaves the queue: approve
and reject (`UserRegistrationService#decide`) and the deletion of a still-pending registration
(`UserDeletionService#deleteUser`, the path linking onto an existing account takes too) publish the
notify-nobody `DISCORD_REGISTRATION_DECIDED`, which supersedes `DISCORD_REGISTRATION_PENDING` for that
registration (REQ-NOTIF-018). A merge keeps the registration pending and clears nothing; a reopened
rejection raises no new notice.

**Acceptance**

- [x] Approving, rejecting or deleting a pending registration clears every admin's
  `DISCORD_REGISTRATION_PENDING` notice for it, after commit; a refused deletion clears nothing.
- [x] A new PENDING registration publishes a `DISCORD_REGISTRATION_PENDING` after-commit event whose
  default rule (V174) resolves to every admin via a `ROLE` selector — fired on the PENDING transition,
  **not** gated on the `discord_user_id` claim, and from **both** the interactive and the scheduled
  sync paths (each gated on `created`).
- [x] No Discord id / token / e-mail rides the event (it carries only the user id + username).
- [x] Exactly one notification per admin, end to end (the `created` gate makes the two sync paths
  mutually exclusive for a given row).

**Enforced by:** `NotificationRuleEngineIntegrationTest#discordRegistrationPendingRuleNotifiesEveryAdmin` (V174 rule → ADMIN recipient → exactly one unread row, end to end) · `UserReconciliationServiceTest` — `DiscordSyncTests#newPendingRegistration_notifiesAdmins_evenWithoutDiscordClaim` (fires with the claim absent) and `SyncKeycloakUserTests` (scheduled path fires for a new non-admin, stays silent for an admin and for an already-persisted row) · `DiscordRegistrationPendingEvent` (no PII by construction) + `V174` seed · the clearing: `NotificationRuleEngineIntegrationTest#discordRegistrationPendingRuleNotifiesEveryAdmin` (end to end), `UserRegistrationServiceTest`, `UserDeletionServiceTest`, `NotificationLifecycleEventsTest` · **Code:** `UserReconciliationService.syncUser(Jwt)` / `.syncUser(KeycloakUserDto)`, `UserRegistrationService.stampNewPendingRegistration`, `DiscordRegistrationPendingEvent`, `DiscordRegistrationDecidedEvent`, `UserRegistrationService#decide`, `UserDeletionService#deleteUser`, `V174` · **Issues:** #724, #2413

### REQ-NOTIF-014 — User notified by e-mail on approval / rejection (reason included)

When an admin **approves** or **rejects** a pending registration, the decided user is notified **by
e-mail** — closing the loop the waiting page (REQ-SEC-017) opens. The approval mail tells them they
can now sign in; the rejection mail states they were declined **and includes the admin's free-text
reason** (a localized placeholder when none was given). Built on the reusable transactional e-mail
channel (REQ-NOTIF-013, [ADR-0064](../adr/0064-transactional-email-delivery-channel.md)): `approveUser` /
`rejectUser` publish a data-only `UserApprovalDecidedEvent` inside the deciding transaction; an
after-commit `@Async(MAIL_EXECUTOR)` listener composes a localized plain-text mail and sends it
best-effort. A rolled-back or 409-conflicting decision sends nothing; a mail failure never affects
the decision. The mail is localized in the configured default locale (`app.mail.default-locale`, no
per-user locale is stored yet). A user with no e-mail on file is silently skipped. Address, name and
reason are **never logged** (REQ-OBS).

**Acceptance**

- [x] Approving a PENDING registration publishes an approval `UserApprovalDecidedEvent`
  (`approved = true`, no reason); rejecting publishes a rejection event carrying the admin's reason
  (`UserRegistrationServiceTest`).
- [x] A stale-version (409) or non-PENDING (409) decision publishes **no** decision-mail event
  (`UserRegistrationServiceTest`).
- [x] The composed approval mail carries the approval subject/body; the rejection mail carries the
  rejection subject/body plus the reason (or a localized "no reason given" placeholder when blank)
  (`UserApprovalMailServiceTest`).
- [x] A recipient with no e-mail on file is skipped; the after-commit listener swallows any mail
  failure (`UserApprovalMailServiceTest`, `UserApprovalMailEventListenerTest`).
- [x] The `email.*` subject/body/greeting/sign-off/reason keys exist in all three backend bundles
  (default/de/en, umlauts `\uXXXX`-escaped) (`MessageBundleConsistencyTest`).

**Enforced by:** `UserRegistrationServiceTest` (publish on decide, none on 409) · `UserApprovalMailServiceTest`
(approval/rejection composition, reason placeholder, skip-on-no-email) · `UserApprovalMailEventListenerTest`
(delegate + swallow) · `MessageBundleConsistencyTest` (key parity + umlaut escaping) · **Code:**
`UserRegistrationService.approveUser`/`rejectUser`, `identity/api/events/UserApprovalDecidedEvent`, `identity/internal/UserApprovalMailService`,
`identity/internal/UserApprovalMailEventListener`, `messages*.properties` (`email.*`) · **Decision:** ADR-0064 · **Issues:** #720

### REQ-NOTIF-015 — Admins notified by e-mail on new PENDING registration

Alongside the in-app admin notification of REQ-NOTIF-012, every admin **with an e-mail address on
file** also receives that "a new registration is awaiting approval" notice **by e-mail** — the same
signal on a second channel, so an admin who is not currently in the tool still learns a registration
is waiting. It reuses the transactional e-mail channel (REQ-NOTIF-013,
[ADR-0064](../adr/0064-transactional-email-delivery-channel.md)) as its **second consumer** after the
account decision mail (REQ-NOTIF-014). The trigger is the **same** after-commit
`DISCORD_REGISTRATION_PENDING` event that raises the in-app notification — fired on the PENDING
transition itself, independent of the `discord_user_id` claim, from both the interactive
(`syncUser(Jwt)`) and the scheduled (`syncUser(KeycloakUserDto)`) paths (each gated on `created`) — so
the e-mail fires exactly when the in-app notification does, once per new PENDING registration
regardless of source.

Because the event carries no PII beyond the new user's display username (REQ-NOTIF-012), the mail
service resolves the admin **recipients** itself from the DB (`UserRepository.findAllAdmins()`) and
sends **one** localized plain-text mail per admin; admins without an address are skipped. Composition
and delivery run after commit on the `@Async(MAIL_EXECUTOR)` pool, best-effort: a rolled-back
registration mails nothing, and any send failure is swallowed so it never affects the registration or
the in-app notification. Each admin is greeted by their effective name and the new registrant's
username is interpolated into the body (a name-less variant when the event carried none); the mail is
localized in the configured default locale (`app.mail.default-locale`). Recipient addresses, names
and the username are **never logged** (REQ-OBS) — only the recipient count.

**Acceptance**

- [x] A new PENDING registration sends one pending-registration mail per admin with an e-mail on
  file, resolved via `UserRepository.findAllAdmins()`; admins without an address are skipped, and with
  no mailable admin nothing is sent (`PendingRegistrationMailServiceTest`).
- [x] The mail carries the pending-registration subject and a body containing the new registrant's
  username, or the name-less body variant when the event carried no username
  (`PendingRegistrationMailServiceTest`).
- [x] Composition/sending runs off-thread after commit on `MAIL_EXECUTOR`; the after-commit listener
  swallows any mail failure so the committed registration is never affected
  (`PendingRegistrationMailEventListenerTest`).
- [x] The `email.pendingRegistration.*` subject/body/bodyNoName keys exist in all three backend
  bundles (default/de/en, umlauts `\uXXXX`-escaped) (`MessageBundleConsistencyTest`).

**Enforced by:** `PendingRegistrationMailServiceTest` (per-admin composition, skip-on-no-email,
name-less body, empty-admins no-op) · `PendingRegistrationMailEventListenerTest` (delegate + swallow) ·
`MessageBundleConsistencyTest` (key parity + umlaut escaping) · **Code:**
`identity/internal/PendingRegistrationMailService`, `identity/internal/PendingRegistrationMailEventListener`,
`identity/api/events/DiscordRegistrationPendingEvent`, `identity/api/UserRepository#findAllAdmins`,
`messages*.properties` (`email.pendingRegistration.*`) · **Decision:** ADR-0064 · **Issues:** #720

### REQ-DATA-018 — Discord guild nickname captured at login & shown at approval (admin-only)

> **Renumbered 2026-09-22:** this requirement was `REQ-DATA-008` until 2026-09-22; that id also named the user-deletion FK handling in [`data-persistence.md`](data-persistence.md), which keeps it.

To let an admin recognise who a pending Discord registration actually is, Basetool captures the
name the guild **displays** for the user — the per-guild `nick` they set inside the `das-kartell`
guild, **falling back to the account's global display name (`user.global_name`) when no per-guild
nick is set** — and shows it beside the name in the admin registration-approval queue. The fallback
matters because Discord renders a member as `nick ?? global_name ?? username`: a member who never
set a server nickname would otherwise surface as a blank em-dash even though the guild clearly shows
their global name (the reported `<discord-handle>`/`<in-app-name>` case, where the Discord handle
differs from the recognisable server name; *example anonymised 2026-09-22*). The `app_user.discord_guild_nickname` column (nullable,
`VARCHAR(255)`) holds it. Capture is **best-effort and fail-open**: `DiscordIdentityProvider` fetches
the guild-member object (`GET /users/@me/guilds/{guildId}/member`, guild id from the
`DISCORD_GUILD_ID` env var, scope `guilds.members.read`) via
`DiscordGuildNicknameReader.readGuildDisplayName` (nick, else `user.global_name`), injects the
resulting name into the brokered profile JSON under `guild_nick`, and a Keycloak Attribute Importer +
protocol mapper carry it into the `discord_guild_nickname` token claim (mirroring `discord_user_id`);
the backend persists it in `UserReconciliationService.syncUser`. Any failure — no nickname **and** no
global name, capture mappers absent, env var unset, Discord error/timeout — simply leaves it `null`;
it must **never** block or delay the login, in deliberate contrast to the fail-closed membership gate
(REQ-SEC-016). It refreshes on every Discord login (mapper sync mode FORCE). It is **display-only**
(grants nothing), **admin-only** (carried solely in the approval-queue `PendingRegistrationDto`,
never in any shared `UserDto`), and **never logged** (it is a name — REQ-OBS). The
first-broker-login collision precheck's nickname candidate deliberately stays **nick-only**
(`DiscordGuildNicknameReader.extractNick`, parsed from the member object the membership gate already
read — no second Discord call), so broadening the display never widens that anti-duplicate name
match.

**Acceptance**

- [ ] `app_user.discord_guild_nickname` exists: nullable `VARCHAR(255)` (V178); `ddl-auto: validate`
  boots clean against the migration.
- [x] The Keycloak SPI reads the guild display name best-effort and **fails open** — `nick` if set,
  else `user.global_name`; a Discord error/timeout or neither name present yields no value and never
  breaks the login. The precheck's `extractNick` view stays nick-only
  (`DiscordGuildNicknameReaderTest`).
- [x] `UserReconciliationService.syncUser(Jwt)` persists a non-blank `discord_guild_nickname` claim
  (trimmed, length-bounded) and leaves the field `null` when the claim is absent
  (`UserReconciliationServiceTest`, `DiscordSyncTests`).
- [x] The admin approval queue renders the captured nickname beside the name; a registration with no
  captured nickname falls back to a muted em-dash (`AdminDiscordRegistrationsNicknameRenderTest`).
- [x] The nickname rides only the admin-only `PendingRegistrationDto` — never added to any shared
  `UserDto`, so it is never exposed to non-admins.
- [ ] Operator: the `DISCORD_GUILD_ID` env var and the two Keycloak mappers (Attribute Importer
  `guild_nick` → `discord_guild_nickname`, sync mode FORCE; the `discord_guild_nickname` protocol
  mapper) are configured per the runbook. If absent, the column stays `null` (graceful no-op).

**Enforced by:** `DiscordGuildNicknameReaderTest` (keycloak-spi fail-open matrix) · `UserReconciliationServiceTest` (claim persisted / absent) · `AdminDiscordRegistrationsNicknameRenderTest` (frontend column) · `DtoOpenApiContractTest` (frontend mirror ⊆ committed `openapi.json`) · `MessageBundleConsistencyTest` (key parity) · **Code:** `DiscordIdentityProvider`, `DiscordGuildNicknameReader`, `User`, `V178__add_discord_guild_nickname_to_app_user.sql`, `UserReconciliationService.syncUser`, `PendingRegistrationDto` (backend + frontend), `DiscordRegistrationAdminController`, `identity/admin/discord-registrations.html` · **Issues:** #720

## Out of scope

- **Automated Discord-role → app-role/org-unit sync** and the Discord **bot** — Track 2 (#726–#730),
  closed as not planned. Basetool roles stay manual.
- **Continuous membership enforcement.** The guild + KRT-Mitglied gate (REQ-SEC-016) runs **once**,
  at first-broker-login when the Discord identity is first linked. A member later removed from the
  guild or stripped of `KRT-Mitglied` keeps Basetool access — there is
  no periodic re-check.
- **Discord OAuth application + Keycloak realm provisioning** (client id/secret, IdP, mappers, the
  custom first-broker-login flow, the gate config) — operator steps in
  [`DISCORD_KEYCLOAK_SETUP.md`](../keycloak/DISCORD_KEYCLOAK_SETUP.md); never committed secrets.

## Open questions

- ~~**Baseline floor on approval** — does approval auto-grant a baseline `KRT_MEMBER`, or does the
  admin seat every role by hand? (epic open decision #1)~~ **Settled by the code and REQ-SEC-053:**
  approval grants `KRT Member` (`UserRegistrationService.approveUser`, REQ-SEC-088, ADR-0355); an
  admin assigns every further role in the Basetool.
- **Existing-member migration** — ~~link an existing credential account to a Discord identity, or only
  forward via Discord login? (epic open decision #2)~~ **Resolved (ADR-0036):** an existing account
  may be linked to Discord via the Keycloak Account Console and is recognised exactly like a Discord
  registration. The link is sourced from the Keycloak federated identity (SPI claim mapper +
  Admin-API backfill), not the import-time attribute, so the member-list indicator lights up for it
  on every login method. **Extended (ADR-0111 / REQ-SEC-026):** an admin can also link a pending
  Discord registration onto the existing account directly from the approval queue — for members whose
  Discord handle differs from their in-app name, so the automatic collision check never recognised
  them and the registration reached the queue.

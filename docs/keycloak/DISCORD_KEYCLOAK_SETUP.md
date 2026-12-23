# Discord login — Keycloak & Discord setup runbook

> **Doc type:** Runbook — operator deployment steps for epic #720, Track 1.
> **Scope:** Discord **login** with a fail-closed Kartell-membership gate. **OAuth only — no bot.**
> A Discord **bot** with an automated role-sync (Track 2, #726–#730) is not planned.
> Spec: [`docs/specs/discord-integration.md`](../specs/discord-integration.md) · decision:
> [ADR-0030](../adr/0030-discord-federation-first-login-membership-gate.md). Last reviewed:
> 2026-11-21 (checked against `keycloak-spi/`, the realm reference and the Quadlet units; commands
> rewritten for the rootless-Podman production host). Host commands run as root, from `/`, with the
> `UCTL` / `UPOD` shorthands of
> [`deployment.md` → *Shell conventions*](../deployment.md#shell-conventions-used-below).

This is an **operator** procedure: it provisions secrets and live Keycloak config that are **never**
committed. The redacted shape of the Keycloak side is in
[`realm-config.reference.json`](realm-config.reference.json) (the `identityProviders` entry and the
`basetool-frontend` `discord_user_id` mapper).

---

## 0. What you will need

|                   Value                   |                                                                                 Where it comes from                                                                                 |
|-------------------------------------------|-------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| Discord **Client ID** + **Client Secret** | the Discord application (step 1)                                                                                                                                                    |
| Discord redirect URI                      | `https://<keycloak-base>/realms/basetool/broker/discord/endpoint` (prod: `https://profit-base.online/auth/realms/basetool/broker/discord/endpoint` — note the `/auth`, see the warning below) |
| **Guild ID** of the das-kartell server    | Discord client → Developer Mode → right-click the server → *Copy Server ID*                                                                                                         |
| **KRT-Mitglied role ID**                  | Server Settings → Roles → right-click *KRT-Mitglied* → *Copy Role ID* (numeric, **not** the name)                                                                                   |

> [!warning] The redirect URI moved on 2026-09-13, and Discord holds a copy of it
> Keycloak used to answer on a host of its own; since
> [ADR-0166](../adr/0166-identity-moves-onto-the-app-origin.md) it answers at `/auth` on the web
> origin, so the broker endpoint it generates is
> `https://profit-base.online/auth/realms/basetool/broker/discord/endpoint`. **Discord validates the
> redirect URI against the list registered in its developer portal**, so a registration that does
> not list exactly this value fails every Discord login with `Invalid OAuth2 redirect_uri` — at
> Discord, before Keycloak is reached, which is why nothing in this repository can catch it.
>
> Discord accepts **several** redirect URIs per application. Whenever the public Keycloak URL moves
> again, add the new URI **before** the move and remove the old one afterwards; the pre-2026-09-13
> entry (without `/auth`, on the old Keycloak host) can be removed now.

Enable **Developer Mode** in Discord (User Settings → Advanced) to get the *Copy ID* options.

---

## 1. Create the Discord application (OAuth2 only)

1. <https://discord.com/developers/applications> → **New Application** → name it (e.g. "Basetool Login").
2. **OAuth2** tab → copy the **Client ID** and **Client Secret** (reset the secret to reveal it).
3. **OAuth2 → Redirects** → add exactly the Keycloak broker endpoint from the table above. Save.
4. No bot, no privileged intents, no scopes selected on this screen — Keycloak requests the scopes.
   (Nothing uses a bot or the `Server Members` intent; do not enable them.)

---

## 2. The provider JAR

The Discord identity provider, its mappers and the membership gate ship as one JAR from the
`keycloak-spi` module, bind-mounted from `/opt/basetool/keycloak/providers/` at
`/opt/keycloak/providers` (`quadlet/systemd/keycloak.container`).

**On production there is nothing to do.** The JAR is a promotable artifact (ADR-0055,
`basetool-keycloak-spi`): `deploy.sh` stages `keycloak-spi.jar` whenever a new one is promoted and
restarts keycloak — and with it backend, frontend and ingest, which `Requires=` it (see the warning
in §3d) — restoring the previous JAR on failure. The manual fallback (build, install
as `deploy` `0644` — Keycloak runs as container uid 1000 and must read it — `restorecon`, restart)
is in [`deployment.md` → *Keycloak provider JAR*](../deployment.md#keycloak-provider-jar).

Keycloak's `start` re-runs the provider build at every start, so a restart is what makes a new JAR
take effect. Confirm it loaded: **Identity providers → Add provider → Social** lists *Discord*.

---

## 3. Add the Discord identity provider in Keycloak

Realm `basetool` → **Identity providers** → **Add provider** → **Social → Discord**.

- **Alias:** `discord` (must match — it is the `kc_idp_hint` value and the broker redirect path).
- **Client ID / Client Secret:** from step 1.
- **Default Scopes:** `identify email guilds.members.read` (the gate needs `guilds.members.read`).
- **Store Tokens:** **ON** (the gate reuses the stored Discord access token).
- **Trust Email:** optional; leave OFF unless you accept Discord's `verified` flag.
- **Hide on login page:** leave **OFF** (the default). Keycloak lists only non-hidden IdPs in the
  login page's social block, so this is what makes the **Discord** button appear on the Keycloak login
  form itself — reachable from the extractor's device-grant login and any direct login, not just the
  app-sidebar shortcut (the krt-theme renders the block; see §5).
- Save.

### 3a. Attribute importer mapper (keeps the Discord id on the Keycloak user)

On the new Discord IdP → **Mappers** → **Add mapper**:

- **Name:** `discord-id`
- **Mapper type:** *Attribute Importer* (the Discord user-attribute mapper from the SPI).
- **Social Profile JSON Field Path:** `id`
- **User Attribute Name:** `discord_user_id`
- **Sync Mode Override:** **`force`** — see the note below.

> **Set Sync Mode Override to `force`.** Under the default (`inherit` → the IdP's `import`/`legacy`)
> this importer writes the attribute **only** when Keycloak *creates* a user from the Discord
> federation — i.e. only for accounts that *register* via Discord. An existing account that links
> Discord later goes through `updateBrokeredUser`, which the JSON attribute importer honours **only**
> under `force`; otherwise the attribute (and historically the token claim) stayed empty and the
> member list showed no Discord icon for it. With `force` the attribute is refreshed on every Discord
> broker login and at account-console linking. Since ADR-0036 the **token claim no longer depends on
> this attribute** (see 3b), so this mapper is now defence-in-depth + admin-console visibility; `force`
> keeps the stored attribute honest. (Our `DiscordIdentityProvider` calls `storeUserProfileForMapper`
> on every brokered round-trip, so the `/users/@me` JSON node is present and `force` *sets* the id
> rather than clearing it.)

### 3b. Carry the link into the token (federated-identity mapper — the claim source)

The claim is sourced from the Keycloak **federated-identity link**, not the user attribute, so it is
present for accounts linked at any time and on every login method (ADR-0036). Use the SPI protocol
mapper from the provider JAR (step 2):

Realm `basetool` → **Clients → `basetool-frontend` → Client scopes →
`basetool-frontend-dedicated` → Add mapper → By configuration → *Discord Federated Identity***:

- **Name:** `discord_user_id`
- **Identity provider alias:** `discord` (must match the IdP alias from step 3)
- **Token Claim Name:** `discord_user_id`
- **Add to ID token / access token / userinfo:** ON · **Claim JSON Type:** String

The backend reads this `discord_user_id` claim and persists it on `app_user` (REQ-DATA-006). Because
the mapper reads the federated link at token-issuance time, **every** login — including a pure
username/password login of a Discord-linked account — carries the claim.

> **Do not also add the legacy *User Attribute* mapper for `discord_user_id`.** Two mappers writing
> the same claim conflict. The federated-identity mapper replaces it; the attribute importer in 3a
> keeps the user attribute for visibility only, it is not mapped into the token.

### 3c. Back-fill already-linked accounts (automatic — no operator step)

The backend's scheduled user sync (`app.keycloak.sync.*`, the existing `backend-service` admin
client) also reads `GET /users/{id}/federated-identity` and persists the `discord` link onto
`app_user.discord_user_id`. This repairs accounts that linked Discord **before** the
federated-identity mapper (3b) was deployed, with no re-login — they appear with the Discord icon
after the next daily sync run (05:00). The read is incremental (ADR-0085): only accounts still
missing a local link are checked each run, so an admin who needs the icon sooner can trigger "Sync
now" on the member-management page. No extra Keycloak config is needed beyond the admin client
already used for user sync (its service account needs `view-users` — see
[`README.md` &rarr; `backend-service` service-account roles](README.md#backend-service-service-account-roles-admin-api)).

> **The approval gate (REQ-SEC-017) does NOT depend on these mappers.** Every brand-new non-admin
> registration lands `PENDING` regardless of whether the `discord_user_id` claim is present — the
> decision is deliberately decoupled from Discord detection. Mappers 3a/3b drive the member-list
> Discord indicator (REQ-SEC-019) and recognising a returning Discord user, not admin approval.

### 3d. (Optional) Capture the per-guild server nickname for the approval queue

To show each pending user's **das-kartell server name** in the admin approval queue (REQ-DATA-018),
capture the guild display name — the Discord `nick`, or the global display name (`user.global_name`)
when the member set no per-guild nick — and carry it into a token claim, mirroring `discord_user_id`.
(The provider injects `nick ?? global_name` into `guild_nick`, so a member who appears in the server
under their global name is still recognisable in the queue.) This is **optional and fail-open** —
skip it and the nickname column simply stays empty; it never affects the login or the membership
gate.

1. **Provide the guild id.** The nickname comes from the guild-member call, so the identity provider
   (the SPI inside Keycloak) needs the das-kartell guild id. It is **already wired** into the
   **Keycloak** service in `docker-compose.yml` as `DISCORD_GUILD_ID: ${DISCORD_GUILD_ID:-}` (the
   `:-` makes it optional — unset disables nickname capture, fail-open), so you only set the value
   in `.env` (it is **not** a secret — any guild member can read it):

   ```dotenv
   # .env (repo root) — gitignored, never committed
   DISCORD_GUILD_ID=<das-kartell guild id>   # same value as the gate's Guild ID (step 4.3)
   ```

   > **`.env` alone is not enough for a *new* variable.** Each service sees only the variables its
   > own environment map names — the compose `environment:` block, generated into
   > `quadlet/env.d/keycloak.env.tmpl` for production. `DISCORD_GUILD_ID` is pre-wired there, so
   > setting it in `.env` suffices; a brand-new variable would also need its `environment:`
   > reference added and the units regenerated (`scripts/generate-quadlet.py`).

   Apply it on the production host — re-render the environment files and restart Keycloak:

   ```bash
   sudo -u deploy /opt/basetool/scripts/render-env-d.py \
     --env /etc/basetool/basetool.env --templates /opt/basetool/quadlet/env.d --out /etc/basetool/env.d
   ${UCTL} restart keycloak.service
   ```

   > [!warning] Restarting Keycloak restarts the whole app
   > `backend` `Requires=` keycloak, `frontend` requires backend and keycloak, `ingest` requires
   > backend — so systemd restarts all three with it. Measured on production 2026-09-25: about
   > **two minutes** of maintenance page (15:52:40–15:54:50 UTC, 175 edge 502/503/504s; frontend
   > and ingest briefly `failed`, back by `Restart=always`). Plan every Keycloak restart in this
   > file as downtime ([`deployment.md` → *Driving the stack*](../deployment.md#driving-the-stack)).

2. **Attribute importer mapper.** On the Discord IdP → **Mappers** → **Add mapper**:

   - **Name:** `discord-guild-nickname`
   - **Mapper type:** *Attribute Importer*
   - **Social Profile JSON Field Path:** `guild_nick` *(the synthetic field the provider injects)*
   - **User Attribute Name:** `discord_guild_nickname`
   - **Sync Mode Override:** **Force** *(so the nickname refreshes on every login, not only the first)*
3. **Carry it into the token.** Realm `basetool` → **Clients → `basetool-frontend` → Client scopes →
   `basetool-frontend-dedicated` → Add mapper → By configuration → User Attribute**:
   - **Name:** `discord_guild_nickname`
   - **User Attribute:** `discord_guild_nickname`
   - **Token Claim Name:** `discord_guild_nickname`
   - **Add to ID token / access token / userinfo:** ON · **Claim JSON Type:** String

The backend reads the `discord_guild_nickname` claim and persists it on `app_user` for display in the
approval queue. Discord caps a server nickname at 32 characters; the SPI and backend bound it
defensively.

### 3e. (Required for admin-mediated linking) Grant the sync service account `manage-users`

The admin **"Verknüpfen"** action — linking a pending Discord registration onto an existing account
from the approval queue (REQ-SEC-026, [ADR-0111](../adr/0111-admin-mediated-discord-registration-linking.md)) —
is the **only** feature that has the backend *write* to Keycloak: it moves the `discord` federated
identity onto the chosen existing account (`POST /users/{id}/federated-identity/discord`) and deletes
the throwaway Discord-registered user (`DELETE /users/{id}`). Both use the **same `backend-service`
admin client** as the user sync, which must therefore hold the **`manage-users`** realm-management
role **on top of** `view-users`. Grant it under *Clients → `backend-service` → Service
account roles* → assign the `manage-users` role of the `realm-management` client. Without it the link
action fails with `403` at the Keycloak write; approve / reject and the read-only sync are unaffected.

---

## 4. Bind the fail-closed membership gate (the safety property)

The gate runs in a dedicated *First Broker Login* flow.

1. Realm `basetool` → **Authentication → Flows** → duplicate **First broker login** →
   name it `First broker login - discord`.
2. In that copy, **Add step** → **Discord Guild + KRT-Mitglied Gate** → set it **Required**.
   Place it **before** the *Review Profile / Create User* steps so a non-member is denied before any
   user is created.
3. On that execution → **⚙ → Config**:
   - **Guild ID:** the das-kartell guild id (step 0).
   - **KRT-Mitglied role ID:** the numeric role id (step 0).
   - **Discord API base URL:** leave the default `https://discord.com/api/v10`.
4. Realm `basetool` → **Identity providers → discord → Advanced settings → First Login Flow** →
   select `First broker login - discord`. Save.

The gate calls `GET /users/@me/guilds/{guildId}/member` with the user's brokered token and admits the
login **only** on HTTP 200 with `roles[]` containing the role id. It **fails closed** on any error or
ambiguity (5xx / timeout / malformed / rate-limited), distinct from a clean 404 (not in guild).

---

## 5. Verify

- A Discord account **in** das-kartell **with** KRT-Mitglied → federation completes, lands the user
  PENDING (admin approval required, T1.3), and writes `discord_user_id`.
- A Discord account **not** in the guild, or **without** KRT-Mitglied → login denied, no session.
  The gate records the expected membership denial at INFO and redirects the browser to
  `/auth/realms/basetool/basetool-notice/discord-membership-denied?client_id=<client>`, which shows
  the localized HTTP 403 with *"Zurück zur Applikation"*. Refresh it: it shows the same page, at any
  time later too. After granting the role, start a new Discord login.
- If the optional nickname capture (§3d) is configured, the admin approval queue shows the user's
  das-kartell server nickname; otherwise that column stays blank (the login is unaffected either way).
- Keycloak/SPI logs contain **no** Discord ids, tokens or profile payloads.
- Username/password login is unchanged.
- The Discord consent screen is shown only on the **first** authorization; subsequent logins skip it
  (the provider sends `prompt=none`, so Discord does not re-prompt once the app is authorized for
  these scopes).

> **Enforced once, at first link.** The guild + KRT-Mitglied check runs in the first-broker-login
> flow — i.e. only when the Discord account is first linked, not on every login. A member later
> kicked from the guild or stripped of KRT-Mitglied keeps access, because there is no automated
> role-sync; revoke access by disabling/removing the user in Keycloak.

### 5a. `IDENTITY_PROVIDER_LOGIN_ERROR … error="cookie_not_found"` (REQ-SEC-071)

The Discord callback reached `/auth/realms/basetool/broker/discord/endpoint` in a browser context that
holds none of Keycloak's login cookies, so the login started elsewhere cannot be resumed. Usual
causes: Discord finished the authorization in the Discord app or another browser, an installed iOS
web app's Discord hop opened outside the app, a callback URL reopened from history, blocked cookies.
It is a client-side condition and **not** a server fault — the `state` belongs to the browser that
started. A single event needs no action; a sustained rate trips `KeycloakLoginErrorSpike`, and then
check the edge and `KC_HOSTNAME` first (cookies set on one host and the callback on another would
fail every login). The member sees an explanation and *"Zurück zur Applikation"*, which appears only
if `basetool-frontend` has a `baseUrl` — the realm provisioner sets it (ADR-0202 amendment 3).

### 5b. `IDENTITY_PROVIDER_LOGIN_ERROR … reason="invalidRequestMessage"` (REQ-SEC-071)

A request reached `/auth/realms/basetool/broker/discord/login` without `session_code`, `client_id` or
`tab_id`. Keycloak answers `400` before it reads anything else, so the event names no client, and
`IdentityBrokerService` adds an `ERROR` line. No login is lost: a login in progress carries all three.
The pages Keycloak serves link there with all three as well, because the provider JAR repairs the
expired page's language links (ADR-0228 amendment 2). A pair of such lines per visitor, with that
same path as the referer in the edge log, means a provider JAR without the repair or a Keycloak
upgrade that broke it. A single line without a referer is a shortened or hand-typed URL.

---

## 6. Secrets & rotation

- The Discord **Client Secret**, **Guild ID** and **role ID** live only as Keycloak component config
  supplied at deploy — never in git. The committed realm reference shows `__SET_AT_DEPLOY__`.
- Rotating the client secret: reset it in the Discord app, update the IdP config, no restart needed.
- A new provider JAR (step 2) needs a Keycloak restart to rebuild providers — `deploy.sh` does
  that itself when it stages a promoted JAR.

---

## 7. Optional: deny a colliding first-login (account-existence precheck, REQ-SEC-022)

Stops a member who already has a Basetool account from creating a duplicate by signing in with
Discord: a brand-new Discord first-login whose Discord username, per-guild server nickname, or e-mail
already matches an existing account is denied with a localized "link your existing account instead"
page (`discordAccountAlreadyExists`, served at
`/auth/realms/basetool/basetool-notice/discord-account-exists`). It is the **second stage** of the
same first-login gate (after the guild/role gate), runs only at first-broker-login, and is
**fail-open** — leave it unconfigured
and nothing changes. It is **HTTPS only**; certificate validation is never disabled.

### 7.1 Shared secret (both services)

Set the **same** value on the backend and the Keycloak SPI:

- `KRT_DISCORD_SPI_SHARED_SECRET` — a long random string. On the backend it guards
  `POST /internal/discord/account-existence` (blank → endpoint disabled, returns 503); the SPI
  presents it in the `X-KRT-SPI-Secret` header.

### 7.2 Keycloak SPI env (keycloak container)

Set in the host `basetool.env`:

- `KRT_BACKEND_PRECHECK_URL` — `https://backend:11261/internal/discord/account-existence` (must be `https://`).
- `KRT_DISCORD_SPI_SHARED_SECRET` — the same value as on the backend.

Not set by the operator — `docker-compose.yml` fixes both for the `prod` service, and the
generated `quadlet/env.d/keycloak.env.tmpl` carries them; a value in `basetool.env` is ignored:

- `KRT_BACKEND_TRUSTSTORE_PATH` — `/run/secrets/internal-truststore.p12`, the truststore of §7.3.
- `KRT_BACKEND_TRUSTSTORE_PASSWORD` — `INTERNAL_TLS_TRUSTSTORE_PASSWORD`, else
  `SERVER_SSL_KEY_STORE_PASSWORD`, the expression backend, frontend and ingest use for that store.

### 7.3 Truststore for the backend certificate

The backend serves a leaf of the internal CA (REQ-SEC-070), so the SPI trusts that CA through the
**CA-only internal truststore** backend, frontend and ingest already pin — minted by
`scripts/workstation/mint-internal-tls.sh` on the owner's workstation, one entry, alias `ca`. Nothing is built or mounted by hand
(ADR-0051 amendment):

- **Production (Quadlet):** `quadlet/systemd/keycloak.container` mounts
  `/etc/basetool/secrets/tls/truststore.p12` read-only at `/run/secrets/internal-truststore.p12`,
  and `env.d/keycloak.env` sets the two variables of §7.2 to that path and password. The deploy's
  mount pre-flight already requires the file, because the apps mount it too.
- **`prod` compose service `keycloak`:** the same target, from
  `${BASETOOL_INTERNAL_TRUSTSTORE_HOST_PATH:-${BASETOOL_KEYSTORE_HOST_PATH:-./keystore.p12}}` — the
  host path the three apps use.

The variable and the mount target both live in `docker-compose.yml`, and
`scripts/generate-quadlet.test.sh` asserts the generated mount and both values, so they cannot drift
apart. The store holds only the public CA certificate; Keycloak reads it as container uid 1000
(host uid 100999), which its `root:root 0644` mode allows. A re-mint of the internal TLS material
replaces the CA in this store along with everyone else's, so the precheck needs no rotation step of
its own; restart keycloak with the apps
([`deployment.md` → *Internal TLS*](../deployment.md#internal-tls-per-service-certificates-from-a-private-ca)).
The store is in the backup as part of `/etc/basetool/secrets/tls` (`config/internal-tls.tar`).

> [!note] The hand-built store is gone
> From 2026-09-25 production trusted the backend through a hand-built
> `/etc/basetool/secrets/backend-truststore.p12`, mounted by a hand-installed drop-in
> `keycloak.container.d/50-backend-truststore.conf` and named by `KRT_BACKEND_TRUSTSTORE_PATH` /
> `_PASSWORD` in `basetool.env`. The drop-in was later lost without anything noticing, and the
> precheck failed open at every start. The managed mount replaces all three; a host that still
> carries them removes them once —
> [`deployment.md` → *One-time cleanup*](../deployment.md#one-time-cleanup-the-hand-built-precheck-truststore).

**Verify** — the store is mounted and the Keycloak startup log does not contain the load failure
(`BASETOOL_UID`, `UPOD` as in [`deployment.md`](../deployment.md)):

```bash
${UPOD} exec keycloak ls /run/secrets      # internal-truststore.p12 and keystore.p12
journalctl CONTAINER_NAME=keycloak --since -5m -o cat | grep -c 'Failed to load the backend truststore'   # 0
```

**Local stacks:** `keycloak-dev` (the `dev` profile) does not configure the precheck. It passes
`KRT_BACKEND_PRECHECK_URL`, `KRT_DISCORD_SPI_SHARED_SECRET` and the two truststore variables through
from `.env`, all empty by default, and mounts no truststore, so the gate skips the second stage.
Only the `prod` profile's `keycloak` carries the wiring above.

If the truststore is missing or wrong, the precheck simply fails open (the login proceeds to the
normal PENDING queue) — silently for the member. A missing or unreadable store is the
`Failed to load the backend truststore` `WARN` at every Keycloak start, on which the Loki alert
`KeycloakBackendTruststoreUnreadable` fires for 30 minutes; a store that loads but does not trust
the backend is an `Account-existence probe could not reach the backend (…)` `WARN` per first login,
on which `KeycloakAccountExistenceProbeFailing` fires for an hour.
Rotate the secret by changing it on both services.

> [!warning] A release rollback past the managed mount silently disables the precheck
> A release from before this wiring mounts no truststore into keycloak and reads the two
> truststore variables from `basetool.env`, which after the one-time cleanup names none. The SPI
> then uses the JVM's default truststore, which does not hold the internal CA. Nothing goes down:
> the probe's handshake fails, the login falls through to the PENDING queue, and the only witness is
> the `Account-existence probe could not reach the backend (…)` `WARN` per first login, until a
> release with the mount is back.

### 7.4 Verify

- The Keycloak startup log carries **no** `Failed to load the backend truststore` line
  (`journalctl CONTAINER_NAME=keycloak --since -5m -o cat | grep -c 'Failed to load the backend truststore'`
  → `0`), and `KeycloakBackendTruststoreUnreadable` is not firing. Without this check a
  misconfigured precheck looks exactly like a working one with no collisions to deny.
- A new Discord login whose username / server nickname / e-mail matches an existing account → denied
  with the "account already exists, link instead" page; no session, no new account.
- A new, non-colliding Discord login → lands PENDING as before.
- Unset `KRT_BACKEND_PRECHECK_URL` (and re-render `env.d`, restart keycloak — a full app restart,
  see §3d) → the precheck is
  skipped (fail-open), colliding logins land PENDING.
- Linking Discord to an existing account from the Account Console still works (the precheck is skipped
  for an already-authenticated session).
- Keycloak/SPI logs contain **no** candidate usernames, nicknames, e-mails or Discord ids.

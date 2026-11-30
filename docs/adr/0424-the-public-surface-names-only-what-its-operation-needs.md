# ADR-0424 — The public surface names only what its operation needs

- **Status:** Accepted
- **Date:** 2026-11-30
- **Deciders:** @greluc
- **Related:** spec REQ-SEC-008, REQ-SEC-052, REQ-SEC-064, REQ-OBS-008, REQ-OBS-012, REQ-FE-010,
  REQ-FE-042, REQ-UI-026, REQ-XCH-011 · ADR-0162 · ADR-0166 · ADR-0187 · ADR-0289 · runbooks
  `docs/deployment.md` → *Keycloak Admin Console via SSH tunnel*, `docs/keycloak/README.md` →
  *Runbook — rotating the realm keys*

## Context

An external scan of production on 2026-11-30 listed what the three public hosts tell a caller who
has no account, beyond the product itself:

- Grafana served its whole metric set at `/metrics` (version, commit, Go version, feature toggles,
  plugins, request counts per handler, live users) and its version and commit at `/api/health`,
  both without a login, plus its API reference page at `/swagger`.
- The Keycloak admin console was allow-listed, but the `master` realm was not: its discovery
  document, its account console, the admin login form and its token endpoint answered anyone, so
  the admin accounts' passwords could be tried from the internet.
- The frontend sent its exact version in `X-Basetool-Version` on every answer and in a meta tag and
  the footer of the anonymous landing page, which also carried the handbook, the forum threads and
  the repository link, and one meta tag per live-sync topic, admin topics included.
- The edge and the frontend answered refusals with framework defaults: nginx's stock pages, and
  Spring Boot's error JSON for the bot filter's 404 and for a direct `GET /error` (`status: 999`).
- App, gateway and Keycloak each sent their own HSTS header beside the edge's, so every answer
  carried two, and a browser honours only the first.
- The served exchange contract listed `https://localhost:11262` as a server.
- The realm's RSA keys publish `CN=iri`, the realm's former name, in the public JWKS.

The source is public, so the stack and its configuration are no secret. What the running system
adds — which build runs, its runtime state, and surfaces nobody needs — is what this decision
removes.

## Decision

We will expose to a caller without an account only what the operation of the public surface needs.

- **The Keycloak admin surface is one allow-list.** `include/admin-allow.conf` holds the gateway
  addresses and the closing `deny all`; `/auth/admin` and `/auth/realms/master` both include it
  after `EDGE_ADMIN_ALLOW_EXTRA`. No application uses the `master` realm.
- **Grafana discloses nothing before its login.** `GF_METRICS_ENABLED=false` (nothing scrapes it)
  and `GF_AUTH_ANONYMOUS_HIDE_VERSION=true`; the edge answers `/metrics`, `/api/health` and
  `/swagger` on the Grafana host with `404`.
- **The edge answers its own refusals neutrally** (`include/error-pages.conf`: `403`, `404`, `405`,
  `413`, `429` as one line of plain text) and **owns HSTS**: `proxy_hide_header` drops an upstream's
  header, so every answer carries exactly the edge's, the maintenance page included.
- **The frontend names its build, not its version.** `X-Basetool-Build` and
  `<meta name="krt-app-build">` carry the first 16 hex digits of the SHA-256 of the build's version
  and time; REQ-FE-042's reload offer compares those. The version, the live-sync section keys, the
  handbook, the forum threads, the repository icon and the source links of the imprint and the
  licence page show to a signed-in caller only; the licence statements themselves stay public.
- **The bot filter refuses with an empty body**, without `sendError`, and refuses a direct request
  for `/error`; the container's error dispatch still reaches it past the filter.
- **The served exchange contract lists the production server only.**
- **The realm keys are rotated** by the owner with the runbook, so the JWKS names `basetool`.
- **The external `edge-deny-probe` asserts it**: the `master` realm refused, the Grafana paths
  `404`, and exactly one HSTS header on each host; `blackbox-edge-deny` adds the Grafana paths.

## Consequences

- **Easier:** a scanner learns the hosts, the TLS setup, that nginx and Keycloak answer, and the
  public product — not the build, Grafana's runtime, or a login form for the realm that administers
  Keycloak.
- **Harder / costs accepted:** a signed-out visitor no longer finds the handbook or the forum from
  the landing page. A Keycloak administrator signs in through the SSH tunnel or an
  `EDGE_ADMIN_ALLOW` address, which the console already required. A `400` from nginx's parser keeps
  the stock page: a request without a URI cannot be redirected to a named location.
- **Not covered:** the content-hashed asset URLs of the landing page still identify the release to
  anyone who builds each tag of the public repository; the `Server: nginx` header stays, since
  removing it needs a module the stock image lacks. Whether Grafana stays on the internet at all is
  a separate decision.
- **Between merge and promotion** the external probe's new steps fail, because production still runs
  the previous edge and Grafana configuration.

## Alternatives considered

- **Remove the `Server` header** — rejected: it needs `headers-more`, a module outside the stock
  `nginx-unprivileged` image, for a header that names nothing the TLS handshake and the error pages
  of every proxy do not already tell.
- **Turn off HSTS in the applications** — rejected: REQ-SEC-064 keeps each module's header set
  complete for a request that reaches it without the edge; the edge replacing it at the boundary
  gives one header without weakening the module.
- **Answer a direct `/error` through the security matrix** (`dispatcherTypeMatchers(ERROR)`) —
  rejected: it moves a REQ-SEC-052 entry and its gates for a probe the bot filter already refuses.
- **Hash the version alone for the build identifier** — rejected: the release list is public, so a
  hash of `1.27.3` is reversed in one step; the build time makes the input unguessable.
- **Keep the localhost server for the docs site** — rejected: the sandbox page names the gateway
  address, and the served document should not describe a developer machine.

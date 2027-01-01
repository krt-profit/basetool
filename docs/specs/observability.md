> **Doc type:** Living spec — kept in sync with `main`. Last reviewed: 2026-11-02.
> **Owner area:** OBS · **Related:** [`security-and-access.md`](security-and-access.md), [ADR-0204](../adr/0204-backend-and-ingest-call-http-through-restclient-without-webflux.md) (outbound clients of backend and ingest), [`org-unit-tenancy.md`](org-unit-tenancy.md), [ADR-0072](../adr/0072-monitoring-stack-prometheus-grafana.md), [ADR-0095](../adr/0095-ship-app-container-stdout-to-loki.md), [ADR-0162](../adr/0162-edge-is-native-nginx-with-a-separate-acme-client.md) (native edge, NPM retired), [ADR-0163](../adr/0163-the-container-runtime-becomes-rootless-podman-on-debian-13.md) (rootless Podman), monitoring epic [#936](https://github.com/krt-profit/basetool/issues/936) · **Operator doc:** [`monitoring/README.md`](../../monitoring/README.md)
>
> **Runtime.** Since the 2026-09-22 cutover production runs rootless Podman under Quadlet on Rocky
> Linux 10. The monitoring plane is nine Quadlet container units (generated from
> `docker-compose.monitoring.yml` by `scripts/generate-quadlet.py`) plus host services installed by
> the Ansible role (`node_exporter`, `alloy`, `prometheus-podman-exporter`, and the
> `basetool-container-metrics` / `basetool-cert-expiry` / `basetool-edge-firewall-metrics` collector timers). cAdvisor and the docker-socket-proxy
> no longer exist; container logs reach Loki through the journal. Where a requirement below still
> names a Docker-era mechanism it says so and dates it.

# Observability & logging

## Context & goal

The hosted [signing and publishing jobs](../ci-egress.md) report runner egress separately
in Actions. Only mode, fixed destination categories, packet counts and status may leave the
runner. Observation warnings disqualify an incomplete trial. A failed enforcement check
fails the workflow. No destination labels or events enter the production monitoring plane
([REQ-OPS-084](deployment-delivery.md#req-ops-084--limit-egress-during-signing-and-publication)).

Every request is traceable end-to-end across all three modules (backend, frontend, ingest)
via shared MDC fields, with machine-parseable JSON logs in prod — and never any PII in the
logs. The monitoring stack (Prometheus/Grafana/Loki/Tempo/Alloy, epic
[#936](https://github.com/krt-profit/basetool/issues/936), ADR-0072) builds on these
guarantees; REQ-OBS-005 onward record its binding rules.

## Requirements

### REQ-OBS-001 — Access log + MDC enrichment

The backend and frontend emit one access-log line per request and enrich every log line with MDC
fields `correlationId`, `userId`, and `orgUnitId` (the last per
[`org-unit-tenancy.md`](org-unit-tenancy.md) REQ-ORG-007). Logback patterns must include
`%X{orgUnitId}` to keep audit trails intact. The ingest gateway emits the same
one-line-per-request access log (`RequestLoggingFilter`, scoped to `/exchange`) and carries
`correlationId` **and `userId`**, but no `orgUnitId` — it relays drafts and owns no
squadron-scoped data, so that field would be permanently empty.

The gateway's `userId` is populated in two steps, because its `CorrelationIdFilter` deliberately
runs **before** Spring Security so the bot-protection, size-cap and rate-limit filters are already
correlation-tagged. That filter seeds `userId=anonymous` and owns the MDC lifecycle (it is the only
place both keys are removed, which is what prevents bleed-through on a pooled or virtual thread);
`UserIdMdcFilter`, installed inside the security chain right after `BearerTokenAuthenticationFilter`,
then overwrites the seed with the caller's JWT `sub` and deliberately does **not** clear it, so the
subject survives into the access-log line emitted after the security chain has unwound. Pre-auth
rejections (413 / 429 / bot 404) therefore log `anonymous`, which is accurate — at that point no
caller has been authenticated.

**Exchange requests carry their client and route (REQ-XCH-028).** Once the exchange gate
(`ExchangeGateFilter`) has a token and a matched route, it sets two more MDC fields through
`ExchangeLogContext`: `exchangeClientId` — the registry-bounded label the exchange counters use (the
registry client id, `unregistered`, `unknown` while the registry cannot be read), never the raw
`azp` — and `exchangeRoute`, the route template (`GET /exchange/v1/me/stock`); an unknown route sets
no route. Like `userId`, they are not cleared by the filter that sets them but by
`CorrelationIdFilter` at request end, so the access-log line carries them too. The JSON appender
emits both, and Alloy attaches them to the ingest stream as Loki structured metadata `client_id` and
`route` — not as index labels, matching how `userId` and `correlationId` stay in the line body.
Tokens, key thumbprints, member subjects beyond `userId`, installation keys and payloads never
enter the MDC.

**Catalogue reads log a member pseudonym, never the subject (REQ-CATX-014).** On the four catalogue
routes (`GET /exchange/v1/catalog/{domain}` and its snapshot pages) `UserIdMdcFilter` sets `userId`
to `p:<pseudonym>` instead of the `sub`: the first 16 hex characters of HMAC-SHA256 over the `sub`,
keyed by `app.exchange.catalog-access.pseudonym-key` (`BASETOOL_EXCHANGE_CATALOG_PSEUDONYM_KEY`,
`CatalogMemberPseudonyms`). Every other exchange route, `resolve` included, keeps the `sub`. The
pseudonym is neither its own MDC key nor a metric label. `ExchangeCatalogAccessFilter` writes one
`INFO` line per catalogue read, `catalog read domain=… variant=… version=… page=… status=… bytes=…`
(`-` for a version or page the route does not carry), so the line holds no subject and no token.
Under `prod` the gateway refuses to start while the key is blank or shorter than 32 characters
(`CatalogPseudonymKeyGuard`); elsewhere a blank key draws a random one per process and logs a `WARN`.

A relayed backend failure is logged **exactly once, at the level its status warrants.** The
frontend's `BackendApiClient` boundary logs every backend error once — a 5xx server fault at
`ERROR`, a 4xx client error (validation `400`, conflict `409`, …) at `WARN` — with method, URI,
stable `code`, correlationId and detail. Frontend page/write controllers therefore relay the error
to the caller (`propagateBackendError`) **without re-logging it at `ERROR`**; an expected client 4xx
must never reach `ERROR`, or it inflates `logback_events_total{level="error"}` and trips the
`LogbackErrorSpike` alert on normal user-input mistakes. Only a genuinely unexpected failure (a bare
`catch (Exception …)`, not a mapped `BackendServiceException`) logs at `ERROR`.

**A `ResponseStatusException` keeps its status (APPSEC-11, 2026-09-22).** Fourteen proxy relays
forward a backend refusal as `throw new ResponseStatusException(e.getStatusCode(), …)`, and several
controllers throw one for an explicit `400` / `404` / `413`. The frontend advice's
`@ExceptionHandler(Exception.class)` catch-all is consulted **before** Spring's own
`ResponseStatusExceptionResolver`, so every one of them reached the browser as a `500` and the log as
an `ERROR` with a stack trace — a relayed `409` tripped `LogbackErrorSpike`, and `bank.js`, which
branches on the `403` / `400` of a statement download, only ever saw `500`.
`GlobalExceptionHandler#handleResponseStatus` now answers with the carried status: JSON callers get
`{code, status, title, message, detail}` (the code derived from the status the way
`BackendServiceException` derives it), everyone else the error page with that status. A `4xx` is
logged at `DEBUG` — the relay already logged the refusal at `WARN` where it caught it — and a `5xx` at
`ERROR` without a stack trace, because the throw site owns the trace. The exception's reason is never
shown or logged: for a relay it is the `WebClientResponseException` message, which names the internal
backend URL. **Enforced by:** `RelayedBackendStatusMvcTest` (every relay, through the real advice,
against `MockWebServer`).

**A `BackendServiceException` keeps its status for HTML callers too.** `handleBackendServiceException`
answered an XHR/JSON caller with the backend status but a navigation or a plain `fetch` with the
`error/error` view at status `200`, so a `fetch` that tests `response.ok` (the handover-report
download) took the error page for the document. It now returns a `ModelAndView` carrying the status,
like the `ResponseStatusException` handler; a status HTTP has no name for falls back to `500`.
**Enforced by:** `BackendErrorPageStatusMvcTest`, `GlobalExceptionHandlerTest`.

A call **short-circuited by an open circuit breaker** (`CallNotPermittedException`) is logged at
`DEBUG`, never `WARN`. The one-time breaker state transition (`ResilienceEventLogger.onStateTransition`,
`WARN`) plus the `basetool_backend_client_errors_total{reason="circuit_open"}` counter and the
`resilience4j_circuitbreaker_state`-backed `CircuitBreakerOpen` alert are the health signal; the
per-blocked-call line at all three touch points (`ResilienceEventLogger.onCallNotPermitted`, the
`WebClientLoggingFilter` outer log filter, and the `BackendApiClient` boundary) would otherwise emit
**three identical `WARN` lines for every** short-circuited call for the whole open window, flooding
the log during a routine backend restart/deploy and making an expected self-healing blip
indistinguishable from a real incident (issue #1203). Genuine transport failures (timeout, connection
reset) that *open* the breaker still log at `WARN` — those are the signal that the backend is down.

The backend's `GlobalExceptionHandler` logs every mapped 4xx at `WARN` — method, URI, status, stable
`code`, `correlationId` — **except a `401 UNAUTHENTICATED` and a routine answer, which log at
`DEBUG`.** A 401 is the
expected, non-actionable default for any unauthenticated caller, and the app has no anonymous root
handler, so the internal-TLS health probe (`blackbox-internal-tls`) alone — it GETs each app root
every 30 s purely to read the cert-expiry — would emit ~2 WARN lines/minute (≈2 880/day) of pure
probe noise, with bots, scanners and pre-login navigation adding more. The
`basetool_http_error_total{code="UNAUTHENTICATED"}` counter is minted at the handler independent of
log level, so the signal survives for the dashboard/alerts.

**A routine answer logs at `DEBUG` too.** It is a refusal that a client polling within its contract
gets on every pass, declared by its exception through `AppException.routineAnswer()`. The one routine
answer is the exchange's `403 NOT_BANK_STAFF`: a staff-queue client asks `GET
/exchange/v1/bank/queue` on every sync for a member who is no bank staff, and the
[error registry](../exchange/errors.md) tells it to keep asking, because a grant or a request to
approve can come at any time. At a five-minute sync that is 288 `WARN` lines a day per member with
the queue switched on. `basetool_exchange_bank_refused_total{reason="not_bank_staff"}` (REQ-OBS-024)
counts every one of them. An exception may declare a routine answer only for a refusal its module
counts on a meter of its own. Every other 4xx — including `403 ACCESS_DENIED`, the security-relevant
"authenticated but not allowed" case — stays at `WARN`. **Enforced by:** `GlobalExceptionHandlerTest`
(the 401), `DomainRefusalLogLineTest` and `DomainProblemContractTest` (the routine answer).

**No page asks for what it already knows the caller may not read.** Because a `403` stays `WARN` in
the backend and in the frontend's `BackendApiClient` line, a page never probes a gated read and
treats the refusal as "hide the section": the order detail asks for the blueprint coverage only with
`canSeeBlueprintOwners` (REQ-ORDERS-016), and the quick access searches only the kinds its prefix
list offers (REQ-UI-033). A `403 ACCESS_DENIED` in the log is then a real refusal — a stale page, a
crafted request or a broken gate — rather than a page load.

**A client that closes an SSE stream is not an error, and gets no response at all.** Both long-lived
endpoints — `/api/v1/live-sync/stream` and `/api/v1/notifications/stream` — hand the container a
response that stays open for minutes, and every ordinary way a client leaves closes it mid-write: a
navigation, a closed tab, a phone whose screen went off, a proxy reaping an idle connection. Tomcat
reports the broken pipe and Spring wraps it as `AsyncRequestNotUsableException`. Without a handler of
its own it lands on the `Exception` fallback and costs **two** lines per disconnect: an `ERROR` with
a stack trace — feeding `logback_events_total{level="error"}` and `LogbackErrorSpike` on the most
routine thing an SSE endpoint experiences — and a `WARN` from Spring itself, because the
`ProblemDetail` that fallback returns cannot be written into a response whose content type is already
`text/event-stream`. In one 16-hour production window those two were **30 of the 50** WARN/ERROR lines
the backend produced. `GlobalExceptionHandler.handleDisconnectedClient` takes it at `DEBUG`, and its
`void` return type is the second half of the fix rather than an oversight: there is no socket left to
write to, and attempting to write one is what produced the second line. **The frontend has the same
handler since 2026-09-25**, for the notification relay (`/notifications/stream`) and for Tomcat's
`ClientAbortException` on a plain response: its catch-all logged `ERROR` and then tried to render the
error page into the dead response, so Tomcat added `Servlet.service() … threw exception` — 33 lines in
two minutes after the v1.11.0 deploy. Those lines carried `userId=anonymous` and no `correlationId`
for a logged-in member, because the async dispatch ran without the request's MDC; **since 2026-09-25
it carries the request's fields** (see *Async dispatches keep the request's MDC* below), so in a line
logged after that fix `anonymous` means an unauthenticated request again. **Enforced by:** backend
`GlobalExceptionHandlerTest`, frontend `DisconnectedClientHandlingTest`.

The frontend's `GlobalExceptionHandler` applies the same expected-noise demotion to **asset-shaped
path-variable type mismatches**: when a request path whose final segment carries a filename
extension (e.g. `GET /missions/common-handlers.js`, a crawler resolving the shared script names of
`kernel/fragments/head.html` relative to a page URL) fails `UUID` path-variable conversion, the handler
renders the **404** error page (such a path names no resource — a 400 would mislabel it) and logs at
`DEBUG`, not `WARN`. Both keys are required — target type `UUID` *and* the dotted final segment — so
a genuinely malformed id on a real navigation (e.g. a truncated pasted link, no dot) keeps its
`400` + `WARN` signal, as does every non-UUID type mismatch. The rejected parameter value itself is
never logged at any level (REQ-OBS-004: it may carry PII).

**An unparseable request is the client's fault and is logged as such.** A query-string chunk with
an empty parameter name (`GET /?=phpinfo()`, a stock PHP-CGI scanner probe) makes Tomcat's parameter
parser throw, and it throws on the *first* `getParameter*()` call of the request — which in the
frontend is `LocaleChangeInterceptor` reading `?lang`, i.e. on **every** request regardless of what
it was addressed to. Left on the `Exception` catch-all it produced a `500` and an `ERROR` line with a
~200-frame stack trace; worse, the resulting `/error` dispatch re-read the same query string and threw
again, so one probe cost two ERROR lines. Three of them arrived inside eight seconds on 2026-08-27 —
`logback_events_total{level="error"}` and `LogbackErrorSpike` cannot tell that from a real fault.
Two changes, in that order: `BotProtectionFilter` rejects the malformed query string at the edge
with a **bare 400** (`setStatus`, never `sendError` — the error dispatch is the loop) before anything
parses parameters, counted as `basetool_bot_blocked_total{rule="query_string"}` and logged at `DEBUG`
like its sibling rules; and `GlobalExceptionHandler.handleInvalidParameter` maps whatever still gets
through — a percent-escape that fails to decode (`?q=100%`, reachable by a real user pasting a
truncated link), a `maxParameterCount` breach, a malformed `POST` body, a JSON body no reader
accepts — onto a clean `400` at
`DEBUG`. The exception message is never logged at any level: it quotes the offending chunk verbatim,
i.e. raw attacker-controlled bytes that may contain line breaks (CWE-117, REQ-OBS-004).

**A 404 the application answers deliberately does not also warn.** Spring's `DispatcherServlet`
writes `No mapping for GET /favicon.ico` through its dedicated `org.springframework.web.servlet
.PageNotFound` logger, at `WARN`, **unconditionally** — before `throwExceptionIfNoHandlerFound` is
consulted and therefore before this application's own handler ever sees the request. The frontend
already answers that path correctly: `GlobalExceptionHandler.handleNotFound` renders the 404 page for
both `NoHandlerFoundException` and `NoResourceFoundException`, and `WebMvcConfig` states in writing
that `/favicon.ico` and `/sm/**` are `permitAll` while nothing ships a file at either — the favicons
are declared by `<link rel="icon">` against `/logos/`, and `/sm/` is a path browser extensions probe.
The 404 is the designed answer, so the `WARN` is a warning about working as intended, and it lands in
the same stream REQ-OBS-004's asset-shaped mismatch and the bot rules were demoted out of. The logger
is therefore pinned to `ERROR` in the frontend's `logging.level` — the narrowest pin that silences it,
leaving every other `org.springframework.web` logger at `INFO`. Nothing is lost: the request is still
counted and still access-logged, and a 404 that is *not* deliberate shows up as the rendered error
page and in the access log exactly as before. The pin is frontend-only because the backend does not
set `spring.web.resources.add-mappings: false` and so does not reach that branch.

**A masking keyword only counts when a separator follows it.** `PiiMasker`'s keyword rule
(`bearer` / `token` / `session-id` / `authorization`) previously treated the `:`/`=`/whitespace
separator as optional, so the keyword matched **inside** any identifier containing it and the value
class then ate the rest. In the centralized log a stack frame
`GuestEditTokenContextFilter.doFilterInternal(GuestEditTokenContextFilter.java:70)` arrived as
`GuestEditToken***(GuestEditToken***:70)` and `…intercept.AuthorizationFilter.doFilter` as
`Authorization***` — the frames an incident is triaged from, destroyed by the masker rather than by
the failure. (That class was deleted by ADR-0159; the incident is recorded with the name it
happened under, while the code's own example and its test now use
`BearerTokenAuthenticationFilter`, which still exists and still carries the keyword.) The separator is now required. Nothing is unmasked by this: a secret is logged as
`token=x`, `token: x`, `token x` or `Bearer x`, never as `tokenx`; a keyword-suffixed field name
(`guestEditToken=…`) still masks, because the narrowing is about the separator, not about where the
keyword sits. All three module copies of the masker carry the change.

**A scheduled job run is one correlated unit.** A scheduler thread carries no request, so
`CorrelationIdFilter` never runs for it and every line the eight `@Scheduled` jobs emitted had an
empty `correlationId` — with overlapping schedules, a nightly window interleaved several jobs with
nothing to say which run a line belonged to. `TaskMetrics` (the wrapper every job already runs
through) now stamps `<job-label>-<8 hex>` into the MDC for the duration of the run and removes it
afterwards, so the label greps to all runs of a job and the full id narrows to one. An id that is
already present is left alone: the admin-triggered manual run (`recordCountingRethrow`) executes
inside a request that owns a real correlation id, and overwriting it would sever the trigger from
its HTTP call.

**A fail-closed login rejection names its cause.** The Keycloak SPI's `DiscordMembershipChecker`,
`BackendAccountChecker` and `DiscordGuildNicknameReader` collapsed every failure — timeout, DNS,
Discord 429, upstream 5xx, unreadable body — into an opaque `DENIED_ERROR` / `UNKNOWN` with no log
line at all, leaving `Discord membership gate denied login (reason=DENIED_ERROR)` as the only trace
of a user who cannot get in. Each of those paths now logs its cause (exception class or HTTP status)
via JBoss Logging, the SPI's runtime logger. The `BackendAccountChecker` matters for the opposite
reason: it fails **open**, so a silent failure means the duplicate-account check simply did not run
and nothing recorded that. Never logged: the brokered token, the request URL (it carries the guild
id) or any user identifier.

**Every ingest rejection leaves a line naming its cause.** The gateway is the surface a separately
released desktop client codes against, so "why did my send fail?" has to be answerable from the
gateway log alone:

- **Validation reject** — `WARN` with the failing field paths and constraint messages (schema text).
  The **rejected value** is never logged, and the joined string is sanitised (see below).
- **Unreadable body** — `WARN` with the exception class only; Jackson's message quotes the offending
  part of the body, which here is a user's extract.
- **413** — `DEBUG` with both the declared body size and the configured cap, so a cap set below what
  a legitimate extract needs is distinguishable from a hostile body (a chunked reject reports
  `declared=-1`, which is itself the diagnostic).
- **429** — the *per-IP* pre-auth limiter logs the budget and the advertised `Retry-After` at
  `DEBUG`, because an attacker decides how often it fires and a higher level would be a log-flood
  vector; the exchange's per-client and per-member limits answer their own `RATE_LIMITED` and count
  it on `basetool_ingest_exchange_refused_total` (REQ-XCH-023). The line repeats neither the subject
  (it is the `userId` MDC field) nor the client IP (app logs stay PII-free — REQ-OBS-004). *(Until
  2026-09-28 a per-subject limiter on the `/v1` routes logged `WARN`; it went with them.)*
- **401 / 403** — a `401` and an anonymous caller's `403` at `DEBUG`, an authenticated caller's
  `403` at `WARN`, per the same expected-noise reasoning the backend applies. The anonymous `403` is
  a scanner's `POST` to a path outside `/exchange` (`/graphql`, `/soap`, …) refused by the CSRF
  filter before any authentication: attacker-paced, and not the "authenticated but not allowed"
  case. `basetool_http_error_total{code="ACCESS_DENIED"}` counts both. See REQ-API-004 for the
  response shape. **Enforced by:** `SecurityProblemResponseHandlerTest`.
- **Backend refusal** — the exchange relay logs an answer it cannot pass on at `WARN` with the backend
  path and status (`ExchangeRelay`), and an unreachable backend with the path and the exception class.
  The path is logged **without its query** and with UUID and numeric segments collapsed to `{id}`
  (`ObservationPrivacy.scrub`): the query carries cursors, which encode ids and exact timestamps, time
  windows and unit, material and bank-account ids, none of which reaches a log line; the route
  template is the `exchangeRoute` MDC field. A refusal with a registry code reaches the client
  without a gateway line, since the backend already logged it. *(The `/v1` relay's `DEBUG` line for a
  backend 4xx went with the routes on 2026-09-28.)* **Enforced by:** `ExchangeRelayTest` (a relayed
  answer, an unreadable answer, a backend 5xx and an unreachable backend, each with a marker in the
  query).

**The accepted payload's shape is logged, its content never is.** Before relaying, the gateway
records `schemaVersion`, the producing tool/version and the order / goods-row / source-image counts
(or, for the opaque blueprint export, its byte count). The gateway interprets nothing, so these
counts are the only handle on what a client actually pushed. No screen read, material name or
quantity is logged. The client-supplied provenance strings pass through `LogSafe`, which replaces
ISO control characters and caps the length — a `\n` inside a JSON string would otherwise let an
internet-facing caller forge a second, fabricated log line, and neither the logback pattern nor
`PiiMasker` strips it. `LogSafe` complements `PiiMasker` rather than replacing it: the masker removes
secrets from what reached the appender, `LogSafe` removes structure-breaking characters before the
value is handed to the logger.

The gateway carries the same log-once discipline on its **outbound** relay.
`BackendCallLoggingInterceptor` (a `RestClient` interceptor since ADR-0204; it was the
`WebClientLoggingFilter` exchange filter before, with the same levels and wording) emits one line per
backend call with method, host, path, status and elapsed time — `INFO` normally,
`INFO` with the `Slow backend call` marker past `app.logging.slow-backend-call-threshold-ms`
(1500 ms, issue #1204 — relay latency is alerted on through the `http.client.requests` p95
histogram, not by escalating this line), and `DEBUG` for a backend 5xx or any error signal, because
`GlobalExceptionHandler` already owns the single operator-facing `WARN` for those. The exception
message is never logged (it can carry the target URL) and the forwarded bearer never appears at any
level.

`RequestLoggingFilter` escalates the access-log line to `WARN` (`Slow request …`) when a request
exceeds `app.logging.slow-request-threshold-ms` (2000 ms) — in **all three** modules — **except the
notification SSE relay**
(`/api/v1/notifications/stream` on the backend, `/notifications/stream` on the frontend), which stays
at `INFO`. Spring MVC books an async request's whole lifetime as its elapsed duration, so a relay
held open for up to 30 minutes would cross the threshold on **every** close and flood the access log
with false-positive `Slow request` WARNs — the log-side twin of the `http.server.requests` latency
skew that `NotificationStreamObservationPredicate` already suppresses (REQ-OBS-009). The relay still
emits its single `INFO` access-log line, so the one-line-per-request guarantee holds; relay health
stays visible through the dedicated SSE meters, not the access log.

**The backend logs effective scope.** `orgUnitId` is the effective unit's UUID, `mine` for
all of the caller's units, `all` for all units, `none` for no effective unit, `anonymous`
for an unauthenticated request, or `unavailable` if context resolution fails.

**The frontend logs the requested scope.** `ActiveSquadronContextFilter` binds the session pin's
UUID or `unpinned` when the request carries no selection. Use `correlationId` to match it to
the backend's effective context. The filter runs after `CorrelationIdFilter` and clears
the field on exit. Both Logback text patterns and the production JSON encoder carry the field.

**Async dispatches keep the request's MDC (2026-09-25).** A request whose handler returns an
`SseEmitter`, a `DeferredResult` or a `Callable` is dispatched a second time — `DispatcherType.ASYNC`,
on another container thread — when its async result arrives, and a `OncePerRequestFilter` skips that
pass by default. Until 2026-09-25 every line logged there (a stream's completion, an async error
resolved by `GlobalExceptionHandler`) therefore carried **no** `correlationId`, `orgUnitId` or
`userId` — rendered as the logback fallback `userId=anonymous` — whoever the caller was, and the
backend's catch-all even minted a fresh id for its `ERROR` line that no other line of the request
shared. It misattributed the frontend's `/notifications/stream` `ERROR` burst after the v1.11.0
deploy to anonymous traffic. Now the filters that own the fields stash the values they bound as
**request attributes** on the initial dispatch and bind them again for the async dispatch's own
duration, removing them in that pass's own `finally`: the frontend `CorrelationIdFilter`
(`correlationId`, `userId`) and `ActiveSquadronContextFilter` (`orgUnitId`), and the backend
`CorrelationIdFilter` (all three). The async pass resolves **nothing** afresh — it mints no id, reads
no header (a header is the client's; a request attribute is server-side state no client can set),
consults neither the security context nor the session nor the database, and writes no response
header. Without a stashed value the key stays unbound rather than invented. The frontend's
`ActiveSquadronContext` (the outbound org-unit **scope**) is deliberately *not* restored on the
async pass: that would be a data-scope change, not a log-attribution one. The ingest gateway has no
async endpoint and is unchanged. **Enforced by:** frontend `AsyncDispatchMdcTest` (both real filters,
a `DeferredResult` whose async error is logged on the async dispatch, with the security context,
session pin and header changed in between), `CorrelationIdFilterTest`,
`ActiveSquadronContextFilterTest`; backend `CorrelationIdFilterTest`.

**A filter-level rejection names its subject.** The two backend rejections that short-circuit before
the servlet is reached — `SecurityProblemResponseHandler` (the Spring Security 401/403) and
`PendingApprovalAccessFilter` (the REQ-SEC-017 403) — already minted their own `correlationId`
(REQ-OBS-002) but left `userId` unset, so the security-relevant 403 "authenticated but not allowed"
line could not be attributed to anyone. Both now stamp the JWT `sub` into the `userId` MDC for the
duration of the rejection write and remove it in the **same** `finally` that removes the minted
correlation id. The stamp is skipped when the authentication is not a JWT (there is nothing to name —
an anonymous 401 stays unattributed, which is accurate) and when the key is already owned further up
the chain (the pre-existing value wins and is never overwritten). Levels are unchanged: the 403 stays
`WARN`, the 401 stays `DEBUG`. The `sub` UUID is the only identifier permitted here (REQ-OBS-004).

**Client free text is sanitised in all three modules, not only at the gateway.** The `LogSafe` guard
described above for the ingest gateway is one class, `de.greluc.krt.profit.basetool.logging.LogSafe`
in the shipped `logging-support` module, which the backend, the frontend and the gateway all depend
on (ADR-0205; until 2026-09-23 it was three hand-mirrored copies held together by a parity test).
Its contract: `text(value, maxLength)` truncates to the cap first, replaces every
`Character.isISOControl` character with `?`, appends the truncation marker only when the *original*
exceeded the cap, and renders null/blank as the stable token `none`. The same module holds
`PiiMasker`, `PiiMaskingPatternLayout` and `PiiMaskingLogstashEncoder`, so all three applications
scrub with one implementation; each application's `ProdLogMaskingTest` loads its real
`logback-spring.xml` with the `prod` profile and asserts that a bearer token and an e-mail address
reach neither the JSON nor the text file. The realistic
actor here is not an internet caller but an authenticated squadron member — or a guest holding an
edit link — typing into a search box, a filter or a form field: a pasted newline plus a fabricated
`ERROR ---` prefix reads as a genuine line during incident triage (CWE-117), and neither the Logback
pattern nor `PiiMasker` strips it. Every call site that hands a client-supplied string to a logger
routes through it — the type-ahead query parameters, a rejected live-sync section key and topic, a
relayed personal-blueprint `productKey`, the client-error beacon's message
and source. `LogSafe` complements the two existing utilities rather than replacing either:
`PiiMasker` strips secrets from a line that already reached the appender, `LogMasker` redacts a
known-sensitive value at the call site, `LogSafe` removes structure-breaking characters before the
logger sees the value; a value that is both sensitive and user-supplied needs a masker **and**
`LogSafe`. Sanitising is not a licence — a value forbidden by REQ-OBS-004 (callsign, name, e-mail,
token, client IP) stays forbidden after passing through it.

**Business input is not logged at all where an event code says enough.** A line about a member's
import or form names what happened and the server's own identifiers — the product key the server
resolved, the owner's `sub`, a count — never the text the member supplied: the blueprint import's
learned-alias line names the product key and the owner, not the external name, and an unresolvable
product key or an unparseable `receivedAt` is skipped without being named.

**A parse failure is logged by its class and position, never by its message.** Jackson's message
quotes the token or value it could not read — a member's upload, a form's JSON row carrier, a socket
frame, a request body, or stored data that can hold names — and no masker can tell such a quote from
structure. Every site that parses text a user supplied, or data stored from it, logs
`ParseFailures.describe(…)` from `logging-support` instead of the exception or its message: the
exception's class (for a wrapper, also its Jackson cause's class), the line and column, and the
property path, in which a property name renders only when it is an identifier and the unknown name
an `UnrecognizedPropertyException` reports never does (`?`). The sites are the backend's blueprint
and ship-list upload parsers (a record of the wrong shape is refused like invalid JSON, `400`, not
`500`), the unreadable-body `400` (`RequestProblemHandlers`, fields `rootCause` and `parseFailure`),
stored notification parameters and stored P4K import results; the frontend's refinery-extract upload
and its relay, the mission form's planning rows and operation id, a malformed live-sync frame, and a
JSON failure of any backend call (`BackendErrorMapper`, which also hands on its exception without the
cause, so no later stack trace prints the message). A parser that reads server-built objects or a
classpath resource keeps its stack trace. **Enforced by:** `ParseFailuresTest` (`logging-support`);
`BlueprintExportParserTest`, `FleetExportParserTest`, `BlueprintImportServiceTest`,
`GlobalExceptionHandlerUnreadableBodyLogTest`, `NotificationParamsCodecTest`,
`P4kImportJobMapperTest` (backend); `RefineryImportFailureLogTest`,
`MissionWriteControllerFailureLogTest`, `LiveSyncWebSocketHandlerTest`, `BackendErrorMapperTest`
(frontend) — each feeds a marker as the free text or the unreadable token and asserts that it
reaches no captured line, neither its message nor its throwable (`LogLines` in `test-support`).

**The levels of the lines added in the 2026-08 logging audit**, with the reasoning that fixed each
one. The governing rule is the one stated above: anything a client or an attacker can trigger at will
is `DEBUG`, because at any higher level it is a log-flood vector; an operator-actionable fault is
`WARN`; a once-per-run summary is `INFO`.

*Backend.*

- **SC-Wiki census completeness** (`ScWikiClient`) — `WARN` when a **full** page 1 carries no
  `meta.last_page`, when a page fails mid-walk, when the walk was served the same row twice, when
  the **distinct** row count falls short of `meta.total`, or when the feed announces more pages by
  the end of the walk than page 1 did; each also bumps the fetch-error counter and marks the walk
  **incomplete**. Item and vehicle feeds are walked with `sort=class_name`, because the source
  order has ties that repeat boundary rows on every walk (REQ-DATA-014). A genuinely short single
  page stays `complete` and silent, which is what keeps the
  WARN off healthy runs. A **surplus** — more distinct rows than `meta.total` claims — is `INFO`,
  not `WARN`, and stays `complete`: it cannot hide a row from a sweep, and `/api/items` produces one
  on every run (12 331 distinct rows against a stated 12 283). Reading it as a census failure kept
  the item backfill's orphan sweep suppressed on every nightly run and fired
  `ScWikiCensusIncompleteStreak` daily on a defect in the check — REQ-DATA-014 / ADR-0147. The
  closing census line is one `INFO` per walk reporting merged vs. distinct rows and pages fetched
  vs. announced plus the `complete` flag. The flag is not cosmetic: `ScWikiOrphanSweep` (and the
  inline sweeps in the commodity/blueprint/item sync services) **refuse to tombstone** on an
  incomplete walk and WARN why — a truncated census previously read as "the rest of the catalogue
  was deleted".
- **UEX fetch completeness** (`UexClient` / `UexItemSyncService`) — the client's `FetchResult` now
  also carries `complete`, and the item sync `WARN`s once per run when any per-category fetch came
  back incomplete (failed or non-`ok` envelope) and the `uex_deleted` sweep therefore stood
  down. No new meter: the failure branch already increments
  `basetool_external_fetch_errors_total{source="uex"}`, so a category that keeps failing shows up in
  `ExternalFetchErrors` while the WARN names which run lost its orphan detection (REQ-DATA-014).
- **UEX uuid mismatch** (`UexItemSyncService`) — a UEX item whose uuid differs from the
  `external_uuid` its `game_item` row keeps is a standing state, not an event: the row keeps its
  own, and the same items recur on every daily run. Each item is `DEBUG` with its id and both
  UUIDs, and the run counts them as `uuidMismatches` on the `Finished …` line and in the
  `SYNC_RUN_SUMMARY` event. A mismatch a known UEX defect explains — UEX serves the uuid on several
  item ids, or the row's UUID is its P4K GUID — ends there, because no operator action can change
  it; a `WARN` for every mismatch repeated the same count of 58 every day. Only a mismatch nothing
  explains
  may be a wrong match of ours (REQ-DATA-028): it is recorded as a `SOURCE_IDENTITY_CONFLICT` in the
  UEX sync report with the UEX id and both UUIDs, counted as `uuidConflicts`, and the run `WARN`s
  **once** with that count. The report rows also count in
  `basetool_sync_events_total{event_type="SOURCE_IDENTITY_CONFLICT"}`; no alert fires on them.
  **Enforced by:** `UexItemSyncServiceTest`.
- **UEX envelope outcome** (`UexClient`) — exactly **one** line per 2xx: `INFO` with the row count
  and the envelope status on a healthy response; `WARN` plus a fetch-error counter when `data` is
  `null` or when `status` is present and not `ok` (the rows are still returned). A blank/absent
  `status` is deliberately **not** an anomaly — no code ever read the field, so it cannot be asserted
  that all ~20 endpoints populate it.
- **UEX requests are unconditional** — UEX serves neither `ETag` nor `Last-Modified`, so
  `UexClient` sends plain GETs and every run imports the full payload; there is no `304` outcome to
  log.
- **UEX read retry** (`UexReadRetry`) — one `WARN` per repetition of a read that failed in transit,
  naming the read, the attempt that follows and the most specific cause (bounded by `LogSafe`), no
  stack trace; a read that is still failed after the last attempt keeps the client's `WARN` with the
  stack trace and the fetch-error count (REQ-DATA-052).
- **User reconciliation** (`UserSyncTask`, `UserSyncService`) synchronizes the Keycloak roster
  and account state. The scheduler reports the `user_sync` outcome, processed items and last
  success. Application roles are assigned in the Basetool (REQ-SEC-088).
- **SSE send failure and cap eviction** (`NotificationStreamService`) — `DEBUG`, deliberately not
  raised. A broken pipe arrives on every browser tab close, and a user opening a sixth tab evicts
  their oldest emitter by design; both are client-paced. The throwable is now passed to the logger
  (it was discarded), and the signal lives in the `cause`-tagged counter and the new eviction counter
  (REQ-OBS-011).
- **Optimistic-lock 409** (`GlobalExceptionHandler`) — level unchanged (`WARN`); the line now carries
  `entity`, `entityId` and `versions` (`expected=<client> persisted=<persisted>`), degrading to the
  exception text alone for the bare JPA variant that names no entity. Numbers and ids only. All
  `kernel.OptimisticLock` call sites pass a `UUID`, an `entity.getId()` or `null`; the single
  exception (`SystemSettingService`) passes a setting key that must already have matched a persisted
  row, so it is a bounded seeded key and not free text.
- **Rate-limit rejection** (`RateLimitingFilter`) — level unchanged (`DEBUG`, attacker-paced); the
  line now reports `keySource=peer|forwarded` **instead of the client IP** (REQ-OBS-004), and the
  same bounded value tags the rejection counter. An empty leading `X-Forwarded-For` element falls
  through to `peer` rather than keying on the empty string while claiming `forwarded`.
- **Role permission change** (`RoleService.updatePermissions`) — `INFO`, a rare admin mutation. It
  names the added/removed permission keys filtered through the fixed `Permissions` vocabulary and the
  actor's `sub`; an out-of-vocabulary value submitted by the client is applied but never named, which
  also keeps client free text out of the logger. The matching audit event is REQ-AUDIT-001.

*Frontend.*

- **Login failure** (`LoginFailureMetricsHandler`) — `WARN` for the `provider_error` bucket (a
  genuine post-authorization token/IdP break), carrying the bucket, the length-capped and
  control-stripped OAuth2 error **code** and the hop-bounded root cause's class simple name; `DEBUG`
  for `invalid_state` and `other`, which are driven by unauthenticated bots hitting the bare callback
  and by the `prompt=none` silent-SSO probe that fires on every unauthenticated navigation. The error
  **description**, the authorization `code`, the `state`, tokens and the principal never reach the
  logger at any level.
- **Session eviction** (`SessionEvictionLoggingStrategy`) — `WARN`. A user reached the
  10-concurrent-session cap and an older session was destroyed: rare, user-visible and worth a line.
  It carries the cap and the `userId` MDC (falling back to `unknown`), never the principal name and
  never a session id. The victim-facing response body is byte-identical to Spring Security's default.
- **Unrelayed active-org-unit pin** (`ActiveSquadronRelayFilter`) — `DEBUG` on the previously silent
  null branch, logging the method and the **path only**. The query string is deliberately excluded:
  it carries type-ahead terms.
- **Type-ahead catalogue-fetch failures** (the personal-inventory, personal-blueprint and
  admin-default-blueprint page controllers) — demoted from `WARN` to `DEBUG`. These fire once per
  keystroke on a search field, which is the textbook flood vector. The admin blueprint search's
  unexpected failure stays `ERROR`. Each runs through `SectionFallback` with that level
  (REQ-FE-036), whose line names the section and never the query.
- **Live-sync section filtering** (`LiveSyncWebSocketHandler`) — `DEBUG`, **one line per frame**,
  carrying the reject count and the first rejected key through `LogSafe`; an unknown changed-topic
  likewise gets one sanitised `DEBUG` line where it previously returned silently. Both are keyed on
  client-supplied values arriving at socket rate.
- **Live-sync subscribe verdicts** — an explicit backend 403/404 deny and a withheld capability stay
  `DEBUG` in `LiveSyncSubscriptionAuthorizer` (routine authorization outcomes). The **fail-closed
  indeterminate** deny (a 401/5xx/timeout/null-token probe, or a saturated executor, on any class that needs a check) and the previously
  **unlogged** `RejectedExecutionException` executor-saturation branch are `WARN`, one line each,
  emitted by whichever component produced the verdict — `completeSubscribe` deliberately logs nothing
  so the same denial cannot be reported twice.
- **Live-sync re-authorization of joined rooms** (`LiveSyncSubscriptions`) — an eviction, a
  lapsed-token close and an indeterminate or unscheduled re-check are `DEBUG`: they recur per socket
  on a fixed cadence, so a backend outage would flood the log at any higher level, and
  `basetool_livesync_reauthorize_total` carries the signal. Only a failed sweep is `WARN`.
- **Access log** (`RequestLoggingFilter`) — level unchanged; the single line gains a
  `[fragment=… ajax=true]` suffix so a fragment refresh is distinguishable from a full page load.
  `fragment` is read by scanning the raw query string for the literal `fragment=` prefix — never
  `getParameter`, which would consume a POST body in the `finally` block after the response is
  committed — left percent-encoded and passed through `LogSafe`; `ajax` comes from
  `X-Requested-With`. No second line and never the whole query string. `http.server.requests` cannot
  answer this: it is keyed by URI template and collapses `?fragment=` into the page-load bucket.

**Browser-side faults reach the server, at `DEBUG`.** A JavaScript exception after a fragment swap
left no trace anywhere — the user saw a dead panel and the operator saw a clean log. A small beacon
(`static/js/kernel/krt-client-error.js`, loaded as the first, non-`defer` script so it is installed before
anything it watches) listens for `error` (capturing, so non-bubbling subresource failures are seen)
and `unhandledrejection` and POSTs to **`POST /internal/client-error`**
(`ClientErrorReportController`, authenticated). Binding constraints on that surface:

- **`DEBUG` only**, on both the accept and the reject path. The endpoint is reachable by every
  authenticated user, so any higher level hands a caller a one-request log-flood — and a malformed
  body must not reach `GlobalExceptionHandler`'s `Exception` catch-all, which would hand the same
  caller a one-request `ERROR`-log generator and trip `LogbackErrorSpike`; a controller-local
  `@ExceptionHandler` answers a bare 400 at `DEBUG` instead.
- **The record shape is the input allowlist** — exactly `{message, source, line, column, kind}`, each
  field capped at 200 characters, both free-text fields through `LogSafe`. Never a stack trace,
  never `document.title`, DOM content, form values or `location.search`; `source` is stripped of its
  query and fragment on both sides.
- **The `kind` is resolved server-side** against the three bounded literals (REQ-OBS-011); an
  unknown value is rejected with 400 and creates **no** meter series, rather than merely a zero
  count. `userId` comes from the MDC only.
- Client-side a per-session token bucket (capacity 5, refill 1/60 s, persisted in `sessionStorage`
  so an F5 storm cannot refill it) plus an in-flight guard collapse a same-round-trip error storm.
- **A page a session gate holds still reports.** `/internal/client-error` is in `PublicPaths`'
  gate-exempt list, so neither `SessionGateFilter` nor `BackendRoleSyncFilter` refuses or redirects
  it: the terms page, the home-location page of a patch change and the approval waiting page report
  their script errors like every other page (REQ-SEC-052 keeps the list).

### REQ-OBS-002 — Correlation-id propagation

`correlationId` comes from the inbound `X-Correlation-Id` header (configurable via
`APP_LOGGING_CORRELATION_ID_HEADER`) or a generated UUID, and is echoed in the response
header. The frontend's `WebClientLoggingFilter` propagates the same id to outbound backend
calls so both modules share one id per user interaction. `userId` is the JWT `sub`, or
`anonymous`. **One request keeps one id across its async dispatch (2026-09-25):** the id is resolved
once, on the initial dispatch, and an async dispatch of the same request re-binds that value from a
request attribute — it is never minted again and the inbound header is never re-read on that pass
(REQ-OBS-001, *Async dispatches keep the request's MDC*). The frontend also restores
`CorrelationContext` for the async pass, so a backend call made there carries the same id outbound.

All three modules bind these settings from the same `app.logging.*` keys through a `@Validated`
`LoggingProperties` — `correlation-id-header`, `correlation-id-mdc-key`, `user-id-mdc-key`,
`slow-request-threshold-ms` and `structured-enabled` everywhere, plus `org-unit-id-mdc-key` on the
backend and `slow-backend-call-threshold-ms` wherever a module calls the backend (frontend, ingest).
A blank MDC key or a negative threshold aborts the boot rather than silently emptying the `%X{…}`
fields. An inbound id that is not `[A-Za-z0-9._-]{1,128}` is discarded and replaced by a fresh UUID,
so it can neither forge a log line nor a response header. The ingest gateway relays the id onward
under the **configured** header name, so re-pointing `APP_LOGGING_CORRELATION_ID_HEADER` moves the
inbound, echoed and relayed header together.

Errors raised **before** `CorrelationIdFilter` runs — the rate-limit 429, the pending-approval 403,
and the Spring Security filter-level 401/403 — mint their own `correlationId`, put it in the MDC (so
the problem body and the log line share it — `WARN` for an authenticated caller's 403, `DEBUG` for
the 401 and, in the ingest gateway, for an anonymous caller's 403 per REQ-OBS-001),
and echo it as the `X-Correlation-Id` response
header themselves, because that filter never runs to echo it on a short-circuited request. Every
error response therefore carries the header, not just the ones that reach the servlet. See
[`api-conventions.md`](api-conventions.md) REQ-API-004 for the full producer list.

**A 5xx is one correlation id in three places (2026-09-25).** For an unexpected exception (`500`) and
a suppressed-disclosure `AppException` (`ExternalServiceException` / `ReportGenerationException`), the
backend's `GlobalExceptionHandler` logs at `ERROR` with the request's `correlationId`, returns the
same id in the problem body, and the request's access-log line (REQ-OBS-001) carries it too. A
component that puts `correlationId` (or `userId`) into the MDC only for one log line hands the key
back exactly as it found it — removes it only when it was absent, restores a prior value otherwise —
because the key belongs to whoever set it, normally `CorrelationIdFilter` for the whole chain (and,
on an async dispatch, for the key it re-binds there — see *Async dispatches keep the request's MDC*
above). Until
this date both `ERROR` branches removed the key unconditionally, so every line written after them on
the request thread — the access line for the 5xx above all — had an empty `correlationId` and could
not be joined to the failure. **Enforced by:** `GlobalExceptionHandlerCorrelationIdTest` (MockMvc
through the real `CorrelationIdFilter` → `RequestLoggingFilter` order).

### REQ-OBS-003 — Prod JSON appender

In `prod`, a PII-masking `LogstashEncoder` JSON appender writes `logs/{backend,frontend}.json`;
errors split into `*-error.log` for fast triage. Configurable via `APP_LOGGING_*` env vars.
The ingest gateway now logs the same way as backend/frontend — a PII-masking console + rolling
text log + dedicated `*-error.log` in every profile, plus `logs/ingest.json` in prod — so its JSON
is tailed from the file (`loki.source.file` → `app_json`), no longer via the Docker log API. Its
patterns and JSON encoder carry `correlationId` **and `userId`** (REQ-OBS-001).

All three modules also render `[%X{traceId:-},%X{spanId:-}]` in their console and file patterns,
following Spring Boot's own default layout. The JSON appender already carried both fields, so
without this a text line — the console stream and `logs/<app>.log` — was the one place from which a
trace could not be reached while tracing was enabled. The cost is a literal `[,]` on every line
while tracing is off (the default), which is the accepted trade for the link existing when it is
needed.

**All three modules** log a **startup banner** on `ApplicationReadyEvent`
(`StartupBannerListener`) naming the effective runtime configuration an on-call engineer reaches for
first: active profiles, the upstream/downstream URLs, the identity-provider issuer and the effective
logging knobs. Secrets are never printed, and any endpoint that can carry inline credentials is
sanitised before it is logged (the backend's JDBC URL, the frontend's and gateway's Redis endpoint).
The frontend's matters most: a wrong `BACKEND_URL` or Keycloak issuer does not fail its boot, it
surfaces much later as a login loop or a page of 502s.

### REQ-OBS-004 — Never log PII

**Never log names, emails, or tokens.** This is unconditional and applies to every log
level and all three modules. "Names" includes the Keycloak `preferred_username` / callsign handle:
the `PiiMasker` only scrubs JWTs, e-mail-shaped strings and token keywords, so a bare handle
would reach the appenders verbatim — log the user's `sub` UUID instead (the row id is in the
same UUID space and is not PII).

**No log line carries a name-derived token either.** A hash of the principal name (for example
`String#hashCode`) is reversible against a known member list, so it is no pseudonym: the capability
gates (`CapabilityGate`) and `BackendRoleSyncFilter` log without any user tag, and a line that must
correlate a user relies on the `userId` MDC field. **Enforced by:** `BackendRoleSyncFilterTest`.

**A value object that holds a credential redacts it in `toString()`.** The scrape credentials
(`MonitoringScrapeProperties` in all three apps) print the password as `<redacted>`, and the
Keycloak SPI's `Brokered` record prints presence flags only, because the Keycloak JVM has no masker.
`PiiMasker` additionally masks the value after `password`, `passwd` or `secret` followed by `:` or `=`,
and the code in a share link, `/trade-routes/code/…` or `/loadouts/code/…` (REQ-TRADE-089).
**Enforced by:** `MonitoringScrapePropertiesTest` (each app), `BrokeredToStringTest`, `PiiMaskerTest`, and a ratchet
(`CredentialFieldRatchetTest` in backend, frontend, ingest and keycloak-spi, rule in `CredentialFieldRule`): a type with a
`password` / `secret` / `token` / `apiKey`-named `String` or byte field must be on a reviewed list, and a listed class
must declare its own, non-Lombok `toString()`.

**A refused SQL statement keeps its values out of the log.** Hibernate logs what the driver says about
a failed statement, and pgjdbc would add the statement with its bound values and PostgreSQL's
`Detail:`, `Hint:` and `Where:` lines, whichever way the statement failed: a constraint, a deadlock,
a lock timeout. The driver property `logServerErrorDetail: false`
(`spring.datasource.hikari.data-source-properties`) switches all of them off for the serving pool, for
Flyway inside the backend and for the one-shot migration step; the message still names the constraint
and the error.

**A failed migration still logs its hint** (`DatabaseMigrations.migrate`), and only the hint, because
that is where a migration tells the operator what to do. PostgreSQL's own hints name settings, schema
objects, types and JSON keys, never a row's value; a migration's hint is a text of this repository and
names no row value either: the ids of the rows it refuses belong in its message.
**Enforced by:** `DatabaseErrorLogTest`, `DatabaseLockTimeoutConfigTest`,
`DatabaseMigrationModeTest`, `V562StoragePlaceIdMigrationTest`.

**A domain refusal explains itself with an allow-list, never with a payload.** The WARN line of a
`DomainProblem` says which check refused and with which figures through `AppException.logExtra()`:
a reason enum name and entity ids and numbers, named per exception, never free text, never the request
body and no user identity beyond the `userId` MDC field. `ProblemSupport.logProblem` writes the map as
logstash structured arguments, so the prod JSON appender emits each key as a top-level field that Loki
queries by name (`| json | reason="OVER_STOCK"`), while the plain layouts print `key=value`. The reason
reaches the log only, never the problem body, and no counter label carries it (REQ-OBS-006 keeps
`basetool_http_error_total` on `code`). A new exception that wants a reason adds its keys to
`logExtra()` and nothing else; `ProductionAllocationException` (REQ-ORDERS-025) is the first. Ranked in
Loki over the 30 days to 2026-10-12, the backend's 4xx WARN lines were `ACCESS_DENIED` 26,
`BAD_REQUEST` 4, `PRODUCTION_ALLOCATION` 4, `MASS_CHANGE_CONFIRMATION_REQUIRED` 2 and
`OWNER_ORG_UNIT_REQUIRED` 1: no other refusal is frequent or ambiguous enough to need a reason.
**Enforced by:** `DomainRefusalLogLineTest` and `DomainProblemContractTest`.

**No exception message that quotes input, and no query string.** A name can reach a log line through
the text a parser quotes or through a relayed query, not only through a field logged on purpose. A
parse failure is therefore logged by its class, position and property path (REQ-OBS-001, *A parse
failure is logged by its class and position*), and a relayed path without its query (REQ-OBS-001,
*Backend refusal*). **Enforced by:** the tests listed there.

**A session id is a token.** Whoever holds a Spring session id holds the session and the OAuth2
tokens stored in it, so it is never logged verbatim either. Where a line needs to correlate the
requests of one session, it logs `SessionIdFingerprint.of(…)` — the first 12 hex characters of the
id's SHA-256, stable per session and useless for resuming it. Until 2026-09-22 (APPSEC-12) the
silent-SSO entry point logged the raw id at `INFO` in every profile, and `SessionDebugFilter` did at
`DEBUG` in dev/test. **Enforced by:** `SessionIdFingerprintTest`, `SsoReAuthenticationEntryPointTest`
and `SessionDebugFilterTest` (the raw id appears in no captured line).

**No client IP address either.** The edge access log already holds the address for the 31 days of
REQ-OBS-010, so an application line never repeats it; the privacy policy states that the
applications log no IP address. Until 2026-11-22 the silent-SSO entry point logged `remoteAddr` at
`INFO` on all three of its paths. **Enforced by:** `SsoReAuthenticationEntryPointTest`
(`commence_neverLogsTheClientIpAddress`, one case per path).

**Structured masking happens before JSON serialization.** The logging encoder uses the library's
masking generator for complete credential fields and decoded string values, so quotes, backslashes,
control escapes and Unicode cannot break the emitted JSON or leave an escaped credential suffix.
Credential assignments in structured text redact the remaining value; plain-text sinks keep their
existing text-masking contract. Encoder regressions parse the resulting JSON.

### REQ-OBS-005 — Prometheus metrics endpoint, fail-closed

All three modules expose Micrometer metrics at `GET /actuator/prometheus` for the monitoring
scrape (epic #936, ADR-0072). The endpoint is **never public**:

> **Amended by ADR-0090 (frontend + ingest, prod):** the two internet-facing modules now serve
> **all** of `/actuator/**` (health + prometheus) on a dedicated **internal-only management port**
> (frontend `18091`, ingest `11272`; `management.server.port` in `application-prod.yml`, HTTPS via the
> shared keystore). That port is reachable only on `net-monitoring-scrape` (Prometheus) and
> `localhost` (the container health check) — never host-published and never on an edge proxy
> network — so `/actuator/**` is off the public connector entirely (a public probe gets 404 at the
> app level, independent of the edge deny). On that internal-only port Actuator is **unauthenticated** (a
> per-module `ManagementPortSecurityConfig` permit-all chain, gated by `@ConditionalOnProperty`), the
> Keycloak port-9000 posture: the fail-closed basic-auth **compensating control below is superseded
> by port isolation** for frontend/ingest and their scrape jobs drop `basic_auth`. The bullets below
> therefore describe **backend** (unchanged — app-port scrape, basic-auth) and **dev/test/e2e** (no
> management port set → Actuator stays on the app port, `MonitoringScrapeSecurityConfig` fail-closes
> it). REQ-OBS-012's edge assertions remain as belt-and-braces drift detection.

> **Amended again by ADR-0134 (backend, prod):** the backend now does the same on port `11271`, so
> **all three** modules serve Actuator on an internal-only management port and **no** module keeps
> the basic-auth compensating control. ADR-0090 excluded the backend because it was not
> internet-reachable; the public API vhost removes that premise, and the connector a proxy forwards
> MUST serve no Actuator. The bullets below therefore now describe **dev/test/e2e only** (no
> management port set), where `MonitoringScrapeSecurityConfig` still fail-closes the app-port path
> unchanged.
>
> The backend's permit-all chain is **narrower** than the other two: it enumerates
> `/actuator/health`, `/actuator/health/**`, `/actuator/prometheus` and `/actuator/info` instead of
> `/actuator/**`. Every other Actuator path keeps the main chain's protection, which is what lets the
> backend retain the `ROLE_ADMIN` gate on `POST /actuator/loggers/**` (REQ-OBS-016) rather than
> deleting the write the way frontend and ingest must. Widening that matcher would silently un-gate
> the mutator; `ManagementPortIsolationTest` measures all of it — Actuator absent from the
> application connector, the read endpoints served unauthenticated on the management port, and the
> mutator answering 401/403 there.
>
> **Acceptance**
>
> - [x] `/actuator/health` and `/actuator/prometheus` answer 404 on the backend's application
>   connector in prod, independent of any edge deny.
> - [x] Prometheus scrapes `backend:11271` over HTTPS with the pinned CA (credential: see the
>   ADR-0265 amendment below).
> - [x] `POST /actuator/loggers/**` on the management port is refused without `ROLE_ADMIN`.
> - [x] Dev, test and e2e are unchanged: no management port, Actuator on the app port, fail-closed.
>
> **Enforced by:** `ManagementPortIsolationTest` (backend, frontend, ingest) · **Code:**
> `ManagementPortSecurityConfig`, `application-prod.yml`, `docker-compose.yml` (healthcheck
> override), `monitoring/prometheus/prometheus.yml`

> **Amended by ADR-0265 (all three modules, prod):** the management port is **not** reachable only
> from `net-monitoring-scrape` and `localhost`. No `management.server.address` is set, so every
> container that shares any network with the service reaches it. The amendments above therefore no
> longer rest on network isolation alone:
>
> - On the management port only `/actuator/health` and `/actuator/health/**` are open — the
>   container health check and the frontend's `BackendHealthIndicator` send no credential.
> - Every other Actuator path the management chain owns — `/actuator/**` in frontend and ingest,
>   `/actuator/prometheus` and `/actuator/info` in the backend — requires the scrape identity
>   (`MONITORING_SCRAPE_USER` / `MONITORING_SCRAPE_PASSWORD`, HTTP basic, role
>   `MONITORING_SCRAPE`). The `ManagementPortSecurityConfig` chain authenticates it itself, against
>   the same in-memory user `MonitoringScrapeSecurityConfig` builds.
> - Without a configured scrape identity those paths are denied to everyone; health stays open.
> - The backend's `/actuator/loggers/**` stays with the main chain (authenticated `GET`,
>   `ROLE_ADMIN` `POST`, REQ-OBS-016).
> - The three `basetool-*` Prometheus jobs send `basic_auth` (username `monitoring`,
>   `password_file: /etc/prometheus/secrets/scrape_password`), so the prod `basetool.env` value of
>   `MONITORING_SCRAPE_PASSWORD` must equal that file and `MONITORING_SCRAPE_USER` must be
>   `monitoring`.
>
> **Acceptance**
>
> - [x] A caller without the scrape credential gets `401` for `/actuator/prometheus` on every
>   management port, and also for `/actuator/info` (backend) and `/actuator/loggers` (frontend,
>   ingest); a wrong password gets `401`.
> - [x] The scrape identity reads `/actuator/prometheus` on every management port.
> - [x] Without a configured scrape identity, health stays open and the other paths are refused.
>
> **Enforced by:** `ManagementPortIsolationTest`, `ManagementPortFailClosedTest` (backend,
> frontend, ingest), `PlatformMirrorParityTest` · **Code:** `ManagementPortSecurityConfig`,
> `MonitoringScrapeSecurityConfig`, `monitoring/prometheus/prometheus.yml`

**"Dev/test/e2e are unchanged" is a claim about the compose stacks, not just about the YAML files,
and it has to be kept true on purpose.** A service running the `prod` Spring profile serves
`/actuator/**` on the management port *only*, so the app-port `HEALTHCHECK` baked into the image
answers `404` and the container can never become healthy. Nothing about that is loud: the app does
not crash and logs no error, it simply sits `unhealthy` forever while everything with a
`condition: service_healthy` on it waits. Two things therefore move together for every service in
every stack — **the effective Spring profile and the effective probe**. A prod-profile service needs
the compose `healthcheck` override onto its management port (the `backend` / `frontend` / `ingest`
services each carry one); a dev-profile service needs its profile to actually *be* `dev`, because it
inherits the image's app-port probe and no override corrects it. The production override runs
the native Rust `/app/healthcheck` (ADR-0527). The image's Java `/app/healthcheck-dev`
requires the explicit `dev` profile, including when sandbox load uses a separate connector.
Both preserve readiness, exit-code semantics, the existing interval and the container alerts.
The production probe never retries with the development policy. Success is silent (exit 0).
Failure (exit 1) reports only one fixed [phase token](../../healthcheck/README.md#failure-phases)
on stderr for the container health history. TCP and TLS share two seconds, HTTP/2 has two
seconds and the independent watchdog bounds the whole process at four seconds.

The trap is inheritance. The `x-backend` / `x-frontend` / `x-ingest` anchors carry
`SPRING_PROFILES_ACTIVE: prod`, and a service that merges an anchor and then declares its own
`environment:` **replaces that map wholesale** — YAML merge does not deep-merge — so for a long time
the `*-dev` services declared no `environment:` at all and silently ran the prod profile. Every one
of them was therefore probing the wrong port: `ingest-dev` in the isolated test stack sat
permanently `unhealthy`, and in the plain `--profile dev` stack all three did, which also meant
`frontend-dev` and `ingest-dev` never started at all because both gate on
`backend-dev: condition: service_healthy`.

Both halves are fixed in `docker-compose.yml`: each template's `environment` map is anchored
(`&backend-env` / `&frontend-env` / `&ingest-env`), and each `*-dev` service re-merges it and
overrides `SPRING_PROFILES_ACTIVE: dev` (plus `REDIS_HOST: redis` for `frontend-dev`, whose dev
profile reads `${REDIS_HOST:localhost}` where only `application-prod.yml` hardcodes the alias).
`docker-compose.test.yml` keeps its own explicit pins on top. **A new `*-dev` service must do the
same** — merging the anchor without re-declaring the profile reintroduces exactly this failure, and
it is invisible until something waits on the container's health.

- Each module guards exactly this path with a **dedicated `SecurityFilterChain`**
  (`MonitoringScrapeSecurityConfig`, ordered before the main chain) using HTTP basic auth
  against a single in-memory scrape identity fed by the `MONITORING_SCRAPE_USER` /
  `MONITORING_SCRAPE_PASSWORD` environment variables (BCrypt-hashed at startup).
- **Fail-closed:** with either variable unset/blank the chain is built with `denyAll()` —
  there is no unauthenticated fallback. Dev/test/e2e and a prod host without the monitoring
  stack therefore expose nothing.
- Only the scrape identity counts: a valid Keycloak JWT (backend/ingest) or a logged-in
  browser session (frontend) must **not** grant access to the metrics payload.
- The scrape chain is stateless (no session, no request cache) so a 30-second scrape interval
  creates no session state; a scrape response never carries `Set-Cookie`. CSRF protection stays
  on: a `GET` scrape never triggers it and never generates a token, and any state-changing request
  on the path is refused with 403.
- `/actuator/health` is **unauthenticated at the app** (`permitAll`) so the container health check
  can reach it over `localhost` inside the container — but it is **not internet-reachable**: the
  same `location /actuator { return 404; }` edge deny that hides `/actuator/prometheus` also hides
  `/actuator/health` (`docker/edge/conf.d/10-frontend.conf.template`, `30-ingest.conf.template`),
  and `blackbox-edge-deny` asserts the 404 for **both** paths on
  every public app host (REQ-OBS-012). "Public" here means unauthenticated-at-the-app, not edge-exposed. The
  frontend/ingest `BotProtectionFilter` whitelists `/actuator/health` (incl. its liveness/readiness
  sub-paths, case-insensitively) and `/actuator/prometheus` as an **exact, case-sensitive match
  only**, mirroring the scrape chain's `securityMatcher`; prometheus sub-paths/case variants and
  every other `/actuator/**` path stay blocked with 404 before the security chains run.
- **The edge deny was the prod precondition for these credentials** while prod still scraped the
  app port (ADR-0072, before ADR-0090/-0134): the `/actuator` deny had to be live on every public
  host before `MONITORING_SCRAPE_*` was deployed, as the compensating control for the per-request
  BCrypt cost of basic auth (residual-risk record in ADR-0072). Since ADR-0265 the prod scrape uses
  the credentials again, on the management port, and since ADR-0162 the deny is a line in the
  edge's own configuration in git rather than an NPM setting. It still returns HTTP **404** (not
  403) so it does not reveal that the Actuator endpoints exist behind the edge, and every probe
  asserting it expects 404. The `scrape_password` secret is what the three `basetool-*` scrape jobs
  send as their password, and it must equal `MONITORING_SCRAPE_PASSWORD` in the `basetool.env`
  (`monitoring/README.md` → *Rebuilding the monitoring plane on a new host*).
- Every meter carries the common tag `application=basetool-{backend,frontend,ingest}` so
  dashboards can select the module.

### REQ-OBS-006 — No PII and no unbounded labels in metrics

> **JobOrder metrics:** Order and linked Bank observations use counts, waiting age and bounded
> labels. The linked-money gauges and counter have no participant, order, account or payment
> dimensions. See the [aUEC order contract](orders-auec.md) and [optional Bank
> contract](orders-auec-bank.md).

Metric names, label keys, label values and measured values must never contain
user-identifying data (usernames, e-mails, `sub` UUIDs, IPs, tokens) or free text. Labels
must come from **bounded, enumerable sets** (status enums, task names, HTTP status classes,
cache names); per-user, per-entity-id or otherwise unbounded label values are forbidden —
both as a privacy rule (metrics have 180-day retention) and as a cardinality guard for the
Prometheus TSDB. This applies to every meter exposed on `/actuator/prometheus`, including
the future `basetool_*` business metrics (epic #936 Phase 1c). A pseudonym of a member (the
catalogue access log's HMAC of the `sub`, REQ-CATX-014) is a per-user value too and is never a
label.

**The `uri` tag is bounded by the route table, and its cap must sit above it.** Spring tags
`http.server.requests` and `http.client.requests` with the route template, never the raw path, so
the set of `uri` values is the set of routes. Micrometer still caps it
(`management.metrics.web.server.max-uri-tags` / `.client.max-uri-tags`, default **100**) and, once
the cap is reached, drops every further `uri` without a metric — one WARN from
`MaximumAllowableTagsMeterFilter`, then silence. The backend has about 450 route templates and the
frontend about 420, so the default cut both off within hours of a restart: on 2026-10-04 the
backend had reached exactly 100 by evening and the frontend's backend calls 94, and every route
first hit after that was missing from `Http5xxRateHigh`, `HttpLatencyP95High` and the dashboards.

- The backend sets the server cap and the frontend both caps to **1000** in `application.yml`; the
  ingest keeps the default (16 mappings).
- `UriTagCapacityTest` (backend, frontend) counts the dispatcher's route templates and fails when
  they plus 50 fixed tags (`UNKNOWN`, `NOT_FOUND`, `REDIRECTION`, …) reach the bound cap; the
  frontend test also holds the client cap at 1000 or more, because the frontend relays to every
  backend route.
- An outbound call never concatenates a resource id into the path: it passes a URI template and the
  value as a URI variable (`ScWikiClient.fetchOne`: `/api/items/{id}`), so the client-side `uri` tag
  is the template. The backend keeps the default client cap of 100, which its few external
  templates stay far below; a raw id in the path blows through it within one sync run.
- Every observed `RestClient` derives the client `uri` already scrubbed through
  `ScrubbedClientRequestObservationConvention` (query cut, UUID and numeric segments as `{id}`):
  the backend's builders and the ingest's relay and Keycloak clients.
  `ObservationPrivacyFilter` only runs when an observation stops, but a `RestClient` tags the
  `http.client.requests.active` long-task timer with the template when it starts, and that timer
  falls under the same cap; without the convention every page of an SC Wiki walk
  (`/api/items?page[number]=N…`) and every exchange feed cursor was a new `uri` there. The two
  copies are held identical by `ObservationPrivacyFilterMirrorParityTest`. The frontend's
  `WebClient` needs none: it starts the observation before it knows the template, so its `.active`
  timer carries `uri=none`.
- `HttpUriTagCapNear` (`apps.yml`, warning) fires when an application reports 900 distinct `uri`
  values on either meter for 15 minutes — the drift a test cannot see, such as a raw path leaking
  into the tag.

### REQ-OBS-007 — Log ingestion into the monitoring plane (per-stream rules)

When log streams are shipped to Loki (epic #936 Phase 2), each stream obeys its own recorded
rule — no blanket "everything is masked" claim:

- **backend / frontend / ingest JSON** (`app="backend"` / `"frontend"` / `"ingest"`) — the masked
  JSON file sinks, PII-masked **at the source** (REQ-OBS-003/-004); the shipper adds no further
  masking. These carry the `level` label.
- **Backend JVM timing.** The backend and its migration job use unified logging at info
  for GC summaries, CPU, workers, phases and safepoints. Each line includes UTC, JVM uptime
  in milliseconds, level and tags. Use the existing masked container streams below, with
  the same rotation and retention. Keep JVM output out of the application JSON stream.
  Correlate by time and GC ID within one JVM. Do not add per-event labels or sum a GC
  pause with the enclosing safepoint.
- **backend / frontend / ingest container stdout/stderr** (`app="backend-stdout"` /
  `"frontend-stdout"` / `"ingest-stdout"`; ADR-0095), and `app="backend-migrate-stdout"` for the
  backend's one-shot migration step, whose console is its only log (REQ-DATA-051) — the raw
  container console, shipped via
  the container-stdout source **in addition to** the JSON file above and kept under a **distinct** `app`
  label so a mixed masked-JSON / raw-stdout label never muddies the JSON stream's
  `{app="backend",level="error"}` queries. Motive: JVM/glibc native errors (`pthread_create failed` /
  `unable to create native thread`, the `hs_err` preamble) print to the container's stderr **outside
  logback**, so they land in the container log (the journal, under Podman's journald driver) but
  never in the JSON file — this stream is the only place Loki can see them. The app's own console lines *are* masked at source (the prod logback CONSOLE
  appender runs through `PiiMaskingPatternLayout`), but the truly-raw non-logback stderr is not, so
  the shipper masks these streams **in Alloy** (`loki.process.container_mask`) mirroring the
  source-side `PiiMasker` (JWT / e-mail / bearer-token keyword) as defense-in-depth. No client IPs or
  usernames by design → PII-free operational logging (like the `mon-*` streams below), global 744h
  retention, **no** REQ-OBS-010 IP-retention impact. This **reverses** the original file-only shipping
  decision for these three modules (ADR-0072); the reversal has owner sign-off (2026-07-12) and its
  rationale/cost live in ADR-0095. The `JvmNativeThreadExhaustion` Loki rule that consumes this stream
  shipped **staged** (commented) under the REQ-OBS-014 dead-alert guard until the signature was
  verified rather than assumed. **Enabled 2026-08-29**: a JVM under a cgroup pids cap on the
  digest-pinned image production then ran (`eclipse-temurin:25-jre-alpine@sha256:28db6fdf…`) writes
  `pthread_create failed (EAGAIN)` and `unable to create native thread`, both matched by the filter;
  the three `<svc>-stdout` streams were measured carrying 1k–43k lines/24h on the host; and neither
  the single `older_than = "167h"` drop stage nor any of the three masking replaces can touch a fresh
  line or either phrase. The observed lines are recorded verbatim in
  `scripts/check-loki-rule-signatures.py`, because their wording
  is JVM-version-dependent and a Temurin bump is the thing that would silently invalidate them. The
  re-check in [`monitoring/README.md`](../../monitoring/README.md) → *After a Temurin bump* was done
  on `…@sha256:3137541d…` (2026-09-22) and on `…@sha256:2ca9adf4…` (2026-09-25) and on
  `…@sha256:3c0a9084…` (Temurin 25.0.4.1+1, 2026-10-04) and on `…@sha256:a0f3b523…` (Temurin
  27.0.1.0.2+1, 2026-11-19) and on `…@sha256:51f686a5…` (Temurin 27.0.1.1+4, 2026-11-20), the digest
  `docker/app/Dockerfile` pins now;
  every further bump owes it again. A second rule consumes the same stream since 2026-09-23: **`JvmStartupCacheRejected`**
  (warning) fires on the JVM's own `Unable to use AOT cache` / `Loading static archive failed` (and
  the AppCDS equivalents), which a JVM prints when its `JAVA_TOOL_OPTIONS` layout differs from the
  one the image's startup cache was trained with — the service starts, without the cache
  (REQ-OPS-030, ADR-0209). Its lines were reproduced on the pinned digest and are asserted by
  `scripts/check-loki-rule-signatures.py`, which holds `JvmNativeThreadExhaustion` to its recorded
  lines too.
- **Keycloak file log** (`app="keycloak"`) — masked **in the shipper** (Alloy stages scrub
  `username=`, `ipAddress=`, `identity_provider_identity=` — the Discord username on broker events —
  and every e-mail address before ingestion; the error events Keycloak logs at INFO can carry
  `email=` and the brokered identity). `KeycloakErrorRateHigh` and the *Keycloak errors* panel
  select the `ERROR` severity after the timestamp and optional trace context. An event name
  or message containing “error” at another level stays out of both. The log retains those events.
  **`KeycloakBackendTruststoreUnreadable`** (warning) also reads this stream. It fires on
  the SPI's `Failed to load the backend truststore` `WARN`, written once per Keycloak start that
  cannot read `KRT_BACKEND_TRUSTSTORE_PATH`, and holds for 30 minutes after it
  (`count_over_time(…[30m]) > 0`, `for: 0m`) — the precheck then fails open (REQ-SEC-022).
  **`KeycloakAccountExistenceProbeFailing`** (warning) fires for an hour on the SPI's per-login
  `Account-existence probe could not reach the backend` `WARN`: a store that loads but does not
  trust the backend (`PKIX path building failed`), a timeout or a refused connection — each a first
  login the precheck let through unchecked. The wording is the project's own logging code, not the
  JVM's; `scripts/check-loki-rule-signatures.py` holds both rules to verbatim production lines they
  must fire on and lines they must stay silent on, so a reworded log message fails the check instead
  of silencing the alert.

**Container lines reach Loki without the journal's line end.** Podman's journald driver keeps each
line's terminating newline in `MESSAGE`, and `loki.source.journal` ships `MESSAGE` as it is. LogQL
compiles its regular expressions with RE2, whose `$` matches only at the very end of the text, so
without help a filter anchored on a line's last field — the edge's key-exchange group (REQ-OBS-012)
— matches no container line, and its panels read "No data" and its alert can never fire. The first
stage of `loki.process.container_mask` therefore cuts that one newline; a newline inside a
multi-line entry stays. `scripts/check-monitoring-configs.sh` pushes journald-shaped lines through
that pipeline in the digest-pinned Alloy image and fails unless they come out without it, and
`scripts/check-loki-rule-signatures.py` reads `$` as RE2 does, so a recorded line with the newline
would not pass for one without.

**Every shipper-side mask captures the secret and nothing else, and captures all of it.** Two
rules, because the masks broke both ways:

- Alloy's `stage.replace` does not substitute the whole match and does not expand back-references:
  it walks *every capture group* of each match and overwrites each one with the literal `replace`
  value. A keyword kept in its own group to survive the mask — `(username=)(\S+)` with `replace =
  "${1}***"` — therefore loses the keyword too and prints the template text instead. Keep the
  keyword **outside** the group (a literal prefix, or `(?:…)` where an alternation needs grouping)
  and leave exactly one group around the value.
- The group must span the **whole** value. Keycloak quotes its field values and `\S+` stops at the
  first space, so a value containing one is masked only up to the space. Match the quoted run first
  — `("[^"]*"|\S+)`.

**Both rules are gate-enforced.** `scripts/check-alloy-log-masking.py` fails the build when any
`stage.replace` in `monitoring/alloy/config.alloy` carries a `${` in its `replace` or more than one
capturing group in its `expression` (`(?:…)` and `(?i)` do not count, named groups do, and no group
at all is fine — Alloy then replaces the whole match). It runs as the `alloy-log-masking` check of
[`repo-lint.yml`](../../.github/workflows/repo-lint.yml), with its self-test first so the gate
cannot pass vacuously. It has to be a gate rather than a convention: neither broken form fails on
its own — the config is valid, `alloy fmt` accepts it, the shipper stays healthy and the stream is
not silent — so the only detector was a human reading a log export.

**The masks that must exist are gate-enforced too.** The same checker fails when the
`keycloak_mask` block lacks its `identity_provider_identity=` or e-mail stage, the `keycloak-stdout`
match lacks `identity_provider_identity=`, the `edge` match lacks the stages that cut the query
string from an nginx error line's `request:`, `upstream:` and `referrer:` fields, or the
`host_credential_mask` block lacks its `password` stage (`REQUIRED_MASKS`).
The edge access log needs no mask: its `krt_no_query` format never writes a query string or the code
of a share link (REQ-OBS-010, REQ-TRADE-089). The error log is not formattable in nginx, and every warn line it writes — an upstream
timeout, a buffered body, a rate-limit refusal — quotes the full request. The edge masks those three
fields itself before the first durable write (REQ-OBS-010, ADR-0426); the `edge` stages here are
the second line of defence and produce the same `?***`, so a line passes them unchanged.

> [!warning] Corrected 2026-09-20
> Eight of the fourteen replace stages were written the regexp-substitution way and had been since
> they were added, so every masked line read `${1}***${1}***` in place of `username="…"`,
> `ipAddress="…"`, `uname=…`, the bearer/token keyword and the GHCR account name — the field name
> destroyed along with the value, and a template placeholder written into Loki. That half
> **over**-masked and disclosed nothing.
>
> The `\S+` half did disclose. An attempted login as `Lucas Greuloch` reached Loki as
> `${1}***${1}*** Greuloch"` — the tail after the space survived both stages. The attempted
> username is whatever a person typed into the login form, so Keycloak's own username rules do not
> constrain it. Both halves are fixed; the exposure is bounded to spaced values in the two Keycloak
> streams, and no token, address or JWT pattern was ever affected (those carry no spaces).
>
> The count was corrected on 2026-09-21: this callout first read “seven of the thirteen”. The
> file holds **fourteen** `stage.replace` blocks and **eight** were broken — two in
> `keycloak_mask`, two in `ops_automation_mask`, four in `container_mask` — which is what the
> gate above reports and what the fixing commit itself changed.
- **Keycloak container stdout** (`app="keycloak-stdout"`) — Keycloak runs `--log=console,file`, so
  its console carries the same lines as the masked file log plus the JVM/container-level output that
  never enters the file at all (the ADR-0095 motive, applied to the identity provider). The
  container keep-regex is **anchored** so `keycloak-dev`, `db-keycloak` and `postgres-exporter-keycloak`
  do not match. It gets its own mapping rule and its own `loki.process` block with the `username=` /
  `ipAddress=` / `identity_provider_identity=` replaces copied byte-identically from the file mask
  (e-mail addresses are masked by the shared stage of the app stdout streams) — without them the console copy
  would re-introduce exactly the PII the file mask exists to remove. It is deliberately **not** in
  `KeycloakErrorRateHigh`'s selector, so the console copy cannot double-count the file stream's
  ERRORs. Extending the ADR-0095 stdout pattern to Keycloak is owner-approved; ADR-0095 (or an
  amendment) records it.
- **Ops-automation host logs** (`app="ops-deploy"` / `"ops-backup"` / `"ops-cleanup"` /
  `"ops-restore-drill"`) — the four systemd units' own log files under the existing
  `/var/log:/hostlog:ro` mount (`/var/log/basetool/deploy.log`, `backup.log`, `container-cleanup.log`,
  `restore-drill.log`, read by Alloy as `/hostlog/basetool/<x>.log`). Motive: the units write with `StandardOutput=append:`, which **replaces**
  journald rather than teeing to it, so `journalctl -u basetool-deploy.service` carries only systemd's own
  unit records — the script output that explains *why* a deploy rolled back was reachable over SSH
  and nowhere else, which is exactly the wrong triage path for a 03:40 alert mail. All four route
  through `loki.process.ops_automation_mask`: the three `<svc>-stdout` replaces (JWT / e-mail /
  bearer keyword) plus a fourth anchored on the deploy script's registry-login sentence, so an image
  reference that happens to contain `" as "` is untouched and the registry host stays readable.
  PII-free operational logging → global 744h retention, no REQ-OBS-010 IP-retention impact. Every
  `ops-automation.yml` alert description now carries the LogQL query for its stream, since that
  description is what reaches the operator's mailbox. **Precondition:** the shipper has no
  `CAP_DAC_OVERRIDE` in either shape — the container ran `cap_drop: [ALL]`, the host service runs as
  the unprivileged `alloy` user — so each log file must be readable through the `adm` group. The
  four `scripts/basetool-*.logrotate` snippets rotate with `copytruncate`, under which logrotate ignores
  their `create 0640 deploy adm` line: the live file is truncated in place and keeps whatever owner
  and mode it had when the unit's `append:` first created it — nothing in the repository sets it.
  A `0640 root:root` file ships silently empty. The backup, cleanup and restore-drill
  streams carry no liveness guard (REQ-OBS-014).
- **Edge access/error log, SSH/host-auth logs, and the host security logs
  (auditd `sshd_config`/`authorized_keys` tamper watches, fail2ban SSH-jail bans)** — ingested
  **including client IPs and usernames** at a **31-day retention**. This is a deliberate,
  owner-approved data-protection decision (2026-07-02) for security monitoring and abuse
  detection; it is conditioned on the privacy-policy extension (`shell/privacy.html` + DE/EN
  bundles) that ships with the Phase-2 PR, and Loki is deliberately excluded from backups so
  the backups' retention cannot silently extend those 31 days (ADR-0072). The host-auth and auditd
  tails pass `loki.process.host_credential_mask`, which masks the value of every `NAME=value`
  argument whose name holds `password`, `passwd`, `secret` or `token`: `sudo`'s `COMMAND=` and
  auditd's `EXECVE` record quote a command line verbatim, so a credential typed as an argument
  would otherwise be stored. The runbooks never put one there (REQ-OPS-012). Since ADR-0162 the native
  edge writes access lines to its container stdout and error lines, query values already masked
  inside the container (ADR-0426), to its stderr; the journal holds both as one stream
  (`app="edge"`), which reaches Loki through the container-stdout source and is deliberately
  **not** in `container_mask`'s selectors — the client IPs are the point of the stream. The NPM-era
  `npm-access` / `npm-error` file tails were removed from `config.alloy` on 2026-09-20.
- **Edge-adjacent operational container stdout** (`app="acme"`, the certificate client of
  ADR-0162) — operational lines only, **no client IPs or usernames**, so no shipper masking and not
  part of the 31-day IP-retention set. The NPM stdout stream (`app="npm"`) it replaces has had no
  producer since NPM was retired; `config.alloy` keeps the `npm` alternative in its relabel rule
  only so a resurrected rollback stack would not ship unlabelled. The *NPM errors & warnings* panel
  on dashboard `09-ssh-host-auth.json`, which queried `{app="npm"}` and read "No data" from the
  retirement on (recorded as a known gap on 2026-09-22), was re-sourced the same day as *Edge errors
  & warnings*: the edge's nginx error-log lines in `app="edge"`, anchored on the error log's own
  `YYYY/MM/DD HH:MM:SS [level]` prefix so an access-log line that merely contains "error" is not
  counted, split by severity. Verified against production Loki before the change (~1.1k `[error]`
  and ~1.2k `[warn]` lines in 24 h). **`AcmeRenewalFailing`** (warning) reads `app="acme"`: it
  counts the loop's own `acme: run/renew failed` line, written once per failed pass, and fires on
  the second in 26 hours **unless** the loop's `acme: run/renew succeeded` line falls in the same
  26 hours. It therefore fires only while every pass of that window failed, and the first pass that
  succeeds clears it at once rather than leaving it firing until the failures age out. The price is
  latency after a good pass: two failures that follow it fire once that pass leaves the window,
  about two hours after the second. `scripts/check-loki-rule-signatures.py` holds both legs to
  their verbatim lines, checks that `docker/acme/publish-loop.sh` still writes both, and keeps the
  rule silent on lego's own `ERROR` line, which would count every failed pass twice. Its filter
  once named a wording the loop no longer wrote and never fired while every renewal failed — the
  gap the signature check closes.
- **PostgreSQL container logs** — ingested with `log_error_verbosity=terse` so `DETAIL`
  lines cannot leak row data. Both instances additionally run
  `log_line_prefix='%m [%p] %q%u@%d/%a '` (2026-07-29) so **every** line is self-attributing:
  terse strips the `HINT`, and Postgres' default `%m [%p] ` prefix identifies no sender, which
  left a bare `ERROR: column "…" does not exist at character N` indistinguishable between the
  application, `postgres_exporter` and an interactive `podman exec … psql` forensics session.
  `%u` tells the backend's runtime role (REQ-DATA-051), the services' owner roles (REQ-DATA-050),
  `monitoring` and the superuser apart;
  `%a` (`application_name`) is the
  discriminator: `psql` for an ad-hoc session, `PostgreSQL JDBC Driver` for the backend's Hikari
  pool, `postgres_exporter` for the scraper. `%q` suppresses the session fields for
  non-session processes so startup/checkpointer lines stay clean. The prefix adds **no row
  data and no end-user identity** — `%u`/`%d` are service-account and database names — so the
  terse PII guarantee and REQ-OBS-004 are untouched. `PostgresFatalOrPanic` matches with plain
  LogQL line filters, not a prefix-anchored regex, so it is unaffected; a future prefix change
  must re-check that.
- **Monitoring-plane container stdout** (`app="mon-<service>"` for the containerised monitoring
  services — Prometheus, Grafana, Loki, Tempo, Alertmanager, the postgres/redis/blackbox exporters;
  #1041 item 24) — shipped so a misbehaving monitoring component (Grafana and Tempo have OOM-looped
  in prod) leaves evidence in Loki rather than only in the host's local logs. On the Podman host
  `alloy` and `node-exporter` are **host services**, not containers, so the `mon-alloy` /
  `mon-node-exporter` alternatives in the relabel rule match nothing there; their own output stays in
  the journal under their system units (`journalctl -u alloy.service`). Two
  streams carry PII and are masked **in the shipper**: `mon-grafana` (Keycloak-OIDC admin logins
  log `uname=` + e-mail) and `mon-alertmanager` (SMTP-failure lines carry the recipient e-mail),
  both scrubbed by Alloy `stage.replace` (gated by a `stage.match` on the app label) mirroring the
  Keycloak mask. The streams inherit the global 744h retention — no REQ-OBS-010 IP-retention impact
  once masked.
- **Container stdout comes from the journal (2026-09-20).** Under rootless Podman every container
  unit logs through the journald driver (`LogDriver=journald` in the generated units), and Alloy reads
  it with `loki.source.journal` from the **persistent** journal at `/var/log/journal`, keyed on
  `__journal_container_name` — the same value the compose-service label carried under Docker, so
  every `app=` mapping and every query over it survived the switch. Two host preconditions, both
  provisioned by `ansible/roles/basetool_host/tasks/27-observability.yml` and both silent when
  missing: the journal must be persistent (`Storage=persistent`; a RAM-only journal under
  `/run/log/journal` left Loki without a single container stream on cutover day), and the `alloy`
  user must be in `systemd-journal`. `max_age = "12h"` bounds the backlog Alloy re-reads on restart.
- **Idle-container stale-line drop guard (2026-07-19).** Every container-stdout stream (the
  `<svc>-stdout`, `keycloak-stdout`, `mon-<service>`, `edge`, `acme`, `postgres-*` streams above)
  flows through `loki.process.container_mask`, whose first stage drops any entry older than **167h**
  (`stage.drop older_than`, a 1 h guard below Loki's `reject_old_samples_max_age` of 168h). A near-idle
  container keeps its last stdout line at the tail, and `loki.source.docker` re-delivered that same line
  on every tailer reconnect (`could not transfer logs: unexpected EOF`); while it is younger than the
  reject window Loki silently dedupes the repeat, but once it ages past 168h every re-delivery is
  400-rejected (`entry has timestamp too old`) and counted as a dropped entry, firing `LokiWriteFailing`
  continuously (the 2026-07-18 `redis-exporter` incident — line frozen at `2026-07-11T20:05:39Z`,
  rejected from exactly +168h onward, with the two `postgres-*` exporters and `mon-alertmanager` queued
  to hit the same wall days later). Dropping such week-old operational stdout at the source is lossless
  (Loki would reject it regardless) and generic across every current and future idle container. The
  Docker tailer that caused it is gone, but the guard stays: the journal source replays a backlog on
  every Alloy restart, so the drop bounds what is *sent* just as `max_age` bounds what is *read*. The
  file streams (host-auth, auditd, fail2ban, the app JSON and ops logs) do **not** pass through this
  processor and stamp their timestamp at read time = now, so their deliberate retention is
  unaffected.
- Loki labels stay low-cardinality (`app`, `level`, bounded `host`); log lines are never
  turned into per-user labels. The `level` label is carried by the three JSON app streams
  (`backend` / `frontend` / `ingest`), all tailed from their `logs/<app>.json` file sinks through the
  shared `app_json` stage, and holds Logback's **uppercase** level string (`ERROR`, `WARN`, `INFO`, …)
  verbatim. Loki `=` matchers are case-sensitive, so any dashboard/alert selecting by level must use a
  case-insensitive matcher (`{level=~"(?i)error"}`), never `{level="error"}`.
- A logs panel must load even when its time range holds stack traces and batch SQL of up to
  `max_line_size`. Loki's query frontend receives each querier result over its own gRPC server, so
  `grpc_server_max_recv_msg_size` / `grpc_server_max_send_msg_size` in `loki-config.yml` are raised
  to 64 MiB; the 4 MiB default turns a 1000-line pull of such lines into a 60 s `504` and an empty
  "App errors & warnings" panel.

### REQ-OBS-008 — Monitoring plane: admin-only access, mutual TLS on every hop

- **Admin-only UIs:** Grafana is the **only** monitoring UI, published via the native edge
  (ADR-0162, `docker/edge/conf.d/40-grafana.conf.template`) and authenticated through Keycloak OIDC
  restricted to the client role `grafana-admin` of the `grafana` client (`ROLES_AND_PERMISSIONS.md`):
  the client's `client roles` mapper puts it into the ID token and userinfo as `grafana_roles`, and
  `GF_AUTH_GENERIC_OAUTH_ROLE_ATTRIBUTE_PATH` maps it to Grafana's server admin under
  `ROLE_ATTRIBUTE_STRICT`. Keycloak is Grafana's **only** sign-in: the username/password form
  (`GF_AUTH_DISABLE_LOGIN_FORM`) and HTTP basic auth (`GF_AUTH_BASIC_ENABLED`) are off, and
  `GF_AUTH_GENERIC_OAUTH_AUTO_LOGIN` sends `/login` straight to Keycloak; service accounts keep
  their bearer tokens. Before that sign-in Grafana discloses nothing (ADR-0424): its own metric
  endpoint is off (`GF_METRICS_ENABLED=false`; no job scrapes it), `/api/health` omits version and
  commit (`GF_AUTH_ANONYMOUS_HIDE_VERSION=true`), and the edge answers `/metrics`, `/api/health`
  and `/swagger` with `404` (`40-grafana.conf.template`, asserted by REQ-OBS-012's deny probes).
  The container health check reads `/api/health` on `localhost` and is unaffected. The provisioner
  creates the role; it is assigned by hand to the few
  Grafana admins and is independent of the Basetool's own roles. No other monitoring component
  (Prometheus, Alertmanager, Loki, Tempo, exporters) has a public route. Inside the host, two ports
  are published on **loopback only** so the host-native Alloy can reach them (`loki` on
  `127.0.0.1:3100`, `tempo`'s OTLP receiver on `127.0.0.1:4327`, `PODMAN_LOOPBACK_PUBLISH` in
  `generate-quadlet.py`); the host services `node_exporter` (`:9100`), `alloy` (`:12345`) and
  `prometheus-podman-exporter` (`:9882`) bind all interfaces and are kept off the network by the
  default-deny host firewall (`ansible/roles/basetool_host/tasks/65-firewall.yml`). Everything else
  is reachable only inside the isolated monitoring container networks.
- **Redis exporters:** `redis-session-exporter` and `redis-shared-exporter` use the same
  redis_exporter release and multi-platform digest in Compose and their generated units.
- **Transport:** every hop of the monitoring plane is mutual TLS 1.3 against the internal CA
  (REQ-SEC-093, ADR-0439) — Prometheus→apps, →`keycloak:9000`, →exporters, →Alertmanager, →Loki,
  →Tempo and its own self-scrape; Grafana→datasources; Alloy→Loki/Tempo over the loopback
  publishes; the apps' OTLP span push to `https://alloy:4318` and Keycloak's to `alloy:4317`; the
  backup's snapshot call and `promtool query` on the host. Each process presents its own leaf from
  `/etc/basetool/secrets/tls`, mounted at `/etc/tls`, and verifies the server's name against
  `ca.crt`; each server requires a client leaf of the CA. Prometheus, Alertmanager and the
  exporter-toolkit exporters admit only the services their `client_allowed_sans` lists (Prometheus:
  `prometheus`, `grafana`, `tempo`; Alertmanager: `prometheus`, `loki`, `alertmanager`; the scraped
  exporters: `prometheus`); Loki, Tempo, Alloy and redis_exporter check the CA alone, and the
  network segmentation below narrows who reaches them. No listener of the plane answers plain HTTP
  or TLS below 1.3. Hops speak HTTP/2 where the server offers it; Loki and redis_exporter answer in
  HTTP/1.1 (ADR-0439). This replaces the cleartext carve-out of ADR-0072.
- **The edge→Grafana hop is verified like every other upstream.** The edge speaks TLS 1.3 to
  Grafana's loopback port, verifies Grafana's leaf against the internal CA and checks the name
  `grafana` (`include/upstream-grafana.conf`). Grafana has no option to require a client certificate,
  so this hop alone authenticates only the server; Grafana's OAuth login stays the access control
  (ADR-0439, Exceptions).
- Every process holds only its own leaf's key (REQ-SEC-070, REQ-SEC-093); Grafana's leaf comes
  from the same mint as every other.
- **Internal-cert expiry is monitored — what is served, by probe; what is not, by file.** Together
  these two mechanisms cover **every** certificate in the deployment, and the split between them is
  the point: a probe can only see a certificate something is *serving*.

  **What is served.** The leaves the backend, frontend, ingest, Keycloak (`https://keycloak:18443`)
  and Grafana serve are probed from inside the monitoring plane by the blackbox `https_internal`
  module, which verifies each against the internal CA, checks the service's name, requires HTTP/2
  and presents the blackbox exporter's own leaf.
  Their expiry gauge feeds the unfiltered `CertificateExpiringSoon` alert so an internal-cert expiry
  — which would otherwise break all three app scrapes, the frontend→backend WebClient and the
  edge→Grafana re-encryption at once — is caught ~14 days ahead instead of only by a same-day
  `TargetDown`. These probe jobs stay outside `BlackboxProbeFailed`'s liveness include-list (a down
  app is already paged by `TargetDown`), so they add no double-paging. Enforced by
  `monitoring/blackbox/blackbox.yml`, `monitoring/prometheus/prometheus.yml`
  (`blackbox-internal-tls*` jobs) and the blackbox CA mount in `docker-compose.monitoring.yml`
  (carried into the generated `quadlet/systemd/blackbox-exporter.container`).

  **What is not served** — added 2026-09-20, and this paragraph **corrects** the sentence above it,
  which read as full coverage and was not. The internal CA itself,
  `/etc/basetool/secrets/tls/ca.crt`, is the trust anchor for every internal connection, the edge's
  upstreams **and** the `https_internal` probe module included. Nothing listens on it, so nothing probed
  it, so nothing watched it — measured on the testing host 2026-09-20, it was the only certificate
  in the monitoring plane with no coverage of any kind. The day it expires, every verified upstream
  fails at once *and* the probes that would otherwise have warned about the leaves fail with it: the
  most expensive expiry in the deployment was the one nothing could warn about. A file that is
  present for a service that is currently down has the same shape.

  The gap is closed from the host, not by another probe. `scripts/cert-expiry-metrics.py` runs under
  `basetool-cert-expiry.timer` (daily, `OnBootSec=5min`, `Persistent=true`) and writes
  `basetool_certificate_expiry_timestamp_seconds{path,subject,issuer,self_signed}`,
  `basetool_certificate_not_before_timestamp_seconds`, `basetool_certificate_files` and
  `basetool_certificate_metrics_timestamp_seconds` into node_exporter's textfile directory. It reads
  **public certificate files only** — never a `*.key`, and never the PKCS#12 keystore, which would
  need a password the collector must not hold and whose leaf four services serve anyway.
  It reads `/etc/basetool/secrets/tls`, so every PEM leaf a process presents is covered by file as
  well, served or not. Cardinality is the contents of that one directory, per REQ-OBS-006/-011.

  Three alerts read it, in `alerts/infrastructure.yml` and pinned by
  `tests/certificate_file_expiry_test.yml`:

  | alert | threshold | why that number |
  | --- | --- | --- |
  | `CertificateFileExpiringSoon` | `self_signed="false"`, <14 days | matches the probe-based rule: replacing a CA-issued leaf is a file and a restart. |
  | `SelfSignedCertificateExpiring` | `self_signed="true"`, <90 days | the CA exists only during a mint (ADR-0439), so replacing it means re-minting every leaf and restarting every holder with both anchors trusted first. That is staged work, not a fortnight's. |
  | `CertificateMetricsStale` | >36h, **or** absent while node_exporter has been up 36h | a stopped collector leaves an expiry value that is still there, still in the future and increasingly a lie; a collector that was never installed emits nothing at all, and `time() - <nothing>` is not an alert. |

  Delivered by `ansible/roles/basetool_host/tasks/27-observability.yml`, which also takes the first
  reading immediately rather than leaving it to the next 03:40.

### REQ-OBS-009 — Distributed tracing (OTLP via the monitoring plane only)

All three modules ship OpenTelemetry tracing (Boot's OpenTelemetry starter, Micrometer
Tracing on the OTel SDK) behind a hard master gate:

- **Inert by default:** `MONITORING_TRACING_ENABLED` (default `false`) drives BOTH Boot 4
  gates — `management.opentelemetry.enabled` (no SDK tracer provider, no span processor) and
  `management.tracing.export.otlp.enabled` (the OTLP exporter bean is not even instantiated).
  Disabled therefore means: no span is ever recorded to or exported anywhere, no OTLP
  connection attempts, no exporter errors — dev/test/e2e and a prod host without the
  monitoring stack are unaffected. (With no span processor the OpenTelemetry SDK hands out
  no-op tracers, so no span context is minted: outbound calls carry no `traceparent`, the MDC's
  trace and span ids stay empty, and the `correlationId` is the only correlation key.) Boot 4 note, verified against the 4.1.0 module bytecode: these two
  flags are the ones the auto-configuration actually honours; the legacy
  `management.tracing.enabled` is consumed by nothing, and an endpoint-only gate is likewise
  not possible — with the starter on the classpath, tracing would otherwise be active by
  default.
- **Export path:** spans go via OTLP/HTTP (`MONITORING_OTLP_ENDPOINT`,
  `https://alloy:4318/v1/traces` in the Compose files and the `env.d` templates; Keycloak uses
  OTLP/gRPC on `alloy:4317`) to Alloy, which forwards them to Tempo — apps never reach the trace
  store directly. Both legs are mutual TLS 1.3: the apps present their own leaf through the
  `monitoring-client` SSL bundle (`management.opentelemetry.tracing.export.otlp.ssl.bundle` in each
  `application-prod.yml`), Keycloak through the named Quarkus TLS configuration in
  `docker/keycloak/quarkus.properties` (REQ-SEC-093). That bundle carries **no `options`**: Boot's
  OTLP exporter takes only its key and trust and refuses to start on a bundle that specifies
  options. `tls-support`'s `OtlpExportTlsConfiguration` restricts the exporter to TLS 1.3 instead,
  and Alloy's receiver requires TLS 1.3 on its side (`min_version = "1.3"`). `ProdOtlpExportTest`
  in each module starts the export with the shipped `prod` profile and
  `MONITORING_TRACING_ENABLED=true` and sends a span to a mutual-TLS 1.3 collector, so a bundle the
  exporter refuses fails the build; `OtlpExportTlsConfigurationTest` proves that a collector
  offering TLS 1.2 alone receives nothing. On the Podman host Alloy is a host
  service, so the name `alloy` resolves through `AddHost=alloy:host-gateway` on the backend,
  frontend, ingest and keycloak units (`PODMAN_HOST_ALIASES` in `generate-quadlet.py`), and Alloy
  forwards to Tempo's loopback publish (`BASETOOL_ALLOY_TEMPO_ENDPOINT=127.0.0.1:4327`, REQ-OBS-019). Sampling probability comes
  from `MONITORING_TRACING_SAMPLING_PROBABILITY`, which **stays at `1.0`** — the Phase-3 review
  it was flagged for happened on 2026-08-29 (#1705) and found nothing to buy. The deciding
  number is CPU, not memory: tempo's **entire** container CPU over seven days is 0.0181 cores,
  1.81 % of one core, which bounds whatever share of it is GC. Reducing sampling would trade
  trace fidelity for a cost that is not being paid. The variable is **one setting for all three
  modules** (the `backend`, `frontend` and `ingest` services in `docker-compose.yml` all read it,
  and so do the generated `env.d` templates), so per-module sampling is a design change and not a
  configuration one. *(Narrowed 2026-09-13: that bound covers tempo's cost, not the span
  construction and export cost the instrumented applications pay, which has not been measured.)*
- **No user-identifying span data:** span names and the low-cardinality `uri` attribute use
  templated routes (`/api/v1/locations/{id}`). Each module's `ObservationPrivacyFilter`
  scrubs every URL-carrying observation key-value before it becomes a metric tag or span
  attribute: query strings (user search text!) are always cut, and UUID/numeric path segments
  are collapsed to `{id}` on both the metric-facing `uri` tag (cardinality guard for
  hand-assembled client URIs) and the `http.url` span attribute, because a raw path can name an
  account (`/admin/members/{id}`). The code of a share link becomes `{code}` (REQ-TRADE-089).
  Attributes must never carry usernames, e-mails, `sub`
  UUIDs, entity ids, IPs or tokens (mirror of REQ-OBS-006); the privacy policy's tracing
  paragraph states exactly this (`ObservationPrivacy`, `TechnicalContractsTest`,
  `ObservationPrivacyFilterTest` in each module).
- **Logs↔traces:** while a span is active, `traceId`/`spanId` join the MDC and are emitted
  by the prod JSON appenders as first-class fields for Grafana's derived-field links. The
  correlation-id system (REQ-OBS-001/-002) is untouched — `traceId` is an additional field,
  not a replacement.
- The trace service identity is pinned to the module's `application` metric tag
  (`basetool-{backend,frontend,ingest}`); every hand-built client is explicitly wired to the
  observation registry — the frontend's `WebClient`s, and the backend's and the ingest's
  `RestClient`s (ADR-0204), because neither of those two modules ships Boot's
  `spring-boot-restclient` whose customizer would otherwise do it. All of them record Spring's
  `http.client.requests` with the default key values (`method`, `uri`, `status`, `outcome`,
  `exception`, `client.name`), so `http_client_requests_seconds{client_name=…}` looks the same
  whichever client type produced it; `RestClientConfigTest`, `UexClientTest` and `KeycloakServiceTest`
  assert the name and the tags. The backend's Keycloak Admin API client is observed too since
  2026-09-22 (BE-MOD-02) — it used to be built per call from a bare `RestClient.builder()` and
  recorded nothing.
  The frontend's SSE relay client is deliberately not observed (a ~30-minute stream would
  hold one span open for its whole lifetime). The **server side** of that same stream is
  excluded symmetrically: each module's `NotificationStreamObservationPredicate` drops the
  `http.server.requests` observation for its notification SSE endpoint
  (`/api/v1/notifications/stream` on the backend, `/notifications/stream` on the frontend).
  Spring MVC books an async request's whole lifetime into `http.server.requests` on completion,
  so without this every closed stream recorded an ~1800s latency sample that fell in the
  histogram's `+Inf` bucket (capped at the 10s `maximum-expected-value`) and — once stream
  turnover exceeded ~5% of requests in a scrape window — pinned the aggregate
  `histogram_quantile(0.95, …)` to the top bucket, firing `HttpLatencyP95High` on both modules
  with no real user-facing slowness. Skipping the observation keeps the SSE lifetime out of the
  latency metric and its p95 alert / dashboard panels; stream health stays visible through the
  dedicated `basetool_sse_connections`, `basetool_sse_send_failures_total` and
  `basetool_notification_relay_connections` meters.
- Trace retention is short (14 days, Tempo, Phase 2) and access is admin-only via Grafana
  (REQ-OBS-008).
- **Traces are consumed** (#1041 item 22): the `14-tracing.json` dashboard runs RED/latency panels
  (request rate / p95 / 5xx **by route**) off the server-side `http_server_requests` histograms on the
  **Prometheus** datasource — the same series that back the latency / 5xx alerts, so panels and alerts
  stay consistent and no new Prometheus series are added (ADR-0076 amendment 2026-07-10; the panels
  were originally TraceQL-metrics, but those require the metrics-generator `local-blocks` processor,
  which is not enabled — only `service-graphs` is). Trace data itself is queried by the TraceQL search
  tables (`{ duration > 1s }`, `{ status = error }`) **directly against the Tempo datasource**. Tempo
  pipeline health is alerted in `meta.yml`:
  `TempoSpansRefused` (`tempo_receiver_refused_spans`), `TempoReceiverSilent` and
  `AlloyOtlpReceiverSilent` (both: rate 0 for 1h **or the counter absent**, gated on
  `max(basetool_tracing_enabled) == 1`) and `TempoWritePathFailing` (live-store completion/flush
  failures) —
  metric names verified against a live Tempo 3.0.2 scrape, since the app's own throttled
  export-failure log (<= 1/min, see REQ-OBS-013) is not a usable outage detector.

  > [!important] The two silence rules are gated on a metric, not on a proxy — corrected 2026-09-20
  > `TempoReceiverSilent` used to require `sum(tempo_receiver_accepted_spans) > 0`, reading a
  > non-zero counter as "tracing is switched on" so the rule could not false-alarm on a host that
  > never meant to trace. That proxy is equally true of a pipeline that has **never worked**, and it
  > made the rule structurally incapable of firing on one — while being the only rule watching the
  > trace path at all. Measured on the Podman testing host: the app containers could not resolve
  > `alloy`, every span was dropped inside each app's own OTLP exporter (which logs nothing), and
  > both span counters were **absent** rather than zero. Production runs
  > `MONITORING_TRACING_ENABLED=true`, so it would have shipped in that state.
  >
  > The gate is now `basetool_tracing_enabled`, published by each app module from
  > `management.opentelemetry.enabled` — the flag Boot's OTel auto-configuration actually honours.
  > It reports **0 rather than disappearing** when tracing is off, which is the one way it differs
  > from `basetool_scheduled_job_enabled`: absence then means "this module is not being scraped",
  > and a rule that has to read "tracing is on" positively needs that difference.
  >
  > There are two rules because the two ends fail differently and the split is the triage:
  > `AlloyOtlpReceiverSilent` firing means the spans never reached the collector (the app-side
  > name-resolution failure); `TempoReceiverSilent` alone means the collector has them and the
  > forward to the trace store is broken.

  An ungraceful container stop is a distinct trigger of this write-path failure
  mode: the two dskit stores (`loki`, `tempo`) both set `stop_grace_period: 45s` in the compose
  source, which the generator carries into their units as `StopTimeout=45` (podman's own wait
  before the `SIGKILL`) plus `TimeoutStopSec=60` (systemd's wait for podman), so a routine restart
  cannot `SIGKILL` them mid-drain (dskit `server.graceful_shutdown_timeout` 30s) and truncate the
  write-ahead log (ADR-0072 amendment 2026-07-12). `TimeoutStopSec` alone does not protect them:
  without `StopTimeout`, Quadlet's `ExecStop` (`podman rm -f`) kills the container after podman's
  default 10 s. The service-graph (node graph) is lit by the metrics-generator's `service-graphs`
  processor → Prometheus `remote_write` (#1041 item 22a, ADR-0076 amendment): it authenticates as the
  shared `grafana` web-auth user (Tempo runs `-config.expand-env`), Prometheus adds
  `--web.enable-remote-write-receiver`, cardinality is capped by `max_active_series`, and
  `TempoGeneratorRemoteWriteFailing` / `TempoGeneratorSeriesLimited` alert on a credential or
  stale-loaded-config drift (a `prometheus-web.yml` change not picked up until Prometheus/Tempo are
  restarted) or a cardinality-cap hit. Span-metrics remote-write stays a non-goal.

### REQ-OBS-010 — Edge / host-auth log streams: 31-day IP retention + privacy-policy linkage

The monitoring plane ingests four log streams **including client IPs / usernames** at a
**31-day retention** — a deliberate, owner-approved data-protection trade-off (2026-07-02, epic
[#936](https://github.com/krt-profit/basetool/issues/936), ADR-0072) for security monitoring and
abuse detection:

- **Edge access/error log** (`app="edge"`) — the native edge's container output since ADR-0162:
  the access log on stdout, the error log on stderr, which the journal and Loki hold as one stream
  for all public vhosts, client IPs included (edge 4xx/5xx rates, scan/probe detection; per-vhost
  questions are answered from the line's own host field, since NPM's per-proxy-host files are gone).
  Until 2026-09-20 this was the NPM access-log file tail. The access log uses the `krt_no_query`
  format (`docker/edge/nginx.conf`): the combined layout with the query string and fragment cut
  from the request target and the referrer, plus `$upstream_cache_status` (`-` outside the public
  catalogue's page cache, REQ-OBS-027) and `$host` at the end, so a search term — the admin
  person search sends a name as `?q=` — never reaches the log. `scripts/check-edge-nginx.sh` fails
  when an `access_log` uses another format or the format names `$request`, `$request_uri`, `$args`,
  `$query_string` or `$http_referer`. The last field is the negotiated key-exchange group
  (`$ssl_curve`: `X25519MLKEM768`, `X25519`, `prime256v1`, or `-` without TLS). It names no
  person and feeds the post-quantum share and alert of REQ-OBS-012, which anchor on it, so it stays
  last; `check-edge-nginx.sh` asserts on a running edge that an HTTP/2 and an HTTP/3 line end with
  the group the client forced and a plain-HTTP line with `-`. Because both logs share the stream,
  the *Edge* dashboard's error-line rate counts the error log alone, by the
  `YYYY/MM/DD hh:mm:ss [level] pid#tid:` prefix nginx starts each of its lines with.

  **The error log is redacted inside the container, before its first durable write** (ADR-0426).
  nginx writes an error line for every refused body, rate-limit refusal, buffered body and upstream
  failure, and quotes the request line, the upstream URL and the referrer in it — queries included:
  person searches, handoff ids, the OIDC `code` and `state`, the logout's `id_token_hint`. Podman's
  journald driver keeps the container's stderr for 31 days and rsyslog copies it, so a mask at the
  shipper alone is too late. `render-and-run.sh` therefore starts nginx (`error_log stderr warn`,
  nginx stays PID 1) with its stderr on a FIFO that `error-log-filter.sh` reads through
  `redact-error-log.awk` onto the container's stderr: the `request:`, `upstream:` and `referrer:`
  fields keep their path and `?`, the rest of the query becomes `***` — the shape the Alloy `edge`
  stages produce, which stay as the second line of defence, so dashboards and alerts read the same
  lines. A filter that exits is restarted after a second and says so on stderr; with no filter at
  all nginx keeps serving (a write without a reader fails with `EPIPE`) and `healthcheck.sh` turns
  the container unhealthy (`ContainerUnhealthy`). The configuration is tested with the container's
  own stderr before nginx starts, so a start that fails on it says why. `check-edge-nginx.sh` holds
  the filter to recorded line shapes and asserts on a running edge that a refused request's error
  line reaches stderr with its query and referrer masked, that a killed filter is restarted, that a
  reload keeps the error log on the filter, and that a missing filter turns the healthcheck red.
- **SSH / host-auth logs** (`app="host-auth"`) — Debian's `/var/log/auth.log` or, on the RHEL
  family, `/var/log/secure`; `config.alloy` tails both names under `/hostlog`, and on a given host
  exactly one exists (REQ-OBS-019): failed-auth spikes, invalid users, sudo failures, successful
  root logins, and a successful password/keyboard-interactive login on a key-only host. A key-only
  sshd logs a rejected key as `Connection closed by` / `Disconnected from authenticating user …
  [preauth]` rather than `Failed publickey`, so the failed-auth match and the *Failed SSH auth*
  panel count that shape; the sudo match accepts `sudo[<pid>]:` as well as `sudo:`. The unsplit
  count panels of the *SSH / host auth* dashboard end in `or vector(0)`, so a quiet host reads 0
  instead of "No data"; *Accepted logins* is split by account and method and shows 0 when
  nobody logged in.
- **Host auditd log** — `/var/log/audit/audit.log`: file-integrity watch events on `sshd_config`(.d)
  and the `authorized_keys` directories of root and the admin account (the acting `auid` + path;
  catches a smuggled key or a security downgrade). The role installs the watches as
  `/etc/audit/rules.d/50-basetool-ssh.rules` (REQ-OPS-052). Ingested unmasked so the acting user
  stays attributable. `AuditdSshTamper` must match
  **`type=SYSCALL` only**: auditd stamps each rule's `key=` onto its own `add_rule` / `remove_rule`
  `CONFIG_CHANGE` records as well, so an unscoped `key=` match turns every auditd restart — the
  nightly unattended `libc6` upgrade restarts it — into a tamper page with no file actually touched
  (2026-07-28 fix). Both watches are directory-wide (`-w /root/.ssh/`, `-w /etc/ssh/sshd_config.d/`),
  so a benign `known_hosts` append by an outbound `ssh` is a genuine, attributable hit and stays in
  scope on purpose.
- **Host fail2ban log** — `/var/log/fail2ban.log`: ban/unban events of the `sshd` and `recidive`
  jails, each line naming its jail in brackets and carrying the offending client IP — the
  active-blocking complement to the `SshFailedAuthSpike` detection. `recidive` reads this same
  file, so its `Found` lines are earlier bans, not new login failures. The
  *SSH / host auth* dashboard reads it: detected failures, bans and unbans over time, the bans
  and detected failures in the selected range, the ten most frequent offending addresses, and
  the ban/unban lines themselves.

An NPM admin-UI login stream was originally planned as a fifth stream and **descoped**
(nginx-proxy-manager never logged admin logins to stdout). The question has since disappeared with
NPM itself: the native edge (ADR-0162) has no admin UI, and its configuration is in git.

Binding conditions on this retention:

- **31 days, then automatic deletion**, enforced by the Loki compactor (`retention_period: 744h`);
  Loki is **deliberately excluded from backups** so the backups' retention cannot silently extend the
  31 days (ADR-0072).
- **The host journal is held to the same 31 days** (since 2026-09-22). Under Podman every container
  logs with `LogDriver=journald`, so the edge's access log — every client address — sits in the host's
  persistent journal before Alloy ships it, and journald had no time bound on it at all, only its
  size cap. The bootstrap role sets `MaxRetentionSec=31d` and an explicit `SystemMaxUse=4G`
  (`tasks/27-observability.yml`); a size cap that binds first deletes sooner, which stays inside the
  approved retention.
- **No query value of an edge line reaches any copy** (ADR-0426). The access log never writes one,
  and the error log is masked inside the container before it reaches stderr, so the journal,
  `/var/log/messages` and Loki hold only `?***`; client addresses are retained as approved above.
- **Every host-side file copy is held inside the 31 days as well** (since 2026-11-22). rsyslog's
  `imjournal` copies the whole journal into `/var/log/messages` — the edge's access log with
  every client address among it — and writes `/var/log/secure`,
  `cron` and `maillog`; `fail2ban.log` inherits the same defaults. The role sets the global
  `/etc/logrotate.conf` defaults to `weekly` with `rotate 3`
  (`basetool_host_logrotate_weekly_generations`), so the current week plus three rotated ones hold
  at most 28 days; before, the RHEL default of four generations kept five weeks. The applications'
  file logs under `/var/log/basetool/<app>` keep at most 30 rolled days on every appender, the error
  logs included (`maxHistory`, **Enforced by:** `LogFileRetentionTest`). Keycloak's file log is
  size-rotated by Quarkus (six files of 10 MB), which at today's volume reaches back two days.
  SSH answers only over the tailnet (the public address does not answer on port 22), so `btmp`,
  `wtmp` and the audit log hold administrator logins only and are outside this condition; if SSH is
  ever opened to the internet, they come under it.
- **Admin-only access** — these streams are readable only through Grafana behind Keycloak OIDC
  restricted to the client role `grafana-admin` (REQ-OBS-008).
- **Privacy-policy linkage (mandatory):** the decision is conditioned on the privacy policy covering
  the temporary IP storage. `frontend/src/main/resources/templates/shell/privacy.html` §3.8 plus the
  `privacy.h2_3_8` / `privacy.p_3_8_1` / `privacy.p_3_8_2` keys in the DE/EN bundles document the
  streams, the 31-day retention, the purpose (security monitoring / abuse detection) and the
  admin-only access. A change that widens these streams or their retention must update the privacy
  policy in the same PR.
- Keycloak's own file log is masked in the shipper (`username=` / `ipAddress=`, REQ-OBS-007); the
  IP-bearing streams above are the app/edge/host layers, not the Keycloak file log.

The metrics/dashboards derived from these streams carry **no** per-user labels (REQ-OBS-006) — only
aggregated counts and bounded `app`/`host` labels.

### REQ-OBS-011 — Business metrics (`basetool_*`)

> **Linked order money:** The operations dashboard shows waiting count and age, clarification,
> contradictions and technical failures. The contradiction alert fires after 15 minutes of a
> positive contradiction count. Routine approval waiting contributes to the waiting gauges.
> See the [optional Bank contract](orders-auec-bank.md).

> **Status: shipped** (ADR-0297, ADR-0298, ADR-0299, ADR-0301, ADR-0302, ADR-0374, map #2800) for
> the signals of the amendments at the end of this requirement.

The three modules expose custom `basetool_*` business metrics on existing choke points so
operations can alarm on regressions, security signals and work-queue backlog without scraping
logs. All of them obey REQ-OBS-006: **only bounded, enumerable labels** (application enums, a
fixed local literal set) — never a username, `sub`, IP, id, path, URI or amount — and bank
figures are exposed as **counts only**, never balances or transaction amounts.

**Mechanics.** Meter names live in constants holders, the single source of truth for names, tag
keys and the non-enum label values. In the backend `platform.api.MetricNames` holds the names and
tag values several modules share or the platform owns; every other name sits in the owning module's
`<Module>MetricNames` in its `api` package (`BankMetricNames`, `ExchangeMetricNames`, …). A module
with no published API keeps its holder in `internal` (`NavigationMetricNames`). The frontend (package `metrics`) and the ingest
(`observability`) each have their own `MetricNames`. Scheduled-job health flows through the
shared `platform.api.TaskMetrics` wrapper; queue depth is sampled by the `app.internal.BusinessMetricsCollector`, which runs the `platform.api.BusinessGaugeSource` each owning module publishes (`IdentityBusinessGauges`, `DeletionRequestBusinessGauges`, `BankBusinessGauges`, `JobOrderBusinessGauges`, `OperationBusinessGauges`, `RefineryBusinessGauges`, `P4kImportBusinessGauges`, `MaterialExchangeBusinessGauges`, `SupplyBusinessGauges`, `ExchangeJobOrderBusinessGauges`, `ReputationBusinessGauges`, `StarmapBusinessGauges`),
on a fixed timer (`app.monitoring.business-metrics.interval-ms`, default 60 s, one read-only
transaction per pass) rather than per-scrape.

#### The `basetool_*` names no JVM module emits

[`scripts/ci_metrics.py`](../../scripts/ci_metrics.py) publishes `basetool_ci_policy_available`,
`basetool_ci_policy_observed_timestamp_seconds` and `basetool_ci_policy_drift` every 30 minutes
through the textfile collector (REQ-OBS-031).

`basetool_container_*` and `basetool_container_metrics_*` are written by
[`scripts/cgroup-container-metrics.py`](../../scripts/cgroup-container-metrics.py) into
node_exporter's textfile directory (`/var/lib/basetool/textfile/containers.prom`), every 30 s
under `basetool-container-metrics.timer`. They are registered here because the naming rule is
repository-wide, not module-wide: anything called `basetool_*` obeys REQ-OBS-006, whoever produces
it. Added 2026-09-18; the collector shipped without them being written down, which made the
vocabulary look complete while its series sat outside it.

They exist because the Podman migration deleted cAdvisor — its rootless-Podman support is closed
upstream as *not planned*, and the scrape job was removed from `prometheus.yml` on 2026-09-20 — and
`prometheus-podman-exporter` is a **subset** of what cAdvisor published (ADR-0163). The collector
supplies the remainder by reading the cgroup v2 tree (the service user's
`user@<uid>.service/app.slice/<name>.service` cgroups), which needs no daemon, no socket and no
privilege beyond reading `/sys/fs/cgroup`. Every value is read from the unit's
`libpod-payload-<id>` child, because Quadlet runs containers with `--cgroups=split` and podman
writes `memory.max`, `pids.max` and `cpu.max` there and never onto the unit — until 2026-09-22 the
collector read the unit and reported every container as unlimited, so `ContainerMemoryHigh`,
`ContainerPidsHigh` and `ContainerCpuThrottledHigh` had no working denominator. Podman's transient
healthcheck units (`<64-hex id>-<hex>.service`) sit in the same slice and are skipped. The exporter supplies what the cgroup tree cannot:
container start time and network counters.

| series | type | source file | replaces |
|---|---|---|---|
| `basetool_container_cpu_usage_seconds_total` | counter | `cpu.stat` `usage_usec` | `container_cpu_usage_seconds_total` |
| `basetool_container_cpu_periods_total` | counter | `cpu.stat` `nr_periods` | `container_cpu_cfs_periods_total` |
| `basetool_container_cpu_throttled_periods_total` | counter | `cpu.stat` `nr_throttled` | `container_cpu_cfs_throttled_periods_total` |
| `basetool_container_cpu_throttled_seconds_total` | counter | `cpu.stat` `throttled_usec` | `container_cpu_cfs_throttled_seconds_total` |
| `basetool_container_oom_kills_total` | counter | `memory.events` `oom_kill` | `container_oom_events_total` |
| `basetool_container_memory_anon_bytes` | gauge | `memory.stat` `anon` | `container_memory_rss` |
| `basetool_container_memory_usage_bytes` | gauge | `memory.current` | — |
| `basetool_container_memory_working_set_bytes` | gauge | `memory.current` − `memory.stat` `inactive_file` | `container_memory_working_set_bytes` |
| `basetool_container_memory_mapped_file_bytes` | gauge | `memory.stat` `file_mapped` | `container_memory_mapped_file` |
| `basetool_container_memory_limit_bytes` | gauge | `memory.max` | `container_spec_memory_limit_bytes` |
| `basetool_container_pids` | gauge | `pids.current` | `container_threads` |
| `basetool_container_pids_max` | gauge | `pids.max` | `container_threads_max` |
| `basetool_container_metrics_containers` | gauge | the collector itself (containers only) | — |
| `basetool_container_metrics_host_services` | gauge | the collector itself (added 2026-09-22) | — |
| `basetool_container_metrics_timestamp_seconds` | gauge | the collector itself | — |

**Labels.** Exactly one, `name`, holding the container name — bounded by the deployment's own
container set, which is a fixed list in the compose files and the Quadlet units — or, since
2026-09-22, one of the two host services the collector also reads, under the name each had as a
container: `alloy` and `node-exporter` (see REQ-OBS-014). cAdvisor's `id`,
`image` and `container_label_*` are deliberately **not** reproduced: `id` changes on every
recreation, which is unbounded cardinality by definition.

**Consumers.** Nothing reads these names directly. `monitoring/prometheus/alerts/containers-runtime.yml`
normalises them, the `prometheus-podman-exporter` families (`podman_container_started_seconds`,
`podman_container_net_{input,output}_total`, joined to `podman_container_info` for the `name`) and
into one `basetool:container:*` set of recording rules, and the alerts, `02-containers.json` and the
Redis dashboard's memory panels read that. Each rule was an `or` with the cAdvisor family while the
Docker host still ran; the `cadvisor` and `socket-proxy` services were removed from
`docker-compose.monitoring.yml` on 2026-09-22 and the cAdvisor legs of the rules with them, so each
rule reads its Podman source alone. See REQ-OBS-014.

##### `basetool_certificate_*` — expiry for certificates no listener serves

Written by [`scripts/cert-expiry-metrics.py`](../../scripts/cert-expiry-metrics.py) into the same
textfile directory, under `basetool-cert-expiry.timer`. Added 2026-09-20. The reason it exists is in
REQ-OBS-008: blackbox probes cover every certificate this deployment **serves**, and the internal CA
is served by nothing, so it was the one certificate with no coverage at all — while being the one
whose expiry breaks every verified upstream *and* the probes that would have warned about the
leaves, simultaneously.

| series | type | source | why |
|---|---|---|---|
| `basetool_certificate_expiry_timestamp_seconds` | gauge | `openssl x509 -enddate` | `notAfter`, the value both expiry alerts subtract `time()` from |
| `basetool_certificate_not_before_timestamp_seconds` | gauge | `openssl x509 -startdate` | `notBefore` — not alerted on; it makes "was this file just replaced?" answerable without shelling onto the host |
| `basetool_certificate_files` | gauge | the collector itself | how many files it read |
| `basetool_certificate_metrics_timestamp_seconds` | gauge | the collector itself | the collector's own liveness, read by `CertificateMetricsStale` |

**Labels:** `path`, `subject`, `issuer`, `self_signed`. Bounded by the contents of one
operator-provisioned directory — `/etc/basetool/secrets/tls`: the CA certificate and the public half
of every PEM leaf, about twenty files — which is what
REQ-OBS-006 asks of a label set — `path` is not a request path or a user value, it is a fixed
deployment artefact. `self_signed` is `issuer == subject`, and it is what splits the 14-day rule
from the 90-day one.

**Not collected, deliberately:** private keys (`*.key` is excluded by construction) and PKCS#12
keystores, which would need a password the collector must never hold and whose leaf backend,
frontend, ingest and Keycloak all serve — so the probes already cover it.

**openssl rather than a Python X.509 library:** `cryptography` is not installed on the target host,
and a collector must not add a dependency to a box whose point is a fixed, audited package set.

##### `basetool_host_updates_*`, `basetool_host_reboot_required` — whether the host is being patched

Written by [`scripts/host-updates-metrics.sh`](../../scripts/host-updates-metrics.sh) into the same
textfile directory (`host-updates.prom`): from `dnf-automatic.service`'s `ExecStopPost=` after every
run, and from `basetool-host-updates-metrics.service` at boot. Added 2026-09-22 with REQ-OPS-032.

| series | type | source | why |
|---|---|---|---|
| `basetool_host_updates_last_run_timestamp_seconds` | gauge | the run's own `ExecStopPost=` | when dnf-automatic last finished; `HostSecurityUpdatesStale` |
| `basetool_host_updates_last_run_success` | gauge | systemd's `$SERVICE_RESULT` | `1` success, `0` failure; `HostSecurityUpdatesFailing` |
| `basetool_host_reboot_required` | gauge | `needs-restarting -r` | `1` while an installed update waits for a reboot; `HostRebootRequired` |

**No labels.** A series the script cannot establish — no run yet, a `needs-restarting` that could not
answer — is **left out** rather than written as `0`, so `absent()` and a stale reading stay visible;
the boot run carries the last run's values over and re-reads only the reboot flag.

##### `basetool_host_scripts_*` — whether the host runs the scripts its release was built with

Written by `deploy.sh` itself into the same textfile directory (`host-scripts.prom`), on every tick
that stages no config bundle (against the deployed release's `host-scripts.sha256`) and on a staging
tick (against the incoming one). Added 2026-10-11 with REQ-OPS-045, after the v1.14.0 promotion was
applied by a stale `deploy.sh`.

| series | type | source | why |
|---|---|---|---|
| `basetool_host_scripts_drift{file,kind}` | gauge | `sha256sum` of the host's copy against the manifest | `1` per script that differs (`kind="differs"`) or is absent (`kind="missing"`); `HostScriptDrift` |
| `basetool_host_scripts_check_timestamp_seconds` | gauge | the tick itself | when a tick last compared; `HostScriptsCheckStale` |

**Labels:** `file` is a path from `scripts/host-scripts.list` (14 entries, fixed by the repository, not a
request or user value) and `kind` has two values, so the set is bounded by REQ-OBS-006. A drift series
exists **only while it holds**: in sync there is none, which is why the timestamp is the liveness signal
and `absent()` on it is the alarm for a host whose `deploy.sh` predates the check. A deployed release
with no manifest, or a malformed one, removes the file rather than writing zeros.

##### `basetool_edge_config_stale` — whether the edge runs on the configuration and certificates on disk

Written by `deploy.sh` into the same textfile directory (`edge-config.prom`) on every tick that
reaches the edge reconcile: the converged tick and the end of a successful apply (REQ-OPS-061).

| series | type | source | why |
|---|---|---|---|
| `basetool_edge_config_stale{component="edge"}` | gauge | the edge reconcile | `1` while the configuration under `/opt/basetool/docker/edge` or a certificate changed and could not be loaded — nginx refused it, or the fallback recreate failed; `0` once loaded or unchanged; `EdgeConfigNotLoaded` (warning, 30m) |

**Labels:** `component` has the single value `edge`. A tick that finds no `docker/edge` tree writes
nothing, so the alert stays silent on a host without one.

##### `basetool_edge_firewall_*` — whether the edge's redirect and egress limit are loaded

Written by [`scripts/edge-firewall-metrics.py`](../../scripts/edge-firewall-metrics.py) into the same
textfile directory (`edge-firewall.prom`) every minute under `basetool-edge-firewall-metrics.timer`,
as `deploy`, the directory's owner, with `CAP_NET_ADMIN` alone as an ambient capability. It reads
`nft --json list table inet basetool_edge` and the kernel's socket tables in `/proc/net` (ADR-0439,
REQ-SEC-093).

| series | type | source | why |
|---|---|---|---|
| `basetool_edge_firewall_chain_loaded{chain}` | gauge | the loaded table | `1` while `redirect_inbound`, `redirect_local` or `edge_egress` is loaded with what it must hold: a redirect, or the jump of the edge's host uid into `edge_only` ending in its counted reject; `EdgeFirewallNotLoaded` (critical, 2 min) |
| `basetool_edge_firewall_egress_refused_packets_total` | counter | the named counter `edge_egress_refused` | outbound edge packets the limit refused; any increase is `EdgeEgressRefused` (critical), because the edge has no reason to open a connection outside its allow-list |
| `basetool_edge_firewall_redirect_listeners{owner}` | gauge | `/proc/net/{tcp,tcp6,udp,udp6}` | listening sockets on a redirect target, `owner="edge"` for the edge's host uid and `"other"` for anyone else; `other > 0` is `EdgeRedirectTargetForeign` (critical, 2 min), because the redirect would hand public traffic to it |
| `basetool_edge_firewall_metrics_timestamp_seconds` | gauge | the collector itself | its own liveness, read by `EdgeFirewallMetricsStale` (warning, 5 min stale or absent) |

**Labels:** `chain` has the three values above, `owner` the two. A table that is not loaded reports
every chain as `0`, no counter and no listener series. A socket table line the collector cannot
parse fails the run and leaves the previous file in place, which `EdgeFirewallMetricsStale` then
reports.

> [!important] `basetool_scheduled_job_enabled` exists so `absent()` can tell "off" from "wedged"
> Added 2026-09-17. The last-success gauge is registered **lazily, on a job's first
> success**, so `absent(last_success)` means "has never succeeded" — which covers two very
> different states: a job that is stuck, and a job that was switched off on purpose and was never
> going to run. **All ten** wrapped jobs can be switched off by configuration, and the `absent()`
> legs could not distinguish the two: following `.env.example`'s own instruction to disable a
> retention sweep before its first irreversible run raised a **permanent** `warning` from 26 hours
> of uptime onwards — using the documented safeguard fired the alert.
>
> Each job publishes `1` from its own `@PostConstruct`, so a bean `@ConditionalOnProperty` never
> created publishes nothing and that absence is the signal. That is why the gauge lives on the job
> rather than being derived from configuration somewhere central: the publisher cannot disagree
> with the thing it describes. `ScWikiScheduler` is the one exception and shows what the metric
> actually means — its bean is always created and the sync early-returns on
> `krt.scwiki.scheduler-enabled`, so it publishes only when that property is on. The gauge says
> "this job is configured to run", not "this bean exists".
>
> Every `absent()` leg in `business.yml` now requires it, per task and never over an alternation —
> for the same reason the `absent()` legs themselves are written per task. Pinned by
> `tests/scheduled_job_never_succeeded_*_test.yml`, which cover both directions: a switched-off job
> stays silent, and an enabled one that has never succeeded still fires.

**Backend.**

- `basetool_scheduled_job_executions_total{task,outcome}` counter,
  `basetool_scheduled_job_duration_seconds{task}` timer,
  `basetool_scheduled_job_last_success_timestamp_seconds{task}` gauge,
  `basetool_scheduled_job_enabled{task}` gauge and — for the jobs that
  process a countable batch — `basetool_scheduled_job_items_total{task}` counter for the
  wrapped jobs (`user_sync`, `notification_retention`, `notification_timed`, `default_blueprint_provisioning`,
  `rejected_registration_retention`, `audit_retention`,
  `bank_ledger_integrity`, `job_order_integrity`, `uex_sync`, `uex_price_sync`, `uex_price_range_sync`, `uex_jump_point_sync`, `uex_distance_sync`, `scwiki_sync`,
  `stop_rating_cleanup`, `traderoute_flight_cleanup`,
  `loaner_matrix_sync`,
  `loaner_reconcile`, `loadout_status_recheck`, `business_metrics`,
  `exchange_registry_reconcile`, `exchange_change_retention`, `exchange_connection_retention`, `name_retention`,
  `erasure_register`, `job_order_exchange_fingerprint`, `job_order_exchange_window`, `loadout_report_cleanup`) via `TaskMetrics` (`record`
  / `recordCounting`). The on-demand `exchange_bulk_undo` job — an admin's undo of one client for
  every member (REQ-XCH-034) — records the same executions, duration and items (members processed)
  but publishes no enabled or last-success staleness signal, since it only runs when an admin starts
  it; its two executions counters are registered at zero (`TaskMetrics.registerOutcomes`) so
  `ExchangeBulkUndoFailed` sees the first failed run as an increase. The on-demand `scmdb_sync` job
  — the read of scmdb's correction list before each P4K APPLY and on a curator's trigger
  (REQ-P4K-097) — records executions and duration and publishes no enabled or last-success signal;
  its two executions counters are registered at zero, so `P4kScmdbReadFailed` sees a read that broke
  off before it stored its outcome as an increase, and whether the list in force is the build's is
  `basetool_p4k_scmdb_mismatch_since_timestamp_seconds` and `P4kScmdbSetMismatch` (REQ-OBS-022). The `business_metrics` job wraps `BusinessMetricsCollector.refresh()` (the 60s
  queue-depth sampler) so a wedged sampler surfaces via its frozen last-success (`BusinessMetricsStale`)
  instead of silently freezing every queue gauge under the `*ApprovalOverdue` alerts (#1041 item 3).
  The scheduled-job timer publishes latency histogram buckets (bounded 10ms..600s, `task` label only)
  so the operations dashboard charts per-job p95 duration. The job-identity tag is `task`, NOT `job`
  (#1041 item 23): a metric tag named `job` collides with the Prometheus scrape `job` label and gets
  renamed to `exported_job` — so the alerts once matched `exported_job` and one silently never fired.
  The rename splits the 180d history (old series carry `exported_job`, new ones `task`; a Grafana
  annotation marks the cutover). The last-success gauge is the source of the
  staleness alerts — `UserSyncStale` (`user_sync`, > 26h — daily 05:00 cadence, see
  `app.keycloak.sync.cron`), `ExternalSyncStale` (the UEX and SC Wiki catalogue syncs, more than
  48 h; the hourly commodity prices have `TradeRoutePriceSyncStale`, more than 3 h, and their ranges
  `TradeRoutePriceRangeSyncStale`, more than 15 h, REQ-OBS-028; the weekly RSI loaner article read stays out of it and out of `ScheduledJobStale`, see the
  `LoanerMatrixReadStale` bullet below),
  `ScheduledJobStale` (`notification_retention` / `default_blueprint_provisioning` /
  `rejected_registration_retention` / `audit_retention` / `exchange_change_retention` /
  `exchange_connection_retention` / `name_retention` / `erasure_register` /
  `job_order_exchange_window` / `loaner_reconcile` / `exchange_catalog_snapshot_build` /
  `exchange_catalog_snapshot_retention` / `uex_jump_point_sync` / `uex_distance_sync` / `stop_rating_cleanup` /
  `traderoute_flight_cleanup` / `loadout_report_cleanup`, > 26 h),
  `BankLedgerIntegritySweepStale` (`bank_ledger_integrity`, > 6 h, **critical** — while stale the
  violations gauge freezes and `BankLedgerIntegrityViolation` cannot fire),
  `JobOrderIntegritySweepStale` (`job_order_integrity`, > 6 h — same frozen-gauge trap for
  `JobOrderItemBlueprintDrift`), `JobOrderFingerprintWorkerStale`
  (`job_order_exchange_fingerprint`, > 10 min, REQ-OBS-025) and `BusinessMetricsStale`
  (`business_metrics`, > 10 min); it is registered on a job's first success, so a job that has not
  yet succeeded in this process publishes nothing at all rather than a falsely-stale `0` (see the
  never-succeeded-sentinel bullet below). The items counter is present only for jobs that report a
  count: user sync, notification retention, default-blueprint provisioning, and — since #1041 item 2
  — `uex_sync` (the `UexItemSyncService` `game_item` upsert tally) and `scwiki_sync` (the sum of the
  enabled SC-Wiki step counts). An incomplete required slice makes the complete source job fail.
  For the two catalogue syncs the item counter is populated from the same
  per-run tallies the sync-report summary uses and backs the `SyncZeroItems` alert, which fires when
  a sync records a successful run in 48 h but has processed zero rows — the empty-200 catalogue outage
  that neither `ExternalSyncStale` (last-success stays fresh) nor `ExternalFetchErrors` (an empty 200
  is not a fetch error) catches. **Restart-robust guard (2026-07-17):** the second leg is
  `increase(...executions_total{outcome="success"}[48h]) > 0`, not `(time() - last_success) < 172800`.
  The items counter is registered lazily (its 0→N birth is never scraped) and resets on each backend
  restart, so across restarts more frequent than the daily cadence Prometheus sees a permanently-flat
  items series and `increase(items[48h])` reads 0 even on a healthy sync — the old last-success leg
  then false-fired continuously (the 2026-07-15…17 storm; UEX was upserting ~7499 rows/run).
  `executions_total{outcome="success"}` shares the items counter's lazy-registration + per-restart-reset
  behaviour, so it cancels the false `0` while still climbing on a genuine outage; same robust shape as
  `UserSyncZeroItems`. SC Wiki retrieves and replays the complete frozen source snapshot on every
  run; a failed local apply therefore remains eligible for retry. Source counts never substitute
  a database live-row count for work performed. Durable attempts classify an observed zero-write
  diff as `UNCHANGED`. The same success-with-zero-work idea
  backs `UserSyncZeroItems` (`user_sync` synced zero users for 30 min while successful runs happened
  — Keycloak returned an empty roster; #1041 item 3).

- **Never-succeeded sentinel on the last-success gauge (2026-08-10).** The gauge is registered on a
  job's **first success**, seeded with that timestamp — never at run start, and never with a `0`. All
  six staleness rules subtract it from `time()`, so a published `0` reads as a success on 1970-01-01:
  an age of ~1.79 × 10⁹ s, above *every* threshold in `business.yml`. The holder is a per-process
  `AtomicLong`, so registering it when a run *started* published `0` for the whole duration of each
  job's first run after a backend restart. The prod SC-Wiki sweep takes ~10–15 min
  (`sync-all-items`), longer than `ExternalSyncStale`'s `for: 10m` — so that alert fired on every
  backend restart and cleared itself when the sweep finished. Registering on first success leaves the
  series **absent** until there is a real timestamp (subtracting an absent series yields an empty
  vector, so no rule fires), which also preserves the original intent that a config-gated-off job
  never reports a falsely-stale `0`. As defence in depth — alert rules reload without a backend
  deploy — the six rules and the operations dashboard's age panel filter the sentinel out inside the
  subtraction:

  ```promql
  (time() - (basetool_scheduled_job_last_success_timestamp_seconds{task="scwiki_sync"} > 0)) > 172800
  ```

  This is covered by `monitoring/prometheus/tests/staleness_never_succeeded_sentinel_test.yml`.
  **Triage corollary:** a staleness alert that resolves on its own within minutes is not staleness at
  all — a genuine one persists until someone acts.

- **Never-succeeded companion on the same six rules (2026-08-29).** The fix above has a corollary
  nobody drew at the time: if leaving the series **absent** until a real success is what makes the
  sentinel safe, then an absent series is also indistinguishable from a job that has *never*
  succeeded — and subtracting an absent series still yields an empty vector, so the rule stays
  silent. Every one of the six staleness alerts was therefore blind to exactly the failure it exists
  for: a job that fails on every run publishes no gauge, so `time() - gauge` has nothing to evaluate.
  A job wedged since the last deploy looked identical to a healthy one. Found by the #1707 sweep,
  which read every rule's left-hand side against production and found `user_sync` and `scwiki_sync`
  with no series at all — a perfectly normal post-restart state on a daily cron and a
  1 h-initial-delay job, and that is the whole problem. Each rule now carries a per-task companion:

  ```promql
  or (absent(basetool_scheduled_job_last_success_timestamp_seconds{task="scwiki_sync"})
      and on() (time() - max(process_start_time_seconds{job="basetool-backend"})) > 172800)
  ```

  Three properties are load-bearing. It is **not** the bare `or absent(…)` the ops-automation
  alerts use: those read node_exporter **textfile** metrics, which outlive a restart, so a bare
  `absent()` means "really never ran" there and would mean "just restarted" here — firing after
  every deploy. Gating on the backend having been up longer than that rule's *own* window is what
  separates the two. It is written **per task**, never once over the `uex_sync|scwiki_sync`
  alternation, for the same reason `LogStreamSilent` is one rule per path (REQ-OBS-014):
  `absent()` returns 1 only when the selector matches *nothing*, so a combined guard would stay
  false while one of the two tasks was dead. And `process_start_time_seconds` is wrapped in `max()`
  with `and on()` so the join carries no labels from the uptime side and survives a rolling deploy
  briefly exposing two backend processes. Covered by
  `monitoring/prometheus/tests/scheduled_job_never_succeeded_*_test.yml`, whose cases pin both
  directions — fires when the window has passed, silent right after a restart.

  **Reading rule, generally:** an absent *counter* is good news (Micrometer registers one lazily, so
  absence means the branch was never taken), while an absent *gauge* is a defect — it means the
  thing that was supposed to publish a level never got far enough to publish one. Any alert whose
  left-hand side reads a lazily-registered gauge needs this companion; one that reads a counter
  does not.

- `basetool_database_login_superuser` gauge (untagged, `DatabaseLoginSuperuserMetric`): `1` while the
  backend's database login is a PostgreSQL superuser, `0` while it is not (REQ-DATA-050). Read once,
  when the application is ready, because the login is fixed for the process and the image's AOT
  training run refreshes the context without a database; a failed read fails the startup instead
  of publishing a guess. It backs `DatabaseLoginSuperuser` (warning, 5 minutes at `1`), covered by
  `database_login_superuser_test`.
- `basetool_database_login_owns_schema` gauge (untagged, `DatabaseLoginOwnershipMetric`): `1` while
  the backend's database login is, or is a member of, the owner of its database, `public` or an
  object in it — a superuser included — and `0` while it is the runtime role REQ-DATA-051 asks for.
  Read once when the application is ready, like its sibling above; a failed read fails the startup.
  It backs
  `DatabaseLoginOwnsSchema` (warning, 5 minutes at `1`), covered by `database_login_owns_schema_test`.
- `basetool_sync_events_total{source,event_type}` counter at the `SyncReportService` `log*Event`
  write sites (`source` = `SyncSourceSystem`, `event_type` = `SyncEventType`; both
  bounded enums — never the external asset name/uuid/detail).
- `basetool_catalogue_attempts_total{source,aggregate,status}` counts durable source and aggregate
  attempts. `source`, `aggregate` and `status` are bounded application enums; no record identifiers,
  names or game-version values become metric labels. Each attempt persists its actual start and
  finish independently of anomaly events, the frozen Wiki build, fetched/valid/applied/skipped/failed
  counters, verified census and cleanup decision. A clean run with no events still appears in the
  admin run history. Interrupted attempts become `FAILED` at startup with an unknown finish time.
  Fetched and valid counters describe decoded row deliveries across list and detail requests;
  repeated deliveries of one identity remain separate requests. Source timing includes resolving
  its game build before applying any slice.
  Nested aggregate counters roll up into their `CATALOGUE` source attempt without counting rollback
  attempts as committed writes. Diff-based child collections count inserted and deleted rows, not
  retained rows. An observed zero-write diff remains `UNCHANGED` even when source rows were read.
  Any skipped cleanup dominates later successful cleanups in the slice and source summary.
  A complete transport census can still yield `PARTIAL` with `SKIPPED` cleanup: an empty Wiki
  catalogue or a manufacturer catalogue with no applicable local match preserves existing rows
  and does not advance last-complete time. This refusal adds no fetch or write failure count.
- `basetool_catalogue_attempt_status{source,aggregate,status}` is a one-hot gauge of the latest
  attempt outcome (`RUNNING`, `SUCCESS`, `PARTIAL`, `FAILED`, `UNCHANGED`).
  `CatalogueAttemptIncomplete` watches `PARTIAL` and `FAILED` for ten minutes; it detects the first
  observed failure without needing a counter sample from before that failure. A later complete
  apply clears the previous failure state. Startup restores the latest outcomes and last-complete
  timestamps from durable attempts without replaying completion counters. This recovery runs once
  per process before recording any new attempt, including a zero-delay scheduler tick. A refresh-only
  cache-training context performs no recovery database access.
- A `PARTIAL` attempt logs one WARN naming its source and slice and the counters that made it
  partial: fetched, valid, applied, skipped, failed, whether the census stayed complete and the
  sweep outcome (`SyncRunService`). The umbrella job's failure names every incomplete slice with its
  outcome (`SHIP_TYPE=PARTIAL`; `ScWikiScheduler`, `UexScheduler`), so the log alone tells which
  slice to open on the sync-report page, where the records behind a conflict are listed.
- `basetool_catalogue_attempt_active{source,aggregate}` identifies in-flight attempts;
  `basetool_catalogue_attempt_started_timestamp_seconds{source,aggregate}` records their actual
  start. `CatalogueAttemptRunningTooLong` watches source sweeps and the RSI read's
  `LOANER_MATRIX` attempt active for more than two hours.
- `basetool_catalogue_attempt_last_complete_timestamp_seconds{source,aggregate}` moves only after
  `SUCCESS` or `UNCHANGED`. Source `CATALOGUE` freshness therefore means all required slices were
  applied, not merely that a scheduler callback returned. Partial or failed Wiki slices continue
  independently but make the umbrella job fail; UEX preserves its fail-fast ordering, except that a
  partially applied vehicle slice lets the later slices run before the umbrella job fails naming it
  (REQ-DATA-043). The existing
  scheduled-job freshness metrics and `ExternalSyncStale` now use that complete-source outcome.
  Dashboard `07` shows current outcomes, active sources, complete-apply age and attempt counts;
  the source panels read the `CATALOGUE` sweeps and the RSI read's `LOANER_MATRIX` attempt, whose
  complete-apply age turns yellow after 7.5 days and red after 8.
- **The weekly RSI loaner article read (REQ-HANGAR-021…025).** `SyncSourceSystem.RSI` records every
  read, scheduled or "read now", as one attempt of the aggregate `LOANER_MATRIX`: `SUCCESS` for a
  new revision, `UNCHANGED` for a `304` or the same content hash, `PARTIAL` for a reshaped article
  and `FAILED` for a failed read; `CatalogueAttemptIncomplete` and `ExternalFetchErrors` cover it
  through their `source` labels. The read runs as the `ScheduledJob` `loaner_matrix_sync` through
  `TaskMetrics` (`recordCounting`; "read now" through `recordCountingRethrow`), so
  `ScheduledJobFailureStreak` covers it too. It stays out of `ExternalSyncStale` (48 h) and
  `ScheduledJobStale` (26 h), which would fire every week. `LoanerMatrixReadStale` (`warning`)
  fires when `basetool_catalogue_attempt_last_complete_timestamp_seconds{source="RSI",aggregate="LOANER_MATRIX"}`
  is more than 8 days old, the longest regular gap being 7.5 days plus up to an hour of waiting for
  the sync coordinator, or when it is absent for more than 8 days after a start; both legs require
  `basetool_scheduled_job_enabled{task="loaner_matrix_sync"} == 1`, so a switched-off read is
  silent. That gauge is restored from the stored attempts at startup, so a weekly deploy neither
  resets nor hides the age. **Enforced by:** `tests/loaner_matrix_read_stale_test.yml`,
  `LoanerMatrixSchedulerTest`, `LoanerMatrixReaderIntegrationTest`.
  `./gradlew testPrometheusRules` checks the alert syntax and every rule-test case using the exact
  digest-pinned Prometheus image from `docker-compose.monitoring.yml` with read-only rule files.
- `basetool_external_fetch_errors_total{source,reason}` counter incremented where the `UexClient` /
  `ScWikiClient` swallow an upstream fetch or parse error into an empty result and where the
  `LoanerArticleClient` or the `ScmdbDataClient` fails a read (`source` = the fixed literal `uex` /
  `scwiki` / `rsi` / `scmdb`;
  `reason` = `fetch` for a transport, status, redirect, decode or envelope failure, `census` for an
  SC-Wiki page walk flagged incomplete, `reshaped` for an RSI article body that broke a shape rule of
  REQ-HANGAR-022). `ExternalFetchErrors` watches
  `reason!="census"` only: the census series carries a standing per-run floor (`/api/items` and
  `/api/vehicle-items` tie across page boundaries on every run) and a deploy restart or an upstream
  re-pagination pushes it past `> 3` with no outage behind it (false positive 2026-10-12);
  `ScWikiCensusIncompleteStreak` keeps summing both reasons. Source failures may yield empty or
  partial rows while healthy slices continue; this counter identifies the fetch cause alongside
  durable `PARTIAL`/`FAILED` attempt outcomes and backs the `ExternalFetchErrors` alert. The
  backend's `RestClient.Builder` (`RestClientConfig`, ADR-0204) is
  wired to the `ObservationRegistry` (REQ-OBS-009) so these same calls also emit
  `http_client_requests_seconds` + client spans. A response body past the clients' 16 MiB cap
  (`ResponseSizeLimitInterceptor`) fails the fetch into this same counted fallback — it is never
  truncated into a partial parse. A UEX read that failed in transit is repeated first
  (REQ-DATA-052); only a read still failed after its last attempt counts here.
  **Known gap, to close:** since the 2026-08 audit this one undifferentiated series carries three
  distinct causes — a transport failure, a non-`ok` envelope `status`, and the SC-Wiki
  pagination/`total` anomalies (REQ-OBS-001) — so the counter can no longer say *what* failed. The
  fix is a bounded `reason` tag (`transport` / `bad_status` / `pagination`) added to `MetricNames`;
  it splits the existing series, so the `{source=…}` panels and the `ExternalFetchErrors` rule need
  a `sum by (source)` review in the same change.
  **`data: null` is not a fetch error (2026-08-03).** A fourth cause used to feed this series — a
  `UexClient` `200` whose envelope `data` was absent — on the assumption that it could only mean a
  renamed field or an error document dressed as a success. The live API disproves it: UEX returns
  `{"status":"ok","http_code":200,"data":null}` for a query that legitimately matches nothing, and
  reports a genuine rejection as an empty *array* under a non-2xx code (`data: []` with
  `http_code: 400`) — which never reaches the envelope audit, because every non-2xx is already
  routed into the counting transport fallback. Errors carry `[]`; empty successes carry `null`. Two
  real but permanently empty item categories (12 `Clothing/Jumpsuits`, 69 `Consumable/Consumable`)
  therefore booked two bogus increments on *every* `uex_sync` run. That per-run baseline of 2 sits
  under the `> 3` threshold on its own, but the counter resets when the backend restarts and
  `increase()` adds the pre-reset segment back, so two restarts inside the 6 h window summed to 4
  and fired `ExternalFetchErrors` on 2026-08-03 with no upstream fault behind it. `unwrapEnvelope`
  now keys the audit off `status` — the field UEX actually uses to self-report — and treats absent
  `data` under an `ok` status as zero rows, logged at INFO. The catalogue-wide field rename the
  branch was meant to catch stays covered by `SyncZeroItems` (successful runs processing zero
  items), which a single legitimately empty category cannot trip. **Consequence for reading this
  metric:** the healthy `uex` baseline is now a flat `0`, so any non-zero value is a real signal —
  before this fix it was 2 per process and a genuine outage had to clear that floor to stand out.
  **One fetch, at most one increment (2026-08).** A single `ScWikiClient` page walk can show several
  symptoms of the *same* break at once — a page failing mid-walk plus the resulting row shortfall
  tripping the `meta.total` check, or a full page 1 with no `meta.last_page` plus a disagreeing
  `meta.total`. Each symptom keeps its own WARN (they name different problems), but a per-call
  `FetchErrorLatch` now lets only the first of them increment the counter, so the series counts failed
  *fetches* rather than symptoms: a 20-page walk that dies on page 2 contributes `1`, not `2`. One
  behaviour change rides along — a mid-walk page returning a bodiless `2xx` now contributes `1` where
  it previously contributed `0`. "One fetch" means one public client call (`fetchAllPagesResult` /
  `fetchOne`), not one HTTP request.
  Because the count is now exactly one per incomplete walk, it is also the only usable **proxy for
  "the SC-Wiki orphan sweep stood down"**: `ScWikiOrphanSweep` refuses to tombstone on an incomplete
  census and says so in a WARN and nowhere else — the skip touches no meter. The proxy held: the
  alert fired daily from 2026-08 because the census criterion itself was wrong (a row-count
  comparison against an upstream total that under-reports its own feed — REQ-DATA-014, ADR-0147),
  which is exactly the silent degradation it was built to surface. `ScWikiCensusIncompleteStreak`
  (warning) therefore keys on **persistence, not volume**: an error in each of three *consecutive*
  24 h windows means three daily runs in a row came back incomplete and orphan detection has been off
  for three days, while `scwiki_sync` kept recording success with a healthy item tally and
  `ExternalSyncStale` / `SyncZeroItems` / `ScWikiStepFailing` all stayed quiet. The burst-shaped
  `ExternalFetchErrors` (> 3 in 6 h) catches the outage; this one catches the silent degradation, and
  the two firing together read as an ordinary multi-day upstream outage. The proxy is a **superset**:
  a failed fetch on a pass that feeds no sweep also counts, which is the safe direction for a warning.
  Panel 44 on dashboard
  `07` plots the counter per `source`; it had no panel anywhere before. ~~**Still open:** a dedicated
  "sweep stood down" meter would let the alert drop the proxy~~ — **closed 2026-09-02** by the meter
  below. **Narrowed by ADR-0195 (2026-09-22):** a complete residual `/api/items` census now vouches
  for the kind passes it contains, so an incomplete *kind* walk no longer stands the cross-kind sweep
  down, and the proxy stopped being equivalent to a stand-down. `ScWikiCensusIncompleteStreak` still
  fires on three incomplete walks in a row — `/api/vehicle-items` is incomplete on every run, a
  known floor — while `ScWikiOrphanSweepStandingDown` below is the one that means the sweep stopped.
- `basetool_external_fetch_retries_total{source}` counter incremented by `UexReadRetry` before each
  repetition of a UEX read that failed in transit (`source` = `uex`; REQ-DATA-052). A recovered
  read leaves this counter and no fetch error, so it shows a flaky upstream that the sync rode out.
  No alert: a repetition needs no action, and the read that stays failed already feeds
  `ExternalFetchErrors` and the `CatalogueAttemptIncomplete` outcome. Panel 44 on dashboard `07`
  draws it per `source` beside the fetch errors.
- `basetool_catalogue_orphan_sweep_skipped_total{sweep,reason}` counter
  (`ScWikiItemSyncService`), bumped where the cross-kind `scwiki_deleted` sweep stands itself down.
  The stand-down is the correct answer to a fetch that is not a full census — sweeping a half-walked
  feed soft-deletes every row that was merely never fetched — but until this meter existed it was a
  log line and nothing else, so a sweep that had not run for weeks and one running cleanly every
  night were indistinguishable from outside the log. `sweep` is the bounded catalogue literal
  (`item` today); emitted `reason` values are `incomplete` and `no_rows`.
  Only `incomplete` means a walk could not vouch
  for its census; `no_rows` is the total-outage shape already covered by `SyncZeroItems` /
  `ExternalSyncStale`. Registered lazily per reason, so the series is *absent* rather than zero on a
  healthy deployment and `ScWikiOrphanSweepStandingDown` (>= 3 in 72h, warning) cannot false-fire.
  The counter covers the cross-kind item sweep. The durable source/aggregate attempt metrics above
  record skipped sweeps and incomplete outcomes for vehicle, commodity, blueprint and manufacturer
  slices as well; `CatalogueAttemptIncomplete` covers those independently of this item-only counter.
- `basetool_catalogue_item_class_unknown_total` counter (untagged, `ItemClassResolver`), bumped
  once per SC Wiki item and once per item of a P4K APPLY whose class value is no
  `ShipComponentClass` (REQ-OBS-023, ADR-0337). The item is still written, with no class, so
  without the meter a new in-game class would only show as components missing their chip. The value
  itself is unbounded upstream text and goes to the WARN log once per value, never into a label.
  Registered at zero when the backend starts, so the first increment is visible to `increase()`.
  Backs `ScWikiItemClassUnknown` (> 0 in 24h for 1h, warning).
- `basetool_catalogue_items_with_stats{source}` gauge (`CatalogueStatBusinessGauges`, a
  `BusinessGaugeSource`), the number of game items with a stored blueprint stat base value per
  `game_item_stat.source` (`P4K`, `SCWIKI`; REQ-OBS-023, ADR-0342), registered at zero when the
  backend starts and sampled from `game_item_stat` on the business-metrics interval. The values come
  from stat blocks of the P4K catalogue and of the Wiki item payload, so a renamed block or field
  empties them while the import or sync keeps succeeding; the gauge is what makes that visible.
  Backs `ScWikiItemStatsMissing` (the maximum over both sources == 0 for 48h, warning).
- `basetool_catalogue_weapons_with_fire_modes` gauge (untagged, `CatalogueStatBusinessGauges`),
  the number of weapons with a row in `game_item_weapon_mode` that states a projectile's or a
  beam's value, their damage and fire rate per fire mode and ammunition (REQ-P4K-030, ADR-0449); a
  tool whose entries state tool values only is not counted. Registered at zero when the backend starts
  and sampled on the business-metrics interval. Only the P4K import writes the rows, from the
  reduced catalogue's `projections.weaponCombatBases`, so a changed model there empties them
  while the import keeps succeeding. Backs `P4kWeaponFireModesMissing` (== 0 while
  `basetool_catalogue_items_with_stats{source="P4K"}` > 0, for 48h, warning).
- `basetool_catalogue_weapon_projectile_modes{flight_distance}` gauge (`CatalogueStatBusinessGauges`),
  the `game_item_weapon_mode` rows that state a projectile's damage, `flight_distance` `stated`
  where the row also holds the flight distance the import reads from `nominalFlightDistance`, else
  `unstated` (REQ-P4K-030, ADR-0449). Registered at zero when the backend starts and sampled on the
  business-metrics interval; the `unstated` series is how the import reports an ammunition whose
  speed or lifetime the export leaves unread. Backs `P4kWeaponFlightDistanceMissing` (`stated` == 0
  while `unstated` > 0, for 48h, warning).
- `basetool_catalogue_items_with_facts` gauge (untagged, `CatalogueStatBusinessGauges`), the number
  of game items with a row in `game_item_fact`, their shield, quantum drive, armour or resource
  flow facts (REQ-P4K-111). Registered at zero when the backend starts and sampled on the
  business-metrics interval. Only the P4K import writes the rows, so a renamed field of the shield
  generator, quantum drive, resource component, vehicle armour or damage resistance macro rows
  empties them while the import keeps succeeding.
  Backs `P4kItemFactsMissing` (== 0 while `basetool_catalogue_items_with_stats{source="P4K"}` > 0,
  for 48h, warning).
- `basetool_catalogue_items_with_ports` gauge (untagged, `CatalogueStatBusinessGauges`), the number
  of game items with a row in `game_item_port`, the ports their definitions declare
  (REQ-P4K-112). Registered at zero when the backend starts and sampled on the business-metrics
  interval. Only the P4K import writes the rows, and only while `configurations.itemPorts` is
  complete, so a partial or renamed dataset leaves them empty while the import keeps succeeding.
  Backs `P4kItemPortsMissing` (== 0 while `basetool_catalogue_items_with_facts` > 0, for 48h,
  warning).
- `basetool_redis_fanout_subscribed{fanout}` gauge (the backend's `NotificationRedisConfig`, the
  frontend's `LiveSyncRedisConfig`), 1 while the cross-instance pub/sub container is listening on
  `redis-shared` and 0 while it is not; `fanout` is the two-valued literal `livesync` (frontend,
  ADR-0388) / `notifications` (backend). Exists because the
  failure it watches used to be loud and is now quiet: until 2026-09-02 a Redis unreachable during
  context refresh threw out of `SmartLifecycle#start()` and aborted the refresh, so the backend
  crash-looped and needed no metric to be noticed. `ResilientRedisMessageListenerContainer` makes
  that survivable, and a fan-out that retries forever without ever subscribing is otherwise
  indistinguishable from a healthy one — the backend is up, healthy and serving while a peer
  replica's changes never arrive. Bound to `isListening()`, **not** `isRunning()`: the latter reports
  the `started` flag, which upstream sets *before* the subscription can fail and which therefore
  reads 1 for a container subscribed to nothing. Backs `RedisFanoutUnsubscribed` (== 0 for 10m,
  warning).
- `basetool_keycloak_sync_fetch_failures_total` counter (untagged, `KeycloakService.fetchUsers`) and
  `basetool_scheduled_job_step_failures_total{task,step}` counter (`ScWikiScheduler.runStep`; `step`
  = the bounded `commodity`/`vehicle`/`item`/`blueprint`/`manufacturer` literal) both cover a
  handled failure at its owning step. The Keycloak roster fetch is swallowed to an empty list, so
  the user sync records `success`/0-items and a Keycloak Admin-API outage is indistinguishable from
  a legitimately empty roster (access-control-relevant — a stalled sync leaves departed users with
  their local roles). A failed SC-Wiki step is isolated so the other slices still apply, while the
  durable aggregate records `FAILED` and the source sweep also fails. These counters back
  `KeycloakSyncFetchFailing` and `ScWikiStepFailing`; catalogue outcome and freshness gauges remain
  the canonical signal for complete application.
- `basetool_account_deletion_keycloak_failures_total` counter (untagged,
  `DeletionRequestService.execute`) covers the third swallowed failure of that kind, and the
  one nothing could see at all. An Art. 17 erasure commits its local half first and deletes
  the Keycloak user last (REQ-SEC-026, ADR-0111); when that last step throws, the account has
  no local row left, so it cannot appear in `basetool_users_pending_deletion_count` — that
  gauge counts the opposite orphan. The half-finished account erasure is specified by [REQ-SEC-059](security-and-access.md).
  The erasure register (REQ-DATA-048) refuses the surviving
  account's tokens, the roster sync no longer re-creates its row, and the daily
  `erasure_register` job deletes it. Backs `AccountErasureKeycloakDeleteFailed` (any occurrence
  in 24 h, warning) and is paired with an `ACCOUNT_DELETION_KEYCLOAK_DELETE_FAILED` audit row
  carrying the account id the Keycloak console needs.
- `basetool_erasure_register_pending_count` gauge (identity, `IdentityBusinessGauges`) counts the
  deleted accounts of the erasure register that have an account row again — after a database
  restore, until the `erasure_register` job deleted them (REQ-DATA-048). Backs
  `DeletedAccountsBack` (above zero for 30 minutes, warning); the restore runbook keeps the
  frontend and ingest stopped until it reads zero.
- `basetool_admin_registration_auto_activated_total` counter (untagged,
  `UserReconciliationService`, the login path) counts every bootstrap Admin grant at login
  (REQ-SEC-088), to a brand-new row as to an existing account — the REQ-SEC-017 bootstrap
  carve-out, which is the one way an account gains full authority with no admin decision behind
  it. The roster sync grants nothing, because it writes no role. Untagged because the callsign would be unbounded and PII (REQ-OBS-004);
  who it was is in the ROLE audit trail. Backs `AdminAccountAutoActivated` (any occurrence in
  24 h, warning; added 2026-09-17).
- `basetool_admin_otp_marker_writes_total{action,outcome}` counter (`KeycloakAdminOtpMarker`,
  `action` `grant` / `revoke`, `outcome` `success` / `failure`) counts every account whose realm
  role `Admin`, the admin-OTP marker, is brought in step with the Basetool's `Admin`, `success` also
  when the account was in step without a write (REQ-SEC-082); `basetool_admin_otp_marker_drift`
  gauge holds the `Admin` holders the last roster sync could not map the marker to. Both back
  `AdminOtpMarkerOutOfStep` (a failed call within 26 h or an admin left without the marker, for 30
  minutes, warning), because an admin without the marker is not asked for a second factor.
- `basetool_user_role_changes_total{role,action}` counter (`RoleChangeRecorder`, `role` bounded by the
  five assignable roles, `action` `assigned` / `withdrawn`) counts every role written in the Basetool,
  the bootstrap grant and the KRT Member an approval grants included (REQ-SEC-088); who and whom is in the ROLE audit trail. A panel on
  `07-basetool-operations.json` charts it per role and action.
- `basetool_notification_muted_total{notification_type}` counter (`NotificationMuteService`, bounded by
  the notification types) counts the recipients the engine dropped because they muted the type
  (REQ-NOTIF-027); a panel on `07-basetool-operations.json` charts it per type. Added with issue
  #2414.
- `basetool_notification_timed_produced_total{kind}` counter (`NotificationTimedRunner`, one series
  per `TimedNoticeProducer`, bounded by the number of producers) counts the notices the one-minute
  time-based producer raised (REQ-NOTIF-026). The producer is the `notification_timed` scheduled
  job; `NotificationTimedStale` (> 15 min, warning) fires when it stops succeeding, and a panel
  on `07-basetool-operations.json` charts the notices raised per hour by kind. Added with issue
  #2414.
- `basetool_notification_created_total{notification_type}` counter (`NotificationCreationService`,
  bounded by the notification types) counts the inbox rows written; `NotificationCreationFlood` (> 2000
  in 15 min, warning) fires on a runaway producer (REQ-NOTIF-029).
- `basetool_notification_executor_rejected_total` counter (untagged, `BackpressureRejectedExecutionHandler`)
  counts the after-commit notification callbacks the executor refused after its 30 s wait; each is a
  lost notice and `NotificationExecutorRejected` (any in 10 min, warning) fires (REQ-NOTIF-029).
- `basetool_notification_retention_deleted_total{kind}` counter (`read` / `unread`,
  `NotificationRetentionTask`) splits the inbox sweep's two windows, which its `items` total
  conflated. The halves are isolated from each other in the task, so one can be stuck while the
  other keeps deleting — and then only a split count shows it (REQ-NOTIF-009, added
  2026-09-17).

  Each of the four metrics this round added carries a panel on `07-basetool-operations.json`
  beside the erasure-queue stats, because an alert answers "is it broken now" and a panel
  answers "since when, and how often" — which is the question a `warning` that fires once a
  quarter actually raises. The enabled gauge sits under the last-success-age series on purpose:
  a job missing from **both** is switched off, not wedged.
- Frontend→backend seam (#1041 item 11): the frontend enables the `http.client.requests`
  percentile-histogram (same bounded 5ms..10s window as `http.server.requests`, so both stay on the
  same ~14 buckets) to drive a client-p95-vs-server-p95 overlay that separates "backend slow" from
  "frontend slow". The already-exported resilience4j meters gain two leading-indicator alerts —
  `BulkheadNearSaturation` (< 5 free bulkhead slots for 10m) and `RetryRateElevated`
  (`successful_with_retry` > 0.2/s for 10m) — that fire before `circuit_open` / `bulkhead_full`, i.e.
  before users fail; plus a backend-call resilience row on `03-spring-apps.json` and a
  frontend-usage row (`basetool_active_sessions`, `basetool_mission_presence_missions`) on `07`.
  The gateway's four-slot `catalogPublic` bulkhead uses a threshold of at most one free slot
  for 10 minutes (REQ-OBS-027). The separate `ExchangeLargeChangeSetsBusy` alert covers
  `exchangeLargeChangeSets`.
- Read-amplification fan-out (#1128): a derived panel on `03-spring-apps.json` plots the
  frontend→backend fan-out ratio —
  `sum(rate(http_client_requests_seconds_count{application="basetool-frontend"}[5m])) /
  sum(rate(http_server_requests_seconds_count{application="basetool-frontend"}[5m]))`, the outbound
  backend calls per inbound frontend request — and `FrontendBackendFanoutHigh` (`apps.yml`) warns on
  a sustained step change (> 10 for 15m, an intentionally generous initial baseline). It catches a
  per-render read-amplification regression (a page/fragment that lost its read-gating and fans out
  into N backend GETs, the pre-ADR-0078 mission-page failure mode) early, before the lagging
  `HikariPoolPending` / `HttpLatencyP95High` fire. Coarse by design — the frontend also serves
  static assets / polls with no backend call, diluting the average down — so it is a regression
  tripwire, not a precise per-route SLO.
- JVM/Hikari depth (#1041 item 12, all Actuator-exported): `HikariConnectionTimeouts` (every
  `hikaricp_connections_timeout_total` increment is a request that waited ~30s for a pool slot and
  threw — can hide below `HikariPoolPending`'s window), `JvmFileDescriptorsHigh`
  (`process_files_open_files` > 85% of max — FD leaks kill a JVM with confusing symptoms),
  `JvmThreadsHigh` (`jvm_threads_live_threads` > 1638 = 80% of the container's hardcoded 2048 `pids`
  cap — at the cap the JVM throws `OutOfMemoryError: unable to create native thread` regardless of
  heap/RAM headroom, the 2026-07-09 native-thread exhaustion root cause; no JVM/Micrometer metric
  exports the cgroup pids limit so the cap is hardcoded, and the cgroup-level `ContainerPidsHigh`
  companion (REQ-OBS-014, below) catches the non-JVM tasks this JVM-only gauge cannot see — unreaped
  child-process zombies and virtual-thread OS carriers) and
  `JvmGcOverheadHigh` (`rate(jvm_gc_pause_seconds_sum)` > 20% — GC thrash degrades latency before
  `JvmHeapHigh`'s 90% trips). No metaspace rule (nonheap max is often -1 → NaN). Deepened
  `03-spring-apps.json`: per-pool heap, GC pause max by action/cause, thread states, open FDs vs max,
  per-app CPU.
- Request concurrency (FE-PERF-07, 2026-09-22): the `03-spring-apps.json` "In-flight Requests"
  panel plots `sum by (application) (http_server_requests_active_seconds_count)` — the active count
  of Spring MVC's `http.server.requests` long-task timer, which Spring Boot creates only with
  `management.metrics.observations.include-active-long-task-timer: true` (set in all three apps;
  without it the panel goes empty with no error). It replaced "Tomcat Busy Threads": all
  three apps run Tomcat on virtual threads (`spring.threads.virtual.enabled`), which gives the
  connector an external `VirtualThreadExecutor`, so `tomcat_threads_*` read a constant `-1` and
  `server.tomcat.threads.max` / `min-spare` had no effect. Those keys and the Tomcat MBean registry
  (`server.tomcat.mbeanregistry.enabled`, enabled only to feed that panel) are gone;
  `accept-count` / `max-connections` act before the executor and stay. `ManagementPortIsolationTest`
  pins the executor type (backend and frontend) and the gauge's presence (all three apps).
  **No histogram on the in-flight timers** (owner decision 2026-09-23): the
  `percentiles-histogram[http.server.requests]` key matched the derived `.active` long-task timer
  by prefix and exported about fifty `_bucket` series per label set that nothing read. A
  more specific `[http.server.requests.active]: false` (backend, frontend, ingest; the frontend also
  `[http.client.requests.active]: false`) switches it off for those timers alone; without a
  histogram the timer is a summary whose `_count` is the number of in-flight requests, which is the
  series the panel reads. The latency histograms are unchanged. `ManagementPortIsolationTest`
  asserts no `http_server_requests_active_seconds_bucket` while `http_server_requests_seconds_bucket`
  is still exported.
- `basetool_http_error_total{code}` counter at the `GlobalExceptionHandler` 409/401/403 methods
  (`OPTIMISTIC_LOCK` = optimistic-locking regression indicator, `PESSIMISTIC_LOCK` = a lock wait
  that ran into its bound (REQ-DATA-009) or a deadlock, `QUERY_TIMEOUT` = a write the general query
  timeout ended, `UNAUTHENTICATED`, `ACCESS_DENIED`; the answer to a `QUERY_TIMEOUT` is
  `409 PESSIMISTIC_LOCK` too, so no 5xx shows it, but it is counted under `QUERY_TIMEOUT` alone. Both
  series exist at zero from the start, so that `BackendLockWaitsEnded` and
  `BackendWriteQueryTimeouts` (both `warning`) fire on each one within 15 minutes; a read that meets
  the query timeout stays a `500`) plus two filter-level codes that bypass the advice and are
  incremented directly at their servlet-filter reject site: `SERVICE_UNAVAILABLE`
  (`IdentityProviderUnavailableFilter`, an unreachable Keycloak JWKS re-mapped to a retryable 503,
  REQ-SEC-024) and `PENDING_APPROVAL` (`PendingApprovalAccessFilter`, the REQ-SEC-017 403 that
  refuses a `ROLE_PENDING_APPROVAL`-only user on every `/api/**` endpoint — a mass spike means the
  authorities converter / approval sync regressed and is 403ing legitimate users, backing
  `PendingApprovalBlockSpike`). "One non-double-counted increment site" therefore holds per code, not
  per handler. The ingest gateway emits the same metric name with the `SERVICE_UNAVAILABLE` code from
  its own filter; the `application` common tag distinguishes the module. `NO_ROLE` (REQ-SEC-053) is
  incremented at the same filter, but is **not** what its alert reads — see the subject gauge below.
  `PAGE_SIZE_TOO_LARGE` left the bounded `code` set with `AnonymousPageSizeFilter` (ADR-0159).
- `basetool_norole_refused_subjects` gauge — the distinct subjects `PendingApprovalAccessFilter`
  refused with `403 NO_ROLE` in a rolling 15-minute window (REQ-SEC-053), and the series
  `NoRoleBlockSpike` alerts on. Untagged, so it stays one bounded number; per process, so it is read
  with `max()` and never `sum()`, or a subject refused on two instances counts twice. **Subjects and
  not the refusal rate**, for the reason `basetool_terms_refused_subjects` was built the same way: a
  rate cannot separate one member's polling tab from a locked-out membership, and the event this one
  exists for — a realm-side role rename — happens at 03:00 when the request rate is near zero.
- `basetool_audit_events_total{domain}` counter at the single `AuditService.record` choke point
  (`domain` = the `AuditDomain` values, including `MARKET` since the Materialbörse; the two
  `JOB_ORDER_EXTERNAL_ASSIGNEE_*` events of REQ-ORDERS-047 and `JOB_ORDER_MONEY_*` events count under
  `JOB_ORDER`; the three mission-template lifecycle events count under `MISSION`, REQ-MISSION-035).
  Mission creation with copied planning rows uses the existing mission and child event types
  (REQ-MISSION-037). Template choices and preview use the standard authenticated request and
  backend client telemetry.
  Order IDs, holders, amounts and submitted terms stay out of metric labels.
  Financial correction, holder identity maintenance and each recorded purpose reassignment leg count
  under the same `JOB_ORDER` domain. Targeted movement and correction notices use the existing
  bounded notification-type counter. Authenticated settlement and correction routes use the existing
  HTTP observations. A terminal order's settlement indication is derived from its money view. The
  order keeps its existing lifecycle status and queue metric labels. Silence
  detection is two-tier: `AuditSilenceAnomaly` (no audited mutation anywhere for 5 d while the
  backend is up) plus, since #1041 item 10, `AuditDomainSilenceAnomaly` (a single domain silent for
  **30 d** while others stay active — the domain-lost-its-wiring failure mode the global sum masks).
  Seven domains are excluded from the per-domain rule and never notify at any horizon:
  `PERSONAL_INVENTORY`, `MARKET`, — since 2026-08-16 — `ROLE`, — since 2026-09-26 — `HANGAR` and
  `BLUEPRINT`, — since 2026-09-27, by owner decision — `CONNECTED_APPS`, whose registry changes
  are rare admin actions like `ROLE`'s and are announced by `ExchangeRegistryChanged` anyway, and
  `SUPPLY` (REQ-SUP-017), which stays silent while its feature switch is off. *(Production over 180 days before 2026-09-26, read-only: ship changes happened on 40 days with one
  pause of 15.1 days, blueprint changes on 64 days with a longest pause of 10.9 days — a 14-day
  window would fire on the hangar on an ordinary quiet stretch.)* `ROLE` covers
  role/membership admin, Kommando groups and user deletion, all admin actions rather than daily
  traffic, so a fortnight without one is an ordinary quiet period; while it was still alerted it
  fired through every such period and, the condition being a level rather than an event, re-notified
  on the Alertmanager `repeat_interval` until somebody changed a role. Their volume is reviewed on
  the operations dashboard's per-domain tables (30 d and 60 d) instead of paged — a deliberate
  trade of coverage for signal. Everything not named there is alerted, so a newly added
  `AuditDomain` is covered by default and exempting one is a deliberate edit rather than an
  omission. The rule, its exclusions and the `up` guard are pinned by promtool unit tests in
  `monitoring/prometheus/tests/audit_domain_silence_alerts_*_test.yml`. **All three silence rules
  carry `keep_firing_for: 15m`** (since 2026-09-11): `for:` delays a fire and never a resolve, so a
  restart window — a release apply or health heal of `deploy.sh`, or a `backup.sh --quiesce` run
  (REQ-OPS-009) — empties the `and on() (up == 1)` conjunction for one to three minutes, resolves all
  three on the spot and re-fires them a full `for:` later. Without the hold that is a RESOLVED and a
  FIRING notification for **every window** for as long as the underlying silence lasts (every night
  while the nightly backup still stopped the writers), and no Alertmanager `repeat_interval`
  suppresses it because neither mail is a repeat. The hold was chosen
  over relaxing the guard to `max_over_time(up[15m]) == 1`, which would also let the alert newly fire
  *during* a real outage — the one case the guard exists to prevent; a sustained outage still
  resolves the alert once the hold expires. Both the hold and its limit are pinned in
  `monitoring/prometheus/tests/audit_silence_quiesce_flap_test.yml`, which samples at 1 m because a
  one-minute gap cannot be expressed on that other file's hourly grid. Item-order production
  bookings need no dedicated meter — `JOB_ORDER_PRODUCTION_BOOKED` and
  `INVENTORY_CONSUMED_BY_PRODUCTION` roll into the existing `JOB_ORDER` and `INVENTORY` domain
  counts (REQ-ORDERS-025).
  Material promises, explicit provision credit, connected correction and participation ending
  likewise use the existing `JOB_ORDER` audit domain; their physical Inventory effects use
  `INVENTORY` (REQ-ORDERS-024). `JOB_ORDER_PARTICIPATION_ENDED` therefore appears in the same
  domain-wide operations panels and silence rule without a new label or exception. The audit
  counter counts calls to `AuditService.record`, including attempts whose surrounding transaction
  later rolls back; persisted audit rows remain transactional. It is not a committed quantity or
  performance meter. HTTP authorization/version refusals retain the existing bounded error
  counters. Committed peer invalidations and grouped material notices use the existing Live and
  notification meters; cause replay, rollback and true no-ops create no extra notice or refresh.
  `NotificationFlood` already includes every notification type, including
  `MATERIAL_CONTRIBUTIONS_CHANGED`. No order, unit, material, receipt identity or quantity becomes
  a metric label. Public `NotificationCauseIntegrationTest`,
  `MaterialContributionEffectsIntegrationTest`, `MaterialClaimNoOpIntegrationTest` and
  `JobOrderProductionResourcePlanningIntegrationTest` establish the corresponding committed,
  replay/no-op and stock-only effects.
- **`client_id` on the two exchange request counters** (`refused_total`, `relay_total`): the
  registry client id when the registry lists the token's `azp`, otherwise `unregistered`,
  `unknown` while the registry cannot be read, and `none` before a token names a client (and on
  the zero registrations). The label is bounded by the registry, never by what a caller sends. The
  operations dashboard shows both per client beside the budget, and `ExchangeClientRefusalsSpike`
  (warning, 10 m) fires when one registered client is refused more than 30 times in 15 minutes for
  anything but its own limits and busy slots (`rate_limited`, `quota_exceeded`,
  `idempotency_in_progress`, `relay_busy`, `daily_cap`, `exchange_slot_busy`) (REQ-XCH-028).
- `basetool_exchange_clients{status}` gauge (backend) — the registry clients per status (`ACTIVE`,
  `SUSPENDED`), registered at zero for both. It is refreshed from the registry snapshot the mirror
  sync already reads — at startup, by the 60-second reconcile and after every committed registry
  change — so a scrape never queries the database; while the mirror is disabled it moves only on
  registry changes. Shown on the Exchange dashboard (REQ-XCH-028).
- `basetool_exchange_registry_mirror_age_seconds` gauge (ingest) — the seconds since the gateway
  last read the registry mirror successfully, `NaN` before the first read. The gateway reads the
  mirror every 30 seconds on its own (`ExchangeRegistryMirrorAge`,
  `app.exchange.registry-refresh-interval`), so the gauge does not depend on exchange traffic. It
  is deliberately not the age of the document's `writtenAt`: the backend rewrites the mirror only
  when the registry changes, so that timestamp dates the last change, not the mirror's health.
  `ExchangeRegistryMirrorStaleAtGateway` (warning, 10 m) fires above 300 s — or on `NaN` more than
  5 minutes after the gateway started — only while the backend's
  `basetool_scheduled_job_enabled{task="exchange_registry_reconcile"}` is 1, i.e. while the mirror is
  enabled (`exchange_mirror_age_alerts_test.yml`, REQ-XCH-003, REQ-XCH-028).
- **The Exchange dashboard** (`15-exchange.json`, uid `basetool-exchange`) shows every exchange
  metric per client through a `client_id` variable — traffic and relay outcomes, refusals by reason,
  writes, removals, mass changes staged and confirmed, undo, installations, account checks, the Redis
  budget, the registry clients and the mirror age — plus a Loki panel of the gateway's log lines
  filtered by the `client_id` structured metadata. The operations dashboard keeps its cross-client
  exchange panels.
- `basetool_ingest_gate_enforcing` is **not** extended to the exchange gates (owner decision
  2026-09-27): it reports gates that can run audit-only, and the exchange gates cannot be switched
  off, so a posture gauge would be constantly 1 and say nothing.
- `basetool_ingest_exchange_refused_total{reason,client_id}` counter — every exchange request the gateway
  refused, by its problem code in snake case — `dpop_required`, `dpop_invalid`, `dpop_proof_limit`,
  `unauthenticated`, `not_found`, `registry_unavailable`, `exchange_disabled`, `client_not_allowed`,
  `client_suspended`, `installation_revoked`, `client_revoked`, `scope_missing`,
  `client_version_unsupported`, `rate_limited`, `quota_exceeded`, `service_unavailable`,
  `idempotency_key_missing`, `idempotency_key_reused`, `idempotency_in_progress`,
  `exchange_budget_exhausted`, `relay_busy`, and for the trade routes `daily_cap` (the gateway's cap
  on job starts) and `exchange_slot_busy` (the backend's busy search slot, counted by the relay;
  REQ-TXCH-020) — registered at zero (REQ-XCH-028).
  `basetool_ingest_exchange_mass_changes_staged_total{client_id}` counts change sets the
  mass-change guard held back and the gateway staged for the member's confirmation (REQ-XCH-021;
  panel 74 of the operations dashboard).
  `basetool_ingest_exchange_mass_changes_repeated_total{client_id}` counts byte-identical resends of
  a held batch that still waited for the member, which the gateway answered with the same link and
  never relayed, so the backend's `outcome="held"` counts distinct held batches; registered at zero,
  and `ExchangeHeldBatchResent` (warning, 5 m) fires above 10 of one client in an hour
  (REQ-XCH-021, ADR-0281; `exchange_write_alerts_test.yml`; the Exchange dashboard's mass-change
  panel).
  `basetool_ingest_exchange_idempotent_replays_total` counts writes answered from the idempotency
  cache; `basetool_ingest_exchange_budget_used_ratio` is the total byte budget's use at the last
  measurement, and `ExchangeBudgetHigh` (warning, 10 m) fires above 0.8 (REQ-XCH-020, REQ-XCH-023).
  `basetool_ingest_exchange_store_conflicts_total{step,outcome}` counts the gateway's optimistic
  Redis transactions that met a changed key — `aborted` per discarded attempt, `exhausted` per step
  that gave up and answered `503` — and `ExchangeStoreStepsExhausted` (warning, 5 m) fires when one
  step gave up more than five times in ten minutes (ADR-0389;
  `exchange_store_conflicts_alert_test.yml`).
  `basetool_ingest_exchange_client_budget_used_ratio{client_id}` is one client's use of its own
  budget at its last write, labelled with the admitted request's registry client id, so the
  registry bounds it; `ExchangeClientBudgetHigh` (warning, 10 m) fires above 0.8 of it, which the
  total's alert cannot while one client's 64 MiB are half of the 128 MiB
  (`exchange_client_budget_alert_test.yml`; panel beside the total's on the Exchange dashboard).
  The normal DPoP nonce challenge (`use_dpop_nonce`) is not counted as a refusal: it is the
  protocol's first round trip and stays counted on the auth-failure counter; a reason of its own
  would break this counter's rule that the reason is the answer's code (load test of 2026-09-28,
  finding 6). `ExchangeRegistryUnreadableAtGateway` (warning,
  5 m) fires while the gateway fails closed on `registry_unavailable`.
- `basetool_ingest_exchange_scope_transition_uses_total{client_id,route}` counter — every
  `catalog/resolve` (`route="resolve"`) and `catalog/locations` (`route="locations"`) the gateway
  admitted only because the catalogue scope transition still runs: the client held another
  exchange capability but not the catalogue domain's read scope. Registered at zero per route with
  `client_id="none"`. `basetool_ingest_exchange_scope_transition_end_timestamp_seconds` gauge holds
  the configured end (`app.exchange.scope-transition.end`).
  `ExchangeScopeTransitionEndingInUse` (warning, 1 h) fires per client that used the transition in
  the last day while the end is less than 14 days away (REQ-CATX-028;
  `exchange_scope_transition_alert_test.yml`; panels 52 and 53 of the Exchange dashboard).
- `basetool_ingest_auth_failures_total{reason,path_scope}` carries `path_scope` (`exchange`,
  `other`) so the exchange's
  failures stay apart from scanner noise elsewhere, and four reasons:
  `invalid_dpop_proof`, `use_dpop_nonce` (the normal first round trip, never alerted),
  `dpop_proof_limit` for an exchange proof over its member's cap, answered `429 DPOP_PROOF_LIMIT`,
  and `dpop_store_full` for an exchange proof refused by a full replay store, answered
  `503 SERVICE_UNAVAILABLE`; neither of the last two is alerted as a failing proof.
  `IngestAuthFailureSpike` and `IngestUnauthenticatedFlood` alert per scope;
  `ExchangeDpopProofsFailing` (warning, 15 m) fires on sustained refused exchange proofs
  (REQ-XCH-006). `ExchangeDpopProofLimitSustained` (warning) fires when the `dpop_proof_limit`
  rate over 10 minutes stays above 0.05/s (3 a minute) for 15 minutes: a single burst stays in the
  10-minute window for at most 10 minutes, so it cannot hold the condition for 15, while a client
  that ignores `Retry-After` or keeps a member at its cap can (owner decision 2026-09-28;
  `exchange_dpop_proof_limit_alert_test.yml`).
- `basetool_ingest_dpop_replay_refused_total{path_scope,reason}` counter — DPoP proofs the gateway's
  `jti` replay cache refused, per path scope (`exchange` / `other`; `legacy` until 2026-09-28) and
  reason: `replayed` (the
  `jti` was used before), `member_cap` (the member already holds its live-proof cap) or `full` (the
  scope's cache holds its total cap), registered at zero. On the exchange scope a `member_cap`
  refusal counts as `dpop_proof_limit` on the auth-failure counter and a `full` one as
  `dpop_store_full` (also `service_unavailable` on the exchange refusal counter and
  `SERVICE_UNAVAILABLE` on `basetool_http_error_total`, which `IdentityProviderUnavailable`
  subtracts again by the `dpop_store_full` rate, so a full store raises only
  `IngestDpopReplayCacheFull`; owner decision 2026-09-28, `identity_provider_unavailable_test.yml`);
  every other refusal as `invalid_dpop_proof`. `IngestDpopReplayCacheFull` (warning)
  fires on any `full`, because then every proof of that scope is refused (REQ-XCH-006). Shown per hour by path scope and reason
  on the Exchange dashboard (under the gateway refusals) and on the operations dashboard (under the
  ingest auth failures); the metric carries no client, so the Exchange dashboard's `client_id`
  variable does not filter it.
- `basetool_ingest_exchange_relay_total{outcome,client_id}` counter — every admitted exchange request the
  gateway relayed: `ok` (a usable answer the gateway passed on), `refused` (the backend refused with
  a code of the exchange error registry, passed on to the client), `failed` (answered `502
  BACKEND_RELAY_FAILED` — including a backend that cannot be reached, an open circuit breaker and a
  missing gateway token) or `answer_contract_broken` (a 2xx answer that broke its response schema or
  carried a property the schema does not declare, answered `502 BACKEND_RELAY_FAILED`; REQ-XCH-050),
  registered at zero. A usable answer counts once, as `ok` or `answer_contract_broken`, after the
  gateway checked its contract; on a draft route that is the draft result, and a draft the gateway
  refuses after the relay (too large, budget, staging) counts as neither. `ExchangeRelayFailing` (warning) fires on more than three failures
  in 15 minutes (REQ-XCH-011, REQ-XCH-028); `ExchangeAnswerContractBroken` (warning) fires per
  `client_id` on any broken answer, including a client's first, whose series starts at one; its WARN
  line `Exchange answer breaks` names the schema, the route and the JSON Pointers, never a value. A
  large change set refused for want of a slot is not relayed and not counted here but as
  `relay_busy` on the refusal counter.
- `basetool_ingest_exchange_catalog_requests_total{client_id,domain,variant,outcome}` counter —
  every catalogue read (entry point and snapshot pages, REQ-CATX-014) by outcome: `ok`,
  `not_modified`, `rate_limited`, `quota_exceeded`, `expired` (410 for a retired version),
  `not_found`, `not_ready` (503 before the first snapshot) and `failed`; `variant` is `member`.
  Registered at zero with `client_id="none"` per domain and outcome.
  `basetool_ingest_exchange_catalog_transfers_total{client_id,domain}` counts the transfers charged
  to the daily quota (snapshot transfers and `resolve`, refunded transfers not), and
  `basetool_ingest_exchange_catalog_bytes_total{client_id,domain}` the body bytes of reads answered
  200. `ExchangeCatalogLimitSustained` (warning) fires per `client_id` when more than 10 catalogue
  reads an hour are refused `rate_limited` or `quota_exceeded` for two hours; the Exchange
  dashboard's *Catalogue requests* row shows all three. No label carries the member, its pseudonym,
  a version or a page.
- The exchange relay's own Resilience4j circuit breaker `exchange` and its bulkhead
  `exchangeLargeChangeSets` (four change sets of more than 100 ops at once, REQ-XCH-023) report
  through `resilience4j_circuitbreaker_state{application="basetool-ingest",name}` and
  `resilience4j_bulkhead_{available,max_allowed}_concurrent_calls`, which the gateway binds itself
  (`Resilience4jMetricsConfig`, as the frontend does). `CircuitBreakerOpen` covers it by its `name`
  label *(the extractor relay's `backend` breaker is removed since 2026-09-28)*;
  `BulkheadNearSaturation` leaves `exchangeLargeChangeSets` out, and `ExchangeLargeChangeSetsBusy`
  (warning) fires instead when more than 30 sets are refused `relay_busy` in 15 minutes for
  15 minutes (`exchange_relay_capacity_alerts_test.yml`). The Exchange dashboard's *Relay
  capacity* row shows the slots in use, the busy refusals and any breaker that is not closed.
- *Removed 2026-09-28 (#2092 step 9):* `basetool_ingest_legacy_endpoints_enabled` and
  `basetool_ingest_legacy_gone_total`, which reported the legacy switch and its `410` refusals, went
  with the `/v1` routes (REQ-XCH-033), and so did the operations dashboard's panel 71.
- `basetool_exchange_departures_total{outcome}` counter — a departed member's exchange access
  ended in full (`done`) or in part (`failed`), registered at zero; `ExchangeDepartureIncomplete`
  (warning) fires on any failed one, since the step is not retried (REQ-XCH-008).
- `basetool_exchange_account_checks_total{outcome}` counter — exchange account checks by answer
  (`match` / `mismatch` / `unknown`), registered at zero and shown per day beside the disconnects;
  a rising `mismatch` share means clients see alt accounts (REQ-XCH-031).
- `basetool_exchange_writes_total{client_id,resource,outcome}` counter — ops external clients sent to
  the member's synced data and to the org stock, by registered client, resource (`blueprint` /
  `stock` / `ship` / `org_stock` / `refinery_order` / `loaner`, `refinery_order` for the
  refinery-order writes of REQ-XCH-052 and their undo, `loaner` for the loaner change sets of
  REQ-XCH-060, `loadout` and `loadout_note` for those of REQ-LXCH-006 and REQ-LXCH-007) and outcome (`applied` / `unchanged` / `unmatched` / `ambiguous` /
  `rejected`), plus `held` per change set the mass-change guard held back, an org-stock set once however
  many of its pools are over the threshold, and `replayed` per org-stock change set repeated under its
  key and answered with the first result; shown per day on panel 80 of the operations dashboard
  (REQ-XCH-015…-017, REQ-XCH-021, REQ-XCH-045, REQ-XCH-046). `ExchangeGuardStorm`
  fires when more than 10 distinct batches of one client are held in an hour (a resend of a batch
  that still waits for the member never reaches the backend, ADR-0281), `ExchangeOrgStockRejectionSpike`
  when more than 50 of one client's org-stock ops are rejected in an hour.
- `basetool_exchange_org_stock_pages_total{client_id}` counter — org-stock snapshot and feed pages
  the backend served, by registered client; shown per hour on the „Exchange" dashboard beside the
  DPoP replay refusals. A steep rise is a client polling too often or re-reading the snapshot
  instead of following the feed (REQ-XCH-042).
- `basetool_exchange_catalog_snapshot_builds_total{domain,outcome}` counter — catalogue snapshot
  builds per domain (`manufacturers`, `items`, `blueprints`, `commodities`,
  `blueprint-pools`, `contracts`, `contract-scenarios`, `factions`, `ships`, `loadouts`,
  `starmap`, `shops`) and outcome (`new_version`, `unchanged`, `failed`), counted by
  `ExchangeCatalogMetrics` each time
  `exchange_catalog_snapshot_build` runs (every 15 minutes, REQ-CATX-006), registered at zero
  for every domain and outcome so the first failure shows in `increase()`. The job's staleness
  is covered by `ScheduledJobStale`; `ExchangeCatalogSnapshotBuildFailing` (warning, 15 m)
  fires when a domain fails at least twice in an hour.
- `basetool_exchange_catalog_snapshot_version{domain,variant}` gauge — the current snapshot version
  of each catalogue domain and variant (`member`, `public`; the member-only `shops` only
  `member`, REQ-CATX-027); `0` until the first build (REQ-CATX-005).
- `basetool_exchange_catalog_page_bytes_max{domain}` gauge — the body size of the largest current
  page of a catalogue domain over both variants, against the 1 MiB page cap (REQ-CATX-005).
  `ExchangeCatalogPageNearRelayCap` (warning, 15 m) fires above 1.5 MiB, 75 % of the ingest
  gateway's 2 MiB relay cap (`app.ingest.max-payload-bytes`); it guards a raised page cap.
- `basetool_exchange_catalog_snapshot_checked_timestamp_seconds{domain}` gauge — epoch seconds of
  the start of the domain's last build tick that did not fail; `0` before the first.
- `basetool_exchange_catalog_source_changed_timestamp_seconds` gauge — epoch seconds of the later of
  the latest applied P4K import and the last P4K correction change, read through
  `CatalogueFreshnessReader` on every build tick; `0` before the first applied import.
  `ExchangeCatalogSnapshotStale` (warning, 15 m) fires when a domain's checked time stays before
  the catalogue's last change for over an hour, and stays silent while no change is known
  (`exchange_catalog_snapshot_alerts_test.yml`, REQ-CATX-012). The four catalogue meters are shown
  in the row „Catalogue" of the „Exchange" dashboard: versions by domain and variant, builds per
  hour by outcome, the largest page against the 1 MiB and 2 MiB lines, and the checked and changed
  ages.
- `basetool_exchange_hangar_reads_total{client_id,route}` counter — hangar pages the backend served
  through the exchange, by registered client and route (`ships`: the snapshot and the feed of the
  member's own ships; `loaners`: those of the member's loaners, REQ-XCH-058; `loadouts`: those of
  the member's loadouts, REQ-LXCH-003; `loadout_resolved`: one resolved loadout, REQ-LXCH-004;
  `loadout_notes`: the private notes of one loadout, REQ-LXCH-007; `loadout_shared`: a loadout
  opened by its share code, REQ-LXCH-009; `loaner_matrix`: the
  loaner matrix, one per answer, REQ-XCH-059), counted by
  `ExchangeHangarMetrics`; shown per hour in the row „Hangar" of the „Exchange" dashboard. No
  alert: refusals stay with `basetool_exchange_gate_refused_total`, and a step after a ship type's
  status change or a catalogue trigger is the re-announcement of its ships or loaners
  (REQ-XCH-017, REQ-XCH-058). The loaner change log has no volume metric of its own.
- `basetool_exchange_write_refusals_total{client_id,resource,reason}` counter — what a client's change
  sets asked for and did not get, by registered client, resource as above and error-registry code: a
  refused loadout slot counts once, an op refused without naming slots once (REQ-LXCH-013); a dry run
  counts nothing. Those of the loadouts and their notes are shown per hour in the row „Hangar" of the
  „Exchange" dashboard. No alert: a refusal is an answer the client handles, and a client stuck on one
  shows as a steady line.
- `basetool_exchange_shares_created_total{client_id}` counter — loadout shares a client started, by
  registered client, counted after the commit; a share that ran already does not count
  (REQ-LXCH-009). Shown per hour in the row „Hangar" of the „Exchange" dashboard. No alert: a
  sharing ban and the running shares are watched with the module `sharing`.
- `basetool_exchange_undo_total{client_id,resource,outcome}` counter — entries a member's undo of a
  client's writes, or an admin's bulk undo of it, restored or skipped (`restored` / `skipped`), by
  client and resource, the org-stock entries a Logistician's client wrote (`org_stock`) and the
  loaners (`loaner`, REQ-XCH-060) included;
  shown on the same panel 80 (REQ-XCH-022, REQ-XCH-034, REQ-XCH-046). The bulk undo runs
  themselves are the `exchange_bulk_undo` job above, shown per day by outcome on the „Exchange"
  dashboard; `ExchangeBulkUndoFailed` (warning) fires on a failed run within the hour.
- `basetool_exchange_mass_changes_confirmed_total{client_id,resource}` counter — held-back change
  sets members confirmed, by client and resource, the org stock included (`org_stock`); shown on
  panel 80 beside the gateway's staged count (REQ-XCH-021, REQ-XCH-046).
- `basetool_exchange_removals_total{client_id,resource}` counter — removals clients committed to
  members' entries, every org-stock book-out, sale and move into another pool (`org_stock`) and
  every loaner hide (`loaner`) included, counted by the journal after commit; `ExchangeRemoveSpike` fires above 100 an hour
  for one client (REQ-XCH-028).
- `basetool_exchange_installations_created_total{client_id}` counter — installations seen for the
  first time; `ExchangeInstallationSurge` fires above 20 an hour for one client when that is also
  more than three times its busiest hour of the seven days before the last day, so a growing
  audience raises its own baseline (REQ-XCH-007, REQ-XCH-028). `ExchangeUnknownClient` fires when the gateway keeps refusing tokens of a client the
  registry does not list (`basetool_ingest_exchange_refused_total{client_id="unregistered"}`).
- The `client_id` label of these backend counters is always a registered client, since only those
  pass the relay; they are not pre-registered at zero, as the clients are not known at start-up.
- `basetool_exchange_disconnects_total{kind}` counter — a member disconnecting one installation or
  a whole client (`installation` / `client`, REQ-XCH-008), registered at zero and shown per day on
  the operations dashboard. The relay's `exchange_installation_invalid` refusal joins
  `basetool_on_behalf_of_refused_total`.
- `basetool_exchange_gate_refused_total{reason}` counter for every exchange-layer request the
  backend's `ExchangeGate` refused (`not_relayed` / `switch_off` / `client_unknown` /
  `client_suspended` / `scope_missing` / `installation_revoked` / `client_revoked` /
  `revocations_unreadable` / `trade_route_switch_off` / `trade_route_not_permitted` /
  `further_scope_missing`), registered at zero. The gateway checks first, so a
  sustained rate means the two disagree: `ExchangeGateRefusing` (warning, 15 m). The alert leaves out
  the two reasons only the backend can decide, a member without the route tool's role and a body
  that needs a second scope (REQ-TXCH-001, REQ-TXCH-002). Each refusal of a
  relayed request answers the gateway gate's own code for it, which the relay passes to the client
  unchanged, so it is counted as the relay's `refused` outcome, not as `failed` (REQ-XCH-025). The relay's
  own refusals join `basetool_on_behalf_of_refused_total` as `forged_exchange_header`,
  `exchange_client_invalid` and `exchange_installation_invalid`; the first backs
  `ExchangeRelayHeaderForged` (warning, 15 m). Relayed exchange requests count under the external client in `basetool_api_client_requests_total`
  (REQ-XCH-010, REQ-XCH-028).
- `basetool_exchange_resolve_refs_total{kind,status}` counter, one per reference `catalog/resolve`
  answered (`kind` = `blueprint` / `item` / `material` / `ship_type`, `status` = `resolved` /
  `ambiguous` / `unmatched`), registered at zero for every pair. It shows how well external
  clients' references meet the catalogue; no alert, since an unmatched reference is the
  client's input, not a fault (REQ-XCH-012).
- `basetool_exchange_blueprint_bt_refs_total` counter, one per blueprint reference
  `catalog/resolve` received with the deprecated `bt` (a change set's references count too,
  since they resolve the same way), registered at zero and shown beside the resolutions on the
  operations dashboard. It watches the 90-day deprecation window of a blueprint's `bt`, which is
  removed once the line stays at zero; no alert (REQ-XCH-015, ADR-0343).
- `basetool_exchange_registry_changes_total{action}` counter, one per committed registry change
  (`action` = `created` / `updated` / `suspended` / `activated` / `switch_on` / `switch_off`, the
  bounded `ExchangeRegistryAction`), registered at zero for every action. It backs
  `ExchangeRegistryChanged` (warning, any increase in 10 m): every registry change is announced
  (REQ-XCH-003, REQ-XCH-028).
- `basetool_exchange_mirror_writes_total{phase,outcome}` counter for every attempt to bring the
  registry's Redis mirror in line (`phase` = `pre_commit` / `post_commit` / `rollback` / `startup` /
  `reconcile`, and `switched_off` for a start with mirroring off switching off a document left
  behind; `outcome` = `written` / `unchanged` / `failed`), registered at zero. It backs
  `ExchangeMirrorWriteFailed` (warning, a failure in 10 m held 5 m). The reconcile runs as the
  `exchange_registry_reconcile` scheduled job with the usual task metrics and its own
  `ExchangeRegistryReconcileStale` (no success for 10 m, only while the job's enabled gauge is 1).
  The operations dashboard shows both counters per hour.
- `basetool_material_exchange_active_count{status="ACTIVE"}` gauge sampled by
  `BusinessMetricsCollector` — the number of active Materialbörse offers on the board, spanning
  **both** offer kinds (material and item, REQ-MARKET-012), via `countByStatus(ACTIVE)`
  (REQ-MARKET-*, REQ-OBS-011). Counts only; the board never emits a per-offer, per-user, per-kind or
  location label.
- `basetool_material_request_open_count{status="ACTIVE"}` gauge sampled by the same collector — the
  number of active Materialbörse requests (Gesuche) on the board, spanning both request kinds
  (material and item, REQ-MARKET-015), via `MaterialExchangeRequestRepository.countByStatus(ACTIVE)`
  (REQ-MARKET-018, REQ-OBS-011). Counts only, equally label-frugal (no per-request/per-user/per-kind
  label). Requests reuse `AuditDomain.MARKET`, so they inherit the existing
  `AuditDomainSilenceAnomaly` exclusion — no alert change is needed.
- `basetool_supply_needs_total{event}` and `basetool_supply_donations_total{status}` counters in the
  supply services (`event` = raised, updated, paused, resumed, withdrawn, fulfilled; `status` = the
  state a donation reached), plus the gauges `basetool_supply_needs_open` and
  `basetool_supply_donations_pledged_open` sampled by `SupplyBusinessGauges`
  (REQ-SUP-017, REQ-OBS-011). Counts only; no unit, material or member label. The `SUPPLY` audit
  domain is excluded from `AuditDomainSilenceAnomaly`.
- `basetool_purchasing_deals_total{event}` counter (`event` = created, updated, cancelled, settled,
  delivery_recorded, delivery_accepted, delivery_rejected, delivery_closed, delivery_failed),
  `basetool_purchasing_tranches_total{kind,outcome}` counter (`outcome` = requested, confirmed,
  refused, cancelled) and the gauges `basetool_purchasing_deals_by_status{status}`,
  `basetool_purchasing_settlements_overdue`, `basetool_purchasing_paused` and
  `basetool_purchasing_delegates_active`, sampled by `PurchasingBusinessGauges`
  (REQ-PUR-018, REQ-OBS-011). Counts only; no partner, member, amount or deal label. The alert
  `PurchasingSettlementOverdue` fires when a settlement has been overdue for 3 days (covered by a
  promtool test); the `PURCHASING` audit domain is excluded from `AuditDomainSilenceAnomaly` like
  `SUPPLY`, and the operations dashboard gains the purchasing panels.
- `basetool_blueprint_alias_reviews_pending` gauge counts pending blueprint name proposals on the operations dashboard (REQ-INV-014). Each proposal awaits a human decision, so the queue has no time-based alert.
- `basetool_blueprint_import_fuzzy_budget_exhausted_total` counter, no labels — blueprint import
  previews (an upload or the exchange's blueprint draft) in which more entries needed the fuzzy
  search than the per-import budget allows, so the later ones were left unmatched for the member to
  pick by hand (REQ-INV-014). Registered at zero and shown per hour on the operations dashboard. No
  alert: the input is a member's own file, not a fault; a sustained rate points at crafted uploads
  or at clients whose names the catalogue no longer knows.
- The `CATALOGUE` audit domain (ADR-0346) is excluded from `AuditDomainSilenceAnomaly` as well;
  its admin mutations are rare, and a sync outage is reported by the sync monitoring instead
  (`audit_domain_silence_alerts_quiet_month_test.yml`).
- The `PATCH_CHANGE` audit domain ([REQ-PATCH-009](patch-change.md#req-patch-009--the-audit-area-patchwechsel))
  is excluded from `AuditDomainSilenceAnomaly` too: patch changes come a few times a year
  (`audit_domain_silence_alerts_quiet_month_test.yml`). The existing
  `basetool_audit_events_total{domain}` counts the domain without a new metric.
  A patch change's wipe ([REQ-PATCH-017](patch-change.md#req-patch-017--one-summary-event-per-affected-area))
  adds no metric either: its summary events count under their areas' domains, the pledges it
  withdraws count once each in `basetool_supply_donations_total{status="WITHDRAWN"}`, and the
  DB-sampled gauges (open pledges, active offers, stock levels below minimum) see its deletes.
- `basetool_patch_change_relocations_pending` gauge, sampled by the patch-change module's
  `BusinessGaugeSource` (`PatchChangeBusinessGauges`): the members still to relocate in the open
  home-location phase, `0` while none is open
  ([REQ-PATCH-028](patch-change.md#req-patch-028--the-gauge-of-pending-relocations)). A count only, no
  label. The operations dashboard `07-basetool-operations.json` shows it in the panel "Members still
  to relocate after a patch change"; there is no alert rule, because the phase ends by itself once
  everyone has chosen or an admin ends it.
- The `REPUTATION` audit domain ([REQ-REP-004](member-reputation.md#req-rep-004--the-audit-area-ruf))
  is excluded from `AuditDomainSilenceAnomaly`: members record a standing when they choose to, so a
  quiet month is normal (`audit_domain_silence_alerts_quiet_month_test.yml`).
- The `TRADE_ROUTE` audit domain ([REQ-TRADE-170](trade-routes.md#req-trade-170--saved-shared-and-unit-routes-the-switch-and-the-rating-admin-are-audited-in-trade_route))
  is excluded from `AuditDomainSilenceAnomaly`: the route tool's switch is off by default, so a quiet
  month is normal (`audit_domain_silence_alerts_quiet_month_test.yml`).
- The `LOADOUT` audit domain (REQ-LOADOUT-045) is excluded from `AuditDomainSilenceAnomaly` for the
  same reason: members change loadouts when they choose to.
- `basetool_reputation_standings` gauge, sampled by the reputation module's `BusinessGaugeSource`
  (`ReputationBusinessGauges`): the faction standings stored across all members
  ([REQ-REP-005](member-reputation.md#req-rep-005--privacy-erasure-and-monitoring)). A count only,
  no label. The operations dashboard `07-basetool-operations.json` shows it in the panel "Faction
  standings recorded by members"; there is no alert rule, because the number follows what members
  choose to record.
- `basetool_reputation_sharing_members` gauge, sampled by the same `ReputationBusinessGauges`: the
  members who show their standings to every org unit
  ([REQ-REP-008](member-reputation.md#req-rep-008--kartell-wide-sharing)). A count only, no label.
  The operations dashboard shows it in the panel "Members sharing their faction standings" beside
  the standings; there is no alert rule, because the number follows what members choose on their
  profile.
- `basetool_bank_audit_events_total{event_type}` counter at the single `BankAuditService.record`
  choke point (`event_type` = the bounded `BankAuditEventType` enum). The bank keeps a physically
  separate `bank_audit_event` table excluded from `AuditDomain`, so before #1041 item 10 the most
  sensitive audited area had **zero** volume signal; this counter is that signal — **counts only,
  never amounts, account numbers or holder identities** (REQ-OBS-006). It backs
  `BankAuditSilenceAnomaly` (the bank analogue of `AuditSilenceAnomaly`) and a bank-volume panel on
  the operations dashboard. `FUNDS_AUTHORISED` counts final debit-equivalent authorisations
  through the same bounded event type. The existing request count and age gauges include linked
  requests while they are pending.
- `basetool_ratelimit_rejections_total{bucket,key_source}` counter at the `RateLimitingFilter` reject
  branch (`bucket` = the rule name, or `global` for the umbrella `/api/**` budget), paired since
  #1041 item 19 with `basetool_ratelimit_requests_total{bucket}` bumped on **every** bucket
  evaluation, so rejections/requests is a rejection ratio (`RateLimitRejectionRatioHigh`) rather than
  429-only detection. The `key_source` tag (2026-08) is the bounded pair `forwarded` / `peer` and
  reports **which branch produced the bucket key** — a trusted-proxy `X-Forwarded-For` element or
  `getRemoteAddr()`. It exists because the log line no longer carries the client IP (REQ-OBS-004),
  and a sudden swing from `forwarded` to `peer` is the signature of an edge/proxy-trust
  misconfiguration that would silently collapse every caller onto one bucket. The address itself
  never becomes a label. The per-subject limiter (`SubjectRateLimitingFilter`, REQ-SEC-033) writes
  the same two counters with the bounded values `bucket="subject"` (writes and stream connects),
  `bucket="subject_export"` (the export carve-out, APPSEC-10) and one label per budget of single
  operations, so far `bucket="subject_measure"` (REQ-MAP-007) and `bucket="subject_map_filter"`
  (REQ-MAP-035); all are covered by the `by (application, bucket)` aggregation of
  `RateLimitRejectionRatioHigh` without a rule change.

- `basetool_api_client_requests_total{client_id}` counter (`ApiClientMetricsFilter`, A8) — one per
  authenticated `/api/**` request, keyed on the token's `azp` and bounded by
  `app.monitoring.api-clients.known-client-ids` plus the configured ingest gateways; anything else
  is `other` (`ApiUnknownClient`) and a token without the claim is `none`. Paired with
  `basetool_auth_failures_total{reason}` (`SecurityProblemResponseHandler`), the RFC 6750 bearer
  error code behind each 401 — the cause `basetool_http_error_total{code="UNAUTHENTICATED"}` counts
  but cannot name. Full rules, placement and the staged rules: REQ-OBS-018.
- `basetool_discord_precheck_total{outcome}` counter (`DiscordAccountExistenceController`, #1041
  item 19; `outcome` = `ok` / `unauthorized` / `disabled`). The endpoint sits outside `/api/**`, the
  rate limiter and the `basetool_http_error` funnel, so this is the only signal for secret-guessing
  (`DiscordPrecheckUnauthorizedSpike`) or a blank-secret config drift after a rotation
  (`DiscordPrecheckDisabledOnProd`); no PII, only the coarse outcome.

- `basetool_bank_ledger_integrity_violations{category}` gauge fed by the hourly integrity sweep
  (six `category` values; **any value > 0 is CRITICAL** — the ledger broke an invariant).

- Linked order money exposes the current waiting count, oldest waiting age, clarification count
  and local financial contradiction count as `basetool_job_order_linked_money_*` gauges. The
  technical failure counter counts infrastructure errors applying a synchronous linked outcome.
  These metrics carry no participant, order, account or payment dimensions. Routine approval
  waiting and clarification are visible on the operations dashboard. An alert fires for
  persistent contradictory order effects.
  `JobOrderLinkedMoneyMetricsTest` passed both sampling and technical-failure checks. It
  verifies waiting age, gauge reset, the failure counter and untagged meter registration.
  Prometheus 3.16.0 validated the business rule file and passed the linked-money alert test,
  including ordinary waiting, the 15-minute threshold and recovery.
  [Alert test](../../monitoring/prometheus/tests/job_order_linked_money_test.yml)
- `basetool_job_order_auto_enrollments_total{kind}` counter (`JobOrderAutoEnrollmentMetrics`,
  REQ-ORDERS-080; `kind` = `assignee_bank_deposit` / `assignee_money_commitment` / `staffel`)
  counts the committed automatic assignees and Staffel enrollments, every series registered at
  zero; a rolled-back trigger counts nothing. It carries no order, unit or account dimension. The
  operations dashboard shows the hourly increase per kind; it is a business trend, so no alert
  fires on it. `JobOrderAutoEnrollmentMetricsTest` pins the series and the commit-only counting.
- `basetool_job_order_integrity_violations{category}` gauge fed by the hourly `JobOrderIntegrityTask`
  (REQ-ORDERS-033; one `category` today, `item_line_blueprint_drift`). `> 0` means an ordered-item
  line's blueprint no longer produces the ordered item after an SC-Wiki re-point, so that order
  displays a **foreign recipe** as its material demand (`JobOrderItemBlueprintDrift`, warning — the
  data is wrong, not corrupt). The sweep logs one `ERROR` per drifted line carrying the order's
  display id, the ordered item and the blueprint's current output — catalogue names only, never the
  order's user-entered handle.

- Queue-depth gauges (the `BusinessGaugeSource` beans, run by `BusinessMetricsCollector`; the registered meter set is pinned by `BusinessMetricsCollectorTest` against `backend/src/test/resources/monitoring/business-gauges.txt`): `basetool_registration_pending_count` +
  `_oldest_age_seconds`, `basetool_bank_booking_request_pending_count` + `_oldest_age_seconds`,
  and `{status}`-labelled `basetool_job_order_open_count` / `basetool_operation_open_count` /
  `basetool_refinery_order_open_count` / `basetool_p4k_import_job_pending_count` each with an
  `_oldest_age_seconds` companion; `basetool_exchange_job_order_dirty_count` +
  `basetool_exchange_job_order_dirty_oldest_age_seconds` (the job-order fingerprint backlog,
  `JobOrderExchangeFeedLagging`, REQ-OBS-025). Every oldest-age gauge now drives a stuck-queue alert: the
  registration + bank pairs the "oldest pending > 48 h" `*ApprovalOverdue` alerts, and (since #1041
  item 15) the four work queues `P4kImportStuck` (> 6 h — imports finish in minutes), `JobOrderStale`
  (> 180 d) / `RefineryOrderStale` / `OperationStale` (> 90 d since 2026-08-29, raised from 30 d the
  first time the queue was measured — the oldest open refinery order stood at 29.65 d, hours from
  firing on five orders nobody had called abandoned; #1707). All three are baselines, and measuring
  the queue is how they get revisited. The P4K queue's `{status="RUNNING"}` count also drives
  `P4kImportRunningStuck`: a job RUNNING for more than 3 h (a run takes minutes plus at most the
  one-hour wait for the sync lock) is wedged, or its end could not be recorded.
  Every one of these gauges is registered eagerly in
  `BusinessMetricsCollector.registerGauges()` (`@PostConstruct`, which has every source register), so an empty queue reports `0` and
  there is no `absent()` ambiguity — unlike the last-success gauge, which is registered lazily and
  needed the never-succeeded companion above.

- `basetool_p4k_import_jobs_total{outcome,kind}` counter (`P4kImportJobService`, #1041 item 15),
  bumped at each terminal transition — `outcome` = `succeeded` / `failed` (the lowercased terminal
  status, including a restart orphan-fail), `kind` = `PREVIEW` / `APPLY`. It makes a reliably-failing
  import observable (`P4kImportFailed`): the pending-queue gauge drains back to `0` after a failed
  run, so an empty queue alone cannot distinguish "nothing to do" from "every run fails".

- `basetool_mail_total{outcome}` counter (`SmtpMailService`, #1041 item 16), one bounded `outcome`
  per delivery path — `sent`, `failed` (swallowed `MailException`), and the three config-gate drops
  `dropped_disabled` / `dropped_no_host` / `dropped_no_sender`; never the recipient or subject
  (PII). `MailDeliveryFailing` fires on `failed` > 2/h; `MailDroppedConfigDrift` fires on
  `dropped_no_host` / `dropped_no_sender` — mail was enabled but is silently going nowhere (blank
  `spring.mail.host`, or no `JavaMailSender` bean), previously visible only via `LogbackErrorSpike`.
  **`dropped_disabled` is deliberately out of scope**: `APP_MAIL_ENABLED=false` is an operator's
  deliberate decision (production sends with `APP_MAIL_ENABLED=true` through the Lettermint relay),
  so an alert on it would page about that decision rather than a regression. Because
  `SmtpMailService` checks its gates in the order enabled → host → sender, the two in-scope outcomes
  are unreachable while the kill-switch is off, so switching mail off on purpose never pages. An
  *unintended* kill-switch flip is still caught downstream by `RegistrationApprovalOverdue` (nobody
  acting on pending registrations). Locked by
  `monitoring/prometheus/tests/maildropped_disabled_scope_test.yml`.

- `basetool_sse_connections` gauge + `basetool_sse_send_failures_total{event,cause}` counter
  (`NotificationStreamService`, #1041 item 17). The gauge sums the live SSE subscriber count across
  all recipients (unlabelled — `sub` is PII); the counter is bumped at each drop-on-send-failure
  branch with a fixed `event` (`connected` / `notification` / `heartbeat`). The `cause` tag (2026-08)
  is the bounded triple `io` / `illegal_state` / `other`, derived from the caught exception's **type**
  and never from its message. All three catch sites caught `IOException | RuntimeException` and
  discarded it, so this split is the only way to tell a client hang-up (`io`, expected on every tab
  close) from a write to an already-completed emitter (`illegal_state`, a lifecycle defect) — a
  distinction the line itself cannot carry, because it is `DEBUG` by necessity (REQ-OBS-001).
  `basetool_sse_emitters_evicted_total` (untagged — the recipient `sub` must never be a label) counts
  each emitter dropped because its recipient reached the per-user cap of 5; read against the
  frontend's 20-socket `/ws/sync` cap it is the tuning signal for whether that cap is set too low.
  Zero connections while
  the frontend is still serving **real user page traffic** drives `SsePushChannelDead` (a dead push
  channel, e.g. reverse-proxy buffering drift). The "users are online" guard **must be live request
  rate, never `basetool_active_sessions`**: that gauge counts Spring Session
  entries in Redis, whose authenticated TTL is 720h (REQ-SEC-025), so on prod it sits at ~365
  against ~30 real principals and never dips. A `basetool_active_sessions > 3` guard is
  therefore true 24/7 and reduces the rule to a bare `basetool_sse_connections == 0 for 30m`, which
  fires every night the org is simply asleep — measured 2026-07-26, SSE fell 25 → 0 at 00:45Z and
  returned at 06:30Z while the session gauge held flat at 362–370, producing two firing/resolved
  mail pairs for an idle site. The guard sums `http_server_requests_seconds_count{job="basetool-frontend"}`
  excluding the infrastructure floor that never sleeps (`/` — a constant ~0.133 req/s of blackbox
  probes and, at the time, NPM's health checks; `REDIRECTION` — those probes' 302 to the login; `NOT_FOUND` — scanner
  noise; `/actuator*`), leaving human traffic that measures 0.04–0.18 req/s on the site and exactly
  0.0 overnight, well separated by the 0.01 req/s floor. If the frontend job vanishes the guard goes
  absent and the alert stays silent by design — a full outage belongs to `TargetDown` / blackbox.
  Locked by `monitoring/prometheus/tests/ssepushchanneldead_traffic_guard_test.yml`.

  **None of these metrics can see a stream that delivers nothing** — the blind spot #1653 was found
  in. Every one of them is counted before the bytes leave the process: the gauge counts emitters
  that were *created*, the failure counter counts writes that *threw*, and a write into a filter's
  buffer neither fails nor closes. For eight months a `ShallowEtagHeaderFilter` registered on `/*`
  buffered both stream endpoints and never wrote the buffer back (it skips the write-back once
  async processing has started), so the notification push was dead while every panel above read
  healthy and `SsePushChannelDead` stayed quiet on a plentiful supply of connections. No
  server-side metric closes this: the only difference between the two states is whether a socket
  received a byte, and nothing inside the process observes that. The guard is therefore a test, not
  a rule -- `SseDeliveryThroughFilterChainTest` opens both streams over a real port through the
  real filter chain and waits for the first frame, so any future component that buffers, wraps or
  delays a streaming response fails the build regardless of which one it is.
  The cross-replica SSE fan-out (#1102, REQ-FE-015 / ADR-0094) adds
  `basetool_sse_redis_published_total` / `basetool_sse_redis_consumed_total` (real-time notification
  signals this replica published to / consumed from the `basetool:notify:published` Redis channel;
  own-origin messages are excluded) and `basetool_sse_redis_errors_total{op}` (`publish` / `consume`
  — a swallowed fan-out failure; the local same-replica delivery already happened, so it only
  degrades cross-replica push). These emit only where the fan-out is enabled (prod); a sustained
  `publish` error stream drives the `LiveSyncRedisFanoutBroken` alert (below).

> [!important] Amended 2026-10-17 (ADR-0274, #2673) — the backend's live-sync family is three
> series, all on the publish side
> With the app's bridge gone the backend serves no live-sync client, so every meter about a
> *subscriber* goes with it: `basetool_livesync_streams`, `…_streams_evicted_total`,
> `…_send_failures_total`, `…_delivered_total`, `…_subscribe_total`, `…_invalid_topic_total`,
> `…_publish_rejected_total`, `…_frames_queued`, `…_frames_dropped_total`,
> `…_redis_consumed_total` and `…_redis_skipped_total`, together with the
> `basetool_redis_fanout_subscribed{fanout="livesync"}` series — the backend publishes without
> subscribing, so that gauge has no subscription to report and its **absence** is correct.
> `RedisFanoutUnsubscribed` therefore watches one fan-out on this service, `notifications`; the
> frontend's `fanout="livesync"` series reports its own subscription on `redis-shared` (ADR-0388).
>
> **What stays, and what it now means.** `basetool_livesync_publish_accepted_total{topic_class}`
> counts frames the backend raised after a committed write of its own — an exchange or ingest write
> no browser made — and `basetool_livesync_redis_published_total{topic_class}` counts the same
> traffic one hop on, with `basetool_livesync_redis_errors_total{op="publish"}` for a swallowed
> publish. A flatline in the first while the exchange API is taking writes means open pages are
> going stale with nothing broken and nothing logged, which is the REQ-FE-010 defect class. The
> `consume` value of `op` no longer occurs on this service.
>
> **After-commit guarantee (ADR-0288).** A write announces through
> `LiveSyncPublisher.publishAfterCommit`: inside a transaction the frames wait for the commit, are
> coalesced to one frame per room carrying the union of the sections named, and are dropped on a
> rollback; outside a transaction they go out at once. The accepted counter therefore counts
> frames, not calls.
>
> Removed with them: the `AppLiveSyncBridgeSilent` and `AppLiveSyncFramesDropped` alerts and their
> rule tests, and the *App live-sync streams (open)* dashboard panel. The frontend's identically
> named series are untouched — they were only ever told apart by `job`, which is the arrangement
> described below and the reason nothing else had to move.

The [bridge metrics and alert rationale at v1.14.0](https://github.com/krt-profit/basetool/blob/v1.14.0/docs/specs/observability.md)
record the retired Android subscriber's signals, including its [rule test](https://github.com/krt-profit/basetool/blob/v1.14.0/monitoring/prometheus/tests/applivesyncbridgesilent_test.yml).

**Frontend.** `basetool_mission_presence_missions` gauge (missions with a live editor tracked in
**this JVM** — it deliberately stayed local-only when presence became cross-instance in #1237, so
summing it across replicas still answers "who is editing here"; unlabelled),
`basetool_active_sessions` gauge (active Spring Session sessions;
`@Profile("!test")`, maintained by `ActiveSessionsTracker` from Spring Session create/delete/expire
events and seeded once at startup from the Redis session namespace — it MUST NOT sample the
Redis-backed `SpringSessionBackedSessionRegistry`, whose `getAllPrincipals()` throws and left the
gauge permanently `NaN`, silently disarming the alert that then consumed it, #1158; its remaining
consumer is `ActiveSessionsRunaway`, and it is **not** a presence signal — see the
`SsePushChannelDead` guard note above), and
`basetool_backend_client_errors_total{reason,method}` counter at the
`BackendApiClient` failure funnels, which include `BackendApiClient#execute` — the multipart,
binary, bodiless and collected-`Flux` proxies of the controllers (REQ-FE-002). `reason` is a fixed **local** enumeration
(`backend_4xx`/`backend_5xx`/`circuit_open`/`bulkhead_full`/`timeout`/`unknown`) derived from the
failure branch — never the backend's response-body code, which could be arbitrary — and `method`
is the HTTP verb. **The branch is chosen by what failed, not by the HTTP status on the exception.**
A `WebClientResponseException` is not proof of a backend refusal: when an exchange fails while the
response *body* is being read, Spring wraps the failure into one carrying the status that had
already arrived, so a torn-down connection surfaces as a 200. Any such non-error status is a
transport fault and is classified with the connection failures (`timeout`, HTTP 504,
`BACKEND_TIMEOUT`) — the same bucket as the sibling failure that dies *before* the response, which
Spring reports as `WebClientRequestException`. Both halves of one lost connection count alike.

`BackendCallPolicy` retains the `backendApi` resilience instances through body consumption and
decoding (REQ-FE-029, ADR-0369). The binary transfer funnel uses the same bounded method/reason
labels and ends on completion, cancellation or failure. Failed browser callbacks reach the existing
`script_error` client-error counter with a fixed message; no callback data or stack enters labels.

> [!warning] Corrected 2026-09-20
> Until this date the classifier read the status line, so a connection lost mid-body was reported
> as `Backend returned 200 [UNKNOWN]` and — because 200 is below 500 — counted under
> `reason="backend_4xx"`, i.e. blamed on the caller. Production, 2026-09-20T19:30:31Z: fourteen
> HTTP/2 streams on one connection died together and five inventory-page loads logged it at ERROR
> with a stack trace whose top frame was the Problem+JSON parser, which reads as a decoding bug
> rather than a lost connection. `backend_4xx` rates before that date over-count by whatever
> transport failures they absorbed. The push-channel surfaces (#1041 item 17) add `basetool_notification_relay_connections`
(open browser→backend notification SSE relays, `NotificationPageController`) and
`basetool_presence_ws_sessions` (live live-sync WebSocket sessions summed across all topic rooms,
`LiveSyncRooms` behind `LiveSyncWebSocketHandler`) gauges, plus the `basetool_presence_relay_frames_total{type,topic_class}`
(`type` = `changed` / `snapshot`) and `basetool_presence_relay_dropped_total{reason,topic_class}`
(`reason` = `throttled` / `send_failed` / `topic_cap` / `authorize_saturated` / `topic_throttled` /
`section_filtered`)
counters at the previously-silent throttle, send-failure, topic-cap, subscribe-saturation,
per-topic-throttle and section-filter branches of the relay. Since 2026-08 `reason="throttled"` is
**shared**: the per-session `subscribe`-frame token bucket (burst 24, refill 1/s — the bound that
keeps the WARN on the subscribe path honest, because a denied subscribe releases its reserved slot and
the topic cap therefore never limits a subscribe→deny→subscribe loop) reports its silent drops through
the same reason within the offending topic class, rather than minting a second throttle literal. A
`throttled` sample therefore no longer implies a presence frame; splitting them needs a new
`MetricNames` literal. The `topic_throttled` reason (F2/#1243)
fires when a room's *aggregate* publish rate exceeds its per-topic token bucket regardless of the
per-session limit, and `section_filtered` (2026-08) is bumped **once per frame** on any frame that
lost **at least one** section key to the allow-list filter, on all three publish paths (client
`changed`, server-side publish, Redis fan-out delivery). That is the point of the meter: the visible
symptom of a section-key skew is one panel going stale while the rest of the page keeps live-updating,
which an all-rejected-only counter would never see. The rejected key is client-supplied and therefore
never becomes a tag value; it appears once, sanitised, in the `DEBUG` line (REQ-OBS-001) —
the component that shipped the REQ-FE-010 staleness defect. Since #1102 (REQ-FE-015 / ADR-0094) both
counters carry a bounded `topic_class` label (one of the `LiveSyncTopicClass` labels:
`mission`, `operation`, `order_detail`, `orders_queue`, `bank_account`, `bank_staff`, `orgunit_bank`,
`materialboard`, `inventory_all`, since #1235 `missions_list`, `refinery_queue`, `members_roster`,
the role tab's `member`,
`org_structure`, since #1238 `refinery_order`, and since WP 4.4 of the exchange epic the personal
`hangar_own` and `blueprints_own`, the personal loadouts room `loadouts_own`, the room of a shared loadout `loadout_share`, the room of a mission's loadouts `mission_loadouts` and the admin room `loadout_admin` (REQ-LOADOUT-048), the personal standings room `reputation_own` (REQ-REP-006), the unit standings room `reputation_units` (REQ-REP-007), the unit template room `mission_templates` (REQ-MISSION-035),
and the unit hangar rooms `hangar_unit` and `hangar_units`,
ADR-0260, the admin dashboard room `admin_dashboard`, ADR-0328, the member catalogue room
`catalogue`, the admin starmap, shops and P4K import room `catalogue_admin`, the owner rooms `supply_needs`, `supply_donations` and `purchasing_deals`, the admin patch-change room `patch_change` of REQ-PATCH-008, and the route tool's rooms `traderoutes_own`, `traderoutes_unit`, `traderoutes_units`, `traderoutes_data` and `traderoutes_admin` of REQ-TRADE-183, REQ-TRADE-184, REQ-TRADE-186 and REQ-TRADE-167), and
the meter names stay put — a rename would break the `07` panels and this alert set.

The backend and frontend share the `catalogue` section allow-list. Committed source changes publish
through the existing relay after commit; material, item, hangar and blueprint recipe views refresh
their existing fragments. The frontend consumes a source signal by evicting its seven synced
reference-cache domains before delivering the browser notification, so the subsequent fragment
read sees current facts rather than a six-hour cached catalogue. Failed fetches and zero-write diffs emit no catalogue change. Identity
reassignment also publishes the affected owner rooms after commit, so refreshed interactive forms
receive their updated versions. These rooms use the existing per-class drop and subscription
metrics and alerts; no record, user or organization identifier becomes a metric label.

Both drop signals are **alerted** since #1238, on a threshold measured rather than guessed: read on
2026-08-03 over the preceding 21 days, `basetool_presence_relay_dropped_total` had **no series at
all** in production — Micrometer creates a counter lazily on first increment, so an empty vector
means no drop branch has ever been taken, on any topic class. Against that zero,
`LiveSyncRelayDropsSustained` warns on >3 drops/h per (`topic_class`, `reason`) sustained 15m, which
still tolerates the one benign drop class (a `send_failed` race when a socket closes between the
`isOpen()` pre-check and the write). `section_filtered` is excluded from it and carries its own
`LiveSyncSectionKeySkew` rule instead — it is a deterministic *code* skew rather than a capacity
signal, so it triggers on **persistence** (`increase[1h] > 0` held for 2h) at a volume far below the
capacity threshold. Known gap: on a barely-used surface (`bank_account` relayed 2 frames in those
21 days) a real skew may never sustain 2h, and panel 29 remains the backstop there. The same gap
applies to `refinery_order`, added in #1238 and therefore absent from that baseline read entirely:
both rules are per-(`topic_class`, `reason`) and need no new series registered, but the new room
starts with no observed volume of its own, so treat panel 29 as its backstop until it has one.

The `changed`-frame **flatline** alert proposed alongside them in #1238 was evaluated and
**rejected as unsound**; the signal stays panel-only. Two structural reasons, both verified in code
and confirmed by the same baseline read: `relayLocal` skips the originating session, so a room with
a single viewer relays **zero** `changed` frames however hard that viewer edits — a flatline is the
normal state of an unoccupied surface, not a defect — and the guard the issue assumed ("while
`snapshot` frames keep flowing") exists **only** for `topic_class="mission"`, because every snapshot
path is gated on `presenceEnabled()`, true for `MISSION` alone. Measured peak *concurrent*
subscriptions per class over that window were `mission` 15, `bank_staff` 6, `order_detail` 4,
`inventory_all`/`materialboard`/`orders_queue`/`orgunit_bank` 3, `bank_account` 2 and `operation`
**1** — co-presence never once occurred on `operation`. A flatline rule would therefore be silent
where it could fire and false where it could not. `LiveSyncSectionKeySkew` detects the same
REQ-FE-010 defect class **positively**, with no occupancy assumption at all.

What a future flatline rule would need is co-presence, which `basetool_livesync_subscriptions`
cannot express (it sums sockets across a class, so two lone viewers in separate rooms read
identically to two peers in one). #1238 therefore adds the gauge
`basetool_livesync_peer_rooms{topic_class}` — live rooms of that class holding **two or more**
subscribers, the honest denominator for panel 39 (`07` panel 47). It is panel-only until it has its
own production baseline, and on the measured co-presence rates only `mission` looks likely to ever
carry enough traffic to support such a rule.

The four Phase-3 rooms added in #1235 (`missions_list`, `refinery_queue`, `members_roster`,
`org_structure`) join the same two rules automatically — both aggregate by `topic_class` rather than
enumerating it, so no rule or panel edit was needed. They carry **no baseline yet**: the 21-day read
above predates them, so their series start empty exactly as every other class did, and the
zero-based `LiveSyncRelayDropsSustained` threshold applies unchanged. The known low-traffic gap
applies to them too, and most sharply to `members_roster` and `org_structure` — admin-only surfaces
where co-presence is rare, so panel 29 stays the backstop for a section-key skew there.

The tool-wide live-sync relay adds six more meters: `basetool_livesync_subscriptions{topic_class}`
(open `/ws/sync` subscriptions per topic class — the live per-surface load denominator),
`basetool_livesync_subscribe_total{topic_class,outcome,reason}` (`outcome` = `allowed` / `denied`,
the subscribe-authorization verdict; a saturated executor also lands as an
`authorize_saturated` relay drop). The `reason` tag (2026-08) splits the denial into `authz` — an
explicit backend 403/404 or a withheld capability — and `indeterminate`, the fail-**closed** verdict
for a 401/5xx/timeout/null-token probe or a saturated executor (any class that needs a check, since 2026-10-01), which is an infrastructure fault dressed
as a permission decision and must be readable as such. Micrometer rejects the same meter name
registered with differing tag-key sets, so the `outcome="allowed"` series carries `reason="none"`;
the wire value is unchanged from the existing login-reason literal, so no dashboard or alert is
affected. Both `07` dashboard panels aggregate with `sum by (topic_class, outcome)` /
`sum by (reason)` and therefore keep working unchanged — but neither yet **surfaces** the new deny
split, which is the outstanding follow-up. The same two literals now also travel **on the wire** in
the `denied` control frame, so the browser can treat `indeterminate` as retryable: it re-subscribes
that topic up to **5 times** with a jittered exponential delay (`authz` stays terminal); the budget
is restored by a successful subscribe or a new socket. Reading the series accordingly — a single
transient infrastructure fault can contribute up to **six** `outcome="denied",
reason="indeterminate"` samples per topic and socket, and a probe `401` also closes the socket with
`4401` (the reconnect re-subscribes with a fresh handshake).
`basetool_livesync_socket_rejected_total{reason}` (`reason` = `user_cap`; a `/ws/sync`
socket refused at connect because the user is already at the per-user socket cap — F2/#1243, no
`topic_class` because a rejected socket has bound no topic; plotted alongside the relay drops on the
`07` "Presence relay drops/hour" panel), the unlabelled `basetool_livesync_invalid_topic_total`
(a `/ws/sync` subscribe to an unknown/unparseable topic — `LiveSyncTopic.parse(...) == null` — the
signature of a client/server topic-vocabulary skew where a client subscribes to a topic this server
no longer knows; no `topic_class` because the topic did not parse into a class — a dedicated
unlabelled meter rather than an `unknown` sentinel keeps the bounded `topic_class` set to the real
classes, the REQ-OBS-011 design call deferred from #1102 step 11 and resolved in #1239; plotted on
the same `07` "Presence relay drops/hour" panel), and the cross-replica fan-out counters
`basetool_livesync_redis_published_total{topic_class}` / `basetool_livesync_redis_consumed_total{topic_class}`
(`changed` signals published to / consumed from the `basetool:livesync:changed` Redis channel;
own-origin excluded) plus `basetool_livesync_redis_errors_total{op}` (`publish` / `consume`, a
swallowed fan-out failure that degrades only cross-replica delivery). The cross-replica
**editor-presence** gossip (#1237, ADR-0126) keeps its own series rather than sharing those:
`basetool_livesync_presence_published_total{topic_class}` /
`basetool_livesync_presence_consumed_total{topic_class}` and the unlabelled gauge
`basetool_livesync_presence_remote_partitions` (live `(topic, peer instance)` partitions mirrored
here — the direct "is cross-instance presence arriving" signal; a flat zero is correct on a
single-replica deployment, and a zero on a multi-replica one while several replicas report
`basetool_mission_presence_missions > 0` means the gossip is not landing). Separate names because
the gossip is *periodic* while the changed relay is *event-driven*: folded together, the steady
gossip floor would swamp the changed-relay rate the fan-out panel exists to show. Gossip failures
count under `op=presence_publish` / `presence_consume` on the shared errors counter and are
deliberately **outside** the `LiveSyncRedisFanoutBroken` expression — a lost `changed` publish costs
correctness, a lost gossip costs a cosmetic dot. The unlabelled timer
`basetool_livesync_socket_lifetime_seconds` records how long each `/ws/sync` socket stayed open,
sampled when it closes (a socket refused at connect records nothing, so a refusal cannot read as a
zero-second connection). It exists because every meter above counts *events on* a socket and none of
them measured the socket itself: the edge proxy closing every idle connection at its 90 s
`proxy_read_timeout` — turning each open tab into a reconnect, a re-subscribe per room and a
page-wide resync every ninety seconds — raised the subscribe counter, left the session gauge flat,
and was invisible from the inside until it surfaced as a repeated `403` in the backend log. The
signature is `max`, or the windowed mean `rate(_sum) / rate(_count)`, collapsing toward a fixed value
near a proxy timeout. **Deliberately not alerted**: an ordinary page navigation also ends a socket
after a few seconds, so no threshold separates it from a proxy teardown — the same unsoundness that
keeps the `changed`-flatline rule off the board. The keepalive that prevents the condition is pinned
to the edge timeout by a parity test instead (REQ-FE-015). A socket that holds a room whose class
needs a check also ends at its captured token's expiry, closed with `4401` by the re-authorization
sweep (REQ-FE-015), so a mode near the access-token lifespan (300 s) is that rotation and not a
proxy. The sweep counts every re-checked room on
`basetool_livesync_reauthorize_total{topic_class,outcome}`: `outcome` = `allowed` (the room stays),
`evicted` (an explicit deny took the socket out of the room), `indeterminate` (no verdict — a 5xx, a
timeout, a failing probe or a saturated executor — so the room stays until the next check) or
`token_expired` (the socket was closed with `4401`: one sample per checked room it held when its
captured token lapsed, one for the room whose probe saw the token rejected). A steady
`token_expired` rate is the expected rotation and `evicted` a revocation the relay caught; the `07`
subscribe-outcomes panel plots the series beside the subscribe verdicts, and no alert is wired on
it. `basetool_livesync_first_join_total{topic_class,outcome}` counts what the relay answered a page
that joins a room for the first time (REQ-FE-015, ADR-0505): `current` (no change since the page was
read), `changed` (it missed one and reads again) or `unknown` (the relay cannot tell and the page
reads again, also for a page that names no mark). `unknown` rises after a restart; a steady high
share means that pages are rendered by another replica than the one they join, or that the mark no
longer reaches the page. The `07`
first-join panel plots it, and no alert is wired on it: the page repairs itself either way. Together with the backend
`basetool_sse_redis_*` counters above, a sustained `publish`-error stream on either fan-out drives the
`LiveSyncRedisFanoutBroken` alert (both fire only where the Redis fan-out is enabled, i.e. prod). All labels are fixed literals, pure counts. The `frontend-sse-pool` and
`frontend-pool` Reactor-Netty connection pools additionally export `reactor.netty.connection.provider.*`
(`.metrics(true)`, #1127); `basetool_notification_relay_connections` backs the
`SseRelayPoolNearSaturation` alert (> 0.8 of the 1000-slot SSE pool for 10m) — the early warning
before the pool starts silently dropping the 1001st live viewer. `basetool_active_sessions`
additionally backs the `ActiveSessionsRunaway` alert (> 2000 for 1h): the frontend session
idle timeout is two-tier (REQ-SEC-025 / ADR-0088) — un-authenticated sessions get a short window
(`app.session.anonymous-timeout`) so the throwaway CSRF-token / pre-login-OAuth2 sessions minted for
anonymous traffic cannot accrete, and only a successful login promotes the session to the 30-day
`app.session.authenticated-timeout`. A sustained climb past a few hundred means that split regressed
(orphan sessions accreting again, as they did to >16000 against ~30 real principals) and the session
store `redis-session` is heading for its `maxmemory noeviction` ceiling where login/token-refresh
writes fail.

A third frontend meter was added by the 2026-09-02 production log triage:

- `basetool_session_value_dropped_total{cause}` — counter bumped by
  `FaultTolerantSessionSerializer` every time a session value in Redis cannot be deserialized and is
  dropped. It exists because the fix for the 2026-09-02 outage made the fault *survivable* and
  therefore *invisible*: the three hours after that fix deployed carry 496 identical WARN lines and
  no number anywhere. Since REQ-SEC-050 / ADR-0157 the dropped value is **removed from the session on
  the request that found it**, so each poisoned session contributes exactly one increment and the
  counter is a step rather than a plateau: a burst that decays is a backlog repairing itself, and a
  rate that holds means something is still *writing* an unreadable value on every request. (Before
  that repair a dropped value was never written back, so a poisoned session re-dropped on every
  single request for up to its 720-hour window and the rate was flat by construction — which is what
  fired the alert a second time on 2026-09-03.) `cause` is the caught
  failure's root-cause simple class name mapped through a fixed allow-list with everything else
  folded into `other`; it is never the unresolved type id, which is parsed out of the corrupted
  payload, is unbounded, and — measured — can be the member's own data rather than a class name at
  all (REQ-OBS-004, REQ-OBS-006). Backs `SessionValueDropsSustained` (> 20 per 15m held 30m,
  warning). The actionable detail lives in the paired WARN from `SessionAttributeDiagnosticMapper`,
  which names the **attribute**, the cause, the unresolved type id and the base type — class names
  and fixed tokens only, never the value, never a session id, never the exception message.

  **It earned its keep on 2026-09-03, one day after it shipped.** `SessionValueDropsSustained` fired
  at ~70 per 15 min against an otherwise healthy application, and the paired WARN named the value on
  the first read: `attribute='org.apache.tomcat.websocket.server.WsHttpSessionBindingListener'
  cause=InvalidTypeIdException typeId=absent`. Tomcat 11.0.25 had added that class — a `record`,
  hence implicitly final — and writes it into the session on every authenticated WebSocket
  handshake whenever the attribute is unset. The residue-drains-after-a-deploy reading of this meter
  did **not** apply and could not: a dropped value leaves the attribute unset, and an unset attribute
  is exactly the condition under which Tomcat writes it again, so the rate was flat by construction.
  The *source* was closed by REQ-SEC-049 / ADR-0154 (a forced `@class` for container-written final
  types).

  **And it earned its keep a second time the same day.** At 13:33Z, 3 h 24 min after that fix was
  live, the alert fired again at a flat 2-6 per minute — same attribute, same `typeId=absent`. The
  write path was already correct; what was not is that **nothing ever cleared the values written
  before it**. ADR-0154 had claimed poisoned sessions "heal themselves on their next handshake", on
  the premise that live sync opens `/ws/sync` on every logged-in page. It does not:
  `krt-live-sync.js` connects lazily, only from `subscribe()` / `sendChanged()` / `sendPresence()`,
  so a page that subscribes to no room never handshakes while `notifications.js` polls the session
  from every page. Closed by REQ-SEC-050 / ADR-0157 (the value is removed on the request that
  dropped it). Three lessons the metric is kept for: a rate that does not fall is a *writer* still
  running — believe that literally rather than waiting for a drain; a permanently non-zero rate is
  not cosmetic, because it hides the next genuine poisoning inside its own noise; and "the container
  will rewrite it" is an assumption about *other* code that has to be checked in that code, not
  asserted from the one being fixed.

A fourth frontend meter was added by the 2026-09-16 production log triage, on the *other* way a
session read can fail:

- `basetool_session_unmappable_total{missing_key}` — counter bumped by
  `SessionAttributeDiagnosticMapper` every time a session hash in Redis is non-empty but carries
  none of one of the three fields `RedisSessionMapper` requires, so the mapper answers `null` and
  the request is served as if it had no session (REQ-SEC-063, ADR-0186). `missing_key` is a closed
  set of four literals — `creationTime`, `lastAccessedTime`, `maxInactiveInterval`, `other` —
  resolved from the hash itself rather than parsed out of the upstream exception message
  (REQ-OBS-006).

  **It is the price of a degradation, not a nicety.** Until 2026-09-16 that hash threw
  `IllegalStateException: creationTime key must not be null` straight out of
  `SessionRepositoryFilter` and answered **HTTP 500** — on every request carrying that cookie, for
  up to the 720-hour window, because nothing on the read path catches it and nothing clears the
  cookie. Production served 286 of those on 2026-09-14 and 18 more on 2026-09-16, plus 8–10 a day
  on nine scattered days back to July, and **nothing fired**: `LogbackErrorSpike` needs 0.2/s held
  10 m and the worst hour of it reached 0.045/s. Now that the read degrades to a signed-out member,
  this counter is the only thing separating a graceful failure from a silent one.

  The producer is a delta write — `RedisSession#saveDelta` issues a plain `HSET` of the changed
  fields only, and `creationTime` is in that delta solely `if (isNew)` — so a request committing
  after its hash has gone re-creates the key holding `lastAccessedTime` alone and puts the full TTL
  back on it. One lost hash therefore yields exactly **one** increment and then that browser gets a
  fresh session: the counter is a step per affected browser, never a plateau. A burst after a Redis
  restart, an AOF truncation or a session purge run against live traffic is expected and decays; a
  rate that climbs with no such event means hashes are being lost in volume and Redis is where to
  look; a rate covering the whole active population at once means the session wire format broke and
  everybody is being signed out. Backs `SessionUnmappableSustained` (> 20 per 15 m held 30 m,
  warning), which sums **across** `missing_key` precisely so a format break that loses all three
  fields at once cannot hide below a per-series threshold.

A fifth frontend session meter came with the session type allow-list (REQ-SEC-067, ADR-0206):

- `basetool_session_type_refused_total{mode}` — counter bumped by `SessionTypeAllowList` when a
  session value names a class outside the allow-list. `mode` is `report` or `enforce`, a closed set
  (`off` never counts); the class name goes into a once-per-class `WARN`, never into a tag, because a
  type id comes out of a stored payload and is unbounded. Under `report` — what a deploy ships — the
  value is read anyway and Jackson caches the deserializer it resolved, so the counter rises **once
  per class and slot per frontend lifetime**: it answers "does such a class occur", which is exactly
  the gate for switching to `enforce`. Under `enforce` every refused read counts, and the dropped
  attribute is also counted on `basetool_session_value_dropped_total{cause="InvalidTypeIdException"}`,
  so a sustained stream trips `SessionValueDropsSustained` as well. Backs
  `SessionTypeOutsideAllowList` (`sum by (mode) (increase(…[1h])) > 0`, no `for`, warning) — a rate
  threshold would never see the single report-mode step. Pinned by
  `monitoring/prometheus/tests/session_type_allow_list_alert_test.yml`.
- `basetool_session_type_allow_list_mode{mode}` — gauge (`SessionTypeAllowListModeMetric`), one series
  per mode (`off` / `report` / `enforce`, a closed set), `1` on the mode the frontend process resolved
  from `app.session.type-allow-list` and `0` on the others. The refusal counter above is silent in
  `enforce` while nothing is refused, so it cannot tell "enforcing" from "never read"; this gauge
  can: `basetool_session_type_allow_list_mode{mode="enforce"} == 1` per frontend instance proves the
  setting reached the process, as the startup line `Session type allow-list mode: ENFORCE` does for
  one start only. No alert: a mode is a configuration, not a fault.
- `basetool_trusted_types_mode{mode}` — gauge (`TrustedTypesModeMetric`), one series per mode
  (`report` / `enforce`, a closed set), `1` on the mode the frontend process resolved from
  `app.security.trusted-types` and `0` on the other (REQ-SEC-064, ADR-0239). It shows whether the
  Trusted Types directives of the CSP are report-only or enforced on each instance; the violations
  themselves are `csp_violation` reports below. No alert, for the same reason.

Two frontend meters were added by the 2026-08 logging audit:

- `basetool_session_evicted_total` — unlabelled counter, bumped by `SessionEvictionLoggingStrategy`
  each time Spring Security destroys a user's oldest session because they reached the
  `MAX_CONCURRENT_SESSIONS` cap (10). Previously the cap enforced itself in complete silence, so a
  user reporting "I keep getting logged out in the other tab" had no server-side evidence at all.
  Unlabelled by rule — the principal is PII. Backed since 2026-08 by `SessionEvictionSpike`
  (> 3 evictions/h held 30 m, warning) and by panel 42 on dashboard `07`, beside "Active sessions".
  The alert is a **sustained rate, not a burst**: eviction is rare by construction (a principal must
  already hold ten live sessions), so the `for` clause — not the count — is what separates a member
  cycling devices from the failure mode the meter was written for, a session registry whose cap has
  filled with *dead* Redis entries so every fresh login evicts a live session. `ActiveSessionsRunaway`
  cannot corroborate it: `expireNow()` only marks the session, the registry entry and the Redis key
  both survive, so `basetool_active_sessions` does not even dip. The `> 3` floor is unbaselined
  (`baseline-tune:`) and errs low.
- `basetool_client_error_total{kind}` — counter minted by `ClientErrorReportController` for each
  accepted browser-error beacon (REQ-OBS-001). `kind` is resolved **server-side** against exactly
  five literals — `script_error`, `unhandled_rejection`, `resource_error`, `csp_violation`,
  `i18n_missing` — and a
  beacon carrying
  anything else is rejected with 400 and creates **no** series: the endpoint is reachable by every
  authenticated user, so accepting the client's own string would hand a caller unbounded label
  cardinality (REQ-OBS-006). No other dimension is exported; the message and source live only in the
  `DEBUG` line — which is also why the metric has to carry the signal: a JS exception that kills a
  `krtFetch` handler issues no request at all, so it leaves no access-log line, no
  `http_server_requests` sample and no 5xx. The 2026-08 gap ("no panel, no rule") is **closed**: panel
  43 on dashboard `07` plots reports/hour by `kind`, and `ClientErrorSpike` (warning) fires on
  `> 20` reports/h of one `kind` **and** more than 3× that kind's own daily average, held 30 m. It is
  a **step change, not a ceiling** — a handful of client errors is permanent background (old browsers,
  extensions, a tab left open across a deploy still referencing the previous asset build), so a fixed
  threshold either sits above that floor and misses a surface only a few members use, or below it and
  fires forever. The baseline is the same series over `[24h]` rather than `offset 1d` on purpose: the
  counter is registered lazily on the first report, so an offset comparison has an absent-baseline
  hole where the right-hand side simply does not exist and the rule silently never fires, whereas the
  trailing window is present whenever the 1 h window is. The spike hour sits inside its own
  denominator, capping the achievable ratio at 24. Per `kind` so one class stepping up is not diluted
  by the others. The `> 20` floor is unbaselined (`baseline-tune:`).
  `i18n_missing` (2026-09-23) is reported by `window.krtI18nText`, the check every browser script
  runs its localized strings through since the literal fallbacks were removed: a string the page
  did not provide renders as its key name and is reported once per page view, `message` = that key
  name (`DICT.property` or `data-attribute`, never user data). A step in this kind after a deploy
  is a dictionary entry or `data-*` attribute that went missing; `I18nDictionaryCoverageTest`
  catches the ones a literal call site names before they ship.
  `csp_violation` (FE-SEC-04, 2026-09-22) is the beacon's `securitypolicyviolation` listener: the CSP
  is enforcing and has **no `report-uri`**, so before it a template that shipped an inline script or
  style without the nonce, or a page that began loading from a host the policy does not allow, was
  blocked by the browser and reported to no server at all. The report carries only the violated
  directive (in `message`) and the blocked **origin** (in `source`) — the browser half reduces
  `blockedURI` to `scheme://host[:port]` or to the bare keyword (`inline`, `eval`, `data`, …), and
  `ClientErrorReportController.originOnly` repeats the reduction server-side, so a path, query or
  user info never reaches the `DEBUG` line even from a crafted beacon. It rides the same panel 43,
  but `ClientErrorSpike` counts it only when the page's own code caused it: the recording rules
  `basetool:client_error_own_code:increase1h` / `:increase24h` take every other `kind` from
  `basetool_client_error_total` and `csp_violation` from
  `basetool_client_csp_violation_total{code_origin="self"}`. Every violation of our own code — an
  inline script, style or style attribute in a template or inserted by one of our scripts — names
  our document or script as its source file and is therefore `self` (Chrome and Firefox). Extension
  and browser-translation code (`code_origin` `extension` or `other`) and code that names no source
  file at all (`inline`: a stylesheet or Trusted Types policy a browser extension or browser feature
  injects into the page) produce stylesheet and policy violations on every busy hour (196
  `style-src-elem` reports in three days of 2026-11, none from our code), so counting them fires the
  alert on traffic alone, or on a single member's browser; they stay visible on panel 85. Since
  2026-10-04 it
  also carries the **Trusted Types** violations of the report-only policy (ADR-0239): `message` is
  `require-trusted-types-for` followed by the sink the browser names (`Element innerHTML`, never the
  sample's markup), or `trusted-types` followed by the policy name the CSP does not list (at most 40
  characters, each outside letters, digits and `_ . # = @ -` replaced by `?`), and `source` is
  `trusted-types-sink` / `trusted-types-policy`. Every `csp_violation` also carries a sixth field,
  `codeOrigin`, the class of the event's `sourceFile` — `self`, `extension`, `inline` (no source
  file) or `other` — never the file's URL; the server logs it as `codeOrigin=` and, for this kind,
  reduces `message` to those characters plus space (`ClientErrorReportController.cspMessage`), so a
  URL path cannot reach the `DEBUG` line through it. The browser dispatches `securitypolicyviolation`
  for a report-only policy too, which is why the beacon needs no `report-uri` for this phase.
  `sum(increase(basetool_client_error_total{kind="csp_violation"}[7d]))` staying empty is the
  precondition for switching production to `enforce` (`deployment.md`).
- `basetool_client_csp_violation_total{directive,code_origin}` — counter minted by
  `ClientErrorReportController` beside `basetool_client_error_total` for every accepted
  `csp_violation` beacon, so a spike names its violated directive and whether a browser extension
  caused it without raising the logger to `DEBUG` on production. `code_origin` is the beacon's
  `codeOrigin`, kept only when it is `self`, `extension`, `inline` or `other`
  (`ClientErrorReportController.CODE_ORIGINS`) and counted as `other` otherwise, an absent value
  included — at most 23 × 4 series. `directive` is the
  first word of the beacon's `message`, kept only when it is a name in the server-side allow-list
  (`ClientErrorReportController.CSP_DIRECTIVES`: the `*-src` fetch directives, `base-uri`,
  `form-action`, `frame-ancestors`, `sandbox`, `require-trusted-types-for`, `trusted-types`) and
  counted as `other` otherwise, so the label set is bounded whatever a caller sends (REQ-OBS-006).
  Panel 85 on dashboard `07` plots it per hour beside panel 43. `require-trusted-types-for` and
  `trusted-types` are the report-only Trusted Types policy, `script-src-*` / `style-src-*` /
  `img-src` / `connect-src` the enforced one. No alert of its own: `ClientErrorSpike` fires on
  its `self` series and its text points here.

The auth surfaces (#1041 item 18) add `basetool_login_total{outcome,reason}` (`SecurityConfig`'s
OAuth2 success/failure handlers: `outcome` = `success` / `failure`; on failure `reason` =
`invalid_state` / `provider_error` / `other`, **mapped from the exception type and bounded OAuth2
error code — never the raw error description**; on success `reason` = `none`) and the unlabelled
`basetool_csrf_rejections_total` (a custom `AccessDeniedHandler` counts CSRF-token rejections before
the 403). They drive `FrontendLoginBroken` (>= 3 `reason="provider_error"` failures in 15m with zero
concurrent successes, sustained 10m — the code-to-token / JWKS / bad-IdP-response break
`KeycloakLoginErrorSpike`'s event regex misses because it fails *after* the user already authenticated
at Keycloak; the failure side is scoped to `provider_error` and floored so the benign `invalid_state`
noise cannot trip it when fresh successes are naturally sparse under the 30-day login window.
Unauthenticated bots hitting the bare OAuth callback raise `invalid_request` — a bare/partial callback
is not a valid authorization response, so `OAuth2LoginAuthenticationFilter` rejects it before any token
exchange — abandoned / expired-state logins raise the state codes, and the `prompt=none` silent-SSO
probe `SsoReAuthenticationEntryPoint` fires on every unauthenticated top-level navigation comes back as
the OIDC Core 3.1.2.6 error set (`login_required`, `interaction_required`, `consent_required`,
`account_selection_required`) whenever the browser carries no live Keycloak SSO cookie;
`LoginFailureMetricsHandler` folds **all three groups** into the `invalid_state` bucket (2026-07-15 fix
for `invalid_request`, 2026-07-28 fix for the `prompt=none` set — each time the code leaked into
`provider_error` and off-peak scanner traffic false-tripped the alert with login perfectly healthy),
keeping `provider_error` a genuine post-authorization token/IdP-break signal. `login_required` is the
highest-volume failure code the app records about itself — one per unauthenticated navigation — so it
must never be alertable. `access_denied` deliberately stays in `provider_error`: it is an explicit
refusal, not routine "no session yet" noise. A state/session-loss break also surfaces as
`invalid_state` and via the `redis` readiness indicator instead) and
`CsrfRejectionSpike` (a systematic CSRF-wiring regression that `krtFetch`'s silent single-retry
otherwise masks as intermittent failed writes). The pre-auth `BotProtectionFilter` adds
`basetool_bot_blocked_total{rule}` (#1041 item 19; `rule` = `method` / `path_prefix` /
`file_extension` / `query_string`) at its four reject branches, which were otherwise `log.debug`-only
and prod-invisible — the counter also surfaces a self-inflicted false positive when a new legit route
matches a blocked prefix, and it is the only prod-visible signal that the `query_string` rule is
firing at all. The **ingest gateway** carries the same filter (`REQ-INGEST-009`) and emits
the same `basetool_bot_blocked_total{rule}` series, distinguished by the `application` common tag
(`basetool-ingest` vs `basetool-frontend`); the "Bot-blocked/hour by rule" panel groups by
`application` + `rule` so both modules are visible. Panels only, all labels fixed literals.

**Ingest.** `basetool_ingest_handoff_total{kind}` (staged handoffs per `HandoffKind`: an exchange
client's draft or a held-back change set), `basetool_ingest_handoff_errors_total{reason}`
(`staging_unavailable` / `internal`; `staging_unavailable` is kept apart from `internal` because at
that point the backend relay already **succeeded** and only `redis-shared` is at fault, a different operator
action, which is why it also has its own `IngestStagingUnavailable` alert — REQ-INGEST-003; the
exchange's draft and mass-change routes count it since 2026-09-28), and
`basetool_ratelimit_rejections_total{bucket}` (`bucket` = `ip`; shares the metric name with the
backend counter, the `application` common tag separating the modules) — paired since #1041 item 19
with `basetool_ratelimit_requests_total{bucket}` on the per-IP filter, feeding the same
`RateLimitRejectionRatioHigh` ratio alert. Exchange relay failures are
`basetool_ingest_exchange_relay_total{outcome="failed"}`.
`basetool_ingest_auth_failures_total{reason}` counts every `401` under its RFC 6750 bearer error
code (`invalid_token` / `invalid_request` / `insufficient_scope`, anything else collapsing to
`other`). It exists because a `401` was otherwise **undiagnosable in production**: it is logged at
`DEBUG` with nothing but the exception class — deliberately, since this is the only internet-facing
surface and an anonymous scanner would flood the log at any higher level — so an operator chasing a
failing client had no signal whatsoever. On 2026-08-03 a client reporting "you must sign in" could
equally have meant a malformed header, a bad signature, a wrong issuer, an expired token or a failed
audience check, and nothing separated them. The tag is the error **code**, never the description:
Spring embeds the decode failure verbatim there and it can quote parts of the presented token, which
must never reach an appender or a label (REQ-OBS-004). **Deliberately not alerted** — unauthenticated
probes against a public surface are constant background noise, so a threshold here would be a pager
generator; it is a dashboard panel you consult when a specific client is failing, the same treatment
`basetool_bot_blocked_total` gets.
*Removed 2026-09-28 (#2092 step 9):* `basetool_ingest_client_total{client_id}` and
`basetool_ingest_client_rejected_total{reason}` covered the client-identity gate of the `/v1` routes
(REQ-INGEST-011) and went with it, together with the `IngestUnknownClient` alert and the operations
dashboard's panels 45 and 46; which client calls the gateway is now the exchange counters'
`client_id` label, bounded by the registry (REQ-XCH-028).
`basetool_ingest_gate_enforcing{gate="audience"}` (gauge, 2026-09-22, ING-SEC-03) reports whether the
gateway's audience check refuses tokens: `1` while an expected audience is configured, `0` while not.
Until 2026-09-28 it also carried `azp` / `scope` / `tool` for the client-identity gate. Registered
once at startup with a constant value, exactly like `basetool_tracing_enabled`, because every input
is bound at startup. It backs `IngestAudienceGateOff` (the audience at `0` for 30 minutes; the
monitoring plane scrapes production only, so no environment matcher is needed) and the "Ingest
audience gate enforcing" panel. `basetool_ingest_service_account_token_total{outcome}` gained `backoff` beside
`minted` / `cached` / `failed`: a relay refused without a Keycloak call because a grant failed
within the last 5 s, so `failed` keeps counting real grant attempts.
`basetool_ingest_payload_rejected_total` (untagged, `PayloadSizeLimitFilter`) counts each
oversized-body 413 the INGEST-DOS-1 guard refuses — previously silent (no log, no metric) unlike the
sibling bot / rate-limit filters — and backs `IngestPayloadRejectedSpike` (logging audit). Its
backend twin `basetool_request_body_rejected_total` (untagged, `RequestBodySizeLimitFilter`) counts
each oversized non-multipart JSON body the backend refuses with 413 on a capped import path (the
refinery `import-extract`, before Jackson binds it — security review, memory-DoS) and backs
`RequestBodyRejectedSpike`. The
gateway also now emits one INFO access-log line per `/exchange` request (`RequestLoggingFilter`; method /
path / status / duration), matching the backend/frontend one-line-per-request contract
(REQ-OBS-001). Its `basetool_http_error_total{code}` carries `SERVICE_UNAVAILABLE` (unreachable
identity provider *or* unreachable handoff staging), plus `UNAUTHENTICATED` / `ACCESS_DENIED` from
the filter-level rejections — the counters that keep the 401's deliberate `DEBUG` demotion from
costing the signal (REQ-OBS-001, REQ-API-004).

`basetool_on_behalf_of_refused_total{reason}` counts every refused `X-Ingest-On-Behalf-Of` header
under one of five bounded reasons: `not_a_gateway`, `endpoint_not_bound`, `no_authenticated_caller`,
`malformed_subject`, `member_not_live` (ADR-0129). The label is bounded by construction — the values
are constants in `MetricNames`, never caller-supplied. This counter is the **only** place the
reasons are distinguishable: the HTTP answer is deliberately byte-identical for all five so the
endpoint cannot be used to enumerate which subjects exist. Three of the five are alerted
(`OnBehalfOfRefusedSpike` on `not_a_gateway`, `ActingMemberNotLiveRefused`,
`OnBehalfOfWithoutAuthenticatedCaller`) and all five are on the `Basetool operations` dashboard.
`endpoint_not_bound` is deliberately unalerted: the filter sees every path, so that reason absorbs
the ambient internet traffic that carries the header, which is also why the endpoint bound is
checked before the caller. The exchange relay headers (REQ-XCH-010) add three more reasons, eight in
all: `forged_exchange_header` (alerted by `ExchangeRelayHeaderForged`), `exchange_client_invalid`
and `exchange_installation_invalid`.

**Deliberately excluded** (documented so the gap is intentional, not an oversight): notifications
(no org-wide queue — only per-recipient unread, which is PII-adjacent), org units (no lifecycle
status) and missions (a free-text `status` column, not a bounded enum, so it cannot back a
bounded label). Bank amounts and per-user breakdowns are out of scope by rule.

**The Android version policy's source** (REQ-API-020, superseded). The
`basetool_android_version_policy_override{field}` gauge, its `AndroidVersionPolicyOverrideActive`
alert and the `APP_UPDATE_REQUIRED` error code are removed with the app floor (REQ-OBS-018).

**Metrics move with the code.** Every change that adds, renames or removes one of these surfaces
updates its metric in the same change — a new scheduled job without `TaskMetrics`, a new bounded
status queue without a gauge, or a renamed metric that silently breaks a dashboard/alert is
incomplete (epic [#936](https://github.com/krt-profit/basetool/issues/936); the binding
"monitoring moves with every feature" rule ships with the Phase-2 stack).

**CI base-image checks** (REQ-OPS-085) report the latest refresh reason and the age of the
approved pair through GitHub Actions. A failed daily run, a missing result and an overdue
renewal are separate conditions in the [base runbook](../runtime-bases.md). The workflow
has no application scheduler, production credential or production metrics endpoint.

**Alert coverage of these signals.** Previously-unalerted `basetool_*` signals now back named alerts
so an exported metric cannot silently regress unnoticed: the ingest handoff metrics feed
`IngestHandoffErrors` / `IngestStagingUnavailable` (`IngestBackendUnavailable` went with the `/v1`
relay on 2026-09-28); the `basetool_http_error_total`
`SERVICE_UNAVAILABLE`, `ACCESS_DENIED` and `PENDING_APPROVAL` codes feed `IdentityProviderUnavailable`
/ `AccessDeniedSpike` / `PendingApprovalBlockSpike` (and the all-codes HTTP-error panel on dashboard
`07`); the `basetool_keycloak_sync_fetch_failures_total` and `basetool_scheduled_job_step_failures_total`
counters feed `KeycloakSyncFetchFailing` / `ScWikiStepFailing`; and `KeycloakEventMetricsAbsent` guards
the `keycloak_user_events_total` series that `KeycloakLoginErrorSpike` depends on. Keycloak exports a
failed event under the event name without its `_error` suffix and puts the error code into the `error`
label (`event="login", error="invalid_user_credentials"`; `error=""` on success), so every rule and
panel that counts Keycloak failures selects `error!=""` on the base event name — a `*_error` event
name matches no series; `KeycloakLoginErrorSpike` sums `login` and `identity_provider_login` failures
per `realm` and is pinned by `monitoring/prometheus/tests/keycloak_login_error_spike_test.yml`. The 2026-08 logging
audit closed the last three unwatched signals, all in `business-warning`: `basetool_client_error_total`
→ `ClientErrorSpike`, `basetool_session_evicted_total` → `SessionEvictionSpike`, and
`basetool_external_fetch_errors_total{source="scwiki"}` → `ScWikiCensusIncompleteStreak` (each
described with its own metric above, and each listed in the [generated alert catalogue](../../monitoring/alerts.md) with a
panel on dashboard `07` — 42 session evictions, 43 client errors by `kind`, 44 external fetch errors by
`source`). Adding, renaming or removing one of these metrics keeps its alert in
`monitoring/prometheus/alerts/business.yml` in sync in the same change.

#### Amendment (ADR-0297, ADR-0298, ADR-0299, ADR-0301, ADR-0302)

The navigation concept, the home dashboard, the assignee grant and minimum stock levels add these
signals. Every label is bounded by REQ-OBS-006; **the quick-access search term never reaches a
label**, a tag, an MDC field or a log line.

- `basetool_navigation_preference_writes_total{section, outcome}` counter in
  the `navigation` module (`NavigationMetrics`, with names in `NavigationMetricNames`), one increment per preference or dashboard write
  (REQ-UI-032, REQ-UI-034). `section` ∈ `favourites`, `hidden`, `order`, `tabbar`, `display`,
  `dashboard`; `outcome` ∈ `ok`, `conflict` (the `409` of a stale section version), `rejected` (a
  `400` / `403` / `422`). A reset counts once per section it wrote, and a write that moves a page
  between the favourites and the hidden pages counts once for each of the two. The `tabbar` label
  covers the bars of both modes. Registered at zero
  for every pair.
- `basetool_navigation_personalised_accounts{section}` gauge, sampled by
  the `navigation` module's `BusinessGaugeSource` (`NavigationBusinessGauges`) on the
  business-metrics timer: the number of accounts holding a non-default value in that section (for
  `display`: a desktop mode other than the drawer, or the shortcuts switched off; for `dashboard`
  a layout changed from the default), same `section` values. It is the data base for deciding a
  second personalisation round; it carries no
  account label.
- `basetool_inventory_minimum_levels_below` gauge, sampled by the inventory module's
  `InventoryBusinessGauges`: the number of minimum stock levels of active units and listed
  catalogue entries that are low (REQ-INV-067), from the real allocation and not from the notice
  marker. A count only, no unit, material or tier label. The metric is named after the module that
  owns the levels.
- `basetool_quick_access_search_total{kind, outcome}` counter in the frontend's
  quick-access search (REQ-UI-033, `QuickAccessSearchMetrics`), one increment per entity type per
  search, every pair registered at zero. `kind` ∈ the `QuickAccessSearchKind` keys
  (`mission`, `operation`, `material`, `blueprint`, `ship`, `job_order`, `place`);
  `outcome` ∈ `hits`, `empty`, `error` (a contributor that failed closed),
  `timeout` (a contributor that did not answer within 2 s).
- `basetool_notification_created_total{notification_type}` and
  `basetool_notification_muted_total{notification_type}` gain `INVENTORY_STOCK_LEVEL_LOW`, and
  `basetool_notification_timed_produced_total{kind}` the producer kind `stock_level_low`
  (REQ-NOTIF-030).
- `basetool_audit_events_total{domain}` counts the four `MIN_STOCK_LEVEL_*` events under
  `INVENTORY` (REQ-AUDIT-001). No new label value is needed. The one-time migrations that retire the
  special-account grant buckets write their `bank_audit_event` rows without incrementing
  `basetool_bank_audit_events_total`, which counts runtime events only.
- The new endpoints — preferences, widgets, `/quick-access/search`, the stock-level API — are
  covered by `http_server_requests` by route template; the dashboard's ten-minute widget poll and
  the `assignedToMe` read need no metric of their own.

**Dashboard.** `07-basetool-operations.json` carries the panels „Minimum stock levels below their
minimum" (`basetool_inventory_minimum_levels_below`), „Navigation preference writes/hour by section
and outcome", „Personalised navigation accounts by section", „Navigation endpoints 5xx rate",
„Quick-access searches/hour by kind and outcome" and „Quick-access search p95 (seconds)".

**Alerts** in `monitoring/prometheus/alerts/apps.yml`, each with a promtool test and an entry in the [alert catalogue](../../monitoring/alerts.md):

- `QuickAccessSearchSlow` (warning): p95 of the frontend route `/quick-access/search`
  above 1 s for 10 min, pinned by `monitoring/prometheus/tests/quick_access_search_slow_test.yml`.
- `NavigationEndpointsErroring` (warning): the 5xx share of the preference endpoints
  (`/api/v1/navigation/*` on the backend, `/navigation/*` on the frontend) above 5 % for
  10 min, pinned by `monitoring/prometheus/tests/navigation_endpoints_erroring_test.yml`; the
  dashboard's widget and layout endpoints (`/dashboard/*` on the frontend) are in its route
  pattern.

A low minimum stock level is a notification (REQ-NOTIF-030), **never an alert**.

**Enforced by:** `QuickAccessSearchMetricsTest`, `quick_access_search_slow_test.yml`,
`StockLevelNoticeIntegrationTest`, `InventoryBusinessGaugesTest`, `NavigationMetricsTest`,
`navigation_endpoints_erroring_test.yml`

#### Amendment (ADR-0374)

A member's stored choice of the active org unit (REQ-ORG-031) is counted, not audited, like the
navigation preferences (REQ-AUDIT-001, „Deliberately not audited").

- `basetool_active_org_unit_choice_writes_total{target}` counter in the `scope` module (name and
  tag values in `ScopeMetricNames`, counted by `ActiveOrgUnitChoiceMetrics`), one increment per
  stored change of the choice, also when the write was retried after a concurrent switch; an
  unchanged choice, a refused unit (`400`), a stale version (`409`) and a switch that lost the race
  on every attempt count nothing. `target` ∈ `unit` (one
  org unit), `all` (all of the member's org units); neither the unit nor the member reaches a
  label. Registered at zero for both values.

**Dashboard.** `07-basetool-operations.json` carries the panel „Active org unit switches/hour by
target". The count is a usage trend, so no alert reads it.

**Enforced by:** `ActiveOrgUnitChoiceMetricsTest`, `ActiveOrgUnitChoicesTest`

#### Amendment (ADR-0427)

The authority assembly counts every time it withholds a member's stored Admin role because the
access token's `amr` claim does not list `otp` (REQ-SEC-082).

- `basetool_admin_second_factor_withheld_total` counter in the `scope` module (name in
  `ScopeMetricNames`, counted by `CustomJwtGrantedAuthoritiesConverter`), one increment per
  assembly — a cached answer counts nothing — unlabelled; neither the member nor the session
  reaches it. Registered at zero.

**Dashboard.** `07-basetool-operations.json` carries the panel „Admin role withheld for want of a
second factor/hour". Once the realm carries the AMR mapper and every admin holds the realm role, a
count means an admin who signed in without the OTP step or a realm that lost the mapper; the
release check of `deployment.md` reads it, and no alert does yet.

**Enforced by:** `CustomJwtGrantedAuthoritiesConverterTest`

### REQ-OBS-012 — Edge posture assertions (deny / redirect / HSTS probes)

> **Amended 2026-11-30 (ADR-0424).** `blackbox-edge-deny` and the external workflow's deny step
> also assert `404` on Grafana's `/metrics`, `/api/health` and `/swagger`. The workflow's admin step
> covers the `master` realm beside `/auth/admin`, and a new step requires exactly one
> `Strict-Transport-Security` header on each host. The new targets are red from this merge until
> the promotion that ships the edge and Grafana configuration.

> **Amended 2026-10-17 (ADR-0268, #2672).** The API vhost is gone, so the assertions that named it
> are replaced by one that asserts it is **not there**. Removed: the `blackbox-hsts-auth` job and its
> `http_2xx_or_401_hsts` module, the `blackbox-dns-api-a` / `-aaaa` jobs and their modules, the API
> host's target in `blackbox-http-auth`, `blackbox-http-auth-ipv6`, `blackbox-edge-deny` and
> `blackbox-force-ssl`, and the generated admission table of `edge-deny-probe.yml`. Added: the
> `blackbox-api-absent` / `blackbox-api-absent-aaaa` jobs with the inverted `dns_api_absent` /
> `dns_api_absent_aaaa` modules and the
> `PublicApiHostResolvesAgain` alert, plus three steps in `edge-deny-probe.yml` — the API host must
> not resolve, `11261` and `11271` must be closed on the public address, and no edge hostname may
> answer the backend's API. `EdgeHstsHeaderMissing` is narrowed back from `job=~"blackbox-hsts.*"`
> to the one remaining HSTS job.
>
> **The negative probe is red between this merge and the DNS removal.** `api.profit-base.online`
> still resolves until the record is deleted (rollout step 2 of #2672, an owner action outside this
> repository), so `PublicApiHostResolvesAgain` fires and the workflow's first new step fails until
> then. That is the probe reporting a pending rollout, not drift — the same reading REQ-OPS-042 gave
> its admission table between merge and promotion.
>
> **`NXDOMAIN` is not the assertion**, and this was measured rather than assumed: a name that does
> not exist in `profit-base.online` answers `NOERROR` with an empty answer section (NODATA), not
> `NXDOMAIN`, so a module keyed on the rcode alone could never go green. `dns_api_absent` accepts
> both rcodes and fails if **any** answer RR is an `A`, `AAAA` or `CNAME` — which is also what makes
> it catch the CNAME the record actually was. Verified against the live zone in all three states: the
> name as it is today → `probe_success 0`, a name with no record → `1`, another live host's name →
> `0`.

When this requirement was written the security-relevant edge configuration lived only in the NPM
admin database, not in git, so a UI misclick or a proxy-host recreate could silently undo it. Since
ADR-0162 the edge is native nginx and its configuration is in git (`docker/edge/`, rendered at start
by `render-and-run.sh` and applied by `deploy.sh`'s `reconcile_edge`). The assertions stay, because
git only proves what was *meant*: a template that renders differently on a host, a mis-ordered
`location`, a stale container or a proxy in front of the edge can still serve something else. The
monitoring plane therefore **asserts** that posture continuously from where a client stands:

- **`/actuator` edge deny** — the `blackbox-edge-deny` job probes **both** `/actuator/prometheus`
  **and** `/actuator/health` on the two public app hosts (`profit-base.online`,
  `ingest.profit-base.online`), plus Keycloak's `/auth/health` and
  `/auth/metrics` management surface on the app origin and Grafana's login-free `/metrics`,
  `/api/health` and `/swagger` on its host (ADR-0424), with the `http_deny_404` module: probe
  success means the edge answers exactly 404 (the live deny). The whole `/actuator` prefix is denied
  (`location /actuator { return 404; }` in the vhost templates), so neither the metrics surface nor
  the health/liveness/readiness/build-info surface is internet-reachable — Prometheus reaches metrics
  over `net-monitoring-scrape` and the container health check reaches health over `localhost`, so
  neither needs any edge exposure. Health is asserted explicitly (not only metrics) so a deny
  narrowed to just `/actuator/prometheus` cannot silently re-expose the health surface. If any probe
  drifts, the request reaches the app endpoint and `EdgeActuatorDenyBroken` (critical) fires — the
  continuous version of the ADR-0072 compensating control. The daily external `edge-deny-probe.yml`
  re-asserts the `/actuator` denies from a GitHub runner.
- **Force-SSL redirect** — the `blackbox-force-ssl` job probes plain-HTTP port 80 of all three
  public vhosts with `http_force_ssl_redirect` (301/308 + `Location: https://…`, redirects not
  followed); `EdgeForceSslRedirectBroken` (warning) fires on drift.
- **Members-only redirect** — the `blackbox-members-only` job probes `/missions`, `/operations` and
  `/orders` on `profit-base.online` with `http_members_only_redirect`, sending the request as a
  **browser navigation** (`Sec-Fetch-Mode: navigate`, HTML `Accept`) and requiring exactly `302`
  with a `Location` naming `/oauth2/authorization/keycloak`; `EdgeMembersOnlyRedirectBroken`
  (**critical**, 5 min) fires on drift. These three pages answered anonymously until the
  members-only cut-over (REQ-SEC-052, ADR-0159), and this is the only signal that says otherwise
  from where a member's browser stands: `AnonymousSurfaceSweepMvcTest` runs in-process against
  MockMvc and stays green while a cache rule, a stale upstream or a mis-ordered edge `location`
  serves the old public page. It is `critical` rather than `warning` — unlike its posture siblings,
  a drift here means member data is served to the internet, not that a working transport got
  weaker. The navigation shape is load-bearing: the same paths answer `401` to a background call by
  design (REQ-SEC-012), so a probe without those headers would assert the wrong half of the
  contract.
- **Public surface stays public** — the `blackbox-public-surface` job probes the seven frontend
  paths REQ-SEC-052 keeps `permitAll` (`/`, `/impressum`, `/privacy`, `/terms`, `/licenses`, `/robots.txt`,
  `/manifest.webmanifest?locale=de`) with
  `http_public_200_no_redirect` — exactly `200`, **redirects not followed**;
  `EdgePublicSurfaceNot200` (warning, 15 min) fires on drift. This is the inverse of the
  members-only probe and, until 2026-09-13, the half that had none. **`follow_redirects: false` is
  the entire point:** `http_2xx` follows them, so a target there stays green after the path has
  regressed into the OAuth entry point — the probe follows the `302`, Keycloak answers `200`, and
  the module reports success on an endpoint that is now the login page. That reads as coverage and
  is worse than no probe, which is why these targets do not live in `blackbox-http`. The manifest is
  the one with a user-visible failure mode: a browser reads it before any login, so a redirect makes
  every new home-screen install take its name and icon from the login page (REQ-UI-020, ADR-0164);
  the Android App Links descriptor (REQ-SEC-038, superseded) is the one where that trap already
  sprang. No `Accept` header is sent, because the targets span HTML, a manifest and plain text and a
  probe naming one type would assert content negotiation rather than reachability. The probe
  declares itself with `X-Basetool-Probe: public-surface` so the frontend's request cache does not
  mint a Redis session per hit, for the same reason as the members-only probe.
- **Discord login denial page** (REQ-SEC-016, ADR-0030 amendment 1) — the
  `blackbox-public-login-notice` job probes the provider JAR's public notice page
  `/auth/realms/basetool/basetool-notice/discord-membership-denied` with `http_login_notice_403`:
  exactly `403`, redirects not followed, and the German denial text in the body.
  `KeycloakLoginNoticeBroken` (warning, 15 min) fires when it fails while the discovery document
  answers, so a Keycloak outage pages once, as `BlackboxProbeFailed`. The page is the only place a
  person refused by the membership gate learns why; a provider JAR without the resource answers
  `404` and a theme without the message renders a generic error, and neither shows up anywhere
  else, because a denied sign-in is an expected outcome.
- **HSTS** — the `blackbox-hsts` job asserts `Strict-Transport-Security` on the **first**
  response of `https://profit-base.online` (app-side HSTS, security-audit finding H-9);
  `EdgeHstsHeaderMissing` (warning, `job="blackbox-hsts"`). The grafana and ingest vhosts are not
  HSTS-asserted internally. The external workflow requires **exactly one** header on the app, a
  Keycloak path, the gateway and Grafana: the edge sends its own and drops an upstream's
  (REQ-SEC-064), and a browser honours only the first of two.
- **Client protocols** (REQ-SEC-093, ADR-0439) — three jobs probe the app, the gateway's public
  OpenAPI document and Grafana's login page from where a client stands. `blackbox-edge-h2`
  (`https_public_h2_tls13`) wants HTTP/2 over TLS 1.3 and the `Alt-Svc: h3=":443"; ma=86400` that
  announces HTTP/3; `blackbox-edge-h1-tls12` (`https_public_h1_tls12`) wants HTTP/1.1 over TLS 1.2,
  which older external clients depend on; `EdgeClientProtocolRefused` (**critical**, 10 min) fires
  when either fails while the plain HTTPS probe passes, so a full outage pages once as
  `BlackboxProbeFailed`. `blackbox-edge-tls-legacy` (`https_public_tls_legacy`) offers TLS 1.0 and
  1.1 alone and must fail; `EdgeLegacyTlsAccepted` (**critical**, 5 min) fires when it succeeds.
  The blackbox exporter cannot speak QUIC, so HTTP/3 itself is asserted by the daily external
  `edge-deny-probe.yml`, which requests every target over HTTP/1.1, HTTP/2 and HTTP/3 with curl.
- **Post-quantum key exchange** (REQ-SEC-093) — the edge offers the hybrid group `X25519MLKEM768`
  beside the classical ones and enforces nothing yet; the measurement decides whether it may. Every
  access line ends with the negotiated group (REQ-OBS-010). The *Edge* dashboard shows the share of
  client TLS requests that negotiated a hybrid group, per public host, and the client requests by
  group, both over the last hour and **without the blackbox probes**, which are about 95 % of the
  edge's lines (10,801 of 11,391 in one hour, measured 2026-12-09). The share counts requests, not
  handshakes. `EdgePostQuantumKeyExchangeAbsent` (Loki, warning, 10 min) fires when the edge served
  more than ten classical TLS requests in 30 minutes and none over a hybrid group. It relies on the
  probes: the pinned blackbox exporter offers `X25519MLKEM768` on every request (verified against
  an edge that offers the hybrid group alone), so while the edge offers it, hybrid lines never stop. The
  group is matched at the end of the line, where no client-supplied value can stand, so a user
  agent naming the group cannot clear the alert. That anchor needs the line to reach Loki without
  the journal's trailing newline (REQ-OBS-007). The daily `edge-deny-probe.yml` run offers the
  hybrid group alone over HTTP/2 and HTTP/3 from a pinned Fedora image (the runner's OpenSSL has no
  ML-KEM) and requires curl's session line to name it.
- **Keycloak `/admin` allow-list** — asserted **externally** by the daily
  `.github/workflows/edge-deny-probe.yml` run, for `/auth/admin/` and for the `master` realm's
  discovery document, account console and admin login, which share the allow-list
  (`include/admin-allow.conf`, ADR-0424). The internal blackbox exporter cannot carry this
  signal: its probes never arrive from a public address — under Docker they were SNAT'd to the
  bridge gateways, under rootless Podman they reach the edge through `host-gateway` and the
  kernel redirect — and the allow-list in `include/admin-allow.conf` names loopback alone, so an
  internal probe asserts the deny for a source the internet never has. Under rootless Podman a hairpin arrives with the host's own public address,
  which the list does not name (`403`, measured 2026-10-24). The workflow also
  re-asserts the `/actuator` 404 from outside.
- **The retired API surface is asserted absent** (ADR-0268 decision 4, the ADR-0173 rule applied to
  a surface that was removed). A closed hole produces no signal of its own, so a regression — a
  re-added vhost, a re-joined edge network, a published port — would be silent. Two halves, because
  neither vantage point can carry both: the `blackbox-api-absent` and `blackbox-api-absent-aaaa`
  jobs query `1.1.1.1` for the A and the AAAA record with the inverted `dns_api_absent` /
  `dns_api_absent_aaaa` modules — one record type per module, so an AAAA-only re-add is caught
  too — and `PublicApiHostResolvesAgain` (**critical**, 5 min) fires when
  the name carries an address record again, guarded `and on()` against `blackbox-dns-a` so a DNS
  outage pages as `DnsResolutionFailed` rather than as a re-exposure; and the daily
  `edge-deny-probe.yml` run adds, from a GitHub runner, that the name does not resolve, that `11261`
  and `11271` refuse a connection on the public address, and that no live edge hostname answers the
  backend's API. The exporter cannot carry the last two: its probes never arrive from a public
  address, which is the same reason the Keycloak `/admin` assertion lives in the workflow.

  **The host checks carry their own positive control**, because each is an assertion that something
  does *not* answer and would therefore pass for the wrong reason on a runner with no DNS or no
  egress: the DNS step first requires the apex to resolve, the port step first requires `443` to answer,
  and the hostname step requires at least one hostname to answer at all. Each aborts the job rather
  than report a green absence.

  **A status code cannot tell who answered, and that was measured.** `GET /api/v1/terms/status`
  returns `401` on the ingest gateway *and* on Grafana, so "not 401" and "no `WWW-Authenticate:
  Bearer`" are both permanent false positives. The workflow therefore keys on a `2xx` — nothing but
  the backend serves that path — and on the backend's own RFC 7807 `type` URI under
  `/problems/` (REQ-API-019), which neither of the other two emits.

The posture jobs are separate from the `blackbox-http` liveness job; `BlackboxProbeFailed` is
scoped to liveness, and every posture alert carries an `and on()` guard on the main-page probe so
a full edge outage pages once (liveness), not once per posture assertion.

**The identity probe targets are gated in CI, because `prometheus.yml` cannot be derived.** Five
targets name the identity base — the OIDC discovery document (`blackbox-http` and its IPv6 twin), the
Discord login denial page and Keycloak's `/auth/health` and `/auth/metrics` management-surface
denies. Since ADR-0167 the app stack
and Grafana both compose that base from `BASETOOL_KEYCLOAK_HOSTNAME`, but this file is static: nothing
interpolates it, so a domain move never reaches it on its own. `scripts/check-keycloak-issuer.py`
therefore compares instead, in **both** directions — no target under the identity path may sit on
another base, **and** all four required probes must still be present. The second half is not
redundant: a probe relocated to another host *and* another path shape
(`https://keycloak.example/health`) leaves the scan entirely, so a one-directional check would report
success over a shrinking list. An uncovered probe is indistinguishable from a passing one, which is
the premise this whole requirement rests on. The path test is segment-exact rather than a prefix
match, for the reason ADR-0166 records about the edge's `location /auth`: a prefix swallows
`/authorize` and `/authors`.

**IPv6 + public-DNS reachability.** The public vhosts carry AAAA records (owner-confirmed 2026-07-06),
so the edge is also probed over IPv6 and for public DNS resolution: the `blackbox-http-ipv6` /
`blackbox-http-auth-ipv6` jobs re-run the liveness probes pinned to IPv6 (no v4 fallback), and the
`blackbox-dns-a` / `blackbox-dns-aaaa` jobs query a public resolver (1.1.1.1) for the apex's A and AAAA
records. The API vhost of the mobile-client exposure (ADR-0135) had the same pair until ADR-0268
retired the host; `blackbox-api-absent` and its `-aaaa` twin now assert the opposite for that one
name.

The answer-RR assertion uses `fail_if_none_matches_regexp` (“at least ONE answer RR carries an address
of the queried family”), never `fail_if_not_matches_regexp` (“EVERY answer RR matches”), and its regexp
does **not** bind the owner name. On a name that is a CNAME — `api.profit-base.online` is one, an alias
to the apex — the answer section carries the alias RR *alongside* the address RR, so an owner-bound
“every RR” assertion can never hold and the probe fails while DNS is perfectly healthy. That shipped
with the phase-F cut-over and fired `DnsResolutionFailed` for both api jobs from their first scrape on
2026-08-18. The regexp stays anchored to an address literal, so the real failures still fail: NXDOMAIN
(rcode), NODATA (empty answer), and a dangling CNAME whose target has no address record. The same
answer-section reading is what `dns_api_absent` inverts: it fails if any answer RR is an address or an
alias, which is the only form that holds for a name whose removal yields NODATA rather than NXDOMAIN.
For those v6-pinned probes to test the real edge,
the `blackbox-exporter` container needs its own IPv6 egress: the two nets it otherwise joins
(`net-monitoring-core`, `net-monitoring-scrape`) are IPv4-only, so before #1252 the container had **no
v6 route** and every probe CONNECT-failed (`probe_success=0`) purely from the missing local route —
making `EdgeIpv6Unreachable` a **structural false positive** that fired even while the edge answered over
IPv6. The exporter now also joins a dedicated `net-blackbox-v6` network (IPv6-enabled ULA subnet;
`quadlet/systemd/net-blackbox-v6.network` on the Podman host), so the probe exercises the real edge
path and the alert is a **true** signal. On a rootless host that alone is not enough: a container
cannot reach its own host through the host's public address, so the public names are aliased to
the gateway (ADR-0196, `basetool_host_public_name_aliases`), and the IPv6 probes additionally need
the v6 half of that alias (`basetool_host_public_name_aliases_v6`). Under Podman 6 it names the host's
own public IPv6 address, which a container reaches directly; a v6 guest-address mapping reaches no
host service there (ADR-0196 Amendment 3). Without a working v6 alias the v6 probes fail against
themselves while IPv6 serves correctly. `EdgeIpv6Unreachable` (warning) fires only when a
vhost answers over IPv4 but not IPv6 (guarded `on(instance)` against the v4 probe, so a full outage
pages once via `BlackboxProbeFailed`); `DnsResolutionFailed` (warning) fires when the apex stops
resolving an A or AAAA record. Its scope is `job=~"blackbox-dns-.*"`, which the negative probe's job
name deliberately sits outside, so a returning API host pages once, as
`PublicApiHostResolvesAgain`. These are reachability probes, not posture assertions — a v6-only or
DNS-only regression is invisible to the IPv4 liveness job.

**Probe scrape timeout + `TargetDown` scoping (probe-liveness semantics).** Every blackbox `/probe`
job carries its own `scrape_timeout: 15s` (> the 10s module timeout, well under the 30s interval), and
the generic `TargetDown` alert is scoped to
`up{job!~"blackbox-(http|edge|force|members|public|hsts|internal|dns|app|api).*"} == 0` — excluding
all 19 `/probe` jobs while keeping the `blackbox-exporter` self-scrape and every non-probe target in
scope. A new probe job whose name matches none of those prefixes must widen the regex in the same
change, or its scrape-timeout artifacts page as `TargetDown`. On a `/probe` job `up==0` is a **scrape-timeout artifact**, not a
target-down signal: the module timeout previously equalled the global `scrape_timeout` (both 10s), so a
probe that ran to its deadline (an IPv6 connect with no v4 fallback that black-holes, or a slow
internal-TLS handshake under the host's designed memory pressure) tipped the Prometheus→exporter scrape
past the window → `up==0` → a false-critical `TargetDown`. A **genuine** probe failure is
`probe_success==0` while `up` stays 1, caught fast by the dedicated probe alerts above
(`BlackboxProbeFailed` / `EdgeActuatorDenyBroken` / `EdgeForceSslRedirectBroken` /
`EdgeHstsHeaderMissing` / `EdgeIpv6Unreachable` / `DnsResolutionFailed` /
`PublicApiHostResolvesAgain`) and by `CertificateExpiringSoon`
for the internal-TLS jobs; app-down liveness for the `blackbox-internal-tls` targets is paged by the
`basetool-backend` / `-frontend` / `-ingest` scrape jobs, not by their probe. So scoping `TargetDown`
off the probe jobs removes only the false page, not any real signal. (2026-07-12 false-critical fix.)

**Acceptance**

- [ ] `EdgeActuatorDenyBroken` fires when a public app host stops answering 404 on
  `/actuator/prometheus` while the edge itself is up, and stays silent during a full edge outage.
- [ ] `EdgeForceSslRedirectBroken` fires when port 80 of a public vhost stops redirecting to
  `https://`; `EdgeHstsHeaderMissing` fires when the frontend's first response drops the header.
- [ ] The scheduled `edge-deny-probe` workflow fails when
  `https://profit-base.online/auth/admin/` or a `master` realm path answers 2xx/3xx from a GitHub
  runner, when the `/actuator` paths or Grafana's `/metrics`, `/api/health` and `/swagger` stop
  answering 404 externally, or when a host answers with other than one HSTS header.
- [ ] `EdgeClientProtocolRefused` fires when HTTP/2 over TLS 1.3 with the `Alt-Svc` announcement, or
  HTTP/1.1 over TLS 1.2, stops working on a public host while plain HTTPS works, and stays silent
  during a full outage; `EdgeLegacyTlsAccepted` fires when a TLS 1.0/1.1 handshake succeeds
  (`edge_protocols_test.yml`).
- [ ] The `edge-deny-probe` workflow fails when a public host does not answer over HTTP/1.1, HTTP/2
  or HTTP/3, lacks the `Alt-Svc` announcement, or completes a TLS 1.1 handshake, and when the edge's
  own ports 8080, 8443 or 8081 accept a connection on the public address.
- [ ] `EdgePostQuantumKeyExchangeAbsent` fires on classical TLS access lines without a hybrid one
  in 30 minutes and is cleared by an `X25519MLKEM768` line; plain-HTTP lines, error lines and a user
  agent that names the group do not move it (`check-loki-rule-signatures.py`, `$` read as RE2
  does). The edge's access lines reach Loki without the journal's trailing newline, so the alert
  and the two post-quantum panels of the *Edge* dashboard match them
  (`check-monitoring-configs.sh`). The `edge-deny-probe` workflow fails when a public host does not
  negotiate `X25519MLKEM768` over HTTP/2 or HTTP/3 with a client that offers that group alone.
- [ ] `PublicApiHostResolvesAgain` fires when `api.profit-base.online` carries an address record
  again while the apex still resolves, and stays silent while public DNS itself is failing
  (`public_api_host_resolves_again_test.yml`); `DnsResolutionFailed` does not also fire for it.
- [ ] The `edge-deny-probe` workflow fails when the API host resolves, when `11261` or `11271`
  accepts a connection on the public address, or when a live edge hostname answers `/api/v1/**` with
  a `2xx` or with the backend's own problem document — and aborts instead of passing when the runner
  cannot resolve the apex or reach port `443`.
- [ ] `KeycloakLoginNoticeBroken` fires when the Discord login denial page stops answering `403`
  with its text for 15 minutes while the discovery document answers, and stays silent during a
  Keycloak outage (`keycloak_login_notice_alert_test.yml`).
- [ ] `TargetDown` does **not** fire for any blackbox `/probe` job whose `up==0` (scrape-timeout
  artifact), but still fires for the `blackbox-exporter` self-scrape and every non-probe job
  (`targetdown_probe_scope_test.yml`).
- [ ] Every `blackbox-dns-*` module answers `probe_success == 1` against the live zone **as it is
  actually shaped** — including a query name that is a CNAME — while a dangling CNAME, a NODATA
  answer and NXDOMAIN each still fail it.

**Enforced by:** `monitoring/blackbox/blackbox.yml` (`http_deny_404` / `http_force_ssl_redirect` /
`http_2xx_hsts`; `https_public_h2_tls13` / `https_public_h1_tls12` / `https_public_tls_legacy`; the `http_2xx_ipv6` / `http_2xx_or_401_ipv6` / `dns_apex_a` / `dns_apex_aaaa`
reachability modules; the inverted `dns_api_absent` / `dns_api_absent_aaaa`; `http_login_notice_403`) · `monitoring/prometheus/prometheus.yml` (the three posture jobs; `blackbox-public-login-notice`; `blackbox-edge-h2` /
`blackbox-edge-h1-tls12` / `blackbox-edge-tls-legacy`; the
`blackbox-http-ipv6` / `blackbox-http-auth-ipv6` / `blackbox-dns-a` / `blackbox-dns-aaaa`
reachability jobs; `blackbox-api-absent` / `blackbox-api-absent-aaaa`; the per-`/probe`-job `scrape_timeout: 15s`) · `monitoring/prometheus/alerts/infrastructure.yml`
(`EdgeActuatorDenyBroken`, `EdgeForceSslRedirectBroken`, `EdgeHstsHeaderMissing`, `EdgeIpv6Unreachable`,
`EdgeClientProtocolRefused`, `EdgeLegacyTlsAccepted`, `DnsResolutionFailed`, `PublicApiHostResolvesAgain`, `KeycloakLoginNoticeBroken`, scoped `BlackboxProbeFailed`, and the
`TargetDown` regex that excludes the
`/probe` jobs) · `monitoring/prometheus/tests/targetdown_probe_scope_test.yml` and
`public_api_host_resolves_again_test.yml`, `edge_protocols_test.yml`,
`keycloak_login_notice_alert_test.yml` (promtool unit tests) · `scripts/check-keycloak-issuer.py`
(the required identity probes) ·
`monitoring/loki/rules/fake/basetool-log-alerts.yml` (`EdgePostQuantumKeyExchangeAbsent`) and
`scripts/check-loki-rule-signatures.py` · `monitoring/grafana/dashboards/08-edge.json` ·
`scripts/check-edge-nginx.sh` (the group at the end of the access line) ·
`monitoring/alloy/config.alloy` and `scripts/check-monitoring-configs.sh` (the line without the
journal's newline) ·
`.github/workflows/edge-deny-probe.yml`

### REQ-OBS-013 — Telemetry-sink failures are not application errors

A failure to reach the observability plane must never look like an application fault. Detection of
a genuine tracing outage is owned by the `up` targets for the `alloy` and `tempo` scrape jobs and by
the dead-man's switch, **not** by the application's own error log.

> [!warning] Corrected 2026-09-02 — the WARN pin never demoted anything
> Until this date this requirement asserted that pinning `io.opentelemetry.exporter` to WARN made
> the exporter "keep logging OTLP export failures at WARN (not ERROR)", and its acceptance box was
> written as if that were verifiable. **It is not, and never was.** A logback level is a
> *threshold*, not a rewrite: the exporter logs a transport failure at JUL `SEVERE`
> (`HttpExporter.onError`), `jul-to-slf4j` delivers it as ERROR, and ERROR clears a WARN threshold
> untouched. The proof is a production line — `2026-09-02T07:24:04Z ERROR
> io.opentelemetry.exporter.internal.http.HttpExporter: Failed to export spans` — which is an ERROR
> from the very logger the pin covers. The requirement was corrected against reality rather than the
> code being changed to match it, because the behaviour turns out to be acceptable on its own terms
> (below).

**Why the ERROR is tolerable.** The OTel SDK wraps this logger in a `ThrottlingLogger` that caps the
source at five messages per minute and then permanently at one per minute. An OTLP outage of *any*
duration therefore contributes at most ~0.083 errors/second, against `LogbackErrorSpike`'s
`> 0.2 for 10m` — it cannot trip that alert on its own, whatever else is true. And an unreachable
Alloy pages through `TargetDown` (critical, 3m) plus `AlloyConfigReloadFailed` /
`AlloyComponentUnhealthy`, entirely independently of any application log line.

**The pin stays**, and is not dead configuration: its real, residual effect is suppressing the
exporter's INFO chatter. It is deliberately not `OFF`, which *would* satisfy the original wording
literally — Micrometer's `MetricsTurboFilter` gates on the effective level, so `OFF` stops both the
line and the counter — at the cost of the only local breadcrumb for "why is this window's trace
missing".

**Acceptance**

- [ ] `io.opentelemetry.exporter` resolves to an effective level of WARN in all three modules:
  INFO is suppressed, ERROR is **not** (this is the corrected, checkable form of the old claim).
- [ ] A real application error still logs at ERROR and still counts toward `LogbackErrorSpike`.
- [ ] An OTLP sink outage alone cannot trip `LogbackErrorSpike`: the SDK's `ThrottlingLogger` bounds
  the source at <= 1/min, two orders below the rule's `> 0.2/s`.
- [ ] An unreachable Alloy/Tempo is detected by `TargetDown` on those scrape jobs, not by the app's
  log level.

**Enforced by:** `{backend,frontend,ingest}/src/main/resources/application.yml`
(`logging.level."io.opentelemetry.exporter": WARN`) ·
`backend/src/test/java/.../logging/OtelExporterLogLevelTest.java` ·
`monitoring/prometheus/alerts/apps.yml` (`LogbackErrorSpike`) ·
`monitoring/prometheus/alerts/infrastructure.yml` (`TargetDown`) ·
`monitoring/prometheus/alerts/meta.yml`

### REQ-OBS-014 — Monitoring-plane self-observation & pipeline liveness

The monitoring plane must detect its **own** silent failures — a signal that stops flowing
without any alert noticing (frozen gauges, failed config reloads, dead log streams, absent
series). `deploy.sh` reconciles the bind-mounted components (Prometheus/Alloy/blackbox) against the
on-disk config on **every** healthy tick — the config-changing apply, the steady-state idempotence
no-op, all of them — **replacing** a component's process whenever its on-disk config drifts from a
persisted per-service snapshot of what it was last applied (`rt_monitoring_recreate` in
`scripts/lib/container-runtime.sh`: a `systemctl --user restart` of the Quadlet unit on Podman, or
of the system `alloy.service` for the host-native Alloy; a compose force-recreate on Docker). (A
`SIGHUP` cannot be trusted here: the configs are single-file bind mounts and `rsync` replaces the
file by a new inode, so the container keeps reading the old inode until it is recreated — the trap
behind the ingest incident below.) So a missed, lost or rolled-back apply **self-heals** on the next
tick instead of leaving the process on a stale config. Alertmanager, Loki, Tempo and Grafana are
**not** in that reconcile: Grafana file-provisions its dashboards and the Loki ruler polls its rule
directory, while an `alertmanager.yml`, `loki-config.yml` or `tempo.yaml` change needs a manual
restart (`monitoring/README.md`). The Watchdog only proves the pipeline is alive, not that it is correct; the plane
therefore alerts on:

- **Config-reload failures.** A failed SIGHUP silently keeps the last-good config running.
  Prometheus, Alertmanager, Alloy and the blackbox exporter each expose a
  `*_config_last_reload_successful` / `alloy_config_last_load_successful` gauge;
  `PrometheusConfigReloadFailed`, `AlertmanagerConfigReloadFailed`, `AlloyConfigReloadFailed` and
  `BlackboxConfigReloadFailed` (critical) fire when the running config diverges from the deployed
  one. The blackbox exporter's own metrics are scraped by a dedicated `blackbox-exporter` job (its
  `/metrics`, distinct from the `/probe` posture/liveness jobs).
- **An alert rule that is never EVALUATED.** The Loki ruler loads a rule file and **skips** any
  group it cannot parse: the remaining alerts in that group never evaluate, and the only trace is a
  line in the ruler's own startup log. No gauge moves, no scrape fails, and the alerts read exactly
  like alerts that are simply not firing. Nothing validated these files until 2026-09-12;
  `scripts/check-loki-rules.sh` now parses every file and every `expr` as LogQL in CI, and the first
  rule written after it failed that check on a `": "` inside an unquoted YAML scalar. The Prometheus
  side has had `promtool test rules` all along — this closes the same hole on the log side.
- **A config that never LANDED in the running process.** The gauges above only catch a reload that
  was *attempted and failed*; a config that was **never applied to the process** leaves
  `*_config_last_reload_successful == 1` (the last load, at startup, was fine) while the running
  config silently outruns the on-disk one — the 2026-07-11 ingest `TargetDown` (ADR-0090 moved
  ingest's actuator `11262`→`11272`, the committed `prometheus.yml` followed, but the running
  Prometheus kept the retired `11262` target through its **inode-pinned** single-file mount, so even
  the on-disk file being correct did not help). `deploy.sh` stamps
  `basetool_monitoring_config_applied_timestamp{component="prometheus"}` (a node_exporter textfile
  gauge) whenever it restarts Prometheus for a config change; `PrometheusConfigStale` (warning)
  fires when that stamp stays newer than Prometheus's own
  `prometheus_config_last_reload_success_timestamp_seconds` for 15 minutes — long enough for the
  self-healing reconcile to converge, so a persistent alert means it is *not* converging (the
  recreate is failing, or the `basetool-deploy` timer stopped). The acute case (a wrong/absent scrape
  target) still pages `TargetDown`; this is the complementary early signal that the running Prometheus
  config is out of date at all.
- **A reconcile disabled while the stack runs.** `PrometheusConfigStale` has a blind spot of its own:
  its `basetool_monitoring_config_applied_timestamp` stamp is written **only** from inside `deploy.sh`'s
  monitoring reconcile, which returns early when `BASETOOL_MONITORING_ENABLED != true`. On a host that runs
  the monitoring stack but leaves that flag unset, the config-bundle rsync keeps rewriting
  `monitoring/**` on disk every tick while the running containers are never recreated — on-disk
  rule/scrape changes silently never reach the running Prometheus — yet no applied stamp is ever
  produced, so `PrometheusConfigStale` has no data and cannot fire: **the same condition that causes the
  drift disables its alarm** (the 2026-07-13 overnight false-positive re-fire, where the shipped-and-
  promoted v1.3.6 rule fixes lived on disk but the running Prometheus kept the old rules). `deploy.sh`
  closes this by emitting `basetool_monitoring_reconcile_disabled{component="deploy"}` (a node_exporter
  textfile gauge) on its **own** path — `1` when the monitoring plane is running (any of the nine
  monitoring units on Podman, the `basetool-monitoring` compose project on Docker) but the reconcile is
  gated off, `0` when the reconcile is enabled and runs — plus a loud per-tick WARN;
  `MonitoringReconcileDisabled` (warning) fires on the `== 1` gauge after 30m. Because that gauge is
  written precisely in the failure state and never depends on the applied-stamp path, it cannot be
  self-disabled the way `PrometheusConfigStale` was. The fix is `BASETOOL_MONITORING_ENABLED=true` in the
  host `basetool.env`, which `deploy.sh` reads for this one key since 2026-08 (the unit declares no
  `EnvironmentFile=`); an `Environment=` drop-in on `basetool-deploy.service` still works and wins.
- **An Alertmanager config nobody re-rendered.** `alertmanager.yml` carries the SMTP and webhook
  secrets, so it is rendered by hand and no reconcile can apply it; a merged template change stays
  inert until an operator renders it again. In November 2026 the running file predated both
  `group_by: ['alertname']` and the 720 h e-mail cadence: one expiring certificate mailed each of
  nine blackbox jobs every `1h + 5m`, 336 mails in two days. `deploy.sh`'s monitoring reconcile
  therefore exports `basetool_alertmanager_template_info{template_sha256}` — the sha256 of the
  template the deployed release carries — and the render recipe (`monitoring/README.md`), once the
  restart succeeded, writes `basetool_alertmanager_config_rendered_info{template_sha256}` for the
  template it rendered, both node_exporter textfile gauges. `AlertmanagerConfigNotRendered`
  (warning) fires when the first has no partner with the same hash for an hour: a template the
  running file was not rendered from, or a render that was never stamped. Without the deployer's
  series (reconcile gated off) it stays silent; `MonitoringReconcileDisabled` covers that state.
- **The deployer's own heartbeat** (since 2026-09-22). Every other deploy alert reads an outcome a
  tick wrote; none could see ticks that stopped happening. `DeployHeartbeatStale` (warning) fires
  when `basetool_deploy_last_stack_healthy_timestamp` — stamped by every tick that finds the stack at
  target and healthy — is over an hour old, or absent.
- **How long members wait** (REQ-OPS-007). A release, re-apply or heal whose restart window closed
  healthy writes `basetool_deploy_last_restart_window_seconds` — from the window's one stop until
  every stack unit started — and `basetool_deploy_last_restart_window_timestamp` to
  `deploy-restart-window.prom`; the *Ops automation* dashboard shows the last value and its history.
  It carries no alert: a window that does not close fails the health gate and raises
  `DeployRolledBack` or `DeployHealthRestartFailing` already.
- **The scripts that apply a release** (since 2026-10-11). The promotion of v1.14.0 was applied by a
  `deploy.sh` older than the release, and nothing said so. `deploy.sh` now compares the host's scripts
  with the `host-scripts.sha256` of the release (deployed, or incoming on a staging tick) and writes
  `basetool_host_scripts_drift{file,kind}` and `basetool_host_scripts_check_timestamp_seconds`.
  `HostScriptDrift` (warning, 1h) names the file; `HostScriptsCheckStale` (warning, 1h) fires when no
  tick has compared for 12 hours **or the metric is absent** — which is exactly how a host whose
  `deploy.sh` has no such check looks, so the alert covers the host that cannot report on itself.
  A release whose apply-path scripts differ is refused outright (REQ-OPS-045), which stamps
  `DeployFailed`.
- **The stateful services themselves** (since 2026-09-22). An exporter that cannot reach its target
  stays up and scraped, so `TargetDown` never saw a down database. `PostgresDown` (`pg_up == 0`) and
  `RedisDown` (`redis_up == 0`), both critical after 2 minutes, close that; the nightly backup stops
  neither, and its opt-in `--quiesce` stops only the writers, so neither needs a carve-out. `ContainerUnhealthy` (warning, 10 minutes) names any
  container failing its own health check — the podman exporter's `podman_container_health == 1`
  joined to `podman_container_info` for the name — which deploy.sh's targeted restart covers for the
  three application modules only.
- **Two Redis instances, one exporter each** (ADR-0388). `redis-session` holds Spring Session and is
  reached by the frontend alone; `redis-shared` holds the exchange registry mirror and gateway state,
  the ingest handoffs and the three pub/sub channels. `redis-session-exporter` and
  `redis-shared-exporter` are the two targets of the `redis` scrape job, and each target carries the
  static label `redis="session"` or `redis="shared"`, so every `redis_*` series names its instance.
  Every Redis alert — `RedisDown`, `RedisRdbStale`, `RedisRdbSaveFailing`, `RedisAofWriteFailing`,
  `RedisAclDenials` (summed `by (redis)`), `RedisEvictions`, `RedisMemoryHigh`,
  `RedisConnectionsRejected` — fires per instance and names it, its unit, data directory and ACL
  file, and the consequence of that instance: a `redis-session` outage or full memory stops sign-in,
  a `redis-shared` one leaves sign-in working and stops the exchange (`503 REGISTRY_UNAVAILABLE`),
  the handoff and the cross-replica fan-out. `RedisMemoryHigh` reads the instance's own maxmemory
  and states no fixed size. `CoreContainerMetricsMissing` counts both containers among its eight
  core containers. The Redis dashboard (`05-redis.json`) selects the instance with its `redis`
  variable; the exchange, handoff and fan-out alerts and panels name `redis-shared`, the session
  alerts `redis-session`. Locked by `ops_audit_2026_09_alerts_06_redisdown_redis_up_0_pages_after_two_test.yml`,
  `redis_acl_denials_test.yml`, `redisrdbstale_idle_guard_test.yml`,
  `redis_instance_capacity_alerts_test.yml` and `container_presence_test.yml`.
- **Rule-evaluation & notification failures.** The two independent alert evaluators (Prometheus and
  the Loki ruler) must keep evaluating and delivering. `PrometheusRuleEvaluationFailures`,
  `PrometheusNotificationsDropped`, `LokiRuleEvaluationFailures`, `LokiRulerNotificationsFailing`
  (warning) catch a broken rule or a severed Alertmanager link; `PrometheusTsdbProblems` (critical)
  catches WAL corruption / failed compaction; `NodeTextfileScrapeError` and `AlloyComponentUnhealthy`
  (warning) catch a broken ops-automation textfile metric and an unhealthy log/trace component.
- **Log-pipeline liveness.** The log-derived alerts (SSH-compromise, Postgres-FATAL, …) silently
  stop firing if Alloy stops tailing, because `rate()` over an absent stream is empty, not zero, and
  `TargetDown` cannot see a healthy-but-not-shipping Alloy. `LokiIngestSilent` (whole-pipeline
  silence), per-tail `LogStreamSilent` (via `absent()` of that file's
  `loki_source_file_file_bytes_total` gauge) and `LokiWriteFailing` (shipper-side entry drops) — all
  warning — cover it. Alloy sets that gauge when a file's tailer first reaches the end of the file
  and deletes it when the tailer stops, so it is present for exactly as long as the file is tailed,
  quiet or not; its absence means the file is not being tailed at all, the permission-drift failure
  `config.alloy` warns about. **`loki_source_file_read_lines_total` must not be the guard:** its
  series is created by the first line a tailer reads, so after every Alloy restart (each monitoring
  reconcile and each Ansible run replaces the process) a file that receives no new line stays absent
  and fires on a healthy host. `fail2ban.log` is such a file: on a host whose SSH port sees no
  attempts it gains lines only when fail2ban itself restarts. Locked by
  `logstreamsilent_tailer_presence_test.yml`. **`LogStreamSilent` guards eight tails, each its own
  rule with a distinct `stream` label:**
  `host-auth`, `host-auditd`, `host-fail2ban`, `keycloak`, `backend`,
  `frontend`, `ingest` and `ops-deploy`. (It guarded ten until 2026-09-20; the `npm-access` /
  `npm-error` file tails were removed with their producer, NPM.) It is deliberately **one rule per
  path, never an alternation** — `absent()` returns 1 only when the selector matches *nothing*, so a
  combined `path=~"…(backend|frontend|ingest)…"` rule would stay perfectly silent while two of the
  three tails were dead. The one exception is `host-auth`, whose `path=~"/hostlog/(auth\\.log|secure)"`
  is an alternation over two names of which exactly one exists on a given host (Debian vs RHEL). Three ops-automation tails are **not** guarded (`ops-backup`, `ops-cleanup`,
  `ops-restore-drill`): those units are separate or optional installs, and with no file there is no
  series, so a guard would fire forever on a correctly-configured host — their liveness is covered
  metric-side by `BackupStaleOrMissing` / `ContainerCleanupStaleOrMissing` / `RestoreDrill*` instead.
  `LokiWriteFailing` fires on `rate(loki_write_dropped_entries_total[15m]) > 0`; a **persistent**
  firing with `reason="ingester_error"` and no other symptom is most often the idle-container stale-line
  re-delivery guarded by the `stage.drop older_than = "167h"` in `loki.process.container_mask` (see
  REQ-OBS-007) — read the exact rejected stream from Alloy's own `final error sending batch` log line
  before touching Loki limits. The **container-stdout** streams — the `<svc>-stdout` set
  (ADR-0095), `keycloak-stdout`, the `mon-*` streams, `edge`, `acme` and `postgres-*` — are
  deliberately given **no** per-stream liveness alert, for two independent reasons: neither
  container-stdout source (`loki.source.docker` before 2026-09-20, `loki.source.journal` since)
  exposes a per-target `loki_source_file_*` series to take `absent()` of, and a
  native-error breadcrumb is rare by design, so a `rate()`/`absent()` liveness check on such a quiet
  stream would be a permanent false alarm. Whole-pipeline silence is still caught by
  `LokiIngestSilent` — **but not partial silence**: on cutover day the journal source read a path
  that did not exist, every container stream (the edge access log included) was missing, and
  `LokiIngestSilent` stayed green because the file tails alone kept the ingest rate up. The
  persistent journal is provisioned by the Ansible role for that reason (REQ-OBS-007).
- **Dashboard provisioning.** The 13 dashboards under `monitoring/grafana/dashboards/` are
  provisioned as code with `allowUiUpdates: false`, and until 2026-08-29 (#1708) **nothing validated
  them** — no Gradle test, no CI job, no lint script. Every way they can be wrong is silent: invalid
  JSON makes Grafana skip that dashboard with only a line in its own startup log, a duplicate
  dashboard `uid` makes provisioning last-writer-wins so one silently replaces the other, an
  unprovisioned datasource `uid` renders "Datasource not found" on every panel (which reads as "no
  data"), and a duplicate panel `id` makes panel deep links resolve to whichever Grafana finds first.
  `scripts/check-grafana-dashboards.py` gates all four in `repo-lint → grafana-dashboards`, walking
  panels nested in **collapsed rows** as well — those are the panels least likely to be opened and
  so the most likely to have rotted. Its `.test.sh` runs first and asserts each failure mode is still
  detected, so the gate cannot pass vacuously. The check is deliberately **structural**: whether a
  panel's metric has series is a production question and a judgement call (see the counter/gauge
  reading rule above), which is why that stays a periodic review rather than a gate.
- **A panel that is empty by design reads as a broken panel.** The #1708 review found no unit, axis
  or encoding defect in any of the 170 panels — every `*100` panel declares `percent`, none
  double-scales, and all 13 files are clean UTF-8. What it found was the dashboard half of the
  staleness problem: panels that *cannot* populate, sitting next to panels that merely happen to be
  quiet, with nothing to tell a reader which is which. Six now say so in their own description,
  chosen because each has already misled someone: the three resilience4j panels and *Failed systemd
  Units* (blank was the #1713 defect, not a healthy zero), *Discord precheck/hour* (a lazily created
  counter — empty means no linked registration since the last restart), and *Redis fan-out
  pub/sub & errors/hour*. That last one is the sharpest: `basetool_sse_redis_consumed_total` counts
  peer-origin messages only, and production runs a **single backend replica**, so that row is
  permanently absent and correct — while the live-sync rows beside it *do* populate on the same host,
  because backend and frontend are two different processes on one channel. One bridge looks alive and
  the other looks dead, and both are healthy. Describing the panels is the fix; the rest were left
  undescribed on purpose, because 136 blanket descriptions would bury exactly these six.

- **Container-metric blackout.** A container-metrics source can stay "up" while emitting zero
  name-labelled series — cAdvisor did (a real incident, CHANGELOG v1.1.1), and the cgroup collector
  can write a fresh file matching no cgroup — silently blinding the container alerts.
  `ContainerMetricsMissing` (critical, fewer than 10 containers) and `CoreContainerMetricsMissing`
  (warning, fewer than the 8 core app containers) count `basetool:container:present`, which either
  source feeds (they counted cAdvisor's `container_last_seen` until 2026-09-20 and fired permanently
  on the Podman host). `ContainerOomKilled` and `ContainerCpuThrottledHigh` (warning) surface a single
  OOM kill and sustained CFS throttling that the coarse `ContainerRestartLoop` / `ContainerMemoryHigh`
  alerts miss. `ContainerRestartLoop` counts restarts with `changes(…start_time…[15m]) > 3`, **not**
  `increase()` — a start time is a *gauge* (Unix epoch), so `increase()` returned the epoch delta
  between the old and new start times and paged CRITICAL on any single restart, including a routine
  deploy recreate of backend/frontend/ingest (fixed 2026-07-15; the sibling Grafana "Container
  Restarts" panel already used `changes()`; locked by `tests/containerrestartloop_changes_test.yml`).
  The rule reads the normalised `basetool:container:start_time_seconds` (fed on the Podman host by
  `podman_container_started_seconds` joined onto `podman_container_info`), like the dashboard panel.
  That source is the podman exporter, not the cgroup collector, so `ContainerMetricsMissing` does not
  guard it: **`ContainerStartTimeMissing`** (critical, fewer than 10 containers or `absent()`, 10 m)
  does, and the conformance `container-metrics` check lists the series too
  (`tests/containerstarttimemissing_test.yml`).
  The rule keeps only `podman_container_started_seconds > 0`: the exporter reports `-1` for a
  container that has never started, which would otherwise be recorded as that name's start time,
  count towards the `< 10` floor, and turn a recreate seen before its start into two changes
  (`tests/container_start_time_never_started_test.yml`, which fails against the unfiltered rule).
  It read cAdvisor's `container_start_time_seconds` until 2026-09-22 — recorded that morning as a
  known gap, because with cAdvisor removed the series had no producer and the rule could not fire:
  the dead-alert shape this requirement exists for. Its test was rewritten on the Podman shape in
  the same change, one container id per start, because a test that fed the rule the old series had
  stayed green throughout. It is proven to fail against the old expression.
- **The monitoring plane's two host services are watched like containers** (added 2026-09-22).
  Under Podman, `alloy` and `node-exporter` are systemd system units, not containers, so the
  container alerts lost them at the cutover — and neither had a memory ceiling either
  (`MemoryMax=infinity`, no `GOMEMLIMIT`, measured on production). The Ansible role now gives them
  `MemoryMax` + `GOMEMLIMIT` (512M / 360MiB and 64M / 48MiB), and
  `scripts/cgroup-container-metrics.py` reads their unit cgroups (`system.slice/alloy.service`,
  `system.slice/prometheus-node-exporter.service`) under the names they had as containers, so
  `ContainerMemoryHigh`, `ContainerOomKilled` and `ContainerPidsHigh` cover them unchanged.
  `HostServiceMetricsMissing` (warning, 30m) fires when either name disappears while the collector
  reports host services, so a renamed package unit cannot silently take that coverage away again.
  Liveness stays with `TargetDown` (`job="alloy"`, `job="node"`) and `SystemdUnitFailed` (which
  excludes `dnf-makecache.service`: a stock distribution timer that fails when a mirror answers 5xx
  and heals on its next run, hours later; patching is watched by `HostSecurityUpdatesStale`; false
  positive 2026-10-11, `monitoring/prometheus/tests/external_fetch_errors_reason_test.yml`). Locked by
  `tests/host_service_metrics_test.yml` and the collector's self-test.
- **The podman exporter's image list follows the store** (ADR-0403). The exporter re-reads its
  image list on every podman image event. Under journald it saw none: `basetool` is a system
  account, journald keeps its entries in the system journal, which `basetool` cannot read, and
  podman's journald reader waits on that unreadable journal without an error. Its `podman_image_*`
  series stayed the list it read at start. So the service user's podman writes its events to a
  file (`containers.conf.d/60-events.conf`, `events_logger = "file"`), the role fails its run unless
  `podman info` reports `file`, and it restarts the exporter when the drop-in changes. No alert
  reads `podman_image_*`; `check-conformance.py --only podman-exporter-images-current` is the
  check, and it fails when an image a running container uses is not in `podman_image_info`.
- **Container memory pressure is measured on ANONYMOUS memory, not the working set** (amended
  2026-08-02). `ContainerMemoryHigh` (warning) fires when
  `basetool:container:memory_anon_bytes / basetool:container:memory_limit_bytes > 0.90` for 10m —
  cgroup `anon` from `memory.stat`, which cAdvisor published as `container_memory_rss` and the cgroup
  collector publishes as `basetool_container_memory_anon_bytes`. The measurements below were taken
  on the Docker host with cAdvisor's names. It was named
  `ContainerWorkingSetHigh` and divided `container_memory_working_set_bytes` by the limit until a
  plane-wide measurement showed that metric is **not an OOM predictor**: `working_set` = anon + *active*
  file pages, and the file term includes each service's own memory-mapped **binary**, which is clean,
  file-backed and reclaimed by the kernel rather than OOM-killed. On the 32M exporters that binary is
  roughly **half** the working set. Measured 7-day peaks, anon vs. what the old rule reported —
  `alertmanager` 48.3 % / 95.0 %, `alloy` 40.5 % / 94.8 %, `node-exporter` 33.4 % / 83.8 %, both
  `postgres-exporter`s ~42 % / ~78 % — while `blackbox-exporter` (95.3 % anon) was the only container
  in the stack genuinely near its limit. Page cache also expands to fill whatever cgroup limit it is
  given, so the old rule was **unfixable by more RAM**: `alloy` was raised 192M → 256M → 384M → 512M
  chasing it, and its 2026-07-31 jump turned out to be 183.9 MiB of mapped binary re-charged to its
  cgroup when the v1.18.0 image pull landed (page cache is billed to the cgroup that first faults a
  page in), against a flat 190–217 MB `rss`. `rss` is cgroup `anon`, so heap, thread stacks (the
  2026-07-12 ingest native-thread OOM stays covered) and JVM native memory all still count; the JVM
  apps map almost nothing (`frontend` 0.45 MiB, `ingest` 0.11 MiB), so the REQ-OPS JVM budgets are
  unaffected. Kernel slab/stack is out of scope here — `ContainerPidsHigh` below covers the task-count
  angle. Locked by `tests/containermemoryhigh_anon_scope_test.yml`; sizing method and the full table in
  [`monitoring/README.md`](../../monitoring/README.md) → "Go services".
- **cgroup-pids exhaustion.** The `pids` cgroup cap (2048 for the four JVM containers
  backend/frontend/ingest/keycloak) limits **every** task in the container, not just JVM threads —
  unreaped child-process zombies and the OS carrier threads behind virtual threads both count against
  it yet are invisible to Micrometer's `jvm_threads_live_threads`. In the 2026-07-12 ingest
  native-thread OOM the cap was exhausted (by `ssl_client` healthcheck zombies) while that JVM-only
  gauge stayed flat (~36), so `JvmThreadsHigh` never fired and only the post-crash `TargetDown` /
  `DeployHealthRestartFailing` paged — no leading warning at all. That specific zombie source is now
  fixed at the root by **REQ-OPS-019** (`init: true` PID-1 reaping on backend/frontend/ingest);
  `ContainerPidsHigh` (warning) is the observability complement that closes the *monitoring* blind
  spot and catches **any future** pids/task leak (a different zombie source, a thread runaway) before
  the cap is hit. It fires when `basetool:container:pids` (the cgroup `pids.current` task count —
  cAdvisor's `container_threads`, now read directly by the cgroup collector) exceeds **80% of that
  container's own `basetool:container:pids_max`** (= `pids.max`) for 10m. The
  comparison **must be cap-relative and must cover every named container**: a name list misses
  every container it does not name, and a fixed literal such as `1638` (80% of 2048) is
  *unreachable* for the services capped at `pids: 512`, so for those it could not fire even at
  100% of their cap. Grafana fell through both holes: its wget-HTTPS healthcheck forks an
  `ssl_client` per probe that reparents to the Go server (no init, never `wait()`s), and on
  2026-07-26 it sat at 512/512 pids with 493 unreaped zombies and `pids.events max=7445`, refusing
  every fork and reporting `unhealthy` for two days **with no alert mail at all**. The root cause is
  fixed the same way as #1274 — `init: true` on the grafana service in
  `docker-compose.monitoring.yml`, which the generator carries into the unit as `RunInit=true` —
  and the denominator carries a `> 0` guard so a cgroup exporting a zero cap cannot divide to `+Inf`
  and permafire. Headroom is ample: measured on prod, grafana read 100% while the next-highest
  container (tempo) sat at 12.5%. It is the cgroup-level companion to `JvmThreadsHigh` and covers
  keycloak as defense-in-depth — keycloak carries the same 2048 cap but exports no `basetool-*`
  Micrometer series, so `JvmThreadsHigh` cannot see a pids/thread runaway in it at all. Locked by
  `monitoring/prometheus/tests/containerpidshigh_cap_relative_test.yml`. Under Docker the signal
  existed only because cAdvisor's `process` metric group was enabled in
  `docker-compose.monitoring.yml`; under Podman the cgroup collector reads `pids.current` and
  `pids.max` directly and needs no such switch. The 2048 cap is hardcoded to stay in lockstep with
  `JvmThreadsHigh` and the unit's `PidsLimit=`; do **not** raise the cap to silence the alert.
- **One name per container signal, whichever runtime is serving it** (added 2026-09-18, ADR-0163).
  The container alerts above read **normalised recording rules** —
  `basetool:container:{present,memory_anon_bytes,memory_limit_bytes,memory_working_set_bytes,memory_mapped_file_bytes,cpu_usage_seconds_total,cpu_periods_total,cpu_throttled_periods_total,cpu_throttled_seconds_total,pids,pids_max,oom_kills_total}`
  from the cgroup collector, and `basetool:container:{start_time_seconds,network_receive_bytes_total,network_transmit_bytes_total}`
  from `prometheus-podman-exporter` — defined in `monitoring/prometheus/alerts/containers-runtime.yml`,
  not the source series directly. Each was `cAdvisor-family or Podman-family`, both reduced by `name`
  so the two halves were substitutable and the ratio alerts divide without a runtime-specific
  `on(...)` clause. The `or` existed so the cutover could be invisible downstream while production
  (Docker + cAdvisor) and the testing host (rootless Podman) ran side by side; the cAdvisor legs were
  removed on 2026-09-22 with cAdvisor itself (ADR-0203), and each rule now reads the Podman family
  alone, still reduced by `name`. Normalisation also **strips** cAdvisor's `id` /
  `image` labels, so an alert kept its identity across the cutover. The dashboard panels that still
  read cAdvisor names directly were moved onto these rules on 2026-09-22 (CHANGELOG v1.9.2 — they had
  read "No data" since the cutover); `ContainerRestartLoop` was the one consumer left behind and was
  repointed the same day (above).
  The per-alert mapping is `docs/archive/PODMAN_MIGRATION_PLAN.md` → *"The seven alerts, one by one"*.
  `ContainerCgroupCollectorStale` and `ContainerCgroupCollectorFoundNothing` (both warning) watch
  the collector itself, because a collector that stops writing — or writes a **fresh** file
  matching zero cgroups — takes the container alerts down with it silently, which is the failure
  mode the collector's own docstring names: *"an alert that never fires, which looks exactly like a
  healthy system"*. `ContainerCgroupCollectorStale` also fires when the timestamp is **absent** —
  since 2026-09-22; it used to be inert there so the Docker host, which never ran the collector, was
  not paged, and that host is retired. The normalisation, including the
  no-double-alert property during the cutover window, is locked by
  `monitoring/prometheus/tests/container_runtime_normalisation_test.yml`, and the exporter-fed
  rules by `container_network_and_lifetime_rules_test.yml`.
- **Alertmanager routing & root-cause suppression.** One real fault fans out into many true-positive
  downstream symptoms; the notification plane collapses them so an operator sees the cause, not the
  storm. The route groups by `alertname` only (`group_by: ['alertname']`) — grouping *also* by `job`
  needlessly split a multi-target `TargetDown` into one mail per job. Five `inhibit_rules` suppress a
  strictly-more-root cause's symptoms, each joined on a label the two alerts actually share so a
  missing-label match can never over-suppress: (1) an app `TargetDown` mutes that app's warnings
  (`application`); (2) a `BlackboxProbeFailed` mutes that endpoint's cert/edge alerts (`instance`); (3)
  `HostDiskCritical` mutes `HostDiskWarning` (`mountpoint`); (4) a `ContainerRestartLoop` mutes that
  **same** container's resource-pressure warnings — working-set / OOM / CPU-throttle / pids, which a
  crash-looping container trips as a symptom (`name`); (5) a `TargetDown` mutes every warning derived
  from that dead target's series (`instance`, both sides gated `instance=~".+"`). Rules 4–5 were added
  after the 2026-07-15 cascade (a Postgres FATAL crash-looped the `depends_on` chain) sent ~18 mails.
  Cross-service symptoms that carry no shared join label (`FrontendLoginBroken`,
  `BackendCallFailureSustained`, the label-less sync-zero warnings) and the independent criticals still
  fire — inhibition suppresses the *notification*, never the firing, and criticals must keep paging.
  The template is rendered on the host with `envsubst` into
  `/etc/basetool/monitoring/secrets/alertmanager.yml` and validated with `amtool check-config`
  (`monitoring/README.md`). Nothing renders it automatically, and Alertmanager is **not** in
  `deploy.sh`'s reconcile: a merged template change reaches the running process only when an operator
  re-renders the file and restarts `alertmanager.service` (verify `AlertmanagerConfigReloadFailed == 0`
  afterwards). The 2026-09-10 mails spaced exactly `4h + 5m` apart were this gap — the 720 h cadence
  below had been in git for weeks and not in the process — and so was the November 2026 storm of one
  mail per blackbox job every `1h + 5m`. The gap stays, because the secrets keep the render manual,
  but it is no longer silent: `AlertmanagerConfigNotRendered` (REQ-OBS-014, above) fires an hour
  after the running file and the deployed template part. Since 2026-09-22 CI renders the template
  the same way (plain `envsubst`, dummy values) and runs `amtool check-config` over the result, and
  it fails when the template gains a placeholder the documented render does not set — which the
  host render would fill with an empty string. The same check runs `promtool check config` over
  `prometheus.yml` (following its `rule_files`), `alloy fmt --test` and `alloy validate` (gated on
  **empty output**, because `validate` exits 0 on failure) over `config.alloy`, a push of
  journald-shaped lines through its container pipeline that must come out without the journal's
  trailing newline (REQ-OBS-007), and
  `loki -verify-config` over `loki-config.yml`, each in the digest-pinned image
  `docker-compose.monitoring.yml` names (`scripts/check-monitoring-configs.sh`, audit item
  OPS-CI-01); its self-test breaks each file once and must see the matching check fail.
- **Notification cadence — e-mail only, one reminder a day for a critical.** Alertmanager has no
  acknowledged state, so a still-firing alert is re-notified every `repeat_interval` indefinitely. At
  the original 4 h (warnings) / 1 h (criticals) that is six respectively twenty-four identical mails a
  day for as long as the condition holds, and an alert that tests a *state* rather than an event
  never clears on its own — `AuditDomainSilenceAnomaly` on the `ROLE` domain demonstrated it over
  several days in August 2026. A **warning** therefore repeats at **720 h (30 d)**: one mail, plus via
  `send_resolved: true` one resolved mail. A **critical** repeats by mail **once every 24 h** while it
  stays open, all its targets in one mail (owner decision 2026-11-29). E-mail is the **only** alert
  channel — the Discord receiver is removed by the same decision — so an SMTP failure also silences
  `AlertmanagerNotificationsFailing`; the `Watchdog` heartbeat to healthchecks.io still proves the
  plane is alive. Muting an alert before it
  resolves is what a time-boxed **Silence** is for, not a shorter `repeat_interval`. The cadence is
  bounded from below by Alertmanager's `--data.retention` — the notification log that remembers
  “already sent”, default 120 h — so the service definition pins `--data.retention=744h`
  (`docker-compose.monitoring.yml`, carried into `alertmanager.container`'s `Exec=`); raising
  one without the other silently degrades the cadence back to the retention window.
- **One Alertmanager, its HA cluster off.** The plane runs a single Alertmanager, so its gossip
  cluster has no peer to talk to. The same service definition passes an empty
  `--cluster.listen-address=`, which turns high-availability mode off: no listener on `:9094`, no
  wait for gossip to settle, no broadcast queue. With clustering on, the lone instance queued
  broadcasts nobody received until the queue overflowed and logged
  `dropping messages because too many are queued` (`component=cluster`) at WARN — the only WARN
  lines of `mon-alertmanager`. No rule, dashboard or test reads an `alertmanager_cluster_*` series.
  A second instance would need a listen address and `--cluster.peer` back on both.

**A rule whose metric has no series is a dead alert, and the build says so.** The failure mode this
requirement exists for has a quieter form than a broken reload: a rule that is syntactically fine,
deployed, and simply never able to match. It never pages, never looks broken, and the only symptom
is silence — which is indistinguishable from "nothing has gone wrong".

Four were found that way on 2026-08-29, by reading the production Prometheus rather than the rule
files:

| Rule | Metric | Why it had no series |
| --- | --- | --- |
| `CircuitBreakerOpen` | `resilience4j_circuitbreaker_state` | Resilience4j's metrics auto-configuration is `@ConditionalOnBean(MeterRegistry)` and orders itself with `@AutoConfigureAfter(name = "…actuate.autoconfigure.metrics.MetricsAutoConfiguration")`. Spring Boot 4 moved that class into `spring-boot-micrometer-metrics`, and `name =` **ignores a class it cannot find** — so the ordering hint evaporated, the condition ran before the registry existed, and no publisher was created |
| the bulkhead rule | `resilience4j_bulkhead_available_concurrent_calls` | same |
| the retry rule | `resilience4j_retry_calls_total` | same |
| `SystemdUnitFailed` | `node_systemd_unit_state` | the systemd collector talks to systemd over dbus on `/run/systemd/private`, which `--path.rootfs` does not redirect and the container did not mount |

Two follow-ups, both from the Podman cutover. **`SystemdUnitFailed` is alive again**: node_exporter
became a host service (`27-observability.yml`) and its systemd collector now reads the system
manager — which covers `basetool-deploy`, `basetool-backup`, `basetool-restore-drill` and the other system units,
but **not** the application containers, which are `systemctl --user` units of the service user;
their state comes from `prometheus-podman-exporter` (`podman_container_state` /
`podman_container_health`). And **three more joined the table on 2026-09-22**:
`HostMemoryPressureStalled`, `HostCpuPressure` and `HostIoPressure` read `node_pressure_*`, which
node_exporter takes from `/proc/pressure` — and Rocky builds PSI in and switches it off
(`CONFIG_PSI_DEFAULT_DISABLED=y`). Measured on production on cutover day: no `/proc/pressure`, zero
`node_pressure_*` series, five `01-host` panels empty. The rule file's own comment had called an
absent `/proc/pressure` "silent, safe" — true on Ubuntu, where PSI is on by default. The role now
sets `psi=1` with `grubby` and deliberately does **not** reboot, so the three stay dead until the next
boot; `ls /proc/pressure` says whether it has happened.

The distinction that makes this checkable: **a lazily-created counter with no series is good news**
— `basetool_*_errors_total` being absent means the error branch has never been taken, which is
exactly how the #1238 baseline read the live-sync drop counters. **A gauge with no series is a
defect**: it is not being published at all. So the guard is written against the meters whose
*absence* is a defect, not against every metric a rule names.

`AlertedMeterPresenceTest` boots the frontend context and fails the build when a meter an alert
rule depends on is not registered. It is what would have caught the three Resilience4j rules on the
day the Boot 4 upgrade landed, instead of a year later in a production read.

All labels stay bounded (REQ-OBS-006): these alerts read only the exporters' own low-cardinality
series (`job` / `instance` / `reason` / `name` / `path` / `health_type` / `component`), never per-user
or free-text values.

**Enforced by:** `AlertedMeterPresenceTest` (dead-alert guard: a meter an alert rule names must be
registered) · `frontend/.../kernel/backend/Resilience4jMetricsConfig` (publishes the three meters Boot 4
silently stopped publishing) · `ingest/.../observability/Resilience4jMetricsConfig` (the gateway's breaker
and bulkhead meters, which had no series at all until then; `Resilience4jMetricsConfigTest`) · `monitoring/prometheus/alerts/meta.yml` (`meta-self-health` + `meta-log-pipeline`
groups, incl. `MonitoringReconcileDisabled`) · `monitoring/prometheus/alerts/infrastructure.yml`
(container guards, incl. `ContainerPidsHigh` + the `changes()`-based `ContainerRestartLoop`) ·
`monitoring/alertmanager/alertmanager.yml.tmpl` (route grouping + the five root-cause `inhibit_rules`) ·
`docker-compose.monitoring.yml` → `quadlet/systemd/alertmanager.container` (`--data.retention=744h`,
`--cluster.listen-address=`; drift fails `generate-quadlet.py --check`) ·
`monitoring/prometheus/tests/` (`promtool test rules` units, incl. `monitoring_reconcile_disabled_test.yml`,
`containerrestartloop_changes_test.yml` and `container_start_time_never_started_test.yml`) ·
`scripts/check-loki-rules.sh` (every Loki rule file parses and every LogQL expression is valid — a group the ruler skips alerts on nothing) ·
`scripts/check-monitoring-configs.sh` + `.test.sh` (repo-lint `Container checks`: the Prometheus,
Alertmanager, Alloy and Loki configuration files, each validated by its own tool in the pinned image,
and Alloy's container pipeline run on journald-shaped lines) ·
`monitoring/prometheus/alerts/containers-runtime.yml` (the `basetool:container:*` normalisation and
the two collector-liveness alerts) · `scripts/cgroup-container-metrics.py` +
`basetool-container-metrics.timer` and `ansible/roles/basetool_host/tasks/27-observability.yml` (the
host-side collectors, node_exporter, the podman exporter, the persistent journal and `psi=1`) ·
`ansible/roles/basetool_host/tasks/50-podman.yml` (the service user's file events backend, its
read-back and the exporter restart) · `scripts/check-conformance.py` + `.test.sh`
(`podman-exporter-images-current`) ·
`monitoring/prometheus/prometheus.yml` (the `blackbox-exporter` self-metrics scrape job) ·
`scripts/deploy.sh` + `scripts/lib/container-runtime.sh` (`reconcile_monitoring_reload(s)`
self-healing restart + the
`basetool_monitoring_config_applied_timestamp`, `basetool_monitoring_reconcile_disabled` and
`basetool_alertmanager_template_info` textfile metrics; `scripts/lib/deploy-observability.sh`) ·
`scripts/deploy.test.sh` (config-apply / self-heal / reconcile-disabled / template-hash self-tests) ·
`monitoring/prometheus/tests/alertmanager_config_not_rendered_test.yml` ·
`monitoring/grafana/dashboards/13-meta-monitoring.json` (log-pipeline panels) · [alert catalogue](../../monitoring/alerts.md) and [incident response notes](../../monitoring/incident-response.md).

### REQ-OBS-015 — Framework false-positive log noise is removed at the source, not muted

A framework log line that is a false positive for this application — correct behaviour the framework
merely warns about — must be eliminated at its source rather than silenced by raising a logger
threshold (muting hides genuine future messages from the same logger and leaves the dead machinery
running). The canonical case is Spring Data Web's `ProxyingHandlerMethodArgumentResolver`, which
inspects every `@ModelAttribute`-annotated handler parameter whose static type is an **interface**
and, when it is not a `@ProjectedPayload` projection, logs `… is not annotated with @ProjectedPayload
…` at WARN before correctly delegating to the standard resolver. The frontend's
`OrgUnitContextAdvice` cross-injects the already-loaded `List<SquadronDto>` /
`List<OrgUnitMembershipOptionDto>` catalogues between its `@ModelAttribute` methods so each is fetched
once per request and reused (re-deriving them in the dependent method would double the un-cached
`/api/v1/users/me` + `/memberships` round-trip on every non-admin request); `java.util.List` is an
interface, so the resolver emits that WARN for the `availableSquadrons` and `availableOrgUnits`
parameters.

The frontend does **no** Spring Data web binding at all — no `Pageable` / `Sort` / projection
parameters, and the backend is paged through the module's own `PageResponse` DTO — so that resolver
(and the rest of `@EnableSpringDataWebSupport`) is dead weight, present only because
`spring-data-commons` arrives transitively via `spring-data-redis` (the session store). The fix is
therefore to **exclude `DataWebAutoConfiguration`** in the frontend so the resolver is never
registered; the false positive then cannot be raised, and no application logger is muted. The
single-fetch `@ModelAttribute` injection is preserved unchanged. This applies to the frontend only —
the backend genuinely uses Spring Data web paging and keeps the auto-config.

**Acceptance**

- [ ] The frontend context contains no `ProxyingHandlerMethodArgumentResolver` in the
  `RequestMappingHandlerAdapter` resolver chain, so a page render can no longer emit the
  `@ProjectedPayload` WARN for the `OrgUnitContextAdvice` catalogue parameters.
- [ ] No application logger is muted to achieve this (the fix removes the resolver, not the log line).
- [ ] `OrgUnitContextAdvice` still fetches each catalogue at most once per request (the
  `@ModelAttribute` cross-injection is preserved, not replaced by an in-method re-fetch).

**Enforced by:**
`frontend/src/main/java/de/greluc/krt/profit/basetool/frontend/FrontendApplication.java`
(`@SpringBootApplication(exclude = … DataWebAutoConfiguration.class)`) ·
`frontend/src/test/java/de/greluc/krt/profit/basetool/frontend/FrontendApplicationTests.java`
(asserts the resolver is absent from the live chain) ·
`frontend/src/main/java/de/greluc/krt/profit/basetool/frontend/kernel/layout/OrgUnitContextAdvice.java`
(the single-fetch `@ModelAttribute` cross-injection the exclusion protects).

### REQ-OBS-016 — Log levels are changeable at runtime

All three Spring modules expose the Actuator **`loggers`** endpoint (`management.endpoints.web.exposure.include`)
so a logger threshold can be read while the process runs, and — where the posture below allows it —
raised:

```bash
# backend, in prod: on the management port 11271 since ADR-0134, and STILL ROLE_ADMIN-gated there
# — its management chain enumerates health, prometheus and info only, so loggers keeps the main gate.
curl -X POST -H 'Content-Type: application/json' -H "Authorization: Bearer ${ADMIN_TOKEN}" \
  -d '{"configuredLevel":"DEBUG"}' \
  https://backend:11271/actuator/loggers/de.greluc.krt.profit.basetool.backend.catalogue.internal.ScWikiClient

# frontend / ingest, in prod: read only, as the scrape identity — the write is not registered
curl -u "monitoring:${MONITORING_SCRAPE_PASSWORD}" \
  https://localhost:11272/actuator/loggers/de.greluc.krt.profit.basetool.ingest.edge
```

Without it, every DEBUG diagnosis costs a config edit, a redeploy and — because each config is a
single-file bind mount read from a pinned inode — a force-recreate. That is the wrong cost for a
live incident, and it defeats a deliberate design choice: the **most diagnostic lines in this
codebase sit at DEBUG on purpose**, because at INFO an attacker or a routine restart would flood the
log (the bot-protection blocks of `REQ-INGEST-009`, the per-IP rate limit, the open circuit breaker
of issue #1203, a relayed backend 4xx). Those lines existed but were unreachable when they were
needed.

The **read** is available in all three modules on every profile. The **write** is not, and "unreachable
from a public connector" is not a sufficient statement of its posture — it says nothing about the
connector the endpoint actually lives on. The write posture is therefore stated per module. Since
ADR-0134 all three modules serve prod Actuator on an internal-only management port, so what the
posture now turns on is **how wide the permit-all chain on that port is** — and whether the module
has an identity to gate a write on at all:

- **`frontend` + `ingest`, prod — the mutator does not exist.** In prod these two serve Actuator on
  the management port (frontend `18091`, ingest `11272`; ADR-0090). Its chain matches
  `/actuator/**` by **path** and cannot distinguish a read operation from a write one; when it was
  still an unauthenticated permit-all chain, exposing `loggers` there exposed the level change too:
  anything that reached the port could set `ROOT` to `TRACE`, at which point Spring Security,
  WebClient and Netty write bearer tokens and request bodies into a Loki stream retained 744 h. The
  fix removes the operation rather than gating it — `management.endpoint.loggers.access: read-only` in
  each `application-prod.yml`, so the write is never registered. `GET /actuator/loggers` still
  answers on the management port, to the scrape identity only (ADR-0265, REQ-OBS-005).
- **`backend`, prod — the mutator survives, gated on `ROLE_ADMIN`.** Since ADR-0134 the backend has a
  management port too (`11271`), so the difference is no longer *whether* there is one — it is how
  wide the chain on it is. The backend's `ManagementPortSecurityConfig` scopes its `securityMatcher`
  to an enumerated read surface (`/actuator/health`, `/actuator/health/**`, `/actuator/prometheus`,
  `/actuator/info`) instead of `/actuator/**`, so `POST /actuator/loggers/**` selects that chain not
  at all and falls through to the module's *main* chain. `SecurityConfig` requires `ROLE_ADMIN` on it
  (placed after the `/actuator/health` `permitAll()`, before `anyRequest().authenticated()`), while
  `GET` falls through to the authenticated catch-all. The gate does **not** ride the role hierarchy: `OFFICER` is
  refused like any other non-admin. This is why the backend can keep a write the other two must
  delete: it is a resource server with an identity to gate on, and its permit-all chain is narrow
  enough that the mutator never reaches it. Widening that matcher to `/actuator/**` would silently
  un-gate the write — `ManagementPortIsolationTest` asserts it stays 401/403 on the management port.
  The main chain's cookie CSRF protection is on in prod, so `/actuator/loggers/**` is listed in
  `SecurityConfig.CSRF_EXEMPT_PATHS` beside `/api/v1/**` (bearer-only, stateless); without that
  entry the documented bearer `POST` answered 403 for lack of a CSRF token. The `test` profile
  disables CSRF, which hid this; `ActuatorLoggersCsrfArmedTest` re-arms it via
  `app.security.csrf.armed-in-test` and proves an admin write needs no CSRF token while anonymous
  and non-admin callers stay refused.
- **dev / test / e2e — unchanged, full control.** No management port is configured, the
  `application-prod.yml` files are never loaded, so all three modules keep the runtime write. The
  backend's `ROLE_ADMIN` matcher lives in `SecurityConfig` and is profile-independent, so it applies
  locally too.

`/actuator/health*` remains the only actuator path permitted on a public connector; every other one
falls through to `anyRequest().authenticated()`. Level changes are **not persisted** — a restart
returns to the configured levels, so a forgotten `DEBUG` cannot silently outlive the incident that
motivated it. The accepted cost of the split: a prod DEBUG dive is a **backend-only, admin-only**
operation, and raising a frontend or ingest logger in prod is back to a config edit plus a
redeploy.

**Acceptance**

- [x] `GET /actuator/loggers/<name>` reports the effective level in all three modules, on whichever
  connector that module serves Actuator on.
- [x] Backend: `POST /actuator/loggers/**` answers 401 anonymous, 403 for an authenticated non-admin
  (`KRT_MEMBER` **and** `OFFICER`), 204 for `ADMIN`, and the change takes effect without a restart;
  `GET /actuator/loggers` stays reachable for any authenticated user.
- [x] Frontend + ingest under the **prod** profile: the `loggers` write operation is not registered,
  so no caller can change a level — including the scrape identity and a caller on `localhost`.
- [x] No actuator **write** operation is reachable unauthenticated on **any** connector of any
  module — neither the public app connector (404 / authenticated) nor the internal management port
  (operation removed).
- [x] A restart discards a runtime level change.
- [ ] Every endpoint later added to the frontend/ingest `management.endpoints.web.exposure.include`
  list is checked for write operations, and any it has is set `access: read-only` in
  `application-prod.yml` in the same change. **Open** — a convention, asserted by no test today; the
  management port's chain gates by path, not by operation, so it cannot enforce it.

**Enforced by:** the module `application.yml` exposure lists ·
`{frontend,ingest}/src/main/resources/application-prod.yml`
(`management.endpoint.loggers.access: read-only`) ·
`backend/src/main/java/de/greluc/krt/profit/basetool/backend/app/api/SecurityConfig.java` (the
`ROLE_ADMIN` matcher on `POST /actuator/loggers/**`) ·
`backend/src/test/java/de/greluc/krt/profit/basetool/backend/config/ActuatorLoggersAuthorizationTest.java` ·
**Related:** ADR-0090 (management-port isolation and its 2026-08 mutator amendment), REQ-OBS-005
(fail-closed scrape endpoint)

### REQ-OBS-017 — A self-disabled log appender must be detectable

The logging framework's **own** faults must leave a trace, and a shutdown must not truncate the tail
that explains it. Logback reports its internal faults — an appender whose file path could not be
opened, a malformed rolling policy, an encoder that failed to start — only through its internal
status system, which is silent by default unless the failure aborts configuration outright. An
appender can therefore disable itself at startup and every subsequent line addressed to it vanishes
with no error anywhere. The application-side error signal does not help: `logback_events_total` is a
TurboFilter on the **logger**, so it keeps counting events that were never written — the metric looks
perfectly healthy while the file stays empty. All three modules therefore:

- Declare `ch.qos.logback.core.status.OnErrorConsoleStatusListener` as the **first** element child of
  `<configuration>`, so it is installed before any appender is built. It reports WARN/ERROR-level
  status only, to `System.err` — which the `<svc>-stdout` Loki stream (ADR-0095, REQ-OBS-007) already
  ships and which, being outside logback's appender graph, survives precisely the failure it reports.
- Set `<maxFlushTime>5000</maxFlushTime>` on **every** `AsyncAppender` — nine in total, the
  `ASYNC_FILE` and `ASYNC_ERROR_FILE` pair in each module plus the prod-only `ASYNC_JSON_FILE`. The
  logback default is 1 s, after which the worker discards whatever is still queued: the tail lost on
  shutdown is exactly the stretch under investigation after a crash or a forced recreate. 5 s stays
  well below the container stop grace period (ADR-0072), so it cannot itself delay a stop into a
  `SIGKILL`.
- Place the `ERROR`-only `ThresholdFilter` on the `ASYNC_ERROR_FILE` **wrapper**, not on the inner
  `RollingFileAppender`. With `discardingThreshold=0` nothing was ever dropped either way and the
  file content is byte-identical; the win is that the filter chain runs on the **calling** thread, so
  non-ERROR events are rejected before enqueue instead of being copied into the queue with their MDC
  snapshot for the worker to discard — the 128-slot queue, sized for ERROR-only volume, stops
  carrying the full INFO stream.

**Acceptance**

- [ ] An appender that cannot open its target file produces a WARN/ERROR status line on `System.err`
  (and therefore in the `<svc>-stdout` Loki stream) instead of failing silently.
- [ ] A container stop does not truncate the async appenders' queued tail within the stop grace
  period.
- [ ] The `*-error.log` content is unchanged by the filter move (ERROR-only, nothing else added or
  dropped).
- [ ] A parity test pins the status listener, `maxFlushTime` and the filter placement across all
  three configs, plus the frontend's `orgUnitId` pattern slot (REQ-OBS-001). **Open** — the three
  Logback XMLs are asserted by no test today.

**Enforced by:** `{backend,frontend,ingest}/src/main/resources/logback-spring.xml` ·
**Related:** ADR-0095 (`<svc>-stdout` shipping), ADR-0072 (`stop_grace_period`), REQ-OBS-007

### REQ-OBS-019 — The shipper runs in two shapes, and one configuration must be true in both

Alloy is a **container** in the Docker shape (`docker-compose.monitoring.yml`, the pre-cutover
production host and any local monitoring stack) and a **host systemd service** on the Podman host
that runs production since 2026-09-22 (`generate-quadlet.py` translates it to `host-service`,
because a rootless container's supplementary groups are namespace groups and would lose the `adm`
and `systemd-journal` reads it exists for; the RPM from `rpm.grafana.com` is installed and pointed at
the bundled config by `27-observability.yml`). Both read the same `monitoring/alloy/config.alloy`,
which ships in the config bundle. Every path, name and port in that file is therefore a claim about
**two** environments, and on 2026-09-20 none of them held in the second one.

Measured on the testing host before the fix, with the service `active`, its scrape target UP and 112
`alloy_*` series collected: `loki_source_file_read_lines_total` **absent**, all ten `LogStreamSilent`
instances firing, `otelcol_receiver_accepted_spans_total` and `tempo_distributor_spans_received_total`
**absent** rather than zero. A shipper that is up and ships nothing is indistinguishable from a
healthy one at every level except the one nobody checks.

**The rule: a difference between the two shapes is resolved in the host's provisioning, never by
rewriting the shared configuration.** Those paths and names are also written into the alert rules —
the eight `LogStreamSilent` instances pin `path="/hostlog/audit/audit.log"`, `/logs/backend/backend.json`
and their siblings — so rewriting them would have retargeted every one of those rules silently.
Three mechanisms, in order of preference:

1. **A file or directory is elsewhere → bind it into the shape the config expects.**
   `/etc/systemd/system/alloy.service.d/10-log-sources.conf` (template
   `ansible/roles/basetool_host/templates/alloy-log-sources.conf.j2`) recreates `/logs/<service>` and
   `/hostlog` with `BindReadOnlyPaths=` — **directory** binds, `/var/log:/hostlog` wholesale exactly
   as the container mounts it. A first version bound each log file individually and was wrong: a file
   bind resolves to an inode at unit start, and every one of those files is rotated, so after the
   first rotation Alloy would have tailed a file nothing writes to. Distro differences are absorbed in
   `config.alloy` instead: the `host_auth` source names both `/hostlog/auth.log` (Debian) and
   `/hostlog/secure` (RHEL) under one `app="host-auth"` stream, and its `LogStreamSilent` rule matches
   either path.
2. **A port cannot be bind-mounted → an environment variable with the container-shape default.**
   `BASETOOL_ALLOY_LOKI_ENDPOINT` and `BASETOOL_ALLOY_TEMPO_ENDPOINT` default to `loki:3100` and `tempo:4317`,
   so the Docker deployment reads the identical file and is untouched; the Podman host sets them to
   the loopback ports `PODMAN_LOOPBACK_PUBLISH` publishes. Tempo's is **4327**, not 4317, because the
   host-native Alloy binds `0.0.0.0:4317` for its own OTLP receiver and that includes loopback.
3. **A source has no equivalent at all → replace it, and say so.** Container stdout came from the
   Docker API through the socket-proxy; under Podman there is neither, so it comes from the journal
   (`loki.source.journal`, keyed on `__journal_container_name`, which podman's journald driver sets to
   the same value the compose-service label carried). Every mapping rule is otherwise unchanged, so
   the `app=` scheme and every query over it survive. The journal has to be **persistent** for that
   path to exist; on cutover day it was not, and every container stream was missing (REQ-OBS-007).

**Both directions of the boundary count.** When a service moves to the host, container-to-host and
host-to-container are two separate problems with two separate answers, and it is the second that gets
forgotten: `PODMAN_HOST_ALIASES` gave `prometheus` its `AddHost=alloy:host-gateway` when the table was
written, and the four application containers — which *push* spans to `alloy:4318` — were left without
one. That is why the trace pipeline had never carried a span. Production runs with
`MONITORING_TRACING_ENABLED=true`, so the omission would have taken effect at cutover, in silence.

**The conformance suite reads Prometheus from INSIDE the container, for the same reason.** It used
to take the container's IP out of `inspect` and query it from the host, which works on Docker
because its bridge is host-visible. Under rootless Podman the container network is in a user
namespace and the host has no route into it: measured 2026-09-21, `inspect` returned `10.89.0.22`
and a query to it timed out. Three checks read Prometheus — `scrape-targets-up`, `container-metrics`,
`log-streams` — so all three failed at the two cutover steps that exist to catch exactly this class
of problem. The same boundary, in the same direction, as Alloy's push to Loki.

**`container-metrics` reads the collector's names.** It asked for the cAdvisor names alone and
reported all six series missing on a host collecting every one of them as `basetool_container_*` —
"every alert reading them is silently disarmed", about alerts that were armed. The alert rules had
already been taught that normalisation (`basetool:container:present`); this check was the half left
behind, which is the shape a runtime migration leaves when a signal is renamed in one place. It
accepted either family until 2026-09-22 and asks for the `basetool_container_*` names only since
(ADR-0203).

**Preconditions the host must satisfy, asserted rather than assumed.** `adm` membership is necessary
and not sufficient: RHEL writes `/var/log/secure` and `/var/log/audit/audit.log` as `root:root`, so
the group buys nothing until rsyslog is given `$FileGroup adm` and auditd `log_group = adm`. The role
therefore ends by asking whether the `alloy` user can actually **open** both files — the membership
check that preceded it was green on a host where neither was readable.

### REQ-OBS-018 — The API surface must be attributable, and probed before it exists

> [!important] Amended 2026-10-17 (ADR-0268/ADR-0270, #2672 and #2673) — the surface is internal, so
> the caller set is enumerable
> **The attribution requirement stands; the surface it attributes changed.** The vhost and its
> blackbox probes went in #2672 (REQ-OPS-042, superseded), replaced by a probe that asserts the
> opposite — that the API host does not resolve (REQ-OBS-012). `basetool_api_client_requests_total{client_id}`
> stays and is still the denominator of any per-client reasoning.
>
> **`basetool-android` leaves `app.monitoring.api-clients.known-client-ids`**, which now holds
> `basetool-frontend` alone beside the configured ingest gateways and the exchange registry. A token
> from the retired client would therefore be labelled `other` — but it no longer reaches the
> counter at all: since ADR-0270 the decoder refuses a token whose `azp` is not in
> `app.security.jwt.accepted-client-ids` (`basetool-frontend`, `basetool-ingest-gateway`), so a
> request that is counted is one of the named clients, or the gateway acting for a member. That
> makes `ApiUnknownClient` a narrower signal than it was: a sustained `other` is now an exchange
> client the registry does not hold, not unregistered client software.
>
> **The bounded-label discipline is unchanged**, and the two literals still mean opposite things:
> `other` is a client nobody registered here, `none` is a Keycloak mapper regression that blinds
> attribution for every client at once. The audit viewer keeps its `basetool-android` label,
> rendered "Android-App (eingestellt)" / "Android app (discontinued)", because audit rows written by
> the app are historical data that must stay readable.
>
> Removed with the app floor: the `basetool_android_version_policy_override{field}` gauge, its
> `AndroidVersionPolicyOverrideActive` alert and the rule test
> `android_version_policy_override_test.yml` (REQ-API-020, superseded).


Exposing `/api/v1` on its own internet-reachable vhost (ADR-0135) added two questions the monitoring
plane could not answer, and both had to be answerable *before* the surface went live rather than
after the first incident.

**Which client software is calling.** The backend counts every authenticated `/api/**` request on
`basetool_api_client_requests_total{client_id}`, keyed on the token's `azp`. With the Android app
discontinued (ADR-0268) the callers are the web frontend and the ingest gateway, the latter split by
the connected application it relays for; the counter is the only place a request is attributed to
one of them — the denominator of any per-client budget, and the one signal a client kill switch
could ever act on. The label is **bounded** and never taken from the token unfiltered
(REQ-OBS-006): an `azp` is used verbatim only while it names a client the deployment knows —
`app.monitoring.api-clients.known-client-ids` or a configured ingest gateway
(`app.security.ingest-gateway.client-ids`, so the two lists cannot drift) or a client of the exchange
registry (REQ-XCH-003) — collapsing to `other` otherwise and to `none` when the token carries no
`azp` at all. The two literals mean opposite things: `other` is a client nobody registered here,
`none` is a Keycloak mapper regression that blinds the attribution for every client at once. A call
the ingest gateway relays for a connected application counts under that application instead: when
the caller is a configured gateway and names a client in `X-Exchange-Client`, the label is that
client if the exchange registry holds it and `other` if not (`ClientAttribution.relayedLabelOf`,
REQ-XCH-010, REQ-XCH-028). `ApiUnknownClient` (warning) fires on a sustained
`other`; the `none` rule ships staged (below).

That mapping is **not private to this counter**. It lives in `platform.api.ClientAttribution` and is
shared with the audit trail's `client_id` column (REQ-AUDIT-005), which records the same bounded
value on every audited mutation. The sharing is the requirement, not an implementation detail: an
operator who sees a burst on this counter and then filters the audit log for the same client is
joining two answers, and they only mean the same thing while one rule produces both. The two remain
complements — this counter finds the window, the audit column attributes the individual act, which
a counter can never do.

The counter **observes and never refuses**. Refusing is the token decoder's job: since ADR-0270 it
accepts only an `azp` named in `app.security.jwt.accepted-client-ids`, beside the audience check,
so the counter only ever sees a request that is already admitted.

Placement is load-bearing on **both** sides, and the metric is silent rather than loud when it is
wrong. The filter must run **after** `BearerTokenAuthenticationFilter` — before it there is no
`SecurityContext`, every request looks anonymous, and the filter skips anonymous requests by
design, so the metric simply stays empty. It must run **before** `ActingMemberFilter`, which
replaces an on-behalf-of call's authentication with an `ActingMemberAuthentication` that carries no
claims, and before the pending-approval, terms, page-size and per-subject gates, so a client cannot
hide from the counter behind its own 403s and 429s.

That narrow window was missed on the first attempt: `addFilterBefore(…, ActingMemberFilter.class)`
reads as "just before the identity swap" and actually lands the filter at the bearer filter's own
slot, one position too early. The counter therefore recorded **nothing at all** in production
between 2026-08-18 and the fix, while `basetool_ratelimit_requests_total{bucket="subject"}` proved
authenticated API traffic was flowing — that contradiction is what surfaced it. The working spelling
is `addFilterAfter(…, BearerTokenAuthenticationFilter.class)` registered *before* the
`ActingMemberFilter` registration; with two `addFilterAfter` calls on one anchor the earlier
registration ends up earlier, which is measured rather than assumed. `ApiClientMetricsChainTest`
pins both edges, and every wrong variant fails it.

**Why authentication failed.** `basetool_auth_failures_total{reason}` breaks the 401s down by the
RFC 6750 bearer error code (`invalid_token` / `invalid_request` / `insufficient_scope`), plus
`no_credentials` for a request that presented nothing at all and `other` for the remainder, counted
in the one funnel every filter-level rejection passes through. `basetool_http_error_total`
`{code="UNAUTHENTICATED"}` already had the volume; what it could not say is whether a spike is a
malformed header, an expired token, a wrong issuer or a failed audience check — a distinction that
otherwise costs a log-level change on a surface anonymous scanners can reach, and that cost the
ingest gateway an afternoon on 2026-08-03 (REQ-INGEST-011). Only the code is taken, never the
`OAuth2Error` description: Spring embeds the raw decode failure there and it can quote fragments of
the presented token (REQ-OBS-004).

> [!warning] Corrected 2026-09-13 — the RFC code set has no slot for the case that actually happens
> As first shipped this counter answered nothing. A caller presenting no `Authorization` header
> never reaches `BearerTokenAuthenticationFilter`'s failure path: `ExceptionTranslationFilter`
> raises a plain `InsufficientAuthenticationException`, which is not an
> `OAuth2AuthenticationException` and therefore carries no RFC code — RFC 6750 §3.1 says a resource
> server SHOULD omit one for exactly this case — so it collapsed into `other`. Measured on
> production: **6 618 of 6 618** backend 401s and **4 927 of 4 927** ingest 401s read `other`, with
> `invalid_token` at a flat zero. `no_credentials` is the fix (ADR-0173), and it leaves `other`
> meaning what it always claimed: an unenumerated failure worth investigating.

**The 401 volume on these surfaces is a designed constant, not a signal.** The ingest gateway's root
is probed every 30 s expecting a 401 — that is the whole point of the `http_2xx_or_401` module
(below). Until ADR-0268 three further jobs probed
`https://api.profit-base.online/api/v1/terms/status` the same way; they went with the vhost, so the
backend's own share of this floor is gone. The exchange service document `GET /exchange/v1` and
the member catalogue route `GET /exchange/v1/catalog/manufacturers` are probed every 30 s as well, with the
stricter `http_401` module (`blackbox-http-401`, REQ-XCH-028): a `200` there would mean the
exchange answers without a token. Each adds about 0.03/s of `no_credentials` in the `exchange`
scope and of `unauthenticated` with `client_id="none"` to the exchange refusals, far below
`IngestUnauthenticatedFlood`'s 1/s. Of 601 401s sampled at the edge in one hour, **600 carried `Blackbox-Exporter/0.28.0`** and
one was an outside scanner. With the API host probes the floor under the backend's 401 rate was
**~0.1/s**. Re-measured without them (#2675), over the 21 days to 2026-11-10, the backend's
`no_credentials` rate is a flat **0.0333/s** (maximum 0.035, p99 0.0333): exactly the internal TLS
probe of `https://backend:11261` at its 30 s interval, the only probe the backend answers with a
`401`. The floor rises with every probe target added.

That floor is why `BackendAuthFailureSpike` no longer watches 401 volume. It watches
`reason="invalid_token"` — a token that *was* presented and rejected, which a probe, a scanner and a
pre-login navigation can never produce — so the series is a true zero and a `> 0.05/s` threshold is
meaningful rather than a fraction of the monitoring plane's own traffic. `IngestAuthFailureSpike`
does the same on `basetool_ingest_auth_failures_total`. The volume half lives on separately as
`BackendUnauthenticatedFlood` (`reason="no_credentials"`, `> 0.3/s for 15m`, nine times the
backend's floor), with `IngestUnauthenticatedFlood` (`> 1/s for 15m`) its twin on the gateway, each
about an order of magnitude above its own floor (`backend_unauthenticated_flood_floor_test.yml`). **Adding a blackbox target changes that floor and the number above must be
re-measured in the same PR** (ADR-0173).

> [!note] `uri="UNKNOWN"` on a rejected request is a known, open gap
> Micrometer tags `http_server_requests` from the handler mapping, and a filter-chain rejection
> never reaches the `DispatcherServlet` — so **no** 401 carries a path, on either module. Neither
> does the access log: `RequestLoggingFilter` is ordered inside the security chain and never runs
> for a rejected request, and the 401 itself is logged at `DEBUG` by design (REQ-OBS-001) to keep
> scanner noise out of production. The path of a rejected request is therefore recoverable only from
> the edge access log. ADR-0173 states this deliberately rather than closing it; closing it means
> either a bounded surface label on the counter or re-ordering the logging filter.

**Probes for a host that does not resolve yet.** *The probes this paragraph records were removed with
the vhost on 2026-10-17 (ADR-0268, #2672); REQ-OBS-012 carries what replaced them. The rule below is
why the paragraph stays.* The API vhost's liveness, IPv6 twin, `/actuator`
edge deny, Force-SSL, HSTS and DNS A/AAAA probes were written, reviewed and deployed **staged** —
present in `prometheus.yml` and the external `edge-deny-probe.yml` as commented targets — with the
blackbox modules they need shipped live and inert, and all of them were enabled in one commit on
2026-08-18 once the vhost resolved (procedure and record:
[`MONITORING_ROLLOUT_RUNBOOK.md`, Appendix C](../archive/MONITORING_ROLLOUT_RUNBOOK.md), archived).
The rule outlives that surface: an un-staged probe of a host that does not exist pages
`BlackboxProbeFailed` and `DnsResolutionFailed` from the minute it merges, and a permanently-firing
channel is one an operator stops reading (REQ-OBS-014). A future public surface ships its probes
staged — held outside the live configuration, written out in its spec or PR rather than as
commented-out targets — and enables them all-or-nothing, widening the affected alert scopes in the
same edit; a partially enabled probe set reads as "monitored". Amended 2026-09-25 (ADR-0214): staging
used to mean commented-out entries in the live files.

**Retiring a surface inverts the rule, it does not suspend it.** A probe that asserts a host is
*absent* is the mirror image of one that asserts it is present, and it is red for the window between
the merge that removes the surface from the repository and the owner action that removes it from
production — here the DNS record (#2672 rollout step 2). That window is named in REQ-OBS-012's
amendment so the red reads as a pending rollout rather than as drift, which is the same courtesy the
staging rule extends in the other direction. What does **not** carry over is "ship it inert": the
assertion is the point of the change, and a negative probe held back is a removal nobody is
watching.

The liveness probe deliberately targeted an **allow-listed path that answers 401**
(`/api/v1/terms/status`), not the vhost root: the vhost was a default-deny allow-list that 404'd its
own root, so a root probe would have asserted nothing about the backend behind it and would have
failed on a perfectly healthy edge. For the same reason HSTS used the `http_2xx_or_401_hsts` module
rather than loosening the frontend's `http_2xx_hsts` assertion. That choice of path outlived the
probe: REQ-OBS-012's replacement assertion reuses it, because a `2xx` there is still something only
the backend can produce.

**Acceptance**

- [x] Every authenticated `/api/**` request is counted under a bounded `client_id`; an unregistered
  client reads as `other` and its `azp` never becomes a label (`ApiClientMetricsFilterTest`).
- [x] The filter sits strictly between `BearerTokenAuthenticationFilter` and `ActingMemberFilter` in
  the chain as built, so an authenticated request is counted at all and a gateway call keeps its own
  client identity (`ApiClientMetricsChainTest`, both edges asserted).
- [x] A relayed exchange call counts under the registered client the gateway names, `other` for an
  unregistered one, and a non-gateway caller naming a client keeps its own label
  (`ClientAttributionTest#relayedLabelOf_namesARegisteredClientOnlyFromTheGateway`).
- [x] An encoded path spelling cannot drop a request out of the attribution (REQ-SEC-029).
- [x] Every 401 is counted under its RFC 6750 code, an unknown code collapses to `other`, and a 403
  is not counted as an authentication failure (`SecurityProblemResponseHandlerTest`).
- [x] A request presenting no credential at all is counted as `no_credentials` — in both spellings,
  `InsufficientAuthenticationException` and `AuthenticationCredentialsNotFoundException` — and never
  as `other` or `invalid_token`, in the backend and the ingest gateway alike
  (`SecurityProblemResponseHandlerTest` in both modules).
- [x] The brute-force alerts fire on a rejected token and stay silent for credential-less traffic at
  any volume, so the deployment's own blackbox probes cannot page it
  (`tests/authfailure_reason_scope_test.yml`, both directions asserted).
- [x] `ApiUnknownClient` fires on sustained `other` traffic, stays silent for known clients at any
  volume, and does not claim the `none` series (`tests/apiunknownclient_scope_test.yml`).
- [x] The staged probes are enabled and `EdgeHstsHeaderMissing` is widened to
  `job=~"blackbox-hsts.*"` in the same edit (2026-08-18, archived runbook Appendix C). Their **green** state
  is a deploy-time observation, not a repo property: confirm every new `blackbox-*` target is `up`
  with `probe_success == 1` after the config reaches production.
- [ ] The staged `ApiClientAttributionBlind` rule is enabled once a week of production data shows the
  `none` series flat at zero. **Open**. Amended 2026-09-25 (ADR-0214): the rule sat commented out in
  `monitoring/prometheus/alerts/business.yml` and went with the comments; its definition is kept
  here until it is enabled (in the `business.yml` group that holds `ApiUnknownClient`):

  ```yaml
  - alert: ApiClientAttributionBlind
    expr: sum (rate(basetool_api_client_requests_total{client_id="none"}[10m])) > 0
    for: 15m
    labels:
      severity: warning
    annotations:
      summary: "API requests arrive without a client identity (azp missing)"
      description: "Authenticated /api/** requests carry no azp claim, so basetool_api_client_requests_total can no longer attribute traffic to a client and ApiUnknownClient is blind. This is a realm-side regression (a removed/renamed protocol mapper on the client's dedicated scope), not a caller problem."
  ```

**Enforced by:** `ApiClientMetricsFilter`, `ApiClientMetricsProperties`,
`SecurityProblemResponseHandler` (backend) · `monitoring/prometheus/alerts/business.yml`,
`monitoring/prometheus/alerts/apps.yml`, `monitoring/prometheus/prometheus.yml`,
`monitoring/blackbox/blackbox.yml`, `.github/workflows/edge-deny-probe.yml`,
`monitoring/grafana/dashboards/07-basetool-operations.json` ·
**Related:** ADR-0135, ADR-0129 (the identity swap this filter must precede), ADR-0134, REQ-OBS-006,
REQ-OBS-011, REQ-OBS-012, REQ-OBS-014, REQ-SEC-029, REQ-INGEST-011

### REQ-OBS-020 — A security expression that cannot be evaluated is counted and alerted

A `@PreAuthorize` expression that Spring Security cannot evaluate — a renamed or missing security
bean, a method that no longer exists with that arity, an expression that yields no decision — is
refused **fail-closed** with `400 ILLEGAL_ARGUMENT` (owner decision D-19, plan
[`DOMAIN_MODULARISATION_PLAN.md`](../archive/DOMAIN_MODULARISATION_PLAN.md) §2). The response contract is
unchanged; what was missing is that the refusal reached only the users, never the monitoring: every
call of the gated operation answered 400 and the only trace was a WARN line among ordinary bad
requests.

- **The counter.** `GlobalExceptionHandler#handleIllegalArgument` bumps
  `basetool_security_expression_failures_total{kind}` when the `IllegalArgumentException` was
  raised by Spring Security itself (its throw site is in `org.springframework.security`): `kind`
  is `evaluation` when the SpEL evaluation threw (an `EvaluationException` cause — the
  unresolvable bean or method) and `other` for the rest (an expression that yields neither a
  boolean nor a decision). Two literal values, never the expression or the bean name (REQ-OBS-011);
  the expression stays in the WARN line, where it always was. Both series are registered at zero
  when the handler starts, so the first failure after a deploy is an increase `increase()` can see.
  Any other `IllegalArgumentException` keeps answering the same 400 and is not counted.
- **The alert.** `SecurityExpressionEvaluationFailed` (`business.yml`, beside
  `AccessDeniedSpike`, warning): any increase over 10 minutes on the backend. The series is a true
  zero — a bean method's own runtime exception (a 404, a 403) passes through SpEL unwrapped and is
  not counted, so no ordinary client input moves it — and one failure is a
  deploy defect, not noise. A dashboard panel on `07` plots both kinds.
- **The guard upstream.** REQ-SEC-075 resolves every bean reference against the context at build
  time, so this alert is the net for what a test cannot see (a bean that exists in the test
  context but not in production, a profile-conditional bean).

**Acceptance**

- [x] An unresolvable bean in a real `@PreAuthorize` evaluation is counted as `evaluation`, an
  expression without a decision as `other`, and both still answer `400 ILLEGAL_ARGUMENT`; an
  ordinary `IllegalArgumentException` is not counted (`SecurityExpressionFailureMetricTest`).
- [x] Both series exist at zero before the first failure.
- [x] The alert fires on a single failure and stays silent on a flat zero and once the window has
  passed (`tests/security_expression_failures_test.yml`).

**Enforced by:** `GlobalExceptionHandler`, `MetricNames#SECURITY_EXPRESSION_FAILURES` ·
`SecurityExpressionFailureMetricTest` · `monitoring/prometheus/alerts/business.yml`,
`monitoring/prometheus/tests/security_expression_failures_test.yml`,
`monitoring/grafana/dashboards/07-basetool-operations.json` · **Related:** REQ-SEC-075,
REQ-API-004, REQ-OBS-011

### REQ-OBS-021 — The hand-mirrored platform classes keep one security floor in all three applications

The backend, frontend and ingest each keep a copy of `CorrelationIdFilter`, `ManagementPortSecurityConfig`
and (backend, ingest) `KeycloakTrustSupport`. The copies differ where their application differs,
so byte equality is not the rule; what cannot drift is the security floor each one gives:

- **Correlation id.** An inbound id that could break a log line or a response header (control
  characters, spaces, quotes, `%`, `$`, non-ASCII) is never echoed or bound to the MDC; no id is
  longer than 128 characters; an id that is already safe comes back unchanged; an absent or blank one
  becomes a fresh UUID. The three filters treat an over-long inbound id differently on purpose (backend
  and frontend truncate it, the ingest mints a new one), so the contract states only the common part.
- **Management port.** Each `ManagementPortSecurityConfig` is active only with `management.server.port`,
  permits only through its own security matcher, is stateless, keeps no request cache and does not touch
  CSRF protection; the three applications expose the same web Actuator endpoints. The backend
  enumerates the read endpoints it opens, the frontend and ingest open `/actuator/**`, which is safe
  only because CSRF stays armed there: the chains leave Spring Security's default alone, which the
  parity test pins by refusing any mention of CSRF in them (the backend's own armed check is
  `ActuatorLoggersCsrfArmedTest`).
- **Keycloak trust.** The backend and ingest `KeycloakTrustSupport` are the same code apart from
  comments, imports and the name of the read-timeout constant: the bundle's own trust managers,
  HTTP/1.1, hostname verification on.

**Acceptance**

- [x] The same list of injection attempts and length edges runs through all three filters and every
  outcome holds the contract (`CorrelationIdFilterTest` in each module over `CorrelationIdParity`); the
  contract is proven able to fail (`CorrelationIdParityTest`).
- [x] The management chains and the exposure lists are pinned as above, and the two trust-support
  copies are equal after comments are removed (`PlatformMirrorParityTest`); a planted change to the
  ingest copy fails it. The sources it reads are declared inputs of the backend `test` task, so a
  change in the ingest or frontend module cannot leave the result cached.

**Enforced by:** `CorrelationIdParity`, `CorrelationIdFilterTest`, `PlatformMirrorParityTest`,
`ObservationPrivacyFilterMirrorParityTest` · **Related:** REQ-OBS-002, REQ-OBS-005, REQ-OBS-016,
REQ-SEC-014, REQ-SEC-024

### REQ-OBS-022 — The P4K import reports when it is due, what each run did and every refused upload

The P4K catalogue import ([`p4k-catalogue.md`](p4k-catalogue.md),
[ADR-0335](../adr/0335-the-p4k-import-reads-catalogue-version-2-behind-a-synchronous-live-only-gate-and-records-every-run.md),
[ADR-0336](../adr/0336-a-complete-p4k-kind-sweeps-vanished-rows-behind-a-mass-guard-and-every-run-keeps-a-change-report.md))
is observable on three axes: whether a new import is due, what the last applied run did, and which
uploads the gate refused. The queue gauge `basetool_p4k_import_job_pending_count`, the counter
`basetool_p4k_import_jobs_total{outcome,kind}` and the alerts `P4kImportStuck` /
`P4kImportRunningStuck` / `P4kImportFailed` of REQ-OBS-011 stay as they are; they are where a failed APPLY shows, since `p4k_import_run` holds
successful runs only. A P4K APPLY writes no `external_sync_run` attempt, so the `CatalogueAttempt*`
alerts never carry `source="P4K"`.

- **"P4K import due".** The signal compares versions only; there is no age rule. Versions compare
  semantically as major.minor.patch (`P4kGameVersion`; `4.10.2-LIVE.12881860` reads as `4.10.2`,
  `4.10` as `4.10.0`). The UEX version is the highest `game_item.uex_game_version_seen`; UEX
  attempts carry no source-wide build. The SC Wiki version is the `game_version` of the newest
  complete (`SUCCESS` / `UNCHANGED`) SC Wiki `CATALOGUE` attempt in `external_sync_run`
  (REQ-OBS-011), the build the whole sweep was pinned to. The import is due when the UEX version
  **or** the Wiki version is newer than the patch version of the last APPLY run with a known
  version (`P4kImportDueService`).
- **An APPLY run's patch version.** It is `source.build.publicPatch` of the
  [catalogue contract](https://github.com/p4kx-org/p4kx/blob/main/docs/basetool-catalog.md) when
  present. When that is `null`, the version of `source.build.branch` serves as a lower bound, only
  if the branch matches exactly `sc-alpha-<major>.<minor>.<patch>` (`sc-alpha-4.10.2` → at least
  `4.10.2`), since one branch serves several public patches; otherwise the run's version is unknown
  and the run is no basis for the comparison. A lower bound is compared like a patch version, so a
  later public patch of the same branch reads as due until a catalogue with `publicPatch` is
  applied. The run records whether its version is a public patch or a branch lower bound. With no
  successful APPLY run of known version the import counts as due. The Build number
  (`changeNumber`) is never used in its place.
- **Where it shows.** A "P4K import due" banner on `/admin/p4k-import` appears as soon as the
  condition holds; the page reads it from `GET /api/v1/catalog/admin/import/p4k/due` on load and
  again after an APPLY finishes. The gauge `basetool_p4k_import_due` is `1` while the condition
  holds, never-run included. The alert `P4kImportDue` (`severity: warning`) fires once it has held
  for 7 days, with an `absent()` companion in the same rule for a backend that exports no due gauge.
  There is no notification type for it.
- **Per-run gauges.** `P4kCatalogueBusinessGauges`, a `BusinessGaugeSource` sampled by
  `BusinessMetricsCollector` (REQ-OBS-011), reads the last two APPLY runs from `p4k_import_run` /
  `p4k_import_change` and publishes:
  - `basetool_p4k_import_last_run_rows{kind,outcome}`: the last run's rows per kind and outcome
    (`matched`, `unmatched`, `added`, `vanished`, `reappeared`, `changed`); `vanished` is the rows
    the run's sweep stamped. A kind the run did not list reads 0.
  - `basetool_p4k_import_last_run_unknown_grades` and `basetool_p4k_import_last_run_unknown_classes`:
    the last run's `UNKNOWN_VALUE` report rows of kind `ITEM` with `field_name` `grade` and
    `itemClass` (REQ-OBS-023). The item reconciler reports them under those two field names. An
    unknown count field of an item's default mounts is an `UNKNOWN_VALUE` row of kind `ITEM` with
    `field_name` `defaultMountEditability` (REQ-P4K-084), and a fuel tank whose capacity is
    unreadable one with `field_name` `resourceContainers.capacity` (REQ-P4K-100), and a mining
    laser value that is unreadable one with `field_name` `miningLasers.<path>` (REQ-P4K-105); they
    show in the change report only and have no gauge of their own.
  - `basetool_p4k_import_last_run_item_class_null_ratio`: the share, 0 to 1, of the catalogue's
    items whose `itemClass` is `null` or blank, stored per run in
    `p4k_import_run.item_class_null_share` (an unknown value is a value, not a `null`); `NaN` before
    the first run that recorded it. `basetool_p4k_import_last_run_item_class_null_ratio_change` is
    the last run's share minus the previous run's, `0` when either is unknown.
  - `basetool_p4k_import_last_run_pledge_dataset_held`: `1` when the last run's sweep result lists
    the pledge dataset (`kind` `SHIP_PLEDGE`) as `SKIPPED_MASS_GUARD`, so its mass guard held the
    dataset part and the admin did not override it (REQ-P4K-087); `0` otherwise, before the first
    run and for a run without that kind.
  - `basetool_p4k_catalogue_stamped_rows{kind}`: the P4K-known rows a sweep stamped as gone and no
    later run matched again.
  - `basetool_p4k_review_cases_open{kind}` and `basetool_p4k_review_case_open_oldest_age_seconds` count underlying open cases, including grouped cases and pending repairs (REQ-P4K-049).

  The starmap kind is `kind="STARMAP_OBJECT"` in these gauges: its `matched`, `added` and
  `changed` rows count the starmap objects, its `unmatched` rows the UEX location rows the run left
  unlinked, and `basetool_p4k_review_cases_open` its open link reviews
  ([ADR-0345](../adr/0345-the-p4k-starmap-tree-leads-and-uex-locations-link-to-it.md)) and its
  storage places whose object left the game or no longer offers player storage (REQ-P4K-088). The shop
  kind is `kind="SHOP"`: its `matched`, `added` and `changed` rows count the shops, its `unmatched`
  rows the shops the run left without a UEX terminal, and `basetool_p4k_review_cases_open` their
  open link reviews
  ([ADR-0347](../adr/0347-p4k-shops-join-uex-terminals-by-place.md)). The blueprint categories
  are `kind="BLUEPRINT_CATEGORY"` (REQ-P4K-027). The reputation records are
  `kind="REPUTATION_STANDING"`, `"REPUTATION_SCOPE"`, `"REPUTATION_CONTEXT"`,
  `"FACTION_REPUTATION"` (REQ-P4K-089), `"REPUTATION_PERK_LIST"` and `"GAME_FACTION"`
  (REQ-P4K-090); the blueprint pools are `kind="BLUEPRINT_POOL"` (REQ-P4K-106); the contracts and contract
  scenarios are `kind="CONTRACT"` and `kind="CONTRACT_SCENARIO"` (REQ-P4K-109); the resource types
  are `kind="RESOURCE_TYPE"` (REQ-P4K-113), the cargo loading records
  `kind="CARGO_LOADING_RULE"` (REQ-P4K-120). None of them opens a review case, so their
  `basetool_p4k_review_cases_open` reads 0. The pledge dataset is `kind="SHIP_PLEDGE"`
  (REQ-P4K-087): its rows count the dataset's entries, `basetool_p4k_review_cases_open` its open
  review cases (`PLEDGE_AMBIGUOUS`, `PLEDGE_NOT_CREATABLE`, `PLEDGE_PLAYABLE_SHIP`,
  `PLEDGE_RETIRED_ROW`), and `basetool_p4k_catalogue_stamped_rows` reads 0 for it, since no sweep
  stamps a row of it. Labels are the bounded enums `kind` and `outcome` only (REQ-OBS-006). The
  orphan sweep's mass guard has no metric; the change report records a skipped sweep. The run,
  stamp and case counts are read again only after an APPLY or a review resolution
  (`P4kCatalogueRevision`) or at the latest after an hour, which bounds what a Wiki or UEX merge of
  two P4K rows leaves stale; the due gauge and the oldest open case's age are fresh on every sample.
- **Hidden items.** `basetool_catalogue_items_unobtainable` (untagged,
  `UnobtainableItemBusinessGauges`) counts the game items an admin hid as not obtainable in the game
  (REQ-P4K-048), read on every sample; the dashboard below shows it beside the stamped rows. It has
  no alert: a hide is an admin decision, audited one event per change.
- **Storage-place proposals.** `basetool_catalogue_storage_place_proposals_open` (untagged,
  `StorageProposalBusinessGauges`) counts the open storage-place proposals of the admin starmap
  page (REQ-P4K-086), those of the player storage and those of the live UEX cities and stations,
  read on every sample; the dashboard below shows it beside the hidden items.
  It has no alert: a proposal waits for an admin's decision and harms nothing while it waits. A
  jump after an APPLY shows the registrations the game added; a drop to zero while places are
  still missing shows registrations the import stopped writing (REQ-P4K-083).
- **UEX places without a storage place.**
  `basetool_catalogue_uex_places_unconfirmed{state}` (`UnconfirmedUexPlaceGauges`) counts the live UEX cities and space stations
  without a storage place whose proposal was not dismissed, `state` being `proposed` or `waiting`
  (no starmap object, or one that left the game or was hidden), and
  `basetool_catalogue_uex_place_unconfirmed_oldest_age_seconds` the age of the oldest (REQ-P4K-086),
  counted from when its row was stored, went live or lost its storage place, whichever came last, and
  `0` while there is none. Both are read on every sample; the dashboard below shows them under the
  storage-place proposals. `StoragePlaceUnconfirmed` (`warning`) fires when that age exceeds seven
  days, since members cannot store there.
- **Live P4K corrections.** `basetool_p4k_corrections_live{source}` (`P4kCorrectionBusinessGauges`)
  counts the live corrections of single P4K values per source, `CURATOR` or `SCMDB` (REQ-P4K-091),
  read on every sample; both sources are registered at zero at start. The dashboard below shows it
  beside the storage-place proposals. It has no alert: a correction is a curator's audited decision,
  and the cases a run opens about it count in `basetool_p4k_review_cases_open` (REQ-P4K-094).
- **scmdb list.** `ScmdbBusinessGauges` reads the state of scmdb's correction list (REQ-P4K-097)
  on every sample: `basetool_p4k_scmdb_last_success_timestamp_seconds`, when a read last reached
  scmdb and decoded what it found; `basetool_p4k_scmdb_mismatch_since_timestamp_seconds`, since
  when the list in force is not the imported build's; `basetool_p4k_scmdb_entries{section}`, the
  entries per section of the list in force (`blueprint_record`, `blueprint_pool`, `entity`,
  `contract`); and `basetool_p4k_scmdb_disabled`, the disabled scmdb addresses (REQ-P4K-099). A
  timestamp is `0` while it has no value. `P4kScmdbSetMismatch` fires when the list in force has
  not been the build's for more than seven days; the dashboard below shows the four beside the live
  corrections. A failed read counts in `basetool_external_fetch_errors_total{source="scmdb"}`.
- **Contradicted concept-ship overrides.** `basetool_catalogue_concept_overrides_contradicted`
  (untagged, `ConceptOverrideBusinessGauges`) counts the ship types whose concept-ship override
  forces a verdict their sources do not give (REQ-P4K-081), read on every sample; the P4K import
  report and the matrix sync report list the same overrides by name. The dashboard shows it in the
  row „Loaner" below. It has no alert: an override is an administrator's deliberate decision,
  audited one event per change.
- **Flagged loaner matrix states.** `basetool_loaner_matrix_flags{kind}` (`LoanerMatrixFlagGauges`,
  REQ-HANGAR-027) counts the states the page „Loaner-Matrix" flags, read on every sample; `kind` is
  a bounded enum, every kind registered at zero at start. `kind="mapping_resting"` counts the
  confirmed loaner texts that rest because a type they map to is no longer a flight-ready game
  type; `pair_resting` the pairs in force on the tab „Paare" that rest because their loaner is no
  flight-ready game type or their granting type no concept ship; `override_covered` the pair
  overrides set to *Grant* that the applied revision names by now; `override_no_longer_applies`
  the pairs set to *Do not grant* that the applied or the waiting revision no longer names
  (REQ-HANGAR-038). The dashboard shows it in the row „Loaner" below. It has no alert: a flagged
  state is for an administrator to look at, and a resting pair grants nothing. **Enforced by:**
  `LoanerMatrixFlagGaugesTest`.
- **The waiting loaner matrix revision.** `basetool_loaner_matrix_revision_waiting_age_seconds{reason}`
  and `basetool_loaner_matrix_open_texts` (`LoanerMatrixWaitingGauges`, REQ-HANGAR-033), read on
  every sample: how long the newest kept revision has waited since its first read while it waits
  for text confirmations (`reason="open_texts"`) or for an administrator past the half-rows
  threshold (`reason="row_threshold"`), 0 on the other series and on both while none waits, and how
  many of its texts are open. `reason` is a bounded enum; both series are registered at zero at
  start. `LoanerMatrixRevisionWaiting` (`warning`) fires when `max by (reason)` of the age exceeds
  7 days (604800 s) for 10 minutes, so a revision whose release nobody handles is reported while
  the revision before it stays in force; the administrators already got the notice „Loaner-Matrix
  wartet". The panels 19 and 20 of the row „Loaner" show both gauges. **Enforced by:**
  `LoanerMatrixWaitingGaugesTest`, `tests/loaner_matrix_revision_waiting_test.yml`.
- **Loaner changes.** `basetool_loaner_changes_total{trigger,change}` (`LoanerMetrics`, names in
  `HangarMetricNames`, REQ-HANGAR-036) counts every loaner the reconciler adds (`change="added"`) or
  removes (`change="removed"`), once the trigger's transaction commits, so a trigger that rolls back
  counts nothing; `trigger` is a bounded enum (`ship_write`, `import`, `exchange`,
  `exchange_undo`, `exchange_bulk_undo`, `concept_mark`, `revision`, `mapping`, `override`,
  `pair_override`, `erasure`, `ship_type_merge`, `account_merge`, `patch_change`, `repair` — a merge
  counts the duplicates it drops and the reconcile after it, REQ-HANGAR-041; a patch change's wipe of in-game ships counts as
  `patch_change`, REQ-PATCH-015; the daily repair run counts as `repair`; a rollback counts as
  `revision`), and every series is registered at zero at start. `LoanerMassRemoval` (`warning`)
  fires when catalogue triggers (`concept_mark`, `override`, `pair_override`, `revision`,
  `mapping`, `ship_type_merge`) remove more than 20 loaners within an hour, for 5 minutes; the
  members' own writes, Exchange writes, account merges, patch changes and erasures do not count.
  Panel 21 of the row „Loaner" shows the changes per hour by trigger. **Enforced by:**
  `LoanerReconcileIntegrationTest`, `ShipTypeMergeLoanersIntegrationTest`,
  `LoanerAccountMergeIntegrationTest`, `LoanerMetricsTest`,
  `tests/loaner_mass_removal_test.yml`.
- **Loaner repairs.** The daily repair run is the `ScheduledJob` `loaner_reconcile`
  (`LoanerRepairTask`, REQ-HANGAR-036): executions, duration, last success, the enabled gauge, and
  items counting the members it checked. It joins `ScheduledJobStale` (more than 26 h).
  `basetool_loaner_repairs_total{change}` (`LoanerMetrics`) counts the loaners it added
  (`change="added"`) and removed (`change="removed"`) once each member's repair is committed; both
  series are registered at zero at start, and the same changes count in
  `basetool_loaner_changes_total{trigger="repair"}`. `LoanerDriftRepaired` (`warning`) fires as soon
  as `sum by (change)` of its increase within 24 h is above 0: every trigger reconciles in its own
  transaction, so any repair is a defect. Panel 22 of the row „Loaner" shows the repairs of the last
  24 hours. **Enforced by:** `LoanerRepairRunIntegrationTest`, `LoanerRepairRunTest`,
  `LoanerRepairTaskTest`, `tests/loaner_drift_repaired_test.yml`, `tests/scheduled_job_stale_loaner_reconcile_test.yml`.
- **The APPLY and its loaner settlement.** `basetool_p4k_apply_duration_seconds{outcome}`
  (`P4kApplyMetrics`, `outcome` `succeeded` or `failed`) times every APPLY's transaction from its
  start to its commit or rollback, so the hold a long APPLY would put on any lock is visible; panel
  25 of the row „Loaner" shows the longest of 30 days. `basetool_p4k_loaner_settlements_total{source,outcome}`
  counts the settlements of the concept marks and loaners an APPLY leaves for after its commit
  (REQ-HANGAR-036, ADR-0421 amendment 1): `source="apply"` the one right after the commit,
  `source="repair"` the daily repair run's settlement of marks still pending, counted only when it
  found some; all four series are registered at zero at start. `P4kLoanerSettlementMissed`
  (`warning`) fires while, within 24 h, a settlement failed or the repair run had to settle, which
  means the APPLY's own settlement failed or never ran; panel 24 shows the series. **Enforced by:**
  `P4kLoanerSettlementIntegrationTest`, `P4kImportJobRunnerTest`,
  `tests/p4k_loaner_settlement_missed_test.yml`.
- **The members' wait for the loaner locks.** `basetool_loaner_grants_wait_seconds{outcome}`
  (`LoanerLocks`, names in `HangarMetricNames`) times every bounded wait: the shared loaner-grants
  lock and the member's lock together for a member's own write, the grants lock alone for an account
  erasure or merge, a patch change and a bulk undo. It is a histogram from 1 ms to 2 s;
  `outcome="acquired"` when the locks were granted, `outcome="refused"` when the 1.5 s bound ran out
  and the write answered `409 HANGAR_LOANERS_BUSY`; both series are registered at zero at start, and
  longer waits are not timed.
  `basetool_ship_lock_refusals_total` (`ShipLockWait`) counts the writes that lock ships without a
  loaner lock and got the same answer because a ship stayed locked past the bound; it is registered
  at zero, and a refusal counts in one of the two alone. Its waits are not timed: the timer
  describes the loaner locks, and a statement over many ships waits for each of them. Neither
  refusal is a `PESSIMISTIC_LOCK` in `basetool_http_error_total`.
  `LoanerWritesRefused` (`warning`) fires on more than 5 refusals of both together within 15
  minutes, a catalogue trigger or a patch change holding a lock that long. A bulk undo counts up to
  five for one member, because it tries a locked one five times (REQ-XCH-034); the rule compares with
  5.5, since `increase()` reads five as up to 5.17, so one such member never raises it and six
  refusals always do. Panels 23 and 26 show the refusals and the p95 and maximum wait.
  **Enforced by:** `LoanerLocksIntegrationTest`,
  `BusyShipRefusalTest`, `tests/loaner_writes_refused_test.yml`.
- **Refused uploads.** `basetool_p4k_import_rejected_total{reason}` counts every upload the
  synchronous gate refuses, and every PREVIEW or APPLY the Build order refuses, with `reason` one of
  `channel`, `schema_version`, `build_missing`, `incomplete_export`, `older_build`, `same_build`
  (an APPLY of the newest applied run's Build without the override, REQ-P4K-107), `too_large` and
  `unstorable_text`;
  every reason's series is registered at zero at start, so the first refusal is an increase.
- **Alerts.** All `severity: warning`, in `monitoring/prometheus/alerts/business.yml`, each with a
  rule test in `monitoring/prometheus/tests/p4k_catalogue_alerts_test.yml`: `P4kImportDue` above;
  `P4kImportUnknownValues`, unknown grade or class values in the last run greater than 0;
  `P4kImportItemClassNullShareRose`, the `itemClass` `null` share rose by more than 5 percentage
  points against the previous run; `P4kReviewCaseStale`, the oldest open review case is older than
  30 days; `P4kPledgeDatasetHeld`, the last APPLY held the pledge dataset at its mass guard for an
  hour, so an admin re-runs the import with the override or has the dataset fixed (REQ-P4K-087);
  `P4kImportChannelRejected`, a `reason="channel"` refusal within 24 h, which means a
  test-Channel catalogue was uploaded to production; `P4kImportIncompleteExportRejected`, a
  `reason="incomplete_export"` refusal within 24 h, a catalogue p4kx exported without the archive
  key or with encrypted entries unread; `P4kImportRunningStuck` (REQ-OBS-011), a job RUNNING for
  more than 3 h; `P4kScmdbSetMismatch`, the scmdb list in force has not been the imported build's for
  more than 7 days, and `P4kScmdbReadFailed`, an scmdb read broke off before it stored its outcome
  (rule tests `p4k_scmdb_alerts_test.yml`); `StoragePlaceUnconfirmed`, a live UEX city or space
  station has had no storage place for more than 7 days (rule tests `storage_place_alerts_test.yml`).
- **Dashboard.** The Grafana dashboard "P4K catalogue" (`12-p4k-catalogue.json`, uid
  `basetool-p4k-catalogue`) shows the panels above; panel 29 „Pledge dataset held" stands beside
  the unknown values in the row „Last APPLY run", and the row „Loaner" gathers the loaner and
  concept-ship panels, the contradicted overrides first. They do not go into
  `07-basetool-operations.json`.

**Acceptance**

- [x] The due signal holds for a UEX or Wiki version newer than the last known APPLY version,
  stays off for an equal or older one, and holds with no successful APPLY run of known version
  (`P4kImportDueTest`).
- [x] A run's version is a `major.minor.patch` `publicPatch`, else the lower bound of an exact
  `sc-alpha-<major>.<minor>.<patch>` branch, else unknown; the run records which it is, and a UEX
  version above a branch lower bound reads as due (`P4kImportRunTest`, `P4kImportDueTest`).
- [x] The banner shows on `/admin/p4k-import` while the signal holds (`AdminP4kImportDueMvcTest`);
  the alert fires only after 7 days of it (`p4k_catalogue_alerts_test.yml`).
- [x] Every gauge above is registered, pinned in `backend/src/test/resources/monitoring/business-gauges.txt`, and carries only
  `kind` and `outcome` (`BusinessMetricsCollectorTest`, `P4kCatalogueBusinessGaugesTest`).
- [x] Each refusal reason of the gate bumps `basetool_p4k_import_rejected_total` once, and every
  reason exists at zero before the first refusal (`P4kUploadGateTest`, `P4kRejectionsTest`).
- [x] Every alert above has a promtool rule test that fires and stays silent.
- [x] An APPLY is timed by its outcome; a settlement after it counts as `apply`, a failed one as
  failed, and one the repair run makes up for as `repair`; a member's wait for the loaner-grants
  lock is timed as acquired or refused (`P4kImportJobRunnerTest`,
  `P4kLoanerSettlementIntegrationTest`, `LoanerLocksIntegrationTest`).

**Enforced by:** `P4kImportDueService`, `P4kCatalogueBusinessGauges`,
`UnobtainableItemBusinessGauges`, `ConceptOverrideBusinessGauges`, `P4kRejections`,
`P4kApplyMetrics`, `CatalogueMetricNames` · `P4kImportDueTest`, `P4kGameVersionTest`, `P4kItemClassShareTest`,
`P4kCatalogueBusinessGaugesTest`, `UnobtainableItemBusinessGaugesTest`,
`ConceptOverrideBusinessGaugesTest`, `P4kRejectionsTest`, `BusinessMetricsCollectorTest`,
`AdminP4kImportDueMvcTest` · `monitoring/prometheus/alerts/business.yml`,
`monitoring/prometheus/tests/p4k_catalogue_alerts_test.yml`,
`monitoring/prometheus/tests/p4k_import_old_refusal_test.yml`,
`monitoring/grafana/dashboards/12-p4k-catalogue.json` · **Related:** REQ-OBS-006, REQ-OBS-011,
REQ-OBS-023, REQ-P4K-087 · **Issues:** #2895, #2896, #3034, #3729

### REQ-OBS-023 — The catalogue's precedence is visible: unknown grades and classes, stat sources

> [!note] Implemented (#2889, #3040; ADR-0337, ADR-0342).

The P4K catalogue leads a game item's attributes and its blueprint stat base values, and the SC Wiki
fills gaps
([ADR-0337](../adr/0337-the-p4k-catalogue-leads-a-game-items-attributes-and-the-sc-wiki-fills-gaps.md),
[ADR-0342](../adr/0342-blueprint-stat-base-values-come-from-the-p4k-catalogue-and-the-sc-wiki-fills-gaps.md)).
These meters show where that precedence meets values it cannot place:

- **Unknown class.** `basetool_catalogue_item_class_unknown_total` (untagged) counts every item
  whose class value is no `ShipComponentClass`, read by the P4K import or the SC Wiki item sync. The
  item is stored with no class; the value goes to the WARN log once per value, never into a label.
- **Unknown grade.** `basetool_catalogue_item_grade_unknown_total` (untagged) counts every matched
  item whose raw P4K grade is an unknown value (5 to 7 on `WeaponAttachment`, and anything above),
  once per APPLY. The letter stays `null` and `p4k_grade_raw` keeps the integer.
- **Stat sources.** `basetool_catalogue_items_with_stats{source}` counts the game items with a
  stored blueprint stat base value per source, `source` being the bounded `P4K` / `SCWIKI` of
  `game_item_stat.source`.
- **Stats missing.** `ScWikiItemStatsMissing` fires only for items neither source covers.
- **Fire modes.** `basetool_catalogue_weapons_with_fire_modes` (untagged) counts the weapons
  with values per fire mode and ammunition (ADR-0449); `P4kWeaponFireModesMissing` fires when
  none has any for 48h while P4K stat base values exist.
- **Flight distance.** `basetool_catalogue_weapon_projectile_modes{flight_distance}` counts the
  fire-mode entries that state a projectile's damage, `flight_distance` the bounded `stated` /
  `unstated`: an entry whose ammunition speed or lifetime the export leaves unread counts as
  `unstated`. `P4kWeaponFlightDistanceMissing` fires when no entry has one for 48h while entries
  without one exist.
- **Item facts.** `basetool_catalogue_items_with_facts` (untagged) counts the items with a stored
  shield, quantum drive, armour or resource flow fact (REQ-P4K-111); `P4kItemFactsMissing` fires
  when none has any for 48h while P4K stat base values exist.
- **Item ports.** `basetool_catalogue_items_with_ports` (untagged) counts the items with a stored
  port (REQ-P4K-112); `P4kItemPortsMissing` fires when none has any for 48h while items with a
  stored fact exist.

**Acceptance**

- [x] An unknown class from either source and an unknown raw grade each bump their counter once;
  neither carries the value as a label.
- [x] `basetool_catalogue_items_with_stats` carries `source` with exactly `P4K` and `SCWIKI`.
- [x] `ScWikiItemStatsMissing` stays silent while the P4K source covers the items and fires when
  neither source does (promtool rule test).
- [x] `P4kWeaponFireModesMissing` stays silent while weapons carry fire modes or no P4K value
  exists, and fires when P4K values exist but no weapon has fire modes (promtool rule test).
- [x] `basetool_catalogue_weapon_projectile_modes` carries `flight_distance` with exactly
  `stated` and `unstated`; `P4kWeaponFlightDistanceMissing` stays silent while any projectile
  entry has a flight distance and fires when none has for two days (promtool rule test).
- [x] `P4kItemFactsMissing` stays silent while items carry facts or no P4K value exists, and fires
  when P4K values exist but no item has a fact for two days (promtool rule test).
- [x] `P4kItemPortsMissing` stays silent while items carry ports or no item has a fact, and fires
  when items carry facts but no item has a port for two days (promtool rule test).

**Enforced by:** `P4kItemPrecedenceTest`, `ScWikiItemFieldWriterTest` (unknown class and grade);
`CatalogueStatBusinessGaugesTest`, `BusinessMetricsCollectorTest`,
`monitoring/prometheus/tests/scwiki_item_stats_missing_test.yml` (stat sources);
`monitoring/prometheus/tests/p4k_weapon_fire_modes_missing_test.yml` (fire modes),
`monitoring/prometheus/tests/p4k_weapon_flight_distance_missing_test.yml` (flight distance),
`monitoring/prometheus/tests/p4k_item_facts_missing_test.yml` (item facts),
`monitoring/prometheus/tests/p4k_item_ports_missing_test.yml` (item ports) · **Related:** REQ-OBS-011, REQ-OBS-022 · **Issues:** #2889, #2927, #3040

### REQ-OBS-024 — The bank on the exchange is measured and alerted

> [!note] Implemented (#3156; ADR-0354). The route slices wire the read and write counters.

The bank route family of the exchange ([`bank-exchange.md`](bank-exchange.md), REQ-BXCH-006) carries
its own meters. Every label is a registry `client_id` or a fixed enumeration, never an id, a path or
an amount (REQ-OBS-011).

- **Reads.** `basetool_exchange_bank_reads_total{client_id, route}` counts the bank reads served, with
  `route` one of `accounts`, `bookings`, `balance_series`, `requests`, `queue`.
- **Writes.** The existing `basetool_exchange_writes_total{client_id, resource="bank_request",
  outcome}` counts the request writes.
- **Refusals.** `basetool_exchange_bank_refused_total{reason}` counts what the backend refused, with
  `reason` one of `not_found`, `not_bank_staff`, `open_request_cap`, `switched_off`, every reason
  registered at zero. The gateway's own bank switch refusals count as
  `basetool_ingest_exchange_refused_total{reason="bank_exchange_disabled"}`.
- **Switch changes.** `basetool_exchange_registry_changes_total{action}` counts `bank_switch_on` and
  `bank_switch_off` once per committed change.

Alerts, each with a promtool rule test that fires and stays silent:

- **`BankExchangeNotFoundSpike`**: more than 50 `not_found` refusals in an hour, a client or member
  probing account ids.
- **`BankExchangeOpenRequestCapHit`**: more than 10 open-request cap refusals in an hour, sustained
  for 30 minutes.
- **`BankExchangeSwitchChanged`**: any bank switch change in ten minutes, informational like
  `ExchangeRegistryChanged`, which no longer fires for the bank actions.
- **`BankBookingApprovalOverdue`** (the oldest pending booking request older than 48 hours) gains its
  missing rule test.

The „Bank" row of the exchange dashboard (`15-exchange.json`) shows the reads by route, the
refusals by reason, the request writes, the gateway's switch refusals and the switch changes.

**Acceptance**

- [x] The refusal counter exists for every reason at zero, and the backend gate counts
  `switched_off` (`ExchangeGateTest`).
- [x] Every alert above has a promtool rule test that fires and stays silent, and
  `ExchangeRegistryChanged` stays silent on the bank actions.
- [ ] The read and request-write counters are incremented by the bank routes (REQ-BXCH-002…005).

**Enforced by:** `ExchangeBankMetrics`, `BankExchangeRefusal`, `BankExchangeReadRoute`,
`ExchangeMetricNames`, `ExchangeRegistryAction` · `monitoring/prometheus/alerts/business.yml`,
`monitoring/prometheus/tests/bank_exchange_alerts_test.yml`,
`monitoring/prometheus/tests/exchange_registry_alerts_test.yml`,
`monitoring/grafana/dashboards/15-exchange.json` · **Related:** REQ-OBS-005, REQ-OBS-011,
REQ-BXCH-006 · **Issues:** #3121, #3156

The JobOrder hierarchy foundation adds the unlabelled gauge
`basetool_job_order_invalid_responsibility`, counting every lifecycle status whose current
responsibility fails active Profit hierarchy or a verified original boundary. Unknown legacy
origin alone is not a violation. `JobOrderInvalidResponsibility` warns after 15 minutes and the
operations dashboard shows the count. Cancelled orders still contribute when their responsibility
is invalid. The active queue gauges continue to count only `OPEN` and `IN_PROGRESS`, and the oldest
age continues to track `OPEN`. Deliberate reopening returns the order to the `OPEN` queue.
Existing HTTP, audit and live-sync observations cover the target picker, recovery transfer and
automatic promise endings. Notification creation counters use the bounded notification types for
participation and clarification. No identity or amount is a metric label.

Initial promise reconciliation runs before application readiness and uses the same audited state
transition and live notifications. A failed reconciliation rolls back and prevents readiness; the
existing backend availability/readiness probes expose that failure. It has no schedule, feature
switch, user labels or separate external surface.

The complete MATERIAL/ITEM workspace, kind narrowing and retained concrete unit reads reuse the
existing templated HTTP spans, order audit events, `order_detail` / `orders_queue` live-sync classes
and authenticated `/orders` probe. No public gateway, scheduled job, status or metric label is added;
reader/unit/order identities and retained relationship timestamps remain outside metric labels.

### REQ-OBS-025 — Job orders on the exchange are measured and alerted

> [!note] Implemented for the two switches (#3642), the fingerprint worker (#3643), the snapshot
> reads (#3644), the feed reads (#3645), the create with its create options (#3646), the window
> run (#3649), the caps on client creates (#3647), the cancel with the refusals of a write on an
> existing order (#3650), the target change (#3651) and the comment change (#3652); decided in
> #3618. The other route slices
> wire their read routes and refusal reasons, and each slice adds its alerts and its panels to this
> entry.

The job-order route family of the exchange ([`orders-exchange.md`](orders-exchange.md),
REQ-OXCH-009) carries its own meters. Every label is a registry `client_id` or a fixed enumeration,
never an id, a path or an amount (REQ-OBS-011).

- **Reads.** `basetool_exchange_job_order_reads_total{client_id, route}` counts the job-order reads
  served, with `route` one of `snapshot`, `feed`, `create_options` (`JobOrderExchangeReadRoute`).
  Each snapshot page counts one `snapshot` read and each feed page one `feed` read; a refused
  request counts none.
  Each served create-options read counts one `create_options` read (REQ-OXCH-004).
- **Writes.** `basetool_exchange_writes_total{client_id, resource="job_order", outcome}` counts every
  job-order write through a client (REQ-OXCH-004): `applied` for a create and for a retry answered
  from the stored key, `rejected` for a refusal. A refused pair also counts
  `basetool_exchange_job_order_refused_total{reason="units_not_offered"}`, a create refused at a
  cap on client creates `{reason="open_order_cap"}` or `{reason="daily_create_cap"}`
  (REQ-OXCH-009).
  A cancel counts the same way (REQ-OXCH-006), and each refusal of a write on an existing order
  also under its reason: `not_found`, `not_permitted`, `version_conflict`,
  `responsibility_invalid`, `closed` and, for the cancel, `money_started` (REQ-OXCH-005).
  A target change counts the same way, and a target at or below the net handover also under
  `target_too_low` (REQ-OXCH-007).
  A comment change counts the same way, its refusals under the same reasons but `money_started`
  (REQ-OXCH-008).
- **Refusals.** `basetool_exchange_job_order_refused_total{reason}` counts what the backend refused,
  every reason registered at zero (`JobOrderExchangeRefusal`): `not_found`, `not_permitted`,
  `units_not_offered`, `version_conflict`, `responsibility_invalid`, `closed`, `money_started`,
  `target_too_low`, `open_order_cap`, `daily_create_cap`, `switched_off`, `writes_switched_off`. The
  backend gate counts `switched_off` and `writes_switched_off`, and the same refusals as
  `basetool_exchange_gate_refused_total{reason="job_order_switch_off"|"job_order_writes_switch_off"}`;
  the route slices wire the others.
- **Gateway switch refusals.** The gateway's own refusals count as
  `basetool_ingest_exchange_refused_total{reason="job_order_exchange_disabled"}` (the family switch)
  and `{reason="job_order_writes_disabled"}` (the writes switch), with the registry `client_id`.
- **Switch changes.** `basetool_exchange_registry_changes_total{action}` counts
  `job_order_switch_on`, `job_order_switch_off`, `job_order_writes_switch_on` and
  `job_order_writes_switch_off` once per committed change.
- **Fingerprint worker** (REQ-OXCH-003). The worker is the `TaskMetrics` job
  `task="job_order_exchange_fingerprint"`: executions, duration, last success, the enabled gauge,
  and items counting the orders it recomputed. `basetool_exchange_job_order_fingerprints_total{outcome}`
  counts each committed recomputation as `changed` or `unchanged`, both registered at zero
  (`JobOrderFingerprintOutcome`).
- **Fingerprint backlog.** `basetool_exchange_job_order_dirty_count` (the marked orders) and
  `basetool_exchange_job_order_dirty_oldest_age_seconds` (the age of the oldest mark, `0` when none
  is set) are sampled by the 60-second business-metrics collector through
  `ExchangeJobOrderBusinessGauges`, not published by the worker, so a wedged worker cannot freeze
  its own signal and `BusinessMetricsStale` covers a frozen sampler. A mark keeps the instant it
  was first set, so marking an order again never resets its age.
- **Window run** (REQ-OXCH-003, REQ-OXCH-010). The nightly run is the `TaskMetrics` job
  `task="job_order_exchange_window"`: executions, duration, last success, the enabled gauge, and
  items counting the orders it aged out of the client set. It joins `ScheduledJobStale` (more than
  26 h without a success, or none since a start longer ago while it is enabled, REQ-OBS-011).

Alerts, each with a promtool rule test that fires and stays silent:

- **`JobOrderExchangeSwitchChanged`** (warning, like `BankExchangeSwitchChanged`; the rules have no
  info level): any change of either job-order switch in ten minutes; `ExchangeRegistryChanged`
  stays silent on the job-order actions. It points to the operator section „Faulty release on job
  orders" (arc42 §6.8).
- **`JobOrderExchangeFeedLagging`** (warning): the oldest dirty mark older than 5 minutes, held for
  5 minutes.
- **`JobOrderFingerprintWorkerStale`** (warning): the worker's last success more than 10 minutes
  ago, or none since the backend started while the worker is enabled; it catches a wedged worker
  even when nothing is marked.
- **`JobOrderFingerprintChurn`** (warning): more than 1000 changed fingerprints in an hour, held
  for 2 hours; a hierarchy change is a single burst, a sustained rate looks like a trigger loop.
- **`JobOrderExchangeCapHit`** (warning): more than 10 `open_order_cap` or `daily_create_cap`
  refusals in an hour, held for 30 minutes; a client that creates without reading its `limits`, or
  loops on creates and cancels and so notifies both units each time.
- **`JobOrderExchangeNotFoundSpike`** (warning): more than 50 `not_found` refusals in an hour,
  like `BankExchangeNotFoundSpike`; a client that keeps writing on orders it should have dropped,
  or one probing order ids.

The three fingerprint alerts, `JobOrderExchangeCapHit` and `JobOrderExchangeNotFoundSpike` point to
the same operator section in `monitoring/README.md`.

The „Job orders" row of the exchange dashboard (`15-exchange.json`) shows the gateway's switch
refusals by client and reason, the switch changes by action and the backend's job-order refusals by
reason, the fingerprint backlog with the age of its oldest mark, the recomputations changed against
unchanged, the worker's runs by outcome with the orders it recomputed, and the job-order reads per
hour by client and route.
It shows the job-order writes per day by client and outcome too.
It shows the window run's executions per day by outcome with the orders it aged out.
The refusals panel shows the cap refusals under their own reasons and names `JobOrderExchangeCapHit`
in its description; the writes panel names them among the rejected writes.
The refusals panel shows the refusals of a write on an existing order under their reasons and names
`JobOrderExchangeNotFoundSpike`; the writes panel counts the cancels and the comment changes.
The refusals panel names `target_too_low` for a target change at or below the net handover; the
writes panel counts the target changes.

**Acceptance**

- [x] The refusal counter exists for every reason at zero, and the backend gate counts
  `switched_off` and `writes_switched_off` (`ExchangeJobOrderMetricsTest`, `ExchangeGateTest`).
- [x] The gateway counts its two switch refusals under their own reasons (ingest `ExchangeGateTest`).
- [x] `JobOrderExchangeSwitchChanged` has a promtool rule test that fires and stays silent, and
  `ExchangeRegistryChanged` stays silent on the job-order actions.
- [x] A snapshot page counts one `snapshot` read for its client (`ExchangeJobOrderSnapshotTest`).
- [x] A feed page counts one `feed` read for its client (`ExchangeJobOrderFeedTest`).
- [x] A create-options read counts one `create_options` read, a create one `applied` or `rejected`
  write under `resource="job_order"`, and a refused pair `units_not_offered`
  (`ExchangeJobOrderCreateTest`).
- [x] A cancel counts one `applied` or `rejected` write, and each refusal of a write on an existing
  order its reason: `not_found`, `not_permitted`, `version_conflict`, `responsibility_invalid`,
  `closed` and `money_started` (`ExchangeJobOrderCancelTest`).
- [x] A target change counts one `applied` or `rejected` write, and a target at or below the net
  handover `target_too_low` (`ExchangeJobOrderTargetTest`).
- [x] A comment change counts one `applied` or `rejected` write, and each refusal its reason:
  `not_found`, `not_permitted`, `version_conflict`, `responsibility_invalid` and `closed`
  (`ExchangeJobOrderCommentTest`).
- [x] `JobOrderExchangeNotFoundSpike` has a promtool rule test that fires and one that stays silent
  (`job_order_exchange_not_found_alerts_test.yml`).
- [x] Both fingerprint outcomes exist at zero and a committed recomputation counts its changed and
  unchanged orders (`ExchangeJobOrderMetricsTest`, `JobOrderFingerprintWorkerIntegrationTest`).
- [x] The backlog gauges report the number of marked orders and the oldest mark's age in seconds.
  A second mark preserves the first timestamp. The age check uses the collector's clock for both
  the first timestamp and the sample (`ExchangeJobOrderBusinessGaugesTest`,
  `JobOrderFingerprintWorkerIntegrationTest`).
- [x] `JobOrderExchangeFeedLagging`, `JobOrderFingerprintWorkerStale` and `JobOrderFingerprintChurn`
  each have a promtool rule test that fires and one that stays silent.
- [x] The window run records as `job_order_exchange_window` with the orders it aged out as items
  and publishes its enabled gauge (`JobOrderWindowTaskTest`); `ScheduledJobStale` fires when it
  never succeeded or stopped succeeding and stays silent while it succeeds or is switched off
  (`scheduled_job_stale_job_order_exchange_window_test.yml`).
- [x] A create refused at a cap counts `open_order_cap` or `daily_create_cap` and a `rejected`
  write (`ExchangeJobOrderCreateTest`); `JobOrderExchangeCapHit` has a promtool rule test that
  fires and one that stays silent.

**Enforced by:** `ExchangeJobOrderMetrics`, `JobOrderExchangeRefusal`, `JobOrderExchangeReadRoute`,
`JobOrderFingerprintOutcome`, `ExchangeJobOrderBusinessGauges`, `JobOrderFingerprintTask`,
`JobOrderWindowTask`, `ExchangeMetricNames`, `ExchangeRegistryAction` (backend) ·
`ExchangeRefusals` (gateway) · `monitoring/prometheus/alerts/business.yml`,
`monitoring/prometheus/tests/job_order_exchange_switch_alerts_test.yml`,
`monitoring/prometheus/tests/exchange_registry_alerts_test.yml`,
`monitoring/prometheus/tests/job_order_fingerprint_alerts_test.yml`,
`monitoring/prometheus/tests/scheduled_job_stale_job_order_exchange_window_test.yml`,
`monitoring/prometheus/tests/job_order_exchange_cap_alerts_test.yml`,
`monitoring/prometheus/tests/job_order_exchange_not_found_alerts_test.yml`,
`monitoring/grafana/dashboards/15-exchange.json` · **Related:** REQ-OBS-005, REQ-OBS-011,
REQ-OBS-024, REQ-OXCH-002, REQ-OXCH-003, REQ-OXCH-004, REQ-OXCH-005, REQ-OXCH-006, REQ-OXCH-007,
REQ-OXCH-008, REQ-OXCH-009, REQ-OXCH-010 · **Issues:** #3618, #3642, #3643, #3644, #3646, #3647,
#3649, #3650, #3651, #3652


### REQ-OBS-026 — A missing index or a database outgrowing its cache warns before it is felt

`db-backend` is a small, fully cached OLTP database (REQ-DATA-016): its tables are small enough that
a sequential scan costs little, so an index is added when a table needs one, not in advance. That
holds only while two things are measured. The postgres-exporter's `stat_user_tables` and `database`
collectors and its `pg_settings` series already provide both on the `postgres-backend` job; nothing
new is scraped.

- **Sequential-scan volume per table.** `PostgresTableSeqScanHeavy` (warning, 1 h) fires when
  `rate(pg_stat_user_tables_seq_tup_read[30m])` of a `db-backend` table exceeds **1000 rows/s** while
  its `pg_stat_user_tables_n_live_tup` exceeds **2000**. 1000 rows/s is a full scan of a
  15 000-row table every 15 seconds and four times the largest steady scanner measured in production
  (a per-minute gauge scanning `game_item`, about 240 rows/s); tables under 2000 rows, such as
  `refinery_order` with tens of thousands of scans a day, are cheaper to scan than to index and never
  qualify. The PostgreSQL dashboard (`04-postgres.json`) plots the ten tables with the most rows read
  by sequential scans per second, with the threshold as a line.
- **Database size against `shared_buffers`.** `PostgresDatabaseOutgrowsSharedBuffers` (warning, 1 h)
  fires when the application database's `pg_database_size_bytes` exceeds **80 %** of
  `pg_settings_shared_buffers_bytes`; the maintenance and template databases are left out. The
  dashboard plots each database's size beside `shared_buffers` and the 80 % line.
- **Held locks against the lock table.** `PostgresLockTableFilling` (warning, 5 min) fires when the
  server's `pg_locks_count`, summed over databases and modes, exceeds **50 %** of
  `pg_settings_max_locks_per_transaction × (pg_settings_max_connections +
  pg_settings_max_prepared_transactions)`, the room REQ-DATA-016 sizes. A transaction that needs a
  lock while the table is full fails with `out of shared memory`. The count includes fast-path
  relation locks that need no table entry, so it errs high. A stock action is over in seconds and a
  scrape sees it only by chance; the alert reports a table that stays full, a leaked or long session.
  The dashboard plots the share beside the 50 % line.

The three alerts read only the exporter's bounded labels (`datname`, `schemaname`, `relname`, `mode`,
REQ-OBS-006) and are scoped to the `basetool-backend` target; the Keycloak database is not the
application's to index or size. Their runbook notes are in `monitoring/incident-response.md`.

**Acceptance**

- [x] `PostgresTableSeqScanHeavy` fires for a table of more than 2000 rows read at over 1000 rows/s
  for an hour, and stays silent for the production steady state, for a scan that stops within the
  hour, for a table under 2000 rows and for the Keycloak database.
- [x] `PostgresDatabaseOutgrowsSharedBuffers` fires above 80 % after an hour and stays silent at the
  production size of 285 MiB against 384 MiB.
- [x] `PostgresLockTableFilling` fires when held locks stay above half the lock table for five
  minutes, and stays silent for a two-minute burst and for the Keycloak database.
- [x] The PostgreSQL dashboard shows all three panels.

**Enforced by:** `monitoring/prometheus/alerts/infrastructure.yml` ·
`monitoring/prometheus/tests/postgres_growth_early_warning_test.yml` ·
`monitoring/prometheus/tests/postgres_lock_table_test.yml` ·
`monitoring/grafana/dashboards/04-postgres.json` · **Related:** REQ-DATA-016, REQ-OBS-006,
REQ-OBS-014

### REQ-OBS-027 — The anonymous public catalogue route is measured, probed and alerted

The ingest gateway's anonymous public catalogue route (`/catalog/v1/public/`, REQ-CATX-016,
ADR-0467) carries its own meters on the `basetool-ingest` job (`application="basetool-ingest"`).
Every label is a fixed enumeration; no metric carries an address or a pseudonym (REQ-OBS-006).

- **Requests.** `basetool_ingest_catalog_public_requests_total{domain, outcome}` counts every answer
  of the route, every label pair registered at zero. `domain` is a public domain of
  `ExchangeRoutes.CATALOG_DOMAINS` or `unknown`; `outcome` is `ok` (`200`), `not_modified` (`304`), `not_found` (`404`, an unknown
  public path), `gone` (`410`, an expired version), `rate_limited` (`429 RATE_LIMITED`, 120 requests
  a minute per network), `quota_exceeded` (`429 QUOTA_EXCEEDED`, 50 transfers per network, domain
  and UTC day; REQ-CATX-017), `busy` (`503 PUBLIC_CATALOG_BUSY`, the route's global budget of 1200 requests a minute),
  `disabled` (`404` while the route's switch is off, and the exchange's global switch off),
  `unavailable` (`503 SERVICE_UNAVAILABLE`, the Redis day counter unreachable, fail-closed),
  `failed` (any other relay failure) or `contract_broken` (a backend answer that broke the public
  schema).
- **Transfers.** `basetool_ingest_catalog_public_transfers_total{domain}` counts the `200` answers
  on a domain's entry point; a `304` is free.
- **Bytes.** `basetool_ingest_catalog_public_bytes_total{domain}` counts the response bytes of every
  `200` on the route.
- **Edge cache.** The edge access log's cache status field (`HIT`, `MISS`, `EXPIRED`,
  `STALE`, `UPDATING`; `-` for an uncached answer) gives the hit ratio of the edge's page cache
  on the route's version pages: `HIT` lines over every line with a cache status, read in Loki.
  `scripts/check-edge-nginx.sh` fails when the `krt_no_query` format drops the field.
- **Switch.** `basetool_ingest_catalog_public_enabled` is `1` while
  `app.exchange.public-catalog.enabled` (`BASETOOL_EXCHANGE_PUBLIC_CATALOG_ENABLED`) is on, else
  `0`.
- **Expectation.** The recording rule `basetool:catalog_public_route_expected` in
  `monitoring/prometheus/alerts/business.yml` is the constant `vector(0)` while the route is meant
  to be off in production, `vector(1)` once the owner has switched it on.
- **Probe.** The blackbox job `blackbox-public-catalog-off` (module `http_deny_404`) asserts
  through the edge that `https://ingest.profit-base.online/catalog/v1/public/manufacturers` answers
  `404`; it is dropped together with the expectation's change to `1`.

Alerts, all `warning`, each with a promtool rule test that fires and stays silent, and a runbook
note in `monitoring/incident-response.md`:

- **`CataloguePublicRouteEnabledUnexpectedly`**: for 5 minutes the switch reports `1`, or the probe
  fails while the gateway's contract document answers, and the expectation is not `1`. Its note
  holds the cut-off procedure: the route's switch off and an ingest restart, the global exchange
  switch as the second lever, an edge restart to empty its page cache.
- **`CataloguePublicCapSustained`**: `rate_limited` and `quota_exceeded` together above 100 in an
  hour, for 2 hours.
- **`BulkheadNearSaturation`** (REQ-OBS-011) warns when at least three of the four
  `catalogPublic` slots stay occupied for 10 minutes. Two free slots clear the alert.
- **`CataloguePublicBudgetExhausted`**: any `busy` answer within 10 minutes.
- **`CataloguePublicCapUnavailable`**: any `unavailable` answer within 10 minutes.

The row "Public catalogue" of the exchange dashboard (`15-exchange.json`) shows the requests by
outcome, the transfers and bytes by domain, the switch beside its expectation, and the edge
cache's hit ratio and page answers by cache status.

**Acceptance**

- [x] The gateway registers every `domain` × `outcome` pair of the request counter at zero and
  counts each answer of the route once.
- [x] Every alert above has a promtool rule test that fires and stays silent; the route alert stays
  silent while the expectation is `1` and while the probe fails because the gateway is unreachable.
- [x] The probe job asserts `404` on the route's entry point.
- [x] The exchange dashboard shows the six panels.
- [x] The edge access log carries the cache status before the host and the key-exchange group.

**Enforced by:** `PublicCatalogMetricsTest`, `PublicCatalogAccessLogFilterTest`,
`PublicCatalogRouteTest`, `monitoring/prometheus/alerts/business.yml`,
`monitoring/prometheus/tests/catalog_public_route_alerts_test.yml`,
`monitoring/prometheus/alerts/apps.yml`,
`monitoring/prometheus/tests/exchange_relay_capacity_alerts_test.yml`,
`monitoring/prometheus/prometheus.yml` (`blackbox-public-catalog-off`),
`monitoring/grafana/dashboards/15-exchange.json`, `scripts/check-edge-nginx.sh` · **Related:**
REQ-CATX-016, REQ-CATX-017, REQ-OBS-006,
REQ-OBS-011, REQ-OBS-012 · **Issues:** #3109

### REQ-OBS-028 — The route tool is measured and alerted

> [!note] Built so far: the jobs `uex_price_sync` with `TradeRoutePriceSyncStale`,
> `uex_price_range_sync` with `TradeRoutePriceRangeSyncStale`,
> `uex_jump_point_sync` and `uex_distance_sync` with their legs in `ScheduledJobStale`, the job
> `stop_rating_cleanup` and `traderoute_flight_cleanup` with their legs, the `TRADE_ROUTE` exclusion
> of the audit silence alert, the gauges, the route-job metrics, the counters of the stop reports and
> of the flights, the engine alerts and the dashboard. The route tool's own spec holds the rules
> ([`trade-routes.md`](trade-routes.md), REQ-TRADE-177…182); this entry is the map the monitoring
> plane reads them from.

The route tool ([`trade-routes.md`](trade-routes.md)) is a lean metric core on the backend job
(`application="basetool-backend"`). Every label is a fixed enumeration; no member, unit, mission,
route, flight or job id is a label (REQ-OBS-006).

- **Scheduled jobs** (REQ-TRADE-177). `uex_price_sync` (hourly), `uex_price_range_sync` (about every
  six hours), `uex_distance_sync`,
  `uex_jump_point_sync`, `stop_rating_cleanup` and `traderoute_flight_cleanup` (daily) report through
  `TaskMetrics` like the wrapped jobs of REQ-OBS-011 and run whatever the tool switch. The price step
  leaves `uex_sync`. Writing market observations shares the price chunk, and pruning them shares
  the range job's cleanup (REQ-DATA-030). A failure counts against the respective job. Stored-row
  counters keep counting prices and ranges only. The PostgreSQL size and table metrics include
  the observation table.
- **Route jobs** (REQ-TRADE-178). `basetool_traderoute_jobs_total{lane,type,length,channel,outcome}`,
  `basetool_traderoute_job_duration_seconds{lane,type,length}` and
  `basetool_traderoute_job_refusals_total{reason}`, every reason registered at zero. Exchange clients
  also count in the per-client counters of REQ-XCH-028.
- **Gauges** (REQ-TRADE-179). `basetool_traderoute_enabled` (the tool switch, the guard of the engine
  alerts), `basetool_traderoute_snapshot_age_seconds` per replica while the switch is on, and
  `basetool_uex_price_rows{freshness}` and `basetool_uex_price_ranges{side,state}`.
- **Stop ratings** (REQ-TRADE-117). `basetool_traderoute_stop_reports_total{scale,outcome}`; no alert.
- **Flights** (REQ-TRADE-180). `basetool_traderoute_flights_total{kind,outcome}` and
  `basetool_traderoute_flight_conflicts_total{part}`.
- **Members' prices** (REQ-TRADE-199). `basetool_trade_price_member_reports_total{outcome}`, `counted` or
  `out_of_bounds`; no alert.
- **Audit.** The `TRADE_ROUTE` domain counts in `basetool_audit_events_total{domain}` and is excluded
  from `AuditDomainSilenceAnomaly` (REQ-TRADE-170).

Alerts, all `warning`, each with a promtool rule test that fires and stays silent
(REQ-TRADE-181):

- **`TradeRoutePriceSyncStale`**: no successful `uex_price_sync` for 3 hours, guarded by the job's own
  `basetool_scheduled_job_enabled`, whatever the tool switch. `ExternalSyncStale` no longer covers
  prices.
- **`TradeRoutePriceRangeSyncStale`**: no complete `uex_price_range_sync` for 15 hours, with the same
  guard.
- `ScheduledJobStale` gains `uex_distance_sync`, `uex_jump_point_sync`, `stop_rating_cleanup` and
  `traderoute_flight_cleanup`.
- Only while `basetool_traderoute_enabled == 1`: **`TradeRouteSnapshotStale`** (a replica's snapshot
  older than 2 hours or missing, for 10 minutes; new searches fail up to about 2 hours before it, and
  the snapshot-age panel and the backend log show that earlier), **`TradeRouteJobFailures`** (`failed` plus
  `lease_expired` above 5 % of the route jobs over 30 minutes),
  **`TradeRouteSearchLaneSaturated`** (more than 20 `search_lane_full` refusals in 15 minutes, for
  15 minutes) and **`TradeRouteDeadlineHits`** (more than 25 % of the `length="short"` searches
  ending at the deadline over 1 hour, with at least 10 of them in that hour).

The dashboard `monitoring/grafana/dashboards/16-trade-routes.json` shows the data jobs, the route jobs
split by length and channel, the refusals, the snapshot and price age, the switch, the stop reports
and the flights
(REQ-TRADE-182).

**Acceptance**

- [x] Every alert above has a promtool rule test that fires and stays silent; the engine alerts stay
  silent while the switch is off.
- [x] The six jobs appear in the scheduled-job panels and their staleness alerts.
  *`TradeRouteMonitoringTest`.*
- [x] The dashboard renders each panel from a metric listed here.
  *`TradeRouteMonitoringTest`.*

**Related:** REQ-OBS-005, REQ-OBS-006, REQ-OBS-011, REQ-XCH-028, REQ-TRADE-177…182 · **Issues:**
[#3467](https://github.com/krt-profit/basetool/issues/3467)

### REQ-OBS-029 — The starmap is measured and alerted

> [!note] The rules are REQ-MAP-007 and REQ-MAP-036 of [`starmap.md`](starmap.md); this entry is the
> map the monitoring plane reads them from.

- **Metrics.** `basetool_starmap_objects{kind}`, `basetool_starmap_measurements_total{outcome}` and
  `basetool_starmap_measurement_duration_seconds` on the backend job. Every label is a fixed
  enumeration; no member, place, commodity, ship or search text is a label (REQ-OBS-006).
  The backend counts the map objects every 15 minutes (`StarmapBusinessGauges`).
- **Alerts**, all `warning`: `StarmapObjectsMissing` (`business.yml`), `StarmapErrors` and
  `StarmapSlow` (`apps.yml`), pinned by `starmap_objects_missing_test.yml`, `starmap_errors_test.yml`
  and `starmap_slow_test.yml`. The map's addresses are `/starmap*` on the frontend and
  `/api/v1/starmap*` on the backend, not the admin pages.
- **Dashboard** `monitoring/grafana/dashboards/17-starmap.json`. It also shows the measurements and the
  filter reads refused over their budgets, from the `bucket="subject_measure"` and
  `bucket="subject_map_filter"` series of REQ-SEC-033.

**Acceptance**

- [x] Every alert above has a promtool rule test that fires and stays silent.
- [x] The dashboard renders each panel from an existing metric.

**Related:** REQ-OBS-006, REQ-OBS-011, REQ-MAP-007, REQ-MAP-036 · **Issues:**
[#4355](https://github.com/krt-profit/basetool/issues/4355)

### REQ-OBS-030 — Loadouts, their calculator and share codes are measured and alerted

> [!note] `LoadoutBusinessGauges` samples the loadouts, the reports, the age of the oldest open report and
> the disputed values, and counts the states `stale` and `dormant` anew every 15 minutes at most.
> `LoadoutCalculationMetrics` times the calculations, `ShareLookupMetrics` counts the lookups and
> `SharingBusinessGauges` samples the bans. The rules are in [`hangar-loadouts.md`](hangar-loadouts.md)
> (REQ-LOADOUT-053, REQ-LOADOUT-054); this entry is the map the monitoring plane reads them from.

Every label is a fixed enumeration (REQ-OBS-006).

- `basetool_loadout_calculation_seconds{outcome}`, a histogram with a bucket at 300 ms. The outcomes
  are `succeeded`, `refused` (the request named a ship, item or slot it may not) and `failed`.
- `basetool_loadouts{state}` with `total`, `active`, `shared`, `stale`, `dormant`.
- `basetool_loadout_reports{kind,state}` with the kinds `share` and `value` and the states `open` and
  `closed`, `basetool_loadout_report_oldest_open_seconds` and `basetool_loadout_disputed_values`.
- `basetool_loadout_status_recheck_oldest_age_seconds` (implemented, `LoadoutStatusRecheckGauge`): how long the
  oldest catalogue change waits for its loadouts to be compared once more, `0` when none waits. The job
  `loadout_status_recheck` (every five minutes) reports through `TaskMetrics`; its failed runs reach
  `ScheduledJobFailureStreak`, and `LoadoutStatusRecheckWaiting` fires above 30 minutes, whether a note keeps
  failing or the job stands still (REQ-LXCH-003). The Exchange dashboard shows the wait in
  “Loadout status rechecks”. The [alert catalogue](../../monitoring/alerts.md) links to the
  [response steps](../../monitoring/incident-response.md#loadoutstatusrecheckwaiting).
- `basetool_share_code_lookups_total{outcome}` with `loadout`, `route`, `unknown`, `limited`, and
  `basetool_sharing_bans`.
- `basetool_catalogue_weapons_several_fire_modes` (`CatalogueStatBusinessGauges`): the items of the
  type `WeaponGun` with entries of more than one fire mode in `game_item_weapon_mode`, the guns the
  calculator counts with their first mode. Several entries of one mode count as one, and mining
  lasers and salvage heads, which do have two modes, are no guns.
- `basetool_catalogue_port_types_unknown` (`P4kCatalogueBusinessGauges`): the distinct
  port types of the last APPLY run's `UNKNOWN_VALUE` rows with `field_name` `types`.
- `loadout_report_cleanup` (daily) reports through `TaskMetrics` and joins `ScheduledJobStale`.

Alerts, all `warning`: **`LoadoutCalculatorSlow`**, **`LoadoutCalculatorFailures`**,
**`WeaponWithSeveralFireModes`**, **`LoadoutReportWaiting`** and **`PortTypeUnknown`**, with the
conditions of REQ-LOADOUT-054; all in `monitoring/prometheus/alerts/business.yml`.
`LoadoutCalculatorSlow` evaluates successful calculations once there are at least 20 in 15 minutes.
It warns after 15 minutes above the 300 ms p95 target. Exactly 95 % within 300 ms meets
the target (`loadout_calculator_slow_test.yml`). The
[pre-release measurements](../research/loadout-calculator-latency.md) include both the timed
operation and the MockMvc request with Spring Security, a test JWT and rate limits disabled.
`LoadoutCalculatorFailures` counts `failed` alone against all outcomes, since a refusal is the right
answer to a wrong request. The dashboard „Loadouts" (`monitoring/grafana/dashboards/18-loadouts.json`)
shows every metric listed here.

**Acceptance**

- [x] Every alert has a promtool rule test that fires and stays silent.
- [x] The dashboard renders each panel from a metric listed here.

**Related:** REQ-OBS-005, REQ-OBS-006, REQ-OBS-011, REQ-LOADOUT-053, REQ-LOADOUT-054

### REQ-OBS-031 — Expose policy drift and evidence gaps independently

The half-hourly public workflow collector publishes `basetool_ci_policy_available`,
`basetool_ci_policy_observed_timestamp_seconds` and `basetool_ci_policy_drift` by fixed category.
The Ops automation dashboard shows drift and evidence age. A failed write must not refresh
the original observation time.
Only a newer successful category observation clears a confirmed alarm, even during API outages.
The known null in REQ-OPS-086 permits a fresh complete policy observation with all seven
successful checks, release proof and successful coverage. That observation restores availability
and can clear prior alarms. The workflow retains a warning about the unreadable row.
All other partial inventories remain unavailable, preserve active alarms and can report
drift alongside missing evidence. Skipped installation and coverage checks never count as recovery.

- [ ] Deliver critical drift after five minutes, a warning for missing evidence after 45 minutes
  and a warning after five minutes with observations older than nine hours.
- [ ] Route to operations email with grouped notifications and recovery. No host needs a GitHub
  credential. Verify all categories and recovery with synthetic observations and isolated delivery.

See [policy monitoring](../ci-policy-monitor.md), REQ-OPS-086 and ADR-0518.

### REQ-OBS-032 — Distinguish incomplete evidence from failed checks

The public CI status collector exports `basetool_ci_verification_available`,
`basetool_ci_verification_timestamp_seconds`, `basetool_ci_verification_failed` by fixed
category and `basetool_ci_release_verified_subjects` (0–6). The Ops automation dashboard must
show failures, verified subjects and age. Keep confirmed alarms through observation gaps.

- [ ] Critical verification failures persist for five minutes before notification. Warn on
  missing evidence for 45 minutes or age over nine hours for five minutes. Route to operations
  email with recovery messages. Verify alert cases using synthetic fixtures.
- [ ] After installing the production collector for 1.31.0, demonstrate receipt of both a
  warning and its resolution in a separately authorized exercise. Keep delivery open until
  operations confirms both messages. The pre-installation replay under REQ-OPS-087 proves
  only the change in verification status.

See [verification monitoring](../ci-verification.md) and REQ-OPS-087.

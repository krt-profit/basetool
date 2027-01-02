> **Doc type:** Living spec — kept in sync with `main`. Last reviewed: 2026-11-02.
> **Owner area:** FE/UI · **Related ADRs:** ADR-0012, ADR-0013, ADR-0031, ADR-0053, ADR-0069, ADR-0071, ADR-0085, ADR-0089, ADR-0094, ADR-0100, ADR-0106, ADR-0125, ADR-0126, ADR-0130, ADR-0143, ADR-0165, ADR-0206, ADR-0239

# Frontend AJAX mutations — krtFetch, krtCsrf & fragment swaps

## Context & goal

Working with data in the `frontend` module must not reload the page. Every create / update / delete
/ toggle / reorder / filter / paginate interaction updates the DOM **in place** through one shared
client foundation, so users keep scroll and focus and the app ships a small payload per edit instead
of re-rendering the whole document. This spec is the durable contract behind epic #571; the
architecture decision (and the rejected alternatives — htmx, cookie-CSRF, app-wide Alpine) is
ADR-0012. Phase 0 (#572) builds the foundation + exemplars; per-area conversions are the epic's
child issues (#573–#582).

The foundation lives in [`krt-fetch.js`](../../frontend/src/main/resources/static/js/kernel/krt-fetch.js),
loaded globally from `kernel/fragments/head.html`. It exposes `window.krtFetch` (`write`, `submitForm`,
`swap`, `bindSwap`, `syncVersion`, `handleProblem`, `serialize`, plus the
re-authentication helpers `maybeReauthenticate` / `reauthRedirect` and the shared
`ownerOrgUnitRequiredMessage` wording) and `window.krtCsrf` (`headers`, `token`, `headerName`,
`refresh`). The toast/confirm infrastructure
(`showFrontendSuccessToast`, `showFrontendErrorToast`, `showKrtConfirm`) is the design-system-mandated
replacement for native dialogs (see [`ui-design-system.md`](ui-design-system.md)).

**Section-structured pages use the page-section module** `krtPageSections.create(config)`
([`kernel/krt-page-sections.js`](../../frontend/src/main/resources/static/js/kernel/krt-page-sections.js),
ADR-0289, which replaces `krtFetch.sectionWrite` of ADR-0069): a page declares its sections
once (key to `{container, fragmentValue}`), the `topicClass` whose server-rendered keys bound it, the live-sync `topic` (a string or a thunk that is
null while the page has no entity id), the page-URL getter, the late-bound i18n dict and keys (both optional for a page that only
receives), and optionally a `receiver` (`coalesceMs`, `busyTest`, `pill`, `events`, `expand`). The module
owns the whole choreography and returns `{write, refresh, notify, receiver, sections, allowedKeys}`.
A signed-in caller's head renders one `meta[name="krt-live-sync-sections"]` per `LiveSyncTopicClass` carrying its `allowedSections` (`liveSyncSectionKeys`, `LiveSyncSectionKeysTest`); a signed-out visitor's head
renders none, since no page of theirs is live (ADR-0424). `create` reads the meta of
`topicClass` and logs and drops a wired key the server did not render, so the relay whitelist is the
only list of allowed keys (ADR-0289 amendment, #2762):

- `write` decorates `krtFetch.write` with the section's localized success/error/conflict
  strings and the per-section `serialize` default (ADR-0071). An `OPTIMISTIC_LOCK` shows the
  conflict confirm, and a refused write neither re-renders nor broadcasts. `propagateVersion: true` writes the response version to
  the section container and every `[data-version]` in it. It replaces a hand-written
  `dataset.version =` or `syncVersion` write on a page that patches the DOM without a re-render; a
  section re-rendered after the write gets its version from the fragment. `refresh: [keys]` re-renders and
  broadcasts those sections once after a 2xx, before the caller's `onSuccess`.
- `write` takes `onConflict(body, response)` for a page with its own answer to a 409 (a toast and a
  re-pull instead of the reload confirm): it runs instead of `onError` and replaces the conflict
  confirm unless it returns `false`. A `PESSIMISTIC_LOCK` is no conflict and reaches `onError` like
  any other refusal (REQ-FE-003). `submitForm` is the same
  decoration over `krtFetch.submitForm`. `sections` and `pageUrl` are optional for a page that
  only writes, and `receiver.refresh(keys, run)` wraps a peer re-render for a page that restores
  state around the swap. A `conflict` object passed to a write wins, field by field, over the
  strings derived from the dictionary. `receiver.retargetable` builds the receiver before the topic
  is known, for a list that switches rooms in place through `receiver.retarget`.
- `refresh` re-renders sections in place via `krtFetch.swap`; sections that share a container and
  fragment are fetched once and broadcasts to the topic first
  (`alsoBroadcast` keys are appended) unless it applies a peer signal, `{broadcast: false}`.
  A list can pass `{navigateTo: url}` for a local search or page change. This reads the requested
  URL without broadcasting and updates the address bar on success. The optional second argument
  of `krtFetch.bindSwap` routes pagination links through the same list navigation.
- `notify` is the broadcast-only sibling for handlers that patch their own DOM.
- `receiver` is the `krtLiveSync` receiver of the page, built from the same declaration: a peer
  frame re-renders only the named sections, without an echo.
- `krtPageSections.publish(topic, keys)` is the one guarded `sendChanged` for a cross-topic
  poke (a page telling another room that its data changed).

Every lookup is late-bound (evaluated per call), because the i18n dicts and the presence client
are published by bootstraps that run after the module loads. Pages migrated to the module
(admin-org-structure, mission-detail, operation-detail, orders-detail, orders-index,
refinery-orders-details) carry no local `reswap`/`refresh` helper, section map, receiver wiring
or `dataset.version =` write. New pages with per-section writes use the module; a page still
on hand-wired `sendChanged`/`createReceiver` is migrated with the next change that touches it
(tracked in the follow-up issue of ADR-0289). `frontend/scripts/krt-page-sections.test.mjs`
(`:frontend:testPageSectionsJs`) pins the choreography over a fake DOM.

## Requirements

### REQ-FE-001 — No full-page reload on a successful mutation

A create / update / delete / toggle / reorder interaction must update only the changed DOM nodes and
must not navigate the document (no `window.location.reload()`, no redirect-follow) on success. The
**only** sanctioned reloads are (1) the optimistic-lock conflict path, where the user explicitly
accepts a reload via `showKrtConfirm`, (2) the bfcache history-restore refresh of REQ-FE-008 —
which is not a success-path reload but a freshness guarantee for a document the browser replays from
its back/forward cache — and (3) the context reload of REQ-ORG-032: a tab of the same browser that
still shows another active org unit than the one just chosen reloads, after asking through a KRT
dialog when it holds unsaved input. It is not a success-path reload of the acting tab either; the
acting tab switches by its own navigation. (4) The reload a member asks for with *Neu laden* on the notice
of a new version (REQ-FE-042); the page never reloads by itself after a release.

**Acceptance**

- [ ] After the action, the URL and document are unchanged and the affected node(s) reflect the new
  state (badges, totals and status cells re-derived in the success handler, not by a reload).
- [ ] No `location.reload()` runs on the success path; the only success-path-adjacent reloads are a
  user-accepted optimistic-lock confirm, the bfcache history-restore refresh (REQ-FE-008), the
  context reload of another tab (REQ-ORG-032) and the reload a member asks for after a release
  (REQ-FE-042).
- [ ] Derived UI that lives **outside** the swapped fragment is refreshed too — an emptied list
  restores its "no entries" placeholder, and a count or server-derived value shown in a separate
  modal/header reflects the new state (when a fragment swap cannot cover it, the handler patches it
  explicitly, e.g. the hangar home-location ship count re-rendered on modal open, the category/alias
  placeholder rebuilt on the last delete, the order-detail header re-pulled on **every** status
  change so a reactivated order's reassigned priority renders in place — not only on the terminal
  transition). **A server-rendered picker whose option list encodes the pre-write state counts as
  derived UI**: either the handler updates the list, or the pick is resolved against DOM the handler
  *does* keep current, so a stale option cannot become a refused write (the Lager `+ Zuordnen`
  popover reads the entry's chips and opens an already-allocated target for editing — REQ-INV-027).
- [ ] A write that **replaces the entity identity** (delete-old + create-new — e.g. a full-amount
  inventory transfer that appends a new target item and deletes the source) re-keys the affected DOM
  row + its controls to the new id/version, so a follow-up action targets the live entity, not the
  removed one. An optimistic native control (checkbox / select) reverts to its prior state on a
  failed write, so the rendered state never diverges from the persisted value.
- [ ] The submit control is disabled for the duration of the in-flight write and re-enabled when it
  settles, so a double-click cannot fire a duplicate create or a stale-version delete. Enforced
  centrally: `krtFetch.write` auto-captures the triggering form's submit button and toggles it
  (a write that is not a form submit passes its button as `submitter` — since FE-SEC-03 there is no
  raw-`fetch` write path left to guard by hand). A raw-`fetch` path that wraps its send in `krtFetch.serialize`
  must disable **before** the wrap, synchronously: serialization defers the send but not the second
  click, so a guard placed inside the serialized task queues a write that still carries the *first*
  click's target and re-sends what the first one just consumed. Only the values a queued task must
  re-read fresh (the optimistic-lock version) belong inside it.

**Enforced by:** per-area Playwright e2e (no-navigation assertion) +
`MaterialCollectionTransferInPlaceE2eTest` (row re-keyed after a transfer) +
`MaterialAliasEmptyStateInPlaceE2eTest` (the empty state restored after the last row's delete) +
`JobOrderReactivatePriorityInPlaceE2eTest` (header refreshed on reactivate) · **Code:**
`krt-fetch.js`, the converted page handlers · **Issues:** #571, #572

### REQ-FE-002 — All writes go through `krtFetch` + `krtCsrf`

Mutations use `krtFetch.write(...)`; no page may hand-roll a `fetch` write or a CSRF-header read.
`krtCsrf` is the single source of truth, reading the freshest `meta[name="_csrf"]` /
`meta[name="_csrf_header"]` tags. Hard-coded header names (e.g. the former `identity/members.html`
`X-CSRF-TOKEN`) are forbidden.

**Multipart / `FormData` writes use `krtFetch.submitForm(...)` (S10, #916).** A form-POST write — a
`FormData` body rather than a JSON payload — goes through `krtFetch.submitForm({form, ...})`, the
multipart twin of `write`. Both entry points share **one** request orchestration (`send`): the
CSRF header, the bare-403 refresh-and-retry-once (REQ-FE-004), the `X-Reauthenticate` redirect
(REQ-SEC-012), `syncVersion` (REQ-FE-003), the
success toast, and the RFC 7807 `handleProblem` conflict UX. `submitForm` **must not** set a
`Content-Type` header on a `FormData` body — the browser sets `multipart/form-data` together with
its boundary itself; the CSRF token rides in the header, never in the form body. A page may
therefore **not** re-implement the CSRF-header + retry-on-403 + FormData loop by hand — that
hand-rolled loop (the historical root cause of most krtFetch deviations) is exactly what
`submitForm` replaces. Page-specific success/error behaviour hangs off the `onSuccess(body)` /
`onError(status, body, response)` / `onNetworkError(error)` hooks (e.g. navigate-after-AJAX per
REQ-FE-006, in-place `{field: message}` validation rendering per REQ-FE-007, a section re-swap, a
modal close, restoring an optimistic control when the transport itself fails); the
form keeps its `th:action`/`method=post` and each listener guards with `if (!window.krtFetch)
return;` (or `form.submit()`) so a script-disabled browser still gets the native POST → redirect
fallback. An **in-place** form write must not fall back to a full-page reload on success (the only
sanctioned in-place reloads remain the REQ-FE-003 conflict-confirm and the REQ-FE-008 bfcache
restore). A **navigate-away** form write (REQ-FE-006 — a create/edit that leaves the page) takes the
server-supplied `targetUrl` from the 2xx body and `window.location.assign`s it on success; it may
`window.location.reload()` **only** as the defensive fallback for a `targetUrl` that is unexpectedly
absent from an otherwise-successful response — never as its normal success path.

**Server-side relay helpers (S11, #917).** The page controllers' in-place AJAX write handlers relay
a backend failure to `krtFetch` as `application/problem+json` via the shared
`support.BackendErrorResponses.propagateBackendError(BackendServiceException)` — the single copy of
the `status`/`code`/`detail`/`correlationId` relay the controllers previously each duplicated, so
`krtFetch` branches on the conflict semantics identically everywhere; do not re-hand-roll the relay.
The residual non-AJAX Post/Redirect/Get handlers (e.g. the job-order drag-drop reorder and delete)
use `support.MutationResponseHelper.mutate(…)` for the `try → successToast / catch → errorToast →
redirect` flash pattern. Handler-specific form re-population and `409`/concurrency-conflict branching
stay in the handler (the helper carries only the generic toast).

**Every backend call of a controller goes through `BackendApiClient`.** A call shape the typed verbs
do not cover — a multipart upload, a binary download, a bodiless delete, a collected `Flux` — uses
`BackendApiClient#execute(method, uri, request, decode)`, with a response budget as fifth argument
when the operation may outlast the ordinary call budget, which builds the
request on the same authenticated `webClient` and maps every failure exactly like `get`/`post`: an
RFC 7807 refusal becomes a `BackendServiceException` (status and `code`), a connection failure a
`504`, an unusable OAuth2 token the `ReauthenticationRequiredException` that
`GlobalExceptionHandler` turns into the re-authentication redirect (HTML) or `401` +
`X-Reauthenticate` (JSON), and each failure increments
`basetool_backend_client_errors_total`. A controller never injects the raw `WebClient`
(`ArchitectureTest#noControllerHoldsARawWebClient`; the notification page's SSE relay is the one
exception). A proxy whose caller reads only the HTTP status (a `fetch` that tests `response.ok`, a
download link) wraps the call in `BackendErrorResponses.withBackendStatus`, so the refusal reaches the
caller with the backend's status in JSON and HTML form alike; `BackendErrorResponses.relay` lets the
re-authentication signal through instead of answering `500`. Tests:
`BackendApiClientExecuteTest`, `RelayedBackendStatusMvcTest`.

**App-wide double-submit guard (#1133).** The shared submit orchestration disables the triggering
submit button for the whole in-flight round-trip and re-enables it when the request settles (success
/ error / network), so a double-click cannot fire a second duplicate write — a silent duplicate
finance-ledger row, a self-409 stale-version PUT, or a 404-toasting second DELETE over a succeeding
navigation. The button is captured on the capture-phase document `submit` listener and kept until
the task of the submit ends: a submit the browser dispatches from a click runs a microtask checkpoint
after each listener, so a microtask would forget the button before the form's own submit listener
runs. A later submit's button is never cleared by an earlier one's task end. The button MUST be
consumed + disabled **synchronously** at the top of `write()` / `submitForm()`, in the task of the
submit — **before** `runSerialized` defers the send. Consuming it later inside the deferred
`send()` leaves the button enabled (the dead-guard regression #970 shipped and #1133 restored). A
write a submit listener starts only after an `await` (a confirm dialog, a read) runs in a later task
and MUST pass an explicit `submitter`, as must a raw-`fetch` call site that does not go through
`write`/`submitForm` (e.g. the operation-detail delete form). The same button names the form whose
unsaved mark a 2xx clears (REQ-FE-024). A submit that sends several writes names the button of each:
the profile's save-all passes each section's own save button, and a write that saves no form passes
`submitter: false` and never takes the button, as the dashboard's layout write ahead of a new
widget's options write does.

**Acceptance**

- [ ] A new write call site uses `krtFetch.write` (JSON) or `krtFetch.submitForm` (FormData) /
  `krtCsrf.headers()` — no bespoke CSRF block, no hand-rolled retry-on-403 FormData loop.
- [ ] No template or JS hard-codes the CSRF header name.
- [ ] A `submitForm` write never sets `Content-Type` on the `FormData` body, keeps its no-JS
  native-submit fallback, and does not full-page reload on success.
- [ ] A double-click on a submit button driving a `krtFetch.write` / `submitForm` fires exactly one
  request; the button is disabled synchronously on first submit and re-enabled when it settles.
- [x] A write the form's own submit listener starts in the task of the submit knows its button
  after the microtask checkpoint between listeners: the button is disabled during the write and a
  2xx clears the form's unsaved mark; once the task ended, a later write never takes it
  (`krt-fetch-read.test.mjs`).

**Lint-enforced since 2026-09-22 (FE-SEC-03).** Twenty-three `fetch` writes in fifteen files had
drifted back past the review guard — each with its own CSRF read and, mostly, no retry-on-403, no
`X-Reauthenticate` redirect and no double-submit guard — plus two whose init object was built in a
helper (the order-detail assignee `oaSend` loop and one page's `doFetch`). All of them now go
through `krtFetch.write` / `submitForm`, the page-local CSRF helpers are deleted, and
`eslint.config.mjs` rejects a `fetch(…)` / `window.fetch(…)` whose init names a `method` other than a
literal `GET` (`no-restricted-syntax`, an error in `:frontend:lintJs`). Only `krt-fetch.js` (the
transport) and `krt-client-error.js` (the beacon, which must work when `krtFetch` did not load) are
exempt. The rule cannot see an init built in another function, so that shape stays a review item.
To make every former raw call expressible, `write` / `submitForm` gained three backwards-compatible
options: `accept` (an endpoint that answers `text/html`, e.g. the operation markdown preview, which
had been answered `406` for its `application/json` Accept), `responseType: 'blob'` (the order
handover PDF preview) and, on `write`, `bodyOnDelete` (the Lager allocation removal, whose `DELETE`
reads a body); a 2xx result also reports `redirected`, so a caller that swaps an HTML body can refuse
a followed redirect.

> [!note] Amended 2026-10-04 — every raw `fetch` is rejected (REQ-FE-031)
> The `no-restricted-syntax` selector above, which saw only an inline `method` other than `GET`, is
> gone: `eslint.config.mjs` now rejects every `fetch(…)` and `window` / `globalThis` / `self`
> `.fetch` outside the two exempt files (`no-restricted-globals`, `no-restricted-properties`), and
> `XMLHttpRequest` everywhere. That also closes the gap of an init built in another function.

**Enforced by:** `:frontend:lintJs` (`no-restricted-globals`, `no-restricted-properties`),
`:frontend:testEslintBans`, `scripts/krt-fetch-read.test.mjs` (`:frontend:testKrtFetchReadJs`), per-area double-submit e2e (incl.
`AdminMaterialCreateInPlaceE2eTest`) · **Code:** `krt-fetch.js` (`write`, `submitForm`, `send`,
`resolveSubmitter`), `eslint.config.mjs` · **Issues:** #572, #916, #1133

### REQ-FE-031 — Every read goes through `krtFetch.get` / `krtFetch.getJson`

A keyed JSON read remains supersedable through body parsing. A superseded response cannot publish
its parsed result or clear the current blueprint search results; cancellation is separate from a
genuine lookup failure. `:frontend:testKrtFetchReadJs` pins reversed body completion.

A background read — a picker's remote source, a lazily loaded fragment, a poll, a report download —
behaves on session loss and at the consent gate exactly like a write. There is one read path in
`krt-fetch.js`:

- **`krtFetch.get(url, opts)`** sends a same-origin `GET` that always carries
  `X-Requested-With: XMLHttpRequest`, so the entry point and the terms gate answer `401` +
  `X-Reauthenticate` or `X-Terms-Acceptance-Required` instead of a redirect (REQ-SEC-012,
  REQ-SEC-028). It offers every answer to both gates first and resolves **null** when one of them
  navigated away or when the answer came through a redirect, which for a background read is a login
  or consent page rather than the resource. Any other answer is resolved as the `Response`, ok or
  not; a transport failure or an abort rejects, as `fetch` does. `opts`: `accept`, extra `headers`,
  an `AbortSignal` (`signal`), a supersede `key` — a later read with the same key aborts the
  earlier one still in flight — and `onGate`, called only when a gate handled the answer, so a poll
  can tell that from a refused redirect.
- **`krtFetch.getJson(url, opts)`** reads through `get` with `Accept: application/json` and resolves
  the parsed body of a 2xx JSON answer (null for a `204`). Anything else rejects with a
  `KrtReadError` (`reason` `refused` / `status` / `not-json`, the `status`, and the parsed problem
  of a non-2xx JSON answer): a redirected or non-JSON answer is never parsed as the payload.
- `krtFetch.swap` reads through `get` as well.

**Pickers and other reads that went empty on session loss now send the member to the login.** That
is the intended contract: a remote picker used to answer a lost session with "no matches", which
reads as "the member does not exist". A refused read otherwise takes the call site's existing
failure path (its fallback value or its error toast).

Only `krt-fetch.js` (the transport) and `krt-client-error.js` (the beacon, which must work when
`krtFetch` did not load) call `fetch`; `XMLHttpRequest` is banned in every file. Inline template
scripts are not linted (ADR-0069), so the same rule is pinned against the shipped scripts **and**
templates by a Java test.

**Acceptance**

- [x] No script outside the two transport files and no template calls `fetch` or uses
  `XMLHttpRequest`. *`:frontend:lintJs`, `BackgroundReadGateContractTest`.*
- [x] `get` runs both gates, always sends the background marker and refuses a redirected answer;
  `getJson` refuses a non-JSON or non-2xx answer; a supersede key aborts the earlier read.
  *`:frontend:testKrtFetchReadJs`.*
- [x] The bans fire on planted sources. *`:frontend:testEslintBans`,
  `BackgroundReadGateContractTest#theRawRequestMatcher_seesEveryShapeItRejects`.*
- [x] A remote picker typed into after the session is gone shows the Keycloak login.
  *`PickerSessionLossE2eTest`.*

**Enforced by:** `:frontend:lintJs` (`no-restricted-globals`, `no-restricted-properties`),
`:frontend:testEslintBans`, `:frontend:testKrtFetchReadJs`, `BackgroundReadGateContractTest`,
`PickerSessionLossE2eTest` · **Code:** `krt-fetch.js` (`get`, `getJson`, `swap`),
`types/globals.d.ts` (`KrtReadOpts`, `KrtReadError`), `eslint.config.mjs` · **ADR:** ADR-0012,
ADR-0239 · **Plan:** domain modularisation §8.2 ("One read path")

### REQ-FE-022 — Every HTML sink is escaped or a trusted server fragment

A value reaches `innerHTML` / `outerHTML` / `insertAdjacentHTML` / `document.write` only in one of
two shapes: markup built in script with **every** interpolated value passed through the shared
`escapeHtml` / `escapeAttr` (`escape-html.js`), or the text of a same-origin Thymeleaf fragment
response — escaped server-side by the template engine — inserted through
`krtFetch.setTrustedHtml(el, html)` or its `outerHTML` twin `krtFetch.replaceWithTrustedHtml(el,
html)`. Everything else is built with DOM APIs and `textContent`. There is one escaper pair: seven
pages carried a private copy, some of which did not escape `'`, and all seven now use the shared one
(`escapeAttr` wherever the value sits in an attribute).

Until 2026-09-22 (FE-SEC-05) this held by review alone across 96 sinks.
`eslint-plugin-no-unsanitized` (`method` + `property`, with `escapeHtml` / `escapeAttr` as the
accepted escapers) now fails `:frontend:lintJs` on any sink it cannot prove escaped; the trusted
helper holds the codebase's single justified `eslint-disable-next-line`. The plugin trusts a markup
variable only when it is declared in the function that assigns it, which is why a few render helpers
are nested inside their render function.

**A Trusted Types violation names its cause** (REQ-SEC-064, ADR-0239). The client-error beacon
reports a sink violation as `require-trusted-types-for <sink>` and a policy violation as
`trusted-types <policy name>` — the name the code tried to create, at most 40 characters, each
outside letters, digits and `_ . # = @ -` replaced by `?` — and every CSP violation with a
`codeOrigin` taken from the event's `sourceFile`: `self` (the page's origin, which includes inline
script in the page), `extension` (`chrome-extension:`, `moz-extension:`, `safari-web-extension:`,
`webkit-masked-url:`), `inline` (no source file named) or `other`. Neither the sample's markup nor
the source file's URL leaves the browser.

**Acceptance**

- [x] A `trusted-types` violation carries the attempted policy name and a `codeOrigin`;
  `:frontend:testClientErrorCspJs`.
- [ ] `:frontend:lintJs` reports no `no-unsanitized/*` finding.
- [ ] No page defines its own HTML escaper.
- [ ] `setTrustedHtml` / `replaceWithTrustedHtml` are called only with the body of a same-origin
  fragment response, never with a string assembled in script.
- [x] A translated message an inline script needs is emitted by `th:inline="javascript"` as a
  JavaScript string literal (`/*[[#{key}]]*/ ""`), never as `"[[#{key}]]"` in a plain script, where
  Thymeleaf HTML-escapes it (`'` arrives as `&#39;`). `MembersPageMessagesRenderTest` renders
  `/members` in DE and EN with a quote- and ampersand-laden translation.
- [x] A server value an inline script receives through `/*[[${…}]]*/` is written by Thymeleaf's
  own JavaScript serializer, which the frontend runs on Jackson 3 (no Jackson 2 on its classpath,
  no serializer of its own). Every string arrives unchanged; no literal carries `<`, `>`, `&`, a
  backtick, `${` or a non-ASCII character (`U+2028` / `U+2029` included), and `/` arrives as `\/`,
  so no value ends the `<script>` element, opens an HTML comment or ends a template literal;
  `java.time` values arrive as ISO-8601 strings, an enum as its `toString()`; records, maps and
  lists keep every property and maps their entry order. `JavaScriptInliningRenderTest` renders it
  through the application's template engine.

**Enforced by:** `:frontend:lintJs` (`no-unsanitized/method`, `no-unsanitized/property`),
`MembersPageMessagesRenderTest`, `JavaScriptInliningRenderTest`,
`:frontend:testClientErrorCspJs` + review of the trusted-helper call sites · **Code:**
`escape-html.js`, `krt-fetch.js` (`setTrustedHtml`, `replaceWithTrustedHtml`, `swap`), `krt-client-error.js` (`violationMessage`, `codeOriginOf`),
`eslint.config.mjs`

### REQ-FE-003 — `syncVersion` propagates the optimistic-lock version

On a successful write whose response carries a `version`, `krtFetch` writes that value to the
target container **and every descendant `[data-version]`**, so the user's next action on the same
aggregate sends the fresh version and does not 409. When propagation cannot be made complete in
place, the handler reloads deliberately (the conflict-confirm path) rather than leaving a stale
version. This is the client half of the `@Version` rules in `AGENTS.md`.

**A held entry is no conflict (ADR-0012 Amendment 1).** A `409 PESSIMISTIC_LOCK` means that another
write held the entry for too long. Nothing was saved, and the same press may work a moment later.
`krtFetch` shows the message with the section prefix and asks nothing: the form, the dialog and the
typed text stay, and the pressed control is usable again. A script that answers a 409 itself asks
`isConflict` of `kernel/krt-conflict.js`, which is false for this code. Three requests keep the
reload-confirm for it, because the relay saves them in several backend writes and earlier ones may
be saved: the mission form (`mission-detail-tabs.js`), the system settings and the member form (both
through `severalWrites`). The backend's message says that the entry is being changed elsewhere, not
who changes it or that nothing was saved, since these three show it too. Only the fallback of
`krtFetch` for a single write without a message adds that nothing was saved.

**Backend obligation.** The contract above only holds if the mutation response carries the
_post-write_ version. A service (or class-`@Transactional` controller) that maps the response DTO
**inside the still-open transaction** must persist with `saveAndFlush`, not `save`: the `@Version`
increment is otherwise deferred to commit — _after_ the DTO is mapped — so the response carries the
**stale pre-flush** version, the client writes it back in place, and the next action 409s. This does
**not** apply to entities whose section version is a manual in-memory counter bumped before mapping
(e.g. `Mission.coreVersion` / `scheduleVersion` / `flagsVersion` / `partyLeadVersion`), which is
already current in the DTO regardless of flush timing, nor to writes whose handler re-renders the
fragment from a fresh server `GET` (the re-swap re-reads the committed version). See the
optimistic-locking rules in `AGENTS.md`. (A 2026-06 area audit added
`JobOrderService.updateJobOrder` to the `saveAndFlush` set — its edit-modal version writeback
otherwise 409s the next consecutive order edit. A 2026-07 audit added the participant write path —
`MissionParticipantService.updateParticipantAttributes` / `checkIn` / `checkOut` — for the same
reason: `MissionController` is class-`@Transactional` and maps the slim participant DTO inside the
transaction, so a plain `save()` shipped a version stale by one to the S1 check-in/edit writeback,
and the participant's own next edit self-409'd. The mid-method payout flush was dropped into the
single end-of-method flush so the version bumps exactly once, #1135.)

**Every edit path MUST actually echo a version the backend can check (#1131).** `syncVersion`
propagating the fresh version is moot if the write DTO never carried one in the first place: because
the mission **unit** and **crew** full-form edits rewrite every field from the caller's snapshot, the
child `@Version`'s Hibernate WHERE clause always matches the freshly-loaded row and never fires on a
stale form — the client-echoed version is the only guard. `MissionUnitDto` / `MissionCrewDto` now
expose `version`, the unit/crew edit buttons render `th:data-version`, and the unit-edit, crew-modal
and crew quick-change payloads all echo it (`UpdateUnitRequest` / versioned `UpdateCrewRequest`), so a
stale save 409s instead of silently clobbering a concurrent edit; the fresh version rides back on the
`krtRefreshMissionSection('crew')` fragment re-render (the "re-render from a fresh GET" case above).

**Acceptance**

- [ ] A second consecutive action on the same row/aggregate after a successful write does not
  produce a 409.
- [ ] All related `[data-version]` attributes in the DOM context hold the new version after success.
- [x] A `409 PESSIMISTIC_LOCK` shows its message, asks no question and keeps the typed text; only the
  three requests in several writes ask, and no script outside the listed ones compares the status
  itself; the list also holds how often each may (`lock-held.test.mjs`).
- [x] The profile's description, payout and blueprint-sharing saves, the material create and update,
  the inventory note, the mission's actual time and the operation's paid-out switch relay a backend
  refusal with its status, code and message (`ProfileControllerTest`,
  `AdminMaterialsPageControllerTest`, `InventoryPageControllerTest`, `MissionPageControllerMvcTest`,
  `OperationPageControllerMvcTest`).
- [ ] A write whose response feeds an in-place version writeback returns the flushed
  (post-increment) version — `saveAndFlush` wherever the DTO is mapped inside the transaction.
- [ ] The mission unit and crew edit forms echo the child `@Version`; a stale full-form unit/crew
  save returns `409`, and the follow-up edit after a successful save (fresh version from the
  fragment re-render) does not.
- [ ] A participant edit / check-in / check-out immediately followed by a second edit of the same
  participant does not 409 (the slim response carries the committed, post-flush `@Version`).

**Synchronous fan-out before the async refresh.** A handler that re-opens the same entity's modal
within the (load-inflated) fragment-swap window would snapshot the pre-write `data-version` still on
the row/button and self-409 on the second save. So — mirroring the check-in/out fan-out — the
**participant edit** modal (#1116), the **finance-entry** edit (#1144) and the **custom-frequency**
edit (#1144) now propagate the bumped `@Version` from the write response to their row/button (and
the finance/frequency hidden modal input) **synchronously in the `res.ok` block, before** the async
`krtRefreshMissionSection` swap lands. The **payout-preference** fan-out additionally guards each
write with a monotonic check (only advance, never regress, a container's `data-version`) so an older
payout response landing after a newer check-in cannot re-arm the stale-version 409 (#1145).

**Acceptance (fan-out)**

- [ ] Editing a participant / finance entry / custom frequency and re-opening the **same** entity's
  modal before the section swap lands and saving again does not 409.
- [ ] A payout-preference toggle whose response resolves after a newer same-participant write never
  lowers that participant's `data-version`.

**Enforced by:** per-area e2e "double-action" assertion, `MissionServiceCrewTest` (unit/crew
version-mismatch 409), `MissionServicePayoutTest` (check-in/out flush) · **Code:** `krt-fetch.js`
(`syncVersion`), `MissionStructureService`, `MissionUnitDto` / `MissionCrewDto`,
`MissionParticipantService`, `mission-detail.js` (participant-edit / finance / custom-frequency /
payout-preference response fan-out) · **Issues:** #571, #1131, #1135, #1116, #1144, #1145

### REQ-FE-004 — CSRF stays session/meta-based with transparent retry-on-403

The CSRF token repository and handler are unchanged (`HttpSessionCsrfTokenRepository` +
`XorCsrfTokenRequestAttributeHandler`). An authenticated `GET /csrf` returns `{headerName, token}`.
On a bare `403` from a write, `krtFetch` refetches the token once, updates the `_csrf` meta tags,
and retries the request exactly once before surfacing the error. `/csrf` rejects anonymous callers
(it sits under the `authenticated()` catch-all). This is additive, not a binding security-model
change (ADR-0012).

**Acceptance**

- [ ] `GET /csrf` returns the current header name + token for an authenticated session and does not
  serve an anonymous caller a token.
- [ ] A write with a stale token succeeds after exactly one transparent token-refresh + retry; a
  genuinely failing write still surfaces its error (no infinite retry).

**Enforced by:** `CsrfTokenControllerMvcTest` + forced-stale-token e2e · **Code:**
`CsrfTokenController`, `krt-fetch.js` (`krtCsrf.refresh`, retry path) · **Issues:** #572

### REQ-FE-005 — Lists / filters / pagination are in-place fragment swaps

Filtering, sorting and paginating a list use `krtFetch.swap`, which loads the controller's
`?fragment=results` HTML fragment into the results container and intercepts in-container pagination
/ sort anchors (`a.page-btn[href]` and opted-in `a[data-swap][href]`) so paging stays in place. This
fixes the regression where pagination anchors inside an AJAX results container triggered a full
navigation while filtering did not.

**Acceptance**

- [ ] Changing a filter swaps the results without navigating.
- [ ] A filter's change wiring lives in its page module. No script loaded on every page binds a
  page's filter form, and no listener submits a filter form natively beside its swap — that
  navigates the page away while the swap is still in flight.
- [ ] Clicking a pagination/sort control inside the results container swaps in place (no full page
  load) and preserves the active filter query.
- [ ] A swap whose GET is **redirected** (e.g. an expired session bounced to the login page) or
  returns a **non-OK** status does not inject the body: `krtFetch.swap` bails, leaves the stale
  container untouched, surfaces an optional caller-supplied error toast, and never paints a whole
  page into the small results container. On a backend read failure the mission-detail fragment
  branch returns a **section-sized inline error fragment (HTTP 200)**, not a `redirect:/missions`.
- [ ] That inline error fragment is **inert on the normal full-page render**: it lives inside a
  `<template>`, so it can never paint a permanent "the section could not be refreshed" line on a
  page where nothing failed. A `th:if` on the fragment element itself is *not* the way to do this —
  it would suppress the intended fragment render too. Thymeleaf still resolves the `th:fragment`
  inside the `<template>`, and the fragment selector returns only the paragraph.

The same fragment-swap mechanism also re-renders **non-list page sections** after a sub-mutation
when an in-place DOM patch would be too fragile (structural add/delete, server-derived render state,
or a value duplicated across panes). The mission-detail page (#574) does this: a crew/finance/owner-
manager write re-renders just its section via `GET /missions/{id}?fragment={crew-board,finance,mgmt}`
into a stable `#…-results` container, and every per-element handler inside (drag-drop, action
buttons, role selects) is delegated on the persistent container so it survives the swap. The
order-detail page (#575) does the same: claim create/edit/withdraw, the inventory unlink and the edit
modal re-render the `header` / `materials` / `aggregated` sections via `GET /orders/{id}?fragment=…`
(a server-derived aggregate like the claims "Offen" amount would desync a partial patch), and the
order-list drag-drop priority reorder re-renders the whole queue the same way (the backend reshuffles
every sibling's priority). The fresh `data-version` carried by the re-rendered fragment satisfies
REQ-FE-003 for free, and on a backend read failure the fragment branch returns a section-sized error
fragment, never a redirect the swap would follow into the container.

The operations area (#576) combines the patterns through a set of `X-Requested-With` write twins
(`createOperationAjax` / `updateOperationAjax` / `deleteOperationAjax`) beside the classic
POST→redirect fallbacks. Creating or deleting from the list re-renders `#operations-results` via the
existing `GET /operations?fragment=results` swap (the page exposes `window.krtOperationsReload` so the
write handlers reuse the active filter query); editing on the detail page — since 2026-10-03 in
the „Bearbeiten" dialog — patches the version input from the twin's `{version, name, status}`,
adopts the saved values as the form's defaults, closes the dialog and re-renders the overview
fragment, whose head meta repaints the title, the status badge and the KPI bar (the backend PUT
echoes the
persisted operation in-transaction, so no second round-trip can observe a concurrent writer's
`version+2` or mask an already-committed write — no navigation); deleting
from the detail page navigates back to the list (the entity is gone — REQ-FE-006). The payout
paid-out toggle was already in-place — its bespoke CSRF read now goes through `krtCsrf` (REQ-FE-002).

The inventory area (#577) is converted in two parts; **part A** does the create + metadata writes.
Book-in (`addInventoryItemAjax`, a multipart `X-Requested-With` twin beside the classic
POST→redirect) navigates to the source listing on success and keeps the form with a toast on a 422
(REQ-FE-006); the note and association edits (`inventory-my` / `inventory-admin`) drop their
hand-rolled CSRF reads and per-`[data-id]`/`[data-note-for]` version loops for `krtCsrf`
(retry-on-403) + `krtFetch.syncVersion` against the acting control's `.tree-row--leaf` container (so
the next edit on that row does not 409 — REQ-FE-003), and the note edits plus the bulk-selection
guards surface their success/error outcome through the shared `showFrontendSuccessToast` /
`showFrontendErrorToast` globals — the page-local `showInventoryToast(type, msg)` helper delegates to
them rather than to a non-existent page element; the material-collection owner/location transfer
and delivered toggle move onto `krtFetch.write` (per-row patch; a full-amount transfer deletes the
source item server-side and appends a new target item still linked to the job order, returning that
target DTO — the row is re-keyed in place to the new id/version rather than removed, and a failed
delivered toggle reverts the checkbox); and the admin delete-all clears the grouped table via the
existing
filter swap instead of a reload. **Part B** does the quantity-changing list writes. The single
**book-out** modal (`inventory-my` / `inventory-admin`, all three of DISCARD / TRANSFER / SELL)
submits in place through `krtFetch.write`, reusing the existing `POST /inventory/{id}/transfer`
proxy (the same backend book-out endpoint — equivalent for every type, since
`InventoryItemBookOutDto` only requires `amount` + `version`); on success it re-renders the grouped
table through the filter swap (`filterMyInventory` / `filterInventory`) because a book-out regroups
server-side, and `scu-decimal-input.js`'s capture-phase submit listener canonicalises + validates the
amount before the page handler runs (which respects `event.defaultPrevented`). **Bulk-checkout**
(personal inventory only) now posts to a new `POST /inventory/bulk-checkout` frontend proxy — the
page previously called the backend `/api/v1/inventory/bulk-checkout` path directly, which had no
matching frontend route, so the bulk action never reached the backend; the proxy relays the call and
`propagateBackendError`s a failure, and the client re-swaps the grouped table + resets the bulk bar
instead of reloading. Both reuse the shared `frontend.ajax.conflict.*` strings for the
OPTIMISTIC_LOCK reload-confirm.

The refinery **screenshot-extract import** (#591) applies the same fragment-swap idea to a
**multipart POST** rather than a GET: an `X-Requested-With` import twin
(`RefineryOrderPageController.importExtractAjax`) returns the pre-filled create-form fragment
(`refinery-orders-create :: refineryImportFormBody`), and a `krtFetch.submitForm` (a bespoke
`fetch` until FE-SEC-03) swaps it into the stable
`#refineryImportFormContainer` then dispatches `krt:swapped` (`krtFetch.swap` is GET-only and cannot
carry the upload). Every branch — success and each error (invalid/oversized file, unparseable JSON,
backend reject) — renders inline in the swapped region, never a redirect; the classic
`POST→redirect` proxy stays the no-JS fallback. This required making `datetime-splitter.js`
**swap-safe**: an idempotent per-group `init` guarded by `data-krt-dt-initialized` plus a
`krt:swapped` auto-reinit, so the create form's date widget — and any future fragment-swapped
datetime group app-wide — re-initialises exactly once after a swap (no double-bound listeners, no
duplicate error div).

The asset-management area (#578) — **hangar**, **ship-data** and the **personal-inventory** /
**blueprints** pages — combines the twin + fragment-swap patterns through a set of `X-Requested-With`
write twins beside the classic `POST→redirect` fallbacks. **Hangar** create/edit (the modal form),
delete and the bulk home-location set submit through `krtFetch.write` to header-gated twins
(`addShipAjax` / `updateShipAjax` / `deleteShipAjax` / `setHomeLocationAjax`) and re-render the ship
table via the existing `GET /hangar?fragment=results` swap (the server multi-key sort makes a
client-side row insert too fragile); the import + delete-all flows drop their post-action
`location.reload()` for the same swap and their two hand-rolled CSRF reads move onto `krtCsrf` (the
multipart import goes through `krtFetch.submitForm` since FE-SEC-03, and refuses a file above
`data-max-bytes` before uploading it). Because the action + per-row
edit buttons live inside the swapped `#hangar-results` fragment they are bound through `krtEvents`
`data-trigger` delegation (and the live ship-type filter is a delegated document listener) so they
survive every re-swap. **Ship-data** writes each visibility toggle through its `krtPageSections` seam
to the header-gated twin and, after the success, re-renders the ship-type list on its page or the
manufacturer table through the swaps a `catalogue` frame uses, so the toggling administrator's page
shows the new state without waiting for that frame; the
admin reset-all-fitted toasts + closes its modal, all without navigating; its ship-type list pages
and searches through the `GET /ship-data?fragment=results` swap, like the admin material and
location lists (`catalogue/catalogue-list.js`, REQ-ADMIN-004). The concept-ship override
(REQ-P4K-081) writes through `krtPageSections` to the JSON twin
`POST /ship-data/ship-types/{id}/concept-override` with its own counter, re-renders the list through
the same swap with the opened override rows kept, and the backend announces the global
`CATALOGUE` room after the commit, so every open `/ship-data` and hangar page refreshes and the
frontend's ship-type caches are evicted; a stale counter opens the conflict confirm. Every
catalogue trigger that can have changed the column „Loaner" announces `loaners` in the same room
after its commit, on which every open `/ship-data` page re-renders the list with that column
(REQ-ADMIN-001, REQ-HANGAR-040); the frontend's caches stay. A `catalogue` frame, which a ship
type's or a manufacturer's visibility change sends too, also re-renders the manufacturer table
through the `GET /ship-data?fragment=manufacturers` swap and applies its client-side search again.
The two tables share the `catalogue` room and key. Focus in either table holds back the change.
Each waits independently for its local refresh, so updating the ship types cannot consume a
change to the manufacturers. A successful local swap rechecks both tables for changes that
arrived after the read started, including those held by focus on the replaced page link or
toggle. Focus on another control still protects it.

The `catalogue` room updates the applied correction markers (REQ-P4K-108) on item and material
details, ship data and both member blueprint pages. The personal blueprint page refreshes
the selected entry's markers by stable id and keeps the editor open. Changes to an applied
correction are announced after commit. A lookup failure leaves the page usable and identifies
the unavailable section.

**Personal-inventory**
add/edit/delete go through JSON twins that re-render the existing `#pi-results` list fragment.
**Blueprints** note-edit returns the fresh blueprint from its twin so the master row (note + version
+ note-marker badge) and the detail pane are patched in place (the selection and the loaded recipe
survive); remove, batch-add and import-apply re-render the new `#krt-bp-list` fragment (`recipe.js`
(`personal-inventory-blueprints-recipe.js`) re-inits its master/detail wiring and `personal-inventory-blueprints.js` resyncs the header counts on
`krt:swapped`), and the variant CSRF helpers in `personal-inventory-blueprints.js` /
`-import.js` were replaced by `krtCsrf` / `krtFetch`. Every twin relays a backend failure as
`problem+json` (the shared `propagateBackendError` helper) so an `OPTIMISTIC_LOCK` drives the
sanctioned reload-confirm; a missing required field on a create twin is a `422` `VALIDATION`
`problem+json` rather than the 500 the frontend `@ControllerAdvice` would make of a `@Valid`
`@RequestBody` bind failure.

The bank area (#579) converts the last AJAX-then-`location.reload()` writes — money operations and
the account / holder / grant lifecycle — to in-place fragment swaps without touching the already
complete `BankProxyController`. The generic `bank.js` form dispatcher keeps its bespoke inline
field-error rendering (`.bank-field-error` slots + the `CODE_FIELD` overdraft / self-transfer /
holder-inactive mapping — bank 409s render at the field, never as a reload-confirm toast) but moves
its CSRF onto the shared `krtCsrf` with retry-on-403, and replaces the success reload with a server
re-render of the region named by the form's `data-refresh` attribute. The account-detail money writes
(deposit / withdraw / transfer / rebook / reverse) swap the whole `accountBody`
(`GET /bank/accounts/{id}?fragment=accountBody`) because the balance, the holder distribution and the
booking modals' distribution-derived holder selects are all backend aggregates a JS patch would
desync — and the money forms carry no `@Version` (the ledger is append-only), so an immediate second
booking cannot 409. The manage lifecycle writes swap `manageBody` (tab-nav + active panel together, so
the `.tab-count` aggregates and every trigger button's fresh `data-field-version` re-render
atomically, fixing the shared deactivate/reactivate-modal stale-version trap), and grant create /
revoke swap `grantsMatrix` honouring the active `view` / `accountId` / `userId` filter (#573). The one
genuinely isolated single-row write — a grant capability flag toggle — stays a precise dom-patch
(`button.on` + the row's `data-can-*` + `krtFetch.syncVersion` from the `BankGrantDto` response). If a
write succeeds but only its follow-up refresh GET bounces, the swap surfaces a dedicated "saved, but
reload" message rather than the generic "action failed" text, so a committed money booking is never
mistaken for a failure.

The organisation / members / profile area (#581) converts the member list and the profile +
home-page writes. The member list converts the delete (a `@DeleteMapping` JSON twin whose success re-swaps the results
fragment so pagination and the Staffel + SK columns stay coherent); its filter `fragment` param
changes from `boolean` to `String` so it binds the `krtFetch.swap` helper's `fragment=results` value
(a `boolean` param silently 400'd that swap). The list-level per-flag Logistician / Mission-Manager
toggles were removed: per-Staffel flags (REQ-SEC-005) are now edited on the member-edit page, whose
two Staffel slots (REQ-ORG-017, up to two) each carry their own flags and save through the in-place
`{field: message}` membership-delta twin (REQ-FE-007).
The profile payout-preference form joins the description form on `krtFetch.write` (the description echoes the
user-row version, the payout form its own setting version), and the home-page mark-announcement-read posts in place and removes its
control. Since 2026-10-03 the profile is one settings page (REQ-UI-027): its four sections keep
their forms and endpoints, and one save bar — shown only while a section differs from what was
loaded — writes the changed sections one after another, each with the version the previous write
returned, stops at the first failure (the failed and later sections stay marked changed), and
copies the new version into all four forms. A `<noscript>` button per section keeps the plain form
post (REQ-SEC-072). The one reload deliberately kept is the sidebar active-OrgUnit switcher: switching the
org-unit re-scopes every list, count and entity on the page through the scope kernel (`RequestScopeResolver`, `AccessGateService`), so the
existing controlled full navigation (`POST /me/active-org-unit` → `_referer` redirect) is the correct
UX — an "in-place" swap would amount to re-rendering the whole page anyway (REQ-ORG-\*).

The **admin CRUD** long tail (#582 — the last epic child) converts the remaining admin reference-data
pages. The list-level CRUD on **mission-data** (squadrons / job-types / frequency-types create / edit
/ delete / activate, plus the frequency-type **reorder** by drag and drop or by the up/down buttons
and Alt+ArrowUp/ArrowDown of REQ-UI-031) and **special-commands** (SK
create / edit / delete / activate; member add / remove / role-flag / lead-toggle on the detail page)
save through header-gated `X-Requested-With` twins and re-render the affected section fragment — the
same `?fragment=…` fragment the include-inactive filters already swap, plus a new
`special-command-detail :: membersResults` fragment for the member roster. A full server re-render is
exactly what re-syncs every row's `@Version`, the active / role / lead badges and the frequency
ordering, so a second action can no longer 409, and the reorder drops its `location.reload()`.
Since 2026-10-03 mission-data is a master-detail over its three data kinds (Staffeln · Aufgaben ·
Frequenztypen): the selected kind is the `?kind=squadrons|jobtypes|freqtypes` deep link, rewritten
in place on every selection, sent along with the include-inactive swaps, and a validation
re-render opens the kind whose dialog failed.
**announcement** (update / delete), **material-aliases** (create / update / delete), **material
categories** (create / delete) and **admin-settings** (the five-version save) patch their own
row / version inputs in place; settings validation failures and material-category conflicts come back
as `application/problem+json` so the client toasts the exact reason or offers the reload-confirm. The
**uex** three-state loading-dock / auto-load overrides and the terminal hidden toggle patch their
button group (and the terminal UEX-source chip) **deterministically from the clicked action** — these
overrides carry no `@Version`, so no fragment re-render is needed — and the **locations** visibility /
home-location toggles flip server-side off a fresh read and re-render the row's two buttons. **bank**
wipe-reset and **sync-reports** purge keep their type-to-confirm / confirm hurdles and report the
outcome as a toast; **p4k-import** (already AJAX) had its bespoke CSRF reader retired onto `krtCsrf`.
Every classic `POST`→redirect handler stays as the no-JS fallback.

Two later changes on the same pages (2026-09-22). The SK **detail page** moved out of the admin
area to `/organisation/special-commands/{id}` (`SpecialCommandMembersPageController`, ADR-0198),
because an SK lead manages the roster there too; its member twins and the
`organisation/special-command-detail :: membersResults` swap moved with it unchanged, and only the
admin-only lead toggle still posts to `/admin/special-commands/{id}/members/{userId}/lead`. Since
2026-10-03 the roster is one fragment, `organisation/unit-detail :: skRoster`, rendered both there
and in the selected SK on „Leitung" (REQ-ROLE-004): the same member twins write it, and each
rendering names its own re-render in `data-refresh-url` / `-container` / `-fragment` — the member
page swaps `#members-results`, „Leitung" swaps `#leitung-sections`
(`?unit=<id>&fragment=leitungSections`), and on „Leitung" the lead toggle posts to the delegated
`/organisation/leitung/special-commands/{id}/members/{userId}/lead/ajax` proxy. The flag toggles,
the removal and the member page's admin lead toggle stay `<form method="post">` that the script
intercepts, so their classic handlers keep the no-JS path; the delegated lead toggle on „Leitung"
is a script-only button, like the rest of that page. The Leitung page's rank and Kommandogruppe
selects save on `change` through `krtFetch.write` with the row `version` (no save button),
conflicts through the shared reload-confirm. And
**notification-rules** dropped its `location.reload()` after save / delete: it re-swaps its
`admin/notification-rules :: rules` table fragment (`?fragment=rules`) instead (REQ-NOTIF-007).
Neither page takes part in the live multi-user sync. Of the admin pages above, the P4K import page
joins the `catalogue-admin` room, the sync reports page and the trade-route page (`/admin/trade-routes`)
the `admin-dashboard` room; the room
table of REQ-FE-015 lists every admin page that joins one.

The **exchange registry** page (`/admin/exchange-clients`, REQ-XCH-003) follows the same shape: every
register, edit, suspend, activate and switch re-swaps its `admin/exchange-clients :: registry`
fragment (`?fragment=registry`), which holds the global switch and the client table, so the switch,
each row's status and its echoed `data-version` move together. It joins the `exchange-clients`
room of REQ-FE-015, so a peer admin's change re-pulls the same fragment.

The member's **connected applications** page (`/connected-apps`, REQ-XCH-032) re-swaps its
`connected-apps :: apps` fragment after either disconnect. It shows only the member's own
connections, so no other viewer shares it and it joins no peer sync.

The **admin materials** create (2026-09-22, FE-PERF-06) dropped the `setTimeout(location.reload)`
that followed a successful create: the page has no `?fragment=` render, so it re-reads itself and
swaps the table body, the name datalist and the create modal's refined-material select in place,
then re-applies the active name filter. The Lager allocation popovers (`inventory-common.js`,
shared by `inventory-admin.js` / `inventory-my.js`), the inventory note modal and the order-detail assignee notes likewise dropped
their timed reload on a `409`: the conflict goes through `krtFetch`'s reload-confirm (REQ-FE-003),
the only sanctioned reload.

**Enforced by:** lists/pagination e2e (#573) plus the mission-detail (#574), order-detail (#575),
refinery-import (#591), asset-management (#578), bank (#579), org/members/profile
(#581) and admin-CRUD (#582) twin / fragment / endpoint MVC + e2e tests, plus
`OperationPageControllerMvcTest` (the error fragment is inert on the full page and still renders
for an unknown fragment name), and `AdminMissionDataCrudE2eTest` (the three include-inactive filters
swap with no navigation request). **Issues:** the epic children
(#572) through (#591), most recently (#580), (#581) and (#582), the last child. **Code:**
`krt-fetch.js` (`swap`), `missions.js`, `operations.js`, `kernel/fragments/pagination.html`,
`mission/mission-detail.html`,
`joborder/orders-index.html`, `joborder/orders-detail.html`, `refinery/refinery-orders-create.html`, `datetime-splitter.js`,
`hangar/hangar.html`, `catalogue/ship-data.html`, `personalinventory/personal-inventory.html`, `blueprint/personal-inventory-blueprints.html`,
`personal-inventory*.js`, `bank.js`, `bank/bank-account-detail.html`, `bank/bank-manage.html`,
`bank/bank-grants.html`, `identity/members.html`, `identity/member-edit.html`, `identity/profile.html`,
`dashboard/index.html`, and the #582 admin pages — `announcement.html`, `sync-reports.html`, `locations.html`,
`catalogue/materials.html`, `material-aliases.html`, `settings/admin-settings.html`, `uex.html`,
`catalogue/fragments/admin-uex.html`, `mission-data.html`, `special-commands.html`,
`special-command-detail.html`, `p4k-import.js` — over `JobOrderPageController`,
`RefineryOrderPageController`, `HangarPageController`, `ShipDataPageController`,
`PersonalInventoryPageController`, `PersonalInventoryBlueprintsPageController`, `BankPageController`,
`BankManagePageController`, `BankGrantsPageController`,
`MemberManagementController`, `ProfileController`, `HomeController`,
`AdminAnnouncementPageController`, `AdminSyncReportsPageController`, `AdminBankPageController`,
`AdminLocationsPageController`, `AdminMaterialsPageController`, `AdminMaterialAliasesPageController`,
`AdminSettingsPageController`, `AdminUexPageController`, `AdminMissionDataPageController` and
`AdminSpecialCommandsPageController`.

### REQ-FE-006 — Navigate-after-AJAX for create / finalize flows that legitimately land elsewhere

Some write flows finish by landing the user on a **different** page — creating an entity navigates
to its detail page or the list, and cancelling a refinery order returns to the refinery-order list
(a canceled order drops out of that list's default OPEN+IN_PROGRESS working set, so there is nothing
useful left to stay on). Refinery **save** and **store** used to navigate too; since #1238 they are
ordinary REQ-FE-001 in-place section swaps on the `refinery-order:{id}` seams, so a store now leaves
the user on the completed order rather than bouncing them to the list. For the flows that do still
navigate, the no-reload guarantee of REQ-FE-001 applies to the
**failure path**: a client-side validation error or a backend save error keeps the user on the page
with their entered data and shows an inline KRT toast, instead of the classic full reload that
discards a half-filled form. On success the handler deliberately navigates to the server-returned
`{"targetUrl": …}` JSON — the navigation **is** the user's intended outcome, so this is a refinement
of REQ-FE-001, not a violation (there is no in-place reload that would lose work).

The AJAX twin is routed by an `X-Requested-With=XMLHttpRequest` header (more specific than the classic
`@PostMapping`, so Spring dispatches header-bearing requests to it) and submits a `FormData` of the
real `<form>`, which lets the browser serialize the page's dynamic editors (order item lines, refinery
goods / store items) and omit the disabled inactive-mode controls without hand-rolled JSON. The
classic `POST→redirect` handler stays untouched as the no-JS fallback, and the twin reuses the same
DTO-building / backend call as the classic path. Optimistic-lock and other backend errors are
re-emitted as `application/problem+json` (the `propagateBackendError` helper) so the page-local
submit helper can surface them inline.

**Acceptance**

- [ ] A client-side or backend validation/save error on a create / refinery-finalize submit keeps the
  document on the same URL with the entered data intact and shows an inline toast — no full reload.
- [ ] On success a genuinely-navigating flow (create, refinery cancel) navigates exactly once to the
  server-supplied `targetUrl`; a refinery save / store instead re-renders its sections in place.
- [ ] With JavaScript disabled the classic form still `POST→redirect`s (the twin is header-gated).

**Enforced by:** create/refinery navigate-after-AJAX MVC tests (`X-Requested-With` twins return
`{targetUrl}` / `400`) · **Issues:** #575 · **Code:** `joborder/orders-create.html`, `refinery/refinery-orders-create.html`,
`refinery/refinery-orders-details.html`, `JobOrderPageController`, `RefineryOrderPageController` (`*Ajax`
twins, `propagateBackendError`).

### REQ-FE-007 — In-place form save with a `{field: message}` validation contract

A form whose server-side validation must stay inline (the mission core-edit `#mission-form`, #589)
saves through a header-gated AJAX twin (`X-Requested-With`) that returns one of three shapes, so the
page never reloads on a save:

- **success** → `200` JSON of the fresh optimistic-lock versions the form must echo back into its
  hidden inputs. The mission twin re-reads the mission after its three section PATCHes to capture the
  server-side `PLANNED→ACTIVE` auto-bump of the schedule version, then returns `{version, coreVersion,
  scheduleVersion, flagsVersion}`; the client writes all four back so a second consecutive save does
  not 409 (`syncVersion` is single-version, so this needs a bespoke handler).
- **validation failure** → `422` with a flat `{field: message}` JSON map whose keys are the bound
  field names and whose values are the messages resolved **exactly as `th:errors`**
  (`messageSource.getMessage(fieldError, locale)`); the client renders them into the matching
  always-present `.field-error[data-error-for="<field>"]` slots (an empty slot is hidden via
  `.field-error:empty`, and the GET render keeps them empty with a `th:text` ternary that never
  evaluates `th:errors` unbound). An unmapped key falls back to a toast so no message is dropped.
- **conflict / backend error** → `problem+json` via `propagateBackendError`, so an `OPTIMISTIC_LOCK`
  code drives the sanctioned reload-confirm and any other code a toast.

The classic `POST→redirect` handler (sharing the patch logic with the twin via a private
`applyMissionUpdate` helper) stays the no-JavaScript fallback, and its inline `th:errors` rendering is
the single source of truth the AJAX message text matches.

`applyMissionUpdate` must **round-trip the schedule datetimes losslessly**: a time field that is
rendered into its hidden input but never re-edited submits the value `formatInstant` produced (a
zoneless local datetime that may carry sub-second precision), and `parseToInstant` must parse it back
to the same instant rather than failing and nulling it. A broken round-trip silently clears
`meetingTime`/`plannedStartTime`/`plannedEndTime` on every save — and because `plannedStartTime` is a
`required` form field, the next page load can no longer submit at all.

**Acceptance**

- [ ] Editing core data saves in place (no navigation) and a second consecutive save does not 409.
- [ ] A `@Valid` failure renders the field message inline with no navigation; fixing + re-saving
  clears it.
- [ ] Saving core data preserves the schedule times the user did not re-edit (no silent nulling).
- [ ] With JavaScript disabled the classic form still `POST→redirect`s (the twin is header-gated).

**Enforced by:** `MissionCoreEditAjaxControllerTest` (four-version re-read, microsecond zoneless
schedule-time round-trip, 422 field map, 409 problem+json, fallback routing) +
`MissionCoreEditInPlaceE2eTest` (in-place save, double-save no-409, inline validation). **Code:**
`mission/mission-detail.html`, `MissionWriteController` (`updateMissionAjax`, `applyMissionUpdate`,
`parseToInstant`), `MissionPageController` (`formatInstant`). **Issues:** #589.

### REQ-FE-008 — A bfcache history-restore renders fresh server state

A document restored from the browser's **back/forward cache (bfcache)** must reflect current server
state, not the stale in-memory snapshot the browser replays. A bfcache restore reinstates the DOM and
JS heap captured when the user navigated away — it does **not** re-run the GET — so any
server-rendered aggregate on an overview page (a bank account-card balance, a list count, a status
pill) shows its pre-edit value after the user edits the entity on a forward page and navigates back.
The in-place mutation foundation (REQ-FE-001…007) only keeps the **active** document fresh; it cannot
reach a sibling document the browser later replays. This is the gap behind the reported bank symptom:
deposit on the account-detail page (in-place, correct) → browser back → dashboard card still shows the
old balance until a manual reload.

A single global `pageshow` listener (in
[`common-handlers.js`](../../frontend/src/main/resources/static/js/kernel/common-handlers.js), loaded on
every page via `kernel/fragments/head.html`) calls `window.location.reload()` exactly when
`event.persisted` is true — the precise signal of a bfcache restore. It cannot loop: a fresh load
fires `pageshow` with `persisted === false`. This is the second sanctioned reload of REQ-FE-001 and is
deliberate (ADR-0013): a full reload, not a fragment swap, because the restored document is an
arbitrary overview with no single swap target, and Spring Security's `no-store` headers do not
reliably suppress bfcache across Chromium / Firefox / WebKit.

**Acceptance**

- [ ] A page restored from bfcache (browser back/forward into a cached document) re-runs its GET and
  renders current server state — a value edited elsewhere in the meantime is reflected without a
  manual reload.
- [ ] The reload fires only on a genuine bfcache restore (`event.persisted`), never on a normal load,
  so it does not loop and adds no navigation to ordinary page views.

**Enforced by:** `BfcacheRefreshE2eTest` (a synthetic `pageshow{persisted:true}` drives a reload that
discards a live-document marker) · **Code:** `common-handlers.js` · **ADR:** ADR-0013

### REQ-FE-009 — Multipart part-count headroom for `FormData` submits

Every in-place AJAX write submits its form as `multipart/form-data` via `FormData` (REQ-FE-002), so
**each form field is its own multipart part** — not only file uploads. Tomcat 11.0.8 lowered the
connector's `maxPartCount` default from 1000 to 10 as a DoS hardening, far below the field count of
the app's larger editors: a refinery order carries ~13 order-level fields plus ~5 per goods row, and
a job order grows with its line items, so a realistic save exceeds 10 parts and fails during
multipart parsing. It surfaces as `MaxUploadSizeExceededException` caused by Tomcat's
`FileCountLimitExceededException` — whose `"attachment"` text is a hardcoded Tomcat constant
(`FileUploadBase.ATTACHMENT`), **not** a form field name, so it must not be read as evidence of an
attachment upload.

The frontend therefore sets `server.tomcat.max-part-count: 1000` — the pre-11.0.8 default the
`FormData` writes were built against, generous for the largest legitimate editor (a refinery order
with ~30 goods is ~165 parts) yet still bounded against a flood; the
`spring.servlet.multipart.max-request-size` cap stays the real volume guard. A part-count or size
breach that still occurs must degrade to a clean, localized **413** — a JSON `{code:
UPLOAD_TOO_LARGE}` body for XHR callers and the `error/error` page otherwise — never the generic
500. Because Spring raises the exception during `DispatcherServlet` multipart resolution (before
handler selection), only the global `GlobalExceptionHandler` `@ControllerAdvice` can intercept it; a
controller-local `@ExceptionHandler` is bypassed.

**Acceptance**

- [ ] A refinery order (or any large `FormData` editor) with more than 10 form fields saves
  successfully — it is not rejected by the connector's part-count limit.
- [ ] A multipart submission that exceeds the configured part-count or size limit returns a
  localized 413 (JSON `UPLOAD_TOO_LARGE` for XHR, the error page otherwise), not a 500.

**The file relays cap below the multipart limit (APPSEC-03, 2026-09-22).** The multipart limit is
64,000,000 bytes, the P4K import's `UPLOAD_LIMIT` (REQ-P4K-002), and only the P4K import's own edge
location admits that much (65m; every other frontend location 2m, the file relays 9m and 3m,
REQ-SEC-092) — so a relay that reads `file.getBytes()` before checking anything would let a member
park up to its edge limit in the frontend heap per request, before the backend parser ever sees the
upload and refuses it at its own cap. Every file relay therefore compares `MultipartFile#getSize()`
against the backend parser's cap **before reading a byte**: the ship import
(`HangarImportProxyController.MAX_IMPORT_BYTES`, 8 MiB — also published to the page as
`data-max-bytes`, so `hangar.js` refuses an oversized file before uploading it), both blueprint
imports — the member's own and the admin's on a member's behalf — through one
`BlueprintExportUploadGate` (`MAX_EXPORT_BYTES`, 8 MiB), and the refinery extract
(`RefineryImportProxyController.MAX_EXTRACT_BYTES`, 2 MiB). A refused upload is a `413` JSON body
(`code: UPLOAD_TOO_LARGE`, the localized text in `message` and `detail`), never a `500`. The ship
import additionally streams an accepted file to the backend from the container's part storage
instead of copying it into a `byte[]`. A body above the edge location's limit never reaches the
frontend and gets the edge's plain-text `413`; each relay's edge limit leaves a margin above its cap,
so an upload just over the cap still gets the localized refusal.

**Enforced by:** `GlobalExceptionHandlerTest` (the JSON + HTML branches of
`handleMaxUploadSizeExceeded`), `HangarImportProxyControllerTest` (8 MiB + 1 refused with no backend
request, exactly 8 MiB forwarded whole), `RelayedBackendStatusMvcTest` (the blueprint cap answers
`413`), `PersonalBlueprintImportProxyControllerTest` and `AdminPersonalBlueprintsControllerTest`
(an empty and an oversized upload refused unread; the admin relay forwards exactly 8 MiB), `scripts/check-edge-nginx.sh`
(each edge limit from both sides) · **Config:** `frontend application.yml`
`server.tomcat.max-part-count`, `docker/edge/conf.d/10-frontend.conf.template` · **Code:**
`GlobalExceptionHandler.handleMaxUploadSizeExceeded`, the three relay caps

### REQ-FE-010 — Live multi-user mission updates over the presence WebSocket

When several users have the same mission detail page open, a change one of them makes (a participant
joining, a crew move, a finance entry, a manager/owner change, a core/schedule/status/party-lead
edit, an Ablauf-step, Ziele-objective or frequency/custom-frequency edit) must appear on the
**others'** views without a manual reload. REQ-FE-001…007 keep the
**acting** user's own document fresh; they cannot reach a second user's already-rendered page. The gap
is the in-place sibling of the bfcache gap (REQ-FE-008): the other viewer's DOM is stale until they
reload.

> **Amendment (#1102 / ADR-0094):** the mission detail page is the **first instance of the
> tool-wide live-sync standard REQ-FE-015**. The transport described below now rides the
> `mission:{id}` topic room on the shared multiplexed socket (`/ws/sync`, `krt-live-sync.js` + the
> `mission-presence.js` adapter); the one-release legacy `/ws/missions/{id}/presence` alias was
> **removed in #1236** (`mission-presence.js` now subscribes on `/ws/sync` like every other surface).
> Everything else in this requirement — the opaque-keys rule, the three mirror points, the
> pill/coalesce contract, the abuse bounds — is unchanged and is what REQ-FE-015 generalizes.

> **Amendment (#2673 / ADR-0274):** the requirement is **not weakened**, and it becomes a
> single-implementation promise again. The backend's own live-sync surface — `GET
> /api/v1/live-sync/stream` and `POST /api/v1/live-sync/changed`, built so the Android app could
> emit and receive `changed` frames (ADR-0143) — is removed with its only client, together with the
> SSE stream service, the subscription authorizer, the `LiveSyncTopicAuthorizer` SPI and its seven
> per-domain implementations. Live sync between browsers is the frontend's `/ws/sync` alone, as it
> was before the app and as ADR-0094 built it; a PWA tab (ADR-0164) opens that socket like any other
> tab.
>
> **What the backend keeps, and why.** It still *publishes* into the frontend's rooms after a
> committed write of its own, through `LiveSyncPublisher` onto the shared Redis channel
> `basetool:livesync:changed`: an exchange or ingest write (REQ-XCH-013) and an org-unit ship change
> (ADR-0260, ADR-0261) arrive at the backend and no browser made them, so without that publish the
> member's open pages would stay stale — exactly the defect class this requirement exists to
> prevent. The backend's `LiveSyncTopicClass` therefore keeps only rooms it actually publishes into,
> and `LiveSyncTopicRegistryParityTest` keeps holding it to a subset of the frontend's registry: a
> prefix or section key only the backend knows is a frame the browser clips away on arrival, with
> nothing broken and nothing logged.

The transport is the **`mission:{id}` topic room of the shared live-sync WebSocket** (REQ-FE-015;
`/ws/sync`, `krt-live-sync.js` + the `mission-presence.js` adapter) — no new backend module, no
Flyway migration. The acting client's `krtRefreshMissionSection(keys)` chokepoint, which already
runs after every successful mutation, additionally calls `missionPresence.sendChanged(keys)`; the
relay forwards a `{type:"changed","topic":"mission:…","sections":[…]}` frame to every **other**
socket subscribed to that mission (the originator is excluded — it already applied its own change).
Each peer turns the frame into a `krtRefreshMissionSection(keys, {broadcast: false})` —
`broadcast:false` stops the applied change from echoing back into a loop.

**Only opaque section keys travel over the socket — never mission data.** Every peer re-pulls the
affected fragment through its own authenticated, authorization-checked
`GET /missions/{id}?fragment=…`, so the REQ-SEC-007 peer redaction and the member-only finance
gate still apply per viewer; a member below Logistician never receives privileged data via the
push. The relay sanitises the
inbound `sections` array (keys outside the whitelist
{`crew`,`finance`,`mgmt`,`overview`,`steps`,`objectives`,`frequencies`,`organisation`} dropped,
count capped) so
a client can neither target an arbitrary fetch nor amplify one frame into an unbounded fan-out. The
whitelist, the acting client's broadcast and the peers' receiver all mirror the single
`MISSION_SECTIONS` seam map in `mission-detail.js` — a section key present in the seam map but
missing from the relay whitelist or the receiver leaves the peers' section stale until a manual
reload. **Binding:** these three mirror points must be kept in sync in the **same change** whenever a
live-synced section is **added, changed or removed** — the receiver derives its map from the seam
map so those two cannot diverge, and the server whitelist (which cannot share the client map) must be
edited alongside. A live-synced mutation added on one side but not propagated across all three is
incomplete; this is the REQ-FE-010 defect that shipped when `objectives`/`frequencies` were added to
the write seam but not the receiver or the whitelist. The
`overview` fragment (Tab-1 + a `#overview-head-meta` carrier that patches the sticky header title /
status pill / facts) is added by this requirement so core/schedule/status edits propagate too.

Three server-side guards bound the abuse surface the socket adds. Joining the mission room is
**authorized against mission access** — the topic authorizer issues the same authenticated
`GET /api/v1/missions/{id}` the page does (per REQ-FE-015 this happens at `subscribe` time on the
shared socket and again while the socket holds the room), so an authenticated user cannot
join, or stay in, the presence room of a mission they may not see (an explicit backend 403/404
refuses the subscribe or evicts the socket; a transient backend error fails the subscribe closed,
which the client retries, but keeps a joined room until its next check, so a blip never kills
presence). Inbound `changed` frames are **rate-limited
per session** (a token bucket sized far above any human edit cadence), so a crafted client cannot
drive sustained re-fetch amplification even within a mission it can see. The **presence control
frames** (`focus` / `heartbeat` / `blur`) carry the same bounds (#1245, ported onto the generalized
handler): an over-length `sectionKey` is dropped, the frames share an equivalent per-session token
bucket, and `LiveSyncPresenceService` caps the number of distinct sections tracked per topic — so a
single authenticated socket cannot grow the per-topic presence map without limit, nor force the O(N²)
full-map snapshot rebuild-and-broadcast blow-up that looping `focus` frames with unique section keys
would otherwise drive.

An incoming refresh must **never yank a section out from under an active edit**: while a modal is open,
focus sits inside the target section's container, or that container holds a form with unsaved edits
(REQ-FE-024), the refresh is deferred behind a DS-styled "Aktualisierungen verfügbar" pill (no native
dialog) that applies, on click, the held-back sections nothing holds any more. A click never discards
an unsaved form. A KRT confirm on the page holds nothing back, since it carries no edit. A section an
unsaved form holds back re-renders by itself once the form is saved or
reset, and focus inside that form, such as on its save or discard button, no longer holds it back.
A re-render the page starts by itself drops the changes of that section known when it started, so no
pill offers what is already on screen; a change that arrives while it runs stays, and so does every
change when it fails.
For sections managed by `krtPageSections`, each announcement identifies its dependent sections before
coalescing. Each affected section keeps its latest change and can resume independently without
refreshing its siblings again. Releasing a deferred section also consumes its queued changes, so
the coalescing timer cannot interrupt that read. This includes other queued keys for the same
container, such as a loaner change on the ship-type list. Other containers keep their original delay.
Live reads wait for a local read of the same container, including
targets selected after an asynchronous check. If a local read interrupts a live read, the interrupted
change waits under the same rules. A failed live read never schedules itself.
The updates button, a settled form and an explicit receiver recheck all respect local reads. Only
the change released by saving or resetting a form may ignore focus on the control that was focused
at release. The receiver checks again for a different focused control or new edits before writing.
The pill sits above a page's sticky form action bar (`.form-actions--sticky`), rising by its
`--krt-form-actions-height` and the page's end gap (REQ-UI-041), so it never covers a form's save
button, also where the bar rests at the end of the page.
On the starmap the same pill holds back changed map objects for reading, without an open form, so the
map never moves under the reader (REQ-MAP-014).
Bursts are coalesced (a debounce window jittered like the reconnect backoff — `COALESCE_MS +
random()*COALESCE_MS` — so peers that all received the same `changed` frame within microseconds do
not fire their fragment refetches in one synchronized spike, #1125), and a dropped-then-reconnected
socket triggers a one-shot resync of every visible section to recover signals missed while offline.
A change made after the page was read and before its first join triggers the same resync (REQ-FE-015).

**Multi-instance via Redis pub/sub (ADR-0094, ADR-0126).** The `changed` relay fans out across
frontend replicas through the shared Redis channel described in REQ-FE-015 (local-relay first, so a
Redis outage degrades to single-instance behaviour, never worse). Since #1237 the **presence dots
fan out too**, on a second channel and as full per-origin snapshots rather than deltas: a peer's
dots appear immediately on a focus/blur and within one 10 s gossip tick otherwise, and a replica
that goes silent stops contributing dots after 30 s. Losing Redis drops presence back to exactly
the earlier per-instance behaviour — never worse — because the local broadcast still happens first.

**Backpressure & registry consistency (#1109 Wave 6).** Every socket is wrapped in a
`ConcurrentWebSocketSessionDecorator` at registration (send-time + buffer-size bounded, TERMINATE on
overflow), so one slow/dead consumer — a suspended laptop whose TCP window is exhausted — is dropped
rather than blocking the serial broadcast loop on the caller's Tomcat thread (or the single shared
reaper) for up to Tomcat's ~20 s send timeout, which previously stalled every mission's presence /
relay org-wide (#1149). The per-mission session set is mutated atomically under the map entry's bin
lock (`compute` / `computeIfPresent`), so a viewer connecting at the same instant the last viewer
disconnects can no longer be stranded in an orphaned set — silently receiving no further peer edits
with the socket still open (no reconnect), the REQ-FE-010 staleness this rule forbids (#1150). The
notification SSE registry carries the same two fixes (#1157 / #1156, see REQ-NOTIF-010).

**Acceptance**

- [ ] With the same mission open in two sessions, a mutation by user A (participant add, crew move,
  finance entry, manager/owner change, core/schedule/status/party-lead edit, Ablauf-step,
  Ziele-objective or frequency/custom-frequency edit) appears on user B's view within a short delay
  without a manual reload — including the edit mode's (formerly Verwaltung)
  steps/objectives/frequencies editors, not only their Übersicht mirrors.
- [ ] No mission data crosses the socket — a peer viewer's auto-refresh still renders the
  PII-redacted fragment and the member-only finance section stays gated per viewer.
- [ ] An incoming change while user B has a modal open (or is editing the affected section) does not
  destroy their in-progress edit; it is deferred behind the "updates available" pill.
- [x] The page's own re-render of a section takes the held-back change and the pill away, and keeps a
  change that arrived while it ran (`krt-live-sync.test.mjs`, `krt-page-sections.test.mjs`).
- [x] A server echo cannot cancel the local refresh after a money provision or a mission template
  deletion, even when closing the editor returns focus to the list
  (`krt-page-sections.test.mjs`, `mission-templates.test.mjs`).
- [ ] Applying a pushed change does not re-broadcast it (no echo loop), and the originating session
  does not refresh twice.
- [ ] An authenticated user cannot open the presence socket for a mission the backend forbids
  (handshake refused), and a flood of `changed` frames from one session is rate-limited.
- [ ] A flood of presence `focus`/`heartbeat` frames from one session — including frames carrying
  unique or over-length `sectionKey`s — is rate-limited and cannot grow the per-mission presence map
  beyond its distinct-section cap.

Coverage note: `MissionLiveSyncE2eTest` exercises the representative path end-to-end twice — a
participant add propagating to a second viewer in place (no reload), and a Ziele-objective add
reaching a passive viewer's backgrounded editor (pinning a section key beyond the original four
across broadcast → relay whitelist → receiver); the remaining mutation kinds in the first bullet all
route through the same `krtRefreshMissionSection` / `krtNotifyMissionChanged` chokepoint, so they
inherit the same behaviour, and the per-viewer peer-redaction guarantee rests on the existing
authenticated fragment GET (covered by the mission fragment/redaction tests) rather than a dedicated
live-sync case.

**Enforced by:** `LiveSyncWebSocketHandlerTest` (relay to peers, origin exclusion, key
sanitising/dedup, full seam-map whitelist relay for the mission topic, no-op on empty, per-session
`changed` rate limit, per-session presence-frame rate limit + over-length `sectionKey` dropped —
#1245) · `LiveSyncPresenceServiceTest` (distinct-section-per-topic cap) ·
`LiveSyncSubscriptionAuthorizerTest` (mission: allowed on authorized read, refused on 403/404,
fail-open on transient, malformed topic rejected) · `LiveSyncSectionMapParityTest` (seam map ↔
registry whitelist set-equality) · `MissionLiveSyncE2eTest` (two-context live participant-add
propagation + no-reload assertion) · `InventorySharedLagerLiveSyncE2eTest` (two-context shared-Lager
allocation-chip propagation + no-reload assertion, #1307) · **Code:** `LiveSyncWebSocketHandler`
(`allowChangedFrame` /
`allowPresenceFrame` / `MAX_SECTION_KEY_LENGTH`) / `LiveSyncTopicClass` (mission row),
`LiveSyncPresenceService` (`MAX_SECTIONS_PER_TOPIC`),
`mission-presence.js` (adapter: `sendChanged` / `krt:mission-changed` / `krt:mission-resync`),
`krt-live-sync.js` (shared receiver factory), `mission-detail.js` (`krtRefreshMissionSection`
broadcast + receiver config — its container map derived from the `MISSION_SECTIONS` seam map — with
flush-time busy re-check + finance-badge `krt:swapped` listener), `mission/mission-detail.html`
(`overviewSection` fragment), `MissionPageController` (`overview` fragment case) · **ADR:** ADR-0031,
ADR-0069, ADR-0094

### REQ-FE-011 — User-selection fields are searchable comboboxes (username + display name)

As the member base grows, plain `<select>` dropdowns of users become unusable. **Every field that
lets a user pick a registered user/member must be a searchable combobox** rendered by
[`krt-searchable-select.js`](../../frontend/src/main/resources/static/js/kernel/krt-searchable-select.js),
filtering on **both** the user's `username` **and** their display name. The control is opted in with
the `data-krt-combobox` marker; each `<option>` carries the secondary search term in `data-search`
(the `username`) so a label that shows only the display name still matches the login handle, and vice
versa. The enhancer is loaded **globally** from `kernel/fragments/head.html` and auto-initialises every
`select[data-krt-combobox]` on `DOMContentLoaded` **and** on `krt:swapped` (so pickers inside swapped
fragments are upgraded); `window.krtEnhanceComboboxes(root)` upgrades pickers a page builds
dynamically (cloned modal/selector rows). Shared default labels live once in `window.krtComboboxI18n`
(head.html): the top-level default keeps the **user wording** (`userSelect.search.*` — every picker
opting in with a bare `data-krt-combobox` is a locally-populated user/holder picker), plus a
**`kinds` map keyed by the remote-source marker value** that gives each source kind its own
placeholder and no-results wording (`userSelect.search.*` for `remote-users`/`remote-bank-users`,
`materialSelect.search.*` / `locationSelect.search.*` / the item and bank-account strings for the
catalog and account sources) — a material picker must never greet the user with the user-picker
text. Per-control precedence: `data-combobox-*` attribute > `kinds[marker]` > top-level default.
The map is **gate-enforced**: `ComboboxKindsParityTest` asserts set-equality between the markers
registered in the remote-source registry files and the `kinds` keys in head.html, so registering a
source without its wording (or orphaning a `kinds` entry) is a red build. A new or changed
user-selection surface that ships a plain `<select>` or a hand-rolled picker is **incomplete**.

**Server-side search mode for the all-users pickers (#1193, ADR-0085/ADR-0089).** At the 5000-account
target, a picker that preloads the full (or admin-"all-squadrons") roster ships thousands of
`<option>`s. Every such picker now opts into the component's `remoteSource` mode **declaratively by
the marker value**: `data-krt-combobox="remote-users"` searches the squadron/admin-scoped
`/users/search`, and `data-krt-combobox="remote-bank-users"` searches the bank-audience
`/users/search-bank` (ADR-0089 — same query/scope, role gate widened to bank staff; backs the
register-holder / grant-Bank-Employee / approval-limit **and the deposit/withdrawal counterparty**
pickers). The enhancer looks the marker up in
the shared `window.krtComboboxRemoteSources` registry (`krt-user-search.js`), so no per-page JS is
needed; the roster is fetched on demand (debounced, paginated), not preloaded. **Edit-mode seeding**
is preserved: a picker with a current value renders exactly one seeded `<option>` for it (its display
name sourced from the aggregate the page already loads, or a single `/users/{id}` lookup) so the box
shows the name, not a raw id — the no-JS `<select>` fallback still submits it. The **counterparty**
picker is add-only (no edit-mode seed) and keeps its intertwined enable/disable JS — the "kein
Tool-Account" external toggle and the dependent org-unit loader drive the combobox's hidden value
input, and the enable/disable/clear routes through the shared combobox-aware helper so the visible
textbox mirrors the state (bank.js). Pickers bounded to a
**small scoped** set (a single mission's `${participants}`) stay in local-filter mode; the carve-outs
below are unchanged.

The combobox preserves the original control's `name`, `id` and generic `data-*` (incl. `data-role` /
`data-trigger`) onto its hidden input, so existing `getElementById` lookups, form submission and
change-delegation keep working unchanged; code that sets a value **after** enhancement (edit modals)
uses the control's `setValue` API (`getElementById(id).krtCombobox.setValue(v)`) so the visible label
and the submitted value stay in sync.

**The label and the value are one unit — every path must move both.** The control is split across two
elements: the hidden input carries the submitted value, the visible textbox carries `required` (a
`type=hidden` input is barred from constraint validation, so the browser only ever validates the
textbox). Any path that writes one half and not the other produces a control that **looks filled and
submits nothing**, and `required` will not catch it. This is not theoretical: the two abandon paths
(blur without a pick, `Escape` while open) used to restore `input.value = committedLabel` and clear
the custom validity while leaving `hidden.value` — emptied by `reconcile()` on the first
non-matching keystroke, and `focus` does `input.select()` so one keystroke replaces the whole label —
cleared. Both guards were dropped at once, and a bank employee confirming an over-limit withdrawal
submitted an empty `holderId` next to a visibly filled-in holder (the over-limit gate disables submit
until the approval checkbox is ticked, and that forced extra click is the blur). The committed
selection is therefore tracked as a **label / value / item triple**, and both abandon paths go through
the single `restoreCommitted()` helper that restores all three plus the mirrored option metadata, and
re-fires `change` when the value moves — `reconcile()` already fired one when it cleared, so without
the symmetric event dependent loaders keep the cleared state. Guarded by
`ComboboxBlurRestoresValueE2eTest`, which asserts the cleared intermediate state as well so a
regression that stops clearing (re-opening the "submits unresolved free text" hole) cannot pass.

**Carve-outs.** (1) Fields that must also accept a free-text **external** name — the mission
participant-add and party-lead pickers, which record a named person with no account (ADR-0159
decision D4) — keep using the `/users/search`-backed autocomplete, which
already live-searches both username and display name and must keep accepting non-user names; the
strict combobox (which forces a pick from the list) does not fit them. (2) **Holder** pickers (bank
deposit / withdrawal / transfer / booking-confirm) select a bank holder by handle — holders may be
non-users and carry only a handle — so they are searchable comboboxes that filter the **handle** (no
separate username/display-name term). Deviation beyond these carve-outs needs prior approval by
@greluc and a spec amendment first.

**Optional pickers stay clearable — via two paths.** A picker whose backing `<select>` is **not**
`required` and has an empty-value option is optional: a committed value must be resettable back to
none — matching the native `<select>`, where the empty option is re-selectable. **Both** paths back
to empty are required:

- **Delete-to-clear** (always available for an optional picker): emptying the textbox clears the
  hidden value **and** drops the committed label, so blur no longer snaps the box back to the
  just-removed entry. This must work regardless of whether the empty option carries descriptive text
  — it is the path users take when they miss the dropdown row.
- **The "clear" row** (when the empty option carries descriptive text, e.g. the mission unit's
  responsible person "— automatisch: Schiffseigner —"): that text seeds a selectable row at the top
  of the unfiltered list (hidden while a query is typed; value `''`, so committing it clears the
  hidden value, the visible label and any mirrored option metadata) — the discoverable path.

A required picker keeps the blur snap-back so a stray keystroke never loses a mandatory selection,
and renders no clear row. Swallowing the empty option entirely (no clear row **and** blur restoring
the old value on delete) is the "can't remove the responsible person" defect and is incomplete.

**Acceptance**

- [ ] Every field that selects a registered user is a `krt-searchable-select` combobox (carries
  `data-krt-combobox`); typing a **username** finds a user whose display name differs, and typing a
  display name finds them too.
- [ ] The enhancer runs on initial load **and** after `krt:swapped`, so a picker inside a swapped
  fragment or a dynamically-cloned row (mission unit/finance modals, refinery store split rows,
  notification-rule selector rows) is searchable and pre-selects its value correctly.
- [ ] A converted picker submits the same value as the former `<select>` (the hidden input inherits
  `name`); code that pre-selects a value after enhancement shows the matching label, not a blank box.
- [ ] External-capable mission fields still accept a free-text non-user name; holder pickers filter
  by handle.
- [ ] An optional picker (non-required `<select>` with an empty option) can be cleared back to none
  by **both** paths: emptying the textbox (delete-to-clear — the box stays empty, not snapping back to
  the removed entry on blur) and, when the empty option has descriptive text, picking its "clear" row.

**Enforced by:** `AdminPersonalBlueprintsPageControllerMvcTest`
(`view_userPicker_isRemoteSearchCombobox_withoutRosterPreload` — the rendered picker carries the
`data-krt-combobox="remote-users"` marker and ships **no** preloaded option roster — and
`view_userPicker_seedsSelectedMemberInEditMode` — a selected member is seeded by name) ·
`UserAccessControlTest` (`/users/search-bank` allows bank staff, `/users/search` still 403s them) ·
`UserProxyControllerTest` (the `search-bank` + single-user `/users/{id}` proxies) · the
converted-picker flows drive the combobox end-to-end (open → pick → submit) in `BankBookingE2eTest`,
`BankOrgUnitRequestsE2eTest`, `MissionFinanceEntryE2eTest` and `RefineryOrderCreateE2eTest` (via
`E2eSupport.selectComboboxByValue` / `selectComboboxFirstOption`); `MissionUnitResponsibleClearE2eTest`
covers clearing an optional picker back to none via BOTH paths — the clear row
(`E2eSupport.clearCombobox`) and delete-to-clear (emptying the textbox + blur) · **Code:**
`krt-searchable-select.js` (`makeItem` + `data-search` local filter, the marker→`remoteSource`
registry lookup in `autoConfig`, the `optional`/`clearLabel` empty-option detection + selectable clear
row in `renderOptions`, the empty-value clear semantics in `commit` + the delete-to-clear label reset
in `reconcile`, global `enhanceWithin` on
`DOMContentLoaded` + `krt:swapped`, `id`/`data-*` passthrough, `setValue` API,
`window.krtEnhanceComboboxes`), `krt-user-search.js`
(the `remote-users` / `remote-bank-users` `window.krtComboboxRemoteSources` entries),
`kernel/fragments/head.html` (global load + `window.krtComboboxI18n`), `BankMemberSearchController.searchUsersForBank` /
`UserProxyController`, and the converted templates/selects · **ADR:** ADR-0053, ADR-0089

### REQ-FE-012 — A user's own back-to-back writes to one lock scope never self-collide

A version-carrying write that a user can re-fire — before its response returns — against the **same**
optimistic-lock scope (typing a Ziel title then immediately clicking "+" / the Klassifizierung
dropdown / a ▲▼ reorder; toggling two capability flags on one bank-grant row; changing both
association selects of one inventory row; a status change then a variant-counting toggle on one order)
must not 409 the user against **themselves**. The old failure mode: the second interaction's
`change`/`click` handler read the section version from the DOM and shipped it **concurrently** with
the first, still-in-flight write; the first bumped the version server-side, the second arrived stale
and 409'd, and "Aktuelle Werte laden" then reloaded and discarded the just-typed row. This is a
first-party race — distinct from the genuine two-user conflict that REQ-FE-003 / the OPTIMISTIC_LOCK
reload-confirm exist to handle.

`krtFetch` closes it with **per-scope write serialization plus a lazily-resolved version**:

- **`opts.serialize` (a lock-scope key).** Writes that share a key run **strictly one at a time in
  submission order**; the primitive is also exposed as `krtFetch.serialize(key, task)` for raw-`fetch`
  call sites. Distinct keys keep running concurrently, so a Ziele edit still never blocks a concurrent
  Ablauf / core / schedule edit — the REQ-ORG-018 fine-grained-lock invariant is preserved.
- **Lazy `url` / `payload`.** `opts.url` and `opts.payload` may be a value **or** a `() =>` thunk that
  `write` / `submitForm` evaluate at **send** time — after the queue lets the write proceed. A
  version-carrying inline write therefore reads its version from the DOM **when it is actually sent**,
  so a queued write picks up the version the write before it bumped, not the value captured when the
  handler first fired.
- **Awaited `onSuccess`.** `send` awaits a thenable `onSuccess`, so a serialized chain waits for the
  caller's fragment refresh (which rewrites the `data-*-version` holder the next write re-reads)
  before the next queued write starts.

The `krtPageSections` seam defaults `serialize` to the section key, so **every** section write (all of
mission-detail's Ziele / Ablauf / frequency / crew / … writes) is auto-serialized by section without a
per-call-site opt-in. A whole-payload lazy read is required where the payload carries sibling state
the prior write may have changed (the bank-grant toggle re-reads all three flags at send time, else a
serialized second toggle would silently revert the first).

**Acceptance**

- [ ] Typing a Ziel/Ablauf entry and immediately clicking add / a classification dropdown / a reorder
  saves both in order with **no** 409 conflict prompt, and the just-typed entry is never lost.
- [ ] The same holds for the other version-carrying inline editors swept in — the bank-grant flag
  matrix, the inventory job/mission association selects and the note edit, the order status +
  variant-counting toggles, the org-structure parent select, and the mission owning-org-unit
  reassignment (its `krtMissionWrite` payload reads `owningOrgUnitVersion` lazily and its `onSuccess`
  writes the bumped version back to `#owning-org-unit-row` before the serialized chain releases the
  next write, ADR-0078).
- [ ] Two **different** users editing the same entity still get the genuine OPTIMISTIC_LOCK
  reload-confirm (REQ-FE-003) — serialization only orders one client's own writes.
- [ ] Editing two **disjoint** sections/scopes concurrently does not serialize them against each
  other.

**Residual call sites swept in (2026-07).** A round-2 audit found four writers still outside the
contract: (a) the **actual-time** ("Jetzt") stamp and the **party-lead** set/clear baked their
section version into a **static** payload read at handler-fire, so a queued second write shipped the
pre-bump version — both now read the version in a **send-time thunk** (#1143); (b) the mission
**payout-preference** select-change ran with **no** `serialize` key, so two rapid toggles could commit
in reverse order and an older response could win the version fan-out — now serialized on
`section:participant` with a monotonic fan-out guard (#1145); (c) the **operation core-edit** save
snapshotted its version eagerly with no serialize key — now `serialize:'operation:core'` + a thunk
payload (#1117); (d) the mission **core-edit modal** hand-rolled a raw `fetch` (outside `krtFetch`,
unserialized against the actual-time writer that shares `scheduleVersion`) — now routed through
`krtFetch.submitForm` with `serialize:'section:schedule'`, so the FormData (and its version inputs) is
rebuilt at send time and the two never collide (#1118, which also drops the bespoke CSRF/403 loop per
REQ-FE-002).

- [ ] The actual-time "Jetzt" stamps (Beginn then Ende), the party-lead set-then-clear, a rapid
  payout-preference re-toggle, a double-submit of the operation core-edit, and a mission core-edit
  saved while a "Jetzt" stamp is in flight each save without a self-inflicted 409.

**Enforced by:** code review + the per-area double-action e2e assertions (REQ-FE-003) extended to the
type-then-add race · **Code:** `krt-fetch.js` (`runSerialized`, lazy `url`/`payload` in `write` /
`submitForm`, awaited `onSuccess`, the `krtPageSections` `serialize` default, exposed `krtFetch.serialize`),
`mission-detail.js` (`objectivesVersion` / `stepsVersion` lazy readers, actual-time / party-lead
thunks, payout-preference `section:participant`, core-edit `submitForm` on `section:schedule`),
`operation-detail.js` (`operation:core` serialize + thunk), `bank.js`, `inventory-common.js`
(the `inv-assoc:{id}` allocation serialize both Lager pages share), `inventory-note-modal.js`, `orders-detail.js` (`krtOrderWrite` serialize default
+ `_orderVersion`), `admin-org-structure.js`, `leitung.js` · **ADR:** ADR-0071 · **Issues:** #1143,
#1145, #1117, #1118

### REQ-FE-013 — `krtFetch.swap` lands responses in issue order, not completion order

Several independent triggers overlap fragment swaps on **one** container: the local write's
`onSuccess` refresh, a peer's coalesced live-sync refresh (REQ-FE-010), the reconnect resync burst, a
debounced list filter, and a create/delete-driven reload. Under the load-induced latency variance that
caused the 2026-07 outage (150 ms vs multi-second), an **older** GET can resolve **last** and overwrite
a newer render with a staler DB snapshot — regressing the rows' `data-version` attributes (re-arming
the "stale version → 409 on next click" landmine of REQ-FE-003) and, with `history:true`, leaving the
address bar on whichever response landed last. `runSerialized` (REQ-FE-012) orders **writes**, never
these read-side swaps.

`swap` therefore carries a **per-container monotonic sequence guard**: each call claims the next
sequence number for its container (`container._krtSwapSeq`); when its response resolves it touches the
DOM (`innerHTML`), the `history.replaceState`, the `krt:swapped` dispatch and the loading indicator
**only if it is still the latest** swap for that container. A superseded response is dropped whole. The
previous in-flight request is `AbortController`-aborted so a slow older read stops wasting a backend
round-trip. Living in `krt-fetch.js`, the guard covers **every** consumer (missions, operations, and
any future stack) with no call-site change.

**Acceptance**

- [ ] Two swaps issued for one container with the **first** response delayed leave the container — and,
  for a `history:true` swap, the address bar — reflecting the **second** (last-issued) request.
- [ ] A superseded swap performs no `innerHTML` write, no `history.replaceState`, no `krt:swapped`
  dispatch, and does not hide the indicator out from under the newer in-flight swap.
- [ ] Disjoint containers are unaffected (the guard is per-container).

**Enforced by:** code review + e2e (a peer edit landing during a slow local refresh does not regress
the board) · **Code:** `krt-fetch.js` (`swap` sequence guard + `AbortController`) · **Issue:** #1151

### REQ-FE-038 — A fragment swap never removes a control under a press

A browser dispatches `click` only when the pointer is pressed and released on the same element, so a
swap that replaces the markup between `pointerdown` and `pointerup` makes the press do nothing.
Swaps land without the user's involvement — the page's own refresh after a write, a peer's change
(REQ-FE-010, REQ-FE-015), the reconnect resync, and the writer's own echo, which the backend's
`publishAfterCommit` sends to every socket of the room. `krtFetch.swap` therefore **holds its DOM
write while a press of the primary pointer's main button that began inside the container is in
progress**, and writes once the press has ended:

- the press starts on `pointerdown` and ends on `pointerup`, `pointercancel` or `blur` of the
  window, and a press on a native `<select>` also on that select's `change`, because its dropdown can
  consume the `pointerup`;
- a press whose release the page never hears of ends on `dragend`, or once the mouse that began it
  moves over the page without a button down. A touch, a pen or a move of another pointer ends nothing
  this way, nor does a move while the dropdown of a pressed `<select>` is open. When the same mouse moves
  with the main button down before that press settled, the press goes on;
- an ended press settles in the macrotask after its `click`, so the pressed control's click
  handlers run against the markup the user pressed; a press without a `click` settles a short
  grace period after its `pointerup`;
- after the hold the REQ-FE-013 sequence guard is checked again — a newer swap still wins and the
  held one is dropped whole; otherwise the write, the `krt:swapped` dispatch, the `history` update
  and the scroll restore happen as for any swap, and the returned promise resolves `true`;
- a press outside the container holds nothing.

**Text an input method composes inside the container holds the write in the same way**, from
`compositionstart` until the macrotask after `compositionend` or after the field lost the focus, and no
longer than the field is on the page: replacing the field would break the composition off.

`krtFetch.place(container, html)` writes markup a page already holds, such as the answer to a write,
under the same hold. Both raise `krt:swapping` on the document right before the write and `krt:swapped`
after it, so a page can carry the focus and the caret over.

The starmap writes its parts itself and holds them in the same way (`updateRegion`). It ends the hold
with the `click`, so what the click handlers draw shows at once.

**Acceptance**

- [ ] A press on a control inside a container, held while a swap of that container receives its
  fragment, still fires its `click` on release (an order's money dialog opens), and the container is
  re-rendered right after.
- [ ] A choice in a pressed native `<select>` ends the press without a `pointerup`; a `change` of
  another control does not.
- [x] A press on a link that is dragged away ends with the drag, and a press released outside the window
  ends when the mouse comes back; moves with the button down end nothing.
- [x] A held mouse that briefly reports no button goes on with its press; an end that `pointerup`,
  `pointercancel`, `dragend` or `blur` told is never taken back.
- [ ] A press outside the container does not hold its swap.
- [ ] A swap superseded during the hold performs no write and no `krt:swapped` dispatch.
- [x] A swap that arrives while an input method composes inside the container writes after the text is
  confirmed; a composition elsewhere holds nothing.
- [x] A composition whose field lost the focus or was removed holds nothing, also without a
  `compositionend`.

**Enforced by:** `:frontend:testKrtFetchSwapPressJs` (`scripts/krt-fetch-swap-press.test.mjs`) ·
`FragmentSwapPressE2eTest` · `scripts/ship-loadout-hands.test.mjs` (a composed note) ·
`scripts/starmap-region.test.mjs` (the parts of the starmap) ·
**Code:** `krt-fetch.js` (`swap`, `place`), `krt-press.js` (`pressSettled`, `awaitsInput`),
`starmap-region.js` (`updateRegion`) ·
**ADR:** ADR-0405

### REQ-FE-039 — A fragment swap keeps the scroll position it finds at its write

A swap with `preserveScroll` (every `krtPageSections` refresh) restores the window's scroll
position after it replaces the container's markup, so the replacement does not move the page. The
position it restores is the one **the write finds**, read right before the markup is replaced — not
the one when the fetch started. A user scrolls while fragments load: right after a write, its own
refresh and, 400–800 ms later, its echo (REQ-FE-038) are in flight, and a peer's change can start a
refresh at any time. A position taken at the start would pull the page back to where it was when
the fetch began; on a long page that moves every control away from the pointer, and a press that
straddles the write releases on another element, so its `click` is lost — the hold of REQ-FE-038
covers only a press inside the swapped container.

**Acceptance**

- [ ] A scroll made while a swap's fragment loads is still in place after the write.
- [ ] A swap held by a press restores the position found when the hold ends, not the one at its
  start.
- [ ] A press on a control above a section, held across that section's swap after a scroll made
  while its fragment loaded, still fires its `click` on release (an order's commitment dialog
  opens).

**Enforced by:** `:frontend:testKrtFetchSwapPressJs` (`scripts/krt-fetch-swap-press.test.mjs`) ·
`FragmentSwapPressE2eTest` · **Code:** `krt-fetch.js` (`swap`, `writeFragment`)

### REQ-FE-014 — The mission edit modal saves only the sections the user changed

The mission edit form fans out to up to three section PATCHes (`schedule` → `core` → `flags`), each
carrying its own optimistic-lock counter. Sending **all three** on every save — regardless of which
fields changed — makes any concurrent schedule-section write by a peer 409 an unrelated edit: the
"Jetzt" actual-time stamp and a `PLANNED → ACTIVE` auto-transition both bump `scheduleVersion`, so a
name-only edit aborts at the (first-run) schedule PATCH before the core PATCH the user actually cares
about is attempted. It also silently re-writes untouched schedule/flags values — e.g. erasing an
auto-stamped `actualStartTime` on a later core-only save.

The save is therefore **dirty-section-aware**: the edit JS snapshots each header section's fields at
load and, at submit, sets the hidden `dirtyCore` / `dirtySchedule` / `dirtyFlags` inputs to whether the
section actually changed; `applyMissionUpdate` **skips the PATCH for any section flagged `false`**. A
`null` flag (the no-JavaScript classic fallback, or an older cached page) means "save this section", so
the classic path still saves everything. The `schedule → core` ordering is kept for saves that touch
both.

**Acceptance**

- [ ] A name-only edit issues **only** the core PATCH; a peer's concurrent `scheduleVersion` bump does
  not 409 it.
- [ ] The no-JavaScript classic `POST /missions/{id}` still saves every section (all flags default
  `true` / absent).
- [ ] A core-only save that triggers `PLANNED → ACTIVE` does not erase the server-auto-stamped
  `actualStartTime` (its schedule PATCH is skipped).

**Enforced by:** `MissionCoreEditAjaxControllerTest` (dirty-flag-gated PATCH fan-out) + e2e · **Code:**
`MissionForm` (`dirtyCore` / `dirtySchedule` / `dirtyFlags`), `MissionWriteController`
(`applyMissionUpdate`), `mission/mission-detail.html` (hidden dirty inputs), `mission-detail.js` (section
snapshot + `markDirtySections`) · **Issue:** #1136

### REQ-FE-015 — Tool-wide live peer sync over topic rooms on one multiplexed WebSocket

REQ-FE-010's contract — a peer's change appears on every other viewer's screen without a manual
reload, with only opaque section keys on the wire — applies **tool-wide**, to every surface where
several users can see the same state. The transport is **one WebSocket per tab** (`/ws/sync`,
`krt-live-sync.js`) carrying `subscribe` / `changed` / presence frames that name a **topic**;
per-page sockets are forbidden for new surfaces (a second bespoke sync stack is the defect class
this requirement exists to prevent, #1102). A `subscribe` frame may carry `fallbackFirst: true`:
for a class authorized by two reads, the relay then runs the fallback read first, for the subscribe
and every re-authorization of that room, because the page performs that read itself; the verdict
is the same either way. Several listeners of one page may subscribe to the same room: they share its
one subscription, each hears every signal, and the room is left with the last of them. Covered topics and their section whitelists:

|          Topic           |                                                           Sections                                                            | Presence dots |                                        Subscribe authorization                                        |
|--------------------------|-------------------------------------------------------------------------------------------------------------------------------|---------------|-------------------------------------------------------------------------------------------------------|
| `mission:{id}`           | crew, finance, mgmt, overview, steps, objectives, frequencies, organisation, routes (the mission's trade routes), flight (its mission flights, REQ-TRADE-185) | yes           | `GET /api/v1/missions/{id}`                                                                           |
| `operation:{id}`         | overview, missions, payout, finance                                                                                           | no            | `GET /api/v1/operations/{id}`                                                                         |
| `order:{id}`             | header, actions, dialogs, kpi, materials, aggregated, items, item-stock, handovers, item-handovers, item-handover-lines, blueprint-owners, assignees, participations, money | no            | `GET /api/v1/orders/{id}` (a requesting-owner is admitted; their re-fetches stay redacted)            |
| `orders` (global queue)  | queue, demand (the cross-order material demand, REQ-ORDERS-034)                                                               | no            | capabilities `canViewOrderWorkspace` (requesters are refused)                                         |
| `refinery-order:{id}`    | order, store, deleted (server-only: the relay drops it from a browser's frame)                                                | no            | `GET /api/v1/refinery-orders/{id}`                                                                    |
| `bank:{accountId}`       | account, bookings, chart                                                                                                      | no            | the page's own read first — the staff account page asks for the staff read (`fallbackFirst`), the org-unit page gets the org-unit read — then the other; refused only when both explicitly deny |
| `bank` (staff-global)    | grid, requestQueue, manage, grants                                                                                            | no            | `ROLE_BANK_EMPLOYEE` or `ROLE_BANK_MANAGEMENT` (local check)                                          |
| `orgunit-bank` (global)  | orgUnitBank, orgUnitBankSettings                                                                                              | no            | member-or-above (the `/org-unit-bank` page gate, local check)                                         |
| `materialboard` (global) | board, requests                                                                                                               | no            | authenticated                                                                                         |
| `inventory` (global)     | stock, stock-levels (the minimum stock levels, REQ-INV-068)                                                                   | no            | authenticated (every viewer re-fetches its own owner/org-unit-scoped view)                            |
| `missions` (global list) | list                                                                                                                          | no            | authenticated (the `/missions` list gate; each viewer re-pulls its own scoped, peer-redacted page)    |
| `refinery` (global)      | queue                                                                                                                         | no            | authenticated (the `/refinery-orders` list gate; the `onlyMine` filter is applied per viewer)         |
| `members` (global)       | roster                                                                                                                        | no            | `ROLE_ADMIN` (local check — the `/members` class-level page gate)                                     |
| `member:{userId}`        | roles (the role tab of `/members/{id}/edit`, REQ-SEC-088)                                                                     | no            | `ROLE_ADMIN` (local check, no probe; the member is admitted only as an admin)                         |
| `exchange-clients` (global) | registry, undoRuns (the admin bulk undo runs, REQ-XCH-034)                                                                    | no            | `ROLE_ADMIN` (local check — the `/admin/exchange-clients` class-level page gate)                      |
| `admin-dashboard` (global) | deletion-requests, discord-registrations, terms, sync-status (the admin dashboard widgets, REQ-UI-034, ADR-0328; the sync reports page and the data jobs of `/admin/trade-routes` follow sync-status, the Discord registration queue discord-registrations, REQ-SEC-090) | no            | `ROLE_ADMIN` (local check; the backend publishes it after the commit)                                 |
| `org-structure` (global) | units, forms | no | authenticated (the admin sections stay protected per fragment) |
| `hangar:{userId}`        | ships                                                                                                                         | no            | the member whose id it is, or `ROLE_ADMIN` for the admin member hangar (local check against the socket's subject and authorities, fails closed) |
| `hangar-unit:{orgUnitId}` | ships (the unit tab with a pinned unit, ADR-0260)                                                                            | no            | `GET /api/v1/hangar/units/{id}/overview-access` (the unit-overview scope, REQ-HANGAR-003)             |
| `mission-templates:{orgUnitId}` | list (REQ-MISSION-035) | no | `GET /api/v1/mission-templates?owningOrgUnitId={orgUnitId}` (same gate as the template list) |
| `hangar-units` (global)  | ships (the unit tab across every unit the viewer sees, ADR-0260)                                                              | no            | authenticated (each viewer re-pulls its own scoped overview)                                          |
| `blueprints:{userId}`    | list                                                                                                                          | no            | the member whose id it is, and nobody else (local check against the socket's subject, fails closed)   |
| `catalogue` (global) | catalogue, loaners (the column „Loaner" of `/ship-data`, REQ-ADMIN-001), starmap (changed map objects, REQ-MAP-014) | no | `ROLE_ADMIN`, `ROLE_LOGISTICIAN` or `ROLE_KRT_MEMBER` (local check, matching the member catalogue reads; the backend publishes it after a committed source sync, a changed P4K APPLY or review resolution, and a ship-type or manufacturer visibility change on `/ship-data`, REQ-DATA-007; it names `starmap` beside `catalogue` after a UEX sync and a P4K write, and alone after an admin's visibility, place-link or storage-place change, REQ-MAP-014) |
| `catalogue-admin` (global) | blueprint-aliases (personal import proposals and review decisions, REQ-INV-014), starmap, shops (the admin starmap and shops pages, REQ-P4K-035, REQ-P4K-038, REQ-P4K-043), factions (the admin factions page, REQ-P4K-110), items (the admin items page, REQ-P4K-048), runs, review (the P4K import page's run history with its import-due banner and its review cases, REQ-P4K-014, REQ-P4K-016), scmdb (the P4K corrections page's scmdb panel, REQ-P4K-099), corrections (the P4K corrections page's list, REQ-P4K-108), loaner-revisions, loaner-texts, loaner-pairs (the tabs „Revisionen", „Texte" and „Paare" of the page „Loaner-Matrix", REQ-HANGAR-026, REQ-HANGAR-029, REQ-HANGAR-040) | no | `ROLE_ADMIN` or `CATALOGUE_CORRECT` (local check, REQ-SEC-095; the backend publishes it after an admin's link (starmap, shop or faction), visibility, obtainability or storage-place change, after a review resolution, after an APPLY, corrections after a curator's correction write or a review case that lifts or keeps one, with scmdb and corrections after an scmdb read, disable or enable, and with all three loaner sections after a read of the RSI loaner article, a text mapping, a pair override, a change of the revision in force, a ship-type merge, and a concept-ship override or P4K write that changed what the tabs show, REQ-HANGAR-040) |
| `patch-change` (global) | history (the admin patch-change page's history and its form's previous values, REQ-PATCH-008, and the member's admin tab „Home Location", REQ-PATCH-022) | no | `ROLE_ADMIN` (local check; the backend publishes it after a trigger or a label correction, REQ-PATCH-008, and after a relocation or an early end of the home-location phase, REQ-PATCH-029) |
| `traderoutes:{userId}` | jobs, saved, shares, overheads, reports, flight, flight-history (the member's own state in the route tool, REQ-TRADE-183) | no | the member whose id it is (local subject check, no backend call) |
| `traderoutes-unit:{orgUnitId}` | list (an org unit's route list, REQ-TRADE-184) | no | `GET /api/v1/trade-routes/unit?orgUnitId={id}` |
| `traderoutes-units` (global) | list (the unit route lists of a member who reads every unit, REQ-TRADE-184) | no | `GET /api/v1/trade-routes/unit/reach` answering `everyUnit: true` |
| `traderoutes-data` (global) | data (a new version of the prices, the geometry or the rating aggregates, REQ-TRADE-186) | no | `ROLE_KRT_MEMBER` or `ROLE_ADMIN` (local check; only the backend publishes it, while the route tool is on) |
| `traderoutes-admin` (global) | switch (the switch of the route tool on `/admin/trade-routes`, REQ-TRADE-167) | no | `ROLE_ADMIN` (local check; only the backend publishes it, after the commit of a flip, whatever the switch) |
| `supply-needs` (global) | needs, mine, stats (`/supply/needs`, `/supply/donations/mine` and `/supply/stats`, REQ-SUP-018) | no | authenticated (each viewer re-pulls its own view through the backend's gates) |
| `supply-donations:{orgUnitId}` | donations (`/supply/donations/incoming` of one receiving unit, REQ-SUP-018) | no | `GET /api/v1/supply/donations?orgUnitId={orgUnitId}&size=1` (the unit's donation list, which only its managers and the governing leadership read) |
| `purchasing-deals` (global) | deals (`/purchasing/deals`, the deal page, `/purchasing/partners` and `/purchasing/delegates`, REQ-PUR-027) | no | authenticated (each viewer re-pulls its own view through the backend's gates) |

Mission template lifecycle changes publish the `list` invalidation after commit. The editor stays
outside the refreshed section so a peer change preserves its draft and revision (REQ-MISSION-035).

Catalogue reconciliation is a backend writer into the existing `order:{id}` room. After committed
item-reference replacements, `JobOrderItemReassignment` publishes `items`, `item-stock`,
`item-handovers`, `item-handover-lines` and `blueprint-owners` for each affected order. Existing
receivers fetch current rows and their optimistic-lock versions; ordinary browser mutations use
the same room. This shared publication ownership does not widen subscribe authorization. The
`catalogue` room refreshes source facts and recipes after committed source writes; its consumers
evict synced frontend reference caches before notifying browser receivers (ADR-0349). An admin's
ship-type or manufacturer visibility change on `/ship-data` announces it after the commit too
(`CatalogueLiveSync`), so the hangar, mission and template pickers on every frontend instance offer
the new set at once and the open hangar pages re-pull.

A ship leaving its mission units makes the backend a writer into `mission:{id}` too: after the
commit `MissionUnitShipRelease` publishes `crew` for every mission whose unit lost the ship — a
deleted ship, an erased account, a type that became a concept ship (REQ-HANGAR-006) — so an open
crew board drops the ship without a reload. A patch change's stock wipe publishes inance for every
mission whose earmarked Lager rows it removed (MissionEarmarkLossRefresh, REQ-PATCH-013), so the
mission's stock list drops them. No browser made either change, so no page sends it; the room's
subscribe authorization stays the frontend's.

The loadouts of hangar ships have the rooms `loadouts:{userId}`, `mission-loadouts:{missionId}`,
`loadout-share:{id}` and `loadout-admin`, and the section `loadouts` in `hangar:{userId}`. The backend
writes into them (REQ-LOADOUT-048).

The two personal rooms carry a member's own pages, `/hangar` and „Meine Blueprints": the page
names its room from the model (`hangarLiveSyncTopic`, `blueprintsLiveSyncTopic`), sends `changed` on
its own writes so the member's other tabs follow, and re-pulls its fragment when the backend reports
that a connected application wrote there (REQ-XCH-013). No probe is asked — the id must be the
socket's own subject, captured at the handshake. `hangar:{userId}` also admits an admin: the admin
member hangar (`/admin/members/{id}/hangar`, REQ-HANGAR-011) subscribes to the member's room, sends
`changed` after each of its writes and re-pulls its list on the member's own change. The backend's
app bridge keeps the room self-only (ADR-0260).

The two unit hangar rooms carry the org-unit tab (`/hangar/squadron`, `unitLiveSyncTopic`): with a
pinned unit it listens to `hangar-unit:{orgUnitId}`, without one to the single `hangar-units` room,
so the all-units view opens one subscription however many units it spans. Neither page sends on
them: the backend announces every committed ship change after the commit, to the room of each unit
the change touched (both units for a move) and once to `hangar-units` (ADR-0260). A ship type's
concept mark set or lifted by a catalogue trigger announces the same way, to each unit holding a
ship of the type, since it moves those ships into or out of the box „Nicht flugbereit"
(REQ-HANGAR-013).

The `inventory` room is the squadron Lager (#1307/#1309): a single opaque `stock` section stands for
"the inventory changed". **All** inventory views subscribe and re-pull their own fragment on a peer's
write — the shared `/inventory/all` and personal `/inventory/my` grouped tables in **both their
Material and Items views** (REQ-INV-030: `filterInventory` / `filterMyInventory` rebuild the fragment
URL from the page's own filter state *including the `view=` parameter*, so a peer's change re-renders
whichever view is active; the lazily-loaded stack entries ride along, so a collapsed stack — material
or game-item — re-fetches its chips on the next expand), the aggregated `/inventory` overview (both
catalogs) and the per-catalog `/inventory/material/{id}` and `/inventory/game-item/{gameItemId}`
drilldowns (each `krtFetch.swap` its `?fragment=results` container). No new section keys were added
for the item views — the single `stock` seam covers both catalogs, so the three mirror points stay
untouched. Every inventory write (allocation add/change/remove, book-out, transfer, personal-rebook,
bulk-checkout, delete-all, note) broadcasts it, from whichever page made it. Because it is a global
room but each viewer's fragment is owner- and org-unit-scoped, a cross-scope peer refresh (another
squadron, or a personal-only change seen by a shared view) is a harmless no-op. The same inventory
writes also cross-publish to the `order:{id}` room — `materials`/`aggregated` (the order material
collection tracks the earmark roll-up) plus `item-stock` (the order-detail Item-Bestand panel,
REQ-ORDERS-028, refreshed when a Lager-side write (un)earmarks an item row; a page that does not
render a section's container skips it silently) — and to the `materialboard` room (a stock-reducing
write clamps an offer server-side), so those surfaces reflect inventory changes live too. The
affected order ids are read off the entry's leaf
chips before the write; the sole exception is the admin `DELETE /inventory/all` full wipe, which
cannot enumerate them client-side — its board and inventory rooms are still poked, but an open order
collection self-heals on the next interaction (an accepted limitation for that rare nuke). A further
cross-publisher is the production-booking modal on the order detail page: since Herstellung books
the produced item stock in (REQ-INV-032, the book-in section), its success handler additionally
pokes `inventory`/`stock` — the existing seam, so Lager viewers see the fresh stock live with no
seam-map change — and refreshes + broadcasts the order room's own `item-stock` section, because the
book-in auto-earmark changes the Item-Bestand panel (REQ-ORDERS-028); the panel's delivered toggle
likewise broadcasts `item-stock` on success.

Writes a page does not broadcast itself publish from the frontend's server after they succeeded
(`LiveSyncLocalBus.publishStockChanged`): book-in, the handovers of a job order, a purchase delivery,
a recorded or received donation, and storing a refinery order. A write without a page, such as the
erasure or merge of an account, or a first org unit joined or last one left that moves the member's
shared stock, publishes from the backend after its commit (`LagerLiveSync`,
`RefineryQueueLiveSync`).

The four **Phase-3 rooms** (#1235) close ADR-0094's tracked coverage gap; all four are global rooms
whose receivers re-fetch the viewer's *own* filter and page:

- **`missions`** — the `/missions` list. One opaque `list` key: a mission create, core edit
  (name / status / planned start) or delete re-renders every open list. Participants, units, crew and
  the party lead do **not** publish here — they do not surface on the list and ride the per-mission
  `mission:{id}` room. Distinct class from `mission:{id}` despite the shared wire stem; the
  `order`/`orders` disambiguation rule applies unchanged.
- **`refinery`** — the `/refinery-orders` list. One opaque `queue` key covering create, edit, store
  ("Einlagern") and cancel. Storing additionally cross-publishes `inventory`/`stock`, because the
  refined output is written into the shared Lager and an open Lager would otherwise sit stale.
  The refinery *detail* page (`/refinery-orders/{id}`) was the gap this rollout left open — a
  classic navigate-away surface with no `?fragment=` seam, so it published but could not receive.
  **#1238 closed it**, by converting the page to the fragment-swap standard first and then giving it
  the scoped `refinery-order:{id}` room described below.
- **`members`** — the `/members` Mitgliederverwaltung roster, the surface #1235 calls *Rollen*. One
  opaque `roster` key covering a member edit (rank, display name, Staffel membership and its
  LOGISTICIAN / MISSION_MANAGER flags), a delete and the manual Keycloak sync. It is the only
  Phase-3 room with a role gate, matching the page's own ADMIN restriction.
- **`member:{userId}`** — the role tab of one member's page (`/members/{id}/edit`). Its `roles`
  section re-renders the toggles and the role-set counter through `?fragment=memberRoles`. Each
  toggle writes in place and then sends `changed`, so another admin's open tab shows the new role set
  and echoes the new counter instead of answering `409`. A role change reaches the other surface
  that shows roles in both directions: the role tab also pokes `bank` / `grants`, `manage` (the
  *Bank-Mitarbeiter* list, the „Rolle fehlt" chips and the holder registry), and the Bank Employee
  forms of `/bank/grants` poke `member:@user` / `roles`, resolved from the member the form names.
- **`exchange-clients`** — the admin page *Verbundene Anwendungen* (`/admin/exchange-clients`):
  `registry` is the global switch and the client table, `undoRuns` the admin bulk undo runs
  (REQ-XCH-034). Every write of the page broadcasts from the client — a registration, edit,
  suspension, activation or switch flip pokes `registry`, a bulk undo start pokes both, since it
  suspends the client. A run's progress and end happen in the backend, not in a page, so they cannot
  be published by a client, and this room, like `members` and `org-structure`, is web-only and out of
  the backend's registry: every viewer whose run list shows a running run — its own start, a peer's
  start arriving through the room, or a page opened while one runs — re-reads the list every 3 s
  until no run is running. Role-gated like `members`.
- **`org-structure`** — the admin Organisationsstruktur editor (`units` = the unit + parent-edge
  table, `forms` = its create forms, whose Bereich/OL pickers go stale when a peer adds one).
  Subscribe is authenticated-only; the admin-only fragments stay protected per fragment, and the
  editor's seam map equals the registry whitelist (`LiveSyncSectionMapParityTest`).

The **publish side differs per room** and follows one rule: publish from the client when the acting
page stays open, server-side when it does not. `org-structure` broadcasts from the client
(`admin-org-structure.js` — the editor is XHR-only and stays put, so the origin session is excluded
and the actor does not re-fetch its own change). `missions`, `refinery` and
`members` publish **server-side** through `LiveSyncLocalBus`: every one of their mutations navigates
away (a redirect, or an AJAX `targetUrl` the page immediately follows) or happens on a different page
than the list it invalidates (`/members/{id}/edit`), so a client broadcast would race the socket
teardown — and the server call site covers the no-JS form-POST fallback with the same line. A publish
sits only on the success path: a refused backend write must not make peers re-fetch a change that
never happened.

Rolling `org-structure` onto the admin editor also retired that page's `window.location.reload()`
(REQ-FE-001): it now re-renders through `?fragment=units` / `?fragment=forms`. Both create forms and
every parent select live inside those swapped fragments, so their handlers moved to `document`
delegation — a direct `addEventListener` would be lost on the first swap, the silent breakage the
reload previously hid. The `forms` receiver carries an extra busy test: the generic guard only holds
back a *focused* container, but an admin can type a name, tab away and still have unsaved input, so
any non-empty create input defers the section behind the "updates available" pill instead.

The `refinery-order:{id}` room (#1238) is the Phase-3 follow-up that closes the refinery detail gap
above, and it only works because the page was converted to REQ-FE-001 first. Two sections: `order`
(the edit form, the goods editor and the status-gated action row) and `store` (the Einlagern
dialog's rows, which are **derived from the order's output goods** and therefore change whenever the
goods do — which is why the dialog's source data is a section of its own rather than part of the main
seam). Save and store re-render both in place and broadcast them; **cancel is a REQ-FE-006
navigate-after-AJAX** — a canceled order drops out of the list's default OPEN+IN_PROGRESS working
set, so the acting client broadcasts and then leaves, while peers still holding the detail page
refresh into the canceled state. The receiver adds a page-specific `busyTest` for the Einlagern
dialog: it is an older `.modal`, which the default busy test (`.krt-modal-overlay` only) does not
recognise, so without it a peer's save would yank a half-filled store form out from under the user.

The wire prefix is `refinery-order` and the `topic_class` metric label `refinery_order`, keeping both
distinct from the global `refinery` / `refinery_queue` queue room — the same separation
`order`/`orders` and `mission`/`missions` carry. (`LiveSyncTopic.parse` could disambiguate a shared
`refinery` prefix by its id segment, as `bank` does; distinct metric labels are the part that
actually matters, so that the two never read as one duplicate series on the ops dashboard.) The
queue-side effects of a detail-page write need no client code: every refinery mutation, including the
AJAX twins this page calls, already pokes `refinery`/`queue` — and `inventory`/`stock` on a store —
**server-side** from `RefineryOrderWriteController`. The one thing the server cannot know is which
job orders the store dialog's rows earmarked to, so that single cross-publish stays client-side:
`order:{id}` `materials`/`aggregated` per picked job order, read off the row pickers *before* the
submit (the dialog is re-rendered on success). It carries no seam map of its own, so
`LiveSyncSectionMapParityTest` pins its keys against the `order` room's whitelist directly.

The standalone order **material-collection** page (`/orders/{id}/material-collection`) joins the same
`order:{id}` room in its own right (#1309): its per-row delivered toggle and owner/location moves
broadcast `order:{id}` `materials`/`aggregated`, and it re-fetches its `?fragment=results` collection
table fragment in place on any peer change (its three row controls delegate on `document` so they
survive the swap; the owner combobox is re-enhanced on `krt:swapped`). It renders a **subset** of the
ORDER sections (reusing the existing `materials` key), so — unlike `orders-detail.js`, whose seam map
must match the full ORDER whitelist — its `MATERIAL_COLLECTION_SECTIONS` is parity-checked as a
**subset** of `LiveSyncTopicClass.ORDER` (a stray/typo key still fails the build).

The server-side **topic-class registry** (the `LiveSyncTopicClass` enum) is the single source of
truth for this table. The REQ-FE-010 **three-mirror-points rule applies per topic**: the acting page's seam map,
the registry whitelist and the receiving page's apply map must change together in the same PR, and
`LiveSyncSectionMapParityTest` enforces seam-map ↔ registry set-equality at build time, so a key
added on one side without the other **fails the build** instead of silently stranding peers stale.
Receivers derive their container maps from the same seam-map object the write side uses; a section
key whose container does not exist on the receiving page (peer redaction, requester view, MATERIAL
vs ITEM orders, staff vs org-unit bank pages) is silently skipped — that asymmetry is the
authorization model, not an error.

A topic's sections are not always broadcast from a single page. The `operation:{id}` room is the
canonical cross-surface case: `overview`/`payout` are broadcast from the operation detail page
itself, while `missions` (the embedded child-missions table) and `finance` (the roll-up) are
**cross-published from the mission detail page** — a child mission's core/finance edit maps mission
`overview → missions` / `finance → finance` onto its parent `operation:{id}` (publishing needs no
subscription), so an operation viewer refreshes those two sections in place without a reload (#1241).
The backend publishes `missions` as well when the trade routes of a child mission change
(REQ-TRADE-185).
The mission page reads its parent operation id from `window.missionOperationId`; a mission with no
operation forwards nothing. The operation page adds `overview` to every section it re-renders for a
peer, and its own paid-out toggle refreshes `overview` too, because the head, the KPI bar and the
payout card read their values from the overview fragment (`#operation-head-meta`, 2026-10-03).

**Authorization is asymmetric by design (ADR-0094).** *Subscribing* to a topic requires the same
authenticated read the page itself performs (table above), checked asynchronously off the WS
container thread; an explicit 403/404 denies. **Every other outcome fails closed** (since
2026-10-01, ADR-0094 amendment): a `401`, a `5xx`, a probe timeout or transport error, a missing or
already-expired captured token, missing captured authorities for a role-gated room and a saturated
authorizer executor all answer `denied` with reason `indeterminate`. The client re-subscribes such a
topic itself, at most 5 times with a jittered exponential delay (1 s plus up to 1 s, doubling to 30 s),
restoring the budget on a successful subscribe or a new socket (`krt-live-sync.test.mjs`); a probe
`401` on a live socket additionally closes it with `4401` so the reconnect brings a fresh handshake.
This holds for every resource probe (`mission`, `operation`, `order`, `refinery-order`, `bank:{id}`),
the `orders` capability probe (which also denies on 403/404) and the locally role-gated rooms. The
**only** rooms admitted without a verdict are those authorized by the socket's authentication alone
(`materialboard`, `inventory`, `missions`, `refinery`, `org-structure`): no data rides the socket and
every fragment re-fetch re-authorizes per viewer, so their verdict is `ALLOW` by definition
(`LiveSyncTopicClass#needsCheck`). The probes carry the bearer captured at the handshake, and the
handshake obtains it through the single-flight authorized-client manager (REQ-SEC-012), which
**refreshes a lapsed access token** first and records its expiry (an already-expired token is not
captured). **The caller's authorities and own id are captured only together with a live token that
carries an expiry**: a handshake that obtained none — a lost token, a failed refresh, a token without
`exp` — captures neither, so its socket joins authentication-only rooms alone and every checked room
it asks for is denied. Every socket that holds a checked room is therefore bound to a token expiry. A
`subscribe` to a topic the socket has not subscribed to yet, on a socket whose captured
token has lapsed (5 s skew), closes the socket with code `4401` before any probe; the client
reconnects, the new handshake refreshes token, pin and authorities, and the topics are
re-subscribed.
*Publishing* a `changed` frame requires only an authenticated socket, a known topic, the topic
class's section whitelist and the per-session token bucket — **no subscription**: a requester
creating an order must be able to signal the staff queue it may not read, and an org-unit owner
approval must reach the bank-staff rooms. Mutations that can happen with no authenticated socket at
all publish **server-side** through the same local bus the relay uses, because a socket is not
implied by a session (a form submit from a page whose socket dropped is the ordinary case). The
job-order create publishes from the backend after its commit instead, because the web and an
exchange client create through the same command (REQ-ORDERS-056). The worst a malicious authenticated client can achieve is bounded re-fetch
amplification: whitelisted keys only, bucket-capped frames, and every receiver clamps via its
coalesce window regardless of publish rate. The `K sockets × rate × viewers` amplification lever is
bounded on all three multipliers (F2 / #1243): a **per-user socket cap** (20 concurrent `/ws/sync`
sockets — one per tab, far above real multi-tab use) bounds `K`; the **per-session token bucket**
bounds one socket's rate; and a **per-topic token bucket** (200 burst / 100 accepted frames/s, keyed
by room, on top of the per-session one) bounds a room's *aggregate* accepted-frame rate no matter
how many sockets publish to it. All three are sized deliberately generously — never to clip a real
200-user room, only a crafted flood — since the real backend protection is each receiver's coalesce
window (which clamps the fragment-refetch herd independent of the relay rate), not the relay bound.
Server-side and cross-replica deliveries bypass the per-topic bucket (trusted / already accepted). A
refused socket is closed with an app close code the client backs off on; every bound degrades to a
bounded re-fetch rate, never data loss.

**A joined room is authorized again while the socket holds it**, because a silent tab sends no
further `subscribe` while a membership, a role, a resource's visibility or the session changes
underneath it. Every 10 s the relay sweeps its sockets (`LiveSyncWebSocketHandler#tickReauthorize`),
and only rooms whose class needs a check take part:

- Once its captured token has lapsed (5 s skew), or when it recorded no expiry at all, a socket
  holding such a room is closed with `4401` without a probe, and the reconnect's handshake captures
  the session's current token, pin and authorities. A socket holding only authentication-only rooms,
  or none, stays open: those rooms admit any signed-in member and carry no presence.
- When the HTTP session a socket was opened under ends — a logout, an expiry, a termination — the
  socket is closed with `4401` at once (`LiveSyncWebSocketHandler#onHttpSessionEnded` on Spring
  Session's `SessionDestroyedEvent`, matched by the session id the handshake recorded). The client's
  reconnect then carries no session and is refused.
- Otherwise its checked rooms are re-checked at most every two minutes per socket
  (`LiveSyncSubscriptions.REAUTHORIZE_INTERVAL`), with the same authorizer, captured values and
  executor as a subscribe, never per frame. An explicit deny evicts the socket from that room: it
  leaves the room, its presence there is dropped, its topic slot is freed, so a new `subscribe` is
  probed again rather than acknowledged, and it gets the terminal `denied` frame with reason
  `authz`. A probe `401` closes the socket with `4401`; an indeterminate verdict or a saturated
  executor keeps the room until the next check, which the token-lapse close bounds.
- A presence frame counts only for a room the socket holds: one sent while its `subscribe` is still
  being authorized, or after an eviction, neither shows nor keeps a dot.

So once a probe answers differently, for example after a resource's visibility changed, the room
stops feeding a tab within about two minutes; a change the backend itself reads through its
authorities cache, such as an org-unit membership, can take that cache's window on top
(REQ-SEC-056). What the handshake captured is renewed within the captured token's lifetime (five
minutes in the realm). The renewal costs a tab that holds a checked room one reconnect, one probe
per room and one resync per token lifetime; `basetool_livesync_reauthorize_total` counts the
outcomes (REQ-OBS-011). A switch of the active org unit reaches another tab through its context
reload (REQ-ORG-032), whose new handshake captures the new pin.

**Close codes are a contract, and the two in use mean opposite things.** `4029` (socket cap, mirrors
HTTP `429`) is *transient*: the client jumps straight to the 30 s backoff and keeps probing until
another tab frees a slot. `4003` (Terms-of-Use consent missing, mirrors HTTP `403` — REQ-SEC-028) is
*terminal*: the client stops reconnecting permanently and navigates to the consent page named in the
close reason, because no amount of reconnecting can produce consent. This is the one refusal that
cannot be delivered by refusing the handshake — a non-`101` answer arrives as a bare `1006` the
client must read as "connection dropped", so the gate lets the upgrade complete and the handler
closes the socket at connect instead. A close code the client does not recognise falls through to
the generic reconnect path, so both numbers are pinned against `krt-live-sync.js` by
`LiveSyncCloseCodeWireParityTest` — the same mirror-point discipline as the section maps and the
subscribe-deny `reason`, and for the same reason: drift here fails silently.

**Pill, coalescing and resync follow REQ-FE-010 unchanged**, with one sizing addition (5000
accounts / ≥200 concurrent, ADR-0094): detail-topic receivers keep the 400 ms jittered coalesce
window; **every global-room receiver (`orders`, `bank`, `orgunit-bank`, `materialboard`, `inventory`,
`missions`, `refinery`, `members`, `org-structure`, `exchange-clients`, `admin-dashboard`, `traderoutes-admin`) uses 1500 ms** so a change seen by
up to ~200 viewers spreads its fragment re-fetch herd instead of spiking. Peer-driven re-fetches
always preserve the **peer's own** query state (filters, paging, view toggles — the page-URL getter
is late-bound per viewer); only the acting client's own refresh may deliberately reset paging.

**A resync never overwrites unsaved input.** A deploy closes every socket, so after each release
every open page resyncs all its sections at once, often while its member is away from the tab. A
section whose container holds an edited, unsaved form counts as busy like a focused one (REQ-FE-010,
REQ-FE-024): it waits behind the pill and re-renders once that form is saved or reset, while every
section without edits refreshes at once. A peer refresh checks again immediately before the fragment
is written, including after a held press. An edit begun during the request keeps the old markup and
its mark until the deferred section can be read again. A deferred read preserves the selected scope
without reporting a transport error. A failed page change still reports its error and the next
refresh uses the displayed page. One updates button releases the ready sections of all receivers
sharing it and stays until the last pending section is clear. A widget affected by multiple keys
in one update is fetched once.

**A page misses no change before its first join** ([ADR-0505](../adr/0505-a-page-says-from-when-its-state-is-when-it-joins-a-room.md)).
Every state a page shows has a mark, `<instance>.<ticks>` of the frontend's monotonic clock counted from a random number, which
`LiveSyncMarkFilter` takes before the request reads anything. A page carries it in
`meta[name="krt-live-sync-mark"]`, a background answer in the header `X-Live-Sync-Mark`, and
`krtFetch.swap` writes it as `data-live-sync-mark` onto the container it fills. A receiver names the
oldest mark of its sections, any other listener the page's. The first `subscribe` of a room carries
`first: true` and the oldest one of its listeners as `since`; one after a lost connection carries
neither, because every section is read again then anyway. A room joined long after the page was opened therefore names the
state of the part just drawn in, also for the widgets of the dashboard and the loadouts of a mission,
which draw by themselves.

The relay notes for each room when it last told of a change, for at most 10,000 rooms and 15 minutes
back (`LiveSyncChangeMemory`). `subscribed` answers `missed`: `true` when the room was told of a
change at the mark or after it, and whenever the relay cannot tell, which is the case for no or an
unreadable mark, a mark of another instance, one older than the memory reaches, one from before the
relay last subscribed to the other replicas' changes and a room dropped for lack of space. The page
then resyncs as after a reconnect, also when the answer lacks `missed`. A change that the room's limit
drops is noted on the receiving instance. The limit suppresses the broadcast to other replicas. A
change rejected by the socket limit is discarded before it can create a room entry. A receiver
sent to the room it holds stays in it, so a page whose reads fail
reads once per announced change. When it changes rooms, it discards pending updates and late
answers for the room it left. Two rooms targeting the same container both wait for a local
refresh there, but each tracks its own changes (REQ-FE-010). A change that meets the join is either in
the answer or relayed, never both. The comparison comes after the access check, and `denied` carries
neither `missed` nor a mark. A second `subscribe` for a room whose check still runs gets the one
answer of that check, for the older of the two marks. `subscribed` and `changed` carry the relay's
`mark`, by which the page itself decides for a listener that joins a room it already holds. If a
change arrives before the acknowledgement, a listener added between them catches up on that change
without making the listeners that already heard it read twice.

**Cross-replica correctness rides Redis pub/sub** (`basetool:livesync:changed`): the relay delivers
locally first, then publishes `{v, topic, sections, origin}`; instances skip their own origin on
consume. A Redis outage therefore degrades to single-instance behaviour — never worse — and
delivery stays best-effort (reconnect triggers a per-topic resync; REQ-FE-013's per-container
sequence guard orders the resulting swaps). The backend notification SSE fan-out follows the same
pattern on `basetool:notify:published` (REQ-NOTIF-006 polling stays the correctness guarantee).

**Editor-presence dots cross replicas on their own channel** (`basetool:livesync:presence`; #1237,
ADR-0126) — today that is the `mission:{id}` room, the only presence-enabled class. Presence is
*state*, not a signal, so it is mirrored differently from `changed`: each instance publishes its
**complete** snapshot for a topic — `{v, topic, origin, sections:{key:[{userId, displayName}]}}` —
on every local presence change **and** re-gossips it on each 10 s reaper tick, and a receiver
replaces that `(topic, origin)` partition wholesale. Full snapshots instead of deltas are what make
the mirror converge with no delete frames, acknowledgements or ordering assumptions; an empty
`sections` map is a real message that drops the partition at once. Freshness is judged by
**arrival**, never by the publisher's clock: a partition expires after 30 s (three missed gossips),
so a replica that crashed or was scaled away stops contributing dots within half a minute. The
local half stays authoritative — 120 s heartbeat TTL, `focus`/`blur`, per-topic section cap
unchanged — the merged snapshot collapses a user present on two replicas to one dot, and consume
never re-publishes. Same degradation rule as above: with Redis down, presence falls back to exactly
per-instance dots, because the local broadcast happens before the publish. Consumed payloads are
re-validated (presence-enabled class only, section-key shape, ≤16 origins per topic, ≤32 editors per
section) rather than trusted. The browser wire format is unchanged — a peer's dots simply appear in
the same `presence` frame — so no client change was needed.

**The socket is kept alive from the server, and the interval is pinned to the edge's read timeout.**
A live-sync room is silent most of the time — a `changed` frame only flies when a peer writes,
presence gossip reaches presence-enabled rooms only, and the client sends nothing unprompted — while
the edge proxy closes an upgraded connection after `proxy_read_timeout` (90 s) without a byte from
upstream. The handler therefore sends a WebSocket **ping to every open socket every 30 s**
(`LiveSyncWebSocketHandler.KEEPALIVE_INTERVAL`), including sockets in no room at all: a
publish-only tab (`/orders/create` announcing into a queue room it may not read) is the quietest
socket there is and would time out first. The direction is **not** interchangeable — a read timeout
is only reset by a frame travelling server → client — and the margin is **at least 2x**, so one
delayed sweep cannot reach the ceiling. Without it every tab's socket died on a 90-second cadence
and each death cost a reconnect, one subscribe-authorization probe **per subscribed room** and a
full page-wide resync; the symptom reached the logs only as an unexplained repeated `403` from a
room whose probe legitimately falls back. `basetool_livesync_socket_lifetime_seconds` records how
long each socket lived, so the condition is visible from the inside; no alert is wired on it,
because an ordinary navigation also ends a socket after seconds and no threshold separates the two.

**Acceptance**

- [ ] On every covered surface, a mutation by user A appears on user B's view in place — including
  across pages (an order status change updates both a peer's order detail and a peer's queue; a
  bank confirm updates the staff queue, the account views and the org-unit tabs).
- [ ] A requester cannot subscribe to the `orders` queue or the bank rooms, yet their
  (server-published) order create still refreshes staff viewers' queues.
- [ ] No entity data crosses the socket on any topic; every peer re-render is the peer's own
  authorized, redaction-applied fragment GET with fresh `data-version` attributes.
- [ ] With Redis stopped, same-instance peers keep syncing; with two instances and Redis up, a
  change on instance A reaches a viewer on instance B.
- [ ] With two instances and Redis up, two editors of the same mission served by **different**
  replicas see each other's presence dots; a replica killed mid-edit stops contributing dots within
  30 s; with Redis stopped, each instance still shows its own editors' dots.
- [ ] A section key added to a page seam map without the registry row (or vice versa) fails
  `:frontend:test`.
- [ ] Every surface REQ-FE-010 covers is on a room: no shared-state page is left reloading on
  success or leaving peers stale. The Phase-3 four (`missions`, `refinery`, `members`,
  `org-structure`) were the last gap and are closed (#1235).
- [ ] Storing a refinery order refreshes a peer's open Lager, not just the refinery queue.
- [ ] An admin's parent-edge change on `/admin/org-structure` refreshes another admin's open
  editor.
- [ ] A backend write that failed publishes nothing — peers do not re-fetch for a change that
  never happened.
- [ ] A tab left open on a silent surface keeps **one** socket while nothing changes: no reconnect,
  no re-subscribe and no background resync. A tab holding a room whose class needs a check renews
  that socket once per captured-token lifetime with a `4401` reconnect; one holding only
  authentication-only rooms, or none, keeps it for as long as it is open.
- [ ] Raising the keepalive interval past half the edge's `proxy_read_timeout`, or lowering that
  timeout below twice the interval, fails `:frontend:test`.
- [ ] A mission tab that reconnects after its access token lapsed is subscribed again, not refused:
  the handshake refreshes the token before the subscribe probe uses it.
- [ ] A joined room whose re-check is denied is left: the socket gets the terminal `denied` frame
  and none of the room's frames any more, its presence dots there are dropped, a later presence
  frame for the room is ignored and a new `subscribe` is probed again.
- [ ] A socket holding a checked room is closed with `4401` by the sweep once its captured token
  lapses, without a subscribe and without a probe; a room whose re-check allows, or reaches no
  verdict, stays joined, and no room is re-checked more than once per interval.
- [x] A handshake without a usable token — none, a failed refresh, an expired one or one without an
  expiry — captures no token, authorities or member id; a socket holding a checked room without a
  recorded expiry is closed with `4401` by the sweep.
- [x] The end of an HTTP session (logout or expiry) closes every socket opened under it with `4401`
  and leaves the sockets of other sessions open.
- [ ] A presence frame sent while its `subscribe` is still being authorized shows no dot.
- [x] A change made after a page was loaded and before it joined its room appears on the page without
  a reload, in every browser engine (`LiveSyncFirstJoinE2eTest`).
- [x] A page that missed nothing reads nothing again after its first join; a refused page learns
  nothing about the room; a page of another instance, without a mark or older than 15 minutes reads
  once more (`LiveSyncWebSocketHandlerTest`, `LiveSyncChangeMemoryTest`).
- [x] A late listener catches up even when a change overtakes the acknowledgement. A current preview
  or mission flight does not reload merely because it joined (`krt-live-sync.test.mjs`,
  `mission-flight-on-map.test.mjs`).
- [x] A failed loadout response body leaves the page listening for the next change
  (`mission-loadouts.test.mjs`). A slower widget response cannot replace a newer one
  (`dashboard-widgets.test.mjs`).
- [x] An edit begun while a peer refresh is in flight holds the section behind the updates pill
  (`krt-page-sections.test.mjs`, `krt-fetch-swap-press.test.mjs`).
- [x] A page whose reads keep failing reads once per announced change (`krt-live-sync.test.mjs`,
  `mission-templates.test.mjs`).
- [x] A signed-in page carries a readable mark, a signed-out one none (`LiveSyncSectionKeysTest`).
- [x] A part drawn in later is compared by its own mark (`krt-live-sync.test.mjs`,
  `krt-fetch-swap-press.test.mjs`).
- [x] Two listeners of one room on a page both hear its changes, resyncs and denials; one that leaves
  silences only itself, and the last one that leaves frees the room.
- [x] A reconnect never overwrites an edited, unsaved form in a live-synced section, even with the
  focus elsewhere; the held-back section refreshes once the form is saved or reset, and sections
  without edits refresh on the resync as before.

**Enforced by:** `krt-live-sync.test.mjs` (a section an unsaved form holds back, the pill that leaves
it, the refresh when the mark is cleared, several listeners of one room) · `LiveSyncWebSocketHandlerTest` (topic parsing, cross-room isolation, per-topic
whitelists, publish-without-subscription, per-session rate limit, topic cap, close cleanup, plus the
F2/#1243 abuse bounds: per-user socket cap accept/refuse/decrement/per-user, per-topic publish
throttle across publishers, idle-bucket reaping, the keepalive sweep and the socket-lifetime timer,
plus the re-authorization of joined rooms: eviction with the terminal `denied`, the sweep's `4401`
on a lapsed, rejected or missing token expiry, a kept room on an allow, an indeterminate verdict or a
saturated executor, one check per interval, presence only for a held room, no re-check outcome
logged at `WARN`, and the `4401` close of every socket of an ended HTTP session) ·
`LiveSyncTopicTest` + `LiveSyncSectionMapParityTest` (topic-class parsing/exhaustiveness + seam-map
parity) · `LiveSyncKeepaliveEdgeTimeoutParityTest` (the keepalive interval against the edge's
`proxy_read_timeout`) · `LiveSyncSubscriptionAuthorizerTest` (per-topic allow/deny/fail-open incl.
requester-refused queue + bank dual-auth matrix) · `LiveSyncSyncHandshakeInterceptorTest` (the
token comes from the authorized-client manager with the handshake's request and response; the
authorities and member id are captured only with a live expiring token; the HTTP session id is
recorded) ·
`RedisLiveSyncFanoutTest` +
`RedisLiveSyncFanoutIntegrationTest` (publish-once, origin skip, Redis-down degradation, plus the
presence channel: snapshot serialisation, channel-based dispatch, empty-snapshot forwarding,
separate error series) · `LiveSyncPresenceServiceTest` (the ADR-0126 mirror: local+remote merge,
one-dot collapse, wholesale replace, no-change-on-re-gossip, origin/editor caps, partition expiry) ·
`OperationLiveSyncE2eTest` / `JobOrderQueueLiveSyncE2eTest` / `BankRequestsLiveSyncE2eTest` /
`MissionOrganisationLiveSyncE2eTest` / `InventorySharedLagerLiveSyncE2eTest` /
`RefineryOrderLiveSyncE2eTest` (one two-context e2e per page family) · `LiveSyncFirstJoinE2eTest` ·
`LiveSyncChangeMemoryTest` · `LiveSyncMarkFilterTest` · `LiveSyncRoomsJoinTest` (a change that meets a join) ·
`MissionListLiveSyncPublishTest` + `RefineryOrderLiveSyncPublishTest` +
`MemberManagementControllerTest.RosterLiveSyncPublishTests` (the server-side publish fires on success
and **only** on success) · `AdminOrgStructurePageControllerMvcTest` (the `units` / `forms` fragment
seams render their own section and nothing else) · `RefineryOrderDetailFragmentMvcTest` (the
`refinery-order:{id}` sections render section-sized, gate their catalog lookups, and degrade to an
inline error rather than a redirect) · **Code:**
`LiveSyncWebSocketHandler` (with its collaborators `LiveSyncSessionRegistry`,
`LiveSyncSubscriptions`, `LiveSyncRooms`, `LiveSyncRateLimiter` and `LiveSyncSections`, ADR-0266),
`LiveSyncMark`, `LiveSyncClock`, `LiveSyncMarkFilter`, `LiveSyncChangeMemory`, `LiveSyncPendingJoins`,
`krt-live-sync-marks.js` (ADR-0505),
`LiveSyncTopicClass`, `LiveSyncSubscriptionAuthorizer`, `LiveSyncLocalBus`, `RedisLiveSyncFanout`, `LiveSyncPresenceService` (local + mirrored halves),
`LiveSyncProperties` (`app.livesync.redis.presence-channel`), `krt-live-sync.js`, the per-page seam
maps
(`MISSION_SECTIONS`, `OPERATION_SECTIONS`, `ORDER_SECTIONS`, orders-queue seam, bank
`BANK_ACCOUNT_SECTIONS` / `ORGUNIT_ACCOUNT_SECTIONS` / `BANK_STAFF_SECTIONS` /
`ORGUNIT_BANK_SECTIONS`, materialboard — two section keys: `board` (Angebote) and `requests`
(Gesuche, REQ-MARKET-018), broadcast by `materialboerse.js` / `materialgesuch-modal.js`, pinned by
`LiveSyncSectionMapParityTest`; Phase-3: `MISSIONS_SECTIONS`, `REFINERY_SECTIONS`,
`MEMBERS_SECTIONS`, `ORG_STRUCTURE_SECTIONS`; `REFINERY_ORDER_SECTIONS`) ·
**ADR:** ADR-0094, ADR-0126, ADR-0505 · **Issues:** #1102, #1115, #1120, #1237, #1235, #1238

### REQ-FE-016 — Catalog pickers (material / game item / location) are searchable comboboxes

The user-picker rule of REQ-FE-011 extends to **catalog** pickers: every field that selects a
**material**, a **game item** or a **booking-flow location** from the catalog must be a
`krt-searchable-select` combobox — a plain `<select>` over a full catalog is incomplete. Catalog
pickers search **server-side** (`remoteSource` mode): the page never preloads the catalog as
`<option>`s; the picker fetches the matching entries per (debounced) keystroke through the
`/catalog/material-search` / `/catalog/location-search` relays (login-gated since REQ-SEC-052 /
ADR-0159; they were public while the anonymous order form existed) onto the backend picker searches
(`GET /api/v1/materials/search` with `jobOrderOnly`/`rawOnly` narrowing, `GET
/api/v1/locations/search`), name-sorted. **No silent caps, ever:** every entry
stays reachable by typing a narrower term regardless of catalog size, and the complete-list
endpoints that other surfaces consume (`/api/v1/materials/lookup`, `/api/v1/locations/lookup`)
stay deliberately **unbounded** — a fixed bound on a complete-list surface silently hides the
tail, the defect class that forced the item picker onto server-side search (ADR-0100).

**A picker relay MUST fetch strictly more rows than its combobox renders (binding).** The page
sizes live in `PickerSearch` (frontend `support`); the render cap lives in the browser
(`krt-searchable-select.js`'s `maxResults` default, plus any per-kind `krtComboboxI18n.kinds`
override). `krt-searchable-select.js` decides whether to show the "keep typing to narrow the list"
hint with `matches.length > maxResults` — a strict comparison against the rows it *received* — so a
relay that fetches the render cap **or fewer** makes that condition unsatisfiable: the hint can
never render and every match past the fetched page is invisible with nothing on screen saying so.
"Reachable by typing" is then unknowable, and the cap is silent in exactly the sense the paragraph
above forbids. The extra row is an overflow sentinel, never rendered. This shipped broken and was
not theoretical: `/catalog/location-search` fetched 25 rows against a render cap of 50, so **28 of
the 53 visible locations** — MIC-L5, Patch City, New Babbage and Orison among them — could not be
selected at all when booking stock into the Lager; `/inventory/item-search` and the bank-account
relay fetched *exactly* the render cap, with the same silent effect from the 51st match on.
`PickerSearchLimitsParityTest` reads the shipped JS and `kernel/fragments/head.html` off the classpath and
pins both halves against the constants so they cannot drift apart again.

**The user searches follow the same rule** (2026-09-23). `/users/search` and `/users/search-bank`
fetch `PickerSearch.PAGE_SIZE` (51) rows. They used to fetch 1000, because the mission page's two
free-text autocompletes (participant add and party lead, `mission-detail.js`) rendered every row
they received and had no hint. A smaller page would have capped them silently. Both
autocompletes now render at most 50 rows (`USER_SEARCH_RENDER_CAP`, pinned by the parity test).
When a 51st row arrives they append the same non-selectable „Weiter tippen, um die Liste
einzugrenzen…" row as the comboboxes (`krtComboboxI18n.hint`, `.autocomplete-notice`).
`UserProxyControllerTest` pins the page size, and `MissionUserAutocompleteOverflowE2eTest` checks the
cap and the hint against a stubbed relay.

**A kind may raise its render cap when its catalog is small and bounded.** Only `remote-locations`
does (`maxResults: 200`, mirrored by `PickerSearch.LOCATION_RENDER_CAP`): one row per live UEX city
/ space station plus admin-curated entries is 53 visible rows today, and a user booking stock
expects to scroll that list rather than guess a search term. The open-ended catalogs (materials,
game items, bank accounts) keep the 50-row default and rely on the hint. The marker
values are registered in `krt-catalog-search.js`: `remote-materials`,
`remote-materials-joborder` (orders lines), `remote-materials-raw` (refinery inputs),
`remote-locations`, and `remote-game-items` (the bookable-item picker of the inventory item mode,
the minimum stock levels and the supply need, pledge and recorded-donation forms — the
one **authenticated** relay, `GET /inventory/item-search`, onto the role-gated (full set) backend
`/api/v1/game-items`, REQ-INV-029; its options and the orders item picker's are labelled with a
component's size, grade and class, REQ-INV-064). Each marker carries its kind-specific default
placeholder / no-results wording via the `krtComboboxI18n.kinds` map (REQ-FE-011) — the material and
location pickers say "Material/Ort suchen oder wählen…", never the user-picker text.
Server-rendered edit/redisplay states seed exactly
**one** selected `<option>` (gated `th:if`) so the label and its metadata survive enhancement;
programmatic fills use `krtCombobox.setValue(value, label, data?)` — in remote mode a bare
`setValue(value)` cannot resolve a label and clears the field, so every call site passes the label
(or resolves the entry via the search relay first). Converted sites: the inventory Einbuchen
material + location pickers and its item-mode game-item picker, the job-order create/edit material
lines (server-rendered **and** JS-built rows), the refinery create/details input-material pickers,
the Umbuchen target-location pickers, the production modal's book-in location picker
(REQ-INV-032), the `/inventory/material` navigate select, the admin material-alias pickers and the
supply need, pledge and recorded-donation item pickers (REQ-SUP-003); the orders item picker
already used the component's `remoteSource` API. A native `form.reset()` keeps a combobox's hidden
value while it empties the visible text, so a form that resets before it opens clears its
comboboxes through `setValue('')` as well (the supply forms' `resetForm`).

**A picker shows only the answer to its latest query (binding).** Every fetch a remote combobox
schedules — the empty query on opening, the debounced one per keystroke — supersedes every earlier
one from the moment it is scheduled, not when its debounce ends. An earlier answer that arrives
later is dropped, and the listbox keeps its loading notice until the latest query's answer
arrives. Rendering such a late answer showed the unfiltered list under a typed term and replaced
the rows again when the typed term's answer followed, so a press that began on the first rows
ended on new ones and the pick was lost. `SupplyItemPickerE2eTest` holds both answers and checks
the order.

**The selection is settled before `change` fires (binding).** A listener that asks
`krtCombobox.selection()` inside `change` finds the new choice. Emptying an optional field clears the
selection, and its row for none is heard after typing as well. Any other typed text empties the hidden
value and keeps the selection, which leaving the field or Escape brings back.
`krt-searchable-select.test.mjs` runs the shipped component.

**A search that failed says so (binding).** The remote sources reject, and the listbox
shows `krtComboboxI18n.failed` instead of the text for no matches.

**Free-text terms cross the frontend→backend hop as URI-template variables, encoded exactly once
(binding).** A page-controller relay that forwards a free-text search term (`q` / `query` /
`search`) to a backend endpoint must pass it as a WebClient URI-template variable — `…?q={q}` plus
the **raw** value through the 3-arg `backendApiClient.get(uriTemplate, type, uriVars…)` overload —
and must **not** `URLEncoder.encode` it into the URI string. Hand-encoding is double-encoded on the
hop: WebClient's default `TEMPLATE_AND_VALUES` mode re-encodes the `%`, so `Müller` reaches the
backend as the literal `M%C3%BC…` (and `John Doe` as `John%2520Doe`) → zero matches for any umlaut /
space / reserved-character term, while single-token ASCII queries slip through unnoticed and hide
the defect. This holds for **every** free-text relay, not only the catalog pickers above: the
operations and admin-blueprint list filters, the personal-inventory and default-blueprint
type-aheads, the admin owned-blueprint filter, and the personal/admin item-inventory `q` filters all
forward the raw term as a URI variable. Only UUID / enum / int / bool / sort params (carrying no `%XX` after encoding) are safe to
concatenate into the URI string; the wire encoding is pinned by `BackendApiClientHappyPathTest`, and
per-relay multi-word + umlaut regression `…passes{MultiWord,Umlaut}QueryAsUriVariable` MvcTests
guard each site.

**Option-metadata mirror (the load-bearing part).** Enhancing a select **removes** the native
`<option>` elements, so option-level metadata (`data-quantity-type` on material options,
`data-refined-id`/`-name` on refinery options) would vanish. The component therefore mirrors the
selected option's extra `data-*` (everything outside the combobox-owned keys) onto the hidden
input, and consumers read `hidden.dataset.*` instead of `selectedOptions[0].dataset.*`. The mirror
is **one shared helper invoked on every value-set path** — click/keyboard commit, enhance-time
preselect seeding, `reconcile()`'s typed-exact-match, and the programmatic `setValue()` API —
because covering only commit would leave typed or programmatic picks with stale metadata. It
removes previously-mirrored keys before applying the new option's map (an option lacking a key the
previous one carried must not inherit the old value) and never overwrites keys the enhancer copied
from the select itself (`data-role`, `data-trigger`, … are reserved). A `remoteSource` may return
an optional `data` map per option for the same purpose.

**Conversion checklist (binding).** Before adding the marker to any select, grep the page's JS for
`querySelector('select')`, `.selectedOptions`, `.selectedIndex`, `.options[`, direct `.value =`
writes and `cloneNode` on containers holding the picker — each hit is either re-pointed
(hidden-input dataset read / `element.krtCombobox.setValue()`, which never fires `change`; dispatch
one explicitly where the old flow relied on it) or the site must not be converted. Rows built by
cloning a **live** row must switch to an inert `<template>`/options-template source plus
`krtEnhanceComboboxes(row)` — a cloned enhanced combobox is dead (listeners dropped, duplicated
ARIA ids, no native select left to re-enhance).

**Bespoke pickers with a browse-everything mode.** One picker predates the `krt-searchable-select`
standard and stays bespoke: the personal-inventory (Mein Inventar) **location typeahead**
(`static/js/personalinventory/personal-inventory.js` → `/personal-inventory/location-search` →
`GET /api/v1/personal-inventory/locations`, the admin page through
`/admin/personal-inventory/{userSub}/location-search`). It searches server-side like the converted
pickers — typing narrows the query and every location the owner may pick stays reachable
(REQ-P4K-039) — **but** it also renders on
empty-query focus, a "browse everything" mode that returns up to the backend clamp (2000 rows). In
that one mode "type a narrower term" cannot recover a hidden tail because the user has typed
nothing, so the no-silent-truncation rule is honoured differently: when a response **fills** the
requested cap the list appends a non-selectable truncation hint
(`personalInventory.field.location.more`, "more matches — refine your search") instead of
presenting the capped list as the whole universe. Any future bespoke picker with a
browse-everything mode carries the same hint.

**Acceptance**

- [ ] Every material / game-item / booking-location picker carries a `data-krt-combobox` marker
  bound to a registered remote source (or wires `remoteSource` via the direct API); typing
  fetches the matching entries server-side; the committed value submits under the original field
  name.
- [ ] An entry beyond any single response page (`PickerSearch.PAGE_SIZE` = 51 rows; 201 for locations)
  is reachable by typing a narrower term —
  no picker, endpoint or template silently truncates the catalog.
- [ ] The bespoke UEX location typeahead's browse-everything mode appends a truncation hint when a
  response fills the requested cap, and drops it once a query narrows the result below the cap.
- [ ] Picking a PIECE material through the combobox switches the amount field to whole-number mode
  and back for SCU (the quantity-type mirror), including on edit-mode preselect and typed exact
  match — never a stale unit from the previously selected option.
- [ ] Dynamically added rows (order material lines, refinery goods rows) render a working
  searchable picker, and programmatic fills (SCMDB import, import-review suggestion chips,
  Umbuchen preselect) show the picked label, not a blank box.
- [ ] A **keyboard** pick mirrors the same metadata a mouse pick does — narrowing the refinery
  input-material picker by typing and committing the sole match with Enter (no dropdown click)
  prefills the read-only output material, and the metadata survives the following blur. The
  component's rendered-row list must therefore hold the whole option model, not a value/label
  copy: `commit()` mirrors `item.data`, and the committed item is what both restore paths replay.

**Enforced by:** the migrated picker flows in `InventoryOperationsE2eTest`,
`JobOrderCreateE2eTest`, `OrdersCreateScuHintRevealE2eTest` (quantity-type mirror + stale-key
removal end-to-end) and `RefineryOrderCreateE2eTest` (via `E2eSupport.selectComboboxByValue`) ·
`CatalogSearchControllerMvcTest` (relay mapping incl. refined metadata, fail-soft empty list, now
under an authenticated principal) · MockMvc view tests asserting the mode-bearing marker on every converted
select (`JobOrderPageControllerResponsiblePickerMvcTest`, `OrderHierarchyVisibilityTest`,
`InventoryPageControllerMvcTest`, `AdminMaterialAliasesPageControllerMvcTest`,
`OfficerRefineryAccessTest`) · the search unit tests in `LocationServiceTest` /
`MaterialServiceTest` (LIKE escaping, filter flags, complete unbounded lookups) · **Code:**
`krt-searchable-select.js` (`optionData` harvest, `mirrorItemData` on all four value-set paths,
reserved select-level keys, label-carrying `setValue`), `krt-catalog-search.js` (remote-source
registry), `CatalogSearchController`, the re-pointed consumers in `inventory-input.js`,
`orders-create.js` (`refreshMaterialUnit`, async `importFromScmdb`), `orders-detail.js`,
`refinery-orders-create.js` / `refinery-orders-details.js` (`updateOutputMaterial`, rebuilt
`addMaterialRow`, async suggestion chips), `refinery-yield-badge.js`; the bespoke browse-mode hint
in `personal-inventory.js` (`renderResults`, `SEARCH_LIMIT`) · **ADR:** ADR-0053
(follow-up note), ADR-0100

### REQ-FE-017 — Account-selection fields are server-side search comboboxes too

REQ-FE-011 established the searchable combobox and its `remoteSource` mode for **user** pickers; the
same mechanism now covers **bank-account** selection, so the pattern is proven for a second entity
type and the `window.krtComboboxRemoteSources` registry is confirmed generic (not user-specific).
**Every field that lets a user pick a bank account from a potentially-large set must be a
`remoteSource` combobox** that fetches matching accounts on demand rather than preloading a roster —
the account analogue of the 5000-scale switch (ADR-0085/ADR-0089), and the fix for the former
`?size=500` preload that silently truncated past 500 accounts (REQ-BANK-053).

The control opts in **declaratively by the marker value** `data-krt-combobox="remote-bank-accounts"`,
resolved through the shared registry to the source in
[`krt-bank-account-search.js`](../../frontend/src/main/resources/static/js/kernel/krt-bank-account-search.js)
(loaded from `kernel/fragments/head.html` **before** `krt-searchable-select.js`, exactly like the user
sources). The source queries the frontend proxy `GET /api/proxy/bank/accounts/search` (→ backend
`GET /api/v1/bank/accounts?status=ACTIVE&size=…&sort=name,asc`, caller-scoped, REQ-BANK-010) and maps
each row to a `<accountNo> — <name>` option. Four pickers convert: the transfer destination
(REQ-BANK-040), the direct-booking **source** account, the grant-create account and the grants
**per-account filter**; an edit-mode picker (the grants filter) seeds exactly its current account so
the box shows a name, not a raw id, while the add-only pickers seed only the placeholder.

Two combobox-conversion rules from REQ-FE-011/ADR-0089 apply and are load-bearing here:

- **Delegated `change` handlers match the attribute, not the tag.** Enhancement replaces the
  `<select>` with a value-only hidden `<input>` that inherits the control's `data-*` and re-dispatches
  `change` on commit, so a handler pinned to `select[data-role=…]` would stop firing. The
  source-account and grants-filter handlers use `[data-role=…]`.
- **Per-option metadata that must survive is carried out-of-band.** The direct-booking source
  account's per-account **Begründung mandate** (REQ-BANK-045) used to ride the `<option>`'s
  `data-requires-justification`; since the hidden input has no options, the search source records it
  in `window.krtBankAccountMeta` (id → boolean, derived from the account type) and `bank.js` reads it
  there — keeping the shared combobox component generic.

Pickers bounded to a genuinely small, page-scoped account set may stay in local-filter mode; deviation
beyond that needs prior approval by @greluc and a spec amendment first.

**Acceptance**

- [ ] Every bank-account selection field over a potentially-large set carries
  `data-krt-combobox="remote-bank-accounts"` and ships **no** preloaded account `<option>` roster;
  typing finds an account by **account number or name**, and the picked account's id submits.
- [ ] The account source is registered before the enhancer and upgrades pickers on initial load **and**
  after `krt:swapped` (the movement modal rides the account-detail `accountBody` and manage
  `manageBody` swaps).
- [ ] The grants per-account filter seeds its currently-filtered account by name; clearing it filters
  to all accounts.
- [ ] The source-account picker still marks the Begründung `required` for a CARTEL/CARTEL_BANK/SPECIAL
  source, reading the mandate from `window.krtBankAccountMeta`.

**Enforced by:** `BankInPlaceFragmentMvcTest` / `BankDashboardMovementModalMvcTest` /
`BankRequestQueuePageControllerMvcTest` (the converted pickers carry the `remote-bank-accounts` marker
and preload no roster), `BankProxyControllerTest` (the `/accounts/search` proxy forwards
active/name-sorted + unwraps content), `BankPageControllerTest` / `BankGrantsPageControllerTest` (no
account roster preloaded; the grants filter seeds only the selected account) · **Code:**
`krt-bank-account-search.js` (the `remote-bank-accounts` `krtComboboxRemoteSources` entry +
`window.krtBankAccountMeta`), `krt-searchable-select.js` (the marker→`remoteSource` lookup, reused),
`static/js/bank/bank.js` (attribute-delegated source/filter handlers, metadata-map justification),
`bank/web/BankProxyController#searchAccounts`, `templates/bank/fragments/bank-movement-modal.html`,
`templates/bank/bank-grants.html`, `kernel/fragments/head.html` (script load order) · **ADR:** ADR-0053, ADR-0089,
ADR-0106 · **Issues:** —

### REQ-FE-018 — The browser scripts are type-checked, and the DTO types are generated from the OpenAPI spec

The hand-written scripts under `static/js` are **statically type-checked** by the TypeScript
compiler running in checker-only mode (`tsc --noEmit`, `frontend/tsconfig.json`). This is a
*checking* requirement, not a language one: the sources stay JavaScript, stay ES modules served as
they are (ADR-0250, REQ-FE-035; classic non-module tags sharing one global scope until 2026-10-12), and
nothing is compiled, bundled or renamed.
The decision and its rejected alternatives are ADR-0125.

**The gate.** `:frontend:typecheckJs` runs strictly (`ignoreExitValue = false`) and is wired into
`check` next to `lintCss` / `lintJs` / `lintHtml` / `prettierCheck`. A type error fails the build
exactly as an ESLint finding does. `moduleDetection` is `force`: every script is checked as an ES
module with its own scope, as the browser runs it (ADR-0250); the one classic script, the
`krt-client-error.js` beacon, shares nothing with another file.

**Every script is checked.** `checkJs` is `true` and `strict`, `noImplicitAny` and
`useUnknownInCatchVariables` are on, so no script opts in and none can opt out: a new script is
checked from its first commit, and a type error in any of them fails the build. No script carries
`@ts-nocheck`, `@ts-ignore` or `@ts-expect-error`.

**The ratchet.** `frontend/typecheck-ratchet.json` assigns every script of `static/js` to exactly
one domain (the frontend's domains of the modularisation plan §5.9, plus `kernel` for the shared
infrastructure; subfolders of `static/js` are scanned too, `vendor/` excepted), and each script
lives in its domain's folder. `:frontend:testTypecheckRatchet` (in `check`;
`frontend/scripts/typecheck-ratchet.mjs`, proven on planted trees by `typecheck-ratchet.test.mjs`) fails on
a script that belongs to no domain or sits outside its domain's folder, on a suppression pragma,
and on a `tsconfig.json` that excludes scripts or turns `strict`, `checkJs`, `noImplicitAny` or
`useUnknownInCatchVariables` off. A script that is too large to check is split first into modules
by responsibility (REQ-FE-035).

**Backend DTO shapes are never restated by hand.** `:frontend:generateApiTypes` derives
`build/generated/ts/api.d.ts` from `backend/src/main/resources/api/openapi.json` on every build,
and `typecheckJs` depends on it. The emitter is `frontend/scripts/gen-api-types.mjs`, a
dependency-free Node script (ADR-0130) — it emits `components.schemas` only, and **fails the
build** on an OpenAPI construct it cannot express (`allOf` / `oneOf` / `anyOf` / `not` /
`discriminator`) or a dangling `$ref`, because a DTO silently degraded to `unknown` type-checks
everywhere and removes exactly the protection this rule exists to give. The generated file is **build output and must not be committed**:
deriving it every time is what makes drift between the frontend's idea of a DTO and the published
contract structurally impossible. Annotations use the global aliases from `types/dto.d.ts`
(`ApiDto<'MaterialDto'>`, `ApiPage<…>`, `ApiProblem`) — never a hand-copied field list.

**The shared contracts are declared, not inferred.** Three hand-written files under
`frontend/types/` (outside `static/`, so nothing is served): `globals.d.ts` for the cross-file
runtime contract — the `window.krt*` APIs, the shared helpers, the custom DOM events —
`thymeleaf-bootstrap.d.ts` for the page constants a Thymeleaf bootstrap block injects, and
`dto.d.ts` for the generated aliases. **When you add a `window.krt*` API, a custom DOM event or a
bootstrap constant, declare it in the matching file in the same change** — an undeclared addition
silently degrades every consumer to `any` or breaks the gate.

**ESLint keeps the visibility half.** Bootstrap constants are declared globally for the checker
while at runtime each exists only on the page whose bootstrap declared it. ESLint's `no-undef`
against each module's `/* global */` header remains the check that a module only references what
its own page provides. Both checks are required; neither replaces the other, so a new bootstrap
constant is added to **both** the declaration file and the module's `global` header.

**The browser baseline is "Baseline 2025" (ES2025)** (owner decision D-16, ADR-0239). The scripts
may rely on what Chrome 122, Firefox 131 and Safari / iOS 18.4 ship — the floor set by the iterator
helpers — and nothing newer. The type check's `lib` / `target` (`tsconfig.json`) and ESLint's
`ecmaVersion` (`eslint.config.mjs`, browser and Node scripts) are **ES2025**. TypeScript's `ES2025`
lib also declares `Promise.try`, `RegExp.escape` and `Float16Array`, which the floor does not ship,
so ESLint rejects those three (`no-restricted-properties`, `no-restricted-globals`) until the floor
moves past them. Trusted Types follow the same decision: `SecurityHeaders` sends
`require-trusted-types-for 'script'; trusted-types krt-html krt-fragment` report-only
(`Content-Security-Policy-Report-Only`, violations reach the `csp_violation` beacon) by default and
in the enforced `Content-Security-Policy` with `APP_SECURITY_TRUSTED_TYPES=enforce`, as production
runs (REQ-SEC-064).

**Modern syntax is lint-enforced.** `prefer-template`, `prefer-arrow-callback`,
`prefer-object-has-own`, `radix` and `logical-assignment-operators` are errors for the browser and
the Node scripts. `?.` and `??` are not enforced: their semantics differ from `&&` / `||` for falsy
values, so they are introduced by hand.

> [!note] Amended 2026-10-02 — the browser baseline (D-16; ADR-0239)
> The project had no documented baseline; the features already shipped implied Chrome 105,
> Firefox 121 and Safari 16.4.

> [!note] Amended 2026-10-04 — the language level is ES2025
> TypeScript 7.0.2 accepts the `ES2025` lib: a planted checked file using `Set.prototype.union`
> and an iterator helper passes `:frontend:typecheckJs` under ES2025 and fails it under ES2023
> (TS2550, TS2339). `tsconfig.json` and `eslint.config.mjs` moved to 2025 together, and the five
> modern-syntax rules above were enabled with their autofix applied.

**JSDoc must be JSDoc.** `{@code …}` / `{@link …}` / `@param name {shape}` — Javadoc spellings
this repo uses elsewhere — are parsed as type syntax and are hard errors.

**An untyped value is declared, not inferred.** A parameter, a variable and a returned shape carry
a JSDoc type; `any` stays reserved for untyped JSON, and a caught value is narrowed from `unknown`
where the code reads it.

> [!note] Amended 2026-10-13 — every script is checked, and the checker is fully strict
> `checkJs` moved from per-file `// @ts-check` opt-in to the whole tree, `noImplicitAny` and
> `useUnknownInCatchVariables` were switched on, and the ratchet lost its pragma, "migrated" list
> and floor rules (all 149 scripts were already green). `moduleDetection` reads `force` since
> ADR-0250; the text above had still said `legacy`.

> **Verification** — **Gate:** `./gradlew :frontend:typecheckJs` (strict, in `check`),
> `:frontend:lintJs` and `:frontend:testEslintBans` (the language level and the baseline bans) ·
> **Config:** `frontend/tsconfig.json` (`allowJs` + `checkJs` + `noEmit` + `moduleDetection: force`),
> `frontend/build.gradle.kts` (`generateApiTypes`, `typecheckJs`) · **Code:**
> `frontend/types/globals.d.ts`, `frontend/types/thymeleaf-bootstrap.d.ts`,
> `frontend/types/dto.d.ts`, `frontend/scripts/gen-api-types.mjs`, `frontend/typecheck-ratchet.json`
> (every script of `static/js` is checked) · **ADR:** ADR-0125, ADR-0130, ADR-0239 ·
> **Issues:** —

### REQ-FE-019 — The same live sync reaches the native app, in both directions *(superseded)*

> **Superseded 2026-10-17 (ADR-0274, #2673).** The native app is discontinued, and the bridge went
> with it: `GET /api/v1/live-sync/stream`, `POST /api/v1/live-sync/changed`, `LiveSyncController`,
> `LiveSyncStreamService`, the backend's `LiveSyncSubscriptionAuthorizer` and
> `LiveSyncTopicAuthorizer` SPI, and the rate limiting of `LiveSyncRelayService`. Live sync is the
> frontend's `/ws/sync` alone (REQ-FE-015). The backend only publishes into the frontend's rooms
> after its own committed writes (`LiveSyncPublisher`, a publish-only `RedisLiveSyncFanout`), and
> `LiveSyncTopicRegistryParityTest` keeps its publish-only registry a subset of the frontend's
> `LiveSyncTopicClass`. `ResilientRedisMessageListenerContainer` (`technical-support`) stays
> for the notification fan-out. The text below records the requirement as it stood.

REQ-FE-010 promises that *on any surface where several users can see the same state, a peer's change
propagates to the others without a manual reload*. REQ-FE-015 delivers that promise for browser
tabs. The native app is a peer on those same surfaces and was outside it entirely, which cost the
promise twice over: a browser edit never reached the app, and — the worse half — an **app write left
every open browser stale**, breaking live sync on surfaces where it had been working.

The bridge (ADR-0143) closes both directions over the channel REQ-FE-015 already uses,
`basetool:livesync:changed`, with its payload unchanged (`{v, topic, sections, origin}`). Nothing in
the frontend is modified: it keeps publishing and consuming exactly as it did, and simply now has a
peer that is not a frontend instance.

**Receiving — `GET /api/v1/live-sync/stream?topics=…`.** **One stream per client, not per screen** —
it carries the *union* of every screen currently observing, reference-counted so a room leaves when
its last observer does, and reopened whenever that union changes. The topic set is named in the URL
and fixed for one stream's life, so the URL *is* the subscription and there is no subscribe protocol
to fall out of sync after a reconnect. Three events: `subscribed` once, naming the topics that were
**accepted**; `changed` per frame; and the same keep-alive heartbeat the notification stream sends,
for the same proxy and NAT reasons.

**The per-stream topic cap is therefore a per-client budget, and it is 16** —
`LiveSyncController.MAX_TOPICS_PER_STREAM`, matching `LiveSyncSubscriptions.MAX_TOPICS_PER_SESSION`
for the web relay's identical union shape. It was 8, sized against "what the busiest screen needs",
and the number was wrong because the shape was: screens left on the back stack keep their rooms, so a
member moving through the app accumulates them. In production one member crossed 8, and because the
endpoint refuses the **whole** request rather than the surplus, live sync went dead on *every* screen
at once and stayed dead — the client re-asked on its reconnect backoff and was refused each time.
Refusing rather than truncating is still right (a silently half-live screen has nothing to notice it
by), which is exactly why the budget has to fit the union and the two caps must not drift apart.

**A refusal of the request is a verdict the client must stop re-sending.** `400` and `403` both say
something about *this* request that an identical retry cannot change, so the client gives up after
two and tells its screens with an empty `subscribed` list, which is their cue to poll. The scope of
"gives up" is the union, not the app: a changed union opens a fresh stream with a fresh counter. A
`401` is deliberately not in that set — a stale token is precisely the refusal a retry fixes once the
token has been renewed.

**A topic the caller may not join is dropped from the set, not made fatal** — and the accepted list
is the first thing the client is told. A client must be able to distinguish "this room is live and
quiet" from "this room will never speak", because the two are identical on the wire and only the
second one means the screen has to poll. A stream where *nothing* was accepted is `403`.

**Emitting — `POST /api/v1/live-sync/changed`.** The app announces its own writes the way a tab
does, and the backend relays locally and then onto the shared channel. `202`, because the frame is a
signal and not a transaction: the mutation it follows has already committed, and a client that
treated a failure here as a failed write would show an error for a change that is in the database. A
`429` is to be **dropped, not retried** — the buckets exist to bound the re-fetch herd, and a retry
defeats the bound it just hit. Both refusals are standard problems (REQ-API-004): an unknown topic or a
frame naming no known section is `400 BAD_REQUEST`, a full bucket is `429 RATE_LIMIT_EXCEEDED` with
`Retry-After: 1`, the buckets' refill granularity. The status is the contract; the app classifies by it
and also tolerates the body (`ApiErrorMapper`).

**The bounds are REQ-FE-015's, unchanged**: per-subject burst 40 / refill 20 per second, per-topic
burst 200 / refill 100 per second, and receiver-side coalescing of 400 ms for a per-resource room
and 1500 ms for a global one, full-jittered. Frames consumed from Redis bypass the per-topic bucket
— they were already accepted where they originated.

**Authorization is the real read, not a proxy for it.** Each room's gate is the gate of the fetch it
provokes (`missionAccessPolicy.canSeeMission`, `canSeeJobOrder`, `canViewJobOrders`, …), asked
synchronously of the backend's own data. There is no fail-open branch, because unlike the frontend's
authorizer there is no indeterminate verdict to resolve; a check that throws refuses the room.

**No presence crosses.** ADR-0094 fails the `mission` class closed precisely because a web subscribe
emits an editor-presence snapshot — pseudonymous ids and callsigns. This bridge emits `changed` and
nothing else, subscribes to no presence channel, and offers no way to ask for one, which is why the
mission room may be joined here at all. App members are therefore invisible as editor dots and see
none; ADR-0126's gossip is deliberately not bridged.

**Two registries, one gate.** The backend holds its own copy of the topic classes and section
whitelists, because the modules share no code. Drift between them produces this bridge's worst
failure shape — nothing throws, nothing logs, a screen just stops updating — so
`LiveSyncTopicRegistryParityTest` reads the frontend's `LiveSyncTopicClass` source and fails the
build when the backend names a prefix or a section the frontend does not. The frontend's staff-only
rooms (`bank` without an id, `members`, `org-structure`) are asserted **absent** from the backend
registry: the admin area is web-only permanently, so a room there would have no reader.

**Acceptance**

- [x] The published payload is field-for-field what a frontend instance sends (`RedisLiveSyncFanoutTest`).
- [x] A frontend frame is delivered to app streams; an own-origin frame is skipped
  (`RedisLiveSyncFanoutTest`).
- [x] A frame naming a room this backend does not serve is dropped and counted, not fatal
  (`RedisLiveSyncFanoutTest`).
- [x] A refused topic is dropped and the stream still opens; nothing accepted is `403`
  (`LiveSyncControllerTest`).
- [x] Too many topics is refused rather than truncated (`LiveSyncControllerTest`).
- [x] A refused `changed` frame answers a localized problem: `400 BAD_REQUEST`, or
  `429 RATE_LIMIT_EXCEEDED` with `Retry-After` (`LiveSyncControllerTest`).
- [x] Local delivery precedes the fan-out, so a Redis outage costs peers only
  (`LiveSyncRelayServiceTest`).
- [x] Both buckets bound what they are meant to, and one member's flood does not cost another theirs
  (`LiveSyncRelayServiceTest`).
- [x] Each room's gate is its own read's gate; a throwing check refuses
  (`LiveSyncSubscriptionAuthorizerTest`). The owning module asks it through its
  `livesync.api.LiveSyncTopicAuthorizer`; every kind but the member and self rooms has exactly one,
  or the backend does not start (`LiveSyncSubscriptionAuthorizerTest`,
  `LiveSyncTopicAuthorizersTest`).
- [x] The backend registry is a subset of the frontend's, staff rooms excluded
  (`LiveSyncTopicRegistryParityTest`).
- [x] **A Redis that is unreachable at startup does not stop the backend from starting**; the
  subscription is established in the background once Redis returns, and
  `basetool_redis_fanout_subscribed{fanout}` reads 0 until it is
  (`LiveSyncRedisConfigContextTest`, `NotificationRedisConfigContextTest`,
  `ResilientRedisMessageListenerContainerTest`).

> [!warning] Added 2026-09-02 — the acceptance above was true of the running fan-out, not of startup
> "Local delivery precedes the fan-out, so a Redis outage costs peers only" held for a Redis lost
> *while running*, and `LiveSyncRedisConfig`'s own Javadoc promised the ADR-0084 posture outright
> ("an optional external must never keep the container from starting"). Neither covered the *first*
> subscription: a plain `RedisMessageListenerContainer` rethrows that failure out of
> `SmartLifecycle#start()`, and Spring turns it into a cancelled context refresh. On 2026-09-02
> 07:07:09Z that crash-looped the production backend — `ApplicationContextException: Failed to start
> bean 'liveSyncRedisMessageListenerContainer'` — with no API for the frontend at all, for want of a
> dependency the design calls optional. Both fan-out containers now extend
> `ResilientRedisMessageListenerContainer`; hardening only one would have renamed the outage, since
> both sit at lifecycle phase `Integer.MAX_VALUE` and either can abort the refresh first.
>
> The frontend's own live-sync container is deliberately **not** changed: Redis is mandatory there
> (`@EnableRedisIndexedHttpSession` — no session store, no login), and it fails one bean earlier
> anyway, in the keyspace-notification initializer, before any `SmartLifecycle` runs.
>
> **Code:** `backend/…/livesync/web/LiveSyncController`, `backend/…/livesync/api/LiveSyncStreamService`,
> `LiveSyncRelayService`, `LiveSyncSubscriptionAuthorizer`, `backend/…/livesync/api/LiveSyncTopicAuthorizer`
> and its `*LiveSyncTopicAuthorizer` implementations, `RedisLiveSyncFanout`,
> `LocalLiveSyncFanout`, `LiveSyncRedisConfig`, `NotificationRedisConfig`,
> `backend/…/support/ResilientRedisMessageListenerContainer`, `backend/…/support/LiveSyncTopic`,
> `LiveSyncTopicClass`, `LiveSyncAuthorization` · **ADR:** ADR-0143 (ADR-0094 unchanged) ·
> **App side:** `basetool-android` `REQ-APP-SYNC-*`

### REQ-FE-020 — A JSON endpoint does not build the layout model

The layout `@ControllerAdvice` beans of the frontend (`kernel.layout` and the navigation advices)
must be scoped so they run only for
controllers that render Thymeleaf views. A `@RestController` in the `frontend` module — `/csrf` and
the JSON proxies every `krtFetch` call goes through — must not invoke them, because its response is
serialised by Jackson and can never read a model attribute.

The scope selector is the marker annotation `UsesLayoutModel`, applied alongside `@Controller` on
every view controller; the ten layout advices (six in `kernel.layout`, `NavigationAdvice`,
`SupplyNavigationAdvice`, `PurchasingNavigationAdvice`, `TradeRouteNavigationAdvice`) declare
`@ControllerAdvice(annotations = UsesLayoutModel.class)`. The layout model is therefore **opt-in**: a controller added without the
marker costs nothing, which is the correct default for this spec's JSON surface. See ADR-0165 for
why the two obvious selectors — the `@Controller` stereotype, and a base package — both fail.

`GlobalBindingAdvice` is explicitly **excluded** from this requirement and stays application-wide.
It contributes no model attribute; it registers the normalising `String` editor on the
`WebDataBinder`, through which Spring converts `@RequestParam` and `@PathVariable` strings — so the
proxies' search terms, `handoff`, `domain` and `roleCode` arguments depend on it for trimming and
the length cap. Scoping it would be a validation change, not a performance one.

Until this was enforced, none of the six advices carried a selector, and Spring's `ModelFactory`
ran them ahead of every handler in the module: one authenticated `GET /csrf` cost five backend
reads — four uncached, plus the cached squadron page-walk — to build a model it discarded. Because
in-place mutation is the app's primary interaction model (REQ-FE-001…REQ-FE-010), that sat on the
hot path.

**Per handler, and one read (FE-PERF-01).** A `@ControllerAdvice` selects per
controller *type*, so the marker alone would leave the ~200 `ResponseBody` handlers that live inside
view controllers (the in-place mutation endpoints, the unread-count poll) paying for the model. Two
rules close that:

- **A handler that cannot render does not read the layout.** `LayoutContextLoader.needsLayoutModel`
  looks at the handler the dispatcher matched: a method that writes its own body (`ResponseBody` on
  the method or class, or an `HttpEntity` / `ResponseBodyEmitter` / `StreamingResponseBody` return
  type) **and** declares no `ModelAttribute` parameter gets the fail-closed empty context with no
  backend read. The second condition is load-bearing — `JobOrderWriteController`'s AJAX create
  handlers are `ResponseBody` and read `canViewJobOrders` as a parameter. A handler that returns a
  view, full page or XHR fragment, always gets the whole model: the list fragments of the hangar,
  missions, refinery orders and the Lager admin read `isAllSquadronsMode`, so
  no fragment is skipped on the strength of a request header.
- **A rendered page reads the layout once.** The three advices take their org-unit context,
  pinnable units, capability flags and unread count from one `GET /api/v1/me/layout`
  (REQ-API-012), memoised as a request attribute, instead of four separate reads. It fails closed
  as a whole (ADR-0151). The squadron catalogue stays the cached `CachedCatalog.SQUADRONS` read.

New JSON handlers belong in a `@RestController`; `ArchitectureTest` ratchets the number of
body-writing handlers inside `@UsesLayoutModel` controllers (215 on 2026-09-23) so it can only
fall.

**Acceptance**

- [ ] An authenticated request to a `@RestController` in the `frontend` module triggers none of
  `/api/v1/me/capabilities`, `/api/v1/notifications/unread-count`, `/api/v1/org-units/me/active`,
  `/api/v1/org-units/me/switchable` or the `CachedCatalog.SQUADRONS` page-walk.
- [ ] Every `@Controller` in the module carries `@UsesLayoutModel`; no `@RestController` carries it.
  Both halves are asserted, so the scoping can neither drift open nor close over a page.
- [ ] View controllers are unaffected: pages still render with org-unit context, capability flags,
  app title, unread count, CSRF metas and app version.
- [ ] `GlobalBindingAdvice` remains unscoped, and a `String` `@RequestParam`/`@PathVariable` on a
  proxy is still trimmed and length-capped.
- [x] The unread-count poll (`GET /notifications/unread-count`, a `ResponseBody` handler in a view
  controller) makes exactly one backend call, its own (2026-09-23).
- [x] A rendered page makes exactly one `/api/v1/me/layout` read and none of the four retired
  layout reads; the three advices share it (2026-09-23).
- [x] A `ResponseBody` handler that reads a `ModelAttribute` parameter still receives the model
  (2026-09-23).
- [x] The body-writing handlers inside `@UsesLayoutModel` controllers only ever decrease (ratchet,
  2026-09-23).

**Enforced by:** `LayoutModelScopeMvcTest` (no layout backend read on a `@RestController`; one call
for the unread-count poll; one layout read per rendered page), `LayoutContextLoaderTest` (memo,
fail-closed, the handler test), `ArchitectureTest` (both halves of the `@UsesLayoutModel` marker
rule; the body-handler ratchet) · **Code:** `kernel/layout/UsesLayoutModel`, `kernel/layout/LayoutContextLoader`
and the five `@ControllerAdvice(annotations = UsesLayoutModel.class)` layout advices · **ADR:**
ADR-0165

### REQ-FE-021 — A list page's filters collapse behind one toggle

> **Where this note and the text below differ, this note holds.** Every list page renders its
> filter block as the toolbar's transient filter popover (`fragments/components :: filterPopover`,
> REQ-UI-027): it keeps the `.filter-toggle` / `.filter-panel` contract, the count badge and the
> script-collapses-a-rendered-panel fallback below, but it **always starts closed and stores no
> open/closed preference** — the third property below does not apply. There is no
> `components :: filterToggle` fragment and no stored preference (`krt.filterPanel.<name>`):
> `krt-filter-panel.js` treats every `[data-filter-panel]` as the transient popover, so
> `data-filter-transient` on the markup only marks that contract. Active filters are additionally
> shown as `.filter-chips`. Controls excluded from the chips, including search fields and
> segmented controls, leave the chip buttons in place so they keep focus and receive clicks.
> Visible date and time inputs still update the chip for their shared hidden timestamp.

On opening and resizing, a desktop popover that would extend under the navigation rail or
pinned sidebar aligns with its toggle's left edge. The reserved navigation width follows the
current layout. The phone bottom sheet stays full width. `FilterPanelLayoutE2eTest` measures
the material and system panels of the price overview.

Every list page whose filter block carries **more than a single control** must render that block as
a collapsible panel: the block gets `data-filter-panel="<page>"`, and the shared
`fragments/components :: filterToggle` sits beside it in an `actions-bar` that also carries the
page's primary action. `krt-filter-panel.js` wires the two through `aria-controls` alone and is
loaded globally; a page adds no script of its own.

**A single search field is explicitly out of scope.** The Hangar (both tabs; „Meine Schiffe" adds
the readiness segment „Alle · Bereit · Nicht bereit" beside it) and Mein Inventar filter through one
input; putting that behind a toggle costs a tap and saves one row of height,
which is a worse screen, not a tidier one. The rule is about blocks that push the list itself off a
phone — the Einsatz, Operationen, Auftrags, Raffinerie, Mitglieder and Materialübersicht filters
each fill a viewport on their own.

Three properties are load-bearing:

- **The panel renders EXPANDED and the script collapses it.** `hidden` is the collapse mechanism, so
  a client that never runs the script keeps working filters. Shipping them collapsed in the markup
  would hide them permanently.
- **The toggle states how many filters are active**, as a chip on the button itself. A collapsed
  panel that is silently narrowing a list is the failure mode this whole requirement invites, and
  the count is the only thing standing between "tidy" and "silently filtered". A control that is a
  display option rather than a narrowing filter — a grouping toggle, a select-all — opts out with
  `data-filter-ignore`.
- **The default is collapsed, and the member's own choice overrides it from the first toggle on**
  (owner decision, 2026-09-14). Collapsing only when nothing is active was considered and rejected:
  several pages ship with filters pre-selected, so that rule would have left exactly the pages that
  prompted the requirement fully expanded.

The primary action stays **outside** the panel. Collapsing a filter block must never take "Neuer
Auftrag" with it.

A page whose active-filter count cannot be read from the panel's own controls registers its own
counter through `window.krtFilterPanel.registerCounter(panelId, fn)`; a page that filters via AJAX
calls `refresh()` after the swap so a collapsed panel never under-reports.

> [!warning] Register the counter inside `DOMContentLoaded`, never at the top level
> `krt-filter-panel.js` is **deferred** and the page scripts are **not** — they are plain
> `<script src>` tags at the end of the body, which execute during parsing and therefore BEFORE any
> deferred script. A top-level `registerCounter` call in a page script runs while
> `window.krtFilterPanel` is still undefined, is silently skipped, and the panel falls back to the
> generic scan — which counts the wrong things on exactly the pages that needed a custom counter.
> Mein Lager, Lager-Verwaltung and Materialbedarf all register from their `DOMContentLoaded`
> handler, where the deferred script has run and the restored widget state is also in place.

**Enforced by:** `InventoryFilterPanelCollapseE2eTest`, `JobOrderMaterialDemandE2eTest`,
`InventoryPageControllerMvcTest` (the filters inside the toolbar popover) · **Code:**
`krt-filter-panel.js`, `kernel/fragments/components.html` (`filterPopover`)

### REQ-FE-023 — Every script is deferred, and an inline script runs nothing at parse time

Every external `<script>` of the frontend — the shared ones `kernel/fragments/head.html` loads and every
page module — carries `defer` (FE-PERF-05, 2026-09-23). Deferred scripts run in **document order**
after the HTML is parsed and before `DOMContentLoaded`, so the dependency order is unchanged: the
head's shared scripts before the page modules that use them, `krt-fetch.js` before
`krt-live-sync.js`, the three remote-source registries before the combobox enhancer. Nothing blocks
the first paint any more; before, eleven head scripts (about 268 KB unminified, 85 KB gzipped) did.

Two rules make that safe, and both are about the one thing that still runs earlier — an **inline**
script, which runs where it stands, during parsing, before any deferred file:

- **`krt-client-error.js` stays synchronous and first.** It installs the `error` /
  `unhandledrejection` handlers that observe every other script, so it must run before them.
- **An inline page script declares and registers, it does not run.** At its top level it may define
  constants, functions and `window.*` dictionaries, look up elements already parsed above it,
  register listeners and `window.krtEvents.on(...)` handlers (the head stub queues those). Anything
  it has to *run* goes into a `DOMContentLoaded` listener, which fires after every deferred script.
  A top-level call that touches `window.krtFetch` would otherwise meet an undefined global, and the
  `if (window.krtFetch)` guard such scripts carry turns that into a silent no-op — the shape this
  load order regressed in three times. The inline scripts that ran code at parse time moved onto
  `DOMContentLoaded` (the bank detail / holder / manage pagers, the org-unit bank tabs and account
  detail, the member edit form). `kernel/fragments/head.html`'s own inline scripts are exempt: they are the
  bootstrap stubs and dictionaries that must exist first.

A second `krtEvents` watchdog sits in the head, beside the stub: if `event-delegation.js` has not
replaced the stub five seconds after `load` it **throws**, so the client-error beacon reports a
`script_error` and `basetool_client_error_total` counts it. The watchdog inside `event-delegation.js`
could never fire for the case it exists for — that file failing to load.

**Comment-stripping minification is declined** (owner decision 2026-09-23, recorded in ADR-0125):
it would save about 57 KB gzip on the head scripts, on a first visit after a deploy only (the assets
are hashed and `immutable`), at the risk of silently corrupting production JavaScript and of serving
a file other than the one the type check and the linters read. The transfer saving comes from edge
compression instead (`gzip_types` for JavaScript, CSS and JSON, PR #2021).

**Acceptance**

- [x] Every `<script src>` in the templates is `defer` except `krt-client-error.js`, which is the
  head's first script and synchronous. Since 2026-10-12 (REQ-FE-035) a page module is
  `type="module"` instead, which is deferred too.
- [x] No inline page script makes a top-level call other than element look-ups, listener and
  `krtEvents` registrations, and no inline page script is an immediately invoked function.
- [x] On every core page, after load, the shared globals exist, the `krtEvents` stub is replaced, no
  script threw and no client-error beacon was sent. On WebKit the one `style-src-attr` violation
  with no source file is tolerated: WebKit 27 reports it for the user-agent shadow tree of every native
  `<select>`, not for anything the page wrote; Chromium and Firefox still fail on any beacon.

**Enforced by:** `InlineScriptLoadOrderTest` (the first two), `ScriptLoadOrderE2eTest` (the third,
over `FrontendPageRoutes.CORE_SMOKE`) · **Code:** `kernel/fragments/head.html`, `event-delegation.js`,
`krt-client-error.js` · **Related:** REQ-FE-001, REQ-OBS-* (`basetool_client_error_total`), ADR-0069
(page JavaScript in static modules), ADR-0125

### REQ-FE-024 — Only an edited data form arms the unsaved-changes guard

`unsaved-changes.js`, loaded on every page with the sidebar, warns before a link leaves a page whose
form holds edits nobody submitted: it opens the „Ungespeicherte Änderungen" dialog instead of
following the link, and a full navigation gets the browser's own leave prompt.

A filter, a search or a pager is not unsaved data, and the guard must not treat it as such:

- **A form with an explicit `method="get"` never arms the guard**, nor does a form marked
  `no-track`. A GET form is a query; leaving it loses nothing. The rule lives in the guard itself,
  so a new filter form needs no class to be right.
- **A submit clears the guard, including one the edit itself triggers.** The guard listens to
  `input` and `change` in the capture phase, so it arms before the control's own listener runs; a
  listener that submits for the same edit then clears it. Listening in the bubble phase re-armed the
  guard after the submit and warned on the next link, which is how the auto-applied terms filter
  warned on its own pager.
- **Each edited form carries its own mark.** Beside the page-wide guard, an edit in a tracked form
  sets `data-krt-unsaved` on that form (`krt-unsaved-marks.js`). Only a successful save clears it —
  `krtFetch` on a 2xx for the form it submitted, or the form a submit control belongs to — or a
  reset of the form, or `resetUnsavedChanges()`, which clears every mark. A submit alone keeps it,
  so a save that fails or never reaches the server keeps the form marked. A fragment swap that
  replaces the form takes the mark with it. Each clear raises `krt:unsaved-cleared` on the
  document. Live sync holds back a section whose container holds a marked form (REQ-FE-010), and a
  drafted form keeps its draft while it carries the mark (REQ-FE-041). An untracked dialog form
  that keeps drafts carries the draft mark `data-krt-draft-edited` instead, which only the drafts
  read; a clear removes either mark.
- **A page can watch work of its own.** `watchUnsavedWork(holds)` keeps the guard armed while `holds()`
  says that something would be lost, such as a write under way; neither a submit nor
  `resetUnsavedChanges()` ends that. `leaveUnasked()` lets a member who chose to leave go once: when the
  page stays, as after a link that starts a download, the guard asks again. It keeps the forms' drafts.
  The reload after an org-unit switch says that input is lost, so it clears the marks first, which drops
  the drafts.

**Acceptance**

- [x] Changing the „Nutzungsbedingungen" filter re-renders the list in place, and a link then
  leaves the page without a warning.
- [x] Typing a hangar search, which filters in place, leaves the next link unguarded.
- [x] An unsaved edit in a data form still opens the dialog when a link is clicked.
- [x] An edit marks only its own form; a GET or `no-track` form is never marked.
- [x] A successful save or a reset clears the form's mark; a failed or unreachable save keeps it.

**Enforced by:** `UnsavedChangesGuardE2eTest` · `unsaved-changes.test.mjs` (marking, reset,
submit, watched work) · `krt-fetch-read.test.mjs` (the mark a save clears or keeps) · **Code:**
`unsaved-changes.js`, `krt-unsaved-marks.js`, `krt-fetch.js`, `kernel/fragments/unsaved-modal.html`,
`admin-terms.js`, `identity/admin/terms.html` · **Related:** REQ-FE-005, REQ-FE-010, REQ-FE-015,
REQ-FE-021

### REQ-FE-025 — The route table and its gates are pinned, and every handler carries a gate

Many of the frontend's checks name their subject by a package or a class, and a moved class would
leave them green without checking anything. The route table is therefore pinned by what the
dispatcher actually serves:

- **A committed route/gate snapshot.** `frontend/src/test/resources/security/route-gate-snapshot.txt`
  holds one sorted line per mapping of `requestMappingHandlerMapping`: path patterns, verbs, the
  `params` / `headers` / `consumes` / `produces` conditions, the handler as `SimpleName#method`, the
  effective `@PreAuthorize` (the method's, else the class's, with its source) and the
  `UsesLayoutModel` opt-in. The handler is named without its package, so a pure move leaves the file
  byte-identical; any diff is an intended route or gate change and is reviewed as such. The file is
  rewritten with `./gradlew :frontend:test --tests '*RouteGateSnapshotTest' -PupdateSnapshots`.
- **A gate on every handler.** Every application handler has an effective `@PreAuthorize` — its own
  or its class's — except an exact list of six handlers named `SimpleName#method`: the anonymous
  surface of REQ-SEC-052 (landing page, Impressum, privacy, terms, licences, the web app manifest).
  A handler moved out of a class-gated
  controller fails the build instead of being served to any signed-in member. The class-level rule
  of `ArchitectureTest` (REQ-SEC-052) stays as it is.

**Acceptance**

- [x] The snapshot holds all 538 mappings (536 application handlers, 2 of Spring Boot's error
  controller) and matches the committed file (2026-10-02).
- [x] The member handlers that relied on the URL rule alone — `/ship-data` and
  both `/announcement/read` variants — declare `isAuthenticated()`, so the allow-list holds only the
  nine public handlers (2026-10-02).
- [x] A stale allow-list entry fails; a handler moved into an ungated class fails and changes its
  snapshot line (planted fixtures).

**Enforced by:** `RouteGateSnapshotTest` (snapshot, per-handler rule, selection floors),
`RouteGateSnapshotRuleTest` (planted fixtures), `GoldenFileTest` · **Related:** REQ-SEC-052,
REQ-FE-020

### REQ-FE-026 — Template type references and view names resolve before render time

A template names Java by string — `T(de.greluc….support.Roles).ADMIN` inside `sec:authorize` — and a
controller names templates by string. Neither is seen by the compiler; a broken one fails only when
the page is rendered (an SpEL error, a 500). Both are resolved statically:

- every `T(fqcn)` in a template loads and its member is a public static field or method; every
  `T(` opener must parse, so an unparseable reference cannot hide (172 references in 22 templates on
  2026-10-02);
- every view a `Controller` or `ControllerAdvice` returns as a literal (returned, a ternary branch of
  a return, a switch arm, a `ModelAndView` name), every `"view :: fragment"` literal in any Java
  source and every literal `path :: fragment` reference between templates names an existing template
  that declares the fragment (`th:fragment` or `th:ref`);
- every template is named by such a reference or is one of Spring Boot's status-code error views,
  so a view returned in a shape the scan does not recognise fails instead of passing unchecked.

**Acceptance**

- [x] All 172 `T(…)` references resolve; all 182 Java view references and all 486 template fragment
  references resolve; every one of the 120 templates is named (2026-10-02).
- [x] A moved class, a missing constant, a moved template and a renamed fragment are each reported
  (planted fixtures).

**Enforced by:** `TemplateTypeReferenceTest`, `ViewNameResolutionTest` (both with selection floors
and planted fixtures) · **Code:** `support/Roles`

### REQ-FE-027 — Every session-bound type is derived from the code and admitted by the allow-list

The session type allow-list of REQ-SEC-067 admits the application's classes by exact name only,
from `SessionTypeAllowList.SESSION_BOUND_TYPES` (D-10, since 2026-10-04; before that by the prefix
`de.greluc.krt.profit.basetool.frontend.model.`, which admitted all 325 classes of that package). A
session-bound type without an entry would be refused under `enforce` and its flash attribute dropped
after the redirect, silently in the UI. The set of types the frontend can store in the session is
therefore derived from the compiled code, and the list must equal it:

- Every call of `RedirectAttributes.addFlashAttribute` / `addAllFlashAttributes`, a `FlashMap`
  write, `HttpSession.setAttribute` and `WebUtils.setSessionAttribute` is resolved to the static type
  of its value from the bytecode — a constant, a local variable's generic type, a method's generic
  return type, a field, a cast or a constructor. A value whose type does not determine the stored
  classes (a merge of two branches, `Object`, a type variable, a raw container, an abstract
  application type) fails the build unless a reviewed entry resolves it; there is one, the role sync
  filter's copied `ArrayList` of authority names.
- The closure over those types — record components, instance fields and getters of every
  application type, transitively — must be admitted by the enforcing validator as production builds
  it. `@SessionAttributes` and session-scoped beans are absent; one appearing fails the build until
  the scan learns about it.
- The application part of the closure **equals** `SessionTypeAllowList.SESSION_BOUND_TYPES`, the
  exact list the allow-list admits: 21 types on 2026-10-04 (10 flashed forms and DTOs plus their
  nested types and enums). A derived type without an entry fails the build, and so does an entry no
  session write reaches; the fix is an edit of that list in the same change, which a reviewer sees
  in the security class itself. The list replaced the golden file
  `frontend/src/test/resources/session/session-bound-types.txt` of 2026-10-02, which is gone.
- **No allow-list entry admits an application class wholesale**: the only prefix is
  `org.springframework.security.`, the three name patterns stay the reviewed ones, every exact name
  is a plain class name, and every `SESSION_BOUND_TYPES` entry is one class of the frontend.

**Acceptance**

- [x] 317 session writes are resolved, every type of the closure is admitted, and the exact list
  matches the committed file (2026-10-02).
- [x] The allow-list admits exactly the derived list: `SESSION_BOUND_TYPES` equals the closure's
  application types, and a planted session-bound form and row without an entry, plus a stale entry,
  are each reported, with the enforcing validator refusing the unlisted pair (2026-10-04).
- [x] A planted flash of a form outside `frontend.model`, a nested row type and a
  `java.util.concurrent` map are each refused; a raw list and an `Object` value are reported as
  unresolved; a planted `@SessionAttributes` is reported.
- [x] A prefix such as `…frontend.`, `…frontend.mission.`, `de.greluc.` or `java.` is reported as too
  broad; since 2026-10-04 so is any application prefix, `…frontend.model.` included, and a wildcard
  or non-frontend `SESSION_BOUND_TYPES` entry.
- [x] Since the per-domain move (REQ-FE-032, 2026-10-10) the 21 names are the classes in their
  domain packages; a flash map a session stored under a pre-move name is dropped as one unreadable
  attribute without reaching the allow-list, and the same value under the current name reads back.

**Enforced by:** `SessionBoundTypeClosureTest`, `SessionTypeAllowListBreadthTest`,
`FaultTolerantSessionSerializerTest` · **Code:**
`kernel/session/SessionTypeAllowList`, `kernel/session/RedisSessionConfig` · **Related:** REQ-SEC-067 · **ADR:**
ADR-0206

### REQ-FE-028 — Every frontend call to the backend names an operation the backend has

Every request the frontend sends to the backend names an operation of the committed
`backend/src/main/resources/api/openapi.json`, verb and path template both, and every live-sync
subscribe probe (`LiveSyncTopicClass#authProbePath`, `#fallbackProbePath`) is a `GET` the document
has. A unit test that mocks `BackendApiClient` stays green when the backend path it mocks is gone;
this rule is what notices.

- **Every call site is checked, not a sample.** The guard parses the frontend's main sources with
  the JDK's compiler front end and folds each URI expression of a `backendApiClient` verb, of
  `backendApiClient.execute(…)` and of the two bare clients (the SSE relay, the live-sync probe)
  into a template: literals, `+`, constants of any class, locals, `String` parameters through the
  call sites of their method, `String`-returning helpers, `String.format`/`formatted`, conditionals
  (both branches), `StringBuilder` and `UriComponentsBuilder` chains. The query string is dropped;
  every runtime value is one path variable.
- **What cannot be folded is listed, exactly.** A call site the scanner cannot fold must be named in
  the test's exception list with the check that covers it instead; a new one, or a stale entry,
  fails. Two remain: the probe's resource and capability reads, whose URIs are the topic-class
  templates the probe rule checks.
- **The values that are not call sites are read from their declarations:** every `CachedCatalog`
  URI and the anonymous terms read are existing `GET`s.
- **An `execute(…)` site declares what it sends.** Its verb and URI arguments, which feed the log
  line and the error metric, must equal the request its lambda builds.
- **The selection cannot shrink unnoticed:** at least 611 resolved call sites and seven probe
  templates.
- No operation of the document is deprecated any more (the last one, `POST
  /api/v1/hangar/import/fleetview`, was deleted in wave 6 of the API cut), so the guard that read
  `deprecated: true` out of the document went with it; `BackendCallExistenceTest` still fails on a
  call to a path or verb the backend does not serve.

**Acceptance**

- [x] A fixture calling a retired path and one calling an existing path with the wrong verb are
  both reported; an `execute(…)` fixture declaring `GET` while sending `POST` is reported.
- [x] The scanner checks `postWithin(…)` as `POST` for literal paths and URI templates. It reports
  a call to a path that serves only `GET`.
- [x] A probe template that is no `GET` of the document is reported.
- [x] The guard found the admin update and delete of a member's personal-inventory item calling
  `PUT`/`DELETE /api/v1/personal-inventory/admin/{id}`, which the backend never served (it serves
  `…/items/{id}`); both now call the backend's paths.

**Enforced by:** `BackendCallExistenceTest`,
`AdminPersonalInventoryPageControllerMvcTest` · **Code:** `contract/BackendCallScanner`,
`contract/BackendOperations` (tests) · **Related:** REQ-FE-015, REQ-API-001, ADR-0032

### REQ-FE-029 — The backend clients stay in the kernel and send only to the backend

`BackendCallPolicy` protects the complete `BackendApiClient` request, body consumption and decoding.
Its concurrency permit stays held until the caller's operation completes, fails or is cancelled.
The `backendApi` time-limiter/circuit/retry metrics cover that lifetime. HTTP 4xx refusals retain their
status, are not retried and do not count as circuit failures. Safe reads alone may retry; writes do
not. Explicit response budgets cover body completion as well as headers. A budgeted call uses
`Mono.timeout` for that lifetime and reports a timeout through `basetool_backend_client_errors_total`.
For `HTTP11`, ordinary requests use the shorter of the configured read and response timeouts.
An explicit budget replaces that limit for its request alone (`WebClientHttp11FallbackTest`).
The separate OAuth token transport keeps its own phase limits.

Bank and audit downloads use `BackendBinaryTransfer`: bounded prefetch, blocking output on bounded
workers, one total configured export budget and no transfer retry. Authorization/status validation
precedes attachment headers or bytes. An interrupted committed response ends through the disconnected
client handler; an uncommitted partial response is cleared before error mapping. P4K uploads relay
the multipart resource through its writer without calling `MultipartFile.getBytes()`.

**Enforced by:** `BackendOperationLifetimeTest`, `WebClientResilienceTest`,
`BankReportProxyControllerTest`, typed Bank/Audit/Catalogue client tests; ADR-0369.

The frontend reaches the backend through four `WebClient` beans, all built in `WebClientConfig`:
`webClient` (OAuth2 bearer relay, correlation, org-unit, locale and client-IP relays, Resilience4j),
the anonymous `termsDocumentClient`, the SSE relay's `sseWebClient` and the live-sync probe's
`liveSyncAuthWebClient` (the last two without Resilience4j and without the OAuth2 filter, by
design). Whatever a client does not carry, a call through it loses: the bearer, the tenancy header,
the breaker, the error mapping.

- **Only `WebClientConfig` builds a client** — calls `WebClient.builder()`, `create` or `mutate`,
  or uses `WebClient.Builder`.
- **Only the backend kernel holds one, with no exception outside it** (since 2026-10-04, plan F1):
  a `WebClient` field, constructor parameter or `@Bean` exists only in `WebClientConfig`,
  `BackendApiClient` and `BackendSideChannels`. `BackendSideChannels` offers exactly the two calls
  that skip the resilience pass and the error mapping by design — the notification SSE stream and
  the live-sync subscribe probe — so `NotificationPageController` and
  `LiveSyncSubscriptionAuthorizer` no longer hold a client. Everything else calls `BackendApiClient`.
- **One error mapping.** Every failure of a `BackendApiClient` call goes through
  `BackendErrorMapper`: `classify` turns it into one case of the sealed `Outcome` (`Problem` for an
  error status with its RFC 7807 `code`, `Reauthentication` for an unusable token, `CircuitOpen`,
  `BulkheadFull`, `Timeout`, `Unexpected`), and one exhaustive pattern switch writes the log line,
  increments `basetool_backend_client_errors_total` and builds the exception the caller sees.
  `BackendErrorResponses` parses a raw backend refusal through the same mapper.
- **Controllers call their domain's typed client** (plan F3, since 2026-10-05). Each domain has a
  `<Domain>BackendClient` in `frontend.<domain>.client`, a `@Service` over `BackendApiClient` that
  owns the domain's backend paths, passes runtime values as URI-template variables and returns
  typed records or a narrow binary-transfer capability; only the kernel packages (`kernel.backend`, `kernel.layout`, `kernel.security`; before F4 `service`, `config`, `websocket`) and these clients
  call `BackendApiClient`. A typed client takes no `java.net.URI` or `UriBuilderFactory` and
  carries no cache annotation. A client sends and returns records, never an untyped `Map`. Org-unit
  bank path-only visibility writes send no body. The refinery import's extract remains a `JsonNode`
  relayed unchanged because the
  extractor's file is its own JSON contract (ADR-0008). Twenty-one clients cover every
  controller, and no class outside
  the kernel and the client packages calls `BackendApiClient` (`TypedBackendClientTest`, no
  allow-list).
- **HTTP-interface clients** (Spring `@HttpExchange`, none yet) are created only by the kernel,
  over the `webClient` bean (`HttpServiceProxyFactory`/`WebClientAdapter` used nowhere else), and
  never take a `java.net.URI` or `UriBuilderFactory` parameter (it replaces the whole request URL),
  never take a `@CookieValue`, never name an absolute URL in an exchange annotation, and never carry
  `@Cacheable`, `@CachePut` or `@CacheEvict` (a response depends on the implicit bearer and org
  unit).
- **Every backend client refuses any origin but the backend's.** Its first filter compares scheme,
  host and port of the request URL with `app.backend-url` (a missing port is the scheme's default)
  and fails a mismatch with `BackendOriginViolationException` before any other filter runs. The
  OAuth2 filter attaches the member's bearer without looking at the host, so without this an
  absolute URL handed to `webClient` — a value from a request, a redirect target, a typed client's
  `URI` argument — would carry the token to that host. A refused call through `BackendApiClient`
  surfaces as a `BackendServiceException` (500) and counts as `reason="unknown"` in
  `basetool_backend_client_errors_total`; the exception message names the method and the refused
  origin, never the path or query.

**Acceptance**

- [x] Through the real `webClient` bean a backend call carries `Authorization`,
  `X-Correlation-Id`, `X-Active-Org-Unit-Id`, `Accept-Language` and `X-Forwarded-For` and is
  counted by the `backendApi` breaker; a forced-open breaker stops it before the backend.
- [x] An absolute URL to another server, as a string or a `URI`, fails on all four clients; the
  other server sees no request and the authorized-client manager is never asked for a token. With
  the guard placed last instead of first the token is resolved, and the test fails.
- [x] A planted class that holds, builds and wraps its own `WebClient` and a planted HTTP interface
  breaking each client rule are reported.
- [x] No class outside the kernel holds a `WebClient`, and no controller does.
- [x] Each `Outcome` maps to the status, problem code, log level and metric label it had before
  the mapper was extracted (`BackendErrorMapperTest`, and the unchanged `BackendApiClient*Test`).
- [x] Every controller reaches the backend only through its domain's typed client; a planted
  controller calling `BackendApiClient` and a planted client outside a `<domain>.client` package
  that takes a `URI` and caches are reported (`TypedBackendClientTest`). Each typed client's
  requests are pinned against a MockWebServer (`*BackendClientTest`).

**Enforced by:** `TypedBackendClientTest`, `WebClientConfinementTest`,
`ArchitectureTest#noControllerHoldsARawWebClient`,
`WebClientBackendSeamTest`, `BackendOriginGuardTest`, `BackendErrorMapperTest` · **Code:**
`kernel/backend/WebClientConfig`, `kernel/backend/BackendOriginGuard`, `kernel/backend/BackendApiClient`,
`kernel/backend/BackendErrorMapper`, `kernel/backend/BackendSideChannels` · **Related:** REQ-SEC-012,
REQ-FE-028, REQ-SEC-051, ADR-0032

### REQ-FE-030 — A parallel page section relays the same request context as the page

`ParallelPageLoader` runs independent backend reads of one page on virtual threads (the mission,
operation, job-order, inventory, hangar, refinery, org-unit bank and mission-data pages). A backend
call from such a section carries exactly what a call from the request thread carries: the bearer,
`X-Correlation-Id`, `X-Active-Org-Unit-Id`, `Accept-Language` and `X-Forwarded-For`.

- **One source of truth.** The loader captures every `ThreadLocalAccessor` of Micrometer's
  `ContextRegistry` on the calling thread (`ContextSnapshotFactory#captureAll`) and restores the
  snapshot on the worker — the same accessors Reactor's automatic propagation uses: the four relays
  `ReactorContextPropagationConfig#registerRelayAccessors` registers (org unit, correlation id,
  user locale, client IP) and those libraries register (Spring Security's security context,
  Micrometer's current observation). A holder registered later reaches the sections without a
  change to the loader.
- The security context, the request attributes and the MDC are copied explicitly as well.
- A holder the caller has not set is cleared on the worker (`clearMissing`), and the worker's
  holders are restored when the section ends.

**Acceptance**

- [x] A backend call made from a parallel section sends the caller's `Accept-Language`,
  `X-Correlation-Id` and `X-Active-Org-Unit-Id` (before, the locale was not copied and the call went
  out in the backend's default language).
- [x] A thread-local accessor registered by a test, unknown to the loader, reaches the worker.
- [x] With an empty registry the propagation tests fail.

**Enforced by:** `ParallelPageLoaderTest` · **Code:** `kernel/backend/ParallelPageLoader`,
`kernel/backend/ReactorContextPropagationConfig` · **Related:** REQ-OBS-002, REQ-OBS-009

### REQ-FE-032 — The frontend's Java code is packaged by domain

Mission writes have focused participant, leadership, unit/crew, frequency, plan and core controllers.
Their route gates, section versions and form/AJAX variants remain pinned by the route snapshot and
mission MVC tests. Shared JSON/date conversion and form trimming each have one narrow owner.

`generateWireRecords` derives the `PurchasingVersionRequest` pilot from OpenAPI into build output.
The cacheable typed Gradle task runs entirely on the JVM with Gradle's bundled JSON parser; generating
main Java sources requires no Node executable, including in the Alpine application builder. Its
package, boxed version, required validation and JSON shape remain compatible. DTO parity tests
continue to select it by `@DtoMirror`, alongside the manual models. Unsupported generator shapes fail.
Changes to the generator implementation or frontend build registration trigger the Alpine image CI
check alongside the regular generated-source parity checks.

Since 2026-10-10 (plan §5.9, F4) a domain's frontend code lives in its own package tree:
`frontend.<domain>.web` holds its controllers, view rows and view helpers, `frontend.<domain>.model`
its DTO mirrors, forms and view models, `frontend.<domain>.client` its typed backend client
(REQ-FE-029). The kernel lives in nine packages: `kernel.backend`, `kernel.security`,
`kernel.session`, `kernel.redis`, `kernel.layout`, `kernel.web`, `kernel.livesync`,
`kernel.observability` and
`kernel.model` (`PageResponse`, `PayoutPreference`, the handoff types, `BackendEnumAsString`, the
marker below and the reference DTOs several domains share).

- **Every main class lives in one of those packages** (the application class alone in the base
  package), every controller in a `<domain>.web` package; no class returns to a retired layer
  package (`controller`, `config`, `service`, `support`, `model.dto`, …).
- **The kernel reaches into no domain beyond a frozen list** that may only shrink: a new kernel
  dependency on a domain type fails the build, and so does an entry whose reach is gone (plan §5.1,
  the kernel is rank 0).
- **Every hand-written DTO of the backend seam carries `@DtoMirror`**, and the DTO contract tests
  (`FrontendDtoContractTest`, `DtoOpenApiContractTest`, `GeneratedDtoAgreementTest`,
  `DtoMirrorConsistencyTest`) select their types by that marker, nested types included, instead of
  by a package. A marked type lives in a model package, and a `*Dto`, `*Request` or `*Response`
  type of a model package carries the marker, so a new mirror cannot slip past the contract tests.
- A move changes no route, gate, static path or bean name: the route/gate snapshot (REQ-FE-025)
  stays byte-identical, a template's `T(…)` reference follows its class (REQ-FE-026), and the exact
  session list (REQ-FE-027) names the moved types by their new names.

**Acceptance**

- [x] 693 main and 379 test classes moved; the route/gate snapshot, `BackendCallExistenceTest` and
  the URI-template guards unchanged and green (2026-10-10).
- [x] The four DTO contract tests failed on the move while keyed on `model.dto` and pass keyed on
  `@DtoMirror` with unchanged floors (389 marked types).
- [x] A planted controller and a planted marked record outside their packages, an unmarked `*Dto`
  in a model package, a class outside every known package and a planted kernel reach into a domain
  are each reported; the kernel's ten remaining reaches are the frozen list.

**Enforced by:** `DomainPackageLayoutTest`, `KernelDomainReachTest`, `TypedBackendClientTest`,
`DtoMirrorScan` · **Code:** `kernel/model/DtoMirror` · **Related:** REQ-FE-027, REQ-FE-029,
REQ-OPS-038

### REQ-FE-033 — Every page is composed through one layout fragment

Since 2026-10-11 (plan §8.2, F5) a page template does not copy the page chrome. The fragment
`fragments/layout :: page` renders the `<html>` element, the head, the sidebar and header, the
page's content, the toast and the page's tail, and a page hands it its own parts. It is native
Thymeleaf (no Layout Dialect, no new dependency) and declares no signature, so a call names only
what it needs; the parameters start with `page` so that they cannot collide with a model attribute.

| Parameter | Meaning |
| --- | --- |
| `pageTitle` | Required. `~{::title}`, the page's `<title>`. |
| `pageContent` | Required. `~{::pageContent}`, a `th:fragment="pageContent"` block in the body holding everything between the header and the toast. |
| `pageLinks` | `~{::extraLinks}`, the page's own stylesheets and meta elements, a `th:fragment="extraLinks"` block in the `<head>`. |
| `pageRead` | Optional module for a page's opening reads. It follows the error beacon and import map, imports its own dependencies and needs no shared page initialisation. |
| `pageToast` | `true` renders `fragments/toast` after the content. |
| `pageTail` | `~{::pageTail}`, a `th:fragment="pageTail"` block rendered after the toast: scripts and dialogs that stand after it. Without a toast, the whole body is content. |
| `pageBare` | `true` leaves out the sidebar and the header: the seven pages without the app shell (error pages, pending approval, terms acceptance), whose own `<header>` is part of their content. |
| `pageShowModal` | The value of the body's `data-show-modal` (the hangar). |

- **No page calls the head, sidebar, header or toast fragment itself**, and every template outside
  `fragments/` that has a `<head>` is a layout call (`PageLayoutCompositionTest`). A variant of the
  chrome is a parameter, never a copy; changing the layout changes every page at once.
- **The order is content, toast, tail**, as the pages had it: `toast.js` still loads after the page's
  content and before its tail scripts, and a page whose toast stood at the very end keeps its
  scripts in the content.
- **The header names no domain's fragment.** Below its navigation it draws the registered `HeaderSlot`
  beans (`kernel.layout`) in their order. A slot names a fragment of its own domain, which brings
  its stylesheet and scripts, and decides from the page's model whether the page shows it. Each
  slot renders apart from the page: one that fails is left out whole, and a page that shows none gets
  no byte. The template engine logs a fragment that fails at every page; a fragment without markup
  and a slot that cannot tell whether it shows are each logged once until the application restarts.
  The import map covers the slots' modules (REQ-FE-035).
- **Controllers are unaffected.** A page fragment a controller returns (`view :: fragment`) never
  includes the root `th:replace`, and no route, gate, model attribute or message changes.
- **The rendered chrome is pinned per page** (`PageChromeSnapshotTest`, golden file
  `templates/page-chrome-snapshot.txt`): the `<html>` tag, the head's fixed part (hash) and the
  page's own title and links, the `<body>` tag and the ordered parts (chrome, content, toast, tail)
  of every page, rendered through the real fragments for an administrator with the page's own markup
  neutralised; the CSP nonce, the CSRF values and the application version are masked.

**Acceptance**

- [x] 90 page templates were converted in stacked commits against a golden file captured before the
  first one; the snapshot did not change in any step (2026-10-11). `orgunit/organisation/unit-detail.html`
  stays: it has no head, only the roster fragments other pages include.
- [x] A page that drops its toast, its tail or its links, turns the chrome off or adds a body
  attribute, and a layout that swaps header and sidebar, moves the content after the toast or
  ignores the bare shell each make the snapshot comparison fail.
- [x] A page that copies the chrome again, or has a head without the layout call, is reported.
- [x] A header slot that throws, or whose fragment is missing or fails half-way, leaves the page
  and the other slots as they are and one line in the log.
- [x] A kernel template that names a domain's fragment is reported.

**Enforced by:** `PageChromeSnapshotTest`, `ChromeNeutraliserTest`, `PageLayoutCompositionTest`,
`HeaderSlotsTest`, `KernelDomainReachTest` ·
**Code:** `templates/kernel/fragments/layout.html`, `HeaderSlot`, `HeaderSlots` · **Related:** REQ-UI-026, REQ-FE-023, REQ-UI-023

> **Amended (2026-10-12):** the head now also renders the page's import map (REQ-FE-035), so the
> head's fixed part changed once in the golden file.

### REQ-FE-034 — Templates, scripts and stylesheets live in their domain's folder

Since 2026-10-11 (plan §5.9, F5) the frontend's templates and static assets are laid out like its
Java packages: the folder is the domain, and the domains are the packages of the frontend (REQ-FE-032)
- `kernel`, `shell` and the 21 domains.

| Kind | Folder | Served as |
| --- | --- | --- |
| Template | `templates/<domain>/<path>.html`, keeping the old `admin/`, `fragments/` and `organisation/` sub-folders | view name `<domain>/<path>` |
| Script | `static/js/<domain>/<name>.js`, the domain being the one `typecheck-ratchet.json` lists it under | `/js/<domain>/<name>.js` |
| Area stylesheet | `static/css/<domain>/<name>.css`; the design system's `styles.css` is `kernel/styles.css` | `/css/<domain>/<name>.css` |
| Page stylesheet | `static/css/pages/<domain>/<page>.css`, still one file per template (REQ-UI-023) | `/css/pages/<domain>/<page>.css` |

- **Nothing sits flat.** The one exception are the five templates Spring Boot's error view resolver
  finds by name (`error.html`, `error/403.html`, `error/404.html`, `error/500.html`,
  `error/error.html`). `vendor/` below `static/js` is third-party code and is not the domain's.
- **The shared kernel folder holds what no single domain owns**: the page layout and its chrome
  fragments, the dialog wrapper, the design-system components, the transport and live-sync scripts and
  `styles.css`. A fragment used by one domain lives in that domain, whichever page includes it.
- **A move changes names, not behaviour.** View names in controllers, `th:replace` paths and the
  `th:src` / `th:href` links were rewritten with the files; the content-hashed asset URLs
  (`VersionResourceResolver`, one-year `immutable`) work for any sub-folder, so every moved asset is
  still served at its hash; the nonce, the CSP and the load order are untouched. The route and gate
  snapshot (REQ-FE-025) and the rendered page chrome (REQ-FE-033) are byte-identical apart from the
  asset paths they contain.
- **A stylesheet or script may be linked by a page of another domain**, and some are: `bank.css`
  (the audit log), `personal-inventory.css` (the blueprint pages), `legal.css`, `materialboerse.css` and `organisation-unit-detail.css` each
  have a second user, and the kernel's chrome loads `notifications.js`. The folder is the owner's;
  the later boundary test of plan §5.9 names these as its allow-list.

**Acceptance**

- [x] 124 templates, 124 scripts and 88 stylesheets moved with `git mv` (2026-10-11); a flat
  template, script or stylesheet, a file in a folder that is no domain and a page stylesheet outside
  `pages/<domain>/` each make the layout test fail.
- [x] Every `th:src`, `th:href`, `src` and `href` of every template (290 links) names an existing
  file, every script and stylesheet is linked, and every linked asset resolves to a content-hashed
  URL and is served; planted missing and orphaned assets are reported.
- [x] The type-check ratchet (REQ-FE-018) lists each script by its path and fails a script that is
  listed under another domain than its folder.

**Enforced by:** `AssetLayoutTest`, `AssetReferenceResolutionTest`,
`StaticResourceHandlerMappingTest#everyAssetATemplateLinksIsServedAtItsContentHashedUrl`,
`ViewNameResolutionTest`, `:frontend:testTypecheckRatchet` · **Related:** REQ-FE-018, REQ-FE-032,
REQ-FE-033, REQ-UI-023, REQ-OPS-038

### REQ-FE-035 — Scripts are ES modules behind a per-page import map

Layout calls declare optional picker, number, date, filter, overflow and focus capabilities. A page
that disables a capability omits its script tags and its optional stylesheets. Static script order,
module imports, CSP nonces and hashed import maps stay binding. The capability inventory follows
literal fragments, static and on-demand imports and the domain fragments a scripted page can insert. It rejects
disabling a component used in those trees (`:frontend:testPageCapabilitiesJs`). Picker, filter and
overflow styles retain their existing layers and declarations in separate selectively linked files.
The starmap patterns work the other way round: a page asks for them with `pageStarmap=true` and gets
`kernel/starmap.css` and the symbols of `kernel/fragments/map-symbols.html`; the inventory rejects a
page that uses them without asking, and one that asks without using them.
Each extracted component keeps its responsive overrides beside its base rules, preserving cascade
precedence and touch-target sizes when the stylesheets are delivered independently. The isolated
`FilterResetTouchTargetE2eTest` checks the actual component assets and filter fragment at all six
supported viewport sizes, including coarse-pointer touch above the width breakpoint and compact
mouse controls.
Known hook collaborators use concrete shared JSDoc function contracts.

Since 2026-10-12 (plan §8.2, F5, ADR-0250) every script under `static/js` is an ES module except the
ones `frontend/module-ratchet.json` lists as classic — today only `kernel/krt-client-error.js`, the
head's first, synchronous script. The list only shrinks.

- **Linking.** A module is `<script type="module" th:src="@{/js/<domain>/<file>.js}"
  th:attr="nonce=${cspNonce}">` and carries no `defer` (a module is deferred and runs in document order
  with the other deferred scripts, so REQ-FE-023's load order is unchanged). A classic script is linked
  without `type`.
- **Imports are absolute, bounded and static by default.** `import … from '/js/<domain>/<file>.js'` and
  `export … from` name an absolute asset path of the module's own domain or of the kernel. A module
  outside the kernel may also import the vendored library below `/js/vendor/` (ADR-0484). A relative
  path, a bare specifier, an import of another domain and an import cycle are rejected. The kernel API
  is imported too. Every kernel script exports its API and its consumers import it. `tsconfig.json`
  maps `/js/*` and sets `moduleDetection: force`. A kernel name stays on `window` only where something
  outside the module graph reads it (a Playwright source, a node test, the head's `krtEvents` stub,
  the classic beacon's `krtI18nText`).
- **Only these loader and target pairs may use `import()`** (ADR-0484, [ADR-0529](../adr/0529-trade-route-planner-loaders.md)).
  Each loader contains exactly one call with its target's literal absolute path as the sole argument.
  The same domain and cycle checks apply to these imports. The planner and starmap keep their
  respective on-demand targets out of their initial static module graphs.

  | Loader | Target |
  | --- | --- |
  | `/js/starmap/starmap-globe-loader.js` | `/js/starmap/starmap-globe.js` |
  | `/js/traderoute/planner-results-loader.js` | `/js/traderoute/planner-results.js` |
  | `/js/traderoute/planner-flight-loader.js` | `/js/traderoute/planner-flight.js` |
  | `/js/starmap/planner-map-loader.js` | `/js/starmap/starmap-small-map.js` |

- **Every page renders an import map.** `kernel/fragments/head.html` renders, before its first module
  script and with the request's CSP nonce, `<script type="importmap">` mapping each module the page's
  module scripts import — transitively, the entry scripts themselves excluded unless imported — to the
  content-hashed URL `ResourceUrlProvider` gives it, i.e. the URL a `@{…}` link to it produces. The
  assets are cached for a year as `immutable`; the map is what makes a changed module a new URL. The
  on-demand targets and their transitive imports stand in the map too. The CSP is unchanged:
  `script-src 'nonce-…' 'strict-dynamic'` admits the imports of a nonced module and the nonced map.
- **The one third-party library is a committed build** (ADR-0484): `three-core.js` and `three.js`
  below `static/js/vendor/`, minified by `:frontend:vendorThree` from the
  `three` version `package-lock.json` pins with its integrity hash, their imports rewritten to asset
  paths. `:frontend:checkVendoredThree` builds them again in `check` and fails on a difference. Lint,
  formatter and type check skip the folder; importers are checked against `@types/three`.
- **No module is wrapped in an immediately invoked function.** A body that opens with an early
  `return` is a named function with one call (`initBankGrants()`), never a wrapper expression.
- **The seams between the parts of a page are hook registries**, never `window` names:
  `mission/mission-hooks.js`, `joborder/joborder-hooks.js`, `operation/operation-hooks.js`,
  `inventory/inventory-hooks.js` and `kernel/krt-hooks.js`. The registry is a leaf module with no
  effect, so the parts keep their load order; a `window` name stays only where a Playwright source,
  a node test, a classic script or an inline bootstrap reads it (today `krtFetch`, `krtCsrf`,
  `krtLiveSync`, `krtModal`, `krtSearchableSelect`, `krtHtml`, `krtComboboxRemoteSources`,
  `krtEvents`, `krtI18nText`, `krtMaterialRelease`, `krtMaterialRequest`).
- **A URL read from the DOM reaches a form `action` only through `safeSameOriginUrl`**, which accepts a
  same-origin absolute path and nothing else: one `/` first, no `//` or `/\` after it, no whitespace (a tab
  inside `/<tab>/host` is dropped by the URL parser and would make it `//host`), and a parsed origin equal to
  the page's. The assignment goes through `assignFormAction`, which percent-encodes `"`, `<` and `>` (a URL parser encodes them anyway) before it sets the `action`; the replacement is also the one step CodeQL's `js/xss-through-dom` models as a sanitizer (`frontend/scripts/safe-url.test.mjs`, `:frontend:testSafeUrl`).
- **A script under its plain URL is revalidated.** `/js/**` answers `Cache-Control: no-cache`; only a
  content-hashed name answers `max-age=31536000, public, immutable`, so a module the scan missed is
  never held stale for a year.
- **The map is found by scanning**, not declared: the page template, `kernel/fragments/layout` and every
  fragment they include by a literal `~{template :: name}` reference are searched for module
  scripts. A module a page loads through a construct the scan cannot follow would be requested under
  its plain URL; there is none today.
- **`bank.js` is an entry module** that calls the `init…` functions of 16 modules in the order the
  former single function registered its document listeners (REQ-BANK-* behaviour, REQ-FE-005, REQ-FE-015
  unchanged).

**Acceptance**

- [x] 147 of 148 scripts are modules; the order of the document listeners, their handler bodies and the
  live-sync receivers of the split `bank.js` is identical to the former file's when recorded against a
  stub document (2026-10-12).
- [x] A rendered page carries the import map before its first module script, with the hashed URL of an
  imported bank module; every entry of a page's map equals the resource chain's URL for its key and is
  served; every page finds its own module scripts and renders exactly its import closure.
- [x] A module linked as a classic script, a classic script linked as a module, a module with a
  `defer`, an import outside the boundary and a cycle are each reported. The classic list cannot grow.
- [x] Every approved loader imports its target exactly once. An unlisted loader, another target, a
  duplicate call or a computed path fails the checks. The planner and starmap maps give their
  on-demand targets and transitive dependencies content-hashed URLs. The starmap's static imports
  reach neither the globe module nor three.js.
- [x] The import graph of the modules, registries left out, is identical before and after the move of
  the page seams into registries, so the modules evaluate in the old tag order (compared by script on
  the two revisions); the mission dialog, the order material removal and the catalogue table filter
  work through their hooks on the rendered pages under the real CSP.
- [x] A script under its plain URL answers `no-cache` with `Last-Modified`, under its hashed URL `immutable`,
  and a hashed name with a wrong hash answers 404.
- [x] The two rendered pages checked in a browser under the real CSP (`org-unit-bank`, `inventory-admin`)
  load every module without a violation or script error.

**Enforced by:** `ModuleScriptsTest`, `ModuleImportMapTest`,
`StaticResourceHandlerMappingTest#everyImportMapEntryIsTheContentHashedUrlAndIsServed`,
`StaticResourceHandlerMappingTest#aScriptIsImmutableOnlyUnderItsContentHashedUrl`,
`OrgUnitBankPageControllerMvcTest#orgUnitBank_rendersTheImportMapBeforeItsModuleScripts`,
`:frontend:testEslintBans`, `:frontend:lintJs` (`no-restricted-imports` per domain),
`InlineScriptLoadOrderTest` · **Code:** `kernel/layout/ModuleImportMap.java`,
`templates/kernel/fragments/head.html`, `module-ratchet.json` · **Related:** REQ-FE-018, REQ-FE-023,
REQ-FE-033, REQ-FE-034, ADR-0250, ADR-0484, ADR-0529

### REQ-FE-036 — A web handler leaves an unexpected failure to the central error mapping

Mutation failures are never converted into successful empty section results. A failed blueprint batch
returns its backend failure and leaves the browser's staging and dialog available. `krtFetch` awaits
both synchronous and asynchronous callbacks and reports a thrown/rejected callback through the
existing script-error channel. A successful write with a failed success callback returns
`ok: true, refreshFailed: true`, shows a saved/display-refresh-failed notice, releases the submitter
and never repeats persistence. Error callbacks suppress default error handling only after a
successful truthy result. Every confirmed backend fallback, including form-post feedback, cached
feature/catalogue reads, layout reads, shared mutation helpers and parallel completion callbacks,
passes direct and nested session loss to the central reauthentication mapping before publishing a
fallback. Expected non-authentication backend failures keep their existing status or local feedback.
Pure parsing, transport cleanup and deliberate logout/session maintenance catches remain local.

A backend failure is mapped once, by `BackendErrorMapper` (REQ-FE-029), and answered once, by
`GlobalExceptionHandler`. A handler in a `web` package does not map it a second time.

- **No local catch-all in an AJAX handler.** A JSON or fragment endpoint catches
  `BackendServiceException` only to relay it with `BackendErrorResponses.propagateBackendError` (or
  its own documented body), or not at all. It does not add a `catch (Exception …)` that turns every
  other failure into a bare `500` or `502`: such an arm also caught a
  `ReauthenticationRequiredException`, so the caller never got the `401` + `X-Reauthenticate` of
  REQ-SEC-012, and on an endpoint without its own backend arm it turned a backend `403`, `404` or
  `409` (an `OPTIMISTIC_LOCK` or `PESSIMISTIC_LOCK`) into a `500`/`502`. An unexpected failure
  reaches the global handler, which answers `500`; `krtFetch` shows the page's own error text for a
  `500` either way.
- **What stays local is a decision, not a default.** A broad catch in a `web` package is one of:
  a section fallback (one part of a page fails, the page still renders with the part empty or marked
  unavailable), a form-post fallback (a non-AJAX write flashes its error toast and redirects back),
  or a translation into another exception.
- **A section fallback goes through `SectionFallback`.** A page section whose backend call may
  fail without failing the page calls `kernel.web.SectionFallback.load(log, section, call, fallback)`,
  or `SectionFallback.run(log, section, work)` and marks the section unavailable when it answers
  `false`, instead of its own `catch (Exception …)`. The helper lets a
  `ReauthenticationRequiredException` through, also when it arrives wrapped, so a page GET with an
  expired session redirects to the login instead of rendering its sections' error banners. It lets
  a session gate's refusal (`SessionGateRefusalException`, REQ-SEC-028, ADR-0385) through the same
  way, so the page hands the member to the gate. It logs every other failure once and answers the
  fallback. A pure parse fallback (`Instant.parse`, `Long.parseLong`, `UUID.fromString`,
  `RoundingMode.valueOf`) catches its specific exception.
- **A custom fallback guards session loss and a session gate first.** A form-post fallback or a
  fallback with its own status/model contract calls `SectionFallback.rethrowHandOff(failure)` before
  logging or publishing feedback; it lets a lost session and a session gate's refusal through, the
  latter except on a gate's own page (ADR-0385). Every catch arm of a domain package whose caught
  type can hold the refusal makes that call its first statement, or catches more narrowly
  (`SessionGateHandOffArmTest`). The same guard applies inside
  `CompletableFuture.exceptionally` callbacks; nested wrappers never convert session loss or a
  gate's refusal into an unavailable counter or empty list. The AJAX relay `BackendErrorResponses`
  (`relay`, `propagateBackendError`, `withBackendStatus`) relays every other backend failure as
  `problem+json` or its status and lets these two through as well. The central
  `CompletionException` mapping delegates a joined failure to the same reauthentication response,
  because a future can wrap the signal again after its fallback callback propagates it, and a
  joined session gate's refusal to the gate's hand-off. Only code where a gate's refusal must not
  propagate keeps the reauthentication-only `SectionFallback.rethrowIfReauthenticationRequired`: a
  servlet filter, a gate's own status read, the error handler and the layout chrome
  (`LayoutContextLoader`, `OrgUnitContextAdvice`, `RememberedAnswer`), which also renders on the
  pages a gate leaves open.
- **A page reader is the place a page's section fallbacks live.** Where a page has section
  fallbacks, defaults or parallel loads, a per-domain page reader above the typed client reads it as
  one immutable record (ADR-0291; the job-order pages are the pilot, `JobOrderPageReader`). The
  reader owns the defaults, the `SectionFallback` calls with their existing section names and the
  parallel load, marks an unavailable part explicitly instead of with `null`, and lets a
  `ReauthenticationRequiredException` through; the controller only maps the record into the model and
  holds no `SectionFallback.load(…, null)` and no re-defaulting. A page with one plain call keeps
  calling the typed client.
- **The number only shrinks.** The broad catch clauses (`Exception`, `RuntimeException`,
  `Throwable`, alone or in a multi-catch) of every file in a `web` package are frozen per file in
  `frontend/src/test/resources/architecture/broad-catch-ratchet.properties`. A file above its count
  fails the build, and so does a file below it until the count is lowered.

**Acceptance**

- [x] The broad catch clauses of the `web` packages were classified on 2026-10-17: of 386, 53
  duplicated the central mapping and were removed — 43 AJAX arms after a `BackendServiceException`
  arm, four writes behind a page-local helper, and six endpoints without a backend
  arm that answered every failure with `500`/`502`. The other 333 are section fallbacks, form-post
  fallbacks, silent fallbacks and translations, and stay frozen. After the
  `SectionFallback` migration and the mission option lists reporting their failures
  (REQ-MISSION-030), 150 remain in 42 files.
- [x] A backend refusal on the frequency-type reorder, the sync-report purge, the announcement
  read, the inventory merge probe and the stock attribution keeps its status; a failure that is no
  backend refusal reaches the global handler.
- [x] A file with one broad clause more than frozen, and one with one less, each fail the ratchet; a
  narrow clause and an `…Error` type are not counted.
- [x] The section and silent fallbacks of the page controllers run through `SectionFallback`, and
  each migrated controller answers a page GET with an expired session with the redirect to
  `/oauth2/authorization/keycloak`.

- [x] The job-order order list, detail, create and item-edit pages read their backend data through
  `JobOrderPageReader`; `JobOrderPageReaderTest` stubs the typed client by method and
  `JobOrderPageControllerReaderTest` stubs the reader.

**Enforced by:** `BroadCatchRatchetTest`, `SectionFallbackTest`, `BackendFallbackReauthenticationTest`,
`MutationResponseHelperTest`, `JobOrderPageReaderTest`, the `…ReauthMvcTest` of each
migrated page controller, the controller tests of the changed handlers · **Code:**
`kernel/web/GlobalExceptionHandler`, `kernel/web/BackendErrorResponses`, `kernel/web/SectionFallback` · **Related:** REQ-FE-029,
REQ-SEC-012, ADR-0032

## Out of scope

- The per-area conversions themselves (one issue per area, #573–#582) — this spec is the contract
  they each satisfy, not the work list.
- Converting the sources to TypeScript, and the inline `<script>` blocks still in the Thymeleaf
  templates — the checker of REQ-FE-018 reads `.js` files only. See ADR-0125 and the archived
  [`TYPESCRIPT_MIGRATION_PLAN.md`](../archive/TYPESCRIPT_MIGRATION_PLAN.md).
- Switching the CSRF token repository to cookie-based, and adopting htmx or app-wide Alpine — all
  explicitly rejected in ADR-0012.
- Live-collaboration features beyond the section-refresh sync of REQ-FE-010/-015
  (operational-transform text co-editing, server-pushed conflict resolution). Cross-replica fan-out
  via Redis pub/sub moved **in scope** with REQ-FE-015 / ADR-0094, and cross-replica **presence
  dots** followed in #1237 / ADR-0126. The native app moved in scope with REQ-FE-019 / ADR-0143 for
  `changed` frames only — **editor presence stays web-only**, deliberately, because it is the one
  part of the socket that carries cross-user identity data.
- A server-side trigger interceptor that publishes `changed` from the mutation itself rather than
  from the client. Strictly better and strictly more expensive; unchanged as the not-taken option
  since ADR-0031, and REQ-FE-019's publish endpoint would become redundant rather than wrong if it
  ever lands.
- Backend business-logic changes beyond adding JSON proxy endpoints that reuse existing backend
  APIs/DTOs.

## Open questions

- None open. The transitional `MissionSubresource` alias was **removed** in #574; mission-detail now
  calls `krtFetch.write` through the `krtMissionWrite` seam the `krtPageSections.create` module
  returns, so `krt-fetch.js` carries no page-specific code.
- **Resolved (#574 → #589):** the mission core-edit form (`#mission-form`) is now in-place — it saves
  through the `updateMissionAjax` twin with inline field-error rendering (see REQ-FE-007 above), so
  the whole mission-detail page is reload-free. The classic `POST→redirect` stays the no-JS fallback.
- **Resolved (#575 → #591):** the refinery **screenshot-extract import** carve-out is closed — it now
  swaps the pre-filled create-form fragment in place via the `importExtractAjax` twin (see REQ-FE-005
  above), and `datetime-splitter.js` was made swap-safe in the process. The whole refinery surface is
  now reload-free.

### REQ-FE-037 - The default message bundle is derived from the canonical German source

`messages_de.properties` is the one manually maintained German bundle. `generateDefaultMessages`
copies it byte-for-byte into the generated `messages.properties` runtime resource before resources
are packaged or tested. Explicit German and unsupported-locale/default lookups resolve the same
values. The English key set, duplicate/missing-key checks and escaped-umlaut checks remain binding.
The generated output is build state, with declared inputs/outputs and configuration-cache support.

**Enforced by:** `MessageBundleConsistencyTest`, locale message coverage tests,
`generateDefaultMessages`; ADR-0369.

### REQ-FE-040 — A member is told when the tool is being updated, and the input stays

A release restarts the applications in one restart window (REQ-OPS-007), and the edge answers every
request in it with the maintenance page or its problem body (REQ-OPS-061). Every write goes through
`krtFetch`, so a save in the window already leaves the form on the page; what was missing is the
member knowing that, rather than reading "save failed" and reloading the page away.

- **The client recognises the window.** `krt-maintenance.js` takes a `502`, a `504`, and a `503`
  that carries the edge's `X-Basetool-Maintenance: 1` header or the
  `…/problems/maintenance` problem type as a maintenance answer. `krtFetch` hands every answer of a
  write and of a read to it, and a transport failure of either (not an abort) enters the mode as
  well. A `503` of the application itself, such as a backend refusal relayed by the frontend, is no
  maintenance answer.
- **One banner says so.** The mode shows one banner (`.alert.krt-maintenance-banner`,
  `role="status"`, `aria-live="polite"`) on the topmost layer, above an open dialog, centred below
  the header, where it covers no form's sticky action bar and no live-sync pill: the tool cannot
  be reached right now, usually because of an update; the input stays on the page; do not reload
  (`frontend.maintenance.*`, DE and EN). The edge's English `detail` is never shown. While the mode
  is on, error toasts stay silent: the banner is the explanation of every failure then. The page's
  own `onError` / `onNetworkError` hooks still run, so an optimistic control is still put back.
- **The tool says when it answers again.** While the mode is on, a probe asks `HEAD /favicon.ico`
  every 5 s plus up to 2.5 s of jitter, with `credentials: 'omit'` and `cache: 'no-store'`: a public
  static file the frontend serves itself, so the probe neither creates nor refreshes a session
  (ADR-0088) and opens no new public path. The first regular answer — of the probe or of any
  `krtFetch` request — switches the banner to "saving works again" and hides it after 8 s. The
  member can close the banner; the next failure shows it again. The end of the mode raises
  `krt:reachable` on the document, so a page can then tell what it had to keep to itself.
- **Nothing is resent.** A write that met the window is not repeated automatically: a `502` or `504`
  can hit a request the server already processed. The member saves again once the banner says so.
  A page whose repeated write would do harm says so in the page itself, not as a toast, for as long
  as that holds (the P4K import, REQ-P4K-122).
- **The page knows early.** The frontend closes every `/ws/sync` socket with `1012 Service Restart`
  before the web server's graceful shutdown (`LiveSyncRestartNotice`, a `SmartLifecycle` in the
  default phase) and refuses a new socket with the same code until it stops; `krt-live-sync.js`
  enters the mode on that code and reconnects as usual. An open page therefore shows the banner as
  the window opens, before the member presses save.

**Acceptance**

- [x] A maintenance answer (`502`, `504`, `503` with the header or the problem) and a transport
  failure enter the mode; a plain `503`, a `500` and an abort do not (`krt-maintenance.test.mjs`).
- [x] The banner shows the localized text on the topmost layer, error toasts stay silent while it
  is on, and a dialog that closes hands it back to the body.
- [x] The probe asks the favicon without a cookie, keeps waiting on a maintenance answer or a
  failure, and the first regular answer switches the banner to "back", raises `krt:reachable` and
  hides the banner after 8 s.
- [x] `krtFetch` hands each answer of a write and a read to the check and enters the mode on a
  transport failure; no write is resent.
- [x] The frontend closes every live-sync socket with `1012` ahead of the graceful shutdown and
  refuses new ones; the client enters the mode on `1012` and still reconnects
  (`LiveSyncWebSocketHandlerTest`, `LiveSyncRestartNoticeTest`, `LiveSyncCloseCodeWireParityTest`,
  `krt-live-sync.test.mjs`).
- [ ] On production, the next release shows the banner on open pages as the window opens and the
  "back" notice once the frontend answers.

**Enforced by:** `scripts/krt-maintenance.test.mjs` (`:frontend:testMaintenanceJs`),
`scripts/krt-live-sync.test.mjs`, `LiveSyncWebSocketHandlerTest`, `LiveSyncRestartNoticeTest`,
`LiveSyncCloseCodeWireParityTest`, `MessageBundleConsistencyTest` · **Code:**
`static/js/kernel/krt-maintenance.js`, `krt-fetch.js` (`get`, `send`), `toast.js`, `krt-modal.js`
(the hand-back), `krt-live-sync.js`, `kernel/livesync/LiveSyncRestartNotice`,
`LiveSyncSessionRegistry#closeAllForRestart`, `docker/edge/include/maintenance.conf` (the header).

### REQ-FE-041 — A form keeps unsaved input as a tab-scoped draft and offers it back

Nothing kept a member's unsaved input once the page went away: a reload in the restart window, the
re-authentication after an update, a phone browser discarding the background tab, an accidental
reload. The unsaved-changes guard (REQ-FE-024) only warns before a link. A form that opts in now
keeps its unsaved input as a draft in the tab's `sessionStorage` and offers it back (ADR-0411).

- **Opt-in.** A form carries `data-krt-draft="<form-key>"`, `data-krt-draft-version="<n>"` and the
  restore offer `kernel/fragments/draft-offer :: draftOffer`. Drafted are the refinery-order create
  (`refinery-order-create`), the three forms of the job-order create (`job-order-material-create`,
  `job-order-item-create`, `job-order-auec-create`), the mission create (`mission-create`) and the
  stock booking of the personal and the global stock (`inventory-input-own`,
  `inventory-input-global`), each only when its page creates, never on the edit page that reuses
  the template, and the edit forms (see *Edit forms*), each while the member may edit: the
  refinery-order detail form (`refinery-order-edit`), the mission form on the mission's edit pane
  (`mission-edit`), the member edit form (`member-edit`) and the six section forms of the profile
  (`profile-description`, `profile-rsi-handle`, `profile-payout`, `profile-blueprint-sharing`,
  `profile-name-withholding`, `profile-home-location`), and the create dialogs (see *Dialog
  forms*): the bank movement (`bank-movement`), the org-unit bank request
  (`org-unit-bank-request`), the supply need (`supply-need`, only while it raises a new need), the
  supply pledge (`supply-pledge`), the pledge from the Lager (`supply-lager-pledge`), the
  recorded donation (`supply-record`), the purchasing deal (`purchasing-deal`), the purchasing
  partner (`purchasing-partner`, only while it adds a new partner) and the mission's added
  participant, unit and finance entry (`mission-participant-add`, `mission-unit-add`,
  `mission-finance-add`), the job order's material and item handover (`job-order-handover`,
  `job-order-item-handover`) and the add-ship dialog of the own and the member hangar
  (`hangar-ship`, `member-hangar-ship`, only while it adds a ship) and the add-entry dialog of the
  personal inventory, own and admin (`personal-inventory-entry`, only while it adds an entry), and
  the operation create (`operation-create`) and the bank management's account create
  (`bank-account-create`), holder transfer (`bank-holder-transfer`) and grant (`bank-grant`).
- **Dialog forms.** A form in a dialog (`.krt-modal-overlay`) opts in the same way and needs no
  offer of its own. Its draft also records the opener whose click last opened the dialog (a
  button, a `data-modal-id` or a `data-trigger` control), as a hash of the opener's id, which a page script
  marking the bound control does not change, or, without an id, of its `data-*` attributes, which
  name its action and the context it primes the dialog with, such as the need it acts on; the
  context itself is never stored. The opener is the last such control clicked before the dialog
  opened, so a dialog that opens only after the page loaded its content is matched too. A form the
  guard does not track (`no-track`, as the bank and supply forms are) gets the draft mark
  `data-krt-draft-edited` on a trusted edit instead of the unsaved mark; only the drafts read it,
  so the leave warning and live sync stay as they are. A reload closes the dialog, so the page
  shows the offer below its page head and the tabs after it, where it shows its other notices (at
  the top of a page without a page head; `kernel/fragments/draft-offer :: draftDialogOffer`)
  and names the dialog; restore clicks the same opener, so the page opens and primes the dialog as
  it always does, and writes the draft once the dialog is open and done loading: a dialog that
  loads what it shows after it opened carries `aria-busy="true"` until it has, as the material
  handover does while it loads the order's inventory entries. A draft whose opener the page no
  longer has is dropped. Closing a dialog keeps its draft; a page that empties its dialog when it
  reopens it, as the supply dialogs do, drops the draft with that reset. A page that clears the leave
  warning when its dialog closes without saving, as the hangar does, calls
  `releaseUnsavedChanges(form)`: the form's unsaved mark becomes its draft mark (`keepAsDraft`), so
  the warning and live sync stop counting it and the draft stays; the cleared event carries
  `draftKept`, and a save still clears both marks and the draft. A dialog that both creates
  and edits turns its draft off while it edits (`setDraftKey`). Controls that switch others on,
  such as the bank dialogs' type, account and split toggle, are set first by
  `leadingControlsAdapter` (`krt-draft-lead.js`, registered in `bank/bank-drafts.js`), so the
  values go into enabled fields, as is the account create's type, which offers the org units that type
  may own; the supply need's adapter (`supply/supply-needs.js`) sets its job
  order again after the restored unit reset it. The mission's unit dialog sets its ship type first
  (`mission/mission-detail-actions.js`); its finance dialog keeps the income or expense choice of
  its segmented control, and its participant dialog keeps the typed name with the picked member,
  writing both without the events that would start a new member search
  (`mission/mission-detail-participants.js`, the search field skipped by the generic part). The
  job order's material handover rebuilds its rows (`rowCountAdapter`, minimum 0) before their
  entries and amounts are written; each row's quality tier and mission split are derived afresh
  from the restored entry and amount. The item handover's lines are named by their position in the
  order's items, so the generic part skips them and the adapter keeps each amount by its job-order
  item (`joborder/orders-handover-drafts.js`). The personal inventory's adapter
  (`personalinventory/personal-inventory.js`) keeps the typed location with the picked one and
  writes both without the input event that would start a new search; the type-ahead is skipped by
  the generic part. A choice the dialog loads only after it opened,
  without marking itself busy, such as the pledge's stock source, is not restored.
- **Edit forms.** An edit form marks its lock-version fields `data-krt-draft-base`. Its draft
  records their values as its base, apart from the snapshot, so no version is ever a restored field
  value. The key's page path names the entity, so two entities edited in one tab never share a
  draft. A form rendered with other versions still offers the draft, and the offer says that the
  entry was changed meanwhile and that a save refuses overlapping edits (`draft.offer.stale`).
  Restore writes the base back, so the save is checked against the versions the edits were made
  against: an untouched part saves, and a part a peer changed is refused by the optimistic lock
  (HTTP 409, the form's existing conflict handling) instead of being overwritten. The
  refinery-order detail's adapter (`refinery/refinery-order-edit-draft.js`) keeps the good id of
  each material row and the parts the member changed (REQ-REFINERY-029): restore matches the rows
  to the rendered goods by id, appends the rows the member added and drops the ones they removed,
  and `finish` marks exactly the changed parts, so the save writes no other part. The mission
  edit's adapter (`mission/mission-detail-tabs.js`) keeps which header sections (core, schedule,
  flags) differed from their rendered values (REQ-FE-014); its `finish` counts every other section
  as unchanged again, so the save writes only the sections the member changed, and its `reveal`
  switches to the edit pane, where the offer sits. The mission form marks its four versions as base
  only on the edit pane, so a mission create draft keeps matching. The member edit form has one
  version for all of it, so a peer's save meanwhile refuses any restored save; its adapter
  (`identity/member-edit.js`) only `reveal`s a tab that shows the form and, in `finish`, shows the
  second Staffel slot exactly while it holds a Staffel. Each profile section is a form of its own
  with its own draft and offer and needs no adapter: a restored section differs from its baseline,
  so the save bar picks it up. The description and the RSI handle share the user row's version, so
  a save of either meanwhile reports the other's draft as changed. The save bar clears the unsaved
  mark of each section it saved, so a later section's failure leaves no draft of a saved one.
- **A form that creates and edits.** The mission template editor (`mission-template-create`) is
  one form for a new and an existing template. It carries its key when the page loads, and
  `setDraftKey` turns its draft off while it edits and on again when it opens blank or from a
  mission. Turning it off withdraws a standing offer and keeps the stored draft, which the next
  blank editor offers again.
- **Storage and key.** `sessionStorage` only: a draft survives a reload and the maintenance-page
  round trip in the same tab and is gone when the tab closes, so nothing stays behind on a shared
  device. The key is `krt-draft:` plus the member scope, the active org-unit context, the form key
  and the page path. The member scope is `draftScope`, the first 32 hex characters of a SHA-256 of
  the identity provider's subject (`DraftScopeAdvice`), never a name or an e-mail address; it stays
  the same across sessions, so a draft survives a re-authentication. A page drops every draft of
  another member scope when it loads.
- **What is stored.** The values of the form's visible, enabled, editable controls with a name or
  an id, while the form holds unsaved edits (the mark of REQ-FE-024), 400 ms after the last edit or
  row change and at once when the page is hidden. Never stored: hidden fields, passwords, file
  inputs, the CSRF token, any `version` field, read-only and disabled controls, and controls inside
  `data-krt-draft-skip`. A searchable combobox keeps its value, label and option metadata
  (`selection()`), so it is restored without a lookup.
- **Rows.** A form with script-built rows registers a `KrtDraftAdapter` (`registerDraftAdapter`)
  whose part is stored with the draft and restored before the values. Rows that differ only in
  number use `rowCountAdapter` (`krt-draft-rows.js`): the refinery goods rows and the job-order
  material rows; optional rows pass `minimum: 0`, as the stock booking's job-order and mission
  allocation rows do. The stock booking's adapter also keeps the catalog mode (material or item)
  and selects it first, because the other mode's fields are disabled, and then the number of its
  entries (REQ-INV-073, `minimum: 1`). The job-order item lines
  load their blueprints and derived materials after the item is picked and link a sub-assembly to
  its parent line, so the generic part skips them (`data-krt-draft-skip`) and their adapter
  (`joborder/order-item-drafts.js`) keeps each line's item and label, blueprint, amount, quality
  per derived material and the position of its parent, and rebuilds the lines through the page's
  line builder with fresh client line ids. The mission create's adapter
  (`mission/mission-create-draft.js`) keeps the planning rows of each section (objectives, steps,
  units, frequencies; skipped by the generic part, as is the template picker, which would open the
  apply dialog) and the applied template with its revision; a revision that changed meanwhile is
  refused on save as stale (`MISSION_TEMPLATE_STALE`), as for a fresh form. Its `finish` hook
  restores that link after the values, because the restored owner's `change` clears it. Both
  mission adapters read every row through `draftValues()` of `mission/mission-planning-rows.js`:
  its field values and the texts it shows, such as the hint „Typ nicht wählbar: …" of a unit that
  left out a ship type missions refuse (REQ-MISSION-036, REQ-MISSION-037), so a restored row shows
  the same hint; the create's payload reads `values()`, the field values alone. The
  template editor's rows repeat their field names, so the generic part skips them and its adapter
  (`mission/mission-template-editor.js`, `mission/mission-template-draft.js`) keeps the shown parts
  and the rows of each section, then shows those parts and rebuilds the rows.
- **Several forms on a page.** The page offers its drafts once `DOMContentLoaded` fires, after its
  module scripts registered their adapters. The first offer of a page asks its adapter to
  `reveal` the form: the job-order create switches to the order kind of the offered draft, and the
  mission templates page opens its blank editor, hidden until then.
- **Offer and restore.** A pristine form with a stored draft of its schema version shows the
  offer (`.alert.alert-info`, no native dialog): *Wiederherstellen* / *Verwerfen*. Following the
  design system's action hierarchy, *Wiederherstellen* is an outline button (`.btn-outline`) with
  the `reset` icon and *Verwerfen* a ghost text button, so the form's own filled CTA stays its one
  primary action. Restore rebuilds
  the rows, writes the values and raises `input` and `change` on each, which arms the
  unsaved-changes guard and updates the derived displays; the adapter's optional `finish` then
  completes what those announcements reset. A draft of another version is dropped.
  An edit or a submit before the member chooses withdraws the offer and drops the stored draft;
  no draft is written while the offer stands.
- **Clear.** The draft goes with its form's unsaved or draft mark (`krt:unsaved-cleared`: a
  successful save, a reset, `resetUnsavedChanges()`), with *Verwerfen*, with a fragment swap that replaces the form,
  and on a logout, which removes every draft of the tab and stops further writes. A swap that
  replaces a form whose offer still stands, such as a peer's live update, offers the draft again on
  the new form with a fresh version comparison.

**Acceptance**

- [x] A reload of a half-filled refinery-order create offers the input back, rows included, and
  restores it exactly; the save then removes the draft.
- [x] A reload of a half-filled job-order create does the same for the material form; an item draft
  switches the page into item mode and restores its line with the derived material's quality.
- [x] A reload of a half-filled mission create restores its fields, schedule and planning rows; the
  save then removes the draft.
- [x] A reload of a half-filled stock booking restores its fields and allocation rows; the booking
  then removes the draft.
- [x] A reload of a half-built new mission template opens the editor with the offer and restores
  its parts and rows; the save then removes the draft, and an existing template opened for editing
  shows no offer and writes no draft.
- [x] A restored mission create or new-template draft shows the hint „Typ nicht wählbar: …" on each
  unit that left out a ship type missions refuse, and the create's payload carries no hint
  (`mission-planning-rows-draft.test.mjs`).
- [x] A reload of a half-edited refinery order offers the edits back when nobody else changed it;
  the save then removes the draft.
- [x] When a peer saved meanwhile, the offer says so, and saving the restored edits ends in the
  existing conflict handling (HTTP 409), never in a silent overwrite.
- [x] Drafts of two entities edited in one tab stay apart.
- [x] A reload of a half-edited mission shows the edit pane with the offer; after a peer's save to
  another header section, the restored save keeps both changes; after a peer's save to the same
  section, it is refused with HTTP 409.
- [x] A reload of a half-edited member offers the edits back; after a peer's save meanwhile, the
  restored save is refused with HTTP 409.
- [x] A reload of the profile offers each edited section back and no other; after a save of the
  shared user row meanwhile, the restored description save is refused with HTTP 409.
- [x] A reload of a page with a half-filled create dialog offers the input on the page; restore
  opens the dialog through its opener and fills it, the booking removes the draft, closing the
  dialog keeps it and a discard drops it; the leave warning stays off for an untracked dialog.
- [x] The supply need and pledge dialogs do the same; the need's edit mode keeps no draft.
- [x] The purchasing partner dialog does the same and keeps no draft while it edits a partner.
- [x] The mission's finance dialog comes back with its expense choice, its participant dialog with
  the typed name, and adding the participant removes the draft.
- [x] The job order's material handover comes back with its rows once its inventory entries are
  loaded, the item handover with its amounts, and each save removes the draft.
- [x] The hangar's add-ship dialog closed with its close button keeps its draft, comes back after a
  reload, and the save removes the draft; editing a ship keeps no draft.
- [x] The personal inventory's add-entry dialog comes back with its picked location, and the save
  removes the draft.
- [x] The operation create dialog comes back with its fields, and the save removes the draft.
- [x] The bank's account create comes back with its type and org unit, and the save removes the draft;
  the holder transfer comes back with both holders.
- [x] No hidden field, CSRF token, `version`, password or file input is ever written to storage.
- [x] A successful save, a discard and a logout remove the draft.
- [x] Another member signing in in the same tab is never offered the draft.

**Enforced by:** `scripts/krt-drafts.test.mjs` (`:frontend:testDraftsJs`),
`scripts/unsaved-changes.test.mjs` (`:frontend:testUnsavedChangesJs`),
`scripts/order-item-drafts.test.mjs` (`:frontend:testOrderItemDraftsJs`),
`scripts/mission-create-draft.test.mjs` (`:frontend:testMissionCreateDraftJs`),
`scripts/mission-template-draft.test.mjs` (`:frontend:testMissionTemplateDraftJs`),
`scripts/mission-planning-rows-draft.test.mjs` (`:frontend:testMissionPlanningRowsDraftJs`),
`scripts/refinery-order-edit-draft.test.mjs` (`:frontend:testRefineryEditDraftJs`),
`DraftScopeAdviceTest`, `RefineryOrderCreateE2eTest#reloadOffersTheUnsavedInputBackAndTheSaveRemovesIt`,
`JobOrderCreateDraftE2eTest`, `MissionCreateE2eTest#reloadOffersTheMissionDraftBackWithItsPlanningRows`,
`InventoryOperationsE2eTest#einbuchenDraftComesBackAfterAReloadAndTheBookingClearsIt`,
`MissionTemplateEditorE2eTest#reloadOffersTheTemplateDraftBackWithItsPartsAndRows`,
`RefineryOrderEditDraftE2eTest`, `MissionEditDraftE2eTest`, `MemberEditDraftE2eTest`,
`ProfileDraftE2eTest`, `BankDialogDraftE2eTest`, `SupplyDialogDraftE2eTest`,
`PurchasingDialogDraftE2eTest`, `MissionDialogDraftE2eTest`, `JobOrderHandoverDraftE2eTest`,
`HangarDialogDraftE2eTest`, `PersonalInventoryDialogDraftE2eTest`, `OperationDialogDraftE2eTest`, `BankManageDialogDraftE2eTest`,
`MessageBundleConsistencyTest` ·
**Code:** `static/js/kernel/krt-drafts.js`, `krt-draft-store.js`, `krt-draft-snapshot.js`,
`krt-draft-rows.js`, `krt-draft-flags.js`, `krt-draft-dialog.js`, `krt-draft-lead.js`,
`krt-unsaved-marks.js` (draft mark), `krt-searchable-select.js` (`selection`),
`kernel/fragments/draft-offer.html`, `kernel/fragments/sidebar.html` (`data-krt-draft-scope`),
`kernel/layout/DraftScopeAdvice`, `refinery/refinery-orders-create.js`, `joborder/orders-create.js`,
`joborder/order-item-drafts.js`, `mission/mission-create.js`, `mission/mission-create-draft.js`,
`mission/mission-planning-rows.js` (`values`, `draftValues`), `mission/mission-draft-rows.js`,
`mission/mission-templates.js`, `mission/mission-template-editor.js`,
`mission/mission-template-draft.js`, `mission/fragments/mission-template-editor.html`,
`inventory/inventory-input.js`, `inventory/inventory-input.html`,
`refinery/refinery-orders-details.js`, `refinery/refinery-order-edit-draft.js`,
`refinery/refinery-orders-details.html`, `mission/mission-detail-tabs.js`,
`mission/mission-detail.html`, `identity/member-edit.js`, `identity/member-edit.html`,
`identity/profile.js`, `identity/profile.html`, `bank/bank-drafts.js`, `bank/bank.js`,
`bank/fragments/bank-movement-modal.html`, `bank/fragments/org-unit-bank-views.html`,
`supply/supply-needs.js`, `supply/needs.html`, `supply/incoming-donations.html`,
`supply/fragments/pledge-modal.html`, `supply/fragments/lager-pledge-modal.html`,
`purchasing/purchasing-partners.js`, `purchasing/partners.html`, `purchasing/deals.html`,
`mission/mission-detail-participants.js`, `mission/mission-detail-actions.js`,
`joborder/orders-handover-drafts.js`, `joborder/orders-detail.js` (`openHandoverModal`),
`joborder/orders-detail.html`, `kernel/unsaved-changes.js` (`releaseUnsavedChanges`),
`hangar/hangar.js`, `hangar/member-hangar.js`, `hangar/hangar.html`, `hangar/member-hangar.html`,
`personalinventory/personal-inventory.js`, `personalinventory/personal-inventory.html`,
`personalinventory/admin/personal-inventory.html`, `operation/operations-index.html`,
`bank/bank-manage.html`, `bank/bank-grants.html` ·
**ADR:** ADR-0411 · **Related:** REQ-FE-014, REQ-FE-024,
REQ-FE-040, REQ-REFINERY-029

### REQ-FE-042 — An open page offers a reload once a release replaced its version

A release replaces the frontend while pages stay open. An open page keeps the scripts it loaded
(content-hashed, immutable module URLs, REQ-FE-035) and goes on pulling markup and JSON of the new
version into them through fragment swaps, section refreshes and writes, which can break where the
two versions disagree. The page notices the new version and offers a reload; it never reloads by
itself (issue #3736, option 2).

- **The build.** The frontend names the running build by an opaque identifier — the first 16 hex
  digits of the SHA-256 of the build's `version` and `time`, or `dev` without build info
  (`AppBuildId`) — on every answer as `X-Basetool-Build` (`AppBuildHeaderFilter`: pages, fragments,
  JSON and static files alike). A layout page names the build it was rendered with in
  `<meta name="krt-app-build">`. Neither names the version, which the layout shows to a signed-in
  caller only (REQ-UI-026, ADR-0424); the build time makes the identifier unguessable from the
  public release list.
- **The check.** Every answer `krtFetch` reads or writes, and the answer of the maintenance probe
  (REQ-FE-040), goes past `servesAnotherVersion` (`krt-app-version.js`): an answer whose build
  differs from the page's, both known, means a release replaced the page's version. A page without
  the meta tag, or an answer without the header, offers nothing.
- **The notice.** The maintenance banner (REQ-FE-040) shows a third state, *updated*: "Das
  Basetool wurde aktualisiert. Du kannst wie gewohnt speichern; lade die Seite neu, wenn du fertig
  bist." in the info tint, with *Neu laden* (an outline button with the `reset` icon, the notice's
  one suggested action) and the close button. When the answer that ends a restart window comes
  from another version, it takes the place of the *back* notice; otherwise it appears with the
  first answer of the new version. It stays until the member reloads or closes it; once closed, it
  does not come back on that page.
- **No automatic reload.** A reload the page started by itself would drop state that lives outside
  forms: the scroll position, an open dialog, filters and search text that are not in the URL. The
  member reloads when done; a drafted form comes back through REQ-FE-041.

**Acceptance**

- [x] Every answer of the frontend carries `X-Basetool-Build` with the running build's opaque
  identifier, `dev` without build info, and never the version (`AppBuildHeaderFilterTest`,
  `AppBuildIdTest`).
- [x] An answer from another version shows the notice with *Neu laden*, which reloads the page; the
  same version, a missing header or a page without a version show nothing; a closed notice stays
  closed (`krt-maintenance.test.mjs`, `AppVersionNoticeE2eTest`).
- [x] A restart window that ends on another version shows the notice instead of the back notice,
  and nothing hides it by itself.
- [ ] On production, an open page shows the notice after the next release.

**Enforced by:** `scripts/krt-maintenance.test.mjs` (`:frontend:testMaintenanceJs`),
`AppBuildHeaderFilterTest`, `AppBuildIdTest`, `AppVersionAdviceTest`, `AppVersionNoticeE2eTest`,
`MessageBundleConsistencyTest` · **Code:** `kernel/layout/AppVersion`, `kernel/layout/AppBuildId`,
`kernel/layout/AppVersionAdvice`, `kernel/web/AppBuildHeaderFilter`,
`kernel/fragments/head.html` (the meta tag and the texts), `static/js/kernel/krt-app-version.js`,
`krt-maintenance.js` (`offerReload`, the *updated* state), `static/css/kernel/styles.css` ·
**Related:** REQ-FE-001, REQ-FE-035, REQ-FE-040, REQ-FE-041

> **Doc type:** Living spec — kept in sync with `main`. Last reviewed: 2026-12-23.
> **Owner area:** MISSION/UI · **Related ADRs:** [ADR-0044](../adr/0044-mission-ablauf-procedure-steps.md),
> [ADR-0057](../adr/0057-mission-goals-classified-ordered-children.md)

# Mission detail page — tab layout (Variante B)

The detail header offers **Save as template** to planners with template management reach in the
active context. It opens the common editor with the mission's reusable plan
([REQ-MISSION-036](mission-templates.md#req-mission-036---start-a-template-from-a-readable-mission)).

## Context & goal

The mission detail page (`/missions/{id}`) uses the **tab layout (Variante B)** approved in the
DAS KARTELL design system. The binding sources are this spec and the canonised components in the
design-system submodule's `krt-components.css` (`.tab-nav`, `.facts-bar`, `.krt-modal*`,
`.person-row`, `.drop-zone`, `.chip-select`), described in its README section "Mission page (tabs,
modal, assign board)" and shown on the specimens `components/TabNav/`, `components/Modal/` and
`components/AssignBoard/` (`preview.html` each) under `.claude/skills/das-kartell-design/`.

The rebuild is a **pure presentation restructure**: every backend contract (endpoints, DTOs,
optimistic-locking versions) and every permission gate of the previous panel layout is preserved.

## Requirements

### REQ-MISSION-004 — Tab structure, deeplink, and state

The detail page renders a sticky head on the page-head pattern of REQ-UI-027: the back link
„← Einsätze" as eyebrow, the mission name as `h1#mission-title`, the owning-squadron badge and a
translated `.status-badge` (`#mission-status-badge`), and in `.page-actions` a ghost „Bearbeiten"
(`#mission-edit-btn`, only with `canEdit` or `canManageManagers`), the page's one filled CTA
„Anmelden" (`#add-participant-btn`) and, for ADMIN, the „⋯" overflow menu holding „Einsatz
löschen …". Below it a high-signal `.facts-bar` and a `.tab-nav` with three tabs. The facts bar (#818 follow-up) shows
icon-led facts at larger type — TS meeting time (headset), server join = planned start (clock),
planned end (clock), the Treffpunkt (map pin, only when set — REQ-MISSION-013), the leader (user —
the Einsatzleiter with the owner fallback, REQ-MISSION-013) and a combined participants fact (users)
that folds the checked-in count into the registered count (`registered · N eingecheckt`). The three time facts
show **time only** (`data-format="time"` on the `.krt-local-dt` span, localised client-side); the
full date stays in the Übersicht details. The standalone
finance-total fact was dropped (it stays on the Finanzen tab). Its `#facts-ts` /
`#facts-planned-start` / `#facts-planned-end` / `#facts-leader` / `#facts-registered` /
`#facts-checked-in` ids are patched in place by the overview / crew / party-lead live-update
handlers (carried on `#overview-head-meta` + `#crew-count-meta`) so a peer's schedule, party-lead
or check-in change never leaves the bar stale (REQ-FE-010). The three tabs, plus the edit mode:

1. **Übersicht** — read-only landing tab, re-split per the final Einsatz design (owner decision
   2026-06-27, superseding the 2026-06-11 consolidated single-`.kv-list` layout; the column sides were
   swapped and a "Ziele" box added by the REQ-MISSION-019 goals change). Two columns of stacked
   panels: **left** = a "Ziele" box (the structured, classified mission goals grouped Hauptziel →
   Nebenziel → Nicht-Ziel, REQ-MISSION-019), the read-only **Ablauf** checklist (REQ-MISSION-009), a
   "Teilnehmer" attendance meter (registered count + a checked-in progress bar derived from
   `checkedInParticipants/registeredParticipants`) and a "Kalender" open card; **right** = "Mission auf
   einen Blick" (planned/actual times, meeting time, `Treffpunkt`, operation, internal chip, party lead
   as a `.kv-list`, plus the caller's personal participation chip — the former single short objective
   `Ziel` row was removed, replaced by the Ziele box), "Weitere Leads" (the leadership-position rows)
   and "Funk" (the dynamic frequencies — the central, unit-less frequencies that carry a value, then
   the custom mission-specific frequencies (REQ-MISSION-014), followed by the per-unit frequencies of
   the units that have one, each unit row tagged with a muted "Einheit" qualifier; central types
   without a value and units without a frequency are omitted and the whole panel collapses when
   nothing is set, #816). The long **Markdown**
   description moves into a collapsible gray-card `<details class="more" open>` below the grid — the same
   `--color-bg-dark-gray` panel surface as the other overview cards (owner request 2026-06-27, #818
   follow-up), **expanded by default** (owner request 2026-07-01) so the briefing is visible without a
   click, with a chevron that flips on open, replacing the former bare `hud-details` summary that
   sat directly on the flat page background (member+ gate unchanged; rendered
   server-side via the `@markdown` bean — raw HTML escaped, unsafe link protocols stripped, so
   `th:utext` never emits user-controlled markup; the same renderer feeds the home-page mission
   tiles, REQ-MISSION-012). The `#overview-actual-start` / `#overview-actual-end` / `#overview-party-lead` ids and the
   `freq-value-display` markers are preserved so the schedule / party-lead / frequency live-update
   patches keep working; because the Funk panel now also omits empty entries (#816), setting a
   central frequency additionally re-renders the overview section in place
   (`krtRefreshMissionSection('overview')`, not just a peer notify) so a first-ever value surfaces a
   fresh row, and every unit add/edit/delete refreshes `['crew','overview']` so the per-unit Funk
   mirror tracks the board (REQ-FE-010). The Wirtschaft jump card is dropped (the Finanzen tab is one click away). The
   page content is capped at 1800px — 1.5× the app's regular `--content-max` (1200px), because the
   board and finance grids carry side-by-side columns (owner decision 2026-06-11).
2. **Teilnehmer & Einheiten** — the crew board (REQ-MISSION-005).
3. **Finanzen & Auszahlung** — four KPI tiles (`.kpi-grid` of `.kpi-total`: Gesamtergebnis,
   Einnahmen, Ausgaben, Je Anteil) over two `.card--flush` lists — the finance ledger (member+ gate
   unchanged, the tab's one CTA „Finanzeintrag hinzufügen" in its card head) and the payout table
   with participation % — both `.data-table--stack` with an `.empty-state` when empty, and the
   Wirtschaft `<details>` sections (data-present gate). The
   former public / authenticated-only splits went with the anonymous tier (ADR-0159): every viewer
   is a signed-in member. The KPI tiles' totals come from a single
   aggregate endpoint (`GET /api/v1/missions/{id}/finance-entries/summary`, same member+ /
   `canSeeMission` gate as the ledger), and the ledger table is fetched as a bounded page rather than
   loading every entry — so a live-update finance render costs one small query, not a full-ledger
   load-all (ADR-0078). The Wirtschaft `<details>` refinery/inventory lists are **no longer embedded
   in the mission DTO** (#1138): they are fetched with the rest of the finance section from
   `GET /api/v1/refinery-orders?missionId={id}` and `GET /api/v1/inventory/allocations?missionId={id}` (both
   member-gated), so the hottest mission GET no longer drags an unbounded, recursive economy payload.
4. **Edit mode** (`#pane-verw`, formerly the „Verwaltung" tab; REQ-UI-027: tabs show views only) —
   role-gated (`canEdit` or `canManageManagers`), not rendered otherwise, and entered through the
   head's „Bearbeiten" (`aria-pressed` while active) instead of a tab; „Fertig" in its own head bar
   or any tab leaves it. The left column is the mission **details** form as a `.form-layout.card`
   with numbered sections **1 · Einsatz** (name, status as a four-option `.segmented`, operation,
   Treffpunkt, description, calendar link), **2 · Zeitplan** (meeting time, planned and actual
   start/end) and **3 · Sichtbarkeit** (internal as a `.krt-switch`), disabled as a whole for a caller
   without `canEdit`, and its one CTA „Änderungen speichern" in a `.form-actions--sticky`; the right
   column stacks four cards in the order **Ziele → Ablauf → Organisation → Verwaltungsrechte** (owner
   decision). "Organisation" holds the party lead, the typed
   "Frequenzübersicht" (per-mission values for the global "Frequenztypen"; each type with a value
   offers edit and delete, and a deleted value removes the type's row via the generic
   `DELETE …/missions/{id}/frequencies/{freqId}`, after which the type shows without a value in the
   editor and drops out of the overview "Funk" panel) and the custom
   "Weitere Frequenzen" editor (REQ-MISSION-014). "Verwaltungsrechte" carries owner & manager
   administration and the **owning-org-unit reassignment** control ("Verantwortliche Einheit" — re-homes
   the mission to a different Staffel/SK/Bereich/OL or to ownerless; REQ-ORG-018); the delete
   action (ADMIN only) sits in the head's overflow menu. The reassignment select offers the caller's assignable org units plus "Keine";
   saving it swaps the `#mission-mgmt-results` panel in place and repaints the sticky-head
   owning-squadron badge without a reload (REQ-FE-001).

The active tab synchronises with a `?tab=` URL parameter (`ueb|crew|fin`, and `verw` for the edit
mode); `?tab=` takes precedence over `#tab=`, then a server-side validation-error hint (re-renders
land in the edit mode), then the last view from `localStorage`, then `ueb`. Browser back/forward
re-applies the URL state. Tabs use the WAI-ARIA tabs pattern (`role="tablist"/"tab"/"tabpanel"`,
`aria-selected`, arrow-key navigation); in the edit mode no tab is selected and the last view's tab
stays focusable. Leaving the edit mode with unsaved form input asks for confirmation.
The create page (`/missions/new`) renders the page head „← Einsätze / Neuer Einsatz" and the details
form without tabs; it additionally carries the optional create-time sections **4 · Ziele** and
**5 · Ablauf** and the CTA „Einsatz anlegen", and on a successful create lands the user in the new
mission's edit mode (`?tab=verw`, REQ-MISSION-015).

Amended 2026-10-03 (website overhaul phase 3): the head moved onto the page-head pattern with
„Bearbeiten", „Anmelden" and the „⋯" menu; the fourth tab „Verwaltung" became the edit mode behind
„Bearbeiten" (an old `?tab=verw` link still opens it); the Finanzen tab shows KPI tiles over two
lists instead of the summary strip; the details form is a numbered `.form-layout`. Guarded by
`MissionDetailPatternRenderTest`, `MissionTabsMockupCheckE2eTest` and
`MissionDesignFixesCheckE2eTest`.

The fourth tab „Loadouts" stands beside them for the circle of the mission (REQ-MISSION-039).

### REQ-MISSION-033 — The mission head is compact on the phone class

On the Smartphone class (`width <= 768px`, REQ-UI-009) the mission head must not hold the reading
area hostage. From the Tablet class up the whole head (page head, facts bar, tabs) stays sticky as
REQ-MISSION-004 describes; on the phone:

- **The head scrolls away; the tabs stay.** The page head and the facts bar scroll with the content.
  The tab dock `#mission-head-dock` (holding the `.tab-nav`) stays pinned below the site header, also
  while that is higher because it holds the bar of a running flight (REQ-TRADE-164). The offset is
  `--krt-header-height`.
- **A condensed mini bar takes over once the dock is pinned.** `#mission-head-mini` shows the mission
  name, its status badge and an icon-only „Anmelden" that triggers `#add-participant-btn`. It overlays
  the strip directly above the dock, so showing or hiding it never shifts the page. The name is cut to
  one line; tapping it scrolls back to the top, where the full name is shown. The bar also
  follows a site header that grows or shrinks while the page is at rest. It mirrors
  `#mission-title` and `#mission-status-badge`, so a live update of either reaches it too
  (`mission-detail-head.js`).
- **The facts bar is one line.** Its labels are hidden visually but kept for screen readers and as a
  `title`. Server join and end read as one range („20:00–22:00"). The bar scrolls sideways instead
  of wrapping.
- **Compact actions and tabs.** „Bearbeiten" shows only its icon (the label stays for screen
  readers). The tabs keep one row that scrolls sideways and use their short labels
  (`mission.tab.crew.short`, `mission.tab.finance.short`).

Guarded by `MissionDetailPatternRenderTest`, `:frontend:testMissionDetailHeadJs`,
`MissionPhoneHeadE2eTest` and, with a running flight, `TradeFlightE2eTest`.

### REQ-MISSION-038 — Nothing scrolled into view lands under the pinned head or the save bar

What the page brings into view lands in the free band between its pinned areas. This covers a
control reached by keyboard focus (WCAG 2.4.11 Focus Not Obscured), a `scrollIntoView` and a click
that has to scroll first, such as „Wiederherstellen" of the draft offer (REQ-FE-041).

- **Top.** The pinned head is reserved: the whole head from the Tablet class up, and on the phone
  class the tab dock with the mini bar (REQ-MISSION-033).
- **Bottom.** The fixed footer or the phone's tab bar is reserved, plus the edit form's sticky save
  bar. That is the root's own reservation (REQ-UI-041).
- **Mechanism.** The page sets the top as the root's `scroll-padding-top`. `mission-detail-head.js`
  publishes only border-box heights, through a `ResizeObserver`: `--mission-head-height` and
  `--mission-dock-height`. The page stylesheet adds the site header and, on the phone class, the
  mini bar. No position is read in script, so a stylesheet that applies after the script has run
  cannot leave the padding stale.
- **Focus.** WebKit reveals a focused text field by its inner text box, so the field's own padding
  can stay under a pinned area (REQ-UI-041). So a keyboard-focused (`:focus-visible`) control of
  the tab panes that a pinned area covers is scrolled into the free band. Controls inside a dialog
  are left alone.

Guarded by `MissionPinnedAreasScrollE2eTest` (each alignment and focus, desktop and phone, with
`ScrollClearance`) and
`MissionEditDraftE2eTest` (the draft of a mission whose name wraps the head is restored starting
from the end of the page).

### REQ-MISSION-005 — Crew board replaces the assign-crew modal (same backend)

Participants and units render as an assign board: a "Ohne Einheit" pool plus one open
`.drop-zone` per unit (units have **no fixed size**). Assignment works via drag & drop **and** a
click fallback (select person → click target) **and** keyboard (rows and zones are focusable;
Enter/Space selects and assigns) — all three drive the **existing** crew endpoints
(`POST/PUT/DELETE …/units/{u}/crew[/{c}]/ajax`); a drop equals the action of the former
"Crew zuweisen" modal. Moving between units is remove + add; dropping on the pool removes the
assignment. Releasing a drag **outside every `.drop-zone`** (over no unit and not over the pool)
also removes the unit assignment — the participant falls back into "Ohne Einheit", so a row deep in
a long board can be unassigned by dragging into empty space without scrolling to the pool; a pool
row dragged into empty space is a no-op. While a crew row is being dragged, holding the pointer
near the **top or bottom edge of the visible page auto-scrolls the page** (speed eases with depth
into the edge band) so units scrolled out of view stay reachable as drop targets; the scroll stops
on drop / drag-end. Both edges are those of the **band the site chrome leaves free**
(`krt-free-band.js`, REQ-UI-041), not the viewport's: the top edge is the bottom of the site header
and the pinned mission head (on a phone, of its tab dock, REQ-MISSION-033); the bottom edge is the
top of the phone tab bar (REQ-UI-026), of the fixed footer or of a sticky save bar above them,
whichever is shown. So each 72 px zone lies over page content, a zone the chrome covers scrolls out
from under it, and a pointer over the chrome itself scrolls at full speed. A touch drag **released
above the top edge or below the bottom edge is cancelled**: it neither assigns nor unassigns,
because the chrome hides whatever lies beneath it.

**The board's labels name the click path first, because the drag path does not exist on touch**
(#1936). Mobile browsers do not synthesise HTML5 drag events from touch input — a long press on a
person row raises the browser's own context menu instead — so zone hints that read "Teilnehmer
hierher ziehen" left a phone user with no visible way to assign anybody at all, while the click
fallback had worked the whole time and nothing on screen said so. Each zone therefore renders a
two-state `.drop-hint`: `.hint-idle` states the click path ahead of the drag one and then what the
zone means ("Teilnehmer antippen, dann hierher tippen — oder hierher ziehen. Beliebig viele,
Funktion frei wählbar." / "… Entfernt die Zuweisung zur Einheit."), and `.hint-armed` replaces it
with the short call to action ("Hier tippen, um zuzuweisen" / "… um die Zuweisung zu entfernen")
for as long as a participant is selected. The zone **holding** the selection keeps its
idle text, because dropping a person where they already are is the one case `moveParticipant`
refuses. The swap is driven by CSS alone —
`#crew-board-results:has(.person-row.is-selected) .drop-zone:not(:has(.person-row.is-selected))` —
deliberately **not** by a state class the board's JS parks on the wrapper: the board replaces its
own `innerHTML` on every crew mutation, and a class that outlives the selection it described is a
defect `:has()` cannot have. The section legend leads with the same click path, and each zone's
`aria-label` is built from the idle hint, so the announced instruction and the visible one are the
same sentence.

**A person row never clips or overlaps its own content.** The name block (name, org-unit badges,
desired and planned function, note mark) keeps at least 12rem and wraps instead of truncating; when
the function select and the row actions do not fit beside it, they wrap onto a second line of the
row, aligned right. On a phone every participant's name, badges and wishes stay fully readable, in
the pool and in a unit alike.

**Touch and pen drag the board through Pointer Events, behind a press-and-hold** (#1936,
[ADR-0191](../adr/0191-touch-drags-the-crew-board-through-pointer-events.md)). `pointerdown` with a
`pointerType` other than `mouse` starts a press; **320 ms** of a stationary finger arms the drag
(the row takes `.is-touch-dragging`), and travel beyond **12 px** before that cancels it, so a swipe
still scrolls a board whose rows cover most of its surface. While armed, the zone under the finger
is found by `elementFromPoint` — the pointer is captured by the row, so the event's own target is no
guide — and takes `.is-over`; the same edge auto-scroll band applies. Release drives the **same**
`moveParticipant` as the mouse path, so unit → unit, drop on the pool and release-over-no-zone all
behave identically, and the click the browser emits after the drag is swallowed rather than acted
on. The mouse keeps the native HTML5 implementation untouched.

The platform's own long-press behaviour is suppressed in four places, none of which is sufficient
alone: `user-select: none` and `-webkit-touch-callout: none` on `.person-row` remove the selection
UI and the iOS callout, a `contextmenu` handler cancels the menu while a touch press on a row is
live, and a **non-passive** `touchmove` handler cancels scrolling while a drag is live (a passive
listener's `preventDefault` is ignored, and document-level `touchmove` is passive by default in
Chrome). `touch-action` on the row is `pan-y pinch-zoom`, not `none`: panning and zoom stay with the
browser and the hold is what claims the gesture. The cost, accepted in ADR-0191, is that a row's
participant name is no longer selectable text.

Each person row shows: check-in status dot, name (+ "Extern" chip), org-unit badges (incl. SK),
desired job, planned job, comment as a tooltip mark, on-board function(s), check-in/check-out
(only while the mission is running and the participant's time state matches), edit, and
unregister. Row actions keep their previous gates (`canEdit`, own row, or an external row —
a `user == null` participant, which any member who can see the Einsatz may record and its
leadership maintains; ADR-0159 decision D4). The
on-board function is a `.chip-select` per person (canEdit only): a quick single-function setter
against the crew update endpoint, with an "Edit functions…" entry opening the multi-select crew
modal (multiple functions per person stay supported). Unit heads show name, ship type, responsible
(ship owner), HVU chip (`.chip--warning`), an "x an Bord" counter, and edit/delete (canEdit).

A unit's crew list carries only participant ids; the board resolves the full participant payload via
a `participantsById` lookup and renders **no row** for a crew entry whose participant is unresolvable.
The backend keeps crew and participants in sync (removing a participant scrubs its crew), so this is
not reachable in practice, but the guard is defensive — and because Thymeleaf resolves `th:replace`
(attribute precedence 1) **before** `th:if` (3), the `cp != null` condition must gate an **outer**
`<th:block>` and never share the element with `th:replace`, or the null-safe person-row fragment
renders a ghost row (empty name, empty `data-participant-id`) past the dead guard.

### REQ-MISSION-006 — KRT modals with danger confirms naming the consequence

All page modals (participant add/edit, unit add/edit, frequency, finance add/edit, crew functions,
delete confirm) use the `.krt-modal*` frame: one filled CTA per modal, ghost cancel, close-X with
`aria-label`, focus trap, Esc closes, backdrop click closes.

The **sign-up modal** carries an "Auszahlungsart" select: an explicit choice is stored on the new
participant and wins over the user's profile default; the empty "Standard" option keeps the
existing default chain (profile default for members per REQ-MISSION-002, `PAYOUT` for an
external participant, who has no profile to read one from).

**Org-unit assignment is for external participants only.** The participant modals'
"Org-Einheiten" multi-select is offered only when recording / editing an **external** participant; a
registered member's org units are derived from their account and are never selected — the edit modal
shows them **read-only** (all of them, as badges) and hides the picker (owner request 2026-07-03).
The add modal already hides the picker once a registered user is matched; the edit modal toggles
picker vs. read-only badge list from the row's `data-external` / `data-org-unit-names`.

The **unit modal** matches the approved mock: ship type and hangar ship are offered
**separately** (hangar select filtered by type, with an explicit "— keines · nur Typ verwenden —"
option), the display name (Anzeigename) is the unit's **single required field** — marked with a `*`
and `@NotBlank` on `AddUnitRequest` / `UnitForm` (owner decision 2026-07-03, superseding the earlier
name-optional / derive-from-ship-or-type rule); ship type and ship stay optional. (The service's
name-from-ship/type derivation survives for internal callers below the validated API boundary.) A
**Verantwortlich** select pins an explicit responsible person from the registered participants
(empty = automatic fallback to the assigned ship's owner, also in the board's unit head), an HVU
checkbox, the frequency field (existing function, kept beyond the mock), and a free-text **Notiz**
(shown as a tooltip mark in the unit head). `responsible_user_id` / `note` live on `mission_unit`
(V149); the responsible person is exposed as a PII-free `UserReferenceDto`.

A concept ship never enters a mission (REQ-P4K-080). The ship-type select lists only offered types,
and a hint under it says that concept ships are not offered. The hangar select lists the
registered participants' ships except concept ships, plus every ship a unit of the mission already
carries, so a unit of a finished mission keeps its concept ship on edit; a write assigning any other
concept ship is refused with `400 CATALOGUE_SHIP_TYPE_NOT_OFFERED`. A unit that holds a concept type
keeps it and stays editable while it keeps it; assigning a ship of a type missions take retypes it.
The unit head shows the type's chips: „Nicht mehr im Spiel", then „Konzeptschiff" or „Nicht im
Spiel" (`catalogue/fragments/type-status :: chips`).

A loaner (REQ-HANGAR-035) is assigned like a ship. The hangar select lists the registered
participants' shown loaners in the same list as their ships, each with the suffix „· Loaner"
(„Arrow (Kestrel) · Loaner"), and the hint under it says that the participants' ships and
„eingeblendete Loaner" are offered; a loaner its holder hid is offered nowhere, and a unit
write naming one that is not the unit's current ship is a `400` (REQ-HANGAR-044); `MissionShipDto.loaner` marks a
loaner for every caller; of a ship a mission carries only id, type, owner and this mark
(REQ-SEC-040). A unit given a loaner takes its type, and without a name the
type's name, since a loaner has none. Its head reads „— Polaris [Loaner] · Kestrel": the type, the
chip „Loaner" (`.chip--info`) and the owner. When the loaner stops being held, the unit keeps its
type and name and loses the loaner with the gap notice of REQ-HANGAR-006 (`LOANER_ENDED`), and the
crew board refreshes in place; a loaner that returns is a new row and is not assigned again.
Hiding an assigned loaner releases it the same way with the cause `LOANER_HIDDEN`; shown again,
it is not assigned again. A unit
with a type and no ship, after such a gap or by choice, shows the muted chip „nur Typ" in place of
an owner. *`MissionLoanerIntegrationTest`, `MissionPeerRedactorTest`,
`MissionPageControllerMvcTest`.*

The finance modal's type is an income/expense segment control mirroring into the classic `type`
form field. The delete confirmation uses the `--danger` variant and names the consequence per
sub-section (participant / unit incl. crew fallback to the pool / crew / mission / finance entry).

### REQ-MISSION-007 — No regression of permissions, contracts, or concurrency behaviour

Every `sec:authorize` / `th:if` permission gate of the previous layout carries over 1:1 (finance
panel member+; payout-select disable logic; participant actions canEdit/own/external; check-in/out
time-state conditions; Wirtschaft data-present; the edit mode, formerly the Verwaltung tab, by edit
permission). The former
"authenticated-only" gates on participation % and Wirtschaft are moot since ADR-0159 — every
viewer is authenticated. Backend endpoints, DTOs and the optimistic-locking flow (`version` echo,
`data-version` DOM sync, 409 handling via `krtFetch`'s conflict path — the transitional
`MissionSubresource` alias went in #574) are unchanged. Mission data shown
read-only to non-editors in the old Details panel remains visible via the Übersicht tab.

### REQ-MISSION-016 — Crew-board write concurrency: idempotent check-in and versioned unit/crew edits

Two crew-board writes that REQ-MISSION-007 assumed already lock-safe were not, and are hardened here
(round-2 audit, epic #1109):

- **Check-in is idempotent (#1134).** A participant's `startTime` feeds the credited-time payout
  breakdown, so it MUST NOT be overwritten by a repeated check-in. `checkIn` sets `startTime` to
  `now()` **only** when it is still `null`; a second check-in (a duplicate delivery, or a stale crew
  board — REQ-FE-010 window — that still renders the "Einchecken" button) is a **no-op** that
  preserves the original arrival time and emits **no** second `MISSION_PARTICIPANT_CHECKED_IN` audit
  event (a no-op is not a state mutation). `checkOut` keeps its opposite, override-on-repeat semantics
  (late check-out corrections) on purpose.
- **Unit and crew edits carry a real optimistic-lock version (#1131).** REQ-MISSION-007's "`version`
  echo / `data-version` DOM sync" did **not** in fact exist for `MissionUnit` / `MissionCrew`: their
  `@Version` was never surfaced in a DTO, the edit forms echoed nothing, and because the update
  rewrites every field from the caller's snapshot the entity `@Version` could never fire on a stale
  form — a two-manager edit silently lost one update. The unit/crew edit paths now echo the child
  `@Version` end-to-end (`MissionUnitDto` / `MissionCrewDto` expose it, the edit buttons render
  `th:data-version`, `UpdateUnitRequest` / versioned `UpdateCrewRequest` carry it, the service checks
  it via `OptimisticLock.checkOptionalClient`), so a stale full-form save returns `409` instead of
  clobbering; the fresh version rides back on the `crew` fragment re-render. Client-side contract:
  REQ-FE-003.

**Acceptance**

- [ ] A repeated check-in preserves the original `startTime` and records no second `CHECKED_IN` audit
  event; a first check-in still stamps `startTime` and audits once.
- [ ] A stale mission unit or crew edit (client-echoed `@Version` behind the persisted row) returns
  `409`; a matching version succeeds and the follow-up edit does not 409 (fresh version from the
  fragment re-render).
- [ ] A per-unit / per-crew edit never 409s a concurrent core/schedule/flags/participant edit
  (per-row lock scope preserved).

**Enforced by:** `MissionServicePayoutTest` (repeated check-in preserves `startTime`),
`MissionServiceCrewTest` (unit/crew version-mismatch 409, matching-version success). **Code:**
`MissionParticipantService#checkIn`, `MissionStructureService#updateMissionUnit`/`#updateCrewInShip`,
`MissionUnitDto` / `MissionCrewDto` / `UpdateUnitRequest` / `UpdateCrewRequest`, `mission/mission-detail.html`,
`mission-detail.js`. **Issues:** #1134, #1131 (epic #1109).

### REQ-MISSION-039 — The tab „Loadouts" lists the assigned ships' loadouts

Managers and registered participants get a tab „Loadouts" (`?tab=loadouts`) until the mission is
`COMPLETED` or `CANCELLED`; for everyone else it is hidden and holds nothing. The page asks the backend
with each fresh crew board and overview, so the tab comes and goes without a reload.

- One row per assigned ship: DPS, shield, missile damage, quantum speed and cargo of the loadout that
  counts (REQ-LOADOUT-033). A row opens the window of REQ-LOADOUT-035.
- The crew board shows a line with DPS and shield on each assigned ship, with the same window behind it.
- A ship whose owner is no registered participant stays in the list without a loadout.
- The loadouts are read by a request of their own, one per mission, and never with the mission:
  `GET /api/v1/loadouts/missions/{missionId}`, the window by `…/units/{unitId}`, and the question who
  belongs to the circle by `…/access`. Outside the circle each answers `404` like an unknown mission.
- The page follows the room `mission-loadouts:{missionId}` (REQ-LOADOUT-048). A refused read empties the
  units, closes the window and leaves the room.

**Acceptance**

- [x] A reader outside the circle gets no tab, no line on the crew board and a refusal from the
  backend; an old `?tab=loadouts` link opens the overview.
- [x] The number of queries does not grow with the number of assigned ships.
- [x] A loadout that changes shows anew without a reload.

**Tests:** `MissionLoadoutReadsTest`, `MissionLoadoutsMvcTest`, `MissionPageControllerMvcTest`,
`mission-loadouts.test.mjs`, `mission-detail-tabs.test.mjs`

### REQ-MISSION-040 — The owner chooses the loadout of their ship for a mission

On the unit their own ship is assigned to, the owner finds „Mein Loadout für diesen Einsatz", preset to
the active loadout, with a hint who sees it. Without a loadout of the ship there is no control.

- Only the owner of the ship chooses, neither a manager nor an admin, and only among the loadouts of
  that ship.
- The choice belongs to the assignment and goes with it. While the owner is off the roster it stays
  stored and shows nothing.
- When the chosen loadout is deleted, the active one counts again. The managers are not told. The
  `loadout` module announces the deletion through an observer SPI and asks through it for the
  unfinished missions the confirmation names.
- **Nothing says that a chosen loadout is not the active one.** The mission does not claim that it is
  fitted in the game.
- The choice has a version of its own: it never collides with an edit of the unit or its crew
  (REQ-MISSION-016).
- A completed or cancelled mission takes no choice (`409 MISSION_FINISHED`).
- A unit that carries no ship of the caller, or whose mission they cannot see or does not have them on
  its roster, answers like an unknown unit, for a manager and an admin as well. A dormant loadout is not
  chosen.
- Assigning another ship ends the choice for good: it does not come back with the former ship. The
  counter goes on, so a page that still shows the former choice is refused as stale.
- Other modules read a mission's ships with the choice, or else the active loadout, through
  `mission.api.MissionLoadoutReader` in one query. It leaves out a ship whose owner is off the roster and
  answers nothing for a finished mission.
- Each change is `MISSION_UNIT_LOADOUT_CHOSEN` with the unit and whether a loadout was chosen or the
  choice taken back, never which one.

**Acceptance**

- [x] A choice by a manager, by an admin for a member's ship, and of another ship's loadout are refused.
- [x] Choosing while a manager edits the unit conflicts with neither.
- [x] Assigning another ship removes the choice; deleting the chosen loadout falls back to the active one.
- [x] While the owner is off the roster the choice is stored and shows nothing; a finished mission takes and
  shows none.
- [x] A choice and the deletion of its loadout at the same time leave the active one.

**Tests:** `MissionLoadoutChoiceMvcTest`, `MissionLoadoutChoiceRaceTest`, `MissionLoadoutReadsTest`,
`MissionLoadoutsMvcTest`, `mission-loadouts.test.mjs`

### REQ-MISSION-032 — Check in and check out every participant at once

A caller who may manage the Einsatz (`canEdit`, the `MissionGate.MANAGE` gate: an in-scope elevated
role, the owner or a co-manager) gets two buttons in the crew board's section head while the
Einsatz is running (`actualStartTime` set, `actualEndTime` not set): **„Alle einchecken"** while at
least one participant has not checked in, and **„Alle auschecken"** while at least one participant
is checked in and not checked out. Both sit inside the `crewBoard` fragment, so they appear and
disappear with the board's fragment swap and on a peer's live-sync refresh (REQ-FE-001/010).

- `POST /api/v1/missions/{id}/participants/check-in-all` stamps one shared `now()` as `startTime`
  on every participant whose `startTime` is still `null`; a checked-in row keeps its arrival time
  (REQ-MISSION-016).
- `POST /api/v1/missions/{id}/participants/check-out-all` stamps one shared end time on every
  participant with a `startTime` and no `endTime`, by the same rule as the single check-out; a row
  that never checked in or already carries an end time stays untouched, so a manual correction is
  never overwritten.
- Each stamped row records its own `MISSION_PARTICIPANT_CHECKED_IN` / `_CHECKED_OUT` audit event
  with `participant=<id> bulk=true` (REQ-AUDIT-001); each bulk check-in publishes the participant's
  `MISSION_CHECKED_IN` notice like the single one (REQ-MISSION-023).
- A call on an Einsatz that has not started or has already ended answers `409` and changes nothing.
  A successful call answers `204`; the board re-renders its `crew` fragment.

**Acceptance**

- [ ] The buttons are shown only to a manager and only while the Einsatz is running, each only
  while it has a participant to act on.
- [ ] A bulk check-in leaves an existing `startTime` untouched; a bulk check-out leaves an existing
  `endTime` and a never-checked-in row untouched.
- [ ] Every stamped row records one audit event carrying `bulk=true`.

**Enforced by:** `MissionParticipantBulkCheckInTest`, `MissionCheckInBackendClientTest`,
`AuthorizationMatrixTest`. **Code:** `MissionParticipantService#checkInAll` / `#checkOutAll`,
`MissionEditor#editEach`, `MissionCheckInController`, `MissionCheckInBackendClient`,
`MissionCheckInWriteController`, `mission/mission-detail.html`, `mission-detail-participants.js`.

### REQ-MISSION-017 — DB-enforced mission section-lock counters and row-version decoupling

The per-section optimistic-lock counters (`coreVersion` / `scheduleVersion` / `flagsVersion` /
`partyLeadVersion` / `stepsVersion` / `objectivesVersion` / `owningOrgUnitVersion`, REQ-MISSION-009 /
-012 / -016) were checked and bumped **in memory** (`assertSectionVersion` + `bumpSectionVersion`).
That read-then-write has a TOCTOU window under concurrency, and the mission's business scalars were
not excluded from the row lock. Three concrete defects (round-2 audit, epic #1109):

- **Silent lost update on the fully-excluded sections (#1112).** `setPartyLead` and
  `updateOwningOrgUnit` mutate only `@OptimisticLock(excluded = true)` fields, so their `save`
  issued a non-versioned UPDATE; two overlapping reassignments both passed the in-memory check and
  the later commit silently overwrote the other — no 409.
- **Cross-section 409 on the header sections (#1114).** `name` / `description` / `meetingPoint` /
  `calendarLink` / `status` / the schedule timestamps / `isInternal` were **not** excluded, so any
  core/schedule/flags edit bumped the row `@Version` and 409-ed an *unrelated* concurrent
  section edit — the coarse, screen-wide lock AGENTS.md flags as a defect.
- **Duplicate `orderIndex` on steps/goals (#1147).** Two concurrent `addStep`/`addObjective` both
  computed `orderIndex = max + 1` on the same snapshot and both committed, so `@OrderBy` rendered a
  nondeterministic tie; concurrent reorders/deletes interleaved into gaps.

**Fix.** Each section's check-and-bump is now a **single DB-enforced atomic conditional**
`UPDATE Mission … SET xVersion = xVersion + 1 WHERE id = :id AND xVersion = :expected`
(`MissionRepository.bump*VersionIfMatches`, dispatched by the `MissionSection` enum through
`mission.internal.MissionSectionVersions.enforceSectionVersion`); **0 rows affected → 409**. The statement row-locks
the mission, so two racing same-section writers genuinely serialise — the loser blocks, re-reads the
bumped counter and 409s. This is safe only because **every mutable `Mission` scalar and association is
`@OptimisticLock(excluded = true)` and the entity is `@DynamicUpdate`**: a section edit dirties only
its own columns, so it never bumps the row `@Version` (no cross-section 409) and the column-narrowed
flush never clobbers a concurrent other-section change. The former full-replace `PUT /missions/{id}`
was deleted in wave 3 of the API cut, so no write overwrites a whole mission and only the section
counters guard an edit. Steps and goals additionally gain a **deferrable
unique `(mission_id, order_index)` constraint** (V208) as the DB backstop — `DEFERRABLE INITIALLY
DEFERRED` so a reorder's transient in-flush collision is tolerated, yet a genuinely duplicate ordinal
is rejected at commit. The one unconditional cross-section poke with no client echo keeps the
in-memory `bumpSectionVersion`: the activation auto-stamp of `actualStartTime`.

**The owner is a locked section too (BE-SIMP-03, 2026-09-22).** Its counter is not a `Mission`
column but the JPA `@Version` of the 1:1 `mission_ownership` companion row, which `PUT
/api/v1/missions/{id}/owner` compares the client's `version` against (`MissionService.updateMissionOwner`).
Until 2026-09-22 nothing could use it: `MissionDto` carried no ownership counter and the web page
called the unversioned `PUT …/owner/{userId}`, so of two managers handing the same Einsatz to
different people the later one silently won. Now:

- `MissionDto.ownershipVersion` exposes the counter — a read-only `@Formula` on `Mission`
  (`coalesce((select mo.version from mission_ownership mo where mo.mission_id = id), 0)`), `0` while
  the owner was never changed. It moves only with the owner, so an owner change never 409s an edit
  of another section and vice versa.
- A mission with no companion row reads as `0`; the **first** change materialises the row with the
  owner being replaced and then moves it, so the counter ends at `1`. Creating the row straight at
  the new owner would leave it at `0`, and a second client still holding the `0` it read before the
  change would pass the check — the lost update the counter exists for.
- Both writes are flushed inside the change and the fresh counter is written back onto the managed
  mission, so the response already carries the value the client echoes next. Two racers holding the
  same correct echo: the second one's `UPDATE … WHERE version = ?` matches no row → 409. Two racing
  *first* changes collide on the unique `uk_mission_ownership_mission` index → 409
  (`DATA_INTEGRITY_VIOLATION`).
- The web page pins the counter on `#owner-row` (`data-ownership-version`), reads it lazily at send
  time, writes the response's value back before the serialized `section:owner` chain releases the
  next write, and re-renders the `mgmt` section (peers receive the same section). The frontend proxy
  `PUT /missions/{id}/owner/ajax` relays a 409 verbatim, `OPTIMISTIC_LOCK` code included, so the
  shared conflict dialog opens.

**Acceptance**

- [ ] Two concurrent same-section writers (append step / reassign party lead) against the same start
  version: exactly one commits, the rest 409 (no duplicate `orderIndex`, no lost party-lead).
- [ ] A core edit and a concurrent schedule edit on the same mission both succeed — neither 409s the
  other, and neither bumps the row `@Version`.
- [ ] A stale section-version echo returns 409; a matching echo advances only that section's counter.
- [ ] A reorder that swaps ordinals commits without a unique violation; a duplicate `(mission_id,
  order_index)` is rejected once the deferred constraint is checked.
- [x] An owner change with a stale `ownershipVersion` returns 409 and changes nothing; a matching
  one moves the counter by one and answers with it; the first change of a never-transferred mission
  ends at `1`, so an echo of the pre-change `0` is stale.

**Enforced by:** `MissionSectionLockConcurrencyTest` (real-contention same-section one-winner +
cross-section no-collision), `MissionSectionLockDbEnforcementTest` (conditional bump, row-version
decoupling, deferred-constraint tolerance + backstop), `MissionUniqueIndexBackstopTest`,
and the extended `MissionServiceSectionPatchTest` /
`MissionStepServiceTest` / `MissionObjectiveServiceTest`. The owner lock:
`MissionOwnershipVersionIntegrationTest` (formula + counter movement against PostgreSQL),
`MissionOwnerChangeControllerTest` (409 + `OPTIMISTIC_LOCK`, the counter in the answer, a missing
version is a 400), `MissionServiceSectionPatchTest` (first-change materialisation), the frontend
`MissionPageControllerMvcTest` (versioned body, 409 relay) and `MissionOwnerChangeE2eTest`. **Code:** `Mission` (`@DynamicUpdate` +
per-scalar `@OptimisticLock(excluded = true)`), `MissionRepository.bump*VersionIfMatches`,
`MissionSectionVersions.enforceSectionVersion`, `MissionService` /
`MissionTimelineService` / `MissionParticipantService`, migration `V208`. **Issues:** #1112, #1114,
#1147 (epic #1109).

### REQ-MISSION-009 — Ablauf (procedure timeline) steps

A mission carries an ordered, reorderable list of **Ablauf** steps — a procedure timeline. Each step
is a persisted `MissionStep` child of the mission (`title` required ≤500 chars, optional free-text
`meta` "Zeit / Ort" hint ≤200 chars, a shared `done` flag, an explicit `orderIndex`). The Ablauf is
authored in the edit mode (**Verwaltung**) through a drag-sortable editor (`#mission-step-list`: per-row
title + meta inputs, up/down + drag reorder, delete, "Schritt hinzufügen", a live "N Schritte"
counter) and shown **read-only** in the Übersicht as an `<ol class="ablauf">` checklist whose single
**current phase** (`step--now`) is *derived* as the first not-done step (never stored). **When no
steps are authored the whole Ablauf tile is omitted** from the Übersicht — no empty
"Noch keine Schritte." placeholder — and reappears in place through the `['steps','overview']`
section swap once the first step is added (owner request 2026-07-01). Edit-authorised
users (`mission.canEdit` / the manage gate of `MissionEditor`) toggle a step's shared `done`
check directly on the overview checklist; the state is visible to every viewer. A member below
Logistician sees the Ablauf read-only (it is non-PII planning data, forwarded like
units/frequencies; ADR-0044). It used to be forwarded to the anonymous tier too; that tier is gone
(ADR-0159), not the forwarding.

All five mutations (add / edit / remove / reorder / done-toggle) go through dedicated slim endpoints
`…/missions/{id}/steps[/{stepId}][/reorder|/done]` (`@PreAuthorize canManageMission`), each
echoing the mission's dedicated **`stepsVersion`** section counter — a manual `@OptimisticLock(excluded
= true) Long` in the `coreVersion`/`scheduleVersion`/`flagsVersion`/`partyLeadVersion` family — so an
Ablauf edit never 409s a concurrent core/schedule/flags edit, and a stale `stepsVersion` surfaces as
HTTP 409. Reorder reassigns `orderIndex` over the managed children by dirty-checking (no per-child
save, no clearing bulk query mid-loop) and records **one** event. Mutations re-render the editor +
overview-checklist fragments in place via `krtFetch`/`krtRefreshMissionSection(['steps','overview'])`
(no reload) and propagate to peers through the mission's `mission:{id}` room on the shared live-sync socket (REQ-FE-010/015, ADR-0031, ADR-0094). Missionen is an
audited area: each mutation records a `MISSION_STEP_*` event (`ADDED` / `UPDATED` / `REMOVED` /
`REORDERED` / `DONE_CHANGED`) carrying only ids/counts/the done flag — **never** the step title or
meta (free text), per REQ-AUDIT-001. Migration: V192 (`mission_step` table + `mission.steps_version`). Steps may additionally be **seeded at
mission-create time** (each still recording `MISSION_STEP_ADDED`) — REQ-MISSION-015.

### REQ-MISSION-010 — Rally point (Treffpunkt)

A mission carries the short free-text core-section field **`meetingPoint`** (Treffpunkt, ≤200 chars —
the rally point), edited in the edit-mode details form and belonging to the **core** section (guarded
by `coreVersion`, persisted via the existing `/core` patch; no new lock). It is non-PII planning data,
forwarded through the peer redaction like the units and frequencies. The long Markdown description
was the one free-text field the **outsider** tier hid; with that tier gone (ADR-0159) every member
reads it, and its **20,000-char** cap stays (owner request 2026-07-03; the `mission.description`
column is already `TEXT`, so the cap moved only on the DTOs / form, no migration). Migration: V192 (`mission.meeting_point`).

> The former single short **`objective`** (Ziel, ≤250 chars, shown first in "Mission auf einen Blick")
> was **superseded by the structured, classified mission goals** of REQ-MISSION-019. V199 drops
> `mission.objective`, migrating each existing non-empty value into one Hauptziel so no planning data
> is lost.

### REQ-MISSION-011 — Operation detail page adopts the Variante B tab shell

The operation detail page (`/operations/{id}`) — the umbrella over missions, also an "Einsatz-Seite"
under #818 — uses a tab shell on the page-head pattern of REQ-UI-027:

- **Head.** The back link „← Operationen" as eyebrow, the name as `h1#operation-title` with a
  translated `.status-badge` (`#operation-status-badge`), and — editor-only (`canEdit`) — a ghost
  „Bearbeiten" that opens the edit dialog and, for ADMIN, the „⋯" overflow menu holding „Operation
  löschen …" (the `--danger` confirm dialog). There is no details tab.
- **KPI bar.** Four `.kpi-total` tiles under the head: Einsätze (the missions page total),
  Gesamtergebnis and Davon gespendet (whole aUEC with thousands separators and the unit „aUEC", a
  negative result in red) and Teilnehmende (the payout row count). The Auszahlung tab no longer
  carries a count.
- **Four tabs: Übersicht · Einsätze (n) · Auszahlung · Finanzen.** *Übersicht* holds the „Ergebnis je
  Einsatz" card — one row link per linked mission with a bar relative to the largest positive mission
  result, from the operation finance breakdown — beside the „Auszahlung" card („x / y Teilnehmende
  ausgezahlt", a progress bar, the open amount, the number of members who want to donate, and the
  Übersicht's one CTA „Zur Auszahlung", which switches to that tab), and under them the collapsible
  Markdown description. *Einsätze* is the paginated linked-missions table (REQ-FE-002 AJAX pager
  unchanged) with row links and the editor-only CTA „Einsatz hinzufügen", which opens
  `/missions/new?operationId={id}` with the operation preselected. *Auszahlung* shows „Vorläufige
  Werte" as an `.alert.alert-info`, the preference as a chip, the paid-out toggle and a sum row
  (total amount, total donations, „x / y" paid out) that stays pinned above the footer while the
  table scrolls; without rows an `.empty-state`. *Finanzen* is only the per-mission finance list as
  native `<details>` (the totals live in the KPI bar).
- **Edit dialog.** Name, status and description (with the Markdown editor below) in a
  `.krt-modal--wide`; „Änderungen speichern" writes in place and closes the dialog, and closing it
  resets unsaved input. A non-editor sees no form at all — name and status stand in the head, the
  description in the Übersicht.

The tab synchronises with `?tab=` (`ueb|missions|payout|fin`) and `localStorage`; an unknown value,
such as an old `?tab=verw` link, lands on Übersicht. A peer's change or the viewer's own paid-out
toggle re-renders the Übersicht fragment too, which carries the head and KPI values on
`#operation-head-meta`, so the head, the KPI bar and the payout card never go stale (REQ-FE-010).
The finance fragment reads only the finance summary — no operation, payout or missions read.

This is a **frontend-only** restructure: operations have **no** owner or per-operation managers (the
mockup's owner/manager panels were clones of the mission design and are deliberately omitted — edit
access stays the role-based `canEdit`).

Amended 2026-10-03 (website overhaul phase 3): the five tabs with „Verwaltung" became four tabs plus
the edit dialog; the facts bar and the Finanzen summary strip became the KPI bar; the Übersicht gained
the payout card and lost the Einsätze preview list; the payout table gained the sum row. Guarded by
`OperationPageControllerMvcTest`, `OperationPayoutProgressTest`, `OperationLiveSyncE2eTest` and
`OperationWritesInPlaceE2eTest`.

The description field carries a **Markdown editor** (editor-only): a B / I / heading / list / link
formatting toolbar that wraps the textarea selection client-side, and a "Bearbeiten / Vorschau"
toggle whose preview is rendered **server-side** via `POST /operations/markdown-preview` through the
same `@markdown` (`MarkdownRenderer`) bean the page uses on save — so the preview is byte-identical to
the persisted render (raw HTML escaped, unsafe link protocols stripped). No backend, DTO, migration or
permission change; every existing operation contract (save / delete AJAX twins, payout paid-out
asymmetric authorization, missions pager) is preserved.

### REQ-MISSION-034 — A mission's operation link follows the operation's rules

A mission belongs to at most one operation (`Mission.operationId`). Who may set that link follows
the operation's own rules (REQ-ORG-003), not the mission's. Linking moves money: the operation's payout pool takes in every linked mission, its participants and
their expenses (REQ-SEC-042 holds the same for a refinery order's mission link).

- **Linking needs the operation's edit right.** `POST /api/v1/missions`,
  `POST /api/v1/missions/{id}/sub-missions` and `PATCH /api/v1/missions/{id}/core` link a mission to
  an operation only when the caller may edit that operation
  (`OperationAccessPolicy#canEditOperation`): a Mission Manager grant in its owning unit inside the
  active context (REQ-ORG-032), for an ownerless operation one in an Organisationsleitung or Bereich
  unit, an admin within their own scope. Reading the operation through a read escape (an ownerless
  operation, a participation) is not enough. A refused link answers `403`, an unknown operation
  `404`, and nothing is written. A core patch that keeps its link needs no operation edit right.
  The mission module asks its operation SPI when the link changes.
- **A paid-out mark freezes the payout inputs.** Adding, removing or moving a mission link
  answers `409 Conflict` while either operation has any current paid-out mark, in any operation
  status. The same freeze covers deleting the operation or a linked mission, changing mission actual
  times, modifying the roster or attendance and payout choices, and adding, changing or removing
  mission finance entries or linked refinery figures. Independent changes such as renaming a mission
  remain available. **An external participant's name stays editable**, so a rectification or
  erasure request can be served on a settled operation (Art. 16/17 GDPR, REQ-SEC-060): renaming it,
  or removing it, moves the paid mark from `guest_<old>` to `guest_<new>` (or to
  `deleted_<participantId>` when the name is removed) in the same statement, and the split stays
  the same. When other rows of the operation still carry the old name, the mark is copied so both
  keys stay paid. A rename onto a name another external participant of the operation carries would
  merge two payout rows and stays frozen (V441). For the same reason an account merge that would
  join two payout rows of a settled operation is refused (REQ-SEC-046). The existing payout-clear gate can reverse the marks. Ordinary changes can resume
  once the last current mark is cleared. Required identity unlink and ownership reassignment during
  account erasure retain their own rules (REQ-DATA-008). Authorized payout reviewers see any mark
  without a current row separately. Its opaque key can reverse that operation's mark through the
  same payout endpoint without displaying the former participant key. The mark's history remains.
- **Payout basis.** The first current mark retains the transfer-fee rate and the reference time used
  for open attendance. Further marks and reads share that basis until the final reversal. The
  migration records the then-current basis for existing marks. See [ADR-0375](../adr/0375-operation-payout-inputs-freeze-while-paid.md).
- **The picker offers what may be linked.** `GET /api/v1/operations/lookup` lists exactly the
  operations the caller may edit (`OperationAccessPolicy.OPERATION_EDIT_PREDICATE`) without any
  paid-out marks, within the status and recency bound of ADR-0081. The edit mode's operation select adds the mission's current
  operation when it is not among them, so saving the core section keeps a link the editor could not
  set. The operation detail hides the new-mission action while payout inputs are frozen and
  refreshes it after payout changes. If a create-form preset is unavailable, the form returns 409
  and keeps the unavailable value selected until the member explicitly picks another option.
- **Everyone who sees the mission sees its operation's name.** The detail DTO, the list row and
  every write response name the linked operation by its id and name only (`operation`, schema
  `OperationReferenceDto`), the same for every caller, admins included, whatever the caller may read
  of the operation; the reference is resolved for the whole page in one statement (REQ-DATA-003). By
  owner decision the operation's name is part of the mission and cross-unit by design
  (REQ-ORG-032). The operation's description, status, owner, timestamps, version, finances and
  payouts stay behind the operation's own read gates.

**Acceptance**

- [x] Creating a mission, creating a sub-mission or changing the core section's operation to one the
  caller may only read, or not read at all, is refused (`403`) and writes nothing.
- [x] A Mission Manager of the operation's unit links a mission to it; an unknown operation is a
  `404`.
- [x] A core patch may keep a link the caller could not set. A move to or from an operation with a
  paid-out mark is refused, as are changes to its payout inputs. Authorized reversal of every mark
  makes them editable again.
- [x] The operation picker excludes operations that cannot accept a new link.
- [x] The edit mode keeps the mission's current operation selected, with its name, when the caller
  may not link to it, and lists a linkable current operation once.
- [x] A member of another unit who reads a public mission but may not open its operation gets the
  operation's id and name and no other key of it in the detail and the list row; an admin gets the
  same two keys.

**Enforced by:** `MissionServiceOperationLinkTest`, `OperationSummaryReaderTest`,
`OperationPayoutStatusConcurrencyTest`,
`OperationScopeParityTest`, `OperationModuleContractTest`, `MissionOperationReadNoNPlusOneTest`,
`MissionOperationReferenceHttpTest`, `MissionEmbeddedOperationWireShapeTest`,
`MissionDetailPatternRenderTest` · **Code:** `MissionService#requireLinkableOperation`,
`OperationSummaryReader`, `MissionOperationReferenceDto`, `OperationAccessPolicy`,
`OperationService#findAllReference`, `MissionPageController` · **Related:** REQ-ORG-003,
REQ-ORG-009, REQ-ORG-027, REQ-ORG-032, REQ-MISSION-004, REQ-MISSION-011, REQ-SEC-042

### REQ-MISSION-019 — Mission goals (Ziele) as classified, ordered children

> **Renumbered 2026-09-22:** this requirement was `REQ-MISSION-012` until 2026-09-22; that id also named the home-page upcoming-missions tile grid in [`mission-next-banner.md`](mission-next-banner.md), which keeps it.

A mission carries an ordered, reorderable list of **goals** (Ziele) that **replaces** the former
single short `objective` (REQ-MISSION-010). Each goal is a persisted `MissionObjective` child of the
mission (`title` required ≤500 chars, a `kind` classification, an explicit `orderIndex`). The
classification is one of three kinds — **Hauptziel** (`PRIMARY`), **Nebenziel** (`SECONDARY`) and
**Nicht-Ziel** (`NON_GOAL`, an explicit *non*-goal the operation deliberately does not pursue, stated
to bound the scope). A goal has **no** `done` flag (it is a scope statement, not a progress item like
an Ablauf step) and **no** free-text `meta`.

Goals are authored in the edit mode (**Verwaltung**) through a drag-sortable editor (`#mission-objective-list`:
per-row title input + a kind `<select>`, up/down + drag reorder, delete, "Ziel hinzufügen", a live "N
Ziele" counter) and shown **read-only** in the Übersicht as a dedicated **"Ziele" box** — the first
panel of the left column — that **groups** the goals by kind: all Hauptziele first, then Nebenziele,
then Nicht-Ziele, each group under its localized header, empty groups omitted. **When the mission has
no goals at all the whole Ziele box is omitted** — no empty "Noch keine Ziele." placeholder — and
reappears in place through the `['objectives','overview']` section swap once the first goal is added
(owner request 2026-07-01). Edit access is the mission's `canManageMission` gate (no new permission).
A member below Logistician sees the Ziele box read-only — it is non-PII planning data, forwarded
like the Ablauf steps, units and frequencies (ADR-0057).

All four mutations (add / edit / remove / reorder) go through dedicated slim endpoints
`…/missions/{id}/objectives[/{objId}][/reorder]` (`@PreAuthorize canManageMission`), each echoing
the mission's dedicated **`objectivesVersion`** section counter — a manual `@OptimisticLock(excluded =
true) Long` in the `coreVersion`/`scheduleVersion`/`flagsVersion`/`partyLeadVersion`/`stepsVersion`
family — so a goal edit never 409s a concurrent core / schedule / flags / Ablauf edit, and a stale
`objectivesVersion` surfaces as HTTP 409. Reorder reassigns `orderIndex` over the managed children by
dirty-checking (no per-child save, no clearing bulk query mid-loop) and records **one** event.
Mutations re-render the editor + overview-Ziele fragments in place via
`krtFetch`/`krtRefreshMissionSection(['objectives','overview'])` (no reload) and propagate to peers
through the mission's `mission:{id}` room on the shared live-sync socket (REQ-FE-010/015, ADR-0031,
ADR-0094). Missionen is an audited area: each mutation records a
`MISSION_OBJECTIVE_*` event (`ADDED` / `UPDATED` / `REMOVED` / `REORDERED`) carrying only ids / counts /
the **kind enum** — **never** the goal title (free text), per REQ-AUDIT-001. Migration: V199
(`mission_objective` table + `mission.objectives_version`), which also drops the legacy
`mission.objective` column after migrating each existing non-empty value into one `PRIMARY` goal.
Goals may additionally be **seeded at mission-create time** (each still recording
`MISSION_OBJECTIVE_ADDED`) — REQ-MISSION-015. Decision:
[ADR-0057](../adr/0057-mission-goals-classified-ordered-children.md).

### REQ-MISSION-013 — Facts-bar leader (Einsatzleiter) and Treffpunkt

**Leader.** The sticky facts-bar **"Leiter"** cell shows the mission's **Einsatzleiter** — the
participant whose `plannedMissionJobType` is the single designated **mission-lead** job type
(`JobType.isMissionLead`) — falling back to the mission **owner** when no Einsatzleiter is assigned,
and to "none" otherwise (the owner is visible to every viewer of the mission in the peer shape). This **replaces** the former behaviour where the facts bar mirrored the built-in
**Partyleiter** (`partyLeadUser`); the Partyleiter remains a separate field shown in the "Mission auf
einen Blick" panel and is no longer reflected in the facts bar. The same Einsatzleiter is **also**
surfaced as a dedicated **"Einsatzleiter" row directly above the Partyleiter** in that overview panel
(`#overview-einsatzleiter`), reusing the identical `factLeaderName` value, so it live-updates through
the overview fragment swap (owner request 2026-07-03). The leader name is computed
server-side, rendered into the facts cell and exposed on the `#overview-head-meta` fragment as
`data-leader`; the `krt:swapped` handler patches the cell (which lives outside the overview fragment)
on every overview refresh. Because the leader derives from a participant's planned job type, the
participant **edit** and **unregister** flows additionally refresh `['…','overview']` so the cell never
goes stale (REQ-FE-010).

The job type a mission embeds (`MissionMapper.toDto(JobType)`) maps `isMissionLead` beside
`isLeadershipRole`, so every participant's `plannedMissionJobType` carries the designation the cell
keys on (`MissionMapperJobTypeTest`).

**Einsatzleiter designation.** "Einsatzleiter" is **not** hard-coded: it is a single, admin-set
designation on the job-type reference data. `JobType` carries a `isMissionLead` flag; **at most one**
job type may hold it (DB-enforced by a partial unique index, V200) and only a `MISSION`-archetype
**leadership** role may be designated. The flag is set on the job-type admin page (`/admin/mission-data`);
re-designating moves it (the service clears the previous holder, and rejects a non-MISSION/non-leadership
designation with 400). A create or update that omits `isLeadershipRole` or `isMissionLead` (an
unchecked checkbox on the admin form) sets that flag to false; it never fails the save.

**Single Einsatzleiter per mission.** A mission may have only **one** Einsatzleiter: assigning the
designated mission-lead `plannedMissionJobType` to a second participant is rejected with **HTTP 409**
(`BusinessConflictException`) — the editor must first clear the existing one. JobType is not an audited
area, so no audit event is added.

The in-memory reject is only the friendly fast path; it has a TOCTOU window where two managers make
two *different* participants the Einsatzleiter at once (each write hits a different row, so nothing
serializes them). The **DB backstop** is a derived `is_mission_lead_participant` flag (maintained
whenever the planned job type changes, and cleared for a job type that loses the designation) plus a
**partial unique index** `uq_mission_participant_single_lead ON mission_participant (mission_id) WHERE
is_mission_lead_participant` (V206): the raced second assignment fails the index as a
`DataIntegrityViolationException`, which `GlobalExceptionHandler` maps to the same **409** — so at
most one Einsatzleiter per mission is guaranteed even under concurrency (#1113, following the V96 /
V200 precedent). The sibling per-crew invariant — a participant sits in at most one crew — gets the
same treatment: a **unique index** `uq_mission_crew_participant ON mission_crew
(mission_participant_id)` (V207) backstops the in-memory `anyMatch` in `MissionStructureService`, so
two managers dragging the same participant onto two units concurrently no longer double-seat them
(#1132).

**Treffpunkt.** The mission's `meetingPoint` (Treffpunkt) is surfaced in two more places: a facts-bar
cell (map-pin icon) **after the planned-end time** on the detail page, and on the **home-page mission
tile** (Einsatzkachel) **between the status and the TeamSpeak meeting time**. The latter requires
`meetingPoint` on `MissionListDto` (backend + frontend, auto-mapped from the entity). Both render only
when a meeting point is set. Migrations: V200 (`job_type.is_mission_lead`), V206
(`mission_participant.is_mission_lead_participant` + `uq_mission_participant_single_lead`), V207
(`uq_mission_crew_participant`).

### REQ-MISSION-014 — Custom (mission-specific) radio frequencies

Beyond the shared "Frequenztypen" reference data (the global `FrequencyType`s a mission can assign a
per-mission value to), a mission may carry any number of **custom, mission-specific radio
frequencies** — a free-text label plus a value. This makes the `MissionFrequency` row **dual-mode**:
it is either **typed** (references a global `FrequencyType`, no `name`) or **custom** (carries a
`name`, no `frequencyType`). The invariant is DB-enforced by a `frequency_type_id XOR name` check
constraint (V201, which also makes `frequency_type_id` nullable and adds the `name VARCHAR(100)`
column); the existing `(mission_id, frequency_type_id)` unique constraint still bounds typed rows to
one per type, while multiple custom rows are allowed (each NULL `frequency_type_id` is distinct).

**Typed upsert is atomic and last-writer-wins (#1148).** The **typed** channel's set-or-update
endpoint takes no client version by design and now goes through a single atomic `INSERT … ON
CONFLICT (mission_id, frequency_type_id) DO UPDATE`
(`MissionFrequencyRepository.upsertTypedFrequency`) instead of a find-in-memory-then-save. That
removes the check-then-act TOCTOU where two managers setting a never-set channel near-simultaneously
both INSERTed and the loser got an unresolvable 409 (a plain retry would have won); a concurrent
first-time-set can no longer conflict, and last-writer-wins holds for an existing row too — matching
the frequencies collection being `@OptimisticLock(excluded = true)` (a frequency change never 409s a
concurrent core/schedule/flags edit). The former per-row `data-version` sync in the typed edit
handler was dead state the payload never sent and is removed. The **custom** channel keeps its real
client-version optimistic-lock check (it echoes a `data-version`), so the two paths are now coherent.

The **value carries the same input limits as the typed frequencies** — up to three integer digits and
two decimals (0 – 999.99), matching the `precision = 5, scale = 2` column and the frontend
`^\d{1,3}([.,]\d{1,2})?$` pattern; the backend refuses any other value of either kind with `400`
(`AddFrequencyRequest`, `AddCustomFrequencyRequest`, `UpdateCustomFrequencyRequest`;
`MissionControllerSlimEndpointsTest`). The label is required and ≤100 chars. Custom channels are authored
in the edit mode's (**Verwaltung**) "Organisation" card under a "Weitere Frequenzen" editor (a list with an
"Frequenz hinzufügen" button plus per-row edit/delete, add/edit through a shared KRT modal — no native
dialogs) and shown **read-only** in the Übersicht "Funk" panel alongside the typed and per-unit
channels. They are non-PII planning data, forwarded through the peer redaction like the typed
frequencies, units and Ablauf steps.

The three mutations go through dedicated slim endpoints: `POST …/missions/{id}/frequencies/custom`
(add) and `PUT …/missions/{id}/frequencies/custom/{freqId}` (edit) each return the updated slim
frequency list; delete reuses the generic `DELETE …/missions/{id}/frequencies/{freqId}`. All are
`@PreAuthorize @missionAccessPolicy.canManageMission`. The edit path optimistic-locks on the
frequency row's own `@Version` (a stale echo surfaces as HTTP 409) and rejects reaching a typed row
through the custom path; the mission's `frequencies` collection is `@OptimisticLock(excluded = true)`,
so a frequency change never 409s a concurrent core/schedule/flags edit. The editor and overview Funk
fragments re-render in place via `krtFetch`/`krtRefreshMissionSection(['frequencies','overview'])` (no
reload) and propagate to peers through the mission's `mission:{id}` room on the shared live-sync socket (REQ-FE-010/015, ADR-0031, ADR-0094). Missionen is an audited
area: add/edit record `MISSION_FREQUENCY_CHANGED` and delete records `MISSION_FREQUENCY_REMOVED`,
carrying only the row id — **never** the free-text label — per REQ-AUDIT-001. Migration: V201
(`mission_frequency.name` + nullable `frequency_type_id` + the XOR check constraint).

### REQ-MISSION-015 — Create-time Ziele/Ablauf seeding, Verwaltung landing, and floating Speichern

**Seeding goals + steps at create.** The create form (`/missions/new`) carries the Ziele
(REQ-MISSION-019) and Ablauf (REQ-MISSION-009) editors as its optional sections **4 · Ziele** and
**5 · Ablauf**, after Einsatz, Zeitplan and Sichtbarkeit (until 2026-10-03 they sat above the
description field), so a planner can
lay out goals and steps in the same action instead of a follow-up per-item call. Both are **optional**
(an empty section seeds nothing) and can equally be added later through the edit mode's section editors.
Because the mission has no id yet, these are **client-side rows** — no per-row AJAX, no section version
— reusing the same `.ae-row` markup, the Klassifizierung `<select>` and the time/place `meta` field as
the Verwaltung editors. On submit the rows are serialized (blank-title rows dropped) into two hidden
JSON carriers (`objectivesJson` / `stepsJson`) bound to the `MissionForm`; the write controller parses
them into the backend `CreateMissionRequest`'s nested `objectives` / `steps` lists, which the service
persists onto the just-created mission at a contiguous `orderIndex` with **no** version check/bump (no
concurrent editor exists at create). The rows survive a validation-failure re-render (the JSON carriers
round-trip through the form binding and re-hydrate the editors on load). Missionen is an audited area:
each seeded goal/step records the same `MISSION_OBJECTIVE_ADDED` / `MISSION_STEP_ADDED` event as its
post-create counterpart, carrying only the id (plus the goal kind) — **never** the title — per
REQ-AUDIT-001. `CreateMissionRequest` stays the create-path security boundary (audit finding C-3):
`objectives` / `steps` are an explicit, `@Valid`-checked addition (non-blank title, valid kind), and
the id / orderIndex / step done-state remain server-stamped.

**Template, unit and frequency planning.** The same form opens with an optional template selector
and provides editable unit rows and mission-wide frequency rows for standalone and
operation-linked missions. `unitsJson` and `frequenciesJson` carry those rows. A frequency row is a
catalogue frequency type, offered to one row only, or a custom label, and is created with the
mission and audited as `MISSION_FREQUENCY_CHANGED`, like a frequency set afterwards
(REQ-MISSION-014). The applied template ID and version are separate from the editable values.
AJAX validation and template conflicts keep the open form intact. The scope, conflict behavior and transactional
write rules are specified by [REQ-MISSION-037](mission-templates.md#req-mission-037---apply-editable-template-rows-when-creating-a-mission).

**Landing in the edit mode after create.** A successful create redirects to the new mission's detail page
in its edit mode (`redirect:/missions/{newId}?tab=verw`, via the REQ-MISSION-004 `?tab=`
deeplink), so the planner keeps working (crew, refine goals/steps) instead of being dropped on the
list. The frontend create handler reads the created mission's id from the backend `MissionDto` response
for the redirect (replacing the former `redirect:/missions`).

**Sticky action row in the details form.** In the edit mode — also the sole pane on the create
page — the form's `.form-actions--sticky` (REQ-UI-027 pattern C) stays pinned above the footer while
the form scrolls: „Änderungen speichern" (create page: „Abbrechen" + „Einsatz anlegen"). The Save
keeps its `form="mission-form"` binding (the classic no-JS submit is unchanged). Deleting moved to
the head's overflow menu and the „Zurück" button to the head's back link (2026-10-03, superseding the
fixed `.footacts` bar of 2026-07-03).

**Full-width Details card on the create page.** The edit pane's two-column grid (`.pane-grid-2`)
carries the Details card in the left column and the edit-only editors (Ziele/Ablauf/Organisation/
Manager, all `th:if="${!isNew}"`) in the right. On the create page the right column has no content, so
the grid collapses to a **single full-width column** (`.pane-grid--single`, applied only when `isNew`)
and the empty right column is not rendered — the Details form stays centred beneath the page head
(at the `.form-layout` measure) instead of being stranded in the left half.

Amended 2026-10-03 (website overhaul phase 3): the create page wears the page head „← Einsätze /
Neuer Einsatz" and the form pattern C — numbered sections, Ziele and Ablauf as sections 4 and 5, and
the sticky actions „Abbrechen" + „Einsatz anlegen" — and lands in the edit mode instead of a tab.

**Enforced by:** `MissionTimelineCreateSeedTest` (create-time seeders: contiguous orderIndex, no version
bump, no re-fetch, id-only / kind-only audit) + `MissionServiceTest` /
`MissionControllerCreatePathTest` (create request wiring) + `MissionPageControllerTest` (create form) ·
**Code:** backend `CreateMissionRequest` (nested `NewObjective` / `NewStep`),
`MissionService.createMission` / `MissionTimelineService.addObjectiveAtCreate` / `addStepAtCreate`;
frontend `MissionForm` (`objectivesJson` / `stepsJson`), `CreateMissionRequest`,
`MissionWriteController.createMission`, `mission/mission-detail.html` (create sections + sticky actions),
`mission-create.js` and `mission-create-rows.js` (create form and planning rows).

### REQ-MISSION-020 — Manager-only add-by-id for the app *(removed)*

> **Removed 2026-10-17 (ADR-0268, #2638).** The endpoint existed only for the discontinued Android
> app and had no caller left, so `POST …/participants/by-id`, its handler and
> `AddParticipantByIdRequest` are deleted. A manager adds members on the web through
> `POST …/participants`, whose `MISSION_PARTICIPANT_ADDED` audit event (REQ-AUDIT-001) is
> unchanged. The text below is the record of what was removed.

A mission manager adds a registered member to the roster by user id through
`POST /api/v1/missions/{id}/participants/by-id` (owner decision 2026-09-22, ADR-0170 amendment).
It replaced the deprecated `POST …/participants` deleted the same day and was built for the Android
app's "Teilnehmer hinzufügen" on the public API vhost; with the app discontinued (ADR-0268) no
client calls it.

- **Gate:** `canManageMission(#id)` only — no self-enrolment branch (that is `…/join`).
- **Body:** `AddParticipantByIdRequest{userId}`, required; no free-text name, org units, comment or
  sign-up answers. The member's org units and payout default are stamped as on any registered add.
- **Answer:** the participant list, peer-redacted below Logistician (REQ-SEC-007).
- **Edge:** none — the backend is internal-only (ADR-0268) and the frozen contract set is gone
  (ADR-0269); the former `…/participants/add` is deleted.

**Acceptance**

- [x] A manager adds a member by id and gets the participant list; a non-manager — even naming
  themselves — gets 403; a body without `userId` is a 400; anonymous is refused (401).

**Enforced by:** nothing — removed with the endpoint. **Code:** none.

### REQ-MISSION-018 — Registration count on the mission list row

Every mission **list** row carries `registeredCount` — how many members and external participants
are registered for that mission. A `MissionParticipant` row **is** the registration (there is no accept/decline state to
weigh), so the figure is that row count. The web mission list shows it; it was added for the
Android app's mission tile ("{n} angemeldet"), because the count existed only on the **detail** DTO
and a list consumer could not show it without one detail read per row.

**No N+1.** The count is deliberately *not* read from the mission's lazy `participants` collection —
that would be one SELECT per row, which REQ-DATA-003 forbids. `MissionController.withRegisteredCounts`
resolves the whole page in **one** grouped statement via `MissionService.registeredCounts` →
`MissionParticipantRepository.countByMissions` (`MissionParticipantCount` projection, mirroring the
`BankAccountBalance` precedent of REQ-BANK-016), so a 100-row page costs two statements, not 101. A
mission with no participants produces no count row; the caller reads through a `0L` default, so the
field is never null.

The field is additive on the wire: it appears on every `MissionListDto` response, and consumers that
do not know it ignore it. The **frontend mirror record carries it too** — `DtoMirrorConsistencyTest`
requires every backend record component to exist on its frontend twin, because a template
referencing a missing one renders a 500. No web template reads it today; the mirror exists so one
safely can.

**Enforced by:** `MissionControllerLifecycleTest` (list endpoints route through the counted mapper) ·
**Code:** backend `MissionListDto.registeredCount`, `MissionMapper.toListDto(Mission, long)`,
`MissionController.withRegisteredCounts`, `MissionService.registeredCounts`,
`MissionParticipantRepository.countByMissions`, `MissionParticipantCount`.

### REQ-MISSION-030 — A failed option list is logged and named on the page

The detail page's select options — job types, crew roles, org units, frequency types, ship types
and, for an editor, the ships a unit can be assigned — are independent backend reads. The frontend
runs them in parallel through `ParallelPageLoader` (REQ-FE-030), and a failed read does not fail
the page:

- the list renders empty, so the rest of the page stays usable;
- the frontend logs **one WARN line per failed list**, naming the list by its model attribute and
  carrying no user data;
- the full render shows a warning above the tabs (`mission.options.unavailable`) that names every
  list that could not be loaded, so a user can tell a backend fault from a catalogue that really
  has no entries before saving a field from it. Fragment refetches carry no hint.

**Enforced by:** `MissionPageControllerTest` (one failing source: WARN line, empty list, hint key;
all sources loading: no hint key) · **Code:** frontend `MissionPageController.addOptionListsToModel`,
`mission-detail.html` (`mission-option-lists-unavailable`).

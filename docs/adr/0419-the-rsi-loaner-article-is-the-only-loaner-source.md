# ADR-0419 — The RSI loaner article is the only loaner source

- **Status:** Accepted
- **Date:** 2026-11-25
- **Deciders:** @greluc
- **Related:** spec [`hangar-loaner-matrix.md`](../specs/hangar-loaner-matrix.md) REQ-HANGAR-021…026 ·
  REQ-DATA-035 · REQ-DATA-038 · REQ-OBS-011 · ADR-0204 · ADR-0349 ·
  `catalogue/internal/loaner/LoanerArticleClient` · `catalogue/internal/loaner/LoanerMatrixReader`

## Context

Ships that RSI sells but that are not flight ready come with loaners: flight-ready ships a pledge
holder may fly instead. The Basetool needs that matrix to show members their loaners. Four
candidate sources were examined (issues #3667, #3668, #3671):

- **The RSI Knowledge Base article "Loaner Ship Matrix"** (article 360003093114). It is the
  official statement, public and readable without a key as JSON through the Zendesk Help Center API
  (`/api/v2/help_center/en-us/articles/360003093114.json`), with a weak `ETag` that answers
  `If-None-Match` with `304`. `en-us` is its only locale. Its body is one HTML table "YOUR SHIP" /
  "OUR LOANER(S)" of free-text names without manufacturers, partly grouped ("Hull D, E",
  "Pulse (+ LX)"), mixing three kinds of loaner (PU loaners of concept ships, the Arena Commander
  loaner of game ships, included vessels). Between 2018 and 2026 it changed five to seven times a
  year, with 44 to 68 rows.
- **UEX `GET /2.0/vehicles_loaners`.** Structured by UEX vehicle id, which `ShipType.uexVehicleId`
  already holds, but 21 of 52 rows differ from the article, 19 of them matching the article as it
  stood before its April or August 2026 revision, and it keeps at least 28 loaners of rows the
  article has since dropped.
- **The SC Wiki.** Its `loaner` field is scraped daily from the same article, matched by name, and
  never drops a row of a ship that left the article; its concept ships live on a separate route.
- **The game files.** They carry no loaner data at all.

RSI's Terms of Service § IV bar automated means — bots, scrapers, automated refreshing — used while
using or playing the RSI Services, and § XIII B bars copying RSI Content. No text covers the Help
Center API, which runs on Zendesk's account of Cloud Imperium; `robots.txt` leaves the article and
its API path open, and every public read answered `200` to a generic `User-Agent`.

## Decision

**The RSI Knowledge Base article is the only source of the loaner matrix, read weekly as JSON
through the anonymous Zendesk Help Center API and kept as revisions.**

1. **One source.** UEX `vehicles_loaners`, the SC Wiki and the game files play no part, neither as
   gap filler nor as drift warning: UEX and the Wiki are stale copies of the article, and the game
   files hold nothing.
2. **The read.** HTTPS to `support.robertsspaceindustries.com` only, the article id from
   configuration, the `en-us` locale, no redirect followed. Every read is conditional with the
   stored `ETag` and sends a `User-Agent` of its own with product, version and a contact URL.
   A small tokenizer of the Basetool's own (`LoanerArticleHtml`) reduces the body to plain-text
   rows; the markup is never rendered or kept (REQ-HANGAR-022).
3. **The weighing against § IV.** The read is a low, unobtrusive volume of a public API that
   `robots.txt` leaves open: one conditional request a week, which an unchanged article answers with
   an empty `304`, at an instant shifted by up to 12 hours so it never recurs at the same minute,
   plus an administrator's "read now" that the sync coordinator bounds. It is not a scraper of the
   RSI website and refreshes nothing automatically for a user. The raw article text never leaves
   the Basetool: members see at most resolved ship-type pairs, never the article's text.
4. **Revisions, kept and applied whole.** Every content hash the read meets is kept as a revision
   with its raw body, `updated_at`, "Last Updated" line, `ETag` and rows as written; nothing is
   filtered at import. A failed, empty or reshaped read changes nothing. A revision applies only as a
   whole, once every text in it has an administrator's confirmed mapping (REQ-HANGAR-027,
   REQ-HANGAR-031).
5. **The deliberate exceptions to "the article decides".**
   - A per-pair override (*Automatic* · *Grant* · *Do not grant*) keyed on ship types lets an
     administrator add a pair the article lacks or switch one off; it survives rewordings and
     revisions and is flagged when the article catches up.
   - An administrator can roll back to any kept revision whose texts are all resolved; it holds until
     the article changes again.
   - There is no master switch: loaners start with the first applied revision and stay. A single
     type's loaners stop through its concept-ship override, by ignoring its text or by *Do not
     grant*.

## Consequences

- The article's shape is a dependency the Basetool does not control. The read refuses anything but
  exactly one table with the two headers, more than 200 rows, a cell over 200 characters or a body
  over 1 MiB, records the attempt as `PARTIAL` and keeps the last revision; `LoanerMatrixReadStale`
  reports a week of such reads, `CatalogueAttemptIncomplete` the first one.
- Every text of the article needs an administrator's confirmation once — about 90 at the first
  read, then the new texts of each revision. Plain name matching only proposes, because grouped
  forms resolve silently to a single ship and the article also marks concept ships.
- If RSI ever objects or closes the API, the read stops with a `FAILED` attempt and the kept
  revisions stay in force; dropping the source is a change of this ADR, not of the code alone.

## Alternatives considered

- **UEX as the source**, alone or as a gap filler — stale against the article.
- **The SC Wiki as the source** — keeps dropped rows and has name gaps.
- **Manual maintenance only** — 50 to 70 rows several times a year, by hand.
- **An administrator uploading the article** instead of a read — the same text with more work and
  no `ETag`.
- **An HTML parser library** for the body — a new shipped dependency for one table of one known
  article.
- **UEX differences as warnings** — 19 of 21 were stale states, so they warn of nothing.
- **A daily read** — seven times the requests for a source that changes a few times a year.
- **A weekly cron at a fixed time, `fixedDelay` with a read at every start, a random instant in a
  fixed window, a cron plus a random wait** — each repeats or skips reads on deploys, or reads at
  the same minute every week.

# 12. Glossary

The domain is German and the code is English, so nearly every concept has two names. This table is
the mapping. It also names the pairs that are genuinely easy to confuse — those are the entries
worth reading even if you know the domain.

## 12.1 Organisation and tenancy

| Term | Means |
| --- | --- |
| **OrgUnit** | The tenant unit in the code. One of four kinds: `SQUADRON`, `SPECIAL_COMMAND`, `BEREICH`, `ORGANISATIONSLEITUNG`. |
| **Staffel** | A squadron — `SQUADRON`. The ordinary operational unit a member belongs to. |
| **Spezialkommando (SK)** | A special command — `SPECIAL_COMMAND`. Sits alongside the Staffeln, not under one. |
| **Bereich** | A division stacked *above* Staffeln and SKs. |
| **Organisationsleitung (OL)** | The organisation's leadership, at the top of the hierarchy. |
| **Bereichsleitung** | The leadership of a Bereich — Bereichsleiter, -koordinator and -operator, carried as membership flags. |
| **Leitung** | Leadership, both as a role and as the delegated administration page. |
| **Logistiker (einer Einheit)** | A member whose membership in that unit carries `is_logistician` **or** any leadership rank. Not the same as the flag alone: an officer of a unit is its Logistician without the flag being set. The web also grants it to a leadership rank's cascaded reach; the exchange does not (ADR-0257). |
| **Aktive Org-Einheit / pin** | The unit a member picks in the switcher, relayed as `X-Active-Org-Unit-Id` and stored per member (REQ-ORG-031). It counts only when the member may select the unit; reads, writes, role powers and create-time stamping then act in that unit alone, an admin's included (REQ-ORG-032, ADR-0374). |
| **„Alle meine Org-Einheiten"** | The context without a pin: the union of a member's units, named so in the switcher and the title. An admin's counterpart is „Alle Org-Einheiten", every unit (REQ-ORG-024). |
| **Stampable unit** | A unit a new row lands in without a pick: the owner's or creator's direct memberships on active units, none while they lack `KRT Member` (REQ-ORG-004). |

> **`owning_org_unit_id` vs `responsible_org_unit_id` / `requesting_org_unit_id`** — not synonyms.
> Staffel-scoped aggregates (Mission, Operation, Ship, InventoryItem, RefineryOrder) carry
> `owning_org_unit_id`, nullable for deliberately *ownerless* rows. Mission templates always carry
> an explicit `owning_org_unit_id`. Job Orders are scoped by a
> **pair**: the responsible unit coordinates the work and the requesting unit commissions it.
> The common order audience governs reading; processing authority and either unit relationship
> are distinct concepts.

## 12.2 Features

| Term | Means |
| --- | --- |
| **Startseite / Dashboard** | The home page after login: a personalisable board of widgets such as the announcement, the next days, the next missions, favourites and unread notifications (see §12.6). |
| **Einsatz / Mission** | A planned squadron mission members sign up to, check in and out of, and are paid for. Non-internal missions are visible to the whole organisation, not only to the owning unit. |
| **Einsatzvorlage / Mission template** | An org unit's named, reusable plan containing goals, procedure steps and unit planning rows. See [REQ-MISSION-035](../specs/mission-templates.md). |
| **Operation** | A grouping of missions with per-participant finances and a mark/clear payout gate. |
| **Auftrag / Aufträge** | The JobOrder queue of three exclusive kinds — material, item and aUEC procurement (`JobOrderType`); the terms are in section 12.9, the canonical rules in [orders-core.md](../specs/orders-core.md). |
| **Eintragung / material promise** | A Staffel's still-outstanding material/quality contribution within its single order participation. It is distinct from actual stock and historically credited provision (section 12.9). |
| **Materialbedarf** | The cross-order demand overview: what each responsible unit still has to gather per material, with booked stock and signed-up claims side by side. |
| **Qualitätsstufe** | A catalogue tier a material requirement is stated in — a code, a floor (0–1000) and two labels, maintained by an administrator. „Keine" (floor 0) accepts any stock, „Gut (650+)" only 650 and up. An order's linked stock counts toward exactly one of its tiers (REQ-ORDERS-036/037, ADR-0241). |
| **Gefordert / Übergeben (requested / handed-over credit)** | A material line's requested amount, which a handover never lowers, and the part of handed-over stock credited to it. The open need is requested minus credit; what a delivery adds beyond every eligible line is its surplus (Überschuss) (REQ-ORDERS-077, ADR-0400). |
| **Lager** | The warehouse — org-scoped, append-only stock: book in/out, **umbuchen** (transfer), earmark to orders and missions. |
| **Mein Lager / Einheitslager** | The two options of the Lager tab. **Mein Lager** lists the member's own rows, personal and shared; the **Einheitslager** (`storage=all`) lists the shared stock of the units the member belongs to and of the units their Logistician grant reaches — never another unit's pool or anyone's personal rows (REQ-INV-002, REQ-ORG-003). |
| **Umbuchen** | Transferring stock, individually or for a whole marked selection at once. |
| **Pledge** | An RSI purchase in a member's hangar, one or more ships plus extras, with an id, a date, a price and whether it can be melted or gifted. An imported ship carries its pledge data, shown only to its owner and to admins (REQ-HANGAR-015, ADR-0295). |
| **Ship origin** (Herkunft) | Whether a ship is pledged (`PLEDGE`, „Gepledged"), bought in-game (`IN_GAME`, „Ingame gekauft") or of unknown origin (`UNKNOWN`). A patch wipe removes only in-game ships; a ship from a file import or with a pledge id is locked to pledged. Private like the pledge data, exchanged with the member's own client (REQ-HANGAR-017, REQ-XCH-057, ADR-0386). |
| **Gestohlen** | The marker on Lager stock that is stolen cargo (REQ-INV-053). Part of the stack identity, so stolen and legitimate stock never share a stack or merge; carried by every move, shown as a danger chip wherever stock appears, and gated by a server switch. |
| **Materialbörse** | The org-wide exchange board. **Angebote** are offers of owned stock; **Gesuche** are requests, optionally with a minimum quality and a desired quantity. |
| **Raffinerie** | Refinery — job orders, material handovers and the planet-aware materials matrix. |
| **Kartellbank** | The organisation bank: a double-entry, append-only ledger with accounts, a holder registry, per-account grants, approval ladders and PDF statements. |
| **Mein Inventar** | A member's own item list and unlocked crafting blueprints. |
| **Blueprints** | Crafting recipes a member has unlocked (**Meine Blueprints**), and who across the organisation can craft an item; **Standard-Blueprints** are granted to every account automatically. |
| **Hangar** | Ship tracking, per member and per org unit. |
| **Ruf / Rufstufe / faction standing** | A member's rank in one scope of a game faction's reputation (Rufbereich, e.g. the faction's general reputation or its security work), picked from the ladder the P4K import keeps; one per member, faction and scope (`REQ-REP-001`, `REQ-REP-002`). |
| **Materialien** | The material catalogue everything points at, with its units and aliases; fed partly from UEX and the SC Wiki. |
| **Buchungsantrag / Anträge** | An org unit's deposit or withdrawal request in the Kartellbank, confirmed or rejected by the bank officers. The **Bank** tab of **Meine Einheit** (`/org-unit-bank`) is a unit's own view of its account and requests. |
| **Benachrichtigungen** | A per-user inbox fed by admin-maintained **Benachrichtigungsregeln** and pushed live. |
| **Patchwechsel / Patch change** | An admin's record of a Star Citizen patch and its options, made once for every org unit; its effects run at the trigger, all or nothing (REQ-PATCH-001, ADR-0380). Hotfixes are not recorded. |
| **Patch-Art / Patch kind** | What a patch kept: **Rebuild** (a long-term persistence rebuild: stored items, materials, aUEC and ships survive) or **Full Wipe** (only pledged ships and blueprints survive). The kind presets a patch change's options (REQ-PATCH-002). |
| **Live-Zeit / Live time** | When the patch went live in the game: the cutoff of every effect of its patch change, which touches only what was created or started before it, and fixed once triggered (REQ-PATCH-003, ADR-0381). |
| **Wipe-Gruppe / Wipe group** | A fixed set of catalogue types a patch change can wipe: consumables, FPS equipment, ship components and vehicle weapons, raw, refined and no-refine materials, other items (whatever no group claims) and in-game ships (REQ-PATCH-010). |
| **Ausnahme / Wipe exception** | A single game item, or a material in every quality, whose stock a patch change keeps although its group is wiped, or wipes although its group is not (REQ-PATCH-011). |
| **Home-Location-Abfrage / Home-location phase** | The period in which members are asked at their next login for their new home location after a patch change, until each has chosen, the admin ends it or a newer patch change supersedes it (decision #3252). |
| **Währungs-Wipe / Currency wipe** | The option of a patch change that follows a wipe of the game's money: the Kartellbank is reset to its balances as of the live time, earlier Bank requests and order Bank attempts are cancelled, the aUEC holdings of the live time become real shortages and earlier commitments end (REQ-PATCH-040, ADR-0384). |

## 12.3 Architecture and operations

| Term | Means |
| --- | --- |
| **Audited area** | One of the nineteen areas (the bank and eighteen `AuditDomain` values) whose every state-mutating activity is written to the append-only trail (`REQ-AUDIT-001`). |
| **Live update** | A single client's own mutation updating the DOM **in place**, with no full-page reload (`REQ-FE-*`). |
| **Live sync** | A *peer's* change propagating to other viewers over `/ws/sync`, fanned across replicas by Redis pub/sub. Not the same thing as live update, and both are required. The backend's parallel SSE bridge for the app is discontinued (ADR-0274) — see §12.5. |
| **Discord-Registrierung / approval queue** | A self-service sign-up through Discord waits here as `PENDING` and sees nothing until an admin approves, rejects or links it to an existing account. |
| **Löschantrag** | A member's request to have their account deleted, decided in the admin area (GDPR erasure). |
| **RSI-Handle** | A member's optional Star Citizen account handle, entered on their own profile, unique across members and seen only by them and `ADMIN` (REQ-SEC-072). It counts as one of the member's names for the Personensuche and the erasure, and it is what a connected application's account check compares against, without ever getting it back. |
| **Quadlet** | systemd's declarative container units (`.container`, `.network`, `.volume`), generated here from the compose files. A container is a systemd service. |
| **Rootless** | Containers run under an unprivileged user's systemd instance, with no root daemon and no socket. |
| **subuid translation** | A container uid *N* appears on the host as `subuid_base + N − 1` (base 100000 here). See §7.1 — this is the single most common source of "the container cannot read its own file". |
| **Config bundle** | The promotable, signed OCI artifact carrying host configuration (ADR-0049). Distinct from the **provider-JAR bundle**, which carries the Keycloak SPI and is deliberately a *separate* artifact (ADR-0055). |
| **Promotion** | Moving a `:stable` tag onto a chosen digest. A deliberate human act; the deploy timer only consumes it. |
| **Edge** | The nginx container terminating TLS 1.2 and 1.3 for the three public names, serving HTTP/1.1, HTTP/2 and HTTP/3; it runs in the host's network namespace behind the kernel redirect (ADR-0439). **acme** is a separate container that issues and renews the certificates it serves. |
| **Edge firewall** | The host nftables table `inet basetool_edge`: the redirect of `:80`/tcp and `:443`/tcp+udp to the edge's unprivileged ports, and the egress limit that admits the edge's outbound connections to its upstreams' loopback ports only (ADR-0439). |
| **Ingest** | The internet-facing gateway module serving the **Exchange (API)** of approved clients, the SC Extractor included, and the single **public API entry point** (ADR-0268); its former `/v1` extractor routes were removed on 2026-09-28. Owns no database; relays to the backend internally. |
| **Public API entry point** | The ingest gateway, alone (ADR-0268). Every API interface reachable from the internet is on it: `/exchange/v1/**` and the connected-apps surface. The backend API is internal-only and has no public hostname; the web UI, Keycloak and Grafana are public surfaces but not APIs. |
| **Internal callers of the backend** | Exactly three (ADR-0268): the `frontend` module over `net-backend-frontend`, the `ingest` gateway over `net-backend-ingest`, and the **Keycloak SPI**, which calls `POST /internal/discord/account-existence` on a shared secret (REQ-SEC-022). A token is accepted only from the first two, matched on `azp` (ADR-0270); anything else reaching `/api/v1` is a defect, not a configuration option. |
| **Handoff** | The single-use Redis entry through which ingest passes a matched draft to the member's browser for review. |
| **Exchange (API)** | `/exchange/v1/**` on the ingest gateway: the capability-scoped contract through which approved external clients sync the member's own data and, for a Logistician, their units' org stock (`REQ-XCH-*`, ADR-0216, ADR-0257). Not the backend API, and not the **Materialbörse**, whose code is named `MaterialExchange*`. |
| **Capability** | An OAuth scope such as `exchange.stock.write` — what an external client is approved for and a member consents to. A route passes only when its capability is both in the token and granted to the client in the registry. |
| **Client registry** | The backend's table of approved exchange clients with their status and capabilities, plus the global exchange switch and the bank switch (REQ-BXCH-006); `ADMIN` only, audited as „Verbundene Anwendungen“ (REQ-XCH-003). |
| **Registry mirror** | The JSON copy of the client registry under `exchange:registry` in Redis, which the gateway reads. Restrictions reach it before their commit, everything else after, and a 60-second reconcile repairs it. |
| **Verbundene Anwendungen** | „Connected applications": the member's page (`/connected-apps`) for their clients, installations, activity, disconnect, undo and mass-change confirmation; the admin page of the same name holds the registry and the **bulk undo** of one client for every member. Also the audit area (`CONNECTED_APPS`) of registry changes, disconnects, departures, undos, bulk undo runs and confirmed mass changes. |
| **Installation** | One external client on one PC, identified by its DPoP key thumbprint and shown by an opaque id and a client-supplied label; revoked one by one. |
| **Change feed** | `exchange_change`: the trigger-written log of which member's blueprint, lot, ship or loaner, or which unit's org-stock lot, changed, in which transaction and by which writer (`web`, `app`, `client`, `system`). A client reads it after a cursor; a snapshot ends with one (ADR-0224, ADR-0257). |
| **Tombstone** | A feed entry for a key that is gone, saying who removed it and when; live for 90 days. A client may not re-add what another channel removed without asking the member (`REMOVED_ELSEWHERE`). |
| **Journal** | `exchange_journal`: every entry an exchange write changed, before and after, kept 90 days. The guard counts removals from it and the undo restores from it. Not the audit trail, which records the same write for people. |
| **Stack / Lot** | A Lager **stack** is the Lager's stock identity — owner, material, location, quality, „gestohlen", personal flag and org-unit pool. An exchange **lot** is material + location + quality + „gestohlen" over every row the member holds, personal and shared, summed across org-unit pools (ADR-0230), with its **split** into personal stock and the member's own part of each pool (REQ-XCH-016). One lot can span several stacks. |
| **Pool / Org-Bestand** | A **pool** is one unit's shared (non-personal) Lager stock. The **org stock** (`orgstock`) is what the exchange serves of the pools of the units a member belongs to directly — the web's „Einheitslager" without oversight reach. Its lot is keyed by unit first, so one material in two units is two lots (REQ-XCH-042, ADR-0257). „Staffellager" is colloquial for a Staffel's pool. |
| **Holder ref** | The pseudonym of a holder in the org stock's single entries: an HMAC of the user id under a salt per exchange client, so one member looks the same at one client and different at every other (REQ-XCH-043, ADR-0257). |
| **Draft** | A client upload staged for review in the browser — a blueprint import or a refinery order — that writes nothing until the member saves it through the ordinary path. Distinct from a **mass change held for confirmation**, which is a staged change set. |
| **Restore drill** | The weekly job that restores the **latest snapshot** into a throwaway PostgreSQL and scores eight artifacts. It reports on the *snapshot*, never on the host. |
| **Conformance suite** | `check-conformance.py` — invariants asserted against a **running host**, because the recurring defect class is configuration that is correct on disk and not in force in the process. |

## 12.4 Names that mean less than they look like

| Looks like | Actually |
| --- | --- |
| `basetool_docker_cleanup_*` | The cleanup job's **former** metric name. The alert accepted it while the rename crossed two delivery channels, until 2026-09-22 — §11.1. Nothing writes it. |
| `versions.properties` | Removed 2026-09-23. It held zero versions; `./gradlew refreshVersions -PrefreshVersions` recreates an empty one, which is gitignored. Versions live in `gradle/libs.versions.toml`. |
| `keycloak.<domain>` in `edge-certs` | A fifth certificate directory that nothing serves and nothing renews, left from before ADR-0166. |
| `BASETOOL_COSIGN_VERIFY=false` | A break-glass for a Sigstore outage, **not** the way to run an unsigned image. The sanctioned override for a different signing identity is `BASETOOL_COSIGN_IDENTITY_REGEXP`. |

## 12.5 Discontinued with the Android app

The native app is discontinued (issue #2638) and members use the installable web app instead, which
is the frontend itself (ADR-0164). The six terms below named things the app was the only reason for.
The decision to end each is recorded, and the code and configuration are removed in the sub-issues
named; nothing new may be built on them.

| Term | Actually |
| --- | --- |
| **API vhost** (`api.profit-base.online`) | The backend's public vhost (ADR-0135), **discontinued by ADR-0268**: the backend is internal-only and the ingest gateway is the only public API. Removed in #2672, together with the DNS record, the certificate SAN, the edge's `50-api` vhost template, the admission include and the `net-proxy-api` network — and replaced by a probe asserting the host does not resolve. |
| **Frozen contract**, **contract tiers T0 / T1** | `contract-tiers.txt`, `ContractTiers`, `x-contract-tier`, `ExternalContractTest`, the app call lists and the declared-break ledger (ADR-0136, ADR-0234), which froze `/api/v1` because one client could not redeploy. **Discontinued by ADR-0269**, removed in #2673; `/api/v1` is back under REQ-API-001's atomic-deploy carve-out. The **Exchange (API)**'s freeze is a different thing and stays (ADR-0219). |
| **App floor**, **version policy** | `GET /api/v1/app/version-policy` and the release-bound minimum app `versionCode` behind the non-dismissible update wall (ADR-0234). **Discontinued by ADR-0269**, removed in #2673: no release raises a floor, and no deploy waits on one. |
| **Retired operation** | A path that answered `410 APP_UPDATE_REQUIRED` after a declared hard-cut break (`retired-operations.txt`, `RetiredOperationFilter`, REQ-API-020). **Discontinued by ADR-0269**, removed in #2673. |
| **App live-sync bridge** | `GET /api/v1/live-sync/stream` and `POST /api/v1/live-sync/changed` in the backend, with their own topic registry, authorizer and buckets (ADR-0143). **Discontinued by ADR-0274**, removed in #2673: the installable web app is the frontend, so a PWA tab uses `/ws/sync` like any other tab. |
| **App Link** | `/.well-known/assetlinks.json`, `/app/callback` and `/app/link-help` on the frontend, which made an Android App Link verifiable and caught a member mid-login (REQ-SEC-038). **Discontinued with the app (ADR-0268)**, removed in #2674 together with the `basetool-android` Keycloak client. |

## 12.6 Navigation, home dashboard, officer reach, minimum stock

These terms come with ADR-0297…0302 (map #2800).

| Term | Means |
| --- | --- |
| **Navigationseintrag / navigation entry** | One page or one tab of a tabbed page as the navigation knows it: a link in the sidebar, a target of the quick access, a favourite, a tab-bar slot or a start page, named by a stable entry key such as `missions.list` from the frontend's `NavigationRegistry` (REQ-UI-026, REQ-UI-032, ADR-0297). Single missions, operations or materials are entities, not entries. |
| **Entry key** | The stable id of a navigation entry, such as `missions.list` or `orders.demand`, from the frontend's entry registry. Every stored preference names an entry by its key, never by its URL; the backend checks only the key's format, and a key the user may no longer see is deleted on the next load (ADR-0298). |
| **Favoriten / favourites** | The user's starred entries, at most 12, in their own order, shown as a group at the top of the navigation while the entry also stays in its task group. One list serves both modes; an admin entry shows only in admin mode. An entry unavailable in the active context renders greyed out (REQ-UI-032). |
| **Ausgeblendeter Eintrag / hidden entry, „Mehr“** | A page the user hid: it moves into the collapsed „Mehr“ area at the end of the navigation and leaves the quick access with its tabs. Only pages can be hidden, personal pages never; favourite and hidden exclude each other per entry key (REQ-UI-032). |
| **Anpassen / edit mode** | The edit mode of the navigation and of the dashboard: star, hide and up/down per link, up/down per group, the „Tab-Leiste“ pickers, the catalogue and the options per widget. No reorder needs a drag (REQ-UI-031, REQ-UI-032, REQ-UI-034). |
| **Häufig / frecency ranking** | The quick access's ranking by how often and how recently an entry was visited, kept per device in the browser and decaying over about 30 days. It ranks typed results and fills the empty palette after Favoriten and before Zuletzt; the sidebar never reorders itself (REQ-UI-033). |
| **Darstellung** | The profile section, and the server-side preference section, holding the desktop mode, the shortcut switch and the start page per mode (REQ-UI-032, ADR-0298). |
| **Desktop-Modus / desktop mode** | How the navigation sits on a desktop: the **Drawer** (default), the **Rail** of one icon per group with flyouts, from 1025 px, or the **angeheftete Seitenleiste** (pinned labelled sidebar), from 1280 px. One mode for member and admin mode; below 1025 px the drawer and the tab bar apply (REQ-UI-026, ADR-0297). |
| **Tab-Leiste / tab bar** | The phone's bottom bar: three slots the user chooses, „Meldungen“ and „Menü“ fixed, one bar per mode. In **automatischer Belegung** (automatic assignment) the slots follow the favourites, then the default; the first edit stores all three slots as **feste Belegung** (explicit assignment), and „Tab-Leiste zurücksetzen“ returns to automatic (REQ-UI-026, REQ-UI-032). |
| **Stand-in** | What a tab-bar slot shows while its entry is unavailable in the active context or was deleted: the next favourite not yet shown, else the next free default entry. A slot unavailable only in the context keeps its stored choice (REQ-UI-032). |
| **Dashboard** | The personalisable home page of widgets in two columns (2 : 1), one layout per mode; the logo always leads to it. It is what the **Startseite / Dashboard** above shows (REQ-UI-034, ADR-0299). |
| **Widget / Widget-Instanz** | A **widget** is a dashboard card type from the catalogue, shown only to users who may read its data; a **widget instance** is one placed copy of it with its own options (org unit, time range, row count, status filter) and its own version. A widget may be placed more than once, at most 12 instances per mode (REQ-UI-034, ADR-0299). |
| **Startseite / start page** | The page or tab a user chose to land on after login, on launching the installed app and, for the admin start page, on switching into admin mode; one per mode, chosen under „Darstellung“. A deep link wins, and a start page no longer permitted falls back to the dashboard (REQ-UI-034). |
| **Mindestbestand / Zielbestand** | Minimum and target stock level of one unit's pool for a material in an optional quality tier, or for a game item; target ≥ minimum > 0. Free stock is allocated exclusively from the highest tier down, each level up to its target, and a level is **niedrig** (low) below its minimum. Not the same as the open supply needs, which the tab shows beside each level as requested without subtracting them (REQ-INV-067, REQ-INV-068, ADR-0302). |
| **Bearbeiter / assignee** | A person entered on a job order to work on it (`JobOrderAssignee`), with an optional note; „Ich bearbeite“ lists the orders where the user is one. An **externer Bearbeiter** (external assignee) is not a direct member of the processing unit: the entry alone lets them read the whole order, edit their own note and remove themselves, as long as the entry exists — an exception to org-unit tenancy (REQ-ORDERS-047, ADR-0301). |
| **Lesemenge / read set (job orders on the exchange)** | The job orders a connected application reads for a member: those whose requesting, responsible or actively supporting unit is an active unit the member directly belongs to, and those the member is an assignee on — never the Profit-wide read, the cascade or the aUEC holder link (`JobOrderExchangeReadSet`, `JobOrderReadCheck.OWN_RELATION`, REQ-OXCH-001, ADR-0407). |
| **Offiziersreichweite / officer reach** | Where a member counts as an officer, derived per org unit from leadership seats only: a Staffel or SK leadership seat for its own unit, a Bereich rank for the Bereich and its direct children, the OL for every unit, each seat requiring the role `KRT Member`. An officer check evaluates it in the target's owning unit. It retires the Keycloak role `OFFICER` and grants no manual override (ADR-0300). |

## 12.7 P4K catalogue

These terms come with ADR-0335…0347 (map #2884); the rules are in
[`p4k-catalogue.md`](../specs/p4k-catalogue.md) (`REQ-P4K-*`).

| Term | Means |
| --- | --- |
| **P4K catalogue** | The JSON export p4kx writes from the game archive (`Data.p4k`), uploaded by an admin as `.json`, `.json.gz` or `.json.zst`. It leads what the archive holds (identity by DataForge GUID, names, type, size, grade, crew, recipes, starmap, loadouts); UEX leads prices, stock and terminals, and the SC Wiki fills gaps. Only `LIVE` catalogues of `schemaVersion` 2 are read (REQ-P4K-001, ADR-0335). Its contract is p4kx's [`basetool-catalog.md`](https://github.com/p4kx-org/p4kx/blob/main/docs/basetool-catalog.md). |
| **Catalogue kind** | One top-level list of the catalogue — `items`, `ships`, `manufacturers`, `commodities`, `blueprints`, `resourceGroups`, `starmapObjects`, `shops`, … — with its own `completeness` (`complete` or `partial`). The import ignores kinds it has no consumer for. |
| **Catalogue domain** | One slice of the catalogue an exchange client fetches and is granted as a unit, with its own snapshot version and read scope `exchange.catalog.<domain>.read` — `manufacturers`, `items`, `ships`, … It bundles one or more catalogue kinds with the rows that only make sense beside them; distinct from a **catalogue kind**, the import's unit of completeness (REQ-CATX-001, ADR-0465). The same read scope admits `catalog/resolve` for the domain's kinds and, for `starmap`, `catalog/locations` (REQ-CATX-028, ADR-0469). |
| **Import run** | One successful APPLY of a catalogue, recorded in `p4k_import_run` with its Build, patch version, completeness and counts, and never pruned. Every row the run matched carries its id (`p4k_seen_run_id`). A PREVIEW is no run (REQ-P4K-005). |
| **Product key** | The key of a blueprint product, what a member owns: the lower-case DataForge GUID of the item the product produces (`blueprint.produced_item_guid`, written by the P4K import), or the normalised output name as a fallback until the import resolves it. Personal and default blueprints, aliases, the Materialbörse and the exchange feed hold the same key (REQ-INV-070, ADR-0343). |
| **Change report** | The rows of `p4k_import_change` of one run — added, vanished, reappeared, changed, unmatched and review — shown on `/admin/p4k-import`, never pruned, except that a later run that reads a kind completely replaces the kind's unmatched rows. Not the `external_sync_report`, which receives only the run summary and the disagreements between sources (REQ-P4K-014, ADR-0336). |
| **Review list** | The open review cases: a lasting status on the case (`p4k_review_case`, one per kind, GUID and reason; `open` / `reviewed`), not a per-run copy. An admin can keep or hide a row, assign a resource, or confirm an eligible source proposal. The workspace groups related findings and rechecks their source evidence at confirmation (REQ-P4K-016, REQ-P4K-049). |
| **Playability** | The catalogue's classification of a ship or item: `player`, `ai`, `mission`, `special` or `null`. Only `player` is ever created; `null` and `special` are **unclear** and go to the review list (REQ-P4K-009). It means "has the markers of a player entity", not "a player can obtain it". |
| **Variant group** | Ships or items the catalogue marks as structurally identical through `variantOf`, which names the group's base. A class name resolves to its own ship type, else to its base's; variants are never merged (REQ-P4K-032, ADR-0341). |
| **Starmap object** | A node of the game archive's location tree (`starmap_object`): star system, planet, moon, station, jump point, POI, with parent and position. It leads the location tree; the UEX location tables are the trade layer that links to it (REQ-P4K-034…038, ADR-0345). |
| **Lagerort / storage place** | A `location` where stock can lie. It sits on a starmap object, shares its id and exists only once an admin confirmed it; neither UEX nor the import creates one (REQ-P4K-036, REQ-P4K-115, ADR-0480). |
| **Fire-mode entry** | One row of `game_item_weapon_mode`: a weapon's projectiles per discharge, damage of one projectile and discharges per minute, a beam's damage per second and damage ranges, or a tool beam's repair rates, material efficiency, dose or collection rate, for one fire mode and ammunition, the primary ammunition first, written by the P4K import only. A mode whose values the catalogue does not state has an entry without values (REQ-P4K-030, ADR-0449). |
| **Mining laser values** | One row of `game_item_mining_laser`: a mining laser's throttle minimum and its modifiers as changes in percent (instability, optimal charge window size and rate, resistance, shatter damage, cluster factor, catastrophic charge rate, ore filter), written by the P4K import only and shown after the fire-mode entries of its recipe. Its power and ranges are its beams' fire-mode entries (REQ-P4K-105, ADR-0449). |
| **Loadout values** | The values of a part a ship loadout adds up and no page shows on its own, such as what a cargo grid holds, one table per kind and one row per item, written by the P4K import only (REQ-P4K-119). |
| **Item fact** | One row of `game_item_fact`: a value a shield generator, quantum drive, suit or vehicle armour or resource component states beside the blueprint stat base values, such as a shield's resistance range per damage type, a quantum drive's spool-up time, an armour's damage threshold or a component's power draw, with its unit and origin, written by the P4K import only and delivered in the exchange catalogue's item `stats` (REQ-P4K-111). |
| **Mass guard** | The 5 % threshold above which the orphan sweep of a kind stamps nothing, and a table of item values loses no row, unless the admin ticks "apply marking anyway" for that run (REQ-P4K-012, ADR-0336). |
| **P4K stamp** | `p4k_deleted_at`, set by the orphan sweep on a row a complete kind no longer lists: the row leaves every picker and search, its references stay with a "no longer in the game" notice, and it wins over UEX and the Wiki (REQ-P4K-011, REQ-P4K-013). |
| **Value origin** | Whether a stored catalogue value comes from unencrypted game files only (`UNENCRYPTED`) or not (`ENCRYPTED`), from p4kx's `containsEncryptedSource` marker. The P4K import keeps it per column with a digest of the value, so it holds only while the column holds that value; a value without one counts as `ENCRYPTED` (REQ-P4K-085, ADR-0448). |
| **Nicht im Spiel / not in the game** | A ship type the P4K never matched (`p4k_uuid` null) that is no concept ship, such as a stale second row of a game ship, an edition of a game ship or a module: no picker offers it and no write sets it anew, while a hangar ship, mission unit or template unit that has it keeps it with the "Nicht im Spiel" notice (REQ-P4K-080, ADR-0404). |
| **Konzeptschiff / concept ship** | A ship type RSI lists as not flight ready for players (in concept or in production), whether or not the game files hold a record for it, such as the Javelin with its P4K GUID or the Hull D without one; an edition of a concept ship is one too. p4kx's non-flight-ready dataset, the loaner matrix (for a type without a GUID) and the administrator's three-state override on `/ship-data` mark it; a member may hold one, always `PLEDGE`, but no mission, template or profit calculation takes it. UI: „Nicht flugbereit", chip „Konzeptschiff" (REQ-P4K-081, ADR-0420). |
| **RSI-Identität / RSI identity** | RSI's own key of a ship a ship type stands for, held in `ship_type_rsi_identity`: the RSI ship id (unique across all types), the store slug and the store name, from p4kx's curated `shipStoreSlugs` binding or `shipStorePledges` dataset. A type can hold several; a merge moves them to the survivor and no import removes one. The pledge dataset marks concept ships with RSI's stage, and the UEX sync, the ship matching, the twin merge, the loaner proposals and the Exchange's `rsiName` find a type by it (REQ-P4K-087, ADR-0451). |
| **Haltbarer Schiffstyp / holdable ship type** | A ship type a member may hold in the hangar: an offered type (P4K GUID, neither hidden nor retired, no concept ship) or a concept ship that is not hidden (`OfferedShipTypes#isHoldable`, REQ-P4K-080, ADR-0420). |
| **Korrektur / correction** | One value of the P4K export a curator (`CURATOR`) or scmdb (`SCMDB`) says is wrong, replaced on every import until it is lifted: addressed by the record's kind and GUID, a field path and a list index, with a German and an English reason. A curator's wins over scmdb's on the same value. It is no edit of a catalogue row: the overlay changes the parsed export before the reconcilers read it (REQ-P4K-091, REQ-P4K-092, ADR-0454). |
| **Rohwert / raw value** | The value the P4K export carries where a correction sits. A correction stands against one raw value; a run that sees another opens a review case, and one that sees the corrected value opens a case that CIG fixed the file (REQ-P4K-094). |
| **Korrigierter Wert / corrected value** | The value a correction puts in place of the raw value, as the canonical JSON of the field's type; `null` on a list entry removes the entry (REQ-P4K-091, REQ-P4K-092). |
| **scmdb-Liste / scmdb list** | scmdb's list of known errors in CIG's game data for one build (`cig_data_issues-<version>.json` in `KrovaxCode/SCMDB_DATA`). The list in force maps onto `SCMDB` corrections at every APPLY; a curator can disable one of them by its address (REQ-P4K-096…099). |
| **Aufheben / lift** | Ending a correction, through the API or as the decision on its review case: it stays as history with who lifted it, and the next APPLY imports the raw value again (REQ-P4K-093, REQ-P4K-095). |
| **Nicht erhältlich / unobtainable item** | A game item an admin hid as not obtainable in the game (`game_item.unobtainable_since`, `/admin/items`): it leaves every item picker and no new write takes it, while existing entries keep it without a notice. Not a P4K stamp or a review-case hide: no import writes it, and an admin offers the item again (REQ-P4K-048, ADR-0373). |


## 12.8 External catalogue reconciliation

| Term | Means |
| --- | --- |
| **Source record** | One record identified by its supplier, such as one UEX item or vehicle id. Two source records claiming one game UUID are not automatically the same game asset. |
| **Source census** | A complete enumeration of usable identities in one source, game build and requested scope. It describes what was supplied, not what the application successfully stored. |
| **Player-relevant scope** | The Wiki's selection of assets intended for player-facing use. An asset omitted from this selection may still exist in the source. |
| **Sync attempt** | One attempt to fetch and apply a source catalogue or one of its slices. It has an outcome even when it changes nothing or produces no anomaly. |
| **Catalogue redirect** | A lasting equivalence from a retired duplicate's local id to its surviving game asset, with both original source states retained. It does not merge genuine variants. |
| **Source enrichment** | Attributed supplemental facts, including their units and loading state, that do not replace another source's authoritative facts. |
| **Loaner-Matrix / loaner matrix** | The RSI Knowledge Base article "Loaner Ship Matrix": a table of ships that are not flight ready (and some that are) with the flight-ready ships RSI lends their holders. The only loaner source (ADR-0419); read weekly from its own host and never shown to members as text ([`hangar-loaner-matrix.md`](../specs/hangar-loaner-matrix.md)). |
| **Matrix-Revision / matrix revision** | One kept state of the loaner matrix: a period in which the article's body had one content hash, with its raw body, "Last Updated" stamp, `ETag` and rows as written. A new `updated_at` alone makes no revision; a reshaped or failed read keeps none (REQ-HANGAR-023). One revision is in force, the one last applied; it applies as a whole once every text is resolved (REQ-HANGAR-031). |
| **Paar-Einstellung / pair override** | An administrator's setting of one loaner pair "granting type → loaner type": *Automatisch* (the article decides), *Gewähren* (an entry of their own) or *Nicht gewähren* (an article pair switched off), keyed on ship types so it holds across rewordings, revisions and rollbacks. The effective pairs are the applied revision's pairs without the switched-off ones, plus the own entries; the grant rule still applies (REQ-HANGAR-038). |
| **Loaner** | A flight-ready ship RSI lends the holder of a concept ship, kept as a ship row with the origin `LOANER` that only the system creates and ends: one per member and type, as long as one of the member's own ships grants it under the applied revision. The member sets its location, fitted mark and unit only, and may hide it: a hidden loaner counts nowhere and is offered nowhere (REQ-HANGAR-034…036, REQ-HANGAR-044, ADR-0421). |
| **Gewährendes Schiff / granting ship** | A member's own ship (never a loaner) whose type is a concept ship and maps to a confirmed ship text of a row of the applied revision, so the row's loaners are granted (REQ-HANGAR-034). |

<a id="129-approved-planned-joborder-terminology-not-implemented"></a>

## 12.9 Approved JobOrder terminology

These definitions cover the shared order model and both aUEC operating modes.
Runtime scope, rules and acceptance status live once in [orders-core.md](../specs/orders-core.md),
[orders-auec.md](../specs/orders-auec.md), [orders-auec-bank.md](../specs/orders-auec-bank.md)
and [material contributions](../specs/orders-material-claims.md).

| Term | Meaning |
| --- | --- |
| **aUEC-Beschaffungsauftrag** | The third exclusive JobOrder kind, procuring a net requester amount. Each applicable operation defaults to Kartellbank and offers an explicit Bank-free choice. |
| **Profit-Einheit / responsible Profit unit** | The uniquely designated active Department.PROFIT Bereich or an eligible active subordinate Staffel/SK; eligibility follows actual hierarchy, not an independent flag or display name. |
| **Auftraggeber / requesting unit** | The commissioning OrgUnit, distinct from current responsible unit, contact person and designated payment recipient. |
| **Verantwortliche Einheit / responsible unit** | Exactly one current processing unit, with traceable commissioning/transfer history. Responsibility transfer moves no physical money or stock by itself. |
| **Staffel-Teilnahme / participation** | One Staffel/order relationship, optionally without a quantity promise; its material or aUEC contributions are not a second enrolment. Personal Bearbeiter remain distinct. |
| **Offene Materialzusage / outstanding material promise** | Still-promised material/quality quantity, bounded by remaining uncovered demand. Explicit suitable provision may fulfil it; a proportional capacity reduction is not fulfilment. |
| **Materialbereitstellung / material provision** | Actual material made available for an order. Only its explicitly attributed suitable part is a Staffel contribution; later stock use or loss does not change what was originally provided. |
| **Zugerechnete Bereitstellung / credited provision** | An explicitly attributed real provision counted once. Owner, recorder, present membership or quality redistribution is not proof of the contributing unit. |
| **Geldhalter / order holder** | Stable order-local identity for a player holding reported order-purpose money outside the Bank, optionally linked to an account. Neither the complete game wallet nor a global Bank custodian balance; order money inside the Bank lies on an account position or a designated account. |
| **Auftragskontoposition / order account position** | Effective order-purpose funds attributed to a selected collection Bank account. The position excludes other account funds and does not identify a player or custodian. |
| **Zahlungsempfänger / requester recipient** | An explicitly designated person, or permitted Bank-account target under the integration rules, whose effective receipt counts toward requester handover. A contact name alone is no designation. |
| **Auftragsbestand / booked holding; available holding** | Effective money assigned to one player/order; availability excludes the locally bound pending part. Pending new provision is not already effective stock. |
| **Geldzusage / unit commitment** | A unit-level planned money contribution, separate from actual holdings and handover; explicit new provision credits it once. Material capacity/proration rules do not apply to money commitments. |
| **Nettoübergabe / net handover** | Effective requester handovers less actual requester returns and applicable corrections; this is the aUEC target basis, excluding game fees. |
| **Geldvorgang / logical operation** | Persistent identity for submitted monetary terms, linked corrections and stored outcomes. HTTP request correlation and separate Bank attempts are not another payment. |
| **Zweckwechsel / purpose reassignment** | An explicit reassignment of the same player's reported holding from one order to another, recorded as paired purpose outflow and inflow. |
| **Bank-Warten / local binding** | Integration-dependent unavailability until the agreed final Bank outcome; neither a global Bank reservation nor a new order-transfer dispatch/receipt workflow. |
| **Klärungsbedarf / clarification** | A visible discrepancy hint after the agreed real-payment Bank reversal, without a fictional game refund or a separate exception queue. |

A historically recorded credited subset proves that contribution only; it does not establish a
complete original provision quantity or its actual quality. The owning material contribution
specification defines how this limited evidence may be used.

## 12.10 Trade routes

The route tool of [trade-routes.md](../specs/trade-routes.md). The German name is the one the UI
shows.

| Term | Means |
| --- | --- |
| **Kaufseite / Verkaufsseite (buy side / sell side)** | Always from the member's view: on the buy side the member buys and the terminal sells. „Angebot“ stays the Materialbörse's term. |
| **Lagerstufe (inventory grade)** | UEX's 0–7 stock band per side of a commodity at a terminal; 0 means the side is not traded. |
| **frisch / veraltet / abgelaufen (fresh / stale / expired)** | A price's age band by UEX's report time: up to 7 days, up to 15 days, beyond. |
| **Erwartungspreis (expected price)** | UEX's average of a side, or the last reported price without one (REQ-DATA-030). |
| **Sicherheitsaufschlag (safety margin)** | The percentage by which a route takes every purchase dearer and every sale cheaper than expected; the member sets it (REQ-TRADE-200). |
| **vorsichtig (cautious)** | A price, profit or profit per hour under the safety margin. |
| **Schwankung (price range)** | The lowest to the highest price known since the last patch, at most a month back; a hint that enters no calculation (REQ-TRADE-199). |
| **wahrscheinlich verfügbar (probably available)** | A fresh price row whose grade leaves room to buy or sell. |
| **ausverkauft / keine Nachfrage (sold out / no demand)** | A planned commodity that can no longer be bought, or sold, at a stop. |
| **Routenanfrage (route request)** | The ships, shape, filters and objective a member asks a route for. |
| **Stopp (stop)** | A commodity terminal on a route where the member buys, sells or both. |
| **Startterminal / Zielterminal (start / end terminal)** | The stop a route must begin / end with. |
| **Rundreise (round trip)** | A route that ends at its first stop. |
| **Optimierungsziel (objective)** | Maximum profit, profit per hour, or fastest. |
| **Startkapital (starting capital)** | The aUEC a ship may spend at its first stop; its sales along the route add to it. |
| **Ortsart (location kind)** | Space station, city, outpost or other: the kind of a terminal's place. |
| **Lademodus (loading mode)** | Auto-load, loading dock or freight elevator. |
| **erzwungenes / ausgeschlossenes Terminal (forced / excluded terminal)** | A terminal a route must / must not include. |
| **Warnware (warning commodity)** | A commodity UEX flags as volatile in quantum travel, decaying, explosive or buggy. |
| **Routendauer (route duration)** | The estimated time from the first stop to the last, loading included. |
| **Etappe (leg)** | The travel between two consecutive stops: one or more quantum jumps and any tunnel crossing. |
| **Quantensprung (quantum jump)** | One straight quantum-travel segment. |
| **Sprung-Zuschlag (jump overhead)** | Spool, calibration, alignment and cooldown time of a quantum jump. |
| **Stopp-Zuschlag (stop overhead)** | The time at a stop besides loading: ship retrieval, take-off, ATC, atmosphere, landing. |
| **Tunnelquerung (jump-tunnel crossing)** | The passage from one system to another through a jump point. |
| **Ladeauftrag (loading job)** | One purchase or sale of one commodity by one ship at one stop: one auto-load or auto-unload order at a commodity kiosk, ticked in a flight with its actual quantity and price. |
| **geschätzt (estimated)** | A time that rests on a substitute or a coarse input, shown with its reason. |
| **Routenschiff / Schiffsliste (route ship / ship list)** | The ships a route is planned for, each with its drive, reserved cargo and starting capital. |
| **reservierte Fracht (reserved cargo)** | The SCU a ship keeps free; the route plans with the capacity minus it. |
| **wirksamer Quantenantrieb (effective quantum drive)** | The drive whose values a ship's travel time uses: the request's, else the stored loadout's, else the default. |
| **Konvoi (convoy)** | A route flown by two or more ships together along one stop sequence. |
| **Schiffsanteil (ship share)** | The part of a convoy's cargo plan one ship buys, carries and sells. |
| **Konvoi-Aufschlag (convoy surcharge)** | The extra stop time for each further ship that loads or unloads at a stop. |
| **Systemgraph (system graph)** | The systems and the jump connections between them. |
| **Sprungverbindung (jump connection)** | A jump tunnel between a gateway in one system and a gateway in another. |
| **gemiedene Sprungverbindung (avoided jump connection)** | A connection the member marks as blockaded; a route uses neither its tunnel nor its gateways. |
| **Gateway** | The jump point at one end of a jump connection, with its station. |
| **Transitsystem (transit system)** | A system a leg crosses without a stop in it. |
| **gemiedenes System (avoided system)** | A system a route neither stops in nor crosses. |
| **Umleitungshinweis (detour marker)** | The note on a leg that names the way the pilot must not take, the way instead and the extra time. |
| **Frachtplan (cargo plan)** | The quantity of each commodity bought and sold at each stop. |
| **Alternativroute (alternative route)** | A route ranked below the best whose set of stop terminals differs from every better-ranked one. |
| **fixierter Stopp (pinned stop)** | A stop held at its position while the engine re-plans the rest. |
| **geplante / reichende Durchläufe (planned / covered runs)** | How often a member wants to fly a route in a row / how often today's stock and demand cover it. |
| **Nachfrage unbekannt (demand unknown)** | A tradable sale without a positive demand forecast or a member's quantity mark. The terminal's own inventory does not limit the sale. |
| **Routenjob (route job)** | One computation of the route engine, a search or an edit step, whose status and result its member fetches. |
| **Datenstand (data version)** | The state of prices, geometry and ratings a route was computed on. |
| **Suchgrenze / Routengrenze (search limit / route limit)** | The most stops a search plans / the most stops a route holds. |
| **langer Job (long job)** | A search over more than 5 stops, run on the search lane's long slot. |
| **Arbeitsstand (working state)** | A route being edited in the planner, with its working request, stops, cargo plan, marks and history, kept in the browser tab until it is saved, shared or flown. |
| **Bearbeitungsschritt (edit step)** | One change of a working state, undone and redone as a whole. |
| **Basis, Bearbeitungsbasis (base, edit base)** | The route job and route index, or the flight, that an edit step starts from. |
| **Restplan (kept plan)** | The last full cargo plan applied to a new stop order, cut to what still works. |
| **Ausverkauft-Markierung / Keine-Nachfrage-Markierung (sold-out mark / no-demand mark)** | A member's route-local note that a terminal sells or takes less of a commodity than planned, with the quantity still possible. |
| **Alternativwaren (alternative commodities)** | Commodities that fill the hold and cash a sold-out mark freed at a stop and sell at later planned stops. |
| **eingefrorener Teil (frozen part)** | The done stops and ticked loading jobs of a flight, which no edit changes. |
| **Stopp-für-Stopp-Bau (building a route)** | Planning a route from a start terminal by appending one stop after another, each chosen from the planner's suggestions or named by the member. |
| **Weiterflug-Schätzung (onward estimate)** | The best single hop from a candidate stop, added to its value so that a stop is also judged by what it offers for the next leg. |
| **bisherige Fracht halten (holding earlier cargo)** | Appending a stop while every loading job up to the second-to-last stop stays as it is. |
| **Stoppindex (stop index)** | The phone bar of stop-number chips that jumps to a stop of a long route. |
| **gespeicherte Route (saved route)** | A route a member keeps: its route request and a route snapshot, with a name and an optional note. |
| **Momentaufnahme (route snapshot)** | The stops, cargo plan, prices, duration and data version of a route as last computed. |
| **Abweichung (deviation)** | A difference the tool marks between a route recomputed on current data and its stored snapshot or plan. |
| **geteilte Route (shared route)** | A frozen copy of a route, without member data, that any signed-in member opens with its share code. |
| **Freigabecode (share code)** | The ten-character code that opens a shared route or a shared loadout. |
| **Einheitsroute (unit route)** | A route an org unit keeps in its unit route list, contributed by one of its members. |
| **Einsatzroute (mission route)** | A route attached to a mission whose stored plan is the briefing for its route fleet. |
| **Routenflotte (route fleet)** | The mission units chosen to carry cargo on a mission route. |
| **Routenkette (route chain)** | The mission routes one mission unit flies, in the mission's route order. |
| **Leerflug (transfer leg)** | The empty flight from the last stop of one route to the first stop of the next in a route chain. |
| **Meldung (rating report)** | One member's observation of danger, bugs or availability on one visit. |
| **Ort (place)** | The starmap object of a terminal's space station, city, outpost or POI; danger rates it. |
| **Gefahr (danger)** | How dangerous members find a place. |
| **Bugs (bugs)** | How often members meet technical problems at a commodity terminal; not the same as a warning commodity UEX flags as buggy. |
| **Verfügbarkeit (availability)** | Whether the stock or demand UEX shows for a commodity at a terminal on one side was really there. |
| **Zuverlässigkeit (reliability)** | Aggregated availability in percent. |
| **Bewertungsergebnis (rating aggregate)** | The decayed, member-weighted value of one scale for one object, with its member count. |
| **Flug (flight)** | A server-held copy of a route that a member or a mission route's fleet follows stop by stop, with its progress. |
| **Einsatzflug (mission flight)** | The one flight of a mission route that its whole route fleet flies together, with one convoy position. |
| **Ist-Menge / Ist-Preis (actual quantity / actual price)** | What a ship really loaded or sold at a loading job, and at which price per SCU. |
| **Ladung an Bord (cargo aboard)** | The commodities a flight's ships carry after their ticked loading jobs, already paid and still to be sold. |
| **Flugverlauf (flight history)** | A member's list of ended personal flights, shown as „Meine Flüge“. |
| **Etappenweg (leg path)** | The ordered starmap objects a leg was computed over: its two ends, the quantum-travel waypoints and the gateways. |

## 12.11 Starmap

Specified in [`docs/specs/starmap.md`](../specs/starmap.md); a ticked acceptance item there is built.

| Term | Means |
| --- | --- |
| **Kartenobjekt (map object)** | Anything the starmap shows: a celestial body, a Lagrange point or a place. The imported row stays a *starmap object*. |
| **Himmelskörper (celestial body)** | A star, planet or moon. |
| **Ort (place)** | Every map object that is neither a celestial body nor a Lagrange point. A trade route's place is one that carries terminals. |
| **Oberflächentyp (surface type)** | How a planet or moon is drawn when shown large: one of seven types an admin sets. |
| **Aufsicht / Schema / 3D** | The three views of the starmap: seen from above, as a tree without distances, and as a scene that can be turned. |
| **Kartenebene (map layer)** | Something drawn over the map objects that a member can switch on, such as stock, a route or a measurement. |
| **Routenansicht (route view)** | The map layer of one trade route or flight. |
| **Kleine Karte (small map)** | The top view of a route without controls, inside a route or flight page. |
| **Surface pack** | A private, independent collection of visual channels for catalogue bodies, tied to a LIVE Build. |
| **Effective surface revision** | The authorised generation of one system's material bindings for the current catalogue snapshot, or generated graphics. See [ADR-0532](../adr/0532-bind-surface-revisions-per-system.md). |
| **Messung (measurement)** | A chain of measuring points on the starmap with the distance and, for a chosen ship, the flight time between them. |
| **Messpunkt (measuring point)** | A place, Lagrange point or celestial body in a measurement. |
| **Abschnitt (section)** | The way between two consecutive measuring points. Not a leg, which joins two stops of a trade route. |

## 12.12 Loadouts

Specified in [`hangar-loadouts.md`](../specs/hangar-loadouts.md) and
[`loadout-calculator.md`](../specs/loadout-calculator.md), whose ticked boxes say what is built.

| Term | Means |
| --- | --- |
| **Loadout** | A named set of slot entries and a paint for one hangar ship, read on top of the default loadout. |
| **Standard-Loadout (default loadout)** | What a ship type carries from the factory in the current Build. |
| **aktives Loadout (active loadout)** | The loadout the member says is fitted in the game; the default loadout when none is marked. Not the ship's `fitted` mark („Einsatzbereit“). |
| **Slot** | A port of a ship as a loadout sees it, named by its path. |
| **Slot-Eintrag (slot entry)** | What the member set for one slot: an item, nothing, or the factory part. |
| **veralteter Eintrag (stale entry)** | A slot entry that no longer holds in the current Build, since its slot is gone, its item no longer fits or its item is retired. The factory part counts in its place. |
| **ruhendes Loadout (dormant loadout)** | A loadout whose ship type carries none at present: it can be read and deleted only and counts nowhere. |
| **Slot-Notiz (slot note)** | A member's private text for one slot of one loadout. |
| **oberste Halterung (top mount)** | The topmost slot on a ship that holds a weapon or a weapon mount. |
| **Waffenzuordnung (weapon assignment)** | Who fires a top mount in a loadout: the pilot, or a group of its own. |
| **Waffengruppe (weapon group)** | The weapons one person fires, such as the pilot's or one turret's; a point-defence weapon is one of its own. |
| **belegt (evidenced)** | A calculator value that is a stored game value, or a sum whose name says exactly what it adds. |
| **geschätzt (estimated)** | A calculator value from a written formula that predicts behaviour in the game; shown with its assumption. |
| **strittig (disputed)** | A mark on a calculator value, on top of its level of evidence, that three members reported as wrong in the same direction. |
| **effektiver Laderaum (effective cargo capacity)** | The freight a hangar ship holds with the loadout that counts. |
| **Formelversion (formula version)** | The version of p4kx's formula contract a value was computed by. |
| **geteiltes Loadout (shared loadout)** | The live view of a member's loadout, without crafting quality or its owner, that any signed-in member opens with its share code. |
| **Teilen-Sperre (sharing ban)** | An admin's withdrawal of a member's right to share routes and loadouts by code. |

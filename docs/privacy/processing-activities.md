# Record of processing activities (Art. 30 GDPR)

> **Doc type:** Living document — kept in sync with `main`. Last reviewed: 2026-12-23.

Art. 30 GDPR requires a controller to maintain a record of its processing activities. The small-
organisation exemption in **Art. 30(5) does not apply**: it is available only where processing is
*occasional*, and this processing is continuous — a squadron-management tool runs every day and
holds member data for as long as the membership lasts.

**Controller:** the natural person named in the [Impressum](../../frontend/src/main/resources/templates/shell/impressum.html)
and in section 2 of the privacy policy. Not repeated here — the address is published where the law
requires it and duplicating it into further files spreads personal data for no gain.

**Data protection officer:** none appointed; see
[`dpia-threshold-assessment.md`](dpia-threshold-assessment.md) for why none is required.

---

## Categories of data subjects

|              Group               |                                                  How they enter the system                                                  |
|----------------------------------|-----------------------------------------------------------------------------------------------------------------------------|
| **Members**                      | Register via Keycloak (credentials or Discord), approved by an admin                                                        |
| **Applicants**                   | Registered but not yet decided (`PENDING`) or refused (`REJECTED`)                                                          |
| **External trade partners** | Entered by a trade delegate as a partner of a purchasing deal; individuals by handle, organisations by name (A12) |
| **Non-registered third parties** | Named by a member as an external mission participant, handover recipient, aUEC holder or settlement beneficiary |
| **Visitors**                     | Reach the landing page, Impressum, terms and privacy pages without an account — the only pages without a login (ADR-0159)  |
| **Users of the public catalogue** | Read the public catalogue route of the ingest gateway without an account, through an exchange client (A14) |

---

## Processing activities

### A1 — Account and authentication

- **Purpose:** operate a member account; authenticate; decide on admission.
- **Data:** e-mail address, username / player handle (Star Citizen handle), optional self-written
  description, rank, join date; for Discord logins the Discord account id and the guild nickname;
  the optional RSI handle the member enters on their own profile (visible to the member and admins
  only, REQ-SEC-072);
  approval status with the deciding admin and timestamp, and the free-text reason on a refusal.
  **No first or last name is collected.**
- **Legal basis:** Art. 6(1)(b) (providing the requested service) and Art. 6(1)(f) (operating the
  organisation; secure sign-in and membership verification for the Discord path).
- **Where:** `app_user`, `user_roles`, `org_unit_membership`, `user_approval_event`, and the
  Keycloak realm (its own database). Address confirmation, password reset and the approval or
  refusal notice are delivered through the e-mail relay (Lettermint,
  [processors.md](processors.md#outbound-e-mail-relay)).
- **Retention:** for the duration of the account; a refused registration is purged automatically
  (REQ-SEC-057). See [Retention](#retention).

### A2 — Squadron operations

- **Purpose:** plan and settle missions, operations, warehouse stock, job orders, refinery orders,
  the hangar, with the loaners the system keeps from a member's own ships and the applied loaner
  matrix (REQ-HANGAR-034), the loaner types a member hid (REQ-HANGAR-044) and the loadouts of the
  ships, and the personal
  inventory and the members' faction standings; run the material exchange; keep the
  organisation chart; publish announcements.
- **Data:** everything a member creates or that is attributed to them, including **free-text fields**
  (notes, comments, booking reasons, mission descriptions) which may contain personal data about
  others if a member enters it there.
- **Legal basis:** Art. 6(1)(b) and Art. 6(1)(f).
- **Where:** the operational tables — `inventory_item*`, `ship`, `hangar_loaner_hidden`, `mission*`, `operation*`,
  `job_order*`, `refinery_order`, `personal_inventory_item`, `personal_blueprint`,
  `ship_loadout` (the loadouts a member keeps for a ship: the name the member gave, free text, and an
  optional link to a build on erkul.games, which the Basetool never calls; read by the member and by
  admins in full but for the notes, found by the admin name search; without name, link and acquisition
  read by the managers and registered participants of an open mission the ship is assigned to and by
  officer reach in the ship's unit, REQ-LOADOUT-033, REQ-LOADOUT-034; without link, acquisition,
  qualities and owner read by everyone with its share code, REQ-LOADOUT-038; Art. 6(1)(b) for the
  member's own use and shares, Art. 6(1)(f) for the view of the mission and the unit, the interest in
  planning with the ships as they are fitted, weighed by leaving out what is private and by the member
  deciding which loadout is active; exported, erased with the ship or the account, except the copy the write
  journal of A11 keeps for the undo of a ship a connected application deleted,
  REQ-LOADOUT-019, REQ-LOADOUT-050),
  `ship_loadout_entry` (the parts the member set on the ship's slots, how the member got each and the
  qualities of a crafted one, no free text; read, exported and erased like the loadout, whose row names
  the paint),
  `ship_loadout_weapon_assignment` (whether the pilot fires a weapon mount, no free text; read, exported
  and erased like the loadout),
  `ship_loadout_note` (a member's private notes on slots, free text; read by the member alone, exported and
  erased like the loadout; the admin name search names the member of a hit and never shows the text,
  REQ-LOADOUT-051),
  `ship_active_loadout` (which of them the member marked active, and when; read, exported and erased
  like the loadout),
  `mission_unit_loadout_choice` (which of them the member chose for an own ship in a mission, no free
  text; read by the member and through the missions module, exported and erased with the ship,
  REQ-MISSION-040),
  `share_code` (the code that opens a loadout or route the member shares, and since when; exported,
  deleted when the member ends the share or with the account), beside `issued_share_code` (every code
  ever handed out, without a member or a target, so that none is used twice),
  `sharing_ban` (that an administrator banned the member from sharing by code, and since when; admins
  see it with the member's name, the member is told; exported, erased with the account,
  REQ-LOADOUT-042),
  `loadout_share_report` (a member's report about a shared loadout: the loadout's name and ship type at
  that moment, its owner, the reporter and an optional sentence, free text; admins alone read it, the
  owner is not told who reported or that a report exists; both see their part in the export, the owner
  without the reporter and the sentence; Art. 6(1)(f), the interest in stopping abusive shares, weighed
  by hiding the reporter from the owner and by the deletion period; REQ-LOADOUT-041, REQ-LOADOUT-050),
  `loadout_value_report` (a member's report about a value of the loadout calculator: the ship type, both
  numbers, the parts with their qualities and an optional sentence, free text; admins alone read it;
  exported, erased with the reporter's account; Art. 6(1)(f), the interest in correct values;
  REQ-LCALC-009), beside `loadout_disputed_value` (which values three members reported, without a member),
  `member_reputation` (the member's standing per game faction and scope as catalogue ids, no free
  text; the members and leaders of the member's org units see it with the member's name, the
  organisation's leadership every member's, REQ-REP-007; exported, erased with the account,
  REQ-REP-005),
  `member_reputation_sharing` (the member's choice to show their standings to every org unit,
  off by default; while on, every member sees them with the member's name, REQ-REP-008;
  exported, erased with the account),
  `navigation_preferences`, `navigation_favourite`, `navigation_hidden`, `navigation_order`,
  `navigation_tab_bar` (the member's own favourites, hidden pages, group and link order and
  tab-bar slots as entry keys, no free text),
  `navigation_appearance` (the chosen desktop mode, an enumerated value),
  `navigation_dashboard_layout`,
  `navigation_dashboard_widget` (the member's own dashboard: widget types, columns and option
  choices, no free text),
  `member_active_org_unit` (the member's last chosen active org unit, or none for all of their
  units; exported, erased with the account, REQ-ORG-031),
  `trade_route_stop_overheads` (the member's own stop times for trade routes in minutes per kind of
  place, no free text; exported, erased with the account, REQ-TRADE-027),
  `trade_route_saved` (a member's saved trade routes with name and note, both free text; exported,
  erased with the account; the admin name search names the member of a hit in a note and never shows
  its text, REQ-TRADE-080, REQ-TRADE-081),
  `trade_route_shared` (frozen copies of trade routes the member shares by code, with a name in free
  text that recipients read, without a hangar ship or a loadout; exported, deleted when the member
  ends the share or with the account, REQ-TRADE-087, REQ-TRADE-092),
  `trade_route_stop_rating` (the member's reports about the danger of a place, the bugs of a terminal
  and the availability of a commodity, with time and origin, no free text; a corrected report keeps the
  value it replaced until it no longer counts; other members, admins included, read only aggregates,
  and those only while at least 3 members report the object, their distribution only from 5 on; an
  admin reset names the number of reports only from 3 members on; exported, erased with the account,
  else at the latest 120 days after the report, REQ-TRADE-117, REQ-TRADE-118, REQ-TRADE-120,
  REQ-TRADE-123, REQ-TRADE-125),
  `trade_route_flight`, `trade_route_flight_loading` and `trade_route_flight_plan` (the one trade route
  a member flies at a time, with its progress, the traded quantities and prices and the edit steps, no
  free text; exported, ended after 7 days without a write, erased with the account, REQ-TRADE-133),
  `trade_route_flight_history` (the flights a member ended, without stop or leg times, no free text; at
  most 100, deleted by the member, after 90 days or with the account; exported, REQ-TRADE-150),
  `trade_price_member_day` (the lowest and highest price members met on their flights per terminal,
  commodity, side and UTC day, collected on departure or when completing the flight at the last
  stop and shown to all in the price range. The row identifies neither a member nor a flight.
  It is excluded from account export and erasure and expires after 30 days, REQ-TRADE-199),
  `material_exchange_*`, `material_claim`,
  `announcement`.
- **Transient only:** while a member has a mission open, the frontend shares their handle and the
  section they are editing with the other members viewing it (editor presence, ADR-0126). It is held
  in memory and relayed over Redis pub/sub, never written to a table.
- **Retention:** for the duration of the account; on deletion the account-owned rows are purged and
  the shared aggregates are reassigned (REQ-DATA-008).

- **Unconfirmed order money commands (REQ-ORDERS-065):** the frontend's private session Redis
  holds the submitted amount, account or recipient references and any entered holder name for
  at most one hour after staging. Only the same account, login session and order can resume
  the draft. Confirmation removes it and logout ends access. Browser storage holds no copy
  of the submitted terms.
- **Bank-linked aUEC attempts:** `job_order_linked_money_attempt` records submitted monetary terms,
  reported payment, participant links and the outcome. Accountless holder and depositor names can
  survive account deletion. A granted Art. 17 request clears the matching names while retaining
  amounts and outcomes. Personal exports include only the subject's directly related attempts
  and financial facts.

Manually entered handover recipients (`job_order_handover.recipient_handle` and
`job_order_item_handover.recipient_handle`) can name a non-member and survive account deletion.
The privacy policy describes these fields under orders and third-party data
(`privacy.s10.b2.i5`, `privacy.s15.b2.i2`). The admin name search finds them (REQ-SEC-060),
and a granted erasure request clears matching names (REQ-SEC-062).

### A3 — Banking and settlement

- **Purpose:** keep the organisation's in-game ledger auditable.
- **Data:** postings and transactions with their counterparties and player-handle snapshots.
  Linked requests record the applicant and the actual depositor or payee, including a named
  counterparty without a tool account. Authorisation records identify the deciding member and
  custodian alongside the funding account, amount and time. The member's data export shows their
  own participation in an authorisation. For linked requests in any state, it shows the member's
  own roles as source, destination or funding custodian with the amount, status and dates.
  These export sections omit other participants' identities and private notes.
- **Legal basis:** Art. 6(1)(f) — traceability and integrity of the organisation's financial records.
- **Where:** `bank_*`.
- **Retention:** the link to the account is cleared on deletion; the historic handle stays in the
  booking history. See [Retention](#retention).

### A4 — Activity audit trail

- **Purpose:** make every state-changing action in the audited areas attributable (REQ-AUDIT-001).
- **Data:** timestamp, acting user id **plus a denormalised handle snapshot that deliberately
  survives the user's deletion**, event type, affected subject, and a bounded details payload that
  carries ids and counts only — never user free text.
- **Legal basis:** Art. 6(1)(f).
- **Where:** `audit_event`, `bank_audit_event`.
- **Retention:** bounded by an automatic sweep. See [Retention](#retention).

### A5 — Notifications

- **Purpose:** tell a member about events relevant to them.
- **Data:** recipient, type, read status, and the parameters needed to render the message, which can
  include the handle of the member who triggered it and, for a Lager transfer taken from the
  recipient's stock, the name of the member it went to (REQ-INV-055); for an Einsatz or an operation
  also its name, times, meeting point and — for a payout — the member's own payout amounts
  (REQ-MISSION-021…029). The types a member opted out of are stored per member (REQ-NOTIF-027).
- **Legal basis:** Art. 6(1)(b) / Art. 6(1)(f).
- **Where:** `notification`, `notification_rule_selector`, `notification_mute`.
- **Retention:** two windows, both finite (REQ-NOTIF-009).

### A6 — Consent to the terms of use

- **Purpose:** evidence of who accepted which wording.
- **Data:** user id, terms version (a content hash), acceptance timestamp.
- **Legal basis:** Art. 6(1)(b) and Art. 6(1)(f) — evidence that the contract terms were accepted.
- **Where:** `terms_acceptance`.
- **Retention:** for the duration of the account.

### A7 — Operation of the platform: logs, metrics, traces

- **Purpose:** stability, security, and abuse defence.
- **Data:** per request one access-log line with method, path, status and duration plus a pseudonymous
  account id and context ids; **no names, e-mail addresses or tokens — these are masked at the
  logging layer** (`PiiMaskingPatternLayout` / `PiiMaskingLogstashEncoder`), and no application line
  carries a client IP (REQ-OBS-004). IP addresses and usernames are kept, deliberately, in the edge
  access log (native nginx, ADR-0162; the `krt_no_query` format logs path and referrer without their
  query string and without the code of a share link, REQ-OBS-010, REQ-TRADE-089), the host
  authentication log and the host
  security logs (auditd file integrity, fail2ban bans). rsyslog copies the journal, edge lines
  included, into `/var/log/messages`, held by logrotate to at most 28 days. Keycloak's
  own log output is shipped with its `username=` and `ipAddress=` fields masked by the log shipper
  (`monitoring/alloy/config.alloy`, gated by `scripts/check-alloy-log-masking.py`); its file on the
  host keeps them, size-rotated over about two days. Metrics are aggregate counters with no
  personal data. Traces carry the path with ids reduced to placeholders in both the `uri` tag and
  the `http.url` attribute, and no account id (`ObservationPrivacy`, REQ-OBS-009).
- **Legal basis:** Art. 6(1)(f).
- **Keycloak's own event store** (login and admin events) is a separate record from the log stream
  above, and it is **enabled in production** — verified against the realm on 2026-09-16:
  `events_enabled` and `admin_events_enabled` both true, both expiring after **30 days**
  (`events_expiration` / the `adminEventsExpiration` realm attribute = 2592000 s), and
  `admin_events_details_enabled` **false**, so an admin event records *that* a change was made and
  not the changed representation. It is disclosed in the privacy policy's security-monitoring
  section and its expiry is in the table below.
- **Grafana's user store** (`grafana.db`) holds the login name and e-mail address of the operators
  who sign in to the monitoring through Keycloak, never of members; it is kept until an operator is
  removed in Grafana. The nightly backup copies `grafana.db` when Grafana is running.

- **Retention:** see [Retention](#retention).

### A8 — Backups

- **Purpose:** restore the service after data loss.
- **Data:** the backend dump captures persistent member and organisation data, including
  handovers, connected-application records and purchases. The Keycloak dump includes its user
  database and omits the rows of its event and session tables. The backup also includes Grafana's
  operator records. See the [backup inventory](../backup.md#what-is-and-isnt-backed-up).
- **Legal basis:** Art. 6(1)(f) — availability and integrity, itself an Art. 32 obligation.
- **Protection:** client-side encrypted before it leaves the host (REQ-OPS-008); the storage target
  only ever receives encrypted blobs. The target is operated by the controller on their own hardware,
  so no third party receives the backup at all — see [`processors.md`](processors.md).
- **Retention:** one repository per month, deleted by the store 120 days after the month's last
  snapshot (metrics: 35 days), plus at most four weekly copies of the store, so **an erased record can
  persist in backups for up to roughly six months** (REQ-OPS-074). Backups are not searched or edited
  to serve an erasure request; the data leaves as the snapshots expire. If a backup is ever restored, the erasures that had been
  applied since that snapshot are re-applied before the system is returned to service: the erasure
  register (REQ-DATA-048) holds the ids of the deleted accounts for 12 months, the newest register
  is loaded into the restored database and the backend deletes those accounts again at startup,
  before the frontend lets anyone sign in (`docs/backup.md`, step 7). Log data is
  deliberately excluded from backups so its 31-day window cannot be silently extended (ADR-0072).

### A9 — Handling data-subject requests

- **Purpose:** serve the rights under Art. 15–21 and be able to show that they were served
  (REQ-SEC-058, REQ-SEC-060, REQ-SEC-061).
- **Data:** the erasure request itself (who raised it, when, whether they also asked for the handle
  snapshots to be anonymised, the deciding admin, the decision and its recorded reason); an audit
  event per export, per person search and per state change of a request.
- **Legal basis:** Art. 6(1)(c) — a legal obligation of the controller. Serving these rights is not
  optional, and neither is being able to demonstrate it (Art. 5(2)).
- **Where:** `deletion_request`; `audit_event` rows of the `PERSONAL_DATA_EXPORTED`,
  `PERSON_SEARCH_PERFORMED`, `ACCOUNT_DELETION_*` and `HANDLE_SNAPSHOTS_ANONYMISED` types.
- **Retention:** the request row goes with the account when the request is carried out
  (`ON DELETE CASCADE`) — keeping a record that somebody asked to be forgotten would defeat the
  erasure. The audit events fall under the 24-month ceiling like every other row.
- **Data minimisation worth recording here:** a person search records the **length** of the search
  term, never the term. A trail of every name an admin ever searched for would be a second store of
  exactly the data these rights exist to remove.
- **Kept outside this system:** the request file itself — when it arrived, from whom, what was
  asked, what was answered — per the procedure in
  [`data-subject-requests.md`](data-subject-requests.md). It is personal data and does not belong in
  a git repository.

### A10 — Companion client (desktop extractor)

- **Purpose:** import refinery results and personal blueprints from the game. The operator's
  SC Extractor is discontinued and its repository is archived. The refinery import and blueprint
  screens point members to VerseKit (REQ-REFINERY-021, REQ-INV-038).
- **Data:** an existing SC Extractor installation analyses sources on the member's device and
  sends only the result as text. Screenshots and log files stay on the device. Version 2.10.0
  and later has a [recorded Exchange approval](../legal/approved-clients.md). When the installation
  is authorised, it can stage a [single-use draft](../exchange/resources/drafts.md) for the
  uploading account. The result is stored under A2 once the member confirms it in the web interface.
  Opt-in direct blueprint sync writes through the Exchange under A11. The server no longer
  processes data for the discontinued Android app (ADR-0268).
- **Legal basis:** Art. 6(1)(b).
- **Where:** the ingest handoff staging in the shared Redis, `redis-shared` (REQ-INGEST-003, REQ-XCH-019); for the direct sync,
  A11; on the member's own device.
- **Retention:** a staged handoff expires after **30 minutes** unread; see [Retention](#retention).

### A11 — Connected applications (the exchange API)

- **Purpose:** let an approved client on the member's own device read and write the member's own
  blueprints, warehouse stock (personal and shared) and ships, read the member's loaners and change
  their location, fitted mark, unit and hide mark, read the anonymised open demand of the
  member's units and the units the member directly belongs to, at the member's request; let the
  member follow the job orders of their direct units and their own assignee entries and, as a
  Logistician of the requesting unit, raise and change aUEC orders; let the member see, disconnect and undo every
  connection; detect and reverse a faulty or malicious client (REQ-XCH-*,
  [`external-exchange.md`](../specs/external-exchange.md)).
- **Data held by the tool:** per installation the client, the DPoP key thumbprint, the
  client-supplied label (at most 40 characters, never logged or audited), first and last seen, and
  the ship and loadout links; per refinery order a client created, the client's own key of it (client, key,
  order id, created and retired time); per loadout a client copied from a share,
  the client, the take-over's `Idempotency-Key`, the copy's id and the time; per running share a client
  started, the client, the installation and the time, without the code; per disconnected client the revocation time; the change sequence of the member's
  synced data (resource, key, channel, client, installation) with its tombstones, the member's
  loaners and hide marks included (resource `LOANER`); the write journal
  (client, installation, resource, key, action and the entry before and after — which can carry a
  blueprint note or a ship name, and for a deleted ship its loadouts without their notes); the entries an admin bulk undo left alone; audit rows in the
  Blueprints, Lager, Hangar and „Verbundene Anwendungen" areas naming the client; the notifications
  `EXCHANGE_INSTALLATION_CONNECTED` and `EXCHANGE_BULK_UNDO_APPLIED`; transient entries (idempotency
  results 1 h, a staged mass change 30 min, the Redis revocation and deny-list mirror 90 days); in
  Keycloak the member's consent per client and the client's offline session. The account check
  compares a sent RSI handle with the stored one and keeps neither (REQ-XCH-031). The member's
  choice to withhold their name from connected applications (off by default, set on the profile,
  audited as `EXCHANGE_NAME_WITHHOLDING_CHANGED`; REQ-XCH-044). For job orders (REQ-OXCH-004,
  REQ-OXCH-010, REQ-ORDERS-078): per order a client created, the creating client, the creating
  member and the create's `Idempotency-Key`; the client of a comment's last write while that write
  came through a client; the client on each target-history entry; the application's display name
  captured in the create, need-change and finished notices (A5); the feed's unit and member log
  entries, with the units and assignees each order was last announced to; and the four audit rows
  `JOB_ORDER_CREATED_VIA_CLIENT`, `JOB_ORDER_CANCELLED_VIA_CLIENT`,
  `JOB_ORDER_TARGET_CHANGED_VIA_CLIENT` and `JOB_ORDER_COMMENT_CHANGED_VIA_CLIENT`, naming the
  member and the client (A4). No exchange journal row holds a job-order write.
- **Disclosed to the client:** within the approved capabilities the member authorises, the client can
  receive the member's own data, anonymised org demand — for a Logistician or leader of a unit under
  `exchange.demand.details` also the open orders of that unit with number, units, the Auftraggeber
  and comment as their author typed them, never an assignee (REQ-XCH-047, built) —, the member's
  direct org units, the member's own refinery orders with the linked mission by id only (REQ-XCH-051,
  built), the org unit of each
  of the member's ships (name, shorthand, kind), the member's loaners with their type, granting
  ship types, location, fitted mark, org unit and hide mark (REQ-XCH-058, built; no ship id or
  name of a granting ship) and catalogue data — never the e-mail address
  (REQ-XCH-009, REQ-XCH-017, REQ-XCH-018, REQ-XCH-048). For shared stock
  (ADR-0257, REQ-XCH-042…045), a client approved for it receives the
  shared stock of each unit the member directly belongs to, summed per lot over every holder and
  naming none (REQ-XCH-042, built); a client approved for the refinery store
  (`exchange.refinery.store`, REQ-XCH-054, built) receives the members the member may book a
  refinery yield onto — the member, and for a Logistician the direct members of their Logistician
  units — with name, per-client pseudonym and direct org units, and the numbers of the job orders
  the member sees; a member who withholds their name is left out; a client approved for its details (`exchange.orgstock.details`,
  REQ-XCH-043, built) shows a Logistician or leader of that unit the name as the web shows it, a
  per-client pseudonym and the note of each member's shared entries in that unit, and the unit's
  member roster (REQ-XCH-045, built). A member who withholds their name is left out of both; their
  entries stay, without name, pseudonym or note. A client approved for the writes
  (`exchange.orgstock.write`, REQ-XCH-045, built) lets that Logistician book stock in for a member of
  the unit and book out, sell, move, annotate and mark members' shared entries, as the web lets them;
  the Lager audit names the writer and the client, the holders are notified of a book-out, sale or
  move as in the web, and the journal of the
  writer records each changed entry — holder id, unit, lot, amount, version and earmarks, never the
  note — for the 90-day undo window; the writer's data export shows those rows without the holder's
  id. The privacy notice („Verbundene Anwendungen") names this and the setting; the legal basis
  is Art. 6(1)(f), coordinating the shared stock, and the setting is the member's objection.
  For the Kartellbank (ADR-0354, REQ-BXCH-001…007), a client approved for
  `exchange.bank.read` (REQ-BXCH-002, built) receives the balances, targets, 30-day trends and
  booking history of the bank accounts the member may view in the Basetool — redacted as on the
  member's account page, so no holder and no staff note, but with the handle of the member who
  handed money in or received it, unless that member withholds their name (REQ-BXCH-007). A
  client approved for `exchange.bank.queue` (REQ-BXCH-005, built) receives, for a member who is
  bank staff or an approver, the pending booking requests they work on: amount, accounts,
  justification and note, the requester's handle (again unless withheld) and, for the Bankleitung
  and on granted accounts, the account balance; no staff note, holder or custody balance. The
  client keeps other people's bank data in memory only, for at most 7 days, as its approval
  requires. The same scope gives the client the member's own booking requests (REQ-BXCH-003, built)
  without any staff note, staff identity, counterparty or purpose; being the member's own data,
  the client may keep them. Reads are not journalled; they are counted per client and route
  without any id. A client approved for `exchange.patch.read` (REQ-PATCH-050, -051, built)
  receives the latest patch change and the member's own home-location prompt: the member's state,
  the chosen home location and the time of the choice, and while the member is pending how many
  of their stock rows and ships lie at each location, with the share held for each unit's pool by
  unit name; with `exchange.patch.write` (REQ-PATCH-052, built) it makes the member's own choice,
  which the Basetool records as the client's (`CLIENT`) and audits with the client's id. Nothing
  of another member leaves the Basetool this way.
  For job orders (ADR-0407, REQ-OXCH-001…010), a client approved for
  `exchange.joborders.read` (REQ-OXCH-002, -003, built) receives the job orders of the units the
  member directly belongs to and those the member works on as an assignee — active ones, closed
  ones for up to 7 days after closing and aUEC orders while their settlement is open — with the
  units, comment and progress per kind, the assignees' display names with a per-client pseudonym,
  the member's own assignee note (never another's) and, on material and item orders, the contact
  handle as its author typed it; never a money holder, an amount per person, the money history or
  Bank data. A member who withholds their name is left out of the assignees; the order stays. A
  client approved for `exchange.joborders.write` (REQ-OXCH-004…008, built) receives the member's
  own create options — the units they may create for and their own figures against the open-order
  and daily create caps — and lets a Logistician of the requesting unit create aUEC orders, cancel
  them before any money moved and change their target and comment; money moves only in the
  Basetool. The client keeps job-order data of every kind at most 7 days, outside cloud-synced
  folders, never in a backup or diagnostics and never forwarded, as its approval requires
  (REQ-OXCH-010).
  For loadouts (ADR-0495, REQ-LXCH-001…013), a client approved for `exchange.loadouts.read`
  receives the member's own loadouts with name, link, parts, how the member got each part, the
  qualities of a crafted one, paint, weapon assignment, active mark and whether a share runs, and
  the content of a loadout another member shared by code, which names nobody; with
  `exchange.loadouts.write` it changes the member's loadouts and copies shared ones, with
  `exchange.loadouts.notes` it reads and changes the member's private notes, and with
  `exchange.loadouts.share` it receives the codes and starts and ends shares. Without the notes
  scope no answer tells that notes exist.
  For trade routes (ADR-0475, REQ-TXCH-001…021), a client approved for `exchange.traderoutes.plan`
  computes and edits routes for the member, reads the member's own stop times and convoy
  surcharges, opens a route by a share code, which names nobody, and learns what kind of thing a
  share code opens; with `exchange.traderoutes.read` it receives the member's saved routes with
  name and note. For a client with `exchange.loadouts.read` jobs, saved routes and flights carry
  the loadout that counts for each of the member's ships. With `exchange.traderoutes.write` it
  saves, renames, replaces and deletes the member's saved routes, audited with the client's id
  and without name or note. With `exchange.stopratings.read` it receives the stop ratings as
  aggregates that name nobody, none below 3 members and no distribution below 5, and the member's
  own reports; with `exchange.stopratings.write` it makes and deletes the member's own reports. With `exchange.traderoutes.fly` it reads and changes
  the one route the member flies and reads and deletes entries of their flight history; the flight
  stores the client that wrote last, and no answer shows it. A report stores the client it came through; no answer
  shows it. A counter per client, member and day of the started route jobs is kept beside the
  write-quota counter. Of another member only the content of a route shared by code leaves the
  Basetool.
- **Legal basis:** Art. 6(1)(b) for the transfer the member asked for and the connection records;
  Art. 6(1)(f) for the journal and the audit attribution (detecting misuse, undoing it), and for
  other people's bank data on a client (coordinating the bank's work; the name withholding is
  the objection), while the member's own requests and own data stay under Art. 6(1)(b). For job
  orders the member's own creates and writes and their own assignee note rest on Art. 6(1)(b), and
  other members' and other units' order data on a client on Art. 6(1)(f), coordinating the order
  work, with the name withholding as the objection. The
  Keycloak consent is an OAuth authorisation of the client, not a consent under Art. 6(1)(a) (owner
  decision 2026-09-28).
- **Where:** `exchange_installation`, `exchange_client_revocation`, `exchange_change`,
  `exchange_journal`, `exchange_ship_link`, `exchange_loadout_link`, `exchange_share_origin`
  (which client started a running share, without its code), `exchange_loadout_take_over`,
  `exchange_refinery_order_link`, `exchange_keyed_write`,
  `exchange_bulk_undo_run` / `exchange_bulk_undo_skip`, `exchange_name_withholding`,
  `exchange_job_order_fingerprint`; for job orders `job_order.created_by_client_id`,
  `created_by_member_id`, `create_idempotency_key` and `comment_client_id` and
  `job_order_money_target_change.client_id`;
  `exchange:*`, `ingest:xch:*`, `ingest:handoff:*` and the handoff indexes and digests in
  `redis-shared`, opened confirmations in `redis-session` (`basetool:session:mass-change:*`)
  and the Keycloak realm.
- **Retention:** a connected installation for as long as it stays connected; a **disconnected
  installation with its label 90 days after the disconnection**, and a **client revocation 90 days
  after the revocation** (owner decision 2026-09-28, `ExchangeConnectionRetentionTask`, REQ-XCH-035;
  each run is audited in „Verbundene Anwendungen" as counts only); a ship or loadout link until its
  ship or loadout is deleted, a take-over's key until its copy is, and which client started a share until the share ends, each at the latest
  with the account; the change sequence, the journal and the
  bulk-undo runs 90 days; a refinery-order key while its order exists, then until no journal or
  change-sequence entry refers to the order any more, so at most those 90 days longer (owner
  decision 2026-11-09, the nightly `exchange_change_retention` run, REQ-XCH-056); the identifier of a
  client's booking in a unit's warehouse with the client, a SHA-256 of its content and its result —
  counts, outcomes and reason codes, no notes, names or amounts — 7 days and until the next nightly
  run, so a repeated request is not booked twice (owner decision 2026-12-26, REQ-XCH-045). Every
  member row
  goes with the account (`ON DELETE CASCADE`, REQ-DATA-008); a bulk-undo run keeps its counts with
  `requested_by` nulled, and the Redis copy of a revocation (the member's id and the key's
  thumbprint) expires 90 days after the revocation. The name withholding is kept for as long as the account exists. All twelve
  are in the Art. 15 export (REQ-SEC-058). The creating member and the create's key of a job order
  are cleared when the nightly window run finds the order outside the client set — 7 days after
  closing, at most one run later, and for an aUEC order not before its settlement closed — and the
  member at the latest with the account (`ON DELETE SET NULL`, REQ-OXCH-010); while the reference
  exists, the creator's Art. 15 export lists the order. The client markers on an order, its comment
  and its target history are application ids, not people, and stay as long as their entry.
- **After the transfer:** the client runs on the member's device and is not operated by the
  controller; what it does with the data is governed by its provider's privacy statement, which the
  approval requires (REQ-XCH-002). See [Recipients](#recipients).


### A12 — Material purchasing from external partners (Ankauf)

- **Purpose:** let appointed trade delegates buy released needs from external partners, request the money
  through the bank, hand the goods to the raising unit and account for the money (REQ-PUR-*,
  [`purchasing.md`](../specs/purchasing.md)).
- **Data:** per delegate the appointment (member, appointed by and when, end date, personal limit,
  revocation); per partner the kind, the name or handle (of an individual: a game handle, no real name),
  an optional tag, the contact channel, the way the contact came about and two short free-text notes on
  conditions and reputation; per deal the delegate, the partner, the goods, amounts and prices, the
  tranches (each mirrored from its bank request), the deliveries with the accepting member, the
  settlement and the `PURCHASING` audit rows (ids, enums and amounts, never a partner name or note).
- **Legal basis:** Art. 6(1)(b) for the delegate's appointment and duties; Art. 6(1)(f) for the partner
  records and the audit (accounting for the organisation's money, avoiding fraud). Members are never
  partners (REQ-PUR-005).
- **Where:** `purchasing_*` tables; the money in `bank_booking_request` / `bank_transaction`.
- **Retention:** deals, tranches, deliveries and settlements are never deleted (REQ-PUR-022). A
  delegate's rows are detached with the account (`ON DELETE SET NULL`); an admin erases an individual
  partner's handle and notes on request, the deals keep a placeholder (REQ-PUR-006). The delegate's own
  deals and appointments are in the Art. 15 export (REQ-PUR-028); the partner is a third party and is not.
- **Recipients:** the delegates, the governing leadership, the raising unit's lead and Logisticians and
  the bank staff within the roles of REQ-PUR-021; partner notes only the delegates and the governing
  leadership.
### A13 — Catalogue interface

- **Purpose:** hand approved exchange clients the Basetool's game catalogue on a member's behalf,
  and keep that interface stable and free of abuse: enforce the catalogue limits, find a client that
  ignores them and cut it off (REQ-CATX-001, REQ-CATX-014,
  [`catalogue-exchange.md`](../specs/catalogue-exchange.md)).
- **Data:** per catalogue read one log line with the domain, variant, version, page, status and size,
  the client and the member as a pseudonym — the first 16 hex characters of a keyed HMAC-SHA256 of
  the account id, never the account id itself, a name or a token; per client, member, domain and UTC
  day a transfer counter with one mark per counted version, holding the raw account id in the Redis
  key. Metrics count per client and domain only, never per member. The catalogue rows themselves are
  game data, not personal data.
- **Legal basis:** Art. 6(1)(f) — operating the interface the member connected the client to, and
  defending it against overload and scraping.
- **Where:** the ingest gateway's log stream (Loki); the counters in `redis-shared`
  (`ingest:xch:catq:*`, `ingest:xch:catv:*`).
- **Retention:** log lines **31 days**; transfer counters until the end of the following UTC day, at
  most **2 days**. See [Retention](#retention).
- **Recipients:** none; the client receives the catalogue, not these records.
- **Related:** A7 (logs, metrics, traces) and A11 (connected applications).

### A14 — Public catalogue route: network pseudonym for abuse defence and the daily cap

- **Purpose:** defend the anonymous public catalogue route (`/catalog/v1/public/**` on the ingest
  gateway) against overload and bulk copying: a per-minute limit per network, a daily cap of entry
  point transfers per network and domain, and an access log to investigate abuse (REQ-CATX-016,
  REQ-CATX-017, ADR-0467). The route only serves while it is switched on.
- **Data:** the caller's IP address, held only in the gateway's memory while the request runs and,
  reduced to its network (IPv4 address, IPv6 `/64`), in the bounded in-memory per-minute limit for
  at most an hour of inactivity. Only a pseudonym leaves memory: the first 16 hex digits of an
  HMAC-SHA256 over the UTC day and the network, keyed with a secret only the gateway holds
  (`BASETOOL_INGEST_PUBLIC_CATALOG_PSEUDONYM_KEY`). The pseudonym changes every UTC day, so days
  cannot be linked. Stored with it: the day, the domain and a count (Redis); per request the route
  kind, the domain, the status, the outcome and the duration (log). No address reaches Redis, a log
  line or a metric; metrics carry only the domain and the outcome.
- **Legal basis:** Art. 6(1)(f) GDPR — the legitimate interest in keeping a public, account-free
  service available and fair for everyone and in detecting abuse of it.
- **Where:** `redis-shared`, key `ingest:pubcat:<yyyymmdd>:<domain>:<pseudonym>`; the ingest
  application log (journald, Loki).
- **Retention:** a counter expires one hour after the end of its UTC day, at most 25 hours; a log
  line is kept for the 31 days of the application logs. The key is never logged or shared.
- **Data-subject rights:** the controller cannot tell which pseudonym belongs to whom without the
  caller's address and the day's key; a request under Art. 15–21 is answered once the caller
  provides both (Art. 11(2) GDPR).
- **Recipients:** none beyond the hosting provider.

---

## Retention

The single table every other statement about retention must agree with.

|                  What                   |                                     Window                                     |                                Enforced by                                 |                      Configuration                      |
|-----------------------------------------|--------------------------------------------------------------------------------|----------------------------------------------------------------------------|---------------------------------------------------------|
| Account and its owned data              | Life of the account                                                            | Deletion purges, reassigns or unlinks per REQ-DATA-008                     | —                                                       |
| Loadouts of a hangar ship               | Life of the ship, at most of the account; when a connected application deletes the loadout or its ship, a copy without the notes stays in the write journal for its **90 days**, at most the life of the account | `ON DELETE CASCADE` from `ship` (REQ-LOADOUT-021)                          | —                                                       |
| Share codes of a member                 | Until the member ends the share, at most the life of the account               | Deleted with the share, `ON DELETE CASCADE` from `app_user`                | —                                                       |
| Issued share codes                      | Kept for good, without a member or a target, so that none is issued twice       | `issued_share_code` holds the code alone                                   | —                                                       |
| Report about a calculator value         | Until an admin closes it, then **90 days**; at most the life of the reporter's account | `LoadoutReportRetentionTask` (REQ-LOADOUT-049); `ON DELETE CASCADE` from `app_user` | `app.loadouts.report-retention.max-age` |
| Report about a shared loadout           | Until an admin closes it, then **90 days**; at most the life of the owner's account. When the reporter's account goes, an open report stays without name and sentence | `LoadoutReportRetentionTask` (REQ-LOADOUT-049); `ON DELETE CASCADE` from the owner's `app_user` | `app.loadouts.report-retention.max-age` |
| Refused registration                    | **90 days** after the refusal                                                  | `RejectedRegistrationRetentionTask` (REQ-SEC-057)                          | `app.registrations.rejected-retention.max-age`          |
| Read notifications                      | **90 days** after being read                                                   | `NotificationRetentionTask` (REQ-NOTIF-009)                                | `app.notifications.retention.max-age`                   |
| Unread notifications                    | **180 days** after being raised                                                | `NotificationRetentionTask` (REQ-NOTIF-009)                                | `app.notifications.retention.unread-max-age`            |
| Activity + bank audit trail             | **24 months** after the recorded activity                                      | `AuditRetentionTask` (REQ-AUDIT-006), plus the admin purge (REQ-AUDIT-004) | `app.audit.retention.max-age`                           |
| Application + platform logs             | **31 days**                                                                    | Loki compactor retention; journald `MaxRetentionSec`                       | `retention_period` in `monitoring/loki/loki-config.yml`; `basetool_host_journal_max_retention` |
| Host file copies of the logs            | At most **30 days** (app file logs), **28 days** (rsyslog files, `fail2ban.log`); Keycloak's file log size-rotated (6 × 10 MB) | logback `maxHistory` (`LogFileRetentionTest`); logrotate `weekly` + `rotate 3` (REQ-OBS-010) | `logback-spring.xml` of each app; `basetool_host_logrotate_weekly_generations` |
| Traces                                  | **14 days**                                                                    | Tempo retention                                                            | `block_retention` in `monitoring/tempo/tempo.yaml`      |
| Keycloak realm events (login + admin)   | **30 days**                                                                    | Keycloak realm event expiration                                            | `events/config` + the `adminEventsExpiration` attribute |
| Metrics (no personal data)              | 180 days                                                                       | Prometheus TSDB retention                                                  | `--storage.tsdb.retention.time` in `docker-compose.monitoring.yml` (→ `quadlet/systemd/prometheus.container`) |
| Prices met on flights, without a member | **30 days** after the day | `TradePriceReports` with each price range run (REQ-TRADE-199) | — |
| Sessions                                | 30 days idle for an authenticated session                                      | Spring Session / `redis-session` (REQ-SEC-025, REQ-SEC-089)                | `app.session.authenticated-timeout`                     |
| Unconfirmed order money draft | **1 hour** from initial staging, cleared after resolution | `redis-session` key expiry (REQ-ORDERS-065) | `OrderMoneyDraftStore.LIFETIME` |
| Exchange: change set waiting for the member's confirmation | At most **30 minutes** from staging, deleted when confirmed or discarded | Absolute expiry in `redis-shared` until opened (a shorter handoff TTL applies), then in `redis-session` at the original 30-minute deadline (REQ-XCH-021) | `IngestProperties.massChangeTtl()`, `HeldMassChangeStore.STAGING_LIFETIME`, `ExchangeMassChangeService.STAGING_REACH` |
| Ingest handoff (companion import)       | **30 minutes**, single use                                                     | `redis-shared` key expiry (REQ-INGEST-003)                                 | `app.ingest.handoff-ttl`                                |
| Exchange: disconnected installation with its label | **90 days** after the disconnection | `ExchangeConnectionRetentionTask` (REQ-XCH-035) | `app.exchange.connection-retention.max-age` |
| Exchange: client revocation | **90 days** after the revocation | `ExchangeConnectionRetentionTask` (REQ-XCH-035) | `app.exchange.connection-retention.max-age` |
| Public catalogue: day counter per network pseudonym (Redis) | Until **one hour after the end of its UTC day**, at most 25 hours | Redis key expiry (REQ-CATX-017) | `PublicCatalogTransferCap.GRACE` (ingest) |
| Public catalogue: access-log line with the network pseudonym | **31 days**, as the application logs | Loki compactor retention; journald (REQ-CATX-017) | — |
| Public catalogue: network in the per-minute limit (memory) | At most **1 hour** without a request, never written | Bounded in-memory LRU (REQ-CATX-017) | `RateLimitBuckets.IDLE_EXPIRY` (ingest) |
| Exchange: connected installation, ship and loadout links | While connected; a ship or loadout link until its ship or loadout is deleted, at the latest with the account | Disconnection, then the sweep above; `ON DELETE CASCADE` (REQ-DATA-008) | — |
| Exchange change sequence, write journal, bulk-undo runs | **90 days** | `ExchangeChangeRetentionTask` (REQ-XCH-013/-022/-034) | `app.exchange.change-retention.max-age` |
| Exchange refinery-order keys | While the order exists, then until no journal or change-sequence entry refers to it | `ExchangeChangeRetentionTask` (REQ-XCH-056); `ON DELETE CASCADE` with the account (REQ-DATA-008) | `app.exchange.change-retention.max-age` |
| Exchange loadout take-over keys | Until the copy is deleted, at the latest with the account | `ON DELETE CASCADE` (REQ-LXCH-009, REQ-DATA-008) | — |
| Exchange: which client started a running share | Until the share ends, at the latest with the account | `ON DELETE CASCADE` from `share_code` (REQ-LXCH-008, REQ-DATA-008) | — |
| Exchange: key and result of an org-stock change set | **7 days**, at most one nightly run later | `ExchangeChangeRetentionTask` (REQ-XCH-045); `ON DELETE CASCADE` with the account (REQ-DATA-008) | `app.exchange.change-retention.keyed-write-max-age` |
| Exchange: creating member and key of a client-created job order | Until the order leaves the client set: **7 days** after closing, at most one nightly run later; an aUEC order not before its settlement closed; at the latest with the account | `JobOrderWindowTask` (REQ-OXCH-010); `ON DELETE SET NULL` | `app.exchange.job-order-window.cron` |
| Exchange revocation and deny-list mirror (Redis) | **90 days** after the revocation | Redis key expiry (REQ-XCH-008) | `ExchangeRevocationMirror.RETENTION` |
| Exchange idempotency results (Redis) | **1 hour** | Redis key expiry (REQ-XCH-020) | `app.exchange.store.idempotency-ttl` (ingest) |
| Exchange catalogue transfer counters with the account id (Redis) | Until the end of the following UTC day, at most **2 days** | Redis key expiry (REQ-CATX-014) | `ExchangeCatalogTransfers` (ingest) |
| Exchange catalogue read log lines (member pseudonym, A13) | **31 days** | Loki compactor retention, as the platform logs | `BASETOOL_EXCHANGE_CATALOG_PSEUDONYM_KEY` keys the pseudonym |
| Exchange client session, online and offline (Keycloak) | **30 days** idle, **90 days** at most | Keycloak client attributes (REQ-XCH-005) | `EXCHANGE_OFFLINE_SESSION_*` and `EXCHANGE_SESSION_*` in `scripts/provision-keycloak-realm.py` |
| Backups | Up to ~6 months (120 days after the month's last snapshot, metrics 35 days, plus four weekly copies) | `backup-store-expire.sh` on the store (REQ-OPS-074) | `BACKUP_KEEP_DAYS_CORE` / `_METRICS` in `scripts/lib/backup-months.sh` |
| Bank booking history and holder register (handle snapshots) | Kept beyond account deletion under Art. 6(1)(f), subject to an Art. 17 request; after the account's deletion the name goes **3 years** after the booking or the holder's last activity | `NameRetentionTask`, area `bank_ledger` (REQ-DATA-047) | `app.privacy.name-retention.max-age` |
| Audit trail handle snapshots            | Outlive the account, but only to the 24-month ceiling above                    | `AuditRetentionTask` (REQ-AUDIT-006)                                       | `app.audit.retention.max-age`                           |
| Approval reasons; names of external participants and party leads; notes, reasons and handles of booking requests; names in the money operations and handovers of closed job orders | **3 years** after the decision, the mission's end or the order's last change; the records stay | `NameRetentionTask` (REQ-DATA-047) | `app.privacy.name-retention.max-age` |
| Erasure requests (`deletion_request`)   | Life of the account; removed with it when carried out                          | `ON DELETE CASCADE` (REQ-SEC-061)                                          | —                                                       |
| Erasure register (`erased_account`: the deleted account's id and the time) | **12 months** after the deletion, longer than the backups | `ErasureRegisterTask` (REQ-DATA-048) | `app.privacy.erasure-register.max-age` |
| Admin acts on the organisation's data with the acting admin's id: catalogue import runs and review cases, P4K corrections with their reasons (REQ-P4K-091), patch changes, default blueprints | Without limit; after the account's deletion with the internal id only, no name, which goes **3 years** after the act | `NameRetentionTask`, areas `catalogue_acts`, `patch_changes`, `default_blueprints` (REQ-DATA-047) | `app.privacy.name-retention.max-age` |
| Catalogue import job with the starting admin's id | **7 days** after it was started | `P4kImportJobService.pruneOldJobs` (REQ-P4K-015) | `P4kImportJobService.RETENTION` |

**The data export restates the activities and this table.** Each export section names its activity
(A1 to A12) and one retention rule of this table, and the export states purpose, lawful basis and
retention in the words of the backend bundles (`pdf.export.activity.*`, `pdf.export.retention.*`,
REQ-SEC-058, ADR-0413). A change here changes those texts in the same pull request.

**Every number in this table is also a sentence in the privacy policy**, with two exceptions: the
policy describes the ingest handoff as cached only briefly and names no figure, and the Redis mirror
of an exchange revocation is an internal copy of a revocation time the policy already names. Changing a number
without its sentence publishes a false statement — see the note in [`README.md`](README.md).

---

## Recipients

Full detail, including the role each party plays, in [`processors.md`](processors.md).

|             Recipient             |          Role          |                         What reaches them                         |
|-----------------------------------|------------------------|-------------------------------------------------------------------|
| Hosting provider                  | Processor              | Everything, as the operator of the infrastructure                 |
| Discord                           | Independent controller | The authentication exchange for members who use the Discord login |
| Other members of the organisation | —                      | The data the visibility rules expose inside the tool              |
| Providers of approved exchange clients | Not a processor; an independent controller for anything their software passes on | The member's own data and the shared records their role and unit membership allow, within the authorised client capabilities. The Basetool delivers these to the member's device at their request. See [A11](#a11--connected-applications-the-exchange-api) for the data and visibility rules per capability. |

**No transfer to a third country takes place through the tool itself.** The Discord login involves a
US parent company; that transfer is described in the privacy policy with the mechanism the provider
relies on.

---

## Third parties who are not users

A member can type another person's name into a free-text field — an external mission participant, a
handover recipient. Those people never see this tool, so the Art. 14
information obligation cannot be discharged the usual way. The privacy policy names this category and
points them at the controller. Operationally, an admin can locate such entries across the free-text
surfaces so a rectification or erasure request from one of them can actually be served; the procedure
is in [`data-subject-requests.md`](data-subject-requests.md).

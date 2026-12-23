> **Doc type:** Living spec — kept in sync with `main`. Last reviewed: 2026-12-23.
> **Owner area:** BANK · **Related ADRs:** ADR-0009, ADR-0010, ADR-0011 (foundation); ADR-0020,
> ADR-0028, ADR-0043 (org-unit seam, responsibility, visibility); ADR-0021, ADR-0022, ADR-0133
> (booking requests); ADR-0039, ADR-0040 (holders); ADR-0041, ADR-0052 (transfer fee); ADR-0054
> (counterparty); ADR-0045, ADR-0066, ADR-0109, ADR-0123 (approval limits and the KRT ladder);
> ADR-0070 (responsible-holder audit); ADR-0106 (account search); ADR-0153 (client attribution);
> ADR-0156 (app direct booking); ADR-0179 (audit retention); ADR-0251 (four-eyes); ADR-0254 (purpose reference and observer) — all under [`docs/adr/`](../adr/README.md)
> **Status:** The Bank-owned aUEC commands and staff workflow are implemented here (ADR-0357/0358).
> The application composition and public Order journey remain pending in
> [orders-auec-bank.md](orders-auec-bank.md). The acceptance checks identify verified behavior.
> **On the exchange:** the bank's route family for connected applications, its switch, limits and
> refusal codes live in [`bank-exchange.md`](bank-exchange.md) (`REQ-BXCH-*`, ADR-0354).

# Kartell bank — accounts, ledger, grants, audit, exports

## Context & goal

DAS KARTELL runs an in-game bank for its members and units. The basetool gets a dedicated
**bank area** in which a dedicated staff — defined solely by the bank roles, fully
independent of any org-unit membership — manages
accounts for every organizational layer — Staffeln, Spezialkommandos, areas (Bereiche),
the cartel as a whole, the cartel bank itself, and dynamically named special accounts.
There are **no accounts for individual players**. Because aUEC in Star Citizen only
exists on *player* accounts, the bank additionally tracks **custody**: how much each player
(a *holder*) physically holds, as one global figure per holder that is deliberately decoupled
from the per-account balances (REQ-BANK-003, ADR-0039 — the original per-account holder
distribution was retired). Bank staff book deposits, withdrawals and transfers; every change lands in
an immutable audit log that only administrators can read. Account statements and a management overview are exported
as KRT-design PDFs. The feature is deliberately **independent of seasons, price lines and
the mission/operation profit flows** — it is a standalone ledger.

Work is tracked in epic [#556](https://github.com/krt-profit/basetool/issues/556); the
phase-by-phase implementation plan (including per-phase deployment steps) lives in
[`docs/archive/BANK_PLAN.md`](../archive/BANK_PLAN.md).

## Requirements

### REQ-BANK-001 — Account model & account types

The bank manages **accounts** (`bank_account`). Every account has a unique human-readable
account number (generated, format `KB-<zero-padded sequence>`, e.g. `KB-0042`), a display
name, a type, a status (`ACTIVE` / `CLOSED`) and optimistic-locking metadata. Supported
account types:

|     Type      |                                 Owner reference                                 |       Cardinality        |
|---------------|---------------------------------------------------------------------------------|--------------------------|
| `ORG_UNIT`    | FK → `org_unit` (Staffel **or** Spezialkommando)                                | at most one per org unit |
| `AREA`        | free-form area name                                                            | many                     |
| `CARTEL`      | none (the organization as a whole)                                              | singleton                |
| `CARTEL_BANK` | none (the bank's own operating account)                                         | singleton                |
| `SPECIAL`     | free-form name, dynamically created                                             | many                     |

There is deliberately **no per-player account type** — players appear only as *holders*
of organizational money (REQ-BANK-003). Singleton and per-owner uniqueness are enforced
by partial unique indexes, not by application convention alone.

**Acceptance**

- [x] Creating a second `CARTEL`, `CARTEL_BANK` or per-org-unit account is rejected with
  a 409 and a stable problem code.
- [x] Account numbers are unique, server-generated and never reused.
- [x] New entities reference org units via an `org_unit` FK (`org_unit_id`), never
  `squadron_id` (ArchUnit rule
  `noNewJoinColumnReferencingSquadronIdOutsideGrandfatheredEntities`).

**Enforced by:** `BankAccountServiceTest`, `BankControllerSecurityTest`, `DatabaseIndexMigrationTest` (V150 partial uniques), `BankManagePageControllerOrgUnitPickerMvcTest` (create-account org-unit picker renders names + ids, not `null`) · **Code:** `bank/internal/BankAccount`, `bank/internal/BankAccountService`, `db/migration/V150`, `bank/web/BankManagePageController` · **Issues:** #556

> **Amended by epic #692 (REQ-BANK-027):** Bereiche are now first-class `org_unit` kinds (REQ-ORG-014),
> so the `AREA` row's owner reference becomes a link to a `BEREICH` `org_unit` (one `AREA` account per
> Bereich) instead of a free-form area name, and `CARTEL` is linked to the `ORGANISATIONSLEITUNG`. This
> lets the `OrgUnitBankAccessService` seam resolve `AREA`/`CARTEL` accounts by Bereich/OL membership.

### REQ-BANK-002 — Dynamic account lifecycle, no hard delete

**All** account types — org-unit, area, cartel, cartel-bank and special — are created at
runtime by bank management (and admins) through the same endpoint; nothing is seeded by
migration, including the two singletons. Accounts are thereby **dynamically creatable
and closable** without a migration or restart.

> **Amendment (REQ-BANK-030, ADR-0040):** bank **employees** may additionally create
> `SPECIAL` accounts (Sonderkonten) — and only those — through the same endpoint, receiving
> an auto-grant on the account they create. Every **other** account-relationship action
> (creating any non-`SPECIAL` type, rename, close, reopen) stays bank-management-only. Closing an account requires a **zero
> balance** (transfer the remainder first); a closed account becomes read-only (no
> postings) but stays visible to authorized readers with its full history. Closed accounts
> can be reopened by bank management. Accounts are **never hard-deleted**; deactivating an
> org unit (soft delete, see `SquadronService.deleteSquadron`) does not touch its bank
> account.

**Acceptance**

- [x] Closing an account with a non-zero balance is rejected (409, stable code).
- [x] Postings on a `CLOSED` account are rejected; reads and statements still work.
- [x] Reopen restores full booking capability and is audited.

**Enforced by:** `BankAccountServiceTest` (close requires zero balance, reopen) · **Code:** `bank/internal/BankAccountService`, `db/migration/V150` · **Issues:** #556

### REQ-BANK-003 — Holder custody: a global dimension, decoupled from accounts

aUEC physically exists only on Star Citizen **player accounts**, so the bank tracks —
**separately from** the per-account balances — **how much each player physically holds**.
It maintains a bank-local **holder registry** (`bank_holder`: one row per custodian,
optional FK to `app_user` plus a denormalized handle snapshot so the ledger survives user
deletion) **plus a holder ledger** (`bank_holder_posting`, ADR-0039) recording signed
custody movements. A holder's balance is a single **global** figure — `SUM(amount)` over
the holder ledger across the whole bank — and is **deliberately decoupled from the
accounts**: the money booked on an account and the money a player physically holds are
tracked in parallel and need not coincide per account (a custodian credited via Staffel A
may pay out a request booked against Staffel B using the money he physically holds). A
**deposit** and a **withdrawal** each co-record exactly **one account leg and one holder
leg**; an **account↔account transfer** moves both dimensions (REQ-BANK-011); the
**holder→holder Umbuchung** moves only custody, touching no account (REQ-BANK-031). A
holder balance **may go negative** (a custodian fronts his own money) and is reconciled
later by an Umbuchung — there is no holder-level overdraft (REQ-BANK-006). Holders are
never hard-deleted while ledger rows reference them. Management may still **manually**
register any tool user as a custodian; in addition, **all bank staff are auto-registered**
as holders (REQ-BANK-029).

**Displayed name (live, not the snapshot).** Everywhere a holder is shown across the bank — the
*Halter* registry tab, the holder detail header, every holder-select dropdown (Umbuchung,
Ein-/Auszahlung, Anträge), the booking history, the account statement and the management report PDF
— the label is the linked user's **live effective name**: their **display name** when set,
otherwise their **username**. The denormalized `handle` snapshot is **only** a deletion fallback —
it is shown solely once the linked user is gone (`user_id` set to NULL), keeping the ledger
readable. So changing a display name is reflected immediately across the whole bank, and the
registry is ordered by that live name. The resolution lives in `BankHolder.getDisplayName()` for the
entity surfaces and in a `CASE` over the left-joined user in the holder-ledger projections
(`holderTotals`, `findHolderLegsByTransactionIds`) for the history/report surfaces; the holder
read fetch-joins the user to stay N+1-free. The append-only ledger **notes** and the **audit log**
keep the name as recorded at the time of the action (they record what happened, not the current
identity).

**Acceptance**

- [x] A deposit/withdrawal records exactly one holder leg; an account↔account transfer two
  holder legs; a holder→holder Umbuchung two holder legs and **no** account leg.
- [x] A holder's displayed balance is the **global** sum across the whole bank, not a
  per-account figure; the account-detail view and both PDFs no longer show a per-account
  holder distribution.
- [x] A holder row whose linked user is deleted keeps its handle snapshot and its ledger
  history.
- [x] Every bank surface shows the holder's **live** effective name (display name preferred,
  username fallback); renaming a user is reflected immediately in the registry, dropdowns, history
  and statements, while a deleted user's rows fall back to the frozen handle snapshot.

**Enforced by:** `BankLedgerServiceTest` (account/holder legs per type, global holder balance), `BankHolderServiceTest`, `BankHolderLiveDisplayNameTest` (live name preferred + rename reflected + deleted-user snapshot fallback, registry & statement), `BankReportServiceTest` (holder column on statements) · **Code:** `bank/internal/BankHolder` (`getDisplayName`), `bank/internal/BankHolderPosting`, `bank/internal/BankHolderMapper`, `bank/internal/BankHolderRepository` (`findAllWithUser`), `bank/internal/BankHolderPostingRepository` (`holderTotals` / `findHolderLegsByTransactionIds` live `CASE`), `bank/internal/BankHolderService`, `db/migration/V180`, `db/migration/V181` · **ADR:** [ADR-0039](../adr/0039-bank-holder-ledger-decoupled-from-accounts.md) · **Issues:** #556

### REQ-BANK-004 — Append-only double-entry ledger

All value movements are recorded on **two append-only ledgers** (ADR-0039) sharing one
`bank_transaction` header (type, initiator, note, justification, timestamp — the optional
`justification`/Begründung is captured only for a `WITHDRAWAL` / `TRANSFER`, REQ-BANK-045):
`bank_posting` rows carry the
**account** dimension (account, signed amount) and `bank_holder_posting` rows the **holder**
dimension (holder, signed amount). Transaction types and the legs they co-record:
`DEPOSIT` (one `+` account leg + one `+` holder leg), `WITHDRAWAL` (one `−` account leg +
one `−` holder leg), `TRANSFER` (account↔account: two account legs summing to zero **and**
two holder legs summing to zero, REQ-BANK-011), `HOLDER_TRANSFER` (holder→holder Umbuchung:
two holder legs summing to zero, **no** account leg, REQ-BANK-031), `WIPE_RESET`
(admin-only, REQ-BANK-013) and `REVERSAL` (corrections). A reversal's legs are the
**negated mirror** of the reversed transaction's legs **on both ledgers**. Ledger rows are
**never updated or deleted** — mistakes are corrected by a reversal transaction that
references the original. A `WIPE_RESET` (a deliberate end-state) and a `REVERSAL` are
themselves **not reversible** (stable code `BANK_NOT_REVERSIBLE`). Account balance is the
SQL sum of its `bank_posting` rows and a holder's global balance the SQL sum of its
`bank_holder_posting` rows, both computed on read (ADR-0010/0039).

> **Amended by REQ-BANK-043:** a **split** `DEPOSIT` is the one deposit that carries **more than one
> account leg** — one positive leg per credited account (the named remainder + each squadron share)
> against a **single** positive holder leg over the gross (the money landed once). The legs sum to
> the gross; deposits stay fee-free. A plain (non-split) deposit keeps the one-account-leg shape.

**Acceptance**

- [x] No service or repository code path issues `UPDATE`/`DELETE` on `bank_transaction`,
  `bank_posting` or `bank_holder_posting` (test-pinned, mirroring REQ-INV-001 in
  `inventory-lager.md`).
- [x] `TRANSFER` account legs and holder legs each sum to zero per transaction;
  `HOLDER_TRANSFER` holder legs sum to zero and book no account leg; `REVERSAL` legs are the
  negated mirror of the reversed transaction's legs on **both** ledgers.
- [x] A reversal stores a FK to the reversed transaction; reversing twice is rejected.
- [x] Reversing a `WIPE_RESET` or a `REVERSAL` is rejected (409 `BANK_NOT_REVERSIBLE`).
- [x] An account's booking history and a holder's custody history name, on each row of a reversed
  transaction, the reversal that corrects it (`reversedByTransactionId`, read in the history query
  itself, no statement per row). Both account-detail pages and the holder detail page mark that row
  with a muted „Storniert" chip beside its type chip (under it on a phone, where the row stacks);
  the account-detail pages offer no „Stornieren" on it, so the Bankleitung is never offered a
  reversal that would answer 409 `BANK_ALREADY_REVERSED`.
- [x] The account statement and the three-month report (REQ-BANK-014/-015) print the type of a
  reversed booking as „Einzahlung (storniert)" (and likewise for the other types) when its reversal
  is booked by the period end. A reversal booked later leaves the statement of a closed period
  unchanged, so every marked row has its Storno row in the same document.

**Enforced by:** `BankLedgerServiceTest` (append-only, two-ledger legs, reversal mirror, non-reversible targets), `ArchitectureTest` (`bankLedgerRepositoriesMustStayInsertOnly`), `BankBookingReversalMarkTest` (reversal named on the original row of both histories, statement count independent of reversed rows), `BankAccountDetailPatternRenderTest` (the „Storniert" chip and no „Stornieren" on a reversed row), `BankHolderDetailFragmentMvcTest` (the chip on the custody history), `BankReportServiceTest` (the PDF mark, bounded by the period end) · **Code:** `bank/internal/BankTransaction`, `bank/internal/BankPosting`, `bank/internal/BankHolderPosting`, `bank/internal/BankLedgerService`, `bank/internal/BankPostingRepository` (`findBookings`, `findStatementChunk`), `bank/internal/BankHolderPostingRepository` (`findHolderBookings`), `bank/internal/BankReportRenderer`, `templates/bank/fragments/bank-account-detail.html` (`bookingsTable`), `templates/bank/bank-holder-detail.html`, `db/migration/V153`, `db/migration/V180` · **ADR:** [ADR-0039](../adr/0039-bank-holder-ledger-decoupled-from-accounts.md) · **Issues:** #556

### REQ-BANK-005 — Whole-aUEC amounts

Bank amounts follow the project-wide whole-number-amounts contract
(`docs/specs/whole-number-amounts.md`, ADR-0002): `BigDecimal` mapped to
`NUMERIC(19,4)`, write DTOs validated with the value-based `@WholeNumber` constraint and
`@DecimalMin("1")` (a zero-amount booking is meaningless), display rounded HALF_UP to
whole aUEC via the frontend `MoneyFormat` bean. Amount inputs use
`<input type="number" step="1" inputmode="numeric">`.

> **Amended by REQ-BANK-043:** a split deposit's percentage is a whole-percent (1–100) and its
> `slice = round(gross × P / 100)` is whole (HALF_UP); the slice is distributed whole-aUEC across the
> squadron accounts by the largest-remainder rule so every per-account leg stays whole and the legs
> sum back to the gross exactly (no aUEC created or lost).

**Acceptance**

- [x] `500.00` accepted, `500.5` rejected (400) on every booking endpoint.
- [x] An amount with a very large positive or negative exponent is rejected (400) at once: the
  wholeness check never writes the number out (`OrgUnitBankControllerTest`).
- [x] `0` and negative request amounts are rejected (sign is determined by the
  transaction type, not by the caller).

**Enforced by:** `BankControllerSecurityTest` (fractional amount rejected with 400),
`OrgUnitBankControllerTest` (amounts outside the rules), `WholeNumberValidatorTest` · **Code:** `@WholeNumber` on `model/dto/request/Bank*Request` · **Issues:** #556

### REQ-BANK-006 — No account overdraft (holders may go negative)

No posting may take an **account** balance below zero. A withdrawal or an account↔account
transfer is validated against the current account balance **inside the booking transaction**
with an atomic/locked check (the source account row is pessimistically locked) so concurrent
bookings cannot jointly overdraw an account. Violations surface as 409 `BANK_OVERDRAFT` (not
500).

The **holder** dimension has **no overdraft** (ADR-0039): a holder balance **may go
negative** — a custodian fronts his own aUEC to satisfy a payout, and the imbalance is
reconciled later by a holder→holder Umbuchung (REQ-BANK-031). No booking path checks holder
coverage; `BANK_HOLDER_OVERDRAFT` is retired.

**Acceptance**

- [x] Concurrent withdrawals that would jointly overdraw an account: exactly one
  succeeds (concurrency test).
- [x] A withdrawal/transfer whose named holder lacks coverage but whose **account** covers it
  **succeeds**, driving the holder balance negative; the account overdraft is still rejected.
- [x] The error response names the account and the available balance — without leaking
  data to callers who cannot see the account (403 takes precedence).

**Enforced by:** `BankLedgerServiceTest` (account overdraft code + concurrency tests, holder-may-go-negative) · **Code:** `bank/internal/BankLedgerService` (pessimistic account lock + account-only coverage guard) · **ADR:** [ADR-0039](../adr/0039-bank-holder-ledger-decoupled-from-accounts.md) · **Issues:** #556

### REQ-BANK-007 — Bank roles & hierarchy

Bank access is anchored on two **Basetool application roles** stored in `user_roles` (REQ-SEC-088,
ADR-0355):

- `Bank Employee` → `ROLE_BANK_EMPLOYEE` — may use the bank area within the limits of
  their per-account grants (REQ-BANK-009).
- `Bank Management` → `ROLE_BANK_MANAGEMENT` (Bankleitung) — sees and manages
  **all** accounts, holders and grants.

Role hierarchy (both `SecurityConfig` beans, kept in sync):
`ROLE_ADMIN > ROLE_BANK_MANAGEMENT > ROLE_BANK_EMPLOYEE`. Admins pass the bank role gates
(REQ-BANK-010), and bank management passes the employee role gate. `DataInitializer` seeds the
role definitions by code (`BANK_EMPLOYEE` / `BANK_MANAGEMENT`), and the E2E stack seeds account
assignments in `user_roles`. Admins manage both roles on the member page. Bank management can
assign and withdraw `Bank Employee` from the bank grant-management view.

**Acceptance**

- [x] A user with only `Bank Employee` and zero grants sees an empty bank area — no
  account data, no audit log.
- [x] `hasRole('BANK_EMPLOYEE')` is satisfied by management and admins via the hierarchy.
- [x] `ROLES_AND_PERMISSIONS.md` documents the bank column/row in the access matrix.

**Enforced by:** `SecurityConfig` role hierarchy + `DataInitializer` seed · **Code:** `app/api/SecurityConfig`, `app/internal/DataInitializer` · **Issues:** #556

### REQ-BANK-008 — Bank membership is independent of org-unit membership

Working in the bank — as employee or management — requires only a basetool account and
the applicable Basetool role (REQ-BANK-007) plus grants (REQ-BANK-009). It is **fully
independent of org-unit membership**: a bank employee or bank manager may, but need
not, also be a member of a Staffel, Spezialkommando or any other org unit. Org-unit
memberships neither qualify nor disqualify anyone for the bank, and joining or leaving
an org unit has **no effect** on bank roles, grants or access. Consequently, bank
authorization decisions **never consult org-unit scope**: org-unit scope-service scoping (`RequestScopeResolver`, `AccessGateService`),
contextual `ROLE_X@orgUnitId` authorities and the `X-Active-Org-Unit-Id` admin pin have
no influence on any bank gate — `BankSecurityService` evaluates only the bank roles and
the grant table.

> **Amendment (epic #666, owner-approved):** REQ-BANK-021/-022 add a single, narrow org-unit
> capability — officers/leads may see the **balance** of, and raise **booking requests**
> against, their own org unit's account. This does **not** weaken the rule above:
> `BankSecurityService` and the ledger stay 100% org-unit-blind. All org-unit logic is
> isolated in one deliberately non-`Bank*`-named seam, `OrgUnitBankAccessService` (ADR-0020),
> which is the sole scope adapter for the ordinary org-unit Bank surface
> (pinned by `ArchitectureTest.orgUnitAwareBankSeamsAreContainedToAdapters`). The officer/lead
> surface lives beside the bank-employee one at `/api/v1/bank/org-units/**` (moved there from
> `/api/v1/org-units/bank/**` in wave 4 of the API cut) and is decided in that seam, not by a bank role.
> The settings and booking-request flows of that surface run in `OrgUnitBankSettingsService` and
> `OrgUnitBankRequestService`, which take every verdict from the seam and depend on no scope class
> themselves (ADR-0266).
>
> **Amendment (epic #692, REQ-BANK-027):** the same org-unit Bank seam extends this
> narrow capability **up the hierarchy**: a Bereichsleitung over its `AREA` account, the OL over the
> `CARTEL` account, plus **view-only** drill-down into subordinate accounts. `BankSecurityService` and
> the ledger stay 100% org-unit-blind; both ArchUnit pins remain in force.

**Acceptance**

- [x] A user who is a Staffel/SK member **and** holds `Bank Employee` plus a grant can
  use the bank exactly like a membership-less bank employee (matrix test).
- [x] Joining or leaving an org unit changes nothing about a user's bank access or
  grants (test pins both directions).
- [x] Bank gates ignore the `X-Active-Org-Unit-Id` pin and contextual org-unit
  authorities (test).

**Enforced by:** `BankSecurityServiceTest`, `ArchitectureTest` (`bankClassesMustNotConsultOrgUnitScope`) · **Code:** `bank/internal/BankSecurityService` · **Issues:** #556

### REQ-BANK-009 — Per-account grants: view + deposit / withdraw / transfer

Withdrawing a role that removes bank staff eligibility clears any notices delivered only through
the now-inert grant (REQ-NOTIF-024). An independent recipient path keeps the notice.

Fine-grained bank permissions are **per-account grants** (ADR-0011): a
`bank_account_grant` row per (user, account) with three independent
capability flags — `can_deposit`, `can_withdraw`, `can_transfer`. The **existence** of a
grant row gives **view access** to that account (a row with all flags false is
view-only). A grant of a user who holds neither `Bank Employee` nor a role above it is inert: it
gives no view, no capability and no notification (ADR-0011, REQ-NOTIF-007). This expresses every
required combination: deposit-only, withdraw-only,
both, and rebooking permission. Grants are managed by bank management and admins; every
grant change (create, flag change, revoke) is audited (REQ-BANK-012). Grants can only be
**created** for users holding the `Bank Employee` role; whether the grantee belongs to
an org unit is irrelevant (REQ-BANK-008).

**Acceptance**

- [x] Capability matrix is enforced server-side per endpoint: deposit needs
  `can_deposit` on the account, withdrawal `can_withdraw`, transfer `can_transfer`
  on the **source** account (REQ-BANK-011 for the destination rule).
- [x] Grant management endpoints are gated `hasRole('BANK_MANAGEMENT')` (admins pass via
  hierarchy) and reject grantees lacking the employee role.
- [x] Every grant mutation produces exactly one audit event with before/after flags.

**Enforced by:** `BankGrantServiceTest`, `BankControllerSecurityTest` · **Code:** `bank/internal/BankGrantService`, `bank/internal/BankAccountGrant`, `db/migration/V152` · **Issues:** #556

### REQ-BANK-010 — Visibility matrix

|                                         Actor                                          |                                                                                             Sees                                                                                             |                                          May change                                           |
|----------------------------------------------------------------------------------------|----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|-----------------------------------------------------------------------------------------------|
| Everyone without a bank role (members, and any account below one)                      | **nothing** (no bank surface at all)                                                                                                                                                         | nothing                                                                                       |
| Officer / lead of an org unit (no bank role; via the org-unit seam, REQ-BANK-021/-022) | **balance only** of their overseen org unit's account (active only; Bereich/OL also see the cartel-wide special accounts view-only, REQ-BANK-028) + status of their **own** booking requests | raise / cancel own **booking requests** (off-ledger; book nothing)                            |
| Bank employee (role + grants; org-unit membership irrelevant, REQ-BANK-008)            | accounts they hold a grant on                                                                                                                                                                | bookings per their capability flags; confirm/reject requests on those accounts per capability |
| Bank management (role; org-unit membership irrelevant)                                 | **all** accounts, holders, grants                                                                                                                                                            | all bookings, account lifecycle, holders, grants                                              |
| Admin (`ROLE_ADMIN`)                                                                   | everything incl. the **audit log**                                                                                                                                                           | everything incl. wipe reset (REQ-BANK-013)                                                    |

> **Amendment (REQ-BANK-029/-030/-031, ADR-0040):** bank **employees** additionally reach the
> bank-administration page to create `SPECIAL` accounts (only those) and to use the holder menu
> incl. the holder→holder Umbuchung; all other account-lifecycle actions, manual holder
> registration and grant management stay management-only. All bank staff are auto-registered as
> holders. These widen the employee's "may change" cell only; the audit-log/admin rows below are
> unchanged.

The audit log is **admin-only** — bank management does **not** see it. The bank area is on no
public surface at all: since REQ-SEC-052 there is none to be on, and it contributed nothing to the
one that existed (consistent with REQ-SEC-009). Bank
endpoints follow the two-gate model (URL matrix outer, `@PreAuthorize` inner):
`/api/v1/bank/admin/**` additionally gets a `hasRole('ADMIN')` URL gate — its own
`SecurityConfig` matcher `/api/v1/bank/admin/**`, ordered ahead of the generic
`/api/v1/*/admin/**` rule (REQ-API-023), so the bank's admin gate stays in force if the generic
rule changes.

> **Amendment (REQ-BANK-034..038):** the "members see nothing" rule is further relaxed on the
> **org-unit** surface only (never the bank-staff surface, which stays grant/role-driven and
> org-unit-blind). A KRT member now sees, on the org-unit bank page, the accounts they are entitled to
> view — the cartel/KRT account (all members), an account their responsible holder has granted them,
> and (for OL/Bereichsleiter) Sonderkonten — including a **read-only detail with the transaction
> history and a Halter-redacted Kontoauszug** (REQ-BANK-035/-037/-038). They still cannot book; player
> custody is redacted from their view.
>
> **Amendment (REQ-BANK-042):** the org-unit surface additionally lets **any authenticated user**
> raise a **deposit** request against **any active account** (every type, even one they cannot view),
> with no approval limit — a deposit only adds money and is confirmed by a bank employee on receipt.
> Withdrawal/transfer requests stay view-gated and limit-gated; the bank-staff surface is unchanged.

**Acceptance**

- [x] A role/permission matrix test (mirroring `RolePermissionsE2eTest`) proves every
  cell of the table above, including the "nothing" row.
- [x] The sidebar "Bank" group renders only for `BANK_EMPLOYEE`-or-above; the audit-log
  page only for admins.
- [x] A non-admin gets `403` on a `/api/v1/bank/admin/**` path that no handler maps, so the URL
  gate decides without any `@PreAuthorize`; the authorization matrix names
  `/api/v1/bank/admin/**` as the rule of every bank admin operation.

**Enforced by:** `BankControllerSecurityTest` (member 403, employee/management/admin matrix, admin-only audit, `adminUrlGate_rejectsManagementOnAPathWithoutHandler`), `AuthorizationMatrixTest` · **Code:** `bank/internal/BankSecurityService`, `bank/web/BankAccountController`, `app/api/SecurityConfig` · **Issues:** #556, #3111

### REQ-BANK-011 — Account↔account transfer semantics

A `TRANSFER` (Konto→Konto-Umbuchung, e.g. Staffel → SK, area → cartel) moves value between
**two different accounts**: two account legs **and** two holder legs — the physical custody
moves with the booked money (a source and a destination holder; they may be the same player).
When the holder **changes**, the source physically sends the money in-game, so the **transfer
fee is added on top** (REQ-BANK-033, ADR-0052): the source is debited the gross (`amount + fee`),
the destination credited the full entered amount, and both leg pairs net to `−fee`; a
**same-holder** transfer is a fee-free re-label and nets to zero. The employee needs `can_transfer` on the **source**
account; the **destination** must be an account the employee can see (any grant row). Bank
management and admins are unrestricted. The source account is guarded against overdraft
(REQ-BANK-006); the holder dimension is not. The **intra-account holder rebooking** of the
old model is **removed** — custody is no longer per-account, so moving money between players
is the global holder→holder Umbuchung (REQ-BANK-031), not a transfer.

**Acceptance**

- [x] An employee with `can_transfer` on A but no grant on B cannot transfer A → B (403).
- [x] A transfer's account legs and holder legs each sum to zero; the source account may not
  be overdrawn; same source/destination account is rejected (`BANK_SELF_TRANSFER`).
- [x] The transfer appears in the audit log and the statement PDF with both account legs and
  the involved holders.

**Enforced by:** `BankLedgerServiceTest` (account+holder legs sum zero, same-account reject, source overdraft) · **Code:** `bank/internal/BankLedgerService#bookTransfer` · **ADR:** [ADR-0039](../adr/0039-bank-holder-ledger-decoupled-from-accounts.md) · **Issues:** #556

### REQ-BANK-012 — Immutable, complete, admin-only audit log

> **Linked Bank contract** — the Bank trail also covers no-ledger
> authorisation, linked holder-transfer requests, direct linked outcomes and reversal decisions.
> Required Bank and order audit share the business transaction; refusal of the coupled effect rolls
> the Bank decision/audit back. New integration details use safe IDs/enums/amounts, not private
> staff notes or approval content. Bank audit retention does not erase order-owned financial history.

**Target acceptance**

- [ ] New decisions are audited once with operation/attempt linkage and actual actor; replay adds no mutation event.

Every bank mutation writes exactly one row to an **insert-only** audit table
(`bank_audit_event`, modeled after `external_sync_report` — no `@Version`; the only in-place update
is the Art. 17 handle anonymisation of REQ-SEC-062, and rows leave only through the admin purge and
the retention ceiling of [REQ-AUDIT-004 / -006](audit.md)):
bookings of every type, reversals, account lifecycle (create/close/reopen), holder
registry changes, every grant change, the wipe reset, **PDF exports** (statement and
management export, with parameters), and — since REQ-BANK-035/-036 — **balance-target**
changes (`BALANCE_TARGET_SET` / `BALANCE_TARGET_CLEARED`) and **balance-visibility** grants
(`BALANCE_VISIBILITY_GRANTED` / `BALANCE_VISIBILITY_REVOKED`, with the grantee kind/role code in
the details payload and the target user id for individual-user grants — no free text, no PII), and —
since REQ-BANK-047 — the **KRT-account approval-threshold** changes (`CARTEL_APPROVAL_TIERS_SET` /
`CARTEL_APPROVAL_TIERS_CLEARED`, the two amounts in the details payload — no PII), and — since
REQ-BANK-034 (ADR-0070) — a change of an account's **derived responsible holder**
(`ACCOUNT_RESPONSIBLE_CHANGED`, with the old and new responsible-holder user-id sets in the details
payload — ids are system identifiers, not free text or PII), and — since REQ-BANK-056 — a
requester's **correction of their own still-pending booking request** (`BOOKING_REQUEST_UPDATED`,
with the request's short id, the new amount and whether the edit re-armed the approval gate — the
corrected Notiz / Begründung / Empfänger are deliberately **not** named, they are user free text and
a player identity).
Each event stores: timestamp, actor user id (FK
`ON DELETE SET NULL`) **plus** a denormalized actor handle snapshot (the trail must
survive user deletion), event type, affected account/transaction/target-user references,
a compact details payload, and — since V238 — the bounded **originating client**
([REQ-AUDIT-005](audit.md), [ADR-0153](../adr/0153-the-bank-trail-records-the-client-through-the-same-seam.md)):
which client software the mutation came through, recorded through the same `ClientAttribution`
seam and vocabulary as the shared trail. The client identifies the software that sent the
request, independently of the actor's stored roles (REQ-SEC-088). Rows predating V238 carry
`NULL`, which means **not recorded**, because the origin cannot be inferred from the actor. The audit log is readable **only by admins**
(`hasRole('ADMIN')` on URL **and** method gate), paginated and filterable (period, actor,
event type, client; the API additionally accepts an `accountId` filter the viewer does not offer).
It is read on the Bank tab of the unified viewer ([REQ-AUDIT-002](audit.md)). Audit rows are never
exposed through any non-admin endpoint.

**Coverage — every `BankAuditEventType`** (each is offered by the viewer's Bank-tab filter and
labelled under `admin.bank.audit.event.*` in all three bundles):

| Area | Event types |
|---|---|
| Accounts | `ACCOUNT_CREATED`, `ACCOUNT_RENAMED`, `ACCOUNT_CLOSED`, `ACCOUNT_REOPENED`, `ACCOUNT_RESPONSIBLE_CHANGED` (REQ-BANK-034) |
| Holders | `HOLDER_REGISTERED`, `HOLDER_DEACTIVATED`, `HOLDER_REACTIVATED` (manual, and the role-driven reconcile of REQ-BANK-029) |
| Grants | `GRANT_CREATED`, `GRANT_UPDATED`, `GRANT_REVOKED` |
| Bookings | `DEPOSIT_BOOKED`, `DEPOSIT_SPLIT_BOOKED` (REQ-BANK-043), `WITHDRAWAL_BOOKED`, `TRANSFER_BOOKED`, `HOLDER_TRANSFER` (REQ-BANK-031), `TRANSACTION_REVERSED`, `WIPE_RESET_EXECUTED` (REQ-BANK-013) |
| Booking requests | `BOOKING_REQUEST_CREATED` / `_CONFIRMED` / `_REJECTED` / `_CANCELLED` (REQ-BANK-022…024), `BOOKING_REQUEST_UPDATED` (REQ-BANK-056), `BOOKING_REQUEST_OWNER_APPROVAL_GRANTED` / `_REVOKED` / `_CONFIRMED` (REQ-BANK-041) |
| Account settings | `BALANCE_TARGET_SET` / `_CLEARED` (REQ-BANK-036), `BALANCE_VISIBILITY_GRANTED` / `_REVOKED` (REQ-BANK-035), `APPROVAL_LIMIT_SET` / `_CLEARED` (REQ-BANK-041), `CARTEL_APPROVAL_TIERS_SET` / `_CLEARED` (REQ-BANK-047) |
| Exports and the trail itself | `STATEMENT_EXPORTED`, `MANAGEMENT_REPORT_EXPORTED`, `AUDIT_LOG_EXPORTED` (REQ-AUDIT-003), `AUDIT_LOG_PURGED` (REQ-AUDIT-004/-006) |
| Data-subject rights | `HANDLE_SNAPSHOTS_ANONYMISED` (REQ-SEC-062) |
| Legacy, never emitted | `HOLDER_REBOOKED` — the pre-ADR-0039 intra-account holder rebooking, kept so historical rows still render |

The audit table is business data, not logging — the `docs/specs/observability.md` rule
(never log names/emails/tokens to the **log stream**) still applies to bank code.

**Acceptance**

- [x] For every mutating bank endpoint a test asserts exactly one matching audit event
  (type, actor, references).
- [x] Audit write failures fail the business transaction (same TX — no silent gaps).
- [x] Non-admin access to the audit endpoints/pages: 403; the page link is hidden.

**Enforced by:** `BankAuditServiceTest`, `BankControllerSecurityTest` (management 403 on audit), `AdminAuditLogPageControllerTest` (every produced type offered + labelled) · **Code:** `bank/internal/BankAuditService`, `bank/internal/BankAuditEventType`, `bank/web/BankAdminController`, `db/migration/V154`, `db/migration/V238` · **Issues:** #556

### REQ-BANK-013 — Admin wipe reset

A Star Citizen wipe erases in-game currency. The admin area gets **one button** that
resets **both** dimensions to zero (ADR-0039): one `WIPE_RESET` transaction books one
account leg per account with a non-zero balance **and** one holder leg per holder with a
non-zero global balance, bringing every account balance **and** every holder balance to
exactly zero (the two dimensions are zeroed independently). History, statements and audit
trail are **preserved** — nothing is deleted. The action requires `ROLE_ADMIN` and a KRT-styled danger confirmation modal
(no native dialogs) with an explicit consequence text **and a type-to-confirm hurdle**
(the design system's `.confirm-input` pattern, reserved for wipe-reset-grade actions),
and writes one summarizing audit event plus the individual transactions. The operation
is idempotent (a second click on an all-zero bank is a no-op with a notice).

**Acceptance**

- [x] After the reset every account balance and every holder **global** balance is zero;
  pre-wipe statements still render correctly.
- [x] The button sits in the admin area, is admin-only, and uses the danger-modal
  pattern with type-to-confirm (`btn-danger` + danger `.krt-modal` + `.confirm-input`) of the
  design system's bank patterns (specimen `components/BankPatterns/preview.html`).
- [x] The audit log contains the summary event (actor, account count, total zeroed).

**Patch change (amendment, [REQ-PATCH-041](patch-change.md#req-patch-041--the-bank-reset-offsets-the-balances-as-of-the-live-time),
[REQ-PATCH-042](patch-change.md#req-patch-042--pending-bank-requests-from-before-the-live-time-are-cancelled),
ADR-0384).** A patch change with the currency wipe runs a second form of this reset at its
trigger. Its `WIPE_RESET` offsets the account and holder balances **as of the live time**, so
every booking after the live time stays; an offset that would take an account or a holder below
zero stops at zero, so no account is overdrawn (REQ-BANK-006) and the wipe always goes through.
It cancels the pending requests submitted before the live time with the patch change as their
reason, and its one `WIPE_RESET_EXECUTED` names the patch change, the live time, the number of
cancelled requests and the number of accounts and holders whose offset stopped at zero. The
button above keeps its behaviour. The patch reset takes effect at the live time
(`bank_transaction.effective_at`, V430), where a later patch reset's balances count it; the
button's reset takes effect when it is recorded. A button reset recorded after a patch change's
live time and before its trigger already zeroed everything held at that live time, so the patch
reset then offsets nothing and every booking after the button's reset stays. Both resets lock
every account and then every holder, in id order, before they read a balance.

**Enforced by:** `BankLedgerServiceTest` (wipe reset relative + idempotent, takes effect when recorded), `BankControllerSecurityTest` (admin-only), `BankCurrencyWipeIntegrationTest` (reset as of the live time, effective at it, nothing after a button reset since the live time), `V430CurrencyWipeEffectiveTimeMigrationTest` · **Code:** `bank/internal/BankLedgerService#resetAllBalances`, `bank/internal/BankWipeResetBooking`, `bank/internal/BankPostingWriter#lockLedger`, `bank/internal/BankCurrencyWipeService`, `bank/internal/BankTransactionRepository#existsWipeResetTakingEffectSince`, `bank/web/BankAdminController`, `V430` · **Issues:** #556

### REQ-BANK-014 — Account statement PDF (Kontoauszug)

For every account they can see, bank staff can export an **account statement PDF** for a
**user-selected period** (from/to, reusing the `datetime-split-group` filter pattern):
header with account number/name/type/status, opening balance at period start, every
booking in the period (timestamp, type, counter-account where applicable, holder, note,
justification (REQ-BANK-045), signed amount, running balance) and the closing balance. The
per-account **holder
distribution** is **removed** (ADR-0039: custody is no longer per-account); each booking row
keeps its holder annotation, derived from the transaction's holder leg. The PDF is generated backend-side with OpenPDF, follows
the KRT design system (page background, KRT orange `#E77E23`, **embedded Lato** — the
existing Helvetica-based reports predate the rule), and is delivered via the established
streaming `ResponseEntity<Resource>` + frontend-proxy + fetch/blob download pattern with the
`X-User-Time-Zone` header. Statement labels come from the backend message bundles
(German default), not string literals. Every export is audited (REQ-BANK-012).

The query snapshot and PDF rendering have separate lifetimes. One repeatable-read transaction
captures immutable chronological chunks of at most 500 postings and only their relevant holder
and transfer legs into a private per-export directory. The transaction ends before rendering.
The renderer flushes tables by chunk and writes the finished PDF to disk; response conversion
streams that file without a whole-PDF byte array. No period or posting-count cutoff is introduced.
The org-unit authorization transaction also finishes before snapshot retrieval and rendering;
export coordinators reject an enclosing transaction rather than suspending its connection.

`app.bank.exports.directory` is an absolute-path Spring property defaulting to the JVM's writable
temporary directory. Each export creates an owner-only child directory containing fixed,
non-identifying filenames. Successful response completion, HEAD/zero-body responses, conversion
errors and client disconnects release every export file. Snapshot/render failures release files
and record no successful export; the success audit is recorded in a writable transaction only
after rendering completes. Disk use follows the complete snapshot and PDF sizes; no artifact is
retained as a permanent export.

> **Amended (2026-07-03):** the "other side" column is renamed **GEGENSEITE → QUELL-/ZIELKONTO** (the
> `pdf.bank.col.counterparty` label), and the **Begründung + Notiz** are carved out of their own
> columns into an **indented per-booking sub-row** beneath each booking (reason first), so the main
> columns stay wide (REQ-BANK-044/-045). The same rename + sub-row apply to the management report
> (REQ-BANK-015). The redacted variant now drops **only** the Halter column and keeps
> Quell-/Zielkonto (REQ-BANK-038 amended).

**Acceptance**

- [x] Opening + sum of period postings = closing balance, pinned by a `PdfTextExtractor`
  test (existing test style).
- [x] Statement access follows REQ-BANK-010 (employee: granted accounts only).
- [x] PDF uses embedded Lato and the KRT page background; no PII beyond the account's
  own data; **no** per-account holder distribution section.
- [x] A booking whose reversal is booked by the period end shows its type with „(storniert)"; a
  reversal booked later leaves the statement of a closed period unchanged (REQ-BANK-004).

**Enforced by:** `BankReportServiceTest` (statement balances, period filter, distribution, one audit event, reversal mark) · **Code:** `bank/internal/BankStatementReportService`, `bank/web/BankAccountController#downloadStatement` · **Issues:** #556

### REQ-BANK-015 — Management export: all accounts, last three months (PDF)

Bank management and admins can export a **single PDF over all accounts** covering the
**last three months** (rolling window). Per account: a header line with opening balance
(3 months ago), in/out totals, net change and closing balance, **followed by the itemized
bookings of the window** (the owner asked for the *changes*, not just totals); plus an
overall summary section up front. The per-account holder distribution is **removed**
(ADR-0039); instead the report closes with a single **global holder-balance section** — every
holder's current global custody (which is bank-wide, not per-account). Same
design/delivery/audit rules as REQ-BANK-014. Employees cannot trigger this export.

Accounts and holder totals are paged into the same repeatable-read snapshot. Rendering reads
one account section and one 500-row chunk at a time. The chart consumes every posting while
retaining only each horizontal display column's chronological first, last, minimum and maximum
points. Exact opening/closing balances and global extrema are preserved, with at most 1,782
vector vertices for the 445-point plot; the itemized ledger remains complete. The chart is a
tagged `Figure` whose alternate description names the account, the window, the opening and
closing balance and the lowest and highest balance (`pdf.bank.report.chart.alt`, REQ-API-029).
PDF-writer page metadata and the parent tree of the tagged structure (one object reference per
tagged cell) still grow with the output, while row, leg, table and chart working sets remain
bounded by their chunk or viewport sizes.

**Acceptance**

- [x] Endpoint gated `hasRole('BANK_MANAGEMENT')`; employee → 403.
- [x] Per-account net change equals the difference of the two balances and the sum of
  the itemized bookings (test-pinned).

**Enforced by:** `BankReportServiceTest` (per-account summaries, audit event) · **Code:** `bank/internal/BankManagementReportService`, `bank/web/BankExportController` · **Issues:** #556

### REQ-BANK-016 — Dashboards

> **Amended (2026-07-05, #996):** the dashboard gains **two per-user view options**, persisted
> client-side in `localStorage` (the Lager pattern) and replayed through the `layout` / `group` query
> parameters on a `bankGrid` fragment swap: a **card ⇆ table layout** switch (the card grid stays the
> default) and an **alphabetical ⇆ by-Bereich grouping**. The A→Z-by-name order below stays the
> default and the within-group order; the by-Bereich view chunks the same cards into **coloured
> vertical groups** (not tabs) in a fixed order — the **KRT rubric** (CARTEL + KRT-bank), one group
> **per Bereich** (A→Z by Bereich name, each leading with its `AREA` account then its Staffel/SK
> accounts), the **Sonderkonten**, an **"Ohne Bereich"** bucket for org-unit accounts with no Bereich,
> and finally every **closed** account. Each Bereich header is tinted with its department's
> Bereichsfarbe (`--color-dept-*`), as in the Leitung tree (REQ-ROLE-004). The account→Bereich mapping
> is a display-only owner-label read resolved from the account's owning org unit + its parent via one
> bounded query (no per-account N+1); the bank stays org-unit-blind (REQ-BANK-008 —
> `BankDashboardService` reads `OrgUnitRepository`, never an org-unit scope service). The account-name
> filter (REQ-BANK-046) applies across every view.
>
> **Amended (2026-07-05) — view options as checkboxes + dashboard Kontobewegung CTA:** the two per-user view options are now **independent checkboxes** (a "Tabellenansicht" toggle and a "Nach Bereich gruppieren" toggle, `bank.dashboard.view.tableToggle` / `.groupToggle`) rather than filled orange segmented buttons — **both unchecked is the default card grid ordered A→Z**; each still persists per user in `localStorage` and replays through the `layout` / `group` query parameters on the `bankGrid` fragment swap (`bank.js` reads their `checked` state on `change`, not a button's `aria-pressed`). The dashboard header additionally gains the shared direct-booking **"Kontobewegung"** CTA + unified movement modal (REQ-BANK-023/-017, shown when an active account exists); a successful booking re-renders the `bankGrid` in place so balances and 30-day deltas refresh without a reload (`bankGrid` refresh target, REQ-FE-005). The **Verwaltung / Berechtigungen** links are removed from the header — they remain reachable from the sidebar (`nav.bank.manage` / `nav.bank.grants`) — while the three-month report stays bank-management-only. `BankPageController#addMovementModalData` assembles the modal's catalogs (active accounts, holders, counterparty users, org units, fee rate) only on the full-page render, not the `bankGrid` fragment swap, and reuses the unchanged `/deposits` · `/withdrawals` · `/transfers` endpoints, so this adds **no new endpoint, audit event or metric**.
>
> **Page head and toolbar:** the dashboard uses the shared page head — the
> role hint „Ansicht: Bankleitung · n Konten" / „Ansicht: Bank-Mitarbeiter · n berechtigte Konten"
> (`bank.dashboard.subtitle.*`) is the eyebrow, the title „Kartellbank", the actions the ghost
> „3-Monats-Report" (management only) and the CTA „Kontobewegung" — and a toolbar below it holds the
> account-name filter, the two view options and a „Stand <Zeit>" note. The view options render as
> `.krt-switch` toggles, superseding the checkboxes above; their state, storage and `layout` /
> `group` swap are as described there.

The bank landing page (`/bank`) is a **dashboard** in the design system's **card grid**
layout: one `.kpi-card` per visible account showing the current balance and the **net change
over the last 30 days** (sign-colored `.kpi-delta--pos/--neg`), plus a compact 30-day trend
visualization (server-computed inline SVG sparkline — no charting library exists or is
introduced; visual spec: `components/KpiCard/preview.html`). Cards link to the account
detail; closed accounts render dimmed (`.kpi-card--closed`). Cards are ordered
alphabetically (case-insensitive) by account name in both perspectives. This
**A→Z-by-name, case-insensitive ordering is the canonical order for every bank account list** —
not just the dashboard cards: the management table (`/bank/manage`), the grant filter selects,
the transfer-target picker on the account detail, and the org-unit balance cards + booking-request
source picker all order their accounts the same way, implemented once in the shared
`bank/web/BankAccountOrder` helper so every account picker and overview reads identically.
Management totals
render as the `.kpi-total` aggregate strip. Bank employees see the accounts they hold grants on;
bank management (and admins) see **all** accounts plus aggregate totals (sum of
balances, total 30-day in/out). Itemized recent bookings deliberately live on the
account **detail** page, not the dashboard — the dashboard shows the net change.
Balances and deltas come from one grouped backend query (`/api/v1/bank/dashboard`) — no
per-account N+1 (REQ-DATA-003).

**Acceptance**

- [x] Employee dashboard lists exactly the granted accounts; management/admin dashboard
  lists all accounts + totals row.
- [x] Cards are ordered alphabetically (case-insensitive) by account name.
- [x] Every account picker and overview (dashboard, management table, grant filters,
  transfer-target / booking-request source pickers, org-unit balance cards) orders accounts
  A→Z by name (case-insensitive), via the shared `BankAccountOrder` helper.
- [x] 30-day delta equals the sum of postings in the window (test-pinned).
- [x] Dashboard renders correctly on all four device classes (REQ-UI responsive rules).
- [x] A client-side account-name live filter sits beside the view-option checkboxes and hides
  non-matching cards as the user types (REQ-BANK-046).
- [x] The two view options render as independent toggles (`.krt-switch` since 2026-10-03; both off = the
  default card grid A→Z); the header carries the direct-booking Kontobewegung CTA + modal (when an active account
  exists) and no longer the Verwaltung / Berechtigungen links (frontend `BankDashboardFilterMvcTest`).

**Enforced by:** `BankPageControllerTest` (sparkline scaling), `BankAccountOrderTest` (A→Z
case-insensitive, null-safe, original list untouched), frontend `BankDashboardFilterMvcTest` (filter
wiring, view-option checkboxes, Kontobewegung CTA/modal, Verwaltung/Berechtigungen absent),
single-statement repository reads · **Code:** `bank/internal/BankDashboardService`,
`bank/web/BankPageController` (`addMovementModalData`), `bank/web/BankAccountOrder` (shared
account ordering for `BankManagePageController` / `BankGrantsPageController` /
`OrgUnitBankPageController`), `templates/bank/bank-dashboard.html`, `static/js/bank/bank.js`, `static/css/bank/bank.css`
· **Issues:** #556

### REQ-BANK-017 — UI: design system, i18n, modals

The entire bank UI (and both PDFs) follows the DAS KARTELL design system
(`docs/specs/ui-design-system.md`; visual source of truth:
`.claude/skills/das-kartell-design/README.md`): Lato-only typography, brand colors,
HUD styling with the radii of REQ-UI-007, the four responsive device classes, and **no native browser
dialogs** (KRT modals / `showKrtConfirm` only). The design system additionally ships a
dedicated bank component layer in `krt-components.css` (`.kpi-*`, `.holder-*`, `.stack-*`,
`.matrix-flag`, `.krt-modal`, `.confirm-input` — documented in the submodule `README.md`
section "Bank", specimens `components/KpiCard/preview.html` and
`components/BankPatterns/preview.html`). The bank pages are **built from these shipped
component classes** as this spec describes them; deviations need an owner decision. Every
user-visible string lives in `messages.properties` / `_de` / `_en` under new `bank.*`,
`admin.bank.*` and `nav.bank.*` keys (umlauts as `\uXXXX` escapes in `.properties`).

> **Amended (2026-07-03) — account-detail density:** both account-detail booking tables (bank-staff
> `bank/bank-account-detail.html` and the member `bank/org-unit-bank-account-detail.html`) drop the wide
> Notiz + Begründung columns; a booking that carries a reason and/or note becomes an **expandable
> row** — a leading chevron (`.bank-chevron`, rotated on `aria-expanded`) marks it, and clicking the
> row (or the `.bank-row-toggle` keyboard control) reveals an inline **detail sub-row** with the
> Begründung **first**, then the Notiz. On the bank-staff detail the **Konto-Info** panel becomes a
> **collapsible tile above** the now full-width history
> (`.bank-collapse-head`, collapsed by default) — there is not enough horizontal room side by side.
> (**Superseded in part (owner decision):** the read-only approval limits were originally nested
> *inside* that tile and are now their own always-visible tile above it — see REQ-BANK-041.)
> Both toggles are CSP-safe, document-delegated in `bank.js` (survive the `krtFetch` fragment swap),
> and every new string is a `bank.*` key (`bank.detail.toggleDetails`, the renamed
> `bank.booking.counterparty` = "Quell-/Zielkonto").
>
> **Amended (2026-07-05, #997) — single "Kontobewegung" entry point + "?" field hints:** the
> account-detail (K1) booking actions collapse from three separate buttons/modals (Einzahlen /
> Auszahlen / Transfer) into **one "Kontobewegung"** button, shown when the caller may do any of
> deposit/withdraw/transfer on the active account. It opens a **single modal whose movement-type
> selector** (Einzahlung / Auszahlung / Transfer, only the permitted types offered) switches the
> type-specific fields and routes the submit to the correct existing endpoint
> (`/deposits` · `/withdrawals` · `/transfers`); the three backend endpoints are unchanged, so audit
> and monitoring are unchanged (exactly one audit event per booking, per REQ-BANK-012). The reusable
> modal lives in `templates/bank/fragments/bank-movement-modal.html` and is shared with the requests
> overview (REQ-BANK-023). All field hints in the modal — including the **optionality notes** (the
> counterparty being optional, the payer-holder note) — become inline **"?" hover/focus tooltips**
> via the generalised `fragments/scu-hint :: fieldHint(key)` marker instead of small sub-field text;
> hint text stays in `bank.*` i18n keys and is mirrored onto `aria-label`. New keys:
> `bank.action.movement`, `bank.modal.movement.title`, `bank.movement.field.sourceAccount(.placeholder/.hint)`.
>
> **Amended (2026-07-05) — Kontobewegung modal polish:** three refinements to the shared movement modal. (1) On the account-selectable variant (requests overview + dashboard) the account label follows the movement type (`bank.js` `syncMovementRows`): a **deposit** lands ON the account so its label is **Zielkonto** (a deposit has no source account — money from a source account would be a transfer), while a withdrawal/transfer keeps **Quellkonto**; the label carries per-type `data-label-*` (reusing `bank.field.targetAccount`). (2) The "kein Tool-Account" counterparty toggle (`bank-counterparty.html`) now sits **below** the Einzahler/Empfänger picker (and its external-name alternative) and above the shared Einheit row, matching reading order. (3) The **"?" field-hint tooltip** (`fragments/scu-hint`) no longer clips inside a scrolling `.krt-modal-body` (whose `overflow-y: auto` also clips horizontally): `common-handlers.js` measures the bubble against its clipping ancestor on hover/focus and sets a `--hint-shift` CSS variable that slides it back inside (the arrow counter-shifts to keep pointing at the disc). All three are UI-only — no endpoint, DTO, audit or monitoring change.
>
> **One account-detail fragment:** both account-detail
> pages (`bank/bank-account-detail.html`, `bank/org-unit-bank-account-detail.html`) are assembled from
> `templates/bank/fragments/bank-account-detail.html`: a head (back link as eyebrow, the account name, chips
> for the account number and the type, a muted status chip when the account is not active, the ghost
> „Kontoauszug" and the page's one CTA — „Kontobewegung" for bank staff, „Antrag stellen" on the
> org-unit page), four KPI tiles (Kontosaldo · Ziel with a progress meter or „— kein Ziel" · ± 30 Tage ·
> Buchungen), the read-only approval limits (REQ-BANK-041), and a tab bar „Buchungen (n)" plus a second
> tab — „Konto-Info" on the bank-staff page and for a plain org-unit viewer, „Ziel & Sichtbarkeit" for
> the org-unit account's manager (REQ-BANK-038). The Buchungen tab holds the balance chart as a fixed
> card (REQ-BANK-049) and the booking history (REQ-BANK-051). The selected tab is remembered per user
> (`bank_account_tab_<user>` / `org_unit_bank_account_tab_<user>`, REQ-UI-017). This **supersedes** two
> parts of the 2026-07-03 amendment above on the account-detail pages: the **Konto-Info** collapsible
> tile is a tab panel, and a booking row **does not expand** — the columns are Datum · Vorgang
> (type chip, plus a muted „Storniert" chip on a reversed booking) · Gegenpartei · Betrag (± coloured)
> · Saldo nach Buchung (plus „Stornieren" for the Bankleitung on a booking not yet reversed,
> REQ-BANK-004), and the Begründung, the Notiz, the Notiz Bankmitarbeiter and, for bank staff, the
> Halter stand as sub-lines under the Gegenpartei. The request tables of `/bank/requests` and
> `/org-unit-bank` keep their expandable sub-rows. There are no collapsible `.bank-panel-head`
> panels (REQ-BANK-050).

**Acceptance**

- [x] No hardcoded user-visible strings in templates/JS/Java (review + lint pass).
- [x] All confirmation flows (close account, wipe reset, reversal) use KRT modals.
- [x] Each bank page visually matches its final-draft mockup (dashboard D1, detail K1,
  management W1 + G1/G2, admin A1 + A2) and reuses the design-system bank component
  classes instead of bespoke CSS. Since 2026-10-03 the binding reference for the dashboard, both
  account details, the queue, the Verwaltung, the holder detail and the grants page is the website
  overhaul hand-off (Bank L1–L5).
- [x] Both account-detail pages render from the shared fragment: head, four KPI tiles, tabs
  „Buchungen (n)" + „Konto-Info" / „Ziel & Sichtbarkeit", booking rows with their details as
  sub-lines (`BankAccountDetailPatternRenderTest`).

**Enforced by:** `:frontend:check` (htmlhint/eslint/stylelint/prettier) over the bank templates · `BankInPlaceFragmentMvcTest` (single Kontobewegung entry point in `accountBody`) · `BankAccountDetailPatternRenderTest`, `BankStaffPagesPatternRenderTest` · **Code:** `static/css/bank/bank.css`, `static/css/bank/bank-account-detail.css`, `static/css/pages/bank-*.css`, `templates/bank-*.html`, `templates/bank/fragments/bank-account-detail.html`, `static/js/bank/bank-account-detail.js`, `templates/bank/fragments/bank-movement-modal.html`, `templates/kernel/fragments/scu-hint.html`, `templates/admin/bank*.html`, `static/js/bank/bank.js` · **Issues:** #556, #997

### REQ-BANK-018 — API & persistence conventions

> **Linked Bank contract** — the published internal command/outcome contract keeps
> explicit actors, actual parties, immutable terms, operation/attempt identity and posting-versus-
> authorisation results typed and distinct. Pending HTTP acceptance is not booked success. Update
> internal DTO/OpenAPI mirrors and truthful conflict codes; the frozen Bank exchange is unchanged.

Bank endpoints live under `/api/v1/bank/**` (the org-unit-facing slice at
`/api/v1/bank/org-units/**`, REQ-BANK-021) and follow
`docs/specs/api-conventions.md` (DTO-only boundaries, MapStruct, `@Valid`, RFC 7807,
`PageResponse` with whitelisted sort fields, UTC storage, SpringDoc/`openapi.json`
upkeep) and `docs/specs/data-persistence.md` (Flyway-only schema, no N+1). Mutable rows
(`bank_account`, `bank_account_grant`, `bank_holder`) carry `@Version` and
echo it through DTOs and `data-version` DOM attributes; ledger and audit rows are
insert-only and deliberately version-less. The booking flow observes the AGENTS.md
concurrency rules (`…WithinTransaction` pattern, no bulk updates in loops).

The bank endpoints have no client outside the in-repo frontend: the Android app that read them over
the public API vhost is discontinued and the vhost is gone
([ADR-0268](../adr/0268-the-backend-is-internal-only-and-ingest-is-the-single-public-api-entry-point.md)),
and the frozen external contract set ended with it
([ADR-0269](../adr/0269-the-frozen-external-contract-ends-with-its-only-client.md)). The
direct-booking endpoints (`/deposits`, `/withdrawals`, `/transfers`, `/transfer-fee-rate`) keep
their rule ([ADR-0156](../adr/0156-the-app-carries-the-banks-direct-booking.md)). Which client a
bank mutation came through is recorded on the trail (REQ-BANK-012, REQ-AUDIT-005).

**Acceptance**

- [x] ArchUnit suite passes with the bank controllers/services registered in the
  relevant rule whitelists (`BankSecurityService` as accepted gate).
- [x] `openapi.json` regenerated in every phase PR that touches the API.

**Enforced by:** `OpenApiGeneratorTest`, `docs/specs/api-conventions.md` · **Code:** `controller/Bank*Controller`, `platform/api/PaginationUtil` · **Issues:** #556

### REQ-BANK-019 — Season independence

> **Linked aUEC exception (ADR-0357):** the explicit optional aUEC connection runs through the
> application-composition adapter `AuecBankComposition` and the public Bank API
> (`bank.api.BankLinkedPayments`, `BankLinkedEffectHandler`). This is the scoped exception to the
> automated-order exclusion below. Bank code still imports no order aggregate, repository or
> internal service; progress/completion never implicitly books money. The complete order flow is
> Bank-independent. Other mission/operation/profit integrations remain excluded. The order meaning
> lives only in [orders-auec-bank.md](orders-auec-bank.md).

The bank has **no coupling** to seasons, price lines, mission finance entries, operation
payouts or job-order profit flows. No bank code reads or writes those aggregates. **Only Bank staff
books.** A booking is posted either directly by a person with current Bank booking rights on that
account (a grant for the booking type, or Bank management), within the direct-booking ceiling, or
by Bank staff confirming a booking request; everyone else, a linked aUEC order action (ADR-0357)
included, only files a request. Bank staff carry the money out in game, which is why no flow books
on its own. Other integrations (e.g. auto-booking operation payouts) are explicitly out of scope and
would require a spec change.

**Acceptance**

- [x] Bank services/repositories have no dependency on mission/operation/order types
  (ArchUnit-checkable package rule).
- [ ] Explicit linked actions work without implicit progress-to-ledger flows or weakened Bank independence.
- [ ] A linked action of a member without Bank booking rights on the account ends as a pending
  request and posts nothing; confirming it needs Bank booking rights on that account.

**Enforced by:** `ArchitectureTest` (`bankClassesMustStaySeasonAndProfitIndependent`) · **Code:** every class of the bank domain (`ArchitectureTest.BANK_CLASSES` and a future `bank` module package, REQ-SEC-073) — the rule forbids any season/profit dependency · **Issues:** #556

### REQ-BANK-020 — Storage, performance & integrity

> **Linked Bank contract** — authorisations without posting change no ledger or
> custody balance and are excluded from monetary ledger reconciliation. Existing posting/overdraft/
> reversal integrity remains. Authorisation creates no Bank reservation or sum check of other orders'
> allocations. Integrity detection reports duplicated effects or mismatched outcomes without
> inventing an automatic financial repair.

PostgreSQL remains the **single datastore** for the bank (ADR-0009) — no additional
database, cache layer or event store is introduced. Balance reads are SQL aggregates
backed by a composite index on `bank_posting (account_id, created_at)`; the dashboard and
statement queries are grouped single-statement reads. A scheduled integrity job (pattern:
`identity/internal/UserSyncTask`) periodically verifies the ledger invariants (`TRANSFER` account legs and
holder legs each sum to zero; `HOLDER_TRANSFER` holder legs sum to zero with no account leg;
`REVERSAL` legs are the negated mirror on **both** ledgers; **no negative account
balances** — the holder dimension is intentionally allowed to be negative (REQ-BANK-006), so
it is **not** checked; an audit row exists for every audited transaction — every type except
`WIPE_RESET`, which is summarized by one event, not one per generated transaction) and reports
violations as `ERROR` log events with `correlationId`.

> **Amended by REQ-BANK-043:** a **split** `DEPOSIT` has several positive account legs summing to the
> gross against one holder leg of the gross. It is a `DEPOSIT`, so the zero-/`−fee`-sum invariants
> (which apply only to `TRANSFER`/`HOLDER_TRANSFER`) do not constrain it; it still carries exactly one
> audit row (`DEPOSIT_SPLIT_BOOKED`), so the audit-row-per-transaction sweep is unchanged.
>
> **Amended (ADR-0052 fee model; #998 Umbuchung fee):** the account- and holder-leg sums for
> `TRANSFER` and `HOLDER_TRANSFER` net to **`−transfer_fee`**, not zero — a fee-free row (`transfer_fee
> = 0`) still nets to zero, so the same `SUM(legs) + transfer_fee = 0` check holds. Since #998 a
> fee-bearing `HOLDER_TRANSFER` books a single `CARTEL` **account leg** of `−fee` (the fee borne by the
> KRT account, REQ-BANK-031), so the account-leg sweep now covers `HOLDER_TRANSFER` too; a fee-free
> Umbuchung books no account leg and never appears in that check. The metric/alert
> (`basetool_bank_ledger_integrity_violations`) is unchanged — the sweep simply accepts the new shape,
> so it never false-fires (REQ-OBS-011).

**Acceptance**

- [x] Dashboard and account-list reads stay statement-bounded (no per-account N+1): a
  seeded ≥ 100-account test pins the statement count independent of the account count
  (the N+1 property holds regardless of total posting volume).
- [x] The integrity job flags a synthetically corrupted ledger in tests, including a
  transaction missing its audit row (the summarized `WIPE_RESET` is excluded).

**Enforced by:** `BankLedgerIntegrityServiceTest` (synthetic corruption incl. missing audit row), `BankReadNoNPlusOneTest` (statement-count bound), `DatabaseIndexMigrationTest` (composite indexes) · **Code:** `bank/internal/BankLedgerIntegrityService`, `bank/internal/BankLedgerIntegrityTask`, `db/migration/V150`+`V153` indexes · **Issues:** #556

### REQ-BANK-021 — Org-unit officer/lead balance view

Officers and leads may see the **current balance — and nothing else** — of the bank
account of an org unit they oversee (epic #666 F1). "Oversee" is the existing oversight
scope (ADR-0020): an officer oversees their own Staffel, an SK lead the Spezialkommando(s)
they lead, an admin all org units (or the one pinned). The view is **balance-only**: no
transaction history, no holder distribution, no audit — those stay a bank-staff surface
(REQ-BANK-010). It is exposed **outside** the bank role space, under
`/api/v1/bank/org-units/balances` (authenticated; the scope decides the result), so an
officer/lead needs **no** bank role and reaching it never grants any other bank surface.
This is the sole, owner-approved relaxation of REQ-BANK-008's "members see nothing" rule,
and it is mediated entirely by a non-`Bank*` seam so `BankSecurityService` stays
org-unit-blind.

> **Amendment (REQ-ORG-032, active context):** the org-unit side follows the active org unit. With
> a pin, an org-unit or Bereich account is viewed only when the pinned unit owns it — by its
> overseers, its grantees and an admin alike — and the oversight scope is the pinned unit when the
> caller oversees it, otherwise nothing; a Bereich or OL pin is that unit alone. An admin's
> settings rights follow the pin like the view: pinned, an admin reads and changes the balance
> target, the view grants and the approval limits of the pinned unit's org-unit or Bereich account
> only (REQ-BANK-035, -036, -041, -066). A legacy Bereich account that names its area but no owning
> unit lies in the active context only without a pin. The KRT account, the cartel bank account and the
> Sonderkonten keep their organisation-wide audiences. The Kartellbank's staff side (`/bank`, `BankSecurityService`, the
> staff grants and the Bankleitung), the Bankleitung's approval-limit right and the bank reads of
> connected applications never read the pin.

> **Amendment (REQ-BANK-028):** the page lists **only active accounts** (a `CLOSED` account is
> filtered out), and a Bereich/OL overseer (or admin) additionally sees the cartel-wide **special
> accounts** (Sonderkonten) **view-only**.
>
> **Amendment (30-day trend):** each card additionally shows the same **30-day trend** the bank
> dashboard renders (REQ-BANK-016) — the sign-colored net delta and the server-computed inline SVG
> sparkline of the daily end-of-day balances. The figures are derived per account from one extra
> windowed posting-slice query (no per-account N+1) via the shared `BankTrendCalculator` /
> `BankSparkline` helpers, so both surfaces stay identical. This stays balance-/aggregate-only — it
> still exposes no transaction history, holders or audit.
>
> **Amendment (REQ-BANK-035/-037/-038):** the page is no longer balance-only. The visible set now also
> includes accounts the responsible holder has **granted** the caller (REQ-BANK-035) and the
> all-members cartel account (REQ-BANK-037), so the page is reachable by any KRT member (not just
> officers/leads). Clicking a visible card opens a **read-only account detail with the transaction
> history and a Halter-redacted Kontoauszug** (REQ-BANK-038) — booking actions stay out; the history
> and statement are no longer a bank-staff-only surface for these viewers, but player custody is
> redacted.
>
> **Amendment (design-system layout):** the page uses the design-system tab nav — **Konten** (the
> dense account list) and **Meine Anträge** (the requester's own requests) — with both panels and
> their counts living inside the `orgUnitBank` swap fragment, so a request create/cancel updates the
> list and the request tab-count in place (REQ-FE-005); the active tab is carried in a `#tab=` deeplink
> that is re-applied after each swap; `/org-unit-bank#tab=antraege` opens „Meine Anträge" and is
> the target of the dashboard widget „Meine Bankanträge". When the requester has requests and no other available
> section, the list opens directly under a counted section heading. A booking request is raised
> from a **single page-level CTA** whose modal carries an **account selector** filled only with the caller's requestable accounts
> (`canRequest`); the CTA + modal are shown only when at least one such account is visible, replacing
> the former per-card request button + "view only" label. Accounts render with a linked name, 30-day
> trend, balance, target progress and a single "Details" action — no per-account status chip and no
> per-card CTA.
>
> **Amendment (card/table view toggle):** the "Konten" list carries a **single per-user view toggle**
> ("Tabellenansicht", `bank.dashboard.view.tableToggle`) that switches it between a **card grid**
> (default) and the **dense table** (the former `.ou-list`), mirroring the dashboard's layout switch
> (REQ-BANK-016) **but without the by-Bereich grouping** — this surface has no grouping option. The
> choice is persisted per user in `localStorage` and replayed through the `layout` query parameter on
> a dedicated `orgUnitBankAccounts` sub-fragment swap (`#ou-acc-results`), so a toggle re-renders only
> the switchable account list in place (REQ-FE-005), never a reload. Like the dashboard, the layout
> also rides in the address bar (`history:true`), and the `orgUnitBank` refresh target now **preserves
> the query** so a request create/cancel swap re-renders the list in the caller's chosen layout
> server-side (no client re-application needed). The toggle + the account-name filter (REQ-BANK-046)
> live outside `#ou-acc-results` but inside the `orgUnitBank` fragment, so the checkbox keeps its
> state across a layout swap and resets the filter on a request swap. Its `data-ou-view-*` attributes
> are distinct from the dashboard's `data-bank-view-*` module so the two never cross-fire.
>
> **Page head, tabs and cards:** the page uses the shared page head (eyebrow „Organisation", the
> title of the unit naming below, the CTA „Antrag stellen"). The tabs read „Konten (n) · Meine
> Anträge (n) · Anträge an unsere Konten (n)" (`bank.tab.foreignRequests` for the third). In the card view each account is a card: the name as the
> link plus a chevron, the account number · unit, the balance, the sparkline, the 30-day delta „· 30
> Tage" and the target as a bar „63 % von 5.000.000" (or „— kein Ziel"); the card view has no separate
> „Details" button, the table view keeps „Details & Verlauf" / „Details & Verwaltung". Below
> the account list the Konten tab shows **„Laufende Anträge"** — the caller's own and the
> to-be-approved pending requests with their approval path (REQ-BANK-041).
>
> **Amendment (unit naming):** the page is named after the unit, not the code term „Org-Einheit",
> because its menu link opens a tab bar that also carries „Leitung" (REQ-UI-026). The drawer link
> in the „Staffel" group reads **„Meine Einheit"** (`nav.bank.myOrgUnit`, EN „My unit"), this
> page's tab **„Bank"** (`nav.tab.unitBank`) and its title **„Bank meiner Einheit"**
> (`bank.orgUnit.title`, EN „My unit's bank"). The entry key `orgunitbank.overview` and the URL
> `/org-unit-bank` stay, so favourites, start pages and phone-tab slots keep working.

**Acceptance**

- [x] An officer/lead sees only the balance of org units in their oversight scope; a plain
  member receives an empty list (no leak of account existence). (`OrgUnitBankAccessServiceTest`)
- [x] The response carries no history/holders/audit — balance + account identity + the 30-day
  delta/sparkline aggregates only.
- [x] Each card shows the 30-day delta + sparkline trend, derived from the windowed posting slices
  with no per-account N+1 (`OrgUnitBankAccessServiceTest`, frontend `OrgUnitBankPageControllerMvcTest`).
- [x] `OrgUnitBankAccessService` is the scope adapter for this surface. The linked aUEC Order
  integration uses its own adapter under ADR-0357 (`ArchitectureTest.orgUnitAwareBankSeamsAreContainedToAdapters`).
  `BankSecurityService` never depends on an org-unit scope service (`bankClassesMustNotConsultOrgUnitScope`).
- [x] A slim standalone page lists the overseen balances, gated to officers/leads, not
  `BANK_EMPLOYEE` (frontend `OrgUnitBankPageControllerMvcTest`).
- [x] A client-side account-name live filter sits above the Konten list and hides non-matching
  card/table items as the user types (REQ-BANK-046).
- [x] The Konten list defaults to a card grid and offers a single per-user "Tabellenansicht" toggle
  (no by-Bereich grouping) that swaps the `orgUnitBankAccounts` sub-fragment in place, persisted in
  `localStorage` and re-applied after an `orgUnitBank` swap (frontend `OrgUnitBankPageControllerMvcTest`).

**Enforced by:** `OrgUnitBankAccessServiceTest`, `OrgUnitBankControllerTest`, `ArchitectureTest`, frontend `OrgUnitBankPageControllerMvcTest`, frontend `BankPageControllerTest` (sparkline scaling) · **Code:** `bank/internal/OrgUnitBankAccessService`, `bank/internal/BankTrendCalculator`, `bank/web/OrgUnitBankController`, `bank/internal/OrgUnitBankBalanceDto`, `bank/internal/BankAccountRepository#findByOrgUnitId`, `bank/internal/BankPostingRepository#postingSlicesSince`, frontend `bank/web/OrgUnitBankPageController`, frontend `bank/web/BankSparkline`, `templates/bank/org-unit-bank.html`, `templates/bank/fragments/org-unit-bank-views.html`, `static/js/bank/bank.js` (org-unit view-toggle module), `static/css/bank/bank.css` · **Issues:** #666, #668, #669

### REQ-BANK-022 — Confirm-before-post booking requests: create & cancel

> **Linked Bank contract** — extend the ordinary flow for linked
> DEPOSIT, WITHDRAWAL, TRANSFER, HOLDER_TRANSFER and authorisation without account/custody movement.
> Keep immutable submitted economics and traceable operation/attempt identity. Naming an order
> grants no Bank authority. REQ-BANK-031 owns holder-transfer submission; account actions retain
> the one explicit-actor policy, limits, exemptions and four-eyes (ADR-0352/0353).
>
> Authorisation-only provision requires the eligibility, account permissions, limits and approvals
> of its corresponding debit. Final Bank confirmation or permitted direct action must check the
> individual active funding account covers the amount. Pending account-owner approval alone is
> insufficient. Do not fabricate a withdrawal, fee, custody movement or reservation. Do not sum other
> orders' allocations. The booking-only baseline below continues to apply to actual-posting requests.

**Target acceptance**

- [ ] New internal meanings use the existing Bank flow without another approval workflow.
- [ ] Final no-ledger authorisation applies debit-equivalent authority and single-account coverage without any monetary posting.

> **Amended by REQ-BANK-039/-040/-041:** request eligibility is now **view-based** (anyone who may
> view a request-capable account may request, not just own-level oversight), the movement kinds now
> include **`TRANSFER`** (REQ-BANK-040), and an over-limit request is flagged for the responsible
> holder's approval (REQ-BANK-041). The create/cancel off-ledger mechanics below are unchanged.

Officers/leads may raise **deposit/withdrawal requests** against their overseen org unit's
account (epic #666 F2). A request is recorded **`PENDING`** and **off-ledger** (ADR-0021):
it is audited on creation (`BOOKING_REQUEST_CREATED`) and visible, but moves **no money** —
the balance does not change until a bank employee confirms it (REQ-BANK-023). The requester
chooses **no holder** (that is recorded at confirmation). A requester sees the status of
their **own** requests only (per-user isolation) and may **cancel** an own request while it
is still `PENDING` (`BOOKING_REQUEST_CANCELLED`) or **correct** it while it is still pending
*and* unapproved (REQ-BANK-056). „Meine Anträge" is a personal view: it lists every own request
whatever org unit is selected (REQ-ORG-032), and each row names its account and the account's unit. The requester endpoints live under
`/api/v1/bank/org-units/requests/**`, scope-checked by the same seam (create requires the
caller to oversee the org unit; cancel requires owning the request). A request cannot be
raised against a `CLOSED` account. `GET /api/v1/bank/org-units/requests/page` reads the same
own requests as one page, filtered by lifecycle state (`status`, repeatable; every state when
omitted), newest first, with the total over all pages — a read-only call that is not audited. The
dashboard widget „Meine Bankanträge" (REQ-UI-034) uses it. A patch change with the currency
wipe also cancels a pending request submitted before its live time, with the patch change as
the reason; the request then reads `CANCELLED`, and every view of it names the patch change by its
current label beneath the status („Patchwechsel 4.4"), while a request its requester withdrew
shows the status alone
([REQ-PATCH-042](patch-change.md#req-patch-042--pending-bank-requests-from-before-the-live-time-are-cancelled)).

**Acceptance**

- [x] The own-requests page filters by state, reads strictly the caller's own requests, removes the
  staff note and reports the total (`BankBookingRequestServiceTest`,
  `OrgUnitBankAccessServiceTest`, `OrgUnitBankControllerTest`).
- [x] Create stamps `PENDING`, the requester + requester-handle snapshot, audits
  `BOOKING_REQUEST_CREATED`, and books nothing (`BankBookingRequestServiceTest`).
- [x] Create outside the caller's oversight scope is denied **before** the account is
  resolved (no existence leak); a closed account is rejected `BANK_ACCOUNT_CLOSED`
  (`OrgUnitBankAccessServiceTest`, `BankBookingRequestServiceTest`).
- [x] Cancel is restricted to the requester's own `PENDING` request (foreign id → 404,
  already-decided → 409 `BANK_REQUEST_NOT_PENDING`), with optimistic-lock echo.
- [x] Request form (no holder field) + own-status list with a cancel action on the slim page,
  AJAX no-reload (frontend `OrgUnitBankPageControllerMvcTest`).
- [x] A request a currency wipe cancelled names its patch change beneath the status in the own
  list, the foreign list, the staff queue, the request page and the dashboard widget, read once
  per page (`BankBookingRequestServiceTest`, `BankRequestPatchLabelsTest`, frontend
  `BankRequestCancelledByPatchRenderTest`, `DashboardTradeWidgetsMvcTest`).

**Enforced by:** `BankBookingRequestServiceTest`, `OrgUnitBankAccessServiceTest`, `OrgUnitBankControllerTest`, frontend `OrgUnitBankPageControllerMvcTest` · **Code:** `bank/internal/OrgUnitBankAccessService`, `bank/internal/BankBookingRequestService`, `bank/internal/BankBookingRequest`, `db/migration/V159`, frontend `bank/web/OrgUnitBankProxyController`, `templates/bank/org-unit-bank.html`, `static/js/bank/bank.js` · **Issues:** #666, #670, #672

### REQ-BANK-023 — Booking-request confirmation/rejection by bank staff

> **Linked Bank contract** — Bank completes the linked decision and its required handler in the
> same transaction. A successful authorisation stores its own outcome. Account-owner approval
> remains pending until final Bank confirmation with ADR-0353's attestation.
>
> The owning order command checks current valid responsibility, active attempt, frozen terms and
> permitted lifecycle effect. Refusal, including invalid responsibility or audit failure, rolls back
> the Bank decision/posting. Direct authorised outcomes use the same contract; a direct-to-pending
> result stays pending. Real game payments remain facts that a database rollback cannot undo.
>
> Linked game transfers require the known actual-payment fact. One request has no partial execution
> or confirmation. A smaller actual payment needs a coherent corrected/replacement attempt for that
> payment, not a partial larger confirmation or an automatic request for the rest. Superseded
> attempts cannot later book.

**Target acceptance**

- [ ] Linked posting/authorisation, order effects and audit commit once together or remain monetarily unchanged.
- [ ] No request, account-owner approval or pending accepted result alone credits the order.
- [ ] A smaller actual payment cannot confirm a larger request.

> **Amended by REQ-BANK-040/-041:** confirmation also books a **`TRANSFER`** (recording source +
> destination holders, via `bookTransfer`), and an **over-limit** request additionally requires the
> bank employee's mandatory "approval obtained" checkbox (`BANK_OWNER_APPROVAL_REQUIRED`, 409) before
> it can be confirmed, audited as `BOOKING_REQUEST_OWNER_APPROVAL_CONFIRMED`.
>
> **Amended (2026-07-05, #995):** the staff queue is a **single table with parallel status filters**
> — Ausstehend / Bestätigt / Abgelehnt / Zurückgezogen toggled independently rather than the former
> mutually-exclusive tabs, defaulting to **only Ausstehend**. The `status` query parameter is now
> multi-valued (comma-separated / repeatable; an absent parameter defaults to `PENDING`, a blank one
> is the deliberate "all filters off" selection → empty table with a distinct hint), and the backend
> pages over `findByStatusIn` / `findByStatusInAndAccountIdIn`. The selection is persisted **per user**
> in `localStorage` (the Lager pattern) and replayed on load, and each request row carries an
> **expandable Begründung + Notiz sub-row** reusing the account-detail chevron pattern
> (REQ-BANK-017/-045).
>
> **Amended (2026-07-05, #997) — direct-booking "Kontobewegung" CTA:** the queue header gains a
> page-level **"Kontobewegung"** button (shown when at least one active account exists) that opens the
> **shared unified movement modal** (REQ-BANK-017). Because this surface is not account-scoped, the
> modal adds a **source-account selector**; bank staff **book directly** against the chosen account
> (a deposit/withdrawal/transfer, not a request) through the unchanged `/api/proxy/bank/{deposits,
> withdrawals,transfers}` endpoints — so this adds **no new endpoint, audit event or metric** (the
> booking is audited exactly once by the existing ledger flow). The controller assembles the modal's
> data (active accounts, holders, counterparty users, fee rate) only on the **full-page** render, not
> on the `requestQueue` fragment swap; a successful booking re-renders the queue in place (unchanged,
> since a direct booking is not a request).
>
> **Amended (2026-07-05) — status filters as checkboxes:** the parallel status filters render as **independent checkboxes** (Ausstehend / Bestätigt / Abgelehnt / Zurückgezogen) instead of filled orange toggle chips, so an active filter no longer shouts. The behaviour is unchanged — each is independent, the selection persists per user in `localStorage` and replays through the multi-valued `status` query parameter (`NONE` sentinel = all off), defaulting to only Ausstehend — only the control and its styling change (`bank.js` reads each checkbox's `checked` state on `change`, not a button's `aria-pressed`).
>
> **One status segment, superseding the two filter amendments above:** the status filter is one
> segmented control **„Ausstehend n · Bestätigt n · Abgelehnt n · Alle"** (single choice, default
> Ausstehend; there is no `NONE` sentinel and no „Kein Status-Filter aktiv" empty state). `status`
> names one segment — `PENDING`, `CONFIRMED`,
> `REJECTED` or `ALL`; `ALL` lists all four states, so withdrawn requests („Zurückgezogen") appear only
> there. A multi-valued value is mapped: one of the three counted states selects its segment, any
> other combination of known states (a lone `CANCELLED` included) selects `ALL`, and a blank, unknown
> or `NONE` value opens `PENDING`. The choice is persisted per user under the key
> (`bank_request_status_filter_<uid>`); a stored checkbox list migrates by the same mapping
> (`bank-requests.js`). The Ausstehend count comes from the pending page itself, the other two from one
> single-entry read each unless their segment is shown. The toolbar's right side counts **„n warten
> auf dich"**: the pending requests that need no owner approval or already carry it, i.e. the ones a
> bank employee can decide now (`BankRequestQueuePageController#awaitsTheBank`, counted within the
> queue's 200-row page). A row shows the type chip, „Einzahler → Konto" / „Konto → Empfänger" /
> „Konto → Zielkonto", the account number and the quoted **Begründung** as its sub-line, the requester
> with the time, the amount, the status chip, and in the decision column: for a request that can be
> decided, a `.btn-success.btn-xs` **„Bestätigen"** and a ghost **„Ablehnen"** (the row carries an
> accent edge); for one still waiting on an owner approval, **„wartet auf <Kontoverantwortliche |
> Bankleitung | Organisationsleitung>"** plus a „→ <approver>" warning chip at the amount and a ⋯ menu
> with **„Bestätigen, Freigabe liegt vor …"** (the confirm dialog with the mandatory approval
> checkbox of REQ-BANK-041) and „Ablehnen"; for a decided one, the decider. Only Notiz and Notiz
> Bankmitarbeiter remain in the expandable sub-row. The page-level direct-booking button reads
> „Kontobewegung erfassen" (outline).
>
> **The confirm action follows the caller's capability:** every row of
> `GET /api/v1/bank/requests` carries **`callerMayConfirm`** (`BankBookingRequestDto`, `null` on every
> other read of that DTO): `true` exactly when the request is `PENDING` and the caller passes the same
> capability check the confirm endpoint enforces — `BankStaffRights#canBook`, i.e. management,
> or a grant on the request's account with `can_deposit` / `can_withdraw` / `can_transfer` matching
> its type. The queue evaluates it on the caller's `BankStaffRights`, read once with the actor,
> not per row, so the read stays statement-bounded (REQ-DATA-003). The over-limit
> attestation stays a confirm-time input and is not part of the flag. The page offers „Bestätigen"
> (and the attested „Bestätigen, Freigabe liegt vor …") **only where `callerMayConfirm` is true**; a
> ready row the caller may not confirm says **„wartet auf berechtigte Bankmitarbeiter"** and keeps
> only „Ablehnen" in its ⋯ menu (rejection still needs visibility alone), loses the accent edge, and
> does not count toward „n warten auf dich" (`BankRequestQueuePageController#awaitsTheCaller`). The
> confirm endpoint itself answers 403 when the capability is missing.
>
> **A transfer names its destination account:** the title of a transfer row
> reads „Konto → Zielkonto" with the **display names** of both accounts, and its sub-line carries
> both account numbers, „KB-0003 → KB-0018", ahead of the Begründung. `BankBookingRequestDto` carries
> `targetAccountName` beside `targetAccountNo` for it, `null` wherever a request has no destination
> account.

A **bank employee** confirms or rejects a `PENDING` request under
`/api/v1/bank/requests/**` (`BANK_EMPLOYEE` URL+method gate). **Confirmation** records the
**holder** (deposit → who received the money; withdrawal → who paid it out) and books a real
ledger transaction by reusing `BankLedgerService` — so the account lock, holder-activity
guard and the **overdraft check are re-evaluated at confirmation time** (not at request
time), exactly like a direct booking (REQ-BANK-006). It requires the per-account capability
matching the type (`can_deposit` for a deposit, `can_withdraw` for a withdrawal); the request
then flips to `CONFIRMED`, links the resulting transaction, and writes both the
`DEPOSIT_BOOKED`/`WITHDRAWAL_BOOKED` ledger audit and a `BOOKING_REQUEST_CONFIRMED` event.
**Rejection** requires visibility of the account, records a reason, flips to `REJECTED` and
moves no money. A non-`PENDING` request is rejected `BANK_REQUEST_NOT_PENDING`; the request
row is pessimistically locked and `@Version`-guarded so two decisions cannot double-book.

**Acceptance**

- [x] Confirm books exactly one transaction with the recorded holder, re-checks overdraft at
  confirmation, requires the matching capability (else 403), and double-confirm/stale-version
  → 409 (`BankBookingRequestServiceTest`, reusing `BankLedgerServiceTest` ledger guarantees).
- [x] Reject flips to `REJECTED` with a reason and books nothing; needs account visibility.
- [x] Staff confirmation queue + confirm modal (holder selector) + reject modal, AJAX no-reload
  (frontend `BankRequestQueuePageControllerMvcTest`).
- [x] The queue's account column leads with the account's display name (`accountName`) for
  readability, with the account number shown small underneath; the org-unit shorthand is dropped
  from this column (frontend `BankRequestQueuePageControllerMvcTest`).
- [x] The queue's requester column names the requester alone: the shorthand of the org unit that
  owns the account never stands beside the name, because it says nothing about the requester's own
  unit (frontend `BankRequestsPatternRenderTest`).
- [x] The queue is one table under the status segment „Ausstehend · Bestätigt · Abgelehnt · Alle"
  (default Ausstehend, counts on the first three, legacy `status` lists mapped onto a segment), the
  choice saved per user; the Begründung stands in the row, Notiz + Notiz Bankmitarbeiter expand
  (frontend `BankRequestQueuePageControllerMvcTest`, `BankRequestQueueSegmentTest`,
  `BankRequestsPatternRenderTest`, `BankRequestControllerTest`, `BankBookingRequestServiceTest`).
- [x] „n warten auf dich" counts the pending requests without an open owner approval; such a row
  offers „Bestätigen" / „Ablehnen", a row waiting on an approval names the approver and keeps the
  attested confirm in its ⋯ menu.
- [x] Each queue row carries `callerMayConfirm`, decided by the confirm endpoint's own capability
  check with one grant read per page; the confirm actions render only where it is true, and such a
  row neither counts as waiting for the caller nor carries the accent edge (`BankSecurityServiceTest`,
  `BankBookingRequestServiceTest`, `BankRequestControllerTest`, `BankReadNoNPlusOneTest`,
  `BankRequestsPatternRenderTest`, `BankRequestQueueSegmentTest`).
- [x] The queue header carries a page-level **Kontobewegung** CTA (when an active account exists) that
  opens the shared unified movement modal with a source-account selector and books directly via the
  existing endpoints — no new endpoint/audit/metric (frontend
  `BankRequestQueuePageControllerMvcTest`).
- [x] A transfer row names its destination account by display name in the title and by number in
  the sub-line beside the source account's number (`BankBookingRequestDtosTest`, frontend
  `BankRequestsPatternRenderTest`).

**Enforced by:** `BankBookingRequestServiceTest`, `BankRequestControllerTest`, frontend `BankRequestQueuePageControllerMvcTest` · **Code:** `bank/internal/BankBookingRequestService`, `bank/web/BankRequestController`, frontend `bank/web/BankRequestQueuePageController`, `bank/web/BankProxyController`, `templates/bank/bank-requests.html`, `templates/bank/fragments/bank-movement-modal.html` · **Issues:** #666, #671, #672, #997

### REQ-BANK-024 — Off-ledger requests: audit & ledger-integrity isolation

> **Linked Bank contract** — the unconditional confirmed-transaction
> requirement below is narrowed to actual-posting requests. Their confirmed outcome retains holder
> and linked transaction. A successful authorisation-only request instead retains an auditable
> authorisation outcome, funding account, actual custodian and amount, without a transaction/posting.
> Its contract distinguishes authorised funds from booked money; placeholder transactions or IDs
> are forbidden. Pending/rejected/cancelled attempts have no ledger effect. All request and
> authorisation mutations remain versioned and audited.

**Target acceptance**

- [ ] Persistence/outcome constraints distinguish confirmed posting and no-ledger authorisation without weakening ledger integrity.

The `bank_booking_request` table is **mutable** (`@Version`) and **off the append-only
ledger** (ADR-0021): a `PENDING`/`REJECTED`/`CANCELLED` request never has a posting, and a
`CONFIRMED` request has exactly one linked transaction whose postings reconcile normally
(V159 `chk_bank_booking_request_confirmed_refs`). The four lifecycle
`BOOKING_REQUEST_{CREATED,CONFIRMED,REJECTED,CANCELLED}` audit events join the existing admin-only
audit log (REQ-BANK-012) — requests are auditable from creation, before any money moves; the
over-limit `BOOKING_REQUEST_OWNER_APPROVAL_*` events (REQ-BANK-041) join the same log + filter. The ledger-integrity invariants (REQ-BANK-020) are **unaffected**:
off-ledger requests contribute no postings and are intentionally excluded from the integrity
sweep.

**Acceptance**

- [x] V159 enforces that only a `CONFIRMED` request carries a holder + resulting transaction.
- [x] The lifecycle `BOOKING_REQUEST_*` events are append-only audit rows (no DB CHECK on
  `event_type`, enum is source of truth).
- [x] Admin audit log surfaces + filters these event types (still admin-only): the Bank entry of
  `AdminAuditLogPageController.EVENT_TYPES_BY_DOMAIN` + `admin.bank.audit.event.BOOKING_REQUEST_*`
  i18n labels.

**Enforced by:** `db/migration/V159`, `BankBookingRequestServiceTest` (audit on each transition) · **Code:** `bank/internal/BankBookingRequest`, `bank/internal/BankAuditEventType` · **Issues:** #666, #673

### REQ-BANK-025 — Close-account guard & org-unit-feature role matrix

> **Linked Bank contract** — the existing pending-account guard also covers an
> authorisation-only request against that funding account. An internal order entry point grants no
> additional account view, holder access or staff capability.

An account with an open (`PENDING`) booking request **cannot be closed** — it is rejected
`BANK_ACCOUNT_HAS_PENDING_REQUESTS`, alongside the existing zero-balance rule (REQ-BANK-002):
the requests must be confirmed, rejected or cancelled first. The org-unit features extend the
visibility matrix (REQ-BANK-010) with exactly one capability for officers/leads — balance-only
view + own-request status — and nothing else; bank staff/management/admin gain the
confirm/reject/queue surface; the audit log stays admin-only.

**Acceptance**

- [x] Close with an open `PENDING` request → 409 `BANK_ACCOUNT_HAS_PENDING_REQUESTS`
  (`BankAccountServiceTest`).
- [x] Role matrix verified end to end (`BankOrgUnitRequestsE2eTest`): an officer reaches the slim
  page and raises a request, a plain member is locked out, a granted bank employee confirms it from
  the staff queue moving the balance, the officer cancels and the employee rejects; the officer
  cannot reach the `BANK_EMPLOYEE`-only queue and a pure bank employee cannot reach the
  officer/lead page. The per-action capability + audit admin-only invariants are additionally
  pinned by the backend tests.

**Enforced by:** `BankAccountServiceTest`, `BankBookingRequestServiceTest`, frontend `OrgUnitBankPageControllerMvcTest` / `BankRequestQueuePageControllerMvcTest`, e2e `BankOrgUnitRequestsE2eTest` · **Code:** `bank/internal/BankAccountService#closeAccount`, `exception/BankConflictException` · **Issues:** #666, #673

### REQ-BANK-026 — Notifications on booking-request lifecycle

> **Linked aUEC causes:** linked/no-ledger causes follow REQ-BANK-057/-059 in
> [bank-notifications.md](bank-notifications.md) (`BANK_FUNDS_AUTHORISED`, V401). Approval tasks,
> allowed attestation, current recipients, muting and priority stay. Notices publish after a
> successful commit and group the same logical cause across Bank/order roles. Rollback emits no
> success; no private note enters an order notice.

> **Corrections and holder changes:** a requester's correction (REQ-BANK-056) replaces the open notices
> with `BANK_BOOKING_REQUEST_UPDATED` for the same recipients, so the decision events clear both
> `…_CREATED` and `…_UPDATED` (`BankBookingRequestEvent.OPEN_REQUEST_NOTICES`). A change of the
> account's responsible holders moves each open request's notice from the former to the new holders
> (REQ-BANK-034, REQ-NOTIF-023).
>
> **Amended (responsible-holder notifications, REQ-BANK-034, owner request):** the account's
> **responsible holder** (Kontoverantwortliche) is now also notified when a request on their account
> is **created or decided**. A new **`ACCOUNT_RESPONSIBLE`** selector resolves the responsible
> holder(s) from the account carried by the event (`contextAccountId()`), with the org-unit-aware
> derivation kept outside every `Bank*` class, in `OrgUnitBankResponsibilityService`
> (`resolveResponsibleHolderUserIds`, REQ-BANK-008) so the bank stays org-unit-blind. On **create**
> the holder joins the existing `BANK_BOOKING_REQUEST_CREATED` rule (its text is account-centric); on
> **confirm/reject** two new seeded rules (V194) produce the account-centric
> `BANK_BOOKING_REQUEST_RESPONSIBLE_CONFIRMED` / `…_REJECTED` notification types (the requester keeps
> the existing requester-directed text). The confirm/reject events now carry the account id so the
> selector can resolve. `exclude_actor` still drops the creating/deciding actor, so a holder who is
> the requester or the decider is not notified about their own action.

The booking-request lifecycle is notified in-app (epic #666; owner-requested addition), reusing
the data-driven notification engine (REQ-NOTIF-007, ADR-0015) rather than hardcoding recipients:

- **On creation**, the **bank management** and the **employees granted on the target account** are
  notified. A `BANK_BOOKING_REQUEST_CREATED` event drives a seeded default rule (V160) with a
  `ROLE` selector (`BANK_MANAGEMENT`) and a new **`ACCOUNT_GRANT`** selector that resolves the
  grantees of the account carried by the event who hold `Bank Employee` or a role above it; the
  inert grant of a member who lost the role notifies nobody (REQ-BANK-009, REQ-NOTIF-007).
- **On confirmation/rejection**, the **requesting officer/lead** is notified of the outcome (the
  rejection reason is rendered in the text). `BANK_BOOKING_REQUEST_CONFIRMED` /
  `BANK_BOOKING_REQUEST_REJECTED` events drive seeded rules (V161) with a new **`EVENT_RECIPIENT`**
  selector that resolves the directed recipient (the requester) carried by the event.

Both `ACCOUNT_GRANT` and `EVENT_RECIPIENT` read their context off the event and populate no selector
columns (ADR-0022, REQ-NOTIF-011). The deciding/requesting actor is excluded; every rule is
admin-editable at runtime.

- **On decision or withdrawal, the staff's "new booking request" items are cleared.** Once a request
  is **confirmed**, **rejected** (both by a bank employee) or **cancelled** (the requester withdraws
  their own still-pending request), the `BANK_BOOKING_REQUEST_CREATED` notifications shown to the bank
  management + the account's grant holders are stale and are **removed** from their inboxes via the
  generic notification-supersede mechanism (REQ-NOTIF-018): the three lifecycle-terminating events
  each `resolvesNotificationTypes() = {BANK_BOOKING_REQUEST_CREATED}`. Cancellation additionally fires
  the notify-nobody `BANK_BOOKING_REQUEST_CANCELLED` event whose sole purpose is that removal. The
  affected staff's badge/bell refresh live.

**Acceptance**

- [x] Creating a request fires `BANK_BOOKING_REQUEST_CREATED` after commit; the seeded rule
  resolves bank management + the account's grant holders who hold `Bank Employee` or a role
  above it, excluding the requester (`RuleEvaluationServiceTest`, `BankBookingRequestServiceTest`,
  `RecipientDirectoriesTest`, `ApprovalNeededNoticeIntegrationTest`).
- [x] Confirming/rejecting a request fires `BANK_BOOKING_REQUEST_CONFIRMED` /
  `BANK_BOOKING_REQUEST_REJECTED` after commit; the seeded rules notify the requester via the
  `EVENT_RECIPIENT` selector, excluding the deciding employee
  (`RuleEvaluationServiceTest`, `BankBookingRequestServiceTest`).
- [x] Confirming / rejecting / cancelling a request (after commit) removes the
  `BANK_BOOKING_REQUEST_CREATED` notifications for that request from the staff's inboxes
  (REQ-NOTIF-018; `BankBookingRequestServiceTest`, `NotificationCreationServiceTest`).
- [x] The `ACCOUNT_GRANT` / `EVENT_RECIPIENT` selectors read their context from the event and need
  no schema change to the selector table.
- [x] The notifications render in the bell/inbox via `notifications.type.BANK_BOOKING_REQUEST_*`
  (i18n keys in all three bundles, named placeholders `{accountNo}`/`{amount}`/`{requester}`/`{reason}`).

**Enforced by:** `RuleEvaluationServiceTest`, `BankBookingRequestServiceTest`,
`NotificationCreationServiceTest` · **Code:**
`bank/api/events/BankBookingRequest{Created,Confirmed,Rejected,Cancelled}Event`,
`notification/internal/RecipientResolutionService#resolveAccountGrantHolders`,
`bank/internal/OrgUnitBankResponsibilityService#resolveResponsibleHolderUserIds`,
`notification/api/SelectorKind#{ACCOUNT_GRANT,EVENT_RECIPIENT,ACCOUNT_RESPONSIBLE}`, `db/migration/V160`,
`db/migration/V161`, `db/migration/V194`;
lifecycle-close removal in REQ-NOTIF-018 · **Issues:** #666, #673, #1252

### REQ-BANK-027 — Bereich/OL bank access via the OrgUnitBankAccessService seam (cascading view, view-based requests)

> **Amended by REQ-BANK-039:** booking-request eligibility is no longer own-level only — **any caller
> who may view a request-capable account (`ORG_UNIT` / `AREA` / `CARTEL`) may now raise a request
> against it**, so a Bereichsleitung/OL may also request on a subordinate account they can view. The
> cascading view below is unchanged; the "own-level only" request rule, its subordinate-rejection
> acceptance criterion and the `currentOwnLevelOversightScope()` implementation note are superseded
> (the gate is now `canView`, and `canRequest` now means "a request-capable account the caller may
> view"). Bank-staff confirmation still gatekeeps every booking.

The org hierarchy (REQ-ORG-014) extends the epic-#666 officer/lead bank function (REQ-BANK-021/022) up
the new levels, **without** weakening the bank's org-unit-blindness (REQ-BANK-008, ADR-0011): all new
logic stays in the single non-`Bank*` seam `OrgUnitBankAccessService` (ADR-0020/0028); the ledger,
`BankSecurityService` and the grant model are untouched, and both ArchUnit pins
(`bankClassesMustNotConsultOrgUnitScope`, `orgUnitAwareBankSeamsAreContainedToAdapters`) stay green.

- **Account identity:** `AREA` accounts are linked to a Bereich and `CARTEL` to the OL (replacing /
  constraining the free-form `areaName`, REQ-BANK-001).
- **View cascades down:** `listOverseenBalances()` returns the caller's own-level account **and** all
  subordinate accounts in their oversight scope (Bereichsleitung → its `AREA` account + every child
  Staffel/SK `ORG_UNIT` account; OL → `CARTEL` + every `AREA` + every `ORG_UNIT`). Strict silo holds —
  no foreign-Bereich account is listed.
- **Requests follow view eligibility (amended by REQ-BANK-039):** `createBookingRequest()` is permitted
  on **any request-capable account the caller may view** (`ORG_UNIT` / `AREA` / `CARTEL`) — so a
  Bereichsleitung/OL may request on subordinate accounts they oversee as well as their own-level one
  (the prior own-level-only rule is superseded). The confirm-before-post flow, overdraft/holder checks
  and `ACCOUNT_GRANT` notifications are unchanged; bank staff still confirm.
- The officer flow from REQ-BANK-021/022 is preserved exactly (no regression).
- **Special accounts & active-only (REQ-BANK-028):** a Bereich/OL overseer additionally sees the
  cartel-wide `SPECIAL` accounts (Sonderkonten) **view-only**, and the page lists only `ACTIVE`
  accounts.

**Acceptance**

- [x] A Bereichsleitung sees its `AREA` balance + all child `ORG_UNIT` balances; the OL sees `CARTEL` +
  all `AREA` + all `ORG_UNIT`; no foreign-Bereich balance leaks.
- [x] A Bereichsleitung can file a request on its `AREA` account and the OL on `CARTEL`; since
  REQ-BANK-039 a request on a **viewable subordinate** account is also permitted (no longer rejected).
- [x] `bankClassesMustNotConsultOrgUnitScope` and `orgUnitAwareBankSeamsAreContainedToAdapters` stay green;
  the existing officer flow and ledger tests are unchanged.

**Implementation notes.** The linkage reuses the existing `bank_account.org_unit_id` FK — since
Bereich/OL are first-class `org_unit` rows (REQ-ORG-014), an `AREA` account points it at the Bereich and
`CARTEL` at the OL, so the existing `uq_bank_account_org_unit` partial unique index enforces one account
per org unit for free (one `AREA` per Bereich, one `CARTEL` per OL). `V168` only **relaxes the
`chk_bank_account_owner_ref` CHECK** (no column, no backfill — the legacy `areaName` form stays valid
during the soak; `BankAccountService` validates `kind = BEREICH`/`ORGANISATIONSLEITUNG` on creation). The
seam uses the cascading `RequestScopeResolver.currentOversightScope()` for the F1 view; since REQ-BANK-039
the F2 request gate is `canView(account)` (request-capable types only), and the balance DTO's
`canRequest` flag now marks any request-capable account the caller may view. The bank-management create
form sources its picker from `GET /api/v1/org-units/active-all-kinds` (all four kinds) and filters the
options by the selected account type.

**Enforced by:** `OrgUnitBankAccessServiceTest` (cascading view incl. AREA + child accounts and the
foreign-Bereich exclusion, view-based request eligibility per REQ-BANK-039),
`ScopeKernelTest` (`CurrentOversightScopeTests` cascade, `CurrentOwnLevelOversightScopeTests`,
`CanAccessBlueprintOverviewTests` Bereich/OL), `BankAccountServiceTest` (AREA→Bereich / CARTEL→OL
creation + cardinality), `V168BankAreaCartelLinkageMigrationTest` (CHECK relax + one-account-per-org-unit),
`ArchitectureTest` (both bank pins) · **Code:** `bank/internal/OrgUnitBankAccessService`,
`scope/api/RequestScopeResolver#currentOversightScope` (the own-level scope was removed 2026-10-10, unused since REQ-BANK-039),
`bank/internal/BankAccountService`, `db/migration/V168`, `orgunit/web/OrgUnitController#listActiveOrgUnitsAllKinds`,
`templates/bank/bank-manage.html` + `static/js/bank/bank.js`, `templates/bank/org-unit-bank.html` ·
**ADR:** [ADR-0028](../adr/0028-bank-bereich-ol-access-seam.md) · **Issues:** #692, #699.

### REQ-BANK-028 — Org-unit bank page: special-account view for Bereich/OL & active-only listing

Two owner-approved refinements of the org-unit bank page (`/org-unit-bank`, REQ-BANK-021/-027),
mediated entirely by the existing `OrgUnitBankAccessService` seam — the bank stays org-unit-blind
(REQ-BANK-008, ADR-0011) and both ArchUnit pins (`bankClassesMustNotConsultOrgUnitScope`,
`orgUnitAwareBankSeamsAreContainedToAdapters`) stay green:

- **Special accounts (Sonderkonten) are visible to Bereich/OL overseers — view-only.** A caller who
  holds a Bereich- or OL-level oversight seat (`is_bereichsleiter` / `is_bereichskoordinator` /
  `is_bereichsoperator` / `is_ol_member`) — or an admin — additionally sees the balance of every
  `SPECIAL` account on the page. Special accounts belong to no org unit, so they are matched by **type**
  (not by the oversight cascade) and are strictly **view-only**: `canRequest` is always `false` and the
  F2 create path rejects them (no owning org unit to scope). **Officers and SK leads do not** see
  special accounts — only Bereich/OL/admin do (narrowed by REQ-BANK-037 below; the original
  `OwnerScopeService.currentUserHasAreaOrOlOversight()` predicate was removed 2026-10-10, unused).
  This widens the *view* only; it grants no deposit/withdrawal/booking-request capability on those
  accounts.
- **Only active accounts are listed.** The page lists `ACTIVE` accounts exclusively — a `CLOSED`
  account (org-unit *or* special) is filtered out, so the org-unit bank page always shows live
  accounts. Closing rules and the bank-staff view of closed accounts are unchanged (REQ-BANK-002/-010).

> **Amendment (REQ-BANK-037, owner-approved tightening):** the Sonderkonto auto-view is narrowed from
> "any Bereich/OL oversight seat" to **OL members and `BEREICHSLEITER` only** (plus bank staff/admin) —
> Bereichskoordinatoren and Bereichsoperatoren no longer auto-see Sonderkonten. On top of that, OL
> members or bank management may **grant** further Sonderkonto visibility (all members /
> individual users, REQ-BANK-035; the global-role buckets are retired, REQ-BANK-037), and a Sonderkonto now supports the read-only drill-in + statement
> (REQ-BANK-038), not just a balance card. The seam helper is `currentUserIsOlMember()` /
> `currentUserIsBereichsleiter()` (the broader `currentUserHasAreaOrOlOversight()` is gone since
> 2026-10-10).

**Acceptance**

- [x] A Bereich/OL overseer (or admin) sees the active `SPECIAL` accounts, view-only (`canRequest`
  false) and without an org-unit identity; an officer / SK lead does not see them
  (`OrgUnitBankAccessServiceTest`, `ScopeKernelTest.CurrentUserHasAreaOrOlOversightTests`).
- [x] A `CLOSED` account (org-unit or special) never appears on the page; only `ACTIVE` accounts are
  listed (`OrgUnitBankAccessServiceTest`).
- [x] A booking request cannot target a special account (it carries no org unit; the F2 own-level
  scope check never permits it) — REQ-BANK-022 is unchanged.
- [x] The page renders a special-account card labelled by its account type with a "view only" marker
  and no request button (frontend `OrgUnitBankPageControllerMvcTest`).
- [x] `bankClassesMustNotConsultOrgUnitScope` and `orgUnitAwareBankSeamsAreContainedToAdapters` stay
  green; the bank stays org-unit-blind.

**Enforced by:** `OrgUnitBankAccessServiceTest` (special-account view-only + active-only filter),
`ScopeKernelTest` (`CurrentUserHasAreaOrOlOversightTests`), `OrgUnitBankControllerTest`, frontend
`OrgUnitBankPageControllerMvcTest`, `ArchitectureTest` (both bank pins) · **Code:**
`bank/internal/OrgUnitBankAccessService#listOverseenOrgUnitBalances`,
`scope/api/RequestScopeResolver#currentUserIsOlMember` / `#currentUserIsBereichsleiter`, `bank/internal/OrgUnitBankBalanceDto`, frontend
`templates/bank/org-unit-bank.html` · **ADR:** [ADR-0028](../adr/0028-bank-bereich-ol-access-seam.md)
(amendment) · **Issues:** #666, #692.

### REQ-BANK-029 — Bank staff are auto-registered as holders

Every user holding `ROLE_BANK_EMPLOYEE` or `ROLE_BANK_MANAGEMENT` is automatically present as
an **active** `bank_holder` row, reconciled idempotently at the end of every Keycloak user
reconciliation (`UserSyncService#syncFromKeycloak` — the daily `UserSyncTask` and the admin's
manual sync) over `UserRepository.findUserIdsByRoleCode` (ADR-0040), and for the one member after
every committed role change (`UserRolesChangedEvent` → `BankHolderRoleChangeListener` →
`BankHolderReconciliationService#reconcileUser`, in a transaction of its own), so a bank role
granted or withdrawn in the Basetool reaches the holder registry at once. A failed per-member
reconcile is logged and left to the next sweep. A `bank_holder.role_managed` flag marks
role-derived holders. When a user loses **all** bank roles, their `role_managed` holder is
**auto-deactivated** — it accepts no new incoming money, but its (possibly negative, ADR-0039)
balance survives and must be reconciled to zero by a holder→holder Umbuchung (REQ-BANK-031).
**Manually** registered holders (`role_managed = false`, REQ-BANK-003) are never touched by the
reconcile; management may still register any tool user as a custodian.

**Acceptance**

- [x] Granting a bank role makes the user a holder (create if missing, reactivate a previously
  auto-deactivated one); the reconcile is idempotent (no duplicate rows).
- [x] Losing all bank roles auto-deactivates the `role_managed` holder while preserving its
  balance and ledger history; a manually-registered holder is unaffected.
- [x] The reconcile never hard-deletes a holder and never alters a manual holder's
  `role_managed = false`.
- [x] A committed bank-role assignment makes the member an active holder without waiting for the
  sync, its withdrawal deactivates the holder, and a rolled-back change leaves the registry alone
  (`BankHolderRoleChangeIntegrationTest`).

**Enforced by:** `BankHolderReconciliationServiceTest`, `BankHolderServiceTest` · **Code:** `bank/internal/BankHolderReconciliationService`, `identity/api/UserSyncService` (sync hook), `identity/internal/UserSyncTask`, `identity/api/UserRepository#findUserIdsByRoleCode`, `bank/internal/BankHolder`, `db/migration/V182` · **ADR:** [ADR-0040](../adr/0040-bank-staff-are-holders-and-employee-administration-access.md) · **Issues:** #556

### REQ-BANK-030 — Employee bank-administration access (Sonderkonten + holder menu)

Bank **employees** reach the bank-administration page (`/bank/manage`) and its sidebar entry
(previously management-only), with **action-level** gating (ADR-0040):

- an employee may create **only `SPECIAL`** accounts (Sonderkonten) and is **auto-granted**
  full capability (`can_deposit`/`can_withdraw`/`can_transfer`) on the account they create
  (audited `GRANT_CREATED`); the `SPECIAL`-only rule is enforced **server-side**, not just in
  the UI;
- creating any **non-`SPECIAL`** type, and **rename / close / reopen**, stay
  `ROLE_BANK_MANAGEMENT`;
- the **holder menu** (view global balances + holder→holder Umbuchung, REQ-BANK-031, + the
  per-holder custody history, REQ-BANK-032 — own holder for employees, any for management) opens to
  `ROLE_BANK_EMPLOYEE`; **manual** holder register / (de)activate and grant management stay
  `ROLE_BANK_MANAGEMENT`;
- the audit log stays admin-only (REQ-BANK-012). Org-unit independence (REQ-BANK-008) is
  untouched.

**Acceptance**

- [x] An employee creates a `SPECIAL` account and is immediately operational on it via the
  auto-grant; an employee creating a non-`SPECIAL` type, renaming, closing or reopening is
  rejected (403), even via a forged request.
- [x] An employee reaches the holder menu and performs an Umbuchung; manual holder
  registration / (de)activation and grant management remain 403 for employees.
- [x] The sidebar shows the management entry to employees; the audit log stays admin-only.

**Enforced by:** `BankControllerSecurityTest`, `BankAccountServiceTest` (employee SPECIAL-only + auto-grant), frontend `BankManagePageControllerTest` · **Code:** `bank/internal/BankAccountService`, `bank/internal/BankSecurityService`, `bank/web/BankAccountController`, frontend `bank/web/BankManagePageController`, `templates/bank/bank-manage.html` · **ADR:** [ADR-0040](../adr/0040-bank-staff-are-holders-and-employee-administration-access.md) · **Issues:** #556

### REQ-BANK-031 — Holder→holder Umbuchung (reconciliation)

> **Linked Bank contract** — an actor authorised for the corresponding
> order action may request its linked HOLDER_TRANSFER. Bank staff confirm under existing
> holder-transfer execution authority, without another account-owner/KRT approval tier or account
> grant. Request four-eyes and the existing Admin exception apply; direct execution stays
> Bank-staff-only. Both custodians retain the registered Bank-holder prerequisite.
>
> Keep the KRT fee rule below: source custody loses principal plus fee, destination gains principal,
> and CARTEL pays the fee under its active-account/coverage guards. Order accounting records that
> external funding without a second fee/provision. Global custody and negative-holder rules remain.

**Target acceptance**

- [ ] An eligible order actor may request, but not self-confirm an ordinary holder transfer; staff execution authority/Admin exception remain.
- [ ] The fee is charged once to CARTEL and global source custody, without another order-stock debit.

The bank books a **`HOLDER_TRANSFER`** transaction that moves custody between two holders —
two holder legs summing to zero, **no account leg** (ADR-0039) — so the bank staff can
redistribute the physically-held money among themselves and bring negative custodians back to
zero (REQ-BANK-006). It is gated `hasRole('BANK_EMPLOYEE')`, needs **no** per-account grant
(it touches no account), and **ignores the holder `active` flag in both directions** so a
deactivated holder's residual (positive or negative) can be reconciled. Source and destination
holder must differ. Every Umbuchung is audited (`HOLDER_TRANSFER`, REQ-BANK-012) and recorded
in the unified activity audit (REQ-AUDIT-001).

> **Amended (2026-07-05, #998, owner-approved — supersedes the fee-free clause of ADR-0052/ADR-0039):**
> the Umbuchung **bears the in-game transfer fee, borne by the KRT (`CARTEL`) account.** `fee =
> round(amount × rate)` (the shared `operation.transfer_fee_rate`): the **source** holder's custody is
> reduced by the fee (source holder leg `−(amount + fee)`), the destination is credited the full
> `amount`, and the fee is **debited from the CARTEL account** (a single `−fee` account leg). So the
> holder ledger nets to `−fee` and the CARTEL account bears the real aUEC lost to the game — the same
> `SUM(legs) = −transfer_fee` shape as a fee-bearing `TRANSFER`, except only the CARTEL account is
> touched (REQ-BANK-033/-020). The CARTEL account is **overdraft-guarded** and never driven negative:
> a **missing or closed** CARTEL rejects the Umbuchung (`BANK_ACCOUNT_CLOSED`), and a fee it cannot
> cover is a `BANK_OVERDRAFT` (REQ-BANK-006). The fee-bearing Umbuchung stays **uncapped** — no
> KRT-account approval-tier check (REQ-BANK-047) — and the inclusive-fee toggle (REQ-BANK-033, #999)
> does **not** apply (the KRT account, not a recipient, bears the fee). A **tiny** amount whose fee
> rounds to `0` keeps the legacy fee-free shape (no account leg, holder legs net to zero); historical
> fee-free rows (`transfer_fee = 0`) stay sound. A **reversal** negates all three legs.

**Locking (amendment, [REQ-PATCH-041](patch-change.md#req-patch-041--the-bank-reset-offsets-the-balances-as-of-the-live-time)).**
An Umbuchung locks both holders in id order after the fee account, and a reversal locks the
holders of its holder legs after its accounts, so a custody move without an account leg and a
wipe reset (REQ-BANK-013) take turns.

**Acceptance**

- [x] An Umbuchung of `A` with `fee = round(A × rate)` debits the source holder `A + fee`, credits
  the destination `A`, and debits the **CARTEL** account `fee` (`transfer_fee = fee`); a tiny amount
  whose fee rounds to 0 keeps the legacy fee-free shape (no account leg, holder legs net to zero).
- [x] A missing/closed CARTEL account (`BANK_ACCOUNT_CLOSED`) or a fee it cannot cover
  (`BANK_OVERDRAFT`) rejects the Umbuchung; the CARTEL account is never driven negative.
- [x] The ledger-integrity sweep accepts the fee-bearing Umbuchung (account + holder legs net to
  `−transfer_fee`); a reversal negates all three legs and the sweep stays sound.
- [x] It works to/from a deactivated holder and may drive the source holder negative (no
  holder overdraft); same source/destination holder is rejected.
- [x] It is reachable by `BANK_EMPLOYEE` without an account grant; a plain member is 403; it writes a `HOLDER_TRANSFER` audit event (detail carries the fee, amounts only).

**Enforced by:** `BankLedgerServiceTest` (tiny fee-free Umbuchung, deactivated/negative allowed), `BankHolderTransferFeeTest` (fee borne by CARTEL, missing/closed/overdraft reject, reversal negates all three legs, integrity sweep sound), `BankControllerSecurityTest`, `BankCurrencyWipeIntegrationTest` (a zero-fee Umbuchung and a wipe reset take turns) · **Code:** `bank/internal/BankLedgerService#bookHolderTransfer`, `bank/internal/BankPostingWriter#lockHolders`, `bank/internal/BankLedgerIntegrityService` + `bank/internal/BankTransactionRepository#findTransferTransactionsWithNonZeroSum` (integrity now covers HOLDER_TRANSFER), `bank/web/BankHolderController`, `bank/internal/BankHolderTransferRequest`, `bank/internal/BankTransactionType`, `bank/internal/BankAuditEventType` · **ADR:** [ADR-0039](../adr/0039-bank-holder-ledger-decoupled-from-accounts.md) (amended by #998), [ADR-0052](../adr/0052-bank-transfer-fee-borne-by-debited-account.md) (amended by #998), [ADR-0040](../adr/0040-bank-staff-are-holders-and-employee-administration-access.md) · **Issues:** #556, #998

### REQ-BANK-032 — Holder custody history (own for employees, all for management)

From the holder menu a bank staffer opens a holder's **custody history** — the paged list of
**every** holder-ledger leg (ADR-0039) that touched that holder's global stash, newest first.
Each row carries the booking type, the signed amount on the holder's stash (positive = received,
negative = paid out), the note, and a context annotation derived from the sibling legs in the same
transaction: for a deposit/withdrawal/transfer/reversal the **account** the money moved on (the
account leg whose sign matches the holder leg), and for a **`HOLDER_TRANSFER`** the **counter
holder** of the Umbuchung. A `WIPE_RESET` leg shows neither.

**Visibility (read gate, REQ-BANK-008 preserved):** the gate is `canSeeHolder` — **bank management**
(and admins via the hierarchy) may open **any** holder's history; a plain **bank employee** may open
**only their own** holder row (the one linked to their user id). The custody history is a read view —
it mutates nothing, so it logs no audit event. It stays org-unit-blind like every other bank gate.

In the holder menu (`/bank/manage`, tab *Halter*) the handle links to the holder detail page
(`/bank/holders/{id}`) when the caller may view it (their own row, or any row for management); other
rows render the handle as plain text. The detail page is read-only (no booking actions). The
own-row match keys on the caller's OIDC `sub` (== `app_user.id` == the holder's `userId`), read from
the authenticated principal — **not** the `preferred_username` that the frontend exposes as the
authentication name — so a plain bank employee always sees the link to their own holder.

The detail page also carries a **balance-split calculator**: the holder enters their current
in-game account balance and the page shows — **purely client-side, nothing is stored** — how much
is **reserved for the bank** (= their global custody total `totalHeld`, server-rendered) and how
much is their **own private money** (`balance − totalHeld`). A negative own value means they
physically hold less than the bank's records say (a shortfall); a negative custody total means the
bank owes them, so their own money exceeds the entered balance.

**Acceptance**

- [x] A bank employee opens their own holder's history and sees every leg with the correct account
  / counter-holder annotation and signed amount; an employee requesting another holder's history is
  rejected (403), even via a forged request.
- [x] Bank management opens any holder's history; the page is paged newest-first and reuses the
  shared pager (AJAX swap, no reload).
- [x] On the *Halter* tab a plain bank employee sees the link to their own holder row (keyed on the
  OIDC `sub`, not the `preferred_username`) and reaches their own custody history; every other
  holder's handle stays plain text.
- [x] The history is read-only and writes no audit event; the gate ignores org-unit scope and the
  active-org-unit pin (REQ-BANK-008).
- [x] The balance-split calculator shows, for an entered current balance, the bank-reserved amount
  (= the custody total) and the own private money (= balance − custody total) live and client-side;
  nothing is persisted.
- [x] A leg of a reversed transaction carries the muted „Storniert" chip beside its type chip
  (REQ-BANK-004).

The holder detail uses the shared page head (eyebrow
„Verwaltung" linking back to the holder tab, the holder's name as title, chips for active/inactive and
auto/manual), two KPI tiles („Hält gesamt", „Buchungen") and the calculator as a compact card whose
result is a `.stack-bar` — „Bank-reserviert" against „Privat (eigenes Geld)", the reserved share
capped at the entered balance — with both amounts in the legend. The "Halter-Buchungen" heading,
table and pagination share one list panel.

**Enforced by:** `BankSecurityServiceTest` (canSeeHolder: management-any / employee-own-only), `BankHolderServiceTest` (account & counter-holder annotation, 404), `BankControllerSecurityTest` (holder-history gate), frontend `BankPageControllerTest` / `BankHolderDetailFragmentMvcTest`, `BankManagePageControllerTest` (selfUserId = OIDC sub, not preferred_username), `BankHolderSelfLinkRenderMvcTest` (employee links own holder only) · **Code:** `bank/internal/BankHolderService#getHolder/#getHolderBookings`, `bank/internal/BankSecurityService#canSeeHolder`, `bank/web/BankHolderController`, `bank/internal/BankHolderPostingRepository#findHolderBookings`, `bank/internal/BankHolderBookingRow`, `bank/internal/BankHolderBookingDto`, frontend `bank/web/BankPageController`, `bank/web/BankManagePageController` (holder self-link selfUserId), `templates/bank/bank-holder-detail.html`, `templates/bank/bank-manage.html`, `static/js/bank/bank.js` (balance-split calculator figures), `static/js/bank/bank-holder-detail.js` (its bar) · **ADR:** [ADR-0039](../adr/0039-bank-holder-ledger-decoupled-from-accounts.md) · **Issues:** #556

### REQ-BANK-033 — In-game transfer fee on holder-initiated transfers

> **Shared policy implemented (ADR-0358):** central rate resolution/validation and exact
> whole-aUEC HALF_UP calculation have one narrow policy in the existing configuration-owning admin
> module. It returns an immutable rate snapshot and computes from that snapshot. It owns no
> custody, approval or payer decision. Preserve the setting/default, validation and unrelated
> input/fee-mode semantics below. `admin.api.TransferFeePolicy` publishes `snapshot()` and
> `feeOn(amount, basis)`; `RateSnapshot` normalizes numerically equivalent rates. Bank resolves
> the basis once for each fee-bearing booking, including its gross debit.
>
> **Linked Bank fee contract**
>
> Coupled submissions retain rate/fee through waiting and ordinary replay. Bank and order use the
> same basis. Historical correction uses its historical basis; a genuinely new payment uses its
> new applicable rate. There is no user-entered fee/rate override. HOLDER_TRANSFER retains
> REQ-BANK-031's KRT funding. A linked withdrawal from an account whose paying custodian staff
> select at confirmation records its fee bearer with the submitted attempt. An Order-account payout
> is KRT-funded the same way: the account is debited the principal, the custodian the principal
> plus fee and the KRT account the fee (ADR-0435). A new Order provision paid out of an account
> leaves the fee with that account, which is debited principal plus fee (ADR-0438).
>
> A true same-player purpose change without a game transfer is also fee-free when represented as a
> linked withdrawal. Debit principal only from account/custody and retain debit permissions and
> approvals. Establish actual identity/absence of transfer, not a matching name. Same-custodian
> account transfers remain fee-free. Other actual transfers retain their funding rules; this is the
> scoped exception to the general withdrawal-fee rule below.

**Target acceptance**

- [ ] Waiting/replay preserves the submitted shared rate basis after a configuration change.
- [ ] Genuine same-player no-transfer withdrawal charges zero and retains account authority/approvals.
- [ ] KRT reconciliation, order-funded costs and unrelated fee-inclusive modes retain distinct semantics.
- [x] A linked account withdrawal with a staff-selected custodian debits the account only the principal and the KRT account the fee.
- [x] A linked account withdrawal whose account bears the fee debits that account principal and fee, in the quote and at confirmation, and charges the KRT account nothing.

Star Citizen charges an in-game fee on every aUEC transfer a holder actively initiates, so the
bank factors that fee in wherever a holder physically sends money — and **only** there — so the
bank staff are never out of pocket and the requested amount still arrives in full (ADR-0052,
superseding the carve-out model of ADR-0041):

- **Where it applies:** `WITHDRAWAL` and an account-to-account `TRANSFER` **when the holder
  changes** (a same-holder transfer is a pure re-label and stays fee-free) — the customer-facing
  moves the bank makes on a member's behalf. **`DEPOSIT` is exempt** (whoever pays money *in* bears
  their own fee). *(Originally the internal **`HOLDER_TRANSFER`** Umbuchung was exempt as well;
  superseded by the #998 amendment below — it now bears the fee, charged to the KRT account.)*
- **Semantics:** the entered amount is the amount that must **arrive** at the destination. The fee
  `= round(amount × rate)` (whole aUEC, HALF_UP) is **added on top** and recorded on
  `bank_transaction.transfer_fee`; the source (account + holder stash) is **debited the gross**
  (`amount + fee`), so the **destination receives the full entered amount** and the **debited
  account bears the fee**. A 500 000 transfer at 0.5% therefore costs the source 502 500. The fee
  and the gross debited are shown explicitly — a live preview in the booking modals (fed by `GET
  /api/v1/bank/transfer-fee-rate`, readable by every authenticated member because it carries only
  the org-wide rate) and, on every outgoing leg of the account/holder history, the
  fee plus the amount that arrived (`|leg| − fee`).
- **Rate:** the same runtime-editable setting the operation payout uses
  (`operation.transfer_fee_rate`, default 0.5%, editable at `/admin/settings`) — one rate for the
  whole org. The settings page takes a percentage from 0 to below 100 with at most four decimals,
  the six decimals of the stored fraction, and refuses any other before it writes, with a text that
  names the range (`AdminSettingsPageControllerTest`). The settings store holds the same rule: a
  written rate outside `[0, 1)` or with more than six decimals answers `400` and stores nothing. A
  stored rate that is no number in `[0, 1)` or lies beyond the number limit of REQ-API-030 counts as
  the default.
- **Overdraft (REQ-BANK-006):** the source-account no-overdraft guard runs against the **gross**
  (`amount + fee`) — a booking whose account cannot cover the amount **plus** its fee is refused
  (`BANK_OVERDRAFT`), so the fee can never drive an account negative. The holder dimension may
  still go negative (ADR-0039).
- **Ledger consequence (amends REQ-BANK-020):** a fee-bearing holder-changing `TRANSFER` no longer
  nets to zero across its legs — it nets to **`−transfer_fee`** (real money lost to the game), so
  the integrity sweep expects `SUM(legs) = −transfer_fee` for it (source `−(amount + fee)`,
  destination `+amount`). A `HOLDER_TRANSFER` records the KRT-funded `-fee` account leg and
  holder legs totalling `-fee`, so the same invariant holds. The `REVERSAL` mirror invariant is
  unchanged (a reversal negates the actual recorded legs, restoring the gross to the source).

> **Amended (2026-07-05, #999) — two fee modes (on-top vs. fee-inclusive):** a fee-bearing booking
> (`WITHDRAWAL`, holder-changing `TRANSFER`) carries a `feeInclusive` flag, **default `false`**. In
> **both** modes the fee is `round(entered × rate)` — only the interpretation of the entered amount
> differs:
>
> - **`feeInclusive = false` (default, unchanged, on-top):** the entered amount is what **arrives**;
>   the fee is added on top; the source is debited `amount + fee`; the destination receives `amount`.
> - **`feeInclusive = true` (inclusive):** the entered amount is the gross **debited**; the source is
>   debited exactly `amount`; the destination/recipient receives `amount − fee`. A 500 000 inclusive
>   withdrawal at 0.5% debits 500 000 and the recipient gets 497 500.
>
> The overdraft guard runs against whatever is actually debited (`amount + fee` on-top, `amount`
> inclusive). An inclusive booking whose `amount − fee ≤ 0` is rejected `BANK_FEE_EXCEEDS_AMOUNT`
> (409). The ledger-integrity invariant is preserved in both modes: a holder-changing transfer's
> account legs still net to `−transfer_fee` (inclusive: source `−amount`, destination `+(amount −
> fee)`). The flag is a **bank-staff choice at booking time only** — a booking **request** never
> carries it, so confirmation always books on-top. It is exposed on the direct-booking Kontobewegung
> modal (REQ-BANK-017) as a checkbox (default off, shown only where a fee applies), and the live
> preview shows the fee, the "wird abgebucht" gross and the "kommt an" net for the selected mode.
> Audited in the existing `WITHDRAWAL_BOOKED` / `TRANSFER_BOOKED` detail (the fee amount plus an
> `incl` marker; amounts only, no PII) — no new audit event and no monitoring change.
>
> **Amended (2026-07-05, #998) — the fee now also applies to the `HOLDER_TRANSFER` Umbuchung.** The
> internal holder→holder Umbuchung is **no longer exempt**: a fee-bearing Umbuchung debits the source
> holder `amount + fee`, credits the destination `amount`, and debits the fee from the **KRT
> (`CARTEL`) account** (a single `−fee` account leg) — see REQ-BANK-031. Same rate, same
> whole-aUEC rounding. The inclusive-fee mode above does **not** apply to the Umbuchung (the KRT
> account, not a recipient, bears it). The `HOLDER_TRANSFER` audit detail now carries the fee.

**Acceptance**

- [x] A withdrawal of `A` records `fee = round(A × rate)`, debits the account and the holder the
  gross `A + fee`, and is refused when the account cannot cover `A + fee`; the recipient effectively
  receives the full `A` and the holder is not out of pocket.
- [x] A holder-changing account transfer credits the destination the full `A` and debits the source
  `A + fee`; its legs net to `−fee`; the integrity sweep stays sound. A same-holder transfer and a
  deposit record no fee and net to zero / move the full amount. A holder→holder Umbuchung
  retains its KRT-funded fee (REQ-BANK-031).
- [x] The booking modals show a live "Gebühr / wird abgebucht" preview (fee plus the gross debited)
  as the amount is typed; the rate is the shared `operation.transfer_fee_rate`.
- [x] A **fee-inclusive** (`feeInclusive = true`) withdrawal/transfer (#999) debits the source the
  entered amount and the destination/recipient receives `amount − fee` (500 000 → 497 500 at 0.5%);
  the account legs still net to `−transfer_fee`; `amount − fee ≤ 0` is rejected
  `BANK_FEE_EXCEEDS_AMOUNT`; a booking request never carries the flag (confirmation books on-top);
  the preview shows "wird abgebucht" and "kommt an" for the selected mode; default is off.
- [x] The settings store refuses a transfer-fee rate outside `[0, 1)` or with more than six decimals
  and keeps the old one (`SystemSettingServiceTest`).

**Enforced by:** `BankLedgerServiceTest` (fee added on top / fee-inclusive debit + amount−fee to destination + BANK_FEE_EXCEEDS_AMOUNT, full amount to destination, overdraft against the actual debit, same-holder fee exemption, legs net to −fee), `TransferFeePolicyTest` (rate resolution, exact whole-aUEC rounding, normalized snapshots and retained historical basis after a setting change), `BankHolderTransferFeeTest` (KRT fee ownership), `BankLedgerIntegrityServiceTest`, `BankControllerSecurityTest` (rate endpoint), frontend `BankInPlaceFragmentMvcTest` (fee-inclusive toggle renders) / `BankPageControllerTest` / `BankManagePageControllerTest` / `BankAccountDetailFragmentMvcTest` / `BankHolderDetailFragmentMvcTest` · **Code:** `admin/api/TransferFeePolicy` (`snapshot` + explicit-basis `feeOn`), `admin/internal/ConfiguredTransferFeePolicy`, `admin/internal/TransferFeeRateSetting`, `bank/internal/BankLedgerService` (deposit/withdrawal/transfer/holder-transfer), `bank/internal/BankWithdrawalRequest` + `BankTransferRequest` (`feeInclusive`), `bank/internal/BankTransaction#transferFee`, `bank/web/BankBookingController#getTransferFeeRate`, `bank/internal/BankTransactionRepository` + `BankHolderPostingRepository` (integrity), `db/migration/V183`, frontend `bank/web/BankPageController` / `BankManagePageController`, `static/js/bank/bank.js`, `templates/bank/fragments/bank-movement-modal.html`, `templates/bank/bank-account-detail.html` / `bank/bank-manage.html` / `bank/bank-holder-detail.html` · **ADR:** [ADR-0052](../adr/0052-bank-transfer-fee-borne-by-debited-account.md) (supersedes [ADR-0041](../adr/0041-bank-in-game-transfer-fee.md)) · **Issues:** #556, #999

### REQ-BANK-034 — Per-account responsible holder (derived, "Kontoverantwortliche/r")

Every org-unit bank account has a **derived responsible holder** — never a free assignment, always a
function of org-unit leadership, so it follows the role automatically (epic #800, REQ-ROLE-002):

|         Account (type / owner)          |                   Responsible holder                    |
|-----------------------------------------|---------------------------------------------------------|
| Staffelkonto (`ORG_UNIT` / Squadron)    | the `STAFFELLEITER` of that Staffel                     |
| SK-Konto (`ORG_UNIT` / Spezialkommando) | the `SK_LEAD` of that Spezialkommando                   |
| Bereichskonto (`AREA` / Bereich)        | the `BEREICHSLEITER` of that Bereich                    |
| OL/KRT-Konto (`CARTEL` / OL)            | **all** `OL_MEMBER`s collegially                        |
| Kartellbankkonto (`CARTEL_BANK`)        | the `BEREICHSLEITER` of any `Department.PROFIT` Bereich |
| Sonderkonto (`SPECIAL`)                 | none                                                    |

The responsible holder may set the account's balance target (REQ-BANK-036) and configure who else may
view it (REQ-BANK-035). Resolution stays inside the `OrgUnitBankAccessService` seam (org-unit-aware);
the bank surface stays org-unit-blind (REQ-BANK-008, ADR-0011). Naming note: the code calls this
*responsible* (never "holder"/"Halter"), to avoid colliding with the aUEC-custody `BankHolder`
(ADR-0039); the German UI uses "Kontoverantwortliche/r".

A seat confers the holder's rights only while its holder holds `KRT Member` (REQ-SEC-015): a
Staffelleiter, SK lead, Bereichsleiter or OL member who loses it keeps the seat row but holds no
account, is no longer approval-exempt, may approve nothing and configures nothing, on the web and on
the exchange (`BankAccessRulesTest`, `*WithoutKrtMember*`). Nor is such a holder told of the
account's requests, approvals or debits: `ACCOUNT_RESPONSIBLE`, `REQUEST_RESPONSIBLE` and
`REQUIRED_APPROVER` resolve a seat holder only while they hold `KRT Member` (REQ-NOTIF-024,
`RecipientDirectoriesTest`).

On the web the holder rights of a Staffel, SK or Bereich account follow the active context like
every other role power (REQ-ORG-032): pinned to another of their units, the holder holds no right on
that account — no view, no approval exemption, no approval in „Anträge an unsere Konten", no
settings — until they pick its unit or „Alle meine Org-Einheiten". The KRT, cartel bank and
Sonderkonto accounts belong to the whole organisation and are not narrowed by the pin; neither is
the exchange, which has no active context (REQ-BXCH-001)
(`BankAccessRulesTest#holderRights_pinOnAnotherOwnUnit_leaveTheAccountOutOfContext`).

> **Amended by REQ-BANK-047 (middle band corrected to the Bankleitung by ADR-0109):** for **request
> approval** the KRT account (`CARTEL`) no longer routes to the OL collegium alone — the amount-tiered
> ladder inserts the **Bankleitung** (`BANK_MANAGEMENT`) as the middle band's approver between the bank
> employee and the OL (ADR-0066, corrected from the Bereichsleiter Profit by ADR-0109). This is an
> approval-routing refinement only; the OL stays the KRT account's balance-target/visibility owner. So
> `resolveResponsibleHolderUserIds(CARTEL)` returns **all `OL_MEMBER`s**, of whom the notification
> selectors keep those holding `KRT Member` (REQ-NOTIF-024). For a middle-band request,
> `REQUIRED_APPROVER` resolves the stored Basetool role `BANK_MANAGEMENT` (ADR-0355, REQ-NOTIF-033).
> Each approver sees only its own band in „Anträge an unsere Konten". Requests without an approval
> band do not appear there for Bankleitung or OL acting in those roles.
>
> **Amended by ADR-0070 (responsible-holder change audit):** a **change** of an account's derived
> responsible holder is now recorded in the admin bank audit log (REQ-BANK-012) as
> **`ACCOUNT_RESPONSIBLE_CHANGED`**. Because the holder is derived, the change is detected by
> **bracketing** each of the seven `OrgUnitMembershipService` leadership mutations (assign/remove
> Staffelleiter rank, toggle SK-Lead, add/remove Bereichsleiter, add/remove OL member):
> `OrgUnitBankResponsibilityService` (split out of `OrgUnitBankAccessService`; it wires no
> `OwnerScopeService`, so it is not a second org-unit bridge) snapshots the affected accounts'
> responsible-holder sets **before** the mutation and re-diffs **after** it, on the same transaction,
> and records one event per account whose set changed. The event carries the **old** and **new**
> user-id sets in its details (ids, not PII), sets `targetUserId` to the sole new holder for a
> singleton set (else null, for the collegial accounts), and the initiator is the acting user
> `BankAuditService` snapshots automatically. The affected accounts are the account the org unit owns
> **plus** — for a `Department.PROFIT` Bereich — the `CARTEL_BANK`
> singleton (its set is the Profit-Bereichsleiter, REQ-BANK-034); since ADR-0109 the `CARTEL` set is
> OL-only and no longer ripples from a Profit-Bereich leadership change. Coverage spans **every
> app-driven path** that can change the derivation: the seven direct leadership mutations, the two
> indirect membership-removal paths (`removeMember` for an SK-Lead, `reconcileStaffelMemberships` for a
> Staffelleiter), and **`UserDeletionService.deleteUser`** — which snapshots all the user's org-unit accounts
> up front and **flushes** the delete before the re-diff, since the membership rows go via the DB
> `ON DELETE CASCADE`. The bank stays org-unit-blind for **authorization**: all bank access stays
> inside the seam (both ArchUnit pins hold), reached from the membership/user services via an
> `ObjectProvider` to break the constructor cycle.
>
> **Notifications on a holder change:** the same diff also tells the
> people concerned. Every member who **became** a responsible holder receives
> `BANK_ACCOUNT_RESPONSIBLE_ASSIGNED` („Du bist jetzt für Konto {accountNo} verantwortlich …") with the
> number of open requests waiting for a responsible holder's approval (`PENDING`, approval required,
> not yet granted, approver class `RESPONSIBLE_HOLDER`); the actor is excluded (seed V269). Every open
> request on the account then **follows the holders**: a `BankBookingRequestNoticesReconciledEvent`
> per request reconciles its open notice for exactly the members who became or stopped being holders
> against the rules of a newly created request (REQ-NOTIF-023) — a new holder gets the notice, a
> former holder loses it unless the bank management or an account grant still reaches them, and every
> other recipient is left alone. A holder change with no added holder (only a departure) tells nobody
> and only reconciles.
>
> **Deactivated units (REQ-ORG-032, ADR-0374 D10):** the audit diff and the hand-over compare the
> **stored** seats (`resolveResponsibleHolderUserIds`), whether the owning unit is active or not, so
> a holder change on a deactivated unit is recorded like any other. A **notice** addresses only the
> seats on active units (`resolveNotifiedResponsibleHolderUserIds`, behind
> `OrgUnitBankRecipientDirectory#responsibleHoldersOf`): the account of a deactivated unit notifies
> none of its seat holders, and the `CARTEL_BANK` notifies only the Bereichsleiter of active Profit
> Bereiche.

**Enforced by:** `OrgUnitBankAccessServiceTest` / `OrgUnitBankResponsibilityServiceTest` (holder resolution per type incl. CARTEL_BANK→PROFIT-Bereichsleiter, OL collegial; stored vs notified holders of a deactivated unit; `snapshotResponsibleHolders` / `…ForUser` / `recordResponsibleHolderChanges` diff + audit + assignment and reconcile events), `NotificationCreationServiceTest` (reconcile), `NotificationRuleEngineIntegrationTest` (V269 rule), `OrgUnitMembershipServiceTest` (leadership + removal brackets), `UserDeletionServiceTest` / `UserDeletionForeignKeyIntegrityTest` (deletion bracket + flush) · **Code:** `bank/internal/OrgUnitBankResponsibilityService` (`resolveResponsibleHolderUserIds` / `snapshotResponsibleHolders(ForUser)` / `recordResponsibleHolderChanges`), `orgunit/api/OrgUnitMembershipService` (leadership + `removeMember` + `reconcileStaffelMemberships` brackets), `privacy/api/UserDeletionService#deleteUser`, `orgunit/api/BereichRepository#findByDepartment`, `bank/internal/BankAccountRepository#findFirstByType` · **ADR:** [ADR-0043](../adr/0043-bank-account-responsibility-and-visibility.md), [ADR-0070](../adr/0070-bank-responsible-holder-change-audit.md) · **Issues:** #556

### REQ-BANK-035 — Configurable balance visibility

The responsible holder may open up an account's balance **and** read-only detail (REQ-BANK-038) to
users who would not otherwise see it, via additive `bank_account_view_grant` rows (V189). The grant
*audiences* depend on the account's owning org unit:

- **Staffelkonto:** the squadron sub-ranks `KOMMANDOLEITER` / `STELLV_KOMMANDOLEITER` / `ENSIGN` (each
  separately), all Staffel members, or named individual users.
- **SK-Konto:** all SK members, or named individual users (no sub-ranks).
- **Bereichskonto:** `BEREICHSKOORDINATOR` / `BEREICHSOPERATOR` (each separately), all Bereich members,
  or named individuals.
- **Sonderkonto (`SPECIAL`):** all KRT members or named individuals (no role buckets, REQ-BANK-037);
  configured by **OL members or bank management** (REQ-BANK-037).
- **OL/KRT-Konto (`CARTEL`)** and **`CARTEL_BANK`** carry no configurable visibility (their audiences are
  fixed by REQ-BANK-037).

> **Amended by REQ-BANK-048:** a **Bereichskonto** additionally offers a **"Mitglieder des Bereichs"**
> (`AREA_MEMBERS`) audience — the whole area cascade (Bereichsleitung **plus** every child Staffel/SK
> member), distinct from the `ALL_MEMBERS` bucket which on an AREA account means only the Bereich's
> **direct** members (the Bereichsleitung). The new value extends the shared `BankAccountViewGranteeKind`
> enum, so it applies to visibility grants **and** approval limits alike (V202).
>
> **Amended (owner decision) — the all-members bucket is labelled by the audience it actually admits.**
> The `ALL_MEMBERS` row of the Sichtbarkeit editor now picks its label from the account type instead
> of using one string for every account. On an `ORG_UNIT` / `AREA` account the grant matches only a
> member of the account's **owning** org unit, so it reads "Alle Mitglieder der Org-Einheit"
> (`bank.orgUnit.settings.visibility.allMembers.orgUnit`) — the same wording the approval-limit tier
> of REQ-BANK-041 carries. On a **Sonderkonto** (`SPECIAL`, no owning unit) the very same bucket
> admits **every KRT member**, so it keeps the org-wide "Alle Mitglieder"
> (`bank.orgUnit.settings.visibility.allMembers`). The two keys stay separate — a single shared
> string cannot be correct for both audiences, which is exactly why REQ-BANK-041 gave the limit tier
> its own key in the first place.

A grant grants *view* only — booking stays a bank-staff surface (REQ-BANK-008/-010). View grants are
distinct from the bank-staff capability `bank_account_grant`. Toggling a grant is an idempotent
insert/delete and is audited (REQ-BANK-012). The org-unit bank page is reachable by any KRT member; the
seam scopes the visible accounts per caller.

The membership audiences (the sub-rank buckets, all members of the unit, the Bereich cascade) admit
a member only while they hold `KRT Member`, like every other membership right (REQ-SEC-015); a
named-user grant is a personal grant and stays (`BankAccessRulesTest#allMembersGrant_withoutKrtMember_admitsNoFormerMember`).

**Admin override:** an admin may configure the visibility of **every** account whose visibility is
configurable (Staffel/SK/Bereich/Sonderkonto), without being the responsible holder. Pinned to a unit,
an admin configures only that unit's Staffel, SK or Bereich account and the Sonderkonten
(REQ-ORG-032); every other Staffel, SK or Bereich account answers like an unknown one
(REQ-BANK-066). The fixed `CARTEL`
(always all-members) and `CARTEL_BANK` (internal) audiences stay fixed (REQ-BANK-037) — there is nothing
to configure there, not even for an admin.

**Enforced by:** `OrgUnitBankAccessServiceTest` (canView per type: oversight / membership-role grant / all-members / individual / all-members for SPECIAL; admin override), `OrgUnitBankPageControllerMvcTest`, `OrgUnitBankVisibilityAudienceLabelMvcTest` (the all-members label names the org unit on ORG_UNIT/AREA and stays org-wide on SPECIAL) · **Code:** `bank/internal/BankAccountViewGrant`, `bank/internal/BankAccountViewGrantRepository`, `bank/internal/OrgUnitBankAccessService` (authorization), `bank/internal/OrgUnitBankVisibilityService` (grant/revoke + audit), `bank/web/OrgUnitBankController`, `db/migration/V189`, frontend `templates/bank/org-unit-bank-account-detail.html` · **ADR:** [ADR-0043](../adr/0043-bank-account-responsibility-and-visibility.md) · **Issues:** #556

### REQ-BANK-036 — Balance target ("Kontostandsziel")

An account may carry an optional **balance target** (`bank_account.balance_target`, V189) — an
aspirational fill goal shown with progress to everyone who may view the balance. It is settable by the
account's responsible holder (REQ-BANK-034) **and** by bank staff with access to the account (and by an
admin on any account); for a Sonderkonto the target is bank-staff-only for non-admins. On the org-unit
side an admin pinned to a unit sets the target only of that unit's Staffel, SK or Bereich account and
of the KRT, cartel bank and Sonderkonto accounts (REQ-ORG-032); the bank-staff write does not read
the pin. Setting/clearing it echoes the account's `@Version` (the
target shares the row's optimistic lock with rename/close — both infrequent) and is audited
(`BALANCE_TARGET_SET` / `BALANCE_TARGET_CLEARED`). The target enforces nothing; it is a display goal.

The bank-staff write is `PUT /api/v1/bank/accounts/{id}/balance-target` (full replacement of the
target, `{target, version}` as the org-unit twin `PUT /api/v1/bank/org-units/accounts/{id}/balance-target`;
it was a `PATCH` before wave 4 of the API cut). Both echo the version and write the same audit events.

**Enforced by:** `OrgUnitBankAccessServiceTest` (holder-only set, version check), `BankAccountServiceTest` (bank-staff set/clear + audit) · **Code:** `bank/internal/BankAccount#balanceTarget`, `bank/internal/OrgUnitBankSettingsService#setBalanceTarget`, `bank/internal/BankAccountService#setBalanceTarget`, `bank/web/OrgUnitBankController` / `BankAccountController`, `db/migration/V189` · **ADR:** [ADR-0043](../adr/0043-bank-account-responsibility-and-visibility.md) · **Issues:** #556

### REQ-BANK-037 — Fixed cartel/special visibility (KRT account & Sonderkonten)

Two account groups have **fixed** (non-holder-configurable) visibility on the org-unit bank page:

- **OL/KRT-Konto (`CARTEL`):** its balance and read-only detail are **always visible to every KRT
  member** (`isMemberOrAbove`); the OL collegially holds it (REQ-BANK-034) and sets its target.
- **Kartellbankkonto (`CARTEL_BANK`):** visible only to its responsible holder (the Profit-Bereichsleiter)
  and to bank staff via the bank surface; not broadcast to members.
- **Sonderkonten (`SPECIAL`):** auto-visible to bank staff/admin **and** every `OL_MEMBER` **and** every
  `BEREICHSLEITER`; additionally configurable by OL members or bank management (REQ-BANK-035). This
  **tightens** the prior REQ-BANK-028 rule (which granted SPECIAL to all Bereich oversight ranks):
  Bereichskoordinatoren/-operatoren and officers no longer auto-see Sonderkonten.

**Enforced by:** `OrgUnitBankAccessServiceTest` (CARTEL all-members; CARTEL_BANK holder-only; SPECIAL OL + Bereichsleiter auto, BK/BO not) · **Code:** `bank/internal/BankAccessJudgement#canView` (ADR-0352) · **ADR:** [ADR-0043](../adr/0043-bank-account-responsibility-and-visibility.md) · **Issues:** #556

#### The Sonderkonto role audiences are retired (ADR-0300)

The Keycloak `OFFICER` role is retired (REQ-SEC-004), and the `LOGISTICIAN` and `MISSION_MANAGER`
buckets go with it: a Sonderkonto has no owning unit, so a flat role bucket would open it to the
holders of a role granted in any unit. A Sonderkonto is opened by bank roles, the fixed seat
audiences, all-members and individual grants only:

- **No `GLOBAL_ROLE` audience remains.** The Sichtbarkeit editor of a Sonderkonto offers no role
  buckets, and adding one is rejected as a bad request (`OrgUnitBankSettingsService`,
  REQ-BANK-035). The grantee kind `GLOBAL_ROLE` no longer exists in code, and `V321` removes it from the table checks.
- **Existing grants and limits were removed by migrations** `V319` (`OFFICER`) and `V321` (every
  remaining `GLOBAL_ROLE` row, i.e. `LOGISTICIAN` and `MISSION_MANAGER`). Each deletes every
  `bank_account_view_grant` row and every `bank_account_approval_limit` row (REQ-BANK-041) with
  `GLOBAL_ROLE` row and writes one `bank_audit_event` per removed row with the system as
  actor and `GLOBAL_ROLE:<role>` as details: `BALANCE_VISIBILITY_REVOKED` for a grant,
  `APPROVAL_LIMIT_CLEARED` for a limit (REQ-BANK-012). The one-time cut writes the rows in SQL, so
  `basetool_bank_audit_events_total` counts runtime events only and does not see them.
- **Bank management gains no officer reach.** It keeps only its `BANK_*` rights (REQ-BANK-007). A
  bank manager who also holds a leadership seat has officer reach there like anyone else.
- The fixed audiences above — `CARTEL` for every KRT member, `CARTEL_BANK` for its holder and bank
  staff, `SPECIAL` auto-visible to bank staff, admins, OL members and Bereichsleiter — stay.

**Enforced by:** `OrgUnitBankAccessServiceTest` (no role buckets on a Sonderkonto),
`OfficerCutMigrationTest`, `SonderkontoBucketRetirementMigrationTest` (grants and limits deleted, one
audit row each) · **Code:** `bank/internal/OrgUnitBankSettingsService`, `db/migration/V319`,
`db/migration/V321` · **Related:** REQ-BANK-035, REQ-BANK-041, REQ-SEC-004, ADR-0300

### REQ-BANK-038 — Read-only account drill-in (history + redacted statement)

> **Linked aUEC boundary:** order linkage grants no Bank account/global-custody, unrelated
> history, private-note or audit access. Order financial facts use their own audience; Bank detail
> links still apply Bank authority/redactions (`AuecBankComposition#canSeeAccount` asks
> `BankAccessPolicy`). No staff/approval note is copied into an order projection.

A caller who may view an account (REQ-BANK-035/-037) may open a **read-only copy of the bank-staff
account detail** from the org-unit bank page: the account header, the balance + target, the 30-day
delta, the booking count and the **paginated transaction history** — plus a **Kontoauszug (PDF)**
export. No deposit/withdrawal/transfer/reversal is possible (capabilities are all-false; only the
own-level booking *request* of REQ-BANK-022 remains). The **player-custody ("Halter") column is
redacted**: the backend nulls the holder/counter-holder handles on the booking rows before they cross
the wire, and the statement PDF is rendered without the Halter column. Bank staff keep the full,
non-redacted detail and statement (REQ-BANK-014). Authorization is enforced in the seam, which then
reuses the bank's org-unit-blind read/PDF code; both ArchUnit pins stay green.

> **Amended (2026-07-03, owner decision):** the redaction is now **Halter-only**. The
> deposit/withdrawal counterparty (Einzahler/Empfänger) and the transfer counter-account are
> **shown** to org-unit viewers in the renamed **Quell-/Zielkonto** column (both the read-only history
> and the redacted Kontoauszug — see the REQ-BANK-044 / ADR-0054 amendments); only the holder /
> counter-holder handles stay nulled and the Halter column stays dropped from the PDF. The
> Begründung + Notiz of each booking move out of their own columns into an **expandable per-booking
> sub-row** on both account-detail tables (REQ-BANK-017/-045).
>
> **Amendment (design-system layout):** the drill-in header drops the always-"Aktiv" status pill (the
> page only ever lists active accounts), the facts render as a four-up `kpi-total` grid (balance,
> target with progress bar — or a muted "no target" note —, ±30-day delta, booking count), and the
> responsible-holder/OL visibility controls are quiet per-audience toggles (a `chip--success`
> "granted" badge + a ghost "remove" when granted, an outline "grant" otherwise) rather than a wall of
> filled CTAs. The only filled CTA on the page stays "Ziel speichern" (and the statement modal's "PDF
> herunterladen"). Endpoints, methods, optimistic-lock versions and the `orgUnitBankSettings` /
> `orgUnitBankBookings` swap seams are unchanged.
>
> **Amendment (two-tab layout):** the drill-in body is split into **two tabs** — *Buchungshistorie*
> (the paginated, Halter-redacted history) and *Verantwortung & Sichtbarkeit* (the responsible
> holder's target/visibility/approval-limit settings). The shared **info tiles** (`kpi-total` grid:
> balance, target, ±30-day delta, booking count) sit **above** the tab row and stay visible on both
> tabs. The *Verantwortung & Sichtbarkeit* tab is shown **only to the account's responsible holder /
> manager** (the manage-capable caller, `settings != null`) — **not** to a plain viewer. A viewer who
> is not the responsible holder still sees the **read-only approval-limit display** (REQ-BANK-041
> requires limits be shown read-only to every viewer), but rendered as a plain inline section below
> the info tiles, never as the responsibility tab; with no settings tab the history renders untabbed
> with its own heading. The default-active tab is *Buchungshistorie*. The two swap seams are preserved
> exactly: the facts + settings stay inside the `orgUnitBankSettings` fragment (so a target change
> refreshes the tile) and the history stays its own `orgUnitBankBookings` swap (so paging it never
> re-fetches the settings, and a settings write never resets the history page). A small closure-based
> tab controller re-asserts the active tab on `krt:swapped` so an in-place settings write does not
> bounce the user back to the history tab.
>
> **Amendment (settings tiles):** within the *Verantwortung & Sichtbarkeit* tab the three settings
> areas — **Sichtbarkeit**, **Freigabe-Limits** and **Kontostandsziel** (in that order, the
> fill-to-target goal **last**) — each render as their **own `.hud-box` tile** inside a responsive
> `.oud-settings-grid` (`repeat(auto-fill, minmax(min(540px, 100%), 1fr))`). The 540px track floor is
> wide enough that each tile's widest row stays on **one line**, so the tiles **never cram their
> content**: when two no longer fit side by side they **overflow to the next row** instead — two
> abreast on desktop / ultra-wide (`main` caps at 1600px, so three would force a sub-540px,
> content-wrapping width) and one per row on narrower desktops, tablets and phones. `min(540px, 100%)`
> keeps the lone column from overflowing a phone viewport, and `auto-fill` (not `auto-fit`) keeps the
> trailing Kontostandsziel tile at a single track width rather than stretching it across the row. Each
> tile renders only when its capability is granted (`canSetTarget` / `canConfigureVisibility` +
> `visibilityConfigurable` / the approval-limit editor's `canEdit`), and the grid keeps the
> `org-unit-bank-settings` testid so the `orgUnitBankSettings` swap target and the tests still resolve
> the region.
>
> **Shared fragment, superseding the tab names and the untabbed viewer layout above:** the drill-in
> is built from the shared account-detail fragment (REQ-BANK-017). Every viewer gets a tab bar:
> **„Buchungen (n)"** (default, the chart card and the Halter-redacted history) and a second tab —
> **„Ziel & Sichtbarkeit"** for the manage-capable caller (`settings != null`; the three tiles as
> `.card`s) or **„Konto-Info"**
> for a plain viewer (number, type, org unit, Bereich, status, created). A plain viewer's read-only
> approval limits stand above the tab bar; the KRT ladder card („Freigabe-Stufen", REQ-BANK-047) sits
> in the second tab. The head carries the ghost „Kontoauszug" (when `canExportStatement`) and the CTA
> **„Antrag stellen"**, which opens the booking-request dialog for **this account only** (its source
> list is the drill-in account; deposits for any viewer, withdrawals and transfers when the caller may
> debit it, with the same limit warning as on `/org-unit-bank`) and refreshes `orgUnitBankSettings` on
> success. The last tab is remembered per user (`org_unit_bank_account_tab_<user>`). Endpoints,
> versions, redaction and the swap seams are those described above.

**Enforced by:** `OrgUnitBankAccessServiceTest` (canView gate; bookings redaction; read-only caps), `BankReportServiceTest` (redacted variant omits Halter; both audit `STATEMENT_EXPORTED`), `OrgUnitBankPageControllerMvcTest` (Buchungen + Ziel & Sichtbarkeit for a manager; Buchungen + Konto-Info, no settings, for a plain viewer), `BankAccountDetailPatternRenderTest` · **Code:** `bank/internal/OrgUnitBankAccessService` (`getViewableAccountDetail` / `getViewableAccountBookings` / `exportViewableStatement`), `bank/internal/BankStatementReportService#generateStatement(..., redactHolders)`, `bank/internal/OrgUnitBankAccountDetailDto`, `bank/web/OrgUnitBankController`, frontend `bank/web/OrgUnitBankPageController` + `OrgUnitBankProxyController`, `templates/bank/org-unit-bank-account-detail.html` · **ADR:** [ADR-0043](../adr/0043-bank-account-responsibility-and-visibility.md) · **Issues:** #556

### REQ-BANK-039 — Booking-request eligibility = view eligibility

> **Linked Bank contract** — linked account actions retain Bank admission, limits
> and explicit-actor policy. Authorisation-only uses corresponding debit admission, not the
> unrestricted deposit rule. Ordinary linked source-account admission uses the active org-unit
> context (REQ-ORG-032, REQ-ORDERS-069). REQ-BANK-031 separately defines HOLDER_TRANSFER request/execution;
> it gains no account-owner approval stage. Order roles alone confer no Bank booking grant.

> **Amended by REQ-BANK-042:** the view-eligibility gate below governs **withdrawal and transfer**
> requests only. A **deposit** is exempt — any authenticated user may request a deposit against *any*
> active account (every type, even one they cannot view), with no `canView` / `isRequestCapable`
> gate.

Any caller who may **view** a request-capable account (REQ-BANK-035/-037, `canView`) may raise a
booking request against it — **amending** the prior own-level-oversight gate of REQ-BANK-022/-027.
The request-capable account types are `ORG_UNIT`, `AREA` and `CARTEL` (active only); `SPECIAL` /
`CARTEL_BANK` never receive requests. The widening is deliberate (owner decision) so a member the
responsible holder granted view to (a squadron sub-rank, an all-members grant, a named user) can also
file requests, gated downstream by the approval limits of REQ-BANK-041 rather than by who may request
at all. The bank stays org-unit-blind: eligibility is decided in the `OrgUnitBankAccessService` seam
(`canView`), never in a `Bank*` class.

**Enforced by:** `OrgUnitBankAccessServiceTest` (canView gate replaces own-level on create; a
view-granted member may request), `ArchitectureTest` (`bankClassesMustNotConsultOrgUnitScope`) ·
**Code:** `bank/internal/OrgUnitBankRequestService#createBookingRequest` /
`BankAccessJudgement#isRequestCapable` ·
**ADR:** [ADR-0045](../adr/0045-bank-user-transfers-and-per-account-approval-limits.md) · **Issues:** —

### REQ-BANK-040 — User-initiated transfer requests

> **Linked Bank contract** — linked account transfer represents a real change of
> organisational ownership at the actual same/different custodians, retaining account activity,
> source eligibility, approval and fees. Designated requester delivery and its order timing belong
> to REQ-ORDERS-071/-073/-074; no arbitrary transfer automatically fulfils an order.

A requester may raise a `TRANSFER` booking request from a (source) account they may view to **any
active account** as destination (`bank_booking_request.target_account_id`, V193). The destination is
deliberately *any active account* — including a Sonderkonto or the bank-operating account that the
request mechanism forbids as a **source** (`isRequestCapable` is checked on the source only); this
source/destination asymmetry is intentional (the requester routes money *into* an account, and the
move is still gated by the two confirming parties below). The request is off-ledger and audited like
a deposit/withdrawal request (REQ-BANK-022/-024); on confirmation the bank employee records the
**source and destination holders** and books a real `TRANSFER` through the existing
`BankLedgerService.bookTransfer` path (REQ-BANK-011) — the in-game transfer fee (REQ-BANK-033) and
account/holder legs apply unchanged. Confirming a transfer requires the bank `can_transfer`
capability on the **source** (REQ-BANK-009); it does **not** require the employee to hold a grant on
the destination. The direct-transfer destination-visibility gate (`canSee(destination)`,
REQ-BANK-011) is bypassed for request confirmations — the requester (an authorized source viewer)
already chose the destination, so requiring the *employee's* own destination grant would make a
transfer request to an account they cannot see permanently unconfirmable rather than redacted.

**Enforced by:** `BankBookingRequestServiceTest` (transfer confirm books via `bookTransfer`;
confirmable even when the employee cannot see the destination; capability gate on the source),
`OrgUnitBankAccessServiceTest` (transfer carries its destination) · **Code:**
`bank/api/BankBookingRequestType#TRANSFER`,
`bank/internal/BankBookingRequest#targetAccount`, `bank/internal/BankBookingRequestService` (`create` / `confirm`),
`db/migration/V193`, frontend `templates/bank/org-unit-bank.html` + `bank/bank-requests.html` ·
**ADR:** [ADR-0045](../adr/0045-bank-user-transfers-and-per-account-approval-limits.md) · **Issues:** —

### REQ-BANK-041 — Per-account approval limits & two-step owner approval

> **Linked Bank contract** — apply the corresponding debit approval policy to
> authorisation-only provision, including responsible-holder exemptions and KRT tiers. Final Bank
> confirmation/direct authority remains necessary; in-app approval alone does not enable order
> availability. Preserve ADR-0353's approver-naming attestation and private staff note. No separate
> order approval policy is added.

> **Amended (owner-approved, ADR-0353):** the confirm of a flagged request **stays an attestation**:
> it does not need an approval recorded in the app. But when the request needs approval
> (`requires_owner_approval`), none was recorded (`owner_approval_granted = false`) and the employee
> confirms on the checkbox alone, the bank-internal note (`staffNote`, REQ-BANK-054) **must name the
> approver** — it must be non-blank after trimming, otherwise the confirm answers
> `BANK_APPROVER_NOTE_REQUIRED` (400) and books nothing. With a recorded approval the note stays
> optional. In the confirm dialog the note becomes mandatory on that path and shows the hint
> „Wer hat freigegeben?". `BOOKING_REQUEST_OWNER_APPROVAL_CONFIRMED` is unchanged and carries no
> free text (REQ-AUDIT-001); the note never leaves through the exchange.
>
> **Amended (owner-approved):** the required approver may also **reject** a flagged request instead
> of approving it. „Ablehnen" beside „Freigabe erteilen" in „Anträge an unsere Konten" opens the
> bank's rejection dialog with its mandatory reason and posts to
> `POST /api/v1/bank/org-units/requests/{id}/reject` (`{ reason, version }`). The request flips to
> `REJECTED` with the approver as decider, exactly like a bank employee's rejection (REQ-BANK-023):
> the `BOOKING_REQUEST_REJECTED` audit, the requester's rejection notice with the reason, the
> „Freigabe nötig" notice cleared, and a linked or purpose-bound request decided like any other
> rejection. The approver needs the same right as for the grant (`mayApprove` in the active
> context), the request must still be pending and need approval (400 otherwise), and a stale version
> answers 409. A rejection is not a grant, so the four-eyes rule (REQ-BANK-062) does not bar it.
>
> **Amended by REQ-BANK-042:** approval limits — and the two-step owner approval below — apply to
> **withdrawal and transfer** requests only (money *leaving* an account). A **deposit** is never
> subject to an approval limit: `requires_owner_approval` is always `false` and `applicable_limit`
> always `null` for a deposit, whatever the amount and whoever the requester.
>
> **Amended (owner-approved):** the **missing-limit** semantics are **inverted** on every account that
> supports approval limits (`ORG_UNIT` / `AREA` / `CARTEL`). When **no** limit applies to the requester
> — no per-user limit, no role-tier limit (e.g. KL / `KOMMANDOLEITER`) and no all-members limit — a
> withdrawal/transfer request now **always** requires the responsible holder's approval
> (`requires_owner_approval = true`, `applicable_limit = null`); a **configured** limit still only
> triggers approval **above** its ceiling. Approval is thus the **safe default**: a requester acts
> approval-free only **within a limit explicitly granted** to them (directly or via a role). The
> snapshot computation is `requires_owner_approval = (applicable_limit == null) || amount >
> applicable_limit`. (`CARTEL_BANK` and `SPECIAL` stay non-request-capable, so this never reaches
> them.)
>
> **Amended (owner-approved, ADR-0123) — the responsible holder is exempt.** Approval limits bind
> every requester **except the account's responsible holder** (REQ-BANK-034): the Staffelleiter /
> SK-Leiter of an `ORG_UNIT` account, the Bereichsleiter of an `AREA` account and any OL member on the
> KRT (`CARTEL`) account dispose **freely** over the account they are responsible for. For them
> `requires_owner_approval` is always `false`, `applicable_limit` always `null` and
> `required_approver` always `null` — for **any** amount, whatever limits are configured, and
> **bypassing the KRT amount ladder** (REQ-BANK-047) as well. The exemption is evaluated **before**
> any limit or ladder resolution, so a holder's request never triggers a limit lookup. Rationale: a
> limit is an instrument the holder wields **against third parties**, not against themselves; making
> them counter-sign their own request was a no-op click that only produced noise. The snapshot
> computation therefore reads `requires_owner_approval = !isResponsibleHolder && ((applicable_limit ==
> null) || amount > applicable_limit)`.
>
> **This removes only the *second* signature, not the booking.** The request is still filed `PENDING`
> and still has to be confirmed and booked by a bank employee / the Bankleitung (REQ-BANK-023) — that
> is the step that moves the money and mirrors the in-game booking. What falls away is exclusively the
> two-step owner approval below: the holder's in-app "Freigabe erteilen" and the bank employee's
> mandatory *"Freigabe durch Kontoverantwortlichen erfolgt"* checkbox.
>
> **Amended by REQ-BANK-047/-048 (owner-approved, ADR-0066):** two refinements. (1) **"Alle Mitglieder"
> = the owning org unit, for limits too.** The `ALL_MEMBERS` limit tier now applies **only to an actual
> member of the account's owning org unit** (`currentUserIsMemberOfOrgUnit(owner)`) — the former
> catch-all-for-every-eligible-requester is retired: an outsider holding only an individual view grant
> matches no membership tier and falls through to *approval required* unless they hold their own `USER`
> limit. The new `AREA_MEMBERS` cascade tier (REQ-BANK-048) participates in the same most-permissive
> (maximum) resolution when the caller is anywhere in the Bereich cascade. (2) **The KRT account no
> longer uses per-audience limits at all** — it uses the amount-tiered 3-stage ladder (REQ-BANK-047);
> `configurable(CARTEL)` stays `true` for request-capability, but the per-audience limit editor is
> hidden for it (`audienceLimitsSupported = ORG_UNIT/AREA`), and its display "limit" is the
> bank-employee ceiling `T1`.

Each request-capable account may carry **per-tier approval limits** (`bank_account_approval_limit`,
V193): a whole-aUEC ceiling (>= 0) up to which a tier may request **without** the responsible holder's
explicit approval. The tiers mirror the configurable visibility buckets of REQ-BANK-035 (squadron /
Bereich sub-ranks, all-members, individual users). A **missing** limit for a requester's tier means
the request **always needs the responsible holder's approval** (amended above — approval is the safe
default; the pre-amendment "missing = unlimited" behaviour is retired). The limit a requester is
subject to is resolved **at request creation** in the seam: **the account's responsible holder is
exempt outright** (amended above — no limit binds them, no ladder, no approver); otherwise an
individual-user limit **wins outright** (it is returned before any other tier is examined, so an
individual limit may also *lower* a requester below their role ceiling); otherwise the **maximum
across every membership tier the requester actually matches** — the role buckets they hold on the
owning unit, the `AREA_MEMBERS` cascade, and `ALL_MEMBERS`; otherwise **none applies and approval is
required**. The tiers are **maxed, not ranked**: a Kommandoleiter who is a member of the owning unit
matches both `MEMBERSHIP_ROLE` and `ALL_MEMBERS` and receives the *larger* of the two, so the
all-members value acts as a **floor** under every role tier rather than as a fallback below them.
`ALL_MEMBERS` binds **only an actual member of the account's owning org unit** — hence its UI label
**"Alle Mitglieder der Org-Einheit"** (`bank.approvalLimit.tier.allMembers`, a key of its own: the
visibility editor's `ALL_MEMBERS` bucket carries the plain "Alle Mitglieder" label wherever it means
*all KRT members* — a `SPECIAL` account — and the two must not share a string. Since the REQ-BANK-035
amendment the visibility bucket picks the org-unit wording on `ORG_UNIT`/`AREA` accounts from its own
third key, so the labels now agree wherever the audiences do). An outsider
holding only a per-user view grant is request-eligible (REQ-BANK-039) but matches no membership
tier, so they fall through to *approval required* unless they hold their own `USER` limit.
(Resolution mirrors the visibility model's
grantee set.) The result is **snapshotted** onto the request
(`requires_owner_approval`, `applicable_limit`) so the org-unit-blind confirm path only reads the
boolean.

**Who configures limits — and where:** the account's responsible holder (REQ-BANK-034), **bank
management** and **admin** — never a plain bank employee. The Bankleitung's right does not read the
active-org-unit pin; an admin's does, although the role hierarchy makes every admin a Bankleitung:
pinned to a unit, an admin configures the limits of that unit's account only (REQ-ORG-032).
Configuration happens **exclusively on the
org-unit bank settings surface** (the *Ziel & Sichtbarkeit* tab — *Verantwortung & Sichtbarkeit*
until 2026-10-03 — of the org-unit account-detail page, alongside the visibility settings). The **bank-staff account-detail page**
(`/bank/accounts/{id}`) shows limits **read-only to every viewer**, including management/admin — it
never offers the editor: the backend assembles that surface's limits with `canEdit = false`
unconditionally (`BankAccountService#getAccountDetail`). Limits are thus shown read-only in both
account-detail surfaces to everyone who may open them, and set/cleared only in the org-unit bank.
**"Every viewer" explicitly includes a plain Bankmitarbeiter** — they book against exactly these
ceilings, so the box carries **no management-only gate** on that surface, and it renders as its
**own always-visible tile** above the collapsible Konto-Info panel rather than nested inside it
(amending the REQ-BANK-017 placement): the Konto-Info tile is `hidden` by default and re-collapses
on every `accountBody` swap, which buried the one figure the employee needs behind a click they had
no reason to make. On the shared account-detail fragment Konto-Info is a tab, and the
limits tile stands between the KPI tiles and the tab bar, visible on both tabs.
Setting/clearing a limit is audited (`APPROVAL_LIMIT_SET` / `APPROVAL_LIMIT_CLEARED`).

**Two-step approval.** When a request exceeds the requester's limit — **or when no limit applies to
the requester at all** (amended) — it is flagged `requires_owner_approval`; the requester sees a live
warning that it must be approved first. **A request by the account's responsible holder is never
flagged** (amended, ADR-0123), so neither step below runs for them and the request modal shows no
warning. (1) The
responsible holder may **grant approval in-app** from the „Anträge an unsere Konten" tab — the requests
raised against the accounts they are responsible for — recorded as `owner_approval_granted` (with
who/when) and audited (`BOOKING_REQUEST_OWNER_APPROVAL_GRANTED` / `…_REVOKED`) — or reject the
request there with a reason (amended above). (2) The bank employee
sees an explicit warning in the confirmation dialog and must tick a mandatory
**"Freigabe durch Kontoverantwortlichen erfolgt"** checkbox (pre-filled when (1) happened) before the
request can be confirmed; ticking it is audited (`BOOKING_REQUEST_OWNER_APPROVAL_CONFIRMED`). A
flagged request cannot be confirmed without the checkbox (`BANK_OWNER_APPROVAL_REQUIRED`, 409).
Without step (1) the Notiz Bankmitarbeiter must name who approved (`BANK_APPROVER_NOTE_REQUIRED`,
400; ADR-0353).

**Queue markers (`/bank/requests`).** A flagged request carries a second chip next to its status: a
success chip **"Freigegeben"** once the holder granted approval in-app, otherwise the status-neutral
**"Über Limit"** marker — warning-toned while the request is `PENDING`, muted once it is decided. The
marker is deliberately *not* a "Freigabe nötig" call to action: a confirmed request whose approval
came from the employee checkbox alone (step (2) without step (1)) keeps `owner_approval_granted =
false` forever, so an action-worded chip would still demand an approval that is long settled. The
queue's last column is headed **"Entscheidung"** rather than "Aktionen" for the same reason — it holds
the confirm/reject buttons only while the request is `PENDING` and otherwise names the decider.
While such a request is still `PENDING` and the
approval is open, the queue shows instead where it waits — a warning chip „→ <approver>" at the amount
and „wartet auf <approver>" in the decision column (approver = Kontoverantwortliche, Bankleitung or
Organisationsleitung, from `requiredApprover`; a missing value reads as Kontoverantwortliche), with
the employee's attested confirm in the row's ⋯ menu (REQ-BANK-023). „Über Limit" (muted) marks only
a decided request whose approval never came in-app; „Freigegeben" is as above.

**The approver sees the Begründung too ("Anträge an unsere Konten", formerly "Fremde Anträge").** Each row of the approval tab carries the
same **expandable Begründung + Notiz sub-row** as the bank-staff queue (REQ-BANK-023/-045): a leading
chevron on rows that have either field, revealing an indented detail row with Begründung first. This
is not cosmetic parity — the approver is the one *deciding*, and on a `CARTEL` / `CARTEL_BANK` /
`SPECIAL` account the Begründung is the **mandatory** reason for the outflow (REQ-BANK-045), so
approving without it visible would mean signing off blind. It reuses the document-delegated
`bank-row-expand` handler and the account-detail chevron pattern; no new endpoint, JS module or i18n
key. The detail id is prefixed `ou-foreign-req-` because a responsible holder who raised the request
themselves sees that request in **both** tables of `/org-unit-bank` ("Meine Anträge" and "Anträge
an unsere Konten"), and a shared `bank-req-<id>` would let one row's chevron toggle the other's
sub-row.

**„Laufende Anträge" — the approval path on the Konten tab.** *Added 2026-10-03 (website overhaul
phase 3).* Below the account list, `/org-unit-bank` lists every **pending** request that is the
caller's own or awaits the caller's approval (the union of „Meine Anträge" and „Anträge an unsere
Konten", de-duplicated, newest first; the section is absent when there is none). Each row shows the
type chip, „Einzahler → Konto" / „Konto → Empfänger" / „Konto → Zielkonto" with the Begründung (else
the Notiz) under it, the signed amount, and the **approval path** as a step chain: „Eingereicht", then
— only when the request needs an owner approval — the required approver („Kontoverantwortliche",
„Bankleitung" or „Organisationsleitung", falling back to „Freigabe" when the request names none), then
„Bank". Done steps are green, the step the request waits on is bold, later steps are muted; a granted
approval completes the approver step, so the bank's confirmation becomes current. The chain is
derived in the frontend from the request's `requiresOwnerApproval` / `requiredApprover` /
`ownerApprovalGranted` / `status` (`BankRequestSteps`); no new endpoint, field or audit event.

**„Freigabe nötig" — the approver is told (REQ-NOTIF-033, ADR-0353).** A flagged request tells its
required approver, and only them, that their approval is needed: the responsible holders over the
limit, the Bankleitung on the middle KRT band, the OL above `T2` — never the requester. For them this
notice replaces the generic „Neuer Buchungsantrag"; it clears on the approval, the rejection, the
cancellation and the confirmation, comes back when the approval is revoked, is re-decided by a
correction (REQ-BANK-056) and moves with a change of responsible holder (REQ-NOTIF-023). The KRT
account's responsible holders, the OL, get no generic notice for its requests. The requests carrying
the notice for a member are exactly those waiting for that member's approval.

The two approval acts (holder in-app grant, employee checkbox) are on **different surfaces seen by
different users**, so they are outside the same-surface peer-sync scope (REQ-FE-010 live multi-user
is Mission-only). An out-of-band grant/revoke bumps the request's `@Version`; an already-open
bank-staff queue still carrying the pre-grant version 409s with `OPTIMISTIC_LOCK` on the next
confirm and recovers on reload — this cross-user 409→reload is the **accepted** behaviour per the
project concurrency rules, not a defect.

**Enforced by:** `OrgUnitBankAccessServiceTest` (limit resolution incl. the all-members ceiling
applying to a non-member per-user view-grant holder; `canConfigureApprovalLimits` matrix —
holder/management/admin yes, employee/member no; set/clear audit; grant/revoke owner approval and
the approver's rejection (`rejectAsApprover_*`), incl. a non-responsible-holder being refused; **the no-limit case always flags approval**,
`createBookingRequest_withdrawalNoLimit_alwaysFlagsRequiresOwnerApproval`; **the responsible holder
is exempt** — `createBookingRequest_byResponsibleHolder_needsNoApproval` (no limit lookup happens at
all), `createBookingRequest_byResponsibleHolderAboveConfiguredLimit_stillNeedsNoApproval` and
`createBookingRequest_krtByOlMember_bypassesAmountLadder`),
`BankBookingRequestServiceTest` (snapshot at create;
the approver's rejection flips `REJECTED` and refuses an unauthorized caller, a stale version and a
request that needs no approval, `rejectAsApprover_*`;
confirm gate 409 + audit; pre-fill is UI-only; the attested confirm without an approver note is
400 and books nothing, `confirm_attestedOverLimitWithoutApproverNote_isRefusedAndBooksNothing`, a
recorded approval keeps the note optional,
`confirm_overLimitWithRecordedApproval_booksWithoutApproverNote`), `DomainProblemContractTest`
(`BANK_APPROVER_NOTE_REQUIRED` wire contract), `GlobalExceptionHandlerTest` and
`BankRequestQueuePageControllerMvcTest` (frontend message and the „Wer hat freigegeben?" hint),
`OrgUnitBankControllerTest`, `OrgUnitBankPageControllerMvcTest` (an open approval offers both
„Freigabe erteilen" and „Ablehnen", `orgUnitBank_openApprovalOffersGrantAndReject`),
`BankAccountServiceTest` (the bank-staff detail surface assembles limits read-only — `canEdit`
forced `false` even for management,
`getAccountDetail_assemblesApprovalLimitsReadOnlyEvenForManagement`),
`BankAccountDetailLimitsMvcTest` (the read-only box renders for `BANK_EMPLOYEE` and for
`BANK_MANAGEMENT` alike, outside the collapsed Konto-Info tile, and survives the `accountBody`
swap) · **Code:**
`bank/internal/BankAccountApprovalLimit`,
`bank/internal/BankAccountApprovalLimitRepository`, `bank/internal/BankApprovalLimitService`,
`bank/internal/OrgUnitBankAccessService` (resolution + authorization), `bank/internal/OrgUnitBankApprovalLimitService`
(upsert/clear + audit), `bank/internal/BankBookingRequestService`,
`bank/internal/BankRequestRejection` (the rejection both the bank and the approver record),
`bank/internal/BankOverLimitConfirmGate` (the confirm gate: checkbox and approver note),
`db/migration/V193`, frontend
`templates/bank/fragments/bank-approval-limits.html` + `bank/org-unit-bank.html` + `bank/bank-requests.html` +
`bank/fragments/bank-reject-modal.html` (the rejection dialog both surfaces share) +
`static/js/bank/bank.js` (the `data-exempt` short-circuit in the live warning) ·
**ADR:** [ADR-0045](../adr/0045-bank-user-transfers-and-per-account-approval-limits.md),
[ADR-0123](../adr/0123-responsible-holder-exempt-from-approval-limits.md),
[ADR-0353](../adr/0353-an-over-limit-confirm-stays-an-attestation-that-names-the-approver.md) ·
**Issues:** #3115, #3152

### REQ-BANK-042 — Unrestricted deposit requests (any user, any active account, no limit)

> **Linked Bank contract** — internal order-originated deposit requests may be
> recorded on behalf of their actual registered/accountless depositor. Keep active-account/no-limit
> admission and Bank confirmation, with authenticated requester separate from depositor. This
> scopes the requester-is-depositor baseline below; connected-client payloads and anonymous
> surfaces are not expanded.

> **Amended by REQ-BANK-043:** a deposit request (like a direct deposit) may additionally carry a
> split that distributes a percentage of the gross across all active squadron accounts. The
> percentage is snapshotted on the off-ledger request and resolved into concrete legs at
> confirmation; it never makes a deposit approval-limited. Withdrawals/transfers never carry a split.

A **deposit** booking request is the one movement kind a requester cannot abuse — it only *adds*
money to an account, and nothing moves until a bank employee confirms receipt in-game
(REQ-BANK-023). It is therefore deliberately unrestricted (owner decision), **amending**
REQ-BANK-039 and REQ-BANK-041 for deposits only:

- **Any authenticated user** may raise a deposit request against **any `ACTIVE` account** — every
  type, including `SPECIAL` and `CARTEL_BANK`, and accounts the requester may not even view. The
  `canView` view-eligibility gate (REQ-BANK-039) and the request-capable-type restriction
  (`isRequestCapable`) do **not** apply to deposits; only the account-active guard
  (`BANK_ACCOUNT_CLOSED`) remains, and a deposit must carry no destination account.
- **No approval limit applies.** A deposit is never flagged `requires_owner_approval` and carries no
  `applicable_limit`, whatever the amount and whoever the requester — the per-tier limits of
  REQ-BANK-041 govern only money *leaving* an account (withdrawals/transfers). The limit rows are
  not even consulted for a deposit.

Withdrawals and transfers are **unchanged**: still gated by `canView` + `isRequestCapable`
(REQ-BANK-039), restricted to `ORG_UNIT` / `AREA` / `CARTEL`, and subject to the per-tier approval
limits (REQ-BANK-041). The carve-out lives entirely in the `OrgUnitBankAccessService` seam, so the
bank stays org-unit-blind (REQ-BANK-008): the deposit branch of `createBookingRequest` consults
neither an org-unit scope service nor the limit rows. The org-unit bank page reflects this — the request
CTA + modal are shown whenever any active account exists, the (merged) source picker lists every
active account for a deposit but narrows to the caller's request-capable accounts for a
withdrawal/transfer, and no approval-limit warning is shown for a deposit.

**Acceptance**

- [x] A deposit request against an account the caller cannot view — including a `SPECIAL` /
  `CARTEL_BANK` account — succeeds (`PENDING`, audited `BOOKING_REQUEST_CREATED`), while a
  withdrawal/transfer on the same account is still rejected (`canView` / `isRequestCapable`).
- [x] A deposit request is never flagged `requires_owner_approval` and resolves no
  `applicable_limit`, regardless of amount or configured limits; the limit rows are not consulted.
- [x] A deposit request against a `CLOSED` account is rejected `BANK_ACCOUNT_CLOSED`; a deposit must
  carry no destination account.
- [x] The org-unit bank page shows the request CTA whenever an active account exists; the deposit
  source picker offers every active account and shows no approval-limit warning, while the
  withdrawal/transfer source picker stays limited to the caller's request-capable accounts.

**Enforced by:** `OrgUnitBankAccessServiceTest` (deposit on unviewable / `SPECIAL` account succeeds
without consulting oversight scope or the limit rows; deposit never flags approval; destination
rejected), `OrgUnitBankPageControllerMvcTest` (deposit picker lists all active accounts; CTA shown),
`ArchitectureTest` (`bankClassesMustNotConsultOrgUnitScope`), e2e `BankOrgUnitRequestsE2eTest` ·
**Code:** `bank/internal/OrgUnitBankRequestService#createBookingRequest`, `bank/web/OrgUnitBankController`,
frontend `bank/web/OrgUnitBankPageController`, `templates/bank/org-unit-bank.html`, `static/js/bank/bank.js` ·
**ADR:** [ADR-0045](../adr/0045-bank-user-transfers-and-per-account-approval-limits.md) (amendment) ·
**Issues:** —

### REQ-BANK-043 — Split deposit across squadron accounts

A deposit — both the direct bank-staff booking (REQ-BANK-004) and the confirm-before-post deposit
request (REQ-BANK-042) — may optionally **distribute a percentage of the gross evenly across all
active squadron accounts**, crediting the named account only the remainder (owner request). The
option is a single checkbox plus one whole-percent `P` (1–100); it is **deposit-only** (money
entering the bank) and never applies to a withdrawal or transfer.

- **Squadron accounts** = `ORG_UNIT` accounts whose owning org unit is a `SQUADRON`
  (`OrgUnitKind.SQUADRON`), `ACTIVE` only. SK / AREA / CARTEL / CARTEL_BANK / SPECIAL accounts are
  never split targets. The **named account is excluded** from the distribution set (even when it is
  itself a squadron account): it only ever receives the remainder. The enumeration reads the
  `org_unit.kind` via `OrgUnit#getKind()` (an owner *label*, not a scope), so the bank stays
  org-unit-blind (REQ-BANK-008) — no org-unit scope service, both ArchUnit pins green.
- **Math (whole-aUEC, REQ-BANK-005).** `slice = round(gross × P / 100)` (HALF_UP, whole). The slice
  is split across the `N` squadron accounts with the **largest-remainder** rule: `base = floor(slice
  / N)`, and the leftover `slice − base·N` aUEC go one each to the first accounts by ascending id, so
  the per-account amounts are as even as possible, stay whole and sum to the slice exactly. The named
  account is credited `gross − slice`. Every account leg plus the named leg sums to the gross.
  Zero-amount legs are dropped (a 100 % split books no named leg; a slice smaller than `N` credits
  only the first `slice` accounts).
- **Ledger shape (amends REQ-BANK-004).** A split deposit is **one** `DEPOSIT` transaction with
  **one positive account leg per credited account** (the named remainder + each squadron share) and
  a **single** positive holder leg over the whole gross — the money physically landed once with one
  custodian (REQ-BANK-003); the split is a pure account-side allocation. Deposits are fee-free
  (REQ-BANK-033), so no fee applies. All affected accounts are pessimistically locked in ascending id
  order (the global lock order, REQ-BANK-006/-011/-013), so the fan-out cannot deadlock.
- **Authorization (unchanged).** A direct split deposit needs `BANK_EMPLOYEE` + `can_deposit` on the
  **named** account (REQ-BANK-009) — crediting the squadron accounts needs no further grant, because
  a deposit only adds money (the same rationale as the unrestricted deposit *request* of
  REQ-BANK-042). The request variant follows REQ-BANK-042 (any authenticated user, any active
  account, no approval limit; the split never makes a deposit approval-limited).
- **Request variant (amends REQ-BANK-042).** A deposit request snapshots `split_enabled` +
  `split_percent` on the off-ledger row (V196); the concrete per-squadron legs are (re)computed at
  **confirmation** against the squadron accounts active **then**, exactly like the approval-limit
  snapshot of REQ-BANK-041. The bank employee sees the split in the confirm modal before booking.
- **Failures (409).** `BANK_SPLIT_NO_TARGETS` when no active squadron account remains to distribute
  to (none exists, or the only one is the named account); `BANK_SPLIT_TOO_SMALL` when the slice
  rounds below 1 aUEC.
- **Audit (REQ-BANK-012, REQ-AUDIT-001).** One summarizing `DEPOSIT_SPLIT_BOOKED` event per split
  transaction — the `WIPE_RESET_EXECUTED` precedent (one event for a multi-account transaction, not
  one per leg); the PII-free details carry the gross, holder handle, percentage and target count
  (the holder handle is the same datum the plain `DEPOSIT_BOOKED` detail already records).
- **Integrity (amends REQ-BANK-020).** A split `DEPOSIT` carries `N` positive account legs summing
  to the gross against one holder leg of the gross; it is a `DEPOSIT`, so the
  transfer/holder-transfer zero-/`−fee`-sum invariants do not apply, and a reversal mirrors all its
  legs generically (REQ-BANK-004). It still carries exactly one audit row, so the
  audit-row-per-transaction sweep is unaffected.
- **Frontend (REQ-FE-001…010).** The deposit modal (bank staff) and the deposit-request modal
  (org-unit page) gain the checkbox + percentage + a live "slice / remainder" preview; the bank-staff
  confirm modal shows the split before booking. The split is submitted through the existing
  `krtFetch` deposit/request writes; the pages where these actions happen do not display the other
  squadron accounts' balances, so the standard in-place fragment swap covers every derived UI on the
  acting page (a separately-open dashboard refreshes on its own next load — cross-page peer sync is
  Mission-only, REQ-FE-010).

**Acceptance**

- [x] A split deposit books one `DEPOSIT` transaction crediting `gross − slice` to the named account
  and the slice evenly across the active squadron accounts (largest-remainder), with one holder leg
  over the gross; the legs sum to the gross.
- [x] The named account is excluded from the distribution even when it is a squadron account; a
  100 % split books no named leg.
- [x] `BANK_SPLIT_NO_TARGETS` / `BANK_SPLIT_TOO_SMALL` are returned (409) for the no-target /
  rounds-to-zero cases.
- [x] A deposit request snapshots the percentage and resolves the legs at confirmation; a
  withdrawal/transfer request rejects a split (DTO + V196 CHECK).
- [x] One `DEPOSIT_SPLIT_BOOKED` audit row per split transaction; it appears in the admin viewer's
  Bank event-type filter with DE/EN labels.

**Enforced by:** `BankLedgerSplitDepositTest` (split distribution, largest-remainder, exclude-named,
100 %, no-targets, too-small, single holder leg), `BankBookingRequestServiceTest` (split request
snapshot + confirm books a split), `OrgUnitBankAccessServiceTest` (deposit request carries the split)
· **Code:** `bank/internal/BankLedgerService#bookSplitDeposit`,
`bank/internal/BankDepositRequest`, `bank/internal/CreateBankBookingRequest`,
`bank/internal/BankBookingRequest`, `bank/internal/BankAccountRepository#findByTypeAndStatusOrderById`,
`bank/internal/BankAuditEventType#DEPOSIT_SPLIT_BOOKED`, `db/migration/V196`, frontend
`templates/bank/bank-account-detail.html` / `bank/org-unit-bank.html` / `bank/bank-requests.html`,
`static/js/bank/bank.js` · **Issues:** —

### REQ-BANK-044 — Deposit/withdrawal counterparty (Einzahler / Empfänger + org unit)

> **Linked Bank contract** — linked direct/requested deposits and withdrawals keep
> the actual registered or named accountless Kartell counterparty separate from requester/recorder
> and registered Bank custodian. Preserve explicit identity and applicable unit validation. Entering
> a request for somebody else does not make its recorder the factual payer. Bank-holder
> prerequisites remain unchanged.

A deposit and a withdrawal each record only the **holder** — the bank custodian who physically
received the money in (deposit) or paid it out (withdrawal). They do **not** record the *external
party* on the far side: who handed the money in (the **Einzahler**) or who received the payout (the
**Empfänger**), and which org unit they belong to. This requirement adds an optional
**counterparty** to deposits and withdrawals so the account history, the Kontoauszug PDF and the
admin audit log answer "von wem / an wen" the payment went. The counterparty is a distinct dimension
from the holder (a custodian receives a member's deposit; the depositing member is the counterparty)
and is captured on the **transaction header** (V197: `counterparty_user_id` FK `app_user`
`ON DELETE SET NULL`, plus deletion-proof `counterparty_handle` / `counterparty_org_unit_name`
snapshots and a `counterparty_org_unit_id` FK `org_unit`), set once at insert — the append-only
ledger contract (REQ-BANK-004) is unaffected. A **split** deposit (REQ-BANK-043) records the
counterparty on its single header too.

Design (owner-confirmed): the counterparty is a **tool user** (no free-text), selected from the
shared `GET /api/v1/users/lookup` picker; its **org unit is picked at booking** from the user's own
direct memberships across **all four kinds** (Staffel + SK + Bereich + OL —
`GET /api/v1/org-units/members/{id}/memberships?allKinds=true`), auto-preselected when the user has exactly one,
blank when none — membership is multi, so it must be chosen. Both fields are **optional**. The
backend validates the chosen org unit is one of the counterparty's memberships (else 400) and
snapshots its name via the `OrgUnitMembershipQueryService.listDirectMembershipOptions` seam (kind-safe, no
polymorphic org-unit load). This stays org-unit-blind for **authorization** (REQ-BANK-008): the org
unit is used only to *record* a snapshot, never to gate a booking; `BankSecurityService` and every
bank gate are untouched. The `/lookup` and `/memberships` gates are widened to admit
`BANK_EMPLOYEE` (a bank employee need not hold any org-role) at both the URL and method layer.

Account↔account **transfers** are unchanged — they already record from/to account + from/to holder.
A single **"Gegenseite"** column unifies "the other side" on both PDFs (counterparty for
deposit/withdrawal, counter-account for a transfer), which also fixes the statement PDF's prior
omission of the transfer counter-account. The counterparty is **player-identifying**, so it is
**redacted** alongside the holder on the member-facing surfaces (REQ-BANK-038): the redacted
Kontoauszug omits the Gegenseite column and the org-unit read-only history nulls the counterparty.
Booking **requests** (REQ-BANK-023): a confirmed deposit/withdrawal records the **requester** as the
counterparty user (for a deposit request the requester *is* the depositor, REQ-BANK-042) together
with their **deterministic primary org unit** — the requester is not present to pick, so the primary
membership (name-sorted primary Staffel, or a leader's Bereich/OL) is recorded, null when they have
none. The audit detail names the counterparty handle + org-unit name (both system identifiers, not
user free text) and sets the structured `target_user_id` on `DEPOSIT_BOOKED` / `WITHDRAWAL_BOOKED`
(REQ-BANK-012) — no new event type.

> **Amended (2026-07-03, owner decision — see the [ADR-0054](../adr/0054-bank-transaction-counterparty.md)
> amendment):** the counterparty is **no longer redacted** on the member-facing org-unit surfaces —
> only the aUEC-custody **Halter** is (REQ-BANK-038). The org-unit read-only history keeps
> `counterpartyHandle`/`counterpartyOrgUnitName`, and the member-facing redacted Kontoauszug **keeps**
> the "other side" column (dropping only the Halter column). That unified column is **renamed**
> "Gegenseite"/"Gegenpartei" → **"Quell-/Zielkonto"** on both account-detail tables and in both PDFs
> (the `pdf.bank.col.counterparty` label becomes `QUELL-/ZIELKONTO`); on the tables it shows a
> transfer's counter-account with a direction arrow (→ to / ← from) or the deposit/withdrawal
> counterparty, unified exactly as the PDFs already do. The **Begründung + Notiz** move out of their own
> columns into an **expandable per-booking sub-row** (REQ-BANK-017/-045), reason first.
>
> **Account-detail tables:** on both account-detail tables the column is headed
> **„Gegenpartei"** (`bank.booking.party`; the PDFs keep „Quell-/Zielkonto") and shows the same
> content — the counter-account with its direction arrow for a transfer, else the counterparty with
> its unit — with Begründung, Notiz and Notiz Bankmitarbeiter as sub-lines under it instead of an
> expandable sub-row (REQ-BANK-017).
>
> **Amended (2026-07-05, #994, owner-approved — supersedes the "tool user, no free-text" clause of the
> [ADR-0054](../adr/0054-bank-transaction-counterparty.md) amendment; closes spec Open question #5):**
> a deposit/withdrawal counterparty may now also be an **external party without a basetool account**,
> recorded as a **free-text name**. The Kontobewegung modal's counterparty block gains a "kein
> Tool-Account" toggle: off (default) is the unchanged registered-user path; on swaps the
> `/users/lookup` picker for a free-text **`counterpartyExternalName`** input and **widens the unit
> picklist to every active org unit** (`GET /api/v1/org-units/active-all-kinds`, all four kinds) with
> the **membership check skipped** — there is no linked user. Server-side, `counterpartyUserId` and
> `counterpartyExternalName` are **mutually exclusive** (both → 400); an external counterparty stores
> the free-text name in the **`counterparty_handle` snapshot with `counterparty_user_id` NULL**, and
> its org unit — any active one — in the existing `counterparty_org_unit_id` + name snapshot (resolved
> via `OrgUnitMembershipQueryService.listAllActiveOrgUnitOptionsAllKinds`, still org-unit-blind for
> authorization). The snapshot columns are reused (no new column); **V205 relaxes the V197 check
> constraint** so the *handle* is the presence marker (registered handle **or** external name) and the
> user FK is optional (previously the constraint tied the handle 1:1 to the user id).
> The audit detail records the external name + unit as **snapshot labels only** and leaves
> `target_user_id` **null** (REQ-BANK-012 — a counterparty label is a system snapshot, not the
> free-text note/justification the details-payload rule forbids). Only a **Bank Employee** records it
> (the staff who already book deposits/withdrawals); external **Halter** stay out of scope. New
> `bank.field.counterparty.external*` i18n keys (DE/EN); `openapi.json` regenerated
> (`counterpartyExternalName` on the deposit/withdrawal request DTOs).

**Acceptance**

- [x] A deposit/withdrawal naming a counterparty stamps `counterparty_user_id` + handle snapshot on
  the header; a chosen org unit is validated to be one of that user's memberships (else 400) and its
  name snapshotted; transfers/holder-transfers/reversal/wipe leave every counterparty column null.
- [x] The `DEPOSIT_BOOKED` / `WITHDRAWAL_BOOKED` audit row carries the counterparty as
  `target_user_id` and names the handle + org unit in its detail; a booking without a counterparty
  leaves both null.
- [x] The account-detail history and both PDFs show the counterparty in the **Quell-/Zielkonto**
  column; it is shown to org-unit members too — only the aUEC-custody Halter is hidden from them
  (amended: previously the counterparty was redacted like the holder).
- [x] A confirmed deposit/withdrawal **request** records the requester as the counterparty user plus
  their deterministic primary org unit (null when the requester has no membership).
- [x] ([#994](https://github.com/krt-profit/basetool/issues/994)) An **external** counterparty is booked as a free-text `counterpartyExternalName` +
  **any** active org unit (membership check skipped), snapshotting the name with
  `counterparty_user_id` NULL and a null audit `target_user_id`; supplying both a registered user and
  an external name is a 400; the registered-user path (incl. the membership 400) is unchanged.

**Enforced by:** `BankLedgerServiceTest` (header snapshot, org-unit-membership validation, external
free-text name + any-org-unit + null user/target + both-set 400, audit
target + detail, transfers leave it null), `BankReportServiceTest` (Quell-/Zielkonto column in the
full and the redacted statement), `OrgUnitBankAccessServiceTest` (counterparty kept, Halter nulled
for org-unit viewers), `OrgUnitMembershipQueryServiceTest` (`listDirectMembershipOptions` spans all four kinds; primary
resolution), `BankBookingRequestServiceTest` (confirmed request records the requester + their primary
org unit), `MemberMembershipControllerTest`/`UserMembershipsSecurityTest` (`allKinds` delegation; `BANK_EMPLOYEE`
reaches `/memberships`) · **Code:**
`bank/internal/BankTransaction`, `model/dto/request/Bank{Deposit,Withdrawal}Request`, `bank/internal/BankLedgerService`
(`resolveCounterparty`), `bank/internal/BankBookingRequestService`,
`orgunit/api/OrgUnitMembershipQueryService#listDirectMembershipOptions`, `bank/internal/BankBookingRow`,
`bank/internal/BankPostingRepository`, `bank/internal/BankBookingDto`, `service/Bank{Statement,Management}ReportService`,
`bank/internal/OrgUnitBankAccessService#redact`, `orgunit/web/MemberMembershipController`, `bank/web/BankMemberSearchController`, `app/api/SecurityConfig`,
`db/migration/V197`, `db/migration/V205` (#994 constraint relax),
`orgunit/api/OrgUnitMembershipQueryService#listAllActiveOrgUnitOptionsAllKinds` (#994),
frontend `bank/web/BankPageController`, `bank/web/BankRequestQueuePageController`,
`identity/web/UserProxyController`, `templates/bank/fragments/bank-counterparty.html` (#994),
`templates/bank/fragments/bank-movement-modal.html`, `templates/bank/bank-account-detail.html`,
`static/js/bank/bank.js` · **ADR:** [ADR-0054](../adr/0054-bank-transaction-counterparty.md) (amended by
[#994](https://github.com/krt-profit/basetool/issues/994)) · **Issues:**
[#994](https://github.com/krt-profit/basetool/issues/994)

Registered counterparty identity and selected direct-membership snapshots are resolved by one
`RegisteredCounterpartyResolver` shared by request and direct-ledger writes. Request-only
withdrawal restrictions and direct-booking external-name validation remain at their callers.
Statement and management PDFs use `BankPdfFormat.counterpartyCell` for deposits, withdrawals,
transfers and anonymised identities; holder visibility and access gates remain unchanged.

### REQ-BANK-045 — Conditional Begründung (justification) on withdrawals & transfers

A **withdrawal** or **account↔account transfer** — both the direct bank-staff booking and the
confirm-before-post **request** — carries an optional free-text **Begründung** (`justification`,
`VARCHAR(500)`, V198), a sibling of the existing `note` captured **only** for these two debit kinds (a
**deposit never** captures one — it is neither shown nor stored, REQ-BANK-042). The field is
**required** (service-enforced, not a DB CHECK — the rule depends on the source account's *type*) when
the debited account is one of the cartel-wide accounts whose outflow needs an explicit reason — the
**KRT** account (`CARTEL`), the **bank's own** account (`CARTEL_BANK`) and every **Sonderkonto**
(`SPECIAL`) — and **optional** for `ORG_UNIT` (Staffel/SK) and `AREA` (Bereich) accounts (where the
note is likewise optional). The predicate is `BankAccountType.requiresDebitJustification()`; a blank
justification on a mandating account is rejected with **409 `BANK_JUSTIFICATION_REQUIRED`** at every
debit entry point (`BankLedgerService.bookWithdrawal` / `bookTransfer` and the request
`BankBookingRequestService.create`), surfaced inline at the `justification` field (frontend
`CODE_FIELD`).

The justification is **persisted** on the append-only ledger header (`bank_transaction.justification`)
and the off-ledger request (`bank_booking_request.justification`), **carried request → confirmation**
onto the booking, and **displayed everywhere the note is** — the account-detail booking history, the
account-statement PDF and the management-export PDF (a dedicated column carved out of the wide note
column so no other column narrows). It is **not** player-identifying, so — unlike the holder and the
counterparty — it is **kept** on the member-facing redacted Kontoauszug and the org-unit read-only
history (REQ-BANK-038), exactly like the note. Per REQ-BANK-012 it is **never** written into the audit
`details` payload (no user free text / no PII in audit details); it lives only as business data on the
transaction/request. Adding it introduces **no** new `AuditEventType` — it is a field on existing
movements (`WITHDRAWAL_BOOKED` / `TRANSFER_BOOKED` / `BOOKING_REQUEST_CREATED` / `…_CONFIRMED`), not a
new audited activity.

**Acceptance**

- [x] A withdrawal/transfer (direct booking **and** request) leaving a `CARTEL` / `CARTEL_BANK` /
  `SPECIAL` account with a blank justification is rejected with `BANK_JUSTIFICATION_REQUIRED`; the same
  from an `ORG_UNIT` / `AREA` account succeeds with a null justification.
- [x] A non-blank justification is persisted on the ledger transaction and the request, carried onto
  the booking at confirmation, and rendered in the booking history and both PDFs.
- [x] A deposit never captures, stores or shows a justification.
- [x] The justification survives the member-facing redaction (it is not player-identifying) and is
  never placed in the audit `details` payload.

**Enforced by:** `BankLedgerServiceTest` (direct withdrawal from a mandating account rejected when
blank, persisted when present), `BankBookingRequestServiceTest` (request rejected/optional/persisted by
source-account type), `OrgUnitBankAccessServiceTest` (justification kept through redaction),
`BankReportServiceTest` (statement renders it), frontend `BankAccountDetailFragmentMvcTest` (history
column) · **Code:** `bank/internal/BankAccountType#requiresDebitJustification`, `bank/internal/BankTransaction`,
`bank/internal/BankBookingRequest`, `model/dto/request/Bank{Withdrawal,Transfer}Request`,
`bank/internal/CreateBankBookingRequest`, `bank/internal/BankLedgerService`,
`bank/internal/BankBookingRequestService`, `bank/internal/OrgUnitBankAccessService`,
`service/Bank{Statement,Management}ReportService`, `bank/internal/BankBookingRow`,
`bank/internal/BankPostingRepository`, `model/dto/Bank{Booking,BookingRequest}Dto`,
`bank/api/BankConflictException`, `db/migration/V198`, frontend `templates/bank/org-unit-bank.html`,
`templates/bank/bank-account-detail.html`, `templates/bank/bank-requests.html`, `static/js/bank/bank.js`,
`static/css/bank/bank.css` · **Issues:** —

### REQ-BANK-046 — Client-side account-name filter (dashboard + org-unit list)

The bank **dashboard** (`/bank`, REQ-BANK-016) and the org-unit **account list** (`/org-unit-bank`
"Konten" tab, REQ-BANK-021) each carry a **client-side, live account-name filter**. A search box —
on the dashboard **beside the view-option toggles** in the toolbar under the page head (in the header
actions until 2026-10-03), on the org-unit page
**directly above the account list** — filters the rendered account tiles/rows **in place as the user
types**: an account whose **name** does not contain the entered term (case-insensitive substring) is
hidden, matching ones stay. Matching is on the account **name** only (each item carries a
`data-filter-name`); the canonical A→Z-by-name ordering (REQ-BANK-016) is untouched — the filter only
**hides**, it never reorders.

The filter is **purely visual and read-only**: it toggles the `hidden` attribute on the
already-rendered items with **no server round-trip, no `krtFetch`, no page reload and no CSRF**. It
therefore satisfies the live-update standard (REQ-FE-001) **by construction** and records **no audit
event** — it mutates nothing, so the REQ-BANK-012 audited activities are unaffected. On the dashboard
the box is shown to **every** viewer who sees at least one card (**bank employees included**), so it
is **not** behind the `BANK_MANAGEMENT` gate that still guards the three-month report button (the
Verwaltung / Berechtigungen links now live in the sidebar, not the dashboard header, REQ-BANK-016).
On the org-unit page the box lives **inside** the swapped `orgUnitBank` fragment, so a
booking-request create/cancel swap re-renders it empty, resetting the filter to "show all". When the
filter hides **every** account, a localized "no accounts match the filter" note
(`bank.filter.empty`) is revealed — distinct from the server-rendered "no accounts at all" empty
state, which a genuinely empty list keeps.

**Acceptance**

- [x] Typing a term on the dashboard hides every `.kpi-card` whose name lacks it (case-insensitive)
  and keeps the matches; clearing the box restores all cards.
- [x] The same filter above the org-unit "Konten" list hides/keeps the account items (card or table,
  scoped to `#ou-acc-results`) identically and resets to "show all" after a request create/cancel
  fragment swap.
- [x] The filter performs **no** backend call (no `krtFetch`, no reload, no CSRF) and adds **no**
  audit event.
- [x] Filtering every account down to none reveals the localized `bank.filter.empty` note; a
  genuinely empty account list keeps its own empty state instead.
- [x] The dashboard filter renders for bank employees (not gated behind `BANK_MANAGEMENT`), while the
  three-month report button stays management-only (Verwaltung / Berechtigungen live in the sidebar,
  REQ-BANK-016).

**Enforced by:** `BankPageControllerTest` (dashboard renders the filter box + `data-filter-name` +
filter-empty note, employee perspective included), `OrgUnitBankPageControllerMvcTest` (Konten list
renders the filter box + `data-filter-name` + filter-empty note) · **Code:** frontend
`templates/bank/bank-dashboard.html`, `templates/bank/org-unit-bank.html`, `static/js/bank/bank.js`
(`applyAccountNameFilter`), `static/css/bank/bank.css`, `messages{,_de,_en}.properties` (`bank.filter.*`) ·
**Issues:** —

### REQ-BANK-047 — KRT-account amount-tiered 3-stage approval ladder

> **Amended by ADR-0109 (owner decision):** two corrections to the original ADR-0066 shape. (1) The
> **middle band** (`T1 < amount ≤ T2`) routes to the **Bankleitung** (`BANK_MANAGEMENT`), **not** the
> Bereichsleiter Profit — the approver enum value is `BANK_MANAGEMENT` (renamed from `AREA_LEAD_PROFIT`,
> V222). (2) A plain employee's over-`T1` **direct** booking is **no longer refused** with `409
> BANK_CARTEL_APPROVAL_REQUIRED`; it is **auto-filed** as the band-routed `PENDING` request and the
> endpoint answers **`202`** with a `BankBookingOutcomeDto.pendingRequest`, so the employee is told to
> notify the Bankleitung rather than hitting a dead end. The band-routing text below is stated in its
> amended form.
>
> **Amended by ADR-0123 (owner decision) — the OL is exempt from the ladder.** The KRT account's
> responsible holder is *any OL member* (REQ-BANK-034), and per the REQ-BANK-041 holder exemption a
> responsible holder is bound by no approval gate on their own account. An **OL member's** request
> against the KRT account therefore **bypasses the ladder entirely** (`requires_owner_approval =
> false`, `applicable_limit = null`, `required_approver = null`), whatever the amount. The ladder is
> unchanged for **every other requester** — any KRT member may raise a request against the KRT account
> (`canView(CARTEL) = isMemberOrAbove()`), and for them the three bands below still route as stated.
> The `exceedsCartelDirectBookingCeiling` gate on a bank employee's **direct** booking is a separate
> ledger-side control and is **not** affected — it still routes an over-`T1` direct booking into a
> request; only the resulting request's approver is dropped when that employee is themselves an OL
> member.

The **KRT account** (`CARTEL`, **not** the bank's own `CARTEL_BANK`) uses an **amount-tiered approval
ladder** for money *leaving* it (a withdrawal or account↔account transfer request, and the direct
bank-staff booking) that **replaces** the per-audience approval limits of REQ-BANK-041 on this account
(owner decision, ADR-0066). Two thresholds `T1 ≤ T2` on the account row (`bank_account.
employee_approval_ceiling` / `area_lead_approval_ceiling`, V203, whole aUEC ≥ 0, shared row `@Version`
with rename/close/target) define three bands and their **approver class** (`BankRequestApprover`,
snapshotted per request as `bank_booking_request.required_approver`):

- `amount ≤ T1` → the **bank employee** self-approves (no external approval; `requires_owner_approval =
  false`).
- `T1 < amount ≤ T2` → the **Bankleitung** (any holder of `ROLE_BANK_MANAGEMENT`) must approve
  (`BANK_MANAGEMENT`).
- `amount > T2` → the **Organisationsleitung** (any `OL_MEMBER`) must approve (`ORGANISATIONSLEITUNG`).

An unset `T1` is treated as `0` (an employee self-approves nothing); an unset `T2` as `+∞` (the
Bankleitung covers everything above `T1`, the OL band stays empty). **Deposits are exempt**
(REQ-BANK-042 unchanged).

**Who configures — and where:** **only the Bankleitung** (`ROLE_BANK_MANAGEMENT`; admins via the
hierarchy) sets `T1`/`T2`, **exclusively** in a **new Verwaltung tab** (`/bank/manage?tab=krt-freigaben`,
rendered only for a management caller) via `PATCH /api/v1/bank/accounts/{id}/approval-tiers`
(`hasRole('BANK_MANAGEMENT')`) — audited `CARTEL_APPROVAL_TIERS_SET` / `…_CLEARED` (amounts only, no
PII). The threshold storage/edit is org-unit-blind (`BankAccountService`, two account columns); the
amount→approver **resolution** and the band→identity mapping stay in the `OrgUnitBankAccessService`
seam so the bank stays org-unit-blind (REQ-BANK-008, both ArchUnit pins green). The KRT ladder is shown
**read-only to every viewer** on the org-unit account-detail page (the bands + who approves, from
`employeeApprovalCeiling`/`areaLeadApprovalCeiling`; since 2026-10-03 the card „Freigabe-Stufen" in
the drill-in's second tab, REQ-BANK-038).

The KRT-Freigaben tab draws the ladder as a **tier
bar** — the question „Wer gibt Auszahlungen vom KRT-Konto frei?", three segments „Bankmitarbeiter ·
Bankleitung · Organisationsleitung" each with its range („bis 250.000", „darüber", „keine
Selbstfreigabe" / „keine Stufe" for an unset threshold), the two thresholds marked on a scale under
the bar, the two number fields `T1` / `T2`, an `.alert-info` example („Beispiel: Eine Auszahlung über
… aUEC braucht die Freigabe der Bankleitung." plus the OL sentence when `T2` is set) and the one
action „Schwellen speichern". Bar, scale and example follow the fields as you type
(`bank-manage.js`); the write is `PATCH …/approval-tiers`. Each Verwaltung tab has one
primary action in the page head (Halter: „+ Umbuchung", with „+ Halter registrieren" as a ghost
button for the Bankleitung; Konten: „+ Konto anlegen" / „+ Sonderkonto anlegen").

**Approval surface & confirmation.** The two non-staff approvers act in **Meine Einheit → Bank → „Anträge
an unsere Konten"** („Fremde Anträge" until 2026-10-03), band-routed: the Bankleitung sees only the `BANK_MANAGEMENT`-band requests, the OL only the
`ORGANISATIONSLEITUNG`-band ones (an admin sees **and approves all three bands** — `canApprove` /
`BankStaffRights#mayApprove` short-circuit for an administrator before the band check); their in-app grant records
`owner_approval_granted`
and reuses the existing two-step machinery (`BOOKING_REQUEST_OWNER_APPROVAL_GRANTED/REVOKED`). A bank
employee then confirms with the mandatory `BANK_OWNER_APPROVAL_REQUIRED` checkbox exactly as
REQ-BANK-041. A `≤ T1` request needs no external approval — the employee confirms directly. Because
`BANK_MANAGEMENT > BANK_EMPLOYEE` in the role hierarchy, the Bankleitung both grants the approval **and**
sees the request in the bank-staff queue (`/bank/requests`) where they confirm and book it. **Direct
booking → auto-request (ADR-0109):** a plain bank employee's **direct** withdrawal/transfer from the KRT
account above `T1` is **not booked**; it is filed as the band-routed `PENDING` request (Bankleitung /
Organisationsleitung) and the endpoint answers **`202`** with a `BankBookingOutcomeDto.pendingRequest`
(the frontend then shows a „Antrag angelegt — der Bankleitung Bescheid geben" notice). Bank
management/admins book directly unrestricted, and the request-confirmation path (already approved) is
**not** capped. The holder and any Empfänger from the direct-booking form are not carried onto the
request — like every booking request they are (re-)recorded by the confirming bank employee
(REQ-BANK-040); only the amount, note and justification transfer.

**Notifications.** On KRT-account requests, the `REQUIRED_APPROVER` selector resolves the stored
Basetool role `BANK_MANAGEMENT` for the middle band and `OL_MEMBER` seat holders with `KRT Member` for
the top band (ADR-0355, REQ-NOTIF-033). No responsible-holder fallback applies on the KRT account.
Bank staff retain their independent notification and queue rights (REQ-BANK-026).

**Acceptance**

- [x] A KRT withdrawal/transfer request is stamped `required_approver = null` (≤ T1) /
  `BANK_MANAGEMENT` (T1..T2) / `ORGANISATIONSLEITUNG` (> T2) at creation; a ≤ T1 request needs no
  approval, an over-band request needs the band approver's grant + the confirm checkbox.
- [x] „Anträge an unsere Konten" routes a KRT request only to its band approver (Bankleitung / OL).
  Unrouted requests are hidden from both when acting in those roles. Other accounts use the
  responsible-holder approval route.
- [x] `T1`/`T2` are settable only via `PATCH …/approval-tiers` gated `BANK_MANAGEMENT`, CARTEL-only,
  `T2 ≥ T1`, audited `CARTEL_APPROVAL_TIERS_SET/CLEARED`; the per-audience limit editor is hidden for
  the KRT account.
- [x] A plain employee's direct KRT withdrawal/transfer above `T1` is **auto-filed** as the band-routed
  `PENDING` request and answered `202` (`BankBookingOutcomeDto.pendingRequest`), not booked and not a
  `409`; management/admin and the request-confirmation path are uncapped (ADR-0109).
- [x] `bankClassesMustNotConsultOrgUnitScope` and `orgUnitAwareBankSeamsAreContainedToAdapters` stay green.

**Enforced by:** `OrgUnitBankAccessServiceTest` (band routing at create, `canApprove` per band,
„Fremde Anträge" band filter, KRT notification union), `BankAccountServiceTest`
(`setCartelApprovalTiers` management-only/CARTEL-only/`T2≥T1`/audit), `BankLedgerServiceTest`
(direct-booking cap for employee, uncapped for management/confirmation), `BankControllerSecurityTest`
(`approval-tiers` gate), frontend `BankManagePageControllerTest` (KRT tab management-only),
`OrgUnitBankPageControllerMvcTest` (read-only ladder), `ArchitectureTest` (both bank pins) · **Code:**
`bank/internal/BankAccount#employeeApprovalCeiling/#areaLeadApprovalCeiling`, `bank/internal/BankRequestApprover`,
`bank/internal/BankBookingRequest#requiredApprover`, `bank/internal/BankAuditEventType#CARTEL_APPROVAL_TIERS_*`,
`bank/internal/BankAccountService#setCartelApprovalTiers`, `bank/internal/OrgUnitBankAccessService`
(`createBookingRequest` KRT branch, `resolveCartelApprovalRouting`, `raiseCartelDirectBookingRequest`,
`canApprove`, `listRequestsForResponsibleAccounts`),
`bank/internal/OrgUnitBankResponsibilityService#resolveResponsibleHolderUserIds` (CARTEL OL set),
`bank/internal/BankAccessRules#exceedsDirectBookingCeiling`,
`bank/web/BankBookingController#bookWithdrawal/#bookTransfer` (202 auto-request),
`bank/internal/BankBookingOutcomeDto`, `bank/web/BankAccountController#setCartelApprovalTiers`,
`db/migration/V203` + `V222` (approver rename), frontend `templates/bank/bank-manage.html` +
`bank/org-unit-bank-account-detail.html` + `static/js/bank/bank.js` (202 `pendingRequest` notice) +
`platform/api/GlobalExceptionHandler` (bank-409 message map) ·
**ADR:** [ADR-0066](../adr/0066-krt-account-amount-tiered-approval-ladder.md) (supersedes the
single-approver assumption of [ADR-0045](../adr/0045-bank-user-transfers-and-per-account-approval-limits.md)),
amended by [ADR-0109](../adr/0109-krt-middle-band-bankleitung-and-over-ceiling-auto-request.md)
(middle band → Bankleitung; over-ceiling direct booking → auto-request) ·
**Issues:** —

### REQ-BANK-048 — "Mitglieder des Bereichs" audience for Bereichskonten

A **Bereichskonto** (`AREA`) may open its balance/read-only detail **and** its approval limit to the
**whole area cascade** — the Bereichsleitung **plus** every member of the Bereich's child Staffeln and
Spezialkommandos — via a new **`AREA_MEMBERS`** value of the shared `BankAccountViewGranteeKind` enum
(so it extends **both** `bank_account_view_grant` and `bank_account_approval_limit` one-for-one, V202).
It sits alongside the existing Bereich audiences (`BEREICHSKOORDINATOR` / `BEREICHSOPERATOR` each
separately, all-Bereichsleitung via `ALL_MEMBERS`, individual users) and is offered **only for AREA
accounts**. The cascade membership is resolved by the bank access policy
(`BankAccessJudgement#isMemberOfAreaCascade(bereichId)`, ADR-0352,
built on the actor's direct memberships = the actor has any membership on the
Bereich or one of its `findChildOrgUnitIds` children — the 3-level hierarchy makes the direct children
the whole subtree), so the bank stays org-unit-blind. Toggling the grant/limit is an idempotent
insert/delete audited `BALANCE_VISIBILITY_GRANTED/REVOKED` / `APPROVAL_LIMIT_SET/CLEARED` (tier code
`AREA_MEMBERS`, no PII).

This clarifies the **"Alle Mitglieder" = the owning org unit** rule (amending REQ-BANK-041): on an AREA
account `ALL_MEMBERS` means the **direct** members of the Bereich org unit (the Bereichsleitung), and
`AREA_MEMBERS` is the distinct whole-cascade audience — the two are separate. The KRT account's
all-member **visibility** (every Kartellmitglied, REQ-BANK-037) is **unchanged**.

**Acceptance**

- [x] An AREA account offers the `AREA_MEMBERS` toggle in both the visibility and the approval-limit
  editor (and its read-only display); a Staffel/SK/CARTEL/SPECIAL account does not.
- [x] A member anywhere in the Bereich cascade (a child Staffel/SK member, not only the Bereichsleitung)
  is granted view / covered by the `AREA_MEMBERS` limit when set; a foreign-Bereich member is not.
- [x] `ALL_MEMBERS` on an AREA account resolves to the Bereich's direct members only; the `AREA_MEMBERS`
  tier is the whole cascade — the two are independent.

**Enforced by:** `OrgUnitBankAccessServiceTest` (AREA_MEMBERS canView + limit tier; cascade vs direct
members), `OrgUnitBankControllerTest`, frontend `OrgUnitBankPageControllerMvcTest`,
`DatabaseIndexMigrationTest` (V202 CHECK + partial unique indexes) · **Code:**
`bank/internal/BankAccountViewGranteeKind#AREA_MEMBERS`, `bank/internal/BankAccessJudgement#isMemberOfAreaCascade`,
`bank/internal/BankAccessJudgement` (`matchesOrgUnitGrant`, `applicableLimit`), `bank/internal/OrgUnitBankSettingsService`
(`setAreaMembersVisibility`, `setAreaMembersApprovalLimit`), `bank/internal/BankApprovalLimitService#areaMembersSupported`,
`bank/internal/BankApprovalLimitsDto`, `bank/internal/OrgUnitBankAccountSettingsDto`,
`bank/web/OrgUnitBankController`, `db/migration/V202`, frontend
`templates/bank/fragments/bank-approval-limits.html` + `bank/org-unit-bank-account-detail.html` ·
**ADR:** [ADR-0066](../adr/0066-krt-account-amount-tiered-approval-ladder.md) · **Issues:** —

### REQ-BANK-049 — Account balance-over-time chart

Both account-detail surfaces — the bank-staff `/bank/accounts/{id}` and the org-unit viewer
`/org-unit-bank/accounts/{id}` — render, **above** the booking history, an inline SVG line chart of
the account balance over a caller-chosen preset range (**30 Tage / 90 Tage / 1 Jahr / Gesamt**,
default 90 Tage). When a **balance target** is set (REQ-BANK-036) it is drawn as a dashed reference
line. The series is computed on demand from the append-only ledger — the opening balance before the
window (`accountBalanceBefore`) walked over the window's postings into an end-of-day series
(`BankBalanceSeriesCalculator`, mirroring the statement math REQ-BANK-014), evenly downsampled for
long ranges — and served by a new read-only endpoint on each surface
(`GET /api/v1/bank/accounts/{id}/balance-series?from&to`, gated by `canSee`, and its
`isAuthenticated` + view-scoped org-unit twin). Pure balance math with no holder/counterparty data,
so nothing is redacted: every viewer who may see the account (and thus its current balance) may see
how it moved. No external chart library (CSP): the SVG geometry is scaled server-side
(`BankBalanceChart`, the larger sibling of the dashboard sparkline). A range change re-renders only
the chart fragment in place (`fragment=balanceChart` / `orgUnitBalanceChart`, no reload,
REQ-FE-002); a money write resets it to the default range alongside the balance. Read-only, so **not
audited** and carries **no new `basetool_*` metric** (covered by the generic HTTP server metrics,
REQ-OBS-011).

**Acceptance**

- [x] The chart renders for every viewer of the account on both surfaces, with the preset range
  selector (default 90 days) and — when a target is set — the dashed target line + legend.
- [x] The balance series is the end-of-day running balance over the range (opening + window
  postings); an empty/no-data window renders the chart's empty state.
- [x] The `balance-series` endpoints are gated exactly like the booking history (`canSee` /
  org-unit view scope); a caller without access is forbidden.
- [x] A range change swaps only the chart fragment in place (no full reload); the series is never
  audited and adds no business metric.

**Enforced by:** `BankBalanceSeriesCalculatorTest`, `BankAccountServiceTest#getBalanceSeries*`,
`BankControllerSecurityTest#balanceSeries*`, `OrgUnitBankAccessServiceTest`, frontend
`BankAccountDetailFragmentMvcTest` (balanceChart fragment) + `OrgUnitBankPageControllerMvcTest` ·
**Code:** `bank/internal/BankBalanceSeriesCalculator`, `bank/internal/BankAccountService#getBalanceSeries`,
`bank/internal/OrgUnitBankAccessService#getViewableBalanceSeries`, `bank/web/BankAccountController`,
`bank/web/OrgUnitBankController`, `bank/internal/BankPostingRepository#postingSlicesInRange`,
`bank/internal/BankBalanceSeriesDto` + `BankBalancePointDto`, frontend `bank/web/BankBalanceChart`,
`bank/web/BankAccountDetailSupport`, `templates/bank/fragments/bank-balance-chart.html` · **Issues:** —

The chart is a fixed card on the „Buchungen" tab, titled „Saldoverlauf · <Zeitraum>" with the
range links on the right of its head; it does not collapse (REQ-BANK-050 superseded).

### REQ-BANK-050 — Collapsible chart and booking-history panels (per-user state)

> **Superseded 2026-10-03 (website overhaul phase 3):** neither panel collapses any more. The balance
> chart is a fixed card („Saldoverlauf · <Zeitraum>") and the booking history a card below it, both on
> the „Buchungen" tab of the shared account-detail fragment (REQ-BANK-017); the tab bar, not a
> collapse, is what keeps the page short. The `.bank-panel-head` / `.bank-collapse-head` toggles are
> gone from both templates; the persisted-collapse module in `bank.js`
> (`bank_panel_collapse_<uid>`), the `bank-info-collapse` handler and their CSS were removed on
> 2026-10-04 (website overhaul phase 4). A value a browser still holds under that key is simply
> ignored. The text below records the retired
> behaviour.

On both account-detail surfaces the balance chart (REQ-BANK-049) and the booking history are each
collapsible, **expanded by default**, with the collapsed/expanded state persisted **per user in
localStorage** (`bank_panel_collapse_<uid>`, keyed by the panel — `chart` / `history`) and replayed
on load and on every in-place fragment swap, so a money/settings write that re-renders a panel does
not lose the user's choice. Distinct from the always-default-collapsed, unpersisted Konto-Info tile
(REQ-BANK-017). Client-side view preference only — no server state, no new endpoint — in the same
family as the dashboard's per-user layout/group toggle (REQ-BANK-016).

**Acceptance**

- [x] ~~Both panels render expanded by default; toggling a panel persists its state per user and
  survives a reload and an in-place fragment swap.~~ Superseded 2026-10-03: no collapse toggle renders.
- [x] ~~The persistence is per user (keyed by the authenticated user) and local (localStorage), never
  server-side.~~ Superseded 2026-10-03.

**Enforced by:** frontend `BankAccountDetailFragmentMvcTest` / `OrgUnitBankPageControllerMvcTest`
(the collapse toggles render `aria-expanded="true"` by default) · **Code:** frontend
`static/js/bank/bank.js` (persisted-collapse module), `templates/bank/bank-account-detail.html`,
`templates/bank/org-unit-bank-account-detail.html`, `static/css/bank/bank.css` (`.bank-collapse-head`) ·
**Issues:** —

### REQ-BANK-051 — Booking-history period filter and page-size pagination

The account-detail booking history (both surfaces) gains a **from/to period filter** (default the
last **90 days**) and **page-size pagination** with the standard controls and **10 / 50 / 100**
entries per page (default **50**). The period narrows the history via optional inclusive
`from`/`to` bounds on the transactions endpoints (`(:from IS NULL OR …)`), reusing the shared
`PaginationUtil` size clamp. Changing the period or the page/size re-renders only the
booking-history fragment in place (`fragment=bookings` / `orgUnitBankBookings`,
REQ-FE-002/REQ-FE-005); the period rides the pagination base URL so paging keeps the filter, and the
no-JS form submit reloads the page with the same params. The org-unit surface stays Halter-redacted
(REQ-BANK-038).

**Acceptance**

- [x] The history defaults to the last 90 days at 50 entries/page; the user can set from/to and
  choose 10/50/100 per page.
- [x] Changing the period or the page size swaps only the history fragment in place and preserves
  the other setting across paging.
- [x] The optional `from`/`to` bounds narrow the transactions query on both the bank-staff and the
  org-unit endpoints; omitting them pages the whole history as before.

**Enforced by:** `BankControllerSecurityTest`, `BankAccountServiceTest`, `OrgUnitBankAccessServiceTest`,
frontend `BankAccountDetailFragmentMvcTest` (period filter + page-size picker) + `BankPageControllerTest`
(pagination base URL carries the period) · **Code:**
`bank/internal/BankPostingRepository#findBookings(from,to)`, `bank/internal/BankAccountService#getBookings`,
`bank/internal/OrgUnitBankAccessService#getViewableAccountBookings`, `bank/web/BankAccountController`,
`bank/web/OrgUnitBankController`, frontend `bank/web/BankAccountDetailSupport`,
`templates/bank/bank-account-detail.html`, `templates/bank/org-unit-bank-account-detail.html` · **Issues:** —

The period is chosen with the segment **„30 Tage · 90
Tage · Zeitraum …"** above the history (default 90 Tage). A preset fills from/to (from = today minus
the days, to = today) and re-renders the history at once; „Zeitraum …" reveals the Von/Bis date fields,
and a date change re-renders at once, with no „Anwenden" button. The server marks the segment
from the resolved period (`BankAccountDetailSupport#historyPreset`: `30d` / `90d` when the period ends
today and spans exactly that many days, else `custom`), so a deeplinked or paged period shows the
right segment. The table carries the column **„Saldo nach Buchung"**: the frontend reads the balance at
the newest posting of the page with one single-instant read of the `balance-series` endpoint
(from = to = that posting's time) and walks the page's amounts backwards (`BankRunningBalance`); a
failed read leaves the column „–". Enforced by
`BankRunningBalanceTest`, `BankAccountDetailPatternRenderTest`, `OrgUnitBankPageControllerMvcTest`.

On the tablet class (769–1024 px, REQ-UI-009) the history table fits its box without scrolling
sideways, „Stornieren" included: it takes the tighter cell padding (`--space-3`) of the bank request
table and lets its headers and the booking date wrap, which the automatic table layout does only when
the row would not fit otherwise. Enforced by `BankBookingE2eTest` (no sideways scroll at 769 and
810 px) · **Code:** `static/css/bank/bank-account-detail.css`.

### REQ-BANK-052 — Chart and booking history side by side on ultra-wide screens

> **Superseded 2026-10-03 (website overhaul phase 3):** the chart and the history no longer sit in a
> `.bank-detail-panels` grid; they stack (chart card above history card) on the „Buchungen" tab at
> every width, and the second tab holds the account info or settings (REQ-BANK-017). Corrected the same
> day: the breakpoint below read ≥ 1800px, while `bank.css` switched at ≥ 1440px. The
> `main.bank-detail` widening (`max-width: min(2200px, 94vw)` at ≥ 1440px) and the grid rules were
> removed from `bank.css` on 2026-10-04 (website overhaul phase 4); the detail page now stops at
> `--content-max-data` (1600 px) from 1440 px like every other page. The text below records the retired behaviour.

On both account-detail surfaces the balance chart (REQ-BANK-049) and the booking history stack
vertically (chart above history) by default, but sit **side by side** (chart left, history right) on
ultra-wide screens (≥ 1800px viewport): the `.bank-detail-panels` grid switches to two columns and
`main.bank-detail` is allowed past its normal 1200px content cap to exploit the space (REQ-UI-009).
The two panels stay independently collapsible (REQ-BANK-050) in either layout, and the single-column
stack keeps the chart-first order on narrower screens.

**Acceptance**

- [x] Below the ultra-wide breakpoint the two panels stack (chart above history); at/above it they
  render side by side (chart left, history right) and the content region widens past 1200px.
- [x] Both layouts keep the panels independently collapsible and the chart-first order; the history
  table shrinks/scrolls inside its column rather than blowing out the grid.

**Enforced by:** the two panels render inside the `.bank-detail-panels` grid on both surfaces
(frontend `BankAccountDetailMovementModalMvcTest`, `OrgUnitBankPageControllerMvcTest`); the
two-column switch is the CSS media query (visual, REQ-UI-009) · **Code:** frontend
`static/css/bank/bank.css` (`.bank-detail-panels` + the `main.bank-detail` ultra-wide media query),
`templates/bank/bank-account-detail.html`, `templates/bank/org-unit-bank-account-detail.html` · **Issues:** —

### REQ-BANK-053 — Server-side account search + paginated account surfaces (5000-account scale)

Every bank surface that offers a **list of accounts** must scale past the former unbounded
`?size=500` preload, which silently truncated: beyond 500 active accounts a transfer destination, a
grant target or a managed account became **unreachable with no search, no pagination and no "more"
indicator**. ADR-0085 plans for ~5000 members, so the bound is plausible to cross. This is the
account-side twin of the user-picker scaling switch (REQ-FE-011, ADR-0089) and is realised two ways
(ADR-0106):

- **The account listing endpoint gains search + status/type filters.** `GET /api/v1/bank/accounts`
  accepts an optional case-insensitive `query` substring over **name and account number**, plus
  repeatable `status` and `type` filters; an absent status/type means "all" (the full enum set). The
  filter runs in the repository (`findAllFiltered` / `findGrantedToFiltered`, the management and
  grant-scoped variants) as a `LOWER(name/accountNo) LIKE LOWER(CONCAT('%', :query, '%'))` predicate
  plus `status IN … AND type IN …`. The query is a **bound parameter** (SQL-injection-safe) and is
  deliberately **not** `LikePatterns`-escaped — a `LIKE` without an `ESCAPE` clause is rendered as
  `escape ''` here, so escaping would only *hide* an account whose name contains a literal `%`/`_`
  (the other searches add `ESCAPE '\'`, REQ-DATA-019; this one keeps its documented wildcard
  behaviour); a caller's `%`/`_` therefore act as harmless LIKE wildcards on this
  bank-employee-gated read (a blank query normalises to the match-all `LIKE '%%'`). The listing stays
  **caller-scoped** exactly as before
  (management sees all, an employee only their granted accounts, REQ-BANK-010) and **balances stay
  batch-joined** so the read is statement-bounded regardless of the account count (REQ-DATA-003).

- **The four account pickers become server-side search comboboxes** (`remote-bank-accounts`,
  REQ-FE-017): the transfer destination (REQ-BANK-040), the direct-booking **source** account, the
  grant-create account and the grants **per-account filter**. Each fetches matching **active**
  accounts on demand from the frontend proxy `GET /api/proxy/bank/accounts/search` instead of
  preloading a roster. Two deliberate, backend-safe UX deltas: the transfer-destination picker may
  list the current account (a same-account transfer is still rejected, REQ-BANK-006), and the grant
  pickers search active accounts only. The source-account picker's per-account **Begründung mandate**
  (REQ-BANK-045) — which used to ride the `<option>` — is carried by the `window.krtBankAccountMeta`
  map the search source populates, because combobox enhancement drops per-option metadata.

- **The `/bank/manage` account-management table is truly paginated** (page/size, name-sorted for a
  stable order via the `id` tiebreaker, default page size 25), with the shared page-size picker + pager
  re-rendering the `manageBody` fragment in place (REQ-FE-005); the accounts tab count is the page's
  **total** element count, not the current page size. The singleton `CARTEL` account the KRT-Freigaben
  tab needs (which may not sit on the current page) is fetched by its own `?type=CARTEL&size=1` lookup.

The change is a read-scaling one: **no new audit event and no new business metric** (REQ-OBS
unaffected — an authenticated read surface, no blackbox probe), and no new role or migration.

**Acceptance**

- [x] `GET /api/v1/bank/accounts?query=…` filters by a case-insensitive name **or** account-number
  substring, honours repeatable `status`/`type` (absent = all), stays caller-scoped, and binds the
  query as a parameter (SQL-injection-safe; a `%`/`_` is a harmless LIKE wildcard).
- [x] The transfer-destination, direct-booking source, grant-create and grants per-account pickers
  carry `data-krt-combobox="remote-bank-accounts"` and preload **no** account roster; typing finds an
  account by number or name; a booking/grant against a searched account submits its id.
- [x] The source-account picker still marks the Begründung `required` for a CARTEL/CARTEL_BANK/SPECIAL
  source (mandate read from the search metadata, not the `<option>`).
- [x] `/bank/manage` pages the accounts table with the standard controls; the tab count shows the
  total account count; paging swaps only the `manageBody` fragment; the KRT-Freigaben tab still finds
  the CARTEL account when it is off the current page.
- [x] No surface issues the former `?size=500` preload; a 600-account org keeps every account
  reachable via search / the pager.

**Enforced by:** `BankAccountSearchTest` (name/accountNo/status/type filter, grant scoping,
injection-safety), `BankControllerSecurityTest` (query/status/type param binding + full-enum default),
`BankReadNoNPlusOneTest` (paged list stays statement-bounded), frontend `BankProxyControllerTest`
(the `/accounts/search` proxy forwards active/name-sorted + unwraps), `BankManagePageControllerTest`
(pagination + size clamp + CARTEL lookup), `BankPageControllerTest` / `BankInPlaceFragmentMvcTest` /
`BankDashboardMovementModalMvcTest` / `BankRequestQueuePageControllerMvcTest` (pickers preload no
roster, carry the `remote-bank-accounts` marker), `BankGrantsPageControllerTest` (selected-account
seed, no roster) · **Code:** `bank/internal/BankAccountRepository#findAllFiltered/#findGrantedToFiltered`,
`bank/internal/BankAccountService#getAccounts`, `bank/web/BankAccountController#getAccounts`, frontend
`bank/web/BankProxyController#searchAccounts`, `bank/web/BankManagePageController`,
`bank/web/BankPageController`, `bank/web/BankGrantsPageController`,
`bank/web/BankRequestQueuePageController`, `static/js/kernel/krt-bank-account-search.js`, `static/js/bank/bank.js`,
`templates/bank/fragments/bank-movement-modal.html`, `templates/bank/bank-grants.html`,
`templates/bank/bank-manage.html` · **ADR:** ADR-0106 · **Issues:** —

### REQ-BANK-054 — "Notiz Bankmitarbeiter": the booking employee's own note

> **Linked Bank contract** — staff/approver notes stay private Bank data for linked
> and authorisation-only outcomes. ADR-0353 attestation does not permit copying their content into
> order history, live/notice payloads, replay/outcome projections or the frozen exchange. Safe
> actor/decision IDs provide correlation without the free text.

Every booking a **bank employee** performs carries an optional free-text **Notiz Bankmitarbeiter**
(`staff_note`, `VARCHAR(500)`, V231) recording internal context for the movement — *"in zwei
Tranchen übergeben"*, *"nach Rücksprache mit der SL"*. It is a **third** free-text field beside the
existing two, and the distinction is **authorship**, not wording: `note` and `justification`
(Begründung, REQ-BANK-045) come from the **requester / booking party**; `staff_note` comes from the
**employee doing the booking**.

**Where it is captured.** All four employee entry points: the direct **deposit**, **withdrawal** and
**transfer** in the unified movement modal (REQ-BANK-017), and the **confirmation of a booking
request** (REQ-BANK-023). Unlike the Begründung it is captured for a **deposit** too and is **never**
mandatory — no account type demands it, so there is no `BANK_*_REQUIRED` conflict code and no
per-account gate. The Halter-Umbuchung, reversals and the wipe reset carry none (they are not
employee-authored movements in this sense).

**Where it is stored.** On **both** tables, mirroring V198's justification rollout:
`bank_transaction.staff_note` is the booking's note (history, statements, management report), and
`bank_booking_request.staff_note` snapshots what the confirming employee recorded so the staff queue
and the approval tab render it **without joining the resulting transaction per row** (the no-N+1
rule). Confirmation writes the same value to both. On the request the column is deliberately **not**
`updatable = false` — unlike `note` / `justification`, which the requester supplies at creation,
this one is written at **confirmation**, and it stays `null` while `PENDING` and on a
rejected/cancelled request.

**Where it is shown — and where it is not.** Everywhere the note/Begründung already appear *for
bank-facing eyes*: the bank-staff account-detail booking history, the request queue's expandable
sub-row, the approval tab's sub-row (REQ-BANK-041), the account-statement PDF and the
management-export PDF. On each surface it is a third line of the existing detail sub-row, after
Begründung and Notiz, and its presence alone makes a row expandable. On the bank-staff
account-detail history a booking row does not expand — the note is a labelled sub-line under the Gegenpartei, after Begründung and Notiz (REQ-BANK-017); the
request queue and the approval tab keep the expandable sub-row.

It is **redacted for org-unit members**, and this is the one place it parts company with the other
two. `note` and `justification` survive the member-facing redaction because they are not
player-identifying and the requester wrote them; a staff note is an **internal bank remark**, so
`OrgUnitBankAccessService.redact()` nulls it exactly like the Halter columns (REQ-BANK-038), and the
Halter-redacted org-unit **statement PDF** drops it for the same reason (same generator,
`redactHolders = true`). The field's UI hint says so out loud, so an employee knows the audience
before typing. Bankleitung, OL and the account's responsible holder are **not** affected — they
read it through the bank-facing surfaces above.

Like the Begründung it is **never** written into the audit `details` payload (REQ-BANK-012: no user
free text / no PII there) and introduces **no** new `AuditEventType` — it is a field on existing
movements, not a new audited activity. It adds no metric, endpoint or scheduled job.

**Acceptance**

- [x] A direct deposit, withdrawal and transfer each persist a supplied staff note on the ledger
  transaction; a deposit accepts one although it accepts no Begründung.
- [x] Confirming a booking request writes the employee's note onto **both** the request and the
  booked transaction.
- [x] The note is optional everywhere: omitting it books normally and stores `null` — except on the
  attested confirm of a flagged request without an in-app approval, where it must name the approver
  (REQ-BANK-041, ADR-0353).
- [x] An org-unit member's redacted booking row carries `note` and `justification` but **never**
  `staffNote`; the Halter-redacted statement PDF likewise omits it.
- [x] A request row whose *only* detail is a staff note still renders as expandable.
- [x] The confirm modal and the movement modal both offer the field, and a reused modal never
  carries a previous booking's staff note into the next one.

**Enforced by:** `BankLedgerServiceTest` (deposit + withdrawal persist it alongside the untouched
note/Begründung), `BankBookingRequestServiceTest` (confirmation snapshots it on the request *and*
hands it to the ledger), `OrgUnitBankAccessServiceTest` (redaction keeps note/justification and nulls
the staff note), frontend `BankRequestQueuePageControllerMvcTest` (both entry points offer the field)
and `OrgUnitBankPageControllerMvcTest` (the approval tab renders it, and it alone makes the row
expandable) • **Code:** `bank/internal/BankTransaction`, `bank/internal/BankBookingRequest`,
`model/dto/request/Bank{Deposit,Withdrawal,Transfer}Request`,
`bank/internal/ConfirmBankBookingRequest`, `bank/internal/BankBookingRow`,
`model/dto/Bank{Booking,BookingRequest}Dto`, `bank/internal/BankPostingWriter`, `bank/internal/BankLedgerService`,
`bank/internal/BankBookingRequestService`, `bank/internal/OrgUnitBankAccessService`,
`service/Bank{Statement,Management}ReportService`, `platform/api/pdf/KrtPdfDocuments`, `db/migration/V231`

### REQ-BANK-055 — Empfänger on a withdrawal request

> **Linked Bank contract** — internal linked requests may preserve a registered
> or accountless actual depositor/payee separately from the applicant, including a deposit entered
> for another person. This scopes the WITHDRAWAL-only/registered-request-recipient restrictions
> below. Unrelated member/connected-client payloads and admission remain unchanged; an accountless
> counterparty is not a new Bank custodian.

A **withdrawal request** raised from the unit bank page (`/org-unit-bank`) carries an optional
**Empfänger** — the member who receives the payout — pre-filled with the requester.

Before this, only the bank employee's Kontobewegung modal could record a counterparty (REQ-BANK-044,
V197). The requester's modal had none, so `BankBookingRequestService#confirm` always **derived** the
counterparty from the requester. That is correct in the common case (you request your own payout)
and wrong whenever the payout goes to somebody else — a case the requester could not express and the
confirming employee could not correct.

**Storage** (V232): four columns on `bank_booking_request` mirroring V197's shape one-for-one —
`counterparty_user_id` (FK `app_user`, `ON DELETE SET NULL`), the deletion-proof `counterparty_handle`
snapshot, `counterparty_org_unit_id` (FK `org_unit`) and its `counterparty_org_unit_name` snapshot,
under the same CHECK (a handle exists iff a user is named; a unit only ever accompanies a user).
Unlike `bank_transaction` these columns are **updatable** — a pending request is still editable
(REQ-BANK-056) — so the CHECK must hold after an `UPDATE` too. The handle and unit name are
snapshotted **at request time**, not re-resolved at confirmation, so the booking stays attributable
even if the named user is deleted in between.

**Scope, deliberately narrower than the employee's field:**

- **WITHDRAWAL only.** A deposit's depositor is the requester by definition (REQ-BANK-042) and a
  transfer's other side is its counter-account (REQ-BANK-044), so naming a counterparty on either is
  a **400**, not a silently ignored field.
- **Registered tool users only.** The free-text external counterparty (#994) stays a **Bank
  Employee** capability per REQ-BANK-044 — a requester picks a tool user or nobody. Letting any
  member stamp an unverifiable name onto the ledger is a different decision from letting them name
  a payout recipient.
- The chosen org unit is validated to be one of **that user's** direct memberships (else 400),
  exactly as the employee's booking path validates it.

**At confirmation** the stored Empfänger **wins** over the requester-derived counterparty; a request
that names none keeps the previous behaviour verbatim, which is also what every pre-V232 row carries
— so no historical request changes meaning. The stored **org unit** is used only while it is still
one of the counterparty's memberships: confirmation happens an arbitrary time after the request and
`BankLedgerService` re-validates the unit, so passing a stale choice through would turn a membership
change into a **400 that blocks the employee from confirming at all**. It degrades to the
counterparty's current primary unit instead, and finally to none. A stale unit costs a less precise
snapshot; it never costs the employee their ability to book.

No authorization change was required: `/users/search-bank` and `/users/{id}/memberships` already
admit `KRT_MEMBER` (REQ-BANK-044/#1193).

**Acceptance**

- [x] A withdrawal request naming an Empfänger stamps the user id + handle snapshot and, when a unit
  is chosen, validates it against that user's memberships (else 400) and snapshots its name.
- [x] A counterparty on a `DEPOSIT` or `TRANSFER` request is a 400; a counterparty org unit without a
  counterparty user is a 400.
- [x] Confirming a withdrawal request prefers the named Empfänger over the requester; a request that
  named none still derives the requester (the pre-V232 no-regression control).
- [x] A stored org unit that is no longer a membership degrades to the counterparty's primary unit
  rather than failing the confirmation.
- [x] The picker is pre-filled with the requester and rendered only for a withdrawal; both controls
  are disabled while hidden, so a deposit/transfer request omits them from the body.
- [x] The Empfänger is shown in the expandable detail row of both "Meine Anträge" and "Anträge an
  unsere Konten" (formerly "Fremde Anträge").

**Enforced by:** `BankBookingRequestServiceTest` (snapshot on create, membership 400, non-withdrawal
400, confirm prefers the named Empfänger, stale-unit degradation, no-counterparty derivation),
frontend `OrgUnitBankPageControllerMvcTest`, `BankOrgUnitRequestsE2eTest` (the seeded picker on the
real UI) · **Code:** `bank/internal/BankBookingRequest`, `bank/internal/CreateBankBookingRequest`,
`bank/internal/BankBookingRequestDto`, `bank/internal/BankBookingRequestService`
(`resolveRequestCounterparty`, `applyCounterparty`, `confirmCounterpartyOrgUnitId`),
`bank/internal/OrgUnitBankRequestService#createBookingRequest`, `db/migration/V232`, frontend
`bank/web/OrgUnitBankPageController`, `templates/bank/fragments/bank-counterparty.html`
(`requestCounterpartyBlock`), `templates/bank/org-unit-bank.html`, `static/js/bank/bank.js`
(`syncRequestCounterparty`)

### REQ-BANK-056 — Editing an own still-pending booking request

Linked attempts preserve normalised economics, parties, accounts, attempt identity and the submitted
fee basis. Generic Bank editing cannot change these terms. A replacement uses a fresh attempt
identity for the same opaque purpose. It requires the exact rejected or cancelled predecessor
request, retains its stored fee basis and runs current admission and approval routing against the
complete revised terms. The failed request keeps its own terms and cannot be confirmed.
The owning Order command checks the active attempt and continuity of the actual payment.

A requester may **correct** their own booking request while it is still `PENDING` **and** the
responsible holder has **not yet granted** the over-limit approval. Until now the only move was to
cancel and re-file, which loses the request's place in the queue and its audit continuity for what is
usually a typo.

**Editable:** `amount`, `note`, `justification`, the `TRANSFER` destination account and the
Empfänger (REQ-BANK-055) — the corresponding columns are deliberately no longer `updatable = false`.

**Not editable: the source account and the movement kind.** The source account decides the
applicable approval limit, whether a Begründung is mandatory and whether the caller may request
against it at all; the type decides the whole field shape. Changing either makes the row a
*different* request rather than a correction, so the supported move stays cancel-and-re-raise — one
click, on the same row. Keeping them out also keeps this endpoint off the eligibility-resolution
path, where a mistake would be an authorization defect rather than a bad edit.

**A purpose-bound request keeps its amount, destination and recipient** (REQ-BANK-061). Its
purpose module checked them when it raised the request — a purchasing tranche against the deal
total, the advance share and the limits — and books against them on confirmation, so a correction
that changes any of them is refused with `400` and changes nothing; note and Begründung stay
correctable. The edit form shows amount and recipient of such a request fixed. To change them, the
member cancels the request and raises it anew in its module (`BankBookingRequestServiceTest`,
`updateOwn_purposeBound*`).

**The approval snapshot is re-derived from the new amount.** This is the security-critical half:
without it a requester could file 100 aUEC under a 1000 ceiling and then edit it to 100 000, arriving
at the bank employee still carrying the original "no approval needed" snapshot. The correction is
routed exactly as its raise was (`BankAccessRules#routeCorrection`): a deposit stays unrouted
(REQ-BANK-042), a purpose-bound request keeps the routing of its raise (the KRT ladder for a KRT
withdrawal, none otherwise, REQ-BANK-061), and every other withdrawal or transfer runs the raise's
routing for the new amount (`OrgUnitBankAccessServiceTest`, `updateOwnBookingRequest_*`).

**An already-approved request is frozen** (`BANK_REQUEST_ALREADY_APPROVED`, 409). The approval was
granted for the amount and reason **as they stood**; allowing an edit afterwards would convert a
small approved request into an arbitrarily large pre-approved one. The UI withholds the edit button
in that state rather than offering a dead end. For the same reason the approval itself echoes the
version the approver read (`POST …/requests/{id}/owner-approval` with `{ version }`): a request
corrected in the meantime, in the Basetool or through a connected application, answers `409` and
stays unapproved (`OrgUnitBankAccessServiceTest`, `grantOwnerApproval_staleVersion_*`).

The endpoint is `PUT /api/v1/bank/org-units/requests/{id}` with **PUT semantics** (an omitted field
clears it), guarded under the row lock by: ownership (a foreign id is **404**, never 403 — the same
per-user isolation `cancelOwn` uses, so the endpoint cannot probe which ids exist), still-`PENDING`
(`BANK_REQUEST_NOT_PENDING`), not-yet-approved, and the echoed `@Version` (409). REQ-BANK-045 still
binds, so an edit cannot blank a Begründung that the source account mandates.

**Audit:** `BOOKING_REQUEST_UPDATED` (REQ-BANK-012). **Notifications:** an edit clears the open
notices about the request (`BANK_BOOKING_REQUEST_CREATED`, `…_UPDATED`) and tells the same recipients
again with `BANK_BOOKING_REQUEST_UPDATED` — bank management, the account's grant holders and its
responsible holder, the requester excluded (`BANK_BOOKING_REQUEST_UPDATED_BY_REQUESTER`, seed V269,
REQ-NOTIF-018), so no approver acts on a notice that still shows the old amount. The staff queue and
the approval tab also pick the change up through the live-sync broadcast, and the approval chip flips
there without a reload.

**UI:** a per-row "Bearbeiten" modal in "Meine Anträge", rendered once per editable row rather than
as a primed singleton. The Empfänger picker is a **remote** combobox, which seeds itself from a
server-rendered `selected` option but cannot be primed through the `data-field-*` mechanism (that
writes the hidden value only, and the next blur restores the empty committed label). Per-row modals
also keep the echoed `version` correct after every fragment swap and need no new JS. They are
rendered **after** the table — a modal inside `<tbody>` is invalid HTML and the browser hoists it
out, detaching it from its row.

**Acceptance**

- [x] A requester edits their own pending, unapproved request; amount / Notiz / Begründung /
  destination / Empfänger are applied and `BOOKING_REQUEST_UPDATED` is audited.
- [x] Raising the amount past the requester's limit flips `requires_owner_approval` to true and
  records the approver class; staying under it leaves the request approval-free.
- [x] Editing an already-approved request is a 409 `BANK_REQUEST_ALREADY_APPROVED` and changes
  nothing; a decided request is a 409 `BANK_REQUEST_NOT_PENDING`; a foreign request is a 404; a
  stale version is a 409.
- [x] An edit cannot blank a Begründung the source account mandates (REQ-BANK-045).
- [x] The edit action and its modal are withheld once the approval has been granted; cancel stays.
- [x] An edit publishes `BankBookingRequestUpdatedEvent` with the new amount, which supersedes the
  open `…_CREATED` / `…_UPDATED` notices and is seeded to the recipients of a new request.

**Enforced by:** `BankBookingRequestServiceTest` (apply + audit + update event, approval re-arming,
already-approved 409, not-pending 409, foreign 404, version 409, mandatory-Begründung guard),
`NotificationRuleEngineIntegrationTest` (V269 rule),
`OrgUnitBankAccessServiceTest` (re-derivation over/under the limit, foreign 404 before resolving),
frontend `OrgUnitBankPageControllerMvcTest` (modal renders after the table, withheld once approved),
`BankOrgUnitRequestsE2eTest` · **Code:** `bank/internal/BankBookingRequest` (relaxed `updatable`),
`bank/internal/UpdateBankBookingRequest`, `bank/internal/BankBookingRequestService#updateOwn`,
`bank/internal/OrgUnitBankRequestService#updateOwnBookingRequest` / `#resolveApprovalRouting`,
`bank/web/OrgUnitBankController`, `bank/api/BankConflictException`,
`bank/internal/BankAuditEventType`, frontend `bank/web/OrgUnitBankProxyController`,
`audit/web/AdminAuditLogPageController` (audit filter), `templates/bank/org-unit-bank.html` ·
**ADR:** [ADR-0133](../adr/0133-editable-pending-booking-requests.md)

### REQ-BANK-062 — Four-eyes for every booking request

> **Linked Bank contract** — apply this request four-eyes rule to linked
> authorisation-only and HOLDER_TRANSFER requests. Existing direct authority and Admin exception
> remain. A narrow integration outcome grants Bank staff no general order edit right and cannot
> bypass strict invalid-responsibility protection.

The member who raised a booking request **MUST NOT grant its owner approval and MUST NOT confirm it**
A second person decides. If the requester would otherwise be permitted to act on the request,
the guard returns `BANK_FOUR_EYES_REQUIRED` (409). The check runs in
`BankBookingRequestService` under the row lock, after the pending and version guards, for `confirm`
and for the grant of the owner approval; revoking an approval is not a grant and stays open.

- **Reject stays open to the requester.** A rejection moves no money and is in effect the cancel the
  requester may do anyway.
- **Direct bookings are not requests.** A bank employee's direct deposit, withdrawal and transfer,
  a payout to themselves included, are unchanged.
- **The holder exemption stays** (ADR-0123): a responsible holder's own request needs no owner
  approval, the second person is the bank employee who confirms it, and the holder may not confirm
  it themselves.
- **Admin is not bound.** An admin MAY grant and confirm their own request (emergency path). Bank
  management and bank employees are bound.
- **The surfaces follow the rule.** `callerMayConfirm` on the staff queue is `false` for the
  requester; the "Fremde Anträge" approval list omits the caller's own requests unless the caller is
  an admin.
- A request whose only eligible confirmer is its requester stays `PENDING` until another employee
  with the grant, a member of the bank management or an admin confirms it.

**Acceptance**

- [x] Confirming or granting the owner approval of one's own request is a 409
  `BANK_FOUR_EYES_REQUIRED` if the requester otherwise has the matching right. An unrouted
  KRT request gives the OL no approval right (REQ-BANK-047), so the approval gate returns 403.
- [x] An admin confirms and approves their own request.
- [x] The requester rejects their own request.
- [x] The queue marks the caller's own request as not confirmable; the approval list omits it for a
  non-admin.

**Enforced by:** `BankBookingRequestServiceTest` (requester refused, admin allowed, reject allowed,
queue flag, approval list) · **Code:** `bank/internal/BankBookingRequestService`,
`bank/api/BankProblemCode`, `bank/api/BankConflictException` · **ADR:**
[ADR-0251](../adr/0251-four-eyes-for-every-bank-booking-request-admin-excepted.md)

### REQ-BANK-061 — Purpose reference

> **Linked Bank contract** — extend the purpose contract for accepted
> optional aUEC actions/accounts: direct/requested deposits, withdrawals, account/holder transfers
> and no-ledger authorisation. This scopes the CARTEL/SPECIAL, DEPOSIT/WITHDRAWAL-only baseline
> below. Each account/action retains Bank policy; public member/connected-client payloads cannot
> set an arbitrary purpose.
>
> Keep opaque purpose and stable logical operation reference with distinct attempts, actual
> depositor/payee, requester, custodian and frozen fee terms. Correlate direct outcomes and later
> reversals without assuming every operation has a request transaction. Replay protects the Bank
> ledger as well as order effects; a connected-client creation key is not automatic coverage.

`BankLinkedPayments` submits a typed payment under the current authenticated Bank actor and its
opaque `BankLinkedAttempt`. V401 stores the attempt's identity, submitted rate and Bank fee. The
existing staff queue and detail show the frozen terms, with the actual counterparty separate from
the applicant. A custody-only request uses its two registered custodians for the movement and Bank
staff authority for the decision. A successful authorisation stores its principal, account,
and deciding actor in `bank_authorisation`, with the custodian when applicable. The deciding
actor remains with the historical act during account merges. Staff see **Authorised** in the
existing confirmed request set. A new Bank attempt uses the current configured rate. A
replacement checks its basis against the exact failed Bank attempt, retaining the same rate
across a setting change. The owning operation can verify that a selected active custodian
matches its known registered member without obtaining Bank custody data.

A linked deposit into an Order account holding enters the ordinary staff queue. The request
retains the actual depositor and leaves the receiving custodian for staff to select. Confirmation
requires an active registered custodian and records the usual account and custody legs.
A linked withdrawal from an Order account holding enters the queue the same way: it names the
actual payee but no custodian, and it always waits for a confirming employee, also when the
applicant could book directly. That employee selects the paying active registered custodian, who
must not be the payee. The submitted payment names the fee bearer: for an Order-account payout
the KRT account bears the fee and its coverage is checked with the account's at confirmation; for
a new Order provision the funding account bears principal and fee (REQ-BANK-033, ADR-0438).
Only Bank staff name a custodian in a new linked submission; for anyone else the Bank refuses it
(403), and the linked account options offer custodians to Bank staff only. A replacement by anyone
else keeps the effect and the custodians of the failed request it replaces.
A linked account-only transfer checks source coverage and records a zero-fee debit and credit
between active accounts. Custody totals remain unchanged. Account-only authorisation applies
the same debit controls and records the authorising actor and account.

**Acceptance**

- [ ] The internal contract covers approved actions/accounts/outcomes with opaque linkage and actual parties, without foreign aggregates.
- [ ] Duplicate/replacement attempts cannot create a second effective Bank posting or logical payment.
- [x] A linked Order-account withdrawal waits for the confirmer's custodian, refuses the payee and inactive custodians, and keeps four-eyes for staff applicants.
- [x] A new linked submission naming a custodian is refused without Bank staff authority, and the linked custodian options are empty for non-staff callers.

A purchasing request carries `purpose_kind` (`PURCHASING_DEAL`) and
`purpose_ref` (an id the bank never reads), both or neither (a check constraint). They are set only
through the bank's command API `bank.api.PurposeBoundRequests`, never by the member or staff REST
surface, are immutable, and are returned read-only on the request (`purposeKind`, `purposeRef`); the
staff queue shows a chip for the kind. The booked transaction is reached through the request's
`resultingTransactionId`.

- `requestWithdrawal` raises a `WITHDRAWAL` from an active `CARTEL` or `SPECIAL` account to a named
  member and takes a generated justification (REQ-BANK-045); a `CARTEL` withdrawal is routed through
  the KRT ladder (REQ-BANK-047), a `SPECIAL` withdrawal needs the bank's confirmation only.
- `requestDeposit` raises a `DEPOSIT` into such an account and needs no owner approval.
- `cancel` withdraws a pending request of the given kind on behalf of its owner.
- The caller becomes the requester, so REQ-BANK-062 keeps them from granting or confirming it.
- Any other account type, a closed account and a `TRANSFER` are refused (400).

**Enforced by:** `PurposeBoundRoutingTest`, `BankPurposeBoundRequestServiceTest`,
`BankLinkedPaymentsIntegrationTest` (account withdrawals) · **Code:**
`bank/api/PurposeBoundRequests`, `bank/internal/BankPurposeBoundRequestsService`,
`bank/internal/OrgUnitBankRequestService#raisePurposeBoundRequest`, `V287__bank_booking_request_purpose.sql`,
`bank/internal/BankLinkedBookings`, `V479__allow_linked_withdrawals_with_confirmer_custodian.sql`,
`V482__record_the_fee_bearer_of_linked_account_payouts.sql`
· **ADR:** [ADR-0254](../adr/0254-a-bank-booking-request-may-carry-an-opaque-purpose.md),
[ADR-0435](../adr/0435-an-order-account-payout-leaves-the-custodian-to-bank-staff.md),
[ADR-0438](../adr/0438-personal-holders-reach-the-bank-only-through-accounts.md)

### REQ-BANK-063 — Purpose observer

> **Linked Bank contract** — synchronous Bank-owned outcomes cover
> linked direct/requested posting, final no-ledger authorisation and later reversal, plus refusal/
> cancellation. The composition adapter uses only the two public domain APIs. JobOrder owns its
> operations/effects; Bank imports no JobOrder internals/aggregates. Required handlers are
> unambiguous and fail closed when absent. Effect-bearing calls join one transaction; refusal of
> the owning effect/audit rolls back the Bank decision/posting too.
>
> Check active attempt and frozen terms under one deterministic protocol for Bank request/account
> and order resources. Decided/superseded attempts cannot later add an effective posting. Reversal
> identifies its original linked effect; REQ-ORDERS-075 owns pure-Bank versus actual-game order
> consequences. Genuine game-transfer confirmation needs the known actual-payment fact;
> authorisation/same-player purpose changes need no fabricated transfer.

**Target acceptance**

- [ ] Direct/requested/no-ledger/reversal outcomes reach the owning adapter atomically or fail closed.
- [ ] Confirmation/cancel/replacement/reversal races have one effective result and invalid responsibility rolls back the Bank outcome.

`BankLinkedEffectHandler` prepares each decision before Bank locks, then receives the synchronous
typed outcome inside the Bank transaction. A reversal resolves its original attempt from the
posting and prepares the owner before locking the original and affected accounts. The Bank
checks for a prior reversal while holding the original posting lock. Replacing a failed request
locks that request before acquiring accounts. Bank paths acquire shared account locks in
PostgreSQL UUID order. The purpose owner can cancel an exact unexecuted request during terminal
cleanup after proving its Order guard is already held. The Bank then records and announces the
ordinary cancelled outcome in the same transaction.

For a purchasing request, the Bank calls the purpose's `BookingRequestPurposeObserver` when it
confirms, rejects or cancels the request. The observer runs inside the Bank's
transaction, with the request id and, on confirmation, the booked transaction; the owner finds its
own record by the request id.
The owner's state equals the request's state when the transaction commits; an observer that throws
rolls the bank's decision back. A request without a purpose calls no observer. A cancellation the
owner itself asked for through `PurposeBoundRequests#cancel` is reported like any other, so an
observer treats the call as idempotent.

**Lock order (amendment, [REQ-PATCH-042](patch-change.md#req-patch-042--pending-bank-requests-from-before-the-live-time-are-cancelled)).**
Before the Bank locks a purpose-bound request for a decision (a confirmation, a rejection, a
cancellation by its requester, the currency wipe), it reads the request's purpose without loading
the request and calls the observer's `beforeDecision`, which locks the owner. The owner's own
cancellation through `PurposeBoundRequests#cancel` already holds that lock. Owner, request and
accounts are therefore locked in one order on every path, the order a linked decision follows
through `BankLinkedEffectHandler#beforeEffect`.

**Enforced by:** `BankPurposeBoundRequestServiceTest`, `PurchasingRequestObserverTest`,
`PurchasingDealCurrencyWipeLockOrderIntegrationTest` · **Code:**
`bank/api/BookingRequestPurposeObserver`, `bank/internal/BankBookingRequestService`,
`bank/internal/BankPurposeObservers`, `bank/internal/BankBookingRequestRepository#findPurposeById` ·
**ADR:**
[ADR-0254](../adr/0254-a-bank-booking-request-may-carry-an-opaque-purpose.md)

### REQ-BANK-064 — Collective read of the viewable org-unit bank accounts

`GET /api/v1/bank/org-units/accounts/visible` returns, as one paged read, the accounts the caller
may view on the **org-unit bank page** (`/org-unit-bank`), with what the home dashboard's „Bank"
widget (REQ-UI-034) shows. It adds no visibility rule; there are no personal accounts
(REQ-BANK-001).

- **Who sees what.** The same rule as the org-unit bank page: `BankAccessJudgement#canView`
  over the active accounts (REQ-BANK-021, -035, -037). The bank-staff view (`/bank`) does not count.
  Every member sees at least the KRT (`CARTEL`) account, so the result is never empty for a member.
- **The active context's set.** The set follows the active org-unit pin like the page, its balances
  and the drill-in (REQ-ORG-032): pinned, the org-unit and Bereich accounts of the pinned unit only;
  unpinned, the caller's whole reach (an admin every active account). The KRT account, the cartel
  bank account and the Sonderkonten do not depend on the pin.
- **Paged and sorted in the backend.** The read takes the standard `page` / `size` and answers a
  `PageResponse` (REQ-API-005) with the true `totalElements`; visibility is decided in Java, so the
  page is cut in memory and only its accounts' figures are loaded. The order is fixed by the backend
  and takes no client sort field (a `sort` parameter is ignored): the KRT (`CARTEL`) account first,
  then the accounts owned by the active org-unit context (the pinned unit, or every unit the caller
  is a direct member of when none is pinned — the units of the union, REQ-UI-026), then all others,
  each part by account number, `id` as the tiebreaker. The widget requests page 0 with its row count
  as `size`.
- **Per account:** id, account number, name, type, owning org unit, current balance, balance target
  (when set, REQ-BANK-036) and the 30-day series of daily end-of-day balances with its net delta, as
  on the org-unit bank cards (`BankTrendCalculator`, no per-account query).
- **Nothing else.** No holders, no custody, no history, no booking or request capability.
- **Outside the bank role space.** Authenticated members only, like `GET
  /api/v1/bank/org-units/balances`, whose contract (overseen accounts only) stays unchanged.
- **Live.** A committed bank change already announces itself in the `orgunit-bank` room; the
  widget refetches this read on such a frame. No new room.
- **Not audited** (a read) and not a new metric: `http_server_requests` covers the route.

**Acceptance**

- [x] The read returns exactly the accounts the org-unit bank page lists for the same caller and
  pin, with balance, target and the 30-day series.
- [x] A plain member gets the KRT account; a pin narrows the org-unit and Bereich accounts to the
  pinned unit's.
- [x] The KRT account comes first, the active context's accounts next, the rest by account number;
  page 0 with `size` 3 returns the first three of that order and the true `totalElements`.
- [x] The response carries no holder or custody data.

**Enforced by:** `OrgUnitBankAccessServiceTest` (visible set equals the page's set, the pin narrows
the set, KRT for a plain member, active context), `OrgUnitBankVisibleAccountsQueryTest`
(backend order, paging, figures), `OrgUnitBankControllerTest` (route, member gate, `page` / `size`
binding, no sort), `OrgUnitBankVisibleAccountDtoTest` (no holder field), `ScopeKernelTest`
(pin-free oversight scope), `AuthorizationMatrixTest`, `NoStoreApiScopesTest` · **Code:**
`bank/internal/OrgUnitBankAccessService#listViewableActiveAccounts`,
`bank/internal/OrgUnitBankVisibleAccountsQuery`, `bank/internal/OrgUnitBankVisibleAccountDto`,
`bank/web/OrgUnitBankController#listVisibleAccounts` · **Related:** REQ-BANK-021, REQ-BANK-035,
REQ-BANK-037, REQ-API-005, REQ-UI-034, REQ-ORG-032, ADR-0299

### REQ-BANK-065 — A deposit shows what the depositor transfers with the in-game fee

A depositor pays the in-game transfer fee on top of what arrives (REQ-BANK-033). So that a member
knows straight away how much to send for the requested amount to land on the account, every place
that states a deposit amount to be transferred shows a small line **„Mit Gebühr: X aUEC"** beneath
it, with `X = amount + round(amount × rate)` in whole aUEC, HALF_UP — the backend's
`amount + TransferFeePolicy.feeOn(amount, basis)` formula — and the separators of the page language
(`3.015.000` in German, `3,015,000` in English), like the amount above it.

- **Request queue** (`/bank/requests`): under the amount of every **pending** deposit request.
- **Own and foreign requests** on the org-unit bank page (`/org-unit-bank`): under the amount of
  every **pending** deposit request.
- **Request dialog** (org-unit bank page and account drill-in) and **direct-booking dialog**
  (`/bank`, `/bank/requests`, account detail): a live line under the amount field while the
  operation is a deposit and the amount is positive; hidden for withdrawals and transfers, which
  keep their own fee preview (REQ-BANK-033).
- **No rate, no line.** A rate of `0`, or a rate that failed to load, hides the line; a confirmed,
  rejected or cancelled request shows none, because the rate it was paid at may differ.
- **The rate** comes from `GET /api/v1/bank/transfer-fee-rate`, open to every authenticated caller
  (it carries the org-wide rate and no account data). Display only: the ledger books what it booked
  before.

**Acceptance**

- [x] A pending 600 000 aUEC deposit at 0.5% shows „Mit Gebühr: 603.000 aUEC" in the German
  queue; a withdrawal shows no such line.
- [x] The dialogs show the live line for a deposit and hide it for a withdrawal or transfer.
- [x] `withTransferFee` adds `round(amount × rate)` HALF_UP and returns the whole amount without a
  rate.

**Enforced by:** `BankRequestsPatternRenderTest#showsTheDepositAmountWithTheTransferFee`,
`MoneyFormatTest` (`withTransferFee_*`), the backend `authorization-matrix.txt` entry of
`getTransferFeeRate` · **Code:** `frontend/kernel/web/MoneyFormat#withTransferFee`,
`bank/bank-requests.html`, `bank/org-unit-bank.html`, `bank/fragments/bank-movement-modal.html`,
`bank/fragments/org-unit-bank-views.html`, `static/js/bank/bank-previews.js#updateDepositGross`,
`backend/bank/web/BankBookingController#getTransferFeeRate` · **Related:** REQ-BANK-033,
REQ-BANK-022, REQ-BANK-023, REQ-UI-037

### REQ-BANK-066 — A hidden org-unit bank account answers like an unknown one

Every org-unit bank route that takes an account id in its path
(`/api/v1/bank/org-units/accounts/{id}` and everything below it) answers an account hidden from the
caller with the **same `404` and the same problem detail** as an id that does not exist, so account
ids cannot be probed by comparing the two answers.

- **Read routes** — the drill-in, `/transactions`, `/balance-series`, `/statement`: hidden means
  `BankAccessJudgement#canView` is false (REQ-BANK-021, -035, -037).
- **Settings routes** — `/settings`, `/balance-target`, `/visibility/…`, `/approval-limit/…`: hidden
  means the caller may neither view the account nor set its target, configure its visibility or
  configure its approval limits. A disclosed account whose control the caller lacks still answers
  `403` (REQ-BANK-035, -036, -041). The holder and admin rights follow the active context like every
  other role power (REQ-ORG-032): a responsible holder pinned to another of their units and an admin
  pinned to another unit hold no right on an org-unit or Bereich account outside the pin, so its
  settings answer like an unknown account. The Bankleitung's approval-limit right does not read the
  pin.
- **Not covered:** the staff side (`/api/v1/bank/accounts/{id}`) already denies both alike, and a
  deposit request may target any active account by design (REQ-BANK-042).

**Acceptance**

- [x] Each listed route answers an unknown and a hidden id with a `NotFoundException` of the same
  detail and touches no ledger, statement or audit code.
- [x] A viewer without a settings control gets `403` on the settings routes; a holder pinned to
  another of their units and an admin pinned to another unit get the `404` of an unknown account.

**Enforced by:** `OrgUnitBankAccessServiceTest`
(`accountRoutes_answerHiddenAndUnknownAccountsWithTheSameNotFound`,
`getAccountSettings_byHolderPinnedToAnotherUnit_answersLikeAnUnknownAccount`,
`accountRoutes_byAdminPinnedToAnotherUnit_answerLikeAnUnknownAccount`, `*_byPlainViewer_*`),
`BankAccessRulesTest` (`settingsRights_pinned*`), `BankAccessCharacterisationTest` (the settings
routes under every pin), `OrgUnitBankVisibilityMatrixE2eTest` (the drill-in of a hidden Sonderkonto
and Staffel account answers `404` like an unknown id, through the real token chain) ·
**Code:** `bank/internal/BankAccessJudgement#access`,
`bank/internal/OrgUnitBankAccessService#requireAccess`,
`bank/internal/OrgUnitBankAccessService#requireDisclosedAccount`,
`bank/internal/OrgUnitBankSettingsService` · **Related:** REQ-BANK-021, REQ-BANK-035,
REQ-BANK-038, REQ-BANK-056, REQ-ORG-032

### REQ-BANK-067 — A request raised through a connected application shows where it came from

> **Linked Bank contract** — connected-client origin and scoped idempotency are separate from the
> internal attempt identity. The own snapshot, change feed and staff queue cover the existing
> connected-client request scope. They omit aUEC Order-linked requests, including feed tombstones.
> Correction and cancellation of a linked request through a connected client answer the shared
> `404`. The connected-client raise cap counts the pending requests in its own snapshot across
> channels. Posted Bank transactions follow the existing account views and redactions.

A booking request a connected application raised through the exchange (REQ-BXCH-004) records that
application in `bank_booking_request.client_id`, the registry client id the exchange gate admitted;
a request raised in the Basetool has none. The column is set once, when the request is raised, and
a correction through another channel keeps it.

- **The badge.** The staff queue (REQ-BANK-023), the approvers' "Anträge an unsere Konten"
  (REQ-BANK-046) and the request's own page (REQ-BANK-068) show "über <Anwendung>" next to the
  requester, with the registry's display name of the application, or its id once the registry no
  longer holds it (`clientName` on the request DTO).
- **Plain text.** Reason and note render as text (`th:text`), so a link in them is not clickable;
  the badge's hint says the text is the requester's.
- **The exchange.** The own requests (REQ-BXCH-003) and the staff queue (REQ-BXCH-005) answer the
  same value as `client`.

**Acceptance**

- [x] A request raised through the exchange records the client, which the own requests and the
  staff queue answer (`ExchangeBankRequestWritesTest`).
- [x] The staff queue badges a request raised through a connected application and not a web one,
  and a link in the justification renders as text (`BankRequestsPatternRenderTest`).

**Enforced by:** `BankBookingRequest#clientId`, `BankRequestClientNames`, `BankBookingRequestDtos`
(backend) · `bank/fragments/bank-request-origin` (frontend) · V366 · **Related:** REQ-BANK-023,
REQ-BANK-046, REQ-BANK-068, REQ-BXCH-004 · **Issues:** #3113, #3119, #3159

### REQ-BANK-068 — One booking request has a page of its own

`/bank/requests/{id}` shows one booking request: its type, status, approval state, account and
target, amount, requester, justification and note, and once decided when, by whom and why; for a
request a currency wipe cancelled the reason is the patch change (REQ-PATCH-042). It is the
page the exchange staff queue's `link` opens (REQ-BXCH-005), so it is open to every signed-in member
and the backend decides what it shows.

- **Who sees it.** `GET /api/v1/bank/org-units/requests/{id}` answers for the requester
  (REQ-BANK-022), the bank staff who see the request's account (REQ-BANK-009, REQ-BANK-023) and its
  approvers (REQ-BANK-041, REQ-BANK-046), the approvers judged in the active context like their
  approval itself (REQ-BANK-034, REQ-ORG-032); four-eyes keeps the requester out of the approvers
  (REQ-BANK-062). Anyone else and an unknown id get the same `404`, and the page shows "Antrag nicht
  gefunden". A requester who is neither staff nor approver reads it without the staff note
  (REQ-BANK-054), as in their own list.
- **Where to act.** The page decides nothing itself. While the request is pending it leads bank staff
  into the staff queue (`/bank/requests?focus={id}`), an approver to "Anträge an unsere Konten"
  (`/org-unit-bank?focus={id}#tab=fremde`) and the requester to their own requests; the one primary
  button is the action the caller can take now.
- **Live.** A decision, an approval, a correction or a cancellation by anyone re-renders the detail
  card in place (REQ-FE-015): a member listens in the org-unit bank room, a bank-staff account
  without a membership role in the bank-staff room, since every request write publishes to both
  (`BankRequestPageControllerMvcTest`), a write through a connected application included: the
  backend announces those itself (REQ-XCH-030).

**Acceptance**

- [x] The requester, a granted employee (with `callerMayConfirm`) and an approver read the request;
  a foreign member, an employee without a grant on the account and an unknown id get `404`; the
  staff note reaches staff and approvers, never the requester (`BankRequestViewTest`).
- [x] The page renders the details and the right way to act for staff, approvers and the requester,
  its `requestDetail` fragment resolves, and a hidden request shows the empty state
  (`BankRequestPageControllerMvcTest`); the client reads the backend's `404` as no request and
  still fails on every other error (`OrgUnitBankRequestsBackendClientTest`).

**Enforced by:** `BankBookingRequestViewService`, `OrgUnitBankRequestService#viewRequest`,
`OrgUnitBankController#getRequest` (backend) ·
`BankRequestPageController`, `templates/bank/bank-request.html`, `bank-livesync.js` (frontend) ·
**Related:** REQ-BANK-023, REQ-BANK-041, REQ-BANK-062, REQ-BXCH-005 · **Issues:** #3120, #3160

## Tests

### Bank access characterisation matrix

`BankAccessCharacterisationTest` (backend, `bank/web`) pins the web outcome of every bank access
rule against Postgres, through the real endpoints and the real token chain, with roles seeded in
`user_roles`. It is the baseline the move of the rules behind one bank access policy must keep
(#3154, #3155), and the exchange routes answer the same rows (`REQ-BXCH-*`).

- **Matrix** (`BankAccessMatrix`): 14 actors (member, Staffelleiter, SK lead, Bereichsleiter,
  Profit-Bereichsleiter, OL member, bank employee without a grant, with a flagless grant and with
  each grant flag, Bankleitung, admin, pending registration) × 9 accounts (own, Spezialkommando's
  and foreign `ORG_UNIT`, `AREA`, `CARTEL`, `CARTEL_BANK`, `SPECIAL` with and without a view grant,
  a closed account) × 28 operations (views, lists, settings, holder view, foreign requests and
  staff queue; raising each type, correcting, cancelling, confirming by type, rejecting, approving,
  four-eyes; configuring visibility, target, limits and the KRT tiers; staff direct bookings) ×
  3 amount bands (below `T1`, between `T1` and `T2` and over the member limits, above `T2`) ×
  3 active-org-unit pins (none, own Staffel, own Bereich) where they matter: 5,362 cases.
- **Expected outcomes:** `src/test/resources/bank/bank-access-matrix.tsv`, one line per case with
  the status and the problem code or the access-relevant fields of the answer. A run writes what
  it observed to `backend/build/bank-access-matrix/bank-access-matrix.tsv`; an intended change of
  an outcome replaces the recorded file in the same PR, and the reviewer reads the diff.
- **Reuse:** the seeded world (`BankAccessSeeder`, `BankAccessWorld`) and the case list are
  independent of the web driver (`BankWebAccessDriver`), so another path runs the same rows with a
  driver of its own.

### Bank access policy

Every bank access rule is decided by `BankAccessPolicy` for an explicit `BankActor` read from the
database (ADR-0352). `BankAccessRulesTest` drives its four queries for explicit actors,
`DatabaseBankActorsTest` the actor read (the exchange actor, and a web caller whose token attests no
second factor, hold no Admin; REQ-SEC-082), and
`BankAccessPolicyRulesTest` keeps the security context out of the policy and every role or seat
read out of the rest of the bank.

## Out of scope

- **Accounts for individual players** — an explicit owner decision: players appear only
  as holders (custody dimension, REQ-BANK-003), never as account owners.
- **Implicit automated money flows** from missions/operations/orders remain excluded.
  The explicit optional aUEC integration (`AuecBankComposition`, ADR-0357) is the REQ-BANK-019 exception;
  [orders-auec-bank.md](orders-auec-bank.md) owns its order effects. Other automatic profit flows
  and progress-to-ledger behavior are not authorised.
- **Interest, loans, bank-levied fees and currencies other than aUEC.** The in-game transfer fee
  of REQ-BANK-033 is not a bank fee: it models aUEC the game itself destroys.
- **Booking by org-unit members.** Members reach the org-unit bank page (REQ-BANK-021, -035…-038):
  the accounts they may view, a read-only history and a Halter-redacted Kontoauszug, and booking
  *requests* (REQ-BANK-022, -039…-042). Booking, holders, grants and the audit log stay a bank-staff
  (audit: admin) surface.
- **Request auto-expiry** — requests do not expire; they are confirmed, rejected, cancelled or
  edited (REQ-BANK-056). Creation and decision both notify (REQ-BANK-026).
- **English PDF variants** — statements/exports render German labels (from the message bundles, so
  a locale switch stays cheap later).
- **External holders** — a holder is always a registered tool user (Open question 5).

## Open questions

1. ~~**Final role naming**~~ — **Resolved:** the Basetool roles are `Bank Employee` /
   `Bank Management`, seeded as `BANK_EMPLOYEE` / `BANK_MANAGEMENT` (REQ-BANK-007).
2. ~~**Transfer destination rule**~~ — **Resolved:** a direct transfer needs the destination to be
   visible to the employee (REQ-BANK-011); a transfer *request* may target any active account and its
   confirmation skips that check (REQ-BANK-040).
3. ~~**Reversal permission**~~ — **Resolved:** `POST /api/v1/bank/transactions/{id}/reversal` is
   gated `BANK_MANAGEMENT`; employees ask management to correct a booking.
4. **Statement number/archival** — statements are generated on demand and not persisted;
   if the org wants numbered, archived statements, that becomes a follow-up requirement.
5. **Holders without a basetool account** — v1 requires every holder to be a registered
   tool user (picked via the user lookup, handle snapshotted). Allowing free-text
   external holders would be a small spec change; decide at Phase 1 review.
   **Partly resolved (2026-07-05, #994):** external free-text parties are now allowed for the
   deposit/withdrawal **counterparty** (Einzahler/Empfänger, REQ-BANK-044). External **Halter**
   remain out of scope — this question stays open only for the custody dimension.

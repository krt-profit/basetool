> **Doc type:** Living spec. Last reviewed: 2026-12-04.
> **Owner area:** ORDERS / BANK
> **Status:** The ordinary order actions use the synchronous Bank integration and its
> [Bank-owned capabilities](bank.md#req-bank-061--purpose-reference). Acceptance evidence is
> recorded against each requirement below.
> **Related ADRs:** [ADR-0357](../adr/0357-optional-auec-bank-effects-use-a-thin-composition-adapter.md),
> [ADR-0358](../adr/0358-one-configured-transfer-fee-policy-serves-bank-and-orders.md),
> [ADR-0435](../adr/0435-an-order-account-payout-leaves-the-custodian-to-bank-staff.md),
> [ADR-0437](../adr/0437-a-deposit-into-an-order-account-position-leaves-the-custodian-to-bank-staff.md),
> [ADR-0438](../adr/0438-personal-holders-reach-the-bank-only-through-accounts.md),
> ADR-0232, ADR-0251, ADR-0254, ADR-0352, ADR-0353.

# Optional Kartellbank use for aUEC job orders

## Canonical boundary

This is the canonical home of the order meaning of optional Bank use: economic mapping, delayed
order effects, attempts, recovery and reversal consequences. The core monetary model lives in
[orders-auec.md](orders-auec.md); shared responsibility, participation and invalid-responsibility
rules live in [orders-core.md](orders-core.md). Reusable Bank authority, request, ledger and fee
contracts remain in [bank.md](bank.md). Their requirements are linked here rather than redefined.

The Bank command, request and ledger capabilities belong to [bank.md](bank.md). The connected-client
Bank surface is governed by the frozen contract in [bank-exchange.md](bank-exchange.md).

## Requirements

### REQ-ORDERS-069 - Optional Bank use preserves the complete independent order flow

Bank handling is preselected for every new monetary operation, so the standard journey uses the
Bank throughout. The complete Bank-free journey remains available through an explicit selection
for each operation, without Bank accounts, roles, custodians, requests or transactions. Creation
still needs only the minimal order fields; no Bank setup is a creation prerequisite. This is a
per-operation choice, not an order-wide operating mode. The selected Bank handling creates only
that operation's coupling; order progress, responsibility and completion do not automatically post
to the Bank. No missing configuration, denied request or unavailable Bank service silently turns
a Bank-enabled operation into a Bank-free one.

Bank use may accompany new provision during procurement, use of existing Bank funds, internal
collection, requester handover and returns. The user selects it in the corresponding ordinary order
action; Bank handling starts enabled, and Bank-free handling must be deliberately chosen.
Reuse its amount, actual parties and purpose without a second entry workflow. Bank staff
book directly only under the applicable Bank authority; other actors raise a permitted request.
There is no required retrospective-linking workflow for arbitrary old transactions.

The actual economic boundary selects the representation:

| Economic change | Optional Bank representation | Order effect |
| --- | --- | --- |
| Money first enters the collection account | DEPOSIT to the selected account, with the registered receiving custodian confirmed in Bank | Provision in the order's collection-account position on first attribution |
| Order money held outside the Bank enters the collection account | Account-only DEPOSIT naming the personal holder or the requester as depositor; the confirming Bank employee selects the receiving custodian | Collection from the holder, or a requester return, into the order's collection-account position; no new provision |
| A personal holder hands order money over to the designated requester account | Account-only DEPOSIT into the designated account naming the holder as depositor; the confirming Bank employee selects the receiving custodian | Net handover to that designation; no new provision |
| Money leaves Bank custody | WITHDRAWAL from the selected account to the actual payee; Bank staff name the paying custodian of a new provision, otherwise the confirming Bank employee selects it | A new provision onto a personal holder, or a payout from a collection-account position to a designated person |
| Account ownership changes without a game payment | Account-only TRANSFER between the collection account and the designated requester account | Debit the collection position and record net handover, or credit a collection position and reduce net handover on a requester return |
| Account ownership changes with a game payment | TRANSFER between the selected accounts with actual custodians | Reallocation or designated requester handover/return, with the actual payment terms |
| Custody changes between Bank custodians, principal account ownership unchanged | No new order form; only the Bank replacement of an earlier HOLDER_TRANSFER attempt under REQ-BANK-031 keeps it | Settlement to a beneficiary of that earlier attempt; no repeat provision or fulfilment |
| Existing Bank funds are authorised for this order without an account/custody movement | Successful authorisation under REQ-BANK-022/-023/-024, without a ledger transaction | First authorised order provision once, to the selected account position |
| Both sides remain outside Bank custody | No Bank posting; explicitly select Bank-free handling | The independent order action under that explicit choice |

An order can use the collection account throughout. A deposit credits the order's position in
that account after Bank confirmation. A subsequent account-only transfer delivers to the
designated requester account. The order records both effects without a personal money holder.
Bank staff select or confirm the actual registered receiving custodian for the deposit.
The account transfer changes account balances and leaves custody and game fees unchanged.
A collection-account position can also pay out to a person designated as requester recipient,
with or without a member account. The order submits an account-only WITHDRAWAL that names the
position's account and the person as payee but no custodian. The request always waits for a
Bank employee other than the submitter, who selects the paying custodian at confirmation; the
payee cannot be that custodian (ADR-0435, REQ-BANK-061). The order shows neither the custodian
nor a custody choice, and the payout sends the payee no notice. Confirmation debits the position
by the principal and records the net handover to that designation. In the movement dialog, the
handover to the requester from a funded collection position lists the active designated accounts
and the active person designations as recipients: a designated account receives the account
transfer, a person the payout. For a person the dialog states that Bank staff choose the paying
custodian when they book it. The order's linked attempts and history name the payout and its
payee and do not state a reported game payment for it.
Money a personal holder keeps outside the Bank enters the collection-account position through a
collection with Bank handling. The order submits an account-only DEPOSIT that names the
position's account and the holder as depositor, but no receiving holder and no custodian. A
requester who returns personally received money into the Bank uses the same deposit, with the
designation's person as depositor; it is bounded by the personal receipts, with pending returns
deducted. The request always waits, also for a Bank employee applicant, and the confirming
employee selects the receiving custodian (ADR-0437, REQ-BANK-061/-062). Until confirmation the
collection binds the principal at the holder, the return counts as pending, and the position
shows nothing. Confirmation debits the holder, or reduces the net handover and reopens a completed
order whose delivery falls below the target, and credits the position with the principal. Such a
deposit takes no new provision, receiving holder, custodian or chosen depositor.
With Bank handling, a collection and a requester return of a personal receipt book only into an
order account position: the order refuses a deposit, holder transfer or withdrawal that books them
onto a personal holder, in preview and submit. A Bank replacement of a rejected attempt keeps that
attempt's form. The movement dialog offers neither a receiving holder nor a choice of Bank effect
for them. It states that the money goes onto the order's account position and that Bank staff
choose the receiving custodian, and its preview names the account as destination.
A handover from a personal holder to a designated requester account with Bank handling is an
account-only DEPOSIT into the account the designation names. It names the holder as depositor and
no custodian, always waits, and the confirming employee selects the receiving custodian
(ADR-0438). Until confirmation it binds the principal at the holder and credits no handover;
confirmation debits the holder and records the net handover to that designation. A personal holder
has no other Bank form: the order refuses a withdrawal, transfer or holder transfer from a personal
holder for a handover, purpose handover or settlement to a beneficiary, in preview and submit. The
movement dialog offers no Bank choice for a purpose handover or a settlement. For a handover with
Bank handling to a person designation it states that personal holders hold only money outside the
Bank and that such a handover is recorded without the Bank.
The same collection-account position can receive successfully authorised existing Bank funds.
A requester-account return reverses the direction and requires debit-equivalent authority on the
requester account. Its principal is bounded by the still-unreturned receipt from that particular
collection position, with pending returns deducted. Final confirmation restores that position and
reduces the net handover without new provision or unit credit.
Returns of a personal receipt, onto a personal holding without the Bank or into an account
position through it, draw only from receipts funded by personal holdings, even when the same
requester designation also received money from a collection account. Each path deducts its own
pending returns from the corresponding receipts.
A designated Bank account returns a personal receipt with Bank handling by an account-only TRANSFER
from that account into an order account position the member picks, without custodian, fee or game
payment (ADR-0438). It requires debit-equivalent authority on the designated account and follows
that account's transfer route: a permitted direct booking posts it, otherwise it waits for the
Bank's decision. Until then it counts as pending; confirmation credits the picked position, reduces
the net handover and reopens a completed order whose delivery falls below the target. The order
refuses a return from a designated account onto a personal holder. The return action offers the
designation to current order unit writers with a transfer route on that account and an available
personal receipt, and it does not offer the designation's own account as the target. The Bank
options disclose the source only when it is among that caller's admitted transfer
accounts. The general order view checks independent Bank account visibility in the current
active org-unit context (REQ-ORG-032). The same context governs ordinary source-account choices,
previews, new submissions and replacements, including authorisation-only provision. A member
may use their whole Bank reach with no selected unit. Cross-unit deposit and transfer-destination
selection and Bank staff authority follow their own Bank rules.

The order suggests the responsible unit's eligible collection account. An authorised designation
can use the requesting unit's account or another eligible Bank account. The form uses the order's
own position and designation to select the accounts for handover and return, including when the
underlying account identifier is masked. The handover to the requester offers the order's account
position as the money's source and prefers it while it holds money and a designated account or
person designation is active. A handover from there to the designated account needs neither a
personal holder nor a Bank custodian and books the account-only transfer; to a person it is the
payout above. Suggestions contain only permitted references
and the order's position revision. Account releases and shortages use the existing settlement
action.

Entering or leaving the Bank does not repeat an already recorded provision or unit contribution.
Four million newly contributed and six million first provided from existing Bank funds is ten
million provision, regardless of how many related Bank records explain it.

**Acceptance**

- [ ] A complete explicitly selected Bank-free journey, including accountless holders and split handovers, needs no Bank object or right.
- [ ] Early deposit, existing-fund provision, collection, delivery and return each have an explicit ordinary-action Bank choice.
- [ ] The same provision is not counted again when later deposited, withdrawn or transferred in the Bank.
- [ ] Ordinary progress/completion creates no implicit Bank transaction.
- [ ] A receipt funded by a collection account is unavailable to a return into a personal holding and remains returnable to its original position.
- [x] A payout from a collection position to a designated person waits without a custodian; a second Bank employee selects the paying custodian, and confirmation debits the position the principal and delivers it.
- [x] Ordinary source accounts outside a selected unit are absent and refused in preview and submit. Permitted cross-unit credit destinations remain selectable and the shared order view masks Bank account identifiers outside the active context.
- [ ] Each new operation preselects Bank handling; an earlier Bank-free choice does not silently carry forward.
- [ ] A denied, incomplete or unavailable Bank path produces no automatic Bank-free effect and does not bypass existing-fund approvals.
- [x] With Bank handling, a handover to the requester draws on the order's account position for a designated account or a designated person without a personal holder or a custodian choice.
- [x] A collection from a personal holder and a requester return of a personal receipt deposit into the order's collection-account position: they wait for the confirmer's custodian, then credit the position without a receiving personal holder or new provision.
- [x] With Bank handling, a collection or a requester return of a personal receipt onto a personal holder is refused in preview and submit, and the movement dialog sends both as the deposit into the account position.
- [x] With Bank handling, a handover from a personal holder to a designated account deposits into that account: it waits for the confirmer's custodian, then debits the holder and records the net handover.
- [x] A designated account returns a personal receipt by an account-only transfer into the order account position the member picks, without a fee, and reduces the net handover.
- [x] A Bank withdrawal, transfer or holder transfer from a personal holder, a Bank settlement and a Bank return onto a personal holder are refused in preview and submit; the movement dialog offers no Bank choice for a purpose handover or a settlement.

**Enforced by:** The independent-path checkpoint runs both worked examples in
`JobOrderMoneyIntegrationTest`. It scopes Bank account, holder, grant, request, transaction,
posting and audit checks to the example actors, units, named parties and order. A contextual
Profit Logistician and an ordinary member exercise the direct-handover path in
`JobOrderMoneyE2eTest.contextualWriterCompletesWithoutBankOrCentralCollection`.
`DomainMapTest`, `ModuleBaselineTest`, `ModularityTest` and `TableOwnershipTest` enforce the
JobOrder module's independent boundary. `JobOrderLinkedBankIntegrationTest.linkedBankFundingHonoursTheActiveOrgUnit`
checks account choices, preview, submission and account visibility through HTTP and PostgreSQL.
`JobOrderAccountPayoutIntegrationTest` runs the collection-position payout from submission to
the second employee's confirmation, and through its rejection, order cancellation, currency wipe
and reversal; `V480__allow_order_account_payouts.sql` admits its attempt and operation.
`JobOrderAccountDepositIntegrationTest` runs the collection and the requester return into the
position from submission to confirmation, through rejection with a Bank replacement and reversal
with a correction. It refuses a receiving holder, custodian, chosen depositor, order-funded fee,
provision and every other account-only return; `V481__book_order_deposits_on_account_positions.sql`
admits the attempt and operation. Its `aBankCollectionOntoAPersonalHolderIsRefused` and
`JobOrderLinkedBankSettlementIntegrationTest.aBankRequesterReturnOntoAPersonalHolderIsRefused`
refuse the Bank forms that book onto a personal holder, and
`JobOrderBankMoneyE2eTest.depositsPersonalMoneyIntoTheAccountPosition` runs both deposits through
the order dialog and the Bank's confirmation.
`V483__book_personal_holder_bank_payments_through_accounts.sql` admits the handover deposit into a
designated account and the transfer back from it. `JobOrderBankMoneyE2eTest.creditsAndReturnsThroughAccountPositions`
hands a personal holding over into the designated account, confirms it in the Bank, and returns it
by the transfer into a collection position, and
`JobOrderBankMoneyE2eTest.settlesWithAnAccountlessBeneficiaryOutsideTheBank` settles without a Bank
choice. `testOrdersMoneyPlayerBankJs` covers the handover deposit, the transfer back and the
explanation for a handover to a person. `JobOrderLinkedBankSettlementIntegrationTest` runs the
transfer back from submission through confirmation, rejection and reversal, bounds it by the
personal receipt and refuses every Bank settlement and withdrawal from a personal holder.
`testOrdersMoneyAccountMovementJs` covers the account route of the requester handover with its
transfer and payout terms, and `OrderMoneyAccountPayoutRenderTest` the payout's labels.
`JobOrderBankMoneyE2eTest` delivers through the account route without a holder or custodian, and
`JobOrderBankMoneyE2eTest.paysAPersonOutOfAnAccountPosition` runs the payout through the order
dialog and the Bank's confirmation.

### REQ-ORDERS-070 - Existing Bank funds require debit-equivalent authority before availability

An order may use existing active accounts. Suggest the affected unit's account, such as the providing
Profit unit for an early deposit or the requesting unit for delivery. Explicit alternatives must
pass the Bank's rules. Do not create an account for each order.

Existing funds may remain in the selected Bank account. Account-only authorisation records the
order's position in that account. The order refuses an authorisation or a deposit of new
provision onto a personal holder, because a personal holder holds only money outside the Bank
(ADR-0438). Bank custody remains the independent global dimension of REQ-BANK-003/-006.

The Bank's authorisation-only contract in REQ-BANK-022/-023/-024 applies before provision becomes
available. Account selection or order write rights do not authorise spending. A pending account-owner
approval is insufficient. At final Bank confirmation or authorised direct action, the single funding
account must cover the amount made available. Ten million cannot be provided from six million.

This check creates no Bank reservation, aggregate allocation pool or guarantee against later
independent Bank dispositions. It does not sum other orders' earmarks. A known subsequent shortage
uses the ordinary holding correction or real-shortage rules. A loss or release against an order's
collection position changes its purpose balance without a Bank posting or a change to its original
provision or contribution. The first successful provision counts once even though the Bank ledger
remains unchanged. A factual correction cannot make more Bank-funded principal available than the
effective authorisation or the first-provision Bank withdrawal approved.

**Acceptance**

- [ ] Unauthorised or merely pending Bank funds are unavailable to the order.
- [ ] Final authorisation of ten million from a six-million account is refused without an order effect.
- [ ] Successful authorisation leaves Bank account/custody totals unchanged, stores its traceable outcome and credits provision once.
- [ ] Other orders' allocations neither reserve nor reduce the Bank account balance used by this check.

### REQ-ORDERS-071 - Bank parties and requester destinations are explicit

Keep the authenticated requester/recorder, actual depositor/payee, organisational account and actual
Bank custodian distinct. An order holder is not automatically a Bank custodian. Accountless Kartell
members remain usable order holders and counterparties through the agreed authorised writers;
Bank custodians retain their registered-user prerequisite. A transfer out of Bank custody to an
unregistered order holder is a withdrawal to a counterparty, not a Bank-holder transfer.

Order-originated deposit requests preserve the actual depositor, including a named accountless
member, separately from their authenticated requester. An explicit account/identity selection is
required; names alone do not establish identity, custody or a fee exemption.

Authorised writers on either the requesting or responsible side may designate an existing Bank
account as a requester handover target, subject to Bank access. Executed credit to that designated
account is a handover without a later mandatory payout to a player. Money credited there ceases to
be procurement holdings. An arbitrary deposit on another account does not fulfil the order.
A designated account shows its account name wherever the caller may view that account in the
current Bank context, and a numbered designation label otherwise.

Only Bank staff name a Bank custodian when they submit an order's Bank effect (ADR-0438). A new
provision paid out of a Bank account to a personal holder names the paying custodian when a Bank
employee submits it, and books directly under that employee's Bank authority. Anyone else submits
it without a custodian: it waits, and the confirming Bank employee selects the paying custodian.
The order offers custodian choices only to Bank staff. A deposit into an order account position
or a designated account names its depositor but no custodian; the confirming Bank employee selects
the receiving custodian (ADR-0437, ADR-0438). A Bank replacement of an earlier attempt keeps that
attempt's custodians.

**Acceptance**

- [ ] Recording an accountless member's deposit through another account retains both the real depositor and authenticated requester.
- [x] A Bank employee names the paying custodian of a provision payout to a personal holder and books it directly; anyone else submits it without a custodian, and it waits for the confirmer's choice.
- [x] A new submission that names a custodian is refused for a submitter without Bank staff authority; a Bank replacement keeps the earlier custodian.
- [ ] A designated account shows its name to a caller who may view it and a numbered label to anyone else.
- [ ] Multiple actual deposits using different registered Bank custodians credit the same order collection-account position without creating a personal order holder.
- [ ] An account-only transfer of ten million from the collection account to the designated requester account delivers ten million with two account postings and zero custody change.
- [ ] A request or account-owner approval alone does not credit delivery.
- [ ] A matching name neither creates a Bank custodian nor proves a no-transfer purpose change.
- [x] A deposit from a personal holder or a requester into the collection-account position names the actual depositor and no custodian; the confirming Bank employee selects it.

**Enforced by:** `testOrdersMoneyPlayerBankJs` covers the deposits and the transfer back that name
no custodian, and `testOrdersMoneyBankJs` the provision payout with and without a custodian.
`BankLinkedPaymentsIntegrationTest` refuses a custodian named without Bank staff authority, also in
a replacement that changes the failed request's effect or custodians.
`JobOrderBankMoneyE2eTest.paysANewProvisionOutToAHolderWithoutACustodian` runs a member's provision
payout without a custodian through the dialog and the Bank's confirmation.
`JobOrderAccountDepositIntegrationTest` checks the depositor and the confirmer's custodian of a
deposit into the collection-account position.

### REQ-ORDERS-072 - One real fee has one funding source and a preserved calculation

Use the shared configured fee policy of REQ-BANK-033 and ADR-0358. Submitted coupled terms retain
its rate snapshot and whole-aUEC HALF_UP fee; Bank and order use the same basis. No manual fee
amount/rate override is introduced. Historical corrections use the historical basis; a new actual
payment uses the rate applicable to that new operation.

For ordinary source-order-funded transfers, the source order holding covers recipient principal
plus the fee under the core aUEC rules. Explicit genuinely additional fee provision may be part of
the same permitted action.

For Bank HOLDER_TRANSFER, which a Bank replacement of an earlier settlement to a beneficiary keeps,
REQ-BANK-031 continues to charge CARTEL. The order source loses principal only, the beneficiary receives the
principal, and the KRT-funded fee is visible separately. It neither requires another order fee
provision nor counts as procurement nor consumes order stock twice. For four million at an
illustrative 0.5%, holder A moves from 4 to 0 and the settlement records 4 paid; the Bank charges
20,000 to CARTEL and A's global custody. This is one game cost represented in both views.

A payout from a collection-account position to a person is KRT-funded the same way (ADR-0435).
The position loses the principal only and the designation receives it; the fee, fixed at
submission from the current rate, is visible separately as KRT-funded. Four million at 0.5%
debits the position 4,000,000, delivers 4,000,000 and charges 20,000 to CARTEL and the
custodian the Bank employee selects.

A deposit into a collection-account position from a personal holder or a requester's personal
receipt is depositor-funded (ADR-0437): the depositor pays the in-game fee privately on top
(REQ-BANK-065), and the order books no fee. Collecting four million into the position at 0.5%
debits the holder 4,000,000 and credits the position 4,000,000; the depositor transfers 4,020,000.
A handover deposit from a personal holder into a designated account is depositor-funded the same
way (ADR-0438): handing over four million debits the holder 4,000,000 and delivers 4,000,000.
A transfer back from a designated account into an order account position is fee-free, because no
custodian and no game payment take part.

When an actual Bank withdrawal first provides funds to a player, the receiving principal is the
new order provision and the Bank funding account bears the separate fee. This holds also when the
confirming Bank employee selects the paying custodian: the Bank records the funding account, not
the KRT account, as the fee bearer of that payout (ADR-0438, REQ-BANK-033). At 0.5%, a 4,000,000
aUEC payment requires 4,020,000 aUEC of Bank coverage. The order credits 4,000,000 aUEC as
available provision and eligible unit credit. Its history shows the 20,000 aUEC Bank-funded fee
separately. The Bank applies its established withdrawal authority and approval limits.

A true purpose change at the same actual player without a game transfer is fee-free in the order
and its Bank representation, including the scoped withdrawal exemption and a same-custodian
account transfer. Account permissions and approvals remain required. This classification is not
an editable fee override.

**Acceptance**

- [x] A later configured rate does not reprice a submitted coupled attempt or its ordinary retry.
- [ ] A KRT-funded holder-transfer fee changes neither principal provision nor order holdings beyond principal.
- [x] A collection-position payout binds and debits only the principal and shows its KRT-funded fee separately.
- [x] A collection into the collection-account position debits the holder the principal only and books no order fee.
- [x] A handover deposit into a designated account books no order fee, and the transfer back from it books none either.
- [x] A provision payout whose custodian the confirmer selects debits the funding account principal and fee and charges the KRT account nothing.
- [ ] Source-order-funded and KRT-funded expenses reconcile separately.
- [ ] A first-provision Bank withdrawal credits 4,000,000 aUEC and displays its separate 20,000 aUEC Bank-account-funded fee after successful debit coverage of 4,020,000 aUEC.
- [ ] A proven same-player purpose change charges zero while retaining debit-equivalent authority.

**Enforced by:** For attempts in the retired holder-based forms,
`JobOrderLegacyLinkedAttemptIntegrationTest` binds a Bank settlement from a personal holder to its
principal plus the order-funded fee until the Bank pays the beneficiary, and keeps the submitted
rate and fee in the Bank replacement of a rejected handover after the configured rate changed.

### REQ-ORDERS-073 - Bank waiting protects local availability without fabricating financial effects

An independent order action is immediately effective. When Bank coupling is selected, its monetary
order effect waits for final Bank confirmation, even if the game payment has already happened.
Before that point, it credits no provision, recipient holding, unit contribution or requester
handover.

Document known actual payment facts and parties immediately. A player who records a Bank-coupled
payment states with that entry that the game payment is made; the form asks for no separate payment
confirmation, because the Bank employee's confirmation of the request verifies it. A payout from
a collection-account position is the exception: the custodian the Bank employee selects pays it
in the game at confirmation, so no game payment precedes the Bank decision. An unchanged booked source holding
must not imply that spent money remains physically present. Make affected money unavailable for
further spending within the order, at source and recipient. A pending new provision is not already
booked stock; a binding against booked holdings can use only existing source funds. Include
order-funded fees, but do not additionally bind KRT-funded fees from order holdings.

This is operation-local availability protection. It creates neither global wallet/Bank coverage nor
a new planned/sent/received transfer workflow or main JobOrder status. A successful HTTP call may
have raised a pending request instead of posting: only the authoritative outcome determines effect.

**Acceptance**

- [ ] A known actual coupled payment is visible before confirmation but cannot be spent again at either side.
- [ ] Pending contribution/delivery affects neither fulfilment nor unit contribution credit.
- [ ] Combined pending provision plus movement does not create a negative fictional source binding.
- [ ] An accepted pending result, including the existing KRT over-limit direct-to-request path, is not treated as booked money.

### REQ-ORDERS-074 - Bank and order share one effective operation outcome

Use the stable operation, immutable submitted terms, correction lineage and safe replay contract of
[orders-auec.md](orders-auec.md). Several Bank attempts belong to that same logical payment.
Duplicate clicks, lost responses, reloads and retries cannot create another operation, Bank posting,
fee, provision, contribution credit or handover. A known successful replay returns its authorised
recorded result; incompatible reuse of the same submitted identity is a conflict.

Bank confirmation and all matching order effects commit in one database transaction or remain
monetarily unchanged together. The owning JobOrder command checks the active attempt, frozen terms,
current valid responsibility and permitted lifecycle effect. A refused order effect, including
invalid responsibility, rolls back the Bank decision and Ledger effect. Bank outcome authority
confers no general order-edit rights. Missing/ambiguous required outcome handling fails closed.
A posted or authorised deposit of new provision that names an account as depositor makes that
account an assignee of the order in the same transaction
([REQ-ORDERS-080](orders-assignee-notes.md)); a rejected or cancelled attempt assigns nobody.

Retries of an unknown outcome inspect/continue the existing operation. An eligible replacement for
a rejected/cancelled attempt retains history and prevents the superseded attempt from posting.
Correcting an erroneous account or reported amount preserves old/new facts and required approvals;
it does not repeat the actual game payment. Submitted linked terms cannot be silently changed in
the generic Bank edit surface. A replacement of a failed linked deposit retains the exact earlier
Bank depositor snapshot, including after handle erasure or account deletion. The current Bank
receiving-custodian and admission checks still apply.

A real payment may be recorded without Bank participation only when factually appropriate and
authorised. Removing the Bank option cannot bypass approval of existing Bank funds or substitute
for the missing executed credit to a designated requester Bank account.

There is no partial confirmation inside a Bank request. If only three of a requested ten million
was actually paid, correct/replace that attempt to represent the actual three and its fee coherently.
The other seven remains demand; no automatic request is created. A later real instalment has its
own complete operation/request.

**Acceptance**

- [ ] Duplicate/replacement attempts cannot create a second effective Bank ledger or order payment.
- [ ] Failure of either domain or its audit rolls back the coupled decision without pretending to undo a real game payment.
- [ ] Invalid responsibility blocks coupled effects until the permitted responsibility transfer; no stale Bank callback bypasses it.
- [ ] Wrong-account repair and a partial actual payment require neither another game payment nor a misleading full confirmation.
- [ ] Unknown-result/reload recovery preserves the operation identity and permission checks.

### REQ-ORDERS-075 - Failure, cancellation and reversal preserve actual money facts

Rejecting/cancelling an attempt before any game payment creates no monetary booking and permits
release of its local binding. After an actual payment, keep its destination/facts visible and money
unavailable pending the normal correction or suitable replacement attempt. Do not invent a refund,
free source money or another game payment.

A waiting payout from a collection-account position counts as before any game payment, because
the Bank pays it only at confirmation. Its rejection or cancellation releases the position's
binding, and completing, rejecting or cancelling the order cancels it while it waits. It has no
repair editor; a corrected payout is a new operation. A reversal of a booked payout follows the
real-payment rule below.

A deposit into a collection-account position from a personal holder or a requester's personal
receipt is an actual payment made before the decision. Its rejection or cancellation keeps the
holder's binding, or the pending return, until a Bank replacement or a correction. The
replacement keeps the depositor and the position, and Bank staff select the custodian again; a
repair outside the Bank is refused. A reversal of the booked deposit follows the real-payment rule
below, and only a writer of the responsible unit corrects it. A handover deposit from a personal
holder into a designated account follows the same rule (ADR-0438).

A transfer back from a designated account into an order account position involves no game payment.
Its rejection or cancellation releases the pending return, and a reversal of the booked transfer
follows the pure Bank rule below: it removes the amount from the position and restores the
handover.

An attempt submitted in a holder-based form ADR-0438 retired keeps that form: a Bank withdrawal,
transfer or holder transfer from a personal holder, a Bank settlement, a Bank return onto a
personal holder, and an authorisation or deposit of new provision onto one. Its confirmation still
requires the parties it was submitted for: a custodian registered for the current user of the
paying or receiving holder, the recorded payee or depositor and the current designation. A
rejected one after an actual payment keeps its binding until a Bank replacement in the same form,
which may name another account but keeps the custodians and the rate, or until a reported deposit
of new provision, collection or handover to a person is recorded outside the Bank. A reversal of
the booked attempt follows the pure Bank or the real-payment rule below.

Completion/cancellation stops unexecuted ordinary procurement intentions. Actual payments and
necessary correction/settlement facts may still be recorded under valid responsibility and their
agreed rights. Cancellation of a pending attempt that wins a race prevents its later posting; a
confirmation that wins retains its effect. Order cancellation alone is not a ban on legitimate
cleanup, and cleanup never automatically reactivates the cancelled order.

For a pure Bank account/purpose posting actually reversed in the ledger, reverse its linked order effect
atomically and coherently with the Bank reversal. Preserve history and nonnegative holdings;
connected corrections may be necessary. Reversing a requester handover restores order funds to
the original holder or collection position and removes the handover. An effective or pending
account return must remain covered by its original collection-position receipt. Reversing the
account return removes the returned amount from that position and restores delivery. Recalculate
completion under the current target; a cancelled order stays cancelled.

A no-ledger authorisation has no ledger reversal. Its correction or release uses the ordinary
authorised actions; no separate revocation queue or workflow is introduced.

**Patch change (amendment, [REQ-PATCH-043](patch-change.md#req-patch-043--waiting-order-bank-attempts-from-before-the-live-time-are-cancelled)).**
A patch change's currency wipe cancels every attempt waiting since before its live time,
together with its pending Bank request, with the patch change as the reason. The cancellation
follows this requirement: it creates no booking and releases the attempt's local binding,
while an attempt whose actual payment was reported before the decision keeps its money
unavailable until a correction or a replacement. A collection-position payout releases its
binding. It runs whatever the order's status and responsibility, and the attempt history shows
the patch label.

For reversal of a Bank record linked to an actual player payment, retain effective order amounts
until a targeted authorised correction establishes the correct facts. Add the visible clarification
marker; a completed order may remain completed with that marker. Neither game principal nor a
consumed game fee is refunded by a bookkeeping reversal. Preserve the distinction between actual
KRT-funded cost and its Bank correction. Use ordinary correction/return actions, not another queue
or settlement workflow.

**Acceptance**

- [x] A failed attempt after actual payment does not free source money or repeat the payment.
- [ ] Confirmation/cancellation/replacement races have exactly one effective result.
- [ ] Pure Bank-only handover reversal restores the same holder and reopens only when appropriate; cancellation is never automatically undone.
- [x] Real-payment Bank reversal flags clarification while retaining posted order amounts until explicit correction.
- [x] A rejected, wiped or order-cancelled collection-position payout releases its binding; a reversed one flags clarification and keeps the delivery.
- [x] A rejected deposit into a collection-account position keeps its binding until a confirmed Bank replacement; a reversed one flags clarification that the responsible writer's correction resolves.
- [x] A rejected transfer back from a designated account releases the pending return; a reversed one removes the amount from the position and restores the handover.
- [x] An attempt in a retired holder-based form is not confirmed once its holder, payee, depositor or designation changed; a rejected one keeps its binding until a replacement in the same form or a record outside the Bank.
- [ ] Cleanup of a cancelled order respects both its limited scope and the strict invalid-responsibility gate.

The order retains each submitted attempt and its decision. The same operation identity can
recover the active result. A replacement uses the previous request's retained fee basis and
keeps the old revision visible in the order's linked attempt history. The repair editor previews
the corrected amount and its fee at the retained rate before submission. It sends the failed
revision and the deliberate account correction, if any. The server retains the parties and
custody coordinates and applies current Bank admission to the replacement. Recovery recognises
the acknowledged replacement revision before clearing its pending submission.
Booked holdings and usable
holdings are separate figures. A Bank account designation carries its account identifier only
for an actor who can currently view that account in the Bank. An account holding carries the
account's identifier and name under the same rule, so the order shows how much of its funds lies
on each Bank account by name; an actor who cannot view the account sees the amounts under a
generic label. A designated Bank account the actor cannot view is named by its number among the
order's designated accounts, the same in the recipient list and in the movement dialog.

**Enforced by:** For attempts in the retired holder-based forms, `JobOrderLinkedPartyIntegrityTest`
checks every party their confirmation requires: the custodian of the paying or receiving holder,
also after a merge, the recorded payee or depositor, the designated account of a handover transfer,
a superseded or inactive designation and the settlement beneficiary; it refuses an effect that
pays nobody. `JobOrderLegacyLinkedAttemptIntegrationTest` seeds such attempts through
`LegacyLinkedMoneyAttempts` and runs them through HTTP and PostgreSQL. A corrected source holder
is not paid through the stale custodian. A rejected handover keeps its binding until a Bank
replacement in the same form, and a rejected handover or provision deposit is recorded outside the
Bank. A Bank reversal of a handover transfer restores a pure handover to the same holder and
reopens the order, while one paid in the game keeps its figures and flags clarification.

### REQ-ORDERS-076 - Integration preserves access, evidence and external boundaries

Order readers receive only the agreed order financial facts and fee attribution. Bank linkage does
not expose global custody, additional account balances, private staff/approval notes, unrelated
transactions or the Admin audit. Current authorisation governs outcome lookup, replay and deep links;
knowledge of an operation/request identifier is not access.

Maintain the owning-domain synchronous audit, participant-readable history, scoped versions,
post-commit live updates and grouped notification causes under the core specifications. The original
requester is not the actor of a later Bank staff decision. A decided linked attempt names whoever
decided it for every order reader: the Bank staff member who confirmed, rejected or reversed it, or
whoever cancelled it. That name is the only Bank staff detail the order shows. An attempt a
currency wipe cancelled names the patch change instead. Existing Bank tasks, mute/priority rules
and private-note boundaries survive; no duplicate success notice bypasses a muted outcome.

Keep the separate Bank exchange contract unchanged: no new connected-client purpose request,
confirmation, booking or wider directory/allocation capability follows from this internal feature.
Existing connected-client idempotency is not automatic protection of an order operation. Published
request/queue projections need compatibility evidence for new internal meanings without changing
frozen wire shapes or exposing additional data.

Required verification includes real PostgreSQL financial/Bank/hierarchy races, coupled
rollback after domain/audit failures, repeated/mismatched submissions, correct pending availability,
rate snapshots and fee funding, both reversal modes, no-Bank journeys and selected-Bank journeys.
Bounded metrics cover waiting age/count, clarification, technical failure and integrity contradictions
without player/order/account/operation IDs, names or transaction amounts as metric labels. Legitimate
approval waiting is not itself a new deadline or technical failure.

**Acceptance**

- [x] Order views, history, links and outcomes expose no additional Bank data or private approval note.
- [x] A decided linked attempt names the deciding staff member or whoever cancelled it, and an account holding names its account only for an actor who can view that account.
- [x] Audit/live/notice causes explain each effective mutation once and preserve the correct actor and current access.
- [x] Frozen exchange schema/golden/capability tests retain their public contract for the new internal cases.
- [x] Appropriate database, security, contract, UI and observability checks cover both operating modes; no unimplemented test is marked as passing.

**Evidence**

- `JobOrderLinkedBankIntegrationTest.linkedOutcomeNamesTheStaffMemberWhoDecidedIt` verifies that
  a waiting attempt names nobody and that a confirmed and a rejected attempt name the deciding
  staff member. `linkedBankFundingHonoursTheActiveOrgUnit` verifies that an account holding
  carries the account name only where it carries the account identifier.
  `OrdersDetailPatternRenderTest` verifies both names on the order page.
- `JobOrderBankMoneyE2eTest.creditsAndReturnsThroughAccountPositions` covers the default Bank
  selection, recovery and wrong-account repair, linked approval and delivery, return to the
  collection position and private note exclusion. It passed in all six browser profiles at
  `d7ec1198b`. [Hosted E2E](https://github.com/krt-profit/basetool/actions/runs/43087989837)
- Full App CI passed at `be43dcd29`. The focused PostgreSQL run at that revision passed all 19
  cases in `JobOrderLinkedBankIntegrationTest` and all five in
  `JobOrderLinkedBankSettlementIntegrationTest`. These cases exercise coupled audit rollback,
  cancellation and hierarchy races, rejected-payment binding, fee attribution and both reversal
  modes. [Hosted App CI](https://github.com/krt-profit/basetool/actions/runs/43098702371)
- The final focused review run passed 115 backend and 80 frontend cases. Its PostgreSQL tests
  verify that a new account provision checks the collection position version, an exact replay
  remains recoverable, and an account receipt cannot fund a return into a personal holding.
  The privacy cases verify that only the current corrected designation can be used for returns.
  The Exchange wire contract and OpenAPI generation checks passed in the same run.
- `BankLinkedPaymentsIntegrationTest` verifies the ten-million authorisation against six
  million of coverage, applicant and accountless depositor attribution, balanced account-only
  transfers, and the retained KRT-funded holder transfer fee. `JobOrderLinkedBankIntegrationTest`
  verifies pending funds, failed-payment repair, confirmation races against cancellation
  and hierarchy changes, and the treatment of a real payment when its ledger entry is reversed.
- Both `JobOrderLinkedBankIntegrationTest.linkedAuthorisationGroupsOutcomeAndRetainsApprovalTasks`
  variants passed in that PostgreSQL run. They verify the staff audit actor, approval task
  lifecycle, one Order credit without a Bank posting, one preferred confirmation when unmuted
  and suppression of the fallback when muted. The expanded
  `JobOrderBankMoneyE2eTest.creditsAndReturnsThroughAccountPositions` passed in a separate
  isolated Chromium run. It verifies that a staff confirmation refreshes the Order while
  preserving the next deposit's amount, account and Bank choices in the writer's open draft.
- `BankLinkedPaymentsIntegrationTest.ordinaryMembershipCannotAuthoriseFundsFromAHiddenAccount`
  verifies hidden-account admission. In `JobOrderMoneyPrivacyIntegrationTest`,
  `correctingAFalseHolderLinkRevokesReadershipAndRetainsTheHandover` and
  `correctingDirectRequesterDesignationRevokesFalseHistoricalReadGrant` verify revocation
  after correction. The browser journey verifies private-note exclusion from Order history.
- Against main at `34bc84efb`, the published Exchange OpenAPI and schemas are byte-identical. The
  generated internal relay document differs only by the shared `ProblemDetail.x-problem-codes`
  extension entry `MONEY_PROVISION_REFUSED`. This preserves the Exchange runtime vocabulary,
  endpoints and wire shapes. See [REQ-XCH-039](external-exchange.md#req-xch-039--the-relay-surface-has-its-own-internal-openapi-document)
  and [REQ-API-019](api-conventions.md#req-api-019--every-problem-code-is-registered-once-and-documented).
  Hosted App CI at `be43dcd29` passed `ExchangeWireContractTest`, `ExchangeGoldenAnswerTest`,
  `ExchangeRoutesContractTest` and the Bank Exchange request scope tests.
  [Hosted App CI](https://github.com/krt-profit/basetool/actions/runs/43098702371)
- The linked-money dashboard signals and passing contradiction alert test are recorded in
  [REQ-OBS-011](observability.md#req-obs-011--business-metrics-basetool_).
- The integrated S15 tree passed the Gradle wrapper's `spotlessApply build --continue` against the
  published `v1.23.4` release. Of that release's contracts only the exchange schemas have a
  previous-release comparison
  ([REQ-XCH-026](external-exchange.md#req-xch-026--the-contract-grows-additively-under-exchangev1));
  the backend's OpenAPI documents have none since ADR-0269. The isolated Chromium runs cover both
  operating modes and the expanded Bank draft assertion.

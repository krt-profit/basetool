# ADR-0438 — Personal holders reach the Bank only through accounts

- **Status:** Accepted
- **Date:** 2026-12-04
- **Deciders:** Repository owner (@greluc)
- **Related:** spec REQ-ORDERS-069, REQ-ORDERS-070, REQ-ORDERS-071, REQ-ORDERS-072, REQ-ORDERS-075
  ([`orders-auec-bank.md`](../specs/orders-auec-bank.md)) · REQ-BANK-033, REQ-BANK-061
  ([`bank.md`](../specs/bank.md)) · [ADR-0435](0435-an-order-account-payout-leaves-the-custodian-to-bank-staff.md)
  (the account payout) · [ADR-0437](0437-a-deposit-into-an-order-account-position-leaves-the-custodian-to-bank-staff.md)
  (the collection and return deposit)

## Context

An aUEC order keeps money with personal holders, who hold it in the game outside the Bank, and on
account positions, its share of a Bank account. ADR-0437 sent a Bank-handled collection and the
return of a personal receipt into an account position. Other Bank forms still started or ended at
a personal holder: a handover, purpose handover or beneficiary settlement from a holder through a
withdrawal, transfer or holder transfer; an authorisation or deposit of new provision onto a holder;
and a return from a designated account by a withdrawal to a receiving holder. In each, an order
member chose the Bank custodian, and money inside the Bank could appear as a personal holding.

The owner decided that money in the Bank belongs on an account, that personal holders hold only
money outside the Bank, and that only Bank staff choose custodians.

## Decision

1. **Handover into a designated account.** A handover from a personal holder to a designation with a
   Bank account submits an account-only `DEPOSIT` into that account. It names the holder as
   depositor and no custodian, always waits, and the confirming Bank employee selects the receiving
   custodian. The depositor pays the in-game fee privately (`fee_funding = 'DEPOSITOR'`); the order
   books no fee.
2. **No other Bank form from a personal holder.** The order refuses a withdrawal, transfer or holder
   transfer from a personal holder for a handover, purpose handover or settlement, and a Bank
   settlement as a whole. A handover to a person designation, a purpose handover and a settlement
   to a beneficiary are recorded without the Bank.
3. **Return from a designated account.** A designated account returns a personal receipt by an
   account-only `TRANSFER` into an order account position the member picks. It is bounded by the
   personal receipts with pending returns deducted, involves no custodian, fee or game payment, and
   follows that account's transfer route. It replaces the withdrawal to a receiving holder.
4. **Provision.** A new provision reaches a personal holder only as a withdrawal from a Bank account.
   A Bank employee names the paying custodian and books directly; anyone else submits it without a
   custodian, it waits, and the confirming employee selects one. The funding account bears principal
   and fee in both cases. The order refuses an authorisation or a deposit of new provision onto a
   personal holder.
5. **Bank staff name custodians.** The Bank refuses a new linked submission that names a custodian
   unless the submitter has Bank staff authority, and offers custodian choices to Bank staff only.
   A Bank replacement of a failed attempt keeps that attempt's form and custodians.
6. **The Bank records the fee bearer.** `BankLinkedPayment.AccountWithdrawal` carries a `FeeBearer`:
   `KRT` for the Order-account payout of ADR-0435, `ACCOUNT` for a new provision. V482 stores it on
   the Bank's linked attempt and sets it for the existing account payouts.
7. **Storage.** V483 admits the attempt shapes of the handover deposit, the account-only provision
   withdrawal and the transfer back, and points the destination-position foreign key at the
   transfer's target account.

## Consequences

- No new Bank effect books money inside the Bank onto a personal holder, and no order member who is
  not Bank staff chooses a custodian.
- A handover to a person and a beneficiary settlement from a personal holder lose their Bank form;
  the dialog explains why a handover to a person has none and hides the Bank choice for the others.
- Earlier attempts of the retired forms keep working: their Bank replacement, confirmation and
  reversal follow the form they were submitted with.

## Alternatives considered

- **Keep the withdrawal from a personal holder with a staff-chosen custodian.** Rejected: a personal
  holder holds money outside the Bank, so a Bank withdrawal from one has no Bank custody behind it.
- **The requester designation chooses the target of a return.** Rejected by the owner: the member
  who records the return picks the order account position.
- **A non-staff provision payout always books directly with the member's own custodian.** Rejected:
  only Bank staff choose who pays in the game.

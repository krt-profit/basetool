# ADR-0437 — A deposit into an order account position leaves the custodian to Bank staff

- **Status:** Accepted
- **Date:** 2026-12-03
- **Deciders:** Repository owner (@greluc)
- **Related:** spec REQ-ORDERS-069, REQ-ORDERS-071, REQ-ORDERS-072, REQ-ORDERS-075
  ([`orders-auec-bank.md`](../specs/orders-auec-bank.md)) · REQ-BANK-061, REQ-BANK-062, REQ-BANK-065
  ([`bank.md`](../specs/bank.md)) · [ADR-0435](0435-an-order-account-payout-leaves-the-custodian-to-bank-staff.md)
  (the payout counterpart) · [ADR-0357](0357-optional-auec-bank-effects-use-a-thin-composition-adapter.md)
  (thin composition adapter)

## Context

An aUEC order keeps money in two places: personal holders, who hold it in the game outside the
Bank, and account positions, its share of a Bank account. A collection from a personal holder or a
requester return with Bank handling was a deposit to a receiving personal holder: the order member
chose that holder and the Bank custodian, and the order recorded the money as that holder's. The
money then sat in the Bank but appeared as a personal holding, and Bank staff never chose who
received it in the game.

The owner decided that money in the Bank belongs on the order's account position, that personal
holders hold only money outside the Bank, and that Bank staff choose the receiving custodian when
they book the deposit, as they already do for a new provision deposited into a position
(REQ-BANK-061).

## Decision

1. A `COLLECTION` from a personal holder and a `REQUESTER_RETURN` of personally received money may
   submit an account-only `DEPOSIT` to the order's account. It names the holder, or the requester
   designation's person, as depositor and names no receiving holder, custodian or chosen depositor.
   The Bank side is the existing `BankLinkedPayment.AccountDeposit`; the Bank needs no change.
2. The request always waits. The confirming Bank employee selects the receiving custodian
   (REQ-BANK-062).
3. The attempt and its operation carry `destination_account_holding_id`, the position the deposit
   credits. V481 admits that shape: a deposit, a reported payment, no custodian, no receiving holder,
   no new provision and `fee_funding = 'DEPOSITOR'`.
4. The depositor pays the in-game fee privately on top (REQ-BANK-065). The order books no fee: the
   holder loses the principal only, and a return reduces the net handover by the principal.
5. While the request waits, the collection binds the principal at the holder and the return counts
   as pending against the personal receipts; the position shows nothing until confirmation.
6. The deposit is an actual payment made before the decision. A rejection or cancellation keeps the
   binding until a Bank replacement, which keeps the depositor and the position, or a correction. A
   repair outside the Bank is refused. A reversal marks the clarification, and only the responsible
   writer corrects it.

## Consequences

- Money collected from a personal holder into the Bank shows on the order's account position, not
  on the member who collected it, and Bank staff pick the custodian.
- The order dialog submits only the account-only deposit for a Bank-handled collection or requester
  return of a personal receipt. The order refuses a deposit, holder transfer or withdrawal that
  books either onto a personal holder; a Bank replacement of a rejected attempt keeps its form.
- If a holder paid the fee out of the order's money, a remainder stays with that holder until a
  shortage or correction records it.

## Alternatives considered

- **Keep the receiving personal holder and let staff override the custodian.** Rejected: the money
  would still appear as a personal holding although the Bank holds it.
- **An order-funded fee, as for a collection without the Bank.** Rejected by the owner: the depositor
  pays the in-game fee on top, as for every Bank deposit.
- **A custodian chosen in the order dialog.** Rejected: an order member who is not Bank staff sees
  only their own custodian roles, and the custodian is chosen at booking (REQ-BANK-022).

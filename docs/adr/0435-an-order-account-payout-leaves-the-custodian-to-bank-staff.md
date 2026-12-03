# ADR-0435 — An order-account payout leaves the custodian to Bank staff

- **Status:** Accepted
- **Date:** 2026-12-03
- **Deciders:** Repository owner (@greluc)
- **Related:** spec REQ-BANK-033, REQ-BANK-061 ([`bank.md`](../specs/bank.md)) · REQ-ORDERS-069
  ([`orders-auec-bank.md`](../specs/orders-auec-bank.md)) · [ADR-0039](0039-bank-holder-ledger-decoupled-from-accounts.md)
  (two-dimensional ledger) · [ADR-0052](0052-bank-transfer-fee-borne-by-debited-account.md) (the
  debited account bears the fee) · [ADR-0358](0358-one-configured-transfer-fee-policy-serves-bank-and-orders.md)
  (one fee policy)

## Context

With the Kartellbank, an aUEC order's collected money sits on the order's account holding. Paying
it out to a person needs a Bank withdrawal: an account leg, a custody leg and an in-game payment by
a Bank custodian. Every linked withdrawal so far named its custodian at submission, because the
order knew the personal holder who paid. Money on an account holding has no personal holder.

An ordinary Bank withdrawal leaves the custodian to the confirming employee, who knows who holds
the money in the game. A linked deposit into an order account holding already does the same for
the receiving custodian (REQ-BANK-061).

The owner decided that the payout is drawn from the account balance, that Bank staff choose the
paying custodian when they book it, and that the KRT account bears the transfer fee, as it does for
a custody transfer between custodians (REQ-BANK-031).

## Decision

1. `BankLinkedPayment.AccountWithdrawal(accountId, payee, terms)` is a new sealed case. It names the
   actual payee and no custodian. `Withdrawal` keeps its required custodian, so every switch over
   the payment states which kind it handles.
2. Such a request always waits in the staff queue. Bank routing and over-ceiling rules apply as for
   any withdrawal; an applicant who could book directly still needs a second employee
   (REQ-BANK-062).
3. The confirming employee selects an active registered custodian. Bank refuses the payee as the
   custodian, because a fee-free same-player payout cannot be proven at submission.
4. The account is debited the principal, the custodian the principal plus fee and the KRT account
   the fee. The fee is fixed at submission. This is the second exception to ADR-0052 after the
   custody transfer; the order is charged no fee.
5. The order's outcome callback carries no custodian. Who paid stays a Bank fact.
6. V479 lets a linked withdrawal omit `requested_holder_id` and requires the confirmed custodian on
   it. A linked custody transfer still needs both custodians.
7. On the order side the payout is a `HANDOVER` attempt on the account position, to a person
   designation without a Bank account, with `fee_funding = 'KRT'` and the principal as its only
   binding. It counts as paid at confirmation (`JobOrderLinkedMoneyAttempt#paidAtConfirmation`):
   a rejection, a cancellation or a currency wipe releases the binding, closing the order cancels
   it while it waits, and it has no repair. A reversal of the booked payout is a real-payment
   reversal and marks the clarification. V480 admits the attempt and its Bank-handled operation.

## Consequences

- A payout from an order's account no longer needs a personal holder or an order-side custodian
  choice.
- The KRT account statement shows the fee as a withdrawal leg of the payout. The monthly Bank
  report counts that leg as a KRT-funded fee, not as a payout.
- A staff applicant's own payout is slower, because it always waits for a second employee.
- A refund of such a payout into the order's account is a separate change.

## Alternatives considered

- **A nullable custodian on `Withdrawal`.** Rejected: `GamePayment.SAME_PLAYER` has no meaning
  without a custodian, and nothing would force each consumer to handle the missing one.
- **The order pays the fee from its account (ADR-0052).** Rejected by the owner: the payout moves
  money the bank already holds, like a custody transfer, so the KRT account bears the in-game cost.
- **Direct booking with a custodian picked in the order dialog.** Rejected: it would expose Bank
  custody to the order screen and break the rule that the custodian is chosen at booking.

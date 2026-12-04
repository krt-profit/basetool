/*
 * Profit Basetool - squadron-management web app.
 * Copyright (C) 2026 Lucas Greuloch
 *
 * SPDX-License-Identifier: GPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, version 3.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

import { bindBankAccounts } from '/js/joborder/orders-money-bank.js';
import {
    bankRecipients,
    orderHolders,
    setMoneyOptions,
} from '/js/joborder/orders-money-holders.js';
import { showMovementField } from '/js/joborder/orders-money-movement-parties.js';

/** @import { MovementDraft } from '/js/joborder/orders-money-recovery.js' */
/** @typedef {ApiDto<'JobOrderBankSelection'>} BankSelection */

/**
 * Binds Bank effects that involve personal Order holdings and actual custody. Money a personal
 * holder or a requester's person pays into the Bank lands on the Order's account position; the
 * confirming Bank employee picks its custodian (ADR-0437).
 *
 * @param {HTMLFormElement} form the movement editor
 * @param {HTMLSelectElement} kind the selected movement purpose
 * @param {string} url the order's money route
 * @param {() => void} onChange the draft refresh
 */
export function bindPlayerBankMovement(form, kind, url, onChange) {
    const recipient = form.elements.namedItem('recipientId');
    const account = form.elements.namedItem('bankAccountId');
    const custodian = form.elements.namedItem('bankCustodian');
    const target = form.elements.namedItem('bankTargetCustodian');
    const justification = form.elements.namedItem('bankJustification');
    const missing = form.querySelector('[data-money-custodian-missing]');
    const depositHint = form.querySelector('[data-money-account-deposit-hint]');
    if (
        !(recipient instanceof HTMLSelectElement) ||
        !(account instanceof HTMLSelectElement) ||
        !(custodian instanceof HTMLSelectElement) ||
        !(target instanceof HTMLSelectElement) ||
        !(justification instanceof HTMLInputElement) ||
        !(missing instanceof HTMLElement) ||
        !(depositHint instanceof HTMLElement)
    ) {
        throw new Error('The player Bank movement controls are missing');
    }
    const collecting = () => kind.value === 'COLLECTION';
    const samePlayer = () => kind.value === 'PURPOSE_HANDOVER';
    const returning = () => kind.value === 'REQUESTER_RETURN';
    const returnsFromAccount = () =>
        returning() && bankRecipients().some(({ id }) => id === recipient.value);
    const depositsToAccount = () => collecting() || (returning() && !returnsFromAccount());
    const deliversToAccount = () =>
        kind.value === 'HANDOVER' && bankRecipients().some(({ id }) => id === recipient.value);
    const type = () =>
        depositsToAccount() ? 'DEPOSIT' : deliversToAccount() ? 'TRANSFER' : 'WITHDRAWAL';
    const purpose = () =>
        collecting()
            ? 'collection'
            : depositsToAccount()
              ? 'settlementDeposit'
              : deliversToAccount()
                ? 'transfer'
                : 'withdrawal';
    const designatedAccount = () =>
        returnsFromAccount() ? accounts.personalReturnAccount(recipient.value) : undefined;
    const accounts = bindBankAccounts(url, account, purpose, onChange, designatedAccount);
    /** @type {string | undefined} */
    let returnAccount;
    let previousPurpose = purpose();
    let previousKind = kind.value;
    let previousType = type();

    /**
     * Sets the custodian fixed by the paying holder and offers a choice only where the Bank
     * account, not an Order participant, determines who pays or receives.
     *
     * @param {MovementDraft | null} draft the proposed player movement
     * @param {boolean} enabled whether the personal Bank fields apply
     */
    const sync = (draft, enabled) => {
        const previousReturnAccount = returnAccount;
        returnAccount = designatedAccount();
        missing.hidden = true;
        showMovementField(account, enabled);
        if (returnAccount) account.disabled = true;
        depositHint.hidden = !(enabled && depositsToAccount());
        showMovementField(custodian, enabled && !!returnAccount);
        const nextPurpose = purpose();
        const nextType = type();
        if (
            kind.value !== previousKind ||
            nextType !== previousType ||
            returnAccount !== previousReturnAccount
        ) {
            previousKind = kind.value;
            previousType = nextType;
            custodian.value = '';
            target.value = '';
        }
        if (nextPurpose !== previousPurpose || returnAccount !== previousReturnAccount) {
            previousPurpose = nextPurpose;
            accounts.sync();
        }
        showMovementField(target, enabled && deliversToAccount());
        showMovementField(justification, enabled && !depositsToAccount());
        if (
            accounts.loading() ||
            !enabled ||
            depositsToAccount() ||
            !draft ||
            draft.command === 'movements/reassignment'
        ) {
            return;
        }
        const source = orderHolders().find(({ id }) => id === draft.terms.sourceHolderId);
        const choices = accounts.custodians();
        const eligible = choices.flatMap(({ id, name }) =>
            id && name ? [{ id, label: name }] : [],
        );
        const paying = returnAccount
            ? eligible
            : choices.flatMap(({ id, name, userId }) =>
                  source?.userId && userId === source.userId && id && name
                      ? [{ id, label: name }]
                      : [],
              );
        setMoneyOptions(custodian, paying);
        setMoneyOptions(target, eligible);
        if (returnAccount || paying.length > 0) {
            if (!returnAccount) custodian.value = paying[0]?.id || '';
            return;
        }
        custodian.value = '';
        const unmatched = source?.label || '';
        missing.textContent = unmatched
            ? (missing.dataset.named || '').replace('{0}', () => unmatched)
            : missing.dataset.unnamed || '';
        missing.hidden = false;
    };

    /** @returns {BankSelection | null} complete Bank terms for this purpose */
    const selection = () => {
        const accountId = accounts.selection()?.id;
        if (accounts.loading() || !accountId) return null;
        if (depositsToAccount()) {
            return { type: 'DEPOSIT', accountOnly: true, accountId, paymentReported: true };
        }
        if (!custodian.value || (deliversToAccount() && !target.value)) return null;
        return {
            type: type(),
            custodianId: custodian.value,
            paymentReported: !samePlayer(),
            accountId,
            ...(deliversToAccount() ? { targetCustodianId: target.value } : {}),
            ...(justification.value.trim() ? { justification: justification.value.trim() } : {}),
        };
    };

    return {
        refresh: accounts.load,
        refreshSelection: accounts.refreshSelection,
        canReturnFromBank: (/** @type {string} */ id) => !!accounts.personalReturnAccount(id),
        depositsToAccount,
        /** @returns {number} the revision of the selected account's Order position, 0 before it exists */
        positionVersion: () => accounts.selection()?.version ?? 0,
        /** @returns {string | undefined} the name of the selected account */
        accountName: () => accounts.selection()?.name,
        sync,
        selection,
    };
}

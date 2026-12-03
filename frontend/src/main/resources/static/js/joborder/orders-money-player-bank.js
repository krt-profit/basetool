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
 * Binds Bank effects that involve personal Order holdings and actual custody.
 *
 * @param {HTMLFormElement} form the movement editor
 * @param {HTMLSelectElement} kind the selected movement purpose
 * @param {string} url the order's money route
 * @param {() => void} onChange the draft refresh
 */
export function bindPlayerBankMovement(form, kind, url, onChange) {
    const effect = form.elements.namedItem('bankEffect');
    const recipient = form.elements.namedItem('recipientId');
    const account = form.elements.namedItem('bankAccountId');
    const custodian = form.elements.namedItem('bankCustodian');
    const target = form.elements.namedItem('bankTargetCustodian');
    const justification = form.elements.namedItem('bankJustification');
    const missing = form.querySelector('[data-money-custodian-missing]');
    if (
        !(effect instanceof HTMLSelectElement) ||
        !(recipient instanceof HTMLSelectElement) ||
        !(account instanceof HTMLSelectElement) ||
        !(custodian instanceof HTMLSelectElement) ||
        !(target instanceof HTMLSelectElement) ||
        !(justification instanceof HTMLInputElement) ||
        !(missing instanceof HTMLElement)
    ) {
        throw new Error('The player Bank movement controls are missing');
    }
    const collecting = () => kind.value === 'COLLECTION';
    const samePlayer = () => kind.value === 'PURPOSE_HANDOVER';
    const returning = () => kind.value === 'REQUESTER_RETURN';
    /** @type {string | undefined} */
    let returnAccount;
    const deliversToAccount = () =>
        kind.value === 'HANDOVER' && bankRecipients().some(({ id }) => id === recipient.value);
    const type = () =>
        collecting()
            ? effect.value === 'HOLDER_TRANSFER'
                ? 'HOLDER_TRANSFER'
                : 'DEPOSIT'
            : returning() && !returnAccount
              ? 'DEPOSIT'
              : deliversToAccount()
                ? 'TRANSFER'
                : 'WITHDRAWAL';
    const holderTransfer = () => type() === 'HOLDER_TRANSFER';
    const withdrawal = () => type() === 'WITHDRAWAL';
    const debit = () => withdrawal() || deliversToAccount();
    const needsReceivingCustodian = () => holderTransfer() || deliversToAccount();
    const payingFixed = () => !returnAccount;
    const receivingFixed = () => !deliversToAccount();
    const purpose = () =>
        deliversToAccount()
            ? 'transfer'
            : withdrawal()
              ? 'withdrawal'
              : collecting()
                ? 'collection'
                : 'settlementDeposit';
    const accounts = bindBankAccounts(url, account, purpose, onChange, () => returnAccount);
    let previousPurpose = purpose();
    let previousKind = kind.value;
    let previousType = type();

    /**
     * Sets the custodians fixed by the already chosen Order participants and offers a choice only
     * where the Bank account, not an Order participant, determines who pays or receives.
     *
     * @param {MovementDraft | null} draft the proposed player movement
     * @param {boolean} enabled whether the personal Bank fields apply
     */
    const sync = (draft, enabled) => {
        const previousReturnAccount = returnAccount;
        returnAccount = returning() ? accounts.personalReturnAccount(recipient.value) : undefined;
        missing.hidden = true;
        showMovementField(effect, enabled && collecting());
        showMovementField(account, enabled && !holderTransfer());
        if (returnAccount) account.disabled = true;
        showMovementField(custodian, enabled && !payingFixed());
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
        showMovementField(target, enabled && needsReceivingCustodian() && !receivingFixed());
        showMovementField(justification, enabled && debit());
        if (accounts.loading() || !enabled || !draft || draft.command === 'movements/reassignment')
            return;
        const terms = draft.terms;
        const holders = orderHolders();
        const source = holders.find(({ id }) => id === terms.sourceHolderId);
        const destination = holders.find(
            ({ id, userId }) =>
                id === terms.destinationHolderId ||
                (!!terms.destinationUserId && userId === terms.destinationUserId),
        );
        const destinationUser = terms.destinationUserId || destination?.userId;
        const destinationLabel = destination?.label || terms.destinationName || '';
        const choices = accounts.custodians();
        /** @param {string | null | undefined} userId the already selected participant */
        const matching = (userId) =>
            choices.flatMap(({ id, name, userId: owner }) =>
                userId && owner === userId && id && name ? [{ id, label: name }] : [],
            );
        const eligible = choices.flatMap(({ id, name }) =>
            id && name ? [{ id, label: name }] : [],
        );
        const deposit = type() === 'DEPOSIT';
        const paying = returnAccount
            ? eligible
            : matching(deposit ? destinationUser : source?.userId);
        const receiving = deliversToAccount() ? eligible : matching(destinationUser);
        setMoneyOptions(custodian, paying);
        setMoneyOptions(target, receiving);
        if (payingFixed()) custodian.value = paying[0]?.id || '';
        if (receivingFixed()) target.value = receiving[0]?.id || '';
        /** @type {string | null} */
        const unmatched =
            payingFixed() && paying.length === 0
                ? (deposit ? destinationLabel : source?.label) || ''
                : needsReceivingCustodian() && receivingFixed() && receiving.length === 0
                  ? destinationLabel
                  : null;
        if (unmatched === null) return;
        missing.textContent = unmatched
            ? (missing.dataset.named || '').replace('{0}', () => unmatched)
            : missing.dataset.unnamed || '';
        missing.hidden = false;
    };

    /** @returns {BankSelection | null} complete Bank terms for this purpose */
    const selection = () => {
        const accountId = accounts.selection()?.id;
        if (accounts.loading() || !custodian.value || (needsReceivingCustodian() && !target.value))
            return null;
        /** @type {BankSelection} */
        const common = {
            type: type(),
            custodianId: custodian.value,
            paymentReported: !samePlayer(),
        };
        if (holderTransfer()) {
            return { ...common, targetCustodianId: target.value };
        }
        if (!accountId) return null;
        return {
            ...common,
            accountId,
            ...(deliversToAccount() ? { targetCustodianId: target.value } : {}),
            ...(justification.value.trim() ? { justification: justification.value.trim() } : {}),
        };
    };

    return {
        refresh: accounts.load,
        refreshSelection: accounts.refreshSelection,
        canReturnFromBank: (/** @type {string} */ id) => !!accounts.personalReturnAccount(id),
        sync,
        selection,
    };
}

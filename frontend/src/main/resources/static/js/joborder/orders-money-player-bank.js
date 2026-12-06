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
import { bankRecipients } from '/js/joborder/orders-money-holders.js';
import { showMovementField } from '/js/joborder/orders-money-movement-parties.js';

/** @typedef {ApiDto<'JobOrderBankSelection'>} BankSelection */

/**
 * Binds the Bank forms of a movement from personal Order holdings, which hold only money outside
 * the Bank. Their money enters the Bank as a deposit: a collection or a requester's person pays into
 * the Order account position the member picks, a handover pays into the account its designation
 * names. A designated account returns a personal receipt by a transfer into the Order account
 * position the member picks. The confirming Bank employee picks every custodian (ADR-0438).
 *
 * @param {HTMLFormElement} form the movement editor
 * @param {HTMLSelectElement} kind the selected movement purpose
 * @param {string} url the order's money route
 * @param {() => void} onChange the draft refresh
 */
export function bindPlayerBankMovement(form, kind, url, onChange) {
    const recipient = form.elements.namedItem('recipientId');
    const account = form.elements.namedItem('bankAccountId');
    const justification = form.elements.namedItem('bankJustification');
    const depositHint = form.querySelector('[data-money-account-deposit-hint]');
    const handoverHint = form.querySelector('[data-money-account-handover-hint]');
    const returnHint = form.querySelector('[data-money-account-return-hint]');
    const unavailable = form.querySelector('[data-money-holder-bank-unavailable]');
    if (
        !(recipient instanceof HTMLSelectElement) ||
        !(account instanceof HTMLSelectElement) ||
        !(justification instanceof HTMLInputElement) ||
        !(depositHint instanceof HTMLElement) ||
        !(handoverHint instanceof HTMLElement) ||
        !(returnHint instanceof HTMLElement) ||
        !(unavailable instanceof HTMLElement)
    ) {
        throw new Error('The player Bank movement controls are missing');
    }
    const collecting = () => kind.value === 'COLLECTION';
    const returning = () => kind.value === 'REQUESTER_RETURN';
    const handingOver = () => kind.value === 'HANDOVER';
    const designatesAccount = () => bankRecipients().some(({ id }) => id === recipient.value);
    const returnsFromAccount = () => returning() && designatesAccount();
    const deliversToAccount = () => handingOver() && designatesAccount();
    const entersAccountPosition = () => collecting() || returning();
    const returnSource = () =>
        returnsFromAccount() ? accounts.personalReturnAccount(recipient.value) : undefined;
    const accounts = bindBankAccounts(
        url,
        account,
        () => (collecting() ? 'collection' : 'settlementDeposit'),
        onChange,
        returnSource,
    );
    let previousScope = '';

    /**
     * Shows the controls and the explanation of the Bank form the current purpose allows.
     *
     * @param {boolean} enabled whether the movement from personal holdings uses the Bank
     */
    const sync = (enabled) => {
        const picksPosition = enabled && entersAccountPosition();
        showMovementField(account, picksPosition);
        showMovementField(justification, enabled && returnsFromAccount());
        depositHint.hidden = !(picksPosition && !returnsFromAccount());
        returnHint.hidden = !(enabled && returnsFromAccount());
        handoverHint.hidden = !(enabled && deliversToAccount());
        unavailable.hidden = !(
            enabled &&
            handingOver() &&
            !!recipient.value &&
            !designatesAccount()
        );
        const scope = `${collecting()}|${returnSource() || ''}`;
        if (scope !== previousScope) {
            previousScope = scope;
            accounts.sync();
        }
    };

    /**
     * Reads the Bank terms of the current purpose. A live refresh of the accounts keeps the
     * selected position as the basis until its answer replaces the list (REQ-ORDERS-067).
     *
     * @returns {BankSelection | null} complete Bank terms for this purpose
     */
    const selection = () => {
        if (deliversToAccount()) {
            return { type: 'DEPOSIT', accountOnly: true, paymentReported: true };
        }
        const accountId = accounts.selection()?.id;
        if (!entersAccountPosition() || !accountId) return null;
        if (!returnsFromAccount()) {
            return { type: 'DEPOSIT', accountOnly: true, accountId, paymentReported: true };
        }
        const source = returnSource();
        const reason = justification.value.trim();
        return source
            ? {
                  type: 'TRANSFER',
                  accountOnly: true,
                  accountId: source,
                  targetAccountId: accountId,
                  ...(reason ? { justification: reason } : {}),
              }
            : null;
    };

    return {
        refresh: accounts.load,
        refreshSelection: accounts.refreshSelection,
        canReturnFromBank: (/** @type {string} */ id) => !!accounts.personalReturnAccount(id),
        entersAccountPosition,
        /** @returns {number} the revision of the selected account's Order position, 0 before it exists */
        positionVersion: () => accounts.selection()?.version ?? 0,
        /** @returns {string | undefined} the name of the selected account */
        accountName: () => accounts.selection()?.name,
        sync,
        selection,
    };
}

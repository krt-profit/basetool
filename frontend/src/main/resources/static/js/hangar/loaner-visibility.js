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

import { krtFetch } from '/js/kernel/krt-fetch.js';
import { krtEvents } from '/js/kernel/event-delegation.js';
import { krtModal } from '/js/kernel/krt-modal.js';
import { safeSameOriginUrl } from '/js/kernel/safe-url.js';
import { releaseUnsavedChanges } from '/js/kernel/unsaved-changes.js';
import { formatMessage, reportBulkUnitOutcome } from '/js/hangar/ship-unit-change.js';

/**
 * The localized texts of hiding and showing loaners; on the admin member hangar every success text
 * already says that the member is told.
 *
 * @typedef {object} LoanerVisibilityTexts
 * @property {string} hideSuccess one loaner hidden, {0} its type
 * @property {string} showSuccess one loaner shown, {0} its type
 * @property {string} bulkHideSuccess {0} loaners hidden
 * @property {string} bulkHidePartial {0} loaners hidden, {1} entries skipped
 * @property {string} bulkShowSuccess {0} loaners shown
 * @property {string} bulkShowPartial {0} loaners shown, {1} entries skipped
 * @property {string} bulkNone nothing changed
 * @property {string} error the write failed
 * @property {object} conflict the texts of the conflict dialog
 */

/**
 * Tells whether a selection checkbox stands for a loaner in the given state.
 *
 * @param {HTMLInputElement} check the checkbox
 * @param {boolean} hidden the state asked about
 * @returns {boolean} whether the entry is a loaner hidden or shown as asked
 */
function isLoanerInState(check, hidden) {
    return (
        check.getAttribute('data-loaner') === 'true' &&
        (check.getAttribute('data-hidden') === 'true') === hidden
    );
}

/**
 * Shows the number of hidden loaners as the count badge of the switch „Ausgeblendete Loaner
 * zeigen", hidden at zero (REQ-HANGAR-044).
 *
 * @param {HTMLElement | null} badge the switch's count badge, absent on a page without the switch
 * @param {string | null} count the count as the swapped list's stats element carries it, empty or
 *     null when it could not be read
 * @param {string} template the badge's title, {0} the count
 */
export function syncHiddenLoanerCount(badge, count, template) {
    if (!badge) return;
    const hidden = count === null || count === '' ? 0 : Number(count);
    badge.hidden = hidden === 0;
    badge.textContent = String(hidden);
    badge.title = hidden === 0 ? '' : formatMessage(template, [hidden]);
}

/**
 * Wires hiding and showing loaners on a hangar page (REQ-HANGAR-044): a row's or the loaner
 * dialog's toggle with the given trigger posts its hide or show to its `data-action`, the selection
 * bar's two buttons post the selection to the bulk path, and each hands over to the page, which
 * swaps its list and tells its peers.
 *
 * @param {object} options the parts of the page
 * @param {string} options.trigger the `data-trigger` of the single toggles
 * @param {string} options.bulkTrigger the `data-trigger` of the selection bar's two buttons
 * @param {string} options.bulkUrl the page's bulk path
 * @param {LoanerVisibilityTexts} options.texts the toasts and the conflict texts
 * @param {() => HTMLInputElement[]} options.picked lists the selected checkboxes
 * @param {(bulk: boolean) => void} options.onDone runs after a write, `true` after a bulk one
 * @returns {(picked: HTMLInputElement[]) => void} enables each of the bar's two buttons while the
 *     selection holds a loaner it applies to
 */
export function bindLoanerVisibility({ trigger, bulkTrigger, bulkUrl, texts, picked, onDone }) {
    krtEvents.on('click', trigger, (btn) => {
        const hidden = btn.getAttribute('data-target-hidden') === 'true';
        const action = btn.getAttribute('data-action') || '';
        const button = /** @type {HTMLButtonElement} */ (btn);
        button.disabled = true;
        krtFetch
            .write({
                method: 'POST',
                url: safeSameOriginUrl(action, action),
                payload: { hidden },
                successMessage: formatMessage(hidden ? texts.hideSuccess : texts.showSuccess, [
                    btn.getAttribute('data-type-name') || '',
                ]),
                errorMessage: texts.error,
                conflict: texts.conflict,
                onSuccess() {
                    const dialog = btn.closest('dialog');
                    if (dialog) {
                        const form = dialog.querySelector('form');
                        if (form) releaseUnsavedChanges(form);
                        krtModal.close(dialog);
                    }
                    onDone(false);
                },
            })
            .then(() => {
                button.disabled = false;
            });
    });

    krtEvents.on('click', bulkTrigger, (btn) => {
        const hidden = btn.getAttribute('data-target-hidden') === 'true';
        const shipIds = picked().map((c) => c.value);
        if (shipIds.length === 0) return;
        const button = /** @type {HTMLButtonElement} */ (btn);
        button.disabled = true;
        krtFetch
            .write({
                method: 'POST',
                url: safeSameOriginUrl(bulkUrl, bulkUrl),
                payload: { shipIds, hidden },
                toast: false,
                errorMessage: texts.error,
                conflict: texts.conflict,
                onSuccess(body) {
                    reportBulkUnitOutcome(body, {
                        none: texts.bulkNone,
                        success: hidden ? texts.bulkHideSuccess : texts.bulkShowSuccess,
                        partial: hidden ? texts.bulkHidePartial : texts.bulkShowPartial,
                    });
                    onDone(true);
                },
            })
            .then(() => {
                button.disabled = false;
            });
    });

    return (selection) => {
        document.querySelectorAll(`[data-trigger="${bulkTrigger}"]`).forEach((el) => {
            const button = /** @type {HTMLButtonElement} */ (el);
            const hidden = button.getAttribute('data-target-hidden') === 'true';
            button.disabled = !selection.some((check) => isLoanerInState(check, !hidden));
        });
    };
}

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

import { krtModal } from '/js/kernel/krt-modal.js';
import { krtFetch } from '/js/kernel/krt-fetch.js';
import { krtEvents } from '/js/kernel/event-delegation.js';
import { assignFormAction, safeSameOriginUrl } from '/js/kernel/safe-url.js';
import { releaseUnsavedChanges, resetUnsavedChanges } from '/js/kernel/unsaved-changes.js';

/**
 * The localized texts and the conflict dialog of a loaner edit.
 *
 * @typedef {object} LoanerDialogTexts
 * @property {string} success the toast after a save
 * @property {string} error the toast after a failed save
 * @property {object} conflict the texts of the conflict dialog on a stale version
 */

/**
 * Wires the dialog „Loaner bearbeiten" of a hangar page (REQ-HANGAR-042): a row's edit button with
 * the given trigger opens it filled from its data attributes (type, granting types, location,
 * fitted mark, version), and the save sends the location, the fitted mark and the version to the
 * button's action, then hands over to the page, which swaps its list and tells its peers. The
 * foot offers „Ausblenden" for a shown loaner and „Einblenden" for a hidden one, posting to the
 * loaner's visibility path, which the page's visibility wiring handles (REQ-HANGAR-044).
 *
 * @param {object} options the dialog's parts
 * @param {string} options.prefix the id prefix of the dialog, `hangar` or `member`
 * @param {string} options.trigger the `data-trigger` of the rows' edit buttons
 * @param {LoanerDialogTexts} options.texts the toasts and the conflict texts
 * @param {() => void} options.onSaved runs after a save
 */
export function bindLoanerDialog({ prefix, trigger, texts, onSaved }) {
    const modal = document.getElementById(`${prefix}-loaner-modal`);
    const form = /** @type {HTMLFormElement | null} */ (
        document.getElementById(`${prefix}-loaner-form`)
    );
    if (!modal || !form) return;
    const dialog = modal;
    const loanerForm = form;

    /**
     * Looks up a part of the dialog by its data attribute; the dialog always renders them.
     *
     * @param {string} name the data attribute
     * @returns {HTMLInputElement} the part
     */
    function part(name) {
        return /** @type {HTMLInputElement} */ (loanerForm.querySelector(`[${name}]`));
    }

    const type = part('data-loaner-type');
    const grantedBy = part('data-loaner-granted-by');
    const location = part('data-loaner-location');
    const fitted = part('data-loaner-fitted');
    const version = part('data-loaner-version');
    const hide = /** @type {HTMLElement} */ (dialog.querySelector('[data-loaner-hide]'));
    const show = /** @type {HTMLElement} */ (dialog.querySelector('[data-loaner-show]'));

    krtEvents.on('click', trigger, (btn) => {
        assignFormAction(
            loanerForm,
            safeSameOriginUrl(btn.getAttribute('data-action'), loanerForm.action),
        );
        type.textContent = btn.getAttribute('data-type-name') || '';
        grantedBy.textContent = btn.getAttribute('data-granted-by') || '';
        location.value = btn.getAttribute('data-loc') || '';
        fitted.checked = btn.getAttribute('data-fitted') === 'true';
        version.value = btn.getAttribute('data-version') || '';
        const hidden = btn.getAttribute('data-hidden') === 'true';
        const visibility = (btn.getAttribute('data-action') || '').replace(
            /\/update$/,
            '/visibility',
        );
        [hide, show].forEach((toggle) => {
            toggle.setAttribute('data-action', visibility);
            toggle.setAttribute('data-type-name', type.textContent || '');
        });
        hide.hidden = hidden;
        show.hidden = !hidden;
        krtModal.open(dialog);
    });

    dialog.querySelectorAll(`.${prefix}-close-loaner-modal`).forEach((el) => {
        el.addEventListener('click', () => {
            releaseUnsavedChanges(loanerForm);
            krtModal.close(dialog);
        });
    });

    loanerForm.addEventListener('submit', (e) => {
        e.preventDefault();
        const action = loanerForm.getAttribute('action') || loanerForm.action;
        const submitBtn = /** @type {HTMLButtonElement | null} */ (
            loanerForm.querySelector('button[type="submit"]')
        );
        if (submitBtn) submitBtn.disabled = true;
        krtFetch
            .write({
                method: 'POST',
                url: safeSameOriginUrl(action, action),
                payload: {
                    locationId: location.value || null,
                    fitted: fitted.checked,
                    version: version.value === '' ? null : Number(version.value),
                },
                successMessage: texts.success,
                errorMessage: texts.error,
                conflict: texts.conflict,
                onSuccess() {
                    resetUnsavedChanges();
                    krtModal.close(dialog);
                    onSaved();
                },
            })
            .then(() => {
                if (submitBtn) submitBtn.disabled = false;
            });
    });
}

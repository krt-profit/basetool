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

import { giveFocusBack } from '/js/kernel/focus-return.js';
import { krtMaintenance } from '/js/kernel/krt-maintenance.js';
import { krtModal } from '/js/kernel/krt-modal.js';

/**
 * Where a transient overlay must go to be seen and usable.
 *
 * @returns {HTMLElement} the open modal dialog, else the body
 */
function toastLayer() {
    return krtModal.layerRoot();
}

function initToasts() {
    const toasts = document.querySelectorAll('.notification-toast:not(.initialized)');
    toasts.forEach((toast) => {
        toast.classList.add('initialized');
        setTimeout(() => {
            toast.classList.add('visible');
        }, 100);

        const duration = parseInt(toast.getAttribute('data-duration') || '', 10) || 5000;
        setTimeout(() => {
            toast.classList.remove('visible');
            setTimeout(() => toast.remove(), 300);
        }, duration);
    });
}

/**
 * Shows a transient error toast, except while the tool is held to be unreachable: the maintenance
 * banner explains every failure then (REQ-FE-040).
 *
 * @param {string} message the text under the error title
 */
export function showFrontendErrorToast(message) {
    if (krtMaintenance.isActive()) {
        return;
    }
    const toast = document.createElement('div');
    toast.className = 'notification-toast error-toast';
    toast.setAttribute('data-duration', '7000');

    const title = document.createElement('h4');
    title.textContent = window.krtToastI18n.errorTitle;

    const p = document.createElement('p');
    p.textContent = message;

    toast.appendChild(title);
    toast.appendChild(p);
    toastLayer().appendChild(toast);

    initToasts();
}

/**
 * Shows a transient success toast.
 *
 * @param {string} message the text under the success title
 */
export function showFrontendSuccessToast(message) {
    const toast = document.createElement('div');
    toast.className = 'notification-toast';
    toast.setAttribute('data-duration', '5000');

    const title = document.createElement('h4');
    title.textContent = window.krtToastI18n.successTitle;

    const p = document.createElement('p');
    p.textContent = message;

    toast.appendChild(title);
    toast.appendChild(p);
    toastLayer().appendChild(toast);

    initToasts();
}

document.addEventListener('DOMContentLoaded', initToasts);

/**
 * Shows the KRT confirmation dialog in place of the native confirm. The focus returns to where it was
 * before the promise settles.
 *
 * @param {string | null} [title] the heading; the localized default when empty
 * @param {string} [message] the question
 * @param {string} [confirmLabel] the confirm button text; the localized default when empty
 * @param {string} [cancelLabel] the cancel button text; the localized default when empty
 * @returns {Promise<boolean>} true when confirmed, false when cancelled or dismissed
 */
export function showKrtConfirm(title, message, confirmLabel, cancelLabel) {
    return new Promise((resolve) => {
        const opener = document.activeElement;
        const overlay = document.createElement('div');
        overlay.className = 'krt-confirm-overlay';
        overlay.setAttribute('role', 'dialog');
        overlay.setAttribute('aria-modal', 'true');

        const dialog = document.createElement('div');
        dialog.className = 'krt-confirm-dialog';

        const h = document.createElement('h4');
        h.className = 'krt-confirm-title';
        h.textContent = title || window.krtToastI18n.confirmTitle;

        const p = document.createElement('p');
        p.className = 'krt-confirm-message';
        p.textContent = message || '';

        const actions = document.createElement('div');
        actions.className = 'krt-confirm-actions';

        const btnCancel = document.createElement('button');
        btnCancel.type = 'button';
        btnCancel.className = 'btn btn-secondary krt-confirm-cancel';
        btnCancel.textContent = cancelLabel || window.krtToastI18n.cancel;

        const btnOk = document.createElement('button');
        btnOk.type = 'button';
        btnOk.className = 'btn btn-danger krt-confirm-ok';
        btnOk.textContent = confirmLabel || window.krtToastI18n.confirm;

        /**
         * Removes the dialog and settles the promise.
         *
         * @param {boolean} result the answer to resolve with
         */
        function close(result) {
            document.removeEventListener('keydown', onKey, true);
            overlay.remove();
            giveFocusBack(opener);
            resolve(result);
        }
        /**
         * Escape cancels. Enter cancels on the cancel button and confirms elsewhere; held down, it
         * answers nothing, because its press may have opened the question. Neither key reaches the
         * control that gets the focus back. Tab, with Shift or without, stays on the two buttons and
         * enters at the cancel button.
         *
         * @param {KeyboardEvent} e the key event
         */
        function onKey(e) {
            if (e.key !== 'Escape' && e.key !== 'Enter' && e.key !== 'Tab') return;
            e.preventDefault();
            if (e.key === 'Tab') {
                (document.activeElement === btnCancel ? btnOk : btnCancel).focus();
            } else if (e.key === 'Escape') {
                e.stopPropagation();
                close(false);
            } else if (!e.repeat) close(document.activeElement !== btnCancel);
        }

        btnCancel.addEventListener('click', () => close(false));
        btnOk.addEventListener('click', () => close(true));
        overlay.addEventListener('click', (e) => {
            if (e.target === overlay) close(false);
        });
        document.addEventListener('keydown', onKey, true);

        actions.appendChild(btnCancel);
        actions.appendChild(btnOk);
        dialog.appendChild(h);
        dialog.appendChild(p);
        dialog.appendChild(actions);
        overlay.appendChild(dialog);
        toastLayer().appendChild(overlay);

        setTimeout(() => btnOk.focus(), 50);
    });
}

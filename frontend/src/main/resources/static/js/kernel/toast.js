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
 * Whether an Enter key held down since a question opened or closed is still to be ignored. Its
 * repeats would press the button that got the focus.
 */
let ignoresHeldEnter = false;

document.addEventListener(
    'keydown',
    (event) => {
        if (event.key !== 'Enter' || !ignoresHeldEnter) return;
        ignoresHeldEnter = event.repeat;
        if (!event.repeat) return;
        event.preventDefault();
        event.stopPropagation();
    },
    true,
);

/**
 * Builds an element of the question.
 *
 * @template {keyof HTMLElementTagNameMap} T
 * @param {T} tag the tag name
 * @param {string} className the classes
 * @param {string} text the text
 * @returns {HTMLElementTagNameMap[T]} the element
 */
function textElement(tag, className, text) {
    const element = document.createElement(tag);
    element.className = className;
    element.textContent = text;
    return element;
}

/**
 * Shows the KRT confirmation dialog in place of the native confirm. It lies above every open
 * dialog, and it is cancelled when the dialog under it closes.
 *
 * @param {string | null} [title] the heading; the localized default when empty
 * @param {string} [message] the question
 * @param {string} [confirmLabel] the confirm button text; the localized default when empty
 * @param {string} [cancelLabel] the cancel button text; the localized default when empty
 * @returns {Promise<boolean>} true when confirmed, false when cancelled or dismissed
 */
export function showKrtConfirm(title, message, confirmLabel, cancelLabel) {
    const i18n = window.krtToastI18n;
    const heading = title || i18n.confirmTitle;
    const cancel = textElement(
        'button',
        'btn btn-secondary krt-confirm-cancel',
        cancelLabel || i18n.cancel,
    );
    cancel.type = 'button';
    cancel.setAttribute('data-modal-dismiss', '');
    const ok = textElement('button', 'btn btn-danger krt-confirm-ok', confirmLabel || i18n.confirm);
    ok.type = 'button';
    const actions = document.createElement('div');
    actions.className = 'krt-confirm-actions';
    actions.append(cancel, ok);
    const frame = document.createElement('div');
    frame.className = 'krt-confirm-dialog';
    frame.append(
        textElement('h4', 'krt-confirm-title', heading),
        textElement('p', 'krt-confirm-message', message || ''),
        actions,
    );
    const question = document.createElement('dialog');
    question.className = 'krt-modal-overlay krt-confirm-overlay';
    question.setAttribute('aria-label', heading);
    question.append(frame);

    const below = krtModal.topmost();
    const close = () => krtModal.close(question);
    let isConfirmed = false;
    ok.addEventListener('click', () => {
        isConfirmed = true;
        close();
    });
    question.addEventListener('click', (event) => {
        if (event.target === question) close();
    });
    question.addEventListener('krt:modal-closing', () => {
        ignoresHeldEnter = true;
    });
    below?.addEventListener('krt:modal-closing', close);
    return new Promise((resolve) => {
        question.addEventListener('close', () => {
            below?.removeEventListener('krt:modal-closing', close);
            question.remove();
            resolve(isConfirmed);
        });
        document.body.appendChild(question);
        ignoresHeldEnter = true;
        krtModal.open(question, { focus: ok });
    });
}

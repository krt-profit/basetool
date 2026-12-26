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

/**
 * The form that opens what a share code stands for, in a dialog or on a page (REQ-TRADE-088). A page
 * holds one of them, which a refresh of the page may replace.
 */

import { krtEvents } from '/js/kernel/event-delegation.js';
import { krtModal } from '/js/kernel/krt-modal.js';
import { lookUpShareCode, NOT_FOUND } from '/js/kernel/krt-share-code.js';

const TOO_MANY_REQUESTS = 429;

/**
 * Finds the code field.
 *
 * @returns {HTMLInputElement} the field
 */
function codeField() {
    return /** @type {HTMLInputElement} */ (document.getElementById('share-code'));
}

/**
 * Shows why a code opened nothing, or takes the message away.
 *
 * @param {string} text the reason, empty for none
 */
function showProblem(text) {
    const problem = /** @type {HTMLElement} */ (document.getElementById('share-code-problem'));
    problem.textContent = text;
    problem.hidden = !text;
}

/**
 * Says why a code opens nothing.
 *
 * @param {DOMStringMap} texts the texts the field carries
 * @param {{ status: number, code: string | null, message: string | null }} refusal the refusal
 * @returns {string} the reason
 */
function reason(texts, { status, code, message }) {
    if (status === TOO_MANY_REQUESTS) return texts.tooMany || '';
    if (code === NOT_FOUND) return texts.unknown || '';
    return message || texts.failed || '';
}

krtEvents.on('click', 'share-code-open', () => {
    const field = codeField();
    field.value = '';
    showProblem('');
    krtModal.open('share-code-modal', { focus: field });
});

krtEvents.on('submit', 'share-code-submit', async (_form, event) => {
    event.preventDefault();
    const { submitter } = /** @type {SubmitEvent} */ (event);
    const field = codeField();
    showProblem('');
    const found = await lookUpShareCode(
        field.value,
        /** @type {HTMLButtonElement | null} */ (submitter),
    );
    if (typeof found === 'string') {
        location.assign(found);
        return;
    }
    showProblem(reason(field.dataset, found));
    field.focus();
});

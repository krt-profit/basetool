/*
 * Profit Basetool - squadron-management web app.
 * Copyright (C) 2027 Lucas Greuloch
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

/** Opens a shared route using its code (REQ-TRADE-111). */

import { lookUpShareCode, NOT_FOUND } from '/js/kernel/krt-share-code.js';
import { openOwnDialog as openDialog } from '/js/kernel/own-dialog.js';
import { element, onSubmit } from '/js/traderoute/own-dialog.js';
import { routeText } from '/js/traderoute/route-text.js';

/** The status of a refused budget. */
const TOO_MANY_REQUESTS = 429;

/**
 * Says why a code opens nothing.
 *
 * @param {{ status: number, code: string | null, message: string | null }} refusal the refusal
 * @returns {string} the reason
 */
function whyClosed({ status, code, message }) {
    if (status === TOO_MANY_REQUESTS) return routeText('code.tooMany');
    if (code === NOT_FOUND) return routeText('code.unknown');
    return message ?? routeText('code.failed');
}

/**
 * Lets a form with one code field open what the code stands for.
 *
 * @param {string} prefix what the ids of the form, its field and its message start with
 * @param {() => boolean} [isWanted] whether the member still waits for the answer
 */
export function bindCodeForm(prefix, isWanted = () => true) {
    const field = /** @type {HTMLInputElement} */ (element(`${prefix}-code`));
    const problem = element(`${prefix}-problem`);
    onSubmit(`${prefix}-form`, async (submitter) => {
        problem.hidden = true;
        const found = await lookUpShareCode(field.value, submitter);
        if (!isWanted()) return;
        if (typeof found === 'string') {
            window.location.assign(found);
            return;
        }
        problem.textContent = whyClosed(found);
        problem.hidden = false;
        field.focus();
    });
}

/** Opens the dialog that asks for a share code. */
export function openCodeDialog() {
    const field = /** @type {HTMLInputElement} */ (element('route-open-code'));
    field.value = '';
    element('route-open-problem').hidden = true;
    const { isShown } = openDialog('route-open-modal', { focus: field });
    bindCodeForm('route-open', isShown);
}

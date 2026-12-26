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

/** The dialog "Meine Stoppzeiten" with the member's stop overheads and surcharges (REQ-TRADE-027). */

import { krtFetch } from '/js/kernel/krt-fetch.js';
import { krtModal } from '/js/kernel/krt-modal.js';
import { tellLost } from '/js/traderoute/lost-answer.js';
import { routeText } from '/js/traderoute/route-text.js';

/** @typedef {ApiDto<'StopOverheadsResponse'>} StopTimes */
/** @typedef {ApiDto<'KindMinutes'>} KindMinutes */

/** The address of the member's stop times. */
const STOP_TIMES = '/api/proxy/trade-routes/stop-overheads';

const MODAL = 'route-times-modal';

/** The fields of the dialog, each named by its list and its kind of place. */
const FIELDS = `#${MODAL} input[data-route-time]`;

/** The minutes a field without a value stands for. */
const DEFAULTS = /** @type {const} */ ({
    stopOverheads: 'defaultStopOverheads',
    convoySurcharges: 'defaultConvoySurcharges',
});

/**
 * Visits every field with its list and its kind of place.
 *
 * @param {(field: HTMLInputElement, list: keyof typeof DEFAULTS, kind: keyof KindMinutes) => void} visit
 *     what to do with it
 */
function eachField(visit) {
    for (const element of document.querySelectorAll(FIELDS)) {
        const field = /** @type {HTMLInputElement} */ (element);
        const [list, kind] = (field.dataset.routeTime ?? '').split('.');
        visit(
            field,
            /** @type {keyof typeof DEFAULTS} */ (list),
            /** @type {keyof KindMinutes} */ (kind),
        );
    }
}

/**
 * Shows the stored minutes; a field left empty names its default.
 *
 * @param {StopTimes} times the member's stop times
 */
function show(times) {
    eachField((field, list, kind) => {
        field.value = String(times[list]?.[kind] ?? '');
        field.placeholder = String(times[DEFAULTS[list]]?.[kind] ?? '');
    });
}

/**
 * Reads the fields.
 *
 * @returns {{ stopOverheads: KindMinutes, convoySurcharges: KindMinutes }} the minutes; an empty field
 *     is left out and takes its default
 */
function typed() {
    /** @type {{ stopOverheads: KindMinutes, convoySurcharges: KindMinutes }} */
    const times = { stopOverheads: {}, convoySurcharges: {} };
    eachField((field, list, kind) => {
        if (field.value.trim() !== '') times[list][kind] = Number(field.value);
    });
    return times;
}

/**
 * Stores the minutes of the fields.
 *
 * @param {number | null | undefined} version the state the member started from
 * @param {HTMLButtonElement} submitter the pressed button
 */
function save(version, submitter) {
    krtFetch.write(
        tellLost({
            method: 'PUT',
            url: STOP_TIMES,
            payload: { version, ...typed() },
            successMessage: routeText('times.done'),
            errorMessage: routeText('times.failed'),
            submitter,
            onSuccess: () => void krtModal.close(MODAL),
        }),
    );
}

/** Opens the dialog. Nothing can be typed or saved before the stored minutes show. */
export async function openStopTimes() {
    const form = /** @type {HTMLFormElement} */ (document.getElementById('route-times-form'));
    const problem = /** @type {HTMLElement} */ (document.getElementById('route-times-problem'));
    const button = /** @type {HTMLButtonElement} */ (document.getElementById('route-times-save'));
    const defaults = /** @type {HTMLButtonElement} */ (
        document.getElementById('route-times-defaults')
    );
    form.onsubmit = (event) => event.preventDefault();
    const allow = (/** @type {boolean} */ allowed) => {
        button.disabled = !allowed;
        defaults.disabled = !allowed;
        eachField((field) => (field.disabled = !allowed));
    };
    allow(false);
    problem.hidden = true;
    defaults.onclick = () => eachField((field) => (field.value = ''));
    krtModal.open(MODAL);
    /** @type {StopTimes} */
    let times;
    try {
        times = await krtFetch.getJson(STOP_TIMES);
    } catch (_ignored) {
        problem.textContent = routeText('times.lost');
        problem.hidden = false;
        return;
    }
    show(times);
    allow(true);
    form.onsubmit = (event) => {
        event.preventDefault();
        save(times.version, button);
    };
}

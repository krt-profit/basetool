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
import { openOwnDialog } from '/js/traderoute/own-dialog.js';
import { routeText } from '/js/traderoute/route-text.js';
import { routeFetch } from '/js/traderoute/route-write.js';

/** @import { OwnDialog } from '/js/traderoute/own-dialog.js' */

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
 * Compares the stored minutes of every field with the sent ones.
 *
 * @param {StopTimes} times the stored minutes
 * @param {ReturnType<typeof typed>} sent the sent ones
 * @returns {boolean} whether they are the same
 */
function hold(times, sent) {
    let same = true;
    eachField((_field, list, kind) => {
        same &&= (times[list]?.[kind] ?? null) === (sent[list][kind] ?? null);
    });
    return same;
}

/**
 * Stores the minutes of the fields.
 *
 * @param {OwnDialog} dialog the dialog
 * @param {number | null | undefined} version the state the member started from
 * @param {HTMLButtonElement} submitter the pressed button
 */
function save(dialog, version, submitter) {
    const sent = typed();
    routeFetch.write({
        method: 'PUT',
        url: STOP_TIMES,
        payload: { version, ...sent },
        reread: async () => {
            const today = await krtFetch.getJson(STOP_TIMES);
            return hold(today, sent) ? today : null;
        },
        successMessage: routeText('times.done'),
        errorMessage: routeText('times.failed'),
        submitter,
        onSuccess: dialog.close,
        dialog,
    });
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
    const dialog = openOwnDialog(MODAL);
    /** @type {StopTimes} */
    let times;
    try {
        times = await krtFetch.getJson(STOP_TIMES);
    } catch (_ignored) {
        if (!dialog.isShown()) return;
        problem.textContent = routeText('times.lost');
        problem.hidden = false;
        return;
    }
    if (!dialog.isShown()) return;
    show(times);
    allow(true);
    form.onsubmit = (event) => {
        event.preventDefault();
        save(dialog, times.version, button);
    };
}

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

/** Keeps the working state of the browser tab and the form's last values (REQ-TRADE-027, REQ-TRADE-048). */

import { draftOf } from '/js/traderoute/route-request.js';

/** @import { RouteDraft } from '/js/traderoute/route-request.js' */
/** @import { RouteJob } from '/js/traderoute/route-job.js' */

/**
 * Where an opened route comes from.
 *
 * @typedef {object} RouteSource
 * @property {'saved' | 'shared'} kind the kind of stored route
 * @property {string} name its name
 * @property {string | null} note its note, only of an own saved route
 * @property {string | null} id its id, only of an own saved route
 * @property {string | null} code its share code, only of a shared route
 */

/**
 * The working state of a tab.
 *
 * @typedef {object} RouteWork
 * @property {RouteDraft} draft the working request
 * @property {RouteJob | null} job the job whose result shows
 * @property {number} shown the position of the shown route
 * @property {RouteSource | null} source the stored route it was opened from
 * @property {number[]} saved the positions of the routes saved from the result
 */

/** The key of the tab's working state. */
const WORK_KEY = 'trade_route_work';

/** The key of the form's last values in the browser. */
const FORM_KEY = 'trade_route_request';

/**
 * Reads what is stored under a key.
 *
 * @param {() => Pick<Storage, 'getItem'>} storage opens the storage, which may refuse
 * @param {string} key the key
 * @returns {any} the stored value, or null for nothing readable
 */
function read(storage, key) {
    try {
        return JSON.parse(storage().getItem(key) || 'null');
    } catch (_ignored) {
        return null;
    }
}

/**
 * Stores a value. A storage that refuses forgets it.
 *
 * @param {() => Pick<Storage, 'setItem'>} storage opens the storage
 * @param {string} key the key
 * @param {unknown} value the value
 */
function store(storage, key, value) {
    try {
        storage().setItem(key, JSON.stringify(value));
    } catch (_ignored) {
        return;
    }
}

/**
 * Starts a working state.
 *
 * @param {RouteDraft} draft its request
 * @param {RouteSource | null} [source] the stored route it is opened from
 * @returns {RouteWork} the state without a result
 */
export function workOf(draft, source = null) {
    return { draft, job: null, shown: 0, source, saved: [] };
}

/**
 * Reads the working state of the tab.
 *
 * @param {() => Pick<Storage, 'getItem'>} storage opens the tab's storage
 * @returns {RouteWork | null} the state, or null when the tab has none
 */
export function readWork(storage) {
    const work = read(storage, WORK_KEY);
    if (!work?.draft) return null;
    return {
        draft: draftOf(work.draft),
        job: work.job?.id ? work.job : null,
        shown: Number.isInteger(work.shown) ? work.shown : 0,
        source: work.source?.kind ? work.source : null,
        saved: Array.isArray(work.saved) ? work.saved : [],
    };
}

/**
 * Stores the working state of the tab.
 *
 * @param {() => Pick<Storage, 'setItem'>} storage opens the tab's storage
 * @param {RouteWork} work the state
 */
export function storeWork(storage, work) {
    store(storage, WORK_KEY, work);
}

/**
 * Reads the form's last values.
 *
 * @param {() => Pick<Storage, 'getItem'>} storage opens the browser's storage
 * @returns {RouteDraft} the draft, a fresh one when nothing is stored
 */
export function readForm(storage) {
    return draftOf(read(storage, FORM_KEY));
}

/**
 * Stores the form's last values without the avoided places, which have a place of their own.
 *
 * @param {() => Pick<Storage, 'setItem'>} storage opens the browser's storage
 * @param {RouteDraft} draft the draft
 */
export function storeForm(storage, draft) {
    const { avoided: _avoided, ...kept } = draft;
    store(storage, FORM_KEY, kept);
}

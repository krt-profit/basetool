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

/** Connects a measurement to the backend and to the memory of the browser tab (REQ-MAP-001, REQ-MAP-007). */

import { krtFetch } from '/js/kernel/krt-fetch.js';

/** @import { MeasurementAnswer, StoredPoint } from '/js/starmap/starmap-measurement.js' */

/** The key of the chain in the tab's storage. */
const CHAIN_KEY = 'starmap_measurement';

/** How long to wait when an answer does not say it, in seconds. */
const DEFAULT_WAIT = 5;

/**
 * Measures the way over some points.
 *
 * @param {string} url where to ask
 * @param {ApiDto<'MeasurementRequest'>} request the points and conditions
 * @returns {Promise<MeasurementAnswer>} the answer; a failure is one without values
 */
export async function askMeasurement(url, request) {
    let retryAfter = DEFAULT_WAIT;
    const { ok, status, body } = await krtFetch.write({
        url,
        method: 'POST',
        payload: request,
        submitter: false,
        toast: false,
        onError: (_status, _body, response) => {
            retryAfter = Number(response.headers.get('Retry-After')) || DEFAULT_WAIT;
            return true;
        },
        onNetworkError: () => true,
    });
    return {
        status,
        measured: ok ? body : null,
        reason: ok ? null : (body?.detail ?? null),
        retryAfter,
    };
}

/**
 * Whether a stored entry is a measuring point.
 *
 * @param {any} entry the entry
 * @returns {entry is StoredPoint} true for one with an id, a name and a star system
 */
function isPoint(entry) {
    return [entry?.id, entry?.name, entry?.systemId].every((part) => typeof part === 'string');
}

/**
 * Reads the chain of the tab.
 *
 * @param {() => Pick<Storage, 'getItem'>} storage opens the tab's storage, which may refuse
 * @returns {StoredPoint[] | null} the points, or null while nothing is measured
 */
export function readChain(storage) {
    try {
        const stored = JSON.parse(storage().getItem(CHAIN_KEY) || 'null');
        return Array.isArray(stored) ? stored.filter(isPoint) : null;
    } catch (_ignored) {
        return null;
    }
}

/**
 * Remembers the chain of the tab. A browser that refuses storage forgets it.
 *
 * @param {() => Pick<Storage, 'setItem' | 'removeItem'>} storage opens the tab's storage, which may
 *     refuse
 * @param {StoredPoint[] | null} points the points, or null when the measurement ended
 */
export function storeChain(storage, points) {
    try {
        if (points === null) storage().removeItem(CHAIN_KEY);
        else storage().setItem(CHAIN_KEY, JSON.stringify(points));
    } catch (_ignored) {
        return;
    }
}

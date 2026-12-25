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
 * What a route opened from a store offers, and how it is written back (REQ-TRADE-067, REQ-TRADE-106,
 * REQ-TRADE-110).
 */

import { isEnded, JOB_EXPIRED } from '/js/traderoute/route-job.js';
import { routeText } from '/js/traderoute/route-text.js';
import { computedRoute, isStored, keyOf, stateOf } from '/js/traderoute/route-work.js';

/** @import { RouteButton } from '/js/traderoute/route-result.js' */
/** @import { ComputedRoute, RouteSource, RouteWork } from '/js/traderoute/route-work.js' */

/**
 * How a stored route differs from the one the working state was opened from.
 *
 * @typedef {'changed' | 'deleted'} Conflict
 */

/**
 * What writing back works with.
 *
 * @typedef {object} WriteBackPorts
 * @property {Pick<KrtFetchApi, 'write'>} fetch the requests
 * @property {() => void} onStored hears that the route was updated
 * @property {(conflict: Conflict) => void} onConflict hears that the update found another route or
 *     none
 */

/** The answer to an update whose route changed meanwhile. */
const CONFLICT = 409;

/** The answer to an update whose route or computation is gone. */
const NOT_FOUND = 404;

/**
 * Names the actions of a route whose source is an own saved route.
 *
 * @param {RouteWork} work the working state
 * @param {boolean} running whether its job still runs
 * @returns {RouteButton[]} the actions, the main one first
 */
function savedButtons(work, running) {
    const share = /** @type {const} */ ({
        id: 'share',
        key: 'action.share',
        kind: 'btn-ghost',
        disabled: running,
    });
    const state = stateOf(work);
    if (state !== null && work.source?.stored === keyOf(computedRoute(state))) {
        return [
            { id: 'save', key: 'action.saved', kind: 'btn--cta', disabled: true },
            share,
            { id: 'search', key: 'action.searchAgain', kind: 'btn-ghost' },
        ];
    }
    return [
        { id: 'update', key: 'action.update', kind: 'btn--cta', disabled: running },
        { id: 'save', key: 'action.saveNew', kind: 'btn-ghost', disabled: running },
        share,
    ];
}

/**
 * Names the actions of the planner's result (REQ-TRADE-075, REQ-TRADE-110).
 *
 * @param {RouteWork} work the working state
 * @returns {RouteButton[]} the actions, the main one first
 */
export function plannerButtons(work) {
    const { job } = stateOf(work) ?? {};
    const running = !job || !isEnded(job);
    const kind = work.source?.kind;
    if (kind === 'saved') return savedButtons(work, running);
    const stored = isStored(work);
    const save = kind === 'shared' ? 'action.saveOwn' : 'action.save';
    return [
        {
            id: 'save',
            key: stored ? 'action.saved' : save,
            kind: 'btn--cta',
            disabled: stored || running,
        },
        ...(kind === 'shared'
            ? []
            : [
                  {
                      id: 'share',
                      key: 'action.share',
                      kind: /** @type {const} */ ('btn-ghost'),
                      disabled: running,
                  },
              ]),
    ];
}

/**
 * Makes a saved route the source of the working state.
 *
 * @param {ApiDto<'SavedRouteSummary'>} route the saved route
 * @param {ComputedRoute} computed the route it holds
 * @returns {RouteSource} the source
 */
export function savedSource({ id, name = '', note, contentVersion }, computed) {
    return {
        kind: 'saved',
        id: id ?? null,
        name,
        note: note ?? null,
        code: null,
        contentVersion: contentVersion ?? null,
        stored: keyOf(computed),
    };
}

/**
 * Makes a shared route the source of the working state.
 *
 * @param {{ name: string, code: string }} route the shared route
 * @returns {RouteSource} the source
 */
export function sharedSource({ name, code }) {
    return { kind: 'shared', id: null, name, note: null, code, contentVersion: null, stored: null };
}

/**
 * Replaces the content of the saved route the working state was opened from (REQ-TRADE-106).
 *
 * @param {RouteWork} work the working state
 * @param {ComputedRoute} computed the shown route
 * @param {WriteBackPorts} ports what writing back works with
 */
export async function updateSource(work, computed, { fetch, onStored, onConflict }) {
    const { source } = work;
    if (!source) return;
    await fetch.write({
        method: 'PUT',
        url: `/api/proxy/trade-routes/saved/${source.id}/content`,
        payload: { source: computed, contentVersion: source.contentVersion },
        successMessage: routeText('update.done'),
        errorMessage: routeText('update.failed'),
        submitter: false,
        onSuccess: (route) => {
            work.source = savedSource(route, computed);
            onStored();
        },
        onError: (status, body) => {
            const { code } = /** @type {{ code?: string }} */ (body ?? {});
            const gone = status === NOT_FOUND && code !== JOB_EXPIRED;
            if (status !== CONFLICT && !gone) return false;
            onConflict(gone ? 'deleted' : 'changed');
            return true;
        },
    });
}

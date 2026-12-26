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

import { RouteHistory } from '/js/traderoute/route-history.js';
import { draftOf } from '/js/traderoute/route-request.js';

/** @import { RouteDraft } from '/js/traderoute/route-request.js' */
/** @import { EditedParts } from '/js/traderoute/mission-form-edits.js' */
/** @import { RouteJob } from '/js/traderoute/route-job.js' */
/** @import { PlannedShip } from '/js/traderoute/route-timeline.js' */

/**
 * Where an opened route comes from.
 *
 * @typedef {object} RouteSource
 * @property {'saved' | 'unit' | 'mission' | 'shared'} kind the kind of stored route
 * @property {string} name its name
 * @property {string | null} note its note, null for a shared route
 * @property {string | null} id its id, null for a shared route
 * @property {string | null} code its share code, only of a shared route
 * @property {number | null} contentVersion the content the working state builds on, null for a shared
 *     route
 * @property {string | null} stored the computed route that shows the source unedited, named by
 *     `keyOf`
 * @property {string} [unitId] the unit that keeps it, only of a unit route
 * @property {boolean} [manageable] whether the member may update it, only of a unit route
 * @property {string} [missionId] the mission that holds it, only of a mission route
 * @property {string[]} [units] the units that fly the stored plan, only of a mission route
 */

/**
 * A search for the fleet of a mission.
 *
 * @typedef {object} FleetSearch
 * @property {string[]} units the units it was asked for
 * @property {Partial<EditedParts>} [held] the changes of a tile's form its route holds
 */

/**
 * A route of a job's result, which a stored route is made from.
 *
 * @typedef {{ jobId: string, routeIndex: number }} ComputedRoute
 */

/**
 * The working state of a tab.
 *
 * @typedef {object} RouteWork
 * @property {RouteDraft} draft the working request
 * @property {RouteJob | null} job the job whose result shows
 * @property {RouteDraft | null} asked the request the job answers, as the form stated it
 * @property {number} shown the position of the shown route
 * @property {Record<number, RouteHistory>} edits the edit steps of each route by its position
 * @property {RouteDraft | null} built the request a route is built stop by stop from, null for a
 *     computed or an opened one
 * @property {RouteSource | null} source the stored route it was opened from
 * @property {FleetSearch | null} [search] the search the job answers, only in a mission
 * @property {PlannedShip[]} [ships] the ships of the stored plan the job was asked for, only in a
 *     mission
 * @property {string[]} saved the routes stored from this state, each named by `keyOf`
 */

/**
 * The route a tab shows: the computed one or the one of its last edit step.
 *
 * @typedef {object} ShownState
 * @property {RouteJob} job the job it comes from
 * @property {number} index its position in the result of that job
 * @property {RouteDraft | null} asked the request it answers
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

/** The fields of a stop, a trade and a suggestion that hold what all members say. */
const RATED = ['danger', 'bugs', 'availability'];

/**
 * Leaves the combined ratings out of what a tab stores: fewer members may stand for one by the time
 * it is read again (REQ-TRADE-125).
 *
 * @param {string} name the name of a field
 * @param {unknown} value its value
 * @returns {unknown} the value, or undefined for a combined rating
 */
function withoutRatings(name, value) {
    return RATED.includes(name) ? undefined : value;
}

/**
 * Stores a value. A storage that refuses forgets it.
 *
 * @param {() => Pick<Storage, 'setItem'>} storage opens the storage
 * @param {string} key the key
 * @param {unknown} value the value
 * @param {(name: string, value: unknown) => unknown} [kept] says what is stored of each field
 */
function store(storage, key, value, kept) {
    try {
        storage().setItem(key, JSON.stringify(value, kept));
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
    return {
        draft,
        job: null,
        asked: null,
        shown: 0,
        edits: {},
        built: null,
        source,
        saved: [],
    };
}

/**
 * Empties a working state for a route that is built stop by stop.
 *
 * @param {RouteWork} work the working state
 * @param {RouteDraft} built the request to build from
 */
export function startBuilding(work, built) {
    Object.assign(work, workOf(work.draft), { built });
}

/**
 * Finds what a tab shows.
 *
 * @param {RouteWork} work the working state
 * @param {number} [tab] the position of the route, the shown one when left out
 * @returns {ShownState | null} the state of its route, or null without a result
 */
export function stateOf({ job, asked, shown, edits }, tab = shown) {
    const step = edits[tab]?.current();
    if (step?.job) return { job: step.job, index: step.index, asked: step.asked };
    return job ? { job, index: tab, asked } : null;
}

/**
 * Names what a stored route is made from.
 *
 * @param {ShownState} state the state of the route
 * @returns {ComputedRoute} the job and the position in its result
 */
export function computedRoute({ job, index }) {
    return { jobId: /** @type {string} */ (job.id), routeIndex: index };
}

/**
 * Names a computed route for the list of stored ones.
 *
 * @param {ComputedRoute} route the route
 * @returns {string} the name
 */
export function keyOf({ jobId, routeIndex }) {
    return `${jobId}:${routeIndex}`;
}

/**
 * Whether a computed route is the one that shows.
 *
 * @param {RouteWork} work the working state
 * @param {ComputedRoute} route the route
 * @returns {boolean} false once an edit, another tab or another search shows
 */
export function isShown(work, route) {
    const state = stateOf(work);
    return state !== null && keyOf(computedRoute(state)) === keyOf(route);
}

/**
 * Remembers which route shows, or that a build has none yet.
 *
 * @param {RouteWork} work the working state
 * @returns {() => boolean} tells whether the same one still does
 */
export function holdShown(work) {
    const { shown } = work;
    const state = stateOf(work);
    const route = state && computedRoute(state);
    return () => work.shown === shown && (route ? isShown(work, route) : stateOf(work) === null);
}

/**
 * Whether the shown route was stored as it is.
 *
 * @param {RouteWork} work the working state
 * @returns {boolean} true once it was stored
 */
export function isStored(work) {
    const state = stateOf(work);
    return state !== null && work.saved.includes(keyOf(computedRoute(state)));
}

/**
 * Reads the working state of the tab.
 *
 * @param {() => Pick<Storage, 'getItem'>} storage opens the tab's storage
 * @param {number} steps the most edit steps of a route
 * @returns {RouteWork | null} the state, or null when the tab has none
 */
export function readWork(storage, steps) {
    const work = read(storage, WORK_KEY);
    if (!work?.draft) return null;
    return {
        draft: draftOf(work.draft),
        job: work.job?.id ? work.job : null,
        asked: work.asked ? draftOf(work.asked) : null,
        shown: Number.isInteger(work.shown) ? work.shown : 0,
        edits: Object.fromEntries(
            Object.entries(work.edits ?? {}).map(([tab, kept]) => [
                tab,
                RouteHistory.from(kept, steps),
            ]),
        ),
        built: work.built ? draftOf(work.built) : null,
        source: work.source?.kind ? work.source : null,
        saved: Array.isArray(work.saved) ? work.saved : [],
    };
}

/**
 * Stores the working state of the tab without the combined ratings of its routes.
 *
 * @param {() => Pick<Storage, 'setItem'>} storage opens the tab's storage
 * @param {RouteWork} work the state
 */
export function storeWork(storage, work) {
    store(storage, WORK_KEY, work, withoutRatings);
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

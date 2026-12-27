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

import { isConflict } from '/js/kernel/krt-conflict.js';
import { showFrontendErrorToast } from '/js/kernel/toast.js';
import { isEnded, JOB_EXPIRED } from '/js/traderoute/route-job.js';
import { lossOf } from '/js/traderoute/lost-answer.js';
import { storedRouteUrl } from '/js/traderoute/route-address.js';
import { unitsOf } from '/js/traderoute/mission-plan.js';
import { replacedRoute } from '/js/traderoute/route-outcomes.js';
import { searchObstacle } from '/js/traderoute/route-edit-controls.js';
import { LEAST_STOPS } from '/js/traderoute/route-request.js';
import { routeText } from '/js/traderoute/route-text.js';
import { computedRoute, isStored, keyOf, stateOf } from '/js/traderoute/route-work.js';

/** @import { RouteButton } from '/js/traderoute/route-result.js' */
/** @import { StorableRoute } from '/js/traderoute/route-content.js' */
/** @import { ComputedRoute, FlownRoute, RouteSource, RouteWork } from '/js/traderoute/route-work.js' */
/** @import { OutcomeReader, OutcomeTeller, RouteFetch } from '/js/traderoute/route-write.js' */

/**
 * How a stored route differs from the one the working state was opened from.
 *
 * @typedef {'changed' | 'deleted'} Conflict
 */

/**
 * What writing back works with.
 *
 * @template {any[]} Heard
 * @typedef {object} WriteBackPorts
 * @property {Pick<RouteFetch, 'write'>} fetch the requests
 * @property {(...heard: Heard) => void} onStored hears that the route was updated
 * @property {(conflict: Conflict) => void} onConflict hears that the update found another route or
 *     none
 */

/**
 * The conflicts whose stored route is as the page knows it: the mission's units bring other ships, the
 * mission is over, or today's data cannot plan the route of the flight.
 */
const NO_CONFLICT = [
    'TRADE_ROUTE_FLEET_CHANGED',
    'TRADE_ROUTE_MISSION_FINISHED',
    'TRADE_ROUTE_FLIGHT_NOT_PLANNABLE',
];

/**
 * Finds the shown route.
 *
 * @param {RouteWork} work the working state
 * @returns {ApiDto<'TradeRoute'>} the route, an empty one before a result
 */
function shownRoute(work) {
    const state = stateOf(work);
    return state?.job.result?.routes?.[state.index] ?? {};
}

/**
 * Whether the working state shows its source as it was opened or last stored.
 *
 * @param {RouteWork} work the working state
 * @returns {boolean} false after an edit
 */
function showsSource(work) {
    const state = stateOf(work);
    return state !== null && work.source?.stored === keyOf(computedRoute(state));
}

/**
 * Builds the actions that need an ended job.
 *
 * @param {boolean} running whether the job still runs
 * @returns {{ main: (id: string, key: string) => RouteButton,
 *     more: (id: string, key: string) => RouteButton }} the builders of the main and a further one
 */
function buttonsWhile(running) {
    return {
        main: (id, key) => ({ id, key, kind: 'btn--cta', disabled: running }),
        more: (id, key) => ({ id, key, kind: 'btn-ghost', disabled: running }),
    };
}

/**
 * Names the action that flies the shown route (REQ-TRADE-134).
 *
 * @param {RouteWork} work the working state
 * @param {boolean} running whether its job still runs
 * @param {RouteButton['kind']} [kind] how it looks
 * @returns {RouteButton} the action, which a route with a single stop cannot take
 */
function flyButton(work, running, kind = 'btn-outline') {
    const { job, index = 0 } = stateOf(work) ?? {};
    const stops = job?.result?.routes?.[index]?.stops ?? [];
    return { id: 'fly', key: 'action.fly', kind, disabled: running || stops.length < LEAST_STOPS };
}

/**
 * Names the actions of a route whose source is an own saved route.
 *
 * @param {RouteWork} work the working state
 * @param {boolean} running whether its job still runs
 * @param {number} searchStops the most stops a search plans
 * @returns {RouteButton[]} the actions, the main one first
 */
function savedButtons(work, running, searchStops) {
    const { main, more } = buttonsWhile(running);
    const passOn = [more('share', 'action.share'), more('unit', 'action.unit')];
    if (showsSource(work)) {
        const reason = searchObstacle(shownRoute(work), searchStops);
        return [
            flyButton(work, running, 'btn--cta'),
            ...passOn,
            { id: 'search', key: 'action.searchAgain', kind: 'btn-ghost' },
            {
                ...more('optimise', 'action.optimise'),
                disabled: running || reason !== undefined,
                reason,
            },
        ];
    }
    return [
        main('update', 'action.update'),
        more('save', 'action.saveNew'),
        flyButton(work, running),
        ...passOn,
    ];
}

/**
 * Names the action that saves the shown route as the member's own.
 *
 * @param {RouteWork} work the working state
 * @param {boolean} running whether its job still runs
 * @param {string} key the text of the action
 * @returns {RouteButton} the main action, which says so once the route is saved
 */
function saveButton(work, running, key) {
    return isStored(work)
        ? { id: 'save', key: 'action.saved', kind: 'btn--cta', disabled: true }
        : buttonsWhile(running).main('save', key);
}

/**
 * Names the actions of a route whose source is a unit route.
 *
 * @param {RouteWork} work the working state
 * @param {boolean} running whether its job still runs
 * @returns {RouteButton[]} the actions, the main one first
 */
function unitButtons(work, running) {
    const { main, more } = buttonsWhile(running);
    const save = saveButton(work, running, 'action.saveOwn');
    if (showsSource(work)) {
        return [
            flyButton(work, running, 'btn--cta'),
            { ...save, kind: 'btn-ghost' },
            more('share', 'action.share'),
        ];
    }
    const anew = more('unit', 'action.unitNew');
    const fly = flyButton(work, running);
    return work.source?.manageable
        ? [main('update', 'action.updateUnit'), anew, { ...save, kind: 'btn-ghost' }, fly]
        : [save, anew, fly];
}

/**
 * Names the actions of the planner's result (REQ-TRADE-075, REQ-TRADE-110).
 *
 * @param {RouteWork} work the working state
 * @param {number} searchStops the most stops a search plans
 * @returns {RouteButton[]} the actions, the main one first
 */
export function plannerButtons(work, searchStops) {
    const { job } = stateOf(work) ?? {};
    const running = !job || !isEnded(job);
    const { more } = buttonsWhile(running);
    const kind = work.source?.kind;
    if (kind === 'saved') return savedButtons(work, running, searchStops);
    if (kind === 'unit') return unitButtons(work, running);
    if (kind === 'mission') {
        return [
            buttonsWhile(running).main('update', 'action.updateMission'),
            { ...saveButton(work, running, 'action.saveOwn'), kind: 'btn-ghost' },
            more('share', 'action.share'),
        ];
    }
    const unit = more('unit', 'action.unit');
    const fly = flyButton(work, running);
    if (kind === 'shared') {
        const save = saveButton(work, running, 'action.saveOwn');
        return showsSource(work) ? [save, fly, unit] : [save, fly];
    }
    return [saveButton(work, running, 'action.save'), fly, more('share', 'action.share'), unit];
}

/**
 * Names the actions of a route page, which edits nothing itself (REQ-TRADE-108, REQ-TRADE-110).
 *
 * @param {RouteWork} work the working state
 * @returns {RouteButton[]} the actions, the main one first
 */
export function pageButtons(work) {
    const { job } = work;
    const running = !job || !isEnded(job);
    const { more } = buttonsWhile(running);
    const save = saveButton(work, running, 'action.saveOwn');
    const change = [more('edit', 'action.edit'), more('ship', 'action.ownShip')];
    return work.source?.kind === 'unit'
        ? [
              flyButton(work, running, 'btn--cta'),
              { ...save, kind: 'btn-ghost' },
              ...change,
              more('share', 'action.share'),
          ]
        : [save, flyButton(work, running), ...change, more('unit', 'action.unit')];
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
 * Makes a unit route the source of the working state.
 *
 * @param {ApiDto<'UnitRouteSummary'>} route the unit route
 * @param {ComputedRoute} computed the route it holds
 * @returns {RouteSource} the source
 */
export function unitSource({ id, name = '', note, contentVersion, unit, manageable }, computed) {
    return {
        kind: 'unit',
        id: id ?? null,
        name,
        note: note ?? null,
        code: null,
        contentVersion: contentVersion ?? null,
        stored: keyOf(computed),
        unitId: unit?.id,
        manageable: manageable === true,
    };
}

/**
 * Makes a shared route the source of the working state.
 *
 * @param {{ name: string, code: string }} route the shared route
 * @param {ComputedRoute} computed the route it holds
 * @returns {RouteSource} the source
 */
export function sharedSource({ name, code }, computed) {
    return {
        kind: 'shared',
        id: null,
        name,
        note: null,
        code,
        contentVersion: null,
        stored: keyOf(computed),
    };
}

/**
 * Makes a mission route the source of the working state.
 *
 * @param {string} missionId the mission
 * @param {ApiDto<'MissionRouteSummary'>} route the mission route
 * @param {ComputedRoute | null} computed the route it holds, null before it is computed
 * @returns {RouteSource} the source
 */
export function missionSource(missionId, route, computed) {
    const { id, name = '', note, contentVersion } = route;
    return {
        kind: 'mission',
        id: id ?? null,
        name,
        note: note ?? null,
        code: null,
        contentVersion: contentVersion ?? null,
        stored: computed && keyOf(computed),
        missionId,
        units: unitsOf(route),
    };
}

/** Makes a stored route the source, by the kind of route an address names. */
export const SOURCE_OF = /** @type {const} */ ({ saved: savedSource, unit: unitSource });

/**
 * Replaces the content of a stored route.
 *
 * @param {string} url the address of the stored route
 * @param {{ source: ComputedRoute | FlownRoute, contentVersion: number | null | undefined }} payload
 *     the new content and the version it replaces
 * @param {WriteBackPorts<[any]>} ports what writing back works with; `onStored` hears the answer
 * @param {OutcomeReader | OutcomeTeller} outcome finds out what became of an update whose answer is lost
 */
export async function writeBack(url, payload, { fetch, onStored, onConflict }, outcome) {
    await fetch.write({
        method: 'PUT',
        url: `${url}/content`,
        payload,
        successMessage: routeText('update.done'),
        errorMessage: routeText('update.failed'),
        lostMessage: routeText('store.unknown'),
        submitter: false,
        onSuccess: onStored,
        onError: (status, body) => {
            const { code = '' } = /** @type {{ code?: string }} */ (body ?? {});
            const gone = lossOf({ status, problem: body }) === 'gone' && code !== JOB_EXPIRED;
            const isChanged = isConflict(status, body) && !NO_CONFLICT.includes(code);
            if (!isChanged && !gone) return false;
            onConflict(gone ? 'deleted' : 'changed');
            return true;
        },
        ...outcome,
    });
}

/**
 * Replaces the content of the stored route the working state was opened from (REQ-TRADE-106). A
 * working state that has another source by the time of the answer keeps that one.
 *
 * @param {RouteWork} work the working state
 * @param {RouteSource} source the stored route
 * @param {StorableRoute} storable the route that replaces its content
 * @param {WriteBackPorts<[]>} ports what writing back works with
 */
export async function updateSource(
    work,
    source,
    { route: computed, content },
    { fetch, onStored, onConflict },
) {
    if (source.kind === 'shared') return;
    const { kind, missionId = '' } = source;
    await writeBack(
        storedRouteUrl(kind, source),
        { source: computed, contentVersion: source.contentVersion },
        {
            fetch,
            onStored: (route) => {
                if (work.source !== source) return;
                work.source =
                    kind === 'mission'
                        ? missionSource(missionId, route.summary, computed)
                        : SOURCE_OF[kind](route, computed);
                onStored();
            },
            onConflict: (conflict) => {
                if (work.source === source) onConflict(conflict);
                else showFrontendErrorToast(routeText('update.failed'));
            },
        },
        { reread: () => replacedRoute(kind, source, content) },
    );
}

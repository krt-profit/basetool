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

import { showFrontendErrorToast } from '/js/kernel/toast.js';
import { isEnded, JOB_EXPIRED } from '/js/traderoute/route-job.js';
import { storedRouteUrl } from '/js/traderoute/route-address.js';
import { unitsOf } from '/js/traderoute/mission-plan.js';
import { replacedRoute } from '/js/traderoute/route-outcomes.js';
import { searchObstacle } from '/js/traderoute/route-edit-controls.js';
import { routeText } from '/js/traderoute/route-text.js';
import { computedRoute, isStored, keyOf, stateOf } from '/js/traderoute/route-work.js';

/** @import { RouteButton } from '/js/traderoute/route-result.js' */
/** @import { StorableRoute } from '/js/traderoute/route-content.js' */
/** @import { ComputedRoute, RouteSource, RouteWork } from '/js/traderoute/route-work.js' */
/** @import { RouteFetch } from '/js/traderoute/route-write.js' */

/**
 * How a stored route differs from the one the working state was opened from.
 *
 * @typedef {'changed' | 'deleted'} Conflict
 */

/**
 * What writing back works with.
 *
 * @typedef {object} WriteBackPorts
 * @property {Pick<RouteFetch, 'write'>} fetch the requests
 * @property {() => void} onStored hears that the route was updated
 * @property {(conflict: Conflict) => void} onConflict hears that the update found another route or
 *     none
 */

/** The answer to an update whose route changed meanwhile. */
const CONFLICT = 409;

/** The refusal of a plan whose ships are not the ones the mission's units bring. */
const FLEET_CHANGED = 'TRADE_ROUTE_FLEET_CHANGED';

/** The answer to an update whose route or computation is gone. */
const NOT_FOUND = 404;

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
            { id: 'save', key: 'action.saved', kind: 'btn--cta', disabled: true },
            ...passOn,
            { id: 'search', key: 'action.searchAgain', kind: 'btn-ghost' },
            {
                ...more('optimise', 'action.optimise'),
                disabled: running || reason !== undefined,
                reason,
            },
        ];
    }
    return [main('update', 'action.update'), more('save', 'action.saveNew'), ...passOn];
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
    if (showsSource(work)) return [save, more('share', 'action.share')];
    const anew = more('unit', 'action.unitNew');
    return work.source?.manageable
        ? [main('update', 'action.updateUnit'), anew, { ...save, kind: 'btn-ghost' }]
        : [save, anew];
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
    if (kind === 'shared') {
        const save = saveButton(work, running, 'action.saveOwn');
        return showsSource(work) ? [save, unit] : [save];
    }
    return [saveButton(work, running, 'action.save'), more('share', 'action.share'), unit];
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
    return [
        saveButton(work, running, 'action.saveOwn'),
        more('edit', 'action.edit'),
        more('ship', 'action.ownShip'),
        work.source?.kind === 'unit' ? more('share', 'action.share') : more('unit', 'action.unit'),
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
 * Replaces the content of the stored route the working state was opened from (REQ-TRADE-106). A
 * working state that has another source by the time of the answer keeps that one.
 *
 * @param {RouteWork} work the working state
 * @param {RouteSource} source the stored route
 * @param {StorableRoute} storable the route that replaces its content
 * @param {WriteBackPorts} ports what writing back works with
 */
export async function updateSource(
    work,
    source,
    { route: computed, content },
    { fetch, onStored, onConflict },
) {
    if (source.kind === 'shared') return;
    const { kind, missionId = '' } = source;
    await fetch.write({
        method: 'PUT',
        url: `${storedRouteUrl(kind, source)}/content`,
        payload: { source: computed, contentVersion: source.contentVersion },
        successMessage: routeText('update.done'),
        errorMessage: routeText('update.failed'),
        lostMessage: routeText('store.unknown'),
        reread: () => replacedRoute(kind, source, content),
        submitter: false,
        onSuccess: (route) => {
            if (work.source !== source) return;
            work.source =
                kind === 'mission'
                    ? missionSource(missionId, route.summary, computed)
                    : SOURCE_OF[kind](route, computed);
            onStored();
        },
        onError: (status, body) => {
            const { code } = /** @type {{ code?: string }} */ (body ?? {});
            const gone = status === NOT_FOUND && code !== JOB_EXPIRED;
            if ((status !== CONFLICT || code === FLEET_CHANGED) && !gone) return false;
            if (work.source === source) onConflict(gone ? 'deleted' : 'changed');
            else showFrontendErrorToast(routeText('update.failed'));
            return true;
        },
    });
}

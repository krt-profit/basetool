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

/** The dialogs that save, rename and share a route, add it to a unit and open a code (REQ-TRADE-111). */

import { krtHtml } from '/js/kernel/krt-html.js';
import { groupedCode, lookUpShareCode, NOT_FOUND, shareLink } from '/js/kernel/krt-share-code.js';
import { ReadFailure } from '/js/kernel/last-wish.js';
import { openOwnDialog as openDialog } from '/js/kernel/own-dialog.js';
import {
    showFrontendErrorToast,
    showFrontendSuccessToast,
    showKrtConfirm,
} from '/js/kernel/toast.js';
import { answerWithin } from '/js/traderoute/answer-time.js';
import { timers } from '/js/traderoute/browser-flight.js';
import { KnownRoutes } from '/js/traderoute/known-routes.js';
import { renewalOf, sourceOf } from '/js/traderoute/live-route.js';
import { missionList } from '/js/traderoute/mission-list.js';
import { oneAtATime } from '/js/traderoute/one-at-a-time.js';
import { openOwnDialog } from '/js/traderoute/own-dialog.js';
import { savedList, sharedList, unitList } from '/js/traderoute/personal-lists.js';
import { addressPart, missionRoutesUrl, storedRouteUrl } from '/js/traderoute/route-address.js';
import { goneRoute, renamedRoute } from '/js/traderoute/route-outcomes.js';
import { readUnitTargets } from '/js/traderoute/route-reads.js';
import { storeRoute } from '/js/traderoute/route-storing.js';
import { routeText } from '/js/traderoute/route-text.js';
import { routeFetch } from '/js/traderoute/route-write.js';

/** @import { LabelledKind } from '/js/traderoute/route-address.js' */
/** @import { Beside } from '/js/traderoute/route-beside.js' */
/** @import { StoredLine } from '/js/traderoute/known-routes.js' */
/** @import { LiveRoute, StoredFrom } from '/js/traderoute/live-route.js' */
/** @import { OwnDialog } from '/js/traderoute/own-dialog.js' */
/** @import { StoredAt } from '/js/traderoute/route-outcomes.js' */
/** @import { SentContent, StorableRoute } from '/js/traderoute/route-content.js' */
/** @import { StoringTexts } from '/js/traderoute/route-storing.js' */
/** @import { ComputedRoute } from '/js/traderoute/route-work.js' */

/** @typedef {ApiDto<'SavedRouteSummary'>} SavedRoute */
/** @typedef {ApiDto<'SharedRouteSummary'>} SharedRoute */
/** @typedef {ApiDto<'UnitRouteSummary'>} UnitRoute */

/** The address of the stored routes. */
const ROUTES = '/api/proxy/trade-routes';

/** The most characters of a route's name. */
const LONGEST_NAME = 80;

/** The status of a refused budget. */
const TOO_MANY_REQUESTS = 429;

/** The refusal of a member who is banned from sharing (REQ-LOADOUT-042). */
const SHARING_BANNED = 'SHARING_BANNED';

/** The faces of the share dialog, of which it shows one. */
const SHARE_FACES = ['form', 'done', 'banned'];

/**
 * Finds an element the page's template provides.
 *
 * @template {HTMLElement} [T=HTMLElement]
 * @param {string} id its id
 * @returns {T} the element
 */
function element(id) {
    return /** @type {T} */ (document.getElementById(id));
}

/**
 * Hears a form once per opening of its dialog.
 *
 * @param {string} id the form's id
 * @param {(submitter: HTMLButtonElement) => Promise<void>} submit what it does
 */
function onSubmit(id, submit) {
    const form = /** @type {HTMLFormElement} */ (element(id));
    form.onsubmit = (event) => {
        event.preventDefault();
        submit(/** @type {HTMLButtonElement} */ (event.submitter));
    };
}

/**
 * Prefills the name of a route.
 *
 * @param {HTMLInputElement} field the field
 * @param {string} title the route's stop sequence
 */
function prefill(field, title) {
    field.value = title.slice(0, LONGEST_NAME);
}

/**
 * Reads the texts of a dialog that names a route.
 *
 * @param {HTMLInputElement} name the field of the name
 * @param {HTMLTextAreaElement} note the field of the note
 * @returns {{ name: string, note: string | null }} the texts
 */
function labelOf(name, note) {
    return { name: name.value.trim(), note: note.value.trim() || null };
}

/**
 * Where the dialog that names a route stores it.
 *
 * @template {StoredLine} Line
 * @template Stored
 * @typedef {object} LabelTarget
 * @property {KnownRoutes<Line>} known the list as the dialog knows it
 * @property {string} url where the request goes
 * @property {() => Record<string, unknown>} payload what the request says besides the texts
 * @property {SentContent | null} content what the route holds
 * @property {LiveRoute['renew']} [renew] reads the route of a flight again
 * @property {StoringTexts} texts what the dialog says
 * @property {(stored: Stored) => void} onStored hears of the answer
 * @property {(own: Line) => void} onFound hears of the stored route when its answer was lost
 */

/**
 * Asks for a name and a note and stores a route.
 *
 * @template {StoredLine} Line
 * @template Stored
 * @param {string} title the suggested name
 * @param {LabelledKind} kind the kind of stored route
 * @param {LabelTarget<Line, Stored>} target where it goes
 * @returns {(held: number, limit: number) => void} shows the taken places while the dialog is open
 */
function askForLabel(title, kind, { known, payload, content, ...target }) {
    const name = /** @type {HTMLInputElement} */ (element('route-save-name'));
    const note = /** @type {HTMLTextAreaElement} */ (element('route-save-note'));
    prefill(name, title);
    note.value = '';
    element('route-save-note-hint').textContent = routeText(`note.${kind}`);
    const count = element('route-save-count');
    count.textContent = '';
    count.classList.toggle('text-warning', false);
    const alone = oneAtATime();
    onSubmit('route-save-form', (submitter) =>
        alone(() => {
            const label = labelOf(name, note);
            return storeRoute(dialog, known, {
                ...target,
                payload: { ...payload(), ...label },
                sent: { ...label, content },
                submitter,
            });
        }),
    );
    const dialog = openOwnDialog('route-save-modal', { focus: name });
    return (held, limit) => {
        if (!dialog.isShown()) return;
        count.textContent = routeText(`${kind}.places`, held, limit);
        count.classList.toggle('text-warning', held >= limit);
    };
}

/**
 * Asks for a name and a note and saves a route as the member's own. The number of kept routes is a
 * hint, which is left out when it cannot be read.
 *
 * @param {string} title the stop sequence, the suggested name
 * @param {number} limit how many routes the member may have
 * @param {(route: SavedRoute) => void} onSaved hears of the saved route
 * @param {Pick<LabelTarget<SavedRoute, SavedRoute>, 'url' | 'payload' | 'content' | 'renew'>} target
 *     which route it is and where it goes
 */
function askToSave(title, limit, onSaved, target) {
    const known = new KnownRoutes(savedList((held) => showPlaces(held, limit)));
    const showPlaces = askForLabel(title, 'saved', {
        ...target,
        known,
        texts: { done: 'saved.done', failed: 'saved.failed' },
        onStored: onSaved,
        onFound: onSaved,
    });
    void known.begin();
}

/**
 * Asks for a name and a note and saves a computed route or the one of a running flight.
 *
 * @param {StoredFrom} storable the route
 * @param {string} title the stop sequence, the suggested name
 * @param {number} limit how many routes the member may have
 * @param {(route: SavedRoute) => void} onSaved hears of the saved route
 */
export function openSaveDialog({ route, content }, title, limit, onSaved) {
    askToSave(title, limit, onSaved, {
        url: `${ROUTES}/saved`,
        payload: () => ({ source: sourceOf(route) }),
        content,
        renew: renewalOf(route),
    });
}

/**
 * Asks for a name and a note and saves the route of an ended flight.
 *
 * @param {string} entryId the entry of the flight
 * @param {string} title the stop sequence, the suggested name
 * @param {number} limit how many routes the member may have
 * @param {(route: SavedRoute) => void} onSaved hears of the saved route
 */
export function openSaveFlownDialog(entryId, title, limit, onSaved) {
    askToSave(title, limit, onSaved, {
        url: `${ROUTES}/flight-history/${addressPart(entryId)}/save`,
        payload: () => ({}),
        content: null,
    });
}

/**
 * Asks for a name and a note and adds a computed route to a mission, on the order of its routes that
 * the member was shown.
 *
 * @param {StorableRoute} storable the route
 * @param {string} title the suggested name
 * @param {Extract<Beside, { kind: 'mission' }>} beside the mission's list
 * @param {(route: ApiDto<'MissionRouteSummary'>) => void} onAdded hears of the mission route
 */
export function openMissionDialog(
    { route: source, content },
    title,
    { missionId, routes, fleet },
    onAdded,
) {
    const showKnown = (/** @type {ApiDto<'MissionRoutesResponse'>} */ today) =>
        showPlaces(today.routes?.length ?? 0, today.limit ?? 0);
    const list = missionList(missionId, routes, showKnown);
    const showPlaces = askForLabel(title, 'mission', {
        known: new KnownRoutes(list, routes.routes),
        url: missionRoutesUrl(missionId),
        payload: () => ({ routesVersion: list.version?.(), source, fleet }),
        content,
        texts: { done: 'mission.added', failed: 'mission.failed' },
        onStored: (/** @type {ApiDto<'MissionRoutesResponse'>} */ stored) => {
            const added = stored.routes?.at(-1);
            if (added) onAdded(added);
        },
        onFound: onAdded,
    });
    showKnown(routes);
}

/**
 * The units the dialog of a unit offers, and the one it starts with.
 *
 * @typedef {object} UnitChoice
 * @property {Awaited<ReturnType<typeof readUnitTargets>>} targets the units with their taken places
 * @property {string | null} [unitId] the unit to start with, the first one with a free place when
 *     left out or null
 */

/**
 * Reads the units a route can be added to.
 *
 * @returns {ReturnType<typeof readUnitTargets>} the units with their taken places
 * @throws {ReadFailure} when nobody answers in time
 */
export async function readUnits() {
    const targets = await answerWithin(readUnitTargets(routeFetch), null, timers).catch(() => null);
    if (!targets) throw new ReadFailure(routeText('unit.failed'));
    return targets;
}

/**
 * Asks for a unit, a name and a note and adds a copy of a route to the unit's list (REQ-TRADE-093).
 *
 * @param {StoredFrom} storable the route
 * @param {string} title the suggested name
 * @param {UnitChoice} choice the units
 * @param {(route: UnitRoute) => void} onAdded hears of the unit route
 */
export function openUnitDialog({ route, content }, title, { targets, unitId = null }, onAdded) {
    const units = /** @type {HTMLSelectElement} */ (element('route-unit-unit'));
    const name = /** @type {HTMLInputElement} */ (element('route-unit-name'));
    const note = /** @type {HTMLTextAreaElement} */ (element('route-unit-note'));
    const isFull = (/** @type {{ routes: number, limit: number }} */ { routes, limit }) =>
        routes >= limit;
    const free = targets.filter((target) => !isFull(target));
    const chosen = free.find(({ unit }) => unit.id === unitId) ?? free[0];
    krtHtml.set(
        units,
        krtHtml`${targets.map(
            (target) =>
                krtHtml`<option value="${target.unit.id}" ${isFull(target) ? krtHtml`disabled` : ''}>${routeText('unit.option', target.unit.name ?? '', target.routes, target.limit)}</option>`,
        )}`,
    );
    units.value = chosen?.unit.id ?? '';
    const none = element('route-unit-none');
    none.hidden = Boolean(chosen);
    none.textContent = routeText(targets.length > 0 ? 'unit.full' : 'unit.none');
    /** @type {HTMLButtonElement} */ (element('route-unit-submit')).disabled = !chosen;
    prefill(name, title);
    note.value = '';
    /** @type {Map<string, KnownRoutes<UnitRoute>>} */
    const lists = new Map();
    const listOf = (/** @type {string} */ id) => {
        const known = lists.get(id) ?? new KnownRoutes(unitList(id));
        if (!lists.has(id)) {
            lists.set(id, known);
            void known.begin();
        }
        return known;
    };
    const alone = oneAtATime();
    onSubmit('route-unit-form', (submitter) =>
        alone(() => {
            const label = labelOf(name, note);
            return storeRoute(dialog, listOf(units.value), {
                url: `${ROUTES}/unit`,
                payload: { owningOrgUnitId: units.value, source: sourceOf(route), ...label },
                sent: { ...label, content },
                renew: renewalOf(route),
                texts: { done: 'unit.done', failed: 'unit.failed' },
                submitter,
                onStored: onAdded,
                onFound: onAdded,
            });
        }),
    );
    const dialog = openOwnDialog('route-unit-modal', { focus: units });
    units.onchange = () => {
        listOf(units.value);
        dialog.say('');
    };
    if (chosen) listOf(units.value);
}

/**
 * Asks for another name and note of a stored route.
 *
 * @param {LabelledKind} kind the kind of route
 * @param {StoredAt & { name: string, note: string, labelVersion: number }} route the route
 * @param {() => void} onDone hears that the label changed
 */
export function openRenameDialog(kind, route, onDone) {
    const name = /** @type {HTMLInputElement} */ (element('route-rename-name'));
    const note = /** @type {HTMLTextAreaElement} */ (element('route-rename-note'));
    name.value = route.name;
    note.value = route.note;
    element('route-rename-note-hint').textContent = routeText(`note.${kind}`);
    onSubmit('route-rename-form', async (submitter) => {
        const label = labelOf(name, note);
        await routeFetch.write({
            method: 'PUT',
            url: `${storedRouteUrl(kind, route)}/label`,
            payload: { ...label, labelVersion: route.labelVersion },
            reread: () => renamedRoute(kind, route, label),
            successMessage: routeText('rename.done'),
            errorMessage: routeText('rename.failed'),
            submitter,
            onSuccess: () => {
                dialog.close();
                onDone();
            },
            dialog,
        });
    });
    const dialog = openOwnDialog('route-rename-modal', { focus: name });
}

/**
 * Copies a text and says so, or that the browser denies it.
 *
 * @param {string} text the text
 * @param {string} done the key of the text that confirms it
 */
export async function copy(text, done) {
    try {
        await navigator.clipboard.writeText(text);
    } catch (_ignored) {
        showFrontendErrorToast(routeText('copied.failed'));
        return;
    }
    showFrontendSuccessToast(routeText(done));
}

/**
 * Asks whether to revoke a share and does so.
 *
 * @param {string} id the shared route
 * @param {() => void} onRevoked hears that the share is gone
 * @param {OwnDialog} [dialog] the dialog that shows the share
 */
export async function revokeShare(id, onRevoked, dialog) {
    const sure = await showKrtConfirm(
        routeText('revoke.title'),
        routeText('revoke.text'),
        routeText('revoke'),
    );
    if (!sure) return;
    await routeFetch.write({
        method: 'DELETE',
        url: `${ROUTES}/shared/${addressPart(id)}`,
        successMessage: routeText('revoke.done'),
        errorMessage: routeText('revoke.failed'),
        submitter: false,
        onSuccess: onRevoked,
        reread: () => goneRoute('shared', { id }),
        dialog,
    });
}

/**
 * Asks whether to delete a saved or a unit route and does so.
 *
 * @param {'saved' | 'unit'} kind the kind of route
 * @param {StoredAt & { name: string, contentVersion: number }} route the route
 * @param {() => void} onDone hears that the route is gone
 */
export async function deleteRoute(kind, route, onDone) {
    const sure = await showKrtConfirm(
        routeText('delete.title'),
        routeText(`delete.text.${kind}`, route.name),
        routeText('delete'),
    );
    if (!sure) return;
    await routeFetch.write({
        method: 'DELETE',
        url: `${storedRouteUrl(kind, route)}?contentVersion=${route.contentVersion}`,
        successMessage: routeText('delete.done'),
        errorMessage: routeText('delete.failed'),
        submitter: false,
        onSuccess: onDone,
        reread: () => goneRoute(kind, route),
    });
}

/**
 * Shows one face of the share dialog, which takes the line for the messages along.
 *
 * @param {'form' | 'done' | 'banned'} face the face
 */
function showShareFace(face) {
    const line = document.querySelector('#route-share-modal [data-dialog-notice]');
    for (const name of SHARE_FACES) {
        const part = element(`route-share-${name}`);
        part.hidden = name !== face;
        if (line && name === face) part.querySelector('.krt-modal-body')?.append(line);
    }
}

/**
 * Asks for a name, shares a route and then shows its code and link. A member who is banned from
 * sharing reads that in place of the form.
 *
 * @param {{ source: ComputedRoute } | { savedRouteId: string }} origin what is shared
 * @param {string} title the suggested name
 * @param {SentContent | null | Promise<SentContent | null>} content what the route holds
 */
export function openShareDialog(origin, title, content) {
    const name = /** @type {HTMLInputElement} */ (element('route-share-name'));
    showShareFace('form');
    prefill(name, title);
    const known = new KnownRoutes(sharedList());
    const show = (/** @type {SharedRoute} */ route) => {
        if (!dialog.isShown()) {
            showFrontendSuccessToast(routeText('share.done'));
            return;
        }
        showShareFace('done');
        showShare(/** @type {Required<SharedRoute>} */ (route), dialog);
    };
    const alone = oneAtATime();
    onSubmit('route-share-form', (submitter) =>
        alone(async () => {
            const label = { name: name.value.trim() };
            await storeRoute(dialog, known, {
                url: `${ROUTES}/shared`,
                payload: { ...origin, ...label },
                sent: { ...label, note: null, content: await content },
                texts: { running: 'share.running', unknown: 'lost', failed: 'share.failed' },
                staysOpen: true,
                submitter,
                onStored: show,
                onFound: show,
                onRefused: (code) => {
                    if (code !== SHARING_BANNED || !dialog.isShown()) return false;
                    showShareFace('banned');
                    element('route-share-banned-close').focus();
                    return true;
                },
            });
        }),
    );
    const dialog = openOwnDialog('route-share-modal', { focus: name });
    void known.begin();
}

/**
 * Shows the code and the link of a share.
 *
 * @param {Required<SharedRoute>} route the share
 * @param {OwnDialog} dialog the dialog that shows it
 */
function showShare({ id, code }, dialog) {
    const link = shareLink('ROUTE', code);
    element('route-share-code').textContent = groupedCode(code);
    /** @type {HTMLInputElement} */ (element('route-share-link')).value = link;
    const copyCode = element('route-share-copy-code');
    copyCode.onclick = () => copy(groupedCode(code), 'copied.code');
    element('route-share-copy-link').onclick = () => copy(link, 'copied.link');
    element('route-share-revoke').onclick = () => revokeShare(id, dialog.close, dialog);
    copyCode.focus();
}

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

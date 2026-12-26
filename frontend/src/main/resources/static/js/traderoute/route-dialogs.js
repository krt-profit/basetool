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

import { krtFetch } from '/js/kernel/krt-fetch.js';
import { krtHtml } from '/js/kernel/krt-html.js';
import { krtModal } from '/js/kernel/krt-modal.js';
import { groupedCode, lookUpShareCode, NOT_FOUND, shareLink } from '/js/kernel/krt-share-code.js';
import {
    showFrontendErrorToast,
    showFrontendSuccessToast,
    showKrtConfirm,
} from '/js/kernel/toast.js';
import { tellLost } from '/js/traderoute/lost-answer.js';
import { shownOrder } from '/js/traderoute/mission-order.js';
import { oneAtATime } from '/js/traderoute/one-at-a-time.js';
import { openOwnDialog } from '/js/traderoute/own-dialog.js';
import { missionRoutesUrl, storedRouteUrl } from '/js/traderoute/route-address.js';
import { countSavedRoutes, readUnitTargets } from '/js/traderoute/route-reads.js';
import { routeText } from '/js/traderoute/route-text.js';

/** @import { LabelledKind } from '/js/traderoute/route-address.js' */
/** @import { Beside } from '/js/traderoute/route-beside.js' */
/** @import { ShownOrder } from '/js/traderoute/mission-order.js' */
/** @import { ComputedRoute } from '/js/traderoute/route-work.js' */

/** @typedef {ApiDto<'SavedRouteSummary'>} SavedRoute */
/** @typedef {ApiDto<'SharedRouteSummary'>} SharedRoute */
/** @typedef {ApiDto<'UnitRouteSummary'>} UnitRoute */

/** The address of the stored routes. */
const ROUTES = '/api/proxy/trade-routes';

/** The line of the save dialog that says what changed meanwhile. */
const SAVE_NOTICE = 'route-save-notice';

/** The most characters of a route's name. */
const LONGEST_NAME = 80;

/** The status of a refused budget. */
const TOO_MANY_REQUESTS = 429;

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
 * What becomes of the texts of the dialog that names a route.
 *
 * @template Stored
 * @typedef {object} LabelTarget
 * @property {string} url where the request goes
 * @property {() => Record<string, unknown>} payload what the request says besides the texts
 * @property {string} done the key of the message after it is stored
 * @property {string} failed the key of the message after a refusal
 * @property {(stored: Stored) => void} onStored hears of the answer
 * @property {ShownOrder} [order] the order the request names, which hears of a refusal and of a lost
 *     answer
 */

/**
 * Asks for a name and a note and stores a computed route.
 *
 * @template Stored
 * @param {string} title the suggested name
 * @param {LabelledKind} kind the kind of stored route
 * @param {LabelTarget<Stored>} target what becomes of the texts
 * @returns {{ close: () => void, showPlaces: (held: number, limit: number) => void }} closes this
 *     opening of the dialog, and shows the taken places while it is open
 */
function askForLabel(title, kind, { url, payload, done, failed, onStored, order }) {
    const name = /** @type {HTMLInputElement} */ (element('route-save-name'));
    const note = /** @type {HTMLTextAreaElement} */ (element('route-save-note'));
    prefill(name, title);
    note.value = '';
    element('route-save-note-hint').textContent = routeText(`note.${kind}`);
    const count = element('route-save-count');
    count.textContent = '';
    count.classList.toggle('text-warning', false);
    element(SAVE_NOTICE).hidden = true;
    const alone = oneAtATime();
    onSubmit('route-save-form', (submitter) => {
        const label = { name: name.value.trim(), note: note.value.trim() || null };
        return alone(() =>
            krtFetch.write(
                tellLost(
                    {
                        method: 'POST',
                        url,
                        payload: { ...payload(), ...label },
                        successMessage: routeText(done),
                        errorMessage: routeText(failed),
                        submitter,
                        onSuccess: (/** @type {Stored} */ stored) => {
                            dialog.close();
                            onStored(stored);
                        },
                        onError: order?.refused(dialog.isShown),
                    },
                    { isStored: order && (() => order.isStored(label)) },
                ),
            ),
        );
    });
    const dialog = openOwnDialog('route-save-modal', { focus: name });
    return {
        close: dialog.close,
        showPlaces: (held, limit) => {
            if (!dialog.isShown()) return;
            count.textContent = routeText(`${kind}.places`, held, limit);
            count.classList.toggle('text-warning', held >= limit);
        },
    };
}

/**
 * Asks for a name and a note and saves a computed route. The number of kept routes is a hint, which
 * is left out when it cannot be read.
 *
 * @param {ComputedRoute} source the job result
 * @param {string} title the stop sequence, the suggested name
 * @param {number} limit how many routes the member may have
 * @param {(route: SavedRoute) => void} onSaved hears of the saved route
 */
export async function openSaveDialog(source, title, limit, onSaved) {
    const { showPlaces } = askForLabel(title, 'saved', {
        url: `${ROUTES}/saved`,
        payload: () => ({ source }),
        done: 'saved.done',
        failed: 'saved.failed',
        onStored: onSaved,
    });
    try {
        showPlaces(await countSavedRoutes(), limit);
    } catch (_ignored) {
        return;
    }
}

/**
 * Asks for a name and a note and adds a computed route to a mission, on the order of its routes that
 * the member was shown.
 *
 * @param {ComputedRoute} source the job result
 * @param {string} title the suggested name
 * @param {Extract<Beside, { kind: 'mission' }>} beside the mission's list
 * @param {(route: ApiDto<'MissionRouteSummary'>) => void} onAdded hears of the mission route
 */
export function openMissionDialog(source, title, { missionId, routes, fleet }, onAdded) {
    const url = missionRoutesUrl(missionId);
    const order = shownOrder(url, routes, {
        notice: element(SAVE_NOTICE),
        onFound: (own) => {
            dialog.close();
            onAdded(own);
        },
        onRead: (today) => showKnown(today),
    });
    const dialog = askForLabel(title, 'mission', {
        url,
        payload: () => ({ routesVersion: order.version(), source, fleet }),
        done: 'mission.added',
        failed: 'mission.failed',
        onStored: (/** @type {ApiDto<'MissionRoutesResponse'>} */ stored) => {
            const added = stored.routes?.at(-1);
            if (added) onAdded(added);
        },
        order,
    });
    const showKnown = (/** @type {ApiDto<'MissionRoutesResponse'>} */ known) =>
        dialog.showPlaces(known.routes?.length ?? 0, known.limit ?? 0);
    showKnown(routes);
}

/**
 * Asks for a unit, a name and a note and adds a copy of a computed route to the unit's list
 * (REQ-TRADE-093).
 *
 * @param {ComputedRoute} source the job result
 * @param {string} title the suggested name
 * @param {string | null} unitId the unit to start with, null for the first one with a free place
 * @param {(route: UnitRoute) => void} onAdded hears of the unit route
 */
export async function openUnitDialog(source, title, unitId, onAdded) {
    const units = /** @type {HTMLSelectElement} */ (element('route-unit-unit'));
    const name = /** @type {HTMLInputElement} */ (element('route-unit-name'));
    const note = /** @type {HTMLTextAreaElement} */ (element('route-unit-note'));
    let targets;
    try {
        targets = await readUnitTargets(krtFetch);
    } catch (_ignored) {
        showFrontendErrorToast(routeText('unit.failed'));
        return;
    }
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
    onSubmit('route-unit-form', async (submitter) => {
        await krtFetch.write(
            tellLost({
                method: 'POST',
                url: `${ROUTES}/unit`,
                payload: {
                    owningOrgUnitId: units.value,
                    source,
                    name: name.value.trim(),
                    note: note.value.trim() || null,
                },
                successMessage: routeText('unit.done'),
                errorMessage: routeText('unit.failed'),
                submitter,
                onSuccess: (route) => {
                    dialog.close();
                    onAdded(route);
                },
            }),
        );
    });
    const dialog = openOwnDialog('route-unit-modal', { focus: units });
}

/**
 * Asks for another name and note of a stored route.
 *
 * @param {LabelledKind} kind the kind of route
 * @param {{ id: string, missionId?: string, name: string, note: string, labelVersion: number }} route
 *     the route, with its mission when it belongs to one
 * @param {() => void} onDone hears that the label changed
 */
export function openRenameDialog(kind, route, onDone) {
    const name = /** @type {HTMLInputElement} */ (element('route-rename-name'));
    const note = /** @type {HTMLTextAreaElement} */ (element('route-rename-note'));
    name.value = route.name;
    note.value = route.note;
    element('route-rename-note-hint').textContent = routeText(`note.${kind}`);
    onSubmit('route-rename-form', async (submitter) => {
        await krtFetch.write(
            tellLost({
                method: 'PUT',
                url: `${storedRouteUrl(kind, route)}/label`,
                payload: {
                    name: name.value.trim(),
                    note: note.value.trim() || null,
                    labelVersion: route.labelVersion,
                },
                successMessage: routeText('rename.done'),
                errorMessage: routeText('rename.failed'),
                submitter,
                onSuccess: () => {
                    dialog.close();
                    onDone();
                },
            }),
        );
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
 */
export async function revokeShare(id, onRevoked) {
    const sure = await showKrtConfirm(
        routeText('revoke.title'),
        routeText('revoke.text'),
        routeText('revoke'),
    );
    if (!sure) return;
    await krtFetch.write(
        tellLost({
            method: 'DELETE',
            url: `${ROUTES}/shared/${id}`,
            successMessage: routeText('revoke.done'),
            errorMessage: routeText('revoke.failed'),
            submitter: false,
            onSuccess: onRevoked,
        }),
    );
}

/**
 * Asks whether to delete a saved or a unit route and does so.
 *
 * @param {'saved' | 'unit'} kind the kind of route
 * @param {{ id: string, name: string, contentVersion: number }} route the route
 * @param {() => void} onDone hears that the route is gone
 */
export async function deleteRoute(kind, route, onDone) {
    const sure = await showKrtConfirm(
        routeText('delete.title'),
        routeText(`delete.text.${kind}`, route.name),
        routeText('delete'),
    );
    if (!sure) return;
    await krtFetch.write(
        tellLost({
            method: 'DELETE',
            url: `${storedRouteUrl(kind, route)}?contentVersion=${route.contentVersion}`,
            successMessage: routeText('delete.done'),
            errorMessage: routeText('delete.failed'),
            submitter: false,
            onSuccess: onDone,
        }),
    );
}

/**
 * Asks for a name, shares a route and then shows its code and link.
 *
 * @param {{ source: ComputedRoute } | { savedRouteId: string }} origin what is shared
 * @param {string} title the suggested name
 */
export function openShareDialog(origin, title) {
    const name = /** @type {HTMLInputElement} */ (element('route-share-name'));
    const form = element('route-share-form');
    const done = element('route-share-done');
    form.hidden = false;
    done.hidden = true;
    prefill(name, title);
    onSubmit('route-share-form', async (submitter) => {
        await krtFetch.write(
            tellLost({
                method: 'POST',
                url: `${ROUTES}/shared`,
                payload: { ...origin, name: name.value.trim() },
                toast: false,
                errorMessage: routeText('share.failed'),
                submitter,
                onSuccess: (/** @type {Required<SharedRoute>} */ route) => {
                    if (!dialog.isShown()) {
                        showFrontendSuccessToast(routeText('share.done'));
                        return;
                    }
                    form.hidden = true;
                    done.hidden = false;
                    showShare(route);
                },
            }),
        );
    });
    const dialog = openOwnDialog('route-share-modal', { focus: name });
}

/**
 * Shows the code and the link of a share.
 *
 * @param {Required<SharedRoute>} route the share
 */
function showShare({ id, code }) {
    const link = shareLink('ROUTE', code);
    element('route-share-code').textContent = groupedCode(code);
    /** @type {HTMLInputElement} */ (element('route-share-link')).value = link;
    const copyCode = element('route-share-copy-code');
    copyCode.onclick = () => copy(groupedCode(code), 'copied.code');
    element('route-share-copy-link').onclick = () => copy(link, 'copied.link');
    element('route-share-revoke').onclick = () =>
        revokeShare(id, () => krtModal.close('route-share-modal'));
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
 */
export function bindCodeForm(prefix) {
    const field = /** @type {HTMLInputElement} */ (element(`${prefix}-code`));
    const problem = element(`${prefix}-problem`);
    onSubmit(`${prefix}-form`, async (submitter) => {
        problem.hidden = true;
        const found = await lookUpShareCode(field.value, submitter);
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
    bindCodeForm('route-open');
    krtModal.open('route-open-modal', { focus: field });
}
